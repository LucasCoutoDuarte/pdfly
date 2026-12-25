package app.pdfly.core.model

import kotlinx.serialization.Serializable

/** Rectangle in fractions of the page as displayed. The origin is the top-left corner. */
@Serializable
data class FracRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init { require(left < right && top < bottom) { "Empty rectangle" } }
    val width get() = right - left
    val height get() = bottom - top
}

/** Sizes in points (1/72 inch), portrait. */
@Serializable
enum class PaperSize(val width: Float, val height: Float) {
    A4(595.28f, 841.89f), LETTER(612f, 792f), LEGAL(612f, 1008f), OFICIO(612f, 936f),
}

@Serializable enum class Orientation { AUTO, PORTRAIT, LANDSCAPE }
@Serializable enum class HAlign { LEFT, CENTER, RIGHT }
@Serializable enum class CompressLevel(val dpi: Int, val quality: Float) {
    LOW(200, 0.85f), MEDIUM(150, 0.7f), HIGH(100, 0.5f),
}

@Serializable
sealed interface SplitMode {
    @Serializable data object EveryPage : SplitMode
    @Serializable data class Ranges(val spec: String) : SplitMode
    @Serializable data class MaxSize(val bytes: Long) : SplitMode
    @Serializable data object Bookmarks : SplitMode
    @Serializable data class ByText(val text: String) : SplitMode
    @Serializable data object InHalf : SplitMode
}

/** A page of the output: [source] is the zero-based input page and [rotate] is added clockwise. */
@Serializable data class PageSlot(val source: Int, val rotate: Int = 0)

@Serializable
data class StampItem(
    val page: Int,
    val box: FracRect,
    val text: String? = null,
    val imagePath: String? = null,
    val argb: Int = 0xFF000000.toInt(),
    val opacity: Float = 1f,
    val rotation: Float = 0f,
)

/** Everything a tool needs, apart from its input files. Steps of a workflow are ToolSpecs too. */
@Serializable
sealed interface ToolSpec {
    @Serializable data object Merge : ToolSpec
    @Serializable data class Split(val mode: SplitMode) : ToolSpec
    @Serializable data class Interleave(val reverseOthers: Boolean) : ToolSpec
    @Serializable data class Organize(val pages: List<PageSlot>) : ToolSpec
    @Serializable data class Rotate(val degrees: Int, val pages: String = "") : ToolSpec
    /** Boxes by zero-based page. [all] applies to the pages without their own box. */
    @Serializable data class Crop(val boxes: Map<Int, FracRect> = emptyMap(), val all: FracRect? = null, val auto: Boolean = false) : ToolSpec
    @Serializable data class Resize(val paper: PaperSize, val orientation: Orientation = Orientation.AUTO) : ToolSpec
    @Serializable data class Mirror(val horizontal: Boolean, val vertical: Boolean) : ToolSpec
    @Serializable data class NUp(val perSheet: Int, val paper: PaperSize = PaperSize.A4, val lines: Boolean = false) : ToolSpec
    @Serializable data class Stamp(val items: List<StampItem>) : ToolSpec
    @Serializable data class Watermark(val text: String, val argb: Int = 0xFF888888.toInt(), val opacity: Float = 0.3f, val angle: Float = 45f) : ToolSpec
    /** [format] accepts {pagina} and {total}. */
    @Serializable data class PageNumbers(val align: HAlign = HAlign.CENTER, val start: Int = 1, val format: String = "{pagina}", val fontSize: Float = 11f) : ToolSpec
    /** null keeps the field and an empty string removes it. */
    @Serializable data class Metadata(val title: String? = null, val author: String? = null, val subject: String? = null, val keywords: String? = null) : ToolSpec
    @Serializable data class Compress(val level: CompressLevel = CompressLevel.MEDIUM, val targetBytes: Long? = null) : ToolSpec
    @Serializable data class Protect(val password: String) : ToolSpec { override fun toString() = "Protect(***)" }
    @Serializable data object Unlock : ToolSpec
    @Serializable data class Redact(val areas: Map<Int, List<FracRect>>) : ToolSpec
    /** When [optional], a file without readable text goes on unchanged instead of failing. */
    @Serializable data class Ocr(val optional: Boolean = false) : ToolSpec
    /** The inputs are pictures. A null [paper] gives each page the shape of its picture. */
    @Serializable data class ImagesToPdf(val paper: PaperSize? = PaperSize.A4, val margin: Float = 0f, val quality: Float = 0.85f) : ToolSpec
    @Serializable data object ToZip : ToolSpec
    @Serializable data class ToJpeg(val dpi: Int = 150, val quality: Int = 90) : ToolSpec
    @Serializable data object ToDocx : ToolSpec
}

/** Tools whose output is no longer a PDF, so nothing can follow them. */
val ToolSpec.isTerminal: Boolean
    get() = this is ToolSpec.ToZip || this is ToolSpec.ToJpeg || this is ToolSpec.ToDocx

@Serializable data class Workflow(val id: String, val name: String, val steps: List<ToolSpec>, val pinned: Boolean = false)

enum class ToolWarning { TARGET_SIZE_NOT_REACHED, PART_ABOVE_MAX_SIZE }

/** Failures the interface explains to the person. Texts live in strings.xml. */
enum class ToolFailure {
    PASSWORD_REQUIRED, DAMAGED_FILE, NOT_ENOUGH_FILES, INVALID_RANGE, KEEP_ONE_PAGE, NO_BOOKMARKS, TEXT_NOT_FOUND,
    NOTHING_TO_DO, INVALID_OPTIONS, NO_TEXT, ALREADY_PROTECTED, INVALID_WORKFLOW, OUT_OF_SPACE,
}
class ToolException(val failure: ToolFailure, cause: Throwable? = null) : Exception(failure.name, cause)
