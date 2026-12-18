package com.smartir.remote.ui.screens

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.smartir.remote.R
import com.smartir.remote.data.db.MacroDao
import com.smartir.remote.data.db.MacroEntity
import com.smartir.remote.data.db.RemoteEntity
import com.smartir.remote.data.db.TimerEntity
import com.smartir.remote.data.repo.AppSettings
import com.smartir.remote.data.repo.BackupRepository
import com.smartir.remote.data.repo.ProfileRepository
import com.smartir.remote.data.repo.RemoteRepository
import com.smartir.remote.data.repo.SettingsStore
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ir.RemoteSender
import com.smartir.remote.ir.SendResult
import com.smartir.remote.timer.TimerScheduler
import com.smartir.remote.ui.components.UiMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RemoteState(
    val remote: RemoteEntity? = null,
    val category: DeviceCategory = DeviceCategory.OTHER,
    val available: Set<String> = emptySet(),
    val editing: Boolean = false,
    /** the remote was deleted, for example opened from an old shortcut */
    val gone: Boolean = false,
)

/** State of the dialog that replaces, hides or adds one button. */
data class FixState(val cmd: String, val total: Int = -1, val index: Int = -1, val alt: KeyAlternative? = null)

@HiltViewModel
class RemoteViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val remotes: RemoteRepository,
    private val profiles: ProfileRepository,
    private val sender: RemoteSender,
    private val macroDao: MacroDao,
    private val timerScheduler: TimerScheduler,
    private val backup: BackupRepository,
    settings: SettingsStore,
) : ViewModel() {
    private val id: Long = saved.get<Long>("id") ?: -1L
    private val _state = MutableStateFlow(RemoteState())
    val state: StateFlow<RemoteState> = _state.asStateFlow()
    val messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)
    val prefs = settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val macros = macroDao.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val timers = timerScheduler.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val runningMacro = MutableStateFlow<String?>(null)
    private var macroJob: Job? = null

    init {
        viewModelScope.launch {
            remotes.observe(id).collect { r ->
                if (r == null) { _state.update { it.copy(gone = true) }; return@collect }
                val keys = LinkedHashSet<String>()
                sender.profile(r.profileId)?.let { keys.addAll(it.commands.keys) }
                for ((cmd, pid) in r.overrideMap()) if (sender.profile(pid)?.commands?.containsKey(cmd) == true) keys.add(cmd)
                _state.update { it.copy(remote = r, available = keys, category = DeviceCategory.of(r.category)) }
            }
        }
    }

    private suspend fun transmit(cmd: String, wait: Boolean, newPress: Boolean) {
        val r = _state.value.remote ?: return
        if (sender.send(r, cmd, wait, newPress) == SendResult.FAILED) messages.tryEmit(UiMessage(R.string.err_ir))
    }

    /** @param newPress false while the key is held */
    fun send(cmd: String, newPress: Boolean) { viewModelScope.launch { transmit(cmd, wait = false, newPress = newPress) } }

    fun setEditing(v: Boolean) = _state.update { it.copy(editing = v) }

    fun toggleHidden(cmd: String) {
        val r = _state.value.remote ?: return
        val h = r.hiddenSet()
        viewModelScope.launch { remotes.setHidden(r.id, if (cmd in h) h - cmd else h + cmd) }
    }

    fun toggleFavorite() {
        val r = _state.value.remote ?: return
        viewModelScope.launch { remotes.setFavorite(r.id, !r.favorite) }
    }

    fun rename(name: String) { viewModelScope.launch { remotes.rename(id, name) } }

    suspend fun shareText(): String? = backup.shareRemote(id)

    // ---- fix a misbehaving button or add a missing one: try other codes, keep the one that works
    private val _fix = MutableStateFlow<FixState?>(null)
    val fix: StateFlow<FixState?> = _fix.asStateFlow()
    private var candidates: List<KeyAlternative> = emptyList()
    private var fixJob: Job? = null

    fun startFix(cmd: String) {
        _fix.value = FixState(cmd)
        candidates = emptyList()
        fixJob?.cancel()
        fixJob = viewModelScope.launch {
            val r = _state.value.remote ?: return@launch
            val main = sender.profile(r.profileId)
            candidates = KeyAlternative.collect(profiles, _state.value.category, main, listOf(cmd), limit = 150)[cmd].orEmpty()
            _fix.update { it?.copy(total = candidates.size) }
        }
    }

    fun nextFix() {
        val f = _fix.value ?: return
        if (candidates.isEmpty()) return
        val i = (f.index + 1) % candidates.size
        val alt = candidates[i]
        _fix.value = f.copy(index = i, alt = alt)
        viewModelScope.launch {
            if (sender.send(alt.single(f.cmd), f.cmd, wait = false) == SendResult.FAILED) messages.tryEmit(UiMessage(R.string.err_ir))
        }
    }

    fun acceptFix() {
        val f = _fix.value ?: return
        val alt = f.alt ?: return
        val r = _state.value.remote ?: return
        closeFix()
        viewModelScope.launch { remotes.setOverrides(r.id, r.overrideMap() + (f.cmd to alt.profileId)) }
    }

    fun resetKey(cmd: String) {
        val r = _state.value.remote ?: return
        closeFix()
        viewModelScope.launch { remotes.setOverrides(r.id, r.overrideMap() - cmd) }
    }

    fun closeFix() { fixJob?.cancel(); _fix.value = null }

    // ---- macros: ordered button sequences with a fixed delay between steps
    fun runMacro(m: MacroEntity) {
        if (macroJob?.isActive == true) return
        macroJob = viewModelScope.launch {
            runningMacro.value = m.name
            try {
                for (k in m.steps.split(',').filter { it.isNotBlank() }) {
                    transmit(k, wait = true, newPress = true)
                    delay(m.delayMs)
                }
            } finally { runningMacro.value = null }
        }
    }

    fun cancelMacro() { macroJob?.cancel() }

    fun saveMacro(name: String, steps: List<String>, delayMs: Long) {
        viewModelScope.launch { macroDao.insert(MacroEntity(remoteId = id, name = name.trim(), steps = steps.joinToString(","), delayMs = delayMs)) }
    }

    fun deleteMacro(m: MacroEntity) { viewModelScope.launch { macroDao.delete(m.id) } }

    // ---- timer
    fun canTimerBeExact(): Boolean = timerScheduler.canBeExact()
    fun startTimer(cmd: String, minutes: Int) { viewModelScope.launch { timerScheduler.add(id, cmd, minutes) } }
    fun cancelTimer(t: TimerEntity) { viewModelScope.launch { timerScheduler.cancel(t) } }
}
