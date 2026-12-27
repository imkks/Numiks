package com.imkks.pidangal.domain

import kotlin.math.roundToInt

/**
 * Player-chosen bout difficulty (easy variety, 2026-12-27).
 *
 * This is a visible, honest choice in Arena bout setup — not rubber-banding.
 * [EASY] faces a gentler bot with gentler content and pays less; a defeat on
 * Easy never costs rating. [HARD] faces a stronger bot and pays a bonus.
 * [STANDARD] is the tuned default ladder from the difficulty analysis.
 *
 * Pure functions only; persistence lives in `data/Prefs.kt`
 * (`boutDifficulty` flow) and threading lives in the feature layer.
 */
enum class BoutDifficulty(
    val label: String,
    /** Bot tier offset vs the recommended/default tier. */
    val tierDelta: Int,
    /** Pies multiplier applied to win/loss/draw awards. */
    val piesMultiplier: Double,
    /** Multiplier on positive rating deltas (gains only). */
    val ratingGainMultiplier: Double,
    /** One-line honest trade-off shown in bout setup. */
    val tradeOff: String,
) {
    EASY(
        label = "Easy",
        tierDelta = -2,
        piesMultiplier = 0.6,
        ratingGainMultiplier = 0.5,
        tradeOff = "Gentler bot and questions. No rating loss on defeat, fewer Pies.",
    ),
    STANDARD(
        label = "Standard",
        tierDelta = 0,
        piesMultiplier = 1.0,
        ratingGainMultiplier = 1.0,
        tradeOff = "The regular dangal. Full Pies and rating.",
    ),
    HARD(
        label = "Hard",
        tierDelta = 1,
        piesMultiplier = 1.25,
        ratingGainMultiplier = 1.15,
        tradeOff = "Stronger bot, harder questions. Bonus Pies and rating.",
    ),
    ;

    /** Bot tier (1..8) to face when the ladder recommends [baseTier]. */
    fun adjustedTier(baseTier: Int): Int = (baseTier + tierDelta).coerceIn(1, 8)

    /**
     * Rating fed to question/board generation. Easy caps content at the top
     * of band 1 (below the 1200 band-2 threshold); Hard lifts it one band
     * step; Standard passes the player's difficulty rating through.
     */
    fun contentRating(difficultyRating: Int): Int = when (this) {
        EASY -> minOf(difficultyRating, EASY_CONTENT_RATING_CAP)
        STANDARD -> difficultyRating
        HARD -> difficultyRating + HARD_CONTENT_RATING_LIFT
    }

    /**
     * Rating delta after difficulty rules: Easy defeats (and any negative
     * delta on Easy) cost nothing; gains scale by [ratingGainMultiplier].
     */
    fun adjustRatingDelta(rawDelta: Double): Double = when {
        rawDelta <= 0.0 -> if (this == EASY) 0.0 else rawDelta
        else -> rawDelta * ratingGainMultiplier
    }

    /** Pies award after the difficulty multiplier, never negative. */
    fun adjustPies(basePies: Int): Int =
        (basePies * piesMultiplier).roundToInt().coerceAtLeast(0)

    companion object {
        /** Band 1 ceiling: content stays below the 1200 band-2 threshold. */
        const val EASY_CONTENT_RATING_CAP = 1150

        /** Hard content is generated as if the player were this much stronger. */
        const val HARD_CONTENT_RATING_LIFT = 200

        /** Default for a player who has never chosen: Easy while new/low. */
        fun defaultFor(rating: Int, gamesPlayed: Int): BoutDifficulty =
            if (gamesPlayed < 10 || rating < 1150) EASY else STANDARD

        fun fromName(name: String?): BoutDifficulty =
            entries.firstOrNull { it.name == name } ?: STANDARD
    }
}

/**
 * Warm-up opponent rule (difficulty report row 3): while a player is still
 * calibrating — fewer than 10 rated games, or winning under 40% — the
 * default opponent sits one tier below the nearest-anchor recommendation
 * (floor tier 1), so the default bout stays winnable. Manual tier choice
 * and Hard difficulty are unaffected (callers apply this only to the
 * recommended default on Easy/Standard).
 */
object WarmUp {
    const val WARM_UP_GAMES = 10
    const val WARM_UP_WIN_RATE = 0.40

    fun applies(gamesPlayed: Int, wins: Int): Boolean {
        if (gamesPlayed < WARM_UP_GAMES) return true
        if (gamesPlayed <= 0) return true
        return wins.toDouble() / gamesPlayed.toDouble() < WARM_UP_WIN_RATE
    }

    /** Recommended tier after the warm-up step-down, if it applies. */
    fun recommendedTier(rating: Int, gamesPlayed: Int, wins: Int): Int {
        val base = Rating.recommendedBotTier(rating)
        return if (applies(gamesPlayed, wins)) (base - 1).coerceAtLeast(1) else base
    }
}

/** Placement opponent tier (report row 2): game 1 vs tier 1, wins step up, losses relieve. */
fun placementTier(wins: Int, losses: Int): Int =
    (1 + wins - losses).coerceIn(1, 8)
