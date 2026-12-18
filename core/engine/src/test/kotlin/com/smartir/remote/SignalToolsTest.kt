package com.smartir.remote

import com.smartir.remote.ir.Encoders
import com.smartir.remote.ir.IrEncoder
import com.smartir.remote.ir.IrProtocol
import com.smartir.remote.ir.RawDecoder
import com.smartir.remote.ir.RawTrim
import com.smartir.remote.ir.SignalKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SignalToolsTest {
    /** Same signal as a real receiver would record it: marks a little longer, spaces shorter, some noise. */
    private fun captured(p: IntArray, seed: Int): IntArray {
        val r = Random(seed)
        return IntArray(p.size) { i -> (p[i] + (if (i % 2 == 0) 45 else -45) + r.nextInt(-25, 26)).coerceAtLeast(50) }
    }

    private val targets = listOf(
        IrEncoder.Target(IrProtocol.NEC, 4, 0, 0) to 8,
        IrEncoder.Target(IrProtocol.NEC_EXT, 0x1234, 0, 0) to 0x56,
        IrEncoder.Target(IrProtocol.NEC_EXT16, 0x7F00, 0, 0) to 0x1215,
        IrEncoder.Target(IrProtocol.SAMSUNG, 7, 0, 0) to 2,
        IrEncoder.Target(IrProtocol.SAMSUNG_EXT, 0x0B07, 0, 0) to 0x10,
        IrEncoder.Target(IrProtocol.SONY_SIRC, 1, 0, 12) to 21,
        IrEncoder.Target(IrProtocol.SONY_SIRC, 151, 0, 15) to 35,
        IrEncoder.Target(IrProtocol.SONY_SIRC, 26, 0x29, 20) to 50,
        IrEncoder.Target(IrProtocol.RC5, 0, 0, 0) to 12,
        IrEncoder.Target(IrProtocol.RC5, 0, 0, 0) to 82,
        IrEncoder.Target(IrProtocol.RC5, 17, 0, 0) to 53,
        IrEncoder.Target(IrProtocol.RC6, 0, 0, 0) to 12,
        IrEncoder.Target(IrProtocol.RC6, 39, 0, 0) to 203,
        IrEncoder.Target(IrProtocol.KASEIKYO, 0x082002, 0, 0) to 0x200,
    )

    @Test fun capturesOfKnownProtocolsAreDecoded() {
        for ((t, code) in targets) for (toggle in listOf(false, true)) {
            val s = IrEncoder.encode(t, code, toggle)
            val r = RawDecoder.decode(s.frequency, captured(s.pattern, code).toList())
            assertNotNull("$t $code", r)
            assertEquals(t, r?.target)
            assertEquals(code, r?.code)
        }
    }

    @Test fun captureAndEncoderHaveTheSameFingerprint() {
        for ((t, code) in targets) {
            val s = IrEncoder.encode(t, code)
            assertEquals("$t", SignalKey.of(s), SignalKey.of(captured(s.pattern, 7)))
        }
    }

    @Test fun differentCodesHaveDifferentFingerprints() {
        val keys = HashSet<Long>()
        var n = 0
        for (address in 0..40) for (code in 0..60) {
            keys += SignalKey.of(Encoders.nec(address, code, false)); n++
            keys += SignalKey.of(Encoders.samsung(address, code)); n++
        }
        for (address in 0..31) for (code in 0..127) { keys += SignalKey.of(Encoders.rc5(address, code)); n++ }
        assertEquals(n, keys.size)
    }

    @Test fun unknownSignalStaysRaw() {
        assertNull(RawDecoder.decode(38000, listOf(3500, 1700, 400, 1300, 400, 1300, 400, 400, 400, 400, 400, 1300, 400)))
        // a NEC frame with one broken bit must not be "corrected"
        val p = Encoders.nec(4, 8, false).pattern.toMutableList()
        p[10] = 1100
        assertNull(RawDecoder.decode(38000, p))
    }

    @Test fun repeatedFramesAreCut() {
        val frame = Encoders.nec(4, 8, false).pattern.toList()
        val long = frame + 40000 + frame + 40000 + frame + 40000 + frame
        assertEquals(frame + 40000 + frame, RawTrim.trim(long))
        assertEquals(frame, RawTrim.trim(frame + 40000))
    }

    @Test fun trimmedPatternFitsAndroidLimit() {
        val frame = Encoders.nec(4, 8, false).pattern.toList()
        val other = Encoders.nec(5, 9, false).pattern.toList()
        var p = emptyList<Int>()
        for (i in 0 until 12) p = p + (if (i % 2 == 0) frame else other.map { it + i * 3 }) + 250_000
        val t = RawTrim.trim(p)
        assertTrue(t.sumOf { it.toLong() } <= 2_000_000)
        assertEquals(1, t.size % 2) // ends with a mark
    }

    @Test fun rc5ToggleDoesNotCreateAnotherCode() {
        val a = RawDecoder.decode(36000, Encoders.rc5(5, 16, false).pattern.toList())
        val b = RawDecoder.decode(36000, Encoders.rc5(5, 16, true).pattern.toList())
        assertEquals(a?.target, b?.target)
        assertEquals(a?.code, b?.code)
        assertNotEquals(null, a)
    }
}
