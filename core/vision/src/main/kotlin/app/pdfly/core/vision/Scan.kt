package app.pdfly.core.vision

import android.content.Context
import android.graphics.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

@Serializable enum class ScanMode { DOCUMENT, ID, CARD, BOOK, BOARD }
@Serializable enum class ScanFilter { ORIGINAL, CLEAN, GRAY, BLACK_WHITE }
/** A stroke that covers a stain, in fractions of the straightened page. */
@Serializable data class Patch(val points: List<Spot>, val width: Float)
@Serializable data class ScanPage(
    val photo: String, val quad: Quad = Quad.FULL, val filter: ScanFilter = ScanFilter.CLEAN, val turn: Int = 0,
    val brightness: Float = 0f, val contrast: Float = 0f, val patches: List<Patch> = emptyList(), val id: String = UUID.randomUUID().toString(),
)
@Serializable data class ScanDraft(val id: String, val mode: ScanMode, val pages: List<ScanPage>, val changed: Long)

/** Scans in progress. They survive closing the app until they are discarded. */
@Singleton
class ScanStore @Inject constructor(@ApplicationContext context: Context) {
    private val base = File(context.filesDir, "scans")
    private val json = Json { ignoreUnknownKeys = true }
    fun dir(id: String) = File(base, id).apply { mkdirs() }
    fun photo(draft: String, page: ScanPage) = File(dir(draft), page.photo)
    @Synchronized fun save(draft: ScanDraft) {
        val part = File(dir(draft.id), "draft.part"); part.writeText(json.encodeToString(ScanDraft.serializer(), draft))
        part.renameTo(File(dir(draft.id), "draft.json"))
        val used = draft.pages.map { it.photo }.toSet()
        dir(draft.id).listFiles().orEmpty().filter { it.extension == "jpg" && it.name !in used }.forEach { it.delete() }
    }
    fun drafts(): List<ScanDraft> = base.listFiles().orEmpty().mapNotNull { folder -> runCatching { json.decodeFromString(ScanDraft.serializer(), File(folder, "draft.json").readText()) }.getOrNull() }
        .filter { it.pages.isNotEmpty() }.sortedByDescending { it.changed }
    fun delete(id: String) { File(base, id).deleteRecursively() }
}

object ScanImages {
    /** Decodes with the longest side near [side]. Photos are saved upright, so there is no orientation to apply. */
    fun load(file: File, side: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1; while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    fun detect(bitmap: Bitmap): Quad? {
        val scale = 200f / max(bitmap.width, bitmap.height)
        val w = max(1, (bitmap.width * scale).toInt()); val h = max(1, (bitmap.height * scale).toInt())
        val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val pixels = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
        if (small !== bitmap) small.recycle()
        return EdgeDetector.find(IntArray(w * h) { luma(pixels[it]) }, w, h)
    }

    private fun luma(p: Int) = ((p shr 16 and 255) * 77 + (p shr 8 and 255) * 150 + (p and 255) * 29) shr 8

    /** Straightens, turns, covers stains and applies the look. [photo] is not changed. */
    fun render(photo: Bitmap, page: ScanPage): Bitmap = look(covered(straighten(photo, page.quad, page.turn), page.patches), page)

    fun straighten(photo: Bitmap, quad: Quad, turn: Int = 0): Bitmap {
        val p = quad.corners.map { PointF(it.x * photo.width, it.y * photo.height) }
        fun far(a: PointF, b: PointF) = hypot(a.x - b.x, a.y - b.y)
        val w = max(far(p[0], p[1]), far(p[3], p[2])).roundToInt().coerceAtLeast(16); val h = max(far(p[1], p[2]), far(p[0], p[3])).roundToInt().coerceAtLeast(16)
        val matrix = Matrix()
        matrix.setPolyToPoly(p.flatMap { listOf(it.x, it.y) }.toFloatArray(), 0, floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat()), 0, 4)
        val turned = turn % 180 != 0
        val out = Bitmap.createBitmap(if (turned) h else w, if (turned) w else h, Bitmap.Config.ARGB_8888)
        matrix.postTranslate(-w / 2f, -h / 2f); matrix.postRotate(turn.toFloat()); matrix.postTranslate(out.width / 2f, out.height / 2f)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(photo, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) }
        return out
    }

    private fun covered(page: Bitmap, patches: List<Patch>): Bitmap {
        if (patches.isEmpty()) return page
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paper(page); style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val canvas = Canvas(page)
        for (patch in patches) {
            paint.strokeWidth = patch.width * page.width
            val path = Path().apply { patch.points.forEachIndexed { i, s -> if (i == 0) moveTo(s.x * page.width, s.y * page.height) else lineTo(s.x * page.width, s.y * page.height) }; patch.points.singleOrNull()?.let { rLineTo(.1f, 0f) } }
            canvas.drawPath(path, paint)
        }
        return page
    }

    /** The usual color of the light areas. */
    private fun paper(page: Bitmap): Int {
        val small = Bitmap.createScaledBitmap(page, 48, 48, true); val p = IntArray(48 * 48).also { small.getPixels(it, 0, 48, 0, 0, 48, 48) }
        return p.sortedBy { luma(it) }[(p.size * .8f).toInt()] or (255 shl 24)
    }

    private fun look(page: Bitmap, options: ScanPage): Bitmap {
        val w = page.width; val h = page.height
        if (options.filter == ScanFilter.ORIGINAL && options.brightness == 0f && options.contrast == 0f) return page
        // Light falls unevenly on paper. The brightest value of each area, smoothed, tells how much there was.
        val light = if (options.filter == ScanFilter.ORIGINAL) null else lightMap(page)
        val gain = 1 + options.contrast; val lift = options.brightness * 100
        val row = IntArray(w)
        for (y in 0 until h) {
            page.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val p = row[x]
                var r = (p shr 16 and 255).toFloat(); var g = (p shr 8 and 255).toFloat(); var b = (p and 255).toFloat()
                if (light != null) {
                    val top = light.at(x.toFloat() / w, y.toFloat() / h)
                    // Slightly past white, so that paper grain disappears.
                    val k = 268f / max(60f, top); r *= k; g *= k; b *= k
                    if (options.filter != ScanFilter.CLEAN) { val l = (r * 77 + g * 150 + b * 29) / 256; r = l; g = l; b = l }
                    if (options.filter == ScanFilter.BLACK_WHITE) { val v = ((r - 178) * 5 + 128); r = v; g = v; b = v }
                }
                fun tone(v: Float) = ((v - 128) * gain + 128 + lift).toInt().coerceIn(0, 255)
                row[x] = (255 shl 24) or (tone(r) shl 16) or (tone(g) shl 8) or tone(b)
            }
            page.setPixels(row, 0, w, 0, y, w, 1)
        }
        return page
    }

    private class LightMap(val v: FloatArray) {
        fun at(x: Float, y: Float): Float {
            val fx = (x * N - .5f).coerceIn(0f, N - 1.001f); val fy = (y * N - .5f).coerceIn(0f, N - 1.001f)
            val i = fx.toInt(); val j = fy.toInt(); val a = fx - i; val b = fy - j
            return (v[j * N + i] * (1 - a) + v[j * N + i + 1] * a) * (1 - b) + (v[(j + 1) * N + i] * (1 - a) + v[(j + 1) * N + i + 1] * a) * b
        }
        companion object { const val N = 16 }
    }

    private fun lightMap(page: Bitmap): LightMap {
        val n = LightMap.N; val cell = 12; val side = n * cell
        val small = Bitmap.createScaledBitmap(page, side, side, true); val p = IntArray(side * side).also { small.getPixels(it, 0, side, 0, 0, side, side) }
        val raw = FloatArray(n * n) { c ->
            val values = IntArray(cell * cell) { k -> luma(p[(c / n * cell + k / cell) * side + c % n * cell + k % cell]) }
            values.sort(); values[(values.size * .85f).toInt()].toFloat()
        }
        val whole = raw.sorted()[(raw.size * .7f).toInt()]
        // A cell filled by a photo or a dark band has no paper in it, so the rest of the page speaks for it.
        val filled = FloatArray(raw.size) { if (raw[it] < whole * .55f) whole else raw[it] }
        return LightMap(FloatArray(raw.size) { c ->
            var s = 0f; var k = 0
            for (dy in -1..1) for (dx in -1..1) { val x = c % n + dx; val y = c / n + dy; if (x in 0 until n && y in 0 until n) { s += filled[y * n + x]; k++ } }
            s / k
        })
    }

    /** Two pages from one photo of an open book, cut at the middle of the top and bottom edges. */
    fun halves(quad: Quad): List<Quad> {
        fun mid(p: Spot, q: Spot) = Spot((p.x + q.x) / 2, (p.y + q.y) / 2)
        val top = mid(quad.a, quad.b); val bottom = mid(quad.d, quad.c)
        return listOf(Quad(quad.a, top, bottom, quad.d), Quad(top, quad.b, quad.c, bottom))
    }

    /** Front and back of an identity card on one A4 sheet, close to real size. */
    fun identitySheet(sides: List<Bitmap>): Bitmap {
        val sheet = Bitmap.createBitmap(1654, 2339, Bitmap.Config.ARGB_8888) // A4 at 200 dpi
        val canvas = Canvas(sheet).apply { drawColor(Color.WHITE) }
        sides.take(2).forEachIndexed { i, side ->
            val scale = 920f / max(side.width, side.height); val w = side.width * scale; val h = side.height * scale
            val centre = sheet.height * (if (sides.size == 1) .5f else if (i == 0) .28f else .72f)
            canvas.drawBitmap(side, null, RectF((sheet.width - w) / 2, centre - h / 2, (sheet.width + w) / 2, centre + h / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return sheet
    }
}
