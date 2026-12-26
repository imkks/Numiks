package com.imkks.pidangal.games.puzzle

import kotlin.random.Random

/** Board shapes: 4×4 uses 2×2 boxes (Seedhi Club 1), 6×6 uses 2×3, 9×9 uses 3×3 (plan §4.2). */
enum class SudokuSize(val size: Int, val boxRows: Int, val boxCols: Int) {
    FOUR(4, 2, 2),
    SIX(6, 2, 3),
    NINE(9, 3, 3),
}

/**
 * Difficulty is purely a givens target (plan: "base 400 by clues removed").
 * [targetGivens] is per board size; generation digs toward it while the
 * solution stays unique and may land a few givens above target on hard
 * draws rather than ever serving a non-unique puzzle.
 */
enum class SudokuDifficulty(val givens4: Int, val givens6: Int, val givens9: Int) {
    EASY(10, 24, 44),
    MEDIUM(8, 19, 35),
    HARD(6, 15, 29),
    EXPERT(5, 12, 25),
    ;

    fun targetGivens(size: SudokuSize): Int = when (size) {
        SudokuSize.FOUR -> givens4
        SudokuSize.SIX -> givens6
        SudokuSize.NINE -> givens9
    }
}

/**
 * One served Sudoku. [givens] and [solution] are flat row-major lists of
 * length `size.size²`; 0 in [givens] is a blank the player fills. The
 * solution is guaranteed to be the *only* completion of [givens]
 * (solver-counted during generation), so the UI can check entries against
 * [solution] or against the rules — both agree.
 */
data class SudokuPuzzle(
    val size: SudokuSize,
    val difficulty: SudokuDifficulty,
    val givens: List<Int>,
    val solution: List<Int>,
    val seed: Long,
) {
    val givenCount: Int get() = givens.count { it != 0 }

    fun isGiven(index: Int): Boolean = givens[index] != 0
}

/**
 * Sudoku generator + solver + validation (plan §4.2, base 400).
 *
 * Generation: fill a random complete grid by backtracking, then "dig"
 * cells in random order, keeping a removal only if [countSolutions]
 * (capped at 2) still returns exactly 1. If one grid cannot be dug down
 * to the difficulty target, a few fresh grids are tried and the closest
 * result wins — uniqueness is never traded for the target.
 * Deterministic for a given (size, difficulty, seed).
 */
object SudokuEngine {

    const val BASE_POINTS = 400

    private const val MAX_DIG_ATTEMPTS = 6

    fun generate(
        size: SudokuSize = SudokuSize.NINE,
        difficulty: SudokuDifficulty = SudokuDifficulty.MEDIUM,
        seed: Long,
    ): SudokuPuzzle {
        val random = Random(seed)
        val target = difficulty.targetGivens(size)
        var best: SudokuPuzzle? = null
        repeat(MAX_DIG_ATTEMPTS) {
            val solution = randomCompleteGrid(size, random)
            val givens = solution.toMutableList()
            var remaining = givens.size
            for (index in givens.indices.shuffled(random)) {
                if (remaining <= target) break
                val removed = givens[index]
                givens[index] = 0
                if (countSolutions(givens, size, cap = 2) == 1) {
                    remaining--
                } else {
                    givens[index] = removed
                }
            }
            val puzzle = SudokuPuzzle(size, difficulty, givens.toList(), solution, seed)
            if (best == null || puzzle.givenCount < best!!.givenCount) best = puzzle
            if (puzzle.givenCount <= target) return puzzle
        }
        return best!!
    }

    /**
     * Number of completions of [grid] (0 = blank), stopping early at [cap].
     * Returns 0 for a contradictory grid. This is the uniqueness oracle:
     * a served puzzle always counts exactly 1 with cap 2.
     */
    fun countSolutions(grid: List<Int>, size: SudokuSize, cap: Int = 2): Int {
        require(grid.size == size.size * size.size) { "grid must be ${size.size}×${size.size}" }
        require(cap >= 1) { "cap must be >= 1" }
        var count = 0
        search(grid.toIntArray(), size) { count++; count < cap }
        return count
    }

    /** One completion of [grid], or null if it has none. */
    fun solve(grid: List<Int>, size: SudokuSize): List<Int>? {
        require(grid.size == size.size * size.size) { "grid must be ${size.size}×${size.size}" }
        var found: List<Int>? = null
        search(grid.toIntArray(), size) { solved ->
            found = solved.toList()
            false // stop at the first solution
        }
        return found
    }

    /**
     * Indices of cells that break a rule right now: a value repeated in its
     * row/column/box, or a value outside 1..size. Blanks never conflict.
     * The UI highlights exactly this set.
     */
    fun conflicts(grid: List<Int>, size: SudokuSize): Set<Int> {
        require(grid.size == size.size * size.size) { "grid must be ${size.size}×${size.size}" }
        val n = size.size
        val bad = mutableSetOf<Int>()
        for (index in grid.indices) {
            val value = grid[index]
            if (value == 0) continue
            if (value !in 1..n) {
                bad.add(index)
                continue
            }
            val row = index / n
            val col = index % n
            for (k in 0 until n) {
                if (k != col && grid[row * n + k] == value) bad.add(index)
                if (k != row && grid[k * n + col] == value) bad.add(index)
            }
            val boxRow = row / size.boxRows * size.boxRows
            val boxCol = col / size.boxCols * size.boxCols
            for (r in boxRow until boxRow + size.boxRows) {
                for (c in boxCol until boxCol + size.boxCols) {
                    val other = r * n + c
                    if (other != index && grid[other] == value) bad.add(index)
                }
            }
        }
        return bad
    }

    /** True when [grid] is full and rule-clean. */
    fun isSolved(grid: List<Int>, size: SudokuSize): Boolean =
        grid.all { it in 1..size.size } && conflicts(grid, size).isEmpty()

    /** True when [value] may legally sit at [index] given the rest of [grid]. */
    fun isLegalPlacement(grid: List<Int>, size: SudokuSize, index: Int, value: Int): Boolean {
        if (value !in 1..size.size) return false
        val copy = grid.toMutableList()
        copy[index] = value
        return index !in conflicts(copy, size)
    }

    // -- internals ---------------------------------------------------------

    private fun randomCompleteGrid(size: SudokuSize, random: Random): List<Int> {
        val grid = IntArray(size.size * size.size)
        fun fill(): Boolean {
            val index = grid.indexOfFirst { it == 0 }
            if (index == -1) return true
            for (value in (1..size.size).shuffled(random)) {
                if (candidateMask(grid, size, index) and (1 shl value) != 0) {
                    grid[index] = value
                    if (fill()) return true
                    grid[index] = 0
                }
            }
            return false
        }
        check(fill()) { "complete-grid generation cannot fail" }
        return grid.toList()
    }

    /**
     * Backtracking search with MRV (fewest-candidates-first) cell choice.
     * [onSolution] receives each completed grid; return false to stop.
     * A contradictory starting grid (duplicate in a unit, value out of
     * range) yields no solutions.
     */
    private fun search(grid: IntArray, size: SudokuSize, onSolution: (IntArray) -> Boolean) {
        // Reject contradictory givens up front: candidate masks alone would
        // happily "complete" a grid whose givens already clash.
        if (conflicts(grid.toList(), size).isNotEmpty()) return

        fun recurse(): Boolean {
            var bestIndex = -1
            var bestMask = 0
            var bestCount = Int.MAX_VALUE
            for (index in grid.indices) {
                if (grid[index] != 0) continue
                val mask = candidateMask(grid, size, index)
                val count = Integer.bitCount(mask)
                if (count == 0) return true // dead end, keep searching elsewhere
                if (count < bestCount) {
                    bestIndex = index
                    bestMask = mask
                    bestCount = count
                    if (count == 1) break
                }
            }
            if (bestIndex == -1) return onSolution(grid)
            for (value in 1..size.size) {
                if (bestMask and (1 shl value) == 0) continue
                grid[bestIndex] = value
                val keepGoing = recurse()
                grid[bestIndex] = 0
                if (!keepGoing) return false
            }
            return true
        }
        recurse()
    }

    /** Bitmask of values legal at [index]; bit v set means value v fits. */
    private fun candidateMask(grid: IntArray, size: SudokuSize, index: Int): Int {
        val n = size.size
        val row = index / n
        val col = index % n
        var used = 0
        for (k in 0 until n) {
            used = used or (1 shl grid[row * n + k])
            used = used or (1 shl grid[k * n + col])
        }
        val boxRow = row / size.boxRows * size.boxRows
        val boxCol = col / size.boxCols * size.boxCols
        for (r in boxRow until boxRow + size.boxRows) {
            for (c in boxCol until boxCol + size.boxCols) {
                used = used or (1 shl grid[r * n + c])
            }
        }
        val all = (1 shl (n + 1)) - 2 // bits 1..n
        return all and used.inv()
    }
}
