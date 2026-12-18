package com.smartir.remote.data.repo

import com.smartir.remote.data.model.IrProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Adds the irdb database to the one inside the app. Runs in an app-wide scope, so leaving the
 * settings screen does not cancel it, and retries dropped connections (inserts are idempotent).
 * The archive is parsed file by file to keep memory small.
 */
@Singleton
class IrdbDownloader @Inject constructor(private val profiles: ProfileRepository) {
    sealed interface State {
        data object Idle : State
        data class Running(val count: Int) : State
        data class Done(val result: ImportResult) : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    fun start() {
        if (_state.value is State.Running) return
        _state.value = State.Running(0)
        scope.launch { _state.value = State.Done(run()) }
    }

    /** The result was shown to the user. */
    fun consume() { _state.compareAndSet(_state.value as? State.Done ?: return, State.Idle) }

    private suspend fun run(): ImportResult {
        var best = ImportResult(0, 0, failed = true)
        for (attempt in 1..3) {
            val r = download()
            if (!r.failed) return r
            if (r.imported > best.imported) best = r
            if (attempt < 3) delay(3000)
        }
        return best
    }

    private suspend fun download(): ImportResult {
        var total = 0
        var skipped = 0
        val buffer = ArrayList<IrProfile>()

        suspend fun flush() {
            val r = profiles.insertProfiles(buffer.toList(), isUser = false)
            total += r.imported; skipped += r.skipped
            buffer.clear()
            _state.value = State.Running(total)
        }

        return try {
            val conn = (URL(ARCHIVE).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000; readTimeout = 60_000
                setRequestProperty("User-Agent", "SmartIrRemote")
            }
            try {
                if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
                ZipInputStream(conn.inputStream.buffered()).use { zip ->
                    while (true) {
                        val e = zip.nextEntry ?: break
                        val parts = e.name.split('/').drop(1) // drop the root folder of the archive
                        if (e.isDirectory || !e.name.endsWith(".csv", ignoreCase = true) || parts.firstOrNull() != "codes") continue
                        IrdbCsvParser.parse(String(zip.readBytes(), Charsets.UTF_8), parts)?.let { buffer += it }
                        if (buffer.size >= 300) flush()
                    }
                }
                flush()
                ImportResult(total, skipped)
            } finally {
                conn.disconnect()
            }
        } catch (e: IOException) {
            ImportResult(total, skipped, failed = true)
        }
    }

    private companion object {
        const val ARCHIVE = "https://codeload.github.com/probonopd/irdb/zip/refs/heads/master"
    }
}
