package com.smartir.remote.scan

import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.domain.Brands
import com.smartir.remote.domain.Cmd
import com.smartir.remote.ir.IrEncoder
import com.smartir.remote.ir.IrProtocol
import com.smartir.remote.ir.IrSignal
import com.smartir.remote.ir.SignalKey

/** One distinct signal to try, and the fullest profile that uses it. */
class ScanTarget(
    val profileId: String,
    val brand: String,
    val model: String,
    val protocol: IrProtocol,
    val command: String,
    val signal: IrSignal,
    /** brands that use exactly this signal, most popular first */
    val brands: List<String> = listOf(brand),
    val profileCount: Int = 1,
) {
    val displayName: String get() = if (model.isBlank()) brand else "$brand $model"
}

/**
 * Builds the finite, ordered list of known signals to test (no random brute force). Profiles are added
 * one by one, so the caller never has to keep the whole database in memory. Equal signals are tested
 * once, and signals shared by many remotes and popular brands come first: that is what makes the
 * right code turn up early.
 *
 * @param own the category the user picked; its profiles are tested before the related categories
 * @param testCommands safe commands of the category in order of preference, used by [Cmd.AUTO]
 * @param allowPower the user explicitly agreed to switch devices on and off while scanning
 */
class ScanPlanner(
    private val own: String,
    private val categories: Set<String>,
    private val testCommands: List<String>,
    private val command: String,
    brand: String = "",
    private val allowPower: Boolean = false,
) {
    private class Group(val signal: IrSignal, val command: String) {
        val brands = HashSet<String>()
        var profiles = 0
        var own = false
        var bestScore = -1
        var bestId = ""
        var bestBrand = ""
        var bestModel = ""
        var bestProtocol = IrProtocol.RAW

        val weight: Int get() = profiles + brands.size * 3 + brands.maxOf { Brands.popularity(it) } * 2
    }

    private val brandFilter = brand.trim()
    private val groups = HashMap<Long, Group>()

    init {
        require(allowed(command)) { "Command $command is not allowed in auto scan" }
    }

    private fun allowed(c: String) = !Cmd.isDangerous(c) || (allowPower && Cmd.isPower(c))

    fun commandFor(keys: Set<String>): String? =
        if (command == Cmd.AUTO) testCommands.firstOrNull { it in keys && allowed(it) } else command.takeIf { it in keys }

    /** @param completeness see [Cmd.completeness]; given separately when [p] carries only some of its buttons */
    fun add(p: IrProfile, completeness: Int = Cmd.completeness(p.commands.keys)) {
        if (p.categories.none { it in categories }) return
        if (brandFilter.isNotEmpty() && !p.brand.contains(brandFilter, ignoreCase = true)) return
        val cmd = commandFor(p.commands.keys) ?: return
        val def = p.commands[cmd] ?: return
        if (IrEncoder.validate(p, cmd, def) != null) return
        val signal = IrEncoder.encode(p, def)
        val g = groups.getOrPut(SignalKey.of(signal)) { Group(signal, cmd) }
        g.profiles++
        g.brands.add(p.brand)
        if (own in p.categories) g.own = true
        val score = completeness + Brands.popularity(p.brand) + if (own in p.categories) 20 else 0
        if (score > g.bestScore || (score == g.bestScore && p.id < g.bestId)) {
            g.bestScore = score
            g.bestId = p.id
            g.bestBrand = p.brand
            g.bestModel = p.model
            g.bestProtocol = IrEncoder.target(p, def).protocol
        }
    }

    fun build(): List<ScanTarget> = groups.values
        .sortedWith(compareBy<Group>({ if (it.own) 0 else 1 }, { -it.weight }, { it.bestBrand }, { it.bestId }))
        .map { g ->
            ScanTarget(
                g.bestId, g.bestBrand, g.bestModel, g.bestProtocol, g.command, g.signal,
                brands = g.brands.sortedWith(compareBy<String>({ -Brands.popularity(it) }, { it })),
                profileCount = g.profiles,
            )
        }

    companion object {
        /** Convenience for small lists and tests. */
        fun build(
            profiles: Iterable<IrProfile>, own: String, categories: Set<String>, testCommands: List<String>,
            command: String, brand: String = "", allowPower: Boolean = false,
        ): List<ScanTarget> {
            val planner = ScanPlanner(own, categories, testCommands, command, brand, allowPower)
            for (p in profiles) planner.add(p)
            return planner.build()
        }
    }
}
