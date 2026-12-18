package com.smartir.remote.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.smartir.remote.R
import com.smartir.remote.data.db.RemoteEntity
import com.smartir.remote.data.repo.ProfileRepository
import com.smartir.remote.data.repo.RemoteRepository
import com.smartir.remote.domain.BuildError
import com.smartir.remote.domain.BuildResult
import com.smartir.remote.domain.CompatStatus
import com.smartir.remote.domain.CustomProfileBuilder
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ir.IrProtocol
import com.smartir.remote.ir.RemoteSender
import com.smartir.remote.ir.SendResult
import com.smartir.remote.ui.components.AppTopBar
import com.smartir.remote.ui.components.MessageEffect
import com.smartir.remote.ui.components.Panel
import com.smartir.remote.ui.components.UiMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CustomButton(val key: String = "", val code: String = "")

data class CustomState(
    val name: String = "",
    val brand: String = "",
    val category: DeviceCategory = DeviceCategory.TV,
    val protocol: IrProtocol = IrProtocol.NEC,
    val address: String = "",
    val sub: String = "",
    val bits: Int = 12,
    val buttons: List<CustomButton> = CustomProfileBuilder.STANDARD_KEYS.take(6).map { CustomButton(it) },
    val saving: Boolean = false,
)

@HiltViewModel
class CustomRemoteViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val remotes: RemoteRepository,
    private val sender: RemoteSender,
) : ViewModel() {
    private val _state = MutableStateFlow(CustomState())
    val state: StateFlow<CustomState> = _state.asStateFlow()
    val messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)

    fun setName(v: String) = _state.update { it.copy(name = v) }
    fun setBrand(v: String) = _state.update { it.copy(brand = v) }
    fun setCategory(v: DeviceCategory) = _state.update { it.copy(category = v) }
    fun setProtocol(v: IrProtocol) = _state.update { it.copy(protocol = v) }
    fun setAddress(v: String) = _state.update { it.copy(address = v) }
    fun setSub(v: String) = _state.update { it.copy(sub = v) }
    fun setBits(v: Int) = _state.update { it.copy(bits = v) }

    fun updateButton(i: Int, key: String, code: String) = _state.update { s ->
        s.copy(buttons = s.buttons.mapIndexed { idx, b -> if (idx == i) CustomButton(key, code) else b })
    }
    fun addButton() = _state.update { it.copy(buttons = it.buttons + CustomButton()) }
    fun removeButton(i: Int) = _state.update { s -> s.copy(buttons = s.buttons.filterIndexed { idx, _ -> idx != i }) }
    fun addStandard() = _state.update { s ->
        val have = s.buttons.map { it.key.uppercase() }.toSet()
        s.copy(buttons = s.buttons + CustomProfileBuilder.STANDARD_KEYS.filter { it !in have }.map { CustomButton(it) })
    }

    private fun message(r: BuildResult): UiMessage = when (r.error) {
        BuildError.ADDRESS -> UiMessage(R.string.cr_err_address)
        BuildError.NO_BUTTONS -> UiMessage(R.string.cr_err_buttons)
        BuildError.BAD_CODE -> UiMessage(R.string.cr_err_code, r.detail)
        BuildError.INVALID, null -> UiMessage(R.string.cr_err_invalid, r.detail)
    }

    private fun build(id: String, buttons: List<Pair<String, String>>): BuildResult {
        val s = _state.value
        return CustomProfileBuilder.build(id, s.name, s.brand, s.category.name, s.protocol, s.address, s.sub, s.bits, buttons)
    }

    /** Sends only this one button, so every code can be verified before saving. */
    fun test(i: Int) {
        val b = _state.value.buttons.getOrNull(i) ?: return
        val r = build("test", listOf(b.key.ifBlank { "TEST" } to b.code))
        val p = r.profile
        if (p == null) { messages.tryEmit(message(r)); return }
        viewModelScope.launch {
            val key = p.commands.keys.firstOrNull() ?: return@launch
            if (sender.send(p, key, wait = false) == SendResult.FAILED) messages.emit(UiMessage(R.string.err_ir))
        }
    }

    fun save(onSaved: (Long) -> Unit) {
        val s = _state.value
        if (s.saving) return
        val r = build("custom_${System.currentTimeMillis()}", s.buttons.map { it.key to it.code })
        val p = r.profile
        if (p == null) { messages.tryEmit(message(r)); return }
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            profiles.insertProfiles(listOf(p), isUser = true)
            val id = remotes.insert(
                RemoteEntity(
                    name = s.name.trim().ifBlank { p.brand }, category = s.category.name, brand = p.brand, model = p.model,
                    protocol = p.protocol.name, profileId = p.id, status = CompatStatus.UNVERIFIED.name,
                ),
            )
            onSaved(id)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomRemoteScreen(onBack: () -> Unit, onSaved: (Long) -> Unit, vm: CustomRemoteViewModel = hiltViewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    MessageEffect(vm.messages, snack)
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = { AppTopBar(stringResource(R.string.cr_title), onBack) },
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Button(
                    onClick = { vm.save(onSaved) }, enabled = !s.saving, shape = MaterialTheme.shapes.large,
                    modifier = Modifier.navigationBarsPadding().padding(16.dp).fillMaxWidth().height(56.dp),
                ) { Text(stringResource(R.string.save_remote), style = MaterialTheme.typography.titleMedium) }
            }
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.cr_intro), style = MaterialTheme.typography.bodyMedium)
            Panel {
                OutlinedTextField(s.name, vm::setName, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.remote_name)) })
                OutlinedTextField(s.brand, vm::setBrand, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.cr_brand)) })
                Text(stringResource(R.string.cr_category), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DeviceCategory.entries.forEach { c -> FilterChip(s.category == c, { vm.setCategory(c) }, { Text(stringResource(c.labelRes)) }) }
                }
            }
            Panel {
                Text(stringResource(R.string.cr_protocol), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CustomProfileBuilder.PROTOCOLS.forEach { p -> FilterChip(s.protocol == p, { vm.setProtocol(p) }, { Text(p.name.replace('_', ' ')) }) }
                }
                if (s.protocol == IrProtocol.SONY_SIRC) {
                    Text(stringResource(R.string.cr_bits), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(12, 15, 20).forEach { b -> FilterChip(s.bits == b, { vm.setBits(b) }, { Text("$b") }) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(s.address, vm::setAddress, singleLine = true, modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.cr_address)) })
                    if (s.protocol == IrProtocol.SONY_SIRC && s.bits == 20) {
                        OutlinedTextField(s.sub, vm::setSub, singleLine = true, modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.cr_sub)) })
                    }
                }
                Text(stringResource(R.string.cr_hint), style = MaterialTheme.typography.bodySmall)
            }
            Panel {
                s.buttons.forEachIndexed { i, b ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(b.key, { vm.updateButton(i, it, b.code) }, singleLine = true, modifier = Modifier.weight(1.3f), label = { Text(stringResource(R.string.cr_key)) })
                        OutlinedTextField(b.code, { vm.updateButton(i, b.key, it) }, singleLine = true, modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.cr_code)) })
                        IconButton(onClick = { vm.test(i) }) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.send)) }
                        IconButton(onClick = { vm.removeButton(i) }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = vm::addButton) { Text(stringResource(R.string.cr_add)) }
                    OutlinedButton(onClick = vm::addStandard) { Text(stringResource(R.string.cr_add_std)) }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
