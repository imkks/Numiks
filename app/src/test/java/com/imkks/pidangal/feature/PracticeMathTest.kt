package com.imkks.pidangal.feature

import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.games.blitz.AbilityPreset
import com.imkks.pidangal.games.blitz.AbilityQuestion
import com.imkks.pidangal.games.sprint.Op
import com.imkks.pidangal.games.sprint.Preset
import com.imkks.pidangal.games.sprint.Question
import com.imkks.pidangal.games.sprint.SprintGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeMathTest {

    // --- Difficulty → content level -------------------------------------

    @Test
    fun `easy practice is always band 1, standard and hard step up`() {
        for (game in listOf("sprint", "ability", "timebank", "fastest", "flash_anzan")) {
            val easy = practiceContentRating(game, BoutDifficulty.EASY)
            assertTrue("$game easy $easy", easy < 1200)
            assertEquals(1, SprintGenerator.difficultyBandFor(easy))
        }
        // Sprint-shaped games: band 2 standard, band 3 hard.
        for (game in listOf("sprint", "timebank", "fastest")) {
            assertEquals(1400, practiceContentRating(game, BoutDifficulty.STANDARD))
            assertEquals(2, SprintGenerator.difficultyBandFor(1400))
            assertEquals(1600, practiceContentRating(game, BoutDifficulty.HARD))
            assertEquals(3, SprintGenerator.difficultyBandFor(1600))
        }
        // Ability standard reaches band 3 so all ten presets unlock.
        assertEquals(1700, practiceContentRating("ability", BoutDifficulty.STANDARD))
        assertEquals(3, SprintGenerator.difficultyBandFor(1700))
        assertEquals(1900, practiceContentRating("ability", BoutDifficulty.HARD))
    }

    // --- Auto-submit & formatting ---------------------------------------

    @Test
    fun `auto submit fires on exact match or full digit count only`() {
        assertFalse(shouldAutoSubmitPractice("", 85))
        assertFalse(shouldAutoSubmitPractice("-", -12))
        assertFalse(shouldAutoSubmitPractice("8", 85))
        assertTrue(shouldAutoSubmitPractice("85", 85))
        assertTrue(shouldAutoSubmitPractice("83", 85)) // full length, wrong: judged
        assertFalse(shouldAutoSubmitPractice("-5", -12))
        assertTrue(shouldAutoSubmitPractice("-12", -12))
        assertTrue(shouldAutoSubmitPractice("7", 7))
    }

    @Test
    fun `time formatting is short and stable`() {
        assertEquals("2.1s", formatSolveSeconds(2_100L))
        assertEquals("0.0s", formatSolveSeconds(-50L))
        assertEquals("0:00", formatPracticeClock(0L))
        assertEquals("1:23", formatPracticeClock(83_000L))
        assertEquals("12:05", formatPracticeClock(725_000L))
    }

    // --- Time Bank practice bank ----------------------------------------

    @Test
    fun `bank adds 3s correct and removes 3s wrong`() {
        assertEquals(28_000L to 3_000L, practiceBankAfterAnswer(25_000L, true, 45_000L))
        assertEquals(22_000L to -3_000L, practiceBankAfterAnswer(25_000L, false, 45_000L))
    }

    @Test
    fun `bank never busts - wrong answers floor at 5s`() {
        // 6s bank, wrong: only 1s actually applied, lands on the floor.
        assertEquals(5_000L to -1_000L, practiceBankAfterAnswer(6_000L, false, 45_000L))
        // Already floored: wrong answer costs nothing, never game over.
        assertEquals(5_000L to 0L, practiceBankAfterAnswer(5_000L, false, 45_000L))
        // Correct from the floor climbs again.
        assertEquals(8_000L to 3_000L, practiceBankAfterAnswer(5_000L, true, 45_000L))
        assertEquals("Floor 5s", practiceBankDeltaLabel(0L, false, 5_000L, 45_000L))
    }

    @Test
    fun `bank caps at max and reports the applied delta`() {
        assertEquals(45_000L to 1_000L, practiceBankAfterAnswer(44_000L, true, 45_000L))
        assertEquals(45_000L to 0L, practiceBankAfterAnswer(45_000L, true, 45_000L))
        assertEquals("Bank full", practiceBankDeltaLabel(0L, true, 45_000L, 45_000L))
        assertEquals("+3s", practiceBankDeltaLabel(3_000L, true, 28_000L, 45_000L))
        assertEquals("−3s", practiceBankDeltaLabel(-3_000L, false, 22_000L, 45_000L))
        assertEquals("+1.2s", practiceBankDeltaLabel(1_234L, true, 45_000L, 45_000L))
    }

    @Test
    fun `bank drains in real time down to the floor and stops`() {
        assertEquals(30_000L, practiceBankDrained(30_000L, 0L, 0L, 45_000L))
        assertEquals(20_000L, practiceBankDrained(30_000L, 0L, 10_000L, 45_000L))
        // Long think: sits on the floor forever, never zero.
        assertEquals(5_000L, practiceBankDrained(30_000L, 0L, 600_000L, 45_000L))
        assertEquals("28s", bankSecondsLabel(27_200L))
        assertEquals("5s", bankSecondsLabel(5_000L))
    }

    // --- Fastest Finger options ------------------------------------------

    @Test
    fun `options are four distinct near misses including the answer`() {
        for (answer in listOf(0, 3, 7, 42, 85, 100, 378, 1_000)) {
            for (seed in 1L..20L) {
                val options = fastestOptions(answer, seed)
                assertEquals("answer $answer seed $seed", 4, options.size)
                assertEquals(4, options.toSet().size)
                assertTrue(answer in options)
                assertTrue(options.all { it >= 0 })
                for (option in options) {
                    if (option == answer) continue
                    val near = kotlin.math.abs(option - answer) <= 100 ||
                        option == transposedDigits(answer)
                    assertTrue("$option too far from $answer", near)
                }
            }
        }
    }

    @Test
    fun `options are deterministic per seed and hint eliminates a wrong one`() {
        assertEquals(fastestOptions(85, 42L), fastestOptions(85, 42L))
        val options = fastestOptions(85, 42L)
        val eliminated = pickEliminatedOption(options, 85)
        assertTrue(eliminated != null && eliminated != 85 && eliminated in options)
        assertEquals(74, transposedDigits(47))
        assertEquals(null, transposedDigits(7))
        assertEquals(null, transposedDigits(11))
    }

    // --- Flash Anzan ------------------------------------------------------

    @Test
    fun `anzan difficulty ladder is count and speed, single digits`() {
        val easy = anzanPracticeConfig(BoutDifficulty.EASY)
        val standard = anzanPracticeConfig(BoutDifficulty.STANDARD)
        val hard = anzanPracticeConfig(BoutDifficulty.HARD)
        assertEquals(6, easy.count)
        assertEquals(8, standard.count)
        assertEquals(10, hard.count)
        assertTrue(easy.intervalMs > standard.intervalMs)
        assertTrue(standard.intervalMs > hard.intervalMs)
        assertTrue(listOf(easy, standard, hard).all { it.digits == 1 && !it.allowNegatives })
    }

    @Test
    fun `reduced motion flashes longer`() {
        val config = anzanPracticeConfig(BoutDifficulty.STANDARD)
        assertEquals(config.intervalMs, anzanFlashMs(config, reducedMotion = false))
        assertTrue(anzanFlashMs(config, reducedMotion = true) > config.intervalMs)
    }

    @Test
    fun `anzan breakdown shows the equation and running totals`() {
        assertEquals("7+4+9=20", anzanBreakdown(listOf(7, 4, 9)))
        assertEquals("12−5+9=16", anzanBreakdown(listOf(12, -5, 9)))
        assertEquals("7 → 11 → 20", anzanRunningTotals(listOf(7, 4, 9)))
        assertEquals("7   4   −2", anzanListText(listOf(7, 4, -2)))
    }

    // --- Breakdowns & hints ------------------------------------------------

    private fun sprintQuestion(
        text: String,
        answer: Int,
        preset: Preset,
        operands: List<Int>,
        ops: List<Op>,
    ) = Question(text, answer, preset, parMs = 2_800L, difficulty = 2, operands, ops)

    @Test
    fun `sprint breakdowns teach a split for every preset`() {
        assertEquals(
            "47+3=50 → +35=85",
            sprintBreakdown(sprintQuestion("47 + 38", 85, Preset.ADD, listOf(47, 38), listOf(Op.ADD))),
        )
        assertEquals(
            "52-30=22 → -7=15",
            sprintBreakdown(sprintQuestion("52 - 37", 15, Preset.SUB, listOf(52, 37), listOf(Op.SUB))),
        )
        assertEquals(
            "27×10=270 → +27×4=108 → 378",
            sprintBreakdown(sprintQuestion("27 × 14", 378, Preset.MULT, listOf(27, 14), listOf(Op.MULT))),
        )
        assertEquals(
            "936÷24=39 · 24×39=936",
            sprintBreakdown(sprintQuestion("936 ÷ 24", 39, Preset.DIV, listOf(936, 24), listOf(Op.DIV))),
        )
        // BODMAS: multiplication step first.
        assertEquals(
            "6 × 7 = 42 → 15 + 42 = 57",
            sprintBreakdown(
                sprintQuestion(
                    "15 + 6 × 7", 57, Preset.MIXED,
                    listOf(15, 6, 7), listOf(Op.ADD, Op.MULT),
                ),
            ),
        )
        assertEquals(
            "Make a ten first",
            sprintHint(sprintQuestion("47 + 38", 85, Preset.ADD, listOf(47, 38), listOf(Op.ADD))),
        )
        assertEquals(
            "× ÷ before + −",
            sprintHint(
                sprintQuestion(
                    "15 + 6 × 7", 57, Preset.MIXED,
                    listOf(15, 6, 7), listOf(Op.ADD, Op.MULT),
                ),
            ),
        )
    }

    private fun abilityQuestion(
        preset: AbilityPreset,
        answer: Int,
        operands: List<Int>,
        operator: String = "",
    ) = AbilityQuestion("q", answer, preset, parMs = 3_000L, difficulty = 3, operands, operator)

    @Test
    fun `ability breakdowns name each preset method`() {
        assertEquals(
            "48=12×4 · 36=12×3 → HCF 12",
            abilityBreakdown(abilityQuestion(AbilityPreset.HCF, 12, listOf(48, 36))),
        )
        assertEquals(
            "12×3=36 · 18×2=36 → LCM 36",
            abilityBreakdown(abilityQuestion(AbilityPreset.LCM, 36, listOf(12, 18))),
        )
        assertEquals(
            "12²=144",
            abilityBreakdown(abilityQuestion(AbilityPreset.ROOT, 12, listOf(144, 2))),
        )
        assertEquals(
            "8³=512",
            abilityBreakdown(abilityQuestion(AbilityPreset.ROOT, 8, listOf(512, 3))),
        )
        assertEquals(
            "5×5×5=125",
            abilityBreakdown(abilityQuestion(AbilityPreset.EXPO, 125, listOf(5, 3))),
        )
        assertEquals(
            "6²+8²=36+64=100",
            abilityBreakdown(abilityQuestion(AbilityPreset.SOS, 100, listOf(6, 8))),
        )
        assertEquals(
            "84=2×2×3×7 → largest 7",
            abilityBreakdown(abilityQuestion(AbilityPreset.PF, 7, listOf(84))),
        )
        assertEquals(
            "17=3×5+2 → remainder 2",
            abilityBreakdown(abilityQuestion(AbilityPreset.MOD, 2, listOf(17, 5))),
        )
        // Every preset has a hint and a non-blank breakdown shape.
        for (preset in AbilityPreset.entries) {
            assertTrue(preset.name, abilityHint(preset).isNotBlank())
        }
    }
}
