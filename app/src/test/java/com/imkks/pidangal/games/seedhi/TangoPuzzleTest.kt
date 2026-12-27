package com.imkks.pidangal.games.seedhi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TangoPuzzleTest {

    /** Independent audit of a claimed solution grid against the rules. */
    private fun assertLegalSolution(puzzle: TangoPuzzle) {
        val size = puzzle.size
        val half = size / 2
        assertEquals(size, puzzle.solution.size)
        for (row in 0 until size) {
            assertEquals(half, puzzle.solution[row].count { it == TangoCell.SUN })
            assertEquals(half, puzzle.solution[row].count { it == TangoCell.MOON })
        }
        for (col in 0 until size) {
            assertEquals(half, (0 until size).count { puzzle.solution[it][col] == TangoCell.SUN })
        }
        for (row in 0 until size) {
            for (col in 0 until size) {
                if (col + 2 < size) {
                    val trio = (0..2).map { puzzle.solution[row][col + it] }
                    assertTrue("three in row $row", trio.toSet().size > 1)
                }
                if (row + 2 < size) {
                    val trio = (0..2).map { puzzle.solution[row + it][col] }
                    assertTrue("three in col $col", trio.toSet().size > 1)
                }
            }
        }
        for ((cell, given) in puzzle.givens) {
            assertEquals(given, puzzle.solution[cell.row][cell.col])
        }
        for (constraint in puzzle.constraints) {
            assertTrue(constraint.a.isAdjacentTo(constraint.b))
            val va = puzzle.solution[constraint.a.row][constraint.a.col]
            val vb = puzzle.solution[constraint.b.row][constraint.b.col]
            assertEquals(constraint.equal, va == vb)
        }
    }

    @Test
    fun `generated puzzles have exactly one solution at every ladder size`() {
        for (size in listOf(4, 6, 8)) {
            for (seed in 1L..12L) {
                val puzzle = TangoGenerator.generate(size, seed)
                assertLegalSolution(puzzle)
                assertEquals(
                    "size $size seed $seed must be unique",
                    1,
                    TangoSolver.countSolutions(size, puzzle.givens, puzzle.constraints, cap = 2),
                )
                assertEquals(
                    puzzle.solution,
                    TangoSolver.solve(size, puzzle.givens, puzzle.constraints),
                )
                assertTrue(
                    puzzle.isSolved(puzzle.solution.map { row -> row.map { it as TangoCell? } })
                )
                // Givens/constraints stay in the intended ballpark.
                assertTrue(puzzle.givens.size >= 2)
                assertTrue(puzzle.constraints.size <= TangoGenerator.defaultConstraints(size) + 4)
            }
        }
    }

    @Test
    fun `generation is deterministic per seed`() {
        val a = TangoGenerator.generate(6, 77L)
        val b = TangoGenerator.generate(6, 77L)
        assertEquals(a, b)
        val c = TangoGenerator.generate(6, 78L)
        assertTrue(a.solution != c.solution || a.givens != c.givens)
    }

    @Test
    fun `solver counts zero and multiple solutions correctly`() {
        // No givens, no constraints: many solutions.
        assertEquals(2, TangoSolver.countSolutions(4, emptyMap(), emptyList(), cap = 2))
        // Contradictory givens: three suns forced in one row.
        val bad = mapOf(
            Cell(0, 0) to TangoCell.SUN,
            Cell(0, 1) to TangoCell.SUN,
            Cell(0, 2) to TangoCell.SUN,
        )
        assertEquals(0, TangoSolver.countSolutions(4, bad, emptyList(), cap = 2))
        assertNull(TangoSolver.solve(4, bad, emptyList()))
        // A full given grid solves to itself, uniquely.
        val puzzle = TangoGenerator.generate(4, 2L)
        val allGiven = (0 until 4).flatMap { r ->
            (0 until 4).map { c -> Cell(r, c) to puzzle.solution[r][c] }
        }.toMap()
        assertEquals(1, TangoSolver.countSolutions(4, allGiven, emptyList(), cap = 2))
        assertEquals(puzzle.solution, TangoSolver.solve(4, allGiven, emptyList()))
    }

    @Test
    fun `check accepts legal partials and flags each violation kind`() {
        val puzzle = TangoGenerator.generate(6, 5L)
        val start = puzzle.startGrid()
        val startCheck = puzzle.check(start)
        assertNull(startCheck.problem)
        assertFalse(startCheck.complete)

        // Wrong size.
        assertEquals(TangoProblem.WRONG_SIZE, puzzle.check(listOf(listOf(null))).problem)

        // Changing a given.
        val (givenCell, givenValue) = puzzle.givens.entries.first()
        val changed = start.map { it.toMutableList() }
        changed[givenCell.row][givenCell.col] = givenValue.other()
        val changedCheck = puzzle.check(changed)
        assertEquals(TangoProblem.GIVEN_CHANGED, changedCheck.problem)
        assertTrue(givenCell in changedCheck.conflictCells)

        // Violating a constraint on an otherwise empty board.
        val bare = TangoPuzzle(
            size = 4,
            givens = emptyMap(),
            constraints = listOf(TangoConstraint(Cell(0, 0), Cell(0, 1), equal = true)),
            solution = TangoGenerator.generate(4, 1L).solution,
        )
        val violated = List(4) { MutableList<TangoCell?>(4) { null } }
        violated[0][0] = TangoCell.SUN
        violated[0][1] = TangoCell.MOON
        assertEquals(TangoProblem.CONSTRAINT_VIOLATED, bare.check(violated).problem)
        assertEquals(setOf(Cell(0, 0), Cell(0, 1)), bare.check(violated).conflictCells)

        // Three in a line.
        val trio = List(4) { MutableList<TangoCell?>(4) { null } }
        trio[1][0] = TangoCell.SUN
        trio[1][1] = TangoCell.SUN
        trio[1][2] = TangoCell.SUN
        val trioCheck = bare.copy(constraints = emptyList()).check(trio)
        assertEquals(TangoProblem.THREE_IN_A_LINE, trioCheck.problem)
        assertTrue(Cell(1, 1) in trioCheck.conflictCells)

        // Count exceeded without three-in-a-line: suns at 0,1,3 of a 4-row
        // (half is 2) — three-in-a-line does not apply, count does.
        val counted = List(4) { MutableList<TangoCell?>(4) { null } }
        counted[2][0] = TangoCell.SUN
        counted[2][1] = TangoCell.SUN
        counted[2][3] = TangoCell.SUN
        assertEquals(
            TangoProblem.COUNT_EXCEEDED,
            bare.copy(constraints = emptyList()).check(counted).problem,
        )
    }

    @Test
    fun `club 1 targets keep at least four givens after stripping`() {
        // Row 13: Club 1 target 6 constraints / 5 givens, floor target-1.
        val (constraints, givens) = TangoGenerator.targetsFor(4, difficulty = 1, secondHalf = false)
        assertEquals(6, constraints)
        assertEquals(5, givens)
        for (seed in 1L..12L) {
            val puzzle = TangoGenerator.generate(4, seed, constraints, givens)
            assertTrue("seed $seed givens ${puzzle.givens.size}", puzzle.givens.size >= givens - 1)
            assertEquals(1, TangoSolver.countSolutions(4, puzzle.givens, puzzle.constraints, cap = 2))
        }
    }

    @Test
    fun `hint points at first wrong or empty cell`() {
        val puzzle = TangoGenerator.generate(6, 8L)
        val start = puzzle.startGrid()
        val hint = puzzle.hintCell(start)!!
        assertEquals(puzzle.solution[hint.first.row][hint.first.col], hint.second)
        assertNull(start[hint.first.row][hint.first.col])
        val solved = puzzle.solution.map { row -> row.map { it as TangoCell? } }
        assertNull(puzzle.hintCell(solved))
        // One wrong cell: hint finds exactly it.
        val wrong = solved.map { it.toMutableList() }
        wrong[5][5] = puzzle.solution[5][5].other()
        assertEquals(Cell(5, 5) to puzzle.solution[5][5], puzzle.hintCell(wrong))
    }
}
