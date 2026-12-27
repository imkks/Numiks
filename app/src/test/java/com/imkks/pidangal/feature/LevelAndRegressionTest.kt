package com.imkks.pidangal.feature

import com.imkks.pidangal.data.DailyQuests
import com.imkks.pidangal.data.RatingScopes
import com.imkks.pidangal.domain.Economy
import com.imkks.pidangal.games.blitz.BlitzScoring
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.bots.BotSimulator
import com.imkks.pidangal.games.drills.DrillFamily
import com.imkks.pidangal.games.drills.DrillSample
import com.imkks.pidangal.games.drills.DrillSampleCodec
import com.imkks.pidangal.games.puzzle.*
import com.imkks.pidangal.games.seedhi.*
import com.imkks.pidangal.games.sprint.SprintScoring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LevelAndRegressionTest {

    @Test
    fun `sudoku 4x4 generates unique solvable puzzles across all difficulties`() {
        for (diff in SudokuDifficulty.entries) {
            for (seed in 1L..5L) {
                val puzzle = SudokuEngine.generate(SudokuSize.FOUR, diff, seed)
                assertEquals(16, puzzle.givens.size)
                assertTrue(SudokuEngine.isSolved(puzzle.solution, SudokuSize.FOUR))
                assertEquals(1, SudokuEngine.countSolutions(puzzle.givens, SudokuSize.FOUR, cap = 2))
            }
        }
    }

    @Test
    fun `kenken mult cage detects impossible upper bound before full fill`() {
        // 3-cell cage with target 24× on a 4×4 board: with 1, 1, blank, max reachable is 1*1*4 = 4 < 24.
        val cage = KenKenCage(0, listOf(0, 1, 2), target = 24, op = KenKenOp.MULT)
        val grid = listOf(1, 1, 0) + List(13) { 0 }
        assertEquals(CageState.VIOLATED, KenKenEngine.cageState(cage, grid, size = 4))
        // With 2, 3, blank, max reachable is 2*3*4 = 24 >= 24 -> INCOMPLETE.
        val feasible = listOf(2, 3, 0) + List(13) { 0 }
        assertEquals(CageState.INCOMPLETE, KenKenEngine.cageState(cage, feasible, size = 4))
    }

    @Test
    fun `seedhi levels scale difficulty across clubs 1 to 5 and intra-club halves`() {
        // Sudoku Mini levels are 2, 7, 12, 17, 22, ... (gentle-first rotation).
        // Row 14 stagger: 4x4 through Club 2 first half (Hard givens),
        // 6x6 Easy from Club 2 second half, then Med/Hard/Expert.
        val l2 = SeedhiLadder.levelDef(2)
        val l7 = SeedhiLadder.levelDef(7)
        val l12 = SeedhiLadder.levelDef(12)
        val l17 = SeedhiLadder.levelDef(17)
        val l22 = SeedhiLadder.levelDef(22)
        val l32 = SeedhiLadder.levelDef(32)
        val l42 = SeedhiLadder.levelDef(42)
        assertEquals(SudokuSize.FOUR, l2.sudokuSize())
        assertEquals(SudokuSize.FOUR, l12.sudokuSize())
        assertEquals(SudokuSize.SIX, l17.sudokuSize())
        assertEquals(SudokuDifficulty.EASY, l2.sudokuDifficulty())
        assertEquals(SudokuDifficulty.MEDIUM, l7.sudokuDifficulty())
        assertEquals(SudokuDifficulty.HARD, l12.sudokuDifficulty())
        assertEquals(SudokuDifficulty.EASY, l17.sudokuDifficulty())
        assertEquals(SudokuDifficulty.MEDIUM, l22.sudokuDifficulty())
        assertEquals(SudokuDifficulty.HARD, l32.sudokuDifficulty())
        assertEquals(SudokuDifficulty.EXPERT, l42.sudokuDifficulty())

        // Tango exact targets (rows 13-14): Club 1 6/5 then 5/5, Club 2
        // still 4x4 at 5/4 then 4/4, Club 3 opens 6x6 at 10/6.
        assertEquals(6 to 5, TangoGenerator.targetsFor(4, difficulty = 1, secondHalf = false))
        assertEquals(5 to 5, TangoGenerator.targetsFor(4, difficulty = 1, secondHalf = true))
        assertEquals(5 to 4, TangoGenerator.targetsFor(4, difficulty = 2, secondHalf = false))
        assertEquals(4 to 4, TangoGenerator.targetsFor(4, difficulty = 2, secondHalf = true))
        assertEquals(10 to 6, TangoGenerator.targetsFor(6, difficulty = 3, secondHalf = false))
        val (c3, g3) = TangoGenerator.targetsFor(6, difficulty = 3, secondHalf = false)
        val (c4, g4) = TangoGenerator.targetsFor(8, difficulty = 4, secondHalf = false)
        val (c5, g5) = TangoGenerator.targetsFor(8, difficulty = 5, secondHalf = false)
        assertTrue("Club 5 8x8 should have fewer clues than Club 4", c5 < c4 && g5 < g4)
        val tangoPuzzle = TangoGenerator.generate(6, seed = 42L, targetConstraints = c3, targetGivens = g3)
        assertEquals(1, TangoSolver.countSolutions(6, tangoPuzzle.givens, tangoPuzzle.constraints, cap = 2))

        // Zip waypoints decrease from Club 4 to Club 5 and in second half.
        assertTrue(ZipGenerator.waypointsFor(8, 5, false) < ZipGenerator.waypointsFor(8, 4, false))
        assertTrue(ZipGenerator.waypointsFor(6, 2, true) < ZipGenerator.waypointsFor(6, 2, false))

        // Flip Match mismatch delay tightens monotonically across clubs.
        assertTrue(SeedhiLadder.levelDef(41).flipMismatchDelayMs() < SeedhiLadder.levelDef(1).flipMismatchDelayMs())
    }

    @Test
    fun `arena puzzle and memory levels cover full engine ranges`() {
        // Memory levels span 1..10 across 8 tiers.
        val memLevels = (1..8).map { memoryLevelForTier(it) }
        assertEquals(1, memLevels.first())
        assertEquals(10, memLevels.last())
        assertEquals(memLevels.sorted(), memLevels)

        // Sudoku: 4x4 below 1400 (row 10), then 6x6, then 9x9.
        assertEquals(SudokuSize.FOUR to SudokuDifficulty.EASY, sudokuShapeForRating(1100))
        assertEquals(SudokuSize.FOUR to SudokuDifficulty.MEDIUM, sudokuShapeForRating(1300))
        assertEquals(SudokuSize.SIX to SudokuDifficulty.MEDIUM, sudokuShapeForRating(1500))
        assertEquals(SudokuSize.SIX to SudokuDifficulty.HARD, sudokuShapeForRating(1700))
        assertEquals(SudokuSize.NINE to SudokuDifficulty.EASY, sudokuShapeForRating(1900))
        assertEquals(SudokuSize.NINE to SudokuDifficulty.EXPERT, sudokuShapeForRating(3100))

        // Sudoku bot pace adjusts for 6x6 vs 9x9.
        val pace6 = botPaceMs("sudoku", tier = 3, rating = 1400, seed = 99L)
        val pace9 = botPaceMs("sudoku", tier = 3, rating = 2000, seed = 99L)
        assertTrue("9x9 pace ($pace9) should exceed 6x6 pace ($pace6)", pace9 > pace6 * 2)

        // KenKen spans 4x4, 5x5, and 6x6.
        assertEquals(4 to KenKenDifficulty.EASY, kenKenShapeForRating(1200))
        assertEquals(5 to KenKenDifficulty.HARD, kenKenShapeForRating(2100))
        assertEquals(6 to KenKenDifficulty.HARD, kenKenShapeForRating(2900))
    }

    @Test
    fun `ability bot simulation uses base 120 and scaled solve time`() {
        val bot = BotProfile.forTier(4)
        val par = SprintScoring.parMsFor(1700)
        val sprintEvents = BotSimulator(7L, bot).schedule(90_000, par)
        val abilityEvents = BotSimulator(7L, bot).schedule(
            durationMs = 90_000,
            parMs = par,
            basePoints = BlitzScoring.ABILITY_BASE_POINTS,
            solveScale = BlitzScoring.ABILITY_BOT_SOLVE_SCALE,
        )
        assertTrue("Ability bot should answer fewer questions than Sprint bot", abilityEvents.size < sprintEvents.size)
        assertTrue(abilityEvents.any { it.points > 0 })
    }

    @Test
    fun `placement starts vs tier 1, wins step up and losses relieve`() {
        // Row 2: game 1 vs Chotu; 2W-then-losses faces 1,2,3,2,1.
        assertEquals(1, com.imkks.pidangal.domain.placementTier(0, 0))
        assertEquals(2, com.imkks.pidangal.domain.placementTier(1, 0))
        assertEquals(3, com.imkks.pidangal.domain.placementTier(2, 0))
        assertEquals(2, com.imkks.pidangal.domain.placementTier(2, 1))
        assertEquals(1, com.imkks.pidangal.domain.placementTier(2, 2))
        assertEquals(1, com.imkks.pidangal.domain.placementTier(0, 4))
        assertEquals(8, com.imkks.pidangal.domain.placementTier(9, 0))
    }

    @Test
    fun `default bout tier applies warm-up and difficulty offset`() {
        // New player at 1000: recommended Munna (2), warm-up steps to
        // Chotu (1); Easy offsets further but floors at 1; Hard ignores
        // warm-up and steps up from the recommendation.
        assertEquals(
            1,
            defaultBoutTier(1000, 0, 0, com.imkks.pidangal.domain.BoutDifficulty.STANDARD),
        )
        assertEquals(
            1,
            defaultBoutTier(1000, 0, 0, com.imkks.pidangal.domain.BoutDifficulty.EASY),
        )
        assertEquals(
            3,
            defaultBoutTier(1000, 0, 0, com.imkks.pidangal.domain.BoutDifficulty.HARD),
        )
        assertTrue(
            isWarmUpOpponent(1000, 0, 0, com.imkks.pidangal.domain.BoutDifficulty.STANDARD),
        )
        // Established winning player: no warm-up step-down.
        assertEquals(
            false,
            isWarmUpOpponent(1400, 40, 24, com.imkks.pidangal.domain.BoutDifficulty.STANDARD),
        )
    }

    @Test
    fun `quest xp constant is positive`() {
        assertEquals(30, Economy.QUEST_XP)
    }

    @Test
    fun `rating scopes map every arena game to its category`() {
        assertEquals(RatingScopes.MATH, RatingScopes.forGame("sprint"))
        assertEquals(RatingScopes.MATH, RatingScopes.forGame("ability"))
        assertEquals(RatingScopes.MATH, RatingScopes.forGame("timebank"))
        assertEquals(RatingScopes.MATH, RatingScopes.forGame("fastest"))
        assertEquals(RatingScopes.PUZZLE, RatingScopes.forGame("sudoku"))
        assertEquals(RatingScopes.PUZZLE, RatingScopes.forGame("kenken"))
        assertEquals(RatingScopes.PUZZLE, RatingScopes.forGame("crossmath"))
        assertEquals(RatingScopes.PUZZLE, RatingScopes.forGame("math_maze"))
        assertEquals(RatingScopes.MEMORY, RatingScopes.forGame("mindsnap"))
        assertEquals(RatingScopes.MEMORY, RatingScopes.forGame("pinball_recall"))
        assertEquals(RatingScopes.MEMORY, RatingScopes.forGame("flash_anzan"))
        assertEquals(RatingScopes.STRATEGY, RatingScopes.forGame("hex"))
        assertEquals("Puzzle", RatingScopes.label(RatingScopes.PUZZLE))
    }

    @Test
    fun `drill sample codec round-trips and ignores malformed records`() {
        val samples = listOf(
            DrillSample(DrillFamily.TABLES, correct = true, ms = 1450L, parMs = 3000L),
            DrillSample(DrillFamily.PERCENTAGES, correct = false, ms = 3200L, parMs = 4500L),
            DrillSample(DrillFamily.SQUARES, correct = true, ms = 980L, parMs = 2800L),
        )
        val encoded = DrillSampleCodec.encodeAll(samples).joinToString(";")
        assertEquals(samples, DrillSampleCodec.decode(encoded))
        val noisy = "$encoded;BAD_FAMILY,1,100,2000;TABLES,1,notnum,2000;;TABLES,0,2100,3000"
        assertEquals(
            samples + DrillSample(DrillFamily.TABLES, correct = false, ms = 2100L, parMs = 3000L),
            DrillSampleCodec.decode(noisy),
        )
    }

    @Test
    fun `daily quest bonus key matches economy allDailiesKey and includes seedhi`() {
        val date = LocalDate.of(2026, 12, 26)
        assertEquals(Economy.allDailiesKey(date), DailyQuests.bonusKey(date.toString()))
        assertTrue(DailyQuests.all.any { it.id == DailyQuests.SEEDHI_3.id })
        assertEquals(3, DailyQuests.all.size)
    }
}
