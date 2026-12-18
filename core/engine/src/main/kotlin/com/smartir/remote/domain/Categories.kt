package com.smartir.remote.domain

/** Decides the device type of a remote from its folder, its name or its buttons. */
object Categories {
    const val TV = "TV"
    const val SMART_TV = "SMART_TV"
    const val INTERACTIVE_DISPLAY = "INTERACTIVE_DISPLAY"
    const val AIR_CONDITIONER = "AIR_CONDITIONER"
    const val PROJECTOR = "PROJECTOR"
    const val TV_BOX = "TV_BOX"
    const val SET_TOP_BOX = "SET_TOP_BOX"
    const val DVD = "DVD"
    const val AUDIO = "AUDIO"
    const val FAN = "FAN"
    const val LED_CONTROLLER = "LED_CONTROLLER"
    const val CAMERA_DVR = "CAMERA_DVR"
    const val HEATER = "HEATER"
    const val AIR_CARE = "AIR_CARE"
    const val VACUUM = "VACUUM"
    const val OTHER = "OTHER"

    val ALL = listOf(
        TV, SMART_TV, INTERACTIVE_DISPLAY, AIR_CONDITIONER, PROJECTOR, TV_BOX, SET_TOP_BOX, DVD, AUDIO, FAN,
        LED_CONTROLLER, CAMERA_DVR, HEATER, AIR_CARE, VACUUM, OTHER,
    )

    /** TV profiles are shown under both TV cards. */
    private val TVS = listOf(TV, SMART_TV)

    /** Top folders of Flipper-IRDB. A folder that is not listed says nothing about the device type. */
    private val FOLDERS: Map<String, List<String>> = mapOf(
        "acs" to listOf(AIR_CONDITIONER), "air_purifiers" to listOf(AIR_CARE), "humidifiers" to listOf(AIR_CARE),
        "audio_and_video_receivers" to listOf(AUDIO), "blu-ray" to listOf(DVD), "dvd_players" to listOf(DVD),
        "laserdisc" to listOf(DVD), "vcr" to listOf(DVD), "cctv" to listOf(CAMERA_DVR), "cameras" to listOf(CAMERA_DVR),
        "cd_players" to listOf(AUDIO), "minidisc" to listOf(AUDIO), "speakers" to listOf(AUDIO), "soundbars" to listOf(AUDIO),
        "car_multimedia" to listOf(AUDIO), "head_units" to listOf(AUDIO), "cable_boxes" to listOf(SET_TOP_BOX),
        "dvb-t" to listOf(SET_TOP_BOX), "tv_tuner" to listOf(SET_TOP_BOX), "streaming_devices" to listOf(TV_BOX),
        "digital_signs" to listOf(INTERACTIVE_DISPLAY), "touchscreen_displays" to listOf(INTERACTIVE_DISPLAY),
        "whiteboards" to listOf(INTERACTIVE_DISPLAY), "videoconferencing" to listOf(INTERACTIVE_DISPLAY),
        "fans" to listOf(FAN), "heaters" to listOf(HEATER), "fireplaces" to listOf(HEATER),
        "led_lighting" to listOf(LED_CONTROLLER), "projectors" to listOf(PROJECTOR),
        "tvs" to TVS, "monitors" to TVS, "universal_tv_remotes" to TVS,
        "vacuum_cleaners" to listOf(VACUUM), "window_cleaners" to listOf(VACUUM),
    )

    fun forFolder(folder: String): List<String>? = FOLDERS[folder.trim().lowercase().replace(' ', '_')]

    private class Rule(pattern: String, val categories: List<String>) {
        val regex = Regex(pattern)
    }

    /** Checked in order against a lower-case text in which separators are single spaces. */
    private val TEXT_RULES = listOf(
        Rule("white ?board|smart ?board|interactive|touch ?screen|signage", listOf(INTERACTIVE_DISPLAY)),
        Rule("projector|projektor|beamer", listOf(PROJECTOR)),
        Rule("\\bacs?\\b|air ?cond|aircon|hvac|\\bklima|split system", listOf(AIR_CONDITIONER)),
        Rule("vacuum|navibot|roomba", listOf(VACUUM)),
        Rule("purifier|humidifier", listOf(AIR_CARE)),
        Rule("heater|fireplace", listOf(HEATER)),
        Rule("tv ?box|android box|media ?player|streaming|\\broku\\b|apple tv|fire ?tv|media (manager|center|server)", listOf(TV_BOX)),
        Rule("cable|set ?top|\\bstb|satell?ite|\\bsat\\b|\\bdss\\b|\\bdvb|iptv|decoder|\\bdish\\b|freeview|\\btivo\\b|tv tuner|\\bdvr\\b|\\bpvr\\b|digital recorder", listOf(SET_TOP_BOX)),
        Rule("dvd|blu ?ray|\\bbd\\b|\\bbdp|\\bvcr\\b|\\bvhs\\b|laser ?disc|\\bld player", listOf(DVD)),
        Rule("sound ?bar|speaker|receiver|\\bamp\\b|amplifier|hi ?fi|audio|\\bcd\\b|tuner|cassette|\\btape\\b|surround|karaoke|radio|\\bmp3\\b|stereo|jukebox|music|ipod|home theat|subwoofer|mini system|lifestyle", listOf(AUDIO)),
        Rule("\\b(hd|lcd|led|smart)? ?tvs?\\b|\\btv|television|plasma|\\blcd\\b|\\boled\\b|\\bqled\\b|bravia|viera|aquos|monitor", TVS),
        Rule("\\bleds?\\b|light|\\blamp|dimmer", listOf(LED_CONTROLLER)),
        Rule("\\bfans?\\b|ventilator", listOf(FAN)),
        Rule("camera|cctv|\\bnvr\\b|webcam|camcorder", listOf(CAMERA_DVR)),
    )

    /** Remote control part numbers whose device type is well known. */
    private val MODEL_RULES = listOf(
        Rule("\\b(aa59|bn59|bp59) ?\\d", TVS), Rule("\\bah59 ?\\d", listOf(AUDIO)), Rule("\\bak59 ?\\d", listOf(DVD)),
        Rule("\\brm (ed|yd|gd)\\d|\\brmt tx\\d|\\bkdl ?\\d", TVS), Rule("\\bakb7\\d", TVS),
    )

    private val separators = Regex("[\\s_\\-/.,()]+")

    fun forText(text: String): List<String>? {
        val t = text.lowercase().replace(separators, " ").trim()
        if (t.isEmpty()) return null
        return (TEXT_RULES.firstOrNull { it.regex.containsMatchIn(t) } ?: MODEL_RULES.firstOrNull { it.regex.containsMatchIn(t) })?.categories
    }

    /** Last resort: some button sets exist on only one kind of remote. */
    fun forKeys(keys: Set<String>): List<String>? = when {
        keys.any { it.startsWith("COOL") || it.startsWith("HEAT_") } -> listOf(AIR_CONDITIONER)
        "TEMP_UP" in keys && ("SWING" in keys || "FAN_SPEED" in keys) -> listOf(AIR_CONDITIONER)
        keys.any { it.startsWith("KEYSTONE") } || ("BLANK" in keys && "FREEZE" in keys) -> listOf(PROJECTOR)
        "CHANNEL_UP" in keys && "VOLUME_UP" in keys && ("SOURCE" in keys || "TEXT" in keys) -> TVS
        "CHANNEL_UP" in keys && "GUIDE" in keys -> listOf(SET_TOP_BOX)
        "EJECT" in keys && "MENU" in keys -> listOf(DVD)
        else -> null
    }
}
