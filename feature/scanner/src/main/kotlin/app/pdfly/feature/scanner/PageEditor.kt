package app.pdfly.feature.scanner

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pdfly.core.designsystem.*
import app.pdfly.core.designsystem.R
import app.pdfly.core.vision.*

class PageActions(
    val update: (ScanPage) -> Unit = {}, val lookForAll: (ScanPage) -> Unit = {}, val move: (Int) -> Unit = {}, val remove: () -> Unit = {}, val detect: () -> Unit = {}, val back: () -> Unit = {},
    val photo: suspend (ScanPage, Int) -> Bitmap? = { _, _ -> null }, val preview: suspend (ScanPage, Int) -> Bitmap? = { _, _ -> null },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageEditor(page: ScanPage, index: Int, count: Int, on: PageActions, startTab: Int = 1) {
    var tab by rememberSaveable { mutableIntStateOf(startTab) }
    Scaffold(topBar = {
        ScreenBar(stringResource(R.string.page_of, index + 1, count), on.back) {
            if (count > 1) {
                IconButton({ on.move(-1) }, enabled = index > 0) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.page_earlier, index + 1)) }
                IconButton({ on.move(1) }, enabled = index < count - 1) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.page_later, index + 1)) }
            }
            IconButton({ on.update(page.copy(turn = (page.turn + 90) % 360, patches = emptyList())) }) { Icon(Icons.AutoMirrored.Rounded.RotateRight, stringResource(R.string.page_turn, index + 1)) }
            IconButton(on.remove) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.page_remove, index + 1)) }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            PrimaryTabRow(tab) { listOf(R.string.scan_edges, R.string.scan_look, R.string.scan_clean).forEachIndexed { i, name -> Tab(tab == i, { tab = i }, text = { Text(stringResource(name)) }) } }
            Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), Alignment.Center) { if (tab == 0) Edges(page, on) else Result(page, on, tab == 2) }
            Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 640.dp).padding(16.dp, 0.dp, 16.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (tab) {
                    0 -> {
                        Text(stringResource(R.string.scan_edges_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilledTonalButton(on.detect) { Text(stringResource(R.string.scan_auto)) }; TextButton({ on.update(page.copy(quad = Quad.FULL)) }) { Text(stringResource(R.string.scan_whole)) } }
                    }
                    1 -> {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(ScanFilter.CLEAN to R.string.filter_clean, ScanFilter.ORIGINAL to R.string.filter_original, ScanFilter.GRAY to R.string.filter_gray, ScanFilter.BLACK_WHITE to R.string.filter_bw)) { (f, name) -> FilterChip(page.filter == f, { on.update(page.copy(filter = f)) }, { Text(stringResource(name)) }) }
                        }
                        Level(R.string.scan_brightness, page.brightness) { on.update(page.copy(brightness = it)) }
                        Level(R.string.scan_contrast, page.contrast) { on.update(page.copy(contrast = it)) }
                        if (count > 1) TextButton({ on.lookForAll(page) }) { Text(stringResource(R.string.scan_apply_all)) }
                    }
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.scan_clean_hint), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        IconButton({ on.update(page.copy(patches = page.patches.dropLast(1))) }, enabled = page.patches.isNotEmpty()) { Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.undo)) }
                    }
                }
            }
        }
    }
}

/** Applies when the finger leaves, because each change redraws the whole page. */
@Composable
private fun Level(name: Int, value: Float, onChange: (Float) -> Unit) {
    var now by remember(value) { mutableFloatStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) { Text(stringResource(name), Modifier.width(96.dp)); Slider(now, { now = it }, Modifier.weight(1f), valueRange = -.6f..(.6f), onValueChangeFinished = { onChange(now) }) }
}

@Composable
private fun Edges(page: ScanPage, on: PageActions) {
    val photo by produceState<Bitmap?>(null, page.photo) { value = on.photo(page, 1200) }
    var quad by remember(page.quad) { mutableStateOf(page.quad) }
    val latest by rememberUpdatedState(page)
    val bitmap = photo ?: return
    val edge = MaterialTheme.colorScheme.primary; val fill = MaterialTheme.colorScheme.primaryContainer
    Box(Modifier.aspectRatio(bitmap.width.toFloat() / bitmap.height)) {
        Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.fillMaxSize().pointerInput(page.id) {
            var held = 0
            detectDragGestures({ at -> held = quad.corners.indices.minBy { i -> (Offset(quad.corners[i].x * size.width, quad.corners[i].y * size.height) - at).getDistance() } }, { on.update(latest.copy(quad = quad, patches = emptyList())) }) { change, move ->
                change.consume()
                val s = quad.corners[held]; val next = quad.with(held, Spot((s.x + move.x / size.width).coerceIn(0f, 1f), (s.y + move.y / size.height).coerceIn(0f, 1f)))
                // A crossed shape cannot be straightened.
                if (next.isConvex) quad = next
            }
        }) {
            val points = quad.corners.map { Offset(it.x * size.width, it.y * size.height) }
            val path = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }
            drawPath(path, fill, .18f); drawPath(path, edge, style = Stroke(3.dp.toPx()))
            points.forEach { drawCircle(fill, 13.dp.toPx(), it); drawCircle(edge, 13.dp.toPx(), it, style = Stroke(3.dp.toPx())) }
        }
    }
}

@Composable
private fun Result(page: ScanPage, on: PageActions, painting: Boolean) {
    val image by produceState<Bitmap?>(null, page) { value = on.preview(page, 1200) }
    var stroke by remember { mutableStateOf<List<Spot>>(emptyList()) }
    val latest by rememberUpdatedState(page)
    val bitmap = image ?: return
    val brush = MaterialTheme.colorScheme.primary.copy(alpha = .45f)
    var shape = Modifier.aspectRatio(bitmap.width.toFloat() / bitmap.height)
    if (painting) shape = shape.pointerInput(page.id) {
        detectDragGestures({ stroke = listOf(Spot(it.x / size.width, it.y / size.height)) }, { on.update(latest.copy(patches = latest.patches + Patch(stroke, BRUSH))); stroke = emptyList() }, { stroke = emptyList() }) { change, _ -> change.consume(); stroke = stroke + Spot(change.position.x / size.width, change.position.y / size.height) }
    }
    Box(shape.border(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.fillMaxSize()) { if (stroke.isNotEmpty()) drawPath(Path().apply { stroke.forEachIndexed { i, s -> if (i == 0) moveTo(s.x * size.width, s.y * size.height) else lineTo(s.x * size.width, s.y * size.height) } }, brush, style = Stroke(BRUSH * size.width, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}
private const val BRUSH = .06f
