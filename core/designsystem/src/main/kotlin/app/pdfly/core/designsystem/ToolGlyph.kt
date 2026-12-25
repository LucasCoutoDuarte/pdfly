package app.pdfly.core.designsystem

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*

/**
 * A little sheet of paper that acts out what the tool does. [progress] goes from "before" to "after", so the same
 * drawing introduces the tool, answers a touch and shows how far a running job is.
 */
@Composable
fun ToolGlyph(tool: Tool, modifier: Modifier = Modifier, ink: Color = tool.group.tint().ink, progress: () -> Float) {
    // In the dark the paper is dark too, so that light ink stays readable on it.
    val paper = if (LocalDark.current) lerp(tool.group.tint().container, Color.Black, .5f) else Color.White
    val accent = tool.group.tint().accent
    Canvas(modifier) {
        val unit = size.minDimension / 100f
        translate((size.width - 100 * unit) / 2, (size.height - 100 * unit) / 2) {
            scale(unit, unit, Offset.Zero) { Stage(this, ink, paper, accent).play(tool, progress().coerceIn(0f, 1f)) }
        }
    }
}

/** Plays the drawing once, each time [play] changes. It rests on the "after" state. */
@Composable
fun rememberGlyphProgress(play: Any?, delay: Int = 0): State<Float> {
    val progress = remember { Animatable(1f) }
    val motion = LocalMotion.current
    LaunchedEffect(play, motion) {
        if (!motion || play == null || play == false) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(900, delay, CubicBezierEasing(.2f, .8f, .2f, 1f)))
    }
    return progress.asState()
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun part(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)

private class Stage(private val scope: DrawScope, private val ink: Color, private val blank: Color, private val accent: Color) {
    private val line = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    /** Writing on the accent: dark, also when the ink is light. */
    private val onAccent = if (ink.luminance() > .4f) Color(0xFF15161C) else ink
    /** What the tool draws on the page. Light ink alone would leave some drawings without the color of their group. */
    private val pen = if (ink.luminance() > .4f) accent else ink

    fun sheet(x: Float, y: Float, w: Float = 40f, h: Float = 54f, turn: Float = 0f, rows: Int = 4, alpha: Float = 1f, shown: Float = 1f, paper: Color = blank) = with(scope) {
        rotate(turn, Offset(x + w / 2, y + h / 2)) {
            val fold = minOf(w, h) * .26f
            val shape = Path().apply {
                moveTo(x + 3, y); lineTo(x + w - fold, y); lineTo(x + w, y + fold); lineTo(x + w, y + h - 3)
                quadraticTo(x + w, y + h, x + w - 3, y + h); lineTo(x + 3, y + h); quadraticTo(x, y + h, x, y + h - 3); lineTo(x, y + 3); quadraticTo(x, y, x + 3, y); close()
            }
            drawPath(shape, paper, alpha); drawPath(shape, ink, alpha, line)
            drawPath(Path().apply { moveTo(x + w - fold, y); lineTo(x + w - fold, y + fold); lineTo(x + w, y + fold) }, ink, alpha, line)
            val writing = if (paper.luminance() > .25f) onAccent else ink
            for (i in 0 until rows) {
                val top = y + h * (.42f + i * .15f)
                val part = (shown * rows - i).coerceIn(0f, 1f)
                if (part > 0 && top < y + h - 4) drawLine(writing, Offset(x + w * .2f, top), Offset(x + w * (.2f + (if (i == rows - 1) .35f else .6f) * part), top), 2.6f, StrokeCap.Round, alpha = alpha * .55f)
            }
        }
    }
    fun bar(x: Float, y: Float, w: Float, h: Float, color: Color = ink) = scope.drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(1.5f))
    fun stroke(path: Path, t: Float = 1f, width: Float = 3.4f, color: Color = ink) {
        val measure = PathMeasure().apply { setPath(path, false) }
        val shown = Path().also { measure.getSegment(0f, measure.length * t, it, true) }
        scope.drawPath(shown, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    fun picture(x: Float, y: Float, w: Float, h: Float, alpha: Float = 1f) = with(scope) {
        drawRoundRect(blank, Offset(x, y), Size(w, h), CornerRadius(4f), alpha = alpha)
        drawCircle(accent, h * .13f, Offset(x + w * .72f, y + h * .28f), alpha); drawCircle(ink, h * .13f, Offset(x + w * .72f, y + h * .28f), alpha, line)
        val hills = Path().apply { moveTo(x + 2, y + h * .8f); lineTo(x + w * .35f, y + h * .45f); lineTo(x + w * .6f, y + h * .75f); lineTo(x + w * .75f, y + h * .6f); lineTo(x + w - 2, y + h * .85f) }
        drawPath(hills, ink, alpha, line); drawRoundRect(ink, Offset(x, y), Size(w, h), CornerRadius(4f), line, alpha)
    }
    fun lock(open: Float) = with(scope) {
        translate(0f, -8 * open) { drawArc(ink, 180f, 180f, false, Offset(58f, 50f), Size(18f, 22f), style = Stroke(4f, cap = StrokeCap.Round)) }
        bar(51f, 61f, 32f, 25f, pen); drawCircle(if (pen == accent) onAccent else accent, 4f, Offset(67f, 73f))
    }

    fun play(tool: Tool, t: Float): Unit = with(scope) {
        when (tool) {
            Tool.MERGE -> { sheet(mix(6f, 22f, t), 16f, turn = mix(-10f, -4f, t)); sheet(mix(54f, 36f, t), 28f, turn = mix(10f, 3f, t), paper = lerp(blank, accent, t)) }
            Tool.SPLIT -> { sheet(mix(30f, 8f, t), 20f, turn = mix(0f, -7f, t)); sheet(mix(32f, 52f, t), 24f, turn = mix(0f, 7f, t), paper = lerp(blank, accent, t)) }
            Tool.INTERLEAVE -> for (i in 0..3) { val front = i % 2 == 0; sheet(mix(if (front) 8f else 58f, 14f + i * 13f, t), mix(20f + i * 4f, 14f + i * 7f, t), 34f, 46f, rows = 2, paper = if (front) blank else accent) }
            Tool.ORGANIZE -> {
                val hop = kotlin.math.sin(t * Math.PI).toFloat() * 22
                sheet(38f, 36f, 26f, 36f, rows = 1); sheet(mix(70f, 6f, t), 36f + hop, 26f, 36f, rows = 1); sheet(mix(6f, 70f, t), 36f - hop, 26f, 36f, rows = 1, paper = accent)
            }
            Tool.WORKFLOW -> {
                stroke(Path().apply { moveTo(20f, 26f); lineTo(66f, 26f); cubicTo(92f, 26f, 92f, 52f, 66f, 52f); lineTo(34f, 52f); cubicTo(8f, 52f, 8f, 78f, 34f, 78f); lineTo(80f, 78f) }, t)
                listOf(Offset(20f, 26f) to 0f, Offset(50f, 52f) to .5f, Offset(80f, 78f) to .95f).forEach { (at, when_) -> drawCircle(if (t >= when_) accent else blank, 9f, at); drawCircle(ink, 9f, at, style = line) }
            }
            Tool.ROTATE -> sheet(30f, 23f, turn = mix(0f, 90f, t), paper = lerp(blank, accent, t))
            Tool.CROP -> {
                sheet(24f, 14f, 52f, 72f)
                val d = mix(0f, 13f, t); val l = 18f + d; val o = 8f + d; val r = 82f - d; val b = 92f - d
                stroke(Path().apply { moveTo(l, o + 14); lineTo(l, o); lineTo(l + 14, o) }, width = 5f, color = pen); stroke(Path().apply { moveTo(r, b - 14); lineTo(r, b); lineTo(r - 14, b) }, width = 5f, color = pen)
            }
            Tool.RESIZE -> { drawRoundRect(ink, Offset(20f, 8f), Size(60f, 82f), CornerRadius(4f), Stroke(2.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 6f)))); val s = mix(.55f, 1f, t); sheet(20f, 90f - 82f * s, 60f * s, 82f * s) }
            Tool.MIRROR -> { scale(mix(1f, -1f, t).let { if (kotlin.math.abs(it) < .04f) .04f else it }, 1f, Offset(50f, 50f)) { sheet(28f, 20f, 44f, 60f, paper = lerp(blank, accent, t)) }; drawLine(ink, Offset(50f, 6f), Offset(50f, 94f), 2.4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 6f))) }
            Tool.NUP -> { sheet(20f, 8f, 60f, 84f, rows = 0); for (i in 0..3) { val p = part(t, i * .15f, .55f + i * .15f); val x = if (i % 2 == 0) 27f else 52f; val y = if (i < 2) 30f else 60f; bar(mix(if (i % 2 == 0) -6f else 90f, x, p), y, 20f, 24f, if (i == 3) accent else ink.copy(alpha = .35f)) } }
            Tool.SIGN -> { sheet(18f, 8f, 60f, 82f, rows = 2); stroke(Path().apply { moveTo(28f, 74f); cubicTo(36f, 50f, 46f, 52f, 40f, 72f); cubicTo(38f, 84f, 52f, 60f, 56f, 66f); cubicTo(58f, 78f, 68f, 66f, 88f, 62f) }, t, 4.4f, pen) }
            Tool.WATERMARK -> { sheet(22f, 10f, 56f, 80f); rotate(-38f, Offset(50f, 54f)) { drawRoundRect(accent, Offset(mix(50f, 14f, t), 46f), Size(mix(0f, 72f, t), 17f), CornerRadius(3f)); drawRoundRect(ink, Offset(mix(50f, 14f, t), 46f), Size(mix(0f, 72f, t), 17f), CornerRadius(3f), line) } }
            Tool.NUMBERS -> { sheet(22f, 8f, 56f, 80f, rows = 3); val p = part(t, .2f, 1f); drawCircle(accent, 13f * p, Offset(50f, 84f)); drawCircle(ink, 13f * p, Offset(50f, 84f), style = line); if (p > .8f) stroke(Path().apply { moveTo(46.5f, 81f); lineTo(51f, 77.5f); lineTo(51f, 90f) }, color = onAccent) }
            Tool.METADATA -> { sheet(14f, 10f, 54f, 76f, rows = 0); for (i in 0..2) { val p = part(t, i * .25f, .5f + i * .25f); drawCircle(if (p > 0) accent else blank, 4.5f, Offset(26f, 44f + i * 15)); drawCircle(ink, 4.5f, Offset(26f, 44f + i * 15), style = Stroke(2.4f)); drawLine(ink, Offset(37f, 44f + i * 15), Offset(37f + 48f * p, 44f + i * 15), 3.4f, StrokeCap.Round) } }
            Tool.COMPRESS -> { val d = mix(0f, 19f, t); sheet(26f, 12f + d, 48f, 76f - 2 * d, rows = 3, paper = lerp(blank, accent, t)); drawLine(ink, Offset(14f, 6f + d), Offset(86f, 6f + d), 5f, StrokeCap.Round); drawLine(ink, Offset(14f, 94f - d), Offset(86f, 94f - d), 5f, StrokeCap.Round) }
            Tool.IMAGES -> { sheet(24f, 8f, 54f, 78f, rows = 0); picture(mix(-6f, 31f, t), mix(56f, 38f, t), 40f, 32f) }
            Tool.JPEG -> { sheet(14f, 8f, 48f, 66f); picture(mix(18f, 38f, t), mix(30f, 48f, t), 50f, 40f, part(t, 0f, .4f)) }
            Tool.OCR -> { sheet(20f, 8f, 60f, 84f, shown = t); val y = mix(12f, 88f, t); drawLine(accent, Offset(10f, y), Offset(90f, y), 8f, StrokeCap.Round); drawLine(ink, Offset(10f, y), Offset(90f, y), 3f, StrokeCap.Round) }
            Tool.DOCX -> { sheet(20f, 8f, 60f, 84f, shown = t); val x = mix(32f, 56f, t); drawLine(pen, Offset(x + 5, 76f), Offset(x + 5, 88f), 4f, StrokeCap.Round) }
            Tool.ZIP -> { sheet(24f, mix(2f, 26f, t), 34f, 46f, rows = 1, turn = -5f); sheet(44f, mix(-4f, 24f, t), 34f, 46f, rows = 1, turn = 5f, paper = accent); drawRoundRect(blank, Offset(12f, 54f), Size(76f, 36f), CornerRadius(5f)); drawRoundRect(ink, Offset(12f, 54f), Size(76f, 36f), CornerRadius(5f), line); for (i in 0..3) bar(if (i % 2 == 0) 46f else 50f, 58f + i * 7, 5f, 4f) }
            Tool.PROTECT -> { sheet(14f, 8f, 50f, 70f); lock(1f - t) }
            Tool.UNLOCK -> { sheet(14f, 8f, 50f, 70f); lock(t) }
            Tool.REDACT -> { sheet(20f, 8f, 60f, 84f, rows = 4); bar(30f, 53f, 42f * part(t, 0f, .6f), 9f, pen); bar(30f, 66f, 30f * part(t, .4f, 1f), 9f, pen) }
        }
    }
}
