package app.pdfly.core.pdf

import app.pdfly.core.domain.PdfInput
import app.pdfly.core.domain.ToolOperation
import app.pdfly.core.domain.usecase.*
import app.pdfly.core.model.*
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class SecurityTest : PdfTest() {
    @Test fun `protects and unlocks`() = runTest {
        val locked = ProtectOperation(files).run(ToolSpec.Protect("çã1"), listOf(pdf("a")), context).outputs.single()
        assertThrows(InvalidPasswordException::class.java) { locked.read { } }
        assertEquals(listOf("a"), locked.read("çã1") { it.texts() })
        fails(ToolFailure.PASSWORD_REQUIRED) { UnlockOperation(files).run(ToolSpec.Unlock, listOf(PdfInput(locked.file, "x", "errada")), context) }
        val open = UnlockOperation(files).run(ToolSpec.Unlock, listOf(PdfInput(locked.file, "x.pdf", "çã1")), context).outputs.single()
        assertFalse(open.read { it.isEncrypted })
        fails(ToolFailure.NOTHING_TO_DO) { UnlockOperation(files).run(ToolSpec.Unlock, listOf(pdf("a")), context) }
    }

    @Test fun `edits, clears and keeps metadata`() = runTest {
        val source = pdf("a") { it.documentInformation.apply { author = "Ana"; subject = "s"; title = "antigo" } }
        MetadataOperation(files).run(ToolSpec.Metadata(title = "Relatório 机", subject = ""), listOf(source), context).outputs.single().read {
            assertEquals("Relatório 机", it.documentInformation.title); assertEquals("Ana", it.documentInformation.author)
            assertNull(it.documentInformation.subject); assertEquals("PDFly", it.documentInformation.producer)
        }
    }

    @Test fun `says when a file is damaged`() = runTest {
        val bad = tmp.newFile().apply { writeText("isto não é um PDF") }
        fails(ToolFailure.DAMAGED_FILE) { RotateOperation(files).run(ToolSpec.Rotate(90), listOf(PdfInput(bad, "x")), context) }
    }

    @Test fun `runs a whole workflow`() = runTest {
        val operations: Set<ToolOperation<*>> = setOf(MergeOperation(files), PageNumbersOperation(files), CompressOperation(files), WatermarkOperation(files), ProtectOperation(files))
        val steps = listOf(ToolSpec.Merge, ToolSpec.PageNumbers(), ToolSpec.Compress(), ToolSpec.Watermark("PAGO"), ToolSpec.Protect("1"))
        val out = RunWorkflowUseCase(RunToolUseCase(operations))(steps, listOf(pdf("a"), pdf("b")), context).outputs.single()
        // The diagonal text comes out in pieces.
        val texts = out.read("1") { d -> d.texts().map { it.replace(Regex("\\s"), "") } }
        assertEquals(2, texts.size); assertTrue(texts[1], "b" in texts[1] && "2" in texts[1] && "PAGO" in texts[1])
    }
}
