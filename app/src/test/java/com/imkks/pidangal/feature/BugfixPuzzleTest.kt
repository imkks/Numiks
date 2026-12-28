package com.imkks.pidangal.feature

import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.puzzle.CrossMathDifficulty
import com.imkks.pidangal.games.puzzle.CrossMathEngine
import com.imkks.pidangal.games.puzzle.HexCell
import com.imkks.pidangal.games.puzzle.HexEngine
import com.imkks.pidangal.games.puzzle.HexMove
import com.imkks.pidangal.games.puzzle.HexPlayer
import com.imkks.pidangal.games.puzzle.KenKenDifficulty
import com.imkks.pidangal.games.puzzle.KenKenEngine
import com.imkks.pidangal.games.puzzle.MathMazeDifficulty
import com.imkks.pidangal.games.puzzle.MathMazeEngine
import com.imkks.pidangal.games.puzzle.MathMazePuzzle
import com.imkks.pidangal.games.puzzle.MathOp
import com.imkks.pidangal.games.puzzle.MazePathError
import com.imkks.pidangal.games.puzzle.MazeTile
import com.imkks.pidangal.games.puzzle.SudokuDifficulty
import com.imkks.pidangal.games.puzzle.SudokuEngine
import com.imkks.pidangal.games.puzzle.SudokuSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Lane 2 bugfix regressions (CrossMath / KenKen / Math Maze / Sudoku /
 * Hex, bout + practice): Hex long-game scoring, Maze running-value
 * display, and generator/hint/solution validity over many seeds.
 */
class BugfixPuzzleTest {

    // -- Hex bout scoring -----------------------------------------------------

    @Test
    fun `hex winner always outscores loser even in long 11x11 games`() {
        // Regression: uncapped moves*4 ties/beats the 300 win base past
        // 75 moves, so finish()'s score comparison recorded wins as
        // draw/loss and losses as draws.
        for (moves in 1..121) {
            val (winScore, winBot) = hexBoutScores(won = true, moves = moves)
            assertTrue("win at $moves moves: $winScore vs $winBot", winScore > winBot)
            val (lossScore, lossBot) = hexBoutScores(won = false, moves = moves)
            assertTrue("loss at $moves moves: $lossScore vs $lossBot", lossScore < lossBot)
        }
        assertEquals(480 to 20, hexBoutScores(won = true, moves = 5))
        assertEquals(20 to 300, hexBoutScores(won = false, moves = 5))
    }

    // -- Math Maze running value ----------------------------------------------

    @Test
    fun `maze running value shows on operator steps and nulls on inexact division`() {
        for (difficulty in MathMazeDifficulty.entries) {
            for (seed in 1L..20L) {
                val puzzle = MathMazeEngine.generate(difficulty, seed)
                val path = puzzle.intendedPath
                // Every prefix: operator-ending prefixes show the value
                // of the number-ending prefix before them.
                for (len in 1..path.size) {
                    val prefix = path.take(len)
                    val expected = MathMazeEngine.evaluatePath(
                        puzzle,
                        if (len % 2 == 0) prefix.dropLast(1) else prefix,
                    ).value
                    assertEquals(expected, mazeRunningValue(puzzle, prefix))
                }
                assertEquals(puzzle.targetValue, mazeRunningValue(puzzle, path))
            }
        }
        // Hand maze: 7 ÷ 2 is inexact, so no running value past it.
        val hand = MathMazePuzzle(
            difficulty = MathMazeDifficulty.BEGINNER,
            size = 2,
            tiles = listOf(
                MazeTile.Number(7), MazeTile.Operator(MathOp.DIV),
                MazeTile.Operator(MathOp.ADD), MazeTile.Number(2),
            ),
            start = 0, goal = 3, targetValue = 3,
            intendedPath = listOf(0, 1, 3), seed = 0L,
        )
        assertEquals(7, mazeRunningValue(hand, listOf(0, 1)))
        assertNull(mazeRunningValue(hand, listOf(0, 1, 3)))
        assertEquals(
            MazePathError.INEXACT_DIVISION,
            MathMazeEngine.evaluatePath(hand, listOf(0, 1, 3)).error,
        )
    }

    // -- Generator validity over many seeds -----------------------------------

    @Test
    fun `crossmath blanks propagate uniquely to a balancing solution`() {
        val expectedBlanks = mapOf(
            CrossMathDifficulty.EASY to 3,
            CrossMathDifficulty.MEDIUM to 4,
            CrossMathDifficulty.HARD to 5,
        )
        for (difficulty in CrossMathDifficulty.entries) {
            for (seed in 1L..60L) {
                val puzzle = CrossMathEngine.generate(difficulty, seed)
                assertEquals(expectedBlanks[difficulty], puzzle.blankIndices.size)
                assertTrue(puzzle.solution.all { it > 0 })
                puzzle.givens.forEachIndexed { i, given ->
                    if (given != null) assertEquals(puzzle.solution[i], given)
                }
                assertTrue(CrossMathEngine.isSolved(puzzle, puzzle.solution.map { it }))
                // Propagation from the givens alone forces every blank
                // to the solution value (uniqueness, no guessing).
                val fill = puzzle.givens.toMutableList()
                var progress = true
                while (progress) {
                    progress = false
                    for (blank in puzzle.blankIndices) {
                        if (fill[blank] == null) {
                            CrossMathEngine.forcedValue(puzzle, fill, blank)?.let {
                                fill[blank] = it
                                progress = true
                            }
                        }
                    }
                }
                assertEquals(puzzle.solution.map { it }, fill)
            }
        }
    }

    @Test
    fun `kenken cages partition board and solution is unique and valid`() {
        val cases = listOf(4 to 24, 5 to 10, 6 to 5)
        for ((size, seeds) in cases) {
            for (seed in 1L..seeds.toLong()) {
                val difficulty = KenKenDifficulty.entries[(seed % 3).toInt()]
                val puzzle = KenKenEngine.generate(size, difficulty, seed * 7919)
                assertEquals(
                    (0 until size * size).toSet(),
                    puzzle.cages.flatMap { it.cells }.toSet(),
                )
                assertEquals(size * size, puzzle.cages.sumOf { it.cells.size })
                assertTrue(KenKenEngine.isSolved(puzzle, puzzle.solution))
                assertEquals(1, KenKenEngine.countSolutions(puzzle, cap = 2))
                assertEquals(puzzle.solution, KenKenEngine.solve(puzzle))
                puzzle.givens.forEachIndexed { i, given ->
                    if (given != 0) assertEquals(puzzle.solution[i], given)
                }
                // Easy multi-cell cages are addition-only.
                if (difficulty == KenKenDifficulty.EASY) {
                    assertTrue(
                        puzzle.cages.all {
                            it.cells.size == 1 ||
                                it.op == com.imkks.pidangal.games.puzzle.KenKenOp.ADD
                        },
                    )
                }
            }
        }
    }

    @Test
    fun `sudoku givens have exactly the served solution`() {
        for (size in listOf(SudokuSize.FOUR, SudokuSize.SIX)) {
            for (seed in 1L..15L) {
                val difficulty = SudokuDifficulty.entries[(seed % 4).toInt()]
                val puzzle = SudokuEngine.generate(size, difficulty, seed * 104729)
                assertEquals(1, SudokuEngine.countSolutions(puzzle.givens, size, cap = 2))
                assertEquals(puzzle.solution, SudokuEngine.solve(puzzle.givens, size))
                assertTrue(SudokuEngine.isSolved(puzzle.solution, size))
                puzzle.givens.forEachIndexed { i, given ->
                    if (given != 0) assertEquals(puzzle.solution[i], given)
                }
            }
        }
        for ((seed, difficulty) in listOf(
            11L to SudokuDifficulty.MEDIUM,
            22L to SudokuDifficulty.MEDIUM,
            33L to SudokuDifficulty.HARD,
        )) {
            val puzzle = SudokuEngine.generate(SudokuSize.NINE, difficulty, seed)
            assertEquals(1, SudokuEngine.countSolutions(puzzle.givens, SudokuSize.NINE, cap = 2))
            assertEquals(puzzle.solution, SudokuEngine.solve(puzzle.givens, SudokuSize.NINE))
        }
    }

    @Test
    fun `math maze intended and found paths win on a checkerboard`() {
        for (difficulty in MathMazeDifficulty.entries) {
            for (seed in 1L..40L) {
                val puzzle = MathMazeEngine.generate(difficulty, seed * 31)
                assertTrue(puzzle.start != puzzle.goal)
                assertTrue(puzzle.targetValue >= 10)
                for (i in puzzle.tiles.indices) {
                    val parity = (i / puzzle.size + i % puzzle.size) % 2
                    val startParity =
                        (puzzle.start / puzzle.size + puzzle.start % puzzle.size) % 2
                    assertEquals(
                        parity == startParity,
                        puzzle.tiles[i] is MazeTile.Number,
                    )
                }
                assertTrue(
                    MathMazeEngine.evaluatePath(puzzle, puzzle.intendedPath).isWinning,
                )
                val found = MathMazeEngine.findPath(puzzle)
                assertNotNull("no winning path for $difficulty seed $seed", found)
                assertTrue(MathMazeEngine.evaluatePath(puzzle, found!!).isWinning)
            }
        }
    }

    @Test
    fun `hex random playouts always end with a connected winner`() {
        for (size in listOf(5, 7, 9)) {
            for (seed in 1L..12L) {
                val random = Random(seed * 1000 + size)
                var state = HexEngine.newGame(size)
                while (state.winner == null) {
                    val moves = HexEngine.legalMoves(state)
                    assertTrue(moves.isNotEmpty())
                    val move = if (random.nextDouble() < 0.15) {
                        moves[random.nextInt(moves.size)]
                    } else {
                        moves.filterIsInstance<HexMove.Place>()
                            .let { it[random.nextInt(it.size)] }
                    }
                    state = HexEngine.applyMove(state, move)
                    assertTrue(state.moveCount <= size * size + 1)
                }
                assertTrue(state.isFinished)
                // The winner's stones really connect their edges.
                val path = practiceHexConnectionPath(size, state.cells, state.winner!!)
                assertTrue(path.isNotEmpty())
                assertTrue(path.all { state.cells[it] != HexCell.EMPTY })
            }
        }
    }

    @Test
    fun `hex ai move is always legal at sampled tiers`() {
        for (tier in listOf(1, 4, 8)) {
            for (seed in 1L..10L) {
                val random = Random(seed * 17 + tier)
                var state = HexEngine.newGame(7)
                repeat(12) {
                    if (state.winner == null) {
                        val places = HexEngine.legalMoves(state)
                            .filterIsInstance<HexMove.Place>()
                        state = HexEngine.applyMove(
                            state, places[random.nextInt(places.size)],
                        )
                    }
                }
                if (state.winner == null) {
                    val move = HexEngine.chooseMove(state, BotProfile.forTier(tier), seed)
                    assertTrue(move in HexEngine.legalMoves(state))
                }
            }
        }
    }

    // -- Hint / solution correctness -------------------------------------------

    @Test
    fun `practice hints and solutions actually solve each puzzle`() {
        // CrossMath: repeated hints fill blanks with solution values.
        for (seed in 1L..20L) {
            val puzzle = CrossMathEngine.generate(CrossMathDifficulty.HARD, seed)
            val fill = puzzle.givens.toMutableList()
            while (true) {
                val hint = practiceCrossMathHint(puzzle, fill) ?: break
                assertEquals(puzzle.solution[hint.first], hint.second)
                fill[hint.first] = hint.second
            }
            assertTrue(CrossMathEngine.isSolved(puzzle, fill))
        }
        // Sudoku + KenKen: grid hint always points at a wrong/blank
        // non-given; filling hints solves; the solution itself solves.
        for (seed in 1L..10L) {
            val sudoku = SudokuEngine.generate(SudokuSize.SIX, SudokuDifficulty.MEDIUM, seed)
            val sGrid = sudoku.givens.toMutableList()
            while (true) {
                val hint = practiceGridHint(sudoku.solution, sGrid, sudoku.givens) ?: break
                assertEquals(0, sudoku.givens[hint])
                sGrid[hint] = sudoku.solution[hint]
            }
            assertEquals(sudoku.solution, sGrid)
            assertTrue(SudokuEngine.isSolved(sudoku.solution, SudokuSize.SIX))

            val kenken = KenKenEngine.generate(5, KenKenDifficulty.MEDIUM, seed)
            val kGrid = kenken.givens.toMutableList()
            while (true) {
                val hint = practiceGridHint(kenken.solution, kGrid, kenken.givens) ?: break
                kGrid[hint] = kenken.solution[hint]
            }
            assertEquals(kenken.solution, kGrid)
            assertTrue(KenKenEngine.isSolved(kenken, kenken.solution))
        }
        // Maze: repeated hints (even after diverging) reach a win.
        for (seed in 1L..20L) {
            val puzzle = MathMazeEngine.generate(MathMazeDifficulty.MEDIUM, seed)
            var path = listOf(puzzle.start)
            // Diverge first if a non-intended neighbour exists.
            val wrong = HexEngine.neighbours(puzzle.size, puzzle.start)
                .firstOrNull { it != puzzle.intendedPath[1] }
            // Maze adjacency is orthogonal; Hex neighbours are a superset
            // check only for picking a cell, so verify orthogonally.
            if (wrong != null &&
                kotlin.math.abs(wrong / puzzle.size - puzzle.start / puzzle.size) +
                kotlin.math.abs(wrong % puzzle.size - puzzle.start % puzzle.size) == 1
            ) {
                path = path + wrong
            }
            repeat(puzzle.intendedPath.size + 2) {
                if (!MathMazeEngine.evaluatePath(puzzle, path).isWinning) {
                    path = practiceMazeHintPath(puzzle, path)
                }
            }
            assertTrue(MathMazeEngine.evaluatePath(puzzle, path).isWinning)
        }
        // Hex: hint is a legal empty cell; solution route is a real
        // edge-to-edge chain through own/empty cells.
        for (seed in 1L..10L) {
            val random = Random(seed * 13)
            var state = HexEngine.newGame(7)
            repeat(10) {
                val places = HexEngine.legalMoves(state)
                    .filterIsInstance<HexMove.Place>()
                state = HexEngine.applyMove(state, places[random.nextInt(places.size)])
            }
            if (state.winner == null) {
                val hint = practiceHexHintCell(state)
                assertNotNull(hint)
                assertEquals(HexCell.EMPTY, state.cells[hint!!])
                val route = practiceHexRoute(7, state.cells, HexPlayer.FIRST)
                assertTrue(route.isNotEmpty())
                assertEquals(0, route.first() / 7)
                assertEquals(6, route.last() / 7)
                assertTrue(route.all { state.cells[it] != HexCell.SECOND })
                route.zipWithNext().forEach { (a, b) ->
                    assertTrue(b in HexEngine.neighbours(7, a))
                }
            }
        }
    }
}
