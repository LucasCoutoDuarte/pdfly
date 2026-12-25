package app.pdfly.core.pdf

import android.graphics.Bitmap
import android.graphics.Color
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Turns pages into bitmaps, one at a time. */
interface PageRasterizer {
    /** [file] has no password. */
    fun open(file: File): Session
    interface Session : Closeable {
        val pageCount: Int
        /** Width divided by height. */
        fun ratio(page: Int): Float
        fun render(page: Int, dpi: Int): Bitmap
    }
}

/** A page of any size stays under this many pixels, about 48 MB as a bitmap. */
internal const val MAX_PIXELS = 12_000_000f
internal fun scaleFor(width: Float, height: Float, dpi: Int): Float {
    val wanted = dpi / 72f
    return min(wanted, kotlin.math.sqrt(MAX_PIXELS / max(1f, width * height)))
}

/** The system renderer: native code, and much faster than PDFBox. */
class AndroidPageRasterizer @Inject constructor() : PageRasterizer {
    override fun open(file: File): PageRasterizer.Session {
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try { PdfRenderer(descriptor) } catch (e: Exception) { descriptor.close(); throw e }
        return object : PageRasterizer.Session {
            override val pageCount = renderer.pageCount
            override fun ratio(page: Int) = renderer.openPage(page).use { it.width.toFloat() / it.height }
            override fun render(page: Int, dpi: Int): Bitmap = renderer.openPage(page).use { p ->
                val scale = scaleFor(p.width.toFloat(), p.height.toFloat(), dpi)
                val bitmap = Bitmap.createBitmap(max(1, (p.width * scale).roundToInt()), max(1, (p.height * scale).roundToInt()), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                p.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                bitmap
            }
            override fun close() = renderer.close()
        }
    }
}

/** Pure PDFBox rendering, for environments without the system renderer, such as unit tests. */
class PdfBoxPageRasterizer @Inject constructor() : PageRasterizer {
    override fun open(file: File): PageRasterizer.Session {
        val document = PDDocument.load(file)
        val renderer = PDFRenderer(document)
        return object : PageRasterizer.Session {
            override val pageCount = document.numberOfPages
            override fun ratio(page: Int) = document.getPage(page).let { it.shownWidth / it.shownHeight }
            override fun render(page: Int, dpi: Int): Bitmap = document.getPage(page).let {
                renderer.renderImage(page, scaleFor(it.shownWidth, it.shownHeight, dpi), ImageType.RGB)
            }
            override fun close() = document.close()
        }
    }
}
