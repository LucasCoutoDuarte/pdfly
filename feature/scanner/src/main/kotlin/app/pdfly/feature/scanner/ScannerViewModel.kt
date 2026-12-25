package app.pdfly.feature.scanner

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Build
import androidx.lifecycle.*
import app.pdfly.core.data.DocumentStore
import app.pdfly.core.designsystem.R
import app.pdfly.core.domain.PdfInput
import app.pdfly.core.model.ToolSpec
import app.pdfly.core.vision.*
import app.pdfly.core.work.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject

data class ScannerState(
    val draft: ScanDraft, val drafts: List<ScanDraft> = emptyList(), val editing: String? = null, val busy: Boolean = false,
    val searchable: Boolean = true, val job: JobState? = null, val problem: Boolean = false,
) { val page get() = draft.pages.find { it.id == editing } }

@HiltViewModel
class ScannerViewModel @Inject constructor(private val scans: ScanStore, private val store: DocumentStore, private val jobs: Jobs, @ApplicationContext private val context: Context) : ViewModel() {
    private fun blank(mode: ScanMode = ScanMode.DOCUMENT) = ScanDraft(UUID.randomUUID().toString(), mode, emptyList(), 0)
    private val inner = MutableStateFlow(ScannerState(blank()))
    val state = inner.asStateFlow()
    private val lock = Mutex()
    private var jobId: UUID? = null

    init { viewModelScope.launch { val drafts = withContext(Dispatchers.IO) { scans.drafts() }; inner.update { it.copy(drafts = drafts) } } }

    private fun change(body: (ScanDraft) -> ScanDraft) {
        inner.update { it.copy(draft = body(it.draft).copy(changed = System.currentTimeMillis())) }
        viewModelScope.launch { lock.withLock { val now = inner.value.draft; if (now.pages.isNotEmpty()) withContext(Dispatchers.IO) { scans.save(now) } } }
    }

    fun mode(value: ScanMode) = if (inner.value.draft.pages.isEmpty()) inner.update { it.copy(draft = it.draft.copy(mode = value)) } else change { it.copy(mode = value) }
    fun resume(draft: ScanDraft) = inner.update { it.copy(draft = draft) }
    fun discard(id: String) {
        inner.update { s -> s.copy(drafts = s.drafts.filter { it.id != id }, draft = if (s.draft.id == id) blank(s.draft.mode) else s.draft, editing = null) }
        viewModelScope.launch { lock.withLock { withContext(Dispatchers.IO) { scans.delete(id) } } }
    }
    fun edit(id: String?) = inner.update { it.copy(editing = id) }
    fun update(page: ScanPage) = change { d -> d.copy(pages = d.pages.map { if (it.id == page.id) page else it }) }
    fun lookForAll(page: ScanPage) = change { d -> d.copy(pages = d.pages.map { it.copy(filter = page.filter, brightness = page.brightness, contrast = page.contrast) }) }
    fun move(id: String, by: Int) = change { d -> val i = d.pages.indexOfFirst { it.id == id }; if (i + by in d.pages.indices) d.copy(pages = d.pages.toMutableList().apply { add(i + by, removeAt(i)) }) else d }
    fun remove(id: String) {
        if (inner.value.draft.pages.size == 1) discard(inner.value.draft.id) else { inner.update { it.copy(editing = null) }; change { d -> d.copy(pages = d.pages.filter { it.id != id }) } }
    }
    fun searchable(value: Boolean) = inner.update { it.copy(searchable = value) }
    fun busy() = inner.update { it.copy(busy = true, problem = false) }
    fun problem() = inner.update { it.copy(busy = false, problem = true) }

    /** Takes over [photo], already upright. */
    fun captured(photo: Bitmap) { viewModelScope.launch { try { keep(photo) } catch (e: CancellationException) { throw e } catch (e: Exception) { problem() } finally { inner.update { it.copy(busy = false) } } } }

    fun import(uris: List<Uri>) {
        viewModelScope.launch {
            busy()
            for (uri in uris) try { withContext(Dispatchers.IO) { decode(uri) }?.let { keep(it) } ?: problem() } catch (e: CancellationException) { throw e } catch (e: Exception) { problem() }
            inner.update { it.copy(busy = false) }
        }
    }

    /** Under the lock, because saving a draft removes the photos it does not mention. */
    private suspend fun keep(photo: Bitmap) = lock.withLock {
        val draft = inner.value.draft
        val name = UUID.randomUUID().toString() + ".jpg"
        val quad = withContext(Dispatchers.Default) {
            File(scans.dir(draft.id), name).outputStream().use { photo.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            (ScanImages.detect(photo) ?: Quad.FULL).also { photo.recycle() }
        }
        val quads = if (draft.mode == ScanMode.BOOK) ScanImages.halves(quad) else listOf(quad)
        change { d -> d.copy(pages = d.pages + quads.map { ScanPage(name, it) }) }
    }

    private fun decode(uri: Uri): Bitmap? = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        var sample = 1; while (maxOf(info.size.width, info.size.height) / sample > MAX_SIDE) sample *= 2
        decoder.setTargetSampleSize(sample)
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1; while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    }

    suspend fun photo(page: ScanPage, side: Int): Bitmap? = withContext(Dispatchers.Default) { ScanImages.load(scans.photo(inner.value.draft.id, page), side) }
    suspend fun preview(page: ScanPage, side: Int): Bitmap? = withContext(Dispatchers.Default) { photo(page, side)?.let { ScanImages.render(it, page) } }
    fun detect(page: ScanPage) { viewModelScope.launch { val quad = photo(page, 1000)?.let { withContext(Dispatchers.Default) { ScanImages.detect(it) } }; if (quad != null) update(page.copy(quad = quad)) else problem() } }

    fun save() {
        val s = inner.value; val draft = s.draft
        if (draft.pages.isEmpty() || s.job is JobState.Running) return
        inner.update { it.copy(job = JobState.Running(0f)) }
        viewModelScope.launch {
            try {
                val name = context.getString(R.string.scan_name, SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ROOT).format(Date()))
                val dir = File(context.cacheDir, "picked/" + UUID.randomUUID()).apply { mkdirs() }
                val inputs = withContext(Dispatchers.Default) {
                    // One full-size page in memory at a time. An identity card needs its two sides together.
                    draft.pages.chunked(if (draft.mode == ScanMode.ID) 2 else 1).mapIndexed { i, group ->
                        ensureActive()
                        val sides = group.map { page -> ScanImages.render(checkNotNull(ScanImages.load(scans.photo(draft.id, page), MAX_SIDE)), page) }
                        val sheet = if (draft.mode == ScanMode.ID) ScanImages.identitySheet(sides) else sides[0]
                        val file = File(dir, "$i.jpg"); file.outputStream().use { sheet.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                        sides.forEach { it.recycle() }; sheet.recycle()
                        PdfInput(file, "$name.jpg")
                    }
                }
                val steps = listOfNotNull(ToolSpec.ImagesToPdf(paper = null, quality = .82f), ToolSpec.Ocr(optional = true).takeIf { s.searchable })
                val id = jobs.submit(steps, inputs, store.root); jobId = id
                jobs.state(id).collect { job -> inner.update { it.copy(job = job) } }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { inner.update { it.copy(job = JobState.Failed(null)) } } catch (e: OutOfMemoryError) { inner.update { it.copy(job = JobState.Failed(null)) } }
        }
    }
    fun cancel() { jobId?.let(jobs::cancel) }
    fun jobSeen() = inner.update { it.copy(job = null) }

    companion object { const val MAX_SIDE = 3000 }
}
