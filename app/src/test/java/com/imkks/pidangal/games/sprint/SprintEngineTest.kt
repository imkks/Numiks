package com.imkks.pidangal.games.sprint

import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.domain.SolveClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SprintEngineTest {

    /** Independent BODMAS evaluation of a question's structured form. */
    private fun evaluate(question: Question): Int {
        val values = question.operands.toMutableList()
        val ops = question.ops.toMutableList()
        // × and ÷ first, left to right; division must be exact.
        var i = 0
        while (i < ops.size) {
            when (ops[i]) {
                Op.MULT -> {
                    values[i] = values[i] * values[i + 1]
                    values.removeAt(i + 1); ops.removeAt(i)
                }
                Op.DIV -> {
                    assertEquals(
                        "division not exact in ${question.text}",
                        0, values[i] % values[i + 1],
                    )
                    values[i] = values[i] / values[i + 1]
                    values.removeAt(i + 1); ops.removeAt(i)
                }
                else -> i++
            }
        }
        var result = values[0]
        for (j in ops.indices) {
            result = if (ops[j] == Op.ADD) result + values[j + 1] else result - values[j + 1]
        }
        return result
    }

    private fun assertValid(question: Question, rating: Int) {
        assertEquals(
            "answer mismatch for ${question.text} @rating $rating",
            evaluate(question), question.answer,
        )
        assertEquals(question.operands.size - 1, question.ops.size)
        assertTrue(question.text.isNotBlank())
        assertTrue(question.parMs > 0)
        assertEquals(SprintGenerator.difficultyBandFor(rating), question.difficulty)
        // Subtraction results go negative only from rating 2000 up.
        if (rating < 2000) {
            assertTrue(
                "negative answer ${question.answer} for ${question.text} @rating $rating",
                question.answer >= 0,
            )
        }
        // Preset/op consistency.
        when (question.preset) {
            Preset.ADD -> assertEquals(listOf(Op.ADD), question.ops)
            Preset.SUB -> assertEquals(listOf(Op.SUB), question.ops)
            Preset.MULT -> assertEquals(listOf(Op.MULT), question.ops)
            Preset.DIV -> assertEquals(listOf(Op.DIV), question.ops)
            Preset.MIXED -> {
                assertEquals(2, question.ops.size)
                assertTrue(question.ops.any { it == Op.MULT || it == Op.DIV })
                assertTrue(question.ops.any { it == Op.ADD || it == Op.SUB })
            }
        }
    }

    @Test
    fun `generator fuzz - 2000 seeds across ratings, every answer valid`() {
        val ratings = listOf(700, 1100, 1400, 1800, 2200, 2600, 3200)
        for (rating in ratings) {
            for (seed in 1L..2000L) {
                val generator = SprintGenerator(rating, seed)
                repeat(15) { assertValid(generator.next(), rating) }
            }
        }
    }

    @Test
    fun `explicit preset is honoured at any rating and stays valid`() {
        for (rating in listOf(800, 1500, 2100, 2900)) {
            for (preset in Preset.entries) {
                val generator = SprintGenerator(rating, seed = 99L)
                repeat(200) {
                    val question = generator.next(preset)
                    assertEquals(preset, question.preset)
                    assertValid(question, rating)
                }
            }
        }
    }

    @Test
    fun `auto mix respects op unlock ladder`() {
        fun presetsAt(rating: Int): Set<Preset> {
            val seen = mutableSetOf<Preset>()
            for (seed in 1L..50L) {
                val generator = SprintGenerator(rating, seed)
                repeat(40) { seen.add(generator.next().preset) }
            }
            return seen
        }
        assertEquals(setOf(Preset.ADD, Preset.SUB), presetsAt(900))
        assertEquals(setOf(Preset.ADD, Preset.SUB, Preset.MULT), presetsAt(1400))
        assertEquals(
            setOf(Preset.ADD, Preset.SUB, Preset.MULT, Preset.DIV),
            presetsAt(1800),
        )
        assertEquals(
            setOf(Preset.ADD, Preset.SUB, Preset.MULT, Preset.DIV),
            presetsAt(2200),
        )
        assertEquals(Preset.entries.toSet(), presetsAt(2800))
    }

    @Test
    fun `no repeats within a session, commutative twins included`() {
        for (rating in listOf(800, 1400, 1800, 2200, 2800)) {
            for (seed in 1L..100L) {
                val generator = SprintGenerator(rating, seed)
                val questions = List(60) { generator.next() }
                assertEquals(
                    "repeat at rating $rating seed $seed",
                    60, questions.map { it.text }.toSet().size,
                )
                val commutativeKeys = questions
                    .filter { it.ops.size == 1 && (it.ops[0] == Op.ADD || it.ops[0] == Op.MULT) }
                    .map { "${it.preset}:${it.operands.sorted()}" }
                assertEquals(commutativeKeys.size, commutativeKeys.toSet().size)
            }
        }
    }

    @Test
    fun `generator is deterministic per seed`() {
        val a = SprintGenerator(1800, seed = 7L)
        val b = SprintGenerator(1800, seed = 7L)
        assertEquals(List(50) { a.next().text }, List(50) { b.next().text })
    }

    @Test
    fun `difficulty is monotonic - operands grow with rating`() {
        fun avgOperandMagnitude(rating: Int): Double {
            var total = 0L
            var count = 0
            for (seed in 1L..200L) {
                val generator = SprintGenerator(rating, seed)
                repeat(30) {
                    val question = generator.next()
                    total += question.operands.sumOf { kotlin.math.abs(it) }
                    count += question.operands.size
                }
            }
            return total.toDouble() / count
        }
        val low = avgOperandMagnitude(900)
        val mid = avgOperandMagnitude(1800)
        val high = avgOperandMagnitude(2800)
        assertTrue("low=$low mid=$mid high=$high", low < mid && mid < high)
    }

    @Test
    fun `difficulty band boundaries`() {
        assertEquals(1, SprintGenerator.difficultyBandFor(0))
        assertEquals(1, SprintGenerator.difficultyBandFor(1199))
        assertEquals(2, SprintGenerator.difficultyBandFor(1200))
        assertEquals(2, SprintGenerator.difficultyBandFor(1599))
        assertEquals(3, SprintGenerator.difficultyBandFor(1600))
        assertEquals(3, SprintGenerator.difficultyBandFor(1999))
        assertEquals(4, SprintGenerator.difficultyBandFor(2000))
        assertEquals(4, SprintGenerator.difficultyBandFor(2499))
        assertEquals(5, SprintGenerator.difficultyBandFor(2500))
        assertEquals(5, SprintGenerator.difficultyBandFor(3600))
    }

    @Test
    fun `par steps from 3s down to 1_2s`() {
        // Headline (MIXED) par carries the 1.25 preset factor; check the
        // underlying steps via SUB (factor 1.0).
        assertEquals(3000L, SprintScoring.parMsFor(800, Preset.SUB))
        assertEquals(2000L, SprintScoring.parMsFor(1800, Preset.SUB))
        assertEquals(1200L, SprintScoring.parMsFor(3400, Preset.SUB))
        var previous = Long.MAX_VALUE
        for (rating in 0..3600 step 100) {
            val par = SprintScoring.parMsFor(rating, Preset.SUB)
            assertTrue("par rose at $rating", par <= previous)
            previous = par
        }
        // Harder presets get more time than addition at the same rating.
        assertTrue(
            SprintScoring.parMsFor(1800, Preset.MIXED) >
                SprintScoring.parMsFor(1800, Preset.ADD),
        )
    }

    @Test
    fun `speed bonus shape and bounds`() {
        val par = 2000L
        assertEquals(1.5, SprintScoring.speedBonus(0, par), 1e-9)
        assertEquals(1.25, SprintScoring.speedBonus(1000, par), 1e-9) // half par
        assertEquals(1.0, SprintScoring.speedBonus(2000, par), 1e-9) // par
        assertEquals(0.85, SprintScoring.speedBonus(3000, par), 1e-9) // 1.5 par
        assertEquals(0.7, SprintScoring.speedBonus(4000, par), 1e-9) // 2 par
        assertEquals(0.7, SprintScoring.speedBonus(60_000, par), 1e-9)
        var previous = Double.MAX_VALUE
        for (ms in 0L..10_000L step 100) {
            val bonus = SprintScoring.speedBonus(ms, par)
            assertTrue(bonus in 0.7..1.5)
            assertTrue(bonus <= previous)
            previous = bonus
        }
    }

    @Test
    fun `combo multiplier steps and cap`() {
        assertEquals(1.0, SprintScoring.comboMultiplier(0), 1e-9)
        assertEquals(1.0, SprintScoring.comboMultiplier(4), 1e-9)
        assertEquals(1.10, SprintScoring.comboMultiplier(5), 1e-9)
        assertEquals(1.10, SprintScoring.comboMultiplier(9), 1e-9)
        assertEquals(1.20, SprintScoring.comboMultiplier(10), 1e-9)
        assertEquals(1.50, SprintScoring.comboMultiplier(25), 1e-9)
        assertEquals(1.50, SprintScoring.comboMultiplier(100), 1e-9)
    }

    @Test
    fun `points bounds`() {
        val par = 2000L
        assertEquals(0, SprintScoring.pointsFor(false, 100, par, comboStreak = 30))
        assertEquals(150, SprintScoring.pointsFor(true, 0, par, comboStreak = 1))
        assertEquals(100, SprintScoring.pointsFor(true, par, par, comboStreak = 1))
        assertEquals(70, SprintScoring.pointsFor(true, 10_000, par, comboStreak = 1))
        // Fast + max combo is the ceiling: 100 * 1.5 * 1.5.
        assertEquals(225, SprintScoring.pointsFor(true, 0, par, comboStreak = 25))
        for (ms in listOf(0L, 500L, 2000L, 5000L, 60_000L)) {
            for (combo in listOf(1, 5, 13, 40)) {
                val points = SprintScoring.pointsFor(true, ms, par, combo)
                assertTrue(points in 70..225)
            }
        }
    }

    @Test
    fun `session scores, combos and records answers`() {
        val session = SprintSession(rating = 1500, seed = 42L)
        assertEquals(60_000L, session.durationMs)
        assertFalse(session.isFinished)

        var atMs = 0L
        var expectedScore = 0
        repeat(6) {
            atMs += 1000
            val question = session.currentQuestion
            val verdict = session.submit(question.answer, atMs)
            assertTrue(verdict.accepted)
            assertTrue(verdict.correct)
            assertEquals(question.answer, verdict.correctAnswer)
            expectedScore += verdict.points
            assertEquals(expectedScore, verdict.score)
        }
        assertEquals(6, session.combo)
        assertEquals(6, session.bestCombo)
        assertEquals(6, session.correctCount)
        assertEquals(6, session.attemptedCount)

        // Wrong answer: 0 points, combo resets, next question served.
        atMs += 1000
        val wrong = session.submit(session.currentQuestion.answer + 1, atMs)
        assertFalse(wrong.correct)
        assertEquals(0, wrong.points)
        assertEquals(0, wrong.combo)
        assertEquals(6, session.bestCombo)
        assertEquals(expectedScore, session.score)

        val result = session.result()
        assertEquals(expectedScore, result.score)
        assertEquals(7, result.attempted)
        assertEquals(6, result.correct)
        assertEquals(6.0 / 7.0, result.accuracy, 1e-9)

        // Answer records carry analysis data.
        val samples = session.answers.map { it.toPresetSample() }
        assertEquals(7, samples.size)
        assertTrue(samples.all { it.parMs > 0 })
    }

    @Test
    fun `session solve class reflects speed`() {
        val session = SprintSession(rating = 1500, seed = 1L)
        val par = session.currentQuestion.parMs
        val fast = session.submit(session.currentQuestion.answer, atMs = par / 4)
        assertEquals(SolveClass.ZAP, fast.solveClass)
    }

    @Test
    fun `buzzer - answer at exactly duration counts, later is rejected`() {
        val session = SprintSession(rating = 1500, seed = 3L, durationMs = 10_000)
        val onBuzzer = session.submit(session.currentQuestion.answer, atMs = 10_000)
        assertTrue(onBuzzer.accepted)
        assertTrue(onBuzzer.finished)
        assertTrue(session.isFinished)
        val late = session.submit(session.currentQuestion.answer, atMs = 10_001)
        assertFalse(late.accepted)
        assertEquals(1, session.attemptedCount)

        val session2 = SprintSession(rating = 1500, seed = 3L, durationMs = 10_000)
        val tooLate = session2.submit(session2.currentQuestion.answer, atMs = 10_500)
        assertFalse(tooLate.accepted)
        assertEquals(0, session2.score)
        assertEquals(0, session2.attemptedCount)
        assertTrue(session2.isFinished)
    }

    @Test
    fun `finish optionally records unanswered freeze and is idempotent`() {
        val session = SprintSession(rating = 1500, seed = 5L)
        session.submit(session.currentQuestion.answer, atMs = 1000)
        session.finish(atMs = 60_000, recordUnanswered = true)
        assertTrue(session.isFinished)
        assertEquals(2, session.attemptedCount)
        val freeze = session.answers.last()
        assertEquals(null, freeze.givenAnswer)
        assertEquals(SolveClass.FREEZE, freeze.solveClass)
        assertEquals(0, freeze.points)
        session.finish(atMs = 60_000, recordUnanswered = true)
        assertEquals(2, session.attemptedCount)

        val quiet = SprintSession(rating = 1500, seed = 5L)
        quiet.finish(atMs = 60_000)
        assertEquals(0, quiet.attemptedCount)
    }

    @Test
    fun `session is deterministic and remaining time clamps`() {
        fun playOut(seed: Long): List<String> {
            val session = SprintSession(rating = 2200, seed = seed)
            val texts = mutableListOf<String>()
            var atMs = 0L
            repeat(20) {
                texts.add(session.currentQuestion.text)
                atMs += 1500
                session.submit(session.currentQuestion.answer, atMs)
            }
            return texts
        }
        assertEquals(playOut(11L), playOut(11L))

        val session = SprintSession(rating = 1500, seed = 1L)
        assertEquals(60_000L, session.remainingMs(0))
        assertEquals(0L, session.remainingMs(90_000))
        assertFalse(session.isExpired(59_999))
        assertTrue(session.isExpired(60_000))
        assertEquals(SprintScoring.botParMsFor(1500), session.parMs)
    }

    @Test
    fun `par fairness - ADD factor 1_0 and bot par is average preset par`() {
        // Row 9: ADD no longer pars tighter than SUB.
        assertEquals(
            SprintScoring.parMsFor(1200, Preset.SUB),
            SprintScoring.parMsFor(1200, Preset.ADD),
        )
        // Band 2 at 1200: ADD/SUB 2600, MULT 3000, weights 30/30/40
        // -> 2760 -> rounded to nearest 50 = 2750, well under the old
        // MIXED headline par the bot used to be scored against.
        assertEquals(2750L, SprintScoring.botParMsFor(1200))
        assertTrue(
            SprintScoring.botParMsFor(1200) < SprintScoring.parMsFor(1200),
        )
        // Band 1: only ADD/SUB at base par.
        assertEquals(2800L, SprintScoring.botParMsFor(1000))
    }

    @Test
    fun `easy difficulty caps content at band 1, hard lifts it`() {
        val easy = SprintSession(
            rating = 2000, seed = 3L,
            difficulty = BoutDifficulty.EASY,
        )
        assertEquals(1150, easy.contentRating)
        assertEquals(1, easy.currentQuestion.difficulty)
        assertEquals(SprintScoring.botParMsFor(1150), easy.parMs)
        val hard = SprintGenerator(
            1000, seed = 3L,
            difficulty = BoutDifficulty.HARD,
        )
        assertEquals(1200, hard.contentRating)
        assertEquals(2, hard.difficultyBand)
    }
}
