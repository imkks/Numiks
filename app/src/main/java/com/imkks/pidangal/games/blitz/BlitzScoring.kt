package com.imkks.pidangal.games.blitz

import com.imkks.pidangal.games.sprint.SprintScoring
import kotlin.math.roundToInt

/**
 * Shared scoring for the Batch 3 blitz games (Ability / Time Bank /
 * Fastest Finger, plan §4.1–§4.2).
 *
 * [SprintScoring] hardcodes its base at 100 points, and the sprint lane is
 * not ours to edit, so this wrapper reuses Sprint's published speed-bonus
 * and combo curves verbatim and only swaps the base:
 * `points = base × SprintScoring.speedBonus × SprintScoring.comboMultiplier`.
 * One scoring shape across every game keeps the in-app "How scoring works"
 * sheet honest — only the base (and, for Fastest Finger, the speed weight)
 * differs per game.
 */
object BlitzScoring {

    /** Ability base points (plan §4.2). */
    const val ABILITY_BASE_POINTS = 120

    /**
     * Ability bot solve-time scale vs its Sprint median (row 6:
     * 1.45 → 1.8). Ability presets legitimately take longer than Sprint
     * questions for the player; the bot's pace must carry the same cost
     * instead of answering HCF/root questions at Sprint speed. Pass as
     * `solveScale` to `BotSimulator.schedule` with
     * `AbilityPar.botParMsFor(contentRating)` as the par.
     */
    const val ABILITY_BOT_SOLVE_SCALE = 1.8

    /** Fastest Finger base points (plan §4.2). */
    const val FASTEST_FINGER_BASE_POINTS = 100

    /**
     * Points for one answer at an arbitrary [base]. [comboStreak] is the
     * streak length including this answer when [correct] (same convention
     * as [SprintScoring.pointsFor]); wrong answers score 0.
     */
    fun pointsFor(
        base: Int,
        correct: Boolean,
        ms: Long,
        parMs: Long,
        comboStreak: Int,
    ): Int {
        if (!correct) return 0
        return (base * SprintScoring.speedBonus(ms, parMs) *
            SprintScoring.comboMultiplier(comboStreak)).roundToInt()
    }

    /**
     * Fastest Finger speed bonus with doubled weight (plan §4.2): the
     * deviation from 1.0× in Sprint's curve is doubled, so an instant
     * answer pays 2.0×, par pace pays 1.0×, and the floor stays at
     * Sprint's 0.7× (winning the race slowly still pays respectably —
     * the race itself is the punishment for slowness).
     */
    fun doubleWeightedSpeedBonus(ms: Long, parMs: Long): Double {
        val sprintBonus = SprintScoring.speedBonus(ms, parMs)
        return (1.0 + 2.0 * (sprintBonus - 1.0))
            .coerceIn(SprintScoring.MIN_SPEED_BONUS, 2.0)
    }

    /**
     * Fastest Finger points for winning a question in [ms] against
     * [parMs]: base 100 × [doubleWeightedSpeedBonus]. No combo multiplier
     * here — the task formula is base × speed bonus, and the bot is scored
     * by exactly the same function so the race is apples-to-apples.
     */
    fun fastestFingerPoints(ms: Long, parMs: Long): Int =
        (FASTEST_FINGER_BASE_POINTS * doubleWeightedSpeedBonus(ms, parMs)).roundToInt()
}
