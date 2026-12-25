package app.pdfly.core.pdf

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.pdfly.core.domain.*
import app.pdfly.core.model.*
import com.tom_roush.pdfbox.cos.*
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
abstract class PdfTest {
    @get:Rule val tmp = TemporaryFolder()
    lateinit var files: PdfFiles
    lateinit var context: ToolContext
    val rasterizer = PdfBoxPageRasterizer()

    @Before fun setUp() {
        files = PdfFiles(ApplicationProvider.getApplicationContext<Context>())
        context = ToolContext(tmp.newFolder())
    }

    /** One page for each text. */
    fun pdf(vararg texts: String, size: PDRectangle = PDRectangle.A4, edit: (PDDocument) -> Unit = {}): PdfInput {
        val file = tmp.newFile()
        PDDocument().use { document ->
            for (text in texts) {
                val page = PDPage(size).also(document::addPage)
                PDPageContentStream(document, page).use {
                    it.beginText(); it.setFont(PDType1Font.HELVETICA, 14f); it.newLineAtOffset(100f, 300f); it.showText(text); it.endText()
                }
            }
            edit(document)
            document.save(file)
        }
        return PdfInput(file, "teste.pdf")
    }

    fun <T> ToolOutput.read(password: String = "", body: (PDDocument) -> T): T = PDDocument.load(file, password).use(body)
    fun PDDocument.texts() = (1..numberOfPages).map { n -> PDFTextStripper().apply { startPage = n; endPage = n }.getText(this).trim() }
    fun ToolOutput.texts() = read { it.texts() }

    /** Every string and decoded stream in the file, reachable from a page or not. */
    fun everything(file: File): String = PDDocument.load(file).use { document ->
        document.document.objects.joinToString("\n") { dump(it.`object`) }
    }
    private fun dump(base: COSBase?): String = when (base) {
        is COSStream -> base.createInputStream().use { String(it.readBytes(), Charsets.ISO_8859_1) } + base.entrySet().joinToString { dump(it.value) }
        is COSDictionary -> base.entrySet().joinToString { dump(it.value) }
        is COSArray -> base.joinToString { dump(it) }
        is COSString -> base.string
        else -> ""
    }

    suspend fun fails(expected: ToolFailure, body: suspend () -> Unit) {
        try { body() } catch (e: ToolException) { assertEquals(expected, e.failure); return }
        fail("Expected $expected")
    }
}
