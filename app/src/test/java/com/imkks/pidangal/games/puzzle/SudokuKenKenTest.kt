package com.imkks.pidangal.games.puzzle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SudokuKenKenTest {

    // -- Sudoku --------------------------------------------------------------

    private fun assertValidSudoku(puzzle: SudokuPuzzle) {
        val n = puzzle.size.size
        assertEquals(n * n, puzzle.givens.size)
        assertTrue("solution must be a valid full grid", SudokuEngine.isSolved(puzzle.solution, puzzle.size))
        for (index in puzzle.givens.indices) {
            if (puzzle.givens[index] != 0) {
                assertEquals(puzzle.solution[index], puzzle.givens[index])
            }
        }
        assertEquals(
            "puzzle must have exactly one solution",
            1, SudokuEngine.countSolutions(puzzle.givens, puzzle.size, cap = 2),
        )
        assertEquals(puzzle.solution, SudokuEngine.solve(puzzle.givens, puzzle.size))
    }

    @Test
    fun `sudoku 6x6 unique solution across seeds and difficulties`() {
        for (difficulty in SudokuDifficulty.entries) {
            for (seed in 1L..10L) {
                assertValidSudoku(SudokuEngine.generate(SudokuSize.SIX, difficulty, seed))
            }
        }
    }

    @Test
    fun `sudoku 9x9 unique solution across seeds and difficulties`() {
        for (difficulty in SudokuDifficulty.entries) {
            for (seed in 1L..3L) {
                assertValidSudoku(SudokuEngine.generate(SudokuSize.NINE, difficulty, seed))
            }
        }
        for (seed in 4L..8L) {
            assertValidSudoku(
                SudokuEngine.generate(SudokuSize.NINE, SudokuDifficulty.MEDIUM, seed),
            )
        }
    }

    @Test
    fun `sudoku deterministic per seed and givens near difficulty target`() {
        val a = SudokuEngine.generate(SudokuSize.NINE, SudokuDifficulty.HARD, seed = 42L)
        val b = SudokuEngine.generate(SudokuSize.NINE, SudokuDifficulty.HARD, seed = 42L)
        assertEquals(a.givens, b.givens)
        assertEquals(a.solution, b.solution)
        for (difficulty in SudokuDifficulty.entries) {
            val puzzle = SudokuEngine.generate(SudokuSize.NINE, difficulty, seed = 7L)
            val target = difficulty.targetGivens(SudokuSize.NINE)
            assertTrue(
                "givens ${puzzle.givenCount} too far above target $target",
                puzzle.givenCount <= target + 6,
            )
        }
    }

    @Test
    fun `sudoku difficulty monotonic - fewer givens when harder`() {
        fun avgGivens(difficulty: SudokuDifficulty): Double =
            (1L..6L).map {
                SudokuEngine.generate(SudokuSize.SIX, difficulty, it).givenCount
            }.average()
        assertTrue(avgGivens(SudokuDifficulty.EASY) > avgGivens(SudokuDifficulty.MEDIUM))
        assertTrue(avgGivens(SudokuDifficulty.MEDIUM) > avgGivens(SudokuDifficulty.EXPERT))
    }

    @Test
    fun `sudoku conflicts, legality and solved checks`() {
        val puzzle = SudokuEngine.generate(SudokuSize.SIX, SudokuDifficulty.EASY, seed = 3L)
        assertTrue(SudokuEngine.conflicts(puzzle.givens, SudokuSize.SIX).isEmpty())
        assertFalse(SudokuEngine.isSolved(puzzle.givens, SudokuSize.SIX))
        assertTrue(SudokuEngine.isSolved(puzzle.solution, SudokuSize.SIX))

        // Duplicate a value inside its row: both cells conflict.
        val corrupted = puzzle.solution.toMutableList()
        corrupted[1] = corrupted[0]
        val conflicts = SudokuEngine.conflicts(corrupted, SudokuSize.SIX)
        assertTrue(0 in conflicts && 1 in conflicts)
        assertFalse(SudokuEngine.isSolved(corrupted, SudokuSize.SIX))

        // Out-of-range values conflict; blanks never do.
        val outOfRange = puzzle.givens.toMutableList()
        val blank = outOfRange.indexOfFirst { it == 0 }
        outOfRange[blank] = 99
        assertEquals(setOf(blank), SudokuEngine.conflicts(outOfRange, SudokuSize.SIX))

        // The solution value is always a legal placement on a blank.
        assertTrue(
            SudokuEngine.isLegalPlacement(
                puzzle.givens, SudokuSize.SIX, blank, puzzle.solution[blank],
            ),
        )
        assertFalse(
            SudokuEngine.isLegalPlacement(puzzle.givens, SudokuSize.SIX, blank, 99),
        )
    }

    @Test
    fun `sudoku solver edge cases - contradictory and empty grids`() {
        val contradictory = MutableList(36) { 0 }
        contradictory[0] = 1
        contradictory[1] = 1
        assertEquals(0, SudokuEngine.countSolutions(contradictory, SudokuSize.SIX, cap = 2))
        assertEquals(null, SudokuEngine.solve(contradictory, SudokuSize.SIX))
        // Empty grid has many solutions; the cap stops counting at 2.
        assertEquals(
            2,
            SudokuEngine.countSolutions(List(36) { 0 }, SudokuSize.SIX, cap = 2),
        )
    }

    // -- KenKen ----------------------------------------------------------------

    private fun assertValidKenKen(puzzle: KenKenPuzzle) {
        val n = puzzle.size
        // Cages partition the board, are connected, sized 1..3.
        val covered = puzzle.cages.flatMap { it.cells }
        assertEquals((0 until n * n).toSet(), covered.toSet())
        assertEquals(n * n, covered.size)
        for (cage in puzzle.cages) {
            assertTrue(cage.cells.size in 1..3)
            assertTrue("cage must be connected", isConnected(cage.cells, n))
            if (cage.op == KenKenOp.SUB || cage.op == KenKenOp.DIV) {
                assertEquals(2, cage.cells.size)
            }
            // Clue agrees with the solution values, checked independently.
            val values = cage.cells.map { puzzle.solution[it] }
            val expected = when (cage.op) {
                KenKenOp.GIVEN -> values[0]
                KenKenOp.ADD -> values.sum()
                KenKenOp.MULT -> values.fold(1) { acc, v -> acc * v }
                KenKenOp.SUB -> kotlin.math.abs(values[0] - values[1])
                KenKenOp.DIV -> maxOf(values[0], values[1]) / minOf(values[0], values[1])
            }
            assertEquals("clue mismatch for $cage", expected, cage.target)
        }
        // Solution is Latin.
        for (r in 0 until n) {
            assertEquals((1..n).toSet(), (0 until n).map { puzzle.solution[r * n + it] }.toSet())
            assertEquals((1..n).toSet(), (0 until n).map { puzzle.solution[it * n + r] }.toSet())
        }
        // Unique solution, and the solver finds the intended one.
        assertEquals(1, KenKenEngine.countSolutions(puzzle, cap = 2))
        assertEquals(puzzle.solution, KenKenEngine.solve(puzzle))
        assertTrue(KenKenEngine.isSolved(puzzle, puzzle.solution))
        // Givens are a subset of the solution.
        for (index in puzzle.givens.indices) {
            if (puzzle.givens[index] != 0) {
                assertEquals(puzzle.solution[index], puzzle.givens[index])
            }
        }
    }

    private fun isConnected(cells: List<Int>, size: Int): Boolean {
        val cellSet = cells.toSet()
        val seen = mutableSetOf(cells.first())
        val stack = mutableListOf(cells.first())
        while (stack.isNotEmpty()) {
            val cell = stack.removeAt(stack.lastIndex)
            val row = cell / size
            val col = cell % size
            for ((dr, dc) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                val next = (row + dr) * size + (col + dc)
                if (row + dr in 0 until size && col + dc in 0 until size &&
                    next in cellSet && seen.add(next)
                ) {
                    stack.add(next)
                }
            }
        }
        return seen.size == cells.size
    }

    @Test
    fun `kenken 4x4 unique solution across seeds and difficulties`() {
        for (difficulty in KenKenDifficulty.entries) {
            for (seed in 1L..8L) {
                assertValidKenKen(KenKenEngine.generate(4, difficulty, seed))
            }
        }
    }

    @Test
    fun `kenken 5x5 and 6x6 unique solution across seeds`() {
        for (seed in 1L..6L) {
            assertValidKenKen(KenKenEngine.generate(5, KenKenDifficulty.MEDIUM, seed))
        }
        for (seed in 1L..3L) {
            assertValidKenKen(KenKenEngine.generate(6, KenKenDifficulty.HARD, seed))
        }
    }

    @Test
    fun `kenken deterministic per seed`() {
        val a = KenKenEngine.generate(5, KenKenDifficulty.HARD, seed = 99L)
        val b = KenKenEngine.generate(5, KenKenDifficulty.HARD, seed = 99L)
        assertEquals(a.solution, b.solution)
        assertEquals(a.cages, b.cages)
    }

    @Test
    fun `kenken easy uses only addition and given cages`() {
        for (seed in 1L..10L) {
            val puzzle = KenKenEngine.generate(4, KenKenDifficulty.EASY, seed)
            assertTrue(puzzle.cages.all { it.op == KenKenOp.ADD || it.op == KenKenOp.GIVEN })
        }
    }

    @Test
    fun `kenken conflicts and cage states`() {
        val puzzle = KenKenEngine.generate(4, KenKenDifficulty.MEDIUM, seed = 5L)
        assertTrue(KenKenEngine.conflicts(puzzle, puzzle.givens).isEmpty())
        assertFalse(KenKenEngine.isSolved(puzzle, puzzle.givens))

        // Swap two solution digits in a row: Latin rules break.
        val corrupted = puzzle.solution.toMutableList()
        val tmp = corrupted[0]; corrupted[0] = corrupted[1]; corrupted[1] = tmp
        assertTrue(KenKenEngine.conflicts(puzzle, corrupted).isNotEmpty())
        assertFalse(KenKenEngine.isSolved(puzzle, corrupted))

        // Cage arithmetic states, checked directly.
        val addCage = KenKenCage(0, listOf(0, 1), target = 3, op = KenKenOp.ADD)
        assertEquals(
            CageState.INCOMPLETE,
            KenKenEngine.cageState(addCage, listOf(1, 0) + List(14) { 0 }, size = 4),
        )
        assertEquals(
            CageState.SATISFIED,
            KenKenEngine.cageState(addCage, listOf(1, 2) + List(14) { 0 }, size = 4),
        )
        assertEquals(
            CageState.VIOLATED,
            KenKenEngine.cageState(addCage, listOf(4, 4) + List(14) { 0 }, size = 4),
        )
        // Partial fill already impossible: 4 + blank can never make 3.
        assertEquals(
            CageState.VIOLATED,
            KenKenEngine.cageState(addCage, listOf(4, 0) + List(14) { 0 }, size = 4),
        )
    }
}
