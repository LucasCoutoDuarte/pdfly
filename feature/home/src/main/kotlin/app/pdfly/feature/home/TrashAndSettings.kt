package app.pdfly.feature.home

import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.pdfly.core.data.*
import app.pdfly.core.designsystem.*
import app.pdfly.core.designsystem.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltViewModel
class TrashViewModel @Inject constructor(private val store: DocumentStore, settings: SettingsStore) : ViewModel() {
    val items = store.trashed().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val days = settings.settings.map { it.trashDays }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 30)
    fun restore(id: String, done: () -> Unit, failed: () -> Unit) { viewModelScope.launch { runCatching { store.restore(id) }.onSuccess { done() }.onFailure { failed() } } }
    fun delete(id: String) { viewModelScope.launch { store.deleteForever(id) } }
}

@Composable
fun TrashRoute(onBack: () -> Unit, model: TrashViewModel = hiltViewModel()) {
    val items by model.items.collectAsStateWithLifecycle()
    val days by model.days.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var deleting by remember { mutableStateOf<TrashEntry?>(null) }
    Scaffold(topBar = { ScreenBar(stringResource(R.string.trash), onBack) }, snackbarHost = { SnackbarHost(snack) }) { pad ->
        if (items?.isEmpty() == true) EmptyState(Tool.ZIP, stringResource(R.string.trash_empty), note(days), Modifier.padding(pad))
        else LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp, 0.dp, 8.dp, 24.dp)) {
            item { Text(note(days), Modifier.padding(bottom = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(items.orEmpty(), key = { it.id }) { entry ->
                Row(Modifier.animateItem().fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(entry.name, style = MaterialTheme.typography.titleSmall)
                        Text(ago(entry.deletedAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton({ model.restore(entry.id, { scope.launch { snack.showSnackbar(resources.getString(R.string.restored, entry.name)) } }, { scope.launch { snack.showSnackbar(resources.getString(R.string.fail_unknown)) } }) }) { Text(stringResource(R.string.restore)) }
                    IconButton({ deleting = entry }) { Icon(Icons.Rounded.DeleteForever, stringResource(R.string.delete_forever)) }
                }
            }
        }
    }
    deleting?.let { entry ->
        AlertDialog({ deleting = null }, { TextButton({ model.delete(entry.id); deleting = null }) { Text(stringResource(R.string.delete_forever)) } }, dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } }, text = { Text(stringResource(R.string.delete_forever_q, entry.name)) })
    }
}

@Composable private fun note(days: Int) = if (days > 0) stringResource(R.string.trash_note_days, days) else stringResource(R.string.trash_note_never)

@HiltViewModel
class SettingsViewModel @Inject constructor(private val store: SettingsStore) : ViewModel() {
    val state = store.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Settings())
    fun theme(value: ThemeMode) { viewModelScope.launch { store.theme(value) } }
    fun colors(value: Boolean) { viewModelScope.launch { store.wallpaperColors(value) } }
    fun days(value: Int) { viewModelScope.launch { store.trashDays(value) } }
}

@Composable
fun SettingsRoute(onTrash: () -> Unit, model: SettingsViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    SettingsScreen(state, model::theme, model::colors, model::days, onTrash)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(state: Settings, onTheme: (ThemeMode) -> Unit, onColors: (Boolean) -> Unit, onDays: (Int) -> Unit, onTrash: () -> Unit) {
    Scaffold(topBar = { ScreenBar(stringResource(R.string.nav_settings), null) }, contentWindowInsets = WindowInsets(0)) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp).widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.set_theme), style = MaterialTheme.typography.titleMedium)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val names = listOf(ThemeMode.SYSTEM to R.string.theme_system, ThemeMode.LIGHT to R.string.theme_light, ThemeMode.DARK to R.string.theme_dark)
                    names.forEachIndexed { i, (mode, name) -> SegmentedButton(state.theme == mode, { onTheme(mode) }, SegmentedButtonDefaults.itemShape(i, names.size)) { Text(stringResource(name)) } }
                }
            }
            if (Build.VERSION.SDK_INT >= 31) Row(Modifier.fillMaxWidth().toggleable(state.wallpaperColors, role = Role.Switch, onValueChange = onColors), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(stringResource(R.string.set_colors), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.set_colors_d), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(state.wallpaperColors, null)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.set_trash), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (days in listOf(7, 30, 90, 0)) FilterChip(state.trashDays == days, { onDays(days) }, { Text(if (days == 0) stringResource(R.string.set_never) else stringResource(R.string.set_days, days)) })
                }
                TextButton(onTrash, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.trash)) }
            }
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.secondaryContainer).padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Icon(Icons.Rounded.PhonelinkLock, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Column {
                    Text(stringResource(R.string.set_private), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(stringResource(R.string.set_private_d), color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            val context = LocalContext.current
            val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() }
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Brand()
                if (version != null) Text(stringResource(R.string.set_version, version), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
