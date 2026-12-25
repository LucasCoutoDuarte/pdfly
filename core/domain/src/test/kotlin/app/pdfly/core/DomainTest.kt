package app.pdfly.core.domain

import app.pdfly.core.domain.usecase.*
import app.pdfly.core.model.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.reflect.KClass

class DomainTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `reads page ranges`() {
        assertEquals(listOf(0..2, 4..4, 7..9), PageRanges.parse("1-3, 5; 8-", 10))
        assertEquals(setOf(0, 1), PageRanges.pages(" ", 2))
    }

    @Test fun `rejects bad ranges`() {
        for (bad in listOf("", "0", "3-1", "11", "a", "1,,2", "-")) {
            val error = assertThrows(bad, ToolException::class.java) { PageRanges.parse(bad, 10) }
            assertEquals(ToolFailure.INVALID_RANGE, error.failure)
        }
    }

    @Test fun `workflow survives serialization`() {
        val flow = Workflow("1", "Fechamento Fiscal", listOf(ToolSpec.Merge, ToolSpec.PageNumbers(start = 3),
            ToolSpec.Split(SplitMode.ByText("Nota")), ToolSpec.Crop(mapOf(2 to FracRect(0f, 0f, .5f, 1f)))), pinned = true)
        assertEquals(flow, Json.decodeFromString<Workflow>(Json.encodeToString(flow)))
    }

    @Test fun `password is not printed`() = assertFalse(ToolSpec.Protect("segredo").toString().contains("segredo"))

    private class Fake<S : ToolSpec>(override val spec: KClass<S>, val body: (List<PdfInput>, File) -> List<ToolOutput>) : ToolOperation<S> {
        override suspend fun run(spec: S, inputs: List<PdfInput>, context: ToolContext) = ToolResult(body(inputs, context.dir))
    }

    @Test fun `workflow chains steps, hands over the password and keeps inputs`() = runTest {
        val source = tmp.newFile("a.pdf")
        var seen: String? = null
        val run = RunWorkflowUseCase(RunToolUseCase(setOf(
            Fake(ToolSpec.Protect::class) { _, dir -> listOf(ToolOutput(File(dir, "p").apply { writeText("p") }, "p")) },
            Fake(ToolSpec.ToZip::class) { inputs, dir -> seen = inputs.single().password; listOf(ToolOutput(File(dir, "z").apply { writeText("z") }, "z")) },
        )))
        val result = run(listOf(ToolSpec.Protect("x"), ToolSpec.ToZip), listOf(PdfInput(source, "a")), ToolContext(tmp.newFolder()))
        assertEquals("x", seen)
        assertEquals("z", result.outputs.single().file.readText())
        assertTrue(source.exists())
    }

    @Test fun `nothing can follow a terminal step`() {
        assertThrows(ToolException::class.java) { RunWorkflowUseCase.validate(listOf(ToolSpec.ToZip, ToolSpec.Merge)) }
    }
}
