package app.pdfly.feature.home

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pdfly.core.data.*
import app.pdfly.core.designsystem.*
import app.pdfly.core.designsystem.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class FilesState(val folder: File, val isRoot: Boolean, val query: String, val items: List<DocItem>?)
sealed interface FilesEvent { data class Trashed(val name: String, val ids: List<String>) : FilesEvent; data class Message(val text: Int) : FilesEvent }

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FilesViewModel @Inject constructor(private val store: DocumentStore, private val saved: SavedStateHandle, @ApplicationContext private val context: android.content.Context) : ViewModel() {
    private val folder = saved.getStateFlow("folder", store.root.path)
    private val query = saved.getStateFlow("query", "")
    val state = combine(folder, query, ::Pair).flatMapLatest { (path, text) ->
        val current = File(path).takeIf { it.isDirectory } ?: store.root
        store.list(current, text).map { FilesState(current, current == store.root, text, it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FilesState(store.root, true, "", null))
    val folders = store.folders().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val root get() = store.root
    val events = Channel<FilesEvent>(Channel.BUFFERED)

    fun enter(target: File) { saved["query"] = ""; saved["folder"] = target.path }
    fun up() { if (query.value.isNotEmpty()) saved["query"] = "" else state.value.folder.parentFile?.let(::enter) }
    fun search(text: String) { saved["query"] = text }
    fun create(name: String) = act { store.createFolder(state.value.folder, name) }
    fun rename(file: File, name: String) = act { store.rename(file, name) }
    fun move(file: File, to: File) = act { store.move(file, to) }
    fun trash(item: DocItem) = act { events.send(FilesEvent.Trashed(item.name, store.moveToTrash(listOf(item.file)))) }
    fun undo(ids: List<String>) = act { ids.forEach { store.restore(it) } }
    fun import(uris: List<Uri>) = act(R.string.files_import_failed) {
        val dir = File(context.cacheDir, "picked/" + java.util.UUID.randomUUID())
        try { uris.forEach { uri -> val file = store.import(uri, dir); store.publish(app.pdfly.core.domain.ToolOutput(file, file.name), state.value.folder) } } finally { dir.deleteRecursively() }
    }
    fun export(file: File, to: Uri) = act(R.string.fail_unknown) {
        withContext(Dispatchers.IO) { (context.contentResolver.openOutputStream(to, "wt") ?: throw java.io.IOException()).use { out -> file.inputStream().use { it.copyTo(out) } } }
        events.send(FilesEvent.Message(R.string.done))
    }
    private fun act(problem: Int = R.string.files_bad_name, body: suspend () -> Unit) {
        viewModelScope.launch { try { body() } catch (e: CancellationException) { throw e } catch (e: Exception) { events.send(FilesEvent.Message(problem)) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesRoute(onOpen: (File) -> Unit, onUse: (File) -> Unit, onTrash: () -> Unit, model: FilesViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val folders by model.folders.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snack = remember { SnackbarHostState() }
    var menu by remember { mutableStateOf<DocItem?>(null) }
    var renaming by remember { mutableStateOf<DocItem?>(null) }
    var moving by remember { mutableStateOf<DocItem?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var exporting by rememberSaveable { mutableStateOf<String?>(null) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) model.import(it) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { to -> exporting?.let { from -> if (to != null) model.export(File(from), to) }; exporting = null }
    LaunchedEffect(Unit) {
        for (event in model.events) when (event) {
            is FilesEvent.Message -> snack.showSnackbar(resources.getString(event.text))
            is FilesEvent.Trashed -> if (snack.showSnackbar(resources.getString(R.string.files_deleted, event.name), resources.getString(R.string.undo), duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) model.undo(event.ids)
        }
    }
    BackHandler(!state.isRoot || state.query.isNotEmpty()) { model.up() }
    Scaffold(
        topBar = {
            ScreenBar(if (state.isRoot) stringResource(R.string.nav_files) else state.folder.name, if (state.isRoot) null else model::up) {
                IconButton({ creating = true }) { Icon(Icons.Rounded.CreateNewFolder, stringResource(R.string.files_folder)) }
                IconButton(onTrash) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.trash)) }
            }
        },
        floatingActionButton = { ExtendedFloatingActionButton({ Text(stringResource(R.string.files_import)) }, { Icon(Icons.Rounded.Add, null) }, { import.launch(arrayOf("application/pdf")) }) },
        snackbarHost = { SnackbarHost(snack) }, contentWindowInsets = WindowInsets(0),
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(state.query, model::search, Modifier.fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 8.dp), singleLine = true, shape = MaterialTheme.shapes.extraLarge, placeholder = { Text(stringResource(R.string.files_search)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) })
            val items = state.items
            when {
                items == null -> Unit
                items.isEmpty() && state.query.isNotEmpty() -> Text(stringResource(R.string.files_none), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                items.isEmpty() -> EmptyState(Tool.ORGANIZE, stringResource(R.string.files_empty), stringResource(R.string.files_empty_d))
                else -> LazyVerticalGrid(GridCells.Adaptive(320.dp), contentPadding = PaddingValues(16.dp, 0.dp, 8.dp, 96.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(items, key = { it.file.path }) { item ->
                        DocRow(item, Modifier.animateItem(), { if (item.isFolder) model.enter(item.file) else onOpen(item.file) }) { IconButton({ menu = item }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.more)) } }
                    }
                }
            }
        }
    }
    menu?.let { item ->
        ModalBottomSheet({ menu = null }) {
            Text(item.name, Modifier.padding(24.dp, 0.dp, 24.dp, 12.dp), style = MaterialTheme.typography.titleMedium)
            @Composable fun row(icon: androidx.compose.ui.graphics.vector.ImageVector, text: Int, run: () -> Unit) =
                ListItem({ Text(stringResource(text)) }, Modifier.selectable(false) { menu = null; run() }, leadingContent = { Icon(icon, null) }, colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
            if (!item.isFolder) {
                if (item.file.extension.lowercase() == "pdf") row(Icons.Rounded.AutoFixHigh, R.string.use_in) { onUse(item.file) }
                row(Icons.Rounded.Share, R.string.share) { context.share(listOf(item.file)) }
                row(Icons.Rounded.SaveAlt, R.string.export) { exporting = item.file.path; export.launch(item.name) }
            }
            row(Icons.Rounded.Edit, R.string.files_rename) { renaming = item }
            row(Icons.Rounded.DriveFileMove, R.string.files_move) { moving = item }
            row(Icons.Rounded.DeleteOutline, R.string.files_delete) { model.trash(item) }
            Spacer(Modifier.navigationBarsPadding().height(12.dp))
        }
    }
    renaming?.let { item -> TextDialog(stringResource(R.string.files_rename), stringResource(R.string.files_name), if (item.isFolder) item.name else item.name.substringBeforeLast('.'), null, { renaming = null }) { model.rename(item.file, it); renaming = null } }
    if (creating) TextDialog(stringResource(R.string.files_folder), stringResource(R.string.files_folder_name), "", null, { creating = false }) { model.create(it); creating = false }
    moving?.let { item ->
        AlertDialog({ moving = null }, {}, dismissButton = { TextButton({ moving = null }) { Text(stringResource(R.string.cancel)) } }, title = { Text(stringResource(R.string.files_move)) }, text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(folders.filter { it != item.file.parentFile && !it.startsWith(item.file) }) { folder ->
                    TextButton({ model.move(item.file, folder); moving = null }, Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Folder, null); Spacer(Modifier.width(12.dp))
                        Text(if (folder == model.root) stringResource(R.string.nav_files) else folder.relativeTo(model.root).path, Modifier.weight(1f))
                    }
                }
            }
        })
    }
}
