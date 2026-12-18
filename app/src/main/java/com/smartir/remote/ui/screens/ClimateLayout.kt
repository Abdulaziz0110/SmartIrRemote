package com.smartir.remote.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartir.remote.R
import com.smartir.remote.domain.AcStates
import com.smartir.remote.domain.Cmd
import com.smartir.remote.ui.components.KeyCtx
import com.smartir.remote.ui.components.KeyRow
import com.smartir.remote.ui.components.Panel
import com.smartir.remote.ui.components.keyLabel

internal val CLIMATE_KEYS = setOf(Cmd.POWER, "POWER_ON", "POWER_OFF", Cmd.TEMP_DOWN, Cmd.TEMP_UP, Cmd.MODE, Cmd.FAN_SPEED, Cmd.SWING)

/** Air conditioners and heaters. */
@Composable
internal fun ClimateLayout(c: KeyCtx) {
    KeyRow(c, 64.dp, Cmd.POWER, "POWER_ON", "POWER_OFF")
    val states = remember(c.available) { AcStates.from(c.available) }
    if (states != null && !c.editing) StatePanel(states, c)
    KeyRow(c, 92.dp, Cmd.TEMP_DOWN, Cmd.TEMP_UP)
    KeyRow(c, 60.dp, Cmd.MODE, Cmd.FAN_SPEED, Cmd.SWING)
}

/** Mode and temperature for remotes that store one signal per state. Every change is sent at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatePanel(states: AcStates, c: KeyCtx) {
    var mode by rememberSaveable { mutableStateOf(states.modes[0]) }
    var wanted by rememberSaveable { mutableIntStateOf(24) }
    val temperatures = states.temperatures(mode)
    val current = states.nearest(mode, wanted) ?: return
    val at = temperatures.indexOf(current)

    fun set(newMode: String, temperature: Int) {
        val t = states.nearest(newMode, temperature) ?: return
        mode = newMode
        wanted = t
        states.key(newMode, t)?.let { c.onSend(it, true) }
    }
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(onClick = { set(mode, temperatures[at - 1]) }, enabled = at > 0, modifier = Modifier.size(68.dp)) {
                Icon(Icons.Filled.Remove, stringResource(R.string.key_temp_down), Modifier.size(32.dp))
            }
            Text("$current°", style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.SemiBold)
            FilledTonalIconButton(onClick = { set(mode, temperatures[at + 1]) }, enabled = at < temperatures.size - 1, modifier = Modifier.size(68.dp)) {
                Icon(Icons.Filled.Add, stringResource(R.string.key_temp_up), Modifier.size(32.dp))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            states.modes.forEach { m -> FilterChip(selected = m == mode, onClick = { set(m, current) }, label = { Text(keyLabel(m)) }) }
        }
    }
}
