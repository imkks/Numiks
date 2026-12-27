package com.imkks.pidangal.games.blitz

import com.imkks.pidangal.domain.BoutDifficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AbilityEngineTest {

    // ---- independent recomputation (not the generator's own helpers) ----

    private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

    private fun isPrime(n: Int): Boolean {
        if (n < 2) return false
        var p = 2
        while (p * p <= n) {
            if (n % p == 0) return false
            p++
        }
        return true
    }

    private fun primeFactors(n: Int): List<Int> {
        val factors = mutableListOf<Int>()
        var remaining = n
        var p = 2
        while (p * p <= remaining) {
            while (remaining % p == 0) {
                factors.add(p)
                remaining /= p
            }
            p++
        }
        if (remaining > 1) factors.add(remaining)
        return factors
    }

    private fun pow(base: Int, exp: Int): Int {
        var result = 1
        repeat(exp) { result *= base }
        return result
    }

    private fun recompute(question: AbilityQuestion): Int {
        val ops = question.operands
        return when (question.preset) {
            AbilityPreset.ADDSUB -> if (question.operator == "+") {
                ops[0] + ops[1]
            } else {
                ops[0] - ops[1]
            }
            AbilityPreset.MULT -> ops[0] * ops[1]
            AbilityPreset.DIV -> {
                assertEquals("division not exact in ${question.text}", 0, ops[0] % ops[1])
                ops[0] / ops[1]
            }
            AbilityPreset.HCF -> gcd(ops[0], ops[1])
            AbilityPreset.LCM -> ops[0] / gcd(ops[0], ops[1]) * ops[1]
            AbilityPreset.ROOT -> {
                // Answer raised to the degree must give the radicand.
                assertEquals(question.text, ops[0], pow(question.answer, ops[1]))
                question.answer
            }
            AbilityPreset.EXPO -> pow(ops[0], ops[1])
            AbilityPreset.SOS -> ops[0] * ops[0] + ops[1] * ops[1]
            AbilityPreset.PF -> primeFactors(ops[0]).max()
            AbilityPreset.MOD -> ops[0] % ops[1]
        }
    }

    private fun assertValid(question: AbilityQuestion, rating: Int) {
        assertEquals(
            "answer mismatch for ${question.text} @rating $rating",
            recompute(question), question.answer,
        )
        assertTrue(question.text.isNotBlank())
        assertTrue(question.parMs > 0)
        assertTrue(question.difficulty in 1..5)
        if (rating < 2000) {
            assertTrue(
                "negative answer ${question.answer} for ${question.text} @rating $rating",
                question.answer >= 0,
            )
        }
        when (question.preset) {
            AbilityPreset.HCF -> {
                val (a, b) = question.operands
                assertTrue(question.text.matches(Regex("""HCF\(\d+, \d+\)""")))
                assertTrue("HCF must exceed 1: ${question.text}", question.answer > 1)
                assertEquals(0, a % question.answer)
                assertEquals(0, b % question.answer)
                assertTrue("neither operand divides the other", a % b != 0 && b % a != 0)
            }
            AbilityPreset.LCM -> {
                val (a, b) = question.operands
                assertTrue(question.text.matches(Regex("""LCM\(\d+, \d+\)""")))
                assertEquals(0, question.answer % a)
                assertEquals(0, question.answer % b)
                assertTrue(a % b != 0 && b % a != 0)
            }
            AbilityPreset.ROOT -> {
                assertTrue(
                    question.text.startsWith("√") || question.text.startsWith("∛"),
                )
                assertTrue(question.operands[1] in listOf(2, 3))
            }
            AbilityPreset.EXPO -> {
                assertTrue(
                    "superscript expected in ${question.text}",
                    question.text.last() in listOf('²', '³', '⁴', '⁵'),
                )
            }
            AbilityPreset.PF -> {
                val n = question.operands[0]
                assertEquals("Largest prime factor of $n", question.text)
                assertTrue("answer must be prime", isPrime(question.answer))
                assertEquals(0, n % question.answer)
                assertTrue("cofactor at least 4", question.answer * 4 <= n)
            }
            AbilityPreset.MOD -> {
                val (a, b) = question.operands
                assertEquals("$a mod $b", question.text)
                assertTrue(question.answer in 1 until b)
                assertTrue("quotient at least 2", a / b >= 2)
            }
            AbilityPreset.SOS -> {
                assertTrue(question.text.matches(Regex("""\d+² \+ \d+²""")))
                assertTrue(question.operands[0] != question.operands[1])
            }
            else -> Unit
        }
    }

    @Test
    fun `generator fuzz - every preset valid across ratings`() {
        for (rating in listOf(700, 1100, 1400, 1800, 2200, 2600, 3200)) {
            for (preset in AbilityPreset.entries) {
                val generator = AbilityGenerator(rating, seed = 99L)
                repeat(300) {
                    val question = generator.next(preset)
                    assertEquals(preset, question.preset)
                    assertValid(question, rating)
                }
            }
        }
    }

    @Test
    fun `auto mix covers all ten presets`() {
        val seen = mutableSetOf<AbilityPreset>()
        for (seed in 1L..20L) {
            val generator = AbilityGenerator(1600, seed)
            repeat(100) { seen.add(generator.next().preset) }
        }
        assertEquals(AbilityPreset.entries.toSet(), seen)
    }

    @Test
    fun `no repeats within a session, commutative twins included`() {
        for (rating in listOf(900, 1600, 2400, 3000)) {
            for (seed in 1L..30L) {
                val generator = AbilityGenerator(rating, seed)
                val questions = List(60) { generator.next() }
                val keys = questions.map { q ->
                    val commutative = q.preset in listOf(
                        AbilityPreset.MULT, AbilityPreset.HCF,
                        AbilityPreset.LCM, AbilityPreset.SOS,
                    ) || (q.preset == AbilityPreset.ADDSUB && q.operator == "+")
                    if (commutative) {
                        "${q.preset}:${q.operands.sorted()}"
                    } else {
                        "${q.preset}:${q.text}"
                    }
                }
                assertEquals(
                    "repeat at rating $rating seed $seed",
                    keys.size, keys.toSet().size,
                )
            }
        }
    }

    @Test
    fun `deterministic for a given seed`() {
        val a = AbilityGenerator(1800, seed = 42L)
        val b = AbilityGenerator(1800, seed = 42L)
        assertEquals(
            List(100) { a.next().text },
            List(100) { b.next().text },
        )
        val c = AbilityGenerator(1800, seed = 43L)
        val d = AbilityGenerator(1800, seed = 42L)
        assertTrue(List(50) { c.next().text } != List(50) { d.next().text })
    }

    @Test
    fun `weak presets are weighted 1_25x in the auto mix`() {
        // Many short sessions: one 4000-question generator exhausts the
        // small presets' operand space and dedup skews the mix.
        val questions = (0 until 160).flatMap { i ->
            val generator = AbilityGenerator(
                1800, seed = 7L + i, weakPresets = setOf(AbilityPreset.HCF),
            )
            List(25) { generator.next() }
        }
        val hcfFraction = questions.count { it.preset == AbilityPreset.HCF } / 4000.0
        // Row 6: baseline weight 10/100; 1.25x -> 12.5/102.5 ≈ 12.2%
        // (was double weight ≈ 18%).
        assertTrue("HCF fraction $hcfFraction", hcfFraction in 0.105..0.14)
    }

    @Test
    fun `par times - factorisation presets get more time, par falls with rating`() {
        assertTrue(
            AbilityPar.parMsFor(1600, AbilityPreset.PF) >
                AbilityPar.parMsFor(1600, AbilityPreset.ADDSUB),
        )
        assertTrue(
            AbilityPar.parMsFor(1600, AbilityPreset.LCM) >
                AbilityPar.parMsFor(1600, AbilityPreset.ROOT),
        )
        for (preset in AbilityPreset.entries) {
            assertTrue(
                AbilityPar.parMsFor(900, preset) > AbilityPar.parMsFor(3000, preset),
            )
        }
    }

    @Test
    fun `scoring wrapper - base 120 with sprint speed and combo curves`() {
        // Instant correct: 120 × 1.5 × 1.0 = 180.
        assertEquals(180, BlitzScoring.pointsFor(120, true, 0L, 2000L, 1))
        // At par: 120 × 1.0 = 120. Wrong: 0 regardless.
        assertEquals(120, BlitzScoring.pointsFor(120, true, 2000L, 2000L, 1))
        assertEquals(0, BlitzScoring.pointsFor(120, false, 0L, 2000L, 9))
        // 5-streak combo: 120 × 1.0 × 1.1 = 132.
        assertEquals(132, BlitzScoring.pointsFor(120, true, 2000L, 2000L, 5))
    }

    @Test
    fun `session - 90s, scoring, combo reset, no repeats`() {
        val session = AbilitySession(rating = 1600, seed = 5L)
        assertEquals(90_000L, session.durationMs)
        val seenTexts = mutableSetOf<String>()
        var atMs = 0L
        repeat(5) {
            seenTexts.add(session.currentQuestion.text)
            val verdict = session.submit(session.currentQuestion.answer, atMs)
            assertTrue(verdict.accepted)
            assertTrue(verdict.correct)
            assertTrue(verdict.points > 0)
            atMs += 1000L
        }
        assertEquals(5, session.combo)
        assertEquals(5, session.bestCombo)
        assertEquals(5, session.correctCount)
        assertTrue(session.score > 0)

        val wrong = session.submit(session.currentQuestion.answer + 1, atMs)
        assertFalse(wrong.correct)
        assertEquals(0, wrong.points)
        assertEquals(0, session.combo)
        assertEquals(6, session.attemptedCount)
        assertEquals(session.score, session.result().score)
        assertEquals(5.0 / 6.0, session.result().accuracy, 1e-9)
        assertEquals(5, seenTexts.size) // no repeats among answered questions
    }

    @Test
    fun `session - answer at exactly 90s counts, later is rejected`() {
        val session = AbilitySession(rating = 1600, seed = 11L)
        val atBuzzer = session.submit(session.currentQuestion.answer, 90_000L)
        assertTrue(atBuzzer.accepted)
        assertTrue(atBuzzer.finished)
        assertTrue(session.isFinished)

        val late = AbilitySession(rating = 1600, seed = 11L)
        val rejected = late.submit(late.currentQuestion.answer, 90_001L)
        assertFalse(rejected.accepted)
        assertTrue(rejected.finished)
        assertEquals(0, late.attemptedCount)
        assertEquals(0, late.score)
    }

    @Test
    fun `session - finish records unanswered only when asked, idempotent`() {
        val session = AbilitySession(rating = 1600, seed = 3L)
        session.submit(session.currentQuestion.answer, 1000L)
        session.finish(5000L, recordUnanswered = true)
        session.finish(6000L, recordUnanswered = true)
        assertTrue(session.isFinished)
        assertEquals(2, session.attemptedCount)
        assertEquals(null, session.answers[1].givenAnswer)
        assertEquals(
            session.answers[0].question.preset.name,
            session.answers[0].toPresetSample().preset,
        )

        val quiet = AbilitySession(rating = 1600, seed = 3L)
        quiet.finish(5000L)
        assertEquals(0, quiet.attemptedCount)
    }

    @Test
    fun `advanced presets gated below band 3, easy gates at any rating`() {
        // Row 6: PF/SOS/LCM weight 0 below band 3 in the auto mix.
        for (rating in listOf(700, 1000, 1200, 1599)) {
            val generator = AbilityGenerator(rating, seed = 11L)
            val presets = List(600) { generator.next().preset }.toSet()
            assertTrue(
                "rating $rating served $presets",
                presets.none { it in AbilityGenerator.ADVANCED_PRESETS },
            )
        }
        // Band 3+ serves them again.
        val band3 = AbilityGenerator(1600, seed = 11L)
        val band3Presets = List(600) { band3.next().preset }.toSet()
        assertTrue(band3Presets.containsAll(AbilityGenerator.ADVANCED_PRESETS))
        // Easy content cap (1150, band 1) gates them even at high rating.
        val easy = AbilityGenerator(
            2600, seed = 11L,
            difficulty = BoutDifficulty.EASY,
        )
        assertEquals(1150, easy.contentRating)
        assertEquals(1, easy.difficultyBand)
        val easyPresets = List(600) { easy.next().preset }.toSet()
        assertTrue(easyPresets.none { it in AbilityGenerator.ADVANCED_PRESETS })
        // Explicit preset requests (drills) are still honoured.
        assertEquals(
            AbilityPreset.PF,
            AbilityGenerator(1000, seed = 1L).next(AbilityPreset.PF).preset,
        )
        // Weight table itself: gated presets omitted, weak scaled 1.25x.
        val weights = AbilityGenerator.autoMixWeights(
            band = 1, weakPresets = setOf(AbilityPreset.HCF),
        )
        assertTrue(weights.keys.none { it in AbilityGenerator.ADVANCED_PRESETS })
        assertEquals(12.5, weights.getValue(AbilityPreset.HCF), 1e-9)
    }

    @Test
    fun `ability bot pacing constants - solve scale and average par`() {
        // Row 6: bot solve scale 1.45 -> 1.8.
        assertEquals(1.8, BlitzScoring.ABILITY_BOT_SOLVE_SCALE, 1e-9)
        // Row 9: bot par is the mix-weighted average preset par, between
        // the cheapest (ADDSUB) and dearest served preset pars.
        val botPar = AbilityPar.botParMsFor(1000)
        assertTrue(botPar > AbilityPar.parMsFor(1000, AbilityPreset.ADDSUB))
        assertTrue(botPar < AbilityPar.parMsFor(1000, AbilityPreset.HCF))
    }
}
