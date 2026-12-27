package com.imkks.pidangal.games.seedhi

import kotlin.random.Random

/** Tango symbols: sun and moon. */
enum class TangoCell(val glyph: String) {
    SUN("☀"),
    MOON("☾"),
    ;

    fun other(): TangoCell = if (this == SUN) MOON else SUN
}

/**
 * Constraint between two orthogonally adjacent cells: [equal] true is the
 * LinkedIn "=" sign (same symbol), false is "×" (different symbols).
 */
data class TangoConstraint(val a: Cell, val b: Cell, val equal: Boolean)

/** Why a Tango grid is not (yet) a solution. */
enum class TangoProblem {
    WRONG_SIZE,
    GIVEN_CHANGED,
    THREE_IN_A_LINE,
    COUNT_EXCEEDED,
    CONSTRAINT_VIOLATED,
}

/**
 * Result of [TangoPuzzle.check]. [problem] is null for a legal partial
 * grid; [complete] is true only when every cell is filled legally.
 * [conflictCells] holds the cells involved in violations, for highlighting.
 */
data class TangoCheck(
    val problem: TangoProblem?,
    val complete: Boolean,
    val conflictCells: Set<Cell>,
) {
    val isLegal: Boolean get() = problem == null
    val isSolved: Boolean get() = problem == null && complete
}

/**
 * Tango (LinkedIn-style): fill the even-sized grid with suns and moons so
 * every row and column holds exactly half of each, no three identical
 * symbols sit consecutively in any row or column, and every =/× constraint
 * holds. Generated puzzles have a **unique** solution, proven by
 * [TangoSolver] before serving.
 */
data class TangoPuzzle(
    val size: Int,
    val givens: Map<Cell, TangoCell>,
    val constraints: List<TangoConstraint>,
    val solution: List<List<TangoCell>>,
) {
    /** Empty starting grid with only the givens filled, for the UI. */
    fun startGrid(): List<List<TangoCell?>> =
        List(size) { row -> List(size) { col -> givens[Cell(row, col)] } }

    /**
     * Validate a player grid (null = empty). Legal partial grids pass with
     * problem == null; violations report the first problem kind found in
     * priority order (given changed, constraint, three-in-a-line, count)
     * plus every conflicting cell.
     */
    fun check(grid: List<List<TangoCell?>>): TangoCheck {
        if (grid.size != size || grid.any { it.size != size }) {
            return TangoCheck(TangoProblem.WRONG_SIZE, complete = false, emptySet())
        }
        val conflicts = mutableSetOf<Cell>()
        var problem: TangoProblem? = null
        fun flag(kind: TangoProblem, cells: Collection<Cell>) {
            if (problem == null) problem = kind
            conflicts.addAll(cells)
        }
        for ((cell, given) in givens) {
            val placed = grid[cell.row][cell.col]
            if (placed != null && placed != given) {
                flag(TangoProblem.GIVEN_CHANGED, listOf(cell))
            }
        }
        for (constraint in constraints) {
            val va = grid[constraint.a.row][constraint.a.col]
            val vb = grid[constraint.b.row][constraint.b.col]
            if (va != null && vb != null && (va == vb) != constraint.equal) {
                flag(TangoProblem.CONSTRAINT_VIOLATED, listOf(constraint.a, constraint.b))
            }
        }
        val half = size / 2
        for (i in 0 until size) {
            val rowCells = (0 until size).map { Cell(i, it) }
            val colCells = (0 until size).map { Cell(it, i) }
            for (line in listOf(rowCells, colCells)) {
                for (start in 0..size - 3) {
                    val trio = line.subList(start, start + 3)
                    val values = trio.map { grid[it.row][it.col] }
                    if (values.all { it != null } && values.toSet().size == 1) {
                        flag(TangoProblem.THREE_IN_A_LINE, trio)
                    }
                }
                for (symbol in TangoCell.entries) {
                    val cells = line.filter { grid[it.row][it.col] == symbol }
                    if (cells.size > half) flag(TangoProblem.COUNT_EXCEEDED, cells)
                }
            }
        }
        val complete = grid.all { row -> row.all { it != null } }
        return TangoCheck(problem, complete = complete && problem == null, conflicts)
    }

    fun isSolved(grid: List<List<TangoCell?>>): Boolean = check(grid).isSolved

    /**
     * Hint support: first cell (row-major) that is empty or wrong, with its
     * solution symbol; null when the grid already matches the solution.
     * Charge via [SeedhiLadder.onHint] before showing it.
     */
    fun hintCell(grid: List<List<TangoCell?>>): Pair<Cell, TangoCell>? {
        if (grid.size != size || grid.any { it.size != size }) return null
        for (row in 0 until size) {
            for (col in 0 until size) {
                if (grid[row][col] != solution[row][col]) {
                    return Cell(row, col) to solution[row][col]
                }
            }
        }
        return null
    }
}

/**
 * Exact Tango solver: enumerates valid row patterns (half suns, no three
 * in a row) and backtracks row by row with column-count, vertical-triple
 * and constraint pruning. Counting stops at [cap] so uniqueness checks
 * (cap = 2) stay fast even on 8×8.
 */
object TangoSolver {

    /** Number of solutions, counted up to [cap] (default 2 = uniqueness). */
    fun countSolutions(
        size: Int,
        givens: Map<Cell, TangoCell>,
        constraints: List<TangoConstraint>,
        cap: Int = 2,
    ): Int = search(size, givens, constraints, cap).size

    /** First solution found, or null when the puzzle is unsatisfiable. */
    fun solve(
        size: Int,
        givens: Map<Cell, TangoCell>,
        constraints: List<TangoConstraint>,
    ): List<List<TangoCell>>? = search(size, givens, constraints, cap = 1).firstOrNull()

    private val patternCache = java.util.concurrent.ConcurrentHashMap<Int, List<Int>>()

    /** All valid row patterns for [size] as bitmasks (bit col set = SUN). */
    internal fun rowPatterns(size: Int): List<Int> =
        patternCache.computeIfAbsent(size) { buildRowPatterns(it) }

    private fun buildRowPatterns(size: Int): List<Int> {
        val patterns = mutableListOf<Int>()
        fun build(col: Int, mask: Int, suns: Int) {
            if (col == size) {
                if (suns == size / 2) patterns.add(mask)
                return
            }
            for (bit in 0..1) {
                val nextSuns = suns + bit
                if (nextSuns > size / 2) continue
                if ((col + 1) - nextSuns > size / 2) continue // too many moons already
                if (col >= 2) {
                    val prev1 = (mask shr (col - 1)) and 1
                    val prev2 = (mask shr (col - 2)) and 1
                    if (prev1 == bit && prev2 == bit) continue // three in a row
                }
                build(col + 1, mask or (bit shl col), nextSuns)
            }
        }
        build(0, 0, 0)
        return patterns
    }

    private fun search(
        size: Int,
        givens: Map<Cell, TangoCell>,
        constraints: List<TangoConstraint>,
        cap: Int,
    ): List<List<List<TangoCell>>> {
        require(size >= 2 && size % 2 == 0) { "Tango size must be even, was $size" }
        val half = size / 2
        val patterns = rowPatterns(size)

        // Constraints split by orientation: horizontal ones filter a row's
        // patterns, vertical ones relate consecutive rows.
        val horizontal = constraints.filter { it.a.row == it.b.row }
        val vertical = constraints.filter { it.a.col == it.b.col }
        // Any non-adjacent constraint makes the puzzle unsatisfiable by
        // definition here; generators never produce those.
        if (horizontal.size + vertical.size != constraints.size) return emptyList()

        val rowOptions: List<List<Int>> = (0 until size).map { row ->
            patterns.filter { mask ->
                val givensOk = (0 until size).all { col ->
                    val given = givens[Cell(row, col)] ?: return@all true
                    ((mask shr col) and 1 == 1) == (given == TangoCell.SUN)
                }
                val constraintsOk = horizontal.filter { it.a.row == row }.all { c ->
                    val va = (mask shr c.a.col) and 1
                    val vb = (mask shr c.b.col) and 1
                    (va == vb) == c.equal
                }
                givensOk && constraintsOk
            }
        }
        if (rowOptions.any { it.isEmpty() }) return emptyList()

        val verticalByRow: Map<Int, List<TangoConstraint>> =
            vertical.groupBy { maxOf(it.a.row, it.b.row) }

        val solutions = mutableListOf<List<List<TangoCell>>>()
        val chosen = IntArray(size)
        val colSuns = IntArray(size)

        fun backtrack(row: Int) {
            if (solutions.size >= cap) return
            if (row == size) {
                if (colSuns.all { it == half }) {
                    solutions.add(
                        chosen.map { mask ->
                            (0 until size).map { col ->
                                if ((mask shr col) and 1 == 1) TangoCell.SUN else TangoCell.MOON
                            }
                        }
                    )
                }
                return
            }
            val rowsLeftAfter = size - row - 1
            for (mask in rowOptions[row]) {
                var ok = true
                for (col in 0 until size) {
                    val bit = (mask shr col) and 1
                    val suns = colSuns[col] + bit
                    if (suns > half || suns + rowsLeftAfter < half) {
                        ok = false
                        break
                    }
                    // No three identical vertically.
                    if (row >= 2) {
                        val prev1 = (chosen[row - 1] shr col) and 1
                        val prev2 = (chosen[row - 2] shr col) and 1
                        if (prev1 == bit && prev2 == bit) {
                            ok = false
                            break
                        }
                    }
                }
                if (!ok) continue
                val verticalOk = verticalByRow[row].orEmpty().all { c ->
                    val upperRow = minOf(c.a.row, c.b.row)
                    if (upperRow != row - 1) {
                        // Constraint spans non-consecutive rows: not adjacent.
                        false
                    } else {
                        val va = (chosen[upperRow] shr c.a.col) and 1
                        val vb = (mask shr c.b.col) and 1
                        (va == vb) == c.equal
                    }
                }
                if (!verticalOk) continue
                chosen[row] = mask
                for (col in 0 until size) colSuns[col] += (mask shr col) and 1
                backtrack(row + 1)
                for (col in 0 until size) colSuns[col] -= (mask shr col) and 1
                if (solutions.size >= cap) return
            }
        }
        backtrack(0)
        return solutions
    }
}

object TangoGenerator {

    /** Default =/× constraint count by board size. */
    fun defaultConstraints(size: Int): Int = when {
        size <= 4 -> 4
        size <= 6 -> 10
        else -> 16
    }

    /** Default given-cell count by board size. */
    fun defaultGivens(size: Int): Int = when {
        size <= 4 -> 4
        size <= 6 -> 6
        else -> 8
    }

    /**
     * Difficulty-scaled (targetConstraints, targetGivens) for Seedhi clubs
     * 1..5 and intra-club halves so same-size clubs get progressively
     * sparser clues. Exact ladder targets (difficulty report rows 13–14):
     * Club 1 (4×4) 6/5 first half, 5/5 second — first Tango always keeps
     * at least 5 givens before the floor below; Club 2 (still 4×4, 6×6
     * delayed to Club 3) 5/4 then 4/4; Club 3 (6×6) 10/6 then 9/5;
     * Club 4 (8×8) 18/9 then 17/8; Club 5 (8×8) 15/7 then 14/6.
     */
    fun targetsFor(size: Int, difficulty: Int, secondHalf: Boolean = false): Pair<Int, Int> {
        val d = difficulty.coerceIn(1, 5)
        val extraTrim = if (secondHalf) 1 else 0
        if (size <= 4) {
            return when (d) {
                1 -> (6 - extraTrim) to 5
                2 -> (5 - extraTrim) to 4
                else -> (4 - extraTrim).coerceAtLeast(3) to 3
            }
        }
        val constraints = when {
            size <= 6 -> (12 - (d - 2).coerceAtLeast(0) * 2 - extraTrim).coerceAtLeast(6)
            else -> (18 - (d - 4).coerceAtLeast(0) * 3 - extraTrim).coerceAtLeast(10)
        }
        val givens = when {
            size <= 6 -> (7 - (d - 2).coerceAtLeast(0) - extraTrim).coerceAtLeast(4)
            else -> (9 - (d - 4).coerceAtLeast(0) * 2 - extraTrim).coerceAtLeast(5)
        }
        return constraints to givens
    }

    /**
     * Generate a unique-solution Tango puzzle deterministically from [seed].
     *
     * Method: build a random full solution, start from *all* adjacent
     * constraints plus a few givens (trivially unique), then greedily remove
     * constraints — and finally surplus givens — keeping only removals the
     * solver proves still leave exactly one solution. If constraint removal
     * stalls above the target, extra givens are added and removal retries.
     */
    fun generate(
        size: Int,
        seed: Long,
        targetConstraints: Int = defaultConstraints(size),
        targetGivens: Int = defaultGivens(size),
    ): TangoPuzzle {
        require(size >= 4 && size % 2 == 0) { "Tango size must be even and >= 4, was $size" }
        val random = Random(seed)
        val solution = randomSolution(size, random)
        val allCells = (0 until size).flatMap { row -> (0 until size).map { col -> Cell(row, col) } }

        // Givens: random cells, both symbols represented when possible.
        val givens = mutableMapOf<Cell, TangoCell>()
        val shuffledCells = allCells.shuffled(random)
        for (cell in shuffledCells) {
            if (givens.size >= targetGivens) break
            givens[cell] = solution[cell.row][cell.col]
        }
        if (givens.values.toSet().size == 1) {
            val other = shuffledCells.firstOrNull {
                solution[it.row][it.col] != givens.values.first() && it !in givens
            }
            if (other != null) givens[other] = solution[other.row][other.col]
        }

        var constraints = allAdjacentConstraints(size, solution)

        fun uniqueWith(g: Map<Cell, TangoCell>, c: List<TangoConstraint>): Boolean =
            TangoSolver.countSolutions(size, g, c, cap = 2) == 1

        // Greedily strip constraints down to the target.
        var guard = 0
        while (constraints.size > targetConstraints && guard++ < size * size) {
            var removedAny = false
            for (candidate in constraints.shuffled(random)) {
                if (constraints.size <= targetConstraints) break
                val trial = constraints - candidate
                if (uniqueWith(givens, trial)) {
                    constraints = trial
                    removedAny = true
                }
            }
            if (constraints.size <= targetConstraints) break
            if (!removedAny) {
                // Stuck: one more given unlocks further removals.
                val extra = shuffledCells.firstOrNull { it !in givens } ?: break
                givens[extra] = solution[extra.row][extra.col]
            }
        }

        // Strip surplus givens, keeping a floor of target-1 (row 13) so a
        // Club 1 board can never strip down to a near-blank entry.
        val minGivens = maxOf(2, targetGivens - 1)
        for (cell in givens.keys.shuffled(random)) {
            if (givens.size <= minGivens) break
            val trial = givens - cell
            if (uniqueWith(trial, constraints)) {
                givens.remove(cell)
            }
        }

        check(uniqueWith(givens, constraints)) {
            "Tango generator produced a non-unique puzzle (size $size, seed $seed)"
        }
        return TangoPuzzle(
            size = size,
            givens = givens.toMap(),
            constraints = constraints,
            solution = solution,
        )
    }

    private fun allAdjacentConstraints(
        size: Int,
        solution: List<List<TangoCell>>,
    ): List<TangoConstraint> {
        val result = mutableListOf<TangoConstraint>()
        for (row in 0 until size) {
            for (col in 0 until size) {
                if (col + 1 < size) {
                    result.add(
                        TangoConstraint(
                            Cell(row, col), Cell(row, col + 1),
                            equal = solution[row][col] == solution[row][col + 1],
                        )
                    )
                }
                if (row + 1 < size) {
                    result.add(
                        TangoConstraint(
                            Cell(row, col), Cell(row + 1, col),
                            equal = solution[row][col] == solution[row + 1][col],
                        )
                    )
                }
            }
        }
        return result
    }

    /** Random valid full grid via shuffled row patterns + backtracking. */
    private fun randomSolution(size: Int, random: Random): List<List<TangoCell>> {
        val half = size / 2
        val patterns = TangoSolver.rowPatterns(size).shuffled(random)
        val chosen = IntArray(size)
        val colSuns = IntArray(size)

        fun backtrack(row: Int): Boolean {
            if (row == size) return colSuns.all { it == half }
            val rowsLeftAfter = size - row - 1
            for (mask in patterns) {
                var ok = true
                for (col in 0 until size) {
                    val bit = (mask shr col) and 1
                    val suns = colSuns[col] + bit
                    if (suns > half || suns + rowsLeftAfter < half) {
                        ok = false
                        break
                    }
                    if (row >= 2) {
                        val prev1 = (chosen[row - 1] shr col) and 1
                        val prev2 = (chosen[row - 2] shr col) and 1
                        if (prev1 == bit && prev2 == bit) {
                            ok = false
                            break
                        }
                    }
                }
                if (!ok) continue
                chosen[row] = mask
                for (col in 0 until size) colSuns[col] += (mask shr col) and 1
                if (backtrack(row + 1)) return true
                for (col in 0 until size) colSuns[col] -= (mask shr col) and 1
            }
            return false
        }
        check(backtrack(0)) { "No Tango solution exists for size $size" }
        return chosen.map { mask ->
            (0 until size).map { col ->
                if ((mask shr col) and 1 == 1) TangoCell.SUN else TangoCell.MOON
            }
        }
    }
}
