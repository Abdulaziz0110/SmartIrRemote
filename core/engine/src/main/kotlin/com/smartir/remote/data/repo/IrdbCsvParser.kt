package com.smartir.remote.data.repo

import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.domain.Brands
import com.smartir.remote.domain.Categories
import com.smartir.remote.ir.IrEncoder
import com.smartir.remote.ir.IrProtocol

/** Converts one probonopd/irdb CSV file: codes/<Brand>/<Type>/<device,subdevice>.csv */
object IrdbCsvParser {
    const val SOURCE = "probonopd/irdb"

    /** irdb is not public domain: its own licence asks for this notice in every product. */
    const val LICENSE = "irdb licence, see https://github.com/probonopd/irdb"

    private fun rev(v: Int, bits: Int): Int = Integer.reverse(v) ushr (32 - bits)

    /** @param sub subdevice, -1 when the remote has none */
    private fun convert(protocol: String, dev: Int, sub: Int, fn: Int): Pair<IrEncoder.Target, Int>? {
        fun of(p: IrProtocol, address: Int, code: Int = fn, s: Int = 0, bits: Int = 0) = IrEncoder.Target(p, address, s, bits) to code
        if (dev < 0 || fn < 0) return null
        val inv = dev.inv() and 0xFF
        return when (protocol) {
            "NEC", "NEC1", "NEC2", "nec1" -> when {
                dev > 255 -> null
                sub < 0 || sub == inv -> of(IrProtocol.NEC, dev)
                else -> of(IrProtocol.NEC_EXT, dev or (sub shl 8))
            }
            "NECx1", "NECx2", "Samsung32" -> when {
                dev > 255 -> null
                sub < 0 || sub == dev -> of(IrProtocol.SAMSUNG, dev)
                else -> of(IrProtocol.SAMSUNG_EXT, dev or (sub shl 8))
            }
            "Pioneer" -> if (dev > 255) null else of(IrProtocol.PIONEER, dev or ((if (sub < 0) inv else sub) shl 8))
            "Sony12" -> of(IrProtocol.SONY_SIRC, dev, bits = 12)
            "Sony15" -> of(IrProtocol.SONY_SIRC, dev, bits = 15)
            "Sony20" -> of(IrProtocol.SONY_SIRC, dev, s = maxOf(sub, 0), bits = 20)
            "RC5" -> of(IrProtocol.RC5, dev)
            "RC6" -> of(IrProtocol.RC6, dev)
            "JVC", "JVC{2}" -> of(IrProtocol.JVC, dev)
            "Sharp", "Sharp{1}" -> of(IrProtocol.SHARP, dev)
            "Denon", "Denon{1}" -> of(IrProtocol.DENON, dev)
            "Mitsubishi" -> of(IrProtocol.MITSUBISHI, dev)
            "Aiwa" -> if (dev > 255 || sub > 31) null else of(IrProtocol.AIWA, dev or (maxOf(sub, 0) shl 8))
            "Proton" -> of(IrProtocol.PROTON, dev)
            "RCA" -> if (dev > 15 || fn > 255) null else of(IrProtocol.RCA, rev(dev, 4), rev(fn, 8)) // listed MSB first
            "Panasonic" -> {
                val s = maxOf(sub, 0)
                // the low nibble of the device byte is the vendor parity, which is 0 for Panasonic
                if (dev > 255 || dev and 0xF != 0 || s > 255 || fn > 255) null
                else of(IrProtocol.KASEIKYO, 0x2002 or ((dev shr 4) shl 16) or ((s and 0xF) shl 20), (s shr 4) or (fn shl 4))
            }
            "Denon-K" -> if (dev > 15 || sub > 15 || fn > 4095) null
                else of(IrProtocol.KASEIKYO, 0x3254 or (dev shl 16) or (maxOf(sub, 0) shl 20), fn)
            else -> null
        }
    }

    /** @param parts path inside the repository, e.g. ["codes", "LG", "TV", "4,-1.csv"] */
    fun parse(text: String, parts: List<String>, source: String = SOURCE, skipped: MutableMap<String, Int>? = null): IrProfile? {
        if (parts.size < 3 || parts[0] != "codes") return null
        val type = if (parts.size > 3) parts[2] else ""
        val file = parts[parts.size - 1].substringBeforeLast('.')
        val name = type.removePrefix("Unknown_").replace('_', ' ').trim()
        val out = ProfileAssembler()
        for (line in text.lineSequence()) {
            val c = line.split(',')
            if (c.size < 5 || c[0].equals("functionname", ignoreCase = true)) continue
            val protocol = c[1].trim()
            val dev = c[2].trim().toIntOrNull() ?: continue
            val sub = c[3].trim().toIntOrNull() ?: continue
            val fn = c[4].trim().toIntOrNull() ?: continue
            val r = convert(protocol, dev, sub, fn)
            if (r == null) skipped?.merge(protocol, 1) { x, y -> x + y } else out.add(c[0], r.first, r.second)
        }
        return out.build(
            id = "i_" + FlipperIrParser.slug("${parts[1]}_${type}_${file.replace("-1", "x")}"),
            brand = Brands.canonical(parts[1]), model = if (name.isEmpty()) "($file)" else "$name ($file)",
            categories = Categories.forText(name), source = source, license = LICENSE,
        )
    }
}
