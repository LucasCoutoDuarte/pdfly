package app.pdfly.feature.home

import android.text.format.Formatter
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.carousel.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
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
import java.io.File
import java.text.Normalizer
import javax.inject.Inject

data class HomeState(val recent: List<DocItem> = emptyList(), val pinned: List<Tool> = emptyList())

@HiltViewModel
class HomeViewModel @Inject constructor(store: DocumentStore, settings: SettingsStore) : ViewModel() {
    val state = combine(store.recent(4), settings.settings) { recent, s -> HomeState(recent, Tool.entries.filter { it.name in s.pinned }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeState())
}

@Composable
fun HomeRoute(onTool: (Tool) -> Unit, onOpen: (File) -> Unit, model: HomeViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    HomeScreen(state, onTool, onOpen)
}

private val stage = listOf(Tool.MERGE, Tool.COMPRESS, Tool.SIGN, Tool.IMAGES, Tool.REDACT)
private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(state: HomeState, onTool: (Tool) -> Unit, onOpen: (File) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val resources = LocalResources.current
    val found = remember(query, resources) { if (query.isBlank()) null else Tool.entries.filter { plain(resources.getString(it.title) + " " + resources.getString(it.detail)).contains(plain(query.trim())) } }
    LazyVerticalGrid(
        GridCells.Adaptive(156.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.only(WindowInsetsSides.Top).asPaddingValues().let { PaddingValues(16.dp, it.calculateTopPadding() + 20.dp, 16.dp, 104.dp) },
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { Brand(Modifier.padding(bottom = 20.dp)) }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(stringResource(R.string.home_title), Modifier.padding(end = 40.dp, bottom = 12.dp).widthIn(max = 520.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            TextField(
                query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 12.dp), singleLine = true, shape = MaterialTheme.shapes.extraLarge,
                placeholder = { Text(stringResource(R.string.home_search)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = if (query.isEmpty()) null else { { IconButton({ query = "" }) { Icon(Icons.Rounded.Close, stringResource(R.string.clear)) } } },
                colors = TextFieldDefaults.colors(focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            )
        }
        if (found != null) {
            if (found.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text(stringResource(R.string.home_none, query), Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(found, key = { it.name }) { ToolRow(it, Modifier.animateItem()) { onTool(it) } }
            return@LazyVerticalGrid
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            val carousel = rememberCarouselState { stage.size }
            HorizontalMultiBrowseCarousel(carousel, preferredItemWidth = 208.dp, Modifier.fillMaxWidth().height(208.dp), itemSpacing = 8.dp) { i ->
                val shape = carouselItemDrawInfo
                // The name follows the visible part of the card and leaves before it would be cut.
                val label = Modifier.graphicsLayer {
                    translationX = shape.maskRect.left
                    alpha = if (shape.maxSize == 0f) 1f else ((shape.size / shape.maxSize - .75f) / .25f).coerceIn(0f, 1f)
                }
                StageCard(stage[i], i * 120, Modifier.maskClip(MaterialTheme.shapes.extraLarge), label) { onTool(stage[i]) }
            }
        }
        if (state.recent.isNotEmpty()) {
            title(R.string.home_recent)
            items(state.recent, key = { it.file.path }, span = { GridItemSpan(if (maxLineSpan >= 4) maxLineSpan / 2 else maxLineSpan) }) { DocRow(it, Modifier.animateItem(), { onOpen(it.file) }) }
        }
        if (state.pinned.isNotEmpty()) {
            title(R.string.home_pinned)
            items(state.pinned, key = { "pin" + it.name }) { ToolRow(it, Modifier.animateItem()) { onTool(it) } }
        }
        for (group in listOf(ToolGroup.ASSEMBLE, ToolGroup.CONVERT, ToolGroup.CONTENT, ToolGroup.PAGES, ToolGroup.SECURE)) {
            title(group.title)
            items(Tool.entries.filter { it.group == group }, key = { it.name }) { ToolRow(it) { onTool(it) } }
        }
    }
}

private fun LazyGridScope.title(text: Int) = item(span = { GridItemSpan(maxLineSpan) }) {
    Text(stringResource(text), Modifier.padding(top = 28.dp, bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun StageCard(tool: Tool, delay: Int, modifier: Modifier, label: Modifier, onClick: () -> Unit) {
    val tint = tool.group.tint()
    val progress by rememberGlyphProgress(true, 250 + delay)
    Box(modifier.fillMaxSize().background(tint.container).clickable(onClickLabel = stringResource(tool.title), onClick = onClick)) {
        ToolGlyph(tool, Modifier.align(Alignment.TopCenter).padding(top = 14.dp).size(124.dp), tint.ink) { progress }
        Text(stringResource(tool.title), label.align(Alignment.BottomStart).padding(18.dp, 14.dp), color = tint.ink, style = MaterialTheme.typography.titleLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
}

/** The drawing plays while the finger is down, so the touch itself explains the tool. */
@Composable
fun ToolRow(tool: Tool, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val progress by rememberGlyphProgress(pressed)
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(touch, LocalIndication.current, role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ToolTile(tool, Modifier.size(52.dp)) { progress }
        Text(stringResource(tool.title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun DocRow(item: DocItem, modifier: Modifier = Modifier, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    val date = ago(item.modified)
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).heightIn(min = 64.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(width = 44.dp, height = 52.dp).clip(MaterialTheme.shapes.small).background(if (item.isFolder) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest), Alignment.Center) {
            if (item.isFolder) Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            else Text(item.file.extension.uppercase().take(4), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        Column(Modifier.weight(1f)) {
            Text(item.name.let { if (item.isFolder) it else it.substringBeforeLast('.') }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (item.isFolder) date else "${Formatter.formatShortFileSize(context, item.size)}, $date", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}
