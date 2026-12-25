package app.pdfly.feature.tools

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.pdfly.core.designsystem.*
import app.pdfly.core.designsystem.R
import app.pdfly.core.model.*
import app.pdfly.core.pdf.PagePreviews
import java.io.File

@Composable
internal fun VisualEditor(state: ToolState, previews: PagePreviews, on: ToolActions) {
    when (val spec = state.spec) {
        is ToolSpec.Organize -> OrganizeEditor(spec, previews, on.spec)
        is ToolSpec.Crop -> {
            Row(verticalAlignment = Alignment.CenterVertically) { Text(stringResource(R.string.crop_auto), Modifier.weight(1f)); Switch(spec.auto, { on.spec(ToolSpec.Crop(auto = it)) }) }
            if (!spec.auto) {
                Text(stringResource(R.string.crop_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                PageStage(previews) { _, bitmap -> DragArea(bitmap, listOfNotNull(spec.all), hollow = true) { on.spec(ToolSpec.Crop(all = it)) } }
            }
        }
        is ToolSpec.Redact -> {
            Text(stringResource(R.string.redact_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
            PageStage(previews, tools = { page ->
                val here = spec.areas[page].orEmpty()
                IconButton({ on.spec(ToolSpec.Redact(spec.areas + (page to here.dropLast(1)))) }, enabled = here.isNotEmpty()) { Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.undo)) }
            }) { page, bitmap -> DragArea(bitmap, spec.areas[page].orEmpty(), hollow = false) { on.spec(ToolSpec.Redact(spec.areas + (page to spec.areas[page].orEmpty() + it))) } }
        }
        is ToolSpec.Stamp -> StampEditor(state, spec, previews, on)
        else -> Unit
    }
}

@Composable
private fun PageStage(previews: PagePreviews, tools: @Composable (Int) -> Unit = {}, content: @Composable (Int, Bitmap) -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val bitmap by produceState<Bitmap?>(null, previews, page) { value = previews.page(page, 110) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ page-- }, enabled = page > 0) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, stringResource(R.string.page_prev)) }
            Text(stringResource(R.string.page_of, page + 1, previews.pageCount), style = MaterialTheme.typography.labelLarge)
            IconButton({ page++ }, enabled = page < previews.pageCount - 1) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, stringResource(R.string.page_next)) }
            Spacer(Modifier.weight(1f)); tools(page)
        }
        bitmap?.let { content(page, it) }
    }
}

private fun frac(a: Offset, b: Offset, size: Size): FracRect? {
    val l = (minOf(a.x, b.x) / size.width).coerceIn(0f, 1f); val r = (maxOf(a.x, b.x) / size.width).coerceIn(0f, 1f)
    val t = (minOf(a.y, b.y) / size.height).coerceIn(0f, 1f); val o = (maxOf(a.y, b.y) / size.height).coerceIn(0f, 1f)
    return if (r - l > .01f && o - t > .005f) FracRect(l, t, r, o) else null
}

@Composable
private fun DragArea(bitmap: Bitmap, areas: List<FracRect>, hollow: Boolean, onArea: (FracRect) -> Unit) {
    var from by remember { mutableStateOf<Offset?>(null) }
    var to by remember { mutableStateOf(Offset.Zero) }
    val latest by rememberUpdatedState(onArea)
    val edge = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height).clip(MaterialTheme.shapes.small)
        .pointerInput(Unit) {
            val area = Size(size.width.toFloat(), size.height.toFloat())
            detectDragGestures({ from = it; to = it }, onDragEnd = { from?.let { frac(it, to, area) }?.let(latest); from = null }, onDragCancel = { from = null }) { change, _ -> change.consume(); to = change.position }
        }
        .drawWithContent {
            drawContent()
            val shown = (if (hollow && from != null) emptyList() else areas) + listOfNotNull(from?.let { frac(it, to, size) })
            for (r in shown) {
                val at = Offset(r.left * size.width, r.top * size.height); val s = Size(r.width * size.width, r.height * size.height)
                if (hollow) { clipRect(at.x, at.y, at.x + s.width, at.y + s.height, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = .55f)) }; drawRect(edge, at, s, style = Stroke(3.dp.toPx())) }
                else drawRect(Color.Black, at, s)
            }
        }) { Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrganizeEditor(spec: ToolSpec.Organize, previews: PagePreviews, onChange: (ToolSpec) -> Unit) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    fun edit(body: MutableList<PageSlot>.() -> Unit) = onChange(ToolSpec.Organize(spec.pages.toMutableList().apply(body)))
    val i = selected.coerceIn(0, spec.pages.lastIndex.coerceAtLeast(0))
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        IconButton({ edit { add(i - 1, removeAt(i)) }; selected = i - 1 }, enabled = i > 0) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.page_earlier, i + 1)) }
        IconButton({ edit { add(i + 1, removeAt(i)) }; selected = i + 1 }, enabled = i < spec.pages.lastIndex) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, stringResource(R.string.page_later, i + 1)) }
        IconButton({ edit { this[i] = this[i].copy(rotate = (this[i].rotate + 90) % 360) } }) { Icon(Icons.AutoMirrored.Rounded.RotateRight, stringResource(R.string.page_turn, i + 1)) }
        IconButton({ edit { add(i + 1, this[i]) } }) { Icon(Icons.Rounded.ContentCopy, stringResource(R.string.page_copy, i + 1)) }
        IconButton({ edit { removeAt(i) } }, enabled = spec.pages.size > 1) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.page_remove, i + 1)) }
    }
    BoxWithConstraints {
        val columns = (maxWidth / 116.dp).toInt().coerceAtLeast(2)
        // Rows are built as they scroll into view, because a document can have hundreds of pages.
        val rows = spec.pages.withIndex().chunked(columns)
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(rows.size) { n ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((index, slot) in rows[n]) {
                        val on = index == i
                        Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small).background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable { selected = index }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth().aspectRatio(.8f), Alignment.Center) { PageImage(slot.source, .72f, Modifier.fillMaxHeight(if (slot.rotate % 180 == 0) 1f else .75f).rotate(slot.rotate.toFloat())) { previews.page(it, 30) } }
                            Text("${index + 1}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, color = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    repeat(columns - rows[n].size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun StampEditor(state: ToolState, spec: ToolSpec.Stamp, previews: PagePreviews, on: ToolActions) {
    var text by rememberSaveable { mutableStateOf("") }
    var signing by rememberSaveable { mutableStateOf(false) }
    var drawing by rememberSaveable { mutableStateOf(false) }
    val signature = remember(state.signature, drawing) { state.signature?.let { android.graphics.BitmapFactory.decodeFile(File(it).path) } }
    Text(stringResource(R.string.sign_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterChip(!signing, { signing = false }, { Text(stringResource(R.string.sign_text)) }); FilterChip(signing, { signing = true; if (signature == null) drawing = true }, { Text(stringResource(R.string.sign_draw)) })
        if (signing) IconButton({ drawing = true }) { Icon(Icons.Rounded.Edit, stringResource(R.string.sign_draw_hint)) }
    }
    if (!signing) OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.sign_text)) })
    if (drawing) SignaturePad({ drawing = false }) { on.signature(it); drawing = false }
    PageStage(previews, tools = { IconButton({ on.spec(ToolSpec.Stamp(spec.items.dropLast(1))) }, enabled = spec.items.isNotEmpty()) { Icon(Icons.AutoMirrored.Rounded.Undo, stringResource(R.string.undo)) } }) { page, bitmap ->
        val add by rememberUpdatedState { x: Float, y: Float ->
            val ratio = bitmap.width.toFloat() / bitmap.height
            val lines = text.lines()
            // Height that gives the usual 12-point text on an A4 page. The width follows the text.
            val h = if (signing) .3f * ratio * (signature?.let { it.height.toFloat() / it.width } ?: .4f) else .0185f * lines.size
            val w = if (signing) .3f else (Paint().apply { textSize = 100f }.let { p -> lines.maxOf { p.measureText(it) } } / 100 * .0185f / 1.25f / ratio).coerceIn(.02f, .95f)
            if (if (signing) signature != null else text.isNotBlank()) {
                val left = (x - w / 2).coerceIn(0f, 1f - w); val top = (y - h / 2).coerceIn(0f, (1f - h).coerceAtLeast(0f))
                on.spec(ToolSpec.Stamp(spec.items + StampItem(page, FracRect(left, top, left + w, top + h), text.takeIf { !signing }, state.signature.takeIf { signing })))
            }
        }
        Box(Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height).clip(MaterialTheme.shapes.small)
            .pointerInput(Unit) { detectTapGestures { add(it.x / size.width, it.y / size.height) } }
            .drawWithContent {
                drawContent()
                for (item in spec.items.filter { it.page == page }) {
                    val b = item.box; val x = b.left * size.width; val y = b.top * size.height; val h = b.height * size.height
                    if (item.imagePath != null) signature?.let { drawImage(it.asImageBitmap(), dstOffset = androidx.compose.ui.unit.IntOffset(x.toInt(), y.toInt()), dstSize = androidx.compose.ui.unit.IntSize((b.width * size.width).toInt(), h.toInt())) }
                    item.text?.lines()?.let { lines -> val line = h / lines.size; val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = line / 1.3f; color = item.argb }; lines.forEachIndexed { n, s -> drawContext.canvas.nativeCanvas.drawText(s, x, y + line * (n + .75f), paint) } }
                }
            }) { Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
    }
}

@Composable
private fun SignaturePad(onDismiss: () -> Unit, onSave: (Bitmap) -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var size by remember { mutableStateOf(Size.Zero) }
    fun smooth(points: List<Offset>) = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) { val a = points[i - 1]; val b = points[i]; quadraticTo(a.x, a.y, (a.x + b.x) / 2, (a.y + b.y) / 2) }
        lineTo(points.last().x, points.last().y)
    }
    fun save() {
        val all = strokes.flatten(); val pad = 12f
        val left = all.minOf { it.x } - pad; val top = all.minOf { it.y } - pad
        val bitmap = Bitmap.createBitmap((all.maxOf { it.x } + pad - left).toInt().coerceAtLeast(1), (all.maxOf { it.y } + pad - top).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap).apply { translate(-left, -top) }
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF14213D.toInt(); style = Paint.Style.STROKE; strokeWidth = size.width / 90; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        strokes.forEach { canvas.drawPath(smooth(it).asAndroidPath(), pen) }
        onSave(bitmap)
    }
    AlertDialog(onDismiss, { TextButton(::save, enabled = strokes.isNotEmpty()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton({ strokes.clear() }, enabled = strokes.isNotEmpty()) { Text(stringResource(R.string.clear)) } },
        title = { Text(stringResource(R.string.sign_draw_hint)) },
        text = {
            Canvas(Modifier.fillMaxWidth().aspectRatio(1.7f).clip(MaterialTheme.shapes.medium).background(Color.White).pointerInput(Unit) {
                size = Size(this.size.width.toFloat(), this.size.height.toFloat())
                detectDragGestures({ strokes += listOf(it) }) { change, _ -> change.consume(); strokes[strokes.lastIndex] = strokes.last() + change.position }
            }) { strokes.forEach { drawPath(smooth(it), Color(0xFF14213D), style = Stroke(this.size.width / 90, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }
        })
}
