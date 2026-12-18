package com.smartir.remote.ir

import kotlin.math.abs

/** Cuts repeated frames and over-long tails from captured patterns without changing the code itself. */
object RawTrim {
    private const val GAP_US = 8000

    fun trim(raw: List<Int>): List<Int> {
        val p = raw.toIntArray()
        val segments = segments(p)
        if (segments.size < 2) return limit(raw)
        val starts = SignalKey.levels(p, 0, p.size)
        val kept = ArrayList<IntRange>()
        for (s in segments) {
            if (kept.count { SignalKey.sameShape(p, it, s, starts) } >= 2) break // two copies are enough
            kept.add(s)
        }
        return limit(raw.subList(0, kept[kept.size - 1].last + 1))
    }

    /** Keeps whole frames inside the 2-second limit of Android and drops the trailing pause. */
    private fun limit(raw: List<Int>): List<Int> {
        var sum = 0L
        var end = raw.size
        var lastGap = -1
        for (i in raw.indices) {
            sum += raw[i]
            if (sum > MAX_PATTERN_US - 100_000) { end = if (lastGap > 0) lastGap else i; break }
            if (i % 2 == 1 && raw[i] > GAP_US) lastGap = i
        }
        if (end % 2 == 0) end -= 1
        return raw.subList(0, end.coerceAtLeast(0))
    }

    /** Index ranges of frames, without the pauses between them. */
    private fun segments(p: IntArray): List<IntRange> {
        val out = ArrayList<IntRange>()
        var from = 0
        var i = 1
        while (i < p.size) {
            if (p[i] > GAP_US && i > from) { out.add(from until i); from = i + 1 }
            i += 2
        }
        if (from < p.size) out.add(from until p.size)
        return out
    }
}

/**
 * Recognises well-known protocols in captured patterns. A result is accepted only when encoding it
 * again gives the same timings, so a wrong guess cannot replace a good capture.
 */
object RawDecoder {
    class Result(val target: IrEncoder.Target, val code: Int)

    fun decode(frequency: Int, raw: List<Int>): Result? {
        if (raw.size < 11) return null
        val p = raw.toIntArray()
        val r = when {
            near(p[0], 9000) && near(p[1], 4500) -> nec(p, frequency)
            near(p[0], 4500) && near(p[1], 4500) -> samsung(p)
            near(p[0], 3456) && near(p[1], 1728) -> kaseikyo(p)
            near(p[0], 2400) && near(p[1], 600, 160) -> sony(p)
            near(p[0], 2664) && near(p[1], 889, 200) -> rc6(p)
            near(p[0], 889, 250) || near(p[0], 1778, 300) -> rc5(p)
            else -> null
        } ?: return null
        val again = IrEncoder.encode(r.target, r.code)
        if (abs(again.frequency - frequency) > 2600) return null
        val same = matches(p, again.pattern) ||
            (r.target.protocol.hasToggle && matches(p, IrEncoder.encode(r.target, r.code, true).pattern))
        return if (same) r else null
    }

    private fun near(v: Int, want: Int, tolerance: Int = want / 5) = abs(v - want) <= tolerance

    /** Compares only the first frame; repeats in captures are often cut short. */
    private fun matches(captured: IntArray, made: IntArray): Boolean {
        var n = made.size
        var i = 1
        while (i < made.size) {
            if (made[i] > 8000) { n = i; break }
            i += 2
        }
        if (made[n - 1] > 8000) n--
        // Manchester codes can end with a space that a capture does not contain
        if (n % 2 == 0) n--
        if (captured.size < n) return false
        for (k in 0 until n) {
            val d = abs(captured[k] - made[k])
            if (d > 260 && d > made[k] * 0.3) return false
        }
        return captured.size == n || captured[n] > 5000 || captured.size == n + 1
    }

    private fun bits(p: IntArray, from: Int, count: Int, one: Int): IntArray? {
        if (p.size < from + count * 2 + 1) return null
        return IntArray(count) { if (p[from + it * 2 + 1] > one) 1 else 0 }
    }

    private fun IntArray.lsb(from: Int, count: Int): Int {
        var v = 0
        for (i in 0 until count) v = v or (this[from + i] shl i)
        return v
    }

    private fun nec(p: IntArray, frequency: Int): Result? {
        val b = bits(p, 2, 32, 1100) ?: return null
        val a = b.lsb(0, 16)
        val c = b.lsb(16, 8)
        val c2 = b.lsb(24, 8)
        val low = a and 0xFF
        if (frequency >= 39300) { // Pioneer uses the same layout on a 40 kHz carrier
            return if (c2 == (c.inv() and 0xFF)) Result(IrEncoder.Target(IrProtocol.PIONEER, a, 0, 0), c) else null
        }
        return when {
            c2 != (c.inv() and 0xFF) -> Result(IrEncoder.Target(IrProtocol.NEC_EXT16, a, 0, 0), c or (c2 shl 8))
            (a shr 8) == (low.inv() and 0xFF) -> Result(IrEncoder.Target(IrProtocol.NEC, low, 0, 0), c)
            else -> Result(IrEncoder.Target(IrProtocol.NEC_EXT, a, 0, 0), c)
        }
    }

    private fun samsung(p: IntArray): Result? {
        val b = bits(p, 2, 32, 1100) ?: return null
        val a = b.lsb(0, 16)
        val c = b.lsb(16, 8)
        if (b.lsb(24, 8) != (c.inv() and 0xFF)) return null
        val low = a and 0xFF
        return if ((a shr 8) == low) Result(IrEncoder.Target(IrProtocol.SAMSUNG, low, 0, 0), c)
        else Result(IrEncoder.Target(IrProtocol.SAMSUNG_EXT, a, 0, 0), c)
    }

    private fun kaseikyo(p: IntArray): Result? {
        val b = bits(p, 2, 48, 860) ?: return null
        val v = IntArray(6) { b.lsb(it * 8, 8) }
        if (v[5] != (v[2] xor v[3] xor v[4])) return null
        val par = (v[0] xor v[1]).let { (it xor (it shr 4)) and 0xF }
        if ((v[2] and 0xF) != par) return null
        val address = v[0] or (v[1] shl 8) or ((v[2] shr 4) shl 16) or ((v[3] and 0xF) shl 20)
        return Result(IrEncoder.Target(IrProtocol.KASEIKYO, address, 0, 0), (v[3] shr 4) or (v[4] shl 4))
    }

    private fun sony(p: IntArray): Result? {
        var n = 0
        while (2 + n * 2 < p.size && n <= 20) {
            n++
            val gap = 1 + n * 2
            if (gap >= p.size || p[gap] > 3000) break
        }
        if (n != 12 && n != 15 && n != 20) return null
        val b = IntArray(n) { if (p[2 + it * 2] > 900) 1 else 0 }
        val code = b.lsb(0, 7)
        return when (n) {
            12 -> Result(IrEncoder.Target(IrProtocol.SONY_SIRC, b.lsb(7, 5), 0, 12), code)
            15 -> Result(IrEncoder.Target(IrProtocol.SONY_SIRC, b.lsb(7, 8), 0, 15), code)
            else -> Result(IrEncoder.Target(IrProtocol.SONY_SIRC, b.lsb(7, 5), b.lsb(12, 8), 20), code)
        }
    }

    /** Expands a Manchester pattern into half-bit levels (true = mark); null when a length does not fit. */
    private fun halves(p: IntArray, from: Int, unit: Int, limit: Int): ArrayList<Boolean>? {
        val out = ArrayList<Boolean>()
        var i = from
        while (i < p.size && out.size < limit) {
            val mark = i % 2 == 0
            if (!mark && p[i] > 8000) break
            val n = Math.round(p[i].toDouble() / unit).toInt()
            if (n !in 1..3 || abs(p[i] - n * unit) > unit * 0.45) return null
            repeat(n) { out.add(mark) }
            i++
        }
        while (out.size < limit) out.add(false)
        return out
    }

    private fun rc5(p: IntArray): Result? {
        val h = halves(p, 0, 889, 27) ?: return null
        h.add(0, false) // the first bit starts with a space that cannot be captured
        val b = IntArray(14)
        for (i in 0 until 14) {
            if (h[i * 2] == h[i * 2 + 1]) return null
            b[i] = if (h[i * 2 + 1]) 1 else 0
        }
        if (b[0] != 1) return null // b[2] is the toggle bit, it is not part of the code
        var address = 0
        for (i in 3..7) address = address * 2 + b[i]
        var code = 0
        for (i in 8..13) code = code * 2 + b[i]
        if (b[1] == 0) code += 64
        return Result(IrEncoder.Target(IrProtocol.RC5, address, 0, 0), code)
    }

    private fun rc6(p: IntArray): Result? {
        // start bit, 3 mode bits, double-width toggle, 16 data bits = 8 + 4 + 32 half-bits
        val h = halves(p, 2, 444, 44) ?: return null
        fun bit(at: Int, width: Int): Int? = if (h[at] == h[at + width]) null else if (h[at]) 1 else 0
        if (bit(0, 1) != 1 || bit(2, 1) != 0 || bit(4, 1) != 0 || bit(6, 1) != 0) return null
        if (bit(8, 2) == null) return null // toggle bit, not part of the code
        var v = 0
        for (i in 0 until 16) v = v * 2 + (bit(12 + i * 2, 1) ?: return null)
        return Result(IrEncoder.Target(IrProtocol.RC6, v shr 8, 0, 0), v and 0xFF)
    }
}
