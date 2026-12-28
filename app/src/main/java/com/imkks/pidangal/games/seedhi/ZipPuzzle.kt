package com.imkks.pidangal.games.seedhi

import kotlin.random.Random
import kotlin.random.nextInt

/** Board coordinate shared by the Seedhi puzzle engines. Row-major, 0-based. */
data class Cell(val row: Int, val col: Int) {
    fun neighbours(size: Int): List<Cell> = listOf(
        Cell(row - 1, col), Cell(row + 1, col), Cell(row, col - 1), Cell(row, col + 1),
    ).filter { it.row in 0 until size && it.col in 0 until size }

    fun isAdjacentTo(other: Cell): Boolean =
        kotlin.math.abs(row - other.row) + kotlin.math.abs(col - other.col) == 1
}

/** One numbered Zip waypoint: visit [cell] as the [number]-th waypoint. */
data class ZipWaypoint(val number: Int, val cell: Cell)

/** Why a Zip path is not (yet) a solution; null problem + complete = solved. */
enum class ZipProblem {
    EMPTY_PATH,
    OUT_OF_BOUNDS,
    REPEATED_CELL,
    NOT_ADJACENT,
    WRONG_START,
    WAYPOINT_OUT_OF_ORDER,
    WRONG_END,
}

/**
 * Result of [ZipPuzzle.check]. [problem] is null when the path is a legal
 * prefix (possibly the full solution); [complete] is true only for a full
 * solution. A legal-but-unfinished path has problem == null, complete ==
 * false, so the UI can validate live while the player draws.
 */
data class ZipCheck(val problem: ZipProblem?, val complete: Boolean) {
    val isLegalPrefix: Boolean get() = problem == null
    val isSolved: Boolean get() = problem == null && complete
}

/**
 * Zip (LinkedIn-style): draw one path that covers every cell exactly once,
 * visiting the numbered waypoints in order 1, 2, 3, ….
 *
 * Generation is constructive: a Hamiltonian path is built by random
 * "backbite" moves from a snake path (each move preserves Hamiltonicity),
 * then waypoints are dropped along it (1 at the start, the last number at
 * the end). The stored [solution] therefore always validates. Other
 * Hamiltonian paths through the waypoints in order are also accepted by
 * [check] — Zip does not require a unique solution, any legal full path
 * wins.
 */
data class ZipPuzzle(
    val size: Int,
    val waypoints: List<ZipWaypoint>,
    val solution: List<Cell>,
) {
    private val waypointByCell: Map<Cell, Int> = waypoints.associate { it.cell to it.number }

    val cellCount: Int get() = size * size
    val startCell: Cell get() = waypoints.first().cell
    val endCell: Cell get() = waypoints.last().cell

    /** Waypoint number on [cell], or null for a plain cell. */
    fun waypointAt(cell: Cell): Int? = waypointByCell[cell]

    /**
     * Validate a player path (full or partial). Checks, in order: non-empty,
     * in bounds, starts on waypoint 1, no repeats, consecutive cells
     * adjacent, waypoints encountered strictly in order, and — for a path
     * covering every cell — ends on the final waypoint.
     */
    fun check(path: List<Cell>): ZipCheck {
        if (path.isEmpty()) return ZipCheck(ZipProblem.EMPTY_PATH, complete = false)
        if (path.any { it.row !in 0 until size || it.col !in 0 until size }) {
            return ZipCheck(ZipProblem.OUT_OF_BOUNDS, complete = false)
        }
        if (path.first() != startCell) return ZipCheck(ZipProblem.WRONG_START, complete = false)
        if (path.toSet().size != path.size) {
            return ZipCheck(ZipProblem.REPEATED_CELL, complete = false)
        }
        for (i in 1 until path.size) {
            if (!path[i - 1].isAdjacentTo(path[i])) {
                return ZipCheck(ZipProblem.NOT_ADJACENT, complete = false)
            }
        }
        var expectedNext = 1
        for (cell in path) {
            val number = waypointByCell[cell] ?: continue
            if (number != expectedNext) {
                return ZipCheck(ZipProblem.WAYPOINT_OUT_OF_ORDER, complete = false)
            }
            expectedNext++
        }
        if (path.size < cellCount) return ZipCheck(problem = null, complete = false)
        if (path.last() != endCell) return ZipCheck(ZipProblem.WRONG_END, complete = false)
        return ZipCheck(problem = null, complete = true)
    }

    fun isSolved(path: List<Cell>): Boolean = check(path).isSolved

    /**
     * True when [path] is unfinished but its head has no unvisited
     * neighbour — the player is trapped and must undo. [check] alone
     * calls this a legal prefix, so without this the board just looks
     * stuck with no explanation.
     */
    fun isDeadEnd(path: List<Cell>): Boolean {
        if (path.isEmpty() || path.size >= cellCount) return false
        val visited = path.toSet()
        return path.last().neighbours(size).none { it !in visited }
    }

    /**
     * Hint support: the next solution cell when [path] is still a prefix of
     * the stored solution; null when the player has diverged (UI should
     * suggest undoing back to the divergence) or the path is complete.
     * Charge the hint via [SeedhiLadder.onHint] before showing it.
     */
    fun hintNext(path: List<Cell>): Cell? {
        if (path.size >= solution.size) return null
        if (solution.subList(0, path.size) != path) return null
        return solution[path.size]
    }
}

object ZipGenerator {

    /**
     * Generate a [size]×[size] Zip puzzle deterministically from [seed].
     * [waypointCount] defaults to roughly one waypoint per four cells
     * (6 on 5×5, 9 on 6×6, capped at 12).
     */
    fun generate(size: Int, seed: Long, waypointCount: Int = defaultWaypoints(size)): ZipPuzzle {
        require(size >= 3) { "Zip needs at least 3x3, was $size" }
        val cells = size * size
        val count = waypointCount.coerceIn(2, cells)
        val random = Random(seed)
        val path = hamiltonianPath(size, random)
        val indices = waypointIndices(cells, count, random)
        val waypoints = indices.mapIndexed { i, pathIndex ->
            ZipWaypoint(number = i + 1, cell = path[pathIndex])
        }
        return ZipPuzzle(size = size, waypoints = waypoints, solution = path)
    }

    fun defaultWaypoints(size: Int): Int = (size * size / 4).coerceIn(4, 12)

    /**
     * Difficulty-scaled waypoint count: fewer waypoints at higher difficulty
     * and in the second half of a club mean longer deduced segments between
     * anchors (still keeping at least 4 waypoints).
     */
    fun waypointsFor(size: Int, difficulty: Int, secondHalf: Boolean = false): Int {
        val d = difficulty.coerceIn(1, 5)
        val base = defaultWaypoints(size)
        val clubReduction = if (d >= 5) 3 else if (d >= 4) 1 else 0
        val halfReduction = if (secondHalf) 1 else 0
        return (base - clubReduction - halfReduction).coerceIn(4, size * size)
    }

    /**
     * Random Hamiltonian path via backbite moves from a boustrophedon
     * snake: pick an endpoint, connect it to a random non-predecessor
     * neighbour, and reverse the tail segment — the path stays Hamiltonian
     * by construction, no search or backtracking needed at any size.
     */
    private fun hamiltonianPath(size: Int, random: Random): List<Cell> {
        val path = mutableListOf<Cell>()
        for (row in 0 until size) {
            val cols = if (row % 2 == 0) 0 until size else size - 1 downTo 0
            for (col in cols) path.add(Cell(row, col))
        }
        val position = IntArray(size * size)
        fun reindex() {
            for ((i, cell) in path.withIndex()) position[cell.row * size + cell.col] = i
        }
        reindex()
        repeat(size * size * BACKBITE_ROUNDS) {
            if (random.nextBoolean()) {
                path.reverse()
                reindex()
            }
            val endpoint = path.last()
            val predecessor = path[path.size - 2]
            val candidates = endpoint.neighbours(size).filter { it != predecessor }
            if (candidates.isEmpty()) return@repeat
            val target = candidates[random.nextInt(candidates.size)]
            val k = position[target.row * size + target.col]
            // Reverse path[k+1..end]: endpoint becomes adjacent to target,
            // old path[k+1] becomes the new endpoint.
            var lo = k + 1
            var hi = path.size - 1
            while (lo < hi) {
                val tmp = path[lo]; path[lo] = path[hi]; path[hi] = tmp
                lo++; hi--
            }
            reindex()
        }
        return path.toList()
    }

    /**
     * Sorted path indices for waypoints: always 0 and cells-1, interior
     * indices random with a minimum gap of 2 steps so numbers are never
     * bunched; falls back to even spacing if sampling keeps failing.
     */
    private fun waypointIndices(cells: Int, count: Int, random: Random): List<Int> {
        if (count == 2) return listOf(0, cells - 1)
        repeat(MAX_WAYPOINT_ATTEMPTS) {
            val interior = (2 until cells - 2).shuffled(random).take(count - 2).sorted()
            val indices = listOf(0) + interior + listOf(cells - 1)
            val gapsOk = indices.zipWithNext().all { (a, b) -> b - a >= 2 }
            if (gapsOk) return indices
        }
        return (0 until count).map { it * (cells - 1) / (count - 1) }
    }

    private const val BACKBITE_ROUNDS = 60
    private const val MAX_WAYPOINT_ATTEMPTS = 200
}
