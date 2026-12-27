package com.imkks.pidangal.games.drills

import com.imkks.pidangal.domain.SolveClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DrillsTest {

    /** Independently recompute the answer from kind + operands. */
    private fun recompute(q: DrillQuestion): Int {
        val o = q.operands
        return when (q.kind) {
            "table" -> o[0] * o[1]
            "square" -> o[0] * o[0]
            "cube" -> o[0] * o[0] * o[0]
            "cube-root" -> {
                var n = 1
                while (n * n * n < o[0]) n++
                assertEquals(o[0], n * n * n)
                n
            }
            "sqrt" -> {
                var n = 1
                while (n * n < o[0]) n++
                assertEquals(o[0], n * n)
                n
            }
            "hcf" -> DrillGenerator.gcd(o[0], o[1])
            "lcm" -> DrillGenerator.lcm(o[0], o[1])
            "percent-of" -> {
                assertEquals(0, o[0] * o[1] % 100)
                o[0] * o[1] / 100
            }
            "percent-is" -> {
                assertEquals(0, o[0] * 100 % o[1])
                o[0] * 100 / o[1]
            }
            "percent-increase" -> o[0] + o[1] * o[0] / 100
            "percent-decrease" -> o[0] - o[1] * o[0] / 100
            "fraction-of" -> {
                assertEquals(0, o[0] * o[2] % o[1])
                o[0] * o[2] / o[1]
            }
            "fraction-add" -> o[0] + o[1]
            "fraction-sub" -> o[0] - o[1]
            "fraction-simplify-num" -> {
                val g = DrillGenerator.gcd(o[0], o[1])
                assertTrue("not simplifiable: ${q.text}", g > 1)
                o[0] / g
            }
            "estimate-mult" ->
                DrillGenerator.roundToNearest(o[0], o[2]) *
                    DrillGenerator.roundToNearest(o[1], o[2])
            "estimate-add" ->
                DrillGenerator.roundToNearest(o[0], o[2]) +
                    DrillGenerator.roundToNearest(o[1], o[2])
            "remainder" -> o[0] % o[1]
            // Sprint-backed kinds: operands are the expression; evaluate
            // BODMAS from the text operators.
            "bodmas", "add", "sub", "mult", "div", "mixed" -> evaluateExpression(q)
            else -> throw AssertionError("unknown kind ${q.kind} for ${q.text}")
        }
    }

    private fun evaluateExpression(q: DrillQuestion): Int {
        val ops = q.text.split(" ").filter { it in listOf("+", "-", "×", "÷") }
        assertEquals(q.operands.size - 1, ops.size)
        val values = q.operands.toMutableList()
        val operators = ops.toMutableList()
        var i = 0
        while (i < operators.size) {
            when (operators[i]) {
                "×" -> {
                    values[i] = values[i] * values[i + 1]
                    values.removeAt(i + 1); operators.removeAt(i)
                }
                "÷" -> {
                    assertEquals(0, values[i] % values[i + 1])
                    values[i] = values[i] / values[i + 1]
                    values.removeAt(i + 1); operators.removeAt(i)
                }
                else -> i++
            }
        }
        var result = values[0]
        for (j in operators.indices) {
            result = if (operators[j] == "+") result + values[j + 1] else result - values[j + 1]
        }
        return result
    }

    @Test
    fun `every family generates valid questions at every difficulty`() {
        for (family in DrillFamily.entries) {
            for (difficulty in 1..5) {
                for (seed in 1L..25L) {
                    val generator = DrillGenerator(family, difficulty, seed)
                    val texts = mutableSetOf<String>()
                    repeat(12) {
                        val q = generator.next()
                        assertEquals(family, q.family)
                        assertEquals(difficulty, q.difficulty)
                        assertTrue(q.text.isNotBlank())
                        assertTrue(q.parMs > 0)
                        assertEquals(
                            "answer mismatch: ${q.text} (${q.kind}) d$difficulty seed $seed",
                            recompute(q), q.answer,
                        )
                        // Small-space families (cubes d1 has 5 questions)
                        // must repeat in a long session; large-space
                        // families must not repeat at all.
                        val largeSpace = family !in setOf(
                            DrillFamily.SQUARES, DrillFamily.CUBES, DrillFamily.ROOTS,
                        )
                        if (largeSpace) {
                            assertTrue("repeat in session: ${q.text}", texts.add(q.text))
                        } else {
                            texts.add(q.text)
                        }
                        if (family == DrillFamily.ESTIMATION) {
                            assertTrue(q.tolerance > 0)
                            assertTrue(q.isCorrect(q.answer + q.tolerance))
                            assertFalse(q.isCorrect(q.answer + q.tolerance + 1))
                        } else {
                            assertEquals(0, q.tolerance)
                            assertTrue(q.isCorrect(q.answer))
                            assertFalse(q.isCorrect(q.answer + 1))
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `generator is deterministic per seed and difficulty coerces`() {
        val a = DrillGenerator(DrillFamily.HCF_LCM, 3, 42L)
        val b = DrillGenerator(DrillFamily.HCF_LCM, 3, 42L)
        assertEquals((1..15).map { a.next().text }, (1..15).map { b.next().text })
        assertEquals(1, DrillGenerator(DrillFamily.TABLES, 0, 1L).difficulty)
        assertEquals(5, DrillGenerator(DrillFamily.TABLES, 99, 1L).difficulty)
    }

    @Test
    fun `difficulty actually scales operand size`() {
        fun maxOperand(family: DrillFamily, difficulty: Int): Int {
            val generator = DrillGenerator(family, difficulty, 7L)
            return (1..200).maxOf { generator.next().operands.max() }
        }
        assertTrue(maxOperand(DrillFamily.SQUARES, 5) > maxOperand(DrillFamily.SQUARES, 1))
        assertTrue(maxOperand(DrillFamily.TABLES, 5) > maxOperand(DrillFamily.TABLES, 1))
        assertTrue(maxOperand(DrillFamily.HCF_LCM, 5) > maxOperand(DrillFamily.HCF_LCM, 1))
    }

    @Test
    fun `default drill set is a 10 question warm-up at difficulty 1`() {
        // Row 21: short default set, gentlest difficulty.
        assertEquals(10, DrillConfig.DEFAULT_QUESTION_COUNT)
        val config = DrillConfig(DrillFamily.TABLES)
        assertEquals(1, config.difficulty)
        assertEquals(DrillMode.Count(10), config.mode)
    }

    @Test
    fun `count session finishes after N answers with honest summary`() {
        val session = DrillSession(
            DrillConfig(
                family = DrillFamily.TABLES,
                difficulty = 2,
                mode = DrillMode.Count(5),
                seed = 11L,
            )
        )
        var atMs = 0L
        // Pattern: correct, correct, wrong, correct, correct.
        val pattern = listOf(true, true, false, true, true)
        for ((i, wantCorrect) in pattern.withIndex()) {
            atMs += 1_000L
            val answer = if (wantCorrect) {
                session.currentQuestion.answer
            } else {
                session.currentQuestion.answer + 1
            }
            val verdict = session.submit(answer, atMs)
            assertTrue(verdict.accepted)
            assertEquals(wantCorrect, verdict.correct)
            assertEquals(i == pattern.lastIndex, verdict.finished)
        }
        assertTrue(session.isFinished)
        assertEquals(0, session.questionsRemaining)
        val summary = session.summary()
        assertEquals(5, summary.attempted)
        assertEquals(4, summary.correct)
        assertEquals(0.8, summary.accuracy, 0.0001)
        assertEquals(2, summary.bestStreak)
        assertEquals(1_000.0, summary.avgMs, 0.0001)
        assertEquals(5, summary.classCounts.values.sum())
        // Late answers are rejected, nothing recorded.
        val late = session.submit(0, atMs + 1_000L)
        assertFalse(late.accepted)
        assertEquals(5, session.attemptedCount)
    }

    @Test
    fun `timed session rejects answers past the buzzer`() {
        val session = DrillSession(
            DrillConfig(
                family = DrillFamily.SQUARES,
                difficulty = 1,
                mode = DrillMode.Timed(10_000L),
                seed = 3L,
            )
        )
        assertEquals(10_000L, session.remainingMs(0L))
        assertNull(session.questionsRemaining)
        val first = session.submit(session.currentQuestion.answer, 4_000L)
        assertTrue(first.accepted)
        assertFalse(first.finished)
        // Exactly at the buzzer counts and finishes.
        val atBuzzer = session.submit(session.currentQuestion.answer, 10_000L)
        assertTrue(atBuzzer.accepted)
        assertTrue(atBuzzer.finished)
        assertEquals(2, session.attemptedCount)

        val session2 = DrillSession(
            DrillConfig(
                family = DrillFamily.SQUARES,
                difficulty = 1,
                mode = DrillMode.Timed(10_000L),
                seed = 3L,
            )
        )
        val late = session2.submit(session2.currentQuestion.answer, 10_001L)
        assertFalse(late.accepted)
        assertTrue(late.finished)
        assertEquals(0, session2.attemptedCount)
        assertEquals(SolveClass.FREEZE, late.solveClass)
    }

    @Test
    fun `estimation session accepts within-tolerance answers`() {
        val session = DrillSession(
            DrillConfig(
                family = DrillFamily.ESTIMATION,
                difficulty = 3,
                mode = DrillMode.Count(3),
                seed = 5L,
            )
        )
        var atMs = 0L
        repeat(3) {
            atMs += 2_000L
            val q = session.currentQuestion
            val verdict = session.submit(q.answer + q.tolerance, atMs)
            assertTrue("within tolerance should pass: ${q.text}", verdict.correct)
        }
        assertEquals(1.0, session.summary().accuracy, 0.0001)
    }

    @Test
    fun `finish with unanswered records a freeze exactly once`() {
        val session = DrillSession(
            DrillConfig(DrillFamily.ROOTS, 1, DrillMode.Count(20), seed = 1L)
        )
        session.submit(session.currentQuestion.answer, 1_000L)
        session.finish(atMs = 3_000L, recordUnanswered = true)
        session.finish(atMs = 4_000L, recordUnanswered = true) // idempotent
        assertEquals(2, session.attemptedCount)
        val last = session.answers.last()
        assertNull(last.givenAnswer)
        assertFalse(last.correct)
        assertEquals(SolveClass.FREEZE, last.solveClass)
    }

    private fun samples(
        family: DrillFamily,
        correct: Int,
        wrong: Int,
        ms: Long = 2_000L,
    ): List<DrillSample> =
        List(correct) { DrillSample(family, correct = true, ms = ms, parMs = 3_000L) } +
            List(wrong) { DrillSample(family, correct = false, ms = ms, parMs = 3_000L) }

    @Test
    fun `weak family needs minimum samples and is not nagged when strong`() {
        // Too little data overall (gate is 10 samples, row 21).
        assertNull(DrillInsights.weakestFamily(samples(DrillFamily.TABLES, 1, 8)))
        // At the gate, a clearly weak family is surfaced.
        assertEquals(
            DrillFamily.TABLES,
            DrillInsights.weakestFamily(samples(DrillFamily.TABLES, 2, 8))?.family,
        )
        // Enough overall, but the weak family itself is below the per-family floor.
        val thinWeak = samples(DrillFamily.TABLES, 25, 0) +
            samples(DrillFamily.FRACTIONS, 0, 5)
        assertNull(DrillInsights.weakestFamily(thinWeak))
        // Strong everywhere: no recommendation.
        val strong = samples(DrillFamily.TABLES, 19, 1) +
            samples(DrillFamily.FRACTIONS, 19, 1)
        assertNull(DrillInsights.weakestFamily(strong))
        assertNull(DrillInsights.recommend(strong))
    }

    @Test
    fun `weakest family is lowest accuracy with difficulty suggestion`() {
        val history = samples(DrillFamily.TABLES, 18, 2) + // 90%
            samples(DrillFamily.FRACTIONS, 5, 15) + // 25% <- weakest
            samples(DrillFamily.PERCENTAGES, 12, 8) // 60%
        val weakest = DrillInsights.weakestFamily(history)!!
        assertEquals(DrillFamily.FRACTIONS, weakest.family)
        assertEquals(20, weakest.count)
        assertEquals(0.25, weakest.accuracy, 0.0001)

        val recommendation = DrillInsights.recommend(history, currentDifficulty = 3)!!
        assertEquals(DrillFamily.FRACTIONS, recommendation.family)
        // Accuracy < 60% steps difficulty down.
        assertEquals(2, recommendation.suggestedDifficulty)
        // Stats list is weakest-first and covers all sampled families.
        val stats = DrillInsights.familyStats(history)
        assertEquals(
            listOf(DrillFamily.FRACTIONS, DrillFamily.PERCENTAGES, DrillFamily.TABLES),
            stats.map { it.family },
        )
        // Difficulty step rule edges.
        assertEquals(1, DrillInsights.suggestedDifficulty(1, 0.10))
        assertEquals(3, DrillInsights.suggestedDifficulty(3, 0.75))
        assertEquals(5, DrillInsights.suggestedDifficulty(5, 0.99))
        assertEquals(4, DrillInsights.suggestedDifficulty(3, 0.95))
    }

    @Test
    fun `catalog covers every family with sane pars`() {
        assertEquals(DrillFamily.entries.size, DrillCatalog.configs.size)
        for (family in DrillFamily.entries) {
            val pars = (1..5).map { DrillCatalog.parMsFor(family, it) }
            assertTrue(pars.all { it > 0 })
            assertTrue(pars.zipWithNext().all { (a, b) -> b >= a })
            assertTrue(abs(pars.first() - DrillCatalog.configFor(family).baseParMs) <= 50)
        }
    }
}
