package com.smartir.remote.ui.screens

import com.smartir.remote.data.model.CommandDef
import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.data.repo.ProfileRepository
import com.smartir.remote.domain.Brands
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ir.IrEncoder
import com.smartir.remote.ir.SignalKey

/** The same button taken from another remote; carries everything needed to send it. */
class KeyAlternative(private val owner: IrProfile, private val def: CommandDef) {
    val profileId: String get() = owner.id
    val displayName: String get() = owner.displayName

    /** A profile with only this button, ready for the sender. */
    fun single(cmd: String): IrProfile = owner.copy(commands = mapOf(cmd to def))

    companion object {
        private fun keyOf(p: IrProfile, def: CommandDef): Long? = runCatching { SignalKey.of(IrEncoder.encode(p, def)) }.getOrNull()

        private class Group(var best: KeyAlternative, var bestRank: Int, var count: Int)

        /**
         * Distinct codes that other remotes of the category use for the given buttons. Codes with the
         * protocol and address of this remote come first, then the same brand, then the common ones.
         */
        suspend fun collect(
            repo: ProfileRepository, category: DeviceCategory, main: IrProfile?, cmds: List<String>, limit: Int,
        ): Map<String, List<KeyAlternative>> {
            val family: Set<IrEncoder.Target> = if (main == null) emptySet() else main.commands.values.filter { it.raw == null }.map { IrEncoder.target(main, it) }.toSet()
            val groups = cmds.associateWith { HashMap<Long, Group>() }
            repo.forEachIn(category.scanCategories(true)) { p ->
                if (p.id == main?.id) return@forEachIn
                val rank = if (main != null && p.brand.equals(main.brand, ignoreCase = true)) 1000 else Brands.popularity(p.brand)
                for ((cmd, found) in groups) {
                    val def = p.commands[cmd] ?: continue
                    val key = keyOf(p, def) ?: continue
                    val r = if (def.raw == null && IrEncoder.target(p, def) in family) rank + 5000 else rank
                    val g = found[key]
                    if (g == null) {
                        found[key] = Group(KeyAlternative(p.copy(commands = emptyMap()), def), r, 1)
                    } else {
                        g.count++
                        if (r > g.bestRank) {
                            g.best = KeyAlternative(p.copy(commands = emptyMap()), def)
                            g.bestRank = r
                        }
                    }
                }
            }
            return groups.mapValues { (cmd, found) ->
                if (main != null) main.commands[cmd]?.let { def -> keyOf(main, def)?.let { found.remove(it) } }
                found.values.sortedWith(compareBy<Group>({ if (it.bestRank >= 5000) 0 else if (it.bestRank >= 1000) 1 else 2 }, { -it.count }, { -it.bestRank }, { it.best.profileId }))
                    .take(limit).map { it.best }
            }
        }
    }
}
