package com.imkks.pidangal.games.blitz

import com.imkks.pidangal.domain.Analysis
import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.domain.PresetSample
import com.imkks.pidangal.domain.SolveClass
import com.imkks.pidangal.games.sprint.SprintGenerator
import com.imkks.pidangal.games.sprint.SprintScoring
import com.imkks.pidangal.games.sprint.Verdict
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.random.nextInt

/**
 * Ability question presets (plan §4.2, recovered preset list).
 *
 * [PF] decision: the question asks for the **largest prime factor**
 * ("Largest prime factor of 84" → 7), not a prime-factor count. A count is
 * ambiguous to players (with multiplicity or distinct?) unless the question
 * text carries a qualifier, while "largest prime factor" is unambiguous,
 * has exactly one integer answer, and exercises the same factorisation
 * skill. Documented here so UI copy and drills stay consistent.
 */
enum class AbilityPreset(val label: String) {
    ADDSUB("Add / Subtract"),
    MULT("Multiply"),
    DIV("Divide"),
    HCF("HCF"),
    LCM("LCM"),
    ROOT("Roots"),
    EXPO("Exponents"),
    SOS("Sum of Squares"),
    PF("Prime Factors"),
    MOD("Modulo"),
}

/**
 * One served Ability question. [operands] is the structured form of [text]
 * so tests and analysis can recompute [answer] independently:
 *
 * | Preset | text example                    | operands        |
 * |--------|---------------------------------|-----------------|
 * | ADDSUB | `247 + 189`, `512 - 268`        | [a, b]          |
 * | MULT   | `27 × 14`                       | [a, b]          |
 * | DIV    | `936 ÷ 24` (always exact)       | [dividend, d]   |
 * | HCF    | `HCF(48, 36)`                   | [a, b]          |
 * | LCM    | `LCM(12, 18)`                   | [a, b]          |
 * | ROOT   | `√144`, `∛512`                  | [radicand, deg] |
 * | EXPO   | `7²`, `5³`, `2⁵`                | [base, exponent]|
 * | SOS    | `6² + 8²`                       | [a, b]          |
 * | PF     | `Largest prime factor of 84`    | [n]             |
 * | MOD    | `17 mod 5`                      | [a, b]          |
 *
 * [operator] is the infix symbol for ADDSUB/MULT/DIV (`+`, `-`, `×`, `÷`)
 * and empty for the function-style presets. Answers are always integers.
 * [difficulty] is the generator band 1..5 derived from player rating
 * (same bands as Sprint). [parMs] is the preset's par time at this rating.
 */
data class AbilityQuestion(
    val text: String,
    val answer: Int,
    val preset: AbilityPreset,
    val parMs: Long,
    val difficulty: Int,
    val operands: List<Int>,
    val operator: String = "",
)

/**
 * Ability par times. Sprint's headline par at the rating (the MIXED par,
 * i.e. `SprintScoring.parMsFor(rating)`) is scaled by a per-preset factor:
 * factorisation-style presets (HCF/LCM/SOS/PF) legitimately take longer
 * than recall-style ones (ROOT/EXPO), and the speed bonus / solve classes
 * must not punish a player for the preset they were dealt. Rounded to the
 * nearest 50 ms, floored at 800 ms.
 */
object AbilityPar {

    fun parMsFor(rating: Int, preset: AbilityPreset): Long {
        val headline = SprintScoring.parMsFor(rating)
        val factor = when (preset) {
            AbilityPreset.ADDSUB -> 1.2
            AbilityPreset.MULT -> 1.3
            AbilityPreset.DIV -> 1.3
            AbilityPreset.HCF -> 1.8
            AbilityPreset.LCM -> 2.0
            AbilityPreset.ROOT -> 1.4
            AbilityPreset.EXPO -> 1.4
            AbilityPreset.SOS -> 2.0
            AbilityPreset.PF -> 2.2
            AbilityPreset.MOD -> 1.6
        }
        val scaled = (headline * factor / 50.0).roundToInt() * 50L
        return scaled.coerceAtLeast(800L)
    }

    /**
     * Par the Ability bot is scored against (row 9 fairness, as in
     * Sprint): weighted average of the player's preset pars over the
     * auto mix served at [rating]'s band (gated presets excluded below
     * band 3, weak-preset weighting ignored). Pass the content rating.
     */
    fun botParMsFor(rating: Int): Long {
        val weights = AbilityGenerator.autoMixWeights(
            SprintGenerator.difficultyBandFor(rating), emptySet(),
        )
        val total = weights.values.sum()
        val weighted = weights.entries.sumOf { (preset, weight) ->
            parMsFor(rating, preset) * weight
        }
        return ((weighted / total) / 50.0).roundToInt() * 50L
    }
}

/**
 * Seeded Ability question generator. Difficulty is a function of player
 * [rating] using Sprint's 1..5 bands ([SprintGenerator.difficultyBandFor])
 * so every game scales on the same ladder; operand ranges per preset grow
 * with the band. Seven presets are in the auto mix below band 3; all
 * ten from band 3 up (row 6 gating, below).
 *
 * The auto mix is weighted toward arithmetic (ADDSUB/MULT/DIV ≈ 40%) with
 * the logic presets sharing the rest. Presets in [weakPresets] (from
 * Insights' weakest-preset detection, plan §4.2 "preset-mix weighted to
 * weak presets") get [WEAK_PRESET_MULTIPLIER]× weight (row 6: was 2× —
 * force-feeding a beginner their worst preset at double rate was part of
 * the difficulty wall).
 *
 * Row 6 gating: PF / SOS / LCM have weight 0 below band 3 in the auto
 * mix (band from the content rating, so Easy's band-1 cap gates them at
 * any rating). An explicit [next] preset is still honoured for drills.
 *
 * Construction guarantees (all verified in tests):
 * - DIV is exact; ROOT radicands are perfect powers; MOD remainders are
 *   non-zero with quotient ≥ 2 (never a trivial `b + r` read-off);
 * - HCF/LCM pairs share a factor > 1 and neither divides the other, so
 *   the answer is never just one of the operands;
 * - PF numbers are composite with cofactor ≥ 4, so the largest prime
 *   factor is never the number itself or a `2 × prime` read-off;
 * - ADDSUB subtraction goes negative only from band 4 (rating ≥ 2000),
 *   mirroring Sprint.
 *
 * No question repeats within one generator instance (one session):
 * commutative twins (`HCF(48, 36)` vs `HCF(36, 48)`, `6² + 8²` vs
 * `8² + 6²`) count as the same question. Deterministic for a given
 * (rating, seed, weakPresets) triple — sessions are replayable.
 */
class AbilityGenerator(
    val rating: Int,
    seed: Long,
    val weakPresets: Set<AbilityPreset> = emptySet(),
    val difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
) {
    /**
     * Rating fed to band/operand/par generation:
     * [BoutDifficulty.contentRating] of [rating] (Easy caps at band 1 —
     * which also gates PF/SOS/LCM — Hard lifts +200). Pass the raw
     * difficulty rating; do not pre-cap it.
     */
    val contentRating: Int = difficulty.contentRating(rating)
    private val random = Random(seed)
    private val seen = HashSet<String>()

    /** Questions served so far by this generator. */
    var generatedCount: Int = 0
        private set

    /** Difficulty band 1..5 for [rating]; same bands as Sprint. */
    val difficultyBand: Int = SprintGenerator.difficultyBandFor(contentRating)

    /**
     * Next question. With [preset] null the category is drawn from the
     * weighted auto mix. An explicit [preset] is always honoured (drills /
     * weak-preset practice), with operand sizes still scaled to the band.
     */
    fun next(preset: AbilityPreset? = null): AbilityQuestion {
        repeat(MAX_DEDUP_ATTEMPTS) {
            val question = generate(preset ?: drawPreset())
            if (seen.add(dedupKey(question))) {
                generatedCount++
                return question
            }
        }
        // Operand space exhausted (only possible in a very long explicit-
        // preset drill at a low band, e.g. ROOT band 1 has ~27 items):
        // serve a repeat rather than loop forever, mirroring Sprint.
        val question = generate(preset ?: drawPreset())
        seen.add(dedupKey(question))
        generatedCount++
        return question
    }

    private fun drawPreset(): AbilityPreset {
        val weights = autoMixWeights(difficultyBand, weakPresets)
        var roll = random.nextDouble() * weights.values.sum()
        for ((preset, weight) in weights) {
            if (roll < weight) return preset
            roll -= weight
        }
        return weights.keys.last()
    }

    private fun generate(preset: AbilityPreset): AbilityQuestion = when (preset) {
        AbilityPreset.ADDSUB -> addSub()
        AbilityPreset.MULT -> multiplication()
        AbilityPreset.DIV -> division()
        AbilityPreset.HCF -> hcfLcm(AbilityPreset.HCF)
        AbilityPreset.LCM -> hcfLcm(AbilityPreset.LCM)
        AbilityPreset.ROOT -> root()
        AbilityPreset.EXPO -> exponent()
        AbilityPreset.SOS -> sumOfSquares()
        AbilityPreset.PF -> primeFactor()
        AbilityPreset.MOD -> modulo()
    }

    private fun addSub(): AbilityQuestion {
        return if (random.nextBoolean()) {
            val (aRange, bRange) = when (difficultyBand) {
                1 -> 23..199 to 18..159
                2 -> 85..599 to 64..499
                3 -> 240..1499 to 180..1299
                4 -> 450..2999 to 380..2499
                else -> 750..4999 to 620..3999
            }
            val a = random.nextInt(aRange)
            val b = random.nextInt(bRange)
            question(AbilityPreset.ADDSUB, "$a + $b", a + b, listOf(a, b), "+")
        } else {
            val (aRange, bRange) = when (difficultyBand) {
                1 -> 35..220 to 17..199
                2 -> 120..750 to 55..699
                3 -> 300..1800 to 140..1699
                4 -> 500..3200 to 300..3200
                else -> 800..5500 to 500..5500
            }
            var a = random.nextInt(aRange)
            var b = random.nextInt(bRange)
            // Negative results only from band 4 (rating ≥ 2000) up.
            if (difficultyBand < 4 && b > a) {
                val tmp = a; a = b; b = tmp
            }
            question(AbilityPreset.ADDSUB, "$a - $b", a - b, listOf(a, b), "-")
        }
    }

    private fun multiplication(): AbilityQuestion {
        val (a, b) = when (difficultyBand) {
            1 -> if (random.nextBoolean()) {
                random.nextInt(3..12) to random.nextInt(4..15)
            } else {
                random.nextInt(13..29) to random.nextInt(3..9)
            }
            2 -> if (random.nextBoolean()) {
                random.nextInt(6..19) to random.nextInt(6..19)
            } else {
                random.nextInt(12..49) to random.nextInt(3..9)
            }
            3 -> if (random.nextBoolean()) {
                random.nextInt(12..39) to random.nextInt(11..29)
            } else {
                random.nextInt(25..99) to random.nextInt(6..12)
            }
            4 -> if (random.nextBoolean()) {
                random.nextInt(18..79) to random.nextInt(12..39)
            } else {
                random.nextInt(45..199) to random.nextInt(7..16)
            }
            else -> if (random.nextBoolean()) {
                random.nextInt(24..99) to random.nextInt(18..69)
            } else {
                random.nextInt(75..299) to random.nextInt(9..19)
            }
        }
        val (x, y) = if (random.nextBoolean()) a to b else b to a
        return question(AbilityPreset.MULT, "$x × $y", x * y, listOf(x, y), "×")
    }

    private fun division(): AbilityQuestion {
        val (divisorRange, quotientRange) = when (difficultyBand) {
            1 -> 3..12 to 4..15
            2 -> 4..19 to 6..25
            3 -> 6..29 to 9..45
            4 -> 9..49 to 14..75
            else -> 12..79 to 18..99
        }
        val divisor = random.nextInt(divisorRange)
        val quotient = random.nextInt(quotientRange)
        val dividend = divisor * quotient
        return question(
            AbilityPreset.DIV, "$dividend ÷ $divisor", quotient,
            listOf(dividend, divisor), "÷",
        )
    }

    /**
     * HCF/LCM by construction: a = g·x, b = g·y with x, y coprime and > 1,
     * so HCF(a, b) = g (> 1) and LCM(a, b) = g·x·y, and neither operand
     * divides the other. LCM answers are capped per band (rejection-sampled)
     * so the answer stays mental-arithmetic sized.
     */
    private fun hcfLcm(preset: AbilityPreset): AbilityQuestion {
        val (gRange, xRange) = if (preset == AbilityPreset.HCF) {
            when (difficultyBand) {
                1 -> 2..9 to 2..9
                2 -> 3..15 to 2..12
                3 -> 4..24 to 3..16
                4 -> 6..40 to 3..24
                else -> 8..60 to 4..32
            }
        } else {
            when (difficultyBand) {
                1 -> 2..6 to 2..7
                2 -> 2..9 to 2..9
                3 -> 3..14 to 3..12
                4 -> 4..20 to 3..16
                else -> 5..30 to 4..20
            }
        }
        val lcmCap = when (difficultyBand) {
            1 -> 240
            2 -> 600
            3 -> 1200
            4 -> 2400
            else -> 4000
        }
        repeat(MAX_CONSTRUCTION_ATTEMPTS) {
            val g = random.nextInt(gRange)
            val x = random.nextInt(xRange)
            val y = random.nextInt(xRange)
            if (x == y || gcd(x, y) != 1) return@repeat
            if (preset == AbilityPreset.LCM && g * x * y > lcmCap) return@repeat
            var a = g * x
            var b = g * y
            if (random.nextBoolean()) {
                val tmp = a; a = b; b = tmp
            }
            val answer = if (preset == AbilityPreset.HCF) g else g * x * y
            return question(preset, "${preset.name}($a, $b)", answer, listOf(a, b))
        }
        // Deterministic fallback (construction space is large; this is a
        // belt-and-braces path so generation can never fail).
        val (a, b, answer) = if (preset == AbilityPreset.HCF) {
            Triple(48, 36, 12)
        } else {
            Triple(12, 18, 36)
        }
        return question(preset, "${preset.name}($a, $b)", answer, listOf(a, b))
    }

    private fun root(): AbilityQuestion {
        // ~20% cube roots, the rest square roots; radicand is a perfect
        // power by construction.
        return if (random.nextInt(5) == 0) {
            val rootRange = when (difficultyBand) {
                1 -> 2..6
                2 -> 3..9
                3 -> 4..12
                4 -> 5..16
                else -> 6..20
            }
            val r = random.nextInt(rootRange)
            val radicand = r * r * r
            question(AbilityPreset.ROOT, "∛$radicand", r, listOf(radicand, 3))
        } else {
            val rootRange = when (difficultyBand) {
                1 -> 4..25
                2 -> 6..35
                3 -> 9..50
                4 -> 12..75
                else -> 15..99
            }
            val r = random.nextInt(rootRange)
            val radicand = r * r
            question(AbilityPreset.ROOT, "√$radicand", r, listOf(radicand, 2))
        }
    }

    private fun exponent(): AbilityQuestion {
        val (base, exp) = when (difficultyBand) {
            1 -> if (random.nextBoolean()) {
                random.nextInt(3..15) to 2
            } else {
                random.nextInt(2..6) to 3
            }
            2 -> when (random.nextInt(3)) {
                0 -> random.nextInt(6..25) to 2
                1 -> random.nextInt(3..9) to 3
                else -> random.nextInt(2..4) to 4
            }
            3 -> when (random.nextInt(4)) {
                0 -> random.nextInt(9..40) to 2
                1 -> random.nextInt(4..12) to 3
                2 -> random.nextInt(2..6) to 4
                else -> random.nextInt(2..3) to 5
            }
            4 -> when (random.nextInt(3)) {
                0 -> random.nextInt(12..60) to 2
                1 -> random.nextInt(5..16) to 3
                else -> random.nextInt(3..8) to 4
            }
            else -> when (random.nextInt(3)) {
                0 -> random.nextInt(15..85) to 2
                1 -> random.nextInt(6..20) to 3
                else -> random.nextInt(3..10) to 4
            }
        }
        var answer = 1
        repeat(exp) { answer *= base }
        return question(
            AbilityPreset.EXPO, "$base${superscript(exp)}", answer,
            listOf(base, exp),
        )
    }

    private fun sumOfSquares(): AbilityQuestion {
        val range = when (difficultyBand) {
            1 -> 3..12
            2 -> 5..18
            3 -> 7..25
            4 -> 9..35
            else -> 12..49
        }
        var a = random.nextInt(range)
        var b = random.nextInt(range)
        if (a == b) b = if (b < range.last) b + 1 else b - 1
        if (random.nextBoolean()) {
            val tmp = a; a = b; b = tmp
        }
        return question(
            AbilityPreset.SOS, "$a² + $b²", a * a + b * b, listOf(a, b),
        )
    }

    /**
     * Largest prime factor (see [AbilityPreset.PF] decision). Rejection-
     * sampled: n composite with largest prime factor ≤ n/4, so the answer
     * is a genuine factorisation result, not n itself or n/2.
     */
    private fun primeFactor(): AbilityQuestion {
        val range = when (difficultyBand) {
            1 -> 24..120
            2 -> 60..300
            3 -> 120..600
            4 -> 240..1200
            else -> 360..2400
        }
        repeat(MAX_CONSTRUCTION_ATTEMPTS) {
            val n = random.nextInt(range)
            val largest = largestPrimeFactor(n)
            if (largest * 4 <= n) {
                return question(
                    AbilityPreset.PF, "Largest prime factor of $n", largest,
                    listOf(n),
                )
            }
        }
        return question(
            AbilityPreset.PF, "Largest prime factor of 84", 7, listOf(84),
        )
    }

    private fun modulo(): AbilityQuestion {
        val (divisorRange, quotientRange) = when (difficultyBand) {
            1 -> 3..9 to 3..12
            2 -> 4..15 to 4..20
            3 -> 6..24 to 5..30
            4 -> 9..39 to 6..45
            else -> 12..59 to 8..60
        }
        val divisor = random.nextInt(divisorRange)
        val quotient = random.nextInt(quotientRange)
        // Non-zero remainder by construction.
        val remainder = random.nextInt(1 until divisor)
        val a = quotient * divisor + remainder
        return question(
            AbilityPreset.MOD, "$a mod $divisor", remainder, listOf(a, divisor),
        )
    }

    private fun question(
        preset: AbilityPreset,
        text: String,
        answer: Int,
        operands: List<Int>,
        operator: String = "",
    ): AbilityQuestion = AbilityQuestion(
        text = text,
        answer = answer,
        preset = preset,
        parMs = AbilityPar.parMsFor(contentRating, preset),
        difficulty = difficultyBand,
        operands = operands,
        operator = operator,
    )

    private fun dedupKey(question: AbilityQuestion): String {
        val commutative = when (question.preset) {
            AbilityPreset.MULT, AbilityPreset.HCF, AbilityPreset.LCM,
            AbilityPreset.SOS -> true
            AbilityPreset.ADDSUB -> question.operator == "+"
            else -> false
        }
        return if (commutative) {
            "${question.preset}:${question.operands.sorted().joinToString(",")}"
        } else {
            "${question.preset}:${question.text}"
        }
    }

    companion object {
        private const val MAX_DEDUP_ATTEMPTS = 80
        private const val MAX_CONSTRUCTION_ATTEMPTS = 100

        /** Weak-preset auto-mix multiplier (row 6: 2.0 → 1.25). */
        const val WEAK_PRESET_MULTIPLIER = 1.25

        /** First band whose auto mix includes PF / SOS / LCM (row 6). */
        const val ADVANCED_PRESET_MIN_BAND = 3

        /** Presets gated out of the auto mix below [ADVANCED_PRESET_MIN_BAND]. */
        val ADVANCED_PRESETS: Set<AbilityPreset> = setOf(
            AbilityPreset.PF, AbilityPreset.SOS, AbilityPreset.LCM,
        )

        /**
         * Auto-mix weights at [band]: base weights, advanced presets
         * zeroed below band 3 (row 6), weak presets scaled by
         * [WEAK_PRESET_MULTIPLIER]. Zero-weight presets are omitted.
         */
        fun autoMixWeights(
            band: Int,
            weakPresets: Set<AbilityPreset>,
        ): Map<AbilityPreset, Double> {
            val baseWeights = listOf(
                AbilityPreset.ADDSUB to 14.0,
                AbilityPreset.MULT to 14.0,
                AbilityPreset.DIV to 12.0,
                AbilityPreset.HCF to 10.0,
                AbilityPreset.LCM to 10.0,
                AbilityPreset.ROOT to 10.0,
                AbilityPreset.EXPO to 8.0,
                AbilityPreset.SOS to 8.0,
                AbilityPreset.PF to 7.0,
                AbilityPreset.MOD to 7.0,
            )
            return baseWeights.mapNotNull { (preset, weight) ->
                if (band < ADVANCED_PRESET_MIN_BAND && preset in ADVANCED_PRESETS) {
                    null
                } else {
                    preset to if (preset in weakPresets) {
                        weight * WEAK_PRESET_MULTIPLIER
                    } else {
                        weight
                    }
                }
            }.toMap()
        }

        /** Greatest common divisor (Euclid); both inputs positive here. */
        fun gcd(a: Int, b: Int): Int {
            var x = a
            var y = b
            while (y != 0) {
                val t = x % y
                x = y
                y = t
            }
            return x
        }

        /** Largest prime factor of [n] (n ≥ 2); returns n itself if prime. */
        fun largestPrimeFactor(n: Int): Int {
            var remaining = n
            var largest = 1
            var p = 2
            while (p * p <= remaining) {
                while (remaining % p == 0) {
                    largest = p
                    remaining /= p
                }
                p++
            }
            if (remaining > 1) largest = remaining
            return largest
        }

        private fun superscript(exp: Int): String = when (exp) {
            2 -> "²"
            3 -> "³"
            4 -> "⁴"
            5 -> "⁵"
            else -> "^$exp"
        }
    }
}

/** One answered Ability question. [givenAnswer] null = no answer. */
data class AbilityAnswerRecord(
    val question: AbilityQuestion,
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

/** Final (or in-progress) Ability session totals. */
data class AbilityResult(
    val score: Int,
    val attempted: Int,
    val correct: Int,
    val bestCombo: Int,
    val durationMs: Long,
) {
    val accuracy: Double get() = if (attempted == 0) 0.0 else correct.toDouble() / attempted
}

/**
 * A 90-second Ability bout (plan §4.2), API mirroring `SprintSession`:
 * the clock is injected (all `atMs` are ms since bout start on the session
 * clock, never wall time), wrong answers never lock input, and scoring is
 * base [BlitzScoring.ABILITY_BASE_POINTS] × Sprint's speed/combo curves
 * via [BlitzScoring]. [submit] returns Sprint's [Verdict] type so the
 * gameplay shell can handle both games identically.
 */
class AbilitySession(
    val rating: Int,
    seed: Long,
    val durationMs: Long = DEFAULT_DURATION_MS,
    weakPresets: Set<AbilityPreset> = emptySet(),
    val difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
) {
    private val generator = AbilityGenerator(rating, seed, weakPresets, difficulty)

    /** Content rating after [difficulty] (see [AbilityGenerator.contentRating]). */
    val contentRating: Int get() = generator.contentRating
    private val records = mutableListOf<AbilityAnswerRecord>()
    private var questionShownAtMs: Long = 0L
    private var currentAnswered: Boolean = false

    var currentQuestion: AbilityQuestion = generator.next()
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
    val answers: List<AbilityAnswerRecord> get() = records.toList()

    val correctCount: Int get() = records.count { it.correct }
    val attemptedCount: Int get() = records.size

    fun remainingMs(atMs: Long): Long = (durationMs - atMs).coerceAtLeast(0L)

    fun isExpired(atMs: Long): Boolean = atMs >= durationMs

    /**
     * Submit [answer] at session time [atMs]. Answers at exactly
     * [durationMs] count; later answers are rejected
     * ([Verdict.accepted] false) and finish the session.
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
        val points = BlitzScoring.pointsFor(
            BlitzScoring.ABILITY_BASE_POINTS, correct, solveMs,
            question.parMs, combo,
        )
        score += points
        val solveClass = Analysis.classify(correct, solveMs, question.parMs)
        records.add(
            AbilityAnswerRecord(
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
     * [SolveClass.FREEZE]; default false, mirroring Sprint. Idempotent.
     */
    fun finish(atMs: Long, recordUnanswered: Boolean = false) {
        if (isFinished) return
        isFinished = true
        if (recordUnanswered && !currentAnswered) {
            val question = currentQuestion
            val solveMs = (atMs - questionShownAtMs).coerceAtLeast(0L)
            records.add(
                AbilityAnswerRecord(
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

    fun result(): AbilityResult = AbilityResult(
        score = score,
        attempted = attemptedCount,
        correct = correctCount,
        bestCombo = bestCombo,
        durationMs = durationMs,
    )

    companion object {
        const val DEFAULT_DURATION_MS = 90_000L
    }
}
