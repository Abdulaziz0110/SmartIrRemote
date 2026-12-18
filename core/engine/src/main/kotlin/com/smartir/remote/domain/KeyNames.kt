package com.smartir.remote.domain

/** Maps the button names found in public databases to the standard names used by the app. */
object KeyNames {
    private val MAP: Map<String, String> = buildMap {
        fun map(key: String, vararg names: String) { for (n in names) this[n] = key }
        map("POWER", "POWER", "PWR", "POWER_TOGGLE", "PWR_TOGGLE", "STANDBY", "ON_OFF", "ONOFF", "OFF_ON", "POWER_ON_OFF", "POWERONOFF", "ON_STANDBY", "POWER_STANDBY", "STBY")
        map("POWER_ON", "POWER_ON", "ON", "PWR_ON", "POWERON")
        map("POWER_OFF", "POWER_OFF", "OFF", "PWR_OFF", "POWEROFF")
        map("MUTE", "MUTE", "AUDIO_MUTE", "VOLUME_MUTE", "VOL_MUTE", "SOUND_MUTE", "MUTE_TOGGLE", "MUTING")
        map("VOLUME_UP", "VOLUP", "LOUDER")
        map("VOLUME_DOWN", "VOLDOWN", "VOLDN", "QUIETER")
        map("MENU", "MENU", "MAIN_MENU", "TV_MENU", "OSD", "MENU_OSD", "ON_SCREEN_MENU")
        map("HOME", "HOME", "HOME_MENU", "SMART_HOME")
        map("BACK", "BACK", "RETURN", "BACK_RETURN", "RETURN_BACK")
        map("EXIT", "EXIT", "ESC", "CANCEL")
        map("OK", "OK", "ENTER", "SELECT", "SEL", "CENTER", "CENTRE", "OK_SELECT", "OK_ENTER", "ENTER_OK")
        map("UP", "UP", "UP_ARROW")
        map("DOWN", "DOWN", "DN", "DN_ARROW", "DOWN_ARROW")
        map("LEFT", "LEFT", "LEFT_ARROW", "LT_ARROW")
        map("RIGHT", "RIGHT", "RIGHT_ARROW", "RT_ARROW")
        map("SOURCE", "SOURCE", "SOURCES", "INPUT", "INPUTS", "TV_INPUT", "AV", "TV_AV", "AV_TV", "INPUT_SELECT", "INPUT_SOURCE", "SOURCE_SELECT", "TV_VIDEO", "EXT", "NEXT_INPUT")
        map("SETTINGS", "SETTINGS", "SETTING", "SETUP", "OPTION", "OPTIONS", "TOOLS")
        map("FAN_SPEED", "FAN", "FAN_SPEED", "SPEED", "FANSPEED", "WIND_SPEED", "WIND", "AIR_FLOW", "AIRFLOW")
        map("SWING", "SWING", "OSC", "OSCILLATE", "OSCILLATION", "ROTATE", "ROTATION", "SWING_MODE", "VANE", "LOUVER")
        map("MODE", "MODE", "MODES", "FUNCTION")
        map("SPEED_UP", "FASTER")
        map("SPEED_DOWN", "SLOWER")
        map("BRIGHTNESS_UP", "BRIGHTER")
        map("BRIGHTNESS_DOWN", "DIMMER", "DARKER")
        map("PLAY_PAUSE", "PLAY_PAUSE", "PLAYPAUSE", "PLAY", "PAUSE")
        map("STOP", "STOP")
        map("REWIND", "REWIND", "REW", "RW", "FAST_REWIND", "FR", "SCAN_REV")
        map("FORWARD", "FORWARD", "FF", "FWD", "FAST_FORWARD", "FFWD", "SCAN_FWD")
        map("NEXT_TRACK", "NEXT", "NEXT_TRACK", "SKIP_FORWARD", "SKIP_FWD", "TRACK_NEXT", "SKIP_NEXT", "SKIP_PLUS")
        map("PREV_TRACK", "PREV", "PREVIOUS", "PREV_TRACK", "SKIP_BACK", "SKIP_REV", "TRACK_PREV", "SKIP_PREV", "SKIP_MINUS")
        map("INFO", "INFO", "DISPLAY", "DISP", "INFORMATION")
        map("GUIDE", "GUIDE", "EPG")
        map("LAST", "LAST", "RECALL", "PREV_CH", "PREV_CHANNEL", "FLASHBACK", "JUMP", "LAST_CHANNEL")
        map("SUBTITLE", "SUBTITLE", "SUBTITLES", "SUB", "SUB_TITLE", "CC", "CAPTION")
        map("TEXT", "TEXT", "TELETEXT", "TTX", "TXT")
        map("FAV", "FAV", "FAVORITE", "FAVORITES", "FAVOURITE", "FAV_CH")
        map("SLEEP", "SLEEP", "SLEEP_TIMER")
        map("ASPECT", "ASPECT", "FORMAT", "ASPECT_RATIO", "SCREEN_SIZE", "WIDE", "P_SIZE", "RATIO")
        map("PICTURE", "PICTURE", "PIC", "P_MODE", "PICTURE_MODE", "PMODE")
        map("SOUND", "SOUND", "S_MODE", "SOUND_MODE", "SMODE", "AUDIO")
        map("RED", "RED", "RED_BUTTON"); map("GREEN", "GREEN", "GREEN_BUTTON")
        map("YELLOW", "YELLOW", "YELLOW_BUTTON"); map("BLUE", "BLUE", "BLUE_BUTTON"); map("WHITE", "WHITE")
        map("APPS", "APPS", "APP")
        map("SMART_HUB", "SMART", "SMART_HUB", "HUB")
        map("RECORD", "REC", "RECORD")
        map("EJECT", "EJECT", "OPEN_CLOSE", "OPEN")
        map("TURBO", "TURBO", "POWERFUL")
        map("CH_LIST", "CHANNEL_LIST", "CH_LIST", "LIST")
        map("DASH", "DASH", "ENTER_CH")
    }

    private val spaces = Regex("[\\s\\-/.]+")
    /** also "2abc" and "9wxyz" as printed on many remotes */
    private val digit = Regex("(?:NUM_?|NUMBER_?|DIGIT_?|KEY_?|BTN_?)?([0-9])_?(?:ABC|DEF|GHI|JKL|MNO|PQRS?|TUV|WXYZ?|QZ)?")
    private val nameless = Regex("(?:UNKNOWN_?[0-9]*_?)+")
    private val direction = Regex("^(VOL|VOLUME|CH|CHANNEL|CHAN|PROG|PR|TEMP|TEMPERATURE|SPEED|FAN|FAN_SPEED|BRIGHT|BRIGHTNESS|LUMINANCE)_?(PLUS|UP|INC|INCREASE|NEXT|MINUS|DOWN|DN|DEC|DECREASE|PREV|PREVIOUS)$")
    private val arrow = Regex("^(?:ARROW|CURSOR|NAV|NAVIGATION|DPAD|D_PAD|KEY|BTN|BUTTON|MENU)_?(UP|DOWN|LEFT|RIGHT)$")
    private val up = setOf("PLUS", "UP", "INC", "INCREASE", "NEXT")

    private fun prepare(name: String): String {
        var n = name.trim().uppercase()
        if (n.endsWith("-") && n.length > 1) n = n.dropLast(1) + "_MINUS"
        n = n.replace("+", "_PLUS")
        return n.replace(spaces, "_").replace(Regex("_+"), "_").trim('_')
    }

    /** The original name, only cleaned up; used when the standard name is already taken. */
    fun clean(name: String): String? =
        prepare(name).replace(Regex("[^A-Z0-9_]"), "").trim('_').take(40).ifBlank { null }

    /** Standard key name, or a cleaned-up original name. Null for captures that nobody could name. */
    fun normalize(name: String): String? {
        val n = prepare(name)
        if (nameless.matches(n)) return null
        MAP[n]?.let { return it }
        direction.matchEntire(n)?.let { m ->
            val base = when (m.groupValues[1]) {
                "VOL", "VOLUME" -> "VOLUME"
                "CH", "CHANNEL", "CHAN", "PROG", "PR" -> "CHANNEL"
                "TEMP", "TEMPERATURE" -> "TEMP"
                "SPEED", "FAN", "FAN_SPEED" -> "SPEED"
                else -> "BRIGHTNESS"
            }
            return base + if (m.groupValues[2] in up) "_UP" else "_DOWN"
        }
        arrow.matchEntire(n)?.let { return it.groupValues[1] }
        digit.matchEntire(n)?.let { return "NUM_" + it.groupValues[1] }
        return clean(name)
    }
}
