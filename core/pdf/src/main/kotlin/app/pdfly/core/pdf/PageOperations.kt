package app.pdfly.core.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.pdfly.core.domain.*
import app.pdfly.core.model.*
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream.AppendMode
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.*
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import javax.inject.Inject
import kotlin.math.*

/** Runs [edit] on each input and saves each one under its own name. */
internal suspend fun eachPdf(
    files: PdfFiles, inputs: List<PdfInput>, context: ToolContext, suffix: String, keepEncryption: Boolean = false,
    edit: suspend (PDDocument) -> Unit,
): ToolResult = ToolResult(inputs.map { input ->
    files.open(input, context).use { document ->
        edit(document)
        context.step(1, 1)
        files.save(document, input.baseName + suffix, context, keepEncryption)
    }
})

private suspend fun PDDocument.eachPage(context: ToolContext, body: suspend (Int, PDPage) -> Unit) =
    pages.forEachIndexed { i, page -> context.step(i, numberOfPages); body(i, page) }

private fun PDDocument.over(page: PDPage) = PDPageContentStream(this, page, AppendMode.APPEND, true, true)

class RotateOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Rotate> {
    override val spec = ToolSpec.Rotate::class
    override suspend fun run(spec: ToolSpec.Rotate, inputs: List<PdfInput>, context: ToolContext) = eachPdf(files, inputs, context, files.tag(R.string.tag_rotated)) { document ->
        if (spec.degrees % 90 != 0) throw ToolException(ToolFailure.INVALID_OPTIONS)
        val chosen = PageRanges.pages(spec.pages, document.numberOfPages)
        document.eachPage(context) { i, page -> if (i in chosen) page.rotation = Math.floorMod(page.rotation + spec.degrees, 360) }
    }
}

class CropOperation @Inject constructor(private val files: PdfFiles, private val rasterizer: PageRasterizer) : ToolOperation<ToolSpec.Crop> {
    override val spec = ToolSpec.Crop::class
    override suspend fun run(spec: ToolSpec.Crop, inputs: List<PdfInput>, context: ToolContext): ToolResult {
        var changed = false
        val result = eachPdf(files, inputs, context, files.tag(R.string.tag_cropped)) { document ->
            val found = if (spec.auto) findMargins(document, context) else emptyMap()
            document.eachPage(context) { i, page ->
                val box = spec.boxes[i] ?: found[i] ?: spec.all
                if (box != null) { page.cropBox = page.userBox(box); changed = true }
            }
        }
        if (!changed) throw ToolException(ToolFailure.NOTHING_TO_DO)
        return result
    }

    private suspend fun findMargins(document: PDDocument, context: ToolContext): Map<Int, FracRect> {
        val copy = files.save(document, "margens", context).file
        try {
            rasterizer.open(copy).use { session ->
                return (0 until session.pageCount).mapNotNull { i ->
                    context.step(i, session.pageCount * 2)
                    val bitmap = session.render(i, 50)
                    contentBox(bitmap).also { bitmap.recycle() }?.let { i to it }
                }.toMap()
            }
        } finally { copy.delete() }
    }

    /** Null when the page is blank or its content already reaches the edges. */
    private fun contentBox(bitmap: Bitmap): FracRect? {
        val w = bitmap.width; val h = bitmap.height
        val pixels = IntArray(w * h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h) }
        var left = w; var top = h; var right = -1; var bottom = -1
        for (y in 0 until h) for (x in 0 until w) {
            val p = pixels[y * w + x]
            if (min(p shr 16 and 255, min(p shr 8 and 255, p and 255)) < 240) {
                left = min(left, x); right = max(right, x); top = min(top, y); bottom = max(bottom, y)
            }
        }
        if (right < 0) return null
        val pad = 4
        val box = FracRect(max(0, left - pad) / w.toFloat(), max(0, top - pad) / h.toFloat(), min(w, right + 1 + pad) / w.toFloat(), min(h, bottom + 1 + pad) / h.toFloat())
        return box.takeIf { it.width < .99f || it.height < .99f }
    }
}

class ResizeOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Resize> {
    override val spec = ToolSpec.Resize::class
    override suspend fun run(spec: ToolSpec.Resize, inputs: List<PdfInput>, context: ToolContext) = eachPdf(files, inputs, context, files.tag(R.string.tag_resized)) { document ->
        document.eachPage(context) { _, page ->
            page.detach()
            val landscape = when (spec.orientation) {
                Orientation.AUTO -> page.shownWidth > page.shownHeight
                Orientation.PORTRAIT -> false
                Orientation.LANDSCAPE -> true
            }
            // Work in user space, where a page turned by 90 degrees has its sides swapped.
            val wide = landscape != (page.rotation % 180 != 0)
            val width = if (wide) spec.paper.height else spec.paper.width
            val height = if (wide) spec.paper.width else spec.paper.height
            val old = page.cropBox
            val scale = min(width / old.width, height / old.height)
            document.transformPage(page, Matrix(scale, 0f, 0f, scale,
                (width - old.width * scale) / 2 - old.lowerLeftX * scale, (height - old.height * scale) / 2 - old.lowerLeftY * scale))
            page.mediaBox = PDRectangle(width, height)
            page.cropBox = PDRectangle(width, height)
            for (key in listOf("TrimBox", "BleedBox", "ArtBox")) page.cosObject.removeItem(COSName.getPDFName(key))
        }
    }
}

class MirrorOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Mirror> {
    override val spec = ToolSpec.Mirror::class
    override suspend fun run(spec: ToolSpec.Mirror, inputs: List<PdfInput>, context: ToolContext) = eachPdf(files, inputs, context, files.tag(R.string.tag_mirrored)) { document ->
        if (!spec.horizontal && !spec.vertical) throw ToolException(ToolFailure.NOTHING_TO_DO)
        document.flattenForm()
        document.eachPage(context) { _, page ->
            val b = page.cropBox
            val turned = page.rotation % 180 != 0
            val flipX = if (turned) spec.vertical else spec.horizontal
            val flipY = if (turned) spec.horizontal else spec.vertical
            document.transformPage(page, Matrix(if (flipX) -1f else 1f, 0f, 0f, if (flipY) -1f else 1f,
                if (flipX) b.lowerLeftX + b.upperRightX else 0f, if (flipY) b.lowerLeftY + b.upperRightY else 0f))
        }
    }
}

class NUpOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.NUp> {
    override val spec = ToolSpec.NUp::class
    override suspend fun run(spec: ToolSpec.NUp, inputs: List<PdfInput>, context: ToolContext): ToolResult {
        val (short, long) = GRIDS[spec.perSheet] ?: throw ToolException(ToolFailure.INVALID_OPTIONS)
        return ToolResult(inputs.map { input ->
            files.open(input, context).use { source -> files.create(context).use { target ->
                source.flattenForm()
                val first = source.getPage(0)
                val pageWide = first.shownWidth > first.shownHeight
                // Uneven grids turn the sheet, so that the small pages keep the shape of the sheet.
                val sheetWide = if (short == long) pageWide else !pageWide
                val columns = if (sheetWide) long else short
                val rows = if (sheetWide) short else long
                val sheet = if (sheetWide) PDRectangle(spec.paper.height, spec.paper.width) else PDRectangle(spec.paper.width, spec.paper.height)
                val cellW = sheet.width / columns; val cellH = sheet.height / rows
                val layers = LayerUtility(target)
                for (start in 0 until source.numberOfPages step spec.perSheet) {
                    context.step(start, source.numberOfPages)
                    val page = PDPage(sheet).also(target::addPage)
                    PDPageContentStream(target, page).use { out ->
                        for (n in 0 until min(spec.perSheet, source.numberOfPages - start)) {
                            val original = source.getPage(start + n)
                            val form = layers.importPageAsForm(source, original)
                            val x = n % columns * cellW; val y = sheet.height - (n / columns + 1) * cellH
                            val scale = min((cellW - GAP) / original.shownWidth, (cellH - GAP) / original.shownHeight)
                            out.saveGraphicsState()
                            out.transform(Matrix(scale, 0f, 0f, scale, x + (cellW - original.shownWidth * scale) / 2, y + (cellH - original.shownHeight * scale) / 2))
                            out.drawForm(form)
                            out.restoreGraphicsState()
                        }
                        if (spec.lines) {
                            out.setLineWidth(.5f)
                            for (c in 1 until columns) { out.moveTo(c * cellW, 0f); out.lineTo(c * cellW, sheet.height) }
                            for (r in 1 until rows) { out.moveTo(0f, r * cellH); out.lineTo(sheet.width, r * cellH) }
                            out.stroke()
                        }
                    }
                }
                files.save(target, input.baseName + files.tag(R.string.tag_nup, spec.perSheet), context)
            } }
        })
    }
    private companion object {
        const val GAP = 12f
        val GRIDS = mapOf(2 to (1 to 2), 4 to (2 to 2), 6 to (2 to 3), 9 to (3 to 3), 16 to (4 to 4))
    }
}

class WatermarkOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Watermark> {
    override val spec = ToolSpec.Watermark::class
    override suspend fun run(spec: ToolSpec.Watermark, inputs: List<PdfInput>, context: ToolContext) = eachPdf(files, inputs, context, files.tag(R.string.tag_watermarked)) { document ->
        val text = spec.text.trim().ifEmpty { throw ToolException(ToolFailure.INVALID_OPTIONS) }
        val painter = TextPainter(document, files)
        val unit = painter.width(text, 1f)
        val angle = Math.toRadians(spec.angle.toDouble())
        document.eachPage(context) { _, page ->
            val w = page.shownWidth; val h = page.shownHeight
            val c = abs(cos(angle)).toFloat(); val s = abs(sin(angle)).toFloat()
            // Largest text whose turned box fits in 85% of the page.
            val size = min(min(.85f * w / (unit * c + s), .85f * h / (unit * s + c)), h / 5)
            val at = page.shownToUser()
            at.concatenate(Matrix.getTranslateInstance(w / 2, h / 2))
            at.concatenate(Matrix.getRotateInstance(angle, 0f, 0f))
            at.concatenate(Matrix.getTranslateInstance(-unit * size / 2, -size * .35f))
            document.over(page).use { painter.draw(it, text, size, spec.argb, spec.opacity, at) }
        }
    }
}

class PageNumbersOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.PageNumbers> {
    override val spec = ToolSpec.PageNumbers::class
    override suspend fun run(spec: ToolSpec.PageNumbers, inputs: List<PdfInput>, context: ToolContext) = eachPdf(files, inputs, context, files.tag(R.string.tag_numbered)) { document ->
        if ("{pagina}" !in spec.format || spec.fontSize <= 0) throw ToolException(ToolFailure.INVALID_OPTIONS)
        val painter = TextPainter(document, files)
        val total = document.numberOfPages + spec.start - 1
        document.eachPage(context) { i, page ->
            val text = spec.format.replace("{pagina}", "${spec.start + i}").replace("{total}", "$total")
            val width = painter.width(text, spec.fontSize)
            val x = when (spec.align) {
                HAlign.LEFT -> MARGIN
                HAlign.CENTER -> (page.shownWidth - width) / 2
                HAlign.RIGHT -> page.shownWidth - MARGIN - width
            }
            val at = page.shownToUser().apply { concatenate(Matrix.getTranslateInstance(x, MARGIN * .7f)) }
            document.over(page).use { painter.draw(it, text, spec.fontSize, 0xFF000000.toInt(), 1f, at) }
        }
    }
    private companion object { const val MARGIN = 36f }
}

/** Filled-in text and signatures. */
class StampOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Stamp> {
    override val spec = ToolSpec.Stamp::class
    override suspend fun run(spec: ToolSpec.Stamp, inputs: List<PdfInput>, context: ToolContext) = eachPdf(files, inputs, context, files.tag(R.string.tag_filled)) { document ->
        if (spec.items.isEmpty()) throw ToolException(ToolFailure.NOTHING_TO_DO)
        val painter = TextPainter(document, files)
        val images = HashMap<String, PDImageXObject>()
        spec.items.forEachIndexed { n, item ->
            context.step(n, spec.items.size)
            if (item.page !in 0 until document.numberOfPages) throw ToolException(ToolFailure.INVALID_RANGE)
            val page = document.getPage(item.page)
            val w = item.box.width * page.shownWidth; val h = item.box.height * page.shownHeight
            val at = page.shownToUser()
            at.concatenate(Matrix.getTranslateInstance(item.box.left * page.shownWidth + w / 2, (1 - item.box.bottom) * page.shownHeight + h / 2))
            at.concatenate(Matrix.getRotateInstance(-Math.toRadians(item.rotation.toDouble()), 0f, 0f))
            at.concatenate(Matrix.getTranslateInstance(-w / 2, -h / 2))
            document.over(page).use { out ->
                item.imagePath?.let { path ->
                    val image = images.getOrPut(path) { loadImage(document, File(path)) }
                    out.saveGraphicsState()
                    out.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = item.opacity })
                    out.transform(at)
                    out.drawImage(image, 0f, 0f, w, h)
                    out.restoreGraphicsState()
                }
                item.text?.lines()?.let { lines ->
                    val lineHeight = h / lines.size
                    val size = min(lineHeight / 1.3f, lines.minOf { line -> painter.width(line, 1f).let { if (it > 0) w / it else Float.MAX_VALUE } })
                    lines.forEachIndexed { i, line ->
                        if (line.isNotEmpty()) {
                            val spot = at.clone().apply { concatenate(Matrix.getTranslateInstance(0f, h - (i + 1) * lineHeight + lineHeight * .25f)) }
                            painter.draw(out, line, size, item.argb, item.opacity, spot)
                        }
                    }
                }
            }
        }
    }

    private fun loadImage(document: PDDocument, file: File): PDImageXObject {
        val bitmap = BitmapFactory.decodeFile(file.path) ?: throw ToolException(ToolFailure.DAMAGED_FILE)
        return LosslessFactory.createFromImage(document, bitmap).also { bitmap.recycle() }
    }
}

class MetadataOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Metadata> {
    override val spec = ToolSpec.Metadata::class
    override suspend fun run(spec: ToolSpec.Metadata, inputs: List<PdfInput>, context: ToolContext) = eachPdf(files, inputs, context, files.tag(R.string.tag_details)) { document ->
        val info = document.documentInformation
        spec.title?.let { info.title = it.ifBlank { null } }
        spec.author?.let { info.author = it.ifBlank { null } }
        spec.subject?.let { info.subject = it.ifBlank { null } }
        spec.keywords?.let { info.keywords = it.ifBlank { null } }
        // Readers prefer XMP when it exists, and an old copy would keep showing the previous values.
        document.documentCatalog.metadata = null
    }
}

class ProtectOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Protect> {
    override val spec = ToolSpec.Protect::class
    override suspend fun run(spec: ToolSpec.Protect, inputs: List<PdfInput>, context: ToolContext) = eachPdf(files, inputs, context, files.tag(R.string.tag_protected), keepEncryption = true) { document ->
        if (spec.password.isEmpty()) throw ToolException(ToolFailure.INVALID_OPTIONS)
        if (document.isEncrypted) throw ToolException(ToolFailure.ALREADY_PROTECTED)
        document.protect(StandardProtectionPolicy(spec.password, spec.password, AccessPermission()).apply { encryptionKeyLength = 256; isPreferAES = true })
    }
}

class UnlockOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Unlock> {
    override val spec = ToolSpec.Unlock::class
    override suspend fun run(spec: ToolSpec.Unlock, inputs: List<PdfInput>, context: ToolContext) = eachPdf(files, inputs, context, files.tag(R.string.tag_unlocked)) { document ->
        if (!document.isEncrypted) throw ToolException(ToolFailure.NOTHING_TO_DO)
    }
}
