package app.pdfly.core.pdf

import android.graphics.Bitmap
import android.graphics.Color
import app.pdfly.core.domain.OcrWord
import app.pdfly.core.model.*
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationTextMarkup
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import java.util.zip.ZipFile

class ContentTest : PdfTest() {
    private fun photo(side: Int = 900) = pdf("a") { d ->
        val random = Random(1)
        val pixels = IntArray(side * side) { val v = (it % side) * 200 / side; Color.rgb(v + random.nextInt(40), v, 90) }
        val image = LosslessFactory.createFromImage(d, Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888))
        PDPageContentStream(d, d.getPage(0), PDPageContentStream.AppendMode.APPEND, true, true).use { it.drawImage(image, 50f, 400f, 300f, 300f) }
    }

    @Test fun `compresses photos and keeps text`() = runTest {
        val source = photo()
        val out = CompressOperation(files).run(ToolSpec.Compress(CompressLevel.HIGH), listOf(source), context).outputs.single()
        assertTrue("${out.file.length()} of ${source.file.length()}", out.file.length() < source.file.length() / 2)
        assertEquals("a", out.texts().single())
    }

    @Test fun `reaches a target size or says it did not`() = runTest {
        val source = photo(); val compress = CompressOperation(files)
        val target = source.file.length() / 4
        val result = compress.run(ToolSpec.Compress(targetBytes = target), listOf(source), context)
        assertTrue(result.outputs.single().file.length() <= target); assertTrue(result.warnings.isEmpty())
        assertEquals(setOf(ToolWarning.TARGET_SIZE_NOT_REACHED), compress.run(ToolSpec.Compress(targetBytes = 100), listOf(source), context).warnings)
    }

    @Test fun `compression never grows a file`() = runTest {
        val source = pdf("a")
        assertTrue(CompressOperation(files).run(ToolSpec.Compress(), listOf(source), context).outputs.single().file.length() <= source.file.length())
    }

    @Test fun `redaction leaves nothing behind`() = runTest {
        val source = pdf("CPF 123.456.789-09", "resto") { d ->
            // An annotation on a kept page that points at the redacted one, as real editors write them.
            val note = PDAnnotationTextMarkup(PDAnnotationTextMarkup.SUB_TYPE_HIGHLIGHT).apply { rectangle = PDRectangle(10f, 10f, 50f, 50f); setPage(d.getPage(0)) }
            d.getPage(1).annotations = listOf(note)
            d.documentInformation.subject = "123.456.789-09"
        }
        val area = FracRect(.1f, .5f, .9f, .7f)
        val out = RedactOperation(files, rasterizer).run(ToolSpec.Redact(mapOf(0 to listOf(area))), listOf(source), context).outputs.single()
        assertEquals(listOf("", "resto"), out.texts())
        assertFalse(everything(out.file).contains("123.456"))
        rasterizer.open(out.file).use { s -> val b = s.render(0, 72); assertEquals(0, Color.green(b.getPixel(b.width / 2, b.height * 6 / 10)), ) }
        fails(ToolFailure.NOTHING_TO_DO) { RedactOperation(files, rasterizer).run(ToolSpec.Redact(emptyMap()), listOf(source), context) }
    }

    private fun ocr(vararg words: OcrWord) = OcrOperation(files, rasterizer, object : TextRecognizer {
        override suspend fun read(bitmap: Bitmap) = words.toList()
    })

    @Test fun `ocr adds searchable text only to pages without text`() = runTest {
        val out = ocr(OcrWord("Olá", 100f, 100f, 300f, 160f), OcrWord("mundo", 320f, 100f, 600f, 160f)).run(ToolSpec.Ocr(), listOf(pdf("", "texto")), context).outputs.single()
        assertEquals(listOf("Olá mundo", "texto"), out.texts())
        rasterizer.open(out.file).use { s -> val b = s.render(0, 72); assertEquals(Color.WHITE, b.getPixel(40, 32)) }
        assertEquals(1, ocr().run(ToolSpec.Ocr(optional = true), listOf(pdf("")), context).outputs.size)
        fails(ToolFailure.NO_TEXT) { ocr().run(ToolSpec.Ocr(), listOf(pdf("")), context) }
    }

    @Test fun `exports docx, jpeg and zip`() = runTest {
        val docx = DocxOperation(files).run(ToolSpec.ToDocx, listOf(pdf("Tom & Ana <1>", "fim")), context).outputs.single()
        val xml = ZipFile(docx.file).use { z -> z.getInputStream(z.getEntry("word/document.xml")).readBytes().decodeToString() }
        assertTrue(xml, xml.contains("Tom &amp; Ana &lt;1&gt;")); assertTrue(xml.contains("w:type=\"page\""))
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream())
        fails(ToolFailure.NO_TEXT) { DocxOperation(files).run(ToolSpec.ToDocx, listOf(pdf("")), context) }

        val pages = JpegOperation(files, rasterizer).run(ToolSpec.ToJpeg(72), listOf(pdf("a", "b")), context).outputs
        assertEquals(listOf("teste_1.jpg", "teste_2.jpg"), pages.map { it.name })
        assertEquals(0xFF, pages[0].file.readBytes()[0].toInt() and 255)

        val zip = ZipOperation(files).run(ToolSpec.ToZip, listOf(pdf("a"), pdf("b")), context).outputs.single()
        assertEquals(listOf("teste.pdf", "teste (2).pdf"), ZipFile(zip.file).use { z -> z.entries().toList().map { it.name } })
    }

    @Test fun `turns pictures into pages`() = runTest {
        fun picture(w: Int, h: Int, format: Bitmap.CompressFormat) = tmp.newFile().also { f ->
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.TRANSPARENT) }.let { b -> f.outputStream().use { b.compress(format, 90, it) } }
        }.let { app.pdfly.core.domain.PdfInput(it, "foto.png") }
        val inputs = listOf(picture(100, 200, Bitmap.CompressFormat.PNG), picture(200, 100, Bitmap.CompressFormat.PNG))
        val out = ImagesOperation(files).run(ToolSpec.ImagesToPdf(PaperSize.A4, 20f), inputs, context).outputs.single()
        assertEquals(listOf(false, true), out.read { d -> d.pages.map { it.shownWidth > it.shownHeight } })
        // Transparency turns white, not black.
        rasterizer.open(out.file).use { s -> val b = s.render(0, 72); assertTrue(Color.green(b.getPixel(b.width / 2, b.height / 2)) > 245) }
        val fit = ImagesOperation(files).run(ToolSpec.ImagesToPdf(null), inputs, context).outputs.single()
        assertEquals(.5f, fit.read { d -> d.getPage(0).run { shownWidth / shownHeight } }, .01f)
        val bad = app.pdfly.core.domain.PdfInput(tmp.newFile().apply { writeText("x") }, "x.jpg")
        fails(ToolFailure.DAMAGED_FILE) { ImagesOperation(files).run(ToolSpec.ImagesToPdf(), listOf(bad), context) }
    }
}
