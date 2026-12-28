package com.imkks.pidangal.games.drills

import com.imkks.pidangal.domain.Analysis
import com.imkks.pidangal.domain.PresetSample
import com.imkks.pidangal.domain.PresetStats
import com.imkks.pidangal.domain.SolveClass

/**
 * Akhada Drills session model + weak-family insights (plan §4.5, §4.9).
 *
 * A session is either count-based ("10 questions" by default — row 21:
 * a short warm-up set, not a 20-question commitment) or timed ("2 minutes");
 * the clock is injected as milliseconds since session start, exactly like
 * [com.imkks.pidangal.games.sprint.SprintSession]. Wrong answers never
 * lock input — the next question is served immediately.
 *
 * Insights reuse domain [Analysis] (preset = family name), including its
 * minimum-sample guards: no weak-family callout from thin data.
 */

/** How a drill session ends. */
sealed interface DrillMode {
    /** End after [questionCount] answered questions. */
    data class Count(val questionCount: Int) : DrillMode

    /** End at [durationMs] on the session clock; answers after it are rejected. */
    data class Timed(val durationMs: Long) : DrillMode
}

/** Everything needed to start (and replay) a drill session. */
data class DrillConfig(
    val family: DrillFamily,
    val difficulty: Int = 1,
    val mode: DrillMode = DrillMode.Count(DEFAULT_QUESTION_COUNT),
    val seed: Long = 0L,
) {
    companion object {
        const val DEFAULT_QUESTION_COUNT = 10
        const val DEFAULT_DURATION_MS = 120_000L
    }
}

/** One answered drill question. [givenAnswer] null = no answer (quit/timeout). */
data class DrillAnswerRecord(
    val question: DrillQuestion,
    val givenAnswer: Int?,
    val correct: Boolean,
    val solveMs: Long,
    val atMs: Long,
    val solveClass: SolveClass,
) {
    fun toSample(): DrillSample = DrillSample(
        family = question.family,
        correct = correct,
        ms = solveMs,
        parMs = question.parMs,
        answered = givenAnswer != null,
    )
}

/**
 * Outcome of one [DrillSession.submit]. [accepted] is false when the answer
 * arrived after the session ended (timed mode past the buzzer, count mode
 * already complete) — nothing was recorded.
 */
data class DrillVerdict(
    val correct: Boolean,
    val correctAnswer: Int,
    val accepted: Boolean,
    val finished: Boolean,
    val streak: Int,
    val solveClass: SolveClass,
)

/** Final (or in-progress) drill session totals. */
data class DrillSummary(
    val family: DrillFamily,
    val difficulty: Int,
    val attempted: Int,
    val correct: Int,
    val bestStreak: Int,
    val totalSolveMs: Long,
    val classCounts: Map<SolveClass, Int>,
) {
    val accuracy: Double get() = if (attempted == 0) 0.0 else correct.toDouble() / attempted

    /** Mean solve time per attempted question; 0 when nothing attempted. */
    val avgMs: Double get() = if (attempted == 0) 0.0 else totalSolveMs.toDouble() / attempted

    /** Correct answers per minute of solve time; 0 when no time recorded. */
    val correctPerMinute: Double
        get() = if (totalSolveMs <= 0L) 0.0 else correct * 60_000.0 / totalSolveMs

    fun countOf(solveClass: SolveClass): Int = classCounts[solveClass] ?: 0
}

/**
 * One drill session. Deterministic for a given [DrillConfig] (seeded
 * generator). Pause handling is the caller's job: freeze the session clock.
 */
class DrillSession(val config: DrillConfig) {

    private val generator = DrillGenerator(config.family, config.difficulty, config.seed)
    private val records = mutableListOf<DrillAnswerRecord>()
    private var questionShownAtMs: Long = 0L
    private var currentAnswered: Boolean = false

    var currentQuestion: DrillQuestion = generator.next()
        private set

    /** Current consecutive-correct streak. */
    var streak: Int = 0
        private set

    var bestStreak: Int = 0
        private set

    var isFinished: Boolean = false
        private set

    val answers: List<DrillAnswerRecord> get() = records.toList()
    val attemptedCount: Int get() = records.size
    val correctCount: Int get() = records.count { it.correct }

    /** Questions left in count mode; null in timed mode. */
    val questionsRemaining: Int?
        get() = when (val mode = config.mode) {
            is DrillMode.Count -> (mode.questionCount - records.size).coerceAtLeast(0)
            is DrillMode.Timed -> null
        }

    /** Milliseconds left in timed mode at [atMs]; null in count mode. */
    fun remainingMs(atMs: Long): Long? = when (val mode = config.mode) {
        is DrillMode.Timed -> (mode.durationMs - atMs).coerceAtLeast(0L)
        is DrillMode.Count -> null
    }

    /**
     * Submit [answer] at session time [atMs]. In timed mode an answer at
     * exactly the duration counts; later answers are rejected and finish
     * the session. In count mode the session finishes on the last answer.
     */
    fun submit(answer: Int, atMs: Long): DrillVerdict {
        val question = currentQuestion
        val pastBuzzer = when (val mode = config.mode) {
            is DrillMode.Timed -> atMs > mode.durationMs
            is DrillMode.Count -> false
        }
        if (isFinished || pastBuzzer) {
            isFinished = true
            return DrillVerdict(
                correct = false,
                correctAnswer = question.answer,
                accepted = false,
                finished = true,
                streak = streak,
                solveClass = SolveClass.FREEZE,
            )
        }
        val solveMs = (atMs - questionShownAtMs).coerceAtLeast(0L)
        val correct = question.isCorrect(answer)
        streak = if (correct) streak + 1 else 0
        if (streak > bestStreak) bestStreak = streak
        val solveClass = Analysis.classify(correct, solveMs, question.parMs)
        records.add(
            DrillAnswerRecord(
                question = question,
                givenAnswer = answer,
                correct = correct,
                solveMs = solveMs,
                atMs = atMs,
                solveClass = solveClass,
            )
        )
        currentAnswered = true
        val finishedNow = when (val mode = config.mode) {
            is DrillMode.Count -> records.size >= mode.questionCount.coerceAtLeast(1)
            is DrillMode.Timed -> atMs >= mode.durationMs
        }
        if (finishedNow) {
            isFinished = true
        } else {
            currentQuestion = generator.next()
            questionShownAtMs = atMs
            currentAnswered = false
        }
        return DrillVerdict(
            correct = correct,
            correctAnswer = question.answer,
            accepted = true,
            finished = finishedNow,
            streak = streak,
            solveClass = solveClass,
        )
    }

    /**
     * End the session early (quit). With [recordUnanswered] the question on
     * screen is logged as a no-answer [SolveClass.FREEZE]. Idempotent.
     */
    fun finish(atMs: Long, recordUnanswered: Boolean = false) {
        if (isFinished) return
        isFinished = true
        if (recordUnanswered && !currentAnswered) {
            val question = currentQuestion
            val solveMs = (atMs - questionShownAtMs).coerceAtLeast(0L)
            records.add(
                DrillAnswerRecord(
                    question = question,
                    givenAnswer = null,
                    correct = false,
                    solveMs = solveMs,
                    atMs = atMs,
                    solveClass = SolveClass.FREEZE,
                )
            )
            currentAnswered = true
        }
    }

    fun summary(): DrillSummary {
        val counts = SolveClass.entries.associateWith { 0 }.toMutableMap()
        for (record in records) {
            counts[record.solveClass] = (counts[record.solveClass] ?: 0) + 1
        }
        return DrillSummary(
            family = config.family,
            difficulty = config.difficulty.coerceIn(1, 5),
            attempted = records.size,
            correct = correctCount,
            bestStreak = bestStreak,
            totalSolveMs = records.sumOf { it.solveMs },
            classCounts = counts,
        )
    }
}

/**
 * One historical drill answer, reduced to what insights need. Build these
 * from persisted answer rows (family id = [DrillFamily] name) or from
 * [DrillAnswerRecord.toSample] for the just-finished session.
 */
data class DrillSample(
    val family: DrillFamily,
    val correct: Boolean,
    val ms: Long,
    val parMs: Long,
    val answered: Boolean = true,
) {
    fun toPresetSample(): PresetSample = PresetSample(
        preset = family.name,
        correct = correct,
        ms = ms,
        parMs = parMs,
        answered = answered,
    )
}

/** Per-family history stats (domain [PresetStats] with the family decoded). */
data class DrillFamilyStats(
    val family: DrillFamily,
    val stats: PresetStats,
) {
    val count: Int get() = stats.count
    val accuracy: Double get() = stats.accuracy
    val avgMs: Double get() = stats.avgMs
    val avgRatio: Double get() = stats.avgRatio
}

/** "Train this next" recommendation from history. */
data class DrillRecommendation(
    val family: DrillFamily,
    val stats: DrillFamilyStats,
    /** Suggested difficulty for the next session of [family], 1..5. */
    val suggestedDifficulty: Int,
)

object DrillInsights {

    /** Minimum total answers before any weak-family insight (plan §4.9). */
    const val MIN_TOTAL_SAMPLES = Analysis.MIN_SAMPLE_FOR_INSIGHT

    /** Minimum answers in one family before it can be called weak. */
    const val MIN_FAMILY_SAMPLES = Analysis.MIN_PRESET_SAMPLE

    /** Accuracy at/above which a family is not nagged about. */
    const val STRONG_ACCURACY = 0.92

    /** Per-family stats, weakest first (accuracy asc, then slower pace). */
    fun familyStats(samples: List<DrillSample>): List<DrillFamilyStats> =
        Analysis.presetStats(samples.map { it.toPresetSample() })
            .mapNotNull { stats ->
                val family = DrillFamily.entries.firstOrNull { it.name == stats.preset }
                family?.let { DrillFamilyStats(it, stats) }
            }

    /**
     * The family most worth drilling: lowest accuracy among families with
     * at least [minFamilySamples] answers, once [minTotalSamples] answers
     * exist overall. Null when data is too thin, or when even the weakest
     * qualifying family is at [STRONG_ACCURACY] or better (no nagging a
     * player who is strong everywhere).
     */
    fun weakestFamily(
        samples: List<DrillSample>,
        minTotalSamples: Int = MIN_TOTAL_SAMPLES,
        minFamilySamples: Int = MIN_FAMILY_SAMPLES,
    ): DrillFamilyStats? {
        if (samples.size < minTotalSamples) return null
        val weakest = familyStats(samples).firstOrNull { it.count >= minFamilySamples }
            ?: return null
        return if (weakest.accuracy >= STRONG_ACCURACY) null else weakest
    }

    /**
     * Full recommendation: weakest family plus a difficulty suggestion
     * derived from its accuracy relative to [currentDifficulty] (step down
     * when accuracy < 60%, hold 60–90%, step up above 90%; clamped 1..5).
     * Null exactly when [weakestFamily] is null.
     */
    fun recommend(
        samples: List<DrillSample>,
        currentDifficulty: Int = 1,
        minTotalSamples: Int = MIN_TOTAL_SAMPLES,
        minFamilySamples: Int = MIN_FAMILY_SAMPLES,
    ): DrillRecommendation? {
        val weakest = weakestFamily(samples, minTotalSamples, minFamilySamples) ?: return null
        return DrillRecommendation(
            family = weakest.family,
            stats = weakest,
            suggestedDifficulty = suggestedDifficulty(currentDifficulty, weakest.accuracy),
        )
    }

    /** Difficulty step rule used by [recommend]; exposed for the config UI. */
    fun suggestedDifficulty(currentDifficulty: Int, accuracy: Double): Int {
        val current = currentDifficulty.coerceIn(1, 5)
        return when {
            accuracy < 0.60 -> (current - 1).coerceAtLeast(1)
            accuracy > 0.90 -> (current + 1).coerceAtMost(5)
            else -> current
        }
    }
}

/**
 * Compact, lossless serialization of [DrillSample] lists for DataStore
 * persistence (`family,correct,ms,parMs`), ignoring malformed entries safely.
 */
object DrillSampleCodec {
    fun encodeOne(sample: DrillSample): String =
        "${sample.family.name},${if (sample.correct) 1 else 0},${sample.ms.coerceAtLeast(0L)},${sample.parMs.coerceAtLeast(1L)}"

    fun encodeAll(samples: List<DrillSample>): List<String> =
        samples.map { encodeOne(it) }

    fun decode(encoded: String): List<DrillSample> {
        if (encoded.isBlank()) return emptyList()
        return encoded.split(";").mapNotNull { token ->
            val parts = token.split(",")
            if (parts.size < 4) return@mapNotNull null
            val family = DrillFamily.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
            val correct = parts[1] == "1"
            val ms = parts[2].toLongOrNull() ?: return@mapNotNull null
            val parMs = parts[3].toLongOrNull()?.coerceAtLeast(1L) ?: return@mapNotNull null
            DrillSample(family = family, correct = correct, ms = ms, parMs = parMs, answered = true)
        }
    }
}

/**
 * Drill auto-submit rule: exact match, or full digit count reached —
 * except a sign mismatch at full length is held, not judged. Drills are
 * untimed learning, so typing the digits of a negative answer before
 * tapping the minus toggle must not submit the positive twin as wrong;
 * toggling the sign then submits. Backspace/clear always escape the hold.
 */
fun shouldAutoSubmitDrill(input: String, answer: Int): Boolean {
    val value = input.toIntOrNull() ?: return false
    if (value == answer) return true
    val digits = input.removePrefix("-")
    if (digits.length < answer.toString().removePrefix("-").length) return false
    val signMismatch = answer != 0 && (input.startsWith("-") != (answer < 0))
    return !signMismatch
}
