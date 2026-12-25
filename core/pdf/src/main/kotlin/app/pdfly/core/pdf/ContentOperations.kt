package app.pdfly.core.pdf

import android.graphics.*
import app.pdfly.core.domain.*
import app.pdfly.core.model.*
import com.tom_roush.pdfbox.cos.*
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream.AppendMode
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.*
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import kotlin.math.*

class CompressOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Compress> {
    override val spec = ToolSpec.Compress::class
    private class Setting(val dpi: Int, val quality: Float)

    override suspend fun run(spec: ToolSpec.Compress, inputs: List<PdfInput>, context: ToolContext): ToolResult {
        val target = spec.targetBytes
        if (target != null && target <= 0) throw ToolException(ToolFailure.INVALID_OPTIONS)
        val settings = if (target == null) listOf(Setting(spec.level.dpi, spec.level.quality)) else TARGET_STEPS
        val warnings = HashSet<ToolWarning>()
        val outputs = inputs.map { input ->
            var best: ToolOutput? = null
            for ((n, setting) in settings.withIndex()) {
                // Each attempt starts from the original: compressing twice only loses quality.
                val attempt = files.open(input, context).use { document ->
                    val wrapped = ToolContext(context.dir) { done, total -> context.progress.report(n * total + done, settings.size * total) }
                    shrink(document, setting, wrapped)
                    files.save(document, input.baseName + files.tag(R.string.tag_compressed), context)
                }
                if (best == null || attempt.file.length() < best.file.length()) { best?.file?.delete(); best = attempt } else attempt.file.delete()
                if (target != null && best.file.length() <= target) break
            }
            if (target != null && best!!.file.length() > target) warnings += ToolWarning.TARGET_SIZE_NOT_REACHED
            // Never hand back something bigger than the original. A locked original must still come out unlocked.
            if (input.password == null && best!!.file.length() >= input.file.length()) input.file.copyTo(best.file, overwrite = true)
            best!!
        }
        return ToolResult(outputs, warnings)
    }

    private suspend fun shrink(document: PDDocument, setting: Setting, context: ToolContext) {
        val done = HashMap<COSBase, PDImageXObject?>()
        val seen = HashSet<COSBase>()
        document.pages.forEachIndexed { i, page ->
            context.step(i, document.numberOfPages)
            page.resources?.let { visit(document, it, max(page.cropBox.width, page.cropBox.height), setting, done, seen) }
        }
    }

    private fun visit(document: PDDocument, resources: PDResources, side: Float, setting: Setting, done: MutableMap<COSBase, PDImageXObject?>, seen: MutableSet<COSBase>) {
        if (!seen.add(resources.cosObject)) return
        for (name in resources.xObjectNames.toList()) {
            when (val item = try { resources.getXObject(name) } catch (e: IOException) { null }) {
                is PDFormXObject -> item.resources?.let { visit(document, it, side, setting, done, seen) }
                is PDImageXObject -> done.getOrPut(item.cosObject) { smaller(document, item, side, setting) }?.let { resources.put(name, it) }
            }
        }
    }

    private fun smaller(document: PDDocument, image: PDImageXObject, side: Float, setting: Setting): PDImageXObject? {
        if (image.isStencil || image.bitsPerComponent == 1 || image.width < 64 || image.height < 64) return null
        if (image.cosObject.getDictionaryObject(COSName.MASK) != null) return null
        return try {
            // The image covers at most the whole page, so more pixels than page side x dpi are never visible.
            val limit = side / 72 * setting.dpi
            val scale = min(1f, limit / max(image.width, image.height))
            val sample = max(1, floor(1 / scale).toInt().takeHighestOneBit())
            val source = image.getImage(null, sample) ?: return null
            val width = max(1, (image.width * scale).roundToInt()); val height = max(1, (image.height * scale).roundToInt())
            val opaque = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            opaque.eraseColor(Color.WHITE)
            Canvas(opaque).drawBitmap(source, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
            source.recycle()
            val result = JPEGFactory.createFromImage(document, opaque, setting.quality)
            opaque.recycle()
            image.cosObject.getDictionaryObject(COSName.SMASK)?.let { result.cosObject.setItem(COSName.SMASK, it) }
            result.takeIf { it.cosObject.length < image.cosObject.length * .95 }
        } catch (e: IOException) { null }
    }

    private companion object {
        val TARGET_STEPS = listOf(Setting(200, .8f), Setting(150, .7f), Setting(120, .55f), Setting(96, .45f), Setting(72, .35f), Setting(50, .25f))
    }
}

/** Pages with marks become images in a new document, so nothing under a box survives anywhere in the file. */
class RedactOperation @Inject constructor(private val files: PdfFiles, private val rasterizer: PageRasterizer) : ToolOperation<ToolSpec.Redact> {
    override val spec = ToolSpec.Redact::class
    override suspend fun run(spec: ToolSpec.Redact, inputs: List<PdfInput>, context: ToolContext): ToolResult {
        val areas = spec.areas.filterValues { it.isNotEmpty() }
        if (areas.isEmpty()) throw ToolException(ToolFailure.NOTHING_TO_DO)
        return ToolResult(inputs.map { input ->
            files.open(input, context).use { source ->
                if (areas.keys.any { it !in 0 until source.numberOfPages }) throw ToolException(ToolFailure.INVALID_RANGE)
                source.flattenForm()
                val flat = files.save(source, "tarja", context).file
                try {
                    rasterizer.open(flat).use { session -> files.create(context).use { target ->
                        source.pages.forEachIndexed { i, page ->
                            context.step(i, source.numberOfPages)
                            val boxes = areas[i]
                            if (boxes == null) target.importClean(page) else {
                                val bitmap = session.render(i, 200).let { if (it.isMutable) it else it.copy(Bitmap.Config.ARGB_8888, true) }
                                val canvas = Canvas(bitmap); val black = Paint().apply { color = Color.BLACK }
                                for (b in boxes) canvas.drawRect(floor(b.left * bitmap.width), floor(b.top * bitmap.height), ceil(b.right * bitmap.width), ceil(b.bottom * bitmap.height), black)
                                val size = PDRectangle(page.shownWidth, page.shownHeight)
                                val sheet = PDPage(size).also(target::addPage)
                                val image = JPEGFactory.createFromImage(target, bitmap, .9f)
                                bitmap.recycle()
                                PDPageContentStream(target, sheet).use { it.drawImage(image, 0f, 0f, size.width, size.height) }
                            }
                        }
                        files.save(target, input.baseName + files.tag(R.string.tag_redacted), context)
                    } }
                } finally { flat.delete() }
            }
        })
    }
}

/** Reads text from an image. The app provides ML Kit; tests provide a fake. */
interface TextRecognizer { suspend fun read(bitmap: Bitmap): List<OcrWord> }

class OcrOperation @Inject constructor(private val files: PdfFiles, private val rasterizer: PageRasterizer, private val recognizer: TextRecognizer) : ToolOperation<ToolSpec.Ocr> {
    override val spec = ToolSpec.Ocr::class
    override suspend fun run(spec: ToolSpec.Ocr, inputs: List<PdfInput>, context: ToolContext): ToolResult {
        var words = 0
        val result = eachPdf(files, inputs, context, files.tag(R.string.tag_searchable)) { document ->
            val stripper = PDFTextStripper()
            val plain = files.save(document, "ocr", context).file
            val painter = TextPainter(document, files)
            try {
                rasterizer.open(plain).use { session ->
                    document.pages.forEachIndexed { i, page ->
                        context.step(i, document.numberOfPages)
                        stripper.startPage = i + 1; stripper.endPage = i + 1
                        if (stripper.getText(document).isNotBlank()) return@forEachIndexed
                        val bitmap = session.render(i, 300)
                        val found = recognizer.read(bitmap)
                        val sx = page.shownWidth / bitmap.width; val sy = page.shownHeight / bitmap.height
                        bitmap.recycle()
                        if (found.isEmpty()) return@forEachIndexed
                        PDPageContentStream(document, page, AppendMode.APPEND, true, true).use { out ->
                            out.beginText()
                            out.setRenderingMode(RenderingMode.NEITHER)
                            for (word in found) {
                                val text = word.text.filter { painter.isRealText(it.toString()) }
                                val size = (word.bottom - word.top) * sy
                                val natural = painter.width(text, size)
                                if (text.isEmpty() || natural <= 0) continue
                                val at = page.shownToUser()
                                at.concatenate(Matrix((word.right - word.left) * sx / natural, 0f, 0f, 1f, word.left * sx, page.shownHeight - word.bottom * sy + size * .2f))
                                out.setFont(painter.font, size)
                                out.setTextMatrix(at)
                                out.showText("$text ")
                                words++
                            }
                            out.endText()
                        }
                    }
                }
            } finally { plain.delete() }
        }
        if (words == 0 && !spec.optional) throw ToolException(ToolFailure.NO_TEXT)
        return result
    }
}

private fun uniqueNames(names: List<String>): List<String> {
    val used = HashSet<String>()
    return names.map { name ->
        val clean = name.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_")
        generateSequence(1) { it + 1 }.map { if (it == 1) clean else "${clean.substringBeforeLast('.')} ($it).${clean.substringAfterLast('.')}" }.first { used.add(it.lowercase()) }
    }
}

class ZipOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.ToZip> {
    override val spec = ToolSpec.ToZip::class
    override suspend fun run(spec: ToolSpec.ToZip, inputs: List<PdfInput>, context: ToolContext): ToolResult {
        val names = uniqueNames(inputs.map { it.baseName + ".pdf" })
        context.step(0, 1)
        return ToolResult(listOf(files.write(inputs.first().baseName, "zip", context) { out ->
            ZipOutputStream(out).use { zip -> inputs.forEachIndexed { i, input ->
                zip.putNextEntry(ZipEntry(names[i])); input.file.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
                context.progress.report(i + 1, inputs.size)
            } }
        }))
    }
}

class JpegOperation @Inject constructor(private val files: PdfFiles, private val rasterizer: PageRasterizer) : ToolOperation<ToolSpec.ToJpeg> {
    override val spec = ToolSpec.ToJpeg::class
    override suspend fun run(spec: ToolSpec.ToJpeg, inputs: List<PdfInput>, context: ToolContext) = ToolResult(inputs.flatMap { input ->
        val plain = files.open(input, context).use { files.save(it, input.baseName, context).file }
        try {
            rasterizer.open(plain).use { session -> (0 until session.pageCount).map { i ->
                context.step(i, session.pageCount)
                val bitmap = session.render(i, spec.dpi)
                files.write("${input.baseName}_${i + 1}", "jpg", context) { bitmap.compress(Bitmap.CompressFormat.JPEG, spec.quality, it) }.also { bitmap.recycle() }
            } }
        } finally { plain.delete() }
    })
}

/** Editable text only: paragraphs and page breaks, without the original layout or pictures. */
class DocxOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.ToDocx> {
    override val spec = ToolSpec.ToDocx::class
    override suspend fun run(spec: ToolSpec.ToDocx, inputs: List<PdfInput>, context: ToolContext) = ToolResult(inputs.map { input ->
        files.open(input, context).use { document ->
            val stripper = PDFTextStripper().apply { sortByPosition = true; paragraphEnd = "\u2029" }
            val pages = (1..document.numberOfPages).map { n ->
                context.step(n - 1, document.numberOfPages)
                stripper.startPage = n; stripper.endPage = n
                stripper.getText(document).split('\u2029').map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
            }
            if (pages.all { it.isEmpty() }) throw ToolException(ToolFailure.NO_TEXT)
            files.write(input.baseName, "docx", context) { out -> ZipOutputStream(out).use { zip ->
                fun entry(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
                entry("[Content_Types].xml", """$XML<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
                entry("_rels/.rels", """$XML<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
                val body = pages.withIndex().joinToString("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""") { (_, lines) ->
                    lines.joinToString("") { """<w:p><w:r><w:t xml:space="preserve">${escape(it)}</w:t></w:r></w:p>""" }
                }
                entry("word/document.xml", """$XML<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body</w:body></w:document>""")
            } }
        }
    })
    private fun escape(text: String) = text.filter { it >= ' ' }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    private companion object { const val XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" }
}
