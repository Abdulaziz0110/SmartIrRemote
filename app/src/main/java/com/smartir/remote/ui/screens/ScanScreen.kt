package com.smartir.remote.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smartir.remote.R
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.scan.ScanState
import com.smartir.remote.scan.ScanStatus
import com.smartir.remote.scan.ScanTarget
import com.smartir.remote.ui.components.AppTopBar
import com.smartir.remote.ui.components.KeepScreenOn
import com.smartir.remote.ui.components.Panel
import com.smartir.remote.ui.components.SwitchRow
import com.smartir.remote.ui.components.formatDuration
import com.smartir.remote.ui.components.keyLabel
import java.util.Locale

@Composable
fun ScanScreen(onBack: () -> Unit, onConfirm: (category: String, profileId: String) -> Unit, vm: ScanViewModel = hiltViewModel()) {
    val st by vm.engine.state.collectAsStateWithLifecycle()
    val setup by vm.setup.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    KeepScreenOn(st.status == ScanStatus.RUNNING || st.status == ScanStatus.FOUND)
    // no signals from the pocket: leaving the app pauses the scan
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.engine.pause() }

    val active = st.status == ScanStatus.RUNNING || st.status == ScanStatus.PAUSED || (st.status == ScanStatus.ERROR && st.sentIndex >= 0)
    Scaffold(
        topBar = {
            AppTopBar(
                stringResource(R.string.scan_title), onBack,
                subtitle = listOf(stringResource(vm.category.labelRes), vm.brand).filter { it.isNotBlank() }.joinToString(" · "),
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when {
                        st.status == ScanStatus.FOUND -> FoundButtons(st, vm, onConfirm)
                        active -> {
                            Button(
                                onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.engine.found() },
                                enabled = st.recent.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth().height(96.dp), shape = MaterialTheme.shapes.large,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary),
                            ) { Text(stringResource(R.string.btn_found), fontSize = 28.sp, fontWeight = FontWeight.Bold) }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (st.status == ScanStatus.RUNNING) {
                                    OutlinedButton(onClick = vm.engine::pause, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.btn_pause)) }
                                } else {
                                    Button(onClick = vm.engine::resume, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.btn_resume)) }
                                }
                                OutlinedButton(onClick = vm.engine::stop, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.btn_stop)) }
                            }
                        }
                        else -> Button(
                            onClick = vm::start, enabled = vm.hasIr && setup.count > 0 && !setup.loading,
                            modifier = Modifier.fillMaxWidth().height(64.dp), shape = MaterialTheme.shapes.large,
                        ) { Text(stringResource(R.string.btn_start), style = MaterialTheme.typography.titleLarge) }
                    }
                }
            }
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!vm.hasIr) Panel(color = MaterialTheme.colorScheme.errorContainer) { Text(stringResource(R.string.no_ir_msg), style = MaterialTheme.typography.bodyMedium) }
            if (st.error != null) Panel(color = MaterialTheme.colorScheme.errorContainer) { Text(stringResource(R.string.err_ir), style = MaterialTheme.typography.bodyMedium) }
            when {
                st.status == ScanStatus.FOUND -> FoundPanel(st, vm)
                active -> {
                    RunningPanel(st, vm.targetAt(st.sentIndex))
                    SpeedPanel(setup, vm)
                }
                else -> {
                    if (st.status == ScanStatus.FINISHED) Panel(color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Text(stringResource(R.string.scan_finished), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.scan_finished_hint), style = MaterialTheme.typography.bodyMedium)
                    }
                    SetupPanels(setup, vm)
                }
            }
        }
    }
}

@Composable
private fun SetupPanels(setup: ScanSetup, vm: ScanViewModel) {
    setup.recover?.let { r ->
        Panel(color = MaterialTheme.colorScheme.secondaryContainer) {
            Text(stringResource(R.string.scan_resume_text, r.index + 1), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = vm::resumeSession, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_resume)) }
        }
    }
    Panel {
        Text(stringResource(R.string.scan_steps), style = MaterialTheme.typography.bodyMedium)
        val count = setup.count
        Text(
            when {
                setup.loading -> stringResource(R.string.scan_loading)
                count > 0 -> stringResource(R.string.scan_count, count, setup.remotes, formatDuration(count * setup.delayMs))
                else -> stringResource(R.string.scan_none)
            },
            style = MaterialTheme.typography.titleSmall,
            color = if (count > 0 || setup.loading) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        if (vm.category.stateful) Text(stringResource(R.string.scan_ac_warn), style = MaterialTheme.typography.bodySmall)
    }
    SpeedPanel(setup, vm)
    CommandPanel(setup, vm)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedPanel(setup: ScanSetup, vm: ScanViewModel) {
    Panel {
        Text(stringResource(R.string.scan_speed), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            vm.speeds.forEach { (label, ms) ->
                FilterChip(
                    selected = setup.delayMs == ms, onClick = { vm.setDelay(ms) },
                    label = { Text(stringResource(label) + " " + String.format(Locale.getDefault(), if (ms % 100 == 0L) "%.1f" else "%.2f", ms / 1000.0)) },
                )
            }
        }
        Text(stringResource(R.string.scan_speed_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommandPanel(setup: ScanSetup, vm: ScanViewModel) {
    val cat: DeviceCategory = vm.category
    Panel {
        Text(stringResource(R.string.scan_command), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            setup.commandCounts.forEach { (c, n) ->
                FilterChip(selected = setup.command == c, onClick = { vm.setCommand(c) }, label = { Text("${keyLabel(c)} ($n)") })
            }
        }
        SwitchRow(stringResource(R.string.scan_power), setup.allowPower, onChange = vm::setAllowPower)
        if (cat.related.isNotEmpty() && cat != DeviceCategory.SMART_TV) {
            SwitchRow(stringResource(R.string.scan_related), setup.includeRelated, onChange = vm::setRelated)
        }
    }
}

@Composable
private fun RunningPanel(st: ScanState, t: ScanTarget?) {
    Panel {
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { st.progress }, modifier = Modifier.size(196.dp), strokeWidth = 12.dp,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${st.tested}", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.scan_of, st.total), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TargetText(t)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.scan_elapsed, formatDuration(st.elapsedMs)), style = MaterialTheme.typography.bodySmall)
            st.remainingMs?.let { Text(stringResource(R.string.scan_remaining, formatDuration(it)), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun TargetText(t: ScanTarget?) {
    val brands = t?.brands.orEmpty()
    val names = brands.take(3).joinToString(", ") + if (brands.size > 3) " +${brands.size - 3}" else ""
    Text(
        names.ifBlank { "—" }, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    Text(
        if (t == null) "" else keyLabel(t.command) + " · " + t.protocol.name.replace('_', ' '), Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
}

/** After FOUND: walks through the last codes, the most likely one first. */
@Composable
private fun FoundPanel(st: ScanState, vm: ScanViewModel) {
    val t = st.candidateIndex?.let { vm.targetAt(it) }
    Panel {
        Text(stringResource(R.string.found_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.found_hint), style = MaterialTheme.typography.bodyMedium)
    }
    Panel(color = MaterialTheme.colorScheme.tertiaryContainer) {
        Text(
            stringResource(R.string.found_candidate, st.candidate + 1, st.candidates.size), Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
        )
        TargetText(t)
        Button(
            onClick = vm.engine::testCandidate, modifier = Modifier.fillMaxWidth().height(64.dp), shape = MaterialTheme.shapes.large,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary),
        ) { Text(stringResource(R.string.found_test), style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun FoundButtons(st: ScanState, vm: ScanViewModel, onConfirm: (String, String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(
            onClick = vm.engine::nextCandidate, enabled = st.candidate < st.candidates.size - 1,
            modifier = Modifier.weight(1f).height(64.dp), shape = MaterialTheme.shapes.large,
        ) { Text(stringResource(R.string.found_no), textAlign = TextAlign.Center) }
        Button(
            onClick = { vm.accept()?.let { onConfirm(vm.category.name, it) } },
            modifier = Modifier.weight(1f).height(64.dp), shape = MaterialTheme.shapes.large,
        ) { Text(stringResource(R.string.found_yes), textAlign = TextAlign.Center) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = vm.engine::previousCandidate, enabled = st.candidate > 0, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.found_back)) }
        TextButton(onClick = vm.engine::resume, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.found_resume)) }
    }
}
