package app.pdfly.feature.tools

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin as PinOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pdfly.core.data.*
import app.pdfly.core.designsystem.*
import app.pdfly.core.designsystem.R
import app.pdfly.core.model.*
import app.pdfly.core.work.JobState
import java.io.File

class ToolActions(
    val pick: () -> Unit = {}, val run: () -> Unit = {}, val cancel: () -> Unit = {}, val dismiss: () -> Unit = {}, val pin: () -> Unit = {},
    val remove: (Picked) -> Unit = {}, val shift: (Int, Int) -> Unit = { _, _ -> }, val unlock: (Picked, String) -> Unit = { _, _ -> },
    val spec: (ToolSpec) -> Unit = {}, val steps: (List<ToolSpec>) -> Unit = {}, val signature: (android.graphics.Bitmap) -> Unit = {},
    val open: (File) -> Unit = {}, val back: () -> Unit = {},
)

@Composable
fun ToolRoute(onBack: () -> Unit, onOpen: (File) -> Unit, model: ToolViewModel = hiltViewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) model.add(it) }
    // The job runs either way; without the permission it just has no visible notification.
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { model.run() }
    ToolScreen(state, ToolActions(
        pick = { pick.launch(arrayOf(if (state.tool.images) "image/*" else "application/pdf")) },
        run = {
            val ask = Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            if (ask) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else model.run()
        },
        cancel = model::cancel, dismiss = model::dismiss, pin = model::pin, remove = model::remove, shift = model::shift, unlock = model::unlock,
        spec = model::spec, steps = model::steps, signature = model::signature, open = onOpen, back = onBack,
    ))
}

private enum class Phase { EDIT, RUNNING, DONE }

@Composable
fun ToolScreen(state: ToolState, on: ToolActions) {
    val tool = state.tool
    val phase = when (state.job) { is JobState.Running -> Phase.RUNNING; is JobState.Done -> Phase.DONE; else -> Phase.EDIT }
    Scaffold(
        topBar = {
            ScreenBar(stringResource(tool.title), on.back) {
                IconToggleButton(state.pinned, { on.pin() }) { Icon(if (state.pinned) Icons.Rounded.PushPin else Icons.Outlined.PinOutline, stringResource(if (state.pinned) R.string.unpin else R.string.pin)) }
            }
        },
        bottomBar = {
            if (phase == Phase.EDIT && state.picked.isNotEmpty()) Surface(color = MaterialTheme.colorScheme.surface) {
                Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)).padding(16.dp, 8.dp, 16.dp, 12.dp), Alignment.Center) {
                    val export = tool == Tool.ZIP || tool == Tool.JPEG || tool == Tool.DOCX
                    Button(on.run, Modifier.widthIn(max = 520.dp).fillMaxWidth().height(56.dp), enabled = state.canRun, colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)) {
                        Text(stringResource(if (export) R.string.run_export else R.string.run), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        },
    ) { pad ->
        AnimatedContent(phase, Modifier.padding(pad).fillMaxSize(), label = "phase", transitionSpec = { (fadeIn(tween(220, 60)) + scaleIn(tween(220, 60), .96f)) togetherWith fadeOut(tween(90)) }) { shown ->
            when (shown) {
                Phase.EDIT -> Edit(state, on)
                Phase.RUNNING -> Running(tool, (state.job as? JobState.Running)?.progress ?: 1f, on.cancel)
                Phase.DONE -> (state.job as? JobState.Done)?.let { Done(tool, it, on) }
            }
        }
    }
}

@Composable
private fun Edit(state: ToolState, on: ToolActions) {
    val failed = (state.job as? JobState.Failed)
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(16.dp, 4.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (state.picked.isEmpty()) {
                EmptyState(state.tool, stringResource(state.tool.detail), null) {
                    Spacer(Modifier.height(12.dp))
                    if (state.importing) CircularProgressIndicator()
                    else Button(on.pick, Modifier.height(56.dp)) { Text(stringResource(if (state.tool.images) R.string.pick_images else if (state.tool.many) R.string.pick_pdfs else R.string.pick_pdf), style = MaterialTheme.typography.titleMedium) }
                }
            }
            state.unreadable?.let { Notice(stringResource(R.string.pick_failed, it)) }
            if (failed != null) Notice(stringResource(failed.reason.text()))
            if (state.job == JobState.Cancelled) Notice(stringResource(R.string.cancelled), calm = true)
            if (state.picked.isNotEmpty()) {
                FileList(state, on)
                val previews = state.previews
                when {
                    state.picked.any { it.locked } -> Unit
                    state.tool == Tool.WORKFLOW -> StepsEditor(state.steps, on.steps)
                    state.tool in visualTools -> if (previews != null) VisualEditor(state, previews, on)
                    else -> state.spec?.let { Options(it, on.spec) }
                }
            }
        }
    }
}

@Composable
private fun Notice(text: String, calm: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(text, Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(if (calm) colors.surfaceContainerHigh else colors.errorContainer).padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = if (calm) colors.onSurface else colors.onErrorContainer)
}

@Composable
private fun FileList(state: ToolState, on: ToolActions) {
    Column(Modifier.animateContentSize()) {
        state.picked.forEachIndexed { i, item ->
            key(item.file.path) {
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (item.pages > 0) Text(pluralStringResource(R.plurals.pick_pages, item.pages, item.pages), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (state.picked.size > 1) {
                        IconButton({ on.shift(i, -1) }, enabled = i > 0) { Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.move_up, item.name)) }
                        IconButton({ on.shift(i, 1) }, enabled = i < state.picked.lastIndex) { Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.move_down, item.name)) }
                    }
                    IconButton({ on.remove(item) }) { Icon(Icons.Rounded.Close, stringResource(R.string.remove_item, item.name)) }
                }
                if (item.locked) {
                    var password by rememberSaveable { mutableStateOf("") }
                    Text(stringResource(R.string.pick_locked), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PasswordField(password, { password = it }, item.wrongPassword, Modifier.weight(1f))
                        FilledTonalButton({ on.unlock(item, password) }, enabled = password.isNotEmpty()) { Text(stringResource(R.string.pick_unlock)) }
                    }
                }
            }
        }
        if (state.needsTwo) Text(stringResource(R.string.pick_need_two), Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.tool.many) TextButton(on.pick, enabled = !state.importing, contentPadding = PaddingValues(end = 16.dp)) { Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.pick_add)) }
    }
}

/** The tool's own drawing is the progress indicator. */
@Composable
private fun Running(tool: Tool, progress: Float, onCancel: () -> Unit) {
    val smooth by animateFloatAsState(progress, tween(400), label = "progress")
    Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        ToolTile(tool, Modifier.size(208.dp)) { smooth }
        Spacer(Modifier.height(28.dp))
        Text(stringResource(R.string.running), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text("${(progress * 100).toInt()}%", Modifier.padding(top = 4.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.running_note), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        TextButton(onCancel, Modifier.padding(top = 20.dp)) { Text(stringResource(R.string.cancel)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Done(tool: Tool, job: JobState.Done, on: ToolActions) {
    val context = LocalContext.current
    val play by rememberGlyphProgress(true)
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ToolTile(tool, Modifier.size(88.dp)) { play }
                Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(stringResource(R.string.done), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.done_saved), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (ToolWarning.TARGET_SIZE_NOT_REACHED in job.warnings) Notice(stringResource(R.string.warn_target), calm = true)
            if (ToolWarning.PART_ABOVE_MAX_SIZE in job.warnings) Notice(stringResource(R.string.warn_part), calm = true)
            Column {
                job.files.take(30).forEach { file ->
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { if (file.extension.lowercase() == "pdf") on.open(file) else context.openElsewhere(file) }.heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(file.name, style = MaterialTheme.typography.titleSmall)
                            Text(android.text.format.Formatter.formatShortFileSize(context, file.length()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(stringResource(R.string.open), Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({ context.share(job.files.take(100)) }) { Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.share)) }
                TextButton(on.dismiss) { Text(stringResource(R.string.again)) }
            }
        }
    }
}

internal fun ToolFailure?.text(): Int = when (this) {
    ToolFailure.PASSWORD_REQUIRED -> R.string.fail_password; ToolFailure.DAMAGED_FILE -> R.string.fail_damaged; ToolFailure.NOT_ENOUGH_FILES -> R.string.fail_files
    ToolFailure.INVALID_RANGE -> R.string.fail_range; ToolFailure.KEEP_ONE_PAGE -> R.string.fail_keep; ToolFailure.NO_BOOKMARKS -> R.string.fail_bookmarks
    ToolFailure.TEXT_NOT_FOUND -> R.string.fail_text; ToolFailure.NOTHING_TO_DO -> R.string.fail_nothing; ToolFailure.INVALID_OPTIONS -> R.string.fail_options
    ToolFailure.NO_TEXT -> R.string.fail_notext; ToolFailure.ALREADY_PROTECTED -> R.string.fail_protected; ToolFailure.INVALID_WORKFLOW -> R.string.fail_workflow
    ToolFailure.OUT_OF_SPACE -> R.string.fail_space; null -> R.string.fail_unknown
}
