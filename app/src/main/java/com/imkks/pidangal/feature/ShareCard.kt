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

    fun shareText(bout: BoutOutcome, name: String): String {
        val verb = when (bout.result) {
            SessionResults.WIN -> "beat"
            SessionResults.DRAW -> "drew with"
            else -> "faced"
        }
        return "π Pi Dangal — $name $verb ${bout.bot.name} in ${bout.gameName}: " +
            "${bout.score}–${bout.botScore} · Rating ${bout.ratingAfter} (${Rating.bandFor(bout.ratingAfter).name})" +
            (if (bout.streakDays > 0) " · ${bout.streakDays}-day streak" else "") +
            "\nDimaag ka dangal. Roz ka akhada."
    }

    /** Renders a 1080×1350 Midnight Arena result card PNG into cache/shared. */
    fun renderPng(context: Context, bout: BoutOutcome, name: String): File {
        val w = 1080; val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF070812.toInt() }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        // Violet ambient glow + lime π mark
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x337C3AED }
        c.drawCircle(w * 0.85f, h * 0.08f, 420f, glow)
        c.drawCircle(w * 0.08f, h * 0.92f, 360f, glow)
        fun text(s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = true, center: Boolean = true) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; textSize = size
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
            }
            c.drawText(s, x, y, p)
        }
        val lime = 0xFFA3E635.toInt(); val white = 0xFFF4F6FF.toInt()
        val muted = 0xFF9AA3C7.toInt(); val gold = 0xFFF5B544.toInt()
        text("π", w / 2f, 230f, 170f, lime)
        text("PI DANGAL", w / 2f, 320f, 64f, white)
        val title = when (bout.result) {
            SessionResults.WIN -> "VICTORY"; SessionResults.DRAW -> "DRAW"
            SessionResults.RESIGN -> "RESIGNED"; else -> "DEFEAT"
        }
        text(title, w / 2f, 500f, 130f, if (bout.result == SessionResults.WIN) lime else white)
        text("${bout.gameName} vs ${bout.bot.name} · Tier ${bout.bot.tier}", w / 2f, 570f, 44f, muted, bold = false)
        // Score card
        val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF12142B.toInt() }
        c.drawRoundRect(RectF(90f, 640f, w - 90f, 950f), 48f, 48f, card)
        text(name.uppercase().take(14), w * 0.30f, 730f, 40f, lime)
        text(bout.bot.name.uppercase(), w * 0.70f, 730f, 40f, muted)
        text("%,d".format(bout.score), w * 0.30f, 870f, 120f, white)
        text("VS", w / 2f, 850f, 52f, muted)
        text("%,d".format(bout.botScore), w * 0.70f, 870f, 120f, muted)
        text("${bout.correct}/${bout.attempted} correct", w / 2f, 925f, 38f, muted, bold = false)
        val delta = bout.ratingAfter - bout.ratingBefore
        text("Rating ${bout.ratingAfter} (${if (delta >= 0) "+$delta" else "$delta"}) · ${Rating.bandFor(bout.ratingAfter).name}",
            w / 2f, 1050f, 48f, white)
        val chips = buildList {
            if (bout.piesEarned > 0) add("+${bout.piesEarned} Pies")
            if (bout.xpEarned > 0) add("+${bout.xpEarned} XP")
            if (bout.streakDays > 0) add("${bout.streakDays}-day streak")
        }
        if (chips.isNotEmpty()) text(chips.joinToString("   ·   "), w / 2f, 1130f, 42f, gold)
        text("Dimaag ka dangal. Roz ka akhada.", w / 2f, 1260f, 44f, muted, bold = false)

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
