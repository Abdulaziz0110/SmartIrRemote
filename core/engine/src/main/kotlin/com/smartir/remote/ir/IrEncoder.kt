package com.smartir.remote.ir

import com.smartir.remote.data.model.CommandDef
import com.smartir.remote.data.model.IrProfile

object IrEncoder {

    /** Protocol, address, sub-address and bits that really apply to one button. */
    data class Target(val protocol: IrProtocol, val address: Int, val subAddress: Int, val bits: Int)

    fun target(profile: IrProfile, def: CommandDef): Target = when {
        def.raw != null -> Target(IrProtocol.RAW, 0, 0, 0)
        def.protocol != null -> Target(def.protocol, def.address ?: 0, def.subAddress ?: 0, def.bits ?: 0)
        else -> Target(profile.protocol, profile.address, profile.subAddress, profile.bits)
    }

    /** @param toggle must alternate between separate presses for protocols with [IrProtocol.hasToggle] */
    fun encode(profile: IrProfile, def: CommandDef, toggle: Boolean = false): IrSignal {
        def.raw?.let { return IrSignal(def.frequency ?: 38000, it.toIntArray()) }
        return encode(target(profile, def), def.code ?: throw IrException("Command without code"), toggle)
    }

    fun encode(t: Target, code: Int, toggle: Boolean = false): IrSignal = when (t.protocol) {
        IrProtocol.NEC -> Encoders.nec(t.address, code, false)
        IrProtocol.NEC_EXT -> Encoders.nec(t.address, code, true)
        IrProtocol.NEC_EXT16 -> Encoders.nec16(t.address, code)
        IrProtocol.NEC42 -> Encoders.nec42(t.address, code, false)
        IrProtocol.NEC42_EXT -> Encoders.nec42(t.address, code, true)
        IrProtocol.SAMSUNG -> Encoders.samsung(t.address, code)
        IrProtocol.SAMSUNG_EXT -> Encoders.samsungExt(t.address, code)
        IrProtocol.SONY_SIRC -> Encoders.sony(t.address, t.subAddress, code, t.bits)
        IrProtocol.RC5 -> Encoders.rc5(t.address, code, toggle)
        IrProtocol.RC6 -> Encoders.rc6(t.address, code, toggle)
        IrProtocol.PANASONIC -> Encoders.panasonic(t.address, code)
        IrProtocol.KASEIKYO -> Encoders.kaseikyo(t.address, code)
        IrProtocol.JVC -> Encoders.jvc(t.address, code)
        IrProtocol.SHARP -> Encoders.sharp(t.address, code)
        IrProtocol.DENON -> Encoders.denon(t.address, code)
        IrProtocol.PIONEER -> Encoders.pioneer(t.address, code)
        IrProtocol.RCA -> Encoders.rca(t.address, code)
        IrProtocol.MITSUBISHI -> Encoders.mitsubishi(t.address, code)
        IrProtocol.AIWA -> Encoders.aiwa(t.address, code)
        IrProtocol.PROTON -> Encoders.proton(t.address, code)
        IrProtocol.RAW -> throw IrException("RAW command without pattern")
    }

    private class Limits(val address: Int, val code: Int)

    private fun limits(protocol: IrProtocol, bits: Int): Limits? = when (protocol) {
        IrProtocol.NEC, IrProtocol.SAMSUNG, IrProtocol.JVC, IrProtocol.RC6, IrProtocol.MITSUBISHI, IrProtocol.PROTON -> Limits(255, 255)
        IrProtocol.NEC_EXT, IrProtocol.SAMSUNG_EXT, IrProtocol.PIONEER -> Limits(0xFFFF, 255)
        IrProtocol.NEC_EXT16 -> Limits(0xFFFF, 0xFFFF)
        IrProtocol.NEC42 -> Limits(0x1FFF, 255)
        IrProtocol.NEC42_EXT -> Limits(0x3FFFFFF, 0xFFFF)
        IrProtocol.SONY_SIRC -> when (bits) {
            12, 20 -> Limits(31, 127)
            15 -> Limits(255, 127)
            else -> null
        }
        IrProtocol.RC5 -> Limits(31, 127)
        IrProtocol.PANASONIC -> Limits(4095, 255)
        IrProtocol.KASEIKYO -> Limits(0xFFFFFF, 4095)
        IrProtocol.SHARP, IrProtocol.DENON -> Limits(31, 255)
        IrProtocol.RCA -> Limits(15, 255)
        IrProtocol.AIWA -> Limits(0x1FFF, 255)
        IrProtocol.RAW -> Limits(0, 0)
    }

    /** Returns null when this button can be transmitted, otherwise a human readable reason. */
    fun validate(p: IrProfile, name: String, c: CommandDef): String? {
        val raw = c.raw
        if (raw != null) {
            if (raw.isEmpty() || raw.size > 2000 || raw.any { it <= 0 }) return "$name: bad raw pattern"
            if (raw.sumOf { it.toLong() } > MAX_PATTERN_US) return "$name: raw pattern longer than 2 s"
            if ((c.frequency ?: 38000) !in 15000..60000) return "$name: bad frequency"
            return null
        }
        val t = target(p, c)
        if (t.protocol == IrProtocol.RAW) return "$name: missing raw pattern"
        val lim = limits(t.protocol, t.bits) ?: return "$name: Sony bits must be 12, 15 or 20"
        if (t.address !in 0..lim.address) return "$name: address out of range"
        val code = c.code ?: return "$name: missing code"
        if (code !in 0..lim.code) return "$name: code out of range"
        return null
    }

    /** Returns null when the profile is valid, otherwise a human readable reason. */
    fun validate(p: IrProfile): String? {
        if (p.id.isBlank()) return "empty id"
        if (p.brand.isBlank()) return "${p.id}: empty brand"
        if (p.categories.isEmpty()) return "${p.id}: no categories"
        if (p.commands.isEmpty()) return "${p.id}: no commands"
        for ((name, c) in p.commands) validate(p, name, c)?.let { return "${p.id}.$it" }
        return null
    }

    /** Removes only the buttons that cannot be sent; null when nothing usable is left. */
    fun sanitize(p: IrProfile): IrProfile? {
        val good = p.commands.filter { (name, c) -> validate(p, name, c) == null }
        val fixed = if (good.size == p.commands.size) p else p.copy(commands = good)
        return if (validate(fixed) == null) fixed else null
    }
}
