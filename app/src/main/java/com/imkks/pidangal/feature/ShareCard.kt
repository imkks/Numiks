package com.imkks.pidangal.feature

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.imkks.pidangal.data.SessionResults
import com.imkks.pidangal.domain.Rating
import java.io.File
import java.io.FileOutputStream

/** Offline share-result card: drawn locally, shared via Android share sheet. */
object ShareCard {

    /** One-word verdict — graphic first, words second. */
    private fun verdict(result: String): String = when (result) {
        SessionResults.WIN -> "JEET!"
        SessionResults.DRAW -> "BARABAR"
        SessionResults.RESIGN -> "CHHODA"
        else -> "HAAR"
    }

    /**
     * Stars from real accuracy when answers were attempted; for
     * solve-or-not puzzles (attempted <= 1) they mark the result only.
     */
    private fun stars(bout: BoutOutcome): Int = when {
        bout.attempted > 1 -> {
            val acc = bout.correct.toFloat() / bout.attempted
            when {
                acc >= 0.9f -> 3
                acc >= 0.6f -> 2
                acc > 0f -> 1
                else -> 0
            }
        }
        bout.result == SessionResults.WIN -> 3
        bout.result == SessionResults.DRAW -> 1
        else -> 0
    }

    fun shareText(bout: BoutOutcome, name: String): String =
        "π Pi Dangal — $name: ${verdict(bout.result)} " +
            "${bout.score}–${bout.botScore} vs ${bout.bot.name} · ${bout.gameName}" +
            "\nRating ${bout.ratingAfter} (${Rating.bandFor(bout.ratingAfter).name})" +
            (if (bout.streakDays > 0) " · Streak ${bout.streakDays}" else "") +
            "\nRoz ka akhada."

    /** Rival face: tier ring + mood from the result. Drawn, no assets. */
    private fun drawRival(c: Canvas, cx: Float, cy: Float, r: Float, tier: Int, result: String) {
        val ringColors = intArrayOf(
            0xFF9AA3C7.toInt(), 0xFF22D3EE.toInt(), 0xFFA3E635.toInt(), 0xFFF5B544.toInt(),
            0xFFFB7185.toInt(), 0xFF7C3AED.toInt(), 0xFFF59E0B.toInt(), 0xFFFFD700.toInt(),
        )
        fun paint(color: Int, style: Paint.Style = Paint.Style.FILL, stroke: Float = 0f) =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; this.style = style; strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            }
        // Strength flames behind the ring: one per tier, capped for space.
        val flame = paint(0xFFF59E0B.toInt())
        val flames = tier.coerceIn(1, 8)
        for (i in 0 until flames) {
            val angle = Math.PI * (0.15 + 0.7 * i / maxOf(1, flames - 1)) // top arc
            val fx = cx + (r * 1.18f * kotlin.math.cos(angle)).toFloat() * -1f
            val fy = cy - (r * 1.18f * kotlin.math.sin(angle)).toFloat()
            c.drawCircle(fx, fy, r * 0.13f, flame)
        }
        c.drawCircle(cx, cy, r, paint(0xFF1B1E36.toInt()))
        c.drawCircle(
            cx, cy, r,
            paint(ringColors[(tier - 1).coerceIn(0, 7)], Paint.Style.STROKE, r * 0.09f),
        )
        val ink = paint(0xFFF4F6FF.toInt(), Paint.Style.STROKE, r * 0.07f)
        val eyeY = cy - r * 0.12f
        val eyeDx = r * 0.34f
        when (result) {
            SessionResults.WIN -> { // rival beaten: X eyes, flat mouth
                for (sign in listOf(-1f, 1f)) {
                    val ex = cx + sign * eyeDx; val d = r * 0.13f
                    c.drawLine(ex - d, eyeY - d, ex + d, eyeY + d, ink)
                    c.drawLine(ex - d, eyeY + d, ex + d, eyeY - d, ink)
                }
                c.drawLine(cx - r * 0.22f, cy + r * 0.42f, cx + r * 0.22f, cy + r * 0.42f, ink)
            }
            SessionResults.DRAW -> { // level: dot eyes, straight mouth
                for (sign in listOf(-1f, 1f)) {
                    c.drawCircle(cx + sign * eyeDx, eyeY, r * 0.07f, paint(0xFFF4F6FF.toInt()))
                }
                c.drawLine(cx - r * 0.2f, cy + r * 0.4f, cx + r * 0.2f, cy + r * 0.4f, ink)
            }
            else -> { // rival on top: fierce brows, grin
                for (sign in listOf(-1f, 1f)) {
                    val ex = cx + sign * eyeDx
                    c.drawCircle(ex, eyeY, r * 0.07f, paint(0xFFF4F6FF.toInt()))
                    c.drawLine(
                        ex - sign * r * 0.18f, eyeY - r * 0.34f,
                        ex + sign * r * 0.16f, eyeY - r * 0.18f, ink,
                    )
                }
                c.drawArc(
                    RectF(cx - r * 0.34f, cy + r * 0.08f, cx + r * 0.34f, cy + r * 0.62f),
                    15f, 150f, false, ink,
                )
            }
        }
    }

    private fun drawStar(c: Canvas, cx: Float, cy: Float, r: Float, filled: Boolean) {
        val path = android.graphics.Path()
        for (i in 0 until 10) {
            val rad = if (i % 2 == 0) r else r * 0.45f
            val a = -Math.PI / 2 + i * Math.PI / 5
            val x = cx + (rad * kotlin.math.cos(a)).toFloat()
            val y = cy + (rad * kotlin.math.sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        c.drawPath(
            path,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (filled) 0xFFF5B544.toInt() else 0xFF3A3F5E.toInt()
            },
        )
    }

    private fun drawFlame(c: Canvas, cx: Float, cy: Float, r: Float) {
        val path = android.graphics.Path().apply {
            moveTo(cx, cy - r)
            cubicTo(cx + r * 0.75f, cy - r * 0.25f, cx + r * 0.6f, cy + r * 0.55f, cx, cy + r * 0.85f)
            cubicTo(cx - r * 0.6f, cy + r * 0.55f, cx - r * 0.75f, cy - r * 0.25f, cx, cy - r)
            close()
        }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF59E0B.toInt() })
        c.drawCircle(cx, cy + r * 0.35f, r * 0.3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5B544.toInt() })
    }

    /** Renders a 1080×1350 Midnight Arena result card PNG into cache/shared. */
    fun renderPng(context: Context, bout: BoutOutcome, name: String): File {
        val w = 1080; val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF070812.toInt() }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x337C3AED }
        c.drawCircle(w * 0.85f, h * 0.08f, 420f, glow)
        c.drawCircle(w * 0.08f, h * 0.92f, 360f, glow)
        fun text(s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = true) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; textSize = size
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                textAlign = Paint.Align.CENTER
            }
            c.drawText(s, x, y, p)
        }
        val lime = 0xFFA3E635.toInt(); val white = 0xFFF4F6FF.toInt()
        val muted = 0xFF9AA3C7.toInt(); val gold = 0xFFF5B544.toInt()
        val rose = 0xFFFB7185.toInt()
        val won = bout.result == SessionResults.WIN

        // App mark + verdict + rival face: the whole story in one glance.
        text("π PI DANGAL", w / 2f, 120f, 58f, white)
        text(
            verdict(bout.result), w / 2f, 300f, 190f,
            if (won) lime else if (bout.result == SessionResults.DRAW) gold else rose,
        )
        drawRival(c, w / 2f, 510f, 130f, bout.bot.tier, bout.result)
        text(bout.bot.name.uppercase(), w / 2f, 720f, 52f, muted)
        text(bout.gameName, w / 2f, 782f, 42f, muted, bold = false)

        // Big score.
        text(name.uppercase().take(14), w * 0.28f, 880f, 42f, lime)
        text(bout.bot.name.uppercase(), w * 0.72f, 880f, 42f, muted)
        text("%,d".format(bout.score), w * 0.28f, 1030f, 170f, white)
        text("–", w / 2f, 1000f, 90f, muted)
        text("%,d".format(bout.botScore), w * 0.72f, 1030f, 170f, muted)

        // Stars + streak flame + rewards: icon-numbers only.
        val starCount = stars(bout)
        for (i in 0 until 3) drawStar(c, w / 2f + (i - 1) * 96f, 1115f, 40f, i < starCount)
        val chips = buildList {
            if (bout.piesEarned > 0) add("+${bout.piesEarned} π")
            if (bout.xpEarned > 0) add("+${bout.xpEarned} XP")
        }
        if (chips.isNotEmpty()) text(chips.joinToString("   "), w / 2f, 1215f, 50f, gold)
        val delta = bout.ratingAfter - bout.ratingBefore
        text(
            "${bout.ratingAfter} (${if (delta >= 0) "+$delta" else "$delta"})",
            w * 0.30f, 1300f, 52f, white,
        )
        if (bout.streakDays > 0) {
            drawFlame(c, w * 0.66f, 1278f, 34f)
            text("${bout.streakDays}", w * 0.73f, 1300f, 56f, gold)
        }
        text("Roz ka akhada.", w * 0.86f, 1300f, 36f, muted, bold = false)

        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "pidangal-result-${bout.sessionId.take(8)}.png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return file
    }

    /** Shares image + text; falls back to text-only if rendering/provider fails. */
    fun share(context: Context, bout: BoutOutcome, name: String) {
        val text = shareText(bout, name)
        val intent = try {
            val file = renderPng(context, bout, name)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (e: Exception) {
            Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
        }
        context.startActivity(Intent.createChooser(intent, "Share result"))
    }
}
