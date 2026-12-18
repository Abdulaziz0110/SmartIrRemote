package com.smartir.remote.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.core.os.LocaleListCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.smartir.remote.R
import com.smartir.remote.data.repo.AppSettings
import com.smartir.remote.data.repo.BackupRepository
import com.smartir.remote.data.repo.FlipperIrParser
import com.smartir.remote.data.repo.IrdbDownloader
import com.smartir.remote.data.repo.ProfileRepository
import com.smartir.remote.data.repo.SettingsStore
import com.smartir.remote.domain.CustomProfileBuilder
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ui.components.AppTopBar
import com.smartir.remote.ui.components.KeepScreenOn
import com.smartir.remote.ui.components.MessageEffect
import com.smartir.remote.ui.components.Panel
import com.smartir.remote.ui.components.SwitchRow
import com.smartir.remote.ui.components.UiMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val store: SettingsStore,
    private val profiles: ProfileRepository,
    private val backups: BackupRepository,
    private val downloader: IrdbDownloader,
    @ApplicationContext private val ctx: Context,
) : ViewModel() {
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val stats = combine(profiles.observeCount(), profiles.observeBrandCount()) { a, b -> a to b }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0 to 0)
    val download = downloader.state
    val messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)

    init {
        viewModelScope.launch {
            downloader.state.collect { s ->
                if (s !is IrdbDownloader.State.Done) return@collect
                if (s.result.failed) messages.emit(UiMessage(R.string.msg_download_failed))
                if (s.result.imported > 0) messages.emit(UiMessage(R.string.msg_download_done, s.result.imported))
                downloader.consume()
            }
        }
    }

    fun language(): String = AppCompatDelegate.getApplicationLocales().toLanguageTags().substringBefore('-')
    fun setLanguage(tag: String) = AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
    fun setTheme(v: Int) { viewModelScope.launch { store.setTheme(v) } }
    fun setHaptic(v: Boolean) { viewModelScope.launch { store.setHaptic(v) } }
    fun setVolumeKeys(v: Boolean) { viewModelScope.launch { store.setVolumeKeys(v) } }
    fun setKeepOn(v: Boolean) { viewModelScope.launch { store.setKeepOn(v) } }
    fun startDownload() = downloader.start()

    /** Runs a file operation; every problem with the file ends in the same short message. */
    private fun fileTask(block: suspend () -> UiMessage) {
        viewModelScope.launch {
            val m = try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: IOException) {
                UiMessage(R.string.msg_file_failed)
            } catch (e: SecurityException) {
                UiMessage(R.string.msg_file_failed)
            }
            messages.emit(m)
        }
    }

    private fun readText(uri: Uri): String =
        ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: throw IOException("cannot open file")

    private fun writer(uri: Uri) = ctx.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter() ?: throw IOException("cannot write file")

    fun importProfiles(uris: List<Uri>) = fileTask {
        var imported = 0
        var skipped = 0
        var failed = false
        for (uri in uris) {
            val r = profiles.importStream { ctx.contentResolver.openInputStream(uri) }
            imported += r.imported; skipped += r.skipped
            failed = failed || r.failed
        }
        if (failed && imported == 0) UiMessage(R.string.msg_not_profiles) else UiMessage(R.string.msg_imported, imported, skipped)
    }

    fun exportProfiles(uri: Uri) = fileTask { UiMessage(R.string.msg_exported, writer(uri).use { profiles.exportAll(it) }) }

    fun backup(uri: Uri) = fileTask {
        val text = backups.createBackup()
        writer(uri).use { it.write(text) }
        UiMessage(R.string.msg_backup_done)
    }

    private suspend fun restoreText(text: String): UiMessage {
        val n = backups.restore(text) ?: return UiMessage(R.string.msg_not_backup)
        return UiMessage(R.string.msg_restored, n)
    }

    fun restore(uri: Uri) = fileTask { restoreText(readText(uri)) }

    /** Pasted text: a Flipper .ir file, profile JSON, or a remote shared from another phone. */
    fun importPasted(text: String, category: DeviceCategory) = fileTask {
        val t = text.trim()
        when {
            t.startsWith("Filetype", ignoreCase = true) || t.startsWith("name:", ignoreCase = true) -> {
                val p = FlipperIrParser.parse(t, listOf("Pasted", "Pasted", "pasted.ir"), source = "pasted")
                    ?.let { it.copy(id = "p_" + System.currentTimeMillis(), categories = CustomProfileBuilder.categoriesFor(category.name), license = "") }
                if (p == null) UiMessage(R.string.msg_not_profiles)
                else profiles.insertProfiles(listOf(p), isUser = true).let { UiMessage(R.string.msg_imported, it.imported, it.skipped) }
            }
            t.startsWith("{") && "\"remotes\"" in t -> restoreText(t)
            else -> profiles.importText(t).let { r ->
                if (r.failed) UiMessage(R.string.msg_not_profiles) else UiMessage(R.string.msg_imported, r.imported, r.skipped)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onHistory: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val download by vm.download.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    var lang by remember { mutableStateOf(vm.language()) }
    var showPaste by remember { mutableStateOf(false) }
    var showIrdb by remember { mutableStateOf(false) }
    MessageEffect(vm.messages, snack)
    KeepScreenOn(download is IrdbDownloader.State.Running)

    val importL = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) vm.importProfiles(it) }
    val restoreL = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.restore(uri) }
    val exportL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) vm.exportProfiles(uri) }
    val backupL = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) vm.backup(uri) }
    val any = arrayOf("*/*")

    Scaffold(
        topBar = { AppTopBar(stringResource(R.string.settings_title), onBack) },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Column(
            Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Panel {
                Text(stringResource(R.string.set_language), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("" to R.string.lang_system, "uz" to R.string.lang_uz, "ru" to R.string.lang_ru, "en" to R.string.lang_en).forEach { (tag, label) ->
                        FilterChip(lang == tag, { lang = tag; vm.setLanguage(tag) }, { Text(stringResource(label)) })
                    }
                }
                Text(stringResource(R.string.set_theme), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to R.string.theme_system, 1 to R.string.theme_light, 2 to R.string.theme_dark).forEach { (v, label) ->
                        FilterChip(s.theme == v, { vm.setTheme(v) }, { Text(stringResource(label)) })
                    }
                }
            }
            Panel {
                Text(stringResource(R.string.set_remote), style = MaterialTheme.typography.titleMedium)
                SwitchRow(stringResource(R.string.set_haptic), s.haptic, onChange = vm::setHaptic)
                SwitchRow(stringResource(R.string.set_volume_keys), s.volumeKeys, onChange = vm::setVolumeKeys)
                SwitchRow(stringResource(R.string.set_keep_on), s.keepScreenOn, onChange = vm::setKeepOn)
            }
            Panel {
                Text(stringResource(R.string.set_my_data), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.set_my_data_hint), style = MaterialTheme.typography.bodySmall)
                Button({ backupL.launch("smart_ir_backup.json") }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_backup)) }
                OutlinedButton({ restoreL.launch(any) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_restore)) }
                OutlinedButton({ showPaste = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_paste)) }
            }
            Panel {
                Text(stringResource(R.string.set_database), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.db_stats, stats.first, stats.second), style = MaterialTheme.typography.bodyMedium)
                val d = download
                OutlinedButton({ showIrdb = true }, Modifier.fillMaxWidth(), enabled = d !is IrdbDownloader.State.Running) {
                    Text(if (d is IrdbDownloader.State.Running) stringResource(R.string.download_progress, d.count) else stringResource(R.string.set_download))
                }
                OutlinedButton({ importL.launch(any) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_import)) }
                OutlinedButton({ exportL.launch("my_ir_profiles.json") }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_export)) }
                OutlinedButton(onHistory, Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_history)) }
            }
            Text(stringResource(R.string.about_sources), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (showIrdb) {
        AlertDialog(
            onDismissRequest = { showIrdb = false },
            title = { Text(stringResource(R.string.set_download)) },
            text = { Text(stringResource(R.string.irdb_notice), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { showIrdb = false; vm.startDownload() }) { Text(stringResource(R.string.download)) } },
            dismissButton = { TextButton(onClick = { showIrdb = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (showPaste) PasteDialog(onImport = vm::importPasted) { showPaste = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PasteDialog(onImport: (String, DeviceCategory) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf(DeviceCategory.TV) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.set_paste)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.paste_hint), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(text, { text = it }, minLines = 4, maxLines = 7, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.paste_category), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DeviceCategory.entries.forEach { c -> FilterChip(cat == c, { cat = c }, { Text(stringResource(c.labelRes)) }) }
                }
            }
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onDismiss(); onImport(text, cat) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
