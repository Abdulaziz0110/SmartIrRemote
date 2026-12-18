package com.smartir.remote.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Input
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Eject
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.smartir.remote.R
import com.smartir.remote.domain.Cmd

private val LABELS: Map<String, Int> = mapOf(
    Cmd.AUTO to R.string.key_auto,
    Cmd.POWER to R.string.key_power, "POWER_ON" to R.string.key_on, "POWER_OFF" to R.string.key_off,
    Cmd.VOLUME_UP to R.string.key_vol_up, Cmd.VOLUME_DOWN to R.string.key_vol_down, Cmd.MUTE to R.string.key_mute,
    Cmd.CHANNEL_UP to R.string.key_ch_up, Cmd.CHANNEL_DOWN to R.string.key_ch_down,
    Cmd.HOME to R.string.key_home, Cmd.MENU to R.string.key_menu, Cmd.BACK to R.string.key_back, "EXIT" to R.string.key_exit,
    Cmd.UP to R.string.key_up, Cmd.DOWN to R.string.key_down, Cmd.LEFT to R.string.key_left, Cmd.RIGHT to R.string.key_right,
    Cmd.SOURCE to R.string.key_source, Cmd.SETTINGS to R.string.key_settings,
    Cmd.TEMP_UP to R.string.key_temp_up, Cmd.TEMP_DOWN to R.string.key_temp_down, Cmd.MODE to R.string.key_mode,
    Cmd.FAN_SPEED to R.string.key_fan, Cmd.SWING to R.string.key_swing,
    Cmd.SPEED_UP to R.string.key_speed_up, Cmd.SPEED_DOWN to R.string.key_speed_down,
    Cmd.BRIGHTNESS_UP to R.string.key_bright_up, Cmd.BRIGHTNESS_DOWN to R.string.key_bright_down,
    "PLAY_PAUSE" to R.string.key_play, "PAUSE" to R.string.key_pause, "STOP" to R.string.key_stop,
    "REWIND" to R.string.key_rewind, "FORWARD" to R.string.key_forward,
    "PREV_TRACK" to R.string.key_prev, "NEXT_TRACK" to R.string.key_next, "RECORD" to R.string.key_record, "EJECT" to R.string.key_eject,
    "INFO" to R.string.key_info, "GUIDE" to R.string.key_guide, "SLEEP" to R.string.key_sleep, "TIMER" to R.string.key_timer,
    "LAST" to R.string.key_last, "SUBTITLE" to R.string.key_subtitle, "TEXT" to R.string.key_text, "FAV" to R.string.key_fav,
    "ASPECT" to R.string.key_aspect, "PICTURE" to R.string.key_picture, "SOUND" to R.string.key_sound, "APPS" to R.string.key_apps,
    "CH_LIST" to R.string.key_ch_list, "TURBO" to R.string.key_turbo, "ECO" to R.string.key_eco,
    "RED" to R.string.key_red, "GREEN" to R.string.key_green, "YELLOW" to R.string.key_yellow, "BLUE" to R.string.key_blue,
    "WHITE" to R.string.key_white, "COOL" to R.string.key_cool, "HEAT" to R.string.key_heat, "DRY" to R.string.key_dry,
    "FAN" to R.string.key_fan, "CLEAN" to R.string.key_clean, "START_STOP" to R.string.key_start_stop,
)

private val STATE = Regex("^(COOL|HEAT|DRY|FAN|AUTO)_([0-9]{2}|LO|HI)$")

@Composable
fun keyLabel(k: String): String {
    LABELS[k]?.let { return stringResource(it) }
    // air conditioner states such as COOL_23
    val m = STATE.matchEntire(k) ?: return Cmd.label(k)
    val mode = LABELS[m.groupValues[1]]?.let { stringResource(it) } ?: Cmd.label(m.groupValues[1])
    val value = when (m.groupValues[2]) { "LO" -> "min"; "HI" -> "max"; else -> m.groupValues[2] + "°" }
    return "$mode $value"
}

/** Buttons that are recognised faster by a symbol than by a word. */
val KEY_ICONS: Map<String, ImageVector> = mapOf(
    Cmd.POWER to Icons.Filled.PowerSettingsNew,
    Cmd.VOLUME_UP to Icons.AutoMirrored.Filled.VolumeUp, Cmd.VOLUME_DOWN to Icons.AutoMirrored.Filled.VolumeDown,
    Cmd.MUTE to Icons.AutoMirrored.Filled.VolumeOff,
    Cmd.UP to Icons.Filled.KeyboardArrowUp, Cmd.DOWN to Icons.Filled.KeyboardArrowDown,
    Cmd.LEFT to Icons.AutoMirrored.Filled.KeyboardArrowLeft, Cmd.RIGHT to Icons.AutoMirrored.Filled.KeyboardArrowRight,
    Cmd.HOME to Icons.Filled.Home, Cmd.MENU to Icons.Filled.Menu, Cmd.BACK to Icons.AutoMirrored.Filled.ArrowBack,
    Cmd.SOURCE to Icons.AutoMirrored.Filled.Input, Cmd.SETTINGS to Icons.Filled.Settings, "INFO" to Icons.Filled.Info,
    "PLAY_PAUSE" to Icons.Filled.PlayArrow, "STOP" to Icons.Filled.Stop, "REWIND" to Icons.Filled.FastRewind,
    "FORWARD" to Icons.Filled.FastForward, "PREV_TRACK" to Icons.Filled.SkipPrevious, "NEXT_TRACK" to Icons.Filled.SkipNext,
    "RECORD" to Icons.Filled.FiberManualRecord, "EJECT" to Icons.Filled.Eject,
)

/** Colour keys of TV remotes and of LED controllers. */
val KEY_COLORS: Map<String, Color> = mapOf(
    "RED" to Color(0xFFD32F2F), "GREEN" to Color(0xFF2E7D32), "YELLOW" to Color(0xFFFBC02D), "BLUE" to Color(0xFF1565C0),
    "WHITE" to Color(0xFFFAFAFA), "ORANGE" to Color(0xFFEF6C00), "PINK" to Color(0xFFEC407A), "PURPLE" to Color(0xFF7B1FA2),
    "CYAN" to Color(0xFF00ACC1), "MAGENTA" to Color(0xFFC2185B), "WARM_WHITE" to Color(0xFFFFE0B2), "LIGHT_BLUE" to Color(0xFF4FC3F7),
    "LIGHT_GREEN" to Color(0xFF8BC34A), "DARK_BLUE" to Color(0xFF0D47A1),
)
