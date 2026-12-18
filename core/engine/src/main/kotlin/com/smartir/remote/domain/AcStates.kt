package com.smartir.remote.domain

/**
 * Air conditioner remotes send their whole state with every press, so databases store one signal per
 * mode and temperature: COOL_23, HEAT_25 and so on. This turns such buttons into a normal
 * mode + temperature control.
 */
class AcStates private constructor(private val table: Map<String, Map<Int, String>>) {
    val modes: List<String> = ORDER.filter { it in table } + table.keys.filter { it !in ORDER }.sorted()

    /** Buttons that the mode + temperature control replaces. */
    val keys: Set<String> = table.values.flatMap { it.values }.toSet()

    fun temperatures(mode: String): List<Int> = table[mode]?.keys?.sorted().orEmpty()
    fun key(mode: String, temperature: Int): String? = table[mode]?.get(temperature)

    /** The stored temperature closest to [wanted]. */
    fun nearest(mode: String, wanted: Int): Int? = temperatures(mode).minByOrNull { kotlin.math.abs(it - wanted) }

    companion object {
        private val ORDER = listOf("COOL", "HEAT", "DRY", "FAN", "AUTO")
        private val pattern = Regex("^(COOL|HEAT|DRY|FAN|AUTO)_?(1[5-9]|2[0-9]|3[0-2])(?:C|_C)?$")

        /** Null when the remote has no such buttons (fewer than three temperatures). */
        fun from(keys: Set<String>): AcStates? {
            val table = LinkedHashMap<String, MutableMap<Int, String>>()
            for (k in keys) {
                val m = pattern.matchEntire(k) ?: continue
                table.getOrPut(m.groupValues[1]) { HashMap() }.putIfAbsent(m.groupValues[2].toInt(), k)
            }
            val useful = table.filterValues { it.size >= 2 }
            return if (useful.values.sumOf { it.size } >= 3) AcStates(useful) else null
        }
    }
}
