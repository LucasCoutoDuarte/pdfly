package app.pdfly.feature.tools

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.*
import app.pdfly.core.data.*
import app.pdfly.core.designsystem.Tool
import app.pdfly.core.domain.*
import app.pdfly.core.model.*
import app.pdfly.core.pdf.*
import app.pdfly.core.work.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.util.UUID
import javax.inject.Inject

data class Picked(val file: File, val name: String, val pages: Int = 0, val password: String? = null, val locked: Boolean = false, val wrongPassword: Boolean = false)
data class ToolState(
    val tool: Tool, val picked: List<Picked> = emptyList(), val importing: Boolean = false, val unreadable: String? = null,
    val spec: ToolSpec? = null, val steps: List<ToolSpec> = emptyList(), val previews: PagePreviews? = null,
    val job: JobState? = null, val pinned: Boolean = false, val signature: String? = null,
) {
    val needsTwo get() = (tool == Tool.MERGE || tool == Tool.INTERLEAVE) && picked.size < 2
    val canRun get() = picked.isNotEmpty() && !importing && picked.none { it.locked } && !needsTwo && if (tool == Tool.WORKFLOW) steps.isNotEmpty() else spec.isReady()
}

internal fun ToolSpec?.isReady(): Boolean = when (this) {
    null -> false
    is ToolSpec.Split -> when (val m = mode) { is SplitMode.Ranges -> m.spec.isNotBlank(); is SplitMode.ByText -> m.text.isNotBlank(); is SplitMode.MaxSize -> m.bytes > 0; else -> true }
    is ToolSpec.Watermark -> text.isNotBlank()
    is ToolSpec.Protect -> password.isNotEmpty()
    is ToolSpec.Crop -> auto || all != null
    is ToolSpec.Redact -> areas.values.any { it.isNotEmpty() }
    is ToolSpec.Stamp -> items.isNotEmpty()
    is ToolSpec.Organize -> pages.isNotEmpty()
    is ToolSpec.Mirror -> horizontal || vertical
    is ToolSpec.Compress -> targetBytes?.let { it > 0 } ?: true
    is ToolSpec.Metadata -> listOf(title, author, subject, keywords).any { !it.isNullOrBlank() }
    else -> true
}

internal fun Tool.start(): ToolSpec? = when (this) {
    Tool.MERGE -> ToolSpec.Merge; Tool.SPLIT -> ToolSpec.Split(SplitMode.EveryPage); Tool.INTERLEAVE -> ToolSpec.Interleave(true)
    Tool.ORGANIZE -> ToolSpec.Organize(emptyList()); Tool.WORKFLOW -> null; Tool.ROTATE -> ToolSpec.Rotate(90); Tool.CROP -> ToolSpec.Crop(auto = true)
    Tool.RESIZE -> ToolSpec.Resize(PaperSize.A4); Tool.NUP -> ToolSpec.NUp(2); Tool.MIRROR -> ToolSpec.Mirror(true, false); Tool.SIGN -> ToolSpec.Stamp(emptyList())
    Tool.WATERMARK -> ToolSpec.Watermark(""); Tool.NUMBERS -> ToolSpec.PageNumbers(); Tool.METADATA -> ToolSpec.Metadata(); Tool.COMPRESS -> ToolSpec.Compress()
    Tool.IMAGES -> ToolSpec.ImagesToPdf(); Tool.OCR -> ToolSpec.Ocr(); Tool.JPEG -> ToolSpec.ToJpeg(); Tool.DOCX -> ToolSpec.ToDocx; Tool.ZIP -> ToolSpec.ToZip
    Tool.PROTECT -> ToolSpec.Protect(""); Tool.UNLOCK -> ToolSpec.Unlock; Tool.REDACT -> ToolSpec.Redact(emptyMap())
}

/** Tools that need the page on screen cannot be planned ahead as a step. */
internal val stepTools = listOf(Tool.MERGE, Tool.NUMBERS, Tool.WATERMARK, Tool.COMPRESS, Tool.OCR, Tool.ROTATE, Tool.CROP, Tool.RESIZE, Tool.NUP, Tool.MIRROR, Tool.METADATA, Tool.PROTECT, Tool.SPLIT, Tool.JPEG, Tool.DOCX, Tool.ZIP)
internal val visualTools = setOf(Tool.ORGANIZE, Tool.CROP, Tool.SIGN, Tool.REDACT)

@HiltViewModel
class ToolViewModel @Inject constructor(
    saved: SavedStateHandle, private val store: DocumentStore, inbox: Inbox, private val jobs: Jobs,
    private val files: PdfFiles, private val rasterizer: PageRasterizer, private val settings: SettingsStore, @ApplicationContext private val context: Context,
) : ViewModel() {
    private val tool = Tool.valueOf(checkNotNull(saved["tool"]))
    private val dir = File(context.cacheDir, "picked/" + UUID.randomUUID())
    private val signatureFile = File(context.filesDir, "signature.png")
    private val inner = MutableStateFlow(ToolState(tool, spec = tool.start(), signature = signatureFile.takeIf { it.exists() }?.path))
    val state = inner.asStateFlow()
    private var jobId: UUID? = null
    private var watching: Job? = null

    init {
        viewModelScope.launch { settings.settings.collect { s -> inner.update { it.copy(pinned = tool.name in s.pinned) } } }
        inbox.take().let { if (it.isNotEmpty()) add(it) }
    }

    fun add(uris: List<Uri>) {
        viewModelScope.launch {
            inner.update { it.copy(importing = true, unreadable = null) }
            for (uri in if (tool.many) uris else uris.take(1)) {
                val file = try { store.import(uri, dir) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                val item = file?.let { read(Picked(it, it.name)) }
                if (item == null) inner.update { it.copy(unreadable = file?.name ?: uri.lastPathSegment.orEmpty()) }
                else inner.update { it.copy(picked = if (tool.many) it.picked + item else listOf(item)) }
            }
            showPages()
            inner.update { it.copy(importing = false) }
        }
    }

    /** Null when the file is of no use. */
    private suspend fun read(item: Picked): Picked? = if (tool.images) item else withContext(Dispatchers.IO) {
        val scratch = File(dir, "tmp").apply { mkdirs() }
        try { item.copy(pages = files.inspect(PdfInput(item.file, item.name, item.password), ToolContext(scratch)), locked = false, wrongPassword = false) }
        catch (e: ToolException) { if (e.failure == ToolFailure.PASSWORD_REQUIRED) item.copy(locked = true, wrongPassword = item.password != null) else null }
        catch (e: CancellationException) { throw e } catch (e: Exception) { null }
    }

    fun unlock(item: Picked, password: String) {
        viewModelScope.launch {
            val read = read(item.copy(password = password)) ?: return@launch
            inner.update { s -> s.copy(picked = s.picked.map { if (it.file == item.file) read else it }) }
            showPages()
        }
    }

    private suspend fun showPages() {
        val item = inner.value.picked.firstOrNull()?.takeIf { tool in visualTools && !it.locked } ?: return
        inner.value.previews?.close()
        val previews = withContext(Dispatchers.IO) {
            runCatching { PagePreviews(rasterizer, if (item.password == null) item.file else files.plainCopy(PdfInput(item.file, item.name, item.password), ToolContext(dir))) }.getOrNull()
        }
        // Marks made on the previous file make no sense on this one.
        val spec = if (tool == Tool.ORGANIZE) ToolSpec.Organize(List(item.pages) { PageSlot(it) }) else tool.start()
        inner.update { it.copy(previews = previews, spec = spec) }
    }

    fun remove(item: Picked) { inner.update { it.copy(picked = it.picked - item) } }
    fun shift(index: Int, by: Int) { inner.update { s -> s.copy(picked = s.picked.toMutableList().apply { if (index + by in indices) add(index + by, removeAt(index)) }) } }
    fun spec(value: ToolSpec) { inner.update { it.copy(spec = value) } }
    fun steps(value: List<ToolSpec>) { inner.update { it.copy(steps = value) } }
    fun pin() { viewModelScope.launch { settings.togglePin(tool.name) } }

    fun signature(bitmap: Bitmap) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { signatureFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            inner.update { it.copy(signature = signatureFile.path) }
        }
    }

    fun run() {
        val s = inner.value
        if (!s.canRun || s.job is JobState.Running) return
        val steps = if (tool == Tool.WORKFLOW) s.steps else listOf(s.spec!!.let { if (it is ToolSpec.Metadata) it.withoutBlanks() else it })
        val id = try { jobs.submit(steps, s.picked.map { PdfInput(it.file, it.name, it.password) }, store.root) }
        catch (e: ToolException) { inner.update { it.copy(job = JobState.Failed(e.failure)) }; return }
        jobId = id
        inner.update { it.copy(job = JobState.Running(0f)) }
        watching?.cancel()
        watching = viewModelScope.launch { jobs.state(id).collect { job -> inner.update { it.copy(job = job) } } }
    }
    private fun ToolSpec.Metadata.withoutBlanks() = ToolSpec.Metadata(title?.ifBlank { null }, author?.ifBlank { null }, subject?.ifBlank { null }, keywords?.ifBlank { null })

    fun cancel() { jobId?.let(jobs::cancel) }
    fun dismiss() { watching?.cancel(); inner.update { it.copy(job = null) } }

    override fun onCleared() {
        val previews = inner.value.previews; val running = inner.value.job is JobState.Running
        CoroutineScope(Dispatchers.IO).launch {
            previews?.close()
            // A job still reads these files. The daily cleaning takes them later.
            if (!running) dir.deleteRecursively()
        }
    }
}
