package com.imkks.pidangal.games.bots

import com.imkks.pidangal.games.sprint.SprintScoring
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * One Dangal bot tier (plan §4.6). Strength model is {speed, accuracy,
 * memory}: [medianSolveMs] is the median Sprint solve time, [accuracy] the
 * per-question correct probability, [memoryRecall] the per-tile recall
 * probability for memory games. [rating] is the Elo anchor used as the
 * opponent rating. All tiers are unlocked from day one; there is no hidden
 * rubber-banding — a tier is a tier.
 */
data class BotProfile(
    val tier: Int,
    val name: String,
    val rating: Int,
    val medianSolveMs: Long,
    val accuracy: Double,
    val memoryRecall: Double,
) {
    companion object {
        /**
         * The 8 tiers, index 0 = tier 1. Rating anchors must match
         * `Rating.BOT_TIER_ANCHORS` (asserted in tests). Median solve and
         * accuracy are the plan §4.6 table; memory recall scales
         * analogously (our amounts).
         */
        val TIERS: List<BotProfile> = listOf(
            BotProfile(1, "Chotu", 800, 6_000, 0.78, 0.55),
            BotProfile(2, "Munna", 1100, 4_800, 0.84, 0.63),
            BotProfile(3, "Sheru", 1400, 3_900, 0.88, 0.70),
            BotProfile(4, "Bheem", 1700, 3_200, 0.91, 0.76),
            BotProfile(5, "Arjun", 2000, 2_700, 0.93, 0.82),
            BotProfile(6, "Vikram", 2300, 2_300, 0.95, 0.87),
            BotProfile(7, "Sultan", 2700, 1_900, 0.97, 0.92),
            BotProfile(8, "Goated", 3200, 1_500, 0.985, 0.96),
        )

        /** Profile for 1-based [tier] (coerced into 1..8). */
        fun forTier(tier: Int): BotProfile = TIERS[tier.coerceIn(1, TIERS.size) - 1]
    }
}

/**
 * One bot answer on the session clock. [atMs] is when the answer lands,
 * [solveMs] how long that question took, [points] what it scored (0 when
 * wrong), [cumulativeScore] the bot's running total after this event —
 * everything the score-race bar needs.
 */
data class BotEvent(
    val atMs: Long,
    val correct: Boolean,
    val points: Int,
    val solveMs: Long,
    val cumulativeScore: Int,
)

/**
 * Seeded bot simulation (plan §4.6): per-question solve time is log-normal
 * around the tier median (σ = [SIGMA]), correctness is an independent roll
 * against tier accuracy. Deterministic for a given (seed, profile) pair, so
 * a bout is replayable and the race bar is real simulation, not animation.
 *
 * One simulator per bout; [schedule] consumes the random stream, so call it
 * once at bout start (or use [nextSolveMs]/[willAnswerCorrectly] directly
 * for games with different pacing).
 */
class BotSimulator(
    seed: Long,
    val profile: BotProfile,
) {
    private val random = Random(seed)
    private var gaussianSpare: Double? = null

    /**
     * Next solve time in ms: log-normal with median [BotProfile.medianSolveMs]
     * and σ = [SIGMA], clamped to [[MIN_SOLVE_MS], [MAX_SOLVE_MS]] so a bot
     * never answers inhumanly fast or stalls a bout.
     */
    fun nextSolveMs(): Long {
        val mu = ln(profile.medianSolveMs.toDouble())
        val sample = exp(mu + SIGMA * nextGaussian())
        return sample.toLong().coerceIn(MIN_SOLVE_MS, MAX_SOLVE_MS)
    }

    /**
     * Next solve time scaled by [solveScale] (per-game bot pacing, e.g.
     * Ability 1.8×, Fastest Finger tier taper), clamped like
     * [nextSolveMs]. Consumes the same random stream as [nextSolveMs].
     */
    fun nextScaledSolveMs(solveScale: Double): Long =
        (nextSolveMs() * solveScale).toLong()
            .coerceIn(MIN_SOLVE_MS, MAX_SOLVE_MS)

    /** Accuracy roll for one question. */
    fun willAnswerCorrectly(): Boolean = random.nextDouble() < profile.accuracy

    /** Memory-game recall roll for one tile. */
    fun willRecall(): Boolean = random.nextDouble() < profile.memoryRecall

    /**
     * Simulate a full Sprint bout: answers land back-to-back (solve time is
     * the gap between answers) until [durationMs]. Points use the same
     * scoring as the player — base 100, speed bonus of [BotEvent.solveMs]
     * against [parMs], combo multiplier on the bot's own streak — so the
     * race is apples-to-apples. Pass the player's average preset par
     * (`SprintScoring.botParMsFor(contentRating)` / `SprintSession.parMs`,
     * row 9) — not the MIXED headline par, which overpaid the bot.
     * Events are in ascending [BotEvent.atMs], all ≤ [durationMs].
     */
    fun schedule(
        durationMs: Long,
        parMs: Long,
        basePoints: Int = SprintScoring.BASE_POINTS,
        solveScale: Double = 1.0,
    ): List<BotEvent> {
        val events = mutableListOf<BotEvent>()
        var atMs = 0L
        var combo = 0
        var total = 0
        while (true) {
            val solveMs = nextScaledSolveMs(solveScale)
            atMs += solveMs
            if (atMs > durationMs) break
            val correct = willAnswerCorrectly()
            combo = if (correct) combo + 1 else 0
            val points = if (!correct) {
                0
            } else if (basePoints == SprintScoring.BASE_POINTS) {
                SprintScoring.pointsFor(true, solveMs, parMs, combo)
            } else {
                kotlin.math.round(
                    basePoints * SprintScoring.speedBonus(solveMs, parMs) *
                        SprintScoring.comboMultiplier(combo),
                ).toInt()
            }
            total += points
            events.add(
                BotEvent(
                    atMs = atMs,
                    correct = correct,
                    points = points,
                    solveMs = solveMs,
                    cumulativeScore = total,
                )
            )
        }
        return events
    }

    /** Standard-normal sample via Box–Muller (kotlin.random has no gaussian). */
    private fun nextGaussian(): Double {
        gaussianSpare?.let {
            gaussianSpare = null
            return it
        }
        val u1 = 1.0 - random.nextDouble() // (0, 1] — never log(0)
        val u2 = random.nextDouble()
        val radius = sqrt(-2.0 * ln(u1))
        val theta = 2.0 * PI * u2
        gaussianSpare = radius * sin(theta)
        return radius * cos(theta)
    }

    companion object {
        /** Log-normal σ for solve times (plan §4.6 simulation shape). */
        const val SIGMA = 0.45
        const val MIN_SOLVE_MS = 300L
        const val MAX_SOLVE_MS = 20_000L
    }
}
