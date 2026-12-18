package com.smartir.remote

import com.smartir.remote.data.model.CommandDef
import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.domain.AcStates
import com.smartir.remote.domain.BuildError
import com.smartir.remote.domain.Cmd
import com.smartir.remote.domain.CustomProfileBuilder
import com.smartir.remote.ir.IrEncoder
import com.smartir.remote.ir.IrProtocol
import com.smartir.remote.scan.ScanPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanPlannerTest {
    private val tests = listOf(Cmd.VOLUME_UP, Cmd.MUTE, Cmd.POWER)

    private fun prof(id: String, brand: String, address: Int, vararg keys: String, category: String = "TV") = IrProfile(
        id, brand, categories = listOf(category), protocol = IrProtocol.NEC, address = address,
        commands = keys.withIndex().associate { (i, k) -> k to CommandDef(code = i + 1) },
    )

    private fun plan(
        l: List<IrProfile>, cmd: String = Cmd.VOLUME_UP, brand: String = "", power: Boolean = false,
        own: String = "TV", cats: Set<String> = setOf("TV"),
    ) = ScanPlanner.build(l, own, cats, tests, cmd, brand, power)

    @Test fun dangerousCommandsAreRefused() {
        for (c in listOf("POWER", "FACTORY_RESET", "SERVICE_MENU")) {
            assertThrows(IllegalArgumentException::class.java) { plan(emptyList(), c) }
        }
        assertThrows(IllegalArgumentException::class.java) { plan(emptyList(), "FACTORY_RESET", power = true) }
        assertEquals(1, plan(listOf(prof("a", "A", 1, "POWER")), "POWER", power = true).size)
    }

    @Test fun autoUsesTheFirstAvailableSafeButton() {
        val l = listOf(prof("a", "A", 1, "VOLUME_UP", "MUTE"), prof("b", "B", 2, "MUTE"), prof("c", "C", 3, "POWER"))
        assertEquals(mapOf("a" to "VOLUME_UP", "b" to "MUTE"), plan(l, Cmd.AUTO).associate { it.profileId to it.command })
        assertEquals(3, plan(l, Cmd.AUTO, power = true).size)
    }

    @Test fun equalSignalsAreTestedOnceAndCommonOnesFirst() {
        val l = listOf(
            prof("a1", "Aaa", 9, "VOLUME_UP"),
            prof("z1", "Zzz", 5, "VOLUME_UP"), prof("z2", "Yyy", 5, "VOLUME_UP", "MUTE"), prof("z3", "Xxx", 5, "VOLUME_UP"),
        )
        val t = plan(l)
        assertEquals(2, t.size)
        assertEquals(3, t[0].profileCount)
        assertEquals("z2", t[0].profileId) // the fullest remote represents the signal
        assertEquals("a1", t[1].profileId)
    }

    @Test fun usableRemoteRepresentsTheSignal() {
        val extras = (1..30).map { "EXTRA_$it" }.toTypedArray()
        val l = listOf(
            prof("many", "Aaa", 5, "VOLUME_UP", *extras),
            prof("good", "Bbb", 5, "VOLUME_UP", "VOLUME_DOWN", "MUTE", "POWER", "UP", "DOWN", "LEFT", "RIGHT", "OK"),
        )
        assertEquals("good", plan(l).single().profileId)
    }

    @Test fun popularBrandComesBeforeUnknownOne() {
        val t = plan(listOf(prof("a", "Aaa", 1, "VOLUME_UP"), prof("s", "Samsung", 2, "VOLUME_UP")))
        assertEquals(listOf("s", "a"), t.map { it.profileId })
    }

    @Test fun ownCategoryBeforeRelatedAndBrandFilter() {
        val l = listOf(
            prof("tv", "Samsung", 1, "VOLUME_UP"), prof("d", "Promethean", 2, "VOLUME_UP", category = "INTERACTIVE_DISPLAY"),
        )
        val both = plan(l, own = "INTERACTIVE_DISPLAY", cats = setOf("INTERACTIVE_DISPLAY", "TV"))
        assertEquals(listOf("d", "tv"), both.map { it.profileId })
        assertEquals(listOf("d"), plan(l, own = "INTERACTIVE_DISPLAY", cats = setOf("INTERACTIVE_DISPLAY")).map { it.profileId })
        assertEquals(listOf("tv"), plan(l, brand = "samsung").map { it.profileId })
        assertTrue(plan(l, brand = "sony").isEmpty())
    }

    @Test fun invalidProfileIsLeftOut() {
        val bad = prof("b", "B", 999, "VOLUME_UP") // NEC addresses end at 255
        assertNotNull(IrEncoder.validate(bad))
        assertTrue(plan(listOf(bad)).isEmpty())
    }

    @Test fun testCommandsNeverContainReset() {
        assertTrue(Cmd.isDangerous("POWER_OFF"))
        assertTrue(Cmd.isDangerous("FACTORY_RESET"))
        assertFalse(Cmd.isPower("FACTORY_RESET"))
    }

    // ---------------------------------------------------------------- custom remotes
    private val b = CustomProfileBuilder

    @Test fun parsesDecimalAndHex() {
        assertEquals(31, b.parseNumber("0x1F"))
        assertEquals(12, b.parseNumber(" 12 "))
        assertNull(b.parseNumber("zz"))
        assertNull(b.parseNumber(""))
    }

    @Test fun buildsValidNecProfileAndNormalizesKeys() {
        val p = b.build(
            "c1", "Classroom", "StudyMax", "INTERACTIVE_DISPLAY", IrProtocol.NEC, "0x04", "", 12,
            listOf("Vol+" to "2", "Power" to "0x08", "Mute" to ""),
        ).profile
        assertEquals(setOf("VOLUME_UP", "POWER"), p?.commands?.keys) // empty code skipped, names normalized
        assertEquals(4, p?.address)
        assertEquals(listOf("INTERACTIVE_DISPLAY"), p?.categories)
    }

    @Test fun reportsErrors() {
        fun error(address: String, code: String) =
            b.build("i", "n", "b", "TV", IrProtocol.NEC, address, "", 12, listOf("OK" to code)).error
        assertEquals(BuildError.ADDRESS, error("x", "1"))
        assertEquals(BuildError.NO_BUTTONS, error("1", ""))
        assertEquals(BuildError.BAD_CODE, error("1", "abc"))
        assertEquals(BuildError.INVALID, error("1", "300"))
    }

    @Test fun sonyBitsAreKept() {
        assertEquals(12, b.build("s", "n", "b", "TV", IrProtocol.SONY_SIRC, "1", "", 12, listOf("OK" to "101")).profile?.bits)
    }

    // ---------------------------------------------------------------- air conditioner states
    @Test fun stateButtonsBecomeATemperatureControl() {
        val s = AcStates.from(setOf("COOL_18", "COOL_23", "COOL_24", "HEAT_25", "POWER_OFF", "MODE"))
        assertEquals(listOf("COOL"), s?.modes)
        val full = AcStates.from(setOf("COOL_18", "COOL_23", "HEAT_25", "HEAT_26", "DRY_5"))
        assertEquals(listOf("COOL", "HEAT"), full?.modes)
        assertEquals(listOf(18, 23), full?.temperatures("COOL"))
        assertEquals("HEAT_26", full?.key("HEAT", 26))
        assertEquals(23, full?.nearest("COOL", 30))
        assertNull(AcStates.from(setOf("TEMP_UP", "COOL_23")))
    }
}
