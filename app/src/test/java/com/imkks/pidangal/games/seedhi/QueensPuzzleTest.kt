package com.imkks.pidangal.games.seedhi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class QueensPuzzleTest {

    /** Independent legality audit of a claimed solution. */
    private fun assertLegalSolution(puzzle: QueensPuzzle) {
        val size = puzzle.size
        assertEquals(size, puzzle.solution.size)
        assertEquals((0 until size).toSet(), puzzle.solution.map { it.row }.toSet())
        assertEquals((0 until size).toSet(), puzzle.solution.map { it.col }.toSet())
        assertEquals(
            (0 until size).toSet(),
            puzzle.solution.map { puzzle.regionAt(it) }.toSet(),
        )
        for (a in puzzle.solution) {
            for (b in puzzle.solution) {
                if (a != b) {
                    assertTrue(
                        "queens touch: $a $b",
                        abs(a.row - b.row) > 1 || abs(a.col - b.col) > 1,
                    )
                }
            }
        }
        // Regions: every id used, sizes sum to the board, each connected.
        val allCells = (0 until size).flatMap { r -> (0 until size).map { c -> Cell(r, c) } }
        assertEquals(size * size, allCells.size)
        for (region in 0 until size) {
            val cells = puzzle.cellsOfRegion(region)
            assertTrue("region $region empty", cells.isNotEmpty())
            assertTrue(
                "region $region too big: ${cells.size}",
                cells.size <= 2 * size,
            )
            val seen = mutableSetOf(cells.first())
            val stack = mutableListOf(cells.first())
            while (stack.isNotEmpty()) {
                val cell = stack.removeAt(stack.lastIndex)
                for (next in cell.neighbours(size)) {
                    if (puzzle.regionAt(next) == region && seen.add(next)) stack.add(next)
                }
            }
            assertEquals("region $region not connected", cells.toSet(), seen)
        }
    }

    @Test
    fun `generated puzzles have exactly one solution at every ladder size`() {
        for (size in 5..8) {
            for (seed in 1L..16L) {
                val puzzle = QueensGenerator.generate(size, seed)
                assertLegalSolution(puzzle)
                assertEquals(
                    "size $size seed $seed must be unique",
                    1, QueensSolver.countSolutions(puzzle.regions, cap = 2),
                )
                assertEquals(puzzle.solution, QueensSolver.solve(puzzle.regions))
                assertTrue(puzzle.isSolved(puzzle.solution))
                assertTrue(puzzle.check(puzzle.solution).complete)
            }
        }
    }

    @Test
    fun `generation is deterministic per seed`() {
        val a = QueensGenerator.generate(7, 123L)
        val b = QueensGenerator.generate(7, 123L)
        assertEquals(a, b)
        val c = QueensGenerator.generate(7, 124L)
        assertTrue(a.regions != c.regions || a.solution != c.solution)
    }

    @Test
    fun `solver counts zero and multiple solutions correctly`() {
        // Regions = rows: region rule adds nothing, many placements exist.
        val rowRegions = List(5) { row -> List(5) { row } }
        assertEquals(2, QueensSolver.countSolutions(rowRegions, cap = 2))
        assertTrue(QueensSolver.countSolutions(rowRegions, cap = 100) > 2)
        // All cells one region: at most one queen, no full placement.
        val oneRegion = List(5) { List(5) { 0 } }
        assertEquals(0, QueensSolver.countSolutions(oneRegion, cap = 2))
        assertNull(QueensSolver.solve(oneRegion))
    }

    @Test
    fun `check flags conflicts and accepts legal prefixes`() {
        val puzzle = QueensGenerator.generate(6, 9L)
        // Legal prefix of the solution.
        val prefix = puzzle.solution.take(3)
        val prefixCheck = puzzle.check(prefix)
        assertNull(prefixCheck.problem)
        assertFalse(prefixCheck.complete)
        assertTrue(prefixCheck.conflictCells.isEmpty())

        // Empty placement is legal but not complete.
        assertNull(puzzle.check(emptyList()).problem)
        assertFalse(puzzle.check(emptyList()).complete)

        // Out of bounds and duplicates.
        assertEquals(
            QueensProblem.OUT_OF_BOUNDS,
            puzzle.check(listOf(Cell(0, 6))).problem,
        )
        assertEquals(
            QueensProblem.DUPLICATE_CELL,
            puzzle.check(listOf(Cell(0, 0), Cell(0, 0))).problem,
        )

        // Same row, same column, touching diagonally: all conflicts, and
        // both queens are reported for highlighting.
        val queen = puzzle.solution.first()
        val sameRow = Cell(queen.row, (queen.col + 2) % puzzle.size)
        val rowCheck = puzzle.check(listOf(queen, sameRow))
        assertEquals(QueensProblem.CONFLICT, rowCheck.problem)
        assertEquals(setOf(queen, sameRow), rowCheck.conflictCells)

        val diagonal = Cell(
            (queen.row + 1) % puzzle.size,
            if (queen.col + 1 < puzzle.size) queen.col + 1 else queen.col - 1,
        )
        // Diagonal neighbour of a row-0 queen is row 1; ensure adjacency.
        val touching = if (queen.row + 1 < puzzle.size) {
            Cell(queen.row + 1, if (queen.col + 1 < puzzle.size) queen.col + 1 else queen.col - 1)
        } else {
            diagonal
        }
        val touchCheck = puzzle.check(listOf(queen, touching))
        assertEquals(QueensProblem.CONFLICT, touchCheck.problem)
        assertTrue(queen in touchCheck.conflictCells)
        assertTrue(touching in touchCheck.conflictCells)

        // Same region (non-touching cells of one region) conflicts too.
        val region = puzzle.regionAt(queen)
        val regionMate = puzzle.cellsOfRegion(region).firstOrNull { cell ->
            cell != queen &&
                cell.row != queen.row && cell.col != queen.col &&
                (abs(cell.row - queen.row) > 1 || abs(cell.col - queen.col) > 1)
        }
        if (regionMate != null) {
            assertEquals(
                QueensProblem.CONFLICT,
                puzzle.check(listOf(queen, regionMate)).problem,
            )
        }
    }

    @Test
    fun `hint and wrong-queen helpers follow the solution`() {
        val puzzle = QueensGenerator.generate(5, 4L)
        assertEquals(puzzle.solution.first(), puzzle.hintCell(emptyList()))
        assertEquals(puzzle.solution[2], puzzle.hintCell(puzzle.solution.take(2)))
        assertNull(puzzle.hintCell(puzzle.solution))
        val wrong = (0 until 5).flatMap { r -> (0 until 5).map { c -> Cell(r, c) } }
            .first { it !in puzzle.solution }
        assertEquals(setOf(wrong), puzzle.wrongQueens(puzzle.solution.take(2) + wrong))
        assertTrue(puzzle.wrongQueens(puzzle.solution).isEmpty())
    }
}
