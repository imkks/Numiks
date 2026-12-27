package com.imkks.pidangal.games.seedhi

import com.imkks.pidangal.domain.Economy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SeedhiLadderTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 25)
    private val tomorrow: LocalDate = today.plusDays(1)

    @Test
    fun `rotation is gentle first and club finale is queens`() {
        // Row 12: Flip -> Sudoku -> Tango -> Zip -> Queens, repeated.
        val types = (1..10).map { SeedhiLadder.levelDef(it).type }
        assertEquals(
            listOf(
                SeedhiPuzzleType.FLIP_MATCH, SeedhiPuzzleType.SUDOKU_MINI, SeedhiPuzzleType.TANGO,
                SeedhiPuzzleType.ZIP, SeedhiPuzzleType.QUEENS,
                SeedhiPuzzleType.FLIP_MATCH, SeedhiPuzzleType.SUDOKU_MINI, SeedhiPuzzleType.TANGO,
                SeedhiPuzzleType.ZIP, SeedhiPuzzleType.QUEENS,
            ),
            types,
        )
        assertEquals(SeedhiPuzzleType.FLIP_MATCH, SeedhiLadder.levelDef(11).type)
        assertTrue(SeedhiLadder.levelDef(10).isClubFinale)
        assertTrue(SeedhiLadder.levelDef(20).isClubFinale)
        assertFalse(SeedhiLadder.levelDef(11).isClubFinale)
        assertEquals(1, SeedhiLadder.levelDef(10).club)
        assertEquals(2, SeedhiLadder.levelDef(11).club)
        assertEquals(10, SeedhiLadder.levelDef(10).levelInClub)
        assertEquals(1, SeedhiLadder.levelDef(11).levelInClub)
    }

    @Test
    fun `grid sizes scale with club and cap`() {
        // Queens (levels 5, 10, 15, ...): 4x4 Club 1 first half (row 13),
        // 5x5 second half, then 6, 7, 8 capped.
        assertEquals(4, SeedhiLadder.levelDef(5).gridSize)
        assertEquals(5, SeedhiLadder.levelDef(10).gridSize)
        assertEquals(6, SeedhiLadder.levelDef(15).gridSize)
        assertEquals(7, SeedhiLadder.levelDef(25).gridSize)
        assertEquals(8, SeedhiLadder.levelDef(35).gridSize)
        assertEquals(8, SeedhiLadder.levelDef(105).gridSize)
        // Tango (levels 3, 8, ...): 4x4 through Club 2, 6x6 Club 3, 8x8 Club 4+.
        assertEquals(4, SeedhiLadder.levelDef(3).gridSize)
        assertEquals(4, SeedhiLadder.levelDef(13).gridSize)
        assertEquals(4, SeedhiLadder.levelDef(18).gridSize)
        assertEquals(6, SeedhiLadder.levelDef(23).gridSize)
        assertEquals(8, SeedhiLadder.levelDef(33).gridSize)
        // Zip (levels 4, 9, ...): 4x4 Club 1 first half, 5x5 second, 8 capped.
        assertEquals(4, SeedhiLadder.levelDef(4).gridSize)
        assertEquals(5, SeedhiLadder.levelDef(9).gridSize)
        assertEquals(8, SeedhiLadder.levelDef(34).gridSize)
        // Sudoku Mini (levels 2, 7, 12, 17): 4x4 through Club 2 first half,
        // 6x6 from Club 2 second half (row 14 stagger).
        assertEquals(4, SeedhiLadder.levelDef(2).gridSize)
        assertEquals(4, SeedhiLadder.levelDef(12).gridSize)
        assertEquals(6, SeedhiLadder.levelDef(17).gridSize)
        // Flip Match pairs grow 6 -> 8 -> 10 -> 12 and grids stay even.
        assertEquals(6, SeedhiLadder.levelDef(1).pairs)
        assertEquals(8, SeedhiLadder.levelDef(11).pairs)
        assertEquals(10, SeedhiLadder.levelDef(21).pairs)
        assertEquals(12, SeedhiLadder.levelDef(31).pairs)
        for (level in 1..200) {
            val def = SeedhiLadder.levelDef(level)
            assertTrue(def.difficulty in 1..5)
            if (def.type == SeedhiPuzzleType.FLIP_MATCH) {
                assertEquals(0, def.rows * def.cols % 2)
            }
        }
        assertEquals(1, SeedhiLadder.levelDef(1).difficulty)
        assertEquals(5, SeedhiLadder.levelDef(41).difficulty)
        assertEquals(5, SeedhiLadder.levelDef(500).difficulty)
    }

    @Test
    fun `puzzles per level shrink early clubs`() {
        // Row 11: Clubs 1-2 -> 3, Clubs 3-4 -> 4, Club 5+ -> 5.
        assertEquals(3, SeedhiLadder.puzzlesPerLevel(1))
        assertEquals(3, SeedhiLadder.puzzlesPerLevel(2))
        assertEquals(4, SeedhiLadder.puzzlesPerLevel(3))
        assertEquals(4, SeedhiLadder.puzzlesPerLevel(4))
        assertEquals(5, SeedhiLadder.puzzlesPerLevel(5))
        assertEquals(5, SeedhiLadder.puzzlesPerLevel(9))
        assertEquals(3, SeedhiLadder.levelDef(1).puzzles)
        assertEquals(3, SeedhiLadder.levelDef(20).puzzles)
        assertEquals(4, SeedhiLadder.levelDef(21).puzzles)
        assertEquals(5, SeedhiLadder.levelDef(41).puzzles)
        // Club 1 is 30 puzzles total, not 50.
        assertEquals(30, (1..10).sumOf { SeedhiLadder.levelDef(it).puzzles })
    }

    @Test
    fun `legacy puzzle index past new level length completes the level`() {
        // Existing user mid-Club-1 at puzzleIdx 4 of the old 5: the next
        // solve/skip completes the level instead of stranding progress.
        val solved = SeedhiLadder.onSolve(SeedhiState(level = 1, puzzleIdx = 4), today)
        assertTrue(solved.levelCompleted)
        assertEquals(2, solved.state.level)
        assertEquals(0, solved.state.puzzleIdx)
        val skipped = SeedhiLadder.onSkip(SeedhiState(level = 3, puzzleIdx = 3), today, piesBalance = 0)
        assertTrue(skipped.levelCompleted)
        assertEquals(4, skipped.state.level)
    }

    @Test
    fun `seeds are deterministic and distinct per level and puzzle`() {
        assertEquals(SeedhiLadder.seedForLevel(7), SeedhiLadder.seedForLevel(7))
        assertEquals(SeedhiLadder.puzzleSeed(7, 3), SeedhiLadder.puzzleSeed(7, 3))
        val levelSeeds = (1..100).map { SeedhiLadder.seedForLevel(it) }
        assertEquals(100, levelSeeds.toSet().size)
        val puzzleSeeds = (0 until SeedhiLadder.levelDef(7).puzzles)
            .map { SeedhiLadder.puzzleSeed(7, it) }
        assertEquals(SeedhiLadder.levelDef(7).puzzles, puzzleSeeds.toSet().size)
        assertNotEquals(SeedhiLadder.puzzleSeed(7, 0), SeedhiLadder.puzzleSeed(8, 0))
    }

    @Test
    fun `solve advances puzzle then level and pays combo XP`() {
        var state = SeedhiState()
        val xp = mutableListOf<Int>()
        // Club 1 level = 3 puzzles (row 11).
        repeat(3) { i ->
            val result = SeedhiLadder.onSolve(state, today)
            xp.add(result.xpAwarded)
            assertEquals(i + 1, result.comboAfter)
            assertEquals(i == 2, result.levelCompleted)
            assertFalse(result.clubCompleted)
            assertEquals(0, result.piesAwarded)
            assertNull(result.piesKey)
            state = result.state
        }
        // Streak 1,2 -> x1; 3 -> x2. Base 15 XP.
        assertEquals(listOf(15, 15, 30), xp)
        assertEquals(2, state.level)
        assertEquals(0, state.puzzleIdx)
        assertEquals(3, state.combo)
        // Two more solves reach the x3 step.
        state = SeedhiLadder.onSolve(state, today).state
        state = SeedhiLadder.onSolve(state, today).state
        assertEquals(5, state.combo)
        // Combo keeps paying x3 while the streak lives.
        val next = SeedhiLadder.onSolve(state, today)
        assertEquals(3, next.comboMultiplier)
        assertEquals(45, next.xpAwarded)
        assertEquals(Economy.SEEDHI_SOLVE_XP * 3, next.xpAwarded)
    }

    @Test
    fun `combo resets next day but not same day`() {
        val state = SeedhiState(level = 3, puzzleIdx = 2, combo = 4, lastSolveDate = today.toString())
        assertEquals(4, SeedhiLadder.effectiveCombo(state, today))
        assertEquals(0, SeedhiLadder.effectiveCombo(state, tomorrow))
        val sameDay = SeedhiLadder.onSolve(state, today)
        assertEquals(5, sameDay.comboAfter)
        assertEquals(3, sameDay.comboMultiplier)
        val nextDay = SeedhiLadder.onSolve(state, tomorrow)
        assertEquals(1, nextDay.comboAfter)
        assertEquals(1, nextDay.comboMultiplier)
        assertEquals(15, nextDay.xpAwarded)
        assertEquals(tomorrow.toString(), nextDay.state.lastSolveDate)
    }

    @Test
    fun `finishing club finale pays 75 pies once with stable key`() {
        val state = SeedhiState(
            level = 10,
            puzzleIdx = SeedhiLadder.levelDef(10).puzzles - 1,
            combo = 2,
            lastSolveDate = today.toString(),
        )
        val result = SeedhiLadder.onSolve(state, today)
        assertTrue(result.levelCompleted)
        assertTrue(result.clubCompleted)
        assertEquals(75, result.piesAwarded)
        assertEquals(Economy.SEEDHI_CLUB_COMPLETE_PIES, result.piesAwarded)
        assertEquals("seedhi:club:1:complete", result.piesKey)
        assertEquals(11, result.state.level)
        assertEquals(0, result.state.puzzleIdx)
        // XP key is per-puzzle and stable for ledger idempotency.
        assertEquals("seedhi:xp:10:2", result.xpKey)
        // Mid-club level completion pays no Pies.
        val mid = SeedhiLadder.onSolve(
            SeedhiState(level = 9, puzzleIdx = SeedhiLadder.levelDef(9).puzzles - 1),
            today,
        )
        assertTrue(mid.levelCompleted)
        assertFalse(mid.clubCompleted)
        assertEquals(0, mid.piesAwarded)
    }

    @Test
    fun `club 1 gets two free hints then paid, rejected when broke`() {
        var state = SeedhiState()
        assertEquals(2, SeedhiLadder.freeHintsPerPuzzle(1))
        assertEquals(1, SeedhiLadder.freeHintsPerPuzzle(2))
        assertEquals(0, SeedhiLadder.nextHintCost(state))
        val free = SeedhiLadder.onHint(state, piesBalance = 0)
        assertTrue(free.accepted)
        assertTrue(free.freeHint)
        assertEquals(0, free.piesSpent)
        state = free.state
        // Second Club 1 hint is still free (row 20).
        assertEquals(0, SeedhiLadder.nextHintCost(state))
        state = SeedhiLadder.onHint(state, piesBalance = 0).state
        assertEquals(Economy.SEEDHI_HINT_COST_PIES, SeedhiLadder.nextHintCost(state))
        // Outside Club 1 only the first hint is free.
        assertEquals(
            Economy.SEEDHI_HINT_COST_PIES,
            SeedhiLadder.nextHintCost(SeedhiState(level = 11, hintsUsed = 1)),
        )

        val paid = SeedhiLadder.onHint(state, piesBalance = Economy.SEEDHI_HINT_COST_PIES)
        assertTrue(paid.accepted)
        assertFalse(paid.freeHint)
        assertEquals(Economy.SEEDHI_HINT_COST_PIES, paid.piesSpent)
        assertEquals(3, paid.state.hintsUsed)

        val broke = SeedhiLadder.onHint(state, piesBalance = Economy.SEEDHI_HINT_COST_PIES - 1)
        assertFalse(broke.accepted)
        assertEquals(state, broke.state)
        assertEquals(0, broke.piesSpent)

        // Solving resets the free hint for the next puzzle.
        val solved = SeedhiLadder.onSolve(paid.state, today)
        assertEquals(0, solved.state.hintsUsed)
        assertEquals(0, SeedhiLadder.nextHintCost(solved.state))
    }

    @Test
    fun `five free skips a day then paid, counter rolls over`() {
        var state = SeedhiState(combo = 3, lastSolveDate = today.toString())
        repeat(SeedhiLadder.FREE_SKIPS_PER_DAY) { i ->
            assertEquals(0, SeedhiLadder.nextSkipCost(state, today))
            val result = SeedhiLadder.onSkip(state, today, piesBalance = 0)
            assertTrue(result.accepted)
            assertTrue(result.freeSkip)
            assertEquals(0, result.piesSpent)
            assertEquals(SeedhiLadder.FREE_SKIPS_PER_DAY - i - 1, result.freeSkipsRemainingToday)
            assertEquals(0, result.state.combo) // skip resets combo
            state = result.state
        }
        // Sixth skip today costs Pies and is rejected without balance.
        assertEquals(Economy.EXTRA_SKIP_COST_PIES, SeedhiLadder.nextSkipCost(state, today))
        assertEquals(Economy.EXTRA_SKIP_COST_PIES, SeedhiLadder.nextSkipCost(state, today))
        val broke = SeedhiLadder.onSkip(state, today, piesBalance = Economy.EXTRA_SKIP_COST_PIES - 1)
        assertFalse(broke.accepted)
        assertEquals(state, broke.state)

        val paid = SeedhiLadder.onSkip(state, today, piesBalance = Economy.EXTRA_SKIP_COST_PIES)
        assertTrue(paid.accepted)
        assertFalse(paid.freeSkip)
        assertEquals(Economy.EXTRA_SKIP_COST_PIES, paid.piesSpent)
        assertEquals(state, paid.previousState) // undo restores this

        // Tomorrow the free allowance is back.
        assertEquals(
            SeedhiLadder.FREE_SKIPS_PER_DAY,
            SeedhiLadder.freeSkipsRemaining(paid.state, tomorrow),
        )
        val nextDay = SeedhiLadder.onSkip(paid.state, tomorrow, piesBalance = 0)
        assertTrue(nextDay.accepted)
        assertTrue(nextDay.freeSkip)
        assertEquals(tomorrow.toString(), nextDay.state.skipsDate)
        assertEquals(1, nextDay.state.skipsUsed)
    }

    @Test
    fun `skip advances like solve without XP and can finish a club`() {
        val state = SeedhiState(
            level = 20,
            puzzleIdx = SeedhiLadder.levelDef(20).puzzles - 1,
            combo = 4,
            hintsUsed = 2,
            lastSolveDate = today.toString(),
        )
        val result = SeedhiLadder.onSkip(state, today, piesBalance = 0)
        assertTrue(result.accepted)
        assertTrue(result.levelCompleted)
        assertTrue(result.clubCompleted)
        assertEquals(75, result.piesAwarded)
        assertEquals("seedhi:club:2:complete", result.piesKey)
        assertEquals(21, result.state.level)
        assertEquals(0, result.state.puzzleIdx)
        assertEquals(0, result.state.combo)
        assertEquals(0, result.state.hintsUsed)
    }

    @Test
    fun `combo multiplier steps at 3 and 5`() {
        assertEquals(1, SeedhiLadder.comboMultiplier(0))
        assertEquals(1, SeedhiLadder.comboMultiplier(1))
        assertEquals(1, SeedhiLadder.comboMultiplier(2))
        assertEquals(2, SeedhiLadder.comboMultiplier(3))
        assertEquals(2, SeedhiLadder.comboMultiplier(4))
        assertEquals(3, SeedhiLadder.comboMultiplier(5))
        assertEquals(3, SeedhiLadder.comboMultiplier(50))
    }
}
