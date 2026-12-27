package com.imkks.pidangal.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pi Dangal visual-redesign graphics: rival characters, game motifs and
 * glyphs, all drawn in Compose Canvas (text-only assets, no binaries).
 *
 * Craft rules: the character / motif art is the one bright moment on a
 * screen; everything around it (rings, backdrops, chrome) stays quiet.
 * Flat color, no glow, no hue gradients. Gold stays reserved for Pies
 * (coin / trophy / earned medallion only).
 */

// ---------------------------------------------------------------------------
// Shared drawing helpers
// ---------------------------------------------------------------------------

/**
 * Unit-square art space centred inside the canvas: coordinates are
 * fractions of the smaller dimension, so art keeps its proportions at
 * any size. [x]/[y] map a fraction to pixels, [r] scales a length.
 */
private class Art(width: Float, height: Float) {
    val s: Float = min(width, height)
    private val ox: Float = (width - s) / 2f
    private val oy: Float = (height - s) / 2f
    fun x(f: Float): Float = ox + s * f
    fun y(f: Float): Float = oy + s * f
    fun o(xf: Float, yf: Float): Offset = Offset(x(xf), y(yf))
    fun r(f: Float): Float = s * f
}

private fun DrawScope.art(): Art = Art(size.width, size.height)

private fun shade(color: Color, amount: Float): Color =
    if (amount >= 0f) lerp(color, Color.White, amount) else lerp(color, Color.Black, -amount)

private fun starPath(center: Offset, outer: Float, inner: Float, points: Int = 5): Path {
    val path = Path()
    val total = points * 2
    for (i in 0 until total) {
        val radius = if (i % 2 == 0) outer else inner
        val angle = -PI / 2 + i * PI / points
        val px = center.x + (radius * cos(angle)).toFloat()
        val py = center.y + (radius * sin(angle)).toFloat()
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    path.close()
    return path
}

private fun boltPath(a: Art, cx: Float, cy: Float, w: Float, h: Float): Path = Path().apply {
    moveTo(a.x(cx + w * 0.18f), a.y(cy - h * 0.50f))
    lineTo(a.x(cx - w * 0.42f), a.y(cy + h * 0.08f))
    lineTo(a.x(cx - w * 0.02f), a.y(cy + h * 0.08f))
    lineTo(a.x(cx - w * 0.18f), a.y(cy + h * 0.50f))
    lineTo(a.x(cx + w * 0.42f), a.y(cy - h * 0.10f))
    lineTo(a.x(cx + w * 0.02f), a.y(cy - h * 0.10f))
    close()
}

private fun flamePath(a: Art, cx: Float, cy: Float, w: Float, h: Float): Path {
    val top = cy - h / 2f
    val bottom = cy + h / 2f
    return Path().apply {
        moveTo(a.x(cx + w * 0.06f), a.y(top))
        cubicTo(
            a.x(cx + w * 0.10f), a.y(cy - h * 0.18f),
            a.x(cx + w * 0.48f), a.y(cy - h * 0.02f),
            a.x(cx + w * 0.44f), a.y(cy + h * 0.22f),
        )
        cubicTo(
            a.x(cx + w * 0.40f), a.y(bottom - h * 0.06f),
            a.x(cx + w * 0.22f), a.y(bottom),
            a.x(cx), a.y(bottom),
        )
        cubicTo(
            a.x(cx - w * 0.24f), a.y(bottom),
            a.x(cx - w * 0.42f), a.y(bottom - h * 0.08f),
            a.x(cx - w * 0.42f), a.y(cy + h * 0.18f),
        )
        cubicTo(
            a.x(cx - w * 0.42f), a.y(cy - h * 0.04f),
            a.x(cx - w * 0.20f), a.y(cy - h * 0.12f),
            a.x(cx - w * 0.12f), a.y(cy - h * 0.28f),
        )
        cubicTo(
            a.x(cx - w * 0.06f), a.y(cy - h * 0.16f),
            a.x(cx - w * 0.01f), a.y(cy - h * 0.10f),
            a.x(cx + w * 0.06f), a.y(top),
        )
        close()
    }
}

private fun DrawScope.drawFlame(
    a: Art,
    cx: Float,
    cy: Float,
    w: Float,
    h: Float,
    color: Color,
    core: Color = Color.White.copy(alpha = 0.85f),
) {
    drawPath(flamePath(a, cx, cy, w, h), color)
    drawPath(flamePath(a, cx, cy + h * 0.20f, w * 0.48f, h * 0.52f), core)
}

private fun DrawScope.drawCenteredText(
    measurer: TextMeasurer,
    text: String,
    center: Offset,
    fontSizePx: Float,
    color: Color,
    weight: FontWeight = FontWeight.Bold,
) {
    val style = TextStyle(
        fontFamily = BarlowCondensed,
        fontWeight = weight,
        fontSize = fontSizePx.toSp(),
        color = color,
    )
    val measured = measurer.measure(text, style)
    drawText(
        textMeasurer = measurer,
        text = text,
        topLeft = Offset(
            center.x - measured.size.width / 2f,
            center.y - measured.size.height / 2f,
        ),
        style = style,
    )
}

private fun DrawScope.line(
    a: Art,
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    color: Color,
    width: Float,
) {
    drawLine(color, a.o(x1, y1), a.o(x2, y2), strokeWidth = a.r(width), cap = StrokeCap.Round)
}

// ---------------------------------------------------------------------------
// Rival characters
// ---------------------------------------------------------------------------

enum class RivalMood { NEUTRAL, HAPPY, BEATEN, FIERCE }

private enum class Accessory { CAP, HEADBAND, MANE, BUZZ, SWEPT, TURBAN, MASK, CROWN }

private data class RivalSpec(
    val skin: Color,
    val hair: Color,
    val kit: Color,
    val trim: Color,
    /** Head centre Y and head radii, in unit space. */
    val headCy: Float,
    val headRx: Float,
    val headRy: Float,
    /** Half-width of the shoulders; grows with tier = bigger presence. */
    val shoulder: Float,
    val shoulderY: Float,
    val accessory: Accessory,
    val beard: Boolean = false,
    val mustache: Boolean = false,
    val freckles: Boolean = false,
    val blush: Boolean = false,
    val cape: Boolean = false,
    val rays: Int = 0,
)

private val RivalSpecs: List<RivalSpec> = listOf(
    // 1 Chotu — small, cute, backwards cap, narrow shoulders.
    RivalSpec(
        skin = Color(0xFFF2C49B), hair = Color(0xFF2A211C),
        kit = Color(0xFF475569), trim = Color(0xFFCBD5E1),
        headCy = 0.47f, headRx = 0.205f, headRy = 0.215f,
        shoulder = 0.27f, shoulderY = 0.76f,
        accessory = Accessory.CAP, freckles = true, blush = true,
    ),
    // 2 Munna — headband with knot tails, spiky hair.
    RivalSpec(
        skin = Color(0xFFE8B07E), hair = Color(0xFF1C1712),
        kit = Color(0xFF0E7490), trim = Color(0xFF67E8F9),
        headCy = 0.45f, headRx = 0.195f, headRy = 0.215f,
        shoulder = 0.31f, shoulderY = 0.74f,
        accessory = Accessory.HEADBAND, blush = true,
    ),
    // 3 Sheru — lion mane of hair, stubble beard.
    RivalSpec(
        skin = Color(0xFFD99A5B), hair = Color(0xFF7C2D12),
        kit = Color(0xFF115E59), trim = Color(0xFFFB923C),
        headCy = 0.45f, headRx = 0.19f, headRy = 0.21f,
        shoulder = 0.34f, shoulderY = 0.73f,
        accessory = Accessory.MANE, beard = true,
    ),
    // 4 Bheem — wrestler: buzz cut, thick neck, widest shoulders so far.
    RivalSpec(
        skin = Color(0xFFC97E45), hair = Color(0xFF17120E),
        kit = Color(0xFF3730A3), trim = Color(0xFFF4F6FF),
        headCy = 0.43f, headRx = 0.185f, headRy = 0.205f,
        shoulder = 0.40f, shoulderY = 0.70f,
        accessory = Accessory.BUZZ, beard = true,
    ),
    // 5 Arjun — archer: swept hair, diagonal quiver strap, calm focus.
    RivalSpec(
        skin = Color(0xFFE3A96F), hair = Color(0xFF241A12),
        kit = Color(0xFF365314), trim = MidnightArena.Lime,
        headCy = 0.44f, headRx = 0.18f, headRy = 0.215f,
        shoulder = 0.36f, shoulderY = 0.72f,
        accessory = Accessory.SWEPT, rays = 12,
    ),
    // 6 Vikram — saffron turban wrap with jewel, proud mustache.
    RivalSpec(
        skin = Color(0xFFB96F38), hair = Color(0xFF1A130D),
        kit = Color(0xFF7F1D2D), trim = Color(0xFFFDE68A),
        headCy = 0.46f, headRx = 0.185f, headRy = 0.21f,
        shoulder = 0.39f, shoulderY = 0.73f,
        accessory = Accessory.TURBAN, mustache = true, rays = 12,
    ),
    // 7 Sultan — ornate eye mask, high collar, cape.
    RivalSpec(
        skin = Color(0xFFD18A52), hair = Color(0xFF120E14),
        kit = Color(0xFF4C1D5F), trim = MidnightArena.Rose,
        headCy = 0.44f, headRx = 0.18f, headRy = 0.215f,
        shoulder = 0.41f, shoulderY = 0.72f,
        accessory = Accessory.MASK, beard = true, cape = true, rays = 16,
    ),
    // 8 Goated — crown, curved horns, cape, full sunburst, biggest frame.
    RivalSpec(
        skin = Color(0xFF9A5A30), hair = Color(0xFF0E0B10),
        kit = Color(0xFF1B1E36), trim = Color(0xFFE879F9),
        headCy = 0.45f, headRx = 0.185f, headRy = 0.215f,
        shoulder = 0.46f, shoulderY = 0.71f,
        accessory = Accessory.CROWN, beard = true, cape = true, rays = 20,
    ),
)

/**
 * The rival you are up against: a designed character bust (head, kit,
 * accessory, backdrop ring in their colour), not a bot badge. Tiers
 * 1..8 escalate from Chotu (small, cap) to Goated (crown, horns, cape).
 * [locked] renders a dark silhouette with a lock.
 */
@Composable
fun RivalAvatar(
    tier: Int,
    modifier: Modifier = Modifier,
    mood: RivalMood = RivalMood.NEUTRAL,
    locked: Boolean = false,
) {
    val identity = botTier(tier)
    Canvas(
        modifier = modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 64.dp)
            .semantics {
                contentDescription =
                    if (locked) "Rival ${identity.name}, locked" else "Rival ${identity.name}"
            },
    ) {
        drawRival(identity.tier, mood, locked)
    }
}

private fun DrawScope.drawRival(tier: Int, mood: RivalMood, locked: Boolean) {
    val a = art()
    val spec = RivalSpecs[tier - 1]
    val hue = botTier(tier).hue
    val silhouette = Color(0xFF23263F)
    val skin = if (locked) silhouette else spec.skin
    val hair = if (locked) silhouette else spec.hair
    val kit = if (locked) silhouette else spec.kit
    val trim = if (locked) silhouette else spec.trim
    val cx = 0.5f
    val headCy = spec.headCy
    val rx = spec.headRx
    val ry = spec.headRy

    // Backdrop disc + ring in the rival's colour.
    drawCircle(
        color = if (locked) MidnightArena.Elevated else hue.copy(alpha = 0.15f),
        radius = a.r(0.49f),
        center = a.o(cx, 0.5f),
    )
    val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(a.o(0.01f, 0.01f), a.o(0.99f, 0.99f))) }
    clipPath(disc) {
        // Sunburst rays for the top rivals.
        if (spec.rays > 0 && !locked) {
            for (i in 0 until spec.rays) {
                if (i % 2 != 0) continue
                val a0 = i * 2.0 * PI / spec.rays
                val a1 = (i + 1) * 2.0 * PI / spec.rays
                val wedge = Path().apply {
                    moveTo(a.x(cx), a.y(0.5f))
                    lineTo(a.x(cx + 0.52f * cos(a0).toFloat()), a.y(0.5f + 0.52f * sin(a0).toFloat()))
                    lineTo(a.x(cx + 0.52f * cos(a1).toFloat()), a.y(0.5f + 0.52f * sin(a1).toFloat()))
                    close()
                }
                drawPath(wedge, hue.copy(alpha = if (tier == 8) 0.13f else 0.08f))
            }
        }
        // Dangal mat ring under the bust.
        drawArc(
            color = (if (locked) MidnightArena.Faint else hue).copy(alpha = 0.35f),
            startAngle = 15f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = a.o(0.08f, 0.08f),
            size = Size(a.r(0.84f), a.r(0.84f)),
            style = Stroke(width = a.r(0.016f), cap = StrokeCap.Round),
        )

        // Cape behind the shoulders (Sultan, Goated).
        if (spec.cape) {
            val capeColor = if (locked) silhouette else shade(spec.kit, -0.35f)
            val cape = Path().apply {
                moveTo(a.x(cx - rx * 0.9f), a.y(headCy + ry * 0.55f))
                cubicTo(
                    a.x(cx - spec.shoulder - 0.10f), a.y(spec.shoulderY - 0.02f),
                    a.x(cx - spec.shoulder - 0.06f), a.y(0.92f),
                    a.x(cx - spec.shoulder + 0.02f), a.y(1.02f),
                )
                lineTo(a.x(cx + spec.shoulder - 0.02f), a.y(1.02f))
                cubicTo(
                    a.x(cx + spec.shoulder + 0.06f), a.y(0.92f),
                    a.x(cx + spec.shoulder + 0.10f), a.y(spec.shoulderY - 0.02f),
                    a.x(cx + rx * 0.9f), a.y(headCy + ry * 0.55f),
                )
                close()
            }
            drawPath(cape, capeColor)
        }

        // Mane behind the head (Sheru).
        if (spec.accessory == Accessory.MANE) {
            val spikes = 14
            val mane = Path()
            for (i in 0 until spikes * 2) {
                val angle = i * PI / spikes
                val rad = if (i % 2 == 0) rx * 1.62f else rx * 1.30f
                val px = cx + rad * cos(angle).toFloat()
                val py = headCy + rad * 1.08f * sin(angle).toFloat()
                if (i == 0) mane.moveTo(a.x(px), a.y(py)) else mane.lineTo(a.x(px), a.y(py))
            }
            mane.close()
            drawPath(mane, hair)
            drawPath(mane, shade(hair, 0.18f).copy(alpha = 0.55f))
        }

        // Neck.
        val neckW = rx * (0.42f + tier * 0.035f)
        drawRoundRect(
            color = shade(skin, -0.16f),
            topLeft = a.o(cx - neckW, headCy + ry * 0.55f),
            size = Size(a.r(neckW * 2f), a.r(spec.shoulderY - headCy - ry * 0.30f)),
            cornerRadius = CornerRadius(a.r(0.03f), a.r(0.03f)),
        )

        // Shoulders / kit jersey.
        val sy = spec.shoulderY
        val sw = spec.shoulder
        val torso = Path().apply {
            moveTo(a.x(cx - sw), a.y(1.02f))
            cubicTo(
                a.x(cx - sw), a.y(sy + 0.06f),
                a.x(cx - sw * 0.72f), a.y(sy - 0.045f),
                a.x(cx - neckW - 0.035f), a.y(sy - 0.015f),
            )
            lineTo(a.x(cx + neckW + 0.035f), a.y(sy - 0.015f))
            cubicTo(
                a.x(cx + sw * 0.72f), a.y(sy - 0.045f),
                a.x(cx + sw), a.y(sy + 0.06f),
                a.x(cx + sw), a.y(1.02f),
            )
            close()
        }
        drawPath(torso, kit)
        if (!locked) {
            // Kit shading: one quiet darker side, no gradient.
            val shadeSide = Path().apply {
                moveTo(a.x(cx + sw * 0.30f), a.y(sy))
                cubicTo(
                    a.x(cx + sw * 0.78f), a.y(sy - 0.02f),
                    a.x(cx + sw), a.y(sy + 0.06f),
                    a.x(cx + sw), a.y(1.02f),
                )
                lineTo(a.x(cx + sw * 0.30f), a.y(1.02f))
                close()
            }
            drawPath(shadeSide, Color.Black.copy(alpha = 0.16f))
            drawKitDetails(a, tier, cx, sy, sw, neckW, trim, hue)
        }

        // Ears.
        drawCircle(skin, a.r(rx * 0.20f), a.o(cx - rx * 0.99f, headCy + ry * 0.08f))
        drawCircle(skin, a.r(rx * 0.20f), a.o(cx + rx * 0.99f, headCy + ry * 0.08f))

        // Head: rounded cranium tapering to the jaw (jaw narrows by tier).
        val jaw = rx * (0.86f - tier * 0.022f)
        val head = Path().apply {
            moveTo(a.x(cx - rx), a.y(headCy - ry * 0.10f))
            cubicTo(
                a.x(cx - rx), a.y(headCy - ry * 0.95f),
                a.x(cx - rx * 0.45f), a.y(headCy - ry),
                a.x(cx), a.y(headCy - ry),
            )
            cubicTo(
                a.x(cx + rx * 0.45f), a.y(headCy - ry),
                a.x(cx + rx), a.y(headCy - ry * 0.95f),
                a.x(cx + rx), a.y(headCy - ry * 0.10f),
            )
            cubicTo(
                a.x(cx + rx), a.y(headCy + ry * 0.55f),
                a.x(cx + jaw), a.y(headCy + ry * 0.92f),
                a.x(cx), a.y(headCy + ry),
            )
            cubicTo(
                a.x(cx - jaw), a.y(headCy + ry * 0.92f),
                a.x(cx - rx), a.y(headCy + ry * 0.55f),
                a.x(cx - rx), a.y(headCy - ry * 0.10f),
            )
            close()
        }
        drawPath(head, skin)
        if (!locked) {
            // Soft cheek shading on one side.
            val cheek = Path().apply {
                moveTo(a.x(cx + rx * 0.45f), a.y(headCy - ry * 0.85f))
                cubicTo(
                    a.x(cx + rx), a.y(headCy - ry * 0.7f),
                    a.x(cx + rx), a.y(headCy + ry * 0.4f),
                    a.x(cx + jaw * 0.8f), a.y(headCy + ry * 0.9f),
                )
                cubicTo(
                    a.x(cx + rx * 0.55f), a.y(headCy + ry * 0.3f),
                    a.x(cx + rx * 0.5f), a.y(headCy - ry * 0.3f),
                    a.x(cx + rx * 0.45f), a.y(headCy - ry * 0.85f),
                )
                close()
            }
            drawPath(cheek, Color.Black.copy(alpha = 0.07f))
        }

        drawAccessory(a, spec, tier, cx, headCy, rx, ry, hair, trim, hue, locked)
        if (!locked) drawFace(a, spec, tier, mood, cx, headCy, rx, ry)
    }
    drawCircle(
        color = (if (locked) MidnightArena.Faint else hue).copy(alpha = 0.55f),
        radius = a.r(0.485f),
        center = a.o(cx, 0.5f),
        style = Stroke(width = a.r(0.018f)),
    )
    if (locked) {
        // Lock badge over the silhouette's chest.
        drawCircle(MidnightArena.Card, a.r(0.115f), a.o(cx, 0.72f))
        drawCircle(
            MidnightArena.Faint.copy(alpha = 0.6f), a.r(0.115f), a.o(cx, 0.72f),
            style = Stroke(width = a.r(0.012f)),
        )
        drawGlyphArt(GlyphKind.LOCK, Art(a.r(0.16f), a.r(0.16f)), MidnightArena.Muted, a.o(cx - 0.08f, 0.64f))
    }
}

private fun DrawScope.drawKitDetails(
    a: Art,
    tier: Int,
    cx: Float,
    sy: Float,
    sw: Float,
    neckW: Float,
    trim: Color,
    hue: Color,
) {
    // Collar V.
    val collar = Path().apply {
        moveTo(a.x(cx - neckW - 0.035f), a.y(sy - 0.015f))
        lineTo(a.x(cx), a.y(sy + 0.085f))
        lineTo(a.x(cx + neckW + 0.035f), a.y(sy - 0.015f))
        lineTo(a.x(cx + neckW + 0.075f), a.y(sy - 0.015f))
        lineTo(a.x(cx), a.y(sy + 0.125f))
        lineTo(a.x(cx - neckW - 0.075f), a.y(sy - 0.015f))
        close()
    }
    drawPath(collar, trim)
    when (tier) {
        1 -> { // Two kit stripes.
            line(a, cx - sw * 0.85f, sy + 0.16f, cx + sw * 0.85f, sy + 0.16f, trim.copy(alpha = 0.8f), 0.028f)
            line(a, cx - sw * 0.85f, sy + 0.215f, cx + sw * 0.85f, sy + 0.215f, trim.copy(alpha = 0.45f), 0.028f)
        }
        2 -> { // Centre bolt emblem.
            drawPath(boltPath(a, cx, sy + 0.19f, 0.11f, 0.17f), trim)
        }
        3 -> { // Claw slashes.
            for (i in -1..1) {
                line(
                    a, cx + i * 0.075f - 0.03f, sy + 0.11f,
                    cx + i * 0.075f + 0.035f, sy + 0.25f, trim, 0.026f,
                )
            }
        }
        4 -> { // Wrestler chest band + medallion dot.
            drawRect(trim.copy(alpha = 0.9f), a.o(cx - sw, sy + 0.13f), Size(a.r(sw * 2f), a.r(0.055f)))
            drawCircle(hue, a.r(0.032f), a.o(cx, sy + 0.235f))
            drawCircle(Color.White.copy(alpha = 0.85f), a.r(0.013f), a.o(cx, sy + 0.235f))
        }
        5 -> { // Diagonal quiver strap + arrow fletching over the shoulder.
            val strap = Path().apply {
                moveTo(a.x(cx - sw * 0.72f), a.y(sy + 0.02f))
                lineTo(a.x(cx + sw * 0.55f), a.y(1.0f))
                lineTo(a.x(cx + sw * 0.80f), a.y(1.0f))
                lineTo(a.x(cx - sw * 0.42f), a.y(sy - 0.01f))
                close()
            }
            drawPath(strap, Color(0xFF78350F))
            line(a, cx + sw * 0.62f, sy - 0.10f, cx + sw * 0.80f, sy + 0.06f, Color(0xFFD6C7A8), 0.016f)
            val fletch = Path().apply {
                moveTo(a.x(cx + sw * 0.62f), a.y(sy - 0.115f))
                lineTo(a.x(cx + sw * 0.50f), a.y(sy - 0.045f))
                lineTo(a.x(cx + sw * 0.68f), a.y(sy - 0.03f))
                close()
            }
            drawPath(fletch, trim)
        }
        6 -> { // Royal sash + jewel brooch.
            val sash = Path().apply {
                moveTo(a.x(cx + sw * 0.75f), a.y(sy))
                lineTo(a.x(cx - sw * 0.45f), a.y(1.0f))
                lineTo(a.x(cx - sw * 0.72f), a.y(1.0f))
                lineTo(a.x(cx + sw * 0.42f), a.y(sy - 0.02f))
                close()
            }
            drawPath(sash, trim.copy(alpha = 0.9f))
            drawCircle(MidnightArena.Cyan, a.r(0.030f), a.o(cx + sw * 0.30f, sy + 0.10f))
            drawCircle(Color.White.copy(alpha = 0.9f), a.r(0.011f), a.o(cx + sw * 0.30f - 0.008f, sy + 0.092f))
        }
        7 -> { // Buttoned coat + rose emblem.
            line(a, cx, sy + 0.12f, cx, 1.0f, trim.copy(alpha = 0.7f), 0.014f)
            for (i in 0..2) {
                drawCircle(trim, a.r(0.016f), a.o(cx - 0.045f, sy + 0.17f + i * 0.075f))
                drawCircle(trim, a.r(0.016f), a.o(cx + 0.045f, sy + 0.17f + i * 0.075f))
            }
        }
        8 -> { // Fuchsia chest star + trim piping.
            drawPath(starPath(a.o(cx, sy + 0.20f), a.r(0.065f), a.r(0.028f)), trim)
            line(a, cx - sw * 0.9f, sy + 0.09f, cx - neckW - 0.06f, sy + 0.02f, trim.copy(alpha = 0.8f), 0.018f)
            line(a, cx + sw * 0.9f, sy + 0.09f, cx + neckW + 0.06f, sy + 0.02f, trim.copy(alpha = 0.8f), 0.018f)
        }
    }
}

private fun DrawScope.drawAccessory(
    a: Art,
    spec: RivalSpec,
    tier: Int,
    cx: Float,
    headCy: Float,
    rx: Float,
    ry: Float,
    hair: Color,
    trim: Color,
    hue: Color,
    locked: Boolean,
) {
    val top = headCy - ry
    when (spec.accessory) {
        Accessory.CAP -> {
            // Hair tuft under the cap.
            drawArc(hair, 180f, 180f, true, a.o(cx - rx * 0.98f, top - 0.01f), Size(a.r(rx * 1.96f), a.r(ry * 0.85f)))
            // Backwards cap: dome + brim behind + button + strap.
            val capColor = if (locked) hair else hue
            val dome = Path().apply {
                moveTo(a.x(cx - rx * 1.02f), a.y(headCy - ry * 0.42f))
                cubicTo(
                    a.x(cx - rx * 1.02f), a.y(top - ry * 0.28f),
                    a.x(cx - rx * 0.4f), a.y(top - ry * 0.42f),
                    a.x(cx), a.y(top - ry * 0.42f),
                )
                cubicTo(
                    a.x(cx + rx * 0.4f), a.y(top - ry * 0.42f),
                    a.x(cx + rx * 1.02f), a.y(top - ry * 0.28f),
                    a.x(cx + rx * 1.02f), a.y(headCy - ry * 0.42f),
                )
                cubicTo(
                    a.x(cx + rx * 0.5f), a.y(headCy - ry * 0.58f),
                    a.x(cx - rx * 0.5f), a.y(headCy - ry * 0.58f),
                    a.x(cx - rx * 1.02f), a.y(headCy - ry * 0.42f),
                )
                close()
            }
            drawPath(dome, capColor)
            // Brim sticking out at the back (left).
            val brim = Path().apply {
                moveTo(a.x(cx - rx * 0.95f), a.y(headCy - ry * 0.50f))
                cubicTo(
                    a.x(cx - rx * 1.65f), a.y(headCy - ry * 0.62f),
                    a.x(cx - rx * 1.72f), a.y(headCy - ry * 0.30f),
                    a.x(cx - rx * 1.05f), a.y(headCy - ry * 0.28f),
                )
                close()
            }
            drawPath(brim, shade(capColor, -0.22f))
            if (!locked) {
                drawCircle(trim, a.r(0.022f), a.o(cx, top - ry * 0.40f))
                line(a, cx, top - ry * 0.40f, cx - rx * 0.55f, headCy - ry * 0.52f, shade(capColor, -0.25f), 0.014f)
                line(a, cx, top - ry * 0.40f, cx + rx * 0.55f, headCy - ry * 0.52f, shade(capColor, -0.25f), 0.014f)
                // Strap opening showing the tuft.
                drawArc(
                    hair, 200f, 140f, true,
                    a.o(cx - rx * 0.55f, headCy - ry * 0.78f),
                    Size(a.r(rx * 1.1f), a.r(ry * 0.55f)),
                )
            }
        }
        Accessory.HEADBAND -> {
            // Spiky hair above the band.
            val spikes = Path().apply {
                moveTo(a.x(cx - rx * 0.98f), a.y(headCy - ry * 0.38f))
                val pts = listOf(
                    -0.92f to -0.78f, -0.62f to -0.62f, -0.45f to -1.02f,
                    -0.15f to -0.72f, 0.05f to -1.10f, 0.32f to -0.74f,
                    0.58f to -1.0f, 0.78f to -0.66f, 0.98f to -0.80f,
                )
                for ((px, py) in pts) lineTo(a.x(cx + rx * px), a.y(headCy + ry * py))
                lineTo(a.x(cx + rx * 0.98f), a.y(headCy - ry * 0.38f))
                cubicTo(
                    a.x(cx + rx * 0.4f), a.y(headCy - ry * 0.55f),
                    a.x(cx - rx * 0.4f), a.y(headCy - ry * 0.55f),
                    a.x(cx - rx * 0.98f), a.y(headCy - ry * 0.38f),
                )
                close()
            }
            drawPath(spikes, hair)
            // Band + knot tails.
            val bandColor = if (locked) hair else hue
            val band = Path().apply {
                moveTo(a.x(cx - rx * 1.0f), a.y(headCy - ry * 0.46f))
                cubicTo(
                    a.x(cx - rx * 0.4f), a.y(headCy - ry * 0.62f),
                    a.x(cx + rx * 0.4f), a.y(headCy - ry * 0.62f),
                    a.x(cx + rx * 1.0f), a.y(headCy - ry * 0.46f),
                )
                lineTo(a.x(cx + rx * 0.98f), a.y(headCy - ry * 0.24f))
                cubicTo(
                    a.x(cx + rx * 0.4f), a.y(headCy - ry * 0.40f),
                    a.x(cx - rx * 0.4f), a.y(headCy - ry * 0.40f),
                    a.x(cx - rx * 0.98f), a.y(headCy - ry * 0.24f),
                )
                close()
            }
            drawPath(band, bandColor)
            if (!locked) {
                drawCircle(Color.White.copy(alpha = 0.9f), a.r(0.020f), a.o(cx, headCy - ry * 0.44f))
                val tail1 = Path().apply {
                    moveTo(a.x(cx + rx * 0.95f), a.y(headCy - ry * 0.40f))
                    cubicTo(
                        a.x(cx + rx * 1.45f), a.y(headCy - ry * 0.25f),
                        a.x(cx + rx * 1.35f), a.y(headCy + ry * 0.25f),
                        a.x(cx + rx * 1.12f), a.y(headCy + ry * 0.38f),
                    )
                    cubicTo(
                        a.x(cx + rx * 1.05f), a.y(headCy + ry * 0.05f),
                        a.x(cx + rx * 0.98f), a.y(headCy - ry * 0.15f),
                        a.x(cx + rx * 0.95f), a.y(headCy - ry * 0.40f),
                    )
                    close()
                }
                drawPath(tail1, shade(bandColor, -0.18f))
            }
        }
        Accessory.MANE -> {
            // Fringe over the forehead; the mane itself is behind the head.
            val fringe = Path().apply {
                moveTo(a.x(cx - rx * 0.95f), a.y(headCy - ry * 0.30f))
                cubicTo(
                    a.x(cx - rx * 0.95f), a.y(top - ry * 0.15f),
                    a.x(cx - rx * 0.4f), a.y(top - ry * 0.25f),
                    a.x(cx), a.y(top - ry * 0.22f),
                )
                cubicTo(
                    a.x(cx + rx * 0.4f), a.y(top - ry * 0.25f),
                    a.x(cx + rx * 0.95f), a.y(top - ry * 0.15f),
                    a.x(cx + rx * 0.95f), a.y(headCy - ry * 0.30f),
                )
                // Zig-zag lower edge.
                for (i in 4 downTo -4) {
                    lineTo(a.x(cx + rx * i * 0.21f), a.y(headCy - ry * (if (i % 2 == 0) 0.52f else 0.34f)))
                }
                close()
            }
            drawPath(fringe, hair)
        }
        Accessory.BUZZ -> {
            // Close-cropped cap of hair + sideburns.
            drawArc(
                hair, 180f, 180f, true,
                a.o(cx - rx * 0.99f, top - ry * 0.04f),
                Size(a.r(rx * 1.98f), a.r(ry * 1.05f)),
            )
            if (!locked) {
                drawRect(hair, a.o(cx - rx * 1.0f, headCy - ry * 0.30f), Size(a.r(rx * 0.16f), a.r(ry * 0.55f)))
                drawRect(hair, a.o(cx + rx * 0.84f, headCy - ry * 0.30f), Size(a.r(rx * 0.16f), a.r(ry * 0.55f)))
            }
        }
        Accessory.SWEPT -> {
            // Swept fringe sweeping to one side + thin headband line.
            val swept = Path().apply {
                moveTo(a.x(cx - rx * 1.0f), a.y(headCy - ry * 0.18f))
                cubicTo(
                    a.x(cx - rx * 1.02f), a.y(top - ry * 0.30f),
                    a.x(cx - rx * 0.2f), a.y(top - ry * 0.38f),
                    a.x(cx + rx * 0.55f), a.y(top - ry * 0.28f),
                )
                cubicTo(
                    a.x(cx + rx * 1.05f), a.y(top - ry * 0.18f),
                    a.x(cx + rx * 1.08f), a.y(headCy - ry * 0.30f),
                    a.x(cx + rx * 0.92f), a.y(headCy - ry * 0.42f),
                )
                cubicTo(
                    a.x(cx + rx * 0.45f), a.y(headCy - ry * 0.72f),
                    a.x(cx - rx * 0.25f), a.y(headCy - ry * 0.55f),
                    a.x(cx - rx * 0.72f), a.y(headCy - ry * 0.30f),
                )
                cubicTo(
                    a.x(cx - rx * 0.92f), a.y(headCy - ry * 0.22f),
                    a.x(cx - rx * 1.0f), a.y(headCy - ry * 0.20f),
                    a.x(cx - rx * 1.0f), a.y(headCy - ry * 0.18f),
                )
                close()
            }
            drawPath(swept, hair)
            if (!locked) {
                // Single strand falling over the forehead.
                line(a, cx + rx * 0.30f, headCy - ry * 0.62f, cx + rx * 0.42f, headCy - ry * 0.30f, hair, 0.030f)
            }
        }
        Accessory.TURBAN -> {
            // Wrapped turban: layered bands + side knot + jewel.
            val wrap = if (locked) hair else Color(0xFFF97316)
            val wrapDark = shade(wrap, -0.22f)
            val dome = Path().apply {
                moveTo(a.x(cx - rx * 1.14f), a.y(headCy - ry * 0.30f))
                cubicTo(
                    a.x(cx - rx * 1.20f), a.y(top - ry * 0.55f),
                    a.x(cx - rx * 0.55f), a.y(top - ry * 0.78f),
                    a.x(cx + rx * 0.05f), a.y(top - ry * 0.74f),
                )
                cubicTo(
                    a.x(cx + rx * 0.75f), a.y(top - ry * 0.70f),
                    a.x(cx + rx * 1.18f), a.y(top - ry * 0.40f),
                    a.x(cx + rx * 1.12f), a.y(headCy - ry * 0.30f),
                )
                cubicTo(
                    a.x(cx + rx * 0.5f), a.y(headCy - ry * 0.48f),
                    a.x(cx - rx * 0.5f), a.y(headCy - ry * 0.48f),
                    a.x(cx - rx * 1.14f), a.y(headCy - ry * 0.30f),
                )
                close()
            }
            drawPath(dome, wrap)
            if (!locked) {
                // Wrap folds.
                line(a, cx - rx * 1.05f, headCy - ry * 0.52f, cx + rx * 0.95f, top - ry * 0.52f, wrapDark, 0.030f)
                line(a, cx - rx * 0.85f, headCy - ry * 0.36f, cx + rx * 1.05f, headCy - ry * 0.62f, wrapDark, 0.030f)
                line(a, cx - rx * 0.30f, top - ry * 0.72f, cx + rx * 0.55f, headCy - ry * 0.44f, wrapDark.copy(alpha = 0.7f), 0.026f)
                // Crest jewel with a small plume.
                val plume = Path().apply {
                    moveTo(a.x(cx + rx * 0.08f), a.y(top - ry * 0.72f))
                    cubicTo(
                        a.x(cx + rx * 0.30f), a.y(top - ry * 1.05f),
                        a.x(cx + rx * 0.62f), a.y(top - ry * 1.02f),
                        a.x(cx + rx * 0.55f), a.y(top - ry * 0.78f),
                    )
                    cubicTo(
                        a.x(cx + rx * 0.38f), a.y(top - ry * 0.66f),
                        a.x(cx + rx * 0.20f), a.y(top - ry * 0.64f),
                        a.x(cx + rx * 0.08f), a.y(top - ry * 0.72f),
                    )
                    close()
                }
                drawPath(plume, MidnightArena.Cyan)
                drawCircle(trim, a.r(0.038f), a.o(cx + rx * 0.10f, headCy - ry * 0.58f))
                drawCircle(MidnightArena.Cyan, a.r(0.024f), a.o(cx + rx * 0.10f, headCy - ry * 0.58f))
                drawCircle(Color.White.copy(alpha = 0.9f), a.r(0.008f), a.o(cx + rx * 0.10f - 0.008f, headCy - ry * 0.60f))
            }
        }
        Accessory.MASK -> {
            // Slicked hair + ornate eye mask (drawn over the eyes in face pass
            // order is wrong, so mask band is drawn here and eyes re-drawn
            // by drawFace through the mask holes).
            val slick = Path().apply {
                moveTo(a.x(cx - rx * 1.0f), a.y(headCy - ry * 0.22f))
                cubicTo(
                    a.x(cx - rx * 1.0f), a.y(top - ry * 0.34f),
                    a.x(cx - rx * 0.3f), a.y(top - ry * 0.42f),
                    a.x(cx + rx * 0.3f), a.y(top - ry * 0.42f),
                )
                cubicTo(
                    a.x(cx + rx * 1.0f), a.y(top - ry * 0.34f),
                    a.x(cx + rx * 1.0f), a.y(headCy - ry * 0.22f),
                    a.x(cx + rx * 0.94f), a.y(headCy - ry * 0.40f),
                )
                cubicTo(
                    a.x(cx + rx * 0.4f), a.y(headCy - ry * 0.58f),
                    a.x(cx - rx * 0.4f), a.y(headCy - ry * 0.58f),
                    a.x(cx - rx * 0.94f), a.y(headCy - ry * 0.40f),
                )
                close()
            }
            drawPath(slick, hair)
            if (!locked) {
                line(a, cx - rx * 0.55f, top - ry * 0.30f, cx - rx * 0.30f, headCy - ry * 0.52f, shade(hair, 0.35f), 0.018f)
                line(a, cx + rx * 0.05f, top - ry * 0.36f, cx + rx * 0.28f, headCy - ry * 0.54f, shade(hair, 0.35f), 0.018f)
            }
        }
        Accessory.CROWN -> {
            // Curved goat horns behind the crown.
            val hornColor = if (locked) hair else Color(0xFFE7DCC8)
            for (side in listOf(-1f, 1f)) {
                val horn = Path().apply {
                    moveTo(a.x(cx + side * rx * 0.72f), a.y(top + ry * 0.10f))
                    cubicTo(
                        a.x(cx + side * rx * 1.55f), a.y(top - ry * 0.25f),
                        a.x(cx + side * rx * 1.62f), a.y(headCy - ry * 0.55f),
                        a.x(cx + side * rx * 1.28f), a.y(headCy - ry * 0.18f),
                    )
                    cubicTo(
                        a.x(cx + side * rx * 1.30f), a.y(headCy - ry * 0.52f),
                        a.x(cx + side * rx * 1.05f), a.y(top - ry * 0.05f),
                        a.x(cx + side * rx * 0.55f), a.y(top + ry * 0.22f),
                    )
                    close()
                }
                drawPath(horn, hornColor)
                if (!locked) {
                    line(
                        a, cx + side * rx * 1.28f, top - ry * 0.18f,
                        cx + side * rx * 1.05f, top + ry * 0.02f,
                        shade(hornColor, -0.25f), 0.016f,
                    )
                }
            }
            // Hair under the crown.
            drawArc(hair, 180f, 180f, true, a.o(cx - rx * 0.99f, top - ry * 0.02f), Size(a.r(rx * 1.98f), a.r(ry * 0.95f)))
            // Crown: band + five points + jewels. Flat fuchsia-metal, no gold
            // (gold belongs to Pies).
            val crownColor = if (locked) hair else Color(0xFFC026D3)
            val crown = Path().apply {
                val baseY = headCy - ry * 0.52f
                val bandY = headCy - ry * 0.30f
                moveTo(a.x(cx - rx * 0.92f), a.y(bandY))
                lineTo(a.x(cx - rx * 0.98f), a.y(baseY - ry * 0.42f))
                lineTo(a.x(cx - rx * 0.52f), a.y(baseY - ry * 0.10f))
                lineTo(a.x(cx - rx * 0.30f), a.y(baseY - ry * 0.58f))
                lineTo(a.x(cx), a.y(baseY - ry * 0.14f))
                lineTo(a.x(cx + rx * 0.30f), a.y(baseY - ry * 0.58f))
                lineTo(a.x(cx + rx * 0.52f), a.y(baseY - ry * 0.10f))
                lineTo(a.x(cx + rx * 0.98f), a.y(baseY - ry * 0.42f))
                lineTo(a.x(cx + rx * 0.92f), a.y(bandY))
                cubicTo(
                    a.x(cx + rx * 0.4f), a.y(bandY + ry * 0.10f),
                    a.x(cx - rx * 0.4f), a.y(bandY + ry * 0.10f),
                    a.x(cx - rx * 0.92f), a.y(bandY),
                )
                close()
            }
            drawPath(crown, crownColor)
            if (!locked) {
                drawCircle(trim, a.r(0.030f), a.o(cx - rx * 0.30f, headCy - ry * 1.10f))
                drawCircle(trim, a.r(0.030f), a.o(cx + rx * 0.30f, headCy - ry * 1.10f))
                drawCircle(MidnightArena.Cyan, a.r(0.034f), a.o(cx, headCy - ry * 0.40f))
                drawCircle(Color.White.copy(alpha = 0.9f), a.r(0.011f), a.o(cx - 0.010f, headCy - ry * 0.42f))
                drawCircle(trim, a.r(0.020f), a.o(cx - rx * 0.58f, headCy - ry * 0.40f))
                drawCircle(trim, a.r(0.020f), a.o(cx + rx * 0.58f, headCy - ry * 0.40f))
            }
        }
    }
    if (tier == 4 && !locked) {
        // Bheem's wrestler earring.
        drawCircle(trim, a.r(0.020f), a.o(cx - rx * 1.02f, headCy + ry * 0.30f), style = Stroke(width = a.r(0.010f)))
    }
}

private fun DrawScope.drawFace(
    a: Art,
    spec: RivalSpec,
    tier: Int,
    mood: RivalMood,
    cx: Float,
    headCy: Float,
    rx: Float,
    ry: Float,
) {
    val ink = Color(0xFF1A120C)
    val eyeY = headCy + ry * 0.02f
    val eyeDx = rx * 0.40f
    val browY = eyeY - ry * 0.30f

    // Beard first (under mouth), pointed for Goated, full for Sultan/Bheem.
    if (spec.beard) {
        val beard = Path().apply {
            moveTo(a.x(cx - rx * 0.92f), a.y(headCy + ry * 0.18f))
            cubicTo(
                a.x(cx - rx * 0.95f), a.y(headCy + ry * 0.78f),
                a.x(cx - rx * 0.45f), a.y(headCy + ry * (if (tier == 8) 1.28f else 1.05f)),
                a.x(cx), a.y(headCy + ry * (if (tier == 8) 1.34f else 1.08f)),
            )
            cubicTo(
                a.x(cx + rx * 0.45f), a.y(headCy + ry * (if (tier == 8) 1.28f else 1.05f)),
                a.x(cx + rx * 0.95f), a.y(headCy + ry * 0.78f),
                a.x(cx + rx * 0.92f), a.y(headCy + ry * 0.18f),
            )
            cubicTo(
                a.x(cx + rx * 0.55f), a.y(headCy + ry * 0.52f),
                a.x(cx + rx * 0.30f), a.y(headCy + ry * 0.62f),
                a.x(cx), a.y(headCy + ry * 0.62f),
            )
            cubicTo(
                a.x(cx - rx * 0.30f), a.y(headCy + ry * 0.62f),
                a.x(cx - rx * 0.55f), a.y(headCy + ry * 0.52f),
                a.x(cx - rx * 0.92f), a.y(headCy + ry * 0.18f),
            )
            close()
        }
        drawPath(beard, spec.hair)
        if (tier == 3) {
            // Sheru stubble: soften with skin showing through.
            drawPath(beard, spec.skin.copy(alpha = 0.35f))
        }
    }
    if (spec.mustache) {
        for (side in listOf(-1f, 1f)) {
            val mo = Path().apply {
                moveTo(a.x(cx), a.y(headCy + ry * 0.44f))
                cubicTo(
                    a.x(cx + side * rx * 0.35f), a.y(headCy + ry * 0.36f),
                    a.x(cx + side * rx * 0.62f), a.y(headCy + ry * 0.40f),
                    a.x(cx + side * rx * 0.66f), a.y(headCy + ry * 0.30f),
                )
                cubicTo(
                    a.x(cx + side * rx * 0.45f), a.y(headCy + ry * 0.52f),
                    a.x(cx + side * rx * 0.18f), a.y(headCy + ry * 0.56f),
                    a.x(cx), a.y(headCy + ry * 0.52f),
                )
                close()
            }
            drawPath(mo, spec.hair)
        }
    }
    if (spec.blush) {
        drawCircle(Color(0xFFFB7185).copy(alpha = 0.35f), a.r(rx * 0.20f), a.o(cx - rx * 0.62f, headCy + ry * 0.34f))
        drawCircle(Color(0xFFFB7185).copy(alpha = 0.35f), a.r(rx * 0.20f), a.o(cx + rx * 0.62f, headCy + ry * 0.34f))
    }
    if (spec.freckles) {
        for ((fx, fy) in listOf(-0.52f to 0.30f, -0.38f to 0.36f, 0.52f to 0.30f, 0.38f to 0.36f, -0.08f to 0.34f, 0.08f to 0.34f)) {
            drawCircle(shade(spec.skin, -0.35f), a.r(0.008f), a.o(cx + rx * fx, headCy + ry * fy))
        }
    }

    // Sultan's mask band across the eyes.
    if (spec.accessory == Accessory.MASK) {
        val mask = Path().apply {
            moveTo(a.x(cx - rx * 1.02f), a.y(eyeY - ry * 0.30f))
            cubicTo(
                a.x(cx - rx * 0.4f), a.y(eyeY - ry * 0.44f),
                a.x(cx + rx * 0.4f), a.y(eyeY - ry * 0.44f),
                a.x(cx + rx * 1.02f), a.y(eyeY - ry * 0.30f),
            )
            cubicTo(
                a.x(cx + rx * 0.95f), a.y(eyeY + ry * 0.34f),
                a.x(cx + rx * 0.45f), a.y(eyeY + ry * 0.30f),
                a.x(cx), a.y(eyeY + ry * 0.16f),
            )
            cubicTo(
                a.x(cx - rx * 0.45f), a.y(eyeY + ry * 0.30f),
                a.x(cx - rx * 0.95f), a.y(eyeY + ry * 0.34f),
                a.x(cx - rx * 1.02f), a.y(eyeY - ry * 0.30f),
            )
            close()
        }
        drawPath(mask, Color(0xFF2A1233))
        drawPath(mask, spec.trim.copy(alpha = 0.85f), style = Stroke(width = a.r(0.012f)))
        drawCircle(spec.trim, a.r(0.020f), a.o(cx, eyeY - ry * 0.30f))
    }

    // Brows by mood (skip under Sultan's mask).
    if (spec.accessory != Accessory.MASK) {
        val browColor = spec.hair
        val thick = if (tier >= 4) 0.030f else 0.024f
        for (side in listOf(-1f, 1f)) {
            val innerX = cx + side * rx * 0.16f
            val outerX = cx + side * rx * 0.62f
            when (mood) {
                RivalMood.FIERCE -> line(a, outerX, browY - ry * 0.10f, innerX, browY + ry * 0.10f, browColor, thick)
                RivalMood.HAPPY -> {
                    val arc = Path().apply {
                        moveTo(a.x(outerX), a.y(browY + ry * 0.04f))
                        quadraticTo(
                            a.x(cx + side * eyeDx), a.y(browY - ry * 0.16f),
                            a.x(innerX), a.y(browY + ry * 0.02f),
                        )
                    }
                    drawPath(arc, browColor, style = Stroke(width = a.r(thick), cap = StrokeCap.Round))
                }
                RivalMood.BEATEN -> line(a, outerX, browY + ry * 0.08f, innerX, browY - ry * 0.10f, browColor, thick)
                RivalMood.NEUTRAL -> {
                    val tilt = if (tier >= 5) ry * 0.05f else 0f
                    line(a, outerX, browY - tilt, innerX, browY + tilt, browColor, thick)
                }
            }
        }
    }

    // Eyes by mood.
    for (side in listOf(-1f, 1f)) {
        val ex = cx + side * eyeDx
        when (mood) {
            RivalMood.HAPPY -> {
                val arc = Path().apply {
                    moveTo(a.x(ex - rx * 0.17f), a.y(eyeY + ry * 0.05f))
                    quadraticTo(
                        a.x(ex), a.y(eyeY - ry * 0.20f),
                        a.x(ex + rx * 0.17f), a.y(eyeY + ry * 0.05f),
                    )
                }
                drawPath(arc, ink, style = Stroke(width = a.r(0.030f), cap = StrokeCap.Round))
            }
            RivalMood.BEATEN -> {
                val d = rx * 0.14f
                line(a, ex - d, eyeY - ry * 0.12f, ex + d, eyeY + ry * 0.12f, ink, 0.028f)
                line(a, ex - d, eyeY + ry * 0.12f, ex + d, eyeY - ry * 0.12f, ink, 0.028f)
            }
            RivalMood.FIERCE, RivalMood.NEUTRAL -> {
                val eyeH = if (mood == RivalMood.FIERCE) ry * 0.16f else ry * 0.24f
                val eyeW = rx * (if (tier <= 2) 0.20f else 0.17f)
                drawOval(
                    Color.White,
                    topLeft = a.o(ex - eyeW, eyeY - eyeH),
                    size = Size(a.r(eyeW * 2f), a.r(eyeH * 2f)),
                )
                val iris = if (tier >= 7) spec.trim else Color(0xFF3B2416)
                drawCircle(iris, a.r(eyeW * 0.62f), a.o(ex, eyeY))
                drawCircle(ink, a.r(eyeW * 0.34f), a.o(ex, eyeY))
                drawCircle(Color.White, a.r(eyeW * 0.20f), a.o(ex - eyeW * 0.25f, eyeY - eyeH * 0.35f))
                if (mood == RivalMood.FIERCE) {
                    // Heavy upper lid.
                    line(a, ex - eyeW, eyeY - eyeH * 0.75f, ex + eyeW, eyeY - eyeH * 0.75f, ink, 0.024f)
                }
            }
        }
    }

    // Nose.
    line(a, cx + rx * 0.05f, headCy + ry * 0.16f, cx - rx * 0.02f, headCy + ry * 0.34f, shade(spec.skin, -0.30f), 0.018f)

    // Mouth by mood (hidden partly by beard/mustache on some tiers).
    val mouthY = headCy + ry * (if (spec.mustache) 0.66f else 0.58f)
    val mouthColor = if (spec.beard && tier != 3) Color(0xFFF4C7A1) else Color(0xFF7C3F2C)
    when (mood) {
        RivalMood.HAPPY -> {
            val grin = Path().apply {
                moveTo(a.x(cx - rx * 0.34f), a.y(mouthY - ry * 0.04f))
                quadraticTo(
                    a.x(cx), a.y(mouthY + ry * 0.34f),
                    a.x(cx + rx * 0.34f), a.y(mouthY - ry * 0.04f),
                )
                quadraticTo(
                    a.x(cx), a.y(mouthY + ry * 0.10f),
                    a.x(cx - rx * 0.34f), a.y(mouthY - ry * 0.04f),
                )
                close()
            }
            drawPath(grin, Color(0xFF5B2A1E))
            drawRect(
                Color.White,
                a.o(cx - rx * 0.26f, mouthY - ry * 0.03f),
                Size(a.r(rx * 0.52f), a.r(ry * 0.09f)),
            )
        }
        RivalMood.BEATEN -> {
            val wavy = Path().apply {
                moveTo(a.x(cx - rx * 0.30f), a.y(mouthY))
                quadraticTo(a.x(cx - rx * 0.15f), a.y(mouthY - ry * 0.10f), a.x(cx), a.y(mouthY))
                quadraticTo(a.x(cx + rx * 0.15f), a.y(mouthY + ry * 0.10f), a.x(cx + rx * 0.30f), a.y(mouthY))
            }
            drawPath(wavy, mouthColor, style = Stroke(width = a.r(0.026f), cap = StrokeCap.Round))
            // Sweat drop flying off.
            val drop = Path().apply {
                moveTo(a.x(cx + rx * 1.18f), a.y(headCy - ry * 0.55f))
                cubicTo(
                    a.x(cx + rx * 1.34f), a.y(headCy - ry * 0.30f),
                    a.x(cx + rx * 1.30f), a.y(headCy - ry * 0.12f),
                    a.x(cx + rx * 1.18f), a.y(headCy - ry * 0.10f),
                )
                cubicTo(
                    a.x(cx + rx * 1.06f), a.y(headCy - ry * 0.12f),
                    a.x(cx + rx * 1.02f), a.y(headCy - ry * 0.30f),
                    a.x(cx + rx * 1.18f), a.y(headCy - ry * 0.55f),
                )
                close()
            }
            drawPath(drop, MidnightArena.Cyan)
        }
        RivalMood.FIERCE -> {
            // Gritted teeth.
            val teeth = Path().apply {
                moveTo(a.x(cx - rx * 0.30f), a.y(mouthY - ry * 0.06f))
                lineTo(a.x(cx + rx * 0.30f), a.y(mouthY - ry * 0.06f))
                lineTo(a.x(cx + rx * 0.26f), a.y(mouthY + ry * 0.10f))
                lineTo(a.x(cx - rx * 0.26f), a.y(mouthY + ry * 0.10f))
                close()
            }
            drawPath(teeth, Color.White)
            drawPath(teeth, mouthColor, style = Stroke(width = a.r(0.014f)))
            line(a, cx - rx * 0.28f, mouthY + ry * 0.02f, cx + rx * 0.28f, mouthY + ry * 0.02f, mouthColor.copy(alpha = 0.6f), 0.010f)
            line(a, cx, mouthY - ry * 0.06f, cx, mouthY + ry * 0.10f, mouthColor.copy(alpha = 0.6f), 0.010f)
        }
        RivalMood.NEUTRAL -> {
            val smile = Path().apply {
                moveTo(a.x(cx - rx * 0.26f), a.y(mouthY - ry * 0.02f))
                quadraticTo(
                    a.x(cx), a.y(mouthY + ry * (if (tier <= 2) 0.20f else 0.10f)),
                    a.x(cx + rx * 0.26f), a.y(mouthY - ry * 0.02f),
                )
            }
            drawPath(smile, mouthColor, style = Stroke(width = a.r(0.028f), cap = StrokeCap.Round))
        }
    }
}

// ---------------------------------------------------------------------------
// Game motifs
// ---------------------------------------------------------------------------

private data class MotifSpec(val hue: Color, val label: String)

private val MotifSpecs: Map<String, MotifSpec> = mapOf(
    "sprint" to MotifSpec(MidnightArena.Lime, "Sprint"),
    "ability" to MotifSpec(Color(0xFFA78BFA), "Ability"),
    "timebank" to MotifSpec(MidnightArena.Cyan, "Time Bank"),
    "fastest" to MotifSpec(MidnightArena.Rose, "Fastest Finger"),
    "flash_anzan" to MotifSpec(Color(0xFFFBBF24), "Flash Anzan"),
    "crossmath" to MotifSpec(Color(0xFF818CF8), "CrossMath"),
    "kenken" to MotifSpec(Color(0xFF2DD4BF), "KenKen"),
    "math_maze" to MotifSpec(Color(0xFF4ADE80), "Math Maze"),
    "sudoku" to MotifSpec(Color(0xFF93C5FD), "Sudoku"),
    "mindsnap" to MotifSpec(Color(0xFF67E8F9), "MindSnap"),
    "pinball_recall" to MotifSpec(Color(0xFFFB923C), "Pinball Recall"),
    "hex" to MotifSpec(Color(0xFFE879F9), "Hex"),
)

/**
 * Mini-scene art for a game tile: each game gets its own colour, pattern
 * and scene (track, hourglass, maze, hex board...), drawn flat on a
 * tinted tile. Unknown ids fall back to a bolt tile.
 */
@Composable
fun GameMotif(gameId: String, modifier: Modifier = Modifier) {
    val spec = MotifSpecs[gameId]
    val measurer = rememberTextMeasurer()
    Canvas(
        modifier = modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 64.dp)
            .semantics { contentDescription = spec?.label ?: "Game" },
    ) {
        val a = art()
        val hue = spec?.hue ?: MidnightArena.Lime
        // Tile: tinted ground, hairline edge, quiet dot pattern.
        drawRoundRect(
            color = hue.copy(alpha = 0.13f),
            topLeft = a.o(0.015f, 0.015f),
            size = Size(a.r(0.97f), a.r(0.97f)),
            cornerRadius = CornerRadius(a.r(0.24f), a.r(0.24f)),
        )
        for (row in 0..4) {
            for (col in 0..4) {
                drawCircle(
                    hue.copy(alpha = 0.10f), a.r(0.012f),
                    a.o(0.12f + col * 0.19f, 0.12f + row * 0.19f),
                )
            }
        }
        drawRoundRect(
            color = hue.copy(alpha = 0.38f),
            topLeft = a.o(0.015f, 0.015f),
            size = Size(a.r(0.97f), a.r(0.97f)),
            cornerRadius = CornerRadius(a.r(0.24f), a.r(0.24f)),
            style = Stroke(width = a.r(0.014f)),
        )
        when (gameId) {
            "sprint" -> motifSprint(a, hue)
            "ability" -> motifAbility(a, hue)
            "timebank" -> motifTimebank(a, hue)
            "fastest" -> motifFastest(a, hue)
            "flash_anzan" -> motifFlashAnzan(a, hue, measurer)
            "crossmath" -> motifCrossmath(a, hue, measurer)
            "kenken" -> motifKenken(a, hue, measurer)
            "math_maze" -> motifMathMaze(a, hue)
            "sudoku" -> motifSudoku(a, hue, measurer)
            "mindsnap" -> motifMindsnap(a, hue)
            "pinball_recall" -> motifPinball(a, hue)
            "hex" -> motifHex(a, hue)
            else -> drawPath(boltPath(a, 0.5f, 0.5f, 0.42f, 0.68f), hue)
        }
    }
}

private fun DrawScope.motifSprint(a: Art, hue: Color) {
    // Perspective track lanes converging to the finish.
    val lane = Color.White.copy(alpha = 0.35f)
    line(a, 0.10f, 0.88f, 0.38f, 0.52f, lane, 0.018f)
    line(a, 0.38f, 0.92f, 0.50f, 0.52f, lane, 0.018f)
    line(a, 0.66f, 0.92f, 0.62f, 0.52f, lane, 0.018f)
    line(a, 0.92f, 0.88f, 0.74f, 0.52f, lane, 0.018f)
    line(a, 0.16f, 0.76f, 0.86f, 0.76f, lane.copy(alpha = 0.22f), 0.014f)
    // Checkered finish strip.
    val cell = 0.055f
    for (row in 0..1) {
        for (col in 0..7) {
            if ((row + col) % 2 == 0) {
                drawRect(
                    Color.White.copy(alpha = 0.85f),
                    a.o(0.28f + col * cell, 0.455f + row * cell),
                    Size(a.r(cell), a.r(cell)),
                )
            }
        }
    }
    // Speed lines + the bolt runner.
    line(a, 0.14f, 0.24f, 0.34f, 0.24f, hue.copy(alpha = 0.55f), 0.030f)
    line(a, 0.10f, 0.35f, 0.28f, 0.35f, hue.copy(alpha = 0.35f), 0.030f)
    line(a, 0.66f, 0.20f, 0.86f, 0.20f, hue.copy(alpha = 0.45f), 0.030f)
    drawPath(boltPath(a, 0.52f, 0.30f, 0.30f, 0.46f), hue)
}

private fun DrawScope.motifAbility(a: Art, hue: Color) {
    // Rising steps with a flag on top: the level climbs with you.
    val steps = listOf(0.16f to 0.78f, 0.36f to 0.62f, 0.56f to 0.46f, 0.76f to 0.30f)
    for ((i, step) in steps.withIndex()) {
        val (sx, sy) = step
        drawRoundRect(
            color = hue.copy(alpha = 0.35f + i * 0.20f),
            topLeft = a.o(sx - 0.085f, sy),
            size = Size(a.r(0.17f), a.r(0.90f - sy)),
            cornerRadius = CornerRadius(a.r(0.03f), a.r(0.03f)),
        )
    }
    // Climb arrow.
    val arrow = Path().apply {
        moveTo(a.x(0.16f), a.y(0.70f))
        quadraticTo(a.x(0.45f), a.y(0.62f), a.x(0.72f), a.y(0.28f))
    }
    drawPath(arrow, Color.White.copy(alpha = 0.85f), style = Stroke(width = a.r(0.028f), cap = StrokeCap.Round))
    val head = Path().apply {
        moveTo(a.x(0.80f), a.y(0.20f))
        lineTo(a.x(0.64f), a.y(0.24f))
        lineTo(a.x(0.70f), a.y(0.38f))
        close()
    }
    drawPath(head, Color.White.copy(alpha = 0.85f))
    // Flag on the top step.
    line(a, 0.76f, 0.30f, 0.76f, 0.14f, Color.White.copy(alpha = 0.9f), 0.020f)
    val flag = Path().apply {
        moveTo(a.x(0.76f), a.y(0.14f))
        lineTo(a.x(0.90f), a.y(0.19f))
        lineTo(a.x(0.76f), a.y(0.24f))
        close()
    }
    drawPath(flag, MidnightArena.Lime)
}

private fun DrawScope.motifTimebank(a: Art, hue: Color) {
    // Hourglass with sand, banked coins beside it.
    val glass = Color.White.copy(alpha = 0.75f)
    line(a, 0.30f, 0.16f, 0.62f, 0.16f, hue, 0.045f)
    line(a, 0.30f, 0.84f, 0.62f, 0.84f, hue, 0.045f)
    val bulb = Path().apply {
        moveTo(a.x(0.33f), a.y(0.19f))
        cubicTo(a.x(0.34f), a.y(0.40f), a.x(0.43f), a.y(0.45f), a.x(0.46f), a.y(0.50f))
        cubicTo(a.x(0.43f), a.y(0.55f), a.x(0.34f), a.y(0.60f), a.x(0.33f), a.y(0.81f))
        lineTo(a.x(0.59f), a.y(0.81f))
        cubicTo(a.x(0.58f), a.y(0.60f), a.x(0.49f), a.y(0.55f), a.x(0.46f), a.y(0.50f))
        cubicTo(a.x(0.49f), a.y(0.45f), a.x(0.58f), a.y(0.40f), a.x(0.59f), a.y(0.19f))
        close()
    }
    drawPath(bulb, hue.copy(alpha = 0.16f))
    drawPath(bulb, glass, style = Stroke(width = a.r(0.018f)))
    // Sand: top mound, falling stream, bottom pile.
    val sandTop = Path().apply {
        moveTo(a.x(0.36f), a.y(0.24f))
        lineTo(a.x(0.56f), a.y(0.24f))
        lineTo(a.x(0.46f), a.y(0.44f))
        close()
    }
    drawPath(sandTop, hue)
    line(a, 0.46f, 0.50f, 0.46f, 0.70f, hue, 0.014f)
    val pile = Path().apply {
        moveTo(a.x(0.35f), a.y(0.80f))
        quadraticTo(a.x(0.46f), a.y(0.64f), a.x(0.57f), a.y(0.80f))
        close()
    }
    drawPath(pile, hue)
    // Banked time coins.
    for ((cx, cy) in listOf(0.76f to 0.72f, 0.84f to 0.58f, 0.74f to 0.44f)) {
        drawCircle(MidnightArena.Gold, a.r(0.075f), a.o(cx, cy))
        drawCircle(shade(MidnightArena.Gold, -0.25f), a.r(0.075f), a.o(cx, cy), style = Stroke(width = a.r(0.012f)))
        line(a, cx, cy - 0.038f, cx, cy + 0.038f, shade(MidnightArena.Gold, -0.35f), 0.014f)
        line(a, cx - 0.038f, cy, cx + 0.038f, cy, shade(MidnightArena.Gold, -0.35f), 0.014f)
    }
}

private fun DrawScope.motifFastest(a: Art, hue: Color) {
    // Tap rings bursting from the fingertip.
    for ((radius, alpha) in listOf(0.34f to 0.25f, 0.26f to 0.45f, 0.185f to 0.7f)) {
        drawCircle(hue.copy(alpha = alpha), a.r(radius), a.o(0.5f, 0.56f), style = Stroke(width = a.r(0.026f)))
    }
    // Finger pressing down from the top.
    val finger = Path().apply {
        moveTo(a.x(0.42f), a.y(0.06f))
        lineTo(a.x(0.42f), a.y(0.44f))
        cubicTo(a.x(0.42f), a.y(0.55f), a.x(0.46f), a.y(0.60f), a.x(0.50f), a.y(0.60f))
        cubicTo(a.x(0.54f), a.y(0.60f), a.x(0.58f), a.y(0.55f), a.x(0.58f), a.y(0.44f))
        lineTo(a.x(0.58f), a.y(0.06f))
        close()
    }
    drawPath(finger, Color(0xFFF2C49B))
    drawOval(
        Color(0xFFFFE3C2),
        topLeft = a.o(0.455f, 0.44f),
        size = Size(a.r(0.09f), a.r(0.11f)),
    )
    // Spark ticks at the contact point.
    for (angleDeg in listOf(200f, 245f, 295f, 340f)) {
        val rad = angleDeg * PI / 180.0
        line(
            a,
            0.5f + 0.13f * cos(rad).toFloat(), 0.56f + 0.13f * sin(rad).toFloat(),
            0.5f + 0.19f * cos(rad).toFloat(), 0.56f + 0.19f * sin(rad).toFloat(),
            hue, 0.028f,
        )
    }
    drawCircle(hue, a.r(0.045f), a.o(0.5f, 0.56f))
}

private fun DrawScope.motifFlashAnzan(a: Art, hue: Color, measurer: TextMeasurer) {
    // Numbers flashing past: three tiles, motion streaks, one lit.
    val tiles = listOf(
        Triple(0.26f, 0.30f, "7"),
        Triple(0.56f, 0.52f, "3"),
        Triple(0.30f, 0.74f, "9"),
    )
    for ((index, tile) in tiles.withIndex()) {
        val (cx, cy, digit) = tile
        val lit = index == 1
        // Motion streaks behind each tile.
        line(a, cx - 0.30f, cy - 0.05f, cx - 0.17f, cy - 0.05f, hue.copy(alpha = 0.45f), 0.024f)
        line(a, cx - 0.26f, cy + 0.05f, cx - 0.17f, cy + 0.05f, hue.copy(alpha = 0.30f), 0.024f)
        drawRoundRect(
            color = if (lit) hue else hue.copy(alpha = 0.22f),
            topLeft = a.o(cx - 0.14f, cy - 0.14f),
            size = Size(a.r(0.28f), a.r(0.28f)),
            cornerRadius = CornerRadius(a.r(0.07f), a.r(0.07f)),
        )
        drawCenteredText(
            measurer, digit, a.o(cx, cy), a.r(0.24f),
            if (lit) MidnightArena.OnPrimary else hue,
        )
    }
    // Flash spark top-right.
    drawPath(starPath(a.o(0.82f, 0.22f), a.r(0.09f), a.r(0.035f), points = 4), hue)
    drawPath(starPath(a.o(0.74f, 0.82f), a.r(0.06f), a.r(0.024f), points = 4), hue.copy(alpha = 0.7f))
}

private fun DrawScope.motifCrossmath(a: Art, hue: Color, measurer: TextMeasurer) {
    // Equation cross: 6 + 3 = 9 across, 6 - 2 = 4 down.
    val cells = listOf(
        Triple(0.24f, 0.24f, "6"), Triple(0.50f, 0.24f, "+"),
        Triple(0.76f, 0.24f, "3"),
        Triple(0.24f, 0.50f, "-"), Triple(0.76f, 0.50f, "="),
        Triple(0.24f, 0.76f, "4"), Triple(0.50f, 0.76f, "="),
        Triple(0.76f, 0.76f, "9"),
    )
    // Cross arms behind the cells.
    drawRoundRect(hue.copy(alpha = 0.14f), a.o(0.10f, 0.13f), Size(a.r(0.80f), a.r(0.22f)), CornerRadius(a.r(0.06f), a.r(0.06f)))
    drawRoundRect(hue.copy(alpha = 0.14f), a.o(0.13f, 0.10f), Size(a.r(0.22f), a.r(0.80f)), CornerRadius(a.r(0.06f), a.r(0.06f)))
    for ((cx, cy, text) in cells) {
        val isOp = text in listOf("+", "-", "=")
        val isAnswer = text == "9" || text == "4"
        drawRoundRect(
            color = when {
                isAnswer -> MidnightArena.Lime
                isOp -> Color.Transparent
                else -> hue.copy(alpha = 0.30f)
            },
            topLeft = a.o(cx - 0.105f, cy - 0.105f),
            size = Size(a.r(0.21f), a.r(0.21f)),
            cornerRadius = CornerRadius(a.r(0.055f), a.r(0.055f)),
        )
        drawCenteredText(
            measurer, text, a.o(cx, cy), a.r(0.20f),
            when {
                isAnswer -> MidnightArena.OnPrimary
                isOp -> hue
                else -> Color.White
            },
        )
    }
}

private fun DrawScope.motifKenken(a: Art, hue: Color, measurer: TextMeasurer) {
    // Cage grid: thick cage outlines, corner clues, one solved cell.
    val origin = 0.14f
    val cell = 0.24f
    drawRoundRect(
        Color.White.copy(alpha = 0.06f), a.o(origin, origin),
        Size(a.r(cell * 3), a.r(cell * 3)), CornerRadius(a.r(0.04f), a.r(0.04f)),
    )
    // Solved cell.
    drawRect(hue.copy(alpha = 0.85f), a.o(origin + cell, origin + cell), Size(a.r(cell), a.r(cell)))
    drawCenteredText(measurer, "2", a.o(origin + cell * 1.5f, origin + cell * 1.52f), a.r(0.20f), MidnightArena.OnPrimary)
    // Thin grid lines.
    val thin = Color.White.copy(alpha = 0.28f)
    for (i in 1..2) {
        line(a, origin + cell * i, origin, origin + cell * i, origin + cell * 3, thin, 0.012f)
        line(a, origin, origin + cell * i, origin + cell * 3, origin + cell * i, thin, 0.012f)
    }
    // Cages: L-shaped cage top-left, pair cage bottom-right.
    val cage = hue
    val cagePath = Path().apply {
        moveTo(a.x(origin), a.y(origin))
        lineTo(a.x(origin + cell * 2), a.y(origin))
        lineTo(a.x(origin + cell * 2), a.y(origin + cell))
        lineTo(a.x(origin + cell), a.y(origin + cell))
        lineTo(a.x(origin + cell), a.y(origin + cell * 2))
        lineTo(a.x(origin), a.y(origin + cell * 2))
        close()
    }
    drawPath(cagePath, cage, style = Stroke(width = a.r(0.028f)))
    drawRoundRect(
        cage, a.o(origin + cell, origin + cell * 2),
        Size(a.r(cell * 2), a.r(cell)), CornerRadius(a.r(0.02f), a.r(0.02f)),
        style = Stroke(width = a.r(0.028f)),
    )
    drawRoundRect(
        Color.White.copy(alpha = 0.55f), a.o(origin, origin),
        Size(a.r(cell * 3), a.r(cell * 3)), CornerRadius(a.r(0.04f), a.r(0.04f)),
        style = Stroke(width = a.r(0.020f)),
    )
    // Corner clues.
    drawCenteredText(measurer, "5+", a.o(origin + 0.075f, origin + 0.065f), a.r(0.085f), hue)
    drawCenteredText(measurer, "6x", a.o(origin + cell + 0.075f, origin + cell * 2 + 0.065f), a.r(0.085f), hue)
    drawCenteredText(measurer, "3", a.o(origin + cell * 2.5f, origin + cell * 0.52f), a.r(0.17f), Color.White.copy(alpha = 0.85f))
}

private fun DrawScope.motifMathMaze(a: Art, hue: Color) {
    // Maze walls with the dashed route threading to the flag.
    val wall = Color.White.copy(alpha = 0.55f)
    val w = 0.030f
    // Outer frame with entry gap bottom-left.
    line(a, 0.14f, 0.14f, 0.86f, 0.14f, wall, w)
    line(a, 0.86f, 0.14f, 0.86f, 0.86f, wall, w)
    line(a, 0.86f, 0.86f, 0.34f, 0.86f, wall, w)
    line(a, 0.14f, 0.86f, 0.14f, 0.38f, wall, w)
    // Inner walls.
    line(a, 0.14f, 0.38f, 0.50f, 0.38f, wall, w)
    line(a, 0.50f, 0.38f, 0.50f, 0.62f, wall, w)
    line(a, 0.50f, 0.62f, 0.74f, 0.62f, wall, w)
    line(a, 0.74f, 0.62f, 0.74f, 0.26f, wall, w)
    line(a, 0.38f, 0.14f, 0.38f, 0.26f, wall, w)
    line(a, 0.26f, 0.62f, 0.38f, 0.62f, wall, w)
    line(a, 0.26f, 0.62f, 0.26f, 0.86f, wall, w)
    // Dashed route: entry -> centre -> flag.
    val route = listOf(
        0.20f to 0.92f, 0.20f to 0.50f, 0.62f to 0.50f,
        0.62f to 0.74f, 0.80f to 0.74f, 0.80f to 0.30f,
    )
    for (i in 0 until route.size - 1) {
        val (x1, y1) = route[i]
        val (x2, y2) = route[i + 1]
        val segments = 6
        for (sIdx in 0 until segments step 2) {
            val t0 = sIdx.toFloat() / segments
            val t1 = (sIdx + 1).toFloat() / segments
            line(a, x1 + (x2 - x1) * t0, y1 + (y2 - y1) * t0, x1 + (x2 - x1) * t1, y1 + (y2 - y1) * t1, hue, 0.032f)
        }
    }
    drawCircle(hue, a.r(0.038f), a.o(0.20f, 0.92f))
    // Flag at the exit.
    line(a, 0.80f, 0.30f, 0.80f, 0.16f, Color.White.copy(alpha = 0.9f), 0.018f)
    val flag = Path().apply {
        moveTo(a.x(0.80f), a.y(0.16f))
        lineTo(a.x(0.92f), a.y(0.205f))
        lineTo(a.x(0.80f), a.y(0.25f))
        close()
    }
    drawPath(flag, hue)
}

private fun DrawScope.motifSudoku(a: Art, hue: Color, measurer: TextMeasurer) {
    // 3x3 of 3x3: bold box lines, givens, one lime answer cell.
    val origin = 0.13f
    val cell = 0.74f / 3f
    drawRoundRect(
        Color.White.copy(alpha = 0.06f), a.o(origin, origin),
        Size(a.r(0.74f), a.r(0.74f)), CornerRadius(a.r(0.035f), a.r(0.035f)),
    )
    // Answer cell (centre).
    drawRect(MidnightArena.Lime, a.o(origin + cell, origin + cell), Size(a.r(cell), a.r(cell)))
    // Fine subdivisions inside each box.
    val fine = Color.White.copy(alpha = 0.16f)
    for (box in 0..2) {
        for (i in 1..2) {
            val t = origin + box * cell + cell * i / 3f
            line(a, t, origin, t, origin + 0.74f, fine, 0.008f)
            line(a, origin, t, origin + 0.74f, t, fine, 0.008f)
        }
    }
    val bold = hue.copy(alpha = 0.85f)
    for (i in 1..2) {
        line(a, origin + cell * i, origin, origin + cell * i, origin + 0.74f, bold, 0.022f)
        line(a, origin, origin + cell * i, origin + 0.74f, origin + cell * i, bold, 0.022f)
    }
    drawRoundRect(
        bold, a.o(origin, origin), Size(a.r(0.74f), a.r(0.74f)),
        CornerRadius(a.r(0.035f), a.r(0.035f)), style = Stroke(width = a.r(0.026f)),
    )
    val givens = listOf(
        Triple(0, 0, "5"), Triple(2, 0, "3"), Triple(1, 1, "7"),
        Triple(0, 2, "9"), Triple(2, 2, "1"),
    )
    for ((col, row, digit) in givens) {
        val centre = col == 1 && row == 1
        drawCenteredText(
            measurer, digit,
            a.o(origin + cell * (col + 0.5f), origin + cell * (row + 0.52f)),
            a.r(0.19f),
            if (centre) MidnightArena.OnPrimary else Color.White.copy(alpha = 0.92f),
        )
    }
}

private fun DrawScope.motifMindsnap(a: Art, hue: Color) {
    // Memory tiles flipping: shapes revealed, one still face-down.
    val tiles = listOf(
        Triple(0.27f, 0.27f, 0), Triple(0.55f, 0.27f, 1), Triple(0.80f, 0.27f, -1),
        Triple(0.27f, 0.55f, 2), Triple(0.55f, 0.55f, 0), Triple(0.80f, 0.55f, 3),
        Triple(0.27f, 0.81f, -1), Triple(0.55f, 0.81f, 3), Triple(0.80f, 0.81f, 1),
    )
    for ((cx, cy, shape) in tiles) {
        val faceDown = shape < 0
        drawRoundRect(
            color = if (faceDown) hue.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.10f),
            topLeft = a.o(cx - 0.115f, cy - 0.115f),
            size = Size(a.r(0.23f), a.r(0.23f)),
            cornerRadius = CornerRadius(a.r(0.055f), a.r(0.055f)),
        )
        drawRoundRect(
            color = hue.copy(alpha = if (faceDown) 0.55f else 0.35f),
            topLeft = a.o(cx - 0.115f, cy - 0.115f),
            size = Size(a.r(0.23f), a.r(0.23f)),
            cornerRadius = CornerRadius(a.r(0.055f), a.r(0.055f)),
            style = Stroke(width = a.r(0.013f)),
        )
        when (shape) {
            0 -> drawPath(starPath(a.o(cx, cy), a.r(0.065f), a.r(0.028f)), hue)
            1 -> { // Moon.
                drawCircle(hue, a.r(0.058f), a.o(cx, cy))
                drawCircle(MidnightArena.Card, a.r(0.050f), a.o(cx + 0.032f, cy - 0.022f))
            }
            2 -> drawPath(boltPath(a, cx, cy, 0.09f, 0.14f), MidnightArena.Lime)
            3 -> drawCircle(MidnightArena.Rose, a.r(0.048f), a.o(cx, cy))
            else -> drawCircle(hue.copy(alpha = 0.8f), a.r(0.028f), a.o(cx, cy))
        }
    }
    // Snap spark over the matched pair.
    drawPath(starPath(a.o(0.41f, 0.41f), a.r(0.055f), a.r(0.022f), points = 4), Color.White.copy(alpha = 0.9f))
}

private fun DrawScope.motifPinball(a: Art, hue: Color) {
    // Table outline, bumpers, bouncing ball trail, flippers.
    drawRoundRect(
        Color.White.copy(alpha = 0.05f), a.o(0.16f, 0.08f),
        Size(a.r(0.68f), a.r(0.84f)), CornerRadius(a.r(0.16f), a.r(0.16f)),
    )
    drawRoundRect(
        hue.copy(alpha = 0.65f), a.o(0.16f, 0.08f),
        Size(a.r(0.68f), a.r(0.84f)), CornerRadius(a.r(0.16f), a.r(0.16f)),
        style = Stroke(width = a.r(0.020f)),
    )
    // Bumpers.
    val bumpers = listOf(0.36f to 0.30f, 0.64f to 0.30f, 0.50f to 0.50f)
    for ((bx, by) in bumpers) {
        drawCircle(hue.copy(alpha = 0.25f), a.r(0.085f), a.o(bx, by))
        drawCircle(hue, a.r(0.085f), a.o(bx, by), style = Stroke(width = a.r(0.018f)))
        drawCircle(Color.White.copy(alpha = 0.9f), a.r(0.026f), a.o(bx, by))
    }
    // Ball trail bouncing bumper to bumper.
    val trail = listOf(0.30f to 0.14f, 0.42f to 0.40f, 0.62f to 0.42f, 0.56f to 0.64f, 0.44f to 0.78f)
    for (i in 0 until trail.size - 1) {
        val (x1, y1) = trail[i]
        val (x2, y2) = trail[i + 1]
        val segments = 5
        for (sIdx in 0 until segments step 2) {
            val t0 = sIdx.toFloat() / segments
            val t1 = (sIdx + 1).toFloat() / segments
            line(
                a, x1 + (x2 - x1) * t0, y1 + (y2 - y1) * t0,
                x1 + (x2 - x1) * t1, y1 + (y2 - y1) * t1,
                Color.White.copy(alpha = 0.55f), 0.016f,
            )
        }
    }
    // The ball.
    drawCircle(Color.White, a.r(0.042f), a.o(0.44f, 0.78f))
    drawCircle(Color.White.copy(alpha = 0.35f), a.r(0.042f), a.o(0.44f, 0.78f), style = Stroke(width = a.r(0.010f)))
    // Flippers.
    line(a, 0.30f, 0.88f, 0.45f, 0.83f, hue, 0.045f)
    line(a, 0.70f, 0.88f, 0.55f, 0.83f, hue, 0.045f)
    drawCircle(hue, a.r(0.026f), a.o(0.30f, 0.88f))
    drawCircle(hue, a.r(0.026f), a.o(0.70f, 0.88f))
}

private fun DrawScope.motifHex(a: Art, hue: Color) {
    // Hex board cluster: two armies of pieces, one winning path lit.
    fun hexPath(cx: Float, cy: Float, r: Float): Path {
        val path = Path()
        for (i in 0 until 6) {
            val angle = PI / 6 + i * PI / 3
            val px = cx + r * cos(angle).toFloat()
            val py = cy + r * sin(angle).toFloat()
            if (i == 0) path.moveTo(a.x(px), a.y(py)) else path.lineTo(a.x(px), a.y(py))
        }
        path.close()
        return path
    }
    val r = 0.105f
    val dx = r * 1.74f
    val dy = r * 1.52f
    // (col, row, owner) owner: 0 empty, 1 lime, 2 rose, 3 winning lime.
    val cells = listOf(
        Triple(0, 0, 1), Triple(1, 0, 0), Triple(2, 0, 2),
        Triple(0, 1, 3), Triple(1, 1, 3), Triple(2, 1, 2),
        Triple(0, 2, 0), Triple(1, 2, 1), Triple(2, 2, 3),
        Triple(1, 3, 0),
    )
    for ((col, row, owner) in cells) {
        val cx = 0.24f + col * dx + (if (row % 2 == 1) dx / 2f else 0f)
        val cy = 0.20f + row * dy
        val path = hexPath(cx, cy, r * 0.92f)
        when (owner) {
            1 -> drawPath(path, MidnightArena.Lime.copy(alpha = 0.75f))
            2 -> drawPath(path, MidnightArena.Rose.copy(alpha = 0.80f))
            3 -> {
                drawPath(path, MidnightArena.Lime)
                drawCircle(MidnightArena.OnPrimary, a.r(0.022f), a.o(cx, cy))
            }
            else -> drawPath(path, Color.White.copy(alpha = 0.08f))
        }
        drawPath(path, hue.copy(alpha = 0.45f), style = Stroke(width = a.r(0.012f)))
    }
}

// ---------------------------------------------------------------------------
// Glyphs
// ---------------------------------------------------------------------------

enum class GlyphKind {
    FLAME, COIN, STAR, SHIELD, TROPHY, LOCK, LEAF, BALANCE, BOLT,
    TURTLE, RABBIT, CHEETAH, DUMBBELL, PATH, TARGET, CLOCK,
}

private fun glyphDefaultColor(kind: GlyphKind): Color = when (kind) {
    GlyphKind.FLAME -> Color(0xFFFB923C)
    GlyphKind.COIN -> MidnightArena.Gold
    GlyphKind.STAR -> Color(0xFFFBBF24)
    GlyphKind.SHIELD -> MidnightArena.Cyan
    GlyphKind.TROPHY -> MidnightArena.Gold
    GlyphKind.LOCK -> MidnightArena.Muted
    GlyphKind.LEAF -> Color(0xFF4ADE80)
    GlyphKind.BALANCE -> Color(0xFFA78BFA)
    GlyphKind.BOLT -> MidnightArena.Lime
    GlyphKind.TURTLE -> Color(0xFF2DD4BF)
    GlyphKind.RABBIT -> Color(0xFFCBD5E1)
    GlyphKind.CHEETAH -> Color(0xFFF59E0B)
    GlyphKind.DUMBBELL -> MidnightArena.Muted
    GlyphKind.PATH -> MidnightArena.Lime
    GlyphKind.TARGET -> MidnightArena.Rose
    GlyphKind.CLOCK -> MidnightArena.Cyan
}

private fun glyphDescription(kind: GlyphKind): String = when (kind) {
    GlyphKind.FLAME -> "Flame"
    GlyphKind.COIN -> "Pies coin"
    GlyphKind.STAR -> "Star"
    GlyphKind.SHIELD -> "Shield"
    GlyphKind.TROPHY -> "Trophy"
    GlyphKind.LOCK -> "Locked"
    GlyphKind.LEAF -> "Leaf"
    GlyphKind.BALANCE -> "Balance"
    GlyphKind.BOLT -> "Bolt"
    GlyphKind.TURTLE -> "Turtle pace"
    GlyphKind.RABBIT -> "Rabbit pace"
    GlyphKind.CHEETAH -> "Cheetah pace"
    GlyphKind.DUMBBELL -> "Strength"
    GlyphKind.PATH -> "Path"
    GlyphKind.TARGET -> "Target"
    GlyphKind.CLOCK -> "Clock"
}

/**
 * Canvas-drawn glyph set (no emoji, no icon font): one silhouette per
 * kind, flat colour, [tint] overrides the kind's default colour.
 */
@Composable
fun Glyph(kind: GlyphKind, modifier: Modifier = Modifier, tint: Color? = null) {
    Canvas(
        modifier = modifier
            .defaultMinSize(minWidth = 24.dp, minHeight = 24.dp)
            .semantics { contentDescription = glyphDescription(kind) },
    ) {
        drawGlyphArt(kind, art(), tint ?: glyphDefaultColor(kind))
    }
}

/**
 * Draws [kind] inside unit-square [a]; [origin] shifts the art (used for
 * badges inside larger canvases).
 */
private fun DrawScope.drawGlyphArt(
    kind: GlyphKind,
    a: Art,
    color: Color,
    origin: Offset = Offset.Zero,
) {
    translate(origin.x, origin.y) {
        val dark = shade(color, -0.30f)
        val light = shade(color, 0.30f)
        when (kind) {
            GlyphKind.FLAME -> drawFlame(a, 0.5f, 0.52f, 0.72f, 0.92f, color)
            GlyphKind.COIN -> {
                drawCircle(color, a.r(0.44f), a.o(0.5f, 0.5f))
                drawCircle(dark, a.r(0.44f), a.o(0.5f, 0.5f), style = Stroke(width = a.r(0.045f)))
                drawCircle(dark.copy(alpha = 0.65f), a.r(0.33f), a.o(0.5f, 0.5f), style = Stroke(width = a.r(0.030f)))
                // Pi mark.
                line(a, 0.36f, 0.36f, 0.64f, 0.36f, dark, 0.075f)
                line(a, 0.42f, 0.36f, 0.40f, 0.66f, dark, 0.075f)
                line(a, 0.58f, 0.36f, 0.60f, 0.66f, dark, 0.075f)
            }
            GlyphKind.STAR -> {
                drawPath(starPath(a.o(0.5f, 0.52f), a.r(0.47f), a.r(0.20f)), color)
                drawPath(starPath(a.o(0.5f, 0.52f), a.r(0.30f), a.r(0.13f)), light.copy(alpha = 0.55f))
            }
            GlyphKind.SHIELD -> {
                val shield = Path().apply {
                    moveTo(a.x(0.5f), a.y(0.06f))
                    cubicTo(a.x(0.66f), a.y(0.14f), a.x(0.80f), a.y(0.16f), a.x(0.88f), a.y(0.16f))
                    cubicTo(a.x(0.88f), a.y(0.48f), a.x(0.78f), a.y(0.78f), a.x(0.5f), a.y(0.95f))
                    cubicTo(a.x(0.22f), a.y(0.78f), a.x(0.12f), a.y(0.48f), a.x(0.12f), a.y(0.16f))
                    cubicTo(a.x(0.20f), a.y(0.16f), a.x(0.34f), a.y(0.14f), a.x(0.5f), a.y(0.06f))
                    close()
                }
                drawPath(shield, color)
                val inner = Path().apply {
                    moveTo(a.x(0.5f), a.y(0.17f))
                    cubicTo(a.x(0.62f), a.y(0.23f), a.x(0.72f), a.y(0.25f), a.x(0.78f), a.y(0.25f))
                    cubicTo(a.x(0.78f), a.y(0.48f), a.x(0.70f), a.y(0.70f), a.x(0.5f), a.y(0.84f))
                    cubicTo(a.x(0.30f), a.y(0.70f), a.x(0.22f), a.y(0.48f), a.x(0.22f), a.y(0.25f))
                    cubicTo(a.x(0.28f), a.y(0.25f), a.x(0.38f), a.y(0.23f), a.x(0.5f), a.y(0.17f))
                    close()
                }
                drawPath(inner, dark.copy(alpha = 0.45f))
                // Check.
                val check = Path().apply {
                    moveTo(a.x(0.36f), a.y(0.50f))
                    lineTo(a.x(0.47f), a.y(0.61f))
                    lineTo(a.x(0.66f), a.y(0.38f))
                }
                drawPath(check, Color.White, style = Stroke(width = a.r(0.075f), cap = StrokeCap.Round))
            }
            GlyphKind.TROPHY -> {
                // Handles.
                drawArc(color, 90f, 180f, false, a.o(0.10f, 0.18f), Size(a.r(0.24f), a.r(0.30f)), style = Stroke(width = a.r(0.065f)))
                drawArc(color, -90f, 180f, false, a.o(0.66f, 0.18f), Size(a.r(0.24f), a.r(0.30f)), style = Stroke(width = a.r(0.065f)))
                // Cup.
                val cup = Path().apply {
                    moveTo(a.x(0.24f), a.y(0.10f))
                    lineTo(a.x(0.76f), a.y(0.10f))
                    cubicTo(a.x(0.76f), a.y(0.38f), a.x(0.66f), a.y(0.55f), a.x(0.5f), a.y(0.58f))
                    cubicTo(a.x(0.34f), a.y(0.55f), a.x(0.24f), a.y(0.38f), a.x(0.24f), a.y(0.10f))
                    close()
                }
                drawPath(cup, color)
                drawPath(starPath(a.o(0.5f, 0.32f), a.r(0.11f), a.r(0.047f)), dark.copy(alpha = 0.75f))
                // Stem + base.
                drawRect(color, a.o(0.44f, 0.56f), Size(a.r(0.12f), a.r(0.16f)))
                drawRoundRect(dark, a.o(0.30f, 0.72f), Size(a.r(0.40f), a.r(0.10f)), CornerRadius(a.r(0.03f), a.r(0.03f)))
                drawRoundRect(color, a.o(0.24f, 0.82f), Size(a.r(0.52f), a.r(0.10f)), CornerRadius(a.r(0.03f), a.r(0.03f)))
            }
            GlyphKind.LOCK -> {
                drawArc(color, 180f, 180f, false, a.o(0.28f, 0.10f), Size(a.r(0.44f), a.r(0.52f)), style = Stroke(width = a.r(0.10f)))
                drawRoundRect(color, a.o(0.16f, 0.42f), Size(a.r(0.68f), a.r(0.50f)), CornerRadius(a.r(0.10f), a.r(0.10f)))
                drawCircle(MidnightArena.Card, a.r(0.085f), a.o(0.5f, 0.62f))
                drawRect(MidnightArena.Card, a.o(0.465f, 0.62f), Size(a.r(0.07f), a.r(0.14f)))
            }
            GlyphKind.LEAF -> {
                val leaf = Path().apply {
                    moveTo(a.x(0.16f), a.y(0.84f))
                    cubicTo(a.x(0.14f), a.y(0.44f), a.x(0.42f), a.y(0.14f), a.x(0.86f), a.y(0.12f))
                    cubicTo(a.x(0.86f), a.y(0.58f), a.x(0.56f), a.y(0.86f), a.x(0.16f), a.y(0.84f))
                    close()
                }
                drawPath(leaf, color)
                val vein = Path().apply {
                    moveTo(a.x(0.20f), a.y(0.80f))
                    quadraticTo(a.x(0.48f), a.y(0.52f), a.x(0.78f), a.y(0.22f))
                }
                drawPath(vein, dark.copy(alpha = 0.7f), style = Stroke(width = a.r(0.040f), cap = StrokeCap.Round))
                line(a, 0.16f, 0.84f, 0.08f, 0.94f, dark, 0.05f)
            }
            GlyphKind.BALANCE -> {
                line(a, 0.5f, 0.14f, 0.5f, 0.78f, color, 0.065f)
                line(a, 0.14f, 0.24f, 0.86f, 0.24f, color, 0.065f)
                drawCircle(color, a.r(0.065f), a.o(0.5f, 0.24f))
                drawCircle(light, a.r(0.030f), a.o(0.5f, 0.24f))
                // Left pan (lower = heavier).
                line(a, 0.14f, 0.24f, 0.05f, 0.52f, color, 0.035f)
                line(a, 0.14f, 0.24f, 0.23f, 0.52f, color, 0.035f)
                drawArc(color, 0f, 180f, true, a.o(0.02f, 0.44f), Size(a.r(0.24f), a.r(0.20f)))
                // Right pan (higher).
                line(a, 0.86f, 0.24f, 0.77f, 0.44f, color, 0.035f)
                line(a, 0.86f, 0.24f, 0.95f, 0.44f, color, 0.035f)
                drawArc(color, 0f, 180f, true, a.o(0.74f, 0.36f), Size(a.r(0.24f), a.r(0.20f)))
                drawRoundRect(color, a.o(0.32f, 0.80f), Size(a.r(0.36f), a.r(0.09f)), CornerRadius(a.r(0.04f), a.r(0.04f)))
            }
            GlyphKind.BOLT -> drawPath(boltPath(a, 0.5f, 0.5f, 0.58f, 0.94f), color)
            GlyphKind.TURTLE -> {
                // Legs + tail.
                drawOval(dark, a.o(0.16f, 0.72f), Size(a.r(0.18f), a.r(0.14f)))
                drawOval(dark, a.o(0.58f, 0.72f), Size(a.r(0.18f), a.r(0.14f)))
                val tail = Path().apply {
                    moveTo(a.x(0.10f), a.y(0.62f))
                    lineTo(a.x(0.02f), a.y(0.70f))
                    lineTo(a.x(0.12f), a.y(0.72f))
                    close()
                }
                drawPath(tail, dark)
                // Shell dome.
                val shell = Path().apply {
                    moveTo(a.x(0.08f), a.y(0.74f))
                    cubicTo(a.x(0.10f), a.y(0.38f), a.x(0.28f), a.y(0.24f), a.x(0.46f), a.y(0.24f))
                    cubicTo(a.x(0.64f), a.y(0.24f), a.x(0.80f), a.y(0.42f), a.x(0.82f), a.y(0.74f))
                    close()
                }
                drawPath(shell, color)
                // Shell plates.
                drawCircle(dark.copy(alpha = 0.55f), a.r(0.11f), a.o(0.45f, 0.48f), style = Stroke(width = a.r(0.030f)))
                drawCircle(dark.copy(alpha = 0.40f), a.r(0.075f), a.o(0.24f, 0.58f), style = Stroke(width = a.r(0.026f)))
                drawCircle(dark.copy(alpha = 0.40f), a.r(0.075f), a.o(0.66f, 0.58f), style = Stroke(width = a.r(0.026f)))
                line(a, 0.08f, 0.74f, 0.82f, 0.74f, dark, 0.045f)
                // Head.
                drawCircle(light, a.r(0.115f), a.o(0.88f, 0.58f))
                drawCircle(MidnightArena.OnPrimary, a.r(0.022f), a.o(0.915f, 0.545f))
            }
            GlyphKind.RABBIT -> {
                // Ears.
                val earBack = Path().apply {
                    moveTo(a.x(0.58f), a.y(0.34f))
                    cubicTo(a.x(0.50f), a.y(0.10f), a.x(0.56f), a.y(0.02f), a.x(0.63f), a.y(0.04f))
                    cubicTo(a.x(0.70f), a.y(0.08f), a.x(0.70f), a.y(0.24f), a.x(0.68f), a.y(0.36f))
                    close()
                }
                drawPath(earBack, dark)
                val earFront = Path().apply {
                    moveTo(a.x(0.68f), a.y(0.32f))
                    cubicTo(a.x(0.66f), a.y(0.06f), a.x(0.76f), a.y(0.0f), a.x(0.82f), a.y(0.04f))
                    cubicTo(a.x(0.87f), a.y(0.10f), a.x(0.82f), a.y(0.26f), a.x(0.78f), a.y(0.36f))
                    close()
                }
                drawPath(earFront, color)
                val earInner = Path().apply {
                    moveTo(a.x(0.72f), a.y(0.28f))
                    cubicTo(a.x(0.72f), a.y(0.10f), a.x(0.78f), a.y(0.06f), a.x(0.80f), a.y(0.10f))
                    cubicTo(a.x(0.81f), a.y(0.16f), a.x(0.78f), a.y(0.24f), a.x(0.76f), a.y(0.30f))
                    close()
                }
                drawPath(earInner, MidnightArena.Rose.copy(alpha = 0.75f))
                // Body + head.
                drawOval(color, a.o(0.10f, 0.46f), Size(a.r(0.62f), a.r(0.42f)))
                drawCircle(color, a.r(0.17f), a.o(0.72f, 0.44f))
                // Tail puff + hind foot.
                drawCircle(Color.White, a.r(0.10f), a.o(0.12f, 0.56f))
                drawOval(dark, a.o(0.28f, 0.80f), Size(a.r(0.34f), a.r(0.11f)))
                drawOval(dark, a.o(0.66f, 0.78f), Size(a.r(0.16f), a.r(0.10f)))
                drawCircle(MidnightArena.OnPrimary, a.r(0.028f), a.o(0.77f, 0.41f))
                drawCircle(MidnightArena.Rose, a.r(0.022f), a.o(0.885f, 0.47f))
            }
            GlyphKind.CHEETAH -> {
                // Tail sweeping up.
                val tail = Path().apply {
                    moveTo(a.x(0.14f), a.y(0.42f))
                    quadraticTo(a.x(0.02f), a.y(0.30f), a.x(0.06f), a.y(0.12f))
                }
                drawPath(tail, color, style = Stroke(width = a.r(0.065f), cap = StrokeCap.Round))
                drawCircle(dark, a.r(0.045f), a.o(0.06f, 0.11f))
                // Sleek body.
                val body = Path().apply {
                    moveTo(a.x(0.12f), a.y(0.46f))
                    cubicTo(a.x(0.24f), a.y(0.32f), a.x(0.52f), a.y(0.28f), a.x(0.72f), a.y(0.34f))
                    cubicTo(a.x(0.82f), a.y(0.38f), a.x(0.82f), a.y(0.50f), a.x(0.72f), a.y(0.54f))
                    cubicTo(a.x(0.50f), a.y(0.60f), a.x(0.24f), a.y(0.58f), a.x(0.14f), a.y(0.54f))
                    cubicTo(a.x(0.09f), a.y(0.52f), a.x(0.09f), a.y(0.49f), a.x(0.12f), a.y(0.46f))
                    close()
                }
                drawPath(body, color)
                // Legs mid-stride.
                line(a, 0.24f, 0.54f, 0.12f, 0.80f, color, 0.075f)
                line(a, 0.32f, 0.56f, 0.38f, 0.82f, dark, 0.070f)
                line(a, 0.64f, 0.54f, 0.82f, 0.76f, color, 0.075f)
                line(a, 0.56f, 0.56f, 0.50f, 0.84f, dark, 0.070f)
                // Head + ear.
                drawCircle(color, a.r(0.135f), a.o(0.82f, 0.36f))
                val ear = Path().apply {
                    moveTo(a.x(0.74f), a.y(0.27f))
                    lineTo(a.x(0.76f), a.y(0.16f))
                    lineTo(a.x(0.84f), a.y(0.24f))
                    close()
                }
                drawPath(ear, dark)
                drawOval(light, a.o(0.82f, 0.38f), Size(a.r(0.15f), a.r(0.11f)))
                drawCircle(MidnightArena.OnPrimary, a.r(0.024f), a.o(0.86f, 0.34f))
                drawCircle(MidnightArena.OnPrimary, a.r(0.020f), a.o(0.95f, 0.42f))
                // Spots.
                for ((sx, sy) in listOf(0.30f to 0.42f, 0.45f to 0.38f, 0.58f to 0.44f, 0.38f to 0.50f, 0.66f to 0.38f)) {
                    drawCircle(dark.copy(alpha = 0.8f), a.r(0.028f), a.o(sx, sy))
                }
            }
            GlyphKind.DUMBBELL -> {
                line(a, 0.22f, 0.5f, 0.78f, 0.5f, color, 0.11f)
                // Plates: tall outer, shorter inner, both sides.
                drawRoundRect(color, a.o(0.06f, 0.20f), Size(a.r(0.13f), a.r(0.60f)), CornerRadius(a.r(0.05f), a.r(0.05f)))
                drawRoundRect(dark, a.o(0.21f, 0.30f), Size(a.r(0.11f), a.r(0.40f)), CornerRadius(a.r(0.045f), a.r(0.045f)))
                drawRoundRect(color, a.o(0.81f, 0.20f), Size(a.r(0.13f), a.r(0.60f)), CornerRadius(a.r(0.05f), a.r(0.05f)))
                drawRoundRect(dark, a.o(0.68f, 0.30f), Size(a.r(0.11f), a.r(0.40f)), CornerRadius(a.r(0.045f), a.r(0.045f)))
            }
            GlyphKind.PATH -> {
                // Winding dashed route between two nodes.
                val route = Path().apply {
                    moveTo(a.x(0.18f), a.y(0.84f))
                    cubicTo(a.x(0.18f), a.y(0.58f), a.x(0.82f), a.y(0.66f), a.x(0.82f), a.y(0.40f))
                    cubicTo(a.x(0.82f), a.y(0.26f), a.x(0.66f), a.y(0.20f), a.x(0.56f), a.y(0.18f))
                }
                drawPath(
                    route, color,
                    style = Stroke(
                        width = a.r(0.055f), cap = StrokeCap.Round,
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                            floatArrayOf(a.r(0.09f), a.r(0.07f)),
                        ),
                    ),
                )
                drawCircle(color, a.r(0.085f), a.o(0.18f, 0.84f))
                drawCircle(MidnightArena.Card, a.r(0.038f), a.o(0.18f, 0.84f))
                // Flag node at the end.
                line(a, 0.54f, 0.30f, 0.54f, 0.06f, Color.White.copy(alpha = 0.9f), 0.045f)
                val flag = Path().apply {
                    moveTo(a.x(0.54f), a.y(0.06f))
                    lineTo(a.x(0.78f), a.y(0.13f))
                    lineTo(a.x(0.54f), a.y(0.20f))
                    close()
                }
                drawPath(flag, color)
            }
            GlyphKind.TARGET -> {
                drawCircle(color, a.r(0.46f), a.o(0.5f, 0.5f))
                drawCircle(Color.White, a.r(0.34f), a.o(0.5f, 0.5f))
                drawCircle(color, a.r(0.22f), a.o(0.5f, 0.5f))
                drawCircle(Color.White, a.r(0.11f), a.o(0.5f, 0.5f))
                // Arrow in the bullseye.
                line(a, 0.88f, 0.12f, 0.52f, 0.48f, MidnightArena.Lime, 0.055f)
                val fletch = Path().apply {
                    moveTo(a.x(0.88f), a.y(0.12f))
                    lineTo(a.x(0.72f), a.y(0.12f))
                    lineTo(a.x(0.82f), a.y(0.22f))
                    close()
                }
                drawPath(fletch, MidnightArena.Lime)
                val fletch2 = Path().apply {
                    moveTo(a.x(0.88f), a.y(0.12f))
                    lineTo(a.x(0.88f), a.y(0.28f))
                    lineTo(a.x(0.78f), a.y(0.18f))
                    close()
                }
                drawPath(fletch2, shade(MidnightArena.Lime, -0.25f))
            }
            GlyphKind.CLOCK -> {
                drawCircle(color.copy(alpha = 0.18f), a.r(0.45f), a.o(0.5f, 0.5f))
                drawCircle(color, a.r(0.45f), a.o(0.5f, 0.5f), style = Stroke(width = a.r(0.075f)))
                for (i in 0 until 12) {
                    val angle = i * PI / 6
                    val inner = if (i % 3 == 0) 0.34f else 0.385f
                    line(
                        a,
                        0.5f + inner * cos(angle).toFloat(), 0.5f + inner * sin(angle).toFloat(),
                        0.5f + 0.42f * cos(angle).toFloat(), 0.5f + 0.42f * sin(angle).toFloat(),
                        color.copy(alpha = 0.7f), 0.030f,
                    )
                }
                line(a, 0.5f, 0.5f, 0.5f, 0.24f, Color.White, 0.060f)
                line(a, 0.5f, 0.5f, 0.68f, 0.60f, Color.White, 0.060f)
                drawCircle(color, a.r(0.050f), a.o(0.5f, 0.5f))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Strength flames & difficulty dots
// ---------------------------------------------------------------------------

/** Five flame slots showing rival strength: filled = ceil(tier * 5 / 8). */
@Composable
fun StrengthFlames(tier: Int, modifier: Modifier = Modifier) {
    val filled = ceil(tier.coerceIn(1, 8) * 5f / 8f).toInt()
    Canvas(
        modifier = modifier
            .defaultMinSize(minWidth = 110.dp, minHeight = 22.dp)
            .semantics { contentDescription = "Strength $filled of 5 flames" },
    ) {
        val slotW = size.width / 5f
        val h = min(size.height, slotW * 1.25f)
        val a = Art(size.width, size.height)
        for (i in 0 until 5) {
            val cy = 0.52f
            val color = when {
                i >= filled -> MidnightArena.Elevated
                i < 2 -> Color(0xFFFBBF24)
                i < 4 -> Color(0xFFFB923C)
                else -> MidnightArena.Rose
            }
            val core = if (i < filled) {
                Color.White.copy(alpha = 0.85f)
            } else {
                MidnightArena.Faint.copy(alpha = 0.35f)
            }
            // Flame sized in pixels, expressed through the art space.
            val wFrac = (slotW * 0.78f) / a.s
            val hFrac = h / a.s
            val cxFrac = (slotW * (i + 0.5f) - (size.width - a.s) / 2f) / a.s
            val cyFrac = (size.height * cy - (size.height - a.s) / 2f) / a.s
            drawFlame(a, cxFrac, cyFrac, wFrac, hFrac, color, core)
        }
    }
}

/** Filled difficulty dots; colour heats up with level. */
@Composable
fun DifficultyDots(level: Int, modifier: Modifier = Modifier, max: Int = 5) {
    val filled = level.coerceIn(0, max)
    val color = when {
        level <= 2 -> MidnightArena.Lime
        level == 3 -> Color(0xFFFBBF24)
        else -> MidnightArena.Rose
    }
    Canvas(
        modifier = modifier
            .defaultMinSize(minWidth = (max * 18).dp, minHeight = 14.dp)
            .semantics { contentDescription = "Difficulty $filled of $max" },
    ) {
        val slotW = size.width / max
        val radius = min(size.height, slotW) * 0.34f
        for (i in 0 until max) {
            val center = Offset(slotW * (i + 0.5f), size.height / 2f)
            if (i < filled) {
                drawCircle(color, radius, center)
            } else {
                drawCircle(
                    MidnightArena.Faint.copy(alpha = 0.55f), radius, center,
                    style = Stroke(width = radius * 0.32f),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Backdrop & victory burst
// ---------------------------------------------------------------------------

/**
 * Quiet dangal-pit backdrop: concentric mat rings and faint rays in
 * [accent]. Fills the given size; put it behind a hero, never as chrome.
 */
@Composable
fun ArenaBackdrop(modifier: Modifier = Modifier, accent: Color = MidnightArena.Lime) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height * 0.56f
        val maxR = size.width * 0.72f
        // Faint rays.
        val rays = 24
        for (i in 0 until rays) {
            if (i % 2 != 0) continue
            val a0 = i * 2.0 * PI / rays
            val a1 = (i + 1) * 2.0 * PI / rays
            val wedge = Path().apply {
                moveTo(cx, cy)
                lineTo(cx + maxR * cos(a0).toFloat(), cy + maxR * sin(a0).toFloat())
                lineTo(cx + maxR * cos(a1).toFloat(), cy + maxR * sin(a1).toFloat())
                close()
            }
            drawPath(wedge, accent.copy(alpha = 0.035f))
        }
        // Mat rings, widest faintest.
        for ((frac, alpha, widthDp) in listOf(
            Triple(1.0f, 0.05f, 1.5f),
            Triple(0.78f, 0.08f, 1.5f),
            Triple(0.56f, 0.13f, 2f),
            Triple(0.34f, 0.20f, 2.5f),
        )) {
            drawCircle(
                accent.copy(alpha = alpha), maxR * frac, Offset(cx, cy),
                style = Stroke(width = widthDp.dp.toPx()),
            )
        }
        drawCircle(accent.copy(alpha = 0.30f), 3.dp.toPx(), Offset(cx, cy))
    }
}

private data class BurstParticle(
    val angle: Float,
    val distance: Float,
    val size: Float,
    val color: Color,
    val shape: Int,
    val spin: Float,
)

private val BurstParticles: List<BurstParticle> = run {
    val palette = listOf(
        MidnightArena.Lime, MidnightArena.Gold, MidnightArena.Cyan,
        MidnightArena.Rose, Color(0xFFA78BFA), Color.White,
    )
    // Deterministic pseudo-random spread (stable across recompositions).
    var seed = 42L
    fun next(): Float {
        seed = seed * 6364136223846793005L + 1442695040888963407L
        return ((seed ushr 33) % 1000L) / 1000f
    }
    List(72) { i ->
        BurstParticle(
            angle = (i / 72f) * 2f * PI.toFloat() + next() * 0.35f,
            distance = 0.30f + next() * 0.68f,
            size = 0.014f + next() * 0.026f,
            color = palette[i % palette.size],
            shape = i % 3,
            spin = next() * 360f,
        )
    }
}

/**
 * Confetti / star burst for a win; muted falling dots for a loss.
 * Static mid-burst frame when [animate] is false or reduced motion is on.
 */
@Composable
fun VictoryBurst(
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    victory: Boolean = true,
) {
    val reducedMotion = LocalReducedMotion.current
    val progress = remember(victory) { Animatable(if (animate && !reducedMotion) 0f else 0.7f) }
    LaunchedEffect(victory, animate, reducedMotion) {
        if (animate && !reducedMotion) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMillis = 1500, easing = FastOutSlowInEasing))
        } else {
            progress.snapTo(0.7f)
        }
    }
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = if (victory) "Victory burst" else "Defeat" },
    ) {
        val a = art()
        val p = progress.value
        if (victory) {
            val alpha = when {
                p < 0.12f -> p / 0.12f
                p > 0.65f -> 1f - (p - 0.65f) / 0.35f
                else -> 1f
            }.coerceIn(0f, 1f)
            // Central star flash early in the burst.
            if (p < 0.45f) {
                val starScale = 0.10f + p * 0.55f
                drawPath(
                    starPath(a.o(0.5f, 0.5f), a.r(starScale), a.r(starScale * 0.42f), points = 8),
                    MidnightArena.Lime.copy(alpha = (0.45f - p) * 0.9f),
                )
            }
            for (particle in BurstParticles) {
                val dist = particle.distance * 0.48f * FastOutSlowInEasing.transform(p)
                val gravity = p * p * 0.16f
                val cx = 0.5f + dist * cos(particle.angle)
                val cy = 0.5f + dist * sin(particle.angle) + gravity
                val color = particle.color.copy(alpha = alpha)
                when (particle.shape) {
                    0 -> drawCircle(color, a.r(particle.size * 0.7f), a.o(cx, cy))
                    1 -> rotate(particle.spin + p * 260f, a.o(cx, cy)) {
                        drawRect(
                            color,
                            a.o(cx - particle.size * 0.5f, cy - particle.size * 0.28f),
                            Size(a.r(particle.size), a.r(particle.size * 0.56f)),
                        )
                    }
                    else -> drawPath(
                        starPath(a.o(cx, cy), a.r(particle.size), a.r(particle.size * 0.45f), points = 4),
                        color,
                    )
                }
            }
        } else {
            // Muted dots drifting down.
            for ((i, particle) in BurstParticles.take(36).withIndex()) {
                val startX = 0.08f + (i % 9) * 0.105f + (particle.spin % 0.03f)
                val startY = 0.10f + (i / 9) * 0.16f
                val cy = startY + p * 0.45f
                val alpha = (1f - p * 0.75f).coerceIn(0f, 1f) * 0.55f
                drawCircle(
                    MidnightArena.Faint.copy(alpha = alpha),
                    a.r(particle.size * 0.55f),
                    a.o(startX, cy),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Race track
// ---------------------------------------------------------------------------

/**
 * Two-lane race: you (lime bolt disc) vs the rival character, finish
 * flag at the right. Fractions animate smoothly unless [animate] is
 * false or reduced motion is on.
 */
@Composable
fun RaceTrack(
    playerFraction: Float,
    rivalFraction: Float,
    rivalTier: Int,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    val reducedMotion = LocalReducedMotion.current
    val spec = if (animate && !reducedMotion) {
        tween<Float>(durationMillis = 550, easing = FastOutSlowInEasing)
    } else {
        snap<Float>()
    }
    val player by animateFloatAsState(playerFraction.coerceIn(0f, 1f), spec, label = "racePlayer")
    val rival by animateFloatAsState(rivalFraction.coerceIn(0f, 1f), spec, label = "raceRival")
    val rivalName = botTier(rivalTier).name
    BoxWithConstraints(
        modifier = modifier
            .defaultMinSize(minWidth = 200.dp, minHeight = 88.dp)
            .semantics {
                contentDescription =
                    "Race: you ${(playerFraction.coerceIn(0f, 1f) * 100).roundToInt()} percent, " +
                        "$rivalName ${(rivalFraction.coerceIn(0f, 1f) * 100).roundToInt()} percent"
            },
    ) {
        val marker = 38.dp
        val trackWidth = maxWidth - marker - 14.dp
        Canvas(modifier = Modifier.fillMaxSize()) {
            val laneH = size.height * 0.36f
            val laneGap = size.height * 0.10f
            val topY = (size.height - laneH * 2 - laneGap) / 2f
            val laneColors = listOf(MidnightArena.Lime, botTier(rivalTier).hue)
            for (lane in 0..1) {
                val y = topY + lane * (laneH + laneGap)
                drawRoundRect(
                    color = laneColors[lane].copy(alpha = 0.10f),
                    topLeft = Offset(0f, y),
                    size = Size(size.width, laneH),
                    cornerRadius = CornerRadius(laneH / 2f, laneH / 2f),
                )
                // Progress fill up to the marker.
                val fraction = if (lane == 0) player else rival
                val fillW = marker.toPx() / 2f + fraction * trackWidth.toPx()
                drawRoundRect(
                    color = laneColors[lane].copy(alpha = 0.28f),
                    topLeft = Offset(0f, y),
                    size = Size(fillW, laneH),
                    cornerRadius = CornerRadius(laneH / 2f, laneH / 2f),
                )
                // Dashed centre line.
                var dashX = 10.dp.toPx()
                while (dashX < size.width - 16.dp.toPx()) {
                    drawLine(
                        Color.White.copy(alpha = 0.22f),
                        Offset(dashX, y + laneH / 2f),
                        Offset(dashX + 10.dp.toPx(), y + laneH / 2f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    dashX += 20.dp.toPx()
                }
            }
            // Checkered finish column.
            val finishX = size.width - 12.dp.toPx()
            val cell = 6.dp.toPx()
            var row = 0
            var fy = topY
            while (fy < topY + laneH * 2 + laneGap) {
                for (col in 0..1) {
                    if ((row + col) % 2 == 0) {
                        drawRect(
                            Color.White.copy(alpha = 0.8f),
                            Offset(finishX + col * cell, fy),
                            Size(cell, cell),
                        )
                    }
                }
                fy += cell
                row++
            }
        }
        // Player marker: lime bolt disc.
        Box(
            modifier = Modifier
                .offset(x = trackWidth * player, y = maxHeight * 0.09f)
                .size(marker)
                .clip(CircleShape)
                .background(MidnightArena.Lime)
                .border(2.dp, MidnightArena.Bg, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(GlyphKind.BOLT, modifier = Modifier.size(marker * 0.58f), tint = MidnightArena.OnPrimary)
        }
        // Rival marker: the character.
        RivalAvatar(
            tier = rivalTier,
            modifier = Modifier
                .offset(x = trackWidth * rival, y = maxHeight * 0.55f)
                .size(marker),
        )
    }
}

// ---------------------------------------------------------------------------
// Rings
// ---------------------------------------------------------------------------

private fun DrawScope.drawProgressRing(fraction: Float, color: Color, strokeFrac: Float = 0.10f) {
    val stroke = size.minDimension * strokeFrac
    val inset = stroke / 2f
    val arcSize = Size(size.width - stroke, size.height - stroke)
    drawArc(
        color = MidnightArena.Elevated,
        startAngle = -90f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = arcSize,
        style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
    val clamped = fraction.coerceIn(0f, 1f)
    if (clamped > 0f) {
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 360f * clamped,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

/** Fraction timer ring with optional centre text (e.g. "0:42"). */
@Composable
fun TimerRing(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = MidnightArena.Lime,
    centerText: String? = null,
) {
    val reducedMotion = LocalReducedMotion.current
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) {
            snap<Float>()
        } else {
            tween(durationMillis = 300, easing = LinearEasing)
        },
        label = "timerRingFraction",
    )
    BoxWithConstraints(
        modifier = modifier
            .defaultMinSize(minWidth = 64.dp, minHeight = 64.dp)
            .semantics {
                contentDescription = centerText
                    ?: "Time ${(fraction.coerceIn(0f, 1f) * 100).roundToInt()} percent left"
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) { drawProgressRing(animated, color, 0.085f) }
        if (centerText != null) {
            Text(
                text = centerText,
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = (min(maxWidth.value, maxHeight.value) * 0.30f).sp,
                color = MidnightArena.Text,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Quest ring with a glyph centre; done turns lime with a check. */
@Composable
fun QuestRing(
    fraction: Float,
    kind: GlyphKind,
    modifier: Modifier = Modifier,
    done: Boolean = false,
) {
    val reducedMotion = LocalReducedMotion.current
    val animated by animateFloatAsState(
        targetValue = if (done) 1f else fraction.coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) {
            snap<Float>()
        } else {
            tween(durationMillis = 600, easing = FastOutSlowInEasing)
        },
        label = "questRingGlyph",
    )
    BoxWithConstraints(
        modifier = modifier
            .defaultMinSize(minWidth = 52.dp, minHeight = 52.dp)
            .semantics {
                contentDescription = if (done) {
                    "Quest complete"
                } else {
                    "Quest ${(fraction.coerceIn(0f, 1f) * 100).roundToInt()} percent complete"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawProgressRing(animated, MidnightArena.Lime, 0.11f)
        }
        val glyphSize = minOf(maxWidth, maxHeight) * 0.44f
        if (done) {
            Canvas(modifier = Modifier.size(glyphSize)) {
                val a = art()
                val check = Path().apply {
                    moveTo(a.x(0.14f), a.y(0.54f))
                    lineTo(a.x(0.40f), a.y(0.80f))
                    lineTo(a.x(0.88f), a.y(0.22f))
                }
                drawPath(
                    check, MidnightArena.Lime,
                    style = Stroke(width = a.r(0.16f), cap = StrokeCap.Round),
                )
            }
        } else {
            Glyph(
                kind,
                modifier = Modifier.size(glyphSize),
                tint = if (fraction > 0f) MidnightArena.Text else MidnightArena.Faint,
            )
        }
    }
}

/** Category progress ring in the category colour, optional centre text. */
@Composable
fun CategoryRing(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    centerText: String? = null,
) {
    val reducedMotion = LocalReducedMotion.current
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = if (reducedMotion) {
            snap<Float>()
        } else {
            tween(durationMillis = 700, easing = FastOutSlowInEasing)
        },
        label = "categoryRing",
    )
    BoxWithConstraints(
        modifier = modifier
            .defaultMinSize(minWidth = 72.dp, minHeight = 72.dp)
            .semantics {
                contentDescription = centerText
                    ?: "${(fraction.coerceIn(0f, 1f) * 100).roundToInt()} percent"
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) { drawProgressRing(animated, color, 0.10f) }
        if (centerText != null) {
            Text(
                text = centerText,
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = (min(maxWidth.value, maxHeight.value) * 0.28f).sp,
                color = color,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Path node (Seedhi ladder)
// ---------------------------------------------------------------------------

enum class PathNodeState { DONE, CURRENT, LOCKED }

/**
 * Ladder node: done = lime check, current = pulsing ring (static under
 * reduced motion), locked = dim lock. Stars sit under the node, label
 * under the stars. Whole node is the touch target when clickable.
 */
@Composable
fun PathNode(
    state: PathNodeState,
    label: String,
    modifier: Modifier = Modifier,
    stars: Int = 0,
    onClick: (() -> Unit)? = null,
) {
    val reducedMotion = LocalReducedMotion.current
    val pulse = if (state == PathNodeState.CURRENT && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "pathNodePulse")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "pathNodePulseValue",
        )
        value
    } else {
        0f
    }
    val stateText = when (state) {
        PathNodeState.DONE -> "done"
        PathNodeState.CURRENT -> "current"
        PathNodeState.LOCKED -> "locked"
    }
    var columnModifier = modifier
        .defaultMinSize(minWidth = 72.dp, minHeight = 48.dp)
        .semantics { contentDescription = "$label, $stateText" }
    if (onClick != null) {
        columnModifier = columnModifier.clickable(role = Role.Button, onClick = onClick)
    }
    Column(
        modifier = columnModifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(64.dp)) {
                val a = art()
                if (state == PathNodeState.CURRENT) {
                    // Expanding pulse ring; static halo under reduced motion.
                    val pulseRadius = if (reducedMotion) 0.47f else 0.40f + pulse * 0.09f
                    val pulseAlpha = if (reducedMotion) 0.55f else (1f - pulse) * 0.65f
                    drawCircle(
                        MidnightArena.Lime.copy(alpha = pulseAlpha),
                        a.r(pulseRadius), a.o(0.5f, 0.5f),
                        style = Stroke(width = a.r(0.035f)),
                    )
                }
                when (state) {
                    PathNodeState.DONE -> {
                        drawCircle(MidnightArena.Lime, a.r(0.38f), a.o(0.5f, 0.5f))
                        drawCircle(
                            shade(MidnightArena.Lime, -0.25f), a.r(0.38f), a.o(0.5f, 0.5f),
                            style = Stroke(width = a.r(0.030f)),
                        )
                    }
                    PathNodeState.CURRENT -> {
                        drawCircle(MidnightArena.Elevated, a.r(0.38f), a.o(0.5f, 0.5f))
                        drawCircle(
                            MidnightArena.Lime, a.r(0.38f), a.o(0.5f, 0.5f),
                            style = Stroke(width = a.r(0.045f)),
                        )
                    }
                    PathNodeState.LOCKED -> {
                        drawCircle(MidnightArena.Card, a.r(0.38f), a.o(0.5f, 0.5f))
                        drawCircle(
                            MidnightArena.Border, a.r(0.38f), a.o(0.5f, 0.5f),
                            style = Stroke(width = a.r(0.025f)),
                        )
                    }
                }
            }
            when (state) {
                PathNodeState.DONE -> Canvas(modifier = Modifier.size(30.dp)) {
                    val a = art()
                    val check = Path().apply {
                        moveTo(a.x(0.14f), a.y(0.54f))
                        lineTo(a.x(0.40f), a.y(0.80f))
                        lineTo(a.x(0.88f), a.y(0.22f))
                    }
                    drawPath(
                        check, MidnightArena.OnPrimary,
                        style = Stroke(width = a.r(0.17f), cap = StrokeCap.Round),
                    )
                }
                PathNodeState.CURRENT -> Glyph(
                    GlyphKind.BOLT,
                    modifier = Modifier.size(30.dp),
                    tint = MidnightArena.Lime,
                )
                PathNodeState.LOCKED -> Glyph(
                    GlyphKind.LOCK,
                    modifier = Modifier.size(26.dp),
                    tint = MidnightArena.Faint,
                )
            }
        }
        if (stars > 0 || state == PathNodeState.DONE) {
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (i in 0 until 3) {
                    Glyph(
                        GlyphKind.STAR,
                        modifier = Modifier.size(14.dp),
                        tint = if (i < stars) {
                            Color(0xFFFBBF24)
                        } else {
                            MidnightArena.Elevated
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            fontFamily = Barlow,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = when (state) {
                PathNodeState.DONE -> MidnightArena.Text
                PathNodeState.CURRENT -> MidnightArena.Lime
                PathNodeState.LOCKED -> MidnightArena.Faint
            },
            textAlign = TextAlign.Center,
        )
    }
}

// ---------------------------------------------------------------------------
// Count-up, combo flame, medallion
// ---------------------------------------------------------------------------

/**
 * Animated count-up in Barlow Condensed with tabular figures and
 * thousands separators. Jumps straight to [value] when [animate] is
 * false or reduced motion is on.
 */
@Composable
fun CountUpNumber(
    value: Int,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 32.sp,
    color: Color = Color.Unspecified,
    animate: Boolean = true,
) {
    val reducedMotion = LocalReducedMotion.current
    val animated = remember { Animatable(0f) }
    LaunchedEffect(value, animate, reducedMotion) {
        if (animate && !reducedMotion) {
            animated.animateTo(
                targetValue = value.toFloat(),
                animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            )
        } else {
            animated.snapTo(value.toFloat())
        }
    }
    Text(
        text = formatCount(animated.value.roundToInt()),
        fontFamily = BarlowCondensed,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize,
        color = if (color == Color.Unspecified) MidnightArena.Text else color,
        modifier = modifier.semantics { contentDescription = formatCount(value) },
    )
}

/** Combo flame that grows and heats up with the combo; "xN" from 2 up. */
@Composable
fun ComboFlame(combo: Int, modifier: Modifier = Modifier) {
    val flameSize = (24 + min(combo, 12) * 2).dp
    val color = when {
        combo >= 8 -> MidnightArena.Rose
        combo >= 4 -> Color(0xFFFB923C)
        combo >= 2 -> Color(0xFFFBBF24)
        else -> MidnightArena.Faint
    }
    Row(
        modifier = modifier.semantics {
            contentDescription = if (combo >= 2) "Combo times $combo" else "No combo"
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Glyph(GlyphKind.FLAME, modifier = Modifier.size(flameSize), tint = color)
        if (combo >= 2) {
            Text(
                text = "x$combo",
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = (18 + min(combo, 12)).sp,
                color = color,
            )
        }
    }
}

/**
 * Badge medallion: earned = gold disc, dark glyph, ribbon tails;
 * unearned = dim silhouette disc.
 */
@Composable
fun Medallion(kind: GlyphKind, earned: Boolean, modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier = modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 64.dp)
            .semantics {
                contentDescription =
                    "${glyphDescription(kind)} badge, ${if (earned) "earned" else "not earned"}"
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        val disc = minOf(maxWidth, maxHeight * 0.82f)
        Canvas(modifier = Modifier.size(maxWidth, maxHeight)) {
            val a = Art(size.width, size.height)
            val cx = 0.5f
            val discCy = ((disc.toPx() / 2f) - (size.height - a.s) / 2f) / a.s
            val discR = (disc.toPx() / 2f) / a.s
            // Ribbon tails behind the disc.
            val ribbonColor = if (earned) MidnightArena.Rose else MidnightArena.Elevated
            for (side in listOf(-1f, 1f)) {
                val ribbon = Path().apply {
                    moveTo(a.x(cx + side * discR * 0.25f), a.y(discCy + discR * 0.55f))
                    lineTo(a.x(cx + side * discR * 0.85f), a.y(discCy + discR * 0.75f))
                    lineTo(a.x(cx + side * discR * 0.70f), a.y(discCy + discR * 1.55f))
                    lineTo(a.x(cx + side * discR * 0.42f), a.y(discCy + discR * 1.32f))
                    lineTo(a.x(cx + side * discR * 0.18f), a.y(discCy + discR * 1.55f))
                    close()
                }
                drawPath(ribbon, if (side < 0) shade(ribbonColor, -0.18f) else ribbonColor)
            }
            // Disc.
            if (earned) {
                drawCircle(MidnightArena.Gold, a.r(discR), a.o(cx, discCy))
                drawCircle(
                    shade(MidnightArena.Gold, -0.28f), a.r(discR), a.o(cx, discCy),
                    style = Stroke(width = a.r(discR * 0.10f)),
                )
                drawCircle(
                    shade(MidnightArena.Gold, 0.35f).copy(alpha = 0.8f),
                    a.r(discR * 0.78f), a.o(cx, discCy),
                    style = Stroke(width = a.r(discR * 0.05f)),
                )
                // Rim studs.
                for (i in 0 until 12) {
                    val angle = i * PI / 6
                    drawCircle(
                        shade(MidnightArena.Gold, -0.30f),
                        a.r(discR * 0.045f),
                        a.o(
                            cx + discR * 0.90f * cos(angle).toFloat(),
                            discCy + discR * 0.90f * sin(angle).toFloat(),
                        ),
                    )
                }
            } else {
                drawCircle(MidnightArena.Elevated, a.r(discR), a.o(cx, discCy))
                drawCircle(
                    MidnightArena.Border, a.r(discR), a.o(cx, discCy),
                    style = Stroke(width = a.r(discR * 0.07f)),
                )
            }
        }
        Box(
            modifier = Modifier
                .width(disc)
                .height(disc),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(
                kind,
                modifier = Modifier.size(disc * 0.52f),
                tint = if (earned) Color(0xFF4A2E00) else MidnightArena.Faint,
            )
        }
    }
}
