package com.imkks.pidangal.games.blitz

import com.imkks.pidangal.domain.Analysis
import com.imkks.pidangal.domain.SolveClass
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.bots.BotSimulator
import com.imkks.pidangal.games.sprint.AnswerRecord
import com.imkks.pidangal.games.sprint.Question
import com.imkks.pidangal.games.sprint.SprintGenerator
import com.imkks.pidangal.games.sprint.SprintScoring

/**
 * Time Bank rules (plan §4.2): start with a 30 s bank that drains in real
 * time; a correct answer adds 3 s, a wrong answer removes 5 s; the bank
 * is capped at 45 s and hitting 0 busts the bout. Shared by the player
 * session and the bot simulation so both sides play identical rules.
 */
object TimeBankRules {
    const val START_BANK_MS = 30_000L
    const val MAX_BANK_MS = 45_000L
    const val CORRECT_BONUS_MS = 3_000L
    const val WRONG_PENALTY_MS = 5_000L

    /**
     * Default cap on a bot simulation. High tiers have positive expected
     * bank drift (+3 s at ~97% accuracy against a ~1.9 s median solve), so
     * an uncapped simulation may never bust; 5 minutes is far beyond any
     * realistic player survival and bounds the event list.
     */
    const val DEFAULT_BOT_MAX_DURATION_MS = 300_000L
}

/**
 * Outcome of one [TimeBankSession.submit]. [bankMsAfter] is the bank
 * immediately after this answer (0 when busted); [bankDeltaMs] is the
 * delta actually applied — less than +3 s when the 45 s cap bites, and
 * `-bankBefore` (not the full −5 s) when a wrong answer busts. [accepted]
 * is false when the answer arrived at/after the bank emptied or after the
 * session finished; nothing was recorded then. [busted] mirrors
 * [finished] when the bout ended by bank-empty (as opposed to a voluntary
 * [TimeBankSession.finish]).
 */
data class TimeBankVerdict(
    val correct: Boolean,
    val points: Int,
    val correctAnswer: Int,
    val combo: Int,
    val score: Int,
    val solveClass: SolveClass,
    val accepted: Boolean,
    val finished: Boolean,
    val busted: Boolean,
    val bankMsAfter: Long,
    val bankDeltaMs: Long,
)

/** Final (or in-progress) Time Bank totals. [survivedMs] is bout length. */
data class TimeBankResult(
    val score: Int,
    val attempted: Int,
    val correct: Int,
    val bestCombo: Int,
    val survivedMs: Long,
    val finalBankMs: Long,
    val busted: Boolean,
) {
    val accuracy: Double get() = if (attempted == 0) 0.0 else correct.toDouble() / attempted
}

/**
 * A Time Bank bout for the player. Questions come from [SprintGenerator]
 * at `rating + 200` (plan §4.2 "Sprint generator, harder mix" — the +200
 * shifts operand ranges / op unlocks up roughly one step without changing
 * the player's own rating or par expectations elsewhere; question pars
 * come from the generator as usual).
 *
 * Clock model: injected session clock, all `atMs` are ms since bout start.
 * The bank drains continuously: internally the session anchors
 * (bank value, time) at the last answer and [bankMs] interpolates.
 * The bout busts the moment the bank reaches 0 — so an answer must land
 * strictly before the deadline ([deadlineMs]); an answer at exactly the
 * deadline finds an empty bank and is rejected. A wrong answer whose
 * −5 s penalty empties the bank is recorded, then busts immediately.
 *
 * UI loop: call [advanceTo] (or [checkBust]) on every frame tick with the
 * session time; it transitions the session to busted when the bank empties
 * mid-question and returns true. [bankMs] alone is a pure read and does
 * not transition state. Score is Sprint points (base 100 × speed × combo)
 * via [SprintScoring], same as the bot side.
 */
class TimeBankSession(
    val rating: Int,
    seed: Long,
    val startBankMs: Long = TimeBankRules.START_BANK_MS,
    val maxBankMs: Long = TimeBankRules.MAX_BANK_MS,
) {
    private val generator = SprintGenerator(rating + HARDER_MIX_RATING_BUMP, seed)
    private val records = mutableListOf<AnswerRecord>()

    private var questionShownAtMs: Long = 0L
    private var currentAnswered: Boolean = false

    /** Bank value anchored at [anchorAtMs]; drains 1:1 with session time. */
    private var bankAnchorMs: Long = startBankMs.coerceIn(0L, maxBankMs)
    private var anchorAtMs: Long = 0L

    /** Session time the bout ended (bust or voluntary finish), if it has. */
    private var endedAtMs: Long? = null
    private var finalBankMs: Long = bankAnchorMs

    var currentQuestion: Question = generator.next()
        private set

    var score: Int = 0
        private set

    /** Current consecutive-correct streak. */
    var combo: Int = 0
        private set

    var bestCombo: Int = 0
        private set

    var isFinished: Boolean = false
        private set

    /** True once the bank has emptied (the bout ended by busting). */
    var isBusted: Boolean = false
        private set

    /** Answers so far, in order. */
    val answers: List<AnswerRecord> get() = records.toList()

    val correctCount: Int get() = records.count { it.correct }
    val attemptedCount: Int get() = records.size

    /**
     * Bank remaining at session time [atMs], in [0, maxBankMs]. Pure read:
     * does not transition the session to busted (see [checkBust]).
     */
    fun bankMs(atMs: Long): Long {
        if (isBusted) return 0L
        if (isFinished) return finalBankMs
        val elapsed = (atMs - anchorAtMs).coerceAtLeast(0L)
        return (bankAnchorMs - elapsed).coerceIn(0L, maxBankMs)
    }

    /**
     * Session time at which the bank empties if no answer lands first,
     * or null once the session has finished.
     */
    fun deadlineMs(): Long? =
        if (isFinished) null else anchorAtMs + bankAnchorMs

    /** True if the bank is (or would be) empty at [atMs]. Pure read. */
    fun isBustedAt(atMs: Long): Boolean = isBusted || (!isFinished && bankMs(atMs) <= 0L)

    /**
     * Advance the session clock to [atMs]: if the bank has emptied, the
     * bout busts (ended at the deadline, question on screen unrecorded).
     * Returns [isBusted]. Call on every UI tick.
     */
    fun checkBust(atMs: Long): Boolean {
        if (!isFinished && bankMs(atMs) <= 0L) {
            bust(anchorAtMs + bankAnchorMs)
        }
        return isBusted
    }

    /** Alias for [checkBust], for UI loops that advance every engine uniformly. */
    fun advanceTo(atMs: Long): Boolean = checkBust(atMs)

    /** Bout length so far: bust/finish time, or [atMs] while still alive. */
    fun survivedMs(atMs: Long): Long {
        endedAtMs?.let { return it }
        val deadline = anchorAtMs + bankAnchorMs
        return atMs.coerceIn(0L, deadline)
    }

    /**
     * Submit [answer] at session time [atMs]. Must land strictly before
     * the bank empties; at/after the deadline the answer is rejected
     * ([TimeBankVerdict.accepted] false) and the session is busted.
     */
    fun submit(answer: Int, atMs: Long): TimeBankVerdict {
        val question = currentQuestion
        if (isFinished || bankMs(atMs) <= 0L) {
            if (!isFinished) bust(anchorAtMs + bankAnchorMs)
            return TimeBankVerdict(
                correct = false,
                points = 0,
                correctAnswer = question.answer,
                combo = combo,
                score = score,
                solveClass = SolveClass.FREEZE,
                accepted = false,
                finished = true,
                busted = isBusted,
                bankMsAfter = bankMs(atMs),
                bankDeltaMs = 0L,
            )
        }
        val bankBeforeMs = bankMs(atMs)
        val solveMs = (atMs - questionShownAtMs).coerceAtLeast(0L)
        val correct = answer == question.answer
        combo = if (correct) combo + 1 else 0
        if (combo > bestCombo) bestCombo = combo
        val points = SprintScoring.pointsFor(correct, solveMs, question.parMs, combo)
        score += points
        val solveClass = Analysis.classify(correct, solveMs, question.parMs)
        records.add(
            AnswerRecord(
                question = question,
                givenAnswer = answer,
                correct = correct,
                solveMs = solveMs,
                points = points,
                atMs = atMs,
                solveClass = solveClass,
            )
        )
        currentAnswered = true

        val bankAfterMs = if (correct) {
            (bankBeforeMs + TimeBankRules.CORRECT_BONUS_MS).coerceAtMost(maxBankMs)
        } else {
            bankBeforeMs - TimeBankRules.WRONG_PENALTY_MS
        }
        val bankDeltaMs = bankAfterMs.coerceAtLeast(0L) - bankBeforeMs

        return if (bankAfterMs <= 0L) {
            bust(atMs)
            TimeBankVerdict(
                correct = correct,
                points = points,
                correctAnswer = question.answer,
                combo = combo,
                score = score,
                solveClass = solveClass,
                accepted = true,
                finished = true,
                busted = true,
                bankMsAfter = 0L,
                bankDeltaMs = bankDeltaMs,
            )
        } else {
            bankAnchorMs = bankAfterMs
            anchorAtMs = atMs
            finalBankMs = bankAfterMs
            currentQuestion = generator.next()
            questionShownAtMs = atMs
            currentAnswered = false
            TimeBankVerdict(
                correct = correct,
                points = points,
                correctAnswer = question.answer,
                combo = combo,
                score = score,
                solveClass = solveClass,
                accepted = true,
                finished = false,
                busted = false,
                bankMsAfter = bankAfterMs,
                bankDeltaMs = bankDeltaMs,
            )
        }
    }

    /**
     * End the session voluntarily at [atMs] (quit/resign, or the bot side
     * resolved first and the coordinator stops the clock). If the bank had
     * already emptied by [atMs] this records a bust instead. With
     * [recordUnanswered] the question on screen is logged as a no-answer
     * [SolveClass.FREEZE]. Idempotent.
     */
    fun finish(atMs: Long, recordUnanswered: Boolean = false) {
        if (isFinished) return
        if (bankMs(atMs) <= 0L) {
            bust(anchorAtMs + bankAnchorMs)
        } else {
            finalBankMs = bankMs(atMs)
            isFinished = true
            endedAtMs = atMs.coerceAtLeast(0L)
        }
        if (recordUnanswered && !currentAnswered) {
            val question = currentQuestion
            val solveMs = (atMs - questionShownAtMs).coerceAtLeast(0L)
            records.add(
                AnswerRecord(
                    question = question,
                    givenAnswer = null,
                    correct = false,
                    solveMs = solveMs,
                    points = 0,
                    atMs = atMs,
                    solveClass = SolveClass.FREEZE,
                )
            )
            currentAnswered = true
        }
    }

    fun result(): TimeBankResult = TimeBankResult(
        score = score,
        attempted = attemptedCount,
        correct = correctCount,
        bestCombo = bestCombo,
        survivedMs = endedAtMs ?: anchorAtMs,
        finalBankMs = if (isBusted) 0L else finalBankMs,
        busted = isBusted,
    )

    private fun bust(atMs: Long) {
        isBusted = true
        isFinished = true
        endedAtMs = atMs.coerceAtLeast(0L)
        finalBankMs = 0L
    }

    companion object {
        /** Generator rating bump for the harder Time Bank mix (plan §4.2). */
        const val HARDER_MIX_RATING_BUMP = 200
    }
}

/** One bot answer in a Time Bank simulation, with the bank after it. */
data class TimeBankBotEvent(
    val atMs: Long,
    val correct: Boolean,
    val points: Int,
    val solveMs: Long,
    val cumulativeScore: Int,
    val bankMsAfter: Long,
)

/**
 * Result of simulating one bot's whole Time Bank bout. [survivedMs] is
 * when its bank emptied, or [TimeBankRules.DEFAULT_BOT_MAX_DURATION_MS]
 * (the cap passed in) when [busted] is false. [events] is the full
 * deterministic answer stream for the score/bank race UI.
 */
data class TimeBankBotResult(
    val score: Int,
    val survivedMs: Long,
    val busted: Boolean,
    val attempted: Int,
    val correct: Int,
    val bestCombo: Int,
    val finalBankMs: Long,
    val events: List<TimeBankBotEvent>,
) {
    val accuracy: Double get() = if (attempted == 0) 0.0 else correct.toDouble() / attempted
}

/**
 * Simulate a bot's Time Bank bout under exactly the player's rules
 * ([TimeBankRules]): bank drains while it solves, +3 s correct, −5 s
 * wrong, 45 s cap, bust at 0. Solve times / accuracy come from
 * [BotSimulator] (log-normal around the tier median), so the result is
 * deterministic for a given ([profile], [seed]).
 *
 * [parMs] is the par its points are scored against — pass the player's
 * headline par (`SprintScoring.parMsFor(playerRating)`) for an
 * apples-to-apples race, as with `BotSimulator.schedule`; the default is
 * the bot's own rating par. [maxDurationMs] caps the simulation for
 * high tiers whose bank drift is positive (see
 * [TimeBankRules.DEFAULT_BOT_MAX_DURATION_MS]); a bot still alive at the
 * cap returns `busted = false, survivedMs = maxDurationMs`.
 *
 * Winner determination is the coordinator's: compare survivedMs first
 * (plan §4.2 "survive longer than bot"), score as tiebreak.
 */
fun simulateTimeBankBot(
    profile: BotProfile,
    seed: Long,
    parMs: Long = SprintScoring.parMsFor(profile.rating),
    maxDurationMs: Long = TimeBankRules.DEFAULT_BOT_MAX_DURATION_MS,
    startBankMs: Long = TimeBankRules.START_BANK_MS,
    maxBankMs: Long = TimeBankRules.MAX_BANK_MS,
): TimeBankBotResult {
    val simulator = BotSimulator(seed, profile)
    val events = mutableListOf<TimeBankBotEvent>()
    var bankMs = startBankMs.coerceIn(0L, maxBankMs)
    var atMs = 0L
    var combo = 0
    var bestCombo = 0
    var score = 0
    var correctCount = 0

    fun result(survivedMs: Long, busted: Boolean, finalBankMs: Long) =
        TimeBankBotResult(
            score = score,
            survivedMs = survivedMs,
            busted = busted,
            attempted = events.size,
            correct = correctCount,
            bestCombo = bestCombo,
            finalBankMs = finalBankMs,
            events = events.toList(),
        )

    while (true) {
        val solveMs = simulator.nextSolveMs()
        val answerAtMs = atMs + solveMs
        val bustAtMs = atMs + bankMs
        when {
            // Bank empties before the answer lands (and before the cap):
            // bust mid-question, that question is never attempted.
            bustAtMs <= answerAtMs && bustAtMs <= maxDurationMs ->
                return result(survivedMs = bustAtMs, busted = true, finalBankMs = 0L)
            // Still alive at the simulation cap.
            answerAtMs > maxDurationMs -> {
                val finalBank = (bankMs - (maxDurationMs - atMs)).coerceAtLeast(0L)
                return result(
                    survivedMs = maxDurationMs, busted = false,
                    finalBankMs = finalBank,
                )
            }
        }
        atMs = answerAtMs
        bankMs -= solveMs
        val correct = simulator.willAnswerCorrectly()
        combo = if (correct) combo + 1 else 0
        if (combo > bestCombo) bestCombo = combo
        if (correct) correctCount++
        val points = SprintScoring.pointsFor(correct, solveMs, parMs, combo)
        score += points
        bankMs = if (correct) {
            (bankMs + TimeBankRules.CORRECT_BONUS_MS).coerceAtMost(maxBankMs)
        } else {
            bankMs - TimeBankRules.WRONG_PENALTY_MS
        }
        events.add(
            TimeBankBotEvent(
                atMs = atMs,
                correct = correct,
                points = points,
                solveMs = solveMs,
                cumulativeScore = score,
                bankMsAfter = bankMs.coerceAtLeast(0L),
            )
        )
        if (bankMs <= 0L) {
            return result(survivedMs = atMs, busted = true, finalBankMs = 0L)
        }
    }
}
