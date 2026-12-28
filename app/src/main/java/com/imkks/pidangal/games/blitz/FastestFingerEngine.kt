package com.imkks.pidangal.games.blitz

import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.domain.PresetSample
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.bots.BotSimulator
import com.imkks.pidangal.games.sprint.Question
import com.imkks.pidangal.games.sprint.SprintGenerator

/** How one Fastest Finger question ended. */
enum class FastestFingerOutcome {
    /** Player answered correctly first. */
    PLAYER,

    /** Bot answered correctly first; question lost. */
    BOT,

    /** Neither side answered correctly within the per-question timeout. */
    EXPIRED,

    /** Both sides answered wrong (both locked out) before the timeout. */
    DEAD_BOTH_WRONG,

    /** Still open when the 60 s buzzer went. */
    EXPIRED_AT_BUZZER,
}

/**
 * One resolved Fastest Finger question. [playerAnswer] is the player's
 * (single) attempt on this question, null if they never answered;
 * [playerSolveMs] is its latency from question-shown. [botSolveMs] /
 * [botCorrect] are the bot's precomputed attempt. [playerPoints] /
 * [botPoints] are what each side scored on this question (one of them is
 * always 0). [resolvedAtMs] is on the session clock.
 */
data class FastestFingerRecord(
    val index: Int,
    val question: Question,
    val outcome: FastestFingerOutcome,
    val playerAnswer: Int?,
    val playerSolveMs: Long?,
    val playerPoints: Int,
    val botPoints: Int,
    val botSolveMs: Long,
    val botCorrect: Boolean,
    val resolvedAtMs: Long,
) {
    /** Analysis sample for the player's attempt, or null if they sat it out. */
    fun toPresetSample(): PresetSample? {
        val answer = playerAnswer ?: return null
        return PresetSample(
            preset = question.preset.name,
            correct = answer == question.answer,
            ms = playerSolveMs ?: 0L,
            parMs = question.parMs,
            answered = true,
        )
    }
}

/** What a [FastestFingerSession.submit] call did. */
enum class FastestFingerSubmitOutcome {
    /** Correct, and before the bot: question won, points awarded. */
    PLAYER_WON,

    /** Wrong: player is locked out of this question (bot may still take it). */
    PLAYER_WRONG_LOCKED,

    /**
     * The question the answer was aimed at had already resolved (bot took
     * it, it expired, or both sides were locked out) by [atMs]. The answer
     * was discarded — it is NOT applied to the next question. See
     * [FastestFingerVerdict.botTookIt] / [FastestFingerVerdict.resolvedOutcome].
     */
    ALREADY_RESOLVED,

    /** Player already answered this question wrong and is locked out. */
    REJECTED_LOCKED,

    /** Session already finished (buzzer / quit). */
    REJECTED_FINISHED,
}

/**
 * Outcome of one [FastestFingerSession.submit]. [questionIndex] is the
 * question the answer was aimed at. [correctAnswer] is that question's
 * answer (for feedback UI). [playerScore] / [botScore] are totals after
 * this call, including any bot resolutions processed up to [atMs].
 * [questionResolved] is true when this call closed the question (player
 * win, or wrong answer while the bot was already locked out).
 */
data class FastestFingerVerdict(
    val outcome: FastestFingerSubmitOutcome,
    val correct: Boolean,
    val points: Int,
    val correctAnswer: Int,
    val questionIndex: Int,
    val playerScore: Int,
    val botScore: Int,
    val questionResolved: Boolean,
    val finished: Boolean,
    val resolvedOutcome: FastestFingerOutcome? = null,
) {
    /** True when the bot had already taken the question. */
    val botTookIt: Boolean get() = resolvedOutcome == FastestFingerOutcome.BOT

    val accepted: Boolean
        get() = outcome == FastestFingerSubmitOutcome.PLAYER_WON ||
            outcome == FastestFingerSubmitOutcome.PLAYER_WRONG_LOCKED
}

/** Bot/timeout events surfaced by [FastestFingerSession.advanceTo] for UI. */
enum class FastestFingerEventType {
    /** Bot answered correctly and took the question. */
    BOT_WON,

    /** Bot answered wrong and is locked out; player can still take it. */
    BOT_WRONG_LOCKED,

    /** Per-question timeout with no correct answer. */
    QUESTION_EXPIRED,

    /** Bot wrong while player was already locked: question dead, advancing. */
    QUESTION_DEAD,

    /** 60 s buzzer; session finished. */
    SESSION_FINISHED,
}

/** One [FastestFingerSession.advanceTo] event, scores after the event. */
data class FastestFingerEvent(
    val type: FastestFingerEventType,
    val questionIndex: Int,
    val atMs: Long,
    val botPoints: Int,
    val playerScore: Int,
    val botScore: Int,
    /** Answer of the question this event resolved, for feedback UI. */
    val correctAnswer: Int = 0,
)

enum class FastestFingerWinner { PLAYER, BOT, DRAW }

/** Final (or in-progress) Fastest Finger totals. */
data class FastestFingerResult(
    val playerScore: Int,
    val botScore: Int,
    val playerWins: Int,
    val botWins: Int,
    val expired: Int,
    val playerAttempted: Int,
    val playerCorrect: Int,
    val bestPlayerCombo: Int,
    val durationMs: Long,
) {
    val winner: FastestFingerWinner
        get() = when {
            playerScore > botScore -> FastestFingerWinner.PLAYER
            botScore > playerScore -> FastestFingerWinner.BOT
            else -> FastestFingerWinner.DRAW
        }
}

/**
 * Fastest Finger (plan §4.2): 60 s, one shared question stream
 * ([SprintGenerator] at the player's rating, typed answers), first
 * correct answer wins the question. A wrong answer locks that side out
 * of the question; if the bot answers correctly first the question is
 * lost. Points are base 100 × double-weighted speed bonus
 * ([BlitzScoring.fastestFingerPoints]), identical for player and bot;
 * the player's win combo is tracked for UI flair but does not multiply
 * points (the race is the multiplier).
 *
 * Deterministic model: the bot's attempt on each question (solve time +
 * correctness, from [BotSimulator]) is precomputed when the question is
 * served, indexed by question order and independent of player timing —
 * same (rating, seed, botProfile) plus same player actions replay
 * exactly. The bot's answer lands at `questionShownAtMs + botSolveMs`,
 * where botSolveMs carries the row 8 handicap: solve times are scaled
 * by [botSolveScaleForTier] (1.3× at tiers 1–2, tapering to 1.0× by
 * tier 4) because this is the purest speed race and the bot's Sprint
 * median otherwise ignores that the player is typing on a phone keypad.
 * Ties: at tiers 1–2 a player submit landing exactly when the bot
 * answers wins the question (row 8); at tier 3+ ties go to the bot
 * (its event at time t is processed before a player submit at time t).
 * Questions are generated at the content rating for [difficulty]
 * (Easy caps at band 1); the bot tier itself is chosen by the caller
 * (Root applies `BoutDifficulty.adjustedTier`).
 *
 * Per-question timeout: [QUESTION_TIMEOUT_MS] (10 s) from shown. If the
 * bot answers wrong it locks out and the player has until the timeout;
 * if both lock out the question dies immediately at the second lockout.
 * A bot solve time beyond the timeout simply never lands — the question
 * expires first (relevant for low tiers, whose median solve is 6 s).
 *
 * Clock/UI contract: injected session clock (`atMs` = ms since bout
 * start). Call [advanceTo] on every frame tick; it processes all bot /
 * timeout resolutions up to that time (next questions are shown at their
 * predecessor's resolution time, so an idle player keeps losing questions
 * to the bot — that is the game) and returns events for animation.
 * [submit] also processes pending resolutions first: if the aimed-at
 * question already resolved, the answer is discarded and the verdict is
 * [FastestFingerSubmitOutcome.ALREADY_RESOLVED] with
 * [FastestFingerVerdict.botTookIt] set when the bot took it — the answer
 * is never silently applied to the next question. A player answer at
 * exactly [durationMs] still counts if the question is open then
 * (mirroring Sprint); bot/timeout events at exactly [durationMs] are
 * processed first.
 */
class FastestFingerSession(
    val rating: Int,
    seed: Long,
    val botProfile: BotProfile,
    val durationMs: Long = DEFAULT_DURATION_MS,
    val difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
) {
    // Separate RNG streams for questions vs bot attempts so the bot's
    // per-question attempts don't correlate with question content.
    private val generator = SprintGenerator(rating, seed xor QUESTION_SEED_SALT, difficulty)

    /** Content rating after [difficulty] (see [SprintGenerator.contentRating]). */
    val contentRating: Int get() = generator.contentRating

    /** Row 8: exact-tie submits go to the player at tiers 1–2. */
    val tiesToPlayer: Boolean get() = botProfile.tier <= TIE_TO_PLAYER_MAX_TIER
    private val botSimulator = BotSimulator(seed xor BOT_SEED_SALT, botProfile)
    private val records = mutableListOf<FastestFingerRecord>()

    var currentQuestion: Question = generator.next()
        private set

    /** 0-based index of [currentQuestion] in the shared stream. */
    var questionIndex: Int = 0
        private set

    /** Session time [currentQuestion] was shown. */
    var questionShownAtMs: Long = 0L
        private set

    /**
     * Session time the bot's answer on [currentQuestion] lands. Exposed
     * for UI scheduling (bot-thinking indicator / event timing) — do not
     * display it to the player.
     */
    var botAnswerAtMs: Long = 0L
        private set

    private var botSolveMs: Long = 0L
    private var botWillBeCorrect: Boolean = false
    private var botResolved: Boolean = false
    private var currentResolved: Boolean = false
    private var playerAnswerForCurrent: Int? = null
    private var playerSolveMsForCurrent: Long? = null

    var playerLockedOut: Boolean = false
        private set

    var botLockedOut: Boolean = false
        private set

    var playerScore: Int = 0
        private set

    var botScore: Int = 0
        private set

    var playerWins: Int = 0
        private set

    var botWins: Int = 0
        private set

    /** Questions that expired / died / were open at the buzzer. */
    var expiredCount: Int = 0
        private set

    /** Consecutive questions won by the player (UI flair; no points effect). */
    var playerCombo: Int = 0
        private set

    var bestPlayerCombo: Int = 0
        private set

    var playerAttemptedCount: Int = 0
        private set

    var playerCorrectCount: Int = 0
        private set

    var isFinished: Boolean = false
        private set

    /** Resolved questions so far, in order. */
    val answers: List<FastestFingerRecord> get() = records.toList()

    init {
        armBotAttempt(shownAtMs = 0L)
    }

    fun remainingMs(atMs: Long): Long = (durationMs - atMs).coerceAtLeast(0L)

    /** Session time the current question expires if nobody takes it. */
    fun questionDeadlineMs(): Long = questionShownAtMs + QUESTION_TIMEOUT_MS

    /**
     * Process bot answers / question timeouts up to session time [atMs],
     * advancing the shared stream. Returns the events that occurred, in
     * order, for score-race animation. At/after [durationMs] the session
     * finishes (open question recorded as
     * [FastestFingerOutcome.EXPIRED_AT_BUZZER]).
     */
    fun advanceTo(atMs: Long): List<FastestFingerEvent> =
        advanceInternal(atMs, finishAtBuzzer = true)

    /**
     * Submit the player's [answer] to the current question at [atMs].
     * See class doc for the already-resolved / lockout semantics.
     */
    fun submit(answer: Int, atMs: Long): FastestFingerVerdict {
        val aimedIndex = questionIndex
        val aimedQuestion = currentQuestion
        if (isFinished || atMs > durationMs) {
            if (!isFinished) advanceInternal(atMs, finishAtBuzzer = true)
            return FastestFingerVerdict(
                outcome = FastestFingerSubmitOutcome.REJECTED_FINISHED,
                correct = false,
                points = 0,
                correctAnswer = aimedQuestion.answer,
                questionIndex = aimedIndex,
                playerScore = playerScore,
                botScore = botScore,
                questionResolved = false,
                finished = true,
            )
        }
        // Process bot/timeout resolutions first, but don't buzzer-finish
        // at exactly durationMs before the player gets their at-the-buzzer
        // answer in. At tiers 1–2 ties go to the player (row 8): only
        // resolutions strictly before atMs are processed, so a submit
        // landing exactly on the bot's answer time is judged first. (If
        // that submit is wrong, the bot event is still pending and the
        // next advanceTo(atMs) resolves it.)
        advanceInternal(
            if (tiesToPlayer) atMs - 1 else atMs,
            finishAtBuzzer = false,
        )
        if (questionIndex != aimedIndex || currentResolved) {
            val record = records.lastOrNull { it.index == aimedIndex }
            if (atMs >= durationMs && !isFinished) finishAtBuzzer()
            return FastestFingerVerdict(
                outcome = FastestFingerSubmitOutcome.ALREADY_RESOLVED,
                correct = false,
                points = 0,
                correctAnswer = aimedQuestion.answer,
                questionIndex = aimedIndex,
                playerScore = playerScore,
                botScore = botScore,
                questionResolved = true,
                finished = isFinished,
                resolvedOutcome = record?.outcome,
            )
        }
        if (playerLockedOut) {
            if (atMs >= durationMs && !isFinished) finishAtBuzzer()
            return FastestFingerVerdict(
                outcome = FastestFingerSubmitOutcome.REJECTED_LOCKED,
                correct = false,
                points = 0,
                correctAnswer = aimedQuestion.answer,
                questionIndex = aimedIndex,
                playerScore = playerScore,
                botScore = botScore,
                questionResolved = false,
                finished = isFinished,
            )
        }

        val solveMs = (atMs - questionShownAtMs).coerceAtLeast(0L)
        playerAnswerForCurrent = answer
        playerSolveMsForCurrent = solveMs
        playerAttemptedCount++

        return if (answer == aimedQuestion.answer) {
            playerCorrectCount++
            playerWins++
            playerCombo++
            if (playerCombo > bestPlayerCombo) bestPlayerCombo = playerCombo
            val points = BlitzScoring.fastestFingerPoints(solveMs, aimedQuestion.parMs)
            playerScore += points
            recordCurrent(
                outcome = FastestFingerOutcome.PLAYER,
                playerPoints = points,
                botPoints = 0,
                resolvedAtMs = atMs,
            )
            serveNext(atMs)
            FastestFingerVerdict(
                outcome = FastestFingerSubmitOutcome.PLAYER_WON,
                correct = true,
                points = points,
                correctAnswer = aimedQuestion.answer,
                questionIndex = aimedIndex,
                playerScore = playerScore,
                botScore = botScore,
                questionResolved = true,
                finished = isFinished,
            )
        } else {
            playerLockedOut = true
            playerCombo = 0
            // Bot already locked out too: question dies right now.
            val resolvedNow = botLockedOut
            if (resolvedNow) {
                expiredCount++
                recordCurrent(
                    outcome = FastestFingerOutcome.DEAD_BOTH_WRONG,
                    playerPoints = 0,
                    botPoints = 0,
                    resolvedAtMs = atMs,
                )
                serveNext(atMs)
            } else if (atMs >= durationMs) {
                finishAtBuzzer()
            }
            FastestFingerVerdict(
                outcome = FastestFingerSubmitOutcome.PLAYER_WRONG_LOCKED,
                correct = false,
                points = 0,
                correctAnswer = aimedQuestion.answer,
                questionIndex = aimedIndex,
                playerScore = playerScore,
                botScore = botScore,
                questionResolved = resolvedNow,
                finished = isFinished,
            )
        }
    }

    /**
     * End the session at [atMs] (quit/resign, or buzzer). Bot/timeout
     * resolutions up to [atMs] are processed first. Quitting mid-question
     * leaves the open question unrecorded (mirroring Sprint's default);
     * finishing at/after [durationMs] records it as
     * [FastestFingerOutcome.EXPIRED_AT_BUZZER]. Idempotent.
     */
    fun finish(atMs: Long) {
        if (isFinished) return
        advanceInternal(atMs, finishAtBuzzer = atMs >= durationMs)
        if (!isFinished) isFinished = true
    }

    fun result(): FastestFingerResult = FastestFingerResult(
        playerScore = playerScore,
        botScore = botScore,
        playerWins = playerWins,
        botWins = botWins,
        expired = expiredCount,
        playerAttempted = playerAttemptedCount,
        playerCorrect = playerCorrectCount,
        bestPlayerCombo = bestPlayerCombo,
        durationMs = durationMs,
    )

    // ---- internals -------------------------------------------------------

    private fun armBotAttempt(shownAtMs: Long) {
        questionShownAtMs = shownAtMs
        botSolveMs = botSimulator.nextScaledSolveMs(
            botSolveScaleForTier(botProfile.tier),
        )
        botWillBeCorrect = botSimulator.willAnswerCorrectly()
        botAnswerAtMs = shownAtMs + botSolveMs
        botResolved = false
        botLockedOut = false
        playerLockedOut = false
        playerAnswerForCurrent = null
        playerSolveMsForCurrent = null
        currentResolved = false
    }

    /** Serve the next question shown at [atMs], or finish if at the buzzer. */
    private fun serveNext(atMs: Long) {
        if (atMs >= durationMs) {
            isFinished = true
            return
        }
        questionIndex++
        currentQuestion = generator.next()
        armBotAttempt(atMs)
    }

    private fun recordCurrent(
        outcome: FastestFingerOutcome,
        playerPoints: Int,
        botPoints: Int,
        resolvedAtMs: Long,
    ) {
        records.add(
            FastestFingerRecord(
                index = questionIndex,
                question = currentQuestion,
                outcome = outcome,
                playerAnswer = playerAnswerForCurrent,
                playerSolveMs = playerSolveMsForCurrent,
                playerPoints = playerPoints,
                botPoints = botPoints,
                botSolveMs = botSolveMs,
                botCorrect = botWillBeCorrect,
                resolvedAtMs = resolvedAtMs,
            )
        )
        currentResolved = true
    }

    private fun finishAtBuzzer() {
        if (isFinished) return
        if (!currentResolved && questionShownAtMs < durationMs) {
            expiredCount++
            playerCombo = 0
            recordCurrent(
                outcome = FastestFingerOutcome.EXPIRED_AT_BUZZER,
                playerPoints = 0,
                botPoints = 0,
                resolvedAtMs = durationMs,
            )
        }
        isFinished = true
    }

    private fun advanceInternal(
        atMs: Long,
        finishAtBuzzer: Boolean,
    ): List<FastestFingerEvent> {
        if (isFinished) return emptyList()
        val events = mutableListOf<FastestFingerEvent>()
        val limitMs = atMs.coerceAtMost(durationMs)
        while (!isFinished) {
            val botEventAtMs = if (botResolved) Long.MAX_VALUE else botAnswerAtMs
            val timeoutAtMs = questionDeadlineMs()
            val nextEventAtMs = minOf(botEventAtMs, timeoutAtMs)
            if (nextEventAtMs > limitMs) break
            if (botEventAtMs <= timeoutAtMs) {
                botResolved = true
                if (botWillBeCorrect) {
                    val points = BlitzScoring.fastestFingerPoints(
                        botSolveMs, currentQuestion.parMs,
                    )
                    botScore += points
                    botWins++
                    playerCombo = 0
                    val resolvedIndex = questionIndex
                    recordCurrent(
                        outcome = FastestFingerOutcome.BOT,
                        playerPoints = 0,
                        botPoints = points,
                        resolvedAtMs = botEventAtMs,
                    )
                    events.add(
                        FastestFingerEvent(
                            type = FastestFingerEventType.BOT_WON,
                            questionIndex = resolvedIndex,
                            atMs = botEventAtMs,
                            botPoints = points,
                            playerScore = playerScore,
                            botScore = botScore,
                            correctAnswer = currentQuestion.answer,
                        )
                    )
                    serveNext(botEventAtMs)
                } else {
                    botLockedOut = true
                    val resolvedIndex = questionIndex
                    events.add(
                        FastestFingerEvent(
                            type = FastestFingerEventType.BOT_WRONG_LOCKED,
                            questionIndex = resolvedIndex,
                            atMs = botEventAtMs,
                            botPoints = 0,
                            playerScore = playerScore,
                            botScore = botScore,
                            correctAnswer = currentQuestion.answer,
                        )
                    )
                    if (playerLockedOut) {
                        expiredCount++
                        recordCurrent(
                            outcome = FastestFingerOutcome.DEAD_BOTH_WRONG,
                            playerPoints = 0,
                            botPoints = 0,
                            resolvedAtMs = botEventAtMs,
                        )
                        events.add(
                            FastestFingerEvent(
                                type = FastestFingerEventType.QUESTION_DEAD,
                                questionIndex = resolvedIndex,
                                atMs = botEventAtMs,
                                botPoints = 0,
                                playerScore = playerScore,
                                botScore = botScore,
                                correctAnswer = currentQuestion.answer,
                            )
                        )
                        serveNext(botEventAtMs)
                    }
                    // Else: player still live until the timeout; loop
                    // re-evaluates with the bot event consumed.
                }
            } else {
                expiredCount++
                playerCombo = 0
                val resolvedIndex = questionIndex
                recordCurrent(
                    outcome = FastestFingerOutcome.EXPIRED,
                    playerPoints = 0,
                    botPoints = 0,
                    resolvedAtMs = timeoutAtMs,
                )
                events.add(
                    FastestFingerEvent(
                        type = FastestFingerEventType.QUESTION_EXPIRED,
                        questionIndex = resolvedIndex,
                        atMs = timeoutAtMs,
                        botPoints = 0,
                        playerScore = playerScore,
                        botScore = botScore,
                        correctAnswer = currentQuestion.answer,
                    )
                )
                serveNext(timeoutAtMs)
            }
        }
        if (finishAtBuzzer && atMs >= durationMs) {
            // Also covers a resolution exactly at the buzzer, where
            // serveNext already flipped isFinished without an event.
            if (!isFinished) finishAtBuzzer()
            events.add(
                FastestFingerEvent(
                    type = FastestFingerEventType.SESSION_FINISHED,
                    questionIndex = questionIndex,
                    atMs = durationMs,
                    botPoints = 0,
                    playerScore = playerScore,
                    botScore = botScore,
                )
            )
        }
        return events
    }

    companion object {
        const val DEFAULT_DURATION_MS = 60_000L

        /** Highest tier where exact ties go to the player (row 8). */
        const val TIE_TO_PLAYER_MAX_TIER = 2

        /**
         * Bot solve-time handicap by tier (row 8): 1.3× at tiers 1–2,
         * tapering through 1.15× at tier 3 to 1.0× from tier 4 up —
         * the top of the ladder is untouched.
         */
        fun botSolveScaleForTier(tier: Int): Double = when {
            tier <= 2 -> 1.3
            tier == 3 -> 1.15
            else -> 1.0
        }

        /** Per-question timeout from shown; see class doc. */
        const val QUESTION_TIMEOUT_MS = 10_000L

        private const val QUESTION_SEED_SALT = 0x51AB3C9DL
        private const val BOT_SEED_SALT = 0x27D4EB2FL
    }
}
