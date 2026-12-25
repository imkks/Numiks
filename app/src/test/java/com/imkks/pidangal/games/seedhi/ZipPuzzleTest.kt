package com.imkks.pidangal.games.seedhi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZipPuzzleTest {

    @Test
    fun `generated solution always validates across sizes and seeds`() {
        for (size in 5..8) {
            for (seed in 1L..40L) {
                val puzzle = ZipGenerator.generate(size, seed)
                assertEquals(size * size, puzzle.solution.size)
                assertEquals(size * size, puzzle.solution.toSet().size)
                val check = puzzle.check(puzzle.solution)
                assertTrue("size $size seed $seed: $check", check.isSolved)
                assertTrue(puzzle.isSolved(puzzle.solution))
                // Waypoints: numbered 1..k, 1 at path start, k at path end,
                // encountered in order along the solution.
                assertEquals(
                    (1..puzzle.waypoints.size).toList(),
                    puzzle.waypoints.map { it.number },
                )
                assertEquals(puzzle.solution.first(), puzzle.startCell)
                assertEquals(puzzle.solution.last(), puzzle.endCell)
                val encountered = puzzle.solution.mapNotNull { puzzle.waypointAt(it) }
                assertEquals((1..puzzle.waypoints.size).toList(), encountered)
                // Adjacency along the whole solution.
                for ((a, b) in puzzle.solution.zipWithNext()) {
                    assertTrue(a.isAdjacentTo(b))
                }
            }
        }
    }

    @Test
    fun `generation is deterministic per seed`() {
        val a = ZipGenerator.generate(6, 123L)
        val b = ZipGenerator.generate(6, 123L)
        assertEquals(a, b)
        val c = ZipGenerator.generate(6, 124L)
        assertTrue(a.solution != c.solution)
    }

    @Test
    fun `waypoint counts scale with size`() {
        assertEquals(6, ZipGenerator.generate(5, 1L).waypoints.size)
        assertEquals(9, ZipGenerator.generate(6, 1L).waypoints.size)
        assertEquals(12, ZipGenerator.generate(7, 1L).waypoints.size)
        assertEquals(12, ZipGenerator.generate(8, 1L).waypoints.size)
    }

    @Test
    fun `legal prefix is accepted live, broken paths report the problem`() {
        val puzzle = ZipGenerator.generate(6, 5L)
        val prefix = puzzle.solution.take(10)
        val prefixCheck = puzzle.check(prefix)
        assertNull(prefixCheck.problem)
        assertTrue(prefixCheck.isLegalPrefix)
        assertFalse(prefixCheck.complete)
        assertFalse(prefixCheck.isSolved)

        assertEquals(ZipProblem.EMPTY_PATH, puzzle.check(emptyList()).problem)
        assertEquals(
            ZipProblem.WRONG_START,
            puzzle.check(listOf(puzzle.solution[1])).problem,
        )
        assertEquals(
            ZipProblem.OUT_OF_BOUNDS,
            puzzle.check(listOf(puzzle.startCell, Cell(-1, 0))).problem,
        )
        assertEquals(
            ZipProblem.REPEATED_CELL,
            puzzle.check(puzzle.solution.take(3) + puzzle.solution[1]).problem,
        )
        // Jump to a non-adjacent cell.
        val jumpTarget = (0 until 6).flatMap { r -> (0 until 6).map { c -> Cell(r, c) } }
            .first { !it.isAdjacentTo(puzzle.startCell) && it != puzzle.startCell }
        assertEquals(
            ZipProblem.NOT_ADJACENT,
            puzzle.check(listOf(puzzle.startCell, jumpTarget)).problem,
        )
    }

    @Test
    fun `waypoint order is enforced and wrong end rejected`() {
        // Hand-built 3x3: waypoints force a specific visiting order.
        val solution = listOf(
            Cell(0, 0), Cell(0, 1), Cell(0, 2),
            Cell(1, 2), Cell(1, 1), Cell(1, 0),
            Cell(2, 0), Cell(2, 1), Cell(2, 2),
        )
        val puzzle = ZipPuzzle(
            size = 3,
            waypoints = listOf(
                ZipWaypoint(1, Cell(0, 0)),
                ZipWaypoint(2, Cell(1, 0)),
                ZipWaypoint(3, Cell(2, 2)),
            ),
            solution = solution,
        )
        assertTrue(puzzle.isSolved(solution))
        // Path that reaches waypoint 2's cell only after touching 3's cell
        // region order is impossible here without repeats; instead visit
        // waypoint 3 early via the bottom row.
        val outOfOrder = listOf(
            Cell(0, 0), Cell(1, 0), // waypoint 2 reached second: fine so far
            Cell(2, 0), Cell(2, 1), Cell(2, 2), // waypoint 3 third: fine
        )
        assertNull(puzzle.check(outOfOrder).problem)
        val wrongOrder = listOf(Cell(0, 0), Cell(0, 1), Cell(0, 2), Cell(1, 2), Cell(2, 2))
        assertEquals(ZipProblem.WAYPOINT_OUT_OF_ORDER, puzzle.check(wrongOrder).problem)
        // Full coverage in waypoint order but ending away from waypoint 3:
        // swap the last two cells of the solution is not adjacent-legal, so
        // build a full path that visits 3 mid-way... that is out-of-order
        // for the *last* waypoint only if a later waypoint exists; with 3
        // as the final number, visiting it before covering all cells and
        // ending elsewhere is WRONG_END.
        val wrongEnd = listOf(
            Cell(0, 0), Cell(0, 1), Cell(0, 2),
            Cell(1, 2), Cell(1, 1), Cell(1, 0), // waypoint 2
            Cell(2, 0), Cell(2, 1), Cell(2, 2), // waypoint 3 = end: solved
        )
        assertTrue(puzzle.isSolved(wrongEnd))
        val endsElsewhere = ZipPuzzle(
            size = 3,
            waypoints = listOf(
                ZipWaypoint(1, Cell(0, 0)),
                ZipWaypoint(2, Cell(2, 2)),
            ),
            solution = solution,
        )
        val fullButWrongEnd = listOf(
            Cell(0, 0), Cell(1, 0), Cell(2, 0),
            Cell(2, 1), Cell(2, 2), // waypoint 2 visited mid-path
            Cell(1, 2), Cell(0, 2), Cell(0, 1), Cell(1, 1),
        )
        assertEquals(ZipProblem.WRONG_END, endsElsewhere.check(fullButWrongEnd).problem)
    }

    @Test
    fun `hint follows solution prefix and stops on divergence`() {
        val puzzle = ZipGenerator.generate(5, 9L)
        assertEquals(puzzle.solution[0], puzzle.hintNext(emptyList()))
        assertEquals(puzzle.solution[3], puzzle.hintNext(puzzle.solution.take(3)))
        assertNull(puzzle.hintNext(puzzle.solution))
        val diverged = listOf(puzzle.startCell) +
            puzzle.startCell.neighbours(5).first { it != puzzle.solution[1] }
        assertNull(puzzle.hintNext(diverged))
    }
}
