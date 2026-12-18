package com.smartir.remote.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.smartir.remote.R
import com.smartir.remote.data.db.RemoteEntity
import com.smartir.remote.data.repo.ProfileRepository
import com.smartir.remote.data.repo.RemoteRepository
import com.smartir.remote.data.repo.SettingsStore
import com.smartir.remote.domain.Cmd
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ir.RemoteSender
import com.smartir.remote.ir.SendResult
import com.smartir.remote.timer.TimerScheduler
import com.smartir.remote.ui.Shortcuts
import com.smartir.remote.ui.components.AppTopBar
import com.smartir.remote.ui.components.DeleteDialog
import com.smartir.remote.ui.components.ListRow
import com.smartir.remote.ui.components.MessageEffect
import com.smartir.remote.ui.components.Panel
import com.smartir.remote.ui.components.RenameDialog
import com.smartir.remote.ui.components.SectionTitle
import com.smartir.remote.ui.components.UiMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repo: RemoteRepository,
    private val sender: RemoteSender,
    private val timers: TimerScheduler,
    profiles: ProfileRepository,
    private val store: SettingsStore,
    @ApplicationContext private val ctx: Context,
) : ViewModel() {
    val remotes = repo.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val counts = profiles.observeCategoryCounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    val total = profiles.observeCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val seeding = profiles.seeding
    val showWelcome = store.onboarded.map { !it }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)
    val hasIr: Boolean = sender.isAvailable

    init {
        viewModelScope.launch { profiles.ensureSeeded() }
        viewModelScope.launch {
            repo.observeAll().map { Shortcuts.pick(it) }.distinctUntilChanged().collect { Shortcuts.update(ctx, it) }
        }
    }

    fun power(r: RemoteEntity) {
        viewModelScope.launch {
            val p = sender.profile(r.profileId)
            val key = listOf(Cmd.POWER, "POWER_OFF", "POWER_ON").firstOrNull { p?.commands?.containsKey(it) == true || it in r.overrideMap() }
            val result = if (key == null) SendResult.MISSING else sender.send(r, key, wait = false)
            when (result) {
                SendResult.MISSING -> messages.emit(UiMessage(R.string.err_no_power))
                SendResult.FAILED -> messages.emit(UiMessage(R.string.err_ir))
                else -> Unit
            }
        }
    }

    fun toggleFavorite(r: RemoteEntity) { viewModelScope.launch { repo.setFavorite(r.id, !r.favorite) } }
    fun rename(r: RemoteEntity, name: String) { viewModelScope.launch { repo.rename(r.id, name) } }
    fun duplicate(r: RemoteEntity, suffix: String) { viewModelScope.launch { repo.duplicate(r.id, suffix) } }
    fun delete(r: RemoteEntity) { viewModelScope.launch { timers.cancelForRemote(r.id); repo.delete(r.id) } }
    fun dismissWelcome() { viewModelScope.launch { store.setOnboarded() } }
}

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
fun HomeScreen(
    onCategory: (DeviceCategory) -> Unit, onRemote: (Long) -> Unit, onSearch: () -> Unit, onCustom: () -> Unit,
    onIrTest: () -> Unit, onSettings: () -> Unit, vm: HomeViewModel = hiltViewModel(),
) {
    val remotes by vm.remotes.collectAsStateWithLifecycle()
    val counts by vm.counts.collectAsStateWithLifecycle()
    val total by vm.total.collectAsStateWithLifecycle()
    val seeding by vm.seeding.collectAsStateWithLifecycle()
    val showWelcome by vm.showWelcome.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    var renaming by remember { mutableStateOf<RemoteEntity?>(null) }
    var deleting by remember { mutableStateOf<RemoteEntity?>(null) }
    MessageEffect(vm.messages, snack)

    // a remote that was just added appears above the current position: show it
    val grid = rememberLazyGridState()
    val saved = remotes
    var known by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(saved?.size) {
        val n = saved?.size ?: return@LaunchedEffect
        if (n > known) grid.scrollToItem(0)
        known = n
    }

    Scaffold(
        topBar = {
            AppTopBar(stringResource(R.string.app_name), null) {
                IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, stringResource(R.string.search_title)) }
                IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, stringResource(R.string.settings_title)) }
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(6), state = grid, modifier = Modifier.padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!vm.hasIr) wide("noir") {
                Panel(color = MaterialTheme.colorScheme.errorContainer) {
                    Text(stringResource(R.string.no_ir_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.no_ir_msg), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (seeding) wide("seeding") {
                Panel {
                    Text(stringResource(R.string.home_preparing, total), style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            if (!saved.isNullOrEmpty()) {
                wide("mine") { SectionTitle(stringResource(R.string.home_my_remotes)) }
                items(saved, key = { "r" + it.id }, span = { GridItemSpan(3) }) { r ->
                    RemoteCard(
                        r, hasIr = vm.hasIr, onOpen = { onRemote(r.id) }, onPower = { vm.power(r) }, onFavorite = { vm.toggleFavorite(r) },
                        onRename = { renaming = r }, onDuplicate = { vm.duplicate(r, it) }, onDelete = { deleting = r },
                    )
                }
            }
            wide("add") {
                Column {
                    SectionTitle(stringResource(R.string.home_add_remote))
                    Text(
                        stringResource(R.string.home_add_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(DeviceCategory.CHOICES, key = { it.name }, span = { GridItemSpan(2) }) { c ->
                CategoryTile(c, counts[c.name] ?: 0) { onCategory(c) }
            }
            wide("tools") { SectionTitle(stringResource(R.string.home_tools)) }
            wide("custom") { ListRow(Icons.Filled.Build, stringResource(R.string.home_custom), stringResource(R.string.home_custom_hint), onCustom) }
            wide("irtest") { ListRow(Icons.Filled.FlashOn, stringResource(R.string.home_irtest), stringResource(R.string.home_irtest_hint), onIrTest) }
        }
    }

    renaming?.let { r -> RenameDialog(r.name, onSave = { vm.rename(r, it) }, onDismiss = { renaming = null }) }
    deleting?.let { r ->
        DeleteDialog(stringResource(R.string.delete_remote_title, r.name), stringResource(R.string.delete_remote_text), onConfirm = { vm.delete(r) }, onDismiss = { deleting = null })
    }
    if (showWelcome) {
        AlertDialog(
            onDismissRequest = vm::dismissWelcome,
            title = { Text(stringResource(R.string.welcome_title)) },
            text = { Text(stringResource(R.string.welcome_body), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = vm::dismissWelcome) { Text(stringResource(R.string.welcome_ok)) } },
        )
    }
}

@Composable
private fun RemoteCard(
    r: RemoteEntity, hasIr: Boolean, onOpen: () -> Unit, onPower: () -> Unit, onFavorite: () -> Unit,
    onRename: () -> Unit, onDuplicate: (String) -> Unit, onDelete: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val cat = DeviceCategory.of(r.category)
    val suffix = stringResource(R.string.copy_suffix)
    var menu by remember { mutableStateOf(false) }
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, top = 4.dp, end = 4.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(cat.icon, null, Modifier.size(26.dp))
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, stringResource(R.string.more))
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(if (r.favorite) R.string.favorite_remove else R.string.favorite_add)) },
                            leadingIcon = { Icon(if (r.favorite) Icons.Filled.Star else Icons.Filled.StarBorder, null) },
                            onClick = { menu = false; onFavorite() },
                        )
                        DropdownMenuItem(text = { Text(stringResource(R.string.remote_rename)) }, onClick = { menu = false; onRename() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.duplicate)) }, onClick = { menu = false; onDuplicate(suffix) })
                        DropdownMenuItem(text = { Text(stringResource(R.string.delete)) }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f).padding(end = 4.dp)) {
                    Text(r.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        (if (r.favorite) "★ " else "") + stringResource(cat.labelRes), style = MaterialTheme.typography.bodySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalIconButton(
                    onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onPower() }, enabled = hasIr,
                    modifier = Modifier.padding(end = 6.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                ) { Icon(Icons.Filled.PowerSettingsNew, stringResource(R.string.key_power)) }
            }
        }
    }
}

@Composable
private fun CategoryTile(c: DeviceCategory, count: Int, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(
            Modifier.fillMaxWidth().height(106.dp).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Icon(c.icon, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(c.labelRes), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
