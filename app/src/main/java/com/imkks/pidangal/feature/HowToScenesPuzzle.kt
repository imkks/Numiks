package com.imkks.pidangal.feature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.imkks.pidangal.design.BarlowCondensed
import com.imkks.pidangal.design.GameMotif
import com.imkks.pidangal.design.MidnightArena
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Animated how-to mini-scenes for the puzzle / memory Arena games and the
 * Seedhi puzzle types. Teach by showing: every scene is a tiny worked
 * example driven by [progress] (0..1, looping; the scaffold pins it at 1f
 * for reduced motion, so the final frame of every step must read as a
 * finished picture). Canvas only — no binaries, no emoji.
 *
 * Step captions live in HowToPlay.kt; the three steps per game here match
 * those captions in order.
 */

@Composable
internal fun PuzzleHowToScene(game: String, step: Int, progress: Float, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val s = step.coerceIn(0, 2)
    val p = progress.coerceIn(0f, 1f)
    when (game) {
        "crossmath", "kenken", "math_maze", "sudoku", "mindsnap", "pinball_recall", "hex" ->
            Canvas(modifier) {
                when (game) {
                    "crossmath" -> pzCrossMath(s, p, measurer)
                    "kenken" -> pzKenKen(s, p, measurer)
                    "math_maze" -> pzMathMaze(s, p, measurer)
                    "sudoku" -> pzSudoku(s, p, measurer)
                    "mindsnap" -> pzMindSnap(s, p)
                    "pinball_recall" -> pzPinball(s, p, measurer)
                    else -> pzHex(s, p)
                }
            }
        else -> Box(modifier, contentAlignment = Alignment.Center) {
            GameMotif(gameId = game, modifier = Modifier.size(150.dp))
        }
    }
}

@Composable
internal fun SeedhiHowToScene(type: String, step: Int, progress: Float, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val s = step.coerceIn(0, 2)
    val p = progress.coerceIn(0f, 1f)
    when (type) {
        "queens", "tango", "zip", "sudoku_mini", "flip_match" ->
            Canvas(modifier) {
                when (type) {
                    "queens" -> pzQueens(s, p)
                    "tango" -> pzTango(s, p, measurer)
                    "zip" -> pzZip(s, p, measurer)
                    "sudoku_mini" -> pzSudoku(s, p, measurer)
                    else -> pzFlipMatch(s, p)
                }
            }
        else -> Box(modifier, contentAlignment = Alignment.Center) {
            GameMotif(gameId = type, modifier = Modifier.size(150.dp))
        }
    }
}

// ---------------------------------------------------------------------------
// Shared drawing helpers (pz- prefixed, file-private: builder 2's math scenes
// share this package).
// ---------------------------------------------------------------------------

/** Local progress inside [a]..[b], smoothstepped. */
private fun seg(p: Float, a: Float, b: Float): Float {
    val t = ((p - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Staggered appearance of item [i] of [n] inside [a]..[b]. */
private fun stagger(p: Float, i: Int, n: Int, a: Float = 0.08f, b: Float = 0.92f): Float {
    if (n <= 1) return seg(p, a, b)
    val slot = (b - a) / n
    return seg(p, a + i * slot, a + i * slot + slot * 1.6f)
}

private class PzBoard(val origin: Offset, val pitch: Float, val rows: Int, val cols: Int) {
    val cell: Float get() = pitch * 0.92f
    val width: Float get() = pitch * cols
    val height: Float get() = pitch * rows
    fun center(r: Int, c: Int): Offset =
        Offset(origin.x + (c + 0.5f) * pitch, origin.y + (r + 0.5f) * pitch)
}

private fun DrawScope.pzBoard(
    rows: Int,
    cols: Int,
    topReserve: Float = 0f,
    bottomReserve: Float = 0f,
    widthFrac: Float = 0.94f,
): PzBoard {
    val availH = size.height - topReserve - bottomReserve
    val pitch = min(size.width * widthFrac / cols, availH / rows)
    val origin = Offset(
        (size.width - pitch * cols) / 2f,
        topReserve + (availH - pitch * rows) / 2f,
    )
    return PzBoard(origin, pitch, rows, cols)
}

private fun DrawScope.pzCell(
    b: PzBoard,
    r: Int,
    c: Int,
    fill: Color,
    border: Color = MidnightArena.Border,
    borderW: Float = 1.5f,
    scale: Float = 1f,
    dashed: Boolean = false,
) {
    val s = b.cell * scale
    val tl = b.center(r, c) - Offset(s / 2f, s / 2f)
    val rad = CornerRadius(s * 0.18f, s * 0.18f)
    drawRoundRect(fill, tl, Size(s, s), rad)
    drawRoundRect(
        border, tl, Size(s, s), rad,
        style = Stroke(
            width = borderW,
            pathEffect = if (dashed) {
                PathEffect.dashPathEffect(floatArrayOf(s * 0.13f, s * 0.10f))
            } else {
                null
            },
        ),
    )
}

private fun DrawScope.pzText(
    measurer: TextMeasurer,
    text: String,
    center: Offset,
    sizePx: Float,
    color: Color,
    alpha: Float = 1f,
) {
    if (alpha <= 0.01f || text.isEmpty()) return
    val layout = measurer.measure(
        AnnotatedString(text),
        TextStyle(
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = sizePx.toSp(),
            color = color.copy(alpha = alpha.coerceIn(0f, 1f)),
        ),
    )
    drawText(
        layout,
        topLeft = center - Offset(layout.size.width / 2f, layout.size.height / 2f),
    )
}

/** Digit/symbol that pops in with [pop] (0..1). */
private fun DrawScope.pzPopText(
    measurer: TextMeasurer,
    text: String,
    center: Offset,
    sizePx: Float,
    color: Color,
    pop: Float,
) {
    if (pop <= 0.01f) return
    pzText(measurer, text, center, sizePx * (0.55f + 0.45f * pop), color, alpha = pop)
}

private fun DrawScope.pzTick(center: Offset, sizePx: Float, color: Color, alpha: Float = 1f) {
    if (alpha <= 0.01f) return
    val path = Path().apply {
        moveTo(center.x - sizePx * 0.42f, center.y + sizePx * 0.02f)
        lineTo(center.x - sizePx * 0.12f, center.y + sizePx * 0.34f)
        lineTo(center.x + sizePx * 0.46f, center.y - sizePx * 0.36f)
    }
    drawPath(
        path, color.copy(alpha = alpha.coerceIn(0f, 1f)),
        style = Stroke(width = sizePx * 0.17f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

/** Small lime disc with a tick, scaled in by [pop]. */
private fun DrawScope.pzTickBadge(center: Offset, radius: Float, pop: Float) {
    if (pop <= 0.01f) return
    val r = radius * (0.5f + 0.5f * pop)
    drawCircle(MidnightArena.Lime.copy(alpha = pop), r, center)
    pzTick(center, r * 1.15f, MidnightArena.OnPrimary, alpha = pop)
}

private fun DrawScope.pzCross(center: Offset, sizePx: Float, color: Color, alpha: Float = 1f) {
    if (alpha <= 0.01f) return
    val h = sizePx / 2f
    val col = color.copy(alpha = alpha.coerceIn(0f, 1f))
    drawLine(col, center + Offset(-h, -h), center + Offset(h, h), sizePx * 0.16f, StrokeCap.Round)
    drawLine(col, center + Offset(h, -h), center + Offset(-h, h), sizePx * 0.16f, StrokeCap.Round)
}

/** Expanding tap ring; [t] 0..1, leaves a faint ring at rest. */
private fun DrawScope.pzTapRing(center: Offset, radius: Float, t: Float, color: Color) {
    val ringR = radius * (0.35f + 0.75f * t)
    drawCircle(
        color.copy(alpha = 0.85f * (1f - t) + 0.18f), ringR, center,
        style = Stroke(width = radius * 0.10f),
    )
    drawCircle(color.copy(alpha = 0.9f), radius * 0.16f, center)
}

/** Short radiating burst; [t] 0..1. */
private fun DrawScope.pzBurst(center: Offset, radius: Float, t: Float, color: Color) {
    if (t <= 0.01f) return
    val alpha = (1f - t * 0.55f).coerceIn(0f, 1f)
    for (i in 0 until 8) {
        val ang = i * PI.toFloat() / 4f + 0.4f
        val dir = Offset(cos(ang), sin(ang))
        drawLine(
            color.copy(alpha = alpha),
            center + dir * radius * (0.45f + 0.35f * t),
            center + dir * radius * (0.75f + 0.45f * t),
            radius * 0.09f, StrokeCap.Round,
        )
    }
}

/** Thick outline around a group of cells (KenKen cage / Queens region). */
private fun DrawScope.pzGroupEdges(
    b: PzBoard,
    cells: Set<Pair<Int, Int>>,
    color: Color,
    width: Float,
    alpha: Float = 1f,
) {
    if (alpha <= 0.01f) return
    val col = color.copy(alpha = alpha.coerceIn(0f, 1f))
    for ((r, c) in cells) {
        val x0 = b.origin.x + c * b.pitch
        val y0 = b.origin.y + r * b.pitch
        val x1 = x0 + b.pitch
        val y1 = y0 + b.pitch
        if ((r - 1 to c) !in cells) {
            drawLine(col, Offset(x0, y0), Offset(x1, y0), width, StrokeCap.Round)
        }
        if ((r + 1 to c) !in cells) {
            drawLine(col, Offset(x0, y1), Offset(x1, y1), width, StrokeCap.Round)
        }
        if ((r to c - 1) !in cells) {
            drawLine(col, Offset(x0, y0), Offset(x0, y1), width, StrokeCap.Round)
        }
        if ((r to c + 1) !in cells) {
            drawLine(col, Offset(x1, y0), Offset(x1, y1), width, StrokeCap.Round)
        }
    }
}

private fun DrawScope.pzSun(center: Offset, radius: Float, alpha: Float = 1f) {
    if (alpha <= 0.01f) return
    val col = MidnightArena.Gold.copy(alpha = alpha.coerceIn(0f, 1f))
    for (i in 0 until 8) {
        val ang = i * PI.toFloat() / 4f
        val dir = Offset(cos(ang), sin(ang))
        drawLine(
            col, center + dir * radius * 0.72f, center + dir * radius * 1.05f,
            radius * 0.16f, StrokeCap.Round,
        )
    }
    drawCircle(col, radius * 0.58f, center)
}

private fun DrawScope.pzMoon(center: Offset, radius: Float, bg: Color, alpha: Float = 1f) {
    if (alpha <= 0.01f) return
    drawCircle(MidnightArena.Cyan.copy(alpha = alpha.coerceIn(0f, 1f)), radius * 0.82f, center)
    drawCircle(bg, radius * 0.68f, center + Offset(radius * 0.42f, -radius * 0.30f))
}

/** Drawn crown (no emoji / glyph font) for Queens. */
private fun DrawScope.pzCrown(center: Offset, sizePx: Float, color: Color, alpha: Float = 1f) {
    if (alpha <= 0.01f) return
    val col = color.copy(alpha = alpha.coerceIn(0f, 1f))
    val w = sizePx
    val h = sizePx * 0.78f
    val x = center.x
    val y = center.y
    val path = Path().apply {
        moveTo(x - w * 0.5f, y + h * 0.42f)
        lineTo(x - w * 0.52f, y - h * 0.30f)
        lineTo(x - w * 0.20f, y + h * 0.02f)
        lineTo(x, y - h * 0.48f)
        lineTo(x + w * 0.20f, y + h * 0.02f)
        lineTo(x + w * 0.52f, y - h * 0.30f)
        lineTo(x + w * 0.5f, y + h * 0.42f)
        close()
    }
    drawPath(path, col)
    drawCircle(col, w * 0.09f, Offset(x - w * 0.52f, y - h * 0.42f))
    drawCircle(col, w * 0.10f, Offset(x, y - h * 0.60f))
    drawCircle(col, w * 0.09f, Offset(x + w * 0.52f, y - h * 0.42f))
    drawRoundRect(
        col, Offset(x - w * 0.5f, y + h * 0.50f), Size(w, h * 0.16f),
        CornerRadius(h * 0.08f, h * 0.08f),
    )
}

private fun DrawScope.pzStar(center: Offset, radius: Float, color: Color, alpha: Float = 1f) {
    if (alpha <= 0.01f) return
    val path = Path()
    for (i in 0 until 10) {
        val ang = -PI.toFloat() / 2f + i * PI.toFloat() / 5f
        val r = if (i % 2 == 0) radius else radius * 0.46f
        val pt = center + Offset(cos(ang) * r, sin(ang) * r)
        if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
    }
    path.close()
    drawPath(path, color.copy(alpha = alpha.coerceIn(0f, 1f)))
}

private fun DrawScope.pzBolt(center: Offset, sizePx: Float, color: Color, alpha: Float = 1f) {
    if (alpha <= 0.01f) return
    val w = sizePx * 0.62f
    val h = sizePx
    val path = Path().apply {
        moveTo(center.x + w * 0.18f, center.y - h * 0.5f)
        lineTo(center.x - w * 0.5f, center.y + h * 0.12f)
        lineTo(center.x - w * 0.02f, center.y + h * 0.12f)
        lineTo(center.x - w * 0.18f, center.y + h * 0.5f)
        lineTo(center.x + w * 0.5f, center.y - h * 0.12f)
        lineTo(center.x + w * 0.02f, center.y - h * 0.12f)
        close()
    }
    drawPath(path, color.copy(alpha = alpha.coerceIn(0f, 1f)))
}

private fun DrawScope.pzDiamond(center: Offset, radius: Float, color: Color, alpha: Float = 1f) {
    if (alpha <= 0.01f) return
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius * 0.72f, center.y)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - radius * 0.72f, center.y)
        close()
    }
    drawPath(path, color.copy(alpha = alpha.coerceIn(0f, 1f)))
}

private fun DrawScope.pzTarget(center: Offset, radius: Float, color: Color, alpha: Float = 1f) {
    if (alpha <= 0.01f) return
    val col = color.copy(alpha = alpha.coerceIn(0f, 1f))
    drawCircle(col, radius, center, style = Stroke(width = radius * 0.22f))
    drawCircle(col, radius * 0.34f, center)
}

/** Point at fraction [t] along a polyline (equal time per segment). */
private fun pzAlongPath(points: List<Offset>, t: Float): Offset {
    if (points.size < 2) return points.firstOrNull() ?: Offset.Zero
    val scaled = t.coerceIn(0f, 1f) * (points.size - 1)
    val i = scaled.toInt().coerceAtMost(points.size - 2)
    val f = scaled - i
    return points[i] + (points[i + 1] - points[i]) * f
}

/** Polyline drawn up to fraction [t] of its segments. */
private fun DrawScope.pzTrail(
    points: List<Offset>,
    t: Float,
    color: Color,
    width: Float,
    alpha: Float = 1f,
    dashed: Boolean = false,
) {
    if (points.size < 2 || t <= 0.001f) return
    val scaled = t.coerceIn(0f, 1f) * (points.size - 1)
    val whole = scaled.toInt().coerceAtMost(points.size - 1)
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1..whole) lineTo(points[i].x, points[i].y)
        if (whole < points.size - 1) {
            val head = pzAlongPath(points, t)
            lineTo(head.x, head.y)
        }
    }
    drawPath(
        path, color.copy(alpha = alpha.coerceIn(0f, 1f)),
        style = Stroke(
            width = width, cap = StrokeCap.Round, join = StrokeJoin.Round,
            pathEffect = if (dashed) {
                PathEffect.dashPathEffect(floatArrayOf(width * 2.2f, width * 1.6f))
            } else {
                null
            },
        ),
    )
}

// ---------------------------------------------------------------------------
// CrossMath — 2+3=5 / 4+1=5 / 6+4=10, every row and column an equation.
// ---------------------------------------------------------------------------

private fun DrawScope.pzCrossMath(step: Int, p: Float, measurer: TextMeasurer) {
    val values = listOf(
        listOf(2, 3, 5),
        listOf(4, 1, 5),
        listOf(6, 4, 10),
    )
    val blanks = listOf(0 to 1, 1 to 0, 2 to 2)
    // Number tiles with narrower operator slots between them (5x5 display).
    val tile = min(size.width, size.height) / 4.15f
    val slot = tile * 0.48f
    val total = tile * 3 + slot * 2
    val ox = (size.width - total) / 2f
    val oy = (size.height - total) / 2f
    fun center(r: Int, c: Int) = Offset(
        ox + c * (tile + slot) + tile / 2f,
        oy + r * (tile + slot) + tile / 2f,
    )

    // Row / column balance bands (steps 1 and 2), cumulative.
    if (step == 1) {
        for (r in 0..2) {
            val a = stagger(p, r, 3, 0.05f, 0.95f)
            val tl = Offset(ox - tile * 0.10f, center(r, 0).y - tile * 0.58f)
            drawRoundRect(
                MidnightArena.Lime.copy(alpha = 0.13f * a), tl,
                Size(total + tile * 0.20f, tile * 1.16f),
                CornerRadius(tile * 0.28f, tile * 0.28f),
            )
        }
    }
    if (step == 2) {
        for (c in 0..2) {
            val a = stagger(p, c, 3, 0.05f, 0.95f)
            val tl = Offset(center(0, c).x - tile * 0.58f, oy - tile * 0.10f)
            drawRoundRect(
                MidnightArena.Cyan.copy(alpha = 0.13f * a), tl,
                Size(tile * 1.16f, total + tile * 0.20f),
                CornerRadius(tile * 0.28f, tile * 0.28f),
            )
        }
    }

    // Operators and equals signs, rows and columns.
    val opSize = tile * 0.46f
    for (r in 0..2) {
        pzText(measurer, "+", Offset((center(r, 0).x + center(r, 1).x) / 2f, center(r, 0).y), opSize, MidnightArena.Muted)
        pzText(measurer, "=", Offset((center(r, 1).x + center(r, 2).x) / 2f, center(r, 0).y), opSize, MidnightArena.Muted)
    }
    for (c in 0..2) {
        pzText(measurer, "+", Offset(center(0, c).x, (center(0, c).y + center(1, c).y) / 2f), opSize, MidnightArena.Muted)
        pzText(measurer, "=", Offset(center(0, c).x, (center(1, c).y + center(2, c).y) / 2f), opSize, MidnightArena.Muted)
    }

    for (r in 0..2) {
        for (c in 0..2) {
            val ctr = center(r, c)
            val blankIdx = blanks.indexOf(r to c)
            val isBlank = blankIdx >= 0
            val fillPop = when {
                step == 0 && isBlank -> stagger(p, blankIdx, blanks.size, 0.12f, 0.95f)
                else -> 1f
            }
            val tl = ctr - Offset(tile / 2f, tile / 2f)
            val rad = CornerRadius(tile * 0.20f, tile * 0.20f)
            drawRoundRect(
                if (isBlank) MidnightArena.Lime.copy(alpha = 0.10f + 0.14f * fillPop)
                else MidnightArena.Elevated,
                tl, Size(tile, tile), rad,
            )
            drawRoundRect(
                if (isBlank) MidnightArena.Lime.copy(alpha = 0.45f + 0.55f * fillPop)
                else MidnightArena.Border,
                tl, Size(tile, tile), rad,
                style = Stroke(
                    width = tile * 0.035f,
                    pathEffect = if (isBlank && fillPop < 0.05f) {
                        PathEffect.dashPathEffect(floatArrayOf(tile * 0.14f, tile * 0.10f))
                    } else {
                        null
                    },
                ),
            )
            if (!isBlank) {
                pzText(measurer, "${values[r][c]}", ctr, tile * 0.58f, MidnightArena.Text)
            } else {
                pzPopText(measurer, "${values[r][c]}", ctr, tile * 0.58f, MidnightArena.Lime, fillPop)
                if (step == 0 && fillPop in 0.02f..0.98f) {
                    pzTapRing(ctr, tile * 0.52f, fillPop, MidnightArena.Lime)
                }
            }
        }
    }

    // Balance ticks land on each finished row / column result.
    if (step == 1) {
        for (r in 0..2) {
            val a = seg(p, 0.22f + r * 0.26f, 0.42f + r * 0.26f)
            pzTickBadge(center(r, 2) + Offset(tile * 0.42f, -tile * 0.42f), tile * 0.21f, a)
        }
    }
    if (step == 2) {
        for (c in 0..2) {
            val a = seg(p, 0.22f + c * 0.26f, 0.42f + c * 0.26f)
            pzTickBadge(center(2, c) + Offset(tile * 0.42f, tile * 0.42f), tile * 0.21f, a)
        }
        pzBurst(center(1, 1), tile * 0.9f, seg(p, 0.85f, 1f), MidnightArena.Cyan)
    }
}

// ---------------------------------------------------------------------------
// KenKen — 4x4 Latin square, cages with targets (hero cage 6x = 2x3).
// ---------------------------------------------------------------------------

private data class PzCage(val cells: List<Pair<Int, Int>>, val label: String)

private fun DrawScope.pzKenKen(step: Int, p: Float, measurer: TextMeasurer) {
    val solution = listOf(
        listOf(2, 3, 4, 1),
        listOf(3, 4, 1, 2),
        listOf(4, 1, 2, 3),
        listOf(1, 2, 3, 4),
    )
    val cages = listOf(
        PzCage(listOf(0 to 0, 0 to 1), "6×"),
        PzCage(listOf(0 to 2, 0 to 3, 1 to 3), "7+"),
        PzCage(listOf(1 to 0, 2 to 0), "7+"),
        PzCage(listOf(1 to 1, 1 to 2), "5+"),
        PzCage(listOf(2 to 1, 2 to 2, 3 to 2), "6+"),
        PzCage(listOf(2 to 3, 3 to 3), "7+"),
        PzCage(listOf(3 to 0, 3 to 1), "3+"),
    )
    val cageColors = listOf(
        MidnightArena.Lime, MidnightArena.Cyan, MidnightArena.Violet,
        MidnightArena.Rose, MidnightArena.CategoryPuzzle, Color(0xFF2DD4BF),
        Color(0xFF818CF8),
    )
    val b = pzBoard(4, 4, bottomReserve = if (step == 0) size.height * 0.13f else 0f)

    for (r in 0..3) {
        for (c in 0..3) {
            val hero = step == 0 && r == 0 && c <= 1
            pzCell(
                b, r, c,
                fill = if (hero) {
                    MidnightArena.Lime.copy(alpha = 0.10f + 0.14f * seg(p, 0.05f, 0.35f))
                } else {
                    MidnightArena.Card
                },
            )
        }
    }

    // Step 1 crosshair: the row/column currently filling glows, teaching
    // "no repeats" along both lines at once.
    if (step == 1) {
        val filled = (seg(p, 0.05f, 0.95f) * 16).toInt().coerceIn(0, 15)
        val fr = filled / 4
        val fc = filled % 4
        drawRoundRect(
            MidnightArena.Cyan.copy(alpha = 0.10f),
            Offset(b.origin.x, b.origin.y + fr * b.pitch),
            Size(b.width, b.pitch), CornerRadius(b.cell * 0.2f, b.cell * 0.2f),
        )
        drawRoundRect(
            MidnightArena.Cyan.copy(alpha = 0.10f),
            Offset(b.origin.x + fc * b.pitch, b.origin.y),
            Size(b.pitch, b.height), CornerRadius(b.cell * 0.2f, b.cell * 0.2f),
        )
    }

    for (r in 0..3) {
        for (c in 0..3) {
            val idx = r * 4 + c
            val pop = when (step) {
                0 -> if (r == 0 && c <= 1) stagger(p, c, 2, 0.30f, 0.85f) else 0f
                1 -> stagger(p, idx, 16, 0.05f, 0.95f)
                else -> 1f
            }
            pzPopText(
                measurer, "${solution[r][c]}",
                b.center(r, c) + Offset(0f, b.cell * 0.08f),
                b.cell * 0.52f,
                if (step == 0) MidnightArena.Lime else MidnightArena.Text,
                pop,
            )
        }
    }

    // Cage outlines + target labels.
    cages.forEachIndexed { i, cage ->
        val glow = when (step) {
            0 -> if (i == 0) 0.55f + 0.45f * seg(p, 0.05f, 0.4f) else 0.45f
            2 -> 0.40f + 0.60f * stagger(p, i, cages.size, 0.05f, 0.9f)
            else -> 0.75f
        }
        pzGroupEdges(
            b, cage.cells.toSet(), cageColors[i],
            width = b.cell * (0.055f + 0.035f * glow), alpha = glow,
        )
        val (lr, lc) = cage.cells.minWithOrNull(compareBy({ it.first }, { it.second }))!!
        pzText(
            measurer, cage.label,
            b.center(lr, lc) + Offset(-b.cell * 0.27f, -b.cell * 0.29f),
            b.cell * 0.30f, cageColors[i],
            alpha = if (step == 0 && i == 0) 1f else 0.85f,
        )
        if (step == 2) {
            val a = seg(p, 0.25f + i * 0.10f, 0.45f + i * 0.10f)
            pzTickBadge(
                b.center(lr, lc) + Offset(b.cell * 0.36f, -b.cell * 0.36f),
                b.cell * 0.17f, a,
            )
        }
    }

    if (step == 0) {
        // The hero cage spelled out: 2 x 3 = 6, ticked.
        val a = seg(p, 0.55f, 0.9f)
        val y = size.height * 0.925f
        pzPopText(measurer, "2 × 3 = 6", Offset(size.width * 0.44f, y), b.cell * 0.52f, MidnightArena.Text, a)
        pzTickBadge(Offset(size.width * 0.68f, y), b.cell * 0.22f, seg(p, 0.8f, 1f))
        pzTapRing(b.center(0, 0), b.cell * 0.5f, seg(p, 0.1f, 0.45f), MidnightArena.Lime)
    }
}

// ---------------------------------------------------------------------------
// Math Maze — walk 2 + 3 x 4 - 5, left to right, land on gold with 15.
// ---------------------------------------------------------------------------

private fun DrawScope.pzMathMaze(step: Int, p: Float, measurer: TextMeasurer) {
    val tiles = listOf(
        listOf("2", "+", "3", "−"),
        listOf("×", "5", "×", "2"),
        listOf("4", "+", "4", "×"),
        listOf("−", "7", "−", "5"),
    )
    val path = listOf(0 to 0, 0 to 1, 0 to 2, 1 to 2, 2 to 2, 3 to 2, 3 to 3)
    val running = listOf(2, 2, 5, 5, 20, 20, 15)
    val b = pzBoard(4, 4, topReserve = size.height * 0.15f)

    val walkT = when (step) {
        0 -> seg(p, 0.08f, 0.95f)
        1 -> seg(p, 0.05f, 0.95f)
        else -> 1f
    }
    val reached = (walkT * (path.size - 1)).toInt().coerceIn(0, path.size - 1)

    for (r in 0..3) {
        for (c in 0..3) {
            val pathIdx = path.indexOf(r to c)
            val onPath = pathIdx >= 0 && pathIdx <= reached
            val isGoal = r == 3 && c == 3
            val isStart = r == 0 && c == 0
            pzCell(
                b, r, c,
                fill = when {
                    isGoal -> MidnightArena.Gold.copy(alpha = 0.30f + 0.25f * seg(p, 0.7f, 1f))
                    onPath -> MidnightArena.Lime.copy(alpha = 0.20f)
                    (r + c) % 2 == 0 -> MidnightArena.Elevated
                    else -> MidnightArena.Card
                },
                border = when {
                    isGoal -> MidnightArena.Gold
                    isStart -> MidnightArena.Lime
                    onPath -> MidnightArena.Lime.copy(alpha = 0.7f)
                    else -> MidnightArena.Border
                },
                borderW = if (isGoal || isStart) b.cell * 0.05f else 1.5f,
            )
            pzText(
                measurer, tiles[r][c], b.center(r, c), b.cell * 0.5f,
                when {
                    isGoal -> MidnightArena.Gold
                    onPath -> MidnightArena.Text
                    (r + c) % 2 == 1 -> MidnightArena.Muted
                    else -> MidnightArena.Muted.copy(alpha = 0.75f)
                },
            )
        }
    }

    // Traced path + runner dot.
    val centers = path.map { (r, c) -> b.center(r, c) }
    pzTrail(centers, walkT, MidnightArena.Lime, b.cell * 0.13f, alpha = 0.9f)
    if (step < 2) {
        val head = pzAlongPath(centers, walkT)
        drawCircle(MidnightArena.Lime.copy(alpha = 0.30f), b.cell * 0.30f, head)
        drawCircle(MidnightArena.Lime, b.cell * 0.17f, head)
        drawCircle(MidnightArena.OnPrimary, b.cell * 0.07f, head)
    }

    // Top strip: running value (step 1+) and the gold target.
    val stripY = size.height * 0.075f
    val chipR = size.height * 0.052f
    if (step >= 1) {
        val value = running[reached]
        val cx = size.width * 0.30f
        drawCircle(MidnightArena.Lime.copy(alpha = 0.18f), chipR, Offset(cx, stripY))
        drawCircle(MidnightArena.Lime, chipR, Offset(cx, stripY), style = Stroke(width = 2.5f))
        pzText(measurer, "$value", Offset(cx, stripY), chipR * 1.05f, MidnightArena.Lime)
        // The equation building left to right under the strip.
        val shown = when (reached) {
            0 -> "2"
            1, 2 -> "2+3"
            3, 4 -> "2+3×4"
            else -> "2+3×4−5"
        }
        pzText(
            measurer, shown, Offset(size.width * 0.30f, size.height * 0.145f),
            size.height * 0.045f, MidnightArena.Muted,
        )
    }
    val gx = size.width * 0.70f
    drawCircle(MidnightArena.Gold.copy(alpha = 0.20f), chipR, Offset(gx, stripY))
    drawCircle(MidnightArena.Gold, chipR, Offset(gx, stripY), style = Stroke(width = 2.5f))
    pzText(measurer, "15", Offset(gx, stripY), chipR * 1.05f, MidnightArena.Gold)
    if (step == 0) {
        pzTapRing(Offset(gx, stripY), chipR * 1.5f, seg(p, 0.1f, 0.7f), MidnightArena.Gold)
    }
    if (step == 2) {
        val a = seg(p, 0.15f, 0.55f)
        pzTickBadge(Offset(size.width * 0.50f, stripY), chipR * 0.85f, a)
        pzBurst(b.center(3, 3), b.cell * 0.85f, seg(p, 0.2f, 0.9f), MidnightArena.Gold)
        pzTickBadge(b.center(3, 3) + Offset(b.cell * 0.38f, -b.cell * 0.38f), b.cell * 0.20f, seg(p, 0.45f, 0.8f))
    }
}

// ---------------------------------------------------------------------------
// Sudoku (Arena + Seedhi Mini share the scene) — 4x4, 1-4 in every line.
// ---------------------------------------------------------------------------

private fun DrawScope.pzSudoku(step: Int, p: Float, measurer: TextMeasurer) {
    val solution = listOf(
        listOf(1, 2, 3, 4),
        listOf(3, 4, 1, 2),
        listOf(2, 1, 4, 3),
        listOf(4, 3, 2, 1),
    )
    val blanks = listOf(0 to 1, 0 to 3, 1 to 2, 2 to 0, 2 to 3, 3 to 1)
    val b = pzBoard(4, 4)

    // Step 0: row band, then column band, then box outline — cumulative.
    if (step == 0) {
        val rowA = seg(p, 0.05f, 0.35f)
        drawRoundRect(
            MidnightArena.Lime.copy(alpha = 0.13f * rowA),
            Offset(b.origin.x - b.cell * 0.06f, b.origin.y),
            Size(b.width + b.cell * 0.12f, b.pitch),
            CornerRadius(b.cell * 0.22f, b.cell * 0.22f),
        )
        val colA = seg(p, 0.38f, 0.65f)
        drawRoundRect(
            MidnightArena.Cyan.copy(alpha = 0.13f * colA),
            Offset(b.origin.x, b.origin.y - b.cell * 0.06f),
            Size(b.pitch, b.height + b.cell * 0.12f),
            CornerRadius(b.cell * 0.22f, b.cell * 0.22f),
        )
        val boxA = seg(p, 0.68f, 0.95f)
        drawRoundRect(
            MidnightArena.Violet.copy(alpha = 0.85f * boxA),
            Offset(b.origin.x + b.pitch * 2, b.origin.y + b.pitch * 2),
            Size(b.pitch * 2, b.pitch * 2),
            CornerRadius(b.cell * 0.22f, b.cell * 0.22f),
            style = Stroke(width = b.cell * 0.06f),
        )
    }

    for (r in 0..3) {
        for (c in 0..3) {
            val blankIdx = blanks.indexOf(r to c)
            val isBlank = blankIdx >= 0
            val boxShade = (r / 2 + c / 2) % 2 == 0
            pzCell(
                b, r, c,
                fill = if (boxShade) MidnightArena.Elevated else MidnightArena.Card,
                border = if (step == 2 && isBlank) {
                    MidnightArena.Lime.copy(alpha = 0.55f)
                } else {
                    MidnightArena.Border
                },
            )
            val pop = when {
                step == 0 -> 1f
                step == 1 && isBlank -> stagger(p, blankIdx, blanks.size, 0.38f, 0.97f)
                step == 2 && isBlank -> stagger(p, blankIdx, blanks.size, 0.06f, 0.9f)
                else -> 1f
            }
            val inBand = step == 0 && (r == 0 || c == 0 || (r >= 2 && c >= 2))
            pzPopText(
                measurer, "${solution[r][c]}", b.center(r, c), b.cell * 0.56f,
                when {
                    isBlank && step > 0 -> MidnightArena.Lime
                    inBand -> MidnightArena.Text
                    isBlank -> MidnightArena.Muted
                    else -> MidnightArena.Text
                },
                pop,
            )
        }
    }

    // 2x2 box dividers over the grid.
    val div = MidnightArena.Faint.copy(alpha = 0.55f)
    drawLine(
        div, Offset(b.origin.x + b.pitch * 2, b.origin.y),
        Offset(b.origin.x + b.pitch * 2, b.origin.y + b.height), b.cell * 0.045f,
    )
    drawLine(
        div, Offset(b.origin.x, b.origin.y + b.pitch * 2),
        Offset(b.origin.x + b.width, b.origin.y + b.pitch * 2), b.cell * 0.045f,
    )

    if (step == 0) {
        pzTickBadge(b.center(0, 3) + Offset(b.cell * 0.40f, -b.cell * 0.40f), b.cell * 0.19f, seg(p, 0.28f, 0.5f))
        pzTickBadge(b.center(3, 0) + Offset(-b.cell * 0.40f, b.cell * 0.40f), b.cell * 0.19f, seg(p, 0.58f, 0.8f))
        pzTickBadge(b.center(3, 3) + Offset(b.cell * 0.40f, b.cell * 0.40f), b.cell * 0.19f, seg(p, 0.85f, 1f))
    }
    if (step == 1) {
        // A duplicate tries to land next to its twin, gets crossed out,
        // then the right digit takes the cell.
        val ghostIn = seg(p, 0.05f, 0.25f)
        val ghostOut = seg(p, 0.30f, 0.45f)
        val ghostA = ghostIn * (1f - ghostOut)
        if (ghostA > 0.01f) {
            val ctr = b.center(0, 1)
            pzCell(b, 0, 1, MidnightArena.Rose.copy(alpha = 0.22f * ghostA), MidnightArena.Rose.copy(alpha = ghostA), b.cell * 0.05f)
            pzText(measurer, "1", ctr, b.cell * 0.56f, MidnightArena.Rose, alpha = ghostA)
            // Link back to the twin it would repeat.
            drawLine(
                MidnightArena.Rose.copy(alpha = 0.8f * ghostA),
                b.center(0, 0) + Offset(b.cell * 0.30f, -b.cell * 0.30f),
                ctr + Offset(-b.cell * 0.30f, -b.cell * 0.30f),
                b.cell * 0.05f, StrokeCap.Round,
            )
            pzCross(ctr + Offset(b.cell * 0.34f, -b.cell * 0.34f), b.cell * 0.30f, MidnightArena.Rose, alpha = ghostA)
        }
    }
    if (step == 2) {
        pzBurst(b.center(1, 1) + Offset(b.pitch / 2f, b.pitch / 2f), b.cell * 1.1f, seg(p, 0.82f, 1f), MidnightArena.Lime)
        pzTickBadge(
            Offset(b.origin.x + b.width, b.origin.y) + Offset(b.cell * 0.05f, -b.cell * 0.05f),
            b.cell * 0.22f, seg(p, 0.85f, 1f),
        )
    }
}

// ---------------------------------------------------------------------------
// MindSnap — tiles flash, spots are remembered, taps land them back.
// ---------------------------------------------------------------------------

private fun DrawScope.pzMindSnap(step: Int, p: Float) {
    val lit = listOf(0 to 0, 1 to 2, 2 to 1, 2 to 2)
    val b = pzBoard(3, 3, widthFrac = 0.82f)

    for (r in 0..2) {
        for (c in 0..2) {
            val idx = lit.indexOf(r to c)
            val isLit = idx >= 0
            val glow = when {
                !isLit -> 0f
                step == 0 -> stagger(p, idx, lit.size, 0.08f, 0.85f)
                // Flash fades out; only a dashed ghost of the spot remains.
                step == 1 -> 1f - seg(p, 0.15f + idx * 0.10f, 0.55f + idx * 0.10f)
                else -> stagger(p, idx, lit.size, 0.10f, 0.9f)
            }
            pzCell(
                b, r, c,
                fill = when {
                    isLit && glow > 0.03f -> MidnightArena.Cyan.copy(alpha = 0.18f + 0.55f * glow)
                    else -> MidnightArena.Card
                },
                border = when {
                    isLit && step == 1 && glow < 0.5f -> MidnightArena.Cyan.copy(alpha = 0.55f)
                    isLit && glow > 0.03f -> MidnightArena.Cyan
                    else -> MidnightArena.Border
                },
                borderW = if (isLit) b.cell * 0.045f else 1.5f,
                scale = if (isLit) 0.94f + 0.06f * glow else 1f,
                dashed = isLit && step == 1 && glow < 0.5f,
            )
            if (isLit && glow > 0.03f) {
                drawCircle(
                    Color.White.copy(alpha = 0.75f * glow), b.cell * 0.13f, b.center(r, c),
                )
            }
            if (isLit && step == 2) {
                val tap = stagger(p, idx, lit.size, 0.10f, 0.9f)
                if (tap in 0.02f..0.98f) {
                    pzTapRing(b.center(r, c), b.cell * 0.55f, tap, MidnightArena.Lime)
                }
                pzTickBadge(
                    b.center(r, c) + Offset(b.cell * 0.36f, -b.cell * 0.36f),
                    b.cell * 0.18f, seg(p, 0.30f + idx * 0.17f, 0.50f + idx * 0.17f),
                )
            }
        }
    }
    if (step == 0) {
        // A soft eye-line sweep over the flashing grid: watch.
        val sweepX = b.origin.x + seg(p, 0.05f, 0.95f) * b.width
        drawLine(
            MidnightArena.Cyan.copy(alpha = 0.35f),
            Offset(sweepX, b.origin.y - b.cell * 0.12f),
            Offset(sweepX, b.origin.y + b.height + b.cell * 0.12f),
            b.cell * 0.05f, StrokeCap.Round,
        )
    }
    if (step == 1) {
        // Thought dots above the darkened grid: holding the spots in mind.
        val y = b.origin.y - b.cell * 0.34f
        for (i in 0..2) {
            val a = stagger(p, i, 3, 0.45f, 0.95f)
            drawCircle(
                MidnightArena.Cyan.copy(alpha = 0.25f + 0.65f * a),
                b.cell * (0.07f + 0.035f * i),
                Offset(size.width / 2f + (i - 1) * b.cell * 0.34f, y - i * b.cell * 0.05f),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Pinball Recall — Watch the ball flow, Call the exit, See the reveal.
// Mirrors the game exactly: ball + trail show in Watch, hide in Call
// (entry marker stays, pegs dim), flow again in Reveal with pick vs
// actual marked. The demo call is one slot off (+40) so both marks show.
// ---------------------------------------------------------------------------

private fun DrawScope.pzPinball(step: Int, p: Float, measurer: TextMeasurer) {
    val cols = 5
    val rows = 4
    val boardW = size.width * 0.86f
    val ox = (size.width - boardW) / 2f
    val colW = boardW / cols
    fun colX(c: Int) = ox + (c + 0.5f) * colW
    val topY = size.height * 0.10f
    val slotY = size.height * 0.86f
    fun rowY(r: Int) = size.height * (0.26f + r * 0.145f)

    // Pegs on the ball's path (col, direction) plus quiet decoys.
    val pathPegs = listOf(
        Triple(0, 1, 1), Triple(1, 2, -1), Triple(2, 1, 1), Triple(3, 2, 1),
    )
    val decoys = listOf(
        Triple(0, 3, -1), Triple(0, 4, -1), Triple(1, 0, 1), Triple(1, 4, -1),
        Triple(2, 3, 1), Triple(2, 4, -1), Triple(3, 0, 1), Triple(3, 4, -1),
    )
    val exitCol = 3
    val guessCol = 2 // one off: Reveal shows pick ✕ vs actual ✓ (+40)
    val ballPath = listOf(
        Offset(colX(1), topY),
        Offset(colX(1), rowY(0)),
        Offset(colX(2), rowY(1)),
        Offset(colX(1), rowY(2)),
        Offset(colX(2), rowY(3)),
        Offset(colX(exitCol), slotY),
    )

    // Side walls.
    val wall = MidnightArena.Faint.copy(alpha = 0.5f)
    drawLine(wall, Offset(ox, topY - colW * 0.2f), Offset(ox, slotY), 3f, StrokeCap.Round)
    drawLine(wall, Offset(ox + boardW, topY - colW * 0.2f), Offset(ox + boardW, slotY), 3f, StrokeCap.Round)
    // Entry marker above the drop column — stays visible in every beat.
    val entry = Offset(colX(1), topY - colW * 0.42f)
    drawCircle(MidnightArena.Lime.copy(alpha = 0.25f), colW * 0.30f, entry + Offset(0f, colW * 0.16f))
    drawLine(MidnightArena.Lime, entry + Offset(-colW * 0.16f, 0f), entry + Offset(colW * 0.16f, 0f), 4f, StrokeCap.Round)
    drawLine(
        MidnightArena.Lime, entry + Offset(0f, colW * 0.05f),
        entry + Offset(0f, colW * 0.30f), 4f, StrokeCap.Round,
    )

    // Watch (0) and Reveal (2) flow the ball; Call (1) hides it.
    val dropT = when (step) {
        0 -> seg(p, 0.06f, 0.92f)
        2 -> seg(p, 0.08f, 0.88f)
        else -> 0f
    }
    val segIndex = (dropT * (ballPath.size - 1)).toInt().coerceIn(0, ballPath.size - 2)

    fun peg(pegRow: Int, pegCol: Int, dir: Int, hit: Float, baseAlpha: Float) {
        val ctr = Offset(colX(pegCol), rowY(pegRow))
        val len = colW * 0.34f
        val slope = dir * colW * 0.20f
        val col = when {
            hit > 0.03f -> MidnightArena.Lime.copy(alpha = baseAlpha)
            else -> MidnightArena.Cyan.copy(alpha = baseAlpha)
        }
        if (hit > 0.03f) {
            drawCircle(MidnightArena.Lime.copy(alpha = 0.22f * hit * baseAlpha), colW * 0.34f, ctr)
        }
        drawLine(
            col, ctr + Offset(-len, -slope), ctr + Offset(len, slope),
            colW * (0.13f + 0.05f * hit), StrokeCap.Round,
        )
        drawCircle(Color.White.copy(alpha = 0.85f * baseAlpha), colW * 0.07f, ctr)
    }

    // Call beat: pegs dimmed (Easy/practice scaffold), ball gone.
    val pegAlpha = if (step == 1) 0.32f else 1f
    decoys.forEach { (r, c, d) -> peg(r, c, d, 0f, pegAlpha * 0.55f) }
    pathPegs.forEachIndexed { i, (r, c, d) ->
        val hit = when (step) {
            1 -> 0f
            else -> if (segIndex > i) 1f else seg(p, 0.06f + i * 0.20f, 0.24f + i * 0.20f)
        }
        peg(r, c, d, hit, pegAlpha)
    }

    if (step != 1) {
        pzTrail(ballPath, dropT, MidnightArena.Cyan, colW * 0.09f, alpha = 0.85f)
        val ball = pzAlongPath(ballPath, dropT)
        drawCircle(MidnightArena.Cyan.copy(alpha = 0.32f), colW * 0.34f, ball)
        drawCircle(Color.White, colW * 0.20f, ball)
        drawCircle(MidnightArena.Cyan, colW * 0.20f, ball, style = Stroke(width = colW * 0.06f))
    } else {
        // Thought dots where the ball was: hold the exit in mind.
        for (i in 0..2) {
            val a = stagger(p, i, 3, 0.10f, 0.55f)
            drawCircle(
                MidnightArena.Cyan.copy(alpha = 0.25f + 0.65f * a),
                colW * (0.07f + 0.03f * i),
                Offset(size.width / 2f + (i - 1) * colW * 0.36f, size.height * 0.055f),
            )
        }
    }

    // Exit slots.
    for (c in 0 until cols) {
        val ctr = Offset(colX(c), slotY + colW * 0.28f)
        val isExit = c == exitCol
        val isGuess = c == guessCol
        val reveal = when (step) {
            0 -> seg(p, 0.82f, 1f)
            1 -> 0f
            else -> seg(p, 0.78f, 0.98f)
        }
        val callPop = if (step == 1 && isGuess) seg(p, 0.45f, 0.75f) else 0f
        val tl = ctr - Offset(colW * 0.42f, colW * 0.30f)
        val rad = CornerRadius(colW * 0.16f, colW * 0.16f)
        drawRoundRect(
            when {
                isExit && reveal > 0.03f -> MidnightArena.Lime.copy(alpha = 0.12f + 0.30f * reveal)
                isGuess && step == 2 -> MidnightArena.Rose.copy(alpha = 0.28f * reveal)
                isGuess && callPop > 0.03f -> MidnightArena.Violet.copy(alpha = 0.35f * callPop)
                else -> MidnightArena.Card
            },
            tl, Size(colW * 0.84f, colW * 0.60f), rad,
        )
        drawRoundRect(
            when {
                isExit && reveal > 0.03f -> MidnightArena.Lime.copy(alpha = 0.4f + 0.6f * reveal)
                isGuess && step == 2 -> MidnightArena.Rose.copy(alpha = reveal)
                isGuess && callPop > 0.03f -> MidnightArena.Violet.copy(alpha = callPop)
                else -> MidnightArena.Border
            },
            tl, Size(colW * 0.84f, colW * 0.60f), rad,
            style = Stroke(width = if ((isExit && reveal > 0.03f) || isGuess) colW * 0.05f else 1.5f),
        )
        pzText(
            measurer, if (step == 1) "?" else "${c + 1}",
            ctr, colW * 0.42f,
            when {
                isExit && reveal > 0.5f -> MidnightArena.Lime
                isGuess && step == 2 && reveal > 0.5f -> MidnightArena.Rose
                else -> MidnightArena.Muted
            },
        )
        if (step == 1 && isGuess) {
            val tap = seg(p, 0.35f, 0.75f)
            if (tap in 0.02f..0.98f) pzTapRing(ctr, colW * 0.55f, tap, MidnightArena.Violet)
        }
        if (step == 2 && isExit) {
            pzTickBadge(ctr + Offset(colW * 0.40f, -colW * 0.34f), colW * 0.20f, reveal)
            if (reveal > 0.03f) {
                pzText(
                    measurer, "+40", ctr + Offset(0f, -colW * 0.62f),
                    colW * 0.40f, MidnightArena.Lime.copy(alpha = reveal),
                )
            }
        }
        if (step == 2 && isGuess) {
            pzCross(
                ctr + Offset(colW * 0.40f, -colW * 0.34f), colW * 0.36f,
                MidnightArena.Rose, alpha = reveal,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Hex — place stones, connect your top-bottom sides, block the rival.
// ---------------------------------------------------------------------------

private fun DrawScope.pzHex(step: Int, p: Float) {
    val n = 5
    val dx = min(size.width / 7.4f, size.height / 5.6f)
    val dy = dx * 0.78f
    val radius = dx * 0.54f
    val boardW = dx * (n - 1) + dx * (n - 1) / 2f
    val ox = (size.width - boardW) / 2f
    val oy = (size.height - dy * (n - 1)) / 2f
    fun center(r: Int, c: Int) = Offset(ox + (c + r * 0.5f) * dx, oy + r * dy)

    fun hexPath(ctr: Offset, rad: Float): Path {
        val path = Path()
        for (i in 0 until 6) {
            val ang = PI.toFloat() / 3f * i - PI.toFloat() / 2f
            val pt = ctr + Offset(cos(ang) * rad, sin(ang) * rad)
            if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
        }
        path.close()
        return path
    }

    // Your chain (top to bottom) and the rival's stones.
    val mine = listOf(0 to 2, 1 to 2, 2 to 1, 3 to 1, 4 to 1)
    val rival = listOf(1 to 0, 2 to 0, 3 to 3, 2 to 4, 1 to 4)
    val rivalPath = listOf(2 to 0, 3 to 0, 3 to 2, 2 to 3, 2 to 4)
    val blocker = 3 to 1

    // Edge bars: lime top/bottom are yours, violet left/right are the rival's.
    val edgePulse = when (step) {
        1 -> 0.55f + 0.45f * seg(p, 0.1f, 0.6f)
        else -> 0.75f
    }
    drawLine(
        MidnightArena.Lime.copy(alpha = edgePulse),
        center(0, 0) + Offset(-dx * 0.4f, -radius * 1.15f),
        center(0, n - 1) + Offset(dx * 0.4f, -radius * 1.15f),
        dx * 0.16f, StrokeCap.Round,
    )
    drawLine(
        MidnightArena.Lime.copy(alpha = edgePulse),
        center(n - 1, 0) + Offset(-dx * 0.4f, radius * 1.15f),
        center(n - 1, n - 1) + Offset(dx * 0.4f, radius * 1.15f),
        dx * 0.16f, StrokeCap.Round,
    )
    drawLine(
        MidnightArena.Violet.copy(alpha = 0.65f),
        center(0, 0) + Offset(-radius * 1.25f, -dy * 0.3f),
        center(n - 1, 0) + Offset(-radius * 1.25f, dy * 0.3f),
        dx * 0.16f, StrokeCap.Round,
    )
    drawLine(
        MidnightArena.Violet.copy(alpha = 0.65f),
        center(0, n - 1) + Offset(radius * 1.25f, -dy * 0.3f),
        center(n - 1, n - 1) + Offset(radius * 1.25f, dy * 0.3f),
        dx * 0.16f, StrokeCap.Round,
    )

    for (r in 0 until n) {
        for (c in 0 until n) {
            val ctr = center(r, c)
            drawPath(hexPath(ctr, radius * 0.94f), MidnightArena.Card)
            drawPath(
                hexPath(ctr, radius * 0.94f), MidnightArena.Border,
                style = Stroke(width = 1.5f),
            )
        }
    }

    fun stone(r: Int, c: Int, color: Color, pop: Float, glow: Float = 0f) {
        if (pop <= 0.01f) return
        val ctr = center(r, c)
        val rad = radius * 0.62f * (0.5f + 0.5f * pop)
        if (glow > 0.03f) {
            drawCircle(color.copy(alpha = 0.30f * glow), radius * 0.92f, ctr)
            drawCircle(
                color.copy(alpha = 0.85f * glow), radius * 0.80f, ctr,
                style = Stroke(width = dx * 0.07f),
            )
        }
        drawCircle(color.copy(alpha = pop), rad, ctr)
        drawCircle(
            Color.White.copy(alpha = 0.35f * pop), rad * 0.38f,
            ctr + Offset(-rad * 0.30f, -rad * 0.32f),
        )
    }

    when (step) {
        0 -> {
            // Stones alternate: yours, rival's, yours...
            val order = listOf(
                Triple(0, 2, true), Triple(1, 0, false), Triple(1, 2, true),
                Triple(2, 4, false), Triple(2, 1, true), Triple(2, 0, false),
                Triple(3, 1, true), Triple(3, 3, false), Triple(4, 1, true),
            )
            order.forEachIndexed { i, (r, c, isMine) ->
                val pop = stagger(p, i, order.size, 0.06f, 0.95f)
                stone(r, c, if (isMine) MidnightArena.Lime else MidnightArena.Violet, pop)
                if (pop in 0.02f..0.98f) {
                    pzTapRing(
                        center(r, c), radius * 0.95f, pop,
                        if (isMine) MidnightArena.Lime else MidnightArena.Violet,
                    )
                }
            }
        }
        1 -> {
            rival.forEach { (r, c) -> stone(r, c, MidnightArena.Violet.copy(alpha = 0.75f), 1f) }
            // Chain lights up stone by stone, top edge to bottom edge.
            val chainT = seg(p, 0.10f, 0.9f)
            pzTrail(
                mine.map { (r, c) -> center(r, c) }, chainT,
                MidnightArena.Lime, dx * 0.14f, alpha = 0.85f,
            )
            mine.forEachIndexed { i, (r, c) ->
                val glow = stagger(p, i, mine.size, 0.10f, 0.9f)
                stone(r, c, MidnightArena.Lime, 1f, glow = glow)
            }
            pzTickBadge(
                center(4, 1) + Offset(dx * 0.55f, dy * 0.55f), dx * 0.30f,
                seg(p, 0.82f, 1f),
            )
        }
        else -> {
            // Rival chain creeps left to right; your stone plugs the gap.
            val creep = seg(p, 0.05f, 0.55f)
            pzTrail(
                rivalPath.map { (r, c) -> center(r, c) }, creep,
                MidnightArena.Violet, dx * 0.12f, alpha = 0.55f, dashed = true,
            )
            listOf(2 to 0, 3 to 0, 3 to 2, 2 to 3, 2 to 4).forEachIndexed { i, (r, c) ->
                stone(r, c, MidnightArena.Violet, stagger(p, i, 5, 0.05f, 0.6f))
            }
            mine.filter { it != blocker }.forEach { (r, c) ->
                stone(r, c, MidnightArena.Lime.copy(alpha = 0.85f), 1f)
            }
            val blockPop = seg(p, 0.55f, 0.85f)
            stone(blocker.first, blocker.second, MidnightArena.Lime, blockPop, glow = blockPop)
            if (blockPop in 0.02f..0.98f) {
                pzTapRing(center(blocker.first, blocker.second), radius, blockPop, MidnightArena.Lime)
            }
            pzBurst(
                center(blocker.first, blocker.second), radius * 1.15f,
                seg(p, 0.78f, 1f), MidnightArena.Lime,
            )
            pzCross(
                center(3, 2) + Offset(dx * 0.42f, -dy * 0.5f), dx * 0.42f,
                MidnightArena.Violet, alpha = seg(p, 0.8f, 1f),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Queens — one queen per row / column / colour, none touching.
// ---------------------------------------------------------------------------

private fun DrawScope.pzQueens(step: Int, p: Float) {
    // Four connected regions, exactly one solution queen in each.
    val regions = listOf(
        listOf(0, 0, 0, 1),
        listOf(2, 0, 1, 1),
        listOf(2, 2, 3, 1),
        listOf(2, 3, 3, 3),
    )
    val regionColors = listOf(
        Color(0xFF7C3AED), Color(0xFF22D3EE), Color(0xFFF59E0B),
        Color(0xFFFB7185),
    )
    val queens = listOf(0 to 1, 1 to 3, 2 to 0, 3 to 2)
    val b = pzBoard(4, 4)

    if (step == 0) {
        // Row band follows the queen being placed: one per row.
        val activeRow = (seg(p, 0.05f, 0.95f) * 4).toInt().coerceIn(0, 3)
        drawRoundRect(
            MidnightArena.Lime.copy(alpha = 0.10f),
            Offset(b.origin.x - b.cell * 0.06f, b.origin.y + activeRow * b.pitch),
            Size(b.width + b.cell * 0.12f, b.pitch),
            CornerRadius(b.cell * 0.22f, b.cell * 0.22f),
        )
    }

    for (r in 0..3) {
        for (c in 0..3) {
            pzCell(b, r, c, regionColors[regions[r][c]].copy(alpha = 0.26f))
        }
    }
    // Region outlines; step 2 lights each region as its queen lands.
    for (region in 0..3) {
        val cells = buildSet {
            for (r in 0..3) for (c in 0..3) if (regions[r][c] == region) add(r to c)
        }
        val queenIdx = queens.indexOfFirst { (r, c) -> regions[r][c] == region }
        val alpha = when (step) {
            2 -> 0.35f + 0.65f * stagger(p, queenIdx.coerceAtLeast(0), 4, 0.08f, 0.9f)
            else -> 0.65f
        }
        pzGroupEdges(b, cells, regionColors[region], width = b.cell * 0.05f, alpha = alpha)
    }

    fun queenAt(ctr: Offset, pop: Float, color: Color, glow: Float = 0f) {
        if (pop <= 0.01f) return
        if (glow > 0.03f) {
            drawCircle(MidnightArena.Lime.copy(alpha = 0.25f * glow), b.cell * 0.46f, ctr)
        }
        pzCrown(ctr, b.cell * 0.62f * (0.6f + 0.4f * pop), color, alpha = pop)
    }

    when (step) {
        0 -> queens.forEachIndexed { i, (r, c) ->
            val pop = stagger(p, i, queens.size, 0.08f, 0.92f)
            queenAt(b.center(r, c), pop, MidnightArena.Text, glow = pop)
            pzTickBadge(
                Offset(b.origin.x + b.width + b.cell * 0.02f, b.center(r, c).y),
                b.cell * 0.17f, seg(p, 0.30f + i * 0.18f, 0.50f + i * 0.18f),
            )
        }
        1 -> {
            // Three queens sit legally; the fourth starts touching a
            // neighbour (rose attack lines), then slides to safety.
            val fixed = listOf(0 to 1, 2 to 0, 3 to 2)
            fixed.forEach { (r, c) -> queenAt(b.center(r, c), 1f, MidnightArena.Text) }
            val slide = seg(p, 0.48f, 0.82f)
            val bad = b.center(1, 2)
            val good = b.center(1, 3)
            val ctr = bad + (good - bad) * slide
            val danger = 1f - slide
            if (danger > 0.03f) {
                val rose = MidnightArena.Rose.copy(alpha = 0.85f * danger)
                // Diagonal touch + shared column with the queen below.
                drawLine(rose, b.center(0, 1), bad, b.cell * 0.06f, StrokeCap.Round)
                drawLine(rose, bad, b.center(3, 2), b.cell * 0.06f, StrokeCap.Round)
                drawCircle(
                    MidnightArena.Rose.copy(alpha = 0.18f * danger), b.cell * 0.48f, bad,
                )
                pzCross(
                    bad + Offset(b.cell * 0.38f, -b.cell * 0.38f), b.cell * 0.32f,
                    MidnightArena.Rose, alpha = danger,
                )
            }
            queenAt(
                ctr, 1f,
                if (slide < 0.5f) MidnightArena.Rose else MidnightArena.Text,
                glow = slide,
            )
            pzTickBadge(
                good + Offset(b.cell * 0.38f, -b.cell * 0.38f), b.cell * 0.18f,
                seg(p, 0.82f, 1f),
            )
        }
        else -> {
            queens.forEachIndexed { i, (r, c) ->
                val pop = stagger(p, i, queens.size, 0.08f, 0.9f)
                queenAt(b.center(r, c), pop, MidnightArena.Text, glow = pop)
                if (pop in 0.02f..0.98f) {
                    pzTapRing(b.center(r, c), b.cell * 0.52f, pop, MidnightArena.Lime)
                }
            }
            pzBurst(
                Offset(size.width / 2f, size.height / 2f), b.cell * 1.2f,
                seg(p, 0.85f, 1f), MidnightArena.Lime,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Tango — suns and moons; "=" neighbours match, "x" neighbours differ.
// ---------------------------------------------------------------------------

private fun DrawScope.pzTango(step: Int, p: Float, measurer: TextMeasurer) {
    // true = sun, false = moon. Half of each in every row and column.
    val grid = listOf(
        listOf(true, false, true, false),
        listOf(false, true, false, true),
        listOf(true, false, false, true),
        listOf(false, true, true, false),
    )
    val equalsPairs = listOf((2 to 1) to (2 to 2), (3 to 1) to (3 to 2))
    val crossPairs = listOf((0 to 0) to (0 to 1), (0 to 2) to (1 to 2))
    val b = pzBoard(4, 4)

    fun pairHighlight(pair: Pair<Pair<Int, Int>, Pair<Int, Int>>, alpha: Float, color: Color) {
        if (alpha <= 0.01f) return
        listOf(pair.first, pair.second).forEach { (r, c) ->
            pzCell(
                b, r, c, color.copy(alpha = 0.16f * alpha),
                border = color.copy(alpha = alpha), borderW = b.cell * 0.05f,
            )
        }
    }

    for (r in 0..3) {
        for (c in 0..3) {
            pzCell(b, r, c, MidnightArena.Card)
        }
    }
    if (step == 1) {
        equalsPairs.forEachIndexed { i, pair ->
            pairHighlight(pair, stagger(p, i, 2, 0.10f, 0.85f), MidnightArena.Lime)
        }
    }
    if (step == 2) {
        crossPairs.forEachIndexed { i, pair ->
            pairHighlight(pair, stagger(p, i, 2, 0.10f, 0.85f), MidnightArena.Rose)
        }
    }

    for (r in 0..3) {
        for (c in 0..3) {
            val idx = r * 4 + c
            val inEquals = equalsPairs.any { it.first == (r to c) || it.second == (r to c) }
            val inCross = crossPairs.any { it.first == (r to c) || it.second == (r to c) }
            val pop = when (step) {
                0 -> stagger(p, idx, 16, 0.05f, 0.92f)
                1 -> if (inEquals) 1f else 0.45f
                else -> if (inCross) 1f else 0.45f
            }
            // Step 0 toggle demo: one cell starts as a sun, flips to moon.
            val isSun = if (step == 0 && r == 2 && c == 2 && p < 0.62f) true else grid[r][c]
            val ctr = b.center(r, c)
            if (isSun) {
                pzSun(ctr, b.cell * 0.34f * (0.6f + 0.4f * pop), alpha = pop)
            } else {
                pzMoon(ctr, b.cell * 0.34f * (0.6f + 0.4f * pop), MidnightArena.Card, alpha = pop)
            }
            if (step == 0 && r == 2 && c == 2) {
                val tap = seg(p, 0.45f, 0.75f)
                if (tap in 0.02f..0.98f) pzTapRing(ctr, b.cell * 0.52f, tap, MidnightArena.Cyan)
            }
        }
    }

    fun badge(pair: Pair<Pair<Int, Int>, Pair<Int, Int>>, label: String, glow: Float) {
        val a = b.center(pair.first.first, pair.first.second)
        val c = b.center(pair.second.first, pair.second.second)
        val ctr = (a + c) / 2f
        val radius = b.cell * 0.20f
        drawCircle(
            if (glow > 0.5f) MidnightArena.Lime else MidnightArena.Surface,
            radius, ctr,
        )
        drawCircle(
            MidnightArena.Gold.copy(alpha = 0.55f + 0.45f * glow), radius, ctr,
            style = Stroke(width = b.cell * 0.035f),
        )
        pzText(
            measurer, label, ctr, b.cell * 0.30f,
            if (glow > 0.5f) MidnightArena.OnPrimary else MidnightArena.Gold,
        )
    }
    equalsPairs.forEachIndexed { i, pair ->
        badge(pair, "=", if (step == 1) stagger(p, i, 2, 0.10f, 0.85f) else 0f)
    }
    crossPairs.forEachIndexed { i, pair ->
        badge(pair, "×", if (step == 2) stagger(p, i, 2, 0.10f, 0.85f) else 0f)
    }

    if (step == 1) {
        equalsPairs.forEachIndexed { i, pair ->
            val ctr = b.center(pair.second.first, pair.second.second)
            pzTickBadge(
                ctr + Offset(b.cell * 0.38f, -b.cell * 0.38f), b.cell * 0.18f,
                seg(p, 0.45f + i * 0.28f, 0.68f + i * 0.28f),
            )
        }
    }
    if (step == 2) {
        crossPairs.forEachIndexed { i, pair ->
            val ctr = b.center(pair.second.first, pair.second.second)
            pzTickBadge(
                ctr + Offset(b.cell * 0.38f, -b.cell * 0.38f), b.cell * 0.18f,
                seg(p, 0.45f + i * 0.28f, 0.68f + i * 0.28f),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Zip — one path from 1, through every cell, ending at the last number.
// ---------------------------------------------------------------------------

private fun DrawScope.pzZip(step: Int, p: Float, measurer: TextMeasurer) {
    // Snake Hamiltonian path; waypoints 1..4 sit on it in order.
    val path = listOf(
        0 to 0, 0 to 1, 0 to 2, 0 to 3,
        1 to 3, 1 to 2, 1 to 1, 1 to 0,
        2 to 0, 2 to 1, 2 to 2, 2 to 3,
        3 to 3, 3 to 2, 3 to 1, 3 to 0,
    )
    val waypoints = mapOf((0 to 0) to 1, (1 to 1) to 2, (2 to 2) to 3, (3 to 0) to 4)
    val b = pzBoard(4, 4, topReserve = size.height * 0.12f)

    val drawT = when (step) {
        0 -> seg(p, 0.15f, 0.9f) * 0.22f
        1 -> seg(p, 0.05f, 0.95f)
        else -> 1f
    }
    val visited = (drawT * (path.size - 1)).toInt().coerceIn(0, path.size - 1)

    for (r in 0..3) {
        for (c in 0..3) {
            val idx = path.indexOf(r to c)
            val done = idx <= visited
            val isWaypoint = (r to c) in waypoints
            pzCell(
                b, r, c,
                fill = if (done) MidnightArena.Violet.copy(alpha = 0.34f) else MidnightArena.Card,
                border = when {
                    isWaypoint -> MidnightArena.Gold.copy(alpha = 0.85f)
                    done -> MidnightArena.Violet.copy(alpha = 0.8f)
                    else -> MidnightArena.Border
                },
                borderW = if (isWaypoint) b.cell * 0.05f else 1.5f,
            )
        }
    }

    val centers = path.map { (r, c) -> b.center(r, c) }
    pzTrail(centers, drawT, MidnightArena.Lime, b.cell * 0.16f, alpha = 0.9f)
    val head = pzAlongPath(centers, drawT)
    drawCircle(MidnightArena.Lime.copy(alpha = 0.30f), b.cell * 0.32f, head)
    drawCircle(MidnightArena.Lime, b.cell * 0.19f, head)
    drawCircle(MidnightArena.OnPrimary, b.cell * 0.08f, head)

    // Waypoint numbers on gold discs.
    waypoints.forEach { (cell, number) ->
        val ctr = b.center(cell.first, cell.second)
        val glow = when {
            step == 0 && number == 1 -> seg(p, 0.05f, 0.4f)
            step == 2 -> stagger(p, number - 1, 4, 0.08f, 0.85f)
            else -> 0f
        }
        if (glow > 0.03f) {
            drawCircle(MidnightArena.Gold.copy(alpha = 0.30f * glow), b.cell * 0.44f, ctr)
        }
        drawCircle(MidnightArena.Gold, b.cell * 0.30f, ctr)
        pzText(measurer, "$number", ctr, b.cell * 0.42f, MidnightArena.OnPrimary)
        if (step == 2) {
            pzTickBadge(
                ctr + Offset(b.cell * 0.36f, -b.cell * 0.36f), b.cell * 0.17f,
                seg(p, 0.25f + (number - 1) * 0.18f, 0.45f + (number - 1) * 0.18f),
            )
        }
    }

    when (step) {
        0 -> {
            val tap = seg(p, 0.08f, 0.5f)
            if (tap in 0.02f..0.98f) {
                pzTapRing(b.center(0, 0), b.cell * 0.58f, tap, MidnightArena.Gold)
            }
        }
        1 -> {
            // Cell counter: every cell, counted as the path snakes.
            val count = visited + 1
            pzText(
                measurer, "$count/16", Offset(size.width / 2f, size.height * 0.065f),
                size.height * 0.075f, MidnightArena.Lime,
            )
        }
        else -> {
            pzBurst(b.center(3, 0), b.cell * 0.9f, seg(p, 0.55f, 0.95f), MidnightArena.Gold)
        }
    }
}

// ---------------------------------------------------------------------------
// Flip Match — flip two cards, match the pairs, clear the board.
// ---------------------------------------------------------------------------

private enum class PzSymbol { STAR, MOON, SUN, BOLT, TARGET, DIAMOND }

private fun DrawScope.pzFlipMatch(step: Int, p: Float) {
    val cols = 4
    val rows = 3
    // Pair id per card; each id appears exactly twice.
    val pairIds = listOf(0, 1, 2, 3, 4, 0, 5, 2, 5, 1, 3, 4)
    val symbols = listOf(
        PzSymbol.STAR, PzSymbol.MOON, PzSymbol.SUN,
        PzSymbol.BOLT, PzSymbol.TARGET, PzSymbol.DIAMOND,
    )
    val symbolColors = listOf(
        MidnightArena.Gold, MidnightArena.Cyan, Color(0xFFFB923C),
        MidnightArena.Lime, MidnightArena.Rose, MidnightArena.Violet,
    )
    val b = pzBoard(rows, cols, widthFrac = 0.92f)
    val cardW = b.cell * 0.94f
    val cardH = b.pitch * 0.94f

    fun symbol(kind: PzSymbol, ctr: Offset, radius: Float, color: Color, alpha: Float) {
        when (kind) {
            PzSymbol.STAR -> pzStar(ctr, radius, color, alpha)
            PzSymbol.MOON -> pzMoon(ctr, radius, MidnightArena.Elevated, alpha)
            PzSymbol.SUN -> pzSun(ctr, radius, alpha)
            PzSymbol.BOLT -> pzBolt(ctr, radius * 1.9f, color, alpha)
            PzSymbol.TARGET -> pzTarget(ctr, radius * 0.85f, color, alpha)
            PzSymbol.DIAMOND -> pzDiamond(ctr, radius, color, alpha)
        }
    }

    // Flip state per card: 0 = back, 1 = face up. Cleared pairs fade out.
    fun flipOf(index: Int): Float = when (step) {
        0 -> if (index == 0 || index == 1) {
            stagger(p, index, 2, 0.12f, 0.8f)
        } else {
            0f
        }
        1 -> if (pairIds[index] == 0) {
            stagger(p, if (index == 0) 0 else 1, 2, 0.12f, 0.8f)
        } else {
            0f
        }
        else -> stagger(p, pairIds[index], 6, 0.05f, 0.88f)
    }
    fun clearedOf(index: Int): Float =
        if (step == 2) seg(p, 0.30f + pairIds[index] * 0.11f, 0.55f + pairIds[index] * 0.11f) else 0f

    for (index in 0 until rows * cols) {
        val r = index / cols
        val c = index % cols
        val flip = flipOf(index)
        val cleared = clearedOf(index)
        val faceUp = flip > 0.5f
        // Squash horizontally through the flip, like a turning card.
        val squash = abs(1f - 2f * flip).coerceAtLeast(0.08f)
        val w = cardW * squash
        val shake = if (step == 0 && (index == 0 || index == 1) && flip > 0.85f) {
            sin(seg(p, 0.8f, 1f) * PI.toFloat() * 4f) * cardW * 0.03f * (1f - seg(p, 0.8f, 1f))
        } else {
            0f
        }
        val ctr = b.center(r, c) + Offset(shake, 0f)
        val tl = ctr - Offset(w / 2f, cardH / 2f)
        val rad = CornerRadius(cardW * 0.16f, cardW * 0.16f)
        val matched = (step == 1 && pairIds[index] == 0 && flip > 0.85f) ||
            (step == 2 && flip > 0.85f)
        val alpha = 1f - 0.78f * cleared

        if (cleared > 0.5f) {
            // Cleared slot: faint outline + tick where the pair was.
            drawRoundRect(
                MidnightArena.Lime.copy(alpha = 0.35f * cleared),
                b.center(r, c) - Offset(cardW / 2f, cardH / 2f),
                Size(cardW, cardH), rad, style = Stroke(width = 1.5f),
            )
            pzTick(b.center(r, c), cardW * 0.42f, MidnightArena.Lime, alpha = 0.75f * cleared)
            continue
        }

        drawRoundRect(
            (if (faceUp) MidnightArena.Elevated else MidnightArena.Violet)
                .copy(alpha = if (faceUp) alpha else 0.55f * alpha),
            tl, Size(w, cardH), rad,
        )
        drawRoundRect(
            when {
                matched -> MidnightArena.Lime.copy(alpha = alpha)
                faceUp -> MidnightArena.Border
                else -> MidnightArena.Violet.copy(alpha = 0.9f * alpha)
            },
            tl, Size(w, cardH), rad,
            style = Stroke(width = if (matched) cardW * 0.045f else 1.5f),
        )
        if (faceUp) {
            symbol(
                symbols[pairIds[index]], ctr, cardW * 0.30f * squash,
                symbolColors[pairIds[index]], alpha = alpha,
            )
        } else if (squash > 0.5f) {
            // Card-back diamond motif.
            pzDiamond(
                ctr, cardW * 0.26f * squash, MidnightArena.Text,
                alpha = 0.35f * alpha,
            )
            drawCircle(
                MidnightArena.Text.copy(alpha = 0.35f * alpha),
                cardW * 0.07f * squash, ctr,
            )
        }
    }

    when (step) {
        0 -> {
            // Two different symbols: no match.
            pzCross(
                Offset(size.width / 2f, b.origin.y - cardH * 0.28f),
                cardW * 0.4f, MidnightArena.Rose, alpha = seg(p, 0.78f, 0.95f),
            )
        }
        1 -> {
            val a = b.center(0, 0)
            val c = b.center(1, 1)
            pzTrail(listOf(a, c), seg(p, 0.55f, 0.85f), MidnightArena.Lime, cardW * 0.07f, alpha = 0.8f, dashed = true)
            pzTickBadge(
                Offset(size.width / 2f, b.origin.y - cardH * 0.28f),
                cardW * 0.24f, seg(p, 0.78f, 0.97f),
            )
        }
        else -> {
            pzBurst(
                Offset(size.width / 2f, size.height / 2f), cardW * 1.1f,
                seg(p, 0.85f, 1f), MidnightArena.Lime,
            )
        }
    }
}
