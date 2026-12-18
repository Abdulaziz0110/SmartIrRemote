package com.smartir.remote.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.smartir.remote.R
import com.smartir.remote.data.db.BrandCount
import com.smartir.remote.data.db.ProfileHit
import com.smartir.remote.data.repo.ProfileRepository
import com.smartir.remote.domain.Brands
import com.smartir.remote.domain.DeviceCategory
import com.smartir.remote.ui.components.AppTopBar
import com.smartir.remote.ui.components.EmptyState
import com.smartir.remote.ui.components.ListPadding
import com.smartir.remote.ui.components.ListRow
import com.smartir.remote.ui.components.SectionTitle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BrandsViewModel @Inject constructor(saved: SavedStateHandle, repo: ProfileRepository) : ViewModel() {
    val category = DeviceCategory.of(saved.get<String>("category"))

    /** null while loading */
    private val _brands = MutableStateFlow<List<BrandCount>?>(null)
    val brands: StateFlow<List<BrandCount>?> = _brands.asStateFlow()

    init { viewModelScope.launch { _brands.value = repo.brands(category.name) } }
}

/** Step 1 after choosing a device type: the brand, or "I do not know" = try every code. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrandsScreen(
    onBack: () -> Unit, onScanAll: (DeviceCategory) -> Unit, onBrand: (DeviceCategory, String) -> Unit,
    vm: BrandsViewModel = hiltViewModel(),
) {
    val brands by vm.brands.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val all = brands.orEmpty()
    val shown = remember(all, query) { all.filter { query.isBlank() || it.brand.contains(query.trim(), ignoreCase = true) } }
    val popular = remember(all) {
        all.filter { Brands.popularity(it.brand) > 0 }.sortedByDescending { Brands.popularity(it.brand) }.take(12)
    }
    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = { AppTopBar(stringResource(vm.category.labelRes), onBack, subtitle = stringResource(R.string.brands_subtitle)) },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "scan") {
                ListRow(
                    Icons.Filled.Sensors, stringResource(R.string.brands_scan_all), stringResource(R.string.brands_scan_all_hint),
                    onClick = { onScanAll(vm.category) },
                    container = MaterialTheme.colorScheme.primary, content = MaterialTheme.colorScheme.onPrimary,
                )
            }
            if (brands == null) {
                item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 24.dp)) }
                return@LazyColumn
            }
            item(key = "query") {
                OutlinedTextField(
                    query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.brands_search, all.size)) },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                )
            }
            if (query.isBlank() && popular.isNotEmpty()) {
                item(key = "popular") {
                    Column {
                        SectionTitle(stringResource(R.string.brands_popular))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            popular.forEach { b -> SuggestionChip(onClick = { onBrand(vm.category, b.brand) }, label = { Text(b.brand, style = MaterialTheme.typography.titleSmall) }) }
                        }
                        SectionTitle(stringResource(R.string.brands_all))
                    }
                }
            }
            if (shown.isEmpty()) item(key = "none") { EmptyState(Icons.Filled.SearchOff, stringResource(R.string.brands_none)) }
            items(shown, key = { "b" + it.brand.lowercase() }) { b ->
                Card(
                    onClick = { onBrand(vm.category, b.brand) }, modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(b.brand, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text(b.n.toString(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@HiltViewModel
class ModelsViewModel @Inject constructor(saved: SavedStateHandle, repo: ProfileRepository) : ViewModel() {
    val category = DeviceCategory.of(saved.get<String>("category"))
    val brand: String = saved.get<String>("brand").orEmpty()
    private val _models = MutableStateFlow<List<ProfileHit>?>(null)
    val models: StateFlow<List<ProfileHit>?> = _models.asStateFlow()

    init { viewModelScope.launch { _models.value = repo.models(category.name, brand) } }
}

/** Step 2: try all codes of the brand, or pick the exact model. */
@Composable
fun ModelsScreen(
    onBack: () -> Unit, onScan: (DeviceCategory, String) -> Unit, onModel: (DeviceCategory, String) -> Unit,
    vm: ModelsViewModel = hiltViewModel(),
) {
    val models by vm.models.collectAsStateWithLifecycle()
    Scaffold(topBar = { AppTopBar(vm.brand, onBack, subtitle = stringResource(vm.category.labelRes)) }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "scan") {
                ListRow(
                    Icons.Filled.Sensors, stringResource(R.string.models_scan, vm.brand), stringResource(R.string.models_scan_hint),
                    onClick = { onScan(vm.category, vm.brand) },
                    container = MaterialTheme.colorScheme.primary, content = MaterialTheme.colorScheme.onPrimary,
                )
            }
            item(key = "title") { SectionTitle(stringResource(R.string.models_pick)) }
            items(models.orEmpty(), key = { it.id }) { m -> HitCard(m, title = m.model.ifBlank { m.brand }, text = null) { onModel(vm.category, m.id) } }
        }
    }
}

@Composable
private fun HitCard(m: ProfileHit, title: String, text: String?, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull(text, m.protocol.replace('_', ' ')).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ------------------------------------------------------------------ search across the whole database
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(private val repo: ProfileRepository) : ViewModel() {
    val query = MutableStateFlow("")

    /** null until the current text was searched, so "nothing found" never flashes too early */
    val results: StateFlow<List<ProfileHit>?> = query
        .debounce(250)
        .mapLatest { q -> if (q.trim().length < 2) null else repo.search(q.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

private fun categoryOf(hit: ProfileHit): DeviceCategory = DeviceCategory.of(hit.categories.substringBefore(','))

@Composable
fun SearchScreen(onBack: () -> Unit, onPick: (String, String) -> Unit, vm: SearchViewModel = hiltViewModel()) {
    val q by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    Scaffold(modifier = Modifier.imePadding(), topBar = { AppTopBar(stringResource(R.string.search_title), onBack) }) { pad ->
        Column(Modifier.padding(pad)) {
            OutlinedTextField(
                q, { vm.query.value = it }, singleLine = true,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (q.trim().length >= 2 && results?.isEmpty() == true) EmptyState(Icons.Filled.SearchOff, stringResource(R.string.search_none))
            LazyColumn(contentPadding = ListPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(results.orEmpty(), key = { it.id }) { h ->
                    val cat = categoryOf(h)
                    HitCard(h, title = "${h.brand} ${h.model}".trim(), text = stringResource(cat.labelRes)) { onPick(cat.name, h.id) }
                }
            }
        }
    }
}
