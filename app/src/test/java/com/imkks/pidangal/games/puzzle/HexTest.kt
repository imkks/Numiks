package com.imkks.pidangal.games.puzzle

import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.games.bots.BotProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class HexTest {

    private fun boardWith(size: Int, first: List<Int>, second: List<Int>): List<HexCell> {
        val cells = MutableList(size * size) { HexCell.EMPTY }
        for (index in first) cells[index] = HexCell.FIRST
        for (index in second) cells[index] = HexCell.SECOND
        return cells
    }

    @Test
    fun `hex win detection - first connects top to bottom`() {
        val size = 5
        // Straight column.
        val column = (0 until size).map { it * size + 2 }
        assertEquals(HexPlayer.FIRST, HexEngine.winnerOf(size, boardWith(size, column, emptyList())))
        // Zig-zag using the (r+1, c-1) diagonal adjacency.
        val zigzag = listOf(0 * size + 3, 1 * size + 2, 2 * size + 2, 3 * size + 1, 4 * size + 1)
        assertEquals(HexPlayer.FIRST, HexEngine.winnerOf(size, boardWith(size, zigzag, emptyList())))
        // One short: no winner.
        assertNull(HexEngine.winnerOf(size, boardWith(size, column.dropLast(1), emptyList())))
        // A left-right chain does not win for FIRST.
        val row = (0 until size).map { 2 * size + it }
        assertNull(HexEngine.winnerOf(size, boardWith(size, row, emptyList())))
    }

    @Test
    fun `hex win detection - second connects left to right`() {
        val size = 7
        val row = (0 until size).map { 3 * size + it }
        assertEquals(HexPlayer.SECOND, HexEngine.winnerOf(size, boardWith(size, emptyList(), row)))
        assertNull(HexEngine.winnerOf(size, boardWith(size, emptyList(), row.drop(1))))
        assertNull(HexEngine.winnerOf(size, boardWith(size, emptyList(), emptyList())))
    }

    @Test
    fun `hex neighbours follow rhombus adjacency`() {
        // Centre of 5x5 has all six neighbours.
        assertEquals(
            setOf(1 * 5 + 2, 1 * 5 + 3, 2 * 5 + 1, 2 * 5 + 3, 3 * 5 + 1, 3 * 5 + 2),
            HexEngine.neighbours(5, 2 * 5 + 2).toSet(),
        )
        // Corners have two or three.
        assertEquals(setOf(1, 5), HexEngine.neighbours(5, 0).toSet())
        assertEquals(setOf(3, 8, 9), HexEngine.neighbours(5, 4).toSet())
    }

    @Test
    fun `hex placement, turn order and legality`() {
        var state = HexEngine.newGame(7)
        assertEquals(HexPlayer.FIRST, state.toMove)
        assertFalse(state.swapAvailable)
        assertEquals(49, HexEngine.legalMoves(state).size)

        state = HexEngine.place(state, 24)
        assertEquals(HexCell.FIRST, state.cells[24])
        assertEquals(HexPlayer.SECOND, state.toMove)
        assertTrue(state.swapAvailable)
        assertEquals(49, HexEngine.legalMoves(state).size) // 48 placements + swap

        try {
            HexEngine.place(state, 24)
            fail("placing on an occupied cell must throw")
        } catch (expected: IllegalArgumentException) {
            // expected
        }

        state = HexEngine.place(state, 0)
        assertEquals(HexPlayer.FIRST, state.toMove)
        assertFalse(state.swapAvailable)
    }

    @Test
    fun `hex swap rule mirrors the opening stone and passes turn back`() {
        var state = HexEngine.newGame(9)
        state = HexEngine.place(state, 2 * 9 + 5) // FIRST at (2,5)
        state = HexEngine.applyMove(state, HexMove.Swap)
        // Stone is now SECOND's, mirrored to (5,2); FIRST to move again.
        assertEquals(HexCell.SECOND, state.cells[5 * 9 + 2])
        assertEquals(1, state.cells.count { it != HexCell.EMPTY })
        assertEquals(HexPlayer.FIRST, state.toMove)
        assertFalse(state.swapAvailable)

        // Swap is not available twice, nor before any stone.
        try {
            HexEngine.swap(state)
            fail("second swap must throw")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            HexEngine.swap(HexEngine.newGame(9))
            fail("swap before the opening stone must throw")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun `hex connection distance basics`() {
        val size = 7
        val empty = List(size * size) { HexCell.EMPTY }
        assertEquals(size, HexEngine.connectionDistance(size, empty, HexPlayer.FIRST))
        assertEquals(size, HexEngine.connectionDistance(size, empty, HexPlayer.SECOND))
        val connected = boardWith(size, (0 until size).map { it * size + 3 }, emptyList())
        assertEquals(0, HexEngine.connectionDistance(size, connected, HexPlayer.FIRST))
        // One gap in the column: distance 1.
        val gapped = boardWith(
            size,
            (0 until size).filter { it != 3 }.map { it * size + 3 },
            emptyList(),
        )
        assertEquals(1, HexEngine.connectionDistance(size, gapped, HexPlayer.FIRST))
    }

    @Test
    fun `hex ai always plays legally at every tier and board size`() {
        for (tier in 1..8) {
            val profile = BotProfile.forTier(tier)
            for (size in HexEngine.STANDARD_SIZES) {
                var state = HexEngine.newGame(size)
                val random = Random(tier * 100L + size)
                while (!state.isFinished) {
                    val move = if (state.toMove == HexPlayer.FIRST) {
                        HexEngine.chooseMove(state, profile, seed = random.nextLong())
                    } else {
                        val empties = state.cells.indices.filter { state.cells[it] == HexCell.EMPTY }
                        HexMove.Place(empties[random.nextInt(empties.size)])
                    }
                    // applyMove throws on any illegal move — that is the assert.
                    state = HexEngine.applyMove(state, move)
                }
                assertTrue(state.winner != null)
            }
        }
    }

    @Test
    fun `hex ai takes the immediate win and blocks the immediate threat`() {
        val size = 5
        val topTier = BotProfile.forTier(8)
        // FIRST has column 0 rows 0..3; (4,0) wins now.
        val winning = HexState(
            size = size,
            cells = boardWith(size, (0..3).map { it * size }, emptyList()),
            toMove = HexPlayer.FIRST,
            moveCount = 7,
            swapAvailable = false,
        )
        assertEquals(
            HexMove.Place(4 * size),
            HexEngine.chooseMove(winning, topTier, seed = 1L),
        )
        // SECOND has row 0 cols 0..3 and threatens (0,4); FIRST must block.
        val threatened = HexState(
            size = size,
            cells = boardWith(size, emptyList(), (0..3).toList()),
            toMove = HexPlayer.FIRST,
            moveCount = 7,
            swapAvailable = false,
        )
        assertEquals(
            HexMove.Place(4),
            HexEngine.chooseMove(threatened, topTier, seed = 1L),
        )
    }

    @Test
    fun `hex top tier crushes random play from both sides`() {
        val topTier = BotProfile.forTier(8)
        var wins = 0
        val games = 16
        for (game in 0 until games) {
            val aiPlayer = if (game % 2 == 0) HexPlayer.FIRST else HexPlayer.SECOND
            var state = HexEngine.newGame(7)
            val random = Random(10_000L + game)
            while (!state.isFinished) {
                val move = if (state.toMove == aiPlayer) {
                    HexEngine.chooseMove(state, topTier, seed = 500L + game)
                } else {
                    // Random opponent; declines the swap like a beginner.
                    val empties = state.cells.indices.filter { state.cells[it] == HexCell.EMPTY }
                    HexMove.Place(empties[random.nextInt(empties.size)])
                }
                state = HexEngine.applyMove(state, move)
            }
            if (state.winner == aiPlayer) wins++
        }
        assertTrue("top tier won $wins/$games vs random", wins >= 13)
    }

    @Test
    fun `hex tier scaling - top tier beats bottom tier, bottom is beatable`() {
        var topWins = 0
        val games = 10
        for (game in 0 until games) {
            val topPlayer = if (game % 2 == 0) HexPlayer.FIRST else HexPlayer.SECOND
            var state = HexEngine.newGame(7)
            while (!state.isFinished) {
                val profile = if (state.toMove == topPlayer) {
                    BotProfile.forTier(8)
                } else {
                    BotProfile.forTier(1)
                }
                val move = HexEngine.chooseMove(state, profile, seed = 900L + game)
                state = HexEngine.applyMove(state, move)
            }
            if (state.winner == topPlayer) topWins++
        }
        assertTrue("tier 8 won $topWins/$games vs tier 1", topWins >= 7)
    }

    @Test
    fun `hex ai swaps a central opening at top tier, not a corner`() {
        val topTier = BotProfile.forTier(8)
        var central = HexEngine.newGame(9)
        central = HexEngine.place(central, 4 * 9 + 4)
        assertEquals(HexMove.Swap, HexEngine.chooseMove(central, topTier, seed = 1L))

        var corner = HexEngine.newGame(9)
        corner = HexEngine.place(corner, 0)
        assertTrue(HexEngine.chooseMove(corner, topTier, seed = 1L) is HexMove.Place)
    }

    @Test
    fun `arena board size by tier and difficulty`() {
        // Row 10: tier 1 is 5x5, Easy stays 5x5 through tier 3.
        assertEquals(5, HexEngine.boardSizeForTier(1))
        assertEquals(7, HexEngine.boardSizeForTier(2))
        assertEquals(7, HexEngine.boardSizeForTier(3))
        assertEquals(9, HexEngine.boardSizeForTier(6))
        assertEquals(11, HexEngine.boardSizeForTier(8))
        for (tier in 1..3) {
            assertEquals(5, HexEngine.boardSizeForTier(tier, BoutDifficulty.EASY))
        }
        assertEquals(7, HexEngine.boardSizeForTier(1, BoutDifficulty.HARD))
        assertEquals(11, HexEngine.boardSizeForTier(5, BoutDifficulty.HARD))
        assertEquals(11, HexEngine.boardSizeForTier(8, BoutDifficulty.HARD))
        // A 5x5 game is playable end to end.
        assertEquals(25, HexEngine.newGame(HexEngine.boardSizeForTier(1)).cells.size)
    }
}
