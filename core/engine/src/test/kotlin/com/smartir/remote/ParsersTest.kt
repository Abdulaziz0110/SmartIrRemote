package com.smartir.remote

import com.smartir.remote.data.repo.FlipperIrParser
import com.smartir.remote.data.repo.IrdbCsvParser
import com.smartir.remote.data.repo.ProfileBundle
import com.smartir.remote.data.repo.ProfileJson
import com.smartir.remote.domain.Brands
import com.smartir.remote.domain.Categories
import com.smartir.remote.domain.KeyNames
import com.smartir.remote.ir.Encoders
import com.smartir.remote.ir.IrEncoder
import com.smartir.remote.ir.IrProtocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsersTest {
    private fun sig(name: String, proto: String, address: String, command: String) =
        "#\nname: $name\ntype: parsed\nprotocol: $proto\naddress: $address\ncommand: $command\n"

    private fun ir(vararg s: String) = "Filetype: IR signals file\nVersion: 1\n" + s.joinToString("")

    private fun parse(text: String, vararg parts: String) =
        FlipperIrParser.parse(text, parts.toList()) ?: throw AssertionError("nothing parsed")

    @Test fun oneFileIsOneRemoteEvenWithMixedProtocols() {
        val p = parse(
            ir(
                sig("Power", "NEC", "04 00 00 00", "08 00 00 00"), sig("Vol_up", "NEC", "04 00 00 00", "02 00 00 00"),
                sig("Mute", "Samsung32", "07 00 00 00", "0F 00 00 00"),
                "#\nname: Temp_up\ntype: raw\nfrequency: 38000\nduty_cycle: 0.33\ndata: 3500 1700 400 1300 400\n",
            ),
            "TVs", "LG", "LG_42.ir",
        )
        assertEquals("LG", p.brand)
        assertEquals(listOf("TV", "SMART_TV"), p.categories)
        assertEquals(setOf("POWER", "VOLUME_UP", "MUTE", "TEMP_UP"), p.commands.keys)
        assertEquals(IrProtocol.NEC, p.protocol)
        assertEquals(4, p.address)
        assertNull(p.commands.getValue("POWER").protocol)
        val mute = IrEncoder.encode(p, p.commands.getValue("MUTE"))
        assertArrayEquals(Encoders.samsung(7, 15).pattern, mute.pattern)
        assertNull(IrEncoder.validate(p))
    }

    @Test fun flipperKaseikyoBecomesPanasonicCode() {
        // Panasonic TV power: device 128, subdevice 0, function 61
        val p = parse(ir(sig("Power", "Kaseikyo", "80 02 20 00", "D0 03 00 00")), "TVs", "Panasonic", "x.ir")
        assertArrayEquals(Encoders.panasonic(0x008, 61).pattern, IrEncoder.encode(p, p.commands.getValue("POWER")).pattern)
    }

    @Test fun convertedIrPlusCodesAreTurnedRound() {
        // LG power is address 04, command 08; the converted file stores it as DF 20 / EF 10
        val lg = parse(ir(sig("POWER", "NECext", "DF 20 00 00", "EF 10 00 00")), "_Converted_", "IR_Plus", "L", "LG", "TV-1.ir")
        assertEquals(IrEncoder.Target(IrProtocol.NEC, 4, 0, 0), IrEncoder.target(lg, lg.commands.getValue("POWER")))
        assertEquals(8, lg.commands.getValue("POWER").code)
        assertEquals("LG", lg.brand)
        assertEquals(listOf("TV", "SMART_TV"), lg.categories)
        val samsung = parse(ir(sig("POWER", "NECext", "E0 E0 00 00", "BF 40 00 00")), "_Converted_", "IR_Plus", "S", "SAMSUNG", "AA59-00382A.ir")
        assertEquals("Samsung", samsung.brand)
        assertEquals(listOf("TV", "SMART_TV"), samsung.categories)
        assertArrayEquals(Encoders.samsung(7, 2).pattern, IrEncoder.encode(samsung, samsung.commands.getValue("POWER")).pattern)
    }

    @Test fun wronglyLabelledCsvConversionIsIgnored() {
        val text = ir(sig("VOL+", "NECext", "80 00 00 00", "20 00 00 00"))
        assertNull(FlipperIrParser.parse(text, listOf("_Converted_", "CSV", "B", "Bell", "Satellite", "128_0.ir")))
    }

    @Test fun rc5xKeepsTheSeventhBit() {
        val p = parse(ir(sig("Menu", "RC5X", "00 00 00 00", "12 00 00 00")), "TVs", "Philips", "x.ir")
        assertEquals(64 + 18, p.commands.getValue("MENU").code)
    }

    @Test fun missingSeparatorDoesNotLoseSignals() {
        val text = "name: Power\ntype: parsed\nprotocol: NEC\naddress: 04 00 00 00\ncommand: 08 00 00 00\n" +
            "name: Mute\ntype: parsed\nprotocol: NEC\naddress: 04 00 00 00\ncommand: 09 00 00 00\n"
        assertEquals(setOf("POWER", "MUTE"), parse(text, "TVs", "LG", "a.ir").commands.keys)
    }

    @Test fun playAndPauseAreBothKept() {
        val p = parse(
            ir(
                sig("Play", "NEC", "04 00 00 00", "01 00 00 00"), sig("Pause", "NEC", "04 00 00 00", "02 00 00 00"),
                sig("Exit", "NEC", "04 00 00 00", "03 00 00 00"),
            ),
            "DVD_Players", "LG", "a.ir",
        )
        assertEquals(setOf("PLAY_PAUSE", "PAUSE", "BACK"), p.commands.keys)
    }

    @Test fun singleLettersAreColoursOnlyTogether() {
        fun keys(vararg n: String) =
            parse(ir(*n.mapIndexed { i, s -> sig(s, "NEC", "04 00 00 00", "0$i 00 00 00") }.toTypedArray()), "TVs", "LG", "a.ir").commands.keys
        assertEquals(setOf("RED", "GREEN", "BLUE", "YELLOW"), keys("R", "G", "B", "Y"))
        assertEquals(setOf("A", "B", "C", "D"), keys("A", "B", "C", "D"))
    }

    @Test fun folderDecidesTheDeviceType() {
        assertEquals(listOf("AIR_CONDITIONER"), Categories.forFolder("ACs"))
        assertEquals(listOf("INTERACTIVE_DISPLAY"), Categories.forFolder("Touchscreen_Displays"))
        assertEquals(listOf("VACUUM"), Categories.forFolder("Vacuum_Cleaners"))
        assertNull(Categories.forFolder("Miscellaneous"))
        assertEquals(listOf("AIR_CONDITIONER"), Categories.forText("Air Conditioner"))
        assertEquals(listOf("SET_TOP_BOX"), Categories.forText("Satellite Receiver"))
        assertEquals(listOf("PROJECTOR"), Categories.forText("XG-E1200U_LCD_PROJECTOR"))
        assertEquals(listOf("TV", "SMART_TV"), Categories.forText("TV-LCD-022"))
        assertNull(Categories.forText("RC-843"))
    }

    @Test fun everyCategoryRuleUsesAKnownName() {
        val used = listOf("ACs", "TVs", "Fans", "Heaters", "LED_Lighting", "Cameras", "Speakers").flatMap { Categories.forFolder(it).orEmpty() }
        assertTrue(Categories.ALL.containsAll(used))
        assertEquals(Categories.ALL.size, Categories.ALL.toSet().size)
    }

    // ---------------------------------------------------------------- irdb
    private fun csv(vararg rows: String) = "functionname,protocol,device,subdevice,function\n" + rows.joinToString("\n")

    private fun irdb(text: String, vararg parts: String) =
        IrdbCsvParser.parse(text, listOf("codes") + parts) ?: throw AssertionError("nothing parsed")

    @Test fun irdbSubdeviceBecomesPartOfTheAddress() {
        val plain = irdb(csv("POWER,NEC1,4,-1,8", "Guide,NEC,4,251,7", "My Weird Key,NEC2,4,-1,9"), "LG", "TV", "4,-1.csv")
        assertEquals(IrProtocol.NEC, plain.protocol)
        assertEquals(setOf("POWER", "GUIDE", "MY_WEIRD_KEY"), plain.commands.keys)
        val ext = irdb(csv("POWER,NEC1,4,5,8"), "LG", "TV", "4,5.csv")
        assertEquals(IrProtocol.NEC_EXT, ext.protocol)
        assertEquals(4 or (5 shl 8), ext.address)
        assertNotEquals(plain.id, ext.id)
    }

    @Test fun irdbSamsungAndPanasonicAreSupported() {
        val s = irdb(csv("POWER,NECx2,7,7,2"), "Samsung", "TV", "7,7.csv")
        assertArrayEquals(Encoders.samsung(7, 2).pattern, IrEncoder.encode(s, s.commands.getValue("POWER")).pattern)
        val p = irdb(csv("VOLUME +,Panasonic,128,0,32"), "Bell", "Satellite", "128,0.csv")
        assertEquals(listOf("SET_TOP_BOX"), p.categories)
        assertArrayEquals(Encoders.panasonic(0x008, 32).pattern, IrEncoder.encode(p, p.commands.getValue("VOLUME_UP")).pattern)
    }

    @Test fun irdbRcaBitOrder() {
        // RCA power is F 2A when written MSB first; Flipper writes the same code as 0F 54
        val a = irdb(csv("POWER,RCA,15,42,42"), "RCA", "TV", "15,-1.csv")
        val b = parse(ir(sig("Power", "RCA", "0F 00 00 00", "54 00 00 00")), "TVs", "RCA", "x.ir")
        assertArrayEquals(
            IrEncoder.encode(a, a.commands.getValue("POWER")).pattern, IrEncoder.encode(b, b.commands.getValue("POWER")).pattern,
        )
    }

    // ---------------------------------------------------------------- names
    @Test fun buttonNames() {
        val want = mapOf(
            "Vol+" to "VOLUME_UP", "Vol-" to "VOLUME_DOWN", "Volume +" to "VOLUME_UP", "Volume Down" to "VOLUME_DOWN", "Vol_dn" to "VOLUME_DOWN",
            "CH+" to "CHANNEL_UP", "Channel -" to "CHANNEL_DOWN", "Arrow Up" to "UP", "Audio Mute" to "MUTE", "Standby" to "POWER",
            "Num5" to "NUM_5", "7" to "NUM_7", "ON/OFF" to "POWER", "Off" to "POWER_OFF", "TEMP-" to "TEMP_DOWN", "TEMP+" to "TEMP_UP",
            "Fan_up" to "SPEED_UP", "Oscillate" to "SWING", "Smart Hub" to "SMART_HUB", "HDMI 2" to "HDMI_2", "Cool_23" to "COOL_23",
            "2abc" to "NUM_2", "9wxyz" to "NUM_9", "1./" to "NUM_1", "B" to "B", "Unknowns" to "UNKNOWNS",
        )
        for ((raw, key) in want) assertEquals(raw, key, KeyNames.normalize(raw))
        assertNull(KeyNames.normalize("***"))
        assertNull(KeyNames.normalize("Unknown"))
        assertNull(KeyNames.normalize("Unknown 12"))
    }

    @Test fun brandSpelling() {
        assertEquals("Samsung", Brands.canonical("SAMSUNG"))
        assertEquals("LG", Brands.canonical("lg"))
        assertEquals("Harman Kardon", Brands.canonical("HARMAN KARDON"))
        assertEquals("NAD", Brands.canonical("NAD"))
        assertEquals("Black and Decker", Brands.canonical("Black_and_Decker"))
        assertEquals("LE40R87", Brands.stripFrom("Samsung LE40R87", "Samsung"))
        assertEquals("LGX 5", Brands.stripFrom("LGX 5", "LG"))
        assertEquals("LG", Brands.stripFrom("LG", "LG"))
    }

    // ---------------------------------------------------------------- containers
    private val one = """{"id":"a","brand":"X","categories":["TV"],"protocol":"NEC","address":4,"commands":{"VOLUME_UP":{"code":2,"frequency":null,"raw":null}}}"""

    @Test fun parsesEveryContainerFormat() {
        assertEquals(1, ProfileJson.parse("""{"schema":1,"profiles":[$one]}""").profiles.size)
        assertEquals(1, ProfileJson.parse("""{"schema":1,"remotes":[],"userProfiles":[$one]}""").profiles.size) // backup of v1.2
        assertEquals(1, ProfileJson.parse("[$one]").profiles.size)
        assertEquals(1, ProfileJson.parse(one).profiles.size)
        val bad = ProfileJson.parse("""{"profiles":[$one,{"id":"broken"}]}""")
        assertEquals(1, bad.profiles.size)
        assertEquals(1, bad.skipped)
        assertThrows(IllegalArgumentException::class.java) { ProfileJson.parse("""{"hello":1}""") }
    }

    @Test fun bundleLineRoundTrip() {
        val p = parse(
            ir(sig("Power", "NEC", "04 00 00 00", "08 00 00 00"), sig("Mute", "Samsung32", "07 00 00 00", "0F 00 00 00")),
            "TVs", "LG", "A\t42.ir",
        )
        val row = ProfileBundle.parseLine(ProfileBundle.line(p))
        assertNotNull(row)
        row?.let { assertEquals(p.copy(model = p.model.replace('\t', ' ')), ProfileBundle.toProfile(it, p.source, p.license)) }
        assertNull(ProfileBundle.parseLine("broken\tline"))
        val h = ProfileBundle.parseHeader(ProfileBundle.header("abc", 12))
        assertEquals("abc", h?.signature)
        assertEquals(12, h?.count)
        assertNull(ProfileBundle.parseHeader("{"))
    }
}
