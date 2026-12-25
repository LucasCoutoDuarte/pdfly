package app.pdfly.core.pdf

import app.pdfly.core.domain.*
import app.pdfly.core.model.*
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.OutputStream
import java.text.Normalizer
import javax.inject.Inject

private suspend fun <T> List<PdfInput>.openAll(files: PdfFiles, context: ToolContext, body: suspend (List<PDDocument>) -> T): T {
    val open = ArrayList<PDDocument>()
    try {
        for (input in this) open += files.open(input, context)
        return body(open)
    } finally { open.forEach { runCatching { it.close() } } }
}

class MergeOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Merge> {
    override val spec = ToolSpec.Merge::class
    override suspend fun run(spec: ToolSpec.Merge, inputs: List<PdfInput>, context: ToolContext): ToolResult {
        if (inputs.size < 2) throw ToolException(ToolFailure.NOT_ENOUGH_FILES)
        return inputs.openAll(files, context) { sources ->
            files.create(context).use { target ->
                val merger = PDFMergerUtility()
                sources.forEachIndexed { i, source ->
                    context.step(i, inputs.size)
                    source.isAllSecurityToBeRemoved = true
                    merger.appendDocument(target, source)
                }
                ToolResult(listOf(files.save(target, inputs.first().baseName + files.tag(R.string.tag_merged), context)))
            }
        }
    }
}

class InterleaveOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Interleave> {
    override val spec = ToolSpec.Interleave::class
    override suspend fun run(spec: ToolSpec.Interleave, inputs: List<PdfInput>, context: ToolContext): ToolResult {
        if (inputs.size < 2) throw ToolException(ToolFailure.NOT_ENOUGH_FILES)
        return inputs.openAll(files, context) { sources ->
            files.create(context).use { target ->
                val stacks = sources.mapIndexed { i, source ->
                    source.flattenForm()
                    source.pages.toList().let { if (i > 0 && spec.reverseOthers) it.reversed() else it }
                }
                val rounds = stacks.maxOf { it.size }
                for (n in 0 until rounds) {
                    context.step(n, rounds)
                    stacks.forEach { stack -> stack.getOrNull(n)?.let { target.importClean(it) } }
                }
                ToolResult(listOf(files.save(target, inputs.first().baseName + files.tag(R.string.tag_interleaved), context)))
            }
        }
    }
}

class SplitOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Split> {
    override val spec = ToolSpec.Split::class
    override suspend fun run(spec: ToolSpec.Split, inputs: List<PdfInput>, context: ToolContext): ToolResult {
        val outputs = ArrayList<ToolOutput>()
        val warnings = HashSet<ToolWarning>()
        for (input in inputs) files.open(input, context).use { source ->
            val mode = spec.mode
            // Read before flattening: both need the document as it came.
            val ranges = when (mode) {
                SplitMode.EveryPage -> (0 until source.numberOfPages).map { it..it }
                is SplitMode.Ranges -> PageRanges.parse(mode.spec, source.numberOfPages)
                SplitMode.Bookmarks -> fromStarts(bookmarkStarts(source), source.numberOfPages)
                is SplitMode.ByText -> fromStarts(textStarts(source, mode.text, context), source.numberOfPages)
                is SplitMode.MaxSize, SplitMode.InHalf -> emptyList()
            }
            source.flattenForm()
            when (mode) {
                SplitMode.InHalf -> outputs += inHalf(source, input, context)
                is SplitMode.MaxSize -> bySize(source, input, mode.bytes, context, outputs, warnings)
                else -> ranges.forEachIndexed { i, range ->
                    context.step(i, ranges.size)
                    outputs += part(source, range, context).use { files.save(it, "${input.baseName}_${i + 1}", context) }
                }
            }
        }
        return ToolResult(outputs, warnings)
    }

    private fun part(source: PDDocument, range: IntRange, context: ToolContext): PDDocument {
        val target = files.create(context)
        try { for (i in range) target.importClean(source.getPage(i)) } catch (e: Exception) { target.close(); throw e }
        return target
    }

    private fun fromStarts(starts: List<Int>, count: Int): List<IntRange> {
        val cuts = (listOf(0) + starts).distinct().sorted()
        return cuts.mapIndexed { i, start -> start until (cuts.getOrNull(i + 1) ?: count) }
    }

    private fun bookmarkStarts(source: PDDocument): List<Int> {
        val items = source.documentCatalog.documentOutline?.children()?.toList().orEmpty()
        val starts = items.mapNotNull { item -> runCatching { item.findDestinationPage(source) }.getOrNull() }
            .map { source.pages.indexOf(it) }.filter { it >= 0 }
        if (starts.isEmpty()) throw ToolException(ToolFailure.NO_BOOKMARKS)
        return starts
    }

    private suspend fun textStarts(source: PDDocument, text: String, context: ToolContext): List<Int> {
        val wanted = normal(text)
        if (wanted.isEmpty()) throw ToolException(ToolFailure.INVALID_OPTIONS)
        val stripper = PDFTextStripper()
        val starts = (0 until source.numberOfPages).filter { i ->
            context.step(0, 1)
            stripper.startPage = i + 1; stripper.endPage = i + 1
            normal(stripper.getText(source)).contains(wanted)
        }
        if (starts.isEmpty()) throw ToolException(ToolFailure.TEXT_NOT_FOUND)
        return starts
    }

    private fun normal(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase().replace(Regex("\\s+"), " ").trim()

    private suspend fun bySize(source: PDDocument, input: PdfInput, max: Long, context: ToolContext, outputs: MutableList<ToolOutput>, warnings: MutableSet<ToolWarning>) {
        if (max <= 0) throw ToolException(ToolFailure.INVALID_OPTIONS)
        val count = source.numberOfPages
        fun size(range: IntRange) = part(source, range, context).use { CountingStream().also(it::save).count }
        var start = 0; var number = 1
        while (start < count) {
            context.step(start, count)
            // Grow by doubling, then narrow down, so the number of trial saves stays logarithmic.
            var good = start; var bad = count; var jump = 1
            if (size(start..start) > max) { warnings += ToolWarning.PART_ABOVE_MAX_SIZE; bad = start + 1 }
            while (good + 1 < bad) {
                context.step(start, count)
                val probe = if (bad == count && jump > 0) minOf(good + jump, count - 1) else (good + bad) / 2
                if (size(start..probe) <= max) { good = probe; jump *= 2 } else { bad = probe; jump = 0 }
            }
            outputs += part(source, start..good, context).use { files.save(it, "${input.baseName}_${number++}", context) }
            start = good + 1
        }
    }

    private suspend fun inHalf(source: PDDocument, input: PdfInput, context: ToolContext): ToolOutput = files.create(context).use { target ->
        source.pages.forEachIndexed { i, page ->
            context.step(i, source.numberOfPages)
            val wide = page.shownWidth >= page.shownHeight
            for (box in if (wide) listOf(FracRect(0f, 0f, .5f, 1f), FracRect(.5f, 0f, 1f, 1f)) else listOf(FracRect(0f, 0f, 1f, .5f), FracRect(0f, .5f, 1f, 1f))) {
                val area = page.userBox(box)
                target.importClean(page).apply { mediaBox = area; cropBox = area }
            }
        }
        files.save(target, input.baseName + files.tag(R.string.tag_halves), context)
    }
}

private class CountingStream : OutputStream() {
    var count = 0L
    override fun write(b: Int) { count++ }
    override fun write(b: ByteArray, off: Int, len: Int) { count += len }
}

class OrganizeOperation @Inject constructor(private val files: PdfFiles) : ToolOperation<ToolSpec.Organize> {
    override val spec = ToolSpec.Organize::class
    override suspend fun run(spec: ToolSpec.Organize, inputs: List<PdfInput>, context: ToolContext) = eachPdf(files, inputs, context, files.tag(R.string.tag_organized)) { document ->
        if (spec.pages.isEmpty()) throw ToolException(ToolFailure.KEEP_ONE_PAGE)
        val old = document.pages.toList()
        if (spec.pages.any { it.source !in old.indices || it.rotate % 90 != 0 }) throw ToolException(ToolFailure.INVALID_RANGE)
        val used = spec.pages.map { it.source }.toSet()
        if (used.size < old.size) document.flattenForm()
        old.forEach { it.detach() }
        for (i in old.indices.reversed()) document.removePage(i)
        val placed = HashSet<Int>()
        for (slot in spec.pages) {
            val page = old[slot.source].let { if (placed.add(slot.source)) it.also(document::addPage) else document.importClean(it) }
            if (slot.rotate != 0) page.rotation = Math.floorMod(page.rotation + slot.rotate, 360)
        }
        if (used.size < old.size) document.dropMissingTargets()
    }
}
