package com.smartir.remote.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconToggleButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.smartir.remote.R
import com.smartir.remote.data.db.RemoteEntity
import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.data.repo.ProfileRepository
import com.smartir.remote.data.repo.RemoteRepository
import com.smartir.remote.domain.CompatStatus
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ir.RemoteSender
import com.smartir.remote.ir.SendResult
import com.smartir.remote.ui.components.AppTopBar
import com.smartir.remote.ui.components.ListPadding
import com.smartir.remote.ui.components.MessageEffect
import com.smartir.remote.ui.components.Panel
import com.smartir.remote.ui.components.SwitchRow
import com.smartir.remote.ui.components.UiMessage
import com.smartir.remote.ui.components.keyLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConfirmRow(
    val cmd: String,
    /** false: this remote has no such button, but another one may offer it */
    val available: Boolean,
    /** null = not answered yet */
    val works: Boolean? = null,
    /** alternative code currently being tried for this button */
    val alt: KeyAlternative? = null,
    /** number of other codes known for this button, -1 while they are collected */
    val altCount: Int = -1,
)

data class ConfirmState(
    val profile: IrProfile? = null,
    val rows: List<ConfirmRow> = emptyList(),
    val status: CompatStatus = CompatStatus.UNVERIFIED,
    val saving: Boolean = false,
)

@HiltViewModel
class ConfirmViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val remotes: RemoteRepository,
    private val profiles: ProfileRepository,
    private val sender: RemoteSender,
) : ViewModel() {
    private val category: DeviceCategory = DeviceCategory.of(saved.get<String>("category"))
    private val profileId: String = saved.get<String>("profileId").orEmpty()

    private val _state = MutableStateFlow(ConfirmState())
    val state: StateFlow<ConfirmState> = _state.asStateFlow()
    val messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)

    /** command -> profile id of the alternative accepted by the user */
    private val overrides = LinkedHashMap<String, String>()
    private val altIndex = HashMap<String, Int>()
    private var alts: Map<String, List<KeyAlternative>> = emptyMap()

    init { viewModelScope.launch { load() } }

    private suspend fun load() {
        val p = profiles.getById(profileId)
        if (p == null) { messages.emit(UiMessage(R.string.err_no_profile)); return }
        // Only the buttons this remote really has, in the usual order, then the missing standard ones.
        val have = category.checkCommands.filter { it in p.commands }
        val extra = if (have.size >= 4) emptyList() else p.commands.keys.filter { it !in have }.take(8 - have.size)
        val rows = (have + extra).map { ConfirmRow(it, true) } + category.checkCommands.filter { it !in p.commands }.map { ConfirmRow(it, false) }
        _state.update { it.copy(profile = p, rows = rows) }
        alts = KeyAlternative.collect(profiles, category, p, rows.map { it.cmd }, limit = 100)
        _state.update { s -> s.copy(rows = s.rows.map { it.copy(altCount = alts[it.cmd].orEmpty().size) }) }
    }

    private fun updateRow(cmd: String, change: (ConfirmRow) -> ConfirmRow) = _state.update { s ->
        val rows = s.rows.map { if (it.cmd == cmd) change(it) else it }
        val usable = rows.filter { it.available || it.works == true }
        s.copy(rows = rows, status = CompatStatus.compute(usable.size, usable.count { it.works == true }))
    }

    private fun transmit(p: IrProfile, cmd: String) {
        viewModelScope.launch { if (sender.send(p, cmd, wait = false) == SendResult.FAILED) messages.emit(UiMessage(R.string.err_ir)) }
    }

    fun send(cmd: String) {
        val alt = _state.value.rows.firstOrNull { it.cmd == cmd }?.alt
        if (alt != null) transmit(alt.single(cmd), cmd) else _state.value.profile?.let { transmit(it, cmd) }
    }

    fun mark(cmd: String, ok: Boolean) {
        val alt = _state.value.rows.firstOrNull { it.cmd == cmd }?.alt
        if (ok && alt != null) overrides[cmd] = alt.profileId
        if (!ok) overrides.remove(cmd)
        updateRow(cmd) { it.copy(works = ok) }
    }

    /** Sends the next known code for this button; WORKS then keeps it. */
    fun tryAlternative(cmd: String) {
        val list = alts[cmd].orEmpty()
        if (list.isEmpty()) return
        val i = altIndex[cmd] ?: 0
        val alt = list[i % list.size]
        altIndex[cmd] = i + 1
        overrides.remove(cmd)
        updateRow(cmd) { it.copy(alt = alt, works = null) }
        transmit(alt.single(cmd), cmd)
    }

    fun save(name: String, favorite: Boolean, onSaved: (Long) -> Unit) {
        val s = _state.value
        val p = s.profile ?: return
        if (s.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val id = remotes.insert(
                RemoteEntity(
                    name = name.trim().ifBlank { p.displayName }, category = category.name, brand = p.brand, model = p.model,
                    protocol = p.protocol.name, profileId = p.id, status = s.status.name,
                    verified = s.rows.filter { it.works == true }.joinToString(",") { it.cmd },
                    overrides = RemoteEntity.encodeOverrides(overrides), favorite = favorite,
                ),
            )
            onSaved(id)
        }
    }
}

@Composable
fun ConfirmScreen(onBack: () -> Unit, onSaved: (Long) -> Unit, vm: ConfirmViewModel = hiltViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    var showSave by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    MessageEffect(vm.messages, snack)
    Scaffold(
        topBar = { AppTopBar(stringResource(R.string.confirm_title), onBack, subtitle = st.profile?.displayName) },
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Button(
                    onClick = { showSave = true }, enabled = st.profile != null && !st.saving, shape = MaterialTheme.shapes.large,
                    modifier = Modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth().height(60.dp),
                ) { Text(stringResource(R.string.save_remote), style = MaterialTheme.typography.titleMedium) }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "hint") { Panel { Text(stringResource(R.string.confirm_hint), style = MaterialTheme.typography.bodyMedium) } }
            items(st.rows, key = { it.cmd }) { row -> ConfirmCard(row, vm) }
        }
    }

    if (showSave) {
        var name by remember(st.profile) { mutableStateOf(st.profile?.displayName ?: "") }
        var fav by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showSave = false },
            title = { Text(stringResource(R.string.save_remote)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.remote_name)) }, singleLine = true)
                    SwitchRow(stringResource(R.string.favorite), fav) { fav = it }
                }
            },
            confirmButton = { TextButton(onClick = { showSave = false; vm.save(name, fav, onSaved) }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { showSave = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ConfirmCard(row: ConfirmRow, vm: ConfirmViewModel) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(keyLabel(row.cmd), style = MaterialTheme.typography.titleSmall)
                    val note = row.alt?.displayName ?: if (row.available) null else stringResource(R.string.not_in_profile)
                    if (note != null) {
                        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (row.available || row.alt != null) {
                    FilledTonalButton(onClick = { vm.send(row.cmd) }) { Text(stringResource(R.string.send)) }
                    OutlinedIconToggleButton(
                        checked = row.works == true, onCheckedChange = { vm.mark(row.cmd, true) },
                        colors = IconButtonDefaults.outlinedIconToggleButtonColors(
                            checkedContainerColor = MaterialTheme.colorScheme.primary, checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) { Icon(Icons.Filled.Check, stringResource(R.string.works)) }
                    OutlinedIconToggleButton(
                        checked = row.works == false, onCheckedChange = { vm.mark(row.cmd, false) },
                        colors = IconButtonDefaults.outlinedIconToggleButtonColors(
                            checkedContainerColor = MaterialTheme.colorScheme.error, checkedContentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) { Icon(Icons.Filled.Close, stringResource(R.string.not_works)) }
                }
            }
            if (row.altCount > 0 && row.works != true && (row.works == false || !row.available || row.alt != null)) {
                OutlinedButton(onClick = { vm.tryAlternative(row.cmd) }, modifier = Modifier.fillMaxWidth().padding(end = 8.dp)) {
                    Text(stringResource(if (row.alt == null) R.string.try_alt else R.string.try_next_alt, row.altCount))
                }
            }
        }
    }
}
