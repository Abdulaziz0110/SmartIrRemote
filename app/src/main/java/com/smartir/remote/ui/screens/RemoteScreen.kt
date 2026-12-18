package com.smartir.remote.ui.screens

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smartir.remote.R
import com.smartir.remote.data.db.TimerEntity
import com.smartir.remote.domain.AcStates
import com.smartir.remote.domain.Cmd
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ui.HardwareKeys
import com.smartir.remote.ui.components.AppTopBar
import com.smartir.remote.ui.components.DirectionPad
import com.smartir.remote.ui.components.KeepScreenOn
import com.smartir.remote.ui.components.KeyCtx
import com.smartir.remote.ui.components.KeyFill
import com.smartir.remote.ui.components.KeyGrid
import com.smartir.remote.ui.components.KeyRow
import com.smartir.remote.ui.components.MessageEffect
import com.smartir.remote.ui.components.Panel
import com.smartir.remote.ui.components.RenameDialog
import com.smartir.remote.ui.components.Rocker
import com.smartir.remote.ui.components.SectionTitle
import com.smartir.remote.ui.components.formatDuration
import com.smartir.remote.ui.components.keyLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Above this size a shared remote travels as a file: intents are limited to about 1 MB. */
private const val MAX_SHARED_TEXT = 60_000

private suspend fun shareIntent(ctx: Context, json: String): Intent {
    val send = Intent(Intent.ACTION_SEND)
    if (json.length <= MAX_SHARED_TEXT) return send.setType("text/plain").putExtra(Intent.EXTRA_TEXT, json)
    val file = withContext(Dispatchers.IO) {
        File(ctx.cacheDir, "share").apply { mkdirs() }.resolve("remote.json").also { it.writeText(json) }
    }
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
    return send.setType("application/json").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteScreen(onBack: () -> Unit, vm: RemoteViewModel = hiltViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val timers by vm.timers.collectAsStateWithLifecycle()
    val running by vm.runningMacro.collectAsStateWithLifecycle()
    val fix by vm.fix.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    MessageEffect(vm.messages, snack)
    KeepScreenOn(prefs.keepScreenOn)
    LaunchedEffect(st.gone) { if (st.gone) onBack() }

    val available = st.available
    DisposableEffect(prefs.volumeKeys, available) {
        val mine: ((Int, Boolean) -> Unit)? = if (prefs.volumeKeys && (Cmd.VOLUME_UP in available || Cmd.VOLUME_DOWN in available)) {
            { code, newPress ->
                val k = if (code == KeyEvent.KEYCODE_VOLUME_UP) Cmd.VOLUME_UP else Cmd.VOLUME_DOWN
                if (k in available) vm.send(k, newPress)
            }
        } else null
        HardwareKeys.handler = mine
        onDispose { if (HardwareKeys.handler === mine) HardwareKeys.handler = null }
    }

    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<RemoteDialog?>(null) }
    val r = st.remote
    val keys = remember(available, r?.hidden, r?.verified, st.editing, prefs.haptic) {
        KeyCtx(available, r?.hiddenSet().orEmpty(), r?.verifiedSet().orEmpty(), st.editing, prefs.haptic, vm::send, vm::startFix)
    }

    Scaffold(
        topBar = {
            AppTopBar(r?.name.orEmpty(), onBack, subtitle = r?.let { stringResource(st.category.labelRes) + " · " + it.brand }) {
                IconButton(onClick = vm::toggleFavorite) {
                    Icon(
                        if (r?.favorite == true) Icons.Filled.Star else Icons.Filled.StarBorder,
                        stringResource(if (r?.favorite == true) R.string.favorite_remove else R.string.favorite_add),
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more)) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(if (st.editing) R.string.remote_done else R.string.remote_edit)) },
                            onClick = { menu = false; vm.setEditing(!st.editing) },
                        )
                        DropdownMenuItem(text = { Text(stringResource(R.string.timer)) }, onClick = { menu = false; dialog = RemoteDialog.TIMER })
                        DropdownMenuItem(text = { Text(stringResource(R.string.macros)) }, onClick = { menu = false; dialog = RemoteDialog.MACROS })
                        DropdownMenuItem(text = { Text(stringResource(R.string.remote_rename)) }, onClick = { menu = false; dialog = RemoteDialog.RENAME })
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.remote_share)) },
                            onClick = {
                                menu = false
                                scope.launch { vm.shareText()?.let { ctx.startActivity(Intent.createChooser(shareIntent(ctx, it), null)) } }
                            },
                        )
                        DropdownMenuItem(text = { Text(stringResource(R.string.tips_title)) }, onClick = { menu = false; dialog = RemoteDialog.TIPS })
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Column(Modifier.padding(pad)) {
        // stays visible while the buttons scroll
        if (running != null || timers.isNotEmpty()) {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                running?.let { name -> AssistChip(
                        onClick = vm::cancelMacro, label = { Text(stringResource(R.string.macro_running, name)) },
                        trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.cancel), Modifier.size(18.dp)) },
                    ) }
                timers.forEach { t -> TimerChip(t) { vm.cancelTimer(t) } }
            }
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (st.editing) Panel(color = MaterialTheme.colorScheme.tertiaryContainer) {
                Text(stringResource(R.string.edit_hint), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { vm.setEditing(false) }) { Text(stringResource(R.string.remote_done)) }
            }
            RemoteLayout(st.category, keys)

            if (st.editing) {
                val missing = (st.category.checkCommands + listOf(Cmd.POWER, Cmd.SOURCE, Cmd.HOME, Cmd.CHANNEL_UP, Cmd.CHANNEL_DOWN)).distinct().filter { it !in available }
                if (missing.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.edit_missing), Modifier.fillMaxWidth())
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        missing.forEach { k -> AssistChip(onClick = { vm.startFix(k) }, label = { Text("+ " + keyLabel(k)) }) }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
        }
    }

    fix?.let { FixDialog(it, st, vm) }
    when (dialog) {
        RemoteDialog.RENAME -> RenameDialog(r?.name.orEmpty(), onSave = vm::rename, onDismiss = { dialog = null })
        RemoteDialog.TIMER -> TimerDialog(available, vm) { dialog = null }
        RemoteDialog.MACROS -> MacrosDialog(vm, onNew = { dialog = RemoteDialog.NEW_MACRO }) { dialog = null }
        RemoteDialog.NEW_MACRO -> NewMacroDialog(available, vm) { dialog = null }
        RemoteDialog.TIPS -> TipsDialog { dialog = null }
        null -> Unit
    }
}

@Composable
private fun TimerChip(t: TimerEntity, onCancel: () -> Unit) {
    var now by remember(t.id) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(t.id) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    AssistChip(
        onClick = onCancel,
        label = { Text(stringResource(R.string.timer_left, keyLabel(t.command), formatDuration(maxOf(0L, t.fireAt - now)))) },
        trailingIcon = { Icon(Icons.Filled.Close, stringResource(R.string.cancel), Modifier.size(18.dp)) },
    )
}

private val MEDIA = listOf("PREV_TRACK", "REWIND", "PLAY_PAUSE", "PAUSE", "FORWARD", "NEXT_TRACK", "STOP", "RECORD", "EJECT")
private val COLORS = listOf("RED", "GREEN", "YELLOW", "BLUE")
private val FUNCTIONS = listOf(
    "INFO", "GUIDE", "EXIT", "SUBTITLE", "TEXT", "FAV", "SLEEP", "TIMER", "ASPECT", "PICTURE", "SOUND",
    "APPS", "SMART_HUB", "NETFLIX", "YOUTUBE", "TV", "ECO", "TURBO",
)
private val DIGITS = (0..9).map { Cmd.num(it) }

/** Buttons that have a fixed place in the layout of a category; all others go to the groups below it. */
private fun placedKeys(cat: DeviceCategory, c: KeyCtx): Set<String> = when (cat) {
    DeviceCategory.AIR_CONDITIONER, DeviceCategory.HEATER ->
        CLIMATE_KEYS + (if (c.editing) emptySet() else AcStates.from(c.available)?.keys.orEmpty())
    DeviceCategory.FAN, DeviceCategory.AIR_CARE ->
        setOf(Cmd.POWER, "POWER_ON", "POWER_OFF", Cmd.SPEED_DOWN, Cmd.SPEED_UP, Cmd.FAN_SPEED, Cmd.MODE, Cmd.SWING)
    DeviceCategory.LED_CONTROLLER -> setOf(Cmd.POWER, "POWER_ON", "POWER_OFF", Cmd.BRIGHTNESS_DOWN, Cmd.BRIGHTNESS_UP)
    else -> SCREEN_KEYS + if (hasDigits(c)) DIGITS + listOf("LAST", "CH_LIST") else emptyList()
}

private val SCREEN_KEYS: Set<String> = setOf(
    Cmd.POWER, Cmd.SOURCE, Cmd.SETTINGS, "POWER_ON", "POWER_OFF", Cmd.UP, Cmd.DOWN, Cmd.LEFT, Cmd.RIGHT, Cmd.OK, Cmd.VOLUME_UP,
    Cmd.VOLUME_DOWN, Cmd.CHANNEL_UP, Cmd.CHANNEL_DOWN, Cmd.BACK, Cmd.HOME, Cmd.MENU, Cmd.MUTE,
) + MEDIA + COLORS

/** The important buttons in fixed spots, all others in groups below. */
@Composable
private fun RemoteLayout(cat: DeviceCategory, c: KeyCtx) {
    when (cat) {
        DeviceCategory.AIR_CONDITIONER, DeviceCategory.HEATER -> ClimateLayout(c)
        DeviceCategory.FAN, DeviceCategory.AIR_CARE -> {
            KeyRow(c, 64.dp, Cmd.POWER, "POWER_ON", "POWER_OFF")
            KeyRow(c, 92.dp, Cmd.SPEED_DOWN, Cmd.SPEED_UP)
            KeyRow(c, 64.dp, Cmd.FAN_SPEED, Cmd.MODE, Cmd.SWING)
        }
        DeviceCategory.LED_CONTROLLER -> {
            KeyRow(c, 64.dp, Cmd.POWER, "POWER_ON", "POWER_OFF")
            KeyRow(c, 76.dp, Cmd.BRIGHTNESS_DOWN, Cmd.BRIGHTNESS_UP)
        }
        else -> ScreenLayout(c)
    }
    val placed = remember(cat, c) { placedKeys(cat, c) }
    val functions = FUNCTIONS.filter { it !in placed && c.shown(it) }
    if (functions.isNotEmpty()) {
        SectionTitle(stringResource(R.string.remote_functions), Modifier.fillMaxWidth())
        KeyGrid(c, functions)
    }
    val rest = c.available.filter { it !in placed && it !in FUNCTIONS && c.shown(it) }
    if (rest.isNotEmpty()) {
        SectionTitle(stringResource(R.string.remote_other), Modifier.fillMaxWidth())
        KeyGrid(c, rest, columns = 3)
    }
}

/** TVs, receivers, projectors and everything else with volume, channels and arrows. */
@Composable
private fun ScreenLayout(c: KeyCtx) {
    KeyFill(c, 60.dp, listOf(Cmd.POWER, Cmd.SOURCE, Cmd.SETTINGS))
    KeyFill(c, 52.dp, listOf("POWER_ON", "POWER_OFF"))
    val arrows = hasArrows(c)
    if (arrows || c.any(Cmd.VOLUME_UP, Cmd.VOLUME_DOWN, Cmd.CHANNEL_UP, Cmd.CHANNEL_DOWN)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            val rocker = 60.dp
            val pad = (maxWidth - rocker * 2 - 20.dp).coerceAtMost(236.dp)
            Row(
                Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (arrows) Arrangement.SpaceBetween else Arrangement.SpaceEvenly,
            ) {
                Rocker(Cmd.VOLUME_UP, Cmd.VOLUME_DOWN, "VOL", Icons.AutoMirrored.Filled.VolumeUp, c, rocker, 184.dp)
                if (arrows) DirectionPad(c, pad)
                Rocker(Cmd.CHANNEL_UP, Cmd.CHANNEL_DOWN, "CH", null, c, rocker, 184.dp)
            }
        }
    }
    KeyFill(c, 56.dp, listOf(Cmd.BACK, Cmd.HOME, Cmd.MENU, Cmd.MUTE) + if (arrows) emptyList() else ARROWS)
    KeyFill(c, 48.dp, MEDIA)
    KeyFill(c, 40.dp, COLORS)
    if (hasDigits(c)) {
        Spacer(Modifier.height(4.dp))
        KeyRow(c, 54.dp, Cmd.num(1), Cmd.num(2), Cmd.num(3))
        KeyRow(c, 54.dp, Cmd.num(4), Cmd.num(5), Cmd.num(6))
        KeyRow(c, 54.dp, Cmd.num(7), Cmd.num(8), Cmd.num(9))
        KeyRow(c, 54.dp, "LAST", Cmd.num(0), "CH_LIST")
    }
}

private val ARROWS = listOf(Cmd.OK, Cmd.UP, Cmd.DOWN, Cmd.LEFT, Cmd.RIGHT)

/** The round pad and the digit block only make sense when most of their buttons exist. */
private fun hasArrows(c: KeyCtx) = listOf(Cmd.UP, Cmd.DOWN, Cmd.LEFT, Cmd.RIGHT).count { c.shown(it) } >= 2
private fun hasDigits(c: KeyCtx) = DIGITS.count { c.shown(it) } >= 5
