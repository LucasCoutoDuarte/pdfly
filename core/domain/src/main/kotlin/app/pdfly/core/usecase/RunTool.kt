package app.pdfly.core.domain.usecase

import app.pdfly.core.domain.*
import app.pdfly.core.model.*
import java.io.File
import java.util.UUID
import javax.inject.Inject

class RunToolUseCase @Inject constructor(operations: Set<@JvmSuppressWildcards ToolOperation<*>>) {
    private val byType = operations.associateBy { it.spec }

    @Suppress("UNCHECKED_CAST")
    suspend operator fun invoke(spec: ToolSpec, inputs: List<PdfInput>, context: ToolContext): ToolResult {
        if (inputs.isEmpty()) throw ToolException(ToolFailure.NOT_ENOUGH_FILES)
        val operation = byType[spec::class] as? ToolOperation<ToolSpec> ?: error("No operation for ${spec::class.simpleName}")
        return operation.run(spec, inputs, context)
    }
}

class RunWorkflowUseCase @Inject constructor(private val runTool: RunToolUseCase) {
    suspend operator fun invoke(steps: List<ToolSpec>, inputs: List<PdfInput>, context: ToolContext): ToolResult {
        validate(steps)
        var files = inputs
        var outputs = emptyList<ToolOutput>()
        val warnings = mutableSetOf<ToolWarning>()
        steps.forEachIndexed { index, step ->
            val dir = File(context.dir, UUID.randomUUID().toString()).apply { mkdirs() }
            val stepContext = ToolContext(dir) { done, total ->
                context.progress.report(index * 1000 + 1000 * done / total.coerceAtLeast(1), steps.size * 1000)
            }
            val result = runTool(step, files, stepContext)
            // Intermediate results of the previous step are ours, never the person's inputs.
            if (index > 0) outputs.forEach { it.file.delete() }
            outputs = result.outputs
            warnings += result.warnings
            val password = (step as? ToolSpec.Protect)?.password
            files = outputs.map { PdfInput(it.file, it.name, password) }
        }
        return ToolResult(outputs, warnings)
    }

    companion object {
        fun validate(steps: List<ToolSpec>) {
            if (steps.isEmpty() || steps.dropLast(1).any { it.isTerminal }) throw ToolException(ToolFailure.INVALID_WORKFLOW)
        }
    }
}
