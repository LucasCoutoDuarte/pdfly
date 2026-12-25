package app.pdfly.feature.viewer

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pdfly.core.data.*
import app.pdfly.core.designsystem.*
import app.pdfly.core.designsystem.R
import app.pdfly.core.domain.*
import app.pdfly.core.model.*
import app.pdfly.core.pdf.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.util.UUID
import javax.inject.Inject

data class ViewerState(val name: String, val pages: PagePreviews? = null, val ratios: List<Float> = emptyList(), val locked: Boolean = false, val wrong: Boolean = false, val failed: Boolean = false, val external: Boolean = false, val saved: Boolean = false)

@HiltViewModel
class ViewerViewModel @Inject constructor(saved: SavedStateHandle, private val store: DocumentStore, private val files: PdfFiles, private val rasterizer: PageRasterizer, @ApplicationContext private val context: Context) : ViewModel() {
    val file = File(checkNotNull(saved.get<String>("path")))
    private val dir = File(context.cacheDir, "picked/" + UUID.randomUUID()).apply { mkdirs() }
    private val inner = MutableStateFlow(ViewerState(file.name, external = !file.startsWith(store.root)))
    val state = inner.asStateFlow()
    /** What to print: without the password, when there was one. */
    var readable: File = file; private set

    init { open(null) }

    fun open(password: String?) {
        viewModelScope.launch {
            try {
                val (pages, ratios) = withContext(Dispatchers.IO) {
                    // The system renderer is the quick way in. PDFBox is needed only for passwords.
                    val direct = if (password == null) runCatching { PagePreviews(rasterizer, file) }.getOrNull() else null
                    val pages = direct ?: files.plainCopy(PdfInput(file, file.name, password), ToolContext(dir)).let { readable = it; PagePreviews(rasterizer, it) }
                    pages to pages.ratios()
                }
                inner.update { it.copy(pages = pages, ratios = ratios, locked = false) }
            } catch (e: CancellationException) { throw e
            } catch (e: ToolException) { inner.update { if (e.failure == ToolFailure.PASSWORD_REQUIRED) it.copy(locked = true, wrong = password != null) else it.copy(failed = true) }
            } catch (e: Exception) { inner.update { it.copy(failed = true) } }
        }
    }

    fun save() {
        viewModelScope.launch {
            val ok = runCatching { withContext(Dispatchers.IO) { val copy = file.copyTo(File(dir, "copy.pdf"), true); store.publish(ToolOutput(copy, file.name)) } }.isSuccess
            if (ok) inner.update { it.copy(saved = true) }
        }
    }
    override fun onCleared() { val pages = inner.value.pages; CoroutineScope(Dispatchers.IO).launch { pages?.close(); dir.deleteRecursively() } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerRoute(onBack: () -> Unit, onTool: (Tool, File) -> Unit, model: ViewerViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val snack = remember { SnackbarHostState() }
    var tools by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.saved) { if (state.saved) snack.showSnackbar(resources.getString(R.string.view_saved)) }
    Scaffold(
        topBar = {
            ScreenBar(state.name.substringBeforeLast('.'), onBack) {
                if (state.external && !state.saved && !state.failed) IconButton(model::save) { Icon(Icons.Rounded.SaveAlt, stringResource(R.string.view_save)) }
                IconButton({ context.share(listOf(model.file)) }) { Icon(Icons.Rounded.Share, stringResource(R.string.share)) }
                IconButton({ printPdf(context, model.readable, state.name) }, enabled = state.pages != null) { Icon(Icons.Rounded.Print, stringResource(R.string.print)) }
            }
        },
        floatingActionButton = { if (state.pages != null) ExtendedFloatingActionButton({ Text(stringResource(R.string.use_in)) }, { Icon(Icons.Rounded.AutoFixHigh, null) }, { tools = true }, containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) },
        snackbarHost = { SnackbarHost(snack) }, containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) { pad ->
        val pages = state.pages
        Box(Modifier.padding(pad).fillMaxSize()) {
            when {
                state.failed -> EmptyState(Tool.SPLIT, stringResource(R.string.view_failed), null)
                state.locked -> {
                    var password by rememberSaveable { mutableStateOf("") }
                    Column(Modifier.padding(24.dp).widthIn(max = 480.dp).align(Alignment.TopCenter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.pick_locked), style = MaterialTheme.typography.titleLarge)
                        PasswordField(password, { password = it }, state.wrong)
                        Button({ model.open(password) }, enabled = password.isNotEmpty()) { Text(stringResource(R.string.pick_unlock)) }
                    }
                }
                pages != null -> Pages(pages, state.ratios)
            }
        }
    }
    if (tools) ModalBottomSheet({ tools = false }) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp)) {
            items(Tool.entries.filter { !it.images }) { tool ->
                Row(Modifier.fillMaxWidth().clickable { tools = false; onTool(tool, model.file) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ToolTile(tool, Modifier.size(48.dp)); Text(stringResource(tool.title), Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.Pages(pages: PagePreviews, ratios: List<Float>) {
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    val list = rememberLazyListState(); val sideways = rememberScrollState()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) {
        // Looks at two-finger gestures before the lists do, and leaves one-finger scrolling to them.
        awaitEachGesture {
            awaitFirstDown(false, PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } > 1) { zoom = (zoom * event.calculateZoom()).coerceIn(1f, 5f); event.changes.forEach { it.consume() } }
            } while (event.changes.any { it.pressed })
        }
    }) {
        val screen = maxWidth
        val width = minOf(screen, 900.dp) * zoom
        // Resolution follows the size on screen in steps, so a pinch does not draw every page dozens of times.
        val dpi = with(density) { (width.toPx() / 8.27f).toInt().coerceIn(72, 400) }.let { it / 72 * 72 + 36 }
        Box(Modifier.fillMaxSize().horizontalScroll(sideways, zoom > 1f), Alignment.TopCenter) {
            LazyColumn(Modifier.width(maxOf(screen, width)).fillMaxHeight(), list, PaddingValues(0.dp, 8.dp, 0.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                items(ratios.size, key = { it }) { i -> PageImage(i, ratios[i], Modifier.width(width).padding(horizontal = 8.dp), dpi) { pages.page(it, dpi) } }
            }
        }
    }
    val current by remember { derivedStateOf { list.firstVisibleItemIndex + 1 } }
    Surface(Modifier.align(Alignment.BottomStart).padding(16.dp), MaterialTheme.shapes.extraLarge, MaterialTheme.colorScheme.inverseSurface) {
        Text(stringResource(R.string.page_of, current, ratios.size), Modifier.padding(14.dp, 8.dp), style = MaterialTheme.typography.labelMedium)
    }
}
