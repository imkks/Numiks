package com.imkks.pidangal.feature

import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.games.puzzle.CrossMathDifficulty
import com.imkks.pidangal.games.puzzle.CrossMathEngine
import com.imkks.pidangal.games.puzzle.HexCell
import com.imkks.pidangal.games.puzzle.HexEngine
import com.imkks.pidangal.games.puzzle.HexPlayer
import com.imkks.pidangal.games.puzzle.KenKenDifficulty
import com.imkks.pidangal.games.puzzle.KenKenEngine
import com.imkks.pidangal.games.puzzle.MathMazeDifficulty
import com.imkks.pidangal.games.puzzle.MathMazeEngine
import com.imkks.pidangal.games.puzzle.MindSnapEngine
import com.imkks.pidangal.games.puzzle.MindSnapMode
import com.imkks.pidangal.games.puzzle.PinballEngine
import com.imkks.pidangal.games.puzzle.SudokuEngine
import com.imkks.pidangal.games.seedhi.Cell
import com.imkks.pidangal.games.seedhi.FlipMatchGame
import com.imkks.pidangal.games.seedhi.QueensGenerator
import com.imkks.pidangal.games.seedhi.TangoGenerator
import com.imkks.pidangal.games.seedhi.ZipGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lane 3 solo-practice pure logic: the once-only session record gate,
 * free hint/solution helpers for every board, and Hex connection
 * detection/highlighting. UI and PracticeCommon are lane 1's; nothing
 * here touches rating/Pies/streak/quest/ladder state.
 */
class PracticePuzzleTest {

    // -- Record gate ---------------------------------------------------------

    @Test
    fun `solve records true exactly once`() {
        val attempt = PracticeAttempt()
        assertEquals(true, attempt.complete())
        assertNull(attempt.complete())
        assertNull(attempt.fail())
        assertNull(attempt.abandonAfterSolution())
    }

    @Test
    fun `show solution then complete records false exactly once`() {
        val attempt = PracticeAttempt()
        attempt.showSolution()
        assertEquals(false, attempt.complete())
        assertNull(attempt.complete())
    }

    @Test
    fun `next after solution records false, next before solving records nothing`() {
        val shown = PracticeAttempt()
        shown.showSolution()
        assertEquals(false, shown.abandonAfterSolution())
        assertNull(shown.abandonAfterSolution())

        val untouched = PracticeAttempt()
        assertNull(untouched.abandonAfterSolution())
        // ...and the puzzle is still recordable afterwards.
        assertEquals(true, untouched.complete())
    }

    @Test
    fun `fail records false exactly once`() {
        val attempt = PracticeAttempt()
        assertEquals(false, attempt.fail())
        assertNull(attempt.complete())
    }

    // -- Difficulty shapes ---------------------------------------------------

    @Test
    fun `easy boards are smallest, hard largest`() {
        assertEquals(4, practiceKenKenShape(BoutDifficulty.EASY).first)
        assertEquals(6, practiceKenKenShape(BoutDifficulty.HARD).first)
        assertEquals(4, practiceSudokuShape(BoutDifficulty.EASY, mini = false).first.size)
        assertEquals(9, practiceSudokuShape(BoutDifficulty.HARD, mini = false).first.size)
        assertEquals(4, practiceSudokuShape(BoutDifficulty.EASY, mini = true).first.size)
        assertEquals(6, practiceSudokuShape(BoutDifficulty.HARD, mini = true).first.size)
        for (type in listOf("queens", "tango", "zip", "sudoku_mini")) {
            val easy = practiceSeedhiSize(type, BoutDifficulty.EASY)
            val standard = practiceSeedhiSize(type, BoutDifficulty.STANDARD)
            val hard = practiceSeedhiSize(type, BoutDifficulty.HARD)
            assertTrue("$type $easy<=$standard<=$hard", easy <= standard && standard <= hard)
        }
        // Tango must stay even-sized for the generator.
        for (d in BoutDifficulty.entries) {
            assertEquals(0, practiceSeedhiSize("tango", d) % 2)
        }
        val flipPairs = BoutDifficulty.entries.map {
            val (rows, cols) = practiceFlipShape(it)
            assertEquals(0, rows * cols % 2)
            rows * cols / 2
        }
        assertEquals(listOf(6, 8, 10), flipPairs)
    }

    // -- CrossMath -----------------------------------------------------------

    @Test
    fun `crossmath hint reveals a correct blank and repeated hints solve`() {
        val puzzle = CrossMathEngine.generate(CrossMathDifficulty.EASY, seed = 42L)
        var fill = puzzle.givens
        repeat(puzzle.blankIndices.size + 1) {
            val hint = practiceCrossMathHint(puzzle, fill)
            if (hint == null) {
                assertTrue(CrossMathEngine.isSolved(puzzle, fill))
                return
            }
            val (index, value) = hint
            assertTrue(index in puzzle.blankIndices)
            assertEquals(puzzle.solution[index], value)
            fill = fill.toMutableList().also { it[index] = value }
        }
        assertTrue(CrossMathEngine.isSolved(puzzle, fill))
        assertNull(practiceCrossMathHint(puzzle, fill))
    }

    @Test
    fun `crossmath line status - open, balanced, wrong`() {
        val puzzle = CrossMathEngine.generate(CrossMathDifficulty.MEDIUM, seed = 7L)
        val open = practiceCrossMathLineStatus(puzzle, puzzle.givens)
        assertEquals(6, open.size)
        assertTrue(open.none { it == false })

        val solved = practiceCrossMathLineStatus(puzzle, puzzle.solution.map { it })
        assertTrue(solved.all { it == true })

        val broken = puzzle.solution.map { it as Int? }.toMutableList()
            .also { it[0] = (it[0] ?: 0) + 1 }
        val status = practiceCrossMathLineStatus(puzzle, broken)
        assertEquals(false, status[0]) // row 1
        assertEquals(false, status[3]) // column 1
    }

    // -- Sudoku / KenKen grid hint + solution --------------------------------

    @Test
    fun `grid hint finds first wrong non-given and solution solves`() {
        val (size, difficulty) = practiceSudokuShape(BoutDifficulty.EASY, mini = false)
        val sudoku = SudokuEngine.generate(size, difficulty, seed = 11L)
        val hint = practiceGridHint(sudoku.solution, sudoku.givens, sudoku.givens)
        assertTrue(hint != null && sudoku.givens[hint] == 0)
        assertNull(practiceGridHint(sudoku.solution, sudoku.solution, sudoku.givens))
        assertTrue(SudokuEngine.isSolved(sudoku.solution, size))

        val (n, kenDifficulty) = practiceKenKenShape(BoutDifficulty.EASY)
        assertEquals(KenKenDifficulty.EASY, kenDifficulty)
        val kenken = KenKenEngine.generate(n, kenDifficulty, seed = 11L)
        val kenHint = practiceGridHint(kenken.solution, kenken.givens, kenken.givens)
        assertTrue(kenHint != null && kenken.givens[kenHint] == 0)
        assertTrue(KenKenEngine.isSolved(kenken, kenken.solution))
    }

    // -- Math Maze -----------------------------------------------------------

    @Test
    fun `maze hint steps along intended path and rewinds divergence`() {
        val puzzle = MathMazeEngine.generate(MathMazeDifficulty.BEGINNER, seed = 5L)
        // Solution path really wins.
        assertTrue(MathMazeEngine.evaluatePath(puzzle, puzzle.intendedPath).isWinning)

        var path = listOf(puzzle.start)
        repeat(puzzle.intendedPath.size) {
            path = practiceMazeHintPath(puzzle, path)
        }
        assertEquals(puzzle.intendedPath, path)

        // Diverge onto a neighbouring tile off the intended path, then hint:
        // it must rewind to the shared prefix and step correctly.
        val start = puzzle.start
        val neighbour = (0 until puzzle.size * puzzle.size).firstOrNull { i ->
            i != puzzle.intendedPath.getOrNull(1) &&
                kotlin.math.abs(i / puzzle.size - start / puzzle.size) +
                kotlin.math.abs(i % puzzle.size - start % puzzle.size) == 1
        }
        if (neighbour != null) {
            val hinted = practiceMazeHintPath(puzzle, listOf(start, neighbour))
            assertEquals(puzzle.intendedPath.take(2), hinted)
        }
    }

    // -- MindSnap / Pinball --------------------------------------------------

    @Test
    fun `mindsnap hint is a lit untapped tile, sequence hint is next expected`() {
        val grid = MindSnapEngine.generate(2, seed = 3L, mode = MindSnapMode.GRID)
        val hint = practiceMindSnapHint(grid, emptyList())
        assertTrue(hint != null && hint in grid.litSet)
        assertNull(practiceMindSnapHint(grid, grid.litCells))

        val seq = MindSnapEngine.generate(4, seed = 3L, mode = MindSnapMode.SEQUENCE)
        assertEquals(seq.litCells[0], practiceMindSnapHint(seq, emptyList()))
        assertEquals(seq.litCells[1], practiceMindSnapHint(seq, listOf(seq.litCells[0])))
        // A wrong tap does not advance the expected tile.
        val wrong = (0 until seq.config.gridSize * seq.config.gridSize)
            .first { it != seq.litCells[0] }
        assertEquals(seq.litCells[0], practiceMindSnapHint(seq, listOf(wrong)))
    }

    @Test
    fun `pinball hint half always contains the exit`() {
        for (seed in 1L..20L) {
            val round = PinballEngine.generate(4, seed = seed)
            val half = practicePinballHintHalf(round)
            assertTrue(round.exitColumn in half)
            assertTrue(half.count() < round.config.columns)
            // Trace replay data ends at the exit.
            assertEquals(round.exitColumn, round.pathColumns.last())
            assertEquals(round.entryColumn, round.pathColumns.first())
        }
    }

    // -- Hex -----------------------------------------------------------------

    private fun hexBoard(size: Int, first: List<Int>, second: List<Int>): List<HexCell> {
        val cells = MutableList(size * size) { HexCell.EMPTY }
        for (index in first) cells[index] = HexCell.FIRST
        for (index in second) cells[index] = HexCell.SECOND
        return cells
    }

    @Test
    fun `hex connection path highlights a real top-bottom chain`() {
        val size = 5
        val column = (0 until size).map { it * size + 2 }
        val cells = hexBoard(size, column, emptyList())
        assertEquals(HexPlayer.FIRST, HexEngine.winnerOf(size, cells))
        val path = practiceHexConnectionPath(size, cells, HexPlayer.FIRST)
        assertEquals(size, path.size)
        assertTrue(path.all { cells[it] == HexCell.FIRST })
        assertEquals(0, path.first() / size)
        assertEquals(size - 1, path.last() / size)
        // Adjacent along the path (rhombus neighbours).
        for ((a, b) in path.zipWithNext()) {
            assertTrue(b in HexEngine.neighbours(size, a))
        }
        // No connection for the other side, none on an empty board.
        assertTrue(practiceHexConnectionPath(size, cells, HexPlayer.SECOND).isEmpty())
        assertTrue(
            practiceHexConnectionPath(size, hexBoard(size, emptyList(), emptyList()), HexPlayer.FIRST)
                .isEmpty(),
        )
        // One short is not a connection.
        val short = hexBoard(size, column.dropLast(1), emptyList())
        assertNull(HexEngine.winnerOf(size, short))
        assertTrue(practiceHexConnectionPath(size, short, HexPlayer.FIRST).isEmpty())
    }

    @Test
    fun `hex left-right connection and route through empty cells`() {
        val size = 5
        val row = (0 until size).map { 2 * size + it }
        val cells = hexBoard(size, emptyList(), row)
        assertEquals(HexPlayer.SECOND, HexEngine.winnerOf(size, cells))
        val path = practiceHexConnectionPath(size, cells, HexPlayer.SECOND)
        assertEquals(0, path.first() % size)
        assertEquals(size - 1, path.last() % size)

        // Solution route on an empty board: top edge to bottom edge,
        // every cell empty (to claim), length = board size.
        val empty = hexBoard(size, emptyList(), emptyList())
        val route = practiceHexRoute(size, empty, HexPlayer.FIRST)
        assertEquals(size, route.size)
        assertEquals(0, route.first() / size)
        assertEquals(size - 1, route.last() / size)
        for ((a, b) in route.zipWithNext()) {
            assertTrue(b in HexEngine.neighbours(size, a))
        }
        // Route reuses own stones for free: a near-complete column needs
        // only the missing cell claimed.
        val near = hexBoard(size, (0 until size - 1).map { it * size + 2 }, emptyList())
        val nearRoute = practiceHexRoute(size, near, HexPlayer.FIRST)
        assertTrue(nearRoute.count { near[it] == HexCell.EMPTY } == 1)
    }

    @Test
    fun `hex hint takes the winning move and is null when finished`() {
        val size = 5
        // FIRST has column 2 rows 0..3, SECOND scattered; FIRST to move
        // wins by playing (4,2).
        var state = HexEngine.newGame(size)
        val moves = listOf(
            0 * size + 2, 0 * size + 0,
            1 * size + 2, 0 * size + 4,
            2 * size + 2, 4 * size + 0,
            3 * size + 2, 4 * size + 4,
        )
        for (move in moves) state = HexEngine.place(state, move)
        assertEquals(HexPlayer.FIRST, state.toMove)
        assertEquals(4 * size + 2, practiceHexHintCell(state))

        val won = HexEngine.place(state, 4 * size + 2)
        assertEquals(HexPlayer.FIRST, won.winner)
        assertNull(practiceHexHintCell(won))
    }

    // -- Seedhi boards -------------------------------------------------------

    @Test
    fun `queens hint removes wrong queens then places solution queens`() {
        val puzzle = QueensGenerator.generate(4, seed = 9L)
        val wrongCell = (0 until 4).flatMap { r -> (0 until 4).map { c -> Cell(r, c) } }
            .first { it !in puzzle.solution }
        val afterWrong = practiceQueensHintQueens(puzzle, setOf(wrongCell))
        assertFalse(wrongCell in afterWrong)

        var queens = emptySet<Cell>()
        repeat(4) { queens = practiceQueensHintQueens(puzzle, queens) }
        assertTrue(puzzle.check(queens).isSolved)
        assertEquals(puzzle.solution.toSet(), queens)
    }

    @Test
    fun `tango hint and solution solve, zip hint walks the solution`() {
        val (constraints, givens) = practiceTangoTargets(4, BoutDifficulty.EASY)
        val tango = TangoGenerator.generate(4, seed = 9L, constraints, givens)
        assertTrue(tango.check(tango.solution.map { row -> row.map { it as com.imkks.pidangal.games.seedhi.TangoCell? } }).isSolved)
        var grid = tango.startGrid()
        repeat(16) {
            val hint = tango.hintCell(grid) ?: return@repeat
            val (cell, symbol) = hint
            grid = grid.mapIndexed { r, row ->
                row.mapIndexed { c, v -> if (r == cell.row && c == cell.col) symbol else v }
            }
        }
        assertTrue(tango.check(grid).isSolved)

        val zip = ZipGenerator.generate(4, seed = 9L, practiceZipWaypoints(4, BoutDifficulty.EASY))
        assertTrue(zip.check(zip.solution).isSolved)
        var path = listOf(zip.startCell)
        repeat(zip.cellCount) { path = practiceZipHintPath(zip, path) }
        assertEquals(zip.solution, path)
    }

    @Test
    fun `flip hint pair matches and reveal data is the deck`() {
        val (rows, cols) = practiceFlipShape(BoutDifficulty.EASY)
        val game = FlipMatchGame(rows * cols / 2, seed = 9L)
        val (a, b) = game.hintPair()!!
        assertEquals(game.deck[a], game.deck[b])
        assertFalse(game.isWon)
    }
}
