package app.pdfly.core.pdf

import android.graphics.Bitmap
import android.graphics.Color
import app.pdfly.core.domain.ToolOutput
import app.pdfly.core.model.*
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class PageTest : PdfTest() {
    /** Centre of the dark pixels of the first page, in fractions from the top-left corner. */
    private fun ink(output: ToolOutput, page: Int = 0): Pair<Float, Float> = rasterizer.open(output.file).use { session ->
        val b = session.render(page, 72)
        var x = 0L; var y = 0L; var n = 0
        for (j in 0 until b.height) for (i in 0 until b.width) if (Color.green(b.getPixel(i, j)) < 128) { x += i; y += j; n++ }
        assertTrue("The page is blank", n > 0)
        x.toFloat() / n / b.width to y.toFloat() / n / b.height
    }

    /** A black square near the top-left corner of the displayed page. */
    private fun marked(rotation: Int = 0) = pdf("", size = PDRectangle(400f, 600f)) { d ->
        val page = d.getPage(0).apply { this.rotation = rotation }
        val box = page.userBox(FracRect(.1f, .1f, .2f, .2f))
        PDPageContentStream(d, page, PDPageContentStream.AppendMode.APPEND, true, true).use { it.addRect(box.lowerLeftX, box.lowerLeftY, box.width, box.height); it.fill() }
    }
    private fun near(x: Float, y: Float, at: Pair<Float, Float>, slack: Float = .03f) { assertEquals(x, at.first, slack); assertEquals(y, at.second, slack) }

    @Test fun `rotates only the chosen pages`() = runTest {
        val out = RotateOperation(files).run(ToolSpec.Rotate(-90, "2"), listOf(pdf("a", "b")), context).outputs.single()
        assertEquals(listOf(0, 270), out.read { d -> d.pages.map { it.rotation } })
    }

    @Test fun `mirrors as displayed, for every rotation`() = runTest {
        for (turn in listOf(0, 90, 180, 270)) {
            near(.85f, .15f, ink(MirrorOperation(files).run(ToolSpec.Mirror(true, false), listOf(marked(turn)), context).outputs.single()))
            near(.15f, .85f, ink(MirrorOperation(files).run(ToolSpec.Mirror(false, true), listOf(marked(turn)), context).outputs.single()))
        }
    }

    @Test fun `resizes and keeps the shape`() = runTest {
        for (turn in listOf(0, 90)) {
            val out = ResizeOperation(files).run(ToolSpec.Resize(PaperSize.A4), listOf(marked(turn)), context).outputs.single()
            val (w, h) = out.read { it.getPage(0).shownWidth to it.getPage(0).shownHeight }
            assertEquals(if (turn == 0) 595f else 842f, w, 1f); assertEquals(if (turn == 0) 842f else 595f, h, 1f)
            near(.15f, .15f, ink(out), .05f)
        }
    }

    @Test fun `crops by box and automatically`() = runTest {
        val crop = CropOperation(files, rasterizer)
        near(.3f, .3f, ink(crop.run(ToolSpec.Crop(all = FracRect(0f, 0f, .5f, .5f)), listOf(marked(90)), context).outputs.single()))
        val auto = crop.run(ToolSpec.Crop(auto = true), listOf(marked()), context).outputs.single()
        assertTrue(auto.read { it.getPage(0).cropBox.width } < 70f)
        fails(ToolFailure.NOTHING_TO_DO) { crop.run(ToolSpec.Crop(auto = true), listOf(pdf("")), context) }
    }

    @Test fun `puts several pages on a sheet in reading order`() = runTest {
        val nup = NUpOperation(files)
        val out = nup.run(ToolSpec.NUp(4), listOf(pdf("a", "b", "c", "d", "e")), context).outputs.single()
        assertEquals(2, out.read { it.numberOfPages })
        near(.075f, .075f, ink(nup.run(ToolSpec.NUp(4), listOf(marked()), context).outputs.single()), .04f)
        assertTrue(nup.run(ToolSpec.NUp(2), listOf(pdf("a", "b")), context).outputs.single().read { it.getPage(0).run { shownWidth > shownHeight } })
        fails(ToolFailure.INVALID_OPTIONS) { nup.run(ToolSpec.NUp(5), listOf(pdf("a")), context) }
    }

    @Test fun `numbers pages in any alphabet`() = runTest {
        val out = PageNumbersOperation(files).run(ToolSpec.PageNumbers(start = 5, format = "Página {pagina} из {total} ş€"), listOf(pdf("a", "b")), context).outputs.single()
        assertTrue(out.texts()[1], out.texts()[1].contains("Página 6 из 6 ş€"))
    }

    @Test fun `number sits at the bottom as displayed`() = runTest {
        for (turn in listOf(0, 90, 180, 270)) {
            val blank = pdf("") { it.getPage(0).rotation = turn }
            val at = ink(PageNumbersOperation(files).run(ToolSpec.PageNumbers(fontSize = 20f), listOf(blank), context).outputs.single())
            assertEquals(.5f, at.first, .03f); assertTrue(at.second > .9f)
        }
    }

    @Test fun `watermark is real text when it can be and drawn otherwise`() = runTest {
        val mark = WatermarkOperation(files)
        val latin = mark.run(ToolSpec.Watermark("NÃO COPIAR Ω", opacity = 1f, argb = 0xFF000000.toInt(), angle = 0f), listOf(pdf("")), context).outputs.single()
        assertTrue(latin.texts().single().contains("NÃO COPIAR Ω"))
        near(.5f, .5f, ink(latin))
        val other = mark.run(ToolSpec.Watermark("سري 机密", opacity = 1f), listOf(pdf("a")), context).outputs.single()
        assertTrue(other.read { d -> d.getPage(0).resources.xObjectNames.any() })
    }

    @Test fun `stamps text and image where they were placed`() = runTest {
        val png = tmp.newFile("s.png")
        Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }.let { b -> png.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        for (turn in listOf(0, 90)) {
            val blank = pdf("") { it.getPage(0).rotation = turn }
            near(.7f, .2f, ink(StampOperation(files).run(ToolSpec.Stamp(listOf(StampItem(0, FracRect(.6f, .1f, .8f, .3f), imagePath = png.path))), listOf(blank), context).outputs.single()))
        }
        val text = StampOperation(files).run(ToolSpec.Stamp(listOf(StampItem(0, FracRect(.1f, .1f, .5f, .2f), text = "João\nSão Paulo"))), listOf(pdf("")), context).outputs.single()
        assertTrue(text.texts().single().contains("São Paulo"))
    }
}
