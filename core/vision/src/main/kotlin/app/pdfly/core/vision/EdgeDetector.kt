package app.pdfly.core.vision

import kotlinx.serialization.Serializable
import kotlin.math.*

@Serializable data class Spot(val x: Float, val y: Float)

/** Corners of a sheet in fractions of the photo, clockwise from the top left. */
@Serializable
data class Quad(val a: Spot, val b: Spot, val c: Spot, val d: Spot) {
    val corners get() = listOf(a, b, c, d)
    fun with(index: Int, spot: Spot) = corners.toMutableList().also { it[index] = spot }.let { Quad(it[0], it[1], it[2], it[3]) }
    val isConvex: Boolean get() = corners.indices.all { i ->
        val p = corners[i]; val q = corners[(i + 1) % 4]; val r = corners[(i + 2) % 4]
        (q.x - p.x) * (r.y - q.y) - (q.y - p.y) * (r.x - q.x) > 1e-4f
    }
    companion object { val FULL = Quad(Spot(0f, 0f), Spot(1f, 0f), Spot(1f, 1f), Spot(0f, 1f)) }
}

/**
 * Finds a sheet of paper in a small grayscale picture, without any native library. It looks for the straight lines
 * with most support (Hough transform) and picks the four that enclose the largest well-drawn quadrilateral.
 */
object EdgeDetector {
    private const val ANGLES = 90 // steps of 2 degrees
    private val cos = FloatArray(ANGLES) { cos(it * PI / ANGLES).toFloat() }
    private val sin = FloatArray(ANGLES) { sin(it * PI / ANGLES).toFloat() }
    private class Line(val angle: Int, val rho: Float, val votes: Int) {
        /** The angle is that of the normal: near 90 degrees the line lies flat. */
        val flat get() = angle in ANGLES / 4..ANGLES * 3 / 4
    }

    /** [luma] has [w] x [h] values from 0 to 255. About 200 pixels on the longest side is enough. */
    fun find(luma: IntArray, w: Int, h: Int): Quad? {
        if (w < 32 || h < 32) return null
        val soft = blur(blur(luma, w, h), w, h)
        val strength = IntArray(w * h); val direction = IntArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val gx = soft[i - w + 1] + 2 * soft[i + 1] + soft[i + w + 1] - soft[i - w - 1] - 2 * soft[i - 1] - soft[i + w - 1]
            val gy = soft[i + w - 1] + 2 * soft[i + w] + soft[i + w + 1] - soft[i - w - 1] - 2 * soft[i - w] - soft[i - w + 1]
            strength[i] = abs(gx) + abs(gy)
            direction[i] = Math.floorMod((atan2(gy.toFloat(), gx.toFloat()) / PI * ANGLES).roundToInt(), ANGLES)
        }
        // Writing is stronger than the edge of white paper on a light table, so it must not set the limit alone.
        val limit = strength.sorted()[(strength.size * .9f).toInt()].coerceIn(24, 56)
        val reach = ceil(hypot(w.toFloat(), h.toFloat())).toInt()
        val votes = Array(ANGLES) { IntArray(2 * reach + 1) }
        val near = BooleanArray(w * h)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            if (strength[i] < limit) continue
            for (dy in -1..1) for (dx in -1..1) near[i + dy * w + dx] = true
            for (step in -4..4) { val t = Math.floorMod(direction[i] + step, ANGLES); votes[t][(x * cos[t] + y * sin[t]).roundToInt() + reach]++ }
        }
        val lines = peaks(votes, reach, min(w, h) / 5)
        val (flat, upright) = lines.partition { it.flat }
        var best: Quad? = null; var top = 0f
        for (i in flat.indices) for (j in i + 1 until flat.size) for (m in upright.indices) for (n in m + 1 until upright.size) {
            val quad = quad(flat[i], flat[j], upright[m], upright[n], w, h) ?: continue
            val area = area(quad)
            if (area < .12f) continue
            val sides = List(4) { support(quad.corners[it], quad.corners[(it + 1) % 4], near, w, h) }
            if (sides.min() < .5f) continue
            val score = (sides.min() + sides.average().toFloat()) * (.5f + area)
            if (score > top) { top = score; best = quad }
        }
        return best?.let { refine(it, strength, w, h) }
    }

    /** The search works in steps of 2 degrees. Here each side is fitted to the strongest points close to it. */
    private fun refine(quad: Quad, strength: IntArray, w: Int, h: Int): Quad {
        val p = quad.corners.map { floatArrayOf(it.x * w, it.y * h) }
        val sides = p.indices.map { i ->
            val a = p[i]; val b = p[(i + 1) % 4]; val length = hypot(b[0] - a[0], b[1] - a[1])
            val dx = (b[0] - a[0]) / length; val dy = (b[1] - a[1]) / length
            val along = ArrayList<Float>(); val off = ArrayList<Float>()
            for (s in (length * .08f).toInt()..(length * .92f).toInt()) {
                // The normal points inwards, because the corners go clockwise. The weighted middle of the edge is finer than a pixel.
                var sum = 0f; var mass = 0f
                for (d in -4..4) {
                    val x = (a[0] + dx * s - dy * d).roundToInt(); val y = (a[1] + dy * s + dx * d).roundToInt()
                    if (x in 0 until w && y in 0 until h) { val v = strength[y * w + x].toFloat().let { it * it }; sum += v * d; mass += v }
                }
                if (mass > 0) { along += s.toFloat(); off += sum / mass }
            }
            if (along.size < 8) return quad
            // Theil-Sen: the median slope ignores writing or a finger that touches the edge.
            val half = along.size / 2
            val slope = List(half) { (off[it + half] - off[it]) / (along[it + half] - along[it]) }.sorted()[half / 2]
            val start = along.indices.map { off[it] - slope * along[it] }.sorted()[along.size / 2]
            fun at(s: Float) = (start + slope * s).let { floatArrayOf(a[0] + dx * s - dy * it, a[1] + dy * s + dx * it) }
            at(0f) to at(length)
        }
        val corners = sides.indices.map { i ->
            val (a, b) = sides[(i + 3) % 4]; val (c, d) = sides[i]
            val rx = b[0] - a[0]; val ry = b[1] - a[1]; val qx = d[0] - c[0]; val qy = d[1] - c[1]
            val cross = rx * qy - ry * qx; if (abs(cross) < 1e-3f) return quad
            val t = ((c[0] - a[0]) * qy - (c[1] - a[1]) * qx) / cross
            Spot(a[0] + rx * t, a[1] + ry * t)
        }
        // A pixel holds a square, so its middle is half a pixel further. A hair inwards leaves the table out.
        val mx = corners.map { it.x }.average().toFloat(); val my = corners.map { it.y }.average().toFloat()
        val out = corners.map { Spot(((it.x + (mx - it.x) * .008f + .5f) / w).coerceIn(0f, 1f), ((it.y + (my - it.y) * .008f + .5f) / h).coerceIn(0f, 1f)) }
        return Quad(out[0], out[1], out[2], out[3]).takeIf { new -> new.isConvex && new.corners.zip(quad.corners).all { (n, o) -> abs(n.x - o.x) < .05f && abs(n.y - o.y) < .05f } } ?: quad
    }

    private fun blur(a: IntArray, w: Int, h: Int): IntArray {
        val out = a.copyOf()
        for (y in 1 until h - 1) for (x in 1 until w - 1) { var s = 0; for (dy in -1..1) for (dx in -1..1) s += a[(y + dy) * w + x + dx]; out[y * w + x] = s / 9 }
        return out
    }

    private fun peaks(votes: Array<IntArray>, reach: Int, least: Int): List<Line> {
        val all = ArrayList<Line>()
        for (t in votes.indices) for (r in votes[t].indices) if (votes[t][r] >= least) all += Line(t, (r - reach).toFloat(), votes[t][r])
        all.sortByDescending { it.votes }
        val kept = ArrayList<Line>()
        for (line in all) {
            // Counted apart, or the rows of a text would leave no room for the sides.
            if (kept.count { it.flat == line.flat } < 12 && kept.none { similar(it, line) }) kept += line
        }
        return kept
    }
    private fun similar(a: Line, b: Line): Boolean {
        val turn = abs(a.angle - b.angle)
        // An angle past 180 degrees is the same line with the sign of rho changed.
        return if (turn > ANGLES / 2) ANGLES - turn <= 5 && abs(a.rho + b.rho) < 8 else turn <= 5 && abs(a.rho - b.rho) < 8
    }

    private fun cross(a: Line, b: Line, w: Int, h: Int): Spot? {
        val d = cos[a.angle] * sin[b.angle] - sin[a.angle] * cos[b.angle]
        if (abs(d) < .3f) return null
        val x = (a.rho * sin[b.angle] - b.rho * sin[a.angle]) / d / w; val y = (b.rho * cos[a.angle] - a.rho * cos[b.angle]) / d / h
        return if (x in -.03f..1.03f && y in -.03f..1.03f) Spot(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f)) else null
    }

    private fun quad(f1: Line, f2: Line, u1: Line, u2: Line, w: Int, h: Int): Quad? {
        val points = listOf(cross(f1, u1, w, h) ?: return null, cross(f1, u2, w, h) ?: return null, cross(f2, u1, w, h) ?: return null, cross(f2, u2, w, h) ?: return null)
        return ordered(points).takeIf { it.isConvex }
    }
    internal fun ordered(points: List<Spot>): Quad {
        val byHeight = points.sortedBy { it.y }
        val (a, b) = byHeight.take(2).sortedBy { it.x }; val (d, c) = byHeight.drop(2).sortedBy { it.x }
        return Quad(a, b, c, d)
    }
    private fun area(q: Quad): Float { val p = q.corners; return abs(p.indices.sumOf { i -> val n = p[(i + 1) % 4]; (p[i].x * n.y - n.x * p[i].y).toDouble() }.toFloat()) / 2 }

    /** Share of the side that lies on something that looks like an edge. */
    private fun support(p: Spot, q: Spot, near: BooleanArray, w: Int, h: Int): Float {
        val steps = max(8, hypot((q.x - p.x) * w, (q.y - p.y) * h).toInt())
        var hits = 0
        for (s in 0..steps) {
            val x = ((p.x + (q.x - p.x) * s / steps) * w).roundToInt().coerceIn(0, w - 1); val y = ((p.y + (q.y - p.y) * s / steps) * h).roundToInt().coerceIn(0, h - 1)
            if (near[y * w + x]) hits++
        }
        return hits / (steps + 1f)
    }
}
