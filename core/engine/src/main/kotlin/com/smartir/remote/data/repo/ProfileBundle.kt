package com.smartir.remote.data.repo

import com.smartir.remote.data.AppJson
import com.smartir.remote.data.model.CommandDef
import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.ir.IrProtocol
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Text format of the database inside the APK: a header line, then one profile per line with
 * tab-separated columns. The commands column is stored in the database unchanged, so the first
 * launch does not have to decode thousands of JSON objects.
 */
object ProfileBundle {
    const val FILE = "bundle.tsv"
    private const val MAGIC = "#smartir-db"

    class Row(
        val id: String, val brand: String, val model: String, val categories: String, val protocol: String,
        val address: Int, val subAddress: Int, val bits: Int, val commandsJson: String,
    )

    class Header(val signature: String, val count: Int)

    private val commandsSerializer = MapSerializer(String.serializer(), CommandDef.serializer())

    fun encodeCommands(commands: Map<String, CommandDef>): String = AppJson.encodeToString(commandsSerializer, commands)
    fun decodeCommands(json: String): Map<String, CommandDef> = AppJson.decodeFromString(commandsSerializer, json)

    fun header(signature: String, count: Int) = "$MAGIC\t$signature\t$count"

    fun parseHeader(line: String): Header? {
        val c = line.split('\t')
        if (c.size != 3 || c[0] != MAGIC) return null
        return Header(c[1], c[2].toIntOrNull() ?: return null)
    }

    private fun text(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    fun line(p: IrProfile): String = listOf(
        text(p.id), text(p.brand), text(p.model), p.categories.joinToString(","), p.protocol.name,
        p.address.toString(), p.subAddress.toString(), p.bits.toString(), encodeCommands(p.commands),
    ).joinToString("\t")

    /** Null for a damaged line. */
    fun parseLine(line: String): Row? {
        val c = line.split('\t', limit = 9)
        if (c.size != 9) return null
        return Row(
            c[0], c[1], c[2], c[3], c[4],
            c[5].toIntOrNull() ?: return null, c[6].toIntOrNull() ?: return null, c[7].toIntOrNull() ?: return null, c[8],
        )
    }

    fun toProfile(r: Row, source: String, license: String) = IrProfile(
        id = r.id, brand = r.brand, model = r.model, categories = r.categories.split(','),
        protocol = IrProtocol.valueOf(r.protocol), address = r.address, subAddress = r.subAddress, bits = r.bits,
        commands = decodeCommands(r.commandsJson), source = source, license = license,
    )
}
