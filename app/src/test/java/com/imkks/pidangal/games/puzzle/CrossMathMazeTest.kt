package com.imkks.pidangal.games.puzzle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossMathMazeTest {

    // -- CrossMath -------------------------------------------------------------

    @Test
    fun `crossmath equations hold and blanks are propagation-unique`() {
        for (difficulty in CrossMathDifficulty.entries) {
            for (seed in 1L..40L) {
                val puzzle = CrossMathEngine.generate(difficulty, seed)
                // Every equation holds on the solution.
                for (equation in CrossMathEngine.equations(puzzle)) {
                    assertEquals(
                        puzzle.solution[equation.cIndex],
                        equation.op.apply(
                            puzzle.solution[equation.aIndex],
                            puzzle.solution[equation.bIndex],
                        ),
                    )
                }
                assertTrue(puzzle.solution.all { it > 0 })
                val expectedBlanks = when (difficulty) {
                    CrossMathDifficulty.EASY -> 3
                    CrossMathDifficulty.MEDIUM -> 4
                    CrossMathDifficulty.HARD -> 5
                }
                assertEquals(expectedBlanks, puzzle.blankIndices.size)
                // Givens agree with the solution.
                for (index in 0..8) {
                    puzzle.givens[index]?.let { assertEquals(puzzle.solution[index], it) }
                }
                // Propagation: repeatedly fill any blank forced by an
                // equation; this must complete the grid with the solution,
                // which proves the fill is unique.
                val fill = puzzle.givens.toMutableList()
                var progress = true
                while (progress) {
                    progress = false
                    for (index in 0..8) {
                        if (fill[index] == null) {
                            CrossMathEngine.forcedValue(puzzle, fill, index)?.let {
                                fill[index] = it
                                progress = true
                            }
                        }
                    }
                }
                assertEquals(
                    "blanks not uniquely determined at $difficulty seed $seed",
                    puzzle.solution, fill.map { it!! },
                )
            }
        }
    }

    @Test
    fun `crossmath deterministic and display layout is 5x5`() {
        val a = CrossMathEngine.generate(CrossMathDifficulty.HARD, seed = 12L)
        val b = CrossMathEngine.generate(CrossMathDifficulty.HARD, seed = 12L)
        assertEquals(a, b)

        val cells = a.displayCells()
        assertEquals(25, cells.size)
        // Numbers at (2r, 2c), row ops at (2r, 1), equals at (2r, 3),
        // column ops at (1, 2c), column equals at (3, 2c), corners empty.
        for (r in 0..2) {
            for (c in 0..2) {
                val cell = cells[(2 * r) * 5 + 2 * c]
                assertTrue(cell is CrossMathCell.Number)
                assertEquals(r * 3 + c, (cell as CrossMathCell.Number).index)
            }
            assertEquals(CrossMathCell.Operator(a.rowOps[r]), cells[(2 * r) * 5 + 1])
            assertEquals(CrossMathCell.Equals, cells[(2 * r) * 5 + 3])
        }
        for (c in 0..2) {
            assertEquals(CrossMathCell.Operator(a.colOps[c]), cells[5 + 2 * c])
            assertEquals(CrossMathCell.Equals, cells[15 + 2 * c])
        }
        assertEquals(CrossMathCell.Empty, cells[1 * 5 + 1])
        assertEquals(CrossMathCell.Empty, cells[3 * 5 + 3])
    }

    @Test
    fun `crossmath validation - solved, wrong fill, incomplete`() {
        val puzzle = CrossMathEngine.generate(CrossMathDifficulty.MEDIUM, seed = 8L)
        val solvedFill = puzzle.solution.map { it as Int? }
        assertTrue(CrossMathEngine.isSolved(puzzle, solvedFill))
        assertTrue(CrossMathEngine.conflicts(puzzle, solvedFill).isEmpty())

        // Incomplete fill is not solved and not yet in conflict.
        assertFalse(CrossMathEngine.isSolved(puzzle, puzzle.givens))
        assertTrue(CrossMathEngine.conflicts(puzzle, puzzle.givens).isEmpty())

        // A wrong blank value breaks its equations.
        val wrong = solvedFill.toMutableList()
        val blank = puzzle.blankIndices.first()
        wrong[blank] = wrong[blank]!! + 1
        assertFalse(CrossMathEngine.isSolved(puzzle, wrong))
        assertTrue(blank in CrossMathEngine.conflicts(puzzle, wrong))
    }

    @Test
    fun `crossmath hard includes multiplication grids`() {
        val families = (1L..40L).map {
            CrossMathEngine.generate(CrossMathDifficulty.HARD, it).rowOps.first()
        }.toSet()
        assertTrue(MathOp.MULT in families)
        assertTrue(families.any { it == MathOp.ADD || it == MathOp.SUB })
    }

    // -- Math Maze ---------------------------------------------------------------

    @Test
    fun `math maze intended path wins and solver finds a winning path`() {
        for (difficulty in MathMazeDifficulty.entries) {
            for (seed in 1L..25L) {
                val puzzle = MathMazeEngine.generate(difficulty, seed)
                assertEquals(difficulty.size, puzzle.size)
                assertEquals(difficulty.pathTiles, puzzle.intendedPath.size)
                val intended = MathMazeEngine.evaluatePath(puzzle, puzzle.intendedPath)
                assertTrue(
                    "intended path must win at $difficulty seed $seed: $intended",
                    intended.isWinning,
                )
                assertEquals(puzzle.targetValue, intended.value)
                val found = MathMazeEngine.findPath(puzzle)
                assertNotNull("solver must find a path at $difficulty seed $seed", found)
                assertTrue(MathMazeEngine.evaluatePath(puzzle, found!!).isWinning)
                assertEquals(puzzle.start, found.first())
                assertEquals(puzzle.goal, found.last())
            }
        }
    }

    @Test
    fun `math maze checkerboard alternation and determinism`() {
        val a = MathMazeEngine.generate(MathMazeDifficulty.HARD, seed = 21L)
        val b = MathMazeEngine.generate(MathMazeDifficulty.HARD, seed = 21L)
        assertEquals(a.tiles, b.tiles)
        assertEquals(a.intendedPath, b.intendedPath)
        assertEquals(a.targetValue, b.targetValue)

        val startParity = (a.start / a.size + a.start % a.size) % 2
        for (cell in a.tiles.indices) {
            val parity = (cell / a.size + cell % a.size) % 2
            if (parity == startParity) {
                assertTrue(a.tiles[cell] is MazeTile.Number)
            } else {
                assertTrue(a.tiles[cell] is MazeTile.Operator)
            }
        }
        assertTrue(a.tiles[a.start] is MazeTile.Number)
        assertTrue(a.tiles[a.goal] is MazeTile.Number)
        assertTrue(a.targetValue >= 10)
    }

    /** Hand-built 3×3 maze: path 0→1→2→5→8 reads 2 + 3 × 4. */
    private fun handMaze(target: Int, firstOp: MathOp = MathOp.ADD): MathMazePuzzle {
        val tiles = listOf(
            MazeTile.Number(2), MazeTile.Operator(firstOp), MazeTile.Number(3),
            MazeTile.Number(1), MazeTile.Number(1), MazeTile.Operator(MathOp.MULT),
            MazeTile.Number(1), MazeTile.Number(1), MazeTile.Number(4),
        )
        return MathMazePuzzle(
            difficulty = MathMazeDifficulty.EASY,
            size = 3,
            tiles = tiles,
            start = 0,
            goal = 8,
            targetValue = target,
            intendedPath = listOf(0, 1, 2, 5, 8),
            seed = 0L,
        )
    }

    @Test
    fun `math maze evaluates strictly left to right, no BODMAS`() {
        // (2 + 3) × 4 = 20 left-to-right; BODMAS would give 14.
        val result = MathMazeEngine.evaluatePath(handMaze(target = 20), listOf(0, 1, 2, 5, 8))
        assertTrue(result.isWinning)
        assertEquals(20, result.value)
        val bodmas = MathMazeEngine.evaluatePath(handMaze(target = 14), listOf(0, 1, 2, 5, 8))
        assertEquals(MazePathError.WRONG_VALUE, bodmas.error)
        assertEquals(20, bodmas.value)
    }

    @Test
    fun `math maze path errors are specific`() {
        val puzzle = handMaze(target = 20)
        assertEquals(
            MazePathError.EMPTY_PATH,
            MathMazeEngine.evaluatePath(puzzle, emptyList()).error,
        )
        assertEquals(
            MazePathError.WRONG_START,
            MathMazeEngine.evaluatePath(puzzle, listOf(2, 5, 8)).error,
        )
        assertEquals(
            MazePathError.REVISITS_CELL,
            MathMazeEngine.evaluatePath(puzzle, listOf(0, 1, 0, 1, 2, 5, 8)).error,
        )
        assertEquals(
            MazePathError.NOT_ADJACENT,
            MathMazeEngine.evaluatePath(puzzle, listOf(0, 2, 5, 8)).error,
        )
        assertEquals(
            MazePathError.WRONG_GOAL,
            MathMazeEngine.evaluatePath(puzzle, listOf(0, 1, 2)).error,
        )
        // 2 ÷ 3 is inexact: invalid path, no value.
        val divMaze = handMaze(target = 20, firstOp = MathOp.DIV)
        val inexact = MathMazeEngine.evaluatePath(divMaze, listOf(0, 1, 2, 5, 8))
        assertEquals(MazePathError.INEXACT_DIVISION, inexact.error)
        assertNull(inexact.value)
    }

    @Test
    fun `math maze solver returns null for an impossible target`() {
        val puzzle = MathMazeEngine.generate(MathMazeDifficulty.EASY, seed = 4L)
        val impossible = puzzle.copy(targetValue = 999_999)
        assertNull(MathMazeEngine.findPath(impossible))
    }
}
