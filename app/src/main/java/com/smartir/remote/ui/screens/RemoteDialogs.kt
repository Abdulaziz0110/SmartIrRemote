package com.smartir.remote.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smartir.remote.R
import com.smartir.remote.domain.Cmd
import com.smartir.remote.ui.components.keyLabel

internal enum class RemoteDialog { RENAME, TIMER, MACROS, NEW_MACRO, TIPS }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FixDialog(f: FixState, st: RemoteState, vm: RemoteViewModel) {
    val r = st.remote
    val exists = f.cmd in st.available
    AlertDialog(
        onDismissRequest = vm::closeFix,
        title = { Text(keyLabel(f.cmd)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when {
                        f.total < 0 -> stringResource(R.string.fix_loading)
                        f.total == 0 -> stringResource(R.string.fix_none)
                        else -> stringResource(if (exists) R.string.fix_alternatives else R.string.fix_add, f.total)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                f.alt?.let { Text(stringResource(R.string.fix_trying, it.displayName, f.index + 1, f.total), style = MaterialTheme.typography.titleSmall) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (exists) OutlinedButton(onClick = { vm.send(f.cmd, true) }) { Text(stringResource(R.string.fix_send)) }
                    if (f.total > 0) OutlinedButton(onClick = vm::nextFix) { Text(stringResource(if (f.alt == null) R.string.fix_first else R.string.fix_next)) }
                    if (f.alt != null) Button(onClick = vm::acceptFix) { Text(stringResource(R.string.fix_use)) }
                    if (r != null && f.cmd in r.overrideMap()) OutlinedButton(onClick = { vm.resetKey(f.cmd) }) { Text(stringResource(R.string.fix_reset)) }
                    if (r != null && exists) OutlinedButton(onClick = { vm.toggleHidden(f.cmd) }) {
                        Text(stringResource(if (f.cmd in r.hiddenSet()) R.string.fix_show else R.string.fix_hide))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::closeFix) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
internal fun TipsDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tips_title)) },
        text = { Text(stringResource(R.string.tips_body), Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
internal fun MacrosDialog(vm: RemoteViewModel, onNew: () -> Unit, onDismiss: () -> Unit) {
    val macros by vm.macros.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.macros)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (macros.isEmpty()) Text(stringResource(R.string.macro_empty))
                macros.forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.name, style = MaterialTheme.typography.titleSmall)
                            StepsText(m.steps.split(',').filter { it.isNotBlank() })
                        }
                        IconButton(onClick = { vm.runMacro(m); onDismiss() }) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.send)) }
                        IconButton(onClick = { vm.deleteMacro(m) }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onNew) { Text(stringResource(R.string.macro_new)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun StepsText(steps: List<String>) {
    val names = steps.map { keyLabel(it) }
    Text(names.joinToString(" → "), style = MaterialTheme.typography.bodySmall)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewMacroDialog(available: Set<String>, vm: RemoteViewModel, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    val steps = remember { mutableStateListOf<String>() }
    var delaySec by remember { mutableFloatStateOf(0.5f) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.macro_new)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.macro_name)) })
                Text(stringResource(R.string.macro_steps), style = MaterialTheme.typography.titleSmall)
                if (steps.isNotEmpty()) {
                    StepsText(steps)
                    TextButton(onClick = { if (steps.isNotEmpty()) steps.removeAt(steps.size - 1) }) { Text(stringResource(R.string.macro_undo)) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    available.forEach { k -> AssistChip(onClick = { steps.add(k) }, label = { Text(keyLabel(k)) }) }
                }
                Text(stringResource(R.string.macro_delay, delaySec))
                Slider(delaySec, { delaySec = Math.round(it * 10) / 10f }, valueRange = 0.3f..3f)
            }
        },
        confirmButton = {
            TextButton(
                enabled = steps.isNotEmpty() && name.isNotBlank(),
                onClick = { vm.saveMacro(name, steps.toList(), (delaySec * 1000).toLong()); onDismiss() },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimerDialog(available: Set<String>, vm: RemoteViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    // power first: switching off later is what a timer is used for
    val keys = remember(available) { available.sortedBy { if (Cmd.isPower(it)) 0 else 1 } }
    var cmd by remember { mutableStateOf(listOf("POWER_OFF", Cmd.POWER).firstOrNull { it in available } ?: keys.firstOrNull().orEmpty()) }
    var minutes by remember { mutableIntStateOf(30) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.timer_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.timer_minutes, minutes), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15, 30, 45, 60, 90, 120).forEach { m -> FilterChip(minutes == m, { minutes = m }, { Text("$m") }) }
                }
                Slider(minutes.toFloat(), { minutes = Math.round(it).coerceAtLeast(1) }, valueRange = 1f..240f)
                Text(stringResource(R.string.timer_note), style = MaterialTheme.typography.bodySmall)
                if (!vm.canTimerBeExact()) {
                    Text(stringResource(R.string.timer_inexact), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching {
                            ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", ctx.packageName, null)))
                        }
                    }) { Text(stringResource(R.string.timer_allow)) }
                }
                Text(stringResource(R.string.timer_command), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    keys.forEach { k -> FilterChip(cmd == k, { cmd = k }, { Text(keyLabel(k)) }) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = cmd.isNotBlank(), onClick = { vm.startTimer(cmd, minutes); onDismiss() }) { Text(stringResource(R.string.timer_start)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
