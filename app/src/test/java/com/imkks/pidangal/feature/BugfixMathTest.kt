package com.imkks.pidangal.feature

import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.games.blitz.AbilityGenerator
import com.imkks.pidangal.games.blitz.AbilityPreset
import com.imkks.pidangal.games.blitz.FastestFingerEventType
import com.imkks.pidangal.games.blitz.FastestFingerSession
import com.imkks.pidangal.games.blitz.FastestFingerSubmitOutcome
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.drills.shouldAutoSubmitDrill
import com.imkks.pidangal.games.sprint.Preset
import com.imkks.pidangal.games.sprint.SprintGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the Lane 1 bug hunt (Sprint / Ability / Time Bank /
 * Fastest Finger / Flash Anzan / Akhada Drills, bout + practice + how-to).
 */
class BugfixMathTest {

    // --- Leading zeros must not trigger premature auto-submit -------------

    @Test
    fun `leading zero is replaced, not accumulated`() {
        assertEquals("5", appendAnswerDigit("0", 5))
        assertEquals("-5", appendAnswerDigit("-0", 5))
        assertEquals("0", appendAnswerDigit("0", 0))
        assertEquals("100", appendAnswerDigit("10", 0))
        assertEquals("47", appendAnswerDigit("4", 7))
        assertEquals("-0", appendAnswerDigit("-", 0))
        assertEquals("1234567", appendAnswerDigit("123456", 7, maxLength = 7))
        assertEquals("1234567", appendAnswerDigit("1234567", 8, maxLength = 7))
    }

    // --- Wrong-answer feedback stays readable ------------------------------

    @Test
    fun `wrong feedback names the answer`() {
        assertEquals("✗ 282", wrongAnswerFeedback(282))
        assertEquals("✗ -12", wrongAnswerFeedback(-12))
    }

    @Test
    fun `fastest events carry the resolved answer for feedback`() {
        val session = FastestFingerSession(1400, 42L, BotProfile.forTier(3))
        val events = session.advanceTo(60_000L)
        val resolved = events.filter {
            it.type == FastestFingerEventType.BOT_WON ||
                it.type == FastestFingerEventType.QUESTION_EXPIRED ||
                it.type == FastestFingerEventType.QUESTION_DEAD
        }
        assertTrue("expected resolved-question events", resolved.isNotEmpty())
        for (event in resolved) {
            val record = session.answers.first { it.index == event.questionIndex }
            assertEquals(record.question.answer, event.correctAnswer)
        }
    }

    @Test
    fun `fastest wrong answer locks the player out of the question`() {
        val session = FastestFingerSession(1400, 7L, BotProfile.forTier(1))
        val wrong = session.currentQuestion.answer + 1
        val verdict = session.submit(wrong, atMs = 0L)
        assertEquals(FastestFingerSubmitOutcome.PLAYER_WRONG_LOCKED, verdict.outcome)
        // The bout UI disables the keypad from this state.
        assertTrue(session.playerLockedOut)
        val again = session.submit(session.currentQuestion.answer, atMs = 10L)
        assertEquals(FastestFingerSubmitOutcome.REJECTED_LOCKED, again.outcome)
        assertEquals(1, session.playerAttemptedCount)
    }

    // --- Time Bank bot-busted + delta labels --------------------------------

    @Test
    fun `bot busted shows from its bust time, not only before any answer`() {
        assertFalse(isBotBustedAt(botBusted = true, botSurvivedMs = 20_000L, elapsedMs = 19_999L))
        assertTrue(isBotBustedAt(botBusted = true, botSurvivedMs = 20_000L, elapsedMs = 20_000L))
        assertTrue(isBotBustedAt(botBusted = true, botSurvivedMs = 20_000L, elapsedMs = 45_000L))
        assertFalse(isBotBustedAt(botBusted = false, botSurvivedMs = 300_000L, elapsedMs = 45_000L))
    }

    @Test
    fun `bank delta label keeps sub-second precision`() {
        assertEquals("+3s", bankDeltaLabel(3_000L))
        assertEquals("−3s", bankDeltaLabel(-3_000L))
        assertEquals("+0.5s", bankDeltaLabel(500L))
        assertEquals("−2.5s", bankDeltaLabel(-2_500L))
        assertEquals("+0s", bankDeltaLabel(0L))
    }

    @Test
    fun `practice bank floor label survives sign-derived correct flag`() {
        // Header derives correct from delta >= 0; a floored wrong answer
        // has delta 0 and used to read "0s" instead of "Floor 5s".
        assertEquals(
            "Floor 5s",
            practiceBankDeltaLabel(
                appliedMs = 0L, correct = true,
                bankAfterMs = PRACTICE_BANK_FLOOR_MS, maxBankMs = 45_000L,
            ),
        )
        assertEquals(
            "Bank full",
            practiceBankDeltaLabel(
                appliedMs = 0L, correct = true,
                bankAfterMs = 45_000L, maxBankMs = 45_000L,
            ),
        )
    }

    // --- Practice hints are visible ------------------------------------------

    @Test
    fun `hint message with no verdict renders as neutral feedback`() {
        assertEquals(
            PracticeFeedbackKind.Neutral,
            practiceFeedbackKind(correct = null, message = "Make a ten first"),
        )
        assertEquals(
            PracticeFeedbackKind.Hidden,
            practiceFeedbackKind(correct = null, message = ""),
        )
        assertEquals(
            PracticeFeedbackKind.Correct,
            practiceFeedbackKind(correct = true, message = "✓ 85"),
        )
        assertEquals(
            PracticeFeedbackKind.Wrong,
            practiceFeedbackKind(correct = false, message = "✗ Answer 85"),
        )
    }

    @Test
    fun `root hint covers cube roots`() {
        assertFalse(abilityHint(AbilityPreset.ROOT).contains("× itself"))
        assertTrue(abilityHint(AbilityPreset.ROOT).isNotBlank())
    }

    // --- How-to / meta accuracy ----------------------------------------------

    @Test
    fun `ability how-to examples are real presets with right answers`() {
        // Percentages are a Drills family; Ability never serves them.
        assertTrue(ABILITY_HOW_TO_CHIPS.none { it.contains('%') })
        assertTrue(ABILITY_HOW_TO_CARDS.none { it.first.contains('%') })
        assertEquals(
            listOf("√144" to "12", "6²+8²" to "100", "9²" to "81"),
            ABILITY_HOW_TO_CARDS,
        )
        assertEquals(100, 6 * 6 + 8 * 8)
    }

    @Test
    fun `ability meta does not promise harder means bigger points`() {
        val rules = GAME_META.getValue("ability").rules
        assertTrue(rules.none { it.contains("Harder = bigger") })
        assertTrue(rules.any { it.contains("Fast = bigger") })
    }

    // --- Question sizing -------------------------------------------------------

    @Test
    fun `long questions shrink instead of wrapping`() {
        assertEquals(76, questionFontSp("47 × 6".length))
        assertEquals(52, questionFontSp("2999 − 19 × 49".length))
        assertEquals(40, questionFontSp("Largest prime factor of 2400".length))
        assertEquals(56, questionFontSp("47 × 6".length, compact = true))
        assertEquals(40, questionFontSp("Largest prime factor of 2400".length, compact = true))
    }

    // --- Drills sign-mismatch hold ----------------------------------------------

    @Test
    fun `drill auto-submit holds sign mismatch until minus toggle`() {
        assertFalse(shouldAutoSubmitDrill("12", -12)) // digits first: held
        assertTrue(shouldAutoSubmitDrill("-12", -12)) // after toggle: judged
        assertTrue(shouldAutoSubmitDrill("-13", -12))
        assertFalse(shouldAutoSubmitDrill("-12", 12))
        assertTrue(shouldAutoSubmitDrill("13", 12))
        assertFalse(shouldAutoSubmitDrill("1", 12))
        assertTrue(shouldAutoSubmitDrill("0", 0))
        assertFalse(shouldAutoSubmitDrill("", 12))
        assertFalse(shouldAutoSubmitDrill("-", -12))
    }

    // --- Difficulty actually changes content -------------------------------------

    @Test
    fun `easy sprint and ability content stays in the gentle band`() {
        val sprint = SprintGenerator(2400, 99L, BoutDifficulty.EASY)
        repeat(200) {
            assertTrue(sprint.next().preset in setOf(Preset.ADD, Preset.SUB))
        }
        val ability = AbilityGenerator(2400, 99L, difficulty = BoutDifficulty.EASY)
        repeat(200) {
            assertTrue(
                ability.next().preset !in setOf(
                    AbilityPreset.PF, AbilityPreset.SOS, AbilityPreset.LCM,
                ),
            )
        }
    }

    @Test
    fun `anzan practice difficulty changes count and pace`() {
        val easy = anzanPracticeConfig(BoutDifficulty.EASY)
        val standard = anzanPracticeConfig(BoutDifficulty.STANDARD)
        val hard = anzanPracticeConfig(BoutDifficulty.HARD)
        assertTrue(easy.count < standard.count)
        assertTrue(standard.count < hard.count)
        assertTrue(easy.intervalMs > standard.intervalMs)
        assertTrue(standard.intervalMs > hard.intervalMs)
    }
}
