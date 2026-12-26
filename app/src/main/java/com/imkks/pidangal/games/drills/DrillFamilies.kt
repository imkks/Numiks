package com.imkks.pidangal.games.drills

import com.imkks.pidangal.games.sprint.Preset
import com.imkks.pidangal.games.sprint.Question
import com.imkks.pidangal.games.sprint.SprintGenerator
import kotlin.math.abs
import kotlin.random.Random
import kotlin.random.nextInt

/**
 * Akhada Drills families + question generator (plan §4.5).
 *
 * Each family generates integer-answer questions at difficulty 1..5.
 * [DrillQuestion.operands] + [DrillQuestion.kind] are the structured form
 * of the text (same contract as Sprint's `Question`), so tests and
 * analysis can recompute every answer independently. Estimation questions
 * carry a [DrillQuestion.tolerance]: any answer within ±tolerance of the
 * rounded estimate counts as correct.
 *
 * BODMAS and mixed Arithmetic reuse [SprintGenerator] presets (imported,
 * not reimplemented); the other families are drill-specific shapes Sprint
 * does not serve (tables, powers, HCF/LCM, percentages, fractions…).
 * Drills never move rating (plan §4.5) — they feed practice stats and the
 * weak-family recommendation in [DrillInsights].
 */
enum class DrillFamily(val displayName: String, val description: String) {
    TABLES("Tables", "Multiplication tables, fast recall"),
    SQUARES("Squares", "Square numbers up to 50²"),
    CUBES("Cubes", "Cube numbers and cube roots"),
    ROOTS("Roots", "Square roots of perfect squares"),
    HCF_LCM("HCF & LCM", "Highest common factor, lowest common multiple"),
    PERCENTAGES("Percentages", "Percent of a number, percent change"),
    FRACTIONS("Fractions", "Fraction of a number, adding fractions"),
    BODMAS("BODMAS", "Two-step order-of-operations expressions"),
    ESTIMATION("Estimation", "Round first, then compute"),
    MODULO("Remainders", "Remainder and divisibility sense"),
    ARITHMETIC("Arithmetic Mix", "Add, subtract, multiply, divide — Sprint mix"),
}

/**
 * One drill question. [kind] names the shape inside the family (e.g.
 * `"hcf"`, `"lcm"`, `"percent-of"`, `"fraction-of"`, `"estimate-mult"`);
 * [operands] are the numbers the answer is computed from, in text order.
 * [parMs] is the pace target used for solve-class analysis.
 */
data class DrillQuestion(
    val family: DrillFamily,
    val kind: String,
    val text: String,
    val answer: Int,
    val difficulty: Int,
    val parMs: Long,
    val operands: List<Int>,
    val tolerance: Int = 0,
) {
    /** True when [given] is the answer (within [tolerance] for estimation). */
    fun isCorrect(given: Int): Boolean = abs(given - answer) <= tolerance
}

/** Static per-family configuration for the practice UI. */
data class DrillFamilyConfig(
    val family: DrillFamily,
    /** Pace target at difficulty 1; scaled up as difficulty rises. */
    val baseParMs: Long,
    val minDifficulty: Int = 1,
    val maxDifficulty: Int = 5,
)

object DrillCatalog {
    val configs: List<DrillFamilyConfig> = listOf(
        DrillFamilyConfig(DrillFamily.TABLES, baseParMs = 2_500),
        DrillFamilyConfig(DrillFamily.SQUARES, baseParMs = 3_000),
        DrillFamilyConfig(DrillFamily.CUBES, baseParMs = 3_500),
        DrillFamilyConfig(DrillFamily.ROOTS, baseParMs = 3_000),
        DrillFamilyConfig(DrillFamily.HCF_LCM, baseParMs = 6_000),
        DrillFamilyConfig(DrillFamily.PERCENTAGES, baseParMs = 5_000),
        DrillFamilyConfig(DrillFamily.FRACTIONS, baseParMs = 5_000),
        DrillFamilyConfig(DrillFamily.BODMAS, baseParMs = 5_000),
        DrillFamilyConfig(DrillFamily.ESTIMATION, baseParMs = 5_000),
        DrillFamilyConfig(DrillFamily.MODULO, baseParMs = 4_000),
        DrillFamilyConfig(DrillFamily.ARITHMETIC, baseParMs = 3_000),
    )

    fun configFor(family: DrillFamily): DrillFamilyConfig =
        configs.first { it.family == family }

    /**
     * Par time for [family] at [difficulty]: harder questions get a little
     * more time than the family's base, not less — difficulty already makes
     * the work bigger; par tracks expected solve time, not pressure.
     * +15% per difficulty step above 1, rounded to 50 ms.
     */
    fun parMsFor(family: DrillFamily, difficulty: Int): Long {
        val base = configFor(family).baseParMs
        val scaled = base * (1.0 + 0.15 * (difficulty.coerceIn(1, 5) - 1))
        return (scaled / 50.0).toLong().coerceAtLeast(1) * 50L
    }

    /** Sprint rating whose difficulty band matches drill [difficulty] 1..5. */
    fun ratingForDifficulty(difficulty: Int): Int = when (difficulty.coerceIn(1, 5)) {
        1 -> 1000
        2 -> 1400
        3 -> 1800
        4 -> 2200
        else -> 2600
    }
}

/**
 * Seeded drill question generator for one [family] at one [difficulty]
 * (1..5, coerced). Deterministic for a given (family, difficulty, seed);
 * no question text repeats within one generator instance (one session),
 * mirroring [SprintGenerator]'s contract.
 */
class DrillGenerator(
    val family: DrillFamily,
    difficulty: Int,
    seed: Long,
) {
    val difficulty: Int = difficulty.coerceIn(1, 5)

    private val random = Random(seed)
    private val seen = HashSet<String>()

    // Sprint-backed families draw from a SprintGenerator on the same seed
    // stream family/difficulty, so drills and Sprint agree on shapes.
    private val sprint: SprintGenerator? = when (family) {
        DrillFamily.BODMAS, DrillFamily.ARITHMETIC ->
            SprintGenerator(DrillCatalog.ratingForDifficulty(this.difficulty), seed)
        else -> null
    }

    var generatedCount: Int = 0
        private set

    fun next(): DrillQuestion {
        repeat(MAX_DEDUP_ATTEMPTS) {
            val question = generate()
            if (seen.add(question.text)) {
                generatedCount++
                return question
            }
        }
        val question = generate()
        seen.add(question.text)
        generatedCount++
        return question
    }

    private fun generate(): DrillQuestion = when (family) {
        DrillFamily.TABLES -> tables()
        DrillFamily.SQUARES -> squares()
        DrillFamily.CUBES -> cubes()
        DrillFamily.ROOTS -> roots()
        DrillFamily.HCF_LCM -> hcfLcm()
        DrillFamily.PERCENTAGES -> percentages()
        DrillFamily.FRACTIONS -> fractions()
        DrillFamily.BODMAS -> fromSprint(sprint!!.next(Preset.MIXED), kind = "bodmas")
        DrillFamily.ESTIMATION -> estimation()
        DrillFamily.MODULO -> modulo()
        DrillFamily.ARITHMETIC -> {
            val q = sprint!!.next()
            fromSprint(q, kind = q.preset.name.lowercase())
        }
    }

    private fun question(
        kind: String,
        text: String,
        answer: Int,
        operands: List<Int>,
        tolerance: Int = 0,
    ): DrillQuestion = DrillQuestion(
        family = family,
        kind = kind,
        text = text,
        answer = answer,
        difficulty = difficulty,
        parMs = DrillCatalog.parMsFor(family, difficulty),
        operands = operands,
        tolerance = tolerance,
    )

    private fun fromSprint(q: Question, kind: String): DrillQuestion =
        question(kind = kind, text = q.text, answer = q.answer, operands = q.operands)

    // ---- Families ---------------------------------------------------------

    /** a × b with a a table base; ranges grow with difficulty. */
    private fun tables(): DrillQuestion {
        val (aRange, bRange) = when (difficulty) {
            1 -> 2..9 to 2..9
            2 -> 3..12 to 3..12
            3 -> 6..16 to 4..15
            4 -> 11..25 to 6..19
            else -> 12..49 to 11..29
        }
        val a = random.nextInt(aRange)
        val b = random.nextInt(bRange)
        val (x, y) = if (random.nextBoolean()) a to b else b to a
        return question("table", "$x × $y", x * y, listOf(x, y))
    }

    private fun squares(): DrillQuestion {
        val range = when (difficulty) {
            1 -> 3..12
            2 -> 6..20
            3 -> 11..30
            4 -> 16..40
            else -> 21..50
        }
        val n = random.nextInt(range)
        return question("square", "$n²", n * n, listOf(n))
    }

    private fun cubes(): DrillQuestion {
        val range = when (difficulty) {
            1 -> 2..6
            2 -> 3..9
            3 -> 4..12
            4 -> 6..15
            else -> 8..20
        }
        val n = random.nextInt(range)
        // Higher difficulties sometimes ask the inverse (cube root).
        return if (difficulty >= 3 && random.nextBoolean()) {
            question("cube-root", "∛${n * n * n}", n, listOf(n * n * n))
        } else {
            question("cube", "$n³", n * n * n, listOf(n))
        }
    }

    private fun roots(): DrillQuestion {
        val range = when (difficulty) {
            1 -> 3..12
            2 -> 6..20
            3 -> 11..30
            4 -> 16..40
            else -> 21..50
        }
        val n = random.nextInt(range)
        return question("sqrt", "√${n * n}", n, listOf(n * n))
    }

    /**
     * HCF or LCM of two numbers built from a shared factor so the answer is
     * never trivially 1 (HCF) or the product of two primes (LCM) at low
     * difficulty; operands are the two numbers shown.
     */
    private fun hcfLcm(): DrillQuestion {
        val sharedRange = when (difficulty) {
            1 -> 2..6
            2 -> 2..9
            3 -> 3..12
            4 -> 4..16
            else -> 6..25
        }
        val partRange = when (difficulty) {
            1 -> 2..6
            2 -> 2..9
            3 -> 3..12
            4 -> 4..15
            else -> 5..19
        }
        val shared = random.nextInt(sharedRange)
        var p = random.nextInt(partRange)
        var q = random.nextInt(partRange)
        if (p == q) q += 1
        // Keep the co-parts coprime so HCF == shared and LCM == shared*p*q.
        while (gcd(p, q) > 1) q += 1
        val a = shared * p
        val b = shared * q
        val (x, y) = if (random.nextBoolean()) a to b else b to a
        return if (random.nextBoolean()) {
            question("hcf", "HCF of $x and $y", gcd(x, y), listOf(x, y))
        } else {
            question("lcm", "LCM of $x and $y", lcm(x, y), listOf(x, y))
        }
    }

    private fun percentages(): DrillQuestion {
        return when (random.nextInt(3)) {
            0 -> {
                // p% of N, exact integer by construction.
                val percents = when (difficulty) {
                    1 -> listOf(10, 20, 25, 50)
                    2 -> listOf(5, 10, 15, 20, 25, 30, 40, 50, 75)
                    3 -> listOf(12, 15, 18, 24, 35, 45, 60, 80)
                    4 -> listOf(16, 28, 36, 44, 55, 65, 72, 85)
                    else -> listOf(17, 23, 37, 48, 56, 68, 84, 96)
                }
                val p = percents[random.nextInt(percents.size)]
                // N multiple of 100/gcd(p,100) keeps p% of N integral.
                val step = 100 / gcd(p, 100)
                val n = step * random.nextInt(2..(6 + 4 * difficulty))
                question("percent-of", "$p% of $n", p * n / 100, listOf(p, n))
            }
            1 -> {
                // What percent is part of whole? Integral by construction.
                val percents = when (difficulty) {
                    1 -> listOf(10, 20, 25, 50)
                    2 -> listOf(5, 10, 15, 20, 25, 30, 40, 50, 75)
                    3 -> listOf(12, 15, 18, 24, 35, 45, 60, 80)
                    4 -> listOf(16, 28, 36, 44, 55, 65, 72, 85)
                    else -> listOf(17, 23, 37, 48, 56, 68, 84, 96)
                }
                val p = percents[random.nextInt(percents.size)]
                val step = 100 / gcd(p, 100)
                val whole = step * random.nextInt(2..(5 + 3 * difficulty))
                val part = p * whole / 100
                question(
                    "percent-is",
                    "$part is what % of $whole?",
                    p,
                    listOf(part, whole),
                )
            }
            else -> {
                // Increase/decrease N by p%, integral result.
                val percents = when (difficulty) {
                    1 -> listOf(10, 20, 50)
                    2 -> listOf(5, 10, 20, 25, 30)
                    3 -> listOf(12, 15, 24, 35, 40)
                    4 -> listOf(16, 28, 36, 45, 60)
                    else -> listOf(17, 23, 37, 48, 65)
                }
                val p = percents[random.nextInt(percents.size)]
                val step = 100 / gcd(p, 100)
                val n = step * random.nextInt(2..(6 + 4 * difficulty))
                val delta = p * n / 100
                if (random.nextBoolean()) {
                    question("percent-increase", "$n increased by $p%", n + delta, listOf(n, p))
                } else {
                    question("percent-decrease", "$n decreased by $p%", n - delta, listOf(n, p))
                }
            }
        }
    }

    private fun fractions(): DrillQuestion {
        return when (random.nextInt(3)) {
            0 -> {
                // a/b of N, integral by construction (N multiple of b).
                val denRange = when (difficulty) {
                    1 -> 2..5
                    2 -> 3..8
                    3 -> 4..12
                    4 -> 6..16
                    else -> 7..20
                }
                val den = random.nextInt(denRange)
                val num = random.nextInt(1 until den)
                val n = den * random.nextInt(2..(6 + 4 * difficulty))
                question("fraction-of", "$num/$den of $n", num * n / den, listOf(num, den, n))
            }
            1 -> {
                // a/d + b/d = ?/d — answer is the missing numerator.
                val denRange = when (difficulty) {
                    1 -> 3..6
                    2 -> 4..9
                    3 -> 5..12
                    4 -> 7..16
                    else -> 9..20
                }
                val den = random.nextInt(denRange)
                val a = random.nextInt(1 until den)
                val b = random.nextInt(1 until den)
                val subtract = difficulty >= 3 && random.nextBoolean()
                if (subtract) {
                    val (x, y) = if (a >= b) a to b else b to a
                    question(
                        "fraction-sub",
                        "$x/$den − $y/$den = ?/$den",
                        x - y,
                        listOf(x, y, den),
                    )
                } else {
                    question(
                        "fraction-add",
                        "$a/$den + $b/$den = ?/$den",
                        a + b,
                        listOf(a, b, den),
                    )
                }
            }
            else -> {
                // Simplify a/b: answer is the reduced numerator, text says so.
                val denRange = when (difficulty) {
                    1 -> 2..6
                    2 -> 3..9
                    3 -> 4..12
                    4 -> 5..16
                    else -> 6..20
                }
                val den = random.nextInt(denRange)
                val num = random.nextInt(1 until den)
                if (gcd(num, den) > 1) return fractions()
                val factor = random.nextInt(2..(3 + difficulty))
                val bigNum = num * factor
                val bigDen = den * factor
                question(
                    "fraction-simplify-num",
                    "Simplify $bigNum/$bigDen — numerator?",
                    num,
                    listOf(bigNum, bigDen),
                )
            }
        }
    }

    /**
     * Estimation: round both operands to the nearest ten (hundred at high
     * difficulty), then multiply/add. The stored answer is the rounded
     * estimate; tolerance is 10% of it so honest estimates pass.
     */
    private fun estimation(): DrillQuestion {
        val roundTo = if (difficulty >= 4) 100 else 10
        val range = when (difficulty) {
            1 -> 12..89
            2 -> 23..189
            3 -> 47..389
            4 -> 120..890
            else -> 230..1890
        }
        val a = random.nextInt(range)
        val b = random.nextInt(range)
        val ra = roundToNearest(a, roundTo)
        val rb = roundToNearest(b, roundTo)
        val multiply = random.nextBoolean()
        val estimate = if (multiply) ra * rb else ra + rb
        val tolerance = (abs(estimate) / 10).coerceAtLeast(roundTo)
        return if (multiply) {
            question(
                "estimate-mult",
                "Estimate $a × $b (round to nearest $roundTo)",
                estimate,
                listOf(a, b, roundTo),
                tolerance = tolerance,
            )
        } else {
            question(
                "estimate-add",
                "Estimate $a + $b (round to nearest $roundTo)",
                estimate,
                listOf(a, b, roundTo),
                tolerance = tolerance,
            )
        }
    }

    private fun modulo(): DrillQuestion {
        val divisorRange = when (difficulty) {
            1 -> 2..6
            2 -> 3..9
            3 -> 4..12
            4 -> 6..16
            else -> 7..25
        }
        val quotientRange = when (difficulty) {
            1 -> 3..12
            2 -> 5..20
            3 -> 7..35
            4 -> 9..60
            else -> 12..99
        }
        val divisor = random.nextInt(divisorRange)
        val quotient = random.nextInt(quotientRange)
        val remainder = random.nextInt(0 until divisor)
        val n = divisor * quotient + remainder
        return question(
            "remainder",
            "Remainder when $n is divided by $divisor?",
            remainder,
            listOf(n, divisor),
        )
    }

    companion object {
        private const val MAX_DEDUP_ATTEMPTS = 50

        fun gcd(a: Int, b: Int): Int {
            var x = abs(a)
            var y = abs(b)
            while (y != 0) {
                val t = x % y
                x = y
                y = t
            }
            return x
        }

        fun lcm(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else abs(a / gcd(a, b) * b)

        /** Round half up to the nearest [step] (step > 0). */
        fun roundToNearest(value: Int, step: Int): Int {
            require(step > 0) { "step must be positive, was $step" }
            return ((value + step / 2) / step) * step
        }
    }
}
