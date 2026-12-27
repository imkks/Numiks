package com.imkks.pidangal.games.sprint

import com.imkks.pidangal.domain.Analysis
import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.domain.PresetSample
import com.imkks.pidangal.domain.SolveClass
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.random.nextInt

/** Arithmetic operators that can appear in a [Question]. */
enum class Op(val symbol: String) {
    ADD("+"),
    SUB("-"),
    MULT("×"),
    DIV("÷"),
}

/**
 * Question categories. [MIXED] is a two-step BODMAS expression
 * (e.g. `6 × 7 + 15`); the rest are single-operation questions.
 */
enum class Preset {
    ADD, SUB, MULT, DIV, MIXED,
}

/**
 * One served question. [operands] and [ops] are the structured form of
 * [text] (`ops.size == operands.size - 1`, evaluated BODMAS: ×/÷ before
 * +/−), kept so tests and analysis can verify [answer] independently.
 * [difficulty] is the generator band 1..5 derived from player rating.
 * Answers are always integers; division is always exact.
 */
data class Question(
    val text: String,
    val answer: Int,
    val preset: Preset,
    val parMs: Long,
    val difficulty: Int,
    val operands: List<Int>,
    val ops: List<Op>,
)

/**
 * Transparent Sprint scoring (plan §4.1, published in-app):
 * points = 100 × speedBonus × comboMultiplier, wrong answers score 0.
 * speedBonus decays linearly 1.5× (instant) → 1.0× (par) → 0.7× (2×par and beyond).
 * Combo: every 5-streak adds +10%, capped at +50%.
 */
object SprintScoring {

    const val BASE_POINTS = 100
    const val MAX_SPEED_BONUS = 1.5
    const val MIN_SPEED_BONUS = 0.7
    const val COMBO_STEP = 5
    const val COMBO_STEP_BONUS = 0.10
    const val MAX_COMBO_BONUS = 0.50

    /**
     * Par time for a player of [rating]: 3.0 s at the bottom of the ladder
     * stepping down to 1.2 s at the top (plan §4.2). A small per-[preset]
     * factor keeps harder categories fair (multiplication/division/mixed get
     * slightly more time than addition at the same rating); the result is
     * rounded to the nearest 50 ms. [Preset.MIXED] is the default so callers
     * who just need "the par at this rating" (e.g. bot scheduling) get the
     * headline number.
     */
    fun parMsFor(rating: Int, preset: Preset = Preset.MIXED): Long {
        val base = when {
            rating < 1000 -> 3000L
            rating < 1200 -> 2800L
            rating < 1400 -> 2600L
            rating < 1600 -> 2400L
            rating < 1800 -> 2200L
            rating < 2000 -> 2000L
            rating < 2200 -> 1850L
            rating < 2500 -> 1700L
            rating < 2800 -> 1500L
            rating < 3200 -> 1350L
            else -> 1200L
        }
        val factor = when (preset) {
            // Row 9 (par fairness): ADD was 0.9, so at equal solve time the
            // bot (scored against the generous MIXED par) earned more on
            // addition than the player. ADD now pars at the base rate.
            Preset.ADD -> 1.0
            Preset.SUB -> 1.0
            Preset.MULT -> 1.15
            Preset.DIV -> 1.15
            Preset.MIXED -> 1.25
        }
        val scaled = (base * factor / 50.0).roundToInt() * 50L
        return scaled.coerceAtLeast(500L)
    }

    /**
     * Par the bot is scored against (row 9, par fairness): the weighted
     * average of the player's own preset pars for the auto mix unlocked at
     * [rating] — e.g. ~2,760 ms at rating 1200 (band 2), not the MIXED
     * headline par of 3,250 ms. Callers scheduling a bot race (Root's
     * Sprint bout, Time Bank) must pass this, via `SprintSession.parMs`
     * where a session exists, so bot and player earn the same points for
     * the same solve time on the same mix.
     */
    fun botParMsFor(rating: Int): Long {
        val weights = SprintGenerator.presetWeightsForBand(
            SprintGenerator.difficultyBandFor(rating),
        )
        val total = weights.sumOf { it.second }
        val weighted = weights.sumOf { (preset, weight) ->
            parMsFor(rating, preset) * weight
        }
        return ((weighted.toDouble() / total) / 50.0).roundToInt() * 50L
    }

    /** Speed multiplier for solving in [ms] against [parMs]; see class doc. */
    fun speedBonus(ms: Long, parMs: Long): Double {
        if (ms <= 0L) return MAX_SPEED_BONUS
        val ratio = ms.toDouble() / parMs.coerceAtLeast(1L).toDouble()
        return when {
            ratio <= 1.0 -> MAX_SPEED_BONUS - 0.5 * ratio
            ratio < 2.0 -> 1.0 - 0.3 * (ratio - 1.0)
            else -> MIN_SPEED_BONUS
        }
    }

    /**
     * Combo multiplier for a correct answer that extends the streak to
     * [comboStreak] (i.e. the streak length *including* this answer):
     * streak 5–9 → 1.10×, 10–14 → 1.20×, … 25+ → 1.50× cap.
     */
    fun comboMultiplier(comboStreak: Int): Double {
        if (comboStreak <= 0) return 1.0
        val steps = comboStreak / COMBO_STEP
        return 1.0 + (steps * COMBO_STEP_BONUS).coerceAtMost(MAX_COMBO_BONUS)
    }

    /**
     * Points for one answer. [comboStreak] is the streak length including
     * this answer when [correct] (see [comboMultiplier]); ignored otherwise.
     */
    fun pointsFor(correct: Boolean, ms: Long, parMs: Long, comboStreak: Int): Int {
        if (!correct) return 0
        return (BASE_POINTS * speedBonus(ms, parMs) * comboMultiplier(comboStreak)).roundToInt()
    }
}

/**
 * Seeded Sprint question generator. Difficulty is a function of player
 * [rating] (plan §4.3):
 *
 * | Band | Rating    | Unlocks / shape                                        |
 * |------|-----------|--------------------------------------------------------|
 * | 1    | < 1200    | add/sub, 2-digit, subtraction non-negative             |
 * | 2    | < 1600    | + multiplication 1-digit × 2-digit, bigger add/sub     |
 * | 3    | < 2000    | + exact division, 2-digit × 2-digit multiplication     |
 * | 4    | < 2500    | bigger operands everywhere, subtraction may go negative|
 * | 5    | ≥ 2500    | + two-step BODMAS mixed expressions                    |
 *
 * No question repeats within one generator instance (one session):
 * commutative twins (`47 + 38` vs `38 + 47`) count as the same question.
 * Deterministic for a given (rating, seed) pair — sessions are replayable.
 */
class SprintGenerator(
    val rating: Int,
    seed: Long,
    val difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
) {
    /**
     * Rating actually fed to band/operand/par generation:
     * [BoutDifficulty.contentRating] of [rating] (Easy caps at band 1,
     * Hard lifts +200). Pass the player's raw difficulty rating here —
     * do not pre-cap it, or Hard would lift twice.
     */
    val contentRating: Int = difficulty.contentRating(rating)
    private val random = Random(seed)
    private val seen = HashSet<String>()

    /** Questions served so far by this generator. */
    var generatedCount: Int = 0
        private set

    /** Difficulty band 1..5 for [rating]; see class doc. */
    val difficultyBand: Int = difficultyBandFor(contentRating)

    /**
     * Next question. With [preset] null the category is drawn from the
     * rating band's unlocked mix. An explicit [preset] is always honoured
     * (drills / weak-preset practice), with operand sizes still scaled to
     * the rating band — the unlock ladder governs the auto mix, not drills.
     */
    fun next(preset: Preset? = null): Question {
        repeat(MAX_DEDUP_ATTEMPTS) {
            val question = generate(preset ?: drawPreset())
            if (seen.add(dedupKey(question))) {
                generatedCount++
                return question
            }
        }
        // Operand space exhausted (only possible in a very long low-band
        // session): serve a repeat rather than loop forever.
        val question = generate(preset ?: drawPreset())
        seen.add(dedupKey(question))
        generatedCount++
        return question
    }

    private fun drawPreset(): Preset {
        val weights = presetWeightsForBand(difficultyBand)
        var roll = random.nextInt(weights.sumOf { it.second })
        for ((preset, weight) in weights) {
            if (roll < weight) return preset
            roll -= weight
        }
        return weights.last().first
    }

    private fun generate(preset: Preset): Question = when (preset) {
        Preset.ADD -> addition()
        Preset.SUB -> subtraction()
        Preset.MULT -> multiplication()
        Preset.DIV -> division()
        Preset.MIXED -> mixed()
    }

    private fun addition(): Question {
        val (aRange, bRange) = when (difficultyBand) {
            1 -> 11..99 to 11..99
            2 -> 35..250 to 25..199
            3 -> 120..899 to 80..699
            4 -> 250..1999 to 180..1499
            else -> 350..2999 to 280..2499
        }
        val a = random.nextInt(aRange)
        val b = random.nextInt(bRange)
        return singleOp(Preset.ADD, a, Op.ADD, b, a + b)
    }

    private fun subtraction(): Question {
        val (aRange, bRange) = when (difficultyBand) {
            1 -> 21..99 to 11..98
            2 -> 45..300 to 25..280
            3 -> 150..999 to 80..900
            4 -> 250..1999 to 180..1999
            else -> 350..2999 to 280..2999
        }
        var a = random.nextInt(aRange)
        var b = random.nextInt(bRange)
        // Negative results only from band 4 (rating ≥ 2000) up.
        if (difficultyBand < 4 && b > a) {
            val tmp = a; a = b; b = tmp
        }
        return singleOp(Preset.SUB, a, Op.SUB, b, a - b)
    }

    private fun multiplication(): Question {
        val (a, b) = when (difficultyBand) {
            1 -> random.nextInt(2..9) to random.nextInt(3..12)
            2 -> random.nextInt(3..9) to random.nextInt(12..99)
            3 -> if (random.nextBoolean()) {
                random.nextInt(6..19) to random.nextInt(6..19)
            } else {
                random.nextInt(3..9) to random.nextInt(25..199)
            }
            4 -> if (random.nextBoolean()) {
                random.nextInt(12..49) to random.nextInt(6..19)
            } else {
                random.nextInt(3..9) to random.nextInt(120..499)
            }
            else -> if (random.nextBoolean()) {
                random.nextInt(15..99) to random.nextInt(11..49)
            } else {
                random.nextInt(6..19) to random.nextInt(120..999)
            }
        }
        // Randomise operand order so "small × big" isn't a tell.
        val (x, y) = if (random.nextBoolean()) a to b else b to a
        return singleOp(Preset.MULT, x, Op.MULT, y, x * y)
    }

    private fun division(): Question {
        val (divisorRange, quotientRange) = when (difficultyBand) {
            1 -> 2..9 to 2..12
            2 -> 2..12 to 3..15
            3 -> 3..15 to 4..30
            4 -> 4..25 to 6..60
            else -> 6..49 to 11..99
        }
        val divisor = random.nextInt(divisorRange)
        val quotient = random.nextInt(quotientRange)
        return singleOp(Preset.DIV, divisor * quotient, Op.DIV, divisor, quotient)
    }

    /**
     * Two-step BODMAS expression: one ×/÷ and one +/−, in either order.
     * Division sub-expressions are exact by construction. Below band 4 the
     * final answer is kept non-negative (explicit-drill path).
     */
    private fun mixed(): Question {
        val scale = difficultyBand
        val patterns = listOf(
            listOf(Op.ADD, Op.MULT),
            listOf(Op.SUB, Op.MULT),
            listOf(Op.MULT, Op.ADD),
            listOf(Op.MULT, Op.SUB),
            listOf(Op.DIV, Op.ADD),
            listOf(Op.DIV, Op.SUB),
            listOf(Op.ADD, Op.DIV),
            listOf(Op.SUB, Op.DIV),
        )
        val ops = patterns[random.nextInt(patterns.size)]

        // Build the ×/÷ pair first so division is exact, then the +/− term.
        val multDivIndex = if (ops[0] == Op.MULT || ops[0] == Op.DIV) 0 else 1
        val operands = IntArray(3)
        val pairResult: Int
        if (ops[multDivIndex] == Op.MULT) {
            val a = random.nextInt(3..(6 + 4 * scale))
            val b = random.nextInt(3..(8 + 6 * scale))
            operands[multDivIndex] = a
            operands[multDivIndex + 1] = b
            pairResult = a * b
        } else {
            val divisor = random.nextInt(2..(4 + 3 * scale))
            val quotient = random.nextInt(3..(6 + 6 * scale))
            operands[multDivIndex] = divisor * quotient
            operands[multDivIndex + 1] = divisor
            pairResult = quotient
        }
        val addSubOp = ops[1 - multDivIndex]
        val termRange = 5..(30 + 40 * scale)
        val term = random.nextInt(termRange)
        val answer: Int
        if (multDivIndex == 0) {
            // (a ×/÷ b) ± term
            operands[2] = term
            answer = if (addSubOp == Op.ADD) pairResult + term else pairResult - term
        } else {
            // term ± (a ×/÷ b)
            operands[0] = term
            answer = if (addSubOp == Op.ADD) term + pairResult else term - pairResult
        }
        if (difficultyBand < 4 && answer < 0) return mixed()
        return Question(
            text = "${operands[0]} ${ops[0].symbol} ${operands[1]} ${ops[1].symbol} ${operands[2]}",
            answer = answer,
            preset = Preset.MIXED,
            parMs = SprintScoring.parMsFor(contentRating, Preset.MIXED),
            difficulty = difficultyBand,
            operands = operands.toList(),
            ops = ops,
        )
    }

    private fun singleOp(preset: Preset, a: Int, op: Op, b: Int, answer: Int): Question =
        Question(
            text = "$a ${op.symbol} $b",
            answer = answer,
            preset = preset,
            parMs = SprintScoring.parMsFor(contentRating, preset),
            difficulty = difficultyBand,
            operands = listOf(a, b),
            ops = listOf(op),
        )

    private fun dedupKey(question: Question): String {
        val commutative = question.ops.size == 1 &&
            (question.ops[0] == Op.ADD || question.ops[0] == Op.MULT)
        return if (commutative) {
            "${question.preset}:${question.operands.sorted().joinToString(",")}"
        } else {
            "${question.preset}:${question.text}"
        }
    }

    companion object {
        private const val MAX_DEDUP_ATTEMPTS = 50

        /** Auto-mix preset weights for [band]; shared with bot par (row 9). */
        fun presetWeightsForBand(band: Int): List<Pair<Preset, Int>> = when (band) {
            1 -> listOf(Preset.ADD to 50, Preset.SUB to 50)
            2 -> listOf(Preset.ADD to 30, Preset.SUB to 30, Preset.MULT to 40)
            3, 4 -> listOf(
                Preset.ADD to 25, Preset.SUB to 25,
                Preset.MULT to 25, Preset.DIV to 25,
            )
            else -> listOf(
                Preset.ADD to 18, Preset.SUB to 18, Preset.MULT to 22,
                Preset.DIV to 18, Preset.MIXED to 24,
            )
        }

        /** Difficulty band 1..5 for [rating]; see [SprintGenerator] doc table. */
        fun difficultyBandFor(rating: Int): Int = when {
            rating < 1200 -> 1
            rating < 1600 -> 2
            rating < 2000 -> 3
            rating < 2500 -> 4
            else -> 5
        }
    }
}

/** One answered question within a [SprintSession]. [givenAnswer] null = no answer. */
data class AnswerRecord(
    val question: Question,
    val givenAnswer: Int?,
    val correct: Boolean,
    val solveMs: Long,
    val points: Int,
    val atMs: Long,
    val solveClass: SolveClass,
) {
    fun toPresetSample(): PresetSample = PresetSample(
        preset = question.preset.name,
        correct = correct,
        ms = solveMs,
        parMs = question.parMs,
        answered = givenAnswer != null,
    )
}

/**
 * Outcome of one [SprintSession.submit] call. [accepted] is false when the
 * answer arrived after the buzzer / after the session finished — nothing
 * was recorded and score/combo are unchanged. [combo] and [score] are the
 * totals *after* this answer.
 */
data class Verdict(
    val correct: Boolean,
    val points: Int,
    val correctAnswer: Int,
    val combo: Int,
    val score: Int,
    val solveClass: SolveClass,
    val accepted: Boolean,
    val finished: Boolean,
)

/** Final (or in-progress) session totals. */
data class SprintResult(
    val score: Int,
    val attempted: Int,
    val correct: Int,
    val bestCombo: Int,
    val durationMs: Long,
) {
    val accuracy: Double get() = if (attempted == 0) 0.0 else correct.toDouble() / attempted
}

/**
 * A 60-second Sprint bout (plan §4.2). The clock is injected: all `atMs`
 * values are milliseconds since bout start on the session clock (the same
 * clock bot events are scheduled on), never wall time. Pause handling is
 * the caller's job — freeze the session clock and both sides freeze.
 *
 * Wrong answers never lock input: the next question is served immediately
 * and the combo resets (plan §4.1).
 */
class SprintSession(
    val rating: Int,
    seed: Long,
    val durationMs: Long = DEFAULT_DURATION_MS,
    val difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
) {
    private val generator = SprintGenerator(rating, seed, difficulty)

    /** Content rating after [difficulty] (see [SprintGenerator.contentRating]). */
    val contentRating: Int get() = generator.contentRating
    private val records = mutableListOf<AnswerRecord>()
    private var questionShownAtMs: Long = 0L
    private var currentAnswered: Boolean = false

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

    /** Answers so far, in order. */
    val answers: List<AnswerRecord> get() = records.toList()

    val correctCount: Int get() = records.count { it.correct }
    val attemptedCount: Int get() = records.size

    /**
     * Bot-race par: the player's average preset par at the content rating
     * ([SprintScoring.botParMsFor], row 9) — pass to bot scheduling so the
     * bot is scored on the same pars the player is.
     */
    val parMs: Long get() = SprintScoring.botParMsFor(contentRating)

    fun remainingMs(atMs: Long): Long = (durationMs - atMs).coerceAtLeast(0L)

    fun isExpired(atMs: Long): Boolean = atMs >= durationMs

    /**
     * Submit [answer] at session time [atMs]. Answers at exactly
     * [durationMs] count; later answers are rejected ([Verdict.accepted]
     * false) and finish the session.
     */
    fun submit(answer: Int, atMs: Long): Verdict {
        val question = currentQuestion
        if (isFinished || atMs > durationMs) {
            isFinished = true
            return Verdict(
                correct = false,
                points = 0,
                correctAnswer = question.answer,
                combo = combo,
                score = score,
                solveClass = SolveClass.FREEZE,
                accepted = false,
                finished = true,
            )
        }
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
        val finishedNow = atMs >= durationMs
        if (finishedNow) {
            isFinished = true
        } else {
            currentQuestion = generator.next()
            questionShownAtMs = atMs
            currentAnswered = false
        }
        return Verdict(
            correct = correct,
            points = points,
            correctAnswer = question.answer,
            combo = combo,
            score = score,
            solveClass = solveClass,
            accepted = true,
            finished = finishedNow,
        )
    }

    /**
     * End the session at [atMs] (buzzer, quit/resign). With
     * [recordUnanswered] the question on screen is logged as a no-answer
     * [SolveClass.FREEZE]; default false so the question that happened to be
     * showing at the buzzer doesn't pollute analysis. Idempotent.
     */
    fun finish(atMs: Long, recordUnanswered: Boolean = false) {
        if (isFinished) return
        isFinished = true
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

    fun result(): SprintResult = SprintResult(
        score = score,
        attempted = attemptedCount,
        correct = correctCount,
        bestCombo = bestCombo,
        durationMs = durationMs,
    )

    companion object {
        const val DEFAULT_DURATION_MS = 60_000L
    }
}
