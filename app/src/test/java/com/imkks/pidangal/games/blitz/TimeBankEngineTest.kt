package com.imkks.pidangal.games.blitz

import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.sprint.SprintGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeBankEngineTest {

    @Test
    fun `bank drains in real time and busts at zero`() {
        val session = TimeBankSession(rating = 1600, seed = 1L)
        assertEquals(30_000L, session.bankMs(0L))
        assertEquals(20_000L, session.bankMs(10_000L))
        assertEquals(30_000L, session.deadlineMs())
        assertFalse(session.isBustedAt(29_999L))
        assertTrue(session.isBustedAt(30_000L))
        // Pure reads do not transition state.
        assertFalse(session.isBusted)
        assertFalse(session.checkBust(29_999L))
        assertTrue(session.checkBust(30_000L))
        assertTrue(session.isBusted)
        assertTrue(session.isFinished)
        assertEquals(0L, session.bankMs(45_000L))
        assertEquals(30_000L, session.result().survivedMs)
        assertTrue(session.result().busted)
    }

    @Test
    fun `correct answer adds 3s, wrong removes 3s for player`() {
        val session = TimeBankSession(rating = 1600, seed = 2L)
        val correct = session.submit(session.currentQuestion.answer, 5_000L)
        assertTrue(correct.accepted)
        assertTrue(correct.correct)
        assertEquals(28_000L, correct.bankMsAfter) // 25s left + 3s
        assertEquals(3_000L, correct.bankDeltaMs)
        assertEquals(33_000L, session.deadlineMs())
        assertTrue(correct.points > 0)
        assertEquals(1, session.combo)

        val wrong = session.submit(session.currentQuestion.answer + 1, 10_000L)
        assertTrue(wrong.accepted)
        assertFalse(wrong.correct)
        // Row 7: player wrong penalty is -3s (bot keeps -5s).
        assertEquals(20_000L, wrong.bankMsAfter) // 23s left - 3s
        assertEquals(-3_000L, wrong.bankDeltaMs)
        assertEquals(0, session.combo)
        assertEquals(30_000L, session.deadlineMs())
        assertEquals(20_000L, session.bankMs(10_000L))
    }

    @Test
    fun `bank is capped at 45s`() {
        val session = TimeBankSession(
            rating = 1600, seed = 3L, startBankMs = 44_000L,
        )
        val verdict = session.submit(session.currentQuestion.answer, 1_000L)
        // 43s left + 3s would be 46s; capped at 45s, so delta is +2s.
        assertEquals(45_000L, verdict.bankMsAfter)
        assertEquals(2_000L, verdict.bankDeltaMs)
        assertEquals(45_000L, session.bankMs(1_000L))
    }

    @Test
    fun `wrong answer that empties the bank busts immediately`() {
        val session = TimeBankSession(
            rating = 1600, seed = 4L, startBankMs = 4_500L,
        )
        val verdict = session.submit(session.currentQuestion.answer + 1, 2_000L)
        // 2.5s left - 3s penalty: busts, delta is only the 2.5s that existed.
        assertTrue(verdict.accepted)
        assertTrue(verdict.busted)
        assertTrue(verdict.finished)
        assertEquals(0L, verdict.bankMsAfter)
        assertEquals(-2_500L, verdict.bankDeltaMs)
        assertTrue(session.isBusted)
        assertEquals(2_000L, session.result().survivedMs)
        assertEquals(1, session.attemptedCount)
    }

    @Test
    fun `answer at or after the deadline is rejected and busts`() {
        val session = TimeBankSession(rating = 1600, seed = 5L)
        val rejected = session.submit(session.currentQuestion.answer, 30_000L)
        assertFalse(rejected.accepted)
        assertTrue(rejected.busted)
        assertEquals(0, session.attemptedCount)
        assertEquals(0, session.score)

        // Further submits stay rejected.
        val again = session.submit(0, 31_000L)
        assertFalse(again.accepted)
        assertEquals(0, session.attemptedCount)
    }

    @Test
    fun `combo builds and score accumulates sprint points`() {
        val session = TimeBankSession(rating = 2000, seed = 6L)
        var atMs = 0L
        var lastPoints = 0
        repeat(5) {
            atMs += 500L
            val verdict = session.submit(session.currentQuestion.answer, atMs)
            assertTrue(verdict.correct)
            lastPoints = verdict.points
        }
        assertEquals(5, session.combo)
        assertEquals(5, session.bestCombo)
        assertEquals(5, session.correctCount)
        assertTrue(lastPoints > 100) // speed + combo bonus on base 100
        assertEquals(session.answers.sumOf { it.points }, session.score)
        assertTrue(session.bankMs(atMs) > 30_000L) // net bank gain
    }

    @Test
    fun `voluntary finish freezes bank, finish past deadline busts`() {
        val session = TimeBankSession(rating = 1600, seed = 7L)
        session.finish(10_000L)
        assertTrue(session.isFinished)
        assertFalse(session.isBusted)
        assertEquals(20_000L, session.bankMs(99_000L))
        assertEquals(10_000L, session.result().survivedMs)
        assertEquals(20_000L, session.result().finalBankMs)

        val late = TimeBankSession(rating = 1600, seed = 7L)
        late.finish(45_000L)
        assertTrue(late.isBusted)
        assertEquals(30_000L, late.result().survivedMs)
    }

    @Test
    fun `questions come from sprint generator at content rating, no tax`() {
        val session = TimeBankSession(rating = 1000, seed = 8L)
        // Row 7: no hidden rating+200 tax; 1000 is band 1.
        assertEquals(1000, session.contentRating)
        assertEquals(
            1, SprintGenerator.difficultyBandFor(1000),
        )
        val texts = mutableSetOf<String>()
        var atMs = 0L
        repeat(20) {
            assertEquals(1, session.currentQuestion.difficulty)
            texts.add(session.currentQuestion.text)
            atMs += 400L
            session.submit(session.currentQuestion.answer, atMs)
        }
        assertEquals(20, texts.size)
    }

    // ---- bot simulation ---------------------------------------------------

    @Test
    fun `bot simulation is deterministic`() {
        val profile = BotProfile.forTier(4)
        val a = simulateTimeBankBot(profile, seed = 42L)
        val b = simulateTimeBankBot(profile, seed = 42L)
        assertEquals(a, b)
        val c = simulateTimeBankBot(profile, seed = 43L)
        assertTrue(a.events != c.events)
    }

    @Test
    fun `bot simulation bank math invariant over events`() {
        for (tier in listOf(1, 3, 5, 8)) {
            val result = simulateTimeBankBot(
                BotProfile.forTier(tier), seed = 123L,
                maxDurationMs = 180_000L,
            )
            var bank = TimeBankRules.START_BANK_MS
            var prevAtMs = 0L
            var score = 0
            for (event in result.events) {
                assertEquals(event.atMs - prevAtMs, event.solveMs)
                val bankBeforeAnswer = bank - event.solveMs
                assertTrue("bank must be positive to answer", bankBeforeAnswer > 0)
                val expectedBank = if (event.correct) {
                    (bankBeforeAnswer + TimeBankRules.CORRECT_BONUS_MS)
                        .coerceAtMost(TimeBankRules.MAX_BANK_MS)
                } else {
                    (bankBeforeAnswer - TimeBankRules.BOT_WRONG_PENALTY_MS)
                        .coerceAtLeast(0L)
                }
                assertEquals(expectedBank, event.bankMsAfter)
                assertTrue(event.bankMsAfter <= TimeBankRules.MAX_BANK_MS)
                score += event.points
                assertEquals(score, event.cumulativeScore)
                bank = event.bankMsAfter
                prevAtMs = event.atMs
            }
            assertEquals(score, result.score)
            assertEquals(result.events.size, result.attempted)
            assertEquals(result.events.count { it.correct }, result.correct)
            if (result.busted) {
                assertEquals(0L, result.finalBankMs)
                assertTrue(result.survivedMs <= 180_000L)
            } else {
                assertEquals(180_000L, result.survivedMs)
                assertTrue(result.finalBankMs > 0)
            }
        }
    }

    @Test
    fun `bot busts before first answer when bank is at minimum solve time`() {
        // Minimum bot solve is 300ms; a 300ms bank empties at or before
        // any answer can land, for every seed and tier.
        for (tier in 1..8) {
            val result = simulateTimeBankBot(
                BotProfile.forTier(tier), seed = 9L, startBankMs = 300L,
            )
            assertTrue(result.busted)
            assertEquals(300L, result.survivedMs)
            assertEquals(0, result.attempted)
            assertEquals(0, result.score)
        }
    }

    @Test
    fun `higher tier bot survives longer and scores more on average`() {
        fun averages(tier: Int): Pair<Double, Double> {
            val results = (1L..40L).map { seed ->
                simulateTimeBankBot(
                    BotProfile.forTier(tier), seed = seed,
                    maxDurationMs = 180_000L,
                )
            }
            return results.map { it.survivedMs }.average() to
                results.map { it.score }.average()
        }
        val (lowSurvived, lowScore) = averages(1)
        val (highSurvived, highScore) = averages(7)
        assertTrue("tier1 avg survived $lowSurvived", lowSurvived < 90_000.0)
        assertTrue("tier7 avg survived $highSurvived", highSurvived > 120_000.0)
        assertTrue(highSurvived > 2 * lowSurvived)
        assertTrue(highScore > lowScore)
    }

    @Test
    fun `bot still alive at cap reports not busted`() {
        val capped = (1L..20L).map { seed ->
            simulateTimeBankBot(
                BotProfile.forTier(8), seed = seed, maxDurationMs = 60_000L,
            )
        }.firstOrNull { !it.busted }
        assertTrue("expected a capped tier-8 run", capped != null)
        assertEquals(60_000L, capped!!.survivedMs)
        assertTrue(capped.finalBankMs > 0)
        assertTrue(capped.score > 0)
    }

    @Test
    fun `easy starts with 45s bank, standard and hard with 30s`() {
        val easy = TimeBankSession(
            rating = 2000, seed = 1L, difficulty = BoutDifficulty.EASY,
        )
        assertEquals(45_000L, easy.bankMs(0L))
        assertEquals(45_000L, easy.deadlineMs())
        assertEquals(1150, easy.contentRating) // band-1 content cap
        assertEquals(1, easy.currentQuestion.difficulty)
        // Easy cap is 60s, so early correct answers still bank time.
        val verdict = easy.submit(easy.currentQuestion.answer, 1_000L)
        assertEquals(47_000L, verdict.bankMsAfter)
        for (difficulty in listOf(BoutDifficulty.STANDARD, BoutDifficulty.HARD)) {
            val session = TimeBankSession(
                rating = 1000, seed = 1L, difficulty = difficulty,
            )
            assertEquals(30_000L, session.bankMs(0L))
        }
        // Hard lifts content +200 instead of shrinking the bank.
        val hard = TimeBankSession(
            rating = 1000, seed = 1L, difficulty = BoutDifficulty.HARD,
        )
        assertEquals(1200, hard.contentRating)
        assertEquals(2, hard.currentQuestion.difficulty)
        assertEquals(3_000L, TimeBankRules.PLAYER_WRONG_PENALTY_MS)
        assertEquals(5_000L, TimeBankRules.BOT_WRONG_PENALTY_MS)
    }
}
