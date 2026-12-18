package com.smartir.remote.data.repo

import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.domain.Brands
import com.smartir.remote.domain.Categories
import com.smartir.remote.ir.IrEncoder
import com.smartir.remote.ir.IrProtocol

/** Converts one Flipper `.ir` file into one profile, whatever mix of protocols the file contains. */
object FlipperIrParser {
    const val SOURCE = "UberGuidoZ/Flipper-IRDB"
    const val LICENSE = "CC0-1.0"

    private val ws = Regex("\\s+")

    internal fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

    private fun bytes(s: String): IntArray? = runCatching {
        s.trim().split(ws).map { it.toInt(16) }.also { l -> require(l.size in 1..4 && l.all { it in 0..255 }) }.toIntArray()
    }.getOrNull()

    private fun IntArray.le(): Long {
        var v = 0L
        for (i in indices) v = v or (this[i].toLong() shl (8 * i))
        return v
    }

    private fun IntArray.at(i: Int) = getOrElse(i) { 0 }

    private fun rev8(v: Int): Int = Integer.reverse(v) ushr 24

    private class Place(val brand: String, val model: String, val categories: List<String>?, val swapped: Boolean)

    /** Reads brand, model and device type from the path; null for files that must not be used. */
    private fun place(parts: List<String>): Place? {
        val model = parts[parts.size - 1].substringBeforeLast('.').replace('_', ' ').trim()
        val firstWord = model.substringBefore(' ').substringBefore('-')
        if (parts[0] == "_Converted_") {
            val origin = parts.getOrNull(1)
            // These files label every protocol as NECext, so their codes are wrong. The original
            // irdb files can be downloaded separately and are read correctly by IrdbCsvParser.
            if (origin == "CSV" || parts.size < 4) return null
            val brand = Brands.canonical(if (parts.size >= 5) parts[3] else parts[2])
            return Place(brand, Brands.stripFrom(model, brand), Categories.forText(model), swapped = origin == "IR_Plus")
        }
        val brand = when {
            parts.size > 2 -> parts[1]
            parts.size == 2 -> firstWord
            else -> Brands.UNKNOWN
        }
        val categories = if (parts.size > 1) Categories.forFolder(parts[0]) else null
        val text = if (parts.size > 2) parts[1] + " " + model else model
        val name = Brands.canonical(brand)
        return Place(name, Brands.stripFrom(model, name), categories ?: Categories.forText(text), swapped = false)
    }

    /** Protocol, address and command of a parsed signal; null when it is unknown or damaged. */
    private fun convert(proto: String, a: IntArray, c: IntArray, swapped: Boolean): Pair<IrEncoder.Target, Int>? {
        val addr = a.le()
        val cmd = c.le()
        fun of(p: IrProtocol, address: Int, code: Int, sub: Int = 0, bits: Int = 0) = IrEncoder.Target(p, address, sub, bits) to code
        fun inverse(x: Int, y: Int) = x == (y.inv() and 0xFF)
        return when (proto) {
            "NEC" -> if (addr < 256 && cmd < 256) of(IrProtocol.NEC, addr.toInt(), cmd.toInt()) else null
            "NECext" -> when {
                addr > 0xFFFF || cmd > 0xFFFF -> null
                swapped -> {
                    // Converted from 32-bit LIRC codes: both the bytes and the bits are in reverse order.
                    val a0 = rev8(a.at(1)); val a1 = rev8(a.at(0))
                    val c0 = rev8(c.at(1)); val c1 = rev8(c.at(0))
                    when {
                        !inverse(c1, c0) -> null
                        a0 == a1 -> of(IrProtocol.SAMSUNG, a0, c0)
                        inverse(a1, a0) -> of(IrProtocol.NEC, a0, c0)
                        else -> of(IrProtocol.NEC_EXT, a0 or (a1 shl 8), c0)
                    }
                }
                inverse(c.at(1), c.at(0)) ->
                    if (inverse(a.at(1), a.at(0))) of(IrProtocol.NEC, a.at(0), c.at(0)) else of(IrProtocol.NEC_EXT, addr.toInt(), c.at(0))
                else -> of(IrProtocol.NEC_EXT16, addr.toInt(), cmd.toInt())
            }
            "Samsung32" -> if (addr < 256 && cmd < 256) of(IrProtocol.SAMSUNG, addr.toInt(), cmd.toInt()) else null
            "SIRC" -> if (addr < 32 && cmd < 128) of(IrProtocol.SONY_SIRC, addr.toInt(), cmd.toInt(), bits = 12) else null
            "SIRC15" -> if (addr < 256 && cmd < 128) of(IrProtocol.SONY_SIRC, addr.toInt(), cmd.toInt(), bits = 15) else null
            "SIRC20" -> if (addr < 8192 && cmd < 128) of(IrProtocol.SONY_SIRC, (addr and 31).toInt(), cmd.toInt(), (addr shr 5).toInt(), 20) else null
            "RC5" -> if (addr < 32 && cmd < 128) of(IrProtocol.RC5, addr.toInt(), cmd.toInt()) else null
            // Flipper keeps only the low 6 bits and marks the 7th one with the protocol name
            "RC5X" -> if (addr < 32 && cmd < 128) of(IrProtocol.RC5, addr.toInt(), 64 or (cmd and 63).toInt()) else null
            "RC6" -> if (addr < 256 && cmd < 256) of(IrProtocol.RC6, addr.toInt(), cmd.toInt()) else null
            "NEC42" -> if (addr < 8192 && cmd < 256) of(IrProtocol.NEC42, addr.toInt(), cmd.toInt()) else null
            "NEC42ext" -> if (addr < 0x4000000 && cmd < 65536) of(IrProtocol.NEC42_EXT, addr.toInt(), cmd.toInt()) else null
            "RCA" -> if (addr < 16 && cmd < 256) of(IrProtocol.RCA, addr.toInt(), cmd.toInt()) else null
            "Pioneer" -> if (addr < 256 && cmd < 256) of(IrProtocol.PIONEER, addr.toInt() or ((addr.toInt().inv() and 0xFF) shl 8), cmd.toInt()) else null
            "Kaseikyo" -> if (addr < 0x4000000 && cmd < 1024) {
                // Flipper packs id:2, vendor:16, genre1:4, genre2:4 in the address and 10 data bits in the command
                val v = addr.toInt()
                val data = cmd.toInt()
                val address = ((v shr 8) and 0xFFFF) or (((v shr 4) and 0xF) shl 16) or ((v and 0xF) shl 20)
                val last = ((data shr 4) and 0x3F) or ((v shr 24) shl 6)
                of(IrProtocol.KASEIKYO, address, (data and 0xF) or (last shl 4))
            } else null
            else -> null
        }
    }

    /**
     * @param parts path inside the repository, e.g. ["TVs", "LG", "LG_42.ir"]
     * @param skipped counts signals that could not be used, by protocol
     */
    fun parse(text: String, parts: List<String>, source: String = SOURCE, skipped: MutableMap<String, Int>? = null): IrProfile? {
        if (parts.isEmpty()) return null
        val place = place(parts) ?: return null
        val out = ProfileAssembler()

        fun skip(what: String) { skipped?.merge(what, 1) { x, y -> x + y } }

        fun handle(sig: Map<String, String>) {
            val name = sig["name"] ?: return
            if (sig["type"].equals("raw", ignoreCase = true)) {
                val data = sig["data"]?.let { d -> runCatching { d.trim().split(ws).map { it.toInt() } }.getOrNull() }
                val freq = sig["frequency"]?.toIntOrNull() ?: 38000
                if (data == null || data.size < 4 || data.size > 4000 || data.any { it <= 0 } || freq !in 15000..60000) { skip("RAW"); return }
                out.addRaw(name, freq, data)
                return
            }
            val proto = sig["protocol"] ?: "?"
            val a = sig["address"]?.let { bytes(it) }
            val c = sig["command"]?.let { bytes(it) }
            val r = if (a == null || c == null) null else convert(proto, a, c, place.swapped)
            if (r == null) skip(proto) else out.add(name, r.first, r.second)
        }

        val cur = HashMap<String, String>()
        fun flush() {
            if (cur.isNotEmpty()) handle(HashMap(cur))
            cur.clear()
        }
        for (line in text.lineSequence()) {
            val t = line.trim()
            if (t.isEmpty() || t.startsWith("#")) { flush(); continue }
            val i = t.indexOf(':')
            if (i <= 0) continue
            val key = t.substring(0, i).trim().lowercase()
            if (key == "name") flush() // some files have no separator between signals
            cur[key] = t.substring(i + 1).trim()
        }
        flush()

        val file = parts[parts.size - 1].substringBeforeLast('.')
        return out.build(
            id = "f_" + slug((parts.dropLast(1) + file).joinToString("_")),
            brand = place.brand, model = place.model, categories = place.categories, source = source, license = LICENSE,
        )
    }

    /** True when the path alone tells the device type, so other remotes may learn from this one. */
    fun hasTrustedCategory(parts: List<String>): Boolean = parts.size > 1 && Categories.forFolder(parts[0]) != null
}
