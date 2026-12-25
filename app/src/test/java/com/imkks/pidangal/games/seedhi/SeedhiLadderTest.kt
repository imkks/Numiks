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
    fun `rotation cycles all five types and club finale is flip match`() {
        val types = (1..10).map { SeedhiLadder.levelDef(it).type }
        assertEquals(
            listOf(
                SeedhiPuzzleType.QUEENS, SeedhiPuzzleType.TANGO, SeedhiPuzzleType.ZIP,
                SeedhiPuzzleType.SUDOKU_MINI, SeedhiPuzzleType.FLIP_MATCH,
                SeedhiPuzzleType.QUEENS, SeedhiPuzzleType.TANGO, SeedhiPuzzleType.ZIP,
                SeedhiPuzzleType.SUDOKU_MINI, SeedhiPuzzleType.FLIP_MATCH,
            ),
            types,
        )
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
        // Queens 5 -> 8 across clubs 1..4, then capped.
        assertEquals(5, SeedhiLadder.levelDef(1).gridSize)
        assertEquals(6, SeedhiLadder.levelDef(11).gridSize)
        assertEquals(7, SeedhiLadder.levelDef(21).gridSize)
        assertEquals(8, SeedhiLadder.levelDef(31).gridSize)
        assertEquals(8, SeedhiLadder.levelDef(101).gridSize)
        // Tango stays even: 4, 6, 6, 8.
        assertEquals(4, SeedhiLadder.levelDef(2).gridSize)
        assertEquals(6, SeedhiLadder.levelDef(12).gridSize)
        assertEquals(6, SeedhiLadder.levelDef(22).gridSize)
        assertEquals(8, SeedhiLadder.levelDef(32).gridSize)
        // Zip 5 -> 8; Sudoku-mini 4 -> 6.
        assertEquals(5, SeedhiLadder.levelDef(3).gridSize)
        assertEquals(8, SeedhiLadder.levelDef(33).gridSize)
        assertEquals(4, SeedhiLadder.levelDef(4).gridSize)
        assertEquals(6, SeedhiLadder.levelDef(14).gridSize)
        // Flip Match pairs grow 6 -> 8 -> 10 -> 12 and grids stay even.
        assertEquals(6, SeedhiLadder.levelDef(5).pairs)
        assertEquals(8, SeedhiLadder.levelDef(15).pairs)
        assertEquals(10, SeedhiLadder.levelDef(25).pairs)
        assertEquals(12, SeedhiLadder.levelDef(35).pairs)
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
    fun `seeds are deterministic and distinct per level and puzzle`() {
        assertEquals(SeedhiLadder.seedForLevel(7), SeedhiLadder.seedForLevel(7))
        assertEquals(SeedhiLadder.puzzleSeed(7, 3), SeedhiLadder.puzzleSeed(7, 3))
        val levelSeeds = (1..100).map { SeedhiLadder.seedForLevel(it) }
        assertEquals(100, levelSeeds.toSet().size)
        val puzzleSeeds = (0 until SeedhiLadder.PUZZLES_PER_LEVEL)
            .map { SeedhiLadder.puzzleSeed(7, it) }
        assertEquals(SeedhiLadder.PUZZLES_PER_LEVEL, puzzleSeeds.toSet().size)
        assertNotEquals(SeedhiLadder.puzzleSeed(7, 0), SeedhiLadder.puzzleSeed(8, 0))
    }

    @Test
    fun `solve advances puzzle then level and pays combo XP`() {
        var state = SeedhiState()
        val xp = mutableListOf<Int>()
        repeat(SeedhiLadder.PUZZLES_PER_LEVEL) { i ->
            val result = SeedhiLadder.onSolve(state, today)
            xp.add(result.xpAwarded)
            assertEquals(i + 1, result.comboAfter)
            assertEquals(i == SeedhiLadder.PUZZLES_PER_LEVEL - 1, result.levelCompleted)
            assertFalse(result.clubCompleted)
            assertEquals(0, result.piesAwarded)
            assertNull(result.piesKey)
            state = result.state
        }
        // Streak 1,2 -> x1; 3,4 -> x2; 5 -> x3. Base 15 XP.
        assertEquals(listOf(15, 15, 30, 30, 45), xp)
        assertEquals(2, state.level)
        assertEquals(0, state.puzzleIdx)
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
            puzzleIdx = SeedhiLadder.PUZZLES_PER_LEVEL - 1,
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
        assertEquals("seedhi:xp:10:4", result.xpKey)
        // Mid-club level completion pays no Pies.
        val mid = SeedhiLadder.onSolve(
            SeedhiState(level = 9, puzzleIdx = SeedhiLadder.PUZZLES_PER_LEVEL - 1),
            today,
        )
        assertTrue(mid.levelCompleted)
        assertFalse(mid.clubCompleted)
        assertEquals(0, mid.piesAwarded)
    }

    @Test
    fun `first hint free then 20 pies, rejected when broke`() {
        var state = SeedhiState()
        assertEquals(0, SeedhiLadder.nextHintCost(state))
        val free = SeedhiLadder.onHint(state, piesBalance = 0)
        assertTrue(free.accepted)
        assertTrue(free.freeHint)
        assertEquals(0, free.piesSpent)
        state = free.state
        assertEquals(20, SeedhiLadder.nextHintCost(state))
        assertEquals(Economy.SEEDHI_HINT_COST_PIES, SeedhiLadder.nextHintCost(state))

        val paid = SeedhiLadder.onHint(state, piesBalance = 20)
        assertTrue(paid.accepted)
        assertFalse(paid.freeHint)
        assertEquals(20, paid.piesSpent)
        assertEquals(2, paid.state.hintsUsed)

        val broke = SeedhiLadder.onHint(state, piesBalance = 19)
        assertFalse(broke.accepted)
        assertEquals(state, broke.state)
        assertEquals(0, broke.piesSpent)

        // Solving resets the free hint for the next puzzle.
        val solved = SeedhiLadder.onSolve(paid.state, today)
        assertEquals(0, solved.state.hintsUsed)
        assertEquals(0, SeedhiLadder.nextHintCost(solved.state))
    }

    @Test
    fun `five free skips a day then 30 pies, counter rolls over`() {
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
        // Sixth skip today costs 30 and is rejected without balance.
        assertEquals(30, SeedhiLadder.nextSkipCost(state, today))
        assertEquals(Economy.EXTRA_SKIP_COST_PIES, SeedhiLadder.nextSkipCost(state, today))
        val broke = SeedhiLadder.onSkip(state, today, piesBalance = 29)
        assertFalse(broke.accepted)
        assertEquals(state, broke.state)

        val paid = SeedhiLadder.onSkip(state, today, piesBalance = 30)
        assertTrue(paid.accepted)
        assertFalse(paid.freeSkip)
        assertEquals(30, paid.piesSpent)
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
            puzzleIdx = SeedhiLadder.PUZZLES_PER_LEVEL - 1,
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
