package com.smartir.remote.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.smartir.remote.R
import com.smartir.remote.data.db.HistoryDao
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ir.IrException
import com.smartir.remote.ir.IrSignal
import com.smartir.remote.ir.IrTransmitter
import com.smartir.remote.ui.components.AppTopBar
import com.smartir.remote.ui.components.DeleteDialog
import com.smartir.remote.ui.components.EmptyState
import com.smartir.remote.ui.components.ListPadding
import com.smartir.remote.ui.components.Panel
import com.smartir.remote.ui.components.keyLabel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

// ------------------------------------------------------------------ IR blaster diagnostics
data class IrTestState(val sending: Boolean = false, val failed: Boolean = false)

@HiltViewModel
class IrTestViewModel @Inject constructor(private val tx: IrTransmitter) : ViewModel() {
    val hasIr: Boolean = tx.isAvailable
    val ranges: List<IntRange> = tx.carrierRanges
    private val _state = MutableStateFlow(IrTestState())
    val state: StateFlow<IrTestState> = _state.asStateFlow()

    /** 3 s of plain 38 kHz carrier (not a valid remote code, so no device reacts) to check the LED with a camera. */
    fun burst() {
        if (_state.value.sending) return
        _state.value = IrTestState(sending = true)
        viewModelScope.launch {
            val failed = withContext(Dispatchers.Default) {
                val signal = IrSignal(38000, intArrayOf(20000, 5000, 20000))
                val end = System.currentTimeMillis() + 3000
                try {
                    while (System.currentTimeMillis() < end) { tx.transmit(signal); delay(10) }
                    false
                } catch (e: IrException) { true }
            }
            _state.value = IrTestState(failed = failed)
        }
    }
}

@Composable
fun IrTestScreen(onBack: () -> Unit, vm: IrTestViewModel = hiltViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    Scaffold(topBar = { AppTopBar(stringResource(R.string.irt_title), onBack) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel(color = if (vm.hasIr) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer) {
                Text(stringResource(if (vm.hasIr) R.string.irt_present else R.string.irt_missing), style = MaterialTheme.typography.titleMedium)
                if (vm.ranges.isNotEmpty()) {
                    Text(
                        stringResource(R.string.irt_ranges, vm.ranges.joinToString(", ") { "${it.first / 1000}–${it.last / 1000} kHz" }),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Panel {
                Text(stringResource(R.string.irt_howto), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = vm::burst, enabled = vm.hasIr && !st.sending, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (st.sending) R.string.irt_sending else R.string.irt_burst))
                }
                if (st.failed) Text(stringResource(R.string.err_ir), color = MaterialTheme.colorScheme.error)
            }
            Panel {
                Text(stringResource(R.string.tips_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.tips_body), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// ------------------------------------------------------------------ scan history
@HiltViewModel
class HistoryViewModel @Inject constructor(private val dao: HistoryDao) : ViewModel() {
    val items = dao.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun clear() { viewModelScope.launch { dao.clear() } }
}

@Composable
fun HistoryScreen(onBack: () -> Unit, vm: HistoryViewModel = hiltViewModel()) {
    val loaded by vm.items.collectAsStateWithLifecycle()
    val list = loaded.orEmpty()
    val df = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    var ask by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        AppTopBar(stringResource(R.string.history_title), onBack) {
            TextButton(onClick = { ask = true }, enabled = list.isNotEmpty()) { Text(stringResource(R.string.history_clear)) }
        }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (loaded?.isEmpty() == true) item(key = "none") { EmptyState(Icons.Filled.History, stringResource(R.string.history_empty)) }
            items(list, key = { it.id }) { h ->
                val outcome = when (h.outcome) {
                    "FOUND" -> R.string.outcome_found
                    "FINISHED" -> R.string.outcome_finished
                    else -> R.string.outcome_stopped
                }
                Panel {
                    Text(stringResource(DeviceCategory.of(h.category).labelRes) + " · " + stringResource(outcome), style = MaterialTheme.typography.titleSmall)
                    // since 1.3 this column holds the name of the remote that was found
                    h.profileId?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Text(
                        keyLabel(h.testCommand) + " · ${h.testedCount}/${h.totalCount} · " + df.format(Date(h.createdAt)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    if (ask) DeleteDialog(stringResource(R.string.history_clear), stringResource(R.string.history_clear_text), onConfirm = vm::clear) { ask = false }
}
