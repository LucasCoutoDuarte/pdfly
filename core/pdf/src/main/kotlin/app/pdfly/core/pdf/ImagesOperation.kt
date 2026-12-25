package app.pdfly.core.pdf

import android.graphics.*
import android.os.Build
import app.pdfly.core.domain.*
import app.pdfly.core.model.*
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import java.io.File
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min

/** One page per picture. Reads what Android decodes: JPEG, PNG, WebP and, on phones that support it, HEIC. */
class ImagesOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.ImagesToPdf> {
    override val spec = ToolSpec.ImagesToPdf::class
    override suspend fun run(spec: ToolSpec.ImagesToPdf, inputs: List<PdfInput>, context: ToolContext) = files.create(context).use { document ->
        inputs.forEachIndexed { i, input ->
            context.step(i, inputs.size)
            val bitmap = decode(input.file) ?: throw ToolException(ToolFailure.DAMAGED_FILE)
            val image = JPEGFactory.createFromImage(document, bitmap, spec.quality)
            val paper = spec.paper
            val size = when {
                paper == null -> (PaperSize.A4.height / max(image.width, image.height)).let { PDRectangle(image.width * it + 2 * spec.margin, image.height * it + 2 * spec.margin) }
                image.width > image.height -> PDRectangle(paper.height, paper.width)
                else -> PDRectangle(paper.width, paper.height)
            }
            bitmap.recycle()
            val page = PDPage(size).also(document::addPage)
            val scale = min((size.width - 2 * spec.margin) / image.width, (size.height - 2 * spec.margin) / image.height)
            if (scale <= 0) throw ToolException(ToolFailure.INVALID_OPTIONS)
            val w = image.width * scale; val h = image.height * scale
            PDPageContentStream(document, page).use { it.drawImage(image, (size.width - w) / 2, (size.height - h) / 2, w, h) }
        }
        ToolResult(listOf(files.save(document, inputs.first().name.substringBeforeLast('.') + files.tag(R.string.tag_images), context)))
    }

    private fun decode(file: File): Bitmap? {
        val source = if (Build.VERSION.SDK_INT >= 28) try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize(sample(info.size.width, info.size.height))
            }
        } catch (e: java.io.IOException) { legacy(file) } else legacy(file)
        source ?: return null
        // JPEG has no transparency, and see-through areas would come out black.
        val opaque = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        opaque.eraseColor(Color.WHITE)
        Canvas(opaque).drawBitmap(source, 0f, 0f, null)
        source.recycle()
        return opaque
    }

    private fun sample(w: Int, h: Int): Int { var s = 1; while (w.toFloat() / s * h / s > MAX_PIXELS) s *= 2; return s }

    /** For Android 8, which has no ImageDecoder, and for files it refuses. BitmapFactory ignores orientation, so the camera rotation has to be applied by hand. */
    private fun legacy(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth, bounds.outHeight) }) ?: return null
        val turn = when (runCatching { android.media.ExifInterface(file.path).getAttributeInt("Orientation", 1) }.getOrDefault(1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
        return if (turn == 0f) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(turn) }, true)
    }
}
