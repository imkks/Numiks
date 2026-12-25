package com.imkks.pidangal.domain

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * One rating band. [minRating] is inclusive; the band runs up to (but not
 * including) the next band's [minRating]. The top band (Goated) is open-ended.
 */
data class RatingBand(val minRating: Int, val name: String)

/**
 * Elo-lite rating math (plan §4.7).
 *
 * Expected score = 1 / (1 + 10^(-Δ/400)) where Δ = player − opponent.
 * K factor: 32 during placement (first 5 rated games), 24 under 30 games,
 * 16 thereafter. Bot opponents use their tier's rating anchor as opponent
 * rating. Pure functions only — no clock, no storage.
 */
object Rating {

    /** Games that count as placement (K = 32). */
    const val PLACEMENT_GAMES = 5

    /** Rating floor; ratings never drop below the Rookie band start. */
    const val MIN_RATING = 0

    /**
     * Rating anchors of the 8 bot tiers (plan §4.6), index 0 = tier 1.
     * Kept here so domain code can recommend a tier without depending on the
     * games package; `BotProfile.TIERS` must carry the same anchors
     * (asserted in tests).
     */
    val BOT_TIER_ANCHORS: List<Int> =
        listOf(800, 1100, 1400, 1700, 2000, 2300, 2700, 3200)

    /** Bands exactly as recovered (plan §4.7), ascending by [RatingBand.minRating]. */
    val BANDS: List<RatingBand> = listOf(
        RatingBand(0, "Rookie"),
        RatingBand(1000, "Novice"),
        RatingBand(1200, "Amateur I"),
        RatingBand(1300, "Amateur II"),
        RatingBand(1500, "Amateur III"),
        RatingBand(1600, "Expert I"),
        RatingBand(1700, "Expert II"),
        RatingBand(1900, "Expert III"),
        RatingBand(2000, "Candidate I"),
        RatingBand(2100, "Candidate II"),
        RatingBand(2300, "Candidate III"),
        RatingBand(2500, "Master I"),
        RatingBand(2600, "Master II"),
        RatingBand(2800, "Master III"),
        RatingBand(3000, "Grand Master I"),
        RatingBand(3200, "Grand Master II"),
        RatingBand(3400, "Grand Master III"),
        RatingBand(3500, "Goated"),
    )

    /** Probability-like expected score of [playerRating] vs [opponentRating], in (0, 1). */
    fun expectedScore(playerRating: Int, opponentRating: Int): Double {
        val delta = (playerRating - opponentRating).toDouble()
        return 1.0 / (1.0 + 10.0.pow(-delta / 400.0))
    }

    /** K factor for a player who has completed [gamesPlayed] rated games before this bout. */
    fun kFactor(gamesPlayed: Int): Int = when {
        gamesPlayed < PLACEMENT_GAMES -> 40 // placement calibrates fast (plan K=32 raised: all-win escalating placement must clear Amateur)
        gamesPlayed < 30 -> 24
        else -> 16
    }

    /**
     * Rating change for one bout. [scoreFraction] is 1.0 win, 0.5 draw, 0.0 loss
     * (fractional values allowed if a game ever scores partial credit).
     * [gamesPlayed] is the count *before* this bout.
     */
    fun delta(
        playerRating: Int,
        botRating: Int,
        gamesPlayed: Int,
        scoreFraction: Double,
    ): Double {
        val score = scoreFraction.coerceIn(0.0, 1.0)
        return kFactor(gamesPlayed) * (score - expectedScore(playerRating, botRating))
    }

    /** [playerRating] after applying [delta], rounded and floored at [MIN_RATING]. */
    fun newRating(
        playerRating: Int,
        botRating: Int,
        gamesPlayed: Int,
        scoreFraction: Double,
    ): Int = (playerRating + delta(playerRating, botRating, gamesPlayed, scoreFraction).roundToInt())
        .coerceAtLeast(MIN_RATING)

    /** Band containing [rating]. Ratings below 0 clamp into Rookie. */
    fun bandFor(rating: Int): RatingBand =
        BANDS.lastOrNull { rating >= it.minRating } ?: BANDS.first()

    /** Band above the one containing [rating], or null in the top (Goated) band. */
    fun nextBand(rating: Int): RatingBand? {
        val current = bandFor(rating)
        val index = BANDS.indexOf(current)
        return BANDS.getOrNull(index + 1)
    }

    /**
     * Fraction of the way through the current band, in [0, 1].
     * Returns 1f in the open-ended top band.
     */
    fun progressInBand(rating: Int): Float {
        val current = bandFor(rating)
        val next = nextBand(rating) ?: return 1f
        val span = (next.minRating - current.minRating).toFloat()
        if (span <= 0f) return 1f
        return ((rating - current.minRating) / span).coerceIn(0f, 1f)
    }

    /**
     * 0-based index into the bot tier table whose anchor is nearest [rating]
     * (the default opponent, plan §4.6). Exact midpoints resolve to the
     * lower (more winnable) tier.
     */
    fun recommendedBotTierIndex(rating: Int): Int {
        var best = 0
        var bestDistance = Int.MAX_VALUE
        for ((index, anchor) in BOT_TIER_ANCHORS.withIndex()) {
            val distance = abs(rating - anchor)
            if (distance < bestDistance) {
                bestDistance = distance
                best = index
            }
        }
        return best
    }

    /** 1-based bot tier number nearest [rating]; see [recommendedBotTierIndex]. */
    fun recommendedBotTier(rating: Int): Int = recommendedBotTierIndex(rating) + 1
}
