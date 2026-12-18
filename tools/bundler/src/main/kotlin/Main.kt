package com.smartir.bundler

import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.data.repo.FlipperIrParser
import com.smartir.remote.data.repo.IrdbCsvParser
import com.smartir.remote.data.repo.ProfileBundle
import com.smartir.remote.data.repo.ProfileJson
import com.smartir.remote.domain.Categories
import com.smartir.remote.domain.Cmd
import com.smartir.remote.ir.IrEncoder
import com.smartir.remote.ir.IrProtocol
import com.smartir.remote.ir.SignalKey
import com.smartir.remote.scan.ScanPlanner
import java.io.File
import java.security.MessageDigest
import kotlin.system.exitProcess

/**
 * Builds the database that ships inside the APK from a checkout of Flipper-IRDB (CC0-1.0).
 *
 *     ./gradlew :tools:bundler:run --args="<Flipper-IRDB> <output dir> [<irdb checkout, only for a report>]"
 */
fun main(args: Array<String>) {
    if (args.size < 2) {
        System.err.println("usage: bundler <Flipper-IRDB> <output dir> [<irdb>]")
        exitProcess(2)
    }
    val root = File(args[0])
    val skipped = HashMap<String, Int>()
    val parsed = ArrayList<Pair<IrProfile, Boolean>>() // profile to "device type comes from the folder"
    root.walkTopDown().filter { it.isFile && it.extension.equals("ir", ignoreCase = true) }.sortedBy { it.path }.forEach { f ->
        val parts = f.relativeTo(root).invariantSeparatorsPath.split('/')
        FlipperIrParser.parse(f.readText(), parts, skipped = skipped)?.let { parsed += it to FlipperIrParser.hasTrustedCategory(parts) }
    }
    check(parsed.size > 3000) { "Only ${parsed.size} remotes parsed: wrong folder?" }

    val starter = ProfileJson.parse(object {}.javaClass.getResource("/starter_tv.json")?.readText() ?: error("starter_tv.json is missing")).profiles
    val learned = starter + learnCategories(parsed, parsed.filter { it.second }.map { it.first })
    val unique = dropDuplicates(learned)
    val ids = HashSet<String>()
    val result = unique.filter { it.commands.size >= 2 && ids.add(it.id) }
        .sortedWith(compareBy({ it.brand.lowercase() }, { it.id }))
    result.forEach { p -> IrEncoder.validate(p)?.let { error(it) } }

    val lines = result.map { ProfileBundle.line(it) }
    val digest = MessageDigest.getInstance("SHA-256")
    lines.forEach { digest.update(it.toByteArray()); digest.update(10) }
    val signature = digest.digest().take(8).joinToString("") { "%02x".format(it) }
    val out = File(args[1]).apply { mkdirs() }.resolve(ProfileBundle.FILE)
    out.bufferedWriter().use { w ->
        w.write(ProfileBundle.header(signature, lines.size)); w.write("\n")
        lines.forEach { w.write(it); w.write("\n") }
    }
    println("REPORT bundle ${out.length() / 1024} KB, ${result.size} remotes, ${result.map { it.brand }.distinct().size} brands (parsed ${parsed.size}, duplicates ${learned.size - unique.size})")
    println("REPORT skipped signals $skipped")
    report("flipper", result)

    args.getOrNull(2)?.let { path ->
        val irdb = File(path)
        val bad = HashMap<String, Int>()
        val list = irdb.resolve("codes").walkTopDown().filter { it.isFile && it.extension == "csv" }.sortedBy { it.path }
            .mapNotNull { IrdbCsvParser.parse(it.readText(), it.relativeTo(irdb).invariantSeparatorsPath.split('/'), skipped = bad) }.toList()
        println("REPORT irdb ${list.size} remotes, ${list.map { it.id }.distinct().size} ids, skipped ${bad.entries.sortedByDescending { it.value }.take(12)}")
        report("irdb", list)
        crossCheck(result, list)
    }
}

private fun report(name: String, list: List<IrProfile>) {
    println("REPORT $name categories ${list.flatMap { it.categories }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }}")
    val commands = list.flatMap { p -> p.commands.values.map { IrEncoder.target(p, it).protocol } }
    println("REPORT $name buttons ${commands.size}: ${commands.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }}")
    val raw = list.sumOf { p -> p.commands.values.sumOf { it.raw?.size ?: 0 } }
    println("REPORT $name raw values $raw, biggest commands column ${list.maxOf { ProfileBundle.encodeCommands(it.commands).length }}")
    println("REPORT $name brands ${list.groupingBy { it.brand }.eachCount().entries.sortedByDescending { it.value }.take(30)}")
    val tests = mapOf(
        Categories.TV to listOf(Cmd.VOLUME_UP, Cmd.MUTE, Cmd.CHANNEL_UP, Cmd.MENU),
        Categories.AIR_CONDITIONER to listOf(Cmd.TEMP_UP, "COOL_23", "COOL", "COOL_LO", Cmd.FAN_SPEED, Cmd.MODE, "POWER_ON", Cmd.POWER),
        Categories.FAN to listOf(Cmd.SPEED_UP, Cmd.FAN_SPEED, Cmd.SWING, Cmd.POWER),
        Categories.LED_CONTROLLER to listOf(Cmd.BRIGHTNESS_UP, "RED", "POWER_ON", Cmd.POWER),
        Categories.PROJECTOR to listOf(Cmd.MENU, Cmd.VOLUME_UP, Cmd.UP),
        Categories.AUDIO to listOf(Cmd.VOLUME_UP, Cmd.MUTE),
        Categories.SET_TOP_BOX to listOf(Cmd.MENU, Cmd.CHANNEL_UP, Cmd.OK),
    )
    for ((cat, cmds) in tests) {
        val t = ScanPlanner.build(list, cat, setOf(cat), cmds, Cmd.AUTO, allowPower = true)
        val inCat = list.count { cat in it.categories }
        println("REPORT $name scan $cat: $inCat remotes -> ${t.size} signals covering ${t.sumOf { it.profileCount }}; first 30 cover ${t.take(30).sumOf { it.profileCount }}; top ${t.take(8).map { "${it.displayName} x${it.profileCount}" }}")
    }
}

/** How many irdb buttons are confirmed by the same signal under the same name in Flipper-IRDB. */
private fun crossCheck(flipper: List<IrProfile>, irdb: List<IrProfile>) {
    val known = HashSet<Pair<String, Long>>()
    for (p in flipper) for ((k, d) in p.commands) known += k to SignalKey.of(IrEncoder.encode(p, d))
    val all = HashMap<IrProtocol, Int>()
    val same = HashMap<IrProtocol, Int>()
    for (p in irdb) for ((k, d) in p.commands) {
        val proto = IrEncoder.target(p, d).protocol
        all.merge(proto, 1, Int::plus)
        if ((k to SignalKey.of(IrEncoder.encode(p, d))) in known) same.merge(proto, 1, Int::plus)
    }
    println("REPORT cross-check irdb buttons confirmed by captures: ${all.entries.sortedByDescending { it.value }.map { "${it.key} ${same[it.key] ?: 0}/${it.value}" }}")
}

/**
 * Remotes whose folder does not name a device type get it from remotes with the same protocol and
 * address, because manufacturers use one address per kind of device.
 */
private fun learnCategories(all: List<Pair<IrProfile, Boolean>>, trusted: List<IrProfile>): List<IrProfile> {
    val votes = HashMap<IrEncoder.Target, HashMap<List<String>, Int>>()
    for (p in trusted) {
        val targets = p.commands.values.filter { it.raw == null }.map { IrEncoder.target(p, it) }.toSet()
        for (t in targets) votes.getOrPut(t) { HashMap() }.merge(p.categories, 1, Int::plus)
    }
    var changed = 0
    val out = all.map { (p, isTrusted) ->
        if (isTrusted || p.categories != listOf(Categories.OTHER)) return@map p
        val sum = HashMap<List<String>, Int>()
        for (d in p.commands.values) {
            if (d.raw != null) continue
            votes[IrEncoder.target(p, d)]?.forEach { (c, n) -> sum.merge(c, n, Int::plus) }
        }
        val total = sum.values.sum()
        val best = sum.maxByOrNull { it.value } ?: return@map p
        if (best.key == listOf(Categories.OTHER) || best.value * 10 < total * 6) return@map p
        changed++
        p.copy(categories = best.key)
    }
    println("REPORT device type learned for $changed remotes")
    return out
}

/** Removes a remote when another one of the same brand and type already has all of its buttons. */
private fun dropDuplicates(list: List<IrProfile>): List<IrProfile> {
    class Entry(val profile: IrProfile, val keys: Set<Pair<String, Long>>)
    val out = ArrayList<IrProfile>()
    for ((_, group) in list.groupBy { it.brand.lowercase() to it.categories }) {
        val kept = ArrayList<Entry>()
        val entries = group.map { p -> Entry(p, p.commands.map { (k, d) -> k to SignalKey.of(IrEncoder.encode(p, d)) }.toSet()) }
            .sortedWith(compareBy<Entry>({ -it.keys.size }, { it.profile.id }))
        for (e in entries) if (kept.none { it.keys.containsAll(e.keys) }) kept += e
        kept.mapTo(out) { it.profile }
    }
    return out
}
