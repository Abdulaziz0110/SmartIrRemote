package com.smartir.remote.ui.screens

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartir.remote.R
import com.smartir.remote.data.db.HistoryDao
import com.smartir.remote.data.db.ScanHistoryEntity
import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.data.repo.ProfileRepository
import com.smartir.remote.data.repo.ScanSession
import com.smartir.remote.data.repo.SettingsStore
import com.smartir.remote.domain.Cmd
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ir.IrTransmitter
import com.smartir.remote.scan.ScanEngine
import com.smartir.remote.scan.ScanPlanner
import com.smartir.remote.scan.ScanState
import com.smartir.remote.scan.ScanStatus
import com.smartir.remote.scan.ScanTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ScanSetup(
    val loading: Boolean = true,
    /** number of distinct signals that will be tested */
    val count: Int = 0,
    /** number of remotes those signals stand for */
    val remotes: Int = 0,
    val command: String = Cmd.AUTO,
    /** test button -> number of remotes that have it, in display order */
    val commandCounts: Map<String, Int> = emptyMap(),
    val delayMs: Long = ScanEngine.DEFAULT_DELAY_MS,
    val includeRelated: Boolean = true,
    val allowPower: Boolean = false,
    /** interrupted session that can be continued */
    val recover: ScanSession? = null,
)

@HiltViewModel
class ScanViewModel @Inject constructor(
    saved: SavedStateHandle,
    transmitter: IrTransmitter,
    private val profiles: ProfileRepository,
    private val settings: SettingsStore,
    private val history: HistoryDao,
) : ViewModel() {
    data class Speed(@StringRes val label: Int, val ms: Long)

    val category: DeviceCategory = DeviceCategory.of(saved.get<String>("category"))
    val brand: String = saved.get<String>("brand").orEmpty()
    val hasIr: Boolean = transmitter.isAvailable
    val engine = ScanEngine(transmitter, viewModelScope)

    /** Air conditioners need time to answer with a beep, everything else can be tested very fast. */
    val speeds: List<Speed> =
        if (category.stateful) listOf(Speed(R.string.speed_fast, 700), Speed(R.string.speed_normal, 1500), Speed(R.string.speed_slow, 3000))
        else listOf(Speed(R.string.speed_turbo, 150), Speed(R.string.speed_fast, 250), Speed(R.string.speed_normal, 400), Speed(R.string.speed_medium, 800), Speed(R.string.speed_slow, 1500))

    private val _setup = MutableStateFlow(ScanSetup(delayMs = closest(category.recommendedDelayMs), allowPower = category.powerByDefault))
    val setup: StateFlow<ScanSetup> = _setup.asStateFlow()

    /** Only the test buttons of each profile are kept in memory. */
    private class Pooled(val profile: IrProfile, val completeness: Int)

    private var pool: List<Pooled> = emptyList()
    @Volatile private var targets: List<ScanTarget> = emptyList()
    private var rebuildJob: Job? = null

    init {
        viewModelScope.launch {
            val session = settings.session()?.takeIf { it.category == category.name && it.brand == brand }
            if (!category.stateful) settings.scanDelay()?.let { d -> _setup.update { it.copy(delayMs = closest(d)) } }
            val tests = category.testCommands.toSet()
            val list = ArrayList<Pooled>()
            profiles.forEachIn(category.scanCategories(true)) { p ->
                if (brand.isEmpty() || p.brand.equals(brand, ignoreCase = true)) {
                    list += Pooled(p.copy(commands = p.commands.filterKeys { it in tests }), Cmd.completeness(p.commands.keys))
                }
            }
            pool = list
            _setup.update { it.copy(recover = session) }
            rebuild()
        }
        viewModelScope.launch { trackEngine() }
    }

    private fun closest(ms: Long): Long = speeds.minBy { kotlin.math.abs(it.ms - ms) }.ms

    private fun rebuild(resumeAt: ScanSession? = null) {
        rebuildJob?.cancel()
        rebuildJob = viewModelScope.launch {
            _setup.update { it.copy(loading = true) }
            val s = _setup.value
            val cats = category.scanCategories(s.includeRelated)
            val (counts, list) = withContext(Dispatchers.Default) {
                val usable = category.testCommands.filter { s.allowPower || !Cmd.isPower(it) }
                val inCats = pool.filter { e -> e.profile.categories.any { it in cats } }
                val counts = LinkedHashMap<String, Int>()
                counts[Cmd.AUTO] = inCats.count { e -> usable.any { it in e.profile.commands } }
                for (c in usable) {
                    val n = inCats.count { c in it.profile.commands }
                    if (n > 0) counts[c] = n
                }
                val command = if (s.command in counts) s.command else Cmd.AUTO
                val planner = ScanPlanner(category.name, cats, category.testCommands, command, allowPower = s.allowPower)
                for (e in inCats) planner.add(e.profile, e.completeness)
                counts to planner.build()
            }
            targets = list
            val start = resumeAt?.let { r -> list.indexOfFirst { it.profileId == r.profileId }.takeIf { it >= 0 } ?: r.index } ?: -1
            engine.load(list, s.delayMs, start)
            _setup.update {
                it.copy(
                    loading = false, count = list.size, remotes = list.sumOf { t -> t.profileCount }, commandCounts = counts,
                    command = if (it.command in counts) it.command else Cmd.AUTO,
                )
            }
        }
    }

    fun setCommand(c: String) {
        if (c == _setup.value.command) return
        _setup.update { it.copy(command = c) }
        rebuild()
    }

    fun setRelated(v: Boolean) { _setup.update { it.copy(includeRelated = v) }; rebuild() }
    fun setAllowPower(v: Boolean) { _setup.update { it.copy(allowPower = v) }; rebuild() }

    fun setDelay(ms: Long) {
        _setup.update { it.copy(delayMs = ms) }
        engine.setDelay(ms)
        if (!category.stateful) viewModelScope.launch { settings.setScanDelay(ms) }
    }

    fun start() {
        _setup.update { it.copy(recover = null) }
        engine.start()
    }

    fun resumeSession() {
        val r = _setup.value.recover ?: return
        _setup.update {
            it.copy(command = r.command, delayMs = closest(r.delayMs), includeRelated = r.includeRelated, allowPower = r.allowPower, recover = null)
        }
        rebuild(resumeAt = r)
    }

    fun targetAt(index: Int): ScanTarget? = targets.getOrNull(index)

    /** The user recognised the current candidate. Returns its profile id. */
    fun accept(): String? {
        val st = engine.state.value
        val t = st.candidateIndex?.let { targetAt(it) } ?: return null
        viewModelScope.launch { record(st, "FOUND", t.displayName); settings.clearSession() }
        return t.profileId
    }

    private suspend fun record(st: ScanState, outcome: String, found: String? = null) {
        if (st.tested <= 0) return
        history.insert(
            ScanHistoryEntity(
                category = category.name, testCommand = _setup.value.command, delayMs = st.delayMs,
                testedCount = st.tested, totalCount = st.total, outcome = outcome, profileId = found,
            ),
        )
    }

    /** Stores the position from time to time, so that a scan survives a closed app, and fills the history. */
    private suspend fun trackEngine() {
        var last: ScanState? = null
        var savedIndex = -1
        var prev = ScanStatus.IDLE
        engine.state.collect { st ->
            val changed = st.status != prev
            when (st.status) {
                ScanStatus.RUNNING, ScanStatus.PAUSED, ScanStatus.FOUND -> {
                    last = st
                    // writing to storage for every code would be wasteful at several codes per second
                    val t = targetAt(st.sentIndex)
                    if (t != null && st.sentIndex != savedIndex && (changed || st.sentIndex - savedIndex >= 10 || st.sentIndex < savedIndex)) {
                        savedIndex = st.sentIndex
                        val s = _setup.value
                        settings.saveSession(ScanSession(category.name, s.command, st.delayMs, t.profileId, st.sentIndex, s.includeRelated, s.allowPower, brand))
                    }
                }
                ScanStatus.FINISHED -> if (changed) { record(st, "FINISHED"); settings.clearSession() }
                ScanStatus.STOPPED -> if (changed) { last?.let { record(it, "STOPPED") }; settings.clearSession() }
                else -> Unit
            }
            prev = st.status
        }
    }
}
