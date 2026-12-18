package com.smartir.remote.domain

object Brands {
    const val UNKNOWN = "Unknown"

    /** Most common brands first; they are offered at the top and scanned earlier. */
    val POPULAR = listOf(
        "Samsung", "LG", "Artel", "Sony", "Philips", "TCL", "Hisense", "Xiaomi", "Panasonic", "Toshiba", "Sharp", "Haier",
        "Shivaki", "Skyworth", "Gree", "Midea", "Vestel", "Beko", "Thomson", "Grundig", "JVC", "Hitachi", "Akai", "Daewoo",
        "BBK", "Supra", "Telefunken", "Blaupunkt", "Epson", "BenQ", "Pioneer", "Yamaha",
    )
    private val rank: Map<String, Int> = POPULAR.withIndex().associate { (i, b) -> b.lowercase() to i }

    fun popularity(brand: String): Int = rank[brand.lowercase()]?.let { POPULAR.size - it } ?: 0

    private val ALIASES = mapOf(
        "lg electronics" to "LG", "goldstar" to "LG", "general electric" to "General Electric", "ge" to "General Electric",
        "harman kardon" to "Harman Kardon", "harman/kardon" to "Harman Kardon", "pansonic" to "Panasonic", "phillips" to "Philips",
        "mi" to "Xiaomi", "benq" to "BenQ", "lg" to "LG", "tcl" to "TCL", "jvc" to "JVC", "nec" to "NEC", "bbk" to "BBK",
        "maranz" to "Marantz", "brand unknown" to UNKNOWN, "generic" to UNKNOWN, "untested" to UNKNOWN,
    )

    /** One spelling for "SAMSUNG", "samsung" and "Samsung". Short all-caps names stay as they are. */
    fun canonical(raw: String): String {
        val t = raw.replace('_', ' ').replace(Regex("\\s+"), " ").trim(' ', '(', ')')
        if (t.isEmpty()) return UNKNOWN
        val low = t.lowercase()
        ALIASES[low]?.let { return it }
        rank[low]?.let { return POPULAR[it] }
        if (t != t.uppercase() || t.length <= 3) return t.replaceFirstChar { it.uppercase() }
        return t.split(' ').joinToString(" ") { w -> if (w.length <= 2) w else w.lowercase().replaceFirstChar { it.uppercase() } }
    }

    /** "Samsung LE40R87" of the brand "Samsung" is shown as "LE40R87". */
    fun stripFrom(model: String, brand: String): String {
        val t = model.trim()
        if (!t.startsWith(brand, ignoreCase = true)) return t
        val rest = t.substring(brand.length)
        if (rest.isNotEmpty() && rest[0].isLetterOrDigit()) return t
        return rest.trim(' ', '-', '_', ',').ifEmpty { t }
    }
}
