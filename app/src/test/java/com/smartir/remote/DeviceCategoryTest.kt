package com.smartir.remote

import com.smartir.remote.data.db.MacroEntity
import com.smartir.remote.data.db.RemoteEntity
import com.smartir.remote.data.db.toEntity
import com.smartir.remote.data.AppJson
import com.smartir.remote.data.model.CommandDef
import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.data.repo.BackupFile
import com.smartir.remote.domain.Categories
import com.smartir.remote.domain.Cmd
import com.smartir.remote.domain.CompatStatus
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ir.IrProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCategoryTest {
    @Test fun appAndDatabaseUseTheSameCategoryNames() {
        assertEquals(Categories.ALL.toSet(), DeviceCategory.entries.map { it.name }.toSet())
        for (c in DeviceCategory.entries) assertTrue(c.name, Categories.ALL.containsAll(c.related))
    }

    @Test fun scansNeverUseIrreversibleButtons() {
        for (c in DeviceCategory.entries) for (cmd in c.testCommands) {
            assertTrue("$c $cmd", !Cmd.isDangerous(cmd) || Cmd.isPower(cmd))
        }
        // devices that must not be switched off and on quickly
        for (c in listOf(DeviceCategory.PROJECTOR, DeviceCategory.TV, DeviceCategory.SMART_TV)) {
            assertFalse(c.powerByDefault)
            assertTrue(c.testCommands.none { Cmd.isPower(it) })
        }
    }

    @Test fun unknownCategoryFallsBack() {
        assertEquals(DeviceCategory.OTHER, DeviceCategory.of("SOMETHING_NEW"))
        assertEquals(DeviceCategory.OTHER, DeviceCategory.of(null))
    }

    @Test fun compatStatus() {
        assertEquals(CompatStatus.FULL, CompatStatus.compute(10, 10))
        assertEquals(CompatStatus.PARTIAL, CompatStatus.compute(10, 6))
        assertEquals(CompatStatus.UNVERIFIED, CompatStatus.compute(10, 0))
        assertEquals(CompatStatus.UNVERIFIED, CompatStatus.compute(0, 0))
    }

    @Test fun backupOfVersion12CanBeRead() {
        val old = """
            {"schema": 1, "remotes": [{"id": 3, "name": "Zal", "category": "TV", "brand": "LG", "model": "", "protocol": "NEC",
            "profileId": "lg_tv_nec_04", "status": "FULL", "verified": "MUTE", "hidden": "", "overrides": "{}", "favorite": true,
            "lastUsed": 5, "createdAt": 1760000000000}], "userProfiles": [{"id": "lg_tv_nec_04", "brand": "LG", "model": "",
            "categories": ["TV"], "protocol": "NEC", "address": 4, "subAddress": 0, "bits": 0,
            "commands": {"MUTE": {"code": 9, "frequency": null, "raw": null}}, "source": "", "license": "", "notes": ""}]}
        """.trimIndent()
        val b = AppJson.decodeFromString(BackupFile.serializer(), old)
        assertEquals("Zal", b.remotes[0].name)
        assertEquals(9, b.userProfiles[0].commands.getValue("MUTE").code)
        assertTrue(b.macros.isEmpty())
    }

    @Test fun backupKeepsMacrosAndOverrides() {
        val r = RemoteEntity(
            id = 7, name = "A", category = "TV", brand = "B", model = "", protocol = "NEC", profileId = "p", status = "PARTIAL",
            overrides = RemoteEntity.encodeOverrides(mapOf("MUTE" to "other")), createdAt = 1,
        )
        val m = MacroEntity(remoteId = 7, name = "Kino", steps = "POWER,SOURCE", delayMs = 800)
        val text = AppJson.encodeToString(BackupFile.serializer(), BackupFile(remotes = listOf(r), macros = listOf(m)))
        val b = AppJson.decodeFromString(BackupFile.serializer(), text)
        assertEquals(r, b.remotes[0])
        assertEquals(m, b.macros[0])
        assertEquals(mapOf("MUTE" to "other"), b.remotes[0].overrideMap())
    }

    @Test fun profileRowRoundTrip() {
        val p = IrProfile(
            "x", "LG", "M1", listOf("TV", "SMART_TV"), IrProtocol.NEC, address = 4,
            commands = mapOf("MUTE" to CommandDef(code = 9), "INFO" to CommandDef(code = 1, protocol = IrProtocol.SAMSUNG, address = 7)),
        )
        assertEquals(p, p.toEntity(isUser = false).toModel())
        assertEquals(null, p.toEntity(isUser = false).copy(protocol = "FROM_THE_FUTURE").toModel())
    }
}
