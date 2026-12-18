package com.smartir.remote.scan

import com.smartir.remote.ir.IrException
import com.smartir.remote.ir.IrTransmitter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs

enum class ScanStatus { IDLE, RUNNING, PAUSED, FOUND, STOPPED, FINISHED, ERROR }

data class ScanState(
    val status: ScanStatus = ScanStatus.IDLE,
    val total: Int = 0,
    /** index of the last transmitted target, -1 when nothing was sent yet */
    val sentIndex: Int = -1,
    val maxSent: Int = -1,
    val elapsedMs: Long = 0,
    /** time from the start of one code to the start of the next one */
    val delayMs: Long = ScanEngine.DEFAULT_DELAY_MS,
    /** most recently transmitted indices, oldest first */
    val recent: List<Int> = emptyList(),
    /** after FOUND: targets to check, the most likely one first */
    val candidates: List<Int> = emptyList(),
    /** position inside [candidates] */
    val candidate: Int = 0,
    /** codes the phone refused to send and that were skipped */
    val skipped: Int = 0,
    val error: String? = null,
) {
    val tested: Int get() = maxSent + 1
    val progress: Float get() = if (total == 0) 0f else tested.toFloat() / total
    val remainingMs: Long? get() =
        if (status == ScanStatus.RUNNING && total > 0) (total - (sentIndex + 1)).coerceAtLeast(0) * delayMs else null
    val candidateIndex: Int? get() = candidates.getOrNull(candidate)
}

/**
 * Sequential scan engine. Only transmits after an explicit user action. Transmissions are serialised
 * by a mutex and a short pause always separates two codes, so signals cannot overlap.
 *
 * Fast scanning means the reaction comes a few codes late. [found] therefore prepares a list of
 * candidates, starting with the code that was most likely on air when the user reacted.
 */
class ScanEngine(
    private val transmitter: IrTransmitter,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.Default,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val _state = MutableStateFlow(ScanState())
    val state: StateFlow<ScanState> = _state.asStateFlow()

    private var targets: List<ScanTarget> = emptyList()
    private var loopJob: Job? = null
    private var tickJob: Job? = null
    private val sendLock = Mutex()
    private var failuresInRow = 0

    fun load(newTargets: List<ScanTarget>, delayMs: Long, startIndex: Int = -1) {
        cancelJobs()
        targets = newTargets
        val s = startIndex.coerceIn(-1, newTargets.size - 1)
        _state.value = ScanState(
            status = if (s >= 0) ScanStatus.PAUSED else ScanStatus.IDLE,
            total = newTargets.size, sentIndex = s, maxSent = s,
            delayMs = delayMs.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS),
        )
    }

    fun setDelay(ms: Long) = _state.update { it.copy(delayMs = ms.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)) }

    fun start() {
        if (_state.value.status == ScanStatus.RUNNING || targets.isEmpty()) return
        failuresInRow = 0
        _state.update { ScanState(status = ScanStatus.RUNNING, total = it.total, delayMs = it.delayMs) }
        launchLoop()
    }

    fun resume() {
        val s = _state.value.status
        if (s == ScanStatus.PAUSED || s == ScanStatus.FOUND || (s == ScanStatus.ERROR && _state.value.sentIndex >= 0)) {
            failuresInRow = 0
            _state.update { it.copy(status = ScanStatus.RUNNING, error = null, candidates = emptyList(), candidate = 0) }
            launchLoop()
        }
    }

    fun pause() {
        if (_state.value.status == ScanStatus.RUNNING) {
            cancelJobs()
            _state.update { it.copy(status = ScanStatus.PAUSED) }
        }
    }

    fun stop() {
        cancelJobs()
        _state.update { it.copy(status = ScanStatus.STOPPED, sentIndex = -1, maxSent = -1, recent = emptyList(), candidates = emptyList(), candidate = 0) }
    }

    /** FOUND IT: stops transmission immediately and lists the codes that may have worked. */
    fun found() {
        val s = _state.value
        if ((s.status != ScanStatus.RUNNING && s.status != ScanStatus.PAUSED) || s.recent.isEmpty()) return
        cancelJobs()
        _state.update { st ->
            val newestFirst = st.recent.asReversed()
            val likely = if (s.status == ScanStatus.RUNNING) (REACTION_MS / st.delayMs).toInt().coerceAtMost(newestFirst.size - 1) else 0
            val ordered = newestFirst.withIndex().sortedBy { (i, _) -> abs(i - likely) * 2 + if (i < likely) 1 else 0 }.map { it.value }
            st.copy(status = ScanStatus.FOUND, candidates = ordered, candidate = 0)
        }
    }

    /** Sends the current candidate again. */
    fun testCandidate() { _state.value.candidateIndex?.let { manual(it) } }

    /** "No, not this one": moves to the next candidate and sends it. */
    fun nextCandidate() {
        _state.update { it.copy(candidate = (it.candidate + 1).coerceAtMost((it.candidates.size - 1).coerceAtLeast(0))) }
        testCandidate()
    }

    fun previousCandidate() {
        _state.update { it.copy(candidate = (it.candidate - 1).coerceAtLeast(0)) }
        testCandidate()
    }

    fun next() = manual(_state.value.sentIndex + 1)
    fun previous() = manual(_state.value.sentIndex - 1)
    fun retest() = manual(_state.value.sentIndex)

    private fun manual(i: Int) {
        if (_state.value.status == ScanStatus.RUNNING || i !in targets.indices) return
        scope.launch { sendAt(i) }
    }

    private fun cancelJobs() {
        loopJob?.cancel(); tickJob?.cancel()
        loopJob = null; tickJob = null
    }

    private fun launchLoop() {
        cancelJobs()
        tickJob = scope.launch {
            while (true) {
                delay(TICK_MS)
                _state.update { if (it.status == ScanStatus.RUNNING) it.copy(elapsedMs = it.elapsedMs + TICK_MS) else it }
            }
        }
        loopJob = scope.launch {
            while (true) {
                val next = _state.value.sentIndex + 1
                if (next >= targets.size) {
                    tickJob?.cancel()
                    _state.update { it.copy(status = ScanStatus.FINISHED) }
                    break
                }
                val used = sendAt(next)
                if (_state.value.status == ScanStatus.ERROR) { tickJob?.cancel(); break }
                delay((_state.value.delayMs - used).coerceAtLeast(0))
            }
        }
    }

    /** @return how long this code occupied the transmitter, including the pause after it */
    private suspend fun sendAt(i: Int): Long {
        val t = targets.getOrNull(i) ?: return 0
        return sendLock.withLock {
            // Not cancellable: once the signal is out it must be recorded, otherwise FOUND IT
            // could miss the code that was just transmitted.
            val (ok, spent) = withContext(NonCancellable + io) {
                val started = clock()
                val ok = try {
                    transmitter.transmit(t.signal)
                    true
                } catch (e: IrException) {
                    onFailure(i, e)
                    false
                }
                if (ok) {
                    failuresInRow = 0
                    _state.update { s ->
                        s.copy(
                            sentIndex = i, maxSent = maxOf(s.maxSent, i), error = null,
                            recent = (s.recent.filter { it != i } + i).takeLast(RECENT_SIZE),
                        )
                    }
                }
                ok to (clock() - started).coerceAtLeast(0)
            }
            if (!ok) return@withLock spent
            // Most phones block until the signal has been sent, some return at once: wait only for
            // the part that is still on air, plus the silence receivers need between two codes.
            val rest = (t.signal.durationMs - spent).coerceAtLeast(0) + GAP_MS
            delay(rest)
            spent + rest
        }
    }

    /** One code the phone cannot send must not end the scan; several in a row mean the emitter is gone. */
    private fun onFailure(i: Int, e: IrException) {
        failuresInRow++
        _state.update { s ->
            val moved = s.copy(sentIndex = i, maxSent = maxOf(s.maxSent, i), skipped = s.skipped + 1)
            if (failuresInRow >= MAX_FAILURES || s.status != ScanStatus.RUNNING) {
                moved.copy(status = if (s.status == ScanStatus.RUNNING) ScanStatus.ERROR else s.status, error = e.message)
            } else moved
        }
    }

    companion object {
        /** Codes last 25-110 ms; below this period they would run into each other. */
        const val MIN_DELAY_MS = 120L
        const val DEFAULT_DELAY_MS = 400L
        const val MAX_DELAY_MS = 10_000L
        const val RECENT_SIZE = 24
        const val TICK_MS = 200L
        const val GAP_MS = 40L

        /** Typical time between a visible reaction and the tap on FOUND IT. */
        const val REACTION_MS = 650L
        const val MAX_FAILURES = 5
    }
}
