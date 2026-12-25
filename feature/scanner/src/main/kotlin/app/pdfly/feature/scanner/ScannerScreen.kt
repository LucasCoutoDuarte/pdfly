package app.pdfly.feature.scanner

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.provider.Settings
import android.util.Size as PixelSize
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.*
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pdfly.core.designsystem.*
import app.pdfly.core.designsystem.R
import app.pdfly.core.vision.*
import app.pdfly.core.work.JobState
import java.io.File
import java.util.concurrent.Executors

internal fun ScanMode.title() = when (this) { ScanMode.DOCUMENT -> R.string.scan_document; ScanMode.ID -> R.string.scan_id; ScanMode.CARD -> R.string.scan_card; ScanMode.BOOK -> R.string.scan_book; ScanMode.BOARD -> R.string.scan_board }
private fun ScanMode.hint(pages: Int) = when (this) {
    ScanMode.DOCUMENT -> R.string.scan_hint_document; ScanMode.BOOK -> R.string.scan_hint_book; ScanMode.BOARD -> R.string.scan_hint_board
    ScanMode.ID, ScanMode.CARD -> if (pages % 2 == 0) R.string.scan_hint_front else R.string.scan_hint_back
}

@Composable
fun ScannerRoute(onBack: () -> Unit, onDone: (File) -> Unit, model: ScannerViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.job) { (state.job as? JobState.Done)?.files?.firstOrNull()?.let { model.jobSeen(); onDone(it) } }
    val page = state.page
    val job = state.job
    when {
        job is JobState.Running -> Saving(job.progress, model::cancel)
        page != null -> { BackHandler { model.edit(null) }; PageEditor(page, state.draft.pages.indexOf(page), state.draft.pages.size, PageActions(model::update, model::lookForAll, { model.move(page.id, it) }, { model.remove(page.id) }, { model.detect(page) }, { model.edit(null) }, model::photo, model::preview)) }
        else -> Capture(state, model, onBack)
    }
}

@Composable
private fun Saving(progress: Float, onCancel: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        ToolTile(Tool.OCR, Modifier.size(208.dp)) { progress }
        Text(stringResource(R.string.running), Modifier.padding(top = 28.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(stringResource(R.string.running_note), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        TextButton(onCancel, Modifier.padding(top = 20.dp)) { Text(stringResource(R.string.cancel)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Capture(state: ScannerState, model: ScannerViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; refused = !it }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { if (it.isNotEmpty()) model.import(it) }
    var drafts by rememberSaveable { mutableStateOf(false) }
    var discarding by rememberSaveable { mutableStateOf<String?>(null) }
    var light by rememberSaveable { mutableStateOf(false) }
    val analysis = remember { Executors.newSingleThreadExecutor() }
    var live by remember { mutableStateOf<Pair<Quad?, Float>>(null to .75f) }
    val controller = remember {
        LifecycleCameraController(context).apply {
            // Preview, analysis and photo share one shape, so the outline drawn live matches the photo.
            fun shape(size: PixelSize?) = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .apply { if (size != null) setResolutionStrategy(ResolutionStrategy(size, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)) }.build()
            setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.IMAGE_ANALYSIS)
            previewResolutionSelector = shape(null); imageAnalysisResolutionSelector = shape(PixelSize(640, 480)); imageCaptureResolutionSelector = shape(PixelSize(4000, 3000))
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
            setImageAnalysisAnalyzer(analysis) { image -> image.use { live = it.outline() } }
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(allowed) { if (allowed) controller.bindToLifecycle(owner); onDispose { controller.unbind() } }
    DisposableEffect(Unit) { onDispose { analysis.shutdown() } }
    LaunchedEffect(light, allowed) { if (allowed) controller.enableTorch(light) }

    Scaffold(topBar = {
        ScreenBar(stringResource(R.string.scan), onBack) {
            if (state.drafts.isNotEmpty()) IconButton({ drafts = true }) { Icon(Icons.Rounded.History, stringResource(R.string.scan_drafts)) }
            IconButton({ gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Icon(Icons.Rounded.PhotoLibrary, stringResource(R.string.scan_gallery)) }
            if (allowed) IconToggleButton(light, { light = it }) { Icon(if (light) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, stringResource(R.string.scan_flash)) }
        }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), Alignment.Center) {
                if (allowed) Box(Modifier.aspectRatio(live.second).clip(MaterialTheme.shapes.large)) {
                    AndroidView({ PreviewView(it).apply { scaleType = PreviewView.ScaleType.FIT_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE; this.controller = controller } }, Modifier.fillMaxSize())
                    val edge = MaterialTheme.colorScheme.primaryContainer
                    Canvas(Modifier.fillMaxSize()) {
                        live.first?.let { q -> val path = Path().apply { q.corners.forEachIndexed { i, s -> if (i == 0) moveTo(s.x * size.width, s.y * size.height) else lineTo(s.x * size.width, s.y * size.height) }; close() }; drawPath(path, edge, .22f); drawPath(path, edge, style = Stroke(4.dp.toPx(), join = StrokeJoin.Round)) }
                    }
                    Surface(Modifier.align(Alignment.TopCenter).padding(12.dp), MaterialTheme.shapes.extraLarge, MaterialTheme.colorScheme.inverseSurface.copy(alpha = .85f)) {
                        Text(stringResource(if (state.problem) R.string.scan_failed else state.draft.mode.hint(state.draft.pages.size)), Modifier.padding(16.dp, 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelLarge)
                    }
                } else Column(Modifier.padding(24.dp).widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(56.dp), MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.scan_permission), textAlign = TextAlign.Center)
                    Button({ if (refused) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) else ask.launch(Manifest.permission.CAMERA) }) { Text(stringResource(if (refused) R.string.scan_settings else R.string.scan_allow)) }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
                items(ScanMode.entries) { mode -> FilterChip(state.draft.mode == mode, { model.mode(mode) }, { Text(stringResource(mode.title())) }) }
            }
            PageStrip(state.draft.pages, model::preview, model::edit)
            if (state.draft.pages.isNotEmpty()) Row(Modifier.padding(horizontal = 16.dp).widthIn(max = 520.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(state.searchable, model::searchable); Text(stringResource(R.string.scan_searchable), style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                val label = stringResource(R.string.scan_shutter)
                FilledIconButton({
                    model.busy()
                    controller.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
                        override fun onCaptureSuccess(image: ImageProxy) = try { model.captured(image.use { it.upright() }) } catch (e: Exception) { model.problem() }
                        override fun onError(exception: ImageCaptureException) = model.problem()
                    })
                }, Modifier.size(76.dp).border(4.dp, MaterialTheme.colorScheme.primary, CircleShape).padding(7.dp).semantics { contentDescription = label }, enabled = allowed && !state.busy, colors = IconButtonDefaults.filledIconButtonColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)) { if (state.busy) CircularProgressIndicator(Modifier.size(26.dp)) }
                Box(Modifier.weight(1f), Alignment.CenterEnd) { if (state.draft.pages.isNotEmpty()) Button(model::save, enabled = !state.busy) { Text(stringResource(R.string.scan_save)) } }
            }
        }
    }
    if (drafts) ModalBottomSheet({ drafts = false }) {
        LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp)) {
            items(state.drafts, key = { it.id }) { draft ->
                Row(Modifier.fillMaxWidth().clickable { model.resume(draft); drafts = false }.heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(draft.mode.title()), style = MaterialTheme.typography.titleSmall)
                        Text(androidx.compose.ui.res.pluralStringResource(R.plurals.pick_pages, draft.pages.size, draft.pages.size) + ", " + ago(draft.changed), style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton({ discarding = draft.id }) { Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.scan_discard)) }
                }
            }
        }
    }
    discarding?.let { id -> AlertDialog({ discarding = null }, { TextButton({ model.discard(id); discarding = null }) { Text(stringResource(R.string.scan_discard)) } }, dismissButton = { TextButton({ discarding = null }) { Text(stringResource(R.string.cancel)) } }, text = { Text(stringResource(R.string.scan_discard_q)) }) }
    if (state.job is JobState.Failed) AlertDialog(model::jobSeen, { TextButton(model::jobSeen) { Text(stringResource(R.string.back)) } }, text = { Text(stringResource(R.string.fail_unknown)) })
}

@Composable
private fun PageStrip(pages: List<ScanPage>, load: suspend (ScanPage, Int) -> Bitmap?, onEdit: (String) -> Unit) {
    val list = rememberLazyListState()
    LaunchedEffect(pages.size) { if (pages.isNotEmpty()) list.animateScrollToItem(pages.lastIndex) }
    LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
        itemsIndexed(pages, key = { _, p -> p.id }) { i, page ->
            val image by produceState<Bitmap?>(null, page) { value = load(page, 300) }
            val label = stringResource(R.string.page_n, i + 1)
            Box(Modifier.animateItem().size(60.dp, 80.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable { onEdit(page.id) }.semantics { contentDescription = label }) {
                image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
        }
    }
}

/** Reads the brightness plane straight into a small upright picture and looks for the sheet. */
private fun ImageProxy.outline(): Pair<Quad?, Float> {
    val step = maxOf(1, maxOf(width, height) / 200); val w = width / step; val h = height / step
    val plane = planes[0]; val data = plane.buffer
    val turn = imageInfo.rotationDegrees; val swap = turn % 180 != 0
    val ow = if (swap) h else w; val oh = if (swap) w else h
    val luma = IntArray(ow * oh)
    for (y in 0 until h) for (x in 0 until w) {
        val v = data.get(y * step * plane.rowStride + x * step * plane.pixelStride).toInt() and 255
        when (turn) { 90 -> luma[x * ow + (h - 1 - y)] = v; 180 -> luma[(h - 1 - y) * ow + (w - 1 - x)] = v; 270 -> luma[(w - 1 - x) * ow + y] = v; else -> luma[y * ow + x] = v }
    }
    return EdgeDetector.find(luma, ow, oh) to ow.toFloat() / oh
}

private fun ImageProxy.upright(): Bitmap {
    val source = toBitmap(); val scale = minOf(1f, ScannerViewModel.MAX_SIDE.toFloat() / maxOf(source.width, source.height))
    return Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { postScale(scale, scale); postRotate(imageInfo.rotationDegrees.toFloat()) }, true)
}
