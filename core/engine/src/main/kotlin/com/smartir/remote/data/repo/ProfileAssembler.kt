package com.smartir.remote.data.repo

import com.smartir.remote.data.model.CommandDef
import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.domain.Categories
import com.smartir.remote.domain.KeyNames
import com.smartir.remote.ir.IrEncoder
import com.smartir.remote.ir.IrProtocol
import com.smartir.remote.ir.RawDecoder
import com.smartir.remote.ir.RawTrim
import com.smartir.remote.ir.SignalKey

/**
 * Collects the buttons of ONE physical remote. Buttons may use different protocols or addresses; the
 * most common one becomes the profile's own and only the exceptions are stored per button.
 */
internal class ProfileAssembler {
    private val defs = LinkedHashMap<String, CommandDef>()

    val isEmpty: Boolean get() = defs.isEmpty()

    fun add(rawName: String, target: IrEncoder.Target, code: Int) = put(
        rawName,
        CommandDef(code = code, protocol = target.protocol, address = target.address, subAddress = target.subAddress, bits = target.bits),
    )

    /** Captured signals are stored as a code when they turn out to be a known protocol. */
    fun addRaw(rawName: String, frequency: Int, data: List<Int>) {
        val decoded = RawDecoder.decode(frequency, data)
        if (decoded != null) add(rawName, decoded.target, decoded.code)
        else put(rawName, CommandDef(frequency = frequency, raw = RawTrim.trim(data)))
    }

    private fun put(rawName: String, def: CommandDef) {
        val key = KeyNames.normalize(rawName) ?: return
        val old = defs[key]
        if (old == null) { defs[key] = def; return }
        if (same(old, def)) return
        // Two different buttons with one standard name, for example PLAY and PAUSE: keep both.
        val own = KeyNames.clean(rawName) ?: return
        if (own != key && own !in defs) { defs[own] = def; return }
        for (n in 2..9) {
            val k = "${key}_$n"
            val other = defs[k]
            if (other == null) { defs[k] = def; return }
            if (same(other, def)) return
        }
    }

    private fun same(a: CommandDef, b: CommandDef): Boolean {
        if (a == b) return true
        val ra = a.raw ?: return false
        val rb = b.raw ?: return false
        return SignalKey.of(ra.toIntArray()) == SignalKey.of(rb.toIntArray())
    }

    private fun rename(from: String, to: String) {
        if (to in defs) return
        defs.remove(from)?.let { defs[to] = it }
    }

    /** Names such as "Up" mean something else on a remote without arrow keys. */
    private fun refine(categories: List<String>) {
        rename("EXIT", "BACK")
        if ("R" in defs && "G" in defs) { // a lone "B" can also belong to A, B, C, D
            for ((from, to) in listOf("R" to "RED", "G" to "GREEN", "Y" to "YELLOW", "B" to "BLUE", "W" to "WHITE")) rename(from, to)
        }
        for ((from, to) in listOf("POWER" to "POWER", "VOL_PLUS" to "VOLUME_UP", "VOL_MINUS" to "VOLUME_DOWN", "CH_PLUS" to "CHANNEL_UP", "CH_MINUS" to "CHANNEL_DOWN", "MUTE" to "MUTE")) {
            rename("TV_$from", to)
        }
        val arrows = "LEFT" in defs || "RIGHT" in defs
        val names = when (categories.firstOrNull()) {
            Categories.AIR_CONDITIONER, Categories.HEATER -> "TEMP"
            Categories.FAN, Categories.AIR_CARE -> "SPEED"
            Categories.LED_CONTROLLER -> "BRIGHTNESS"
            else -> null
        }
        if (names != null && !arrows) {
            rename("UP", names + "_UP"); rename("PLUS", names + "_UP")
            rename("DOWN", names + "_DOWN"); rename("MINUS", names + "_DOWN")
        }
    }

    fun build(
        id: String, brand: String, model: String, categories: List<String>?, source: String, license: String,
    ): IrProfile? {
        if (defs.isEmpty()) return null
        val cats = categories ?: Categories.forKeys(defs.keys) ?: listOf(Categories.OTHER)
        refine(cats)
        val main = defs.values.filter { it.raw == null }
            .groupingBy { IrEncoder.Target(it.protocol ?: IrProtocol.RAW, it.address ?: 0, it.subAddress ?: 0, it.bits ?: 0) }
            .eachCount().maxByOrNull { it.value }?.key
        val commands = defs.mapValues { (_, d) ->
            val own = IrEncoder.Target(d.protocol ?: IrProtocol.RAW, d.address ?: 0, d.subAddress ?: 0, d.bits ?: 0)
            when {
                d.raw != null -> d
                own == main -> CommandDef(code = d.code)
                else -> d.copy(
                    address = d.address?.takeIf { it != 0 }, subAddress = d.subAddress?.takeIf { it != 0 }, bits = d.bits?.takeIf { it != 0 },
                )
            }
        }
        val p = IrProfile(
            id = id, brand = brand, model = model, categories = cats,
            protocol = main?.protocol ?: IrProtocol.RAW, address = main?.address ?: 0,
            subAddress = main?.subAddress ?: 0, bits = main?.bits ?: 0,
            commands = commands, source = source, license = license,
        )
        return IrEncoder.sanitize(p)
    }
}
