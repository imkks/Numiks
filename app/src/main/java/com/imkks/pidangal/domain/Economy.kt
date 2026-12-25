package com.imkks.pidangal.domain

import java.time.LocalDate
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pies (currency) and XP award rules plus ledger idempotency keys (plan §4.8).
 *
 * Every award that must happen at most once carries a deterministic
 * idempotency key; the ledger stores the key with a unique constraint so a
 * double-claim (retry, re-entry, process death) can never pay twice.
 * Pure functions only.
 */
object Economy {

    // ---- Pies: earn -------------------------------------------------------

    /** Win-vs-bot Pies by bot tier, index 0 = tier 1 … index 7 = tier 8 (10 → 40). */
    val WIN_PIES_BY_TIER: List<Int> = listOf(10, 14, 19, 23, 27, 31, 36, 40)

    const val PLACEMENT_COMPLETE_PIES = 100
    const val QUEST_PIES = 15
    const val ALL_DAILIES_BONUS_PIES = 25
    const val TIER_UP_PIES = 100
    const val SEEDHI_CLUB_COMPLETE_PIES = 75

    // ---- Pies: spend ------------------------------------------------------

    const val SEEDHI_HINT_COST_PIES = 20
    const val EXTRA_SKIP_COST_PIES = 30
    const val STREAK_SHIELD_COST_PIES = 150
    const val XP_BOOSTER_15MIN_COST_PIES = 60
    const val XP_BOOSTER_24H_COST_PIES = 250
    const val STREAK_REPAIR_COST_PIES = 200

    // ---- XP ---------------------------------------------------------------

    const val WIN_XP_BONUS = 20
    const val QUEST_XP = 30

    /** Seedhi solve XP before the combo multiplier (×1…×3 applied by caller). */
    const val SEEDHI_SOLVE_XP = 15

    /** Pies for beating bot [botTier] (1..8, coerced into range). */
    fun winPies(botTier: Int): Int = WIN_PIES_BY_TIER[botTier.coerceIn(1, 8) - 1]

    /**
     * XP for a bout: score/10 rounded (half up), plus [WIN_XP_BONUS] on a win.
     * Negative scores (shouldn't happen) clamp to 0 base XP.
     */
    fun xpForBout(score: Int, win: Boolean): Int {
        val base = if (score <= 0) 0 else (score + 5) / 10
        return base + if (win) WIN_XP_BONUS else 0
    }

    // ---- Levels -----------------------------------------------------------

    /**
     * Cumulative XP required to *reach* [level] (level ≥ 1).
     * Curve: 100 × (level − 1)^1.5, so level 1 starts at 0 XP,
     * level 2 at 100, level 3 at 283, level 5 at 800, level 10 at 2700.
     */
    fun xpForLevel(level: Int): Int {
        if (level <= 1) return 0
        return (100.0 * (level - 1).toDouble().pow(1.5)).roundToInt()
    }

    /** Level for a cumulative [xp] total; minimum 1. Exact inverse of [xpForLevel]. */
    fun levelForXp(xp: Int): Int {
        if (xp <= 0) return 1
        var level = (xp / 100.0).pow(2.0 / 3.0).toInt() + 1
        if (level < 1) level = 1
        while (xpForLevel(level + 1) <= xp) level++
        while (level > 1 && xpForLevel(level) > xp) level--
        return level
    }

    /** XP earned inside the current level (0 at the moment of levelling up). */
    fun xpIntoLevel(xp: Int): Int = xp.coerceAtLeast(0) - xpForLevel(levelForXp(xp))

    /** XP span of the current level (from this level's threshold to the next). */
    fun xpSpanOfLevel(xp: Int): Int {
        val level = levelForXp(xp)
        return xpForLevel(level + 1) - xpForLevel(level)
    }

    /** Progress through the current level in [0, 1). */
    fun progressToNextLevel(xp: Int): Float {
        val span = xpSpanOfLevel(xp)
        if (span <= 0) return 0f
        return (xpIntoLevel(xp).toFloat() / span).coerceIn(0f, 1f)
    }

    // ---- Idempotency keys -------------------------------------------------

    /** Win award for one session; a session can pay its win Pies exactly once. */
    fun sessionWinKey(sessionId: String): String = "session:$sessionId:win"

    /** One daily quest on one date, e.g. `quest:2026-12-25:q1`. */
    fun questKey(date: LocalDate, questId: String): String = "quest:$date:$questId"

    /** All-dailies bonus for one date. */
    fun allDailiesKey(date: LocalDate): String = "quest:$date:all"

    /** Placement-complete award; once per player, ever. */
    fun placementKey(): String = "placement:complete"

    /**
     * Tier-up award for reaching [bandName]; once per band, ever — dropping
     * back below the band and re-climbing does not pay again, so the key is
     * deliberately date-free. Band name is slugified (`Amateur I` →
     * `tierup:amateur-i`).
     */
    fun tierUpKey(bandName: String): String {
        val slug = bandName.trim().lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return "tierup:$slug"
    }
}
