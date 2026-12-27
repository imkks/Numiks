package com.imkks.pidangal.games.blitz

import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.games.bots.BotProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FastestFingerEngineTest {

    private fun session(
        seed: Long,
        tier: Int = 5,
        rating: Int = 1600,
        durationMs: Long = FastestFingerSession.DEFAULT_DURATION_MS,
    ) = FastestFingerSession(rating, seed, BotProfile.forTier(tier), durationMs)

    @Test
    fun `double-weighted speed bonus curve`() {
        assertEquals(2.0, BlitzScoring.doubleWeightedSpeedBonus(0L, 2000L), 1e-9)
        assertEquals(1.0, BlitzScoring.doubleWeightedSpeedBonus(2000L, 2000L), 1e-9)
        // Floor stays at sprint's 0.7x however slow the win.
        assertEquals(0.7, BlitzScoring.doubleWeightedSpeedBonus(60_000L, 2000L), 1e-9)
        assertEquals(200, BlitzScoring.fastestFingerPoints(0L, 2000L))
        assertEquals(100, BlitzScoring.fastestFingerPoints(2000L, 2000L))
        assertEquals(70, BlitzScoring.fastestFingerPoints(60_000L, 2000L))
    }

    @Test
    fun `player correct first wins the question and points`() {
        val session = session(seed = 1L)
        val question = session.currentQuestion
        // Bot solve times are >= 300ms, so 100ms is strictly first.
        val verdict = session.submit(question.answer, 100L)
        assertEquals(FastestFingerSubmitOutcome.PLAYER_WON, verdict.outcome)
        assertTrue(verdict.accepted)
        assertTrue(verdict.correct)
        assertEquals(
            BlitzScoring.fastestFingerPoints(100L, question.parMs),
            verdict.points,
        )
        assertTrue(verdict.points > 100)
        assertEquals(verdict.points, session.playerScore)
        assertEquals(0, session.botScore)
        assertEquals(1, session.playerWins)
        assertEquals(1, session.playerCombo)
        assertEquals(1, session.questionIndex)
        assertEquals(100L, session.questionShownAtMs)
        assertEquals(FastestFingerOutcome.PLAYER, session.answers[0].outcome)
        assertFalse(verdict.finished)
    }

    @Test
    fun `wrong answer locks player out until question resolves`() {
        val session = session(seed = 2L)
        val wrong = session.submit(session.currentQuestion.answer + 1, 100L)
        assertEquals(FastestFingerSubmitOutcome.PLAYER_WRONG_LOCKED, wrong.outcome)
        assertTrue(session.playerLockedOut)
        assertEquals(0, session.questionIndex)
        assertEquals(0, session.playerScore)

        // Even the correct answer is now rejected for this question.
        val retry = session.submit(session.currentQuestion.answer, 200L)
        assertEquals(FastestFingerSubmitOutcome.REJECTED_LOCKED, retry.outcome)
        assertFalse(retry.accepted)
        assertEquals(1, session.playerAttemptedCount)

        // Question resolves at the bot's answer time either way: bot takes
        // it, or bot also misses and the question dies.
        session.advanceTo(session.botAnswerAtMs)
        assertEquals(1, session.questionIndex)
        assertFalse(session.playerLockedOut)
        assertEquals(1, session.answers.size)
        assertTrue(
            session.answers[0].outcome in listOf(
                FastestFingerOutcome.BOT,
                FastestFingerOutcome.DEAD_BOTH_WRONG,
            ),
        )
        assertEquals(0, session.playerScore)
    }

    @Test
    fun `bot correct first - submit reports bot already took it`() {
        var found: FastestFingerVerdict? = null
        var foundSession: FastestFingerSession? = null
        for (seed in 1L..200L) {
            val candidate = session(seed = seed, tier = 8)
            // Submit the correct answer exactly when the bot answers:
            // ties go to the bot if it is correct; if the bot is wrong the
            // player wins instead, so search for a bot-correct seed.
            val verdict = candidate.submit(
                candidate.currentQuestion.answer, candidate.botAnswerAtMs,
            )
            if (verdict.botTookIt) {
                found = verdict
                foundSession = candidate
                break
            }
        }
        assertTrue("expected a seed where the bot takes question 0", found != null)
        assertEquals(FastestFingerSubmitOutcome.ALREADY_RESOLVED, found!!.outcome)
        assertFalse(found.accepted)
        assertEquals(0, found.points)
        assertEquals(FastestFingerOutcome.BOT, found.resolvedOutcome)
        assertTrue(foundSession!!.botScore > 0)
        assertEquals(1, foundSession.botWins)
        assertEquals(0, foundSession.playerScore)
        // The discarded answer was not applied to the next question.
        assertEquals(0, foundSession.playerAttemptedCount)
        assertEquals(1, foundSession.questionIndex)
    }

    @Test
    fun `bot wrong locks bot out, player can still take the question`() {
        var won: FastestFingerSession? = null
        for (seed in 1L..200L) {
            val candidate = session(seed = seed, tier = 1)
            if (candidate.botAnswerAtMs >= 9_000L) continue
            val events = candidate.advanceTo(candidate.botAnswerAtMs)
            if (candidate.botLockedOut && candidate.questionIndex == 0) {
                assertEquals(
                    FastestFingerEventType.BOT_WRONG_LOCKED, events.last().type,
                )
                val verdict = candidate.submit(
                    candidate.currentQuestion.answer,
                    candidate.botAnswerAtMs + 100L,
                )
                assertEquals(FastestFingerSubmitOutcome.PLAYER_WON, verdict.outcome)
                won = candidate
                break
            }
        }
        assertTrue("expected a bot-wrong seed", won != null)
        assertEquals(1, won!!.playerWins)
        assertTrue(won.playerScore > 0)
        assertEquals(0, won.botScore)
    }

    @Test
    fun `both wrong - question dies at second lockout`() {
        var dead: FastestFingerSession? = null
        for (seed in 1L..200L) {
            val candidate = session(seed = seed, tier = 1)
            if (candidate.botAnswerAtMs >= 9_000L) continue
            candidate.advanceTo(candidate.botAnswerAtMs)
            if (candidate.botLockedOut && candidate.questionIndex == 0) {
                val verdict = candidate.submit(
                    candidate.currentQuestion.answer + 1,
                    candidate.botAnswerAtMs + 100L,
                )
                assertEquals(
                    FastestFingerSubmitOutcome.PLAYER_WRONG_LOCKED, verdict.outcome,
                )
                assertTrue(verdict.questionResolved)
                dead = candidate
                break
            }
        }
        assertTrue("expected a both-wrong seed", dead != null)
        assertEquals(FastestFingerOutcome.DEAD_BOTH_WRONG, dead!!.answers[0].outcome)
        assertEquals(1, dead.questionIndex)
        assertEquals(0, dead.playerScore)
        assertEquals(0, dead.botScore)
        assertEquals(1, dead.expiredCount)
    }

    @Test
    fun `per-question timeout expires the question`() {
        var expired: FastestFingerSession? = null
        for (seed in 1L..200L) {
            val candidate = session(seed = seed, tier = 1)
            candidate.advanceTo(FastestFingerSession.QUESTION_TIMEOUT_MS)
            if (candidate.answers.firstOrNull()?.outcome ==
                FastestFingerOutcome.EXPIRED
            ) {
                expired = candidate
                break
            }
        }
        assertTrue("expected a timeout seed", expired != null)
        assertEquals(
            FastestFingerSession.QUESTION_TIMEOUT_MS,
            expired!!.answers[0].resolvedAtMs,
        )
        assertEquals(1, expired.questionIndex)
        assertEquals(
            FastestFingerSession.QUESTION_TIMEOUT_MS,
            expired.questionShownAtMs,
        )
        assertEquals(0, expired.playerScore)
        assertEquals(0, expired.botScore)
    }

    @Test
    fun `idle player keeps losing questions, buzzer finishes at 60s`() {
        val session = session(seed = 17L, tier = 5)
        val events = session.advanceTo(60_000L)
        assertTrue(session.isFinished)
        assertEquals(FastestFingerEventType.SESSION_FINISHED, events.last().type)
        assertEquals(60_000L, events.last().atMs)
        assertEquals(0, session.playerScore)
        assertTrue(session.botScore > 0)
        assertTrue(session.botWins > 0)
        // Every record is accounted for exactly once.
        assertEquals(
            session.answers.size,
            session.playerWins + session.botWins + session.expiredCount,
        )
        assertEquals(session.answers.sumOf { it.botPoints }, session.botScore)
        assertEquals(FastestFingerWinner.BOT, session.result().winner)
        // Events are in session-time order.
        assertEquals(events.map { it.atMs }.sorted(), events.map { it.atMs })

        val rejected = session.submit(0, 61_000L)
        assertEquals(FastestFingerSubmitOutcome.REJECTED_FINISHED, rejected.outcome)
    }

    @Test
    fun `player combo resets when bot takes or question expires`() {
        val session = session(seed = 23L, tier = 5)
        session.submit(session.currentQuestion.answer, 100L)
        assertEquals(1, session.playerCombo)
        // Idle through the next question's whole window: it resolves by
        // bot win or timeout, either of which resets the combo.
        session.advanceTo(
            session.questionShownAtMs + FastestFingerSession.QUESTION_TIMEOUT_MS,
        )
        assertEquals(0, session.playerCombo)
        assertEquals(1, session.bestPlayerCombo)
    }

    @Test
    fun `answer at exactly the buzzer counts if question still open`() {
        var won: FastestFingerSession? = null
        for (seed in 1L..500L) {
            // 5s bout; need the bot's first answer to land after 5s so the
            // question is still open at the buzzer.
            val candidate = session(seed = seed, tier = 1, durationMs = 5_000L)
            if (candidate.botAnswerAtMs <= 5_000L) continue
            val verdict = candidate.submit(candidate.currentQuestion.answer, 5_000L)
            assertEquals(FastestFingerSubmitOutcome.PLAYER_WON, verdict.outcome)
            assertTrue(verdict.finished)
            won = candidate
            break
        }
        assertTrue("expected a slow-bot seed", won != null)
        assertTrue(won!!.isFinished)
        assertEquals(1, won.playerWins)
    }

    @Test
    fun `deterministic for a given seed and script`() {
        fun script(seed: Long): List<String> {
            val session = session(seed = seed, tier = 6)
            val log = mutableListOf<String>()
            // Win Q0 instantly, miss Q1, then idle to the buzzer.
            log.add(session.submit(session.currentQuestion.answer, 100L).outcome.name)
            log.add(
                session.submit(session.currentQuestion.answer + 1, 300L).outcome.name,
            )
            log.addAll(session.advanceTo(60_000L).map { "${it.type}@${it.atMs}" })
            log.addAll(
                session.answers.map {
                    "${it.index}:${it.question.text}:${it.outcome}:" +
                        "${it.playerPoints}/${it.botPoints}:${it.botSolveMs}"
                },
            )
            log.add("${session.playerScore}-${session.botScore}")
            return log
        }
        assertEquals(script(42L), script(42L))
        assertTrue(script(42L) != script(43L))
    }

    @Test
    fun `quit mid-question leaves it unrecorded`() {
        val session = session(seed = 31L)
        session.submit(session.currentQuestion.answer, 100L)
        session.finish(2_000L)
        assertTrue(session.isFinished)
        assertEquals(1, session.answers.size)
        assertEquals(FastestFingerOutcome.PLAYER, session.answers[0].outcome)
        assertEquals(
            session.currentQuestion.preset.name,
            // Sample comes from the answered question, not the open one.
            session.answers[0].toPresetSample()?.preset,
        )
    }

    @Test
    fun `bot solve scale tapers 1_3x at tiers 1-2 to 1_0x by tier 4`() {
        assertEquals(1.3, FastestFingerSession.botSolveScaleForTier(1), 1e-9)
        assertEquals(1.3, FastestFingerSession.botSolveScaleForTier(2), 1e-9)
        assertEquals(1.15, FastestFingerSession.botSolveScaleForTier(3), 1e-9)
        for (tier in 4..8) {
            assertEquals(1.0, FastestFingerSession.botSolveScaleForTier(tier), 1e-9)
        }
    }

    @Test
    fun `ties go to player at tiers 1-2, to bot above`() {
        // Find a seed where the tier-1 bot would take question 0, then
        // submit the correct answer at exactly the bot's answer time on
        // a fresh identical session: the player must win the tie.
        var tied: FastestFingerVerdict? = null
        for (seed in 1L..300L) {
            val probe = session(seed = seed, tier = 1)
            if (probe.botAnswerAtMs >= 9_000L) continue
            probe.advanceTo(probe.botAnswerAtMs)
            if (probe.answers.firstOrNull()?.outcome != FastestFingerOutcome.BOT) {
                continue
            }
            val candidate = session(seed = seed, tier = 1)
            assertTrue(candidate.tiesToPlayer)
            tied = candidate.submit(
                candidate.currentQuestion.answer, candidate.botAnswerAtMs,
            )
            break
        }
        assertTrue("expected a bot-correct tier-1 seed", tied != null)
        assertEquals(FastestFingerSubmitOutcome.PLAYER_WON, tied!!.outcome)
        assertTrue(tied.points > 0)
        // Tier 3+ keeps ties-to-bot.
        assertFalse(session(seed = 1L, tier = 3).tiesToPlayer)
        assertFalse(session(seed = 1L, tier = 8).tiesToPlayer)
    }

    @Test
    fun `easy difficulty caps question content at band 1`() {
        val easy = FastestFingerSession(
            rating = 2200, seed = 5L, botProfile = BotProfile.forTier(1),
            difficulty = BoutDifficulty.EASY,
        )
        assertEquals(1150, easy.contentRating)
        assertEquals(1, easy.currentQuestion.difficulty)
    }
}
