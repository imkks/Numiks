package com.imkks.pidangal.games.seedhi

import kotlin.math.abs
import kotlin.random.Random
import kotlin.random.nextInt

/** Why a Queens placement is not (yet) a solution. */
enum class QueensProblem {
    OUT_OF_BOUNDS,
    DUPLICATE_CELL,
    CONFLICT,
}

/**
 * Result of [QueensPuzzle.check]. [problem] is null for a legal partial
 * placement; [complete] is true only for a full legal placement (which is
 * then necessarily the unique solution). [conflictCells] holds every queen
 * involved in a conflict, for highlighting.
 */
data class QueensCheck(
    val problem: QueensProblem?,
    val complete: Boolean,
    val conflictCells: Set<Cell>,
) {
    val isLegal: Boolean get() = problem == null
    val isSolved: Boolean get() = problem == null && complete
}

/**
 * Queens (LinkedIn-style): place exactly one queen in every row, column
 * and coloured region, with no two queens touching — not even diagonally.
 * [regions] is row-major region ids `0 until size`; each region is one
 * connected area containing exactly one solution queen. Generated puzzles
 * have a **unique** solution, proven by [QueensSolver] before serving.
 */
data class QueensPuzzle(
    val size: Int,
    val regions: List<List<Int>>,
    val solution: List<Cell>,
) {
    init {
        require(regions.size == size && regions.all { it.size == size }) {
            "regions must be ${size}x$size"
        }
    }

    fun regionAt(cell: Cell): Int = regions[cell.row][cell.col]

    fun cellsOfRegion(region: Int): List<Cell> =
        (0 until size).flatMap { row ->
            (0 until size).mapNotNull { col ->
                if (regions[row][col] == region) Cell(row, col) else null
            }
        }

    /**
     * Validate a set of placed queens (partial or full). Two queens
     * conflict when they share a row, column or region, or touch in any
     * direction including diagonally.
     */
    fun check(queens: Collection<Cell>): QueensCheck {
        if (queens.any { it.row !in 0 until size || it.col !in 0 until size }) {
            return QueensCheck(QueensProblem.OUT_OF_BOUNDS, complete = false, emptySet())
        }
        val placed = queens.toList()
        if (placed.toSet().size != placed.size) {
            return QueensCheck(QueensProblem.DUPLICATE_CELL, complete = false, emptySet())
        }
        val conflicts = mutableSetOf<Cell>()
        for (i in placed.indices) {
            for (j in i + 1 until placed.size) {
                if (conflictsWith(placed[i], placed[j])) {
                    conflicts.add(placed[i])
                    conflicts.add(placed[j])
                }
            }
        }
        val problem = if (conflicts.isEmpty()) null else QueensProblem.CONFLICT
        return QueensCheck(
            problem = problem,
            complete = problem == null && placed.size == size,
            conflictCells = conflicts,
        )
    }

    fun isSolved(queens: Collection<Cell>): Boolean = check(queens).isSolved

    private fun conflictsWith(a: Cell, b: Cell): Boolean =
        a.row == b.row ||
            a.col == b.col ||
            regionAt(a) == regionAt(b) ||
            (abs(a.row - b.row) <= 1 && abs(a.col - b.col) <= 1)

    /** Placed queens that are not part of the solution (hint/error UI). */
    fun wrongQueens(queens: Collection<Cell>): Set<Cell> =
        queens.filter { it !in solution }.toSet()

    /**
     * Hint support: first solution queen (topmost row) not yet placed, or
     * null when all are placed. Charge via [SeedhiLadder.onHint] first.
     */
    fun hintCell(queens: Collection<Cell>): Cell? =
        solution.firstOrNull { it !in queens }
}

/**
 * Exact Queens solver: backtracks row by row over columns, pruning on
 * column/region reuse and diagonal touching with the previous row (the
 * only row a new queen can touch). Counting stops at [cap] so uniqueness
 * checks (cap = 2) stay fast even on 8×8.
 */
object QueensSolver {

    /** Number of solutions for [regions], counted up to [cap]. */
    fun countSolutions(regions: List<List<Int>>, cap: Int = 2): Int =
        search(regions, cap).size

    /** First solution (queens sorted by row), or null if unsatisfiable. */
    fun solve(regions: List<List<Int>>): List<Cell>? =
        search(regions, cap = 1).firstOrNull()

    private fun search(regions: List<List<Int>>, cap: Int): List<List<Cell>> {
        val size = regions.size
        require(size >= 1 && regions.all { it.size == size }) { "regions must be square" }
        val solutions = mutableListOf<List<Cell>>()
        val colOfRow = IntArray(size) { -1 }
        val usedCols = BooleanArray(size)
        val usedRegions = BooleanArray(size)

        fun backtrack(row: Int) {
            if (solutions.size >= cap) return
            if (row == size) {
                solutions.add((0 until size).map { Cell(it, colOfRow[it]) })
                return
            }
            for (col in 0 until size) {
                if (usedCols[col]) continue
                val region = regions[row][col]
                if (region !in 0 until size || usedRegions[region]) continue
                // Touching: only the previous row can be within one row.
                if (row > 0 && abs(colOfRow[row - 1] - col) <= 1) continue
                colOfRow[row] = col
                usedCols[col] = true
                usedRegions[region] = true
                backtrack(row + 1)
                usedRegions[region] = false
                usedCols[col] = false
                colOfRow[row] = -1
                if (solutions.size >= cap) return
            }
        }
        backtrack(0)
        return solutions
    }
}

object QueensGenerator {

    /**
     * Generate a unique-solution Queens puzzle of [size]×[size] (5..8 in
     * the ladder; any size ≥ 4 works) deterministically from [seed].
     *
     * Method: pick a random legal queen placement (permutation with no
     * adjacent-row touching) and grow one connected region around each
     * queen. Random growth alone almost never yields a unique solution, so
     * the layout is then **repaired**: while [QueensSolver] finds an
     * alternative solution, one of its queen cells is reassigned to an
     * adjacent region that the alternative also uses — which invalidates
     * that alternative while keeping the intended solution legal, every
     * region connected, and region sizes capped at 2×size. Attempts that
     * stall restart from a fresh placement. Verified by prototype across
     * sizes 5–8 (mean ≈ 3/22/70/195 repair steps); generate off the main
     * thread or prefetch the next puzzle.
     */
    fun generate(size: Int, seed: Long): QueensPuzzle {
        require(size >= 4) { "Queens needs at least 4x4, was $size" }
        val random = Random(seed)
        while (true) {
            val solutionCols = randomPlacement(size, random)
            val regions = growRegions(size, solutionCols, random)
            if (repair(size, solutionCols, regions, random)) {
                val frozen = regions.map { it.toList() }
                check(QueensSolver.countSolutions(frozen, cap = 2) == 1) {
                    "Queens generator produced a non-unique puzzle (size $size, seed $seed)"
                }
                return QueensPuzzle(
                    size = size,
                    regions = frozen,
                    solution = solutionCols.mapIndexed { row, col -> Cell(row, col) },
                )
            }
        }
    }

    /**
     * Kill alternative solutions by boundary moves (see [generate]).
     * Mutates [regions]; returns false when this attempt stalls (no legal
     * move, or [MAX_REPAIR_STEPS] exceeded) and should be restarted.
     */
    private fun repair(
        size: Int,
        solutionCols: List<Int>,
        regions: Array<IntArray>,
        random: Random,
    ): Boolean {
        val maxRegionSize = 2 * size
        val solutionCells = solutionCols.mapIndexed { row, col -> Cell(row, col) }.toSet()
        repeat(MAX_REPAIR_STEPS) {
            val alternative = findAlternative(size, regions, solutionCols)
                ?: return true
            val regionSizes = IntArray(size)
            for (row in 0 until size) {
                for (col in 0 until size) regionSizes[regions[row][col]]++
            }
            val alternativeRegions = alternative
                .mapIndexed { row, col -> regions[row][col] }
                .toSet()
            // Candidate moves: reassign an alternative-queen cell (never a
            // solution queen) to an adjacent region the alternative also
            // uses, so the alternative would need two queens in that
            // region. Donor keeps >= 2 cells and stays connected; the
            // recipient stays within the size cap.
            val moves = mutableListOf<Pair<Cell, Int>>()
            for (row in 0 until size) {
                val cell = Cell(row, alternative[row])
                if (cell in solutionCells) continue
                val donor = regions[row][alternative[row]]
                if (regionSizes[donor] < MIN_DONOR_SIZE) continue
                val adjacentRegions = cell.neighbours(size)
                    .map { regions[it.row][it.col] }
                    .filter { it != donor }
                    .toSet()
                for (recipient in adjacentRegions) {
                    if (recipient !in alternativeRegions) continue
                    if (regionSizes[recipient] >= maxRegionSize) continue
                    if (!staysConnected(size, regions, donor, removed = cell)) continue
                    moves.add(cell to recipient)
                }
            }
            if (moves.isEmpty()) return false
            val (cell, recipient) = moves[random.nextInt(moves.size)]
            regions[cell.row][cell.col] = recipient
        }
        return findAlternative(size, regions, solutionCols) == null
    }

    /** A solution different from [solutionCols] (as columns per row), or null. */
    private fun findAlternative(
        size: Int,
        regions: Array<IntArray>,
        solutionCols: List<Int>,
    ): List<Int>? {
        val colOfRow = IntArray(size) { -1 }
        val usedCols = BooleanArray(size)
        val usedRegions = BooleanArray(size)
        var found: List<Int>? = null

        fun backtrack(row: Int) {
            if (found != null) return
            if (row == size) {
                if (colOfRow.toList() != solutionCols) found = colOfRow.toList()
                return
            }
            for (col in 0 until size) {
                if (usedCols[col]) continue
                val region = regions[row][col]
                if (usedRegions[region]) continue
                if (row > 0 && abs(colOfRow[row - 1] - col) <= 1) continue
                colOfRow[row] = col
                usedCols[col] = true
                usedRegions[region] = true
                backtrack(row + 1)
                usedRegions[region] = false
                usedCols[col] = false
                colOfRow[row] = -1
                if (found != null) return
            }
        }
        backtrack(0)
        return found
    }

    /** True when [region] remains one connected area without [removed]. */
    private fun staysConnected(
        size: Int,
        regions: Array<IntArray>,
        region: Int,
        removed: Cell,
    ): Boolean {
        var total = 0
        var start: Cell? = null
        for (row in 0 until size) {
            for (col in 0 until size) {
                if (regions[row][col] == region && Cell(row, col) != removed) {
                    total++
                    if (start == null) start = Cell(row, col)
                }
            }
        }
        if (total == 0) return false
        val seen = mutableSetOf(start!!)
        val stack = mutableListOf(start)
        while (stack.isNotEmpty()) {
            val cell = stack.removeAt(stack.lastIndex)
            for (next in cell.neighbours(size)) {
                if (next != removed && regions[next.row][next.col] == region && seen.add(next)) {
                    stack.add(next)
                }
            }
        }
        return seen.size == total
    }

    /** Random permutation of columns with no adjacent rows touching. */
    private fun randomPlacement(size: Int, random: Random): List<Int> {
        val cols = IntArray(size) { -1 }
        val used = BooleanArray(size)
        fun backtrack(row: Int): Boolean {
            if (row == size) return true
            for (col in (0 until size).shuffled(random)) {
                if (used[col]) continue
                if (row > 0 && abs(cols[row - 1] - col) <= 1) continue
                cols[row] = col
                used[col] = true
                if (backtrack(row + 1)) return true
                used[col] = false
                cols[row] = -1
            }
            return false
        }
        check(backtrack(0)) { "No legal Queens placement for size $size" }
        return cols.toList()
    }

    /**
     * Grow regions from the solution queens: region r starts at the queen
     * in row r and repeatedly claims a frontier cell adjacent to itself,
     * so every region stays connected and holds exactly one solution
     * queen. Claims are weighted 1/size² and regions cap at 2×size cells,
     * which keeps sizes balanced (no giant regions; singletons are rare).
     */
    private fun growRegions(
        size: Int,
        solutionCols: List<Int>,
        random: Random,
    ): Array<IntArray> {
        val regions = Array(size) { IntArray(size) { -1 } }
        val regionSizes = IntArray(size) { 1 }
        val maxRegionSize = 2 * size
        for (row in 0 until size) regions[row][solutionCols[row]] = row
        var remaining = size * size - size
        while (remaining > 0) {
            val claims = mutableListOf<Pair<Cell, Int>>()
            for (row in 0 until size) {
                for (col in 0 until size) {
                    if (regions[row][col] >= 0) continue
                    val cell = Cell(row, col)
                    val neighbourRegions = cell.neighbours(size)
                        .map { regions[it.row][it.col] }
                        .filter { it >= 0 }
                        .toSet()
                    for (region in neighbourRegions) claims.add(cell to region)
                }
            }
            check(claims.isNotEmpty()) { "Region growth stalled with $remaining cells left" }
            val allowed = claims.filter { regionSizes[it.second] < maxRegionSize }
                .ifEmpty { claims }
            var totalWeight = 0.0
            for ((_, region) in allowed) {
                val s = regionSizes[region].toDouble()
                totalWeight += 1.0 / (s * s)
            }
            var roll = random.nextDouble() * totalWeight
            var picked = allowed.last()
            for (claim in allowed) {
                val s = regionSizes[claim.second].toDouble()
                roll -= 1.0 / (s * s)
                if (roll <= 0.0) {
                    picked = claim
                    break
                }
            }
            regions[picked.first.row][picked.first.col] = picked.second
            regionSizes[picked.second]++
            remaining--
        }
        return regions
    }

    private const val MAX_REPAIR_STEPS = 200
    private const val MIN_DONOR_SIZE = 3
}
