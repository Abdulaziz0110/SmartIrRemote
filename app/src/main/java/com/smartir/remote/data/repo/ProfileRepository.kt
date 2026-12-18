package com.smartir.remote.data.repo

import android.content.Context
import com.smartir.remote.data.AppJson
import com.smartir.remote.data.db.BrandCount
import com.smartir.remote.data.db.ProfileDao
import com.smartir.remote.data.db.ProfileEntity
import com.smartir.remote.data.db.ProfileHit
import com.smartir.remote.data.db.toEntity
import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.ir.IrEncoder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.Writer
import javax.inject.Inject
import javax.inject.Singleton

/** @param failed true when the file or the connection could not be read at all */
data class ImportResult(val imported: Int, val skipped: Int, val failed: Boolean = false)

@Singleton
class ProfileRepository @Inject constructor(
    private val dao: ProfileDao,
    @ApplicationContext private val ctx: Context,
    private val settings: SettingsStore,
) {
    private val seedLock = Mutex()
    private val _seeding = MutableStateFlow(false)

    /** true while the bundled database is being copied (first launch or after an update) */
    val seeding: StateFlow<Boolean> = _seeding.asStateFlow()
    @Volatile private var seeded = false

    suspend fun ensureSeeded() {
        if (seeded) return
        seedLock.withLock {
            if (seeded) return
            withContext(Dispatchers.IO) { seed() }
            seeded = true
        }
    }

    private suspend fun seed() {
        ctx.assets.open("profiles/" + ProfileBundle.FILE).bufferedReader().use { r ->
            val header = ProfileBundle.parseHeader(r.readLine().orEmpty()) ?: throw IOException("bundled database is damaged")
            if (settings.seedSignature() == header.signature) return
            _seeding.value = true
            try {
                dao.deleteUnused(FlipperIrParser.SOURCE)
                val batch = ArrayList<ProfileEntity>(BATCH)
                while (true) {
                    val line = r.readLine() ?: break
                    val row = ProfileBundle.parseLine(line) ?: continue
                    batch += ProfileEntity(
                        id = row.id, brand = row.brand, model = row.model, categories = row.categories, protocol = row.protocol,
                        address = row.address, subAddress = row.subAddress, bits = row.bits, commandsJson = row.commandsJson,
                        source = FlipperIrParser.SOURCE, license = FlipperIrParser.LICENSE, notes = "", isUser = false,
                    )
                    if (batch.size >= BATCH) { dao.insertAll(batch); batch.clear() }
                }
                if (batch.isNotEmpty()) dao.insertAll(batch)
                settings.setSeedSignature(header.signature)
            } finally {
                _seeding.value = false
            }
        }
    }

    /**
     * Visits every profile of the categories in small pages, so that memory use does not grow with
     * the size of the database. [block] runs on a background thread.
     */
    suspend fun forEachIn(categories: Set<String>, block: (IrProfile) -> Unit) {
        ensureSeeded()
        withContext(Dispatchers.Default) {
            val seen = HashSet<String>()
            for (c in categories) {
                var after = ""
                while (true) {
                    val page = dao.pageOfCategory(c, after, PAGE)
                    if (page.isEmpty()) break
                    for (e in page) if (seen.add(e.id)) e.toModel()?.let(block)
                    after = page[page.size - 1].id
                }
            }
        }
    }

    fun observeCategoryCounts(): Flow<Map<String, Int>> = dao.observeCategories().map { rows ->
        val m = HashMap<String, Int>()
        for (r in rows) for (c in r.categories.split(',')) if (c.isNotBlank()) m[c] = (m[c] ?: 0) + r.n
        m
    }

    suspend fun brands(category: String): List<BrandCount> { ensureSeeded(); return dao.brands(category) }
    suspend fun models(category: String, brand: String): List<ProfileHit> { ensureSeeded(); return dao.models(category, brand) }

    /** Every word must occur in the brand or the model: "samsung ue40". */
    suspend fun search(q: String): List<ProfileHit> {
        ensureSeeded()
        val words = q.replace("%", " ").replace("_", " ").trim().split(Regex("\\s+"))
        return dao.search(words[0], words.getOrElse(1) { "" }, words.drop(2).joinToString(" "))
    }

    fun observeCount() = dao.observeCount()
    fun observeBrandCount() = dao.observeBrandCount()

    /** Buttons that cannot be sent are left out; a remote without any usable button is skipped. */
    suspend fun insertProfiles(list: List<IrProfile>, isUser: Boolean): ImportResult {
        val valid = list.mapNotNull { IrEncoder.sanitize(it) }
        dao.insertAll(valid.map { it.toEntity(isUser) })
        return ImportResult(valid.size, list.size - valid.size)
    }

    suspend fun getById(id: String): IrProfile? { ensureSeeded(); return dao.getById(id)?.toModel() }

    suspend fun importText(text: String, isUser: Boolean = true): ImportResult {
        ensureSeeded()
        val parsed = runCatching { ProfileJson.parse(text) }.getOrNull() ?: return ImportResult(0, 0, failed = true)
        val r = insertProfiles(parsed.profiles, isUser)
        return ImportResult(r.imported, r.skipped + parsed.skipped)
    }

    /** Streams one-profile-per-line exports (low memory); any other JSON layout is parsed in full. */
    suspend fun importStream(open: () -> InputStream?): ImportResult = withContext(Dispatchers.IO) {
        ensureSeeded()
        val failed = ImportResult(0, 0, failed = true)
        val head = open()?.bufferedReader()?.use { it.readLine() } ?: return@withContext failed
        if (!head.trimEnd().endsWith("\"profiles\":[")) {
            val text = open()?.bufferedReader()?.use { it.readText() } ?: return@withContext failed
            return@withContext importText(text)
        }
        var imported = 0
        var skipped = 0
        val batch = ArrayList<IrProfile>()
        suspend fun flush() {
            val r = insertProfiles(batch.toList(), isUser = true)
            imported += r.imported; skipped += r.skipped
            batch.clear()
        }
        val input = open() ?: return@withContext failed
        input.bufferedReader().use { r ->
            r.readLine() // header
            while (true) {
                val t = (r.readLine() ?: break).trim().removeSuffix(",")
                if (t.startsWith("]")) break
                if (!t.startsWith("{")) continue
                val p = runCatching { AppJson.decodeFromString(IrProfile.serializer(), t) }.getOrNull()
                if (p == null) skipped++ else batch += p
                if (batch.size >= BATCH) flush()
            }
        }
        flush()
        ImportResult(imported, skipped)
    }

    /** Writes the WHOLE profile database, one profile per line, page by page. Returns the count. */
    suspend fun exportAll(out: Writer): Int = withContext(Dispatchers.IO) {
        ensureSeeded()
        out.write("{\"schema\":1,\"source\":\"Smart IR Remote export\",\"license\":\"\",\"profiles\":[\n")
        var n = 0
        var after = ""
        while (true) {
            val page = dao.page(after, PAGE)
            if (page.isEmpty()) break
            for (e in page) {
                val p = e.toModel() ?: continue
                if (n > 0) out.write(",\n")
                out.write(AppJson.encodeToString(IrProfile.serializer(), p))
                n++
            }
            after = page[page.size - 1].id
        }
        out.write("\n]}\n")
        out.flush()
        n
    }

    suspend fun userProfiles(): List<IrProfile> = dao.getUser().mapNotNull { it.toModel() }

    private companion object {
        const val BATCH = 300
        const val PAGE = 200
    }
}
