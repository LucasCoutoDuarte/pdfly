package app.pdfly.core.pdf

import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Pages of one file as bitmaps. The system renderer takes one page at a time, so requests wait for their turn. */
class PagePreviews(rasterizer: PageRasterizer, file: File) {
    private val session = rasterizer.open(file)
    private val lock = Mutex()
    private var closed = false
    val pageCount = session.pageCount
    private val cache = object : LruCache<Pair<Int, Int>, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()) {
        override fun sizeOf(key: Pair<Int, Int>, value: Bitmap) = value.allocationByteCount / 1024
    }

    suspend fun page(index: Int, dpi: Int): Bitmap? = cache[index to dpi] ?: withContext(Dispatchers.Default) {
        lock.withLock {
            if (closed || index !in 0 until pageCount) null
            else cache[index to dpi] ?: runCatching { session.render(index, dpi) }.getOrNull()?.also { cache.put(index to dpi, it) }
        }
    }

    suspend fun ratios(): List<Float> = withContext(Dispatchers.Default) {
        lock.withLock { if (closed) emptyList() else List(pageCount) { i -> runCatching { session.ratio(i) }.getOrDefault(.707f).coerceIn(.1f, 10f) } }
    }

    suspend fun close() = withContext(NonCancellable + Dispatchers.Default) { lock.withLock { if (!closed) { closed = true; session.close() } } }
}
