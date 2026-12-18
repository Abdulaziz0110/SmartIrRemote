package com.smartir.remote.ir

/**
 * Builds an alternating mark/space pattern in microseconds. The first element is always a mark
 * (required by ConsumerIrManager); a leading space is dropped. Consecutive same-level segments
 * are merged, so Manchester codes can be written as half-bit levels.
 */
class PulseBuilder {
    private val list = ArrayList<Int>()
    fun mark(us: Int) = add(true, us)
    fun space(us: Int) = add(false, us)

    private fun add(isMark: Boolean, us: Int) {
        if (us <= 0) return
        if (list.isEmpty()) {
            if (isMark) list.add(us)
            return
        }
        val last = list.size - 1
        val lastIsMark = last % 2 == 0
        if (lastIsMark == isMark) list[last] = list[last] + us else list.add(us)
    }

    fun total(): Int = list.sum()
    fun toArray(): IntArray = list.toIntArray()

    /** Pulse-distance bits, least significant bit first. */
    fun lsb(value: Int, count: Int, mark: Int, zero: Int, one: Int) {
        for (i in 0 until count) {
            mark(mark)
            space(if (((value shr i) and 1) == 1) one else zero)
        }
    }
}

object Encoders {
    private fun inv8(v: Int) = v.inv() and 0xFF

    /** 32 data bits of a NEC-like frame, LSB first. */
    private fun frame32(header: Int, b0: Int, b1: Int, b2: Int, b3: Int): IrSignal {
        val b = PulseBuilder()
        b.mark(header); b.space(4500)
        for (v in intArrayOf(b0, b1, b2, b3)) b.lsb(v and 0xFF, 8, 560, 560, 1690)
        b.mark(560)
        return IrSignal(38000, b.toArray())
    }

    /** NEC: 8-bit address (+inverse) and 8-bit command (+inverse). Extended: 16-bit address. */
    fun nec(address: Int, command: Int, extended: Boolean): IrSignal =
        frame32(9000, address, if (extended) address shr 8 else inv8(address), command, inv8(command))

    /** NEC frame whose 16 command bits are sent as they are. */
    fun nec16(address: Int, command: Int): IrSignal = frame32(9000, address, address shr 8, command, command shr 8)

    /** NEC42 (38 kHz): 13-bit address + inverse, 8-bit command + inverse. NEC42ext: 26-bit address, 16-bit command. */
    fun nec42(address: Int, command: Int, extended: Boolean): IrSignal {
        val b = PulseBuilder()
        b.mark(9000); b.space(4500)
        if (extended) {
            b.lsb(address and 0x3FFFFFF, 26, 560, 560, 1690)
            b.lsb(command and 0xFFFF, 16, 560, 560, 1690)
        } else {
            b.lsb(address and 0x1FFF, 13, 560, 560, 1690)
            b.lsb(address.inv() and 0x1FFF, 13, 560, 560, 1690)
            b.lsb(command and 0xFF, 8, 560, 560, 1690)
            b.lsb(inv8(command), 8, 560, 560, 1690)
        }
        b.mark(560)
        return IrSignal(38000, b.toArray())
    }

    /** Samsung32: address byte sent twice, then command and inverted command. */
    fun samsung(address: Int, command: Int): IrSignal = frame32(4500, address, address, command, inv8(command))

    /** Samsung32 / NECx with two different address bytes. */
    fun samsungExt(address: Int, command: Int): IrSignal = frame32(4500, address, address shr 8, command, inv8(command))

    /**
     * Sony SIRC 12/15/20 bit. Pulse-width coding (mark 600 = 0, 1200 = 1, space 600),
     * command 7 bits then address (5 bits, or 8 bits for 15-bit frames, or 5 + 8 extension
     * bits for 20-bit frames), LSB first. Frame sent 3 times with a 45 ms start-to-start period.
     */
    fun sony(address: Int, subAddress: Int, command: Int, bits: Int): IrSignal {
        val b = PulseBuilder()
        fun field(v: Int, n: Int) {
            for (i in 0 until n) {
                b.mark(if (((v shr i) and 1) == 1) 1200 else 600)
                b.space(600)
            }
        }
        repeat(3) { n ->
            val start = b.total()
            b.mark(2400); b.space(600)
            field(command, 7)
            when (bits) {
                12 -> field(address, 5)
                15 -> field(address, 8)
                else -> { field(address, 5); field(subAddress, 8) }
            }
            if (n < 2) b.space(45000 - (b.total() - start))
        }
        return IrSignal(40000, b.toArray())
    }

    /** RC5 (36 kHz, Manchester, 889 us half-bit). 14 bits: S1, S2(=~cmd bit 6), T, 5 addr, 6 cmd. */
    fun rc5(address: Int, command: Int, toggle: Boolean = false): IrSignal {
        val b = PulseBuilder()
        fun bit(v: Int) {
            if (v == 1) { b.space(889); b.mark(889) } else { b.mark(889); b.space(889) }
        }
        bit(1)
        bit(if (command >= 64) 0 else 1)
        bit(if (toggle) 1 else 0)
        for (i in 4 downTo 0) bit((address shr i) and 1)
        for (i in 5 downTo 0) bit((command shr i) and 1)
        return IrSignal(36000, b.toArray())
    }

    /** RC6 mode 0 (36 kHz): leader, start bit, 3 mode bits, double-width trailer bit, 8 addr, 8 cmd. */
    fun rc6(address: Int, command: Int, toggle: Boolean = false): IrSignal {
        val b = PulseBuilder()
        fun bit(v: Int, unit: Int = 444) {
            if (v == 1) { b.mark(unit); b.space(unit) } else { b.space(unit); b.mark(unit) }
        }
        b.mark(2664); b.space(889)
        bit(1)
        repeat(3) { bit(0) }
        bit(if (toggle) 1 else 0, 889)
        for (i in 7 downTo 0) bit((address shr i) and 1)
        for (i in 7 downTo 0) bit((command shr i) and 1)
        return IrSignal(36000, b.toArray())
    }

    /**
     * Kaseikyo / AEHA 48-bit (37 kHz). [address]: vendor id (16 bits), then the 8 device bits that
     * follow the vendor parity; [command]: the next 12 bits. The last byte is an XOR check.
     */
    fun kaseikyo(address: Int, command: Int): IrSignal {
        val b0 = address and 0xFF
        val b1 = (address shr 8) and 0xFF
        var par = b0 xor b1
        par = (par xor (par shr 4)) and 0xF
        val b2 = par or (((address shr 16) and 0xF) shl 4)
        val b3 = ((address shr 20) and 0xF) or ((command and 0xF) shl 4)
        val b4 = (command shr 4) and 0xFF
        val b = PulseBuilder()
        b.mark(3456); b.space(1728)
        for (v in intArrayOf(b0, b1, b2, b3, b4, b2 xor b3 xor b4)) b.lsb(v, 8, 432, 432, 1296)
        b.mark(432)
        return IrSignal(37000, b.toArray())
    }

    /** Panasonic TVs: Kaseikyo with vendor 0x2002, 12-bit address and 8-bit command. */
    fun panasonic(address: Int, command: Int): IrSignal = kaseikyo(
        0x2002 or ((address and 0xFF) shl 16),
        ((address shr 8) and 0xF) or ((command and 0xFF) shl 4),
    )

    /** JVC (38 kHz): header once, then the 16 data bits sent twice; sets expect the second copy. */
    fun jvc(address: Int, command: Int): IrSignal {
        val b = PulseBuilder()
        b.mark(8400); b.space(4200)
        repeat(2) { n ->
            b.lsb(address and 0xFF, 8, 525, 525, 1575)
            b.lsb(command and 0xFF, 8, 525, 525, 1575)
            b.mark(525)
            if (n == 0) b.space(23625)
        }
        return IrSignal(38000, b.toArray())
    }

    /**
     * Sharp and Denon (38 kHz): 5-bit address, 8-bit command, 2 check bits, then the same frame with
     * the command AND both check bits inverted. Receivers compare the two halves.
     */
    private fun sharpFamily(address: Int, command: Int, check: Int): IrSignal {
        val b = PulseBuilder()
        fun half(cmd: Int, chk: Int) {
            b.lsb(address and 0x1F, 5, 320, 680, 1680)
            b.lsb(cmd and 0xFF, 8, 320, 680, 1680)
            b.lsb(chk, 2, 320, 680, 1680)
            b.mark(320)
        }
        half(command, check)
        b.space(42500)
        half(inv8(command), check xor 3)
        return IrSignal(38000, b.toArray())
    }

    fun sharp(address: Int, command: Int): IrSignal = sharpFamily(address, command, 1)
    fun denon(address: Int, command: Int): IrSignal = sharpFamily(address, command, 0)

    /** Pioneer (40 kHz): NEC layout with slightly shorter timings, sent twice. */
    fun pioneer(address: Int, command: Int): IrSignal {
        val b = PulseBuilder()
        repeat(2) { n ->
            b.mark(8500); b.space(4225)
            for (v in intArrayOf(address, address shr 8, command, inv8(command))) b.lsb(v and 0xFF, 8, 500, 500, 1500)
            b.mark(500)
            if (n == 0) b.space(26000)
        }
        return IrSignal(40000, b.toArray())
    }

    /** RCA (56 kHz): 4-bit address and 8-bit command followed by their inverses, LSB first. */
    fun rca(address: Int, command: Int): IrSignal {
        val b = PulseBuilder()
        b.mark(4000); b.space(4000)
        b.lsb(address and 0xF, 4, 500, 1000, 2000)
        b.lsb(command and 0xFF, 8, 500, 1000, 2000)
        b.lsb(address.inv() and 0xF, 4, 500, 1000, 2000)
        b.lsb(inv8(command), 8, 500, 1000, 2000)
        b.mark(500)
        return IrSignal(56000, b.toArray())
    }

    /** Mitsubishi (32.6 kHz): no header, 8-bit address, 8-bit command, sent twice. */
    fun mitsubishi(address: Int, command: Int): IrSignal {
        val b = PulseBuilder()
        repeat(2) { n ->
            b.lsb(address and 0xFF, 8, 300, 900, 2100)
            b.lsb(command and 0xFF, 8, 300, 900, 2100)
            b.mark(300)
            if (n == 0) b.space(24000)
        }
        return IrSignal(32600, b.toArray())
    }

    /** Aiwa (38 kHz): 8 + 5 address bits and their inverse, 8 command bits and their inverse. */
    fun aiwa(address: Int, command: Int): IrSignal {
        val b = PulseBuilder()
        b.mark(8800); b.space(4400)
        b.lsb(address and 0x1FFF, 13, 550, 550, 1650)
        b.lsb(address.inv() and 0x1FFF, 13, 550, 550, 1650)
        b.lsb(command and 0xFF, 8, 550, 550, 1650)
        b.lsb(inv8(command), 8, 550, 550, 1650)
        b.mark(550)
        return IrSignal(38000, b.toArray())
    }

    /** Proton (38 kHz): address and command bytes separated by a 4 ms pause, 63 ms period, sent twice. */
    fun proton(address: Int, command: Int): IrSignal {
        val b = PulseBuilder()
        repeat(2) { n ->
            val start = b.total()
            b.mark(8000); b.space(4000)
            b.lsb(address and 0xFF, 8, 500, 500, 1500)
            b.mark(500); b.space(4000)
            b.lsb(command and 0xFF, 8, 500, 500, 1500)
            b.mark(500)
            if (n == 0) b.space(63000 - (b.total() - start))
        }
        return IrSignal(38000, b.toArray())
    }
}
