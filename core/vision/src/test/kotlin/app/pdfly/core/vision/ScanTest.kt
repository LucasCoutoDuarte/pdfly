package app.pdfly.core.vision

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Random
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
class ScanTest {
    private val sheet = Quad(Spot(.18f, .12f), Spot(.83f, .17f), Spot(.9f, .88f), Spot(.1f, .82f))

    /** A tilted page with writing on a grainy table, lit from one side. */
    private fun photo(quad: Quad? = sheet, table: Int = 90, paper: Int = 225): Bitmap {
        val b = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(Color.rgb(table, table - 10, table - 25))
        if (quad != null) {
            val m = Matrix().apply { setPolyToPoly(floatArrayOf(0f, 0f, 400f, 0f, 400f, 560f, 0f, 560f), 0, quad.corners.flatMap { listOf(it.x * 600, it.y * 800) }.toFloatArray(), 0, 4) }
            c.concat(m); c.drawRect(0f, 0f, 400f, 560f, Paint().apply { color = Color.rgb(paper, paper, paper - 8) })
            val ink = Paint().apply { color = Color.rgb(40, 40, 60) }
            for (i in 0..14) c.drawRect(50f, 60f + i * 30, 350f - i % 4 * 40, 68f + i * 30, ink)
            c.drawRect(30f, 20f, 70f, 50f, ink)
        }
        val r = Random(3); val p = IntArray(600 * 800).also { b.getPixels(it, 0, 600, 0, 0, 600, 800) }
        for (i in p.indices) { val k = .72f + .28f * (i % 600) / 600; val n = r.nextInt(17) - 8; val f = { v: Int -> (v * k + n).toInt().coerceIn(0, 255) }; p[i] = Color.rgb(f(Color.red(p[i])), f(Color.green(p[i])), f(Color.blue(p[i]))) }
        b.setPixels(p, 0, 600, 0, 0, 600, 800); return b
    }
    private fun close(expected: Quad, found: Quad?, slack: Float = .009f) {
        assertNotNull("Nothing found", found)
        expected.corners.zip(found!!.corners).forEach { (e, f) -> assertTrue("$e and $f", abs(e.x - f.x) < slack && abs(e.y - f.y) < slack) }
    }

    @Test fun `finds the sheet on dark, medium and light tables`() {
        close(sheet, ScanImages.detect(photo())); close(sheet, ScanImages.detect(photo(table = 45))); close(sheet, ScanImages.detect(photo(table = 175, paper = 245)))
        val small = Quad(Spot(.3f, .35f), Spot(.75f, .3f), Spot(.78f, .62f), Spot(.27f, .66f))
        close(small, ScanImages.detect(photo(small)))
    }
    @Test fun `finds nothing on an empty table`() = assertNull(ScanImages.detect(photo(null)))

    @Test fun `is quick enough for the live camera`() {
        val b = photo(); repeat(5) { ScanImages.detect(b) }
        val start = System.nanoTime(); repeat(10) { ScanImages.detect(b) }
        val ms = (System.nanoTime() - start) / 10_000_000
        assertTrue("$ms ms", ms < 150)
    }

    @Test fun `straightens, whitens and turns`() {
        val page = ScanImages.render(photo(), ScanPage("x", sheet))
        assertTrue(page.height > page.width)
        // Paper is white on both the dim and the bright side, and the mark stays at the top left.
        for (x in listOf(.04f, .96f)) assertTrue(Color.green(page.getPixel((page.width * x).toInt(), page.height / 2)) > 235)
        assertTrue(Color.green(page.getPixel(page.width / 8, page.height * 6 / 100)) < 110)
        val turned = ScanImages.render(photo(), ScanPage("x", sheet, turn = 90))
        assertEquals(page.width, turned.height)
        assertTrue(Color.green(turned.getPixel(turned.width * 94 / 100, turned.height / 8)) < 110)
    }

    @Test fun `black and white has almost no middle tones`() {
        val page = ScanImages.render(photo(), ScanPage("x", sheet, ScanFilter.BLACK_WHITE))
        val p = IntArray(page.width * page.height).also { page.getPixels(it, 0, page.width, 0, 0, page.width, page.height) }
        assertTrue(p.count { Color.green(it) in 40..215 } < p.size * .06)
    }

    @Test fun `covers stains with the color of the paper`() {
        val patch = Patch(listOf(Spot(.05f, .06f), Spot(.22f, .06f)), .12f)
        val page = ScanImages.render(photo(), ScanPage("x", sheet, patches = listOf(patch)))
        assertTrue(Color.green(page.getPixel(page.width / 8, page.height * 6 / 100)) > 200)
    }

    @Test fun `splits a book and lays out an identity card`() {
        val (left, right) = ScanImages.halves(Quad.FULL)
        assertEquals(Spot(.5f, 0f), left.b); assertEquals(Spot(.5f, 1f), right.d)
        val dark = Bitmap.createBitmap(300, 190, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val sheet = ScanImages.identitySheet(listOf(dark, dark))
        assertEquals(Color.BLACK, sheet.getPixel(827, (2339 * .28f).toInt())); assertEquals(Color.BLACK, sheet.getPixel(827, (2339 * .72f).toInt())); assertEquals(Color.WHITE, sheet.getPixel(827, 1170))
    }

    @Test fun `drafts survive and drop unused photos`() {
        val store = ScanStore(ApplicationProvider.getApplicationContext())
        java.io.File(store.dir("d"), "1.jpg").writeText("x"); java.io.File(store.dir("d"), "2.jpg").writeText("x")
        val draft = ScanDraft("d", ScanMode.BOOK, listOf(ScanPage("1.jpg", sheet)), 5)
        store.save(draft); assertEquals(listOf(draft), store.drafts())
        assertFalse(java.io.File(store.dir("d"), "2.jpg").exists())
        store.delete("d"); assertTrue(store.drafts().isEmpty())
    }
}
