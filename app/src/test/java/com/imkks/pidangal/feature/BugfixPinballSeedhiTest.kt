package com.imkks.pidangal.feature

import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.games.puzzle.MindSnapEngine
import com.imkks.pidangal.games.puzzle.MindSnapMode
import com.imkks.pidangal.games.puzzle.PinballEngine
import com.imkks.pidangal.games.puzzle.PinballTrace
import com.imkks.pidangal.games.puzzle.SudokuDifficulty
import com.imkks.pidangal.games.puzzle.SudokuEngine
import com.imkks.pidangal.games.puzzle.SudokuSize
import com.imkks.pidangal.games.seedhi.Cell
import com.imkks.pidangal.games.seedhi.FlipMatchGame
import com.imkks.pidangal.games.seedhi.QueensGenerator
import com.imkks.pidangal.games.seedhi.QueensSolver
import com.imkks.pidangal.games.seedhi.SeedhiPlaySessionGate
import com.imkks.pidangal.games.seedhi.TangoCell
import com.imkks.pidangal.games.seedhi.TangoGenerator
import com.imkks.pidangal.games.seedhi.TangoSolver
import com.imkks.pidangal.games.seedhi.ZipGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Lane 3 regression tests: Pinball Watch→Call→Reveal trace logic,
 * MindSnap reveal classification, and the Seedhi/MindSnap bug fixes
 * (hint cycling, Zip dead end, once-only solve/skip gate, Queens
 * hint-solves-board). Scoring/bot/difficulty math is asserted
 * unchanged where the redesign touched the surrounding flow.
 */
class BugfixPinballSeedhiTest {

    // -- Pinball trace ---------------------------------------------------

    @Test
    fun `pinball trace steps follow path columns and peg directions`() {
        for (level in listOf(1, 4, 7, 10)) {
            for (seed in 1L..10L) {
                val round = PinballEngine.generate(level, seed, roundIndex = 2)
                val steps = PinballTrace.steps(round)
                assertEquals(round.config.rows, steps.size)
                steps.forEachIndexed { row, step ->
                    assertEquals(row, step.row)
                    assertEquals(round.pathColumns[row], step.fromColumn)
                    assertEquals(round.pathColumns[row + 1], step.toColumn)
                    assertEquals(
                        round.pegAt(row, step.fromColumn)?.direction,
                        step.pegDirection,
                    )
                    if (step.deflected) {
                        assertEquals(1, abs(step.toColumn - step.fromColumn))
                        assertNotNull(step.pegDirection)
                    }
                }
                assertEquals(round.entryColumn, steps.first().fromColumn)
                assertEquals(round.exitColumn, steps.last().toColumn)
                assertTrue(round.deflections >= 2)
                assertTrue(round.exitColumn != round.entryColumn)
            }
        }
    }

    @Test
    fun `pinball ball position starts at entry and lands on exit`() {
        val round = PinballEngine.generate(level = 6, seed = 42L)
        val waypoints = PinballTrace.waypoints(round)
        assertEquals(round.config.rows + 2, waypoints.size)
        assertEquals(-1f to round.entryColumn.toFloat(), waypoints.first())
        assertEquals(
            round.config.rows.toFloat() to round.exitColumn.toFloat(),
            waypoints.last(),
        )
        val start = PinballTrace.ballPosition(round, 0f)
        assertEquals(-1f, start.first, 0.001f)
        assertEquals(round.entryColumn.toFloat(), start.second, 0.001f)
        val end = PinballTrace.ballPosition(round, 1f)
        assertEquals(round.config.rows.toFloat(), end.first, 0.001f)
        assertEquals(round.exitColumn.toFloat(), end.second, 0.001f)
        // Row only ever moves down; column stays on the board.
        var previousRow = -1f
        for (i in 0..100) {
            val (row, col) = PinballTrace.ballPosition(round, i / 100f)
            assertTrue(row >= previousRow - 0.001f)
            assertTrue(col >= 0f && col <= round.config.columns - 1f)
            previousRow = row
        }
        // Out-of-range progress clamps instead of escaping the board.
        assertEquals(end, PinballTrace.ballPosition(round, 2f))
        assertEquals(start, PinballTrace.ballPosition(round, -1f))
    }

    @Test
    fun `pinball trail grows with progress and ends at the ball`() {
        val round = PinballEngine.generate(level = 4, seed = 7L)
        val early = PinballTrace.trailPoints(round, 0.1f)
        val late = PinballTrace.trailPoints(round, 0.9f)
        assertTrue(late.size > early.size)
        assertEquals(
            PinballTrace.ballPosition(round, 0.9f),
            late.last(),
        )
        val full = PinballTrace.trailPoints(round, 1f)
        assertEquals(round.exitColumn.toFloat(), full.last().second, 0.001f)
    }

    @Test
    fun `pinball flow duration stays within 2_5 to 4 seconds`() {
        for (rows in 1..12) {
            val ms = PinballTrace.durationMs(rows)
            assertTrue("rows=$rows ms=$ms", ms in 2_500L..4_000L)
        }
        assertTrue(PinballTrace.durationMs(10) > PinballTrace.durationMs(4))
    }

    @Test
    fun `pinball call peg visibility - practice and easy scaffold only`() {
        assertTrue(PinballTrace.pegsVisibleInCall(BoutDifficulty.EASY, practice = false))
        assertFalse(PinballTrace.pegsVisibleInCall(BoutDifficulty.STANDARD, practice = false))
        assertFalse(PinballTrace.pegsVisibleInCall(BoutDifficulty.HARD, practice = false))
        for (difficulty in BoutDifficulty.entries) {
            assertTrue(PinballTrace.pegsVisibleInCall(difficulty, practice = true))
        }
    }

    @Test
    fun `pinball scoring and bot math unchanged by redesign`() {
        val round = PinballEngine.generate(level = 5, seed = 3L)
        assertEquals(120, PinballEngine.pointsFor(round, round.exitColumn))
        val near = if (round.exitColumn > 0) round.exitColumn - 1 else round.exitColumn + 1
        assertEquals(40, PinballEngine.pointsFor(round, near))
        val far = (0 until round.config.columns)
            .firstOrNull { abs(it - round.exitColumn) > 1 }
        if (far != null) assertEquals(0, PinballEngine.pointsFor(round, far))
        // Bot: recall^2 exact (recall^3 on Easy), 0.35 off-by-one share.
        assertEquals(0.25, PinballEngine.botExactProbability(0.5), 0.001)
        assertEquals(
            0.125,
            PinballEngine.botExactProbability(0.5, BoutDifficulty.EASY),
            0.001,
        )
        assertEquals(120, PinballEngine.botPointsForRoll(0.10, 0.5))
        assertEquals(40, PinballEngine.botPointsForRoll(0.30, 0.5))
        assertEquals(0, PinballEngine.botPointsForRoll(0.90, 0.5))
        assertEquals(5, PinballEngine.DROPS)
    }

    @Test
    fun `practice pinball hint half always contains the exit`() {
        for (seed in 1L..30L) {
            val round = PinballEngine.generate(level = 4, seed = seed)
            val half = practicePinballHintHalf(round)
            assertTrue(round.exitColumn in half)
            assertTrue(half.count() < round.config.columns)
        }
    }

    // -- MindSnap reveal ---------------------------------------------------

    @Test
    fun `mindsnap grid reveal splits correct wrong missed`() {
        val round = MindSnapEngine.generate(level = 3, seed = 9L, mode = MindSnapMode.GRID)
        val lit = round.litCells
        val dark = (0 until round.config.gridSize * round.config.gridSize)
            .first { it !in round.litSet }
        val reveal = MindSnapEngine.revealCells(round, listOf(lit[0], lit[1], dark))
        assertEquals(setOf(lit[0], lit[1]), reveal.correct)
        assertEquals(setOf(dark), reveal.wrong)
        assertEquals(round.litSet - setOf(lit[0], lit[1]), reveal.missed)
        // Perfect recall: everything correct, nothing wrong or missed.
        val perfect = MindSnapEngine.revealCells(round, lit)
        assertEquals(round.litSet, perfect.correct)
        assertTrue(perfect.wrong.isEmpty() && perfect.missed.isEmpty())
    }

    @Test
    fun `mindsnap sequence reveal is order aware`() {
        val round = MindSnapEngine.generate(level = 4, seed = 11L, mode = MindSnapMode.SEQUENCE)
        val lit = round.litCells
        // Second tile tapped first is wrong even though it was lit;
        // the first tile tapped next is correct, the rest missed.
        val reveal = MindSnapEngine.revealCells(round, listOf(lit[1], lit[0]))
        assertEquals(setOf(lit[0]), reveal.correct)
        assertEquals(setOf(lit[1]), reveal.wrong)
        assertEquals(round.litSet - setOf(lit[0], lit[1]), reveal.missed)
        // Reveal agrees with scoring on hits/misses.
        val taps = listOf(lit[1], lit[0], lit[2])
        val scored = MindSnapEngine.score(round, taps)
        val classified = MindSnapEngine.revealCells(round, taps)
        assertEquals(scored.hits, classified.correct.size)
        assertEquals(scored.misses, classified.wrong.size)
    }

    // -- Seedhi fixes --------------------------------------------------------

    @Test
    fun `flip repeat hint reveals a new pair`() {
        val game = FlipMatchGame(pairs = 6, seed = 5L)
        val first = game.hintPair()
        assertNotNull(first)
        val hintedSymbols = setOf(game.deck[first!!.first])
        val second = game.hintPair(hintedSymbols)
        assertNotNull(second)
        assertTrue(game.deck[second!!.first] !in hintedSymbols)
        assertEquals(game.deck[second.first], game.deck[second.second])
        // Excluding every symbol leaves nothing to hint.
        assertNull(game.hintPair((0 until 6).toSet()))
        // Deck invariant: each symbol exactly twice.
        for (symbol in 0 until 6) {
            assertEquals(2, game.deck.count { it == symbol })
        }
    }

    @Test
    fun `zip dead end detected only when trapped unfinished`() {
        val puzzle = ZipGenerator.generate(size = 4, seed = 13L, waypointCount = 4)
        assertFalse(puzzle.isDeadEnd(listOf(puzzle.startCell)))
        assertFalse(puzzle.isDeadEnd(puzzle.solution)) // complete, not trapped
        assertFalse(puzzle.isDeadEnd(emptyList()))
        // Head boxed in by visited neighbours with cells remaining.
        val small = ZipGenerator.generate(size = 3, seed = 1L, waypointCount = 2)
        val alive = listOf(Cell(0, 0), Cell(0, 1), Cell(0, 2), Cell(1, 2), Cell(1, 1))
        assertFalse(small.isDeadEnd(alive)) // head (1,1) still has free neighbours
        val cornerTrap = listOf(
            Cell(1, 0), Cell(0, 0), Cell(0, 1), Cell(1, 1), Cell(2, 1), Cell(2, 0),
        )
        // Head (2,0): neighbours (1,0) and (2,1) both visited, 3 cells remain.
        assertTrue(small.isDeadEnd(cornerTrap))
    }

    @Test
    fun `seedhi play session gate handles exactly once per session`() {
        val gate = SeedhiPlaySessionGate()
        gate.begin()
        assertTrue(gate.tryHandle()) // solve/skip lands
        assertFalse(gate.tryHandle()) // double-tap ignored
        assertFalse(gate.tryHandle())
        assertTrue(gate.isHandled())
        gate.begin() // next puzzle
        assertFalse(gate.isHandled())
        assertTrue(gate.tryHandle())
        assertFalse(gate.tryHandle())
    }

    @Test
    fun `queens hint removing last wrong queen can solve the board`() {
        val puzzle = QueensGenerator.generate(size = 5, seed = 21L)
        val wrongCell = (0 until 5).flatMap { r ->
            (0 until 5).map { c -> Cell(r, c) }
        }.first { it !in puzzle.solution }
        val queens = puzzle.solution.toSet() + wrongCell
        // The ladder hint sequence: remove one wrong, then place hint.
        var next = queens - puzzle.wrongQueens(queens).first()
        assertNull(puzzle.hintCell(next)) // nothing left to place...
        assertTrue(puzzle.check(next).isSolved) // ...yet board is solved
    }

    // -- Board validity sweeps (no-bug evidence) ---------------------------

    @Test
    fun `queens boards unique solution and no-touch holds`() {
        for (size in listOf(4, 5, 6)) {
            for (seed in listOf(1L, 2L, 3L)) {
                val puzzle = QueensGenerator.generate(size, seed)
                assertEquals(1, QueensSolver.countSolutions(puzzle.regions, cap = 2))
                assertTrue(puzzle.check(puzzle.solution).isSolved)
                // No two solution queens touch, even diagonally.
                for (a in puzzle.solution) {
                    for (b in puzzle.solution) {
                        if (a != b) {
                            assertFalse(
                                abs(a.row - b.row) <= 1 && abs(a.col - b.col) <= 1,
                            )
                        }
                    }
                }
                assertEquals(size, puzzle.solution.map { puzzle.regionAt(it) }.toSet().size)
            }
        }
    }

    @Test
    fun `tango boards unique balanced and no triples`() {
        for ((size, constraints, givens) in listOf(Triple(4, 6, 5), Triple(6, 10, 6))) {
            for (seed in listOf(1L, 2L)) {
                val puzzle = TangoGenerator.generate(size, seed, constraints, givens)
                assertEquals(
                    1,
                    TangoSolver.countSolutions(size, puzzle.givens, puzzle.constraints, cap = 2),
                )
                val full = puzzle.solution.map { row -> row.map { it as TangoCell? } }
                assertTrue(puzzle.check(full).isSolved)
                for (i in 0 until size) {
                    assertEquals(size / 2, puzzle.solution[i].count { it == TangoCell.SUN })
                    assertEquals(
                        size / 2,
                        (0 until size).count { puzzle.solution[it][i] == TangoCell.SUN },
                    )
                }
            }
        }
    }

    @Test
    fun `zip solution covers every cell with waypoints in order`() {
        for (size in listOf(4, 5, 6, 8)) {
            val puzzle = ZipGenerator.generate(size, seed = 17L)
            assertEquals(size * size, puzzle.solution.size)
            assertEquals(size * size, puzzle.solution.toSet().size)
            assertTrue(puzzle.check(puzzle.solution).isSolved)
            val visitedNumbers = puzzle.solution.mapNotNull { puzzle.waypointAt(it) }
            assertEquals(visitedNumbers.sorted(), visitedNumbers)
            assertEquals(1, visitedNumbers.first())
            assertEquals(puzzle.waypoints.size, visitedNumbers.last())
        }
    }

    @Test
    fun `sudoku mini boards have unique solutions`() {
        for ((size, difficulty) in listOf(
            SudokuSize.FOUR to SudokuDifficulty.EASY,
            SudokuSize.FOUR to SudokuDifficulty.HARD,
            SudokuSize.SIX to SudokuDifficulty.MEDIUM,
        )) {
            val puzzle = SudokuEngine.generate(size, difficulty, seed = 23L)
            assertEquals(1, SudokuEngine.countSolutions(puzzle.givens, size, cap = 2))
            assertTrue(SudokuEngine.isSolved(puzzle.solution, size))
            puzzle.givens.forEachIndexed { i, given ->
                if (given != 0) assertEquals(puzzle.solution[i], given)
            }
        }
    }
}
