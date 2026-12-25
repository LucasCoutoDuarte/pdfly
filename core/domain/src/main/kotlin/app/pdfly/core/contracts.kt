package app.pdfly.core.domain

import app.pdfly.core.model.ToolSpec
import app.pdfly.core.model.ToolWarning
import java.io.File
import kotlin.reflect.KClass

class PdfInput(val file: File, val name: String, val password: String? = null)
class ToolOutput(val file: File, val name: String)
class ToolResult(val outputs: List<ToolOutput>, val warnings: Set<ToolWarning> = emptySet())

fun interface Progress { fun report(done: Int, total: Int) }

/** Where an operation writes. Everything in [dir] is temporary until the job is published. */
class ToolContext(val dir: File, val progress: Progress = Progress { _, _ -> })

/** One implementation per tool. Implementations check for cancellation between pages. */
interface ToolOperation<S : ToolSpec> {
    val spec: KClass<S>
    suspend fun run(spec: S, inputs: List<PdfInput>, context: ToolContext): ToolResult
}

/** A word found by OCR. Coordinates are pixels of the image that was read. */
class OcrWord(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)
