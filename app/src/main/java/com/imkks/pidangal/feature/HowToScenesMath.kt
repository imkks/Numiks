package com.imkks.pidangal.feature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.imkks.pidangal.design.BarlowCondensed
import com.imkks.pidangal.design.ComboFlame
import com.imkks.pidangal.design.GameMotif
import com.imkks.pidangal.design.Glyph
import com.imkks.pidangal.design.GlyphKind
import com.imkks.pidangal.design.MidnightArena
import com.imkks.pidangal.design.RivalAvatar
import com.imkks.pidangal.design.RivalMood
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Animated how-to mini-scenes for the maths / blitz games (Sprint,
 * Ability, Time Bank, Fastest Finger, Flash Anzan). Captions and sheet
 * chrome live in HowToPlay.kt; this file only draws the teaching art.
 *
 * Every scene is designed in a 360x250 unit space and driven purely by
 * [progress] (0..1, looping). Reduced motion pins progress at 1f, so the
 * progress == 1 frame of every scene is the finished, readable picture:
 * answer filled, tick shown, rival beaten, total revealed. Text inside
 * scenes is numbers / equations only — the caption carries the words.
 */

@Composable
internal fun MathHowToScene(
    game: String,
    step: Int,
    progress: Float,
    modifier: Modifier,
) {
    val p = progress.coerceIn(0f, 1f)
    val s = step.coerceIn(0, 2)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "$game how to play, step ${s + 1}"
        },
    ) {
        val unit = minOf(maxWidth / 360f, maxHeight / 250f)
        val lay = Layout(
            unit = unit,
            ox = (maxWidth - unit * 360f) / 2f,
            oy = (maxHeight - unit * 250f) / 2f,
        )
        when (game) {
            "sprint" -> SprintScene(s, p, measurer, lay)
            "ability" -> AbilityScene(s, p, measurer, lay)
            "timebank" -> TimeBankScene(s, p, measurer, lay)
            "fastest" -> FastestScene(s, p, measurer, lay)
            "flash_anzan" -> AnzanScene(s, p, measurer, lay)
            else -> GameMotif(
                gameId = game,
                modifier = Modifier.place(lay, 180f, 125f, 170f),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Layout + animation primitives
// ---------------------------------------------------------------------------

/** Maps 360x250 design units to dp inside the sheet stage. */
private data class Layout(val unit: Dp, val ox: Dp, val oy: Dp)

private fun Modifier.place(
    lay: Layout,
    cx: Float,
    cy: Float,
    w: Float,
    h: Float = w,
    alpha: Float = 1f,
    scale: Float = 1f,
): Modifier = this
    .offset(
        x = lay.ox + lay.unit * (cx - w / 2f),
        y = lay.oy + lay.unit * (cy - h / 2f),
    )
    .size(lay.unit * w, lay.unit * h)
    .graphicsLayer {
        this.alpha = alpha.coerceIn(0f, 1f)
        scaleX = scale
        scaleY = scale
    }

/** Canvas-side twin of [Layout]: design units to pixels. */
private class Stage(width: Float, height: Float) {
    val scale: Float = min(width / 360f, height / 250f)
    private val ox: Float = (width - 360f * scale) / 2f
    private val oy: Float = (height - 250f * scale) / 2f
    fun x(u: Float): Float = ox + u * scale
    fun y(u: Float): Float = oy + u * scale
    fun o(xu: Float, yu: Float): Offset = Offset(x(xu), y(yu))
    fun r(u: Float): Float = u * scale
}

private fun seg(p: Float, a: Float, b: Float): Float =
    ((p - a) / (b - a)).coerceIn(0f, 1f)

private fun easeOut(t: Float): Float {
    val u = 1f - t.coerceIn(0f, 1f)
    return 1f - u * u * u
}

private fun easeInOut(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return if (c < 0.5f) 2f * c * c else 1f - ((-2f * c + 2f).let { it * it } / 2f)
}

/** Overshoot pop that settles at exactly 1 (reduced-motion safe). */
private fun pop(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    if (c <= 0f) return 0f
    return easeOut(c) + (sin(c * PI).toFloat() * 0.14f * (1f - c))
}

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

private val VioletLight = Color(0xFFC4B5FD)
private val FlameOrange = Color(0xFFFB923C)
private val Amber = Color(0xFFFBBF24)
private val SkinYou = Color(0xFFF2C49B)
private val SkinRival = Color(0xFFD99A5B)
private val RivalCyan = Color(0xFF67E8F9)

// ---------------------------------------------------------------------------
// Canvas drawing helpers (all coordinates in 360x250 design units)
// ---------------------------------------------------------------------------

private fun DrawScope.txt(
    m: TextMeasurer,
    st: Stage,
    text: String,
    cx: Float,
    cy: Float,
    size: Float,
    color: Color,
    alpha: Float = 1f,
    weight: FontWeight = FontWeight.Bold,
) {
    if (alpha <= 0.01f || size <= 0f) return
    val style = TextStyle(
        fontFamily = BarlowCondensed,
        fontWeight = weight,
        fontSize = st.r(size).toSp(),
        color = color.copy(alpha = color.alpha * alpha.coerceIn(0f, 1f)),
    )
    val measured = m.measure(text, style)
    drawText(
        textMeasurer = m,
        text = text,
        topLeft = Offset(
            st.x(cx) - measured.size.width / 2f,
            st.y(cy) - measured.size.height / 2f,
        ),
        style = style,
    )
}

private fun DrawScope.panel(
    st: Stage,
    cx: Float,
    cy: Float,
    w: Float,
    h: Float,
    radius: Float,
    color: Color,
    alpha: Float = 1f,
    strokeColor: Color? = null,
    strokeWidth: Float = 2f,
) {
    if (alpha <= 0.01f) return
    drawRoundRect(
        color = color.copy(alpha = color.alpha * alpha.coerceIn(0f, 1f)),
        topLeft = st.o(cx - w / 2f, cy - h / 2f),
        size = Size(st.r(w), st.r(h)),
        cornerRadius = CornerRadius(st.r(radius), st.r(radius)),
    )
    if (strokeColor != null) {
        drawRoundRect(
            color = strokeColor.copy(alpha = strokeColor.alpha * alpha.coerceIn(0f, 1f)),
            topLeft = st.o(cx - w / 2f, cy - h / 2f),
            size = Size(st.r(w), st.r(h)),
            cornerRadius = CornerRadius(st.r(radius), st.r(radius)),
            style = Stroke(width = st.r(strokeWidth)),
        )
    }
}

private fun DrawScope.disc(
    st: Stage,
    cx: Float,
    cy: Float,
    radius: Float,
    color: Color,
    alpha: Float = 1f,
) {
    if (alpha <= 0.01f) return
    drawCircle(
        color = color.copy(alpha = color.alpha * alpha.coerceIn(0f, 1f)),
        radius = st.r(radius),
        center = st.o(cx, cy),
    )
}

private fun DrawScope.ring(
    st: Stage,
    cx: Float,
    cy: Float,
    radius: Float,
    color: Color,
    width: Float = 3f,
    alpha: Float = 1f,
) {
    if (alpha <= 0.01f) return
    drawCircle(
        color = color.copy(alpha = color.alpha * alpha.coerceIn(0f, 1f)),
        radius = st.r(radius),
        center = st.o(cx, cy),
        style = Stroke(width = st.r(width)),
    )
}

private fun DrawScope.lineU(
    st: Stage,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    color: Color,
    width: Float = 3f,
    alpha: Float = 1f,
) {
    if (alpha <= 0.01f) return
    drawLine(
        color = color.copy(alpha = color.alpha * alpha.coerceIn(0f, 1f)),
        start = st.o(x1, y1),
        end = st.o(x2, y2),
        strokeWidth = st.r(width),
        cap = StrokeCap.Round,
    )
}

private fun DrawScope.tickMark(
    st: Stage,
    cx: Float,
    cy: Float,
    size: Float,
    color: Color,
    alpha: Float = 1f,
    drawProgress: Float = 1f,
    width: Float = 5f,
) {
    val a = Offset(cx - size * 0.46f, cy + size * 0.02f)
    val b = Offset(cx - size * 0.14f, cy + size * 0.34f)
    val c = Offset(cx + size * 0.50f, cy - size * 0.40f)
    val t = drawProgress.coerceIn(0f, 1f)
    if (t <= 0f) return
    if (t < 0.38f) {
        val u = t / 0.38f
        lineU(st, a.x, a.y, lerpF(a.x, b.x, u), lerpF(a.y, b.y, u), color, width, alpha)
    } else {
        lineU(st, a.x, a.y, b.x, b.y, color, width, alpha)
        val u = (t - 0.38f) / 0.62f
        lineU(st, b.x, b.y, lerpF(b.x, c.x, u), lerpF(b.y, c.y, u), color, width, alpha)
    }
}

private fun DrawScope.crossMark(
    st: Stage,
    cx: Float,
    cy: Float,
    size: Float,
    color: Color,
    alpha: Float = 1f,
    drawProgress: Float = 1f,
    width: Float = 5f,
) {
    val d = size * 0.38f
    val t = drawProgress.coerceIn(0f, 1f)
    if (t <= 0f) return
    val u1 = (t * 2f).coerceIn(0f, 1f)
    lineU(st, cx - d, cy - d, lerpF(cx - d, cx + d, u1), lerpF(cy - d, cy + d, u1), color, width, alpha)
    val u2 = ((t - 0.5f) * 2f).coerceIn(0f, 1f)
    if (u2 > 0f) {
        lineU(st, cx + d, cy - d, lerpF(cx + d, cx - d, u2), lerpF(cy - d, cy + d, u2), color, width, alpha)
    }
}

private fun DrawScope.badgeTick(
    st: Stage,
    cx: Float,
    cy: Float,
    radius: Float,
    t: Float,
) {
    val s = pop(t)
    if (s <= 0.01f) return
    disc(st, cx, cy, radius * s, MidnightArena.Lime)
    tickMark(st, cx, cy, radius * 1.15f * s, MidnightArena.OnPrimary, drawProgress = seg(t, 0.25f, 1f), width = radius * 0.30f)
}

private fun DrawScope.badgeCross(
    st: Stage,
    cx: Float,
    cy: Float,
    radius: Float,
    t: Float,
) {
    val s = pop(t)
    if (s <= 0.01f) return
    disc(st, cx, cy, radius * s, MidnightArena.Rose)
    crossMark(st, cx, cy, radius * 1.1f * s, Color.White, drawProgress = seg(t, 0.25f, 1f), width = radius * 0.30f)
}

/** Deterministic star/dot burst; stays visible at t == 1. */
private fun DrawScope.burst(
    st: Stage,
    cx: Float,
    cy: Float,
    radius: Float,
    t: Float,
    color: Color = MidnightArena.Lime,
    count: Int = 10,
) {
    val e = easeOut(t)
    if (e <= 0.01f) return
    for (i in 0 until count) {
        val angle = i * 2.0 * PI / count + 0.35
        val dist = radius * (0.45f + 0.55f * e) * if (i % 2 == 0) 1f else 0.72f
        val px = cx + (dist * cos(angle)).toFloat()
        val py = cy + (dist * sin(angle)).toFloat()
        val c = if (i % 3 == 0) Amber else color
        if (i % 2 == 0) {
            disc(st, px, py, 3.2f * e + 0.6f, c, alpha = 0.95f)
        } else {
            lineU(
                st,
                cx + ((dist - 9f) * cos(angle)).toFloat(),
                cy + ((dist - 9f) * sin(angle)).toFloat(),
                px, py, c, width = 3f, alpha = 0.9f,
            )
        }
    }
}

private fun DrawScope.speedLines(
    st: Stage,
    cx: Float,
    cy: Float,
    length: Float,
    color: Color,
    alpha: Float,
    flip: Float = -1f,
) {
    val rows = listOf(-16f to 1f, 0f to 0.72f, 16f to 0.88f)
    for ((dy, f) in rows) {
        lineU(st, cx, cy + dy, cx + flip * length * f, cy + dy, color, width = 4f, alpha = alpha * f)
    }
}

/** Expanding tap ripple; [hold] keeps a readable ring in the final frame. */
private fun DrawScope.tapRing(
    st: Stage,
    cx: Float,
    cy: Float,
    t: Float,
    color: Color = MidnightArena.Lime,
    hold: Boolean = false,
) {
    if (t <= 0f) return
    val e = easeOut(t)
    val radius = lerpF(9f, 30f, e)
    val alpha = maxOf((1f - e) * 0.9f, if (hold) 0.55f else 0f)
    ring(st, cx, cy, radius, color, width = 3.5f, alpha = alpha)
    ring(st, cx, cy, radius * 0.62f, color, width = 2.5f, alpha = alpha * 0.8f)
}

/** A pointing finger coming from below; fingertip lands on (cx, cy). */
private fun DrawScope.finger(
    st: Stage,
    cx: Float,
    cy: Float,
    skin: Color,
    alpha: Float = 1f,
    angleDeg: Float = 28f,
    length: Float = 58f,
) {
    if (alpha <= 0.01f) return
    rotate(angleDeg, pivot = st.o(cx, cy)) {
        // Finger capsule.
        panel(st, cx, cy + length / 2f, 23f, length, 11f, skin, alpha)
        // Knuckle shading + nail.
        lineU(st, cx - 8f, cy + length * 0.42f, cx + 8f, cy + length * 0.42f, Color.Black, width = 2f, alpha = alpha * 0.14f)
        drawOval(
            color = Color.White.copy(alpha = 0.55f * alpha),
            topLeft = st.o(cx - 6f, cy + 3f),
            size = Size(st.r(12f), st.r(15f)),
        )
        // Sleeve cuff at the wrist end.
        panel(st, cx, cy + length + 7f, 34f, 20f, 7f, MidnightArena.Violet, alpha)
    }
}

/**
 * Flat pointing hand, index fingertip on (cx, cy), other fingers curled.
 * [flip] mirrors it for the rival side.
 */
private fun DrawScope.hand(
    st: Stage,
    cx: Float,
    cy: Float,
    size: Float,
    skin: Color,
    sleeve: Color,
    flip: Float = 1f,
    alpha: Float = 1f,
) {
    if (alpha <= 0.01f) return
    fun fx(off: Float): Float = cx + flip * off
    // Curled fingers (behind palm top edge).
    val curled = listOf(0.24f to 0.52f, 0.44f to 0.46f, 0.62f to 0.36f)
    for ((off, h) in curled) {
        panel(st, fx(off * size), cy + size * (0.62f - h / 2f), size * 0.20f, size * h, size * 0.10f, skin, alpha)
    }
    // Palm.
    panel(st, fx(size * 0.30f), cy + size * 0.92f, size * 0.88f, size * 0.78f, size * 0.24f, skin, alpha)
    // Thumb, angled out from the palm.
    rotate(flip * -38f, pivot = st.o(fx(size * 0.02f), cy + size * 0.86f)) {
        panel(st, fx(size * 0.02f), cy + size * 0.66f, size * 0.20f, size * 0.52f, size * 0.10f, skin, alpha)
    }
    // Index finger on top, fingertip exactly on (cx, cy).
    panel(st, cx, cy + size * 0.48f, size * 0.22f, size * 0.98f, size * 0.11f, skin, alpha)
    drawOval(
        color = Color.White.copy(alpha = 0.55f * alpha),
        topLeft = st.o(cx - size * 0.065f, cy + size * 0.05f),
        size = Size(st.r(size * 0.13f), st.r(size * 0.17f)),
    )
    // Finger separation lines on the curled fingers.
    for (off in listOf(0.34f, 0.53f)) {
        lineU(st, fx(off * size), cy + size * 0.34f, fx(off * size), cy + size * 0.58f, Color.Black, width = 2f, alpha = alpha * 0.16f)
    }
    // Sleeve.
    panel(st, fx(size * 0.30f), cy + size * 1.38f, size * 0.80f, size * 0.30f, size * 0.10f, sleeve, alpha)
}

private fun DrawScope.clockRing(
    st: Stage,
    cx: Float,
    cy: Float,
    radius: Float,
    fraction: Float,
    color: Color,
    alpha: Float = 1f,
    width: Float = 11f,
) {
    if (alpha <= 0.01f) return
    val stroke = st.r(width)
    val topLeft = st.o(cx - radius, cy - radius)
    val arcSize = Size(st.r(radius * 2f), st.r(radius * 2f))
    drawArc(
        color = MidnightArena.Elevated.copy(alpha = alpha),
        startAngle = -90f, sweepAngle = 360f, useCenter = false,
        topLeft = topLeft, size = arcSize,
        style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    val f = fraction.coerceIn(0f, 1f)
    if (f > 0.005f) {
        drawArc(
            color = color.copy(alpha = color.alpha * alpha),
            startAngle = -90f, sweepAngle = 360f * f, useCenter = false,
            topLeft = topLeft, size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
    // Tick marks at quarters.
    for (i in 0 until 4) {
        val a = i * PI / 2
        val inner = radius - width * 0.95f
        lineU(
            st,
            cx + (inner * sin(a)).toFloat(), cy - (inner * cos(a)).toFloat(),
            cx + ((radius - width * 0.35f) * sin(a)).toFloat(),
            cy - ((radius - width * 0.35f) * cos(a)).toFloat(),
            MidnightArena.Faint, width = 2.5f, alpha = alpha * 0.8f,
        )
    }
}

private fun DrawScope.clockHands(
    st: Stage,
    cx: Float,
    cy: Float,
    radius: Float,
    p: Float,
    alpha: Float = 1f,
) {
    val minute = p * 2.0 * PI - PI / 2
    val hour = p * PI / 3 - PI / 2 + 0.8
    lineU(
        st, cx, cy,
        cx + (radius * 0.62f * cos(minute)).toFloat(),
        cy + (radius * 0.62f * sin(minute)).toFloat(),
        MidnightArena.Text, width = 4f, alpha = alpha,
    )
    lineU(
        st, cx, cy,
        cx + (radius * 0.42f * cos(hour)).toFloat(),
        cy + (radius * 0.42f * sin(hour)).toFloat(),
        MidnightArena.Muted, width = 5f, alpha = alpha,
    )
    disc(st, cx, cy, 4.5f, MidnightArena.Text, alpha)
}

private fun DrawScope.arrowV(
    st: Stage,
    cx: Float,
    cy: Float,
    size: Float,
    color: Color,
    up: Boolean,
    alpha: Float = 1f,
) {
    val dir = if (up) -1f else 1f
    lineU(st, cx, cy - dir * size * 0.5f, cx, cy + dir * size * 0.5f, color, width = 5f, alpha = alpha)
    val head = Path().apply {
        moveTo(st.x(cx), st.y(cy + dir * size * 0.72f))
        lineTo(st.x(cx - size * 0.30f), st.y(cy + dir * size * 0.34f))
        lineTo(st.x(cx + size * 0.30f), st.y(cy + dir * size * 0.34f))
        close()
    }
    drawPath(head, color.copy(alpha = color.alpha * alpha.coerceIn(0f, 1f)))
}

private fun DrawScope.dottedLine(
    st: Stage,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    color: Color,
    alpha: Float,
    count: Int = 7,
) {
    for (i in 0 until count) {
        val t = i.toFloat() / (count - 1).coerceAtLeast(1)
        disc(st, lerpF(x1, x2, t), lerpF(y1, y2, t), 2.6f, color, alpha = alpha * (0.35f + 0.65f * t))
    }
}

/** Equation whose characters pop in one by one; settled at t == 1. */
private fun DrawScope.popEquation(
    m: TextMeasurer,
    st: Stage,
    text: String,
    cx: Float,
    cy: Float,
    size: Float,
    color: Color,
    t: Float,
    accentChars: Set<Char> = emptySet(),
    accentColor: Color = MidnightArena.Lime,
) {
    fun advance(ch: Char): Float = when (ch) {
        ' ' -> size * 0.30f
        '×', '+', '=', '−', '-' -> size * 0.52f
        '√', '%' -> size * 0.58f
        '?' -> size * 0.46f
        else -> size * 0.50f
    }
    val total = text.sumOf { advance(it).toDouble() }.toFloat()
    var cursor = cx - total / 2f
    val n = text.count { it != ' ' }.coerceAtLeast(1)
    var idx = 0
    for (ch in text) {
        val adv = advance(ch)
        if (ch != ' ') {
            val local = seg(t, idx * 0.55f / n, idx * 0.55f / n + 0.45f)
            val s = pop(local)
            if (s > 0.01f) {
                txt(
                    m, st, ch.toString(), cursor + adv / 2f,
                    cy - (1f - easeOut(local)) * 10f,
                    size * (0.55f + 0.45f * s),
                    if (ch in accentChars) accentColor else color,
                    alpha = easeOut(local),
                )
            }
            idx++
        }
        cursor += adv
    }
}

// --- Keypad + answer slots -------------------------------------------------

private data class KeypadGeom(
    val cx: Float,
    val top: Float,
    val keyW: Float,
    val keyH: Float,
    val gapX: Float = 8f,
    val gapY: Float = 6f,
) {
    fun center(ch: Char): Pair<Float, Float> {
        val rows = listOf("123", "456", "789", "B0K")
        for ((r, row) in rows.withIndex()) {
            val c = row.indexOf(ch)
            if (c >= 0) {
                return (cx + (c - 1) * (keyW + gapX)) to
                    (top + r * (keyH + gapY) + keyH / 2f)
            }
        }
        return cx to top
    }
}

private fun DrawScope.keypad(
    m: TextMeasurer,
    st: Stage,
    geom: KeypadGeom,
    highlight: Map<Char, Float>,
    alpha: Float = 1f,
) {
    val rows = listOf("123", "456", "789", "B0K")
    for ((r, row) in rows.withIndex()) {
        for ((c, ch) in row.withIndex()) {
            val kx = geom.cx + (c - 1) * (geom.keyW + geom.gapX)
            val ky = geom.top + r * (geom.keyH + geom.gapY) + geom.keyH / 2f
            val heat = (highlight[ch] ?: 0f).coerceIn(0f, 1f)
            val fill = lerp(MidnightArena.Elevated, MidnightArena.Lime, heat)
            panel(
                st, kx, ky, geom.keyW + heat * 5f, geom.keyH + heat * 4f, 10f,
                fill, alpha = alpha,
                strokeColor = if (heat > 0.05f) MidnightArena.Lime else MidnightArena.Border,
                strokeWidth = 1.5f,
            )
            val ink = lerp(MidnightArena.Text, MidnightArena.OnPrimary, heat)
            when (ch) {
                'B' -> {
                    // Backspace: tag shape + x.
                    val tag = Path().apply {
                        moveTo(st.x(kx - 4f), st.y(ky - 8f))
                        lineTo(st.x(kx + 11f), st.y(ky - 8f))
                        lineTo(st.x(kx + 11f), st.y(ky + 8f))
                        lineTo(st.x(kx - 4f), st.y(ky + 8f))
                        lineTo(st.x(kx - 12f), st.y(ky))
                        close()
                    }
                    drawPath(tag, ink.copy(alpha = 0.75f * alpha), style = Stroke(width = st.r(2.2f)))
                    crossMark(st, kx + 2f, ky, 11f, ink, alpha = alpha * 0.85f, width = 2.4f)
                }
                'K' -> tickMark(st, kx, ky, 17f, if (heat > 0.4f) ink else MidnightArena.Lime, alpha = alpha, width = 4f)
                else -> txt(m, st, ch.toString(), kx, ky, geom.keyH * 0.72f, ink, alpha = alpha)
            }
        }
    }
}

/** Answer slots that fill digit by digit; [fills] are 0..1 per digit. */
private fun DrawScope.answerSlots(
    m: TextMeasurer,
    st: Stage,
    cx: Float,
    cy: Float,
    digits: String,
    fills: List<Float>,
    slotW: Float = 46f,
    slotH: Float = 42f,
    accent: Color = MidnightArena.Lime,
) {
    val gap = 10f
    val totalW = digits.length * slotW + (digits.length - 1) * gap
    digits.forEachIndexed { i, ch ->
        val sx = cx - totalW / 2f + slotW / 2f + i * (slotW + gap)
        val t = fills.getOrElse(i) { 0f }.coerceIn(0f, 1f)
        panel(
            st, sx, cy, slotW, slotH, 12f,
            if (t > 0.5f) accent.copy(alpha = 0.18f) else MidnightArena.Elevated,
            strokeColor = if (t > 0.05f) accent else MidnightArena.Border,
            strokeWidth = 2f,
        )
        if (t > 0.01f) {
            txt(
                m, st, ch.toString(), sx, cy,
                slotH * 0.78f * (0.6f + 0.4f * pop(t)),
                accent, alpha = easeOut(t),
            )
        } else {
            // Empty slot: faint underscore.
            lineU(st, sx - 9f, cy + slotH * 0.22f, sx + 9f, cy + slotH * 0.22f, MidnightArena.Faint, width = 3f, alpha = 0.7f)
        }
    }
}

/** Tap sequence driver: highlight heat + slot fills for typed digits. */
private class TapScript(val digits: String, val starts: List<Float>, val span: Float = 0.24f) {
    fun t(p: Float, i: Int): Float = seg(p, starts[i], starts[i] + span)
    fun fills(p: Float): List<Float> = digits.indices.map { seg(p, starts[it] + span * 0.45f, starts[it] + span) }
    fun heat(p: Float): Map<Char, Float> {
        val map = mutableMapOf<Char, Float>()
        digits.forEachIndexed { i, ch ->
            val ti = t(p, i)
            if (ti > 0f) {
                val settled = if (i == digits.lastIndex) 0.95f else 0.45f
                val pulse = sin(ti * PI).toFloat() * 0.45f
                map[ch] = maxOf(map[ch] ?: 0f, (easeOut(ti) * settled + pulse).coerceIn(0f, 1f))
            }
        }
        return map
    }
}

/** Fingertip travelling between key centres through [times]. */
private fun fingerPos(
    p: Float,
    times: List<Float>,
    points: List<Pair<Float, Float>>,
): Pair<Float, Float> {
    if (p <= times.first()) return points.first()
    for (i in 1 until times.size) {
        if (p <= times[i]) {
            val t = easeInOut(seg(p, times[i - 1], times[i]))
            return lerpF(points[i - 1].first, points[i].first, t) to
                lerpF(points[i - 1].second, points[i].second, t)
        }
    }
    return points.last()
}

// --- Overlay composables ---------------------------------------------------

@Composable
private fun BoltDisc(lay: Layout, cx: Float, cy: Float, size: Float, alpha: Float = 1f, scale: Float = 1f) {
    Box(
        modifier = Modifier
            .place(lay, cx, cy, size, alpha = alpha, scale = scale)
            .clip(CircleShape)
            .background(MidnightArena.Lime)
            .border(2.dp, MidnightArena.Bg, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(GlyphKind.BOLT, modifier = Modifier.size(lay.unit * size * 0.56f), tint = MidnightArena.OnPrimary)
    }
}

@Composable
private fun RivalAt(
    lay: Layout,
    cx: Float,
    cy: Float,
    size: Float,
    mood: RivalMood = RivalMood.NEUTRAL,
    alpha: Float = 1f,
    scale: Float = 1f,
    tier: Int = 2,
) {
    RivalAvatar(
        tier = tier,
        mood = mood,
        modifier = Modifier.place(lay, cx, cy, size, alpha = alpha, scale = scale),
    )
}

@Composable
private fun GlyphAt(
    lay: Layout,
    kind: GlyphKind,
    cx: Float,
    cy: Float,
    size: Float,
    tint: Color? = null,
    alpha: Float = 1f,
    scale: Float = 1f,
) {
    Glyph(kind, modifier = Modifier.place(lay, cx, cy, size, alpha = alpha, scale = scale), tint = tint)
}

// ---------------------------------------------------------------------------
// Sprint — Solve fast / Tap answer / Beat rival
// ---------------------------------------------------------------------------

@Composable
private fun SprintScene(step: Int, p: Float, m: TextMeasurer, lay: Layout) {
    when (step) {
        0 -> {
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                // Draining clock, top right: speed matters.
                val clockFrac = lerpF(0.95f, 0.30f, easeInOut(seg(p, 0.05f, 0.9f)))
                clockRing(
                    st, 312f, 50f, 30f, clockFrac,
                    if (clockFrac < 0.45f) FlameOrange else MidnightArena.Cyan,
                    width = 7f,
                )
                clockHands(st, 312f, 50f, 30f, p)
                // Speed lines streaming past the equation.
                speedLines(st, 62f, 104f, 44f * easeOut(seg(p, 0f, 0.5f)), MidnightArena.Lime, alpha = 0.55f)
                speedLines(st, 298f, 104f, 36f * easeOut(seg(p, 0.1f, 0.6f)), MidnightArena.Cyan, alpha = 0.4f, flip = 1f)
                popEquation(m, st, "47 × 6", 180f, 102f, 88f, MidnightArena.Text, seg(p, 0.02f, 0.55f), accentChars = setOf('×'))
                // Answer pill: ? flips to the solved total.
                val ansT = seg(p, 0.55f, 0.88f)
                panel(
                    st, 180f, 190f, 196f, 58f, 29f,
                    MidnightArena.Lime.copy(alpha = 0.14f),
                    strokeColor = MidnightArena.Lime.copy(alpha = 0.55f),
                )
                txt(m, st, "?", 180f, 190f, 44f, MidnightArena.Muted, alpha = 1f - easeOut(seg(p, 0.5f, 0.65f)))
                if (ansT > 0f) {
                    txt(
                        m, st, "= 282", 164f, 190f, 50f * (0.6f + 0.4f * pop(ansT)),
                        MidnightArena.Lime, alpha = easeOut(ansT),
                    )
                }
                badgeTick(st, 256f, 190f, 17f, seg(p, 0.78f, 1f))
                burst(st, 180f, 190f, 62f, seg(p, 0.8f, 1f))
            }
            GlyphAt(lay, GlyphKind.BOLT, 48f, 48f, 46f, tint = MidnightArena.Lime, scale = 0.6f + 0.4f * pop(seg(p, 0f, 0.4f)))
        }
        1 -> {
            val script = TapScript("282", listOf(0.14f, 0.42f, 0.70f))
            val geom = KeypadGeom(cx = 180f, top = 104f, keyW = 58f, keyH = 29f, gapY = 6f)
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                popEquation(m, st, "47 × 6 = ?", 180f, 32f, 40f, MidnightArena.Text, seg(p, 0f, 0.3f), accentChars = setOf('×', '?'))
                answerSlots(m, st, 180f, 76f, "282", script.fills(p), slotW = 44f, slotH = 38f)
                keypad(m, st, geom, script.heat(p))
                // Tap ripples on each key as it is hit; last one holds.
                script.digits.forEachIndexed { i, ch ->
                    val (kx, ky) = geom.center(ch)
                    tapRing(st, kx, ky, script.t(p, i), hold = i == script.digits.lastIndex)
                }
                val (fx, fy) = fingerPos(
                    p,
                    listOf(0f, 0.20f, 0.48f, 0.76f, 1f),
                    listOf(
                        180f to 252f,
                        geom.center('2'),
                        geom.center('8'),
                        geom.center('2'),
                        geom.center('2'),
                    ),
                )
                finger(st, fx, fy, SkinYou, alpha = easeOut(seg(p, 0f, 0.12f)))
                badgeTick(st, 282f, 76f, 16f, seg(p, 0.86f, 1f))
            }
        }
        else -> {
            val raceT = easeInOut(seg(p, 0.08f, 0.88f))
            val youFrac = lerpF(0.06f, 0.97f, raceT)
            val rivalFrac = lerpF(0.24f, 0.66f, easeOut(seg(p, 0.08f, 0.88f)))
            val youX = lerpF(48f, 312f, youFrac)
            val rivalX = lerpF(48f, 312f, rivalFrac)
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                // Solved ticks: you 3, rival 2.
                for (i in 0 until 3) badgeTick(st, 56f + i * 34f, 40f, 12f, seg(p, 0.15f + i * 0.22f, 0.4f + i * 0.22f))
                for (i in 0 until 2) {
                    val t = seg(p, 0.1f + i * 0.25f, 0.35f + i * 0.25f)
                    disc(st, 56f + i * 34f, 212f, 12f * pop(t), RivalCyan.copy(alpha = 0.35f))
                    tickMark(st, 56f + i * 34f, 212f, 14f, RivalCyan, alpha = easeOut(t), width = 3.5f)
                }
                // Lanes.
                for ((laneY, frac, color) in listOf(
                    Triple(96f, youFrac, MidnightArena.Lime),
                    Triple(176f, rivalFrac, RivalCyan),
                )) {
                    panel(st, 180f, laneY, 288f, 40f, 20f, color.copy(alpha = 0.10f))
                    val fillW = 30f + frac * 258f
                    panel(st, 36f + fillW / 2f, laneY, fillW, 40f, 20f, color.copy(alpha = 0.26f))
                    var dashX = 52f
                    while (dashX < 308f) {
                        lineU(st, dashX, laneY, dashX + 11f, laneY, Color.White, width = 2.5f, alpha = 0.20f)
                        dashX += 24f
                    }
                }
                // Checkered finish.
                val cell = 9f
                for (row in 0 until 13) {
                    for (col in 0 until 2) {
                        if ((row + col) % 2 == 0) {
                            drawRect(
                                Color.White.copy(alpha = 0.85f),
                                topLeft = st.o(326f + col * cell, 68f + row * cell),
                                size = Size(st.r(cell), st.r(cell)),
                            )
                        }
                    }
                }
                speedLines(st, youX - 34f, 96f, 40f * raceT, MidnightArena.Lime, alpha = 0.6f * raceT)
                burst(st, 318f, 96f, 52f, seg(p, 0.84f, 1f))
            }
            BoltDisc(lay, youX, 96f, 54f)
            RivalAt(lay, rivalX, 176f, 58f, mood = if (p > 0.8f) RivalMood.BEATEN else RivalMood.FIERCE)
            GlyphAt(
                lay, GlyphKind.TROPHY, 322f, 40f, 48f,
                alpha = easeOut(seg(p, 0.82f, 1f)),
                scale = 0.5f + 0.5f * pop(seg(p, 0.82f, 1f)),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Ability — Mixed maths / Solve each / Streak = combo
// ---------------------------------------------------------------------------

/**
 * Ability how-to examples. Every label is a real Ability preset shape
 * (roots, sum of squares, HCF, exponents) — percentages belong to
 * Akhada Drills and never appear in Ability.
 */
internal val ABILITY_HOW_TO_CHIPS: List<String> = listOf("√144", "6²+8²", "HCF", "9²")

/** Solved example cards for the Ability how-to, question to answer. */
internal val ABILITY_HOW_TO_CARDS: List<Pair<String, String>> = listOf(
    "√144" to "12",
    "6²+8²" to "100",
    "9²" to "81",
)

@Composable
private fun AbilityScene(step: Int, p: Float, m: TextMeasurer, lay: Layout) {
    when (step) {
        0 -> {
            val chips = listOf(
                Triple(ABILITY_HOW_TO_CHIPS[0], MidnightArena.Lime, 92f to 72f),
                Triple(ABILITY_HOW_TO_CHIPS[1], MidnightArena.Cyan, 268f to 72f),
                Triple(ABILITY_HOW_TO_CHIPS[2], VioletLight, 92f to 178f),
                Triple(ABILITY_HOW_TO_CHIPS[3], MidnightArena.Rose, 268f to 178f),
            )
            val active = min(3, (p * 4f).toInt())
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                chips.forEachIndexed { i, (label, color, pos) ->
                    val appear = pop(seg(p, i * 0.10f, 0.35f + i * 0.10f))
                    if (appear <= 0.01f) return@forEachIndexed
                    val isActive = i == active && p > 0.05f
                    val w = 140f * appear * if (isActive) 1.06f else 1f
                    val h = 72f * appear * if (isActive) 1.06f else 1f
                    panel(
                        st, pos.first, pos.second, w, h, 22f,
                        color.copy(alpha = if (isActive) 0.26f else 0.12f),
                        strokeColor = color.copy(alpha = if (isActive) 0.95f else 0.40f),
                        strokeWidth = if (isActive) 3f else 2f,
                    )
                    disc(st, pos.first - w / 2f + 20f, pos.second - h / 2f + 18f, 5f, color)
                    txt(m, st, label, pos.first, pos.second + 2f, 44f * appear, MidnightArena.Text)
                    if (isActive) {
                        badgeTick(st, pos.first + w / 2f - 16f, pos.second - h / 2f + 16f, 11f, seg(p, i * 0.25f + 0.12f, i * 0.25f + 0.25f))
                    }
                }
                // Cycle badge over the chip corners: the mix keeps rotating.
                disc(st, 180f, 125f, 26f, MidnightArena.Card)
                ring(st, 180f, 125f, 26f, MidnightArena.Violet, width = 2.5f, alpha = 0.8f)
                rotate(p * 360f, pivot = st.o(180f, 125f)) {
                    for (side in 0..1) {
                        val start = if (side == 0) -70f else 110f
                        drawArc(
                            color = VioletLight.copy(alpha = 0.95f),
                            startAngle = start, sweepAngle = 105f, useCenter = false,
                            topLeft = st.o(180f - 15f, 125f - 15f),
                            size = Size(st.r(30f), st.r(30f)),
                            style = Stroke(width = st.r(4f), cap = StrokeCap.Round),
                        )
                        val endA = (start + 105f) * PI / 180.0
                        val hx = 180f + (15f * cos(endA)).toFloat()
                        val hy = 125f + (15f * sin(endA)).toFloat()
                        val head = Path().apply {
                            moveTo(st.x(hx + 7f * cos(endA + PI / 2).toFloat()), st.y(hy + 7f * sin(endA + PI / 2).toFloat()))
                            lineTo(st.x(hx - 6f * cos(endA - 0.4).toFloat()), st.y(hy - 6f * sin(endA - 0.4).toFloat()))
                            lineTo(st.x(hx - 6f * cos(endA + 1.2).toFloat()), st.y(hy - 6f * sin(endA + 1.2).toFloat()))
                            close()
                        }
                        drawPath(head, VioletLight)
                    }
                }
            }
        }
        1 -> {
            val cards = listOf(
                Triple(ABILITY_HOW_TO_CARDS[0].first, ABILITY_HOW_TO_CARDS[0].second, MidnightArena.Lime),
                Triple(ABILITY_HOW_TO_CARDS[1].first, ABILITY_HOW_TO_CARDS[1].second, MidnightArena.Cyan),
                Triple(ABILITY_HOW_TO_CARDS[2].first, ABILITY_HOW_TO_CARDS[2].second, MidnightArena.Rose),
            )
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                cards.forEachIndexed { i, (question, answer, color) ->
                    val cx = 66f + i * 114f
                    val solveT = seg(p, 0.12f + i * 0.27f, 0.42f + i * 0.27f)
                    val appear = pop(seg(p, i * 0.08f, 0.3f + i * 0.08f))
                    panel(
                        st, cx, 124f, 104f * appear, 150f * appear, 22f,
                        MidnightArena.Elevated,
                        strokeColor = color.copy(alpha = 0.25f + 0.65f * easeOut(solveT)),
                        strokeWidth = 2.5f,
                    )
                    disc(st, cx, 72f, 5f, color, alpha = appear)
                    txt(m, st, question, cx, 102f, 31f * appear, MidnightArena.Text, alpha = appear)
                    lineU(st, cx - 30f, 126f, cx + 30f, 126f, MidnightArena.Border, width = 2.5f)
                    if (solveT <= 0.01f) {
                        txt(m, st, "?", cx, 156f, 42f, MidnightArena.Faint, alpha = appear)
                    } else {
                        txt(
                            m, st, answer, cx, 156f,
                            48f * (0.6f + 0.4f * pop(solveT)),
                            color, alpha = easeOut(solveT),
                        )
                    }
                    badgeTick(st, cx, 196f, 14f, seg(p, 0.34f + i * 0.27f, 0.52f + i * 0.27f))
                }
            }
        }
        else -> {
            val combo = when {
                p < 0.20f -> 1
                p < 0.48f -> 2
                p < 0.74f -> 3
                else -> 5
            }
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                burst(st, 180f, 98f, 96f, seg(p, 0.62f, 1f), color = FlameOrange, count = 12)
                // Five solved in a row.
                for (i in 0 until 5) {
                    val cx = 92f + i * 44f
                    val t = seg(p, 0.06f + i * 0.16f, 0.30f + i * 0.16f)
                    ring(st, cx, 196f, 17f, MidnightArena.Border, width = 2.5f, alpha = 0.9f)
                    badgeTick(st, cx, 196f, 16f, t)
                    if (i < 4) {
                        lineU(
                            st, cx + 18f, 196f, cx + 26f, 196f, MidnightArena.Lime,
                            width = 3.5f, alpha = easeOut(seg(p, 0.2f + i * 0.16f, 0.38f + i * 0.16f)),
                        )
                    }
                }
                // Streak bar filling underneath.
                panel(st, 180f, 232f, 224f, 10f, 5f, MidnightArena.Elevated)
                val fill = easeInOut(seg(p, 0.05f, 0.92f))
                if (fill > 0.01f) {
                    panel(st, 68f + 224f * fill / 2f, 232f, 224f * fill, 10f, 5f, FlameOrange)
                }
            }
            Box(
                modifier = Modifier.place(
                    lay, 180f, 98f, 200f, 120f,
                    scale = lerpF(1.05f, 1.75f, easeOut(seg(p, 0.08f, 0.92f))),
                ),
                contentAlignment = Alignment.Center,
            ) {
                ComboFlame(combo = combo)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Time Bank — Right: +3s / Wrong: −3s / Outlast rival
// ---------------------------------------------------------------------------

@Composable
private fun TimeBankScene(step: Int, p: Float, m: TextMeasurer, lay: Layout) {
    when (step) {
        0, 1 -> {
            val correct = step == 0
            val drainT = easeInOut(seg(p, 0.02f, 0.42f))
            val deltaT = seg(p, 0.52f, 0.90f)
            val fraction = if (correct) {
                lerpF(lerpF(0.78f, 0.48f, drainT), 0.86f, easeOut(deltaT))
            } else {
                lerpF(lerpF(0.78f, 0.58f, drainT), 0.30f, easeOut(deltaT))
            }
            val seconds = if (correct) {
                lerpF(lerpF(12f, 9f, drainT), 12f, easeOut(deltaT))
            } else {
                lerpF(lerpF(12f, 10f, drainT), 7f, easeOut(deltaT))
            }.roundToInt()
            val shake = if (!correct) {
                sin(seg(p, 0.5f, 0.78f) * PI * 4).toFloat() * 4f * (1f - seg(p, 0.5f, 0.78f))
            } else {
                0f
            }
            val accent = if (correct) MidnightArena.Lime else MidnightArena.Rose
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                // The answered question.
                panel(
                    st, 180f, 36f, 244f, 50f, 25f, MidnightArena.Elevated,
                    strokeColor = accent.copy(alpha = 0.35f + 0.5f * easeOut(seg(p, 0.4f, 0.55f))),
                    strokeWidth = 2.5f,
                )
                popEquation(
                    m, st, if (correct) "47 × 6 = 282" else "47 × 6 = 272",
                    168f, 36f, 34f, MidnightArena.Text, seg(p, 0f, 0.4f),
                    accentChars = setOf('×'),
                )
                if (correct) {
                    badgeTick(st, 284f, 36f, 15f, seg(p, 0.4f, 0.58f))
                } else {
                    badgeCross(st, 284f, 36f, 15f, seg(p, 0.4f, 0.58f))
                }
                // The bank itself.
                val ringCx = 132f + shake
                clockRing(st, ringCx, 152f, 72f, fraction, accent, width = 13f)
                // Bright refill / shrink segment showing the ±3s bite.
                if (deltaT > 0.01f) {
                    val from = if (correct) 0.48f else 0.30f
                    val to = if (correct) fraction else 0.58f
                    drawArc(
                        color = if (correct) Color.White.copy(alpha = 0.85f) else MidnightArena.Rose.copy(alpha = 0.35f),
                        startAngle = -90f + 360f * from,
                        sweepAngle = 360f * (to - from).coerceAtLeast(0f),
                        useCenter = false,
                        topLeft = st.o(ringCx - 72f, 152f - 72f),
                        size = Size(st.r(144f), st.r(144f)),
                        style = Stroke(width = st.r(13f), cap = StrokeCap.Round),
                    )
                }
                clockHands(st, ringCx, 138f, 44f, p)
                txt(m, st, "${seconds}s", ringCx, 192f, 40f, accent)
                // The delta, big.
                val deltaPop = pop(deltaT)
                if (deltaPop > 0.01f) {
                    txt(
                        m, st, if (correct) "+3s" else "−3s",
                        282f, 128f, 62f * (0.55f + 0.45f * deltaPop),
                        accent, alpha = easeOut(deltaT),
                    )
                    arrowV(
                        st, 282f, 182f + (if (correct) -1f else 1f) * 8f * easeOut(deltaT),
                        34f, accent, up = correct, alpha = easeOut(deltaT),
                    )
                    // Seconds particles drifting with the change.
                    for (i in 0 until 5) {
                        val px = 238f + i * 22f
                        val drift = easeOut(deltaT) * 26f * if (correct) -1f else 1f
                        disc(st, px, 206f + drift, 3.4f, accent, alpha = 0.85f * easeOut(deltaT))
                    }
                }
            }
        }
        else -> {
            val rivalFrac = lerpF(0.55f, 0f, easeInOut(seg(p, 0.12f, 0.86f)))
            val rivalSecs = lerpF(8f, 0f, easeInOut(seg(p, 0.12f, 0.86f))).roundToInt()
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                // Your bank stays healthy.
                clockRing(st, 102f, 152f, 60f, lerpF(0.68f, 0.84f, easeOut(seg(p, 0.3f, 0.7f))), MidnightArena.Lime, width = 12f)
                clockHands(st, 102f, 140f, 36f, p * 0.6f)
                txt(m, st, "12s", 102f, 186f, 34f, MidnightArena.Lime)
                badgeTick(st, 152f, 104f, 14f, seg(p, 0.55f, 0.78f))
                // Rival bank drains to empty.
                clockRing(st, 258f, 152f, 60f, rivalFrac, MidnightArena.Rose, width = 12f)
                clockHands(st, 258f, 140f, 36f, p, alpha = 0.35f + 0.65f * (rivalFrac / 0.55f).coerceIn(0f, 1f))
                txt(
                    m, st, "${rivalSecs}s", 258f, 186f, 34f,
                    if (rivalSecs == 0) MidnightArena.Rose else MidnightArena.Muted,
                )
                badgeCross(st, 308f, 104f, 14f, seg(p, 0.84f, 1f))
                // +3s chip floating between the banks.
                val chipT = seg(p, 0.28f, 0.55f)
                if (chipT > 0.01f) {
                    panel(
                        st, 180f, 62f, 82f * pop(chipT), 42f * pop(chipT), 21f,
                        MidnightArena.Lime.copy(alpha = 0.16f),
                        strokeColor = MidnightArena.Lime.copy(alpha = 0.7f),
                    )
                    txt(m, st, "+3s", 180f, 62f, 30f * pop(chipT), MidnightArena.Lime, alpha = easeOut(chipT))
                }
                dottedLine(st, 136f, 98f, 164f, 82f, MidnightArena.Lime, alpha = easeOut(chipT), count = 4)
            }
            BoltDisc(lay, 102f, 56f, 58f)
            RivalAt(lay, 258f, 56f, 62f, mood = if (p > 0.82f) RivalMood.BEATEN else RivalMood.FIERCE)
            // Rival dims as their bank hits zero.
            Box(
                modifier = Modifier
                    .place(lay, 258f, 56f, 62f, alpha = 0.5f * easeOut(seg(p, 0.82f, 1f)))
                    .clip(CircleShape)
                    .background(Color.Black),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Fastest Finger — One question / First right scores / Wrong locks you
// ---------------------------------------------------------------------------

private fun DrawScope.questionCard(
    m: TextMeasurer,
    st: Stage,
    text: String,
    p: Float,
    accent: Color = MidnightArena.Lime,
) {
    val appear = pop(seg(p, 0f, 0.35f))
    panel(
        st, 180f, 50f, 262f * appear, 66f * appear, 24f, MidnightArena.Elevated,
        strokeColor = accent.copy(alpha = 0.55f), strokeWidth = 2.5f,
    )
    popEquation(m, st, text, 180f, 50f, 46f, MidnightArena.Text, seg(p, 0.05f, 0.5f), accentChars = setOf('+', '?'))
}

@Composable
private fun FastestScene(step: Int, p: Float, m: TextMeasurer, lay: Layout) {
    when (step) {
        0 -> {
            val bob = sin(p * 2.0 * PI).toFloat() * 4f
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                questionCard(m, st, "36 + 27 = ?", p)
                dottedLine(st, 104f, 158f, 140f, 92f, MidnightArena.Lime, alpha = easeOut(seg(p, 0.25f, 0.6f)))
                dottedLine(st, 256f, 158f, 220f, 92f, RivalCyan, alpha = easeOut(seg(p, 0.25f, 0.6f)))
                hand(st, 128f, 148f + bob, 44f, SkinYou, MidnightArena.Violet, flip = 1f, alpha = easeOut(seg(p, 0.15f, 0.45f)))
                hand(st, 232f, 148f - bob, 44f, SkinRival, Color(0xFF0E7490), flip = -1f, alpha = easeOut(seg(p, 0.15f, 0.45f)))
                tapRing(st, 128f, 148f + bob, 0.55f + 0.45f * sin(p * 4.0 * PI).toFloat(), hold = true)
                tapRing(st, 232f, 148f - bob, 0.55f - 0.45f * sin(p * 4.0 * PI).toFloat(), color = RivalCyan, hold = true)
            }
            BoltDisc(lay, 74f, 196f, 62f)
            RivalAt(lay, 286f, 196f, 66f, mood = RivalMood.FIERCE)
            GlyphAt(lay, GlyphKind.BOLT, 180f, 128f, 42f, tint = MidnightArena.Lime, scale = 0.6f + 0.4f * pop(seg(p, 0.3f, 0.65f)))
        }
        1 -> {
            val yourT = easeOut(seg(p, 0.10f, 0.50f))
            val rivalT = easeOut(seg(p, 0.10f, 0.85f))
            val yourHand = lerpF(112f, 166f, yourT) to lerpF(206f, 88f, yourT)
            val rivalHand = lerpF(252f, 230f, rivalT) to lerpF(206f, 142f, rivalT)
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                // Question flips to the answer the moment your tap lands.
                if (p < 0.5f) {
                    questionCard(m, st, "36 + 27 = ?", p)
                } else {
                    questionCard(m, st, "36 + 27 = 63", 1f)
                }
                badgeTick(st, 318f, 50f, 16f, seg(p, 0.52f, 0.72f))
                // Rival hand still travelling, motion lines behind it.
                speedLines(st, rivalHand.first + 26f, rivalHand.second + 34f, 26f, RivalCyan, alpha = 0.35f, flip = 1f)
                hand(st, rivalHand.first, rivalHand.second, 44f, SkinRival, Color(0xFF0E7490), flip = -1f, alpha = 0.8f)
                // Your hand wins the race to the card.
                speedLines(st, yourHand.first - 26f, yourHand.second + 40f, 38f * yourT, MidnightArena.Lime, alpha = 0.55f)
                hand(st, yourHand.first, yourHand.second, 46f, SkinYou, MidnightArena.Violet, flip = 1f)
                tapRing(st, 172f, 86f, seg(p, 0.48f, 0.85f), hold = true)
                burst(st, 180f, 84f, 58f, seg(p, 0.55f, 0.95f))
                // Points land on your side.
                val ptsT = seg(p, 0.58f, 0.88f)
                if (ptsT > 0.01f) {
                    panel(
                        st, 82f, 122f, 96f * pop(ptsT), 44f * pop(ptsT), 22f,
                        MidnightArena.Lime.copy(alpha = 0.18f),
                        strokeColor = MidnightArena.Lime.copy(alpha = 0.75f),
                    )
                    txt(m, st, "+100", 82f, 122f, 34f * pop(ptsT), MidnightArena.Lime, alpha = easeOut(ptsT))
                }
            }
            BoltDisc(lay, 66f, 202f, 56f)
            RivalAt(lay, 294f, 202f, 60f, mood = if (p > 0.6f) RivalMood.BEATEN else RivalMood.FIERCE)
        }
        else -> {
            val rivalT = easeOut(seg(p, 0.30f, 0.78f))
            val rivalHand = lerpF(252f, 228f, rivalT) to lerpF(206f, 88f, rivalT)
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                questionCard(m, st, "36 + 27 = 61", p, accent = MidnightArena.Rose)
                badgeCross(st, 318f, 50f, 16f, seg(p, 0.38f, 0.6f))
                // Your hand drops away, locked out.
                val dropT = easeInOut(seg(p, 0.35f, 0.7f))
                hand(
                    st, lerpF(128f, 118f, dropT), lerpF(160f, 196f, dropT),
                    42f, SkinYou, MidnightArena.Violet, flip = 1f, alpha = 1f - 0.45f * dropT,
                )
                // Barrier bars slam across your side.
                val barT = seg(p, 0.45f, 0.75f)
                if (barT > 0.01f) {
                    for (i in 0 until 3) {
                        val y = 128f + i * 30f
                        lineU(
                            st, 34f, y + 14f, lerpF(34f, 168f, easeOut(barT)), y - 14f,
                            MidnightArena.Rose, width = 7f, alpha = 0.85f,
                        )
                    }
                }
                // Rival is still in and reaching for the card.
                dottedLine(st, 246f, 150f, 224f, 94f, RivalCyan, alpha = easeOut(seg(p, 0.3f, 0.6f)))
                hand(st, rivalHand.first, rivalHand.second, 44f, SkinRival, Color(0xFF0E7490), flip = -1f)
                tapRing(st, 222f, 86f, seg(p, 0.76f, 1f), color = RivalCyan, hold = true)
            }
            BoltDisc(lay, 66f, 206f, 54f, alpha = 1f - 0.45f * easeOut(seg(p, 0.4f, 0.7f)))
            RivalAt(lay, 294f, 202f, 60f, mood = if (p > 0.75f) RivalMood.HAPPY else RivalMood.FIERCE)
            // The lock itself, big over your side.
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                disc(st, 100f, 140f, 34f * pop(seg(p, 0.5f, 0.8f)), MidnightArena.Card)
                ring(st, 100f, 140f, 34f * pop(seg(p, 0.5f, 0.8f)), MidnightArena.Rose, width = 3f, alpha = easeOut(seg(p, 0.5f, 0.8f)))
            }
            GlyphAt(
                lay, GlyphKind.LOCK, 100f, 140f, 46f, tint = MidnightArena.Rose,
                alpha = easeOut(seg(p, 0.52f, 0.82f)),
                scale = 0.5f + 0.5f * pop(seg(p, 0.52f, 0.82f)),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Flash Anzan — Watch numbers / Add in head / Type total
// ---------------------------------------------------------------------------

@Composable
private fun AnzanScene(step: Int, p: Float, m: TextMeasurer, lay: Layout) {
    val numbers = listOf(7, 4, 9)
    when (step) {
        0 -> {
            val idx = min(2, (p * 3f).toInt())
            val local = (p * 3f - idx).coerceIn(0f, 1f)
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                // Watching eye.
                val eyeT = easeOut(seg(p, 0f, 0.2f))
                val eye = Path().apply {
                    moveTo(st.x(180f - 40f * eyeT), st.y(40f))
                    quadraticTo(st.x(180f), st.y(40f - 30f * eyeT), st.x(180f + 40f * eyeT), st.y(40f))
                    quadraticTo(st.x(180f), st.y(40f + 30f * eyeT), st.x(180f - 40f * eyeT), st.y(40f))
                    close()
                }
                drawPath(eye, MidnightArena.Elevated)
                drawPath(eye, MidnightArena.Cyan.copy(alpha = 0.8f), style = Stroke(width = st.r(3f)))
                disc(st, 180f, 40f, 13f * eyeT, MidnightArena.Cyan)
                disc(st, 180f, 40f, 6f * eyeT, MidnightArena.Bg)
                disc(st, 175f, 35f, 2.6f * eyeT, Color.White)
                // Flash ring filling as the sequence runs.
                clockRing(st, 180f, 130f, 58f, p, MidnightArena.Cyan, width = 6f)
                // The flashing number: pops in, holds, next one replaces it.
                val inT = seg(local, 0f, 0.32f)
                val fade = if (idx < 2) 1f - easeOut(seg(local, 0.82f, 1f)) else 1f
                val scale = 0.55f + 0.45f * pop(inT)
                burst(st, 180f, 130f, 66f, inT, color = MidnightArena.Cyan, count = 8)
                txt(
                    m, st, numbers[idx].toString(), 180f, 130f,
                    104f * scale, MidnightArena.Text, alpha = fade * easeOut(inT),
                )
                // Trail of numbers seen so far — the full sequence at p = 1.
                numbers.forEachIndexed { i, n ->
                    val cx = 116f + i * 64f
                    val seenT = seg(p, i / 3f + 0.04f, i / 3f + 0.22f)
                    panel(
                        st, cx, 216f, 52f, 40f, 14f,
                        if (seenT > 0.5f) MidnightArena.Cyan.copy(alpha = 0.20f) else MidnightArena.Elevated,
                        strokeColor = if (seenT > 0.05f) MidnightArena.Cyan.copy(alpha = 0.8f) else MidnightArena.Border,
                        strokeWidth = 2f,
                    )
                    if (seenT > 0.01f) {
                        txt(m, st, n.toString(), cx, 216f, 32f * (0.6f + 0.4f * pop(seenT)), MidnightArena.Text, alpha = easeOut(seenT))
                    } else {
                        txt(m, st, "?", cx, 216f, 26f, MidnightArena.Faint)
                    }
                    if (i < 2) {
                        txt(m, st, "+", cx + 32f, 216f, 26f, MidnightArena.Muted, alpha = easeOut(seg(p, (i + 1) / 3f, (i + 1) / 3f + 0.15f)))
                    }
                }
            }
        }
        1 -> {
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                // The sequence to add.
                panel(
                    st, 180f, 42f, 248f, 54f, 27f, MidnightArena.Elevated,
                    strokeColor = MidnightArena.Cyan.copy(alpha = 0.55f), strokeWidth = 2.5f,
                )
                popEquation(m, st, "7 + 4 + 9", 180f, 42f, 42f, MidnightArena.Text, seg(p, 0f, 0.35f), accentChars = setOf('+'), accentColor = MidnightArena.Cyan)
                // Head, thinking.
                val headT = pop(seg(p, 0.05f, 0.35f))
                if (headT > 0.01f) {
                    disc(st, 80f, 186f, 38f * headT, SkinYou)
                    drawArc(
                        color = Color(0xFF2A211C),
                        startAngle = 180f, sweepAngle = 180f, useCenter = true,
                        topLeft = st.o(80f - 38f * headT, 186f - 42f * headT),
                        size = Size(st.r(76f * headT), st.r(62f * headT)),
                    )
                    disc(st, 94f, 182f, 4f, Color(0xFF1A120C))
                    val smile = Path().apply {
                        moveTo(st.x(88f), st.y(202f))
                        quadraticTo(st.x(98f), st.y(210f), st.x(108f), st.y(200f))
                    }
                    drawPath(smile, Color(0xFF7C3F2C), style = Stroke(width = st.r(3.5f), cap = StrokeCap.Round))
                    // Thought bubbles rising to the big bubble.
                    disc(st, 126f, 158f, 7f, MidnightArena.Elevated, alpha = easeOut(seg(p, 0.2f, 0.4f)))
                    disc(st, 142f, 140f, 11f, MidnightArena.Elevated, alpha = easeOut(seg(p, 0.28f, 0.48f)))
                }
                // Running total inside the thought bubble.
                val bubbleT = pop(seg(p, 0.25f, 0.55f))
                if (bubbleT > 0.01f) {
                    panel(
                        st, 232f, 148f, 196f * bubbleT, 108f * bubbleT, 40f,
                        MidnightArena.Elevated,
                        strokeColor = MidnightArena.Cyan.copy(alpha = 0.6f), strokeWidth = 2.5f,
                    )
                    val stageIdx = when {
                        p < 0.42f -> 0
                        p < 0.72f -> 1
                        else -> 2
                    }
                    val stageStart = listOf(0.30f, 0.42f, 0.72f)[stageIdx]
                    val stageT = seg(p, stageStart, stageStart + 0.18f)
                    val line = listOf("7", "7 + 4 = 11", "11 + 9 = 20")[stageIdx]
                    txt(
                        m, st, line, 232f, 148f,
                        (if (stageIdx == 0) 64f else 38f) * (0.65f + 0.35f * pop(stageT)),
                        if (stageIdx == 2) MidnightArena.Lime else MidnightArena.Text,
                        alpha = easeOut(stageT),
                    )
                    badgeTick(st, 316f, 104f, 15f, seg(p, 0.84f, 1f))
                }
            }
        }
        else -> {
            val script = TapScript("20", listOf(0.18f, 0.52f), span = 0.28f)
            val geom = KeypadGeom(cx = 180f, top = 112f, keyW = 58f, keyH = 28f, gapY = 5f)
            Canvas(Modifier.fillMaxSize()) {
                val st = Stage(size.width, size.height)
                panel(
                    st, 132f, 34f, 176f, 46f, 23f, MidnightArena.Elevated,
                    strokeColor = MidnightArena.Cyan.copy(alpha = 0.5f), strokeWidth = 2f,
                )
                popEquation(m, st, "7 + 4 + 9", 132f, 34f, 32f, MidnightArena.Text, seg(p, 0f, 0.3f), accentChars = setOf('+'), accentColor = MidnightArena.Cyan)
                answerSlots(m, st, 276f, 34f, "20", script.fills(p), slotW = 40f, slotH = 42f)
                keypad(m, st, geom, script.heat(p))
                script.digits.forEachIndexed { i, ch ->
                    val (kx, ky) = geom.center(ch)
                    tapRing(st, kx, ky, script.t(p, i), hold = i == script.digits.lastIndex)
                }
                val (fx, fy) = fingerPos(
                    p,
                    listOf(0f, 0.26f, 0.60f, 1f),
                    listOf(180f to 254f, geom.center('2'), geom.center('0'), geom.center('0')),
                )
                finger(st, fx, fy, SkinYou, alpha = easeOut(seg(p, 0f, 0.12f)))
                badgeTick(st, 322f, 84f, 16f, seg(p, 0.82f, 1f))
                burst(st, 276f, 34f, 44f, seg(p, 0.85f, 1f))
            }
        }
    }
}
