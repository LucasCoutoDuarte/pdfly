package app.pdfly.core.pdf

import android.graphics.*
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.lang.Character.UnicodeBlock
import kotlin.math.ceil

/**
 * Writes text in any script. Text covered by the embedded font stays real, searchable text. The rest (emoji, CJK,
 * and scripts that need shaping, such as Arabic) is drawn by Android with the system fonts and placed as an image.
 */
internal class TextPainter(private val document: PDDocument, private val files: PdfFiles) {
    val font: PDType0Font by lazy {
        files.context.assets.open("fonts/NotoSans-Regular.ttf").use { PDType0Font.load(document, it, true) }
    }
    private val images = HashMap<Pair<String, Int>, PDImageXObject>()
    private val real = HashMap<String, Boolean>()

    fun isRealText(text: String): Boolean = real.getOrPut(text) {
        text.codePoints().noneMatch { Character.getDirectionality(it) in RTL || UnicodeBlock.of(it) in SHAPED } &&
            runCatching { font.encode(text) }.isSuccess
    }

    fun width(text: String, size: Float): Float =
        if (isRealText(text)) font.getStringWidth(text) / 1000 * size else paint(0).measureText(text) / RASTER * size

    /** Draws with the baseline starting at the origin of [at]. */
    fun draw(out: PDPageContentStream, text: String, size: Float, argb: Int, opacity: Float, at: Matrix) {
        out.saveGraphicsState()
        out.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = opacity })
        out.transform(at)
        if (isRealText(text)) {
            out.beginText()
            out.setFont(font, size)
            out.setNonStrokingColor(Color.red(argb) / 255f, Color.green(argb) / 255f, Color.blue(argb) / 255f)
            out.showText(text)
            out.endText()
        } else {
            val image = images.getOrPut(text to argb) { raster(text, argb) }
            val scale = size / RASTER
            out.drawImage(image, 0f, -DESCENT * size, image.width * scale, image.height * scale)
        }
        out.restoreGraphicsState()
    }

    private fun paint(argb: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = RASTER; color = argb or (0xFF shl 24) }

    private fun raster(text: String, argb: Int): PDImageXObject {
        val paint = paint(argb)
        val width = ceil(paint.measureText(text)).toInt().coerceIn(1, 8000)
        val bitmap = Bitmap.createBitmap(width, (RASTER * 1.5f).toInt(), Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawText(text, 0f, bitmap.height - DESCENT * RASTER, paint)
        return LosslessFactory.createFromImage(document, bitmap).also { bitmap.recycle() }
    }

    private companion object {
        const val RASTER = 96f
        const val DESCENT = 0.35f
        val RTL = setOf(Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC)
        val SHAPED = setOf(UnicodeBlock.DEVANAGARI, UnicodeBlock.BENGALI, UnicodeBlock.TAMIL, UnicodeBlock.TELUGU, UnicodeBlock.THAI)
    }
}
