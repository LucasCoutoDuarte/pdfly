package app.pdfly.core.pdf

import app.pdfly.core.domain.PdfInput
import app.pdfly.core.model.*
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AssembleTest : PdfTest() {
    private fun outlined(vararg texts: String, marks: List<Int>) = pdf(*texts) { d ->
        d.documentCatalog.documentOutline = PDDocumentOutline().apply {
            marks.forEach { n -> addLast(PDOutlineItem().apply { title = "m$n"; destination = PDPageFitDestination().apply { page = d.getPage(n) } }) }
        }
    }

    @Test fun `merges in order and keeps sources`() = runTest {
        val a = pdf("a1", "a2"); val before = a.file.readBytes()
        assertEquals(listOf("a1", "a2", "b1"), MergeOperation(files).run(ToolSpec.Merge, listOf(a, pdf("b1")), context).outputs.single().texts())
        assertArrayEquals(before, a.file.readBytes())
        fails(ToolFailure.NOT_ENOUGH_FILES) { MergeOperation(files).run(ToolSpec.Merge, listOf(a), context) }
    }

    @Test fun `interleaves with backs reversed`() = runTest {
        val out = InterleaveOperation(files).run(ToolSpec.Interleave(true), listOf(pdf("f1", "f2", "f3"), pdf("v2", "v1")), context).outputs.single()
        assertEquals(listOf("f1", "v1", "f2", "v2", "f3"), out.texts())
    }

    private suspend fun split(mode: SplitMode, input: PdfInput) = SplitOperation(files).run(ToolSpec.Split(mode), listOf(input), context)

    @Test fun `splits by page, range, text and bookmark`() = runTest {
        assertEquals(listOf(listOf("a"), listOf("b")), split(SplitMode.EveryPage, pdf("a", "b")).outputs.map { it.texts() })
        assertEquals(listOf(listOf("b", "c"), listOf("a")), split(SplitMode.Ranges("2-3,1"), pdf("a", "b", "c")).outputs.map { it.texts() })
        assertEquals(listOf(listOf("Nota 1", "x"), listOf("NOTA 2")), split(SplitMode.ByText("nota"), pdf("Nota 1", "x", "NOTA 2")).outputs.map { it.texts() })
        assertEquals(listOf(listOf("a"), listOf("b", "c")), split(SplitMode.Bookmarks, outlined("a", "b", "c", marks = listOf(1))).outputs.map { it.texts() })
        fails(ToolFailure.NO_BOOKMARKS) { split(SplitMode.Bookmarks, pdf("a")) }
        fails(ToolFailure.TEXT_NOT_FOUND) { split(SplitMode.ByText("z"), pdf("a")) }
    }

    @Test fun `split parts do not carry other pages`() = runTest {
        val first = split(SplitMode.EveryPage, outlined("publico", "sigiloso", marks = listOf(0, 1))).outputs.first()
        assertFalse(everything(first.file).contains("sigiloso"))
    }

    @Test fun `splits by size without losing pages`() = runTest {
        val source = pdf(*Array(9) { "p$it" })
        val whole = split(SplitMode.MaxSize(Long.MAX_VALUE), source).outputs.single()
        val max = whole.file.length() / 2
        val result = split(SplitMode.MaxSize(max), source)
        assertTrue(result.outputs.size > 1)
        assertTrue(result.outputs.all { it.file.length() <= max })
        assertEquals(List(9) { "p$it" }, result.outputs.flatMap { it.texts() })
        assertEquals(setOf(ToolWarning.PART_ABOVE_MAX_SIZE), split(SplitMode.MaxSize(10), pdf("a", "b")).warnings)
    }

    @Test fun `splits each page in half`() = runTest {
        split(SplitMode.InHalf, pdf("a")).outputs.single().read { d ->
            assertEquals(2, d.numberOfPages)
            assertEquals(421f, d.getPage(0).cropBox.height, 1f)
            assertTrue(d.getPage(0).cropBox.lowerLeftY > d.getPage(1).cropBox.lowerLeftY)
        }
    }

    @Test fun `reorders, duplicates, rotates and really removes pages`() = runTest {
        val source = outlined("a", "b", "sigiloso", marks = listOf(0, 2))
        val out = OrganizeOperation(files).run(ToolSpec.Organize(listOf(PageSlot(1), PageSlot(0, 90), PageSlot(1))), listOf(source), context).outputs.single()
        assertEquals(listOf("b", "a", "b"), out.texts())
        assertEquals(90, out.read { it.getPage(1).rotation })
        assertFalse(everything(out.file).contains("sigiloso"))
        fails(ToolFailure.KEEP_ONE_PAGE) { OrganizeOperation(files).run(ToolSpec.Organize(emptyList()), listOf(source), context) }
    }

    @Test fun `cancellation stops the job`() = runTest {
        val input = pdf("a", "b")
        val job = launch(start = CoroutineStart.LAZY) { split(SplitMode.EveryPage, input); fail("Should not finish") }
        job.start(); job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertTrue(context.dir.listFiles().orEmpty().none { it.extension == "pdf" })
    }
}
