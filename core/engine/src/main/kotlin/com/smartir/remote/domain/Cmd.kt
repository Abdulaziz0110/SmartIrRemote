package com.smartir.remote.domain

object Cmd {
    const val POWER = "POWER"
    const val VOLUME_UP = "VOLUME_UP"
    const val VOLUME_DOWN = "VOLUME_DOWN"
    const val MUTE = "MUTE"
    const val CHANNEL_UP = "CHANNEL_UP"
    const val CHANNEL_DOWN = "CHANNEL_DOWN"
    const val HOME = "HOME"
    const val MENU = "MENU"
    const val BACK = "BACK"
    const val OK = "OK"
    const val UP = "UP"
    const val DOWN = "DOWN"
    const val LEFT = "LEFT"
    const val RIGHT = "RIGHT"
    const val SOURCE = "SOURCE"
    const val SETTINGS = "SETTINGS"
    const val TEMP_UP = "TEMP_UP"
    const val TEMP_DOWN = "TEMP_DOWN"
    const val MODE = "MODE"
    const val FAN_SPEED = "FAN_SPEED"
    const val SWING = "SWING"
    const val SPEED_UP = "SPEED_UP"
    const val SPEED_DOWN = "SPEED_DOWN"
    const val BRIGHTNESS_UP = "BRIGHTNESS_UP"
    const val BRIGHTNESS_DOWN = "BRIGHTNESS_DOWN"

    fun num(n: Int) = "NUM_$n"

    /** Picks the best available test button of every profile instead of one fixed button. */
    const val AUTO = "AUTO"

    private val POWER_KEYS = setOf(POWER, "POWER_ON", "POWER_OFF")

    fun isPower(key: String) = key.uppercase() in POWER_KEYS

    /** Never sent by Auto Scan: hard or annoying to undo. Power keys need an explicit choice. */
    val DANGEROUS = setOf(
        "POWER", "POWER_ON", "POWER_OFF", "POWER_TOGGLE", "FACTORY_RESET",
        "SERVICE_MENU", "SERVICE", "RESET", "SLEEP", "FORMAT", "INSTALL_MENU",
    )

    fun isDangerous(key: String) = key.uppercase() in DANGEROUS

    private val acronyms = setOf(
        "HDMI", "PIP", "USB", "AV", "TV", "DVD", "VGA", "PC", "CC", "LED", "LCD", "DTV", "HD", "CD", "FM", "AM", "AUX", "EPG",
        "RGB", "DVI", "SD", "VCR", "SAT", "BD", "3D", "2D", "AC", "ID", "VOD", "OK",
    )

    /** Readable English name of a button that has no translation of its own. */
    fun label(key: String): String {
        if (key.startsWith("NUM_")) return key.removePrefix("NUM_")
        val words = key.split('_').filter { it.isNotEmpty() }.map { if (it in acronyms) it else it.lowercase() }
        return words.joinToString(" ").replaceFirstChar { it.uppercase() }
    }

    /** Buttons that make a remote usable; everything else is an extra. */
    val CORE: Set<String> = setOf(
        POWER, VOLUME_UP, VOLUME_DOWN, MUTE, CHANNEL_UP, CHANNEL_DOWN, UP, DOWN, LEFT, RIGHT, OK, BACK, HOME, MENU, SOURCE,
        TEMP_UP, TEMP_DOWN, MODE, FAN_SPEED, SWING, SPEED_UP, SPEED_DOWN, BRIGHTNESS_UP, BRIGHTNESS_DOWN,
    ) + (0..9).map { num(it) }

    /** Higher for remotes with more of the important buttons; long lists of extras hardly count. */
    fun completeness(keys: Set<String>): Int {
        val core = keys.count { it in CORE }
        return core * 3 + (keys.size - core).coerceAtMost(15)
    }

    val CHECK_DEFAULT = listOf(VOLUME_UP, VOLUME_DOWN, MUTE, MENU, OK, BACK, UP, DOWN, LEFT, RIGHT)
}
