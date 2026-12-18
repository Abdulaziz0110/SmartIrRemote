package com.smartir.remote.domain

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ConnectedTv
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.SettingsInputHdmi
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WindPower
import androidx.compose.ui.graphics.vector.ImageVector
import com.smartir.remote.R

private val SCREEN_TESTS = listOf(Cmd.VOLUME_UP, Cmd.MUTE, Cmd.MENU, Cmd.CHANNEL_UP, Cmd.SOURCE, Cmd.HOME, Cmd.UP)

enum class DeviceCategory(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    /** Buttons for the auto scan in order of preference: visible effect, easy to undo. */
    val testCommands: List<String>,
    val recommendedDelayMs: Long = 400,
    /** every signal carries the whole state of the device */
    val stateful: Boolean = false,
    /** switching on and off is harmless here and the only button many of these remotes share */
    val powerByDefault: Boolean = false,
    val related: List<String> = emptyList(),
    val checkCommands: List<String> = Cmd.CHECK_DEFAULT,
) {
    TV(R.string.cat_tv, Icons.Filled.Tv, SCREEN_TESTS),
    SMART_TV(R.string.cat_smart_tv, Icons.Filled.ConnectedTv, SCREEN_TESTS, related = listOf("TV")),
    AIR_CONDITIONER(
        R.string.cat_ac, Icons.Filled.AcUnit,
        listOf(Cmd.TEMP_UP, Cmd.TEMP_DOWN, "COOL_23", "COOL_24", "COOL_LO", "COOL", "COOL_HI", Cmd.FAN_SPEED, Cmd.MODE, Cmd.SWING, "POWER_ON", Cmd.POWER, "POWER_OFF"),
        recommendedDelayMs = 1500, stateful = true, powerByDefault = true,
        checkCommands = listOf(Cmd.TEMP_UP, Cmd.TEMP_DOWN, Cmd.MODE, Cmd.FAN_SPEED, Cmd.SWING, Cmd.POWER, "POWER_ON", "POWER_OFF"),
    ),
    SET_TOP_BOX(R.string.cat_stb, Icons.Filled.SettingsInputAntenna, listOf(Cmd.MENU, Cmd.CHANNEL_UP, Cmd.VOLUME_UP, Cmd.HOME, Cmd.OK, Cmd.UP), 600),
    TV_BOX(R.string.cat_tv_box, Icons.Filled.SettingsInputHdmi, listOf(Cmd.HOME, Cmd.MENU, Cmd.VOLUME_UP, Cmd.OK, Cmd.UP), 600),
    PROJECTOR(R.string.cat_projector, Icons.Filled.Theaters, listOf(Cmd.MENU, Cmd.VOLUME_UP, Cmd.MUTE, Cmd.SOURCE, Cmd.UP), 800),
    INTERACTIVE_DISPLAY(R.string.cat_display, Icons.Filled.Draw, SCREEN_TESTS, 600, related = listOf("TV")),
    AUDIO(R.string.cat_audio, Icons.Filled.Speaker, listOf(Cmd.VOLUME_UP, Cmd.MUTE, Cmd.SOURCE, "PLAY_PAUSE"), 500),
    DVD(R.string.cat_dvd, Icons.Filled.Album, listOf("EJECT", Cmd.MENU, "PLAY_PAUSE", Cmd.OK, Cmd.UP), 1000),
    FAN(
        R.string.cat_fan, Icons.Filled.WindPower, listOf(Cmd.SPEED_UP, Cmd.FAN_SPEED, Cmd.SWING, Cmd.MODE, "POWER_ON", Cmd.POWER), 800,
        powerByDefault = true, checkCommands = listOf(Cmd.POWER, Cmd.SPEED_UP, Cmd.SPEED_DOWN, Cmd.FAN_SPEED, Cmd.SWING, Cmd.MODE, "TIMER"),
    ),
    LED_CONTROLLER(
        R.string.cat_led, Icons.Filled.Lightbulb, listOf("RED", Cmd.BRIGHTNESS_UP, Cmd.BRIGHTNESS_DOWN, "POWER_ON", Cmd.POWER, Cmd.MODE), 400,
        powerByDefault = true, checkCommands = listOf("POWER_ON", "POWER_OFF", Cmd.POWER, Cmd.BRIGHTNESS_UP, Cmd.BRIGHTNESS_DOWN, "RED", "GREEN", "BLUE", "WHITE"),
    ),
    HEATER(
        R.string.cat_heater, Icons.Filled.LocalFireDepartment, listOf(Cmd.TEMP_UP, Cmd.TEMP_DOWN, Cmd.MODE, Cmd.SWING, "POWER_ON", Cmd.POWER), 800,
        powerByDefault = true, checkCommands = listOf(Cmd.POWER, Cmd.TEMP_UP, Cmd.TEMP_DOWN, Cmd.MODE, Cmd.SWING, "TIMER"),
    ),
    AIR_CARE(
        R.string.cat_air_care, Icons.Filled.Air, listOf(Cmd.SPEED_UP, Cmd.FAN_SPEED, "AUTO", Cmd.MODE, Cmd.SWING, "POWER_ON", Cmd.POWER), 800,
        powerByDefault = true, checkCommands = listOf(Cmd.POWER, Cmd.SPEED_UP, Cmd.SPEED_DOWN, Cmd.FAN_SPEED, Cmd.MODE, Cmd.SWING, "TIMER"),
    ),
    VACUUM(
        R.string.cat_vacuum, Icons.Filled.CleaningServices, listOf(Cmd.HOME, "START_STOP", "CLEAN", "AUTO", Cmd.LEFT, "POWER_ON", Cmd.POWER), 1000,
        powerByDefault = true, checkCommands = listOf(Cmd.POWER, "START_STOP", "CLEAN", Cmd.HOME, Cmd.UP, Cmd.DOWN, Cmd.LEFT, Cmd.RIGHT),
    ),
    CAMERA_DVR(R.string.cat_camera, Icons.Filled.Videocam, listOf(Cmd.MENU, Cmd.OK, "SHUTTER"), 1000),
    OTHER(R.string.cat_other, Icons.Filled.SettingsRemote, listOf(Cmd.VOLUME_UP, Cmd.MENU, Cmd.MUTE, Cmd.OK, Cmd.UP), 600);

    /** Category names whose profiles may be tested for this category. */
    fun scanCategories(includeRelated: Boolean): Set<String> =
        buildSet { add(name); if (includeRelated) addAll(related) }

    companion object {
        /** Smart TVs use the same codes as other TVs, so new remotes have one card for both. */
        val CHOICES: List<DeviceCategory> = entries.filter { it != SMART_TV }

        fun of(name: String?): DeviceCategory = entries.firstOrNull { it.name == name } ?: OTHER
    }
}

enum class CompatStatus(@StringRes val labelRes: Int) {
    FULL(R.string.status_full), PARTIAL(R.string.status_partial), UNVERIFIED(R.string.status_unverified);

    companion object {
        fun compute(available: Int, works: Int): CompatStatus = when {
            available == 0 || works == 0 -> UNVERIFIED
            works >= available -> FULL
            else -> PARTIAL
        }
    }
}
