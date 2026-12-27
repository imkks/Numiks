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

    /**
     * Showing up pays a little even in defeat (difficulty report row 18):
     * a rated loss earns [LOSS_PIES], a draw [DRAW_PIES]. The win table is
     * unchanged, so winning still pays 2.5–10× a loss. Callers apply
     * [BoutDifficulty.adjustPies] on top for Easy/Hard bouts.
     */
    const val LOSS_PIES = 4
    const val DRAW_PIES = 6

    /** Per-solve Pies while in Pi Seedhi Club 1 (row 20), once per puzzle. */
    const val SEEDHI_CLUB1_SOLVE_PIES = 2

    /** Pies per completed Akhada Drill set (row 21), capped per local day. */
    const val DRILL_SET_PIES = 5
    const val DRILL_DAILY_PIES_CAP = 15

    // ---- Pies: spend ------------------------------------------------------

    // Help prices lowered (row 20) so a losing beginner's daily income
    // actually covers a hint/skip instead of the escape hatches being
    // decorative exactly when they are needed.
    const val SEEDHI_HINT_COST_PIES = 10
    const val EXTRA_SKIP_COST_PIES = 20
    const val STREAK_SHIELD_COST_PIES = 100
    const val XP_BOOSTER_15MIN_COST_PIES = 60
    const val XP_BOOSTER_24H_COST_PIES = 250

    /**
     * Maximum (legacy flat) streak-repair price. The price actually charged
     * scales with the streak being restored — see [streakRepairCost].
     * Kept so older call sites keep compiling; new UI must display
     * `streakRepairCost(restoredStreakDays)`, not this constant.
     */
    const val STREAK_REPAIR_COST_PIES = 200

    /**
     * Streak-repair price for restoring a streak of [streakDays] days
     * (row 20): proportionate to what is being saved instead of a flat 200
     * that cost a new player ~13 days of income.
     *
     * - streak ≤ 7 days → 50 Pies
     * - 8–14 days → 100 Pies
     * - 15–30 days → 150 Pies
     * - 31+ days → 200 Pies ([STREAK_REPAIR_COST_PIES], the cap)
     */
    fun streakRepairCost(streakDays: Int): Int = when {
        streakDays <= 7 -> 50
        streakDays <= 14 -> 100
        streakDays <= 30 -> 150
        else -> STREAK_REPAIR_COST_PIES
    }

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
    /** Club-1 Seedhi solve award for one puzzle, e.g. `seedhi:club1:L3:P2`. */
    fun seedhiClub1SolveKey(levelKey: String): String = "seedhi:club1:$levelKey"

    /**
     * Drill-set award for one set on one local date, e.g.
     * `drill:2026-12-27:set:<setKey>`. [setKey] must be a stable id for the
     * set (generated when the set starts) so a retry re-uses the same key
     * and cannot double-pay; distinct sets on the same day pay up to
     * [DRILL_DAILY_PIES_CAP] in total.
     */
    fun drillSetKey(date: LocalDate, setKey: String): String = "drill:$date:set:$setKey"

    fun tierUpKey(bandName: String): String {
        val slug = bandName.trim().lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return "tierup:$slug"
    }
}
