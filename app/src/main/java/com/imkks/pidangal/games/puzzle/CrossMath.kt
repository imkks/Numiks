package com.imkks.pidangal.games.puzzle

import kotlin.random.Random

/**
 * CrossMath difficulty: operand magnitude, operator family, blank count.
 * EASY/MEDIUM are +/− grids (MEDIUM with bigger numbers); HARD mixes in
 * all-× grids. Blanks grow 3 → 4 → 5 (5 is the most that stays uniquely
 * determined by equation propagation on a 3×3 number grid).
 */
enum class CrossMathDifficulty {
    EASY, MEDIUM, HARD,
}

/** One cell of the 5×5 display grid; see [CrossMathPuzzle] for the layout. */
sealed interface CrossMathCell {
    /** A number cell. [index] is 0..8 into the 3×3 number grid. */
    data class Number(val index: Int, val value: Int?, val isBlank: Boolean) : CrossMathCell

    data class Operator(val op: MathOp) : CrossMathCell

    data object Equals : CrossMathCell

    data object Empty : CrossMathCell
}

/**
 * One CrossMath puzzle: a 3×3 grid of numbers where every row and every
 * column reads as an equation `a op b = c`.
 *
 * Display layout (5×5, what [displayCells] returns row-major):
 * ```
 * n  rowOp[0]  n  =  n
 * colOp[0]     colOp[1]     colOp[2]
 * n  rowOp[1]  n  =  n
 * =            =            =
 * n  rowOp[2]  n  =  n
 * ```
 * Numbers live at display (2r, 2c); [givens] is the flat 3×3 number grid
 * with null where the player must fill a blank, [solution] the full grid.
 *
 * Blanks are chosen so each one is forced by an equation whose other two
 * numbers are known, iteratively — the fill is unique, and a player can
 * always make progress by scanning equations. Validation accepts any fill
 * satisfying all six equations (which, given the blank choice, is the
 * solution).
 */
data class CrossMathPuzzle(
    val difficulty: CrossMathDifficulty,
    val givens: List<Int?>,
    val solution: List<Int>,
    val rowOps: List<MathOp>,
    val colOps: List<MathOp>,
    val seed: Long,
) {
    val blankIndices: List<Int> get() = givens.indices.filter { givens[it] == null }

    /** The 25 display cells, row-major, per the layout in the class doc. */
    fun displayCells(): List<CrossMathCell> {
        val cells = MutableList<CrossMathCell>(25) { CrossMathCell.Empty }
        for (r in 0..2) {
            for (c in 0..2) {
                val index = r * 3 + c
                cells[(2 * r) * 5 + 2 * c] =
                    CrossMathCell.Number(index, givens[index], givens[index] == null)
            }
            cells[(2 * r) * 5 + 1] = CrossMathCell.Operator(rowOps[r])
            cells[(2 * r) * 5 + 3] = CrossMathCell.Equals
        }
        for (c in 0..2) {
            cells[1 * 5 + 2 * c] = CrossMathCell.Operator(colOps[c])
            cells[3 * 5 + 2 * c] = CrossMathCell.Equals
        }
        return cells
    }
}

/**
 * CrossMath generator + validation (plan §4.2, base 300).
 *
 * Construction is algebraic, so all six equations hold by design rather
 * than by search. Two operator families are consistent on a 3×3 grid:
 *
 * - **+/− family:** with row signs s₀,s₁ and column sign t₀ (each ±1 for
 *   +/−), setting rowOps = [s₀, s₁, s₀] and colOps = [t₀, s₀·t₀·s₁, t₀]
 *   makes the bottom-right cell agree via its row and its column for any
 *   top-left 2×2 seed numbers. (Check: both routes expand to
 *   a + s₀b + t₀d + t₀s₁e.) Random signs give varied +/− patterns.
 * - **× family:** all six ops ×; bottom-right is (a×b)×(d×e) by column
 *   and (a×d)×(b×e) by row — identical.
 *
 * Seed numbers are rejection-sampled so every derived number stays in a
 * friendly positive range. Deterministic per (difficulty, seed).
 */
object CrossMathEngine {

    const val BASE_POINTS = 300

    /** The six equations as (aIndex, bIndex, cIndex, op) over the 3×3 grid. */
    fun equations(puzzle: CrossMathPuzzle): List<CrossMathEquation> {
        val result = mutableListOf<CrossMathEquation>()
        for (r in 0..2) {
            result.add(CrossMathEquation(r * 3, r * 3 + 1, r * 3 + 2, puzzle.rowOps[r], isRow = true))
        }
        for (c in 0..2) {
            result.add(CrossMathEquation(c, 3 + c, 6 + c, puzzle.colOps[c], isRow = false))
        }
        return result
    }

    fun generate(
        difficulty: CrossMathDifficulty = CrossMathDifficulty.MEDIUM,
        seed: Long,
    ): CrossMathPuzzle {
        val random = Random(seed)
        val useMult = difficulty == CrossMathDifficulty.HARD && random.nextBoolean()
        val (solution, rowOps, colOps) =
            if (useMult) multGrid(random) else addSubGrid(difficulty, random)
        val blankCount = when (difficulty) {
            CrossMathDifficulty.EASY -> 3
            CrossMathDifficulty.MEDIUM -> 4
            CrossMathDifficulty.HARD -> 5
        }
        val blanks = chooseBlanks(blankCount, rowOps, colOps, random)
        val givens = solution.mapIndexed { index, value ->
            if (index in blanks) null else value
        }
        return CrossMathPuzzle(difficulty, givens, solution, rowOps, colOps, seed)
    }

    /**
     * Indices of filled cells that sit in a completed-but-wrong equation.
     * Equations with a blank left are not judged yet.
     */
    fun conflicts(puzzle: CrossMathPuzzle, fill: List<Int?>): Set<Int> {
        require(fill.size == 9) { "fill must be the 3×3 number grid" }
        val bad = mutableSetOf<Int>()
        for (equation in equations(puzzle)) {
            val a = fill[equation.aIndex]
            val b = fill[equation.bIndex]
            val c = fill[equation.cIndex]
            if (a == null || b == null || c == null) continue
            if (equation.op.apply(a, b) != c) {
                bad.addAll(listOf(equation.aIndex, equation.bIndex, equation.cIndex))
            }
        }
        return bad
    }

    /** True when every blank is filled and all six equations hold. */
    fun isSolved(puzzle: CrossMathPuzzle, fill: List<Int?>): Boolean =
        fill.all { it != null } && conflicts(puzzle, fill).isEmpty()

    /**
     * The forced value of blank [index] given the current [fill], if some
     * equation through it has its other two numbers known; null otherwise.
     * Powers hints ("this blank is determined by its row") and the
     * uniqueness argument. For `a op b = c`: c = a op b; a is recovered by
     * the inverse op; b likewise (for −, b = a − c; for ×, b = c / a).
     */
    fun forcedValue(puzzle: CrossMathPuzzle, fill: List<Int?>, index: Int): Int? {
        for (equation in equations(puzzle)) {
            val a = fill[equation.aIndex]
            val b = fill[equation.bIndex]
            val c = fill[equation.cIndex]
            val forced = when (index) {
                equation.cIndex -> if (a != null && b != null) equation.op.apply(a, b) else null
                equation.aIndex -> if (b != null && c != null) invertLeft(equation.op, b, c) else null
                equation.bIndex -> if (a != null && c != null) invertRight(equation.op, a, c) else null
                else -> null
            }
            if (forced != null) return forced
        }
        return null
    }

    // -- generation internals ----------------------------------------------

    private fun addSubGrid(
        difficulty: CrossMathDifficulty,
        random: Random,
    ): Triple<List<Int>, List<MathOp>, List<MathOp>> {
        val (seedRange, maxValue) = when (difficulty) {
            CrossMathDifficulty.EASY -> 3..20 to 60
            CrossMathDifficulty.MEDIUM -> 8..60 to 160
            CrossMathDifficulty.HARD -> 15..99 to 250
        }
        while (true) {
            val s0 = if (random.nextBoolean()) 1 else -1
            val s1 = if (random.nextBoolean()) 1 else -1
            val t0 = if (random.nextBoolean()) 1 else -1
            val rowSigns = listOf(s0, s1, s0)
            val colSigns = listOf(t0, s0 * t0 * s1, t0)
            val a = random.nextInt(seedRange.first, seedRange.last + 1)
            val b = random.nextInt(seedRange.first, seedRange.last + 1)
            val d = random.nextInt(seedRange.first, seedRange.last + 1)
            val e = random.nextInt(seedRange.first, seedRange.last + 1)
            val grid = IntArray(9)
            grid[0] = a; grid[1] = b; grid[2] = a + s0 * b
            grid[3] = d; grid[4] = e; grid[5] = d + s1 * e
            grid[6] = a + t0 * d
            grid[7] = b + colSigns[1] * e
            grid[8] = grid[6] + s0 * grid[7]
            if (grid.all { it in 1..maxValue }) {
                return Triple(
                    grid.toList(),
                    rowSigns.map { if (it > 0) MathOp.ADD else MathOp.SUB },
                    colSigns.map { if (it > 0) MathOp.ADD else MathOp.SUB },
                )
            }
        }
    }

    private fun multGrid(random: Random): Triple<List<Int>, List<MathOp>, List<MathOp>> {
        while (true) {
            val a = random.nextInt(2, 10)
            val b = random.nextInt(2, 10)
            val d = random.nextInt(2, 10)
            val e = random.nextInt(2, 10)
            val grid = listOf(
                a, b, a * b,
                d, e, d * e,
                a * d, b * e, a * b * d * e,
            )
            // Keep the bottom-right (product of all four seeds) readable.
            if (grid[8] <= 720) {
                return Triple(grid, List(3) { MathOp.MULT }, List(3) { MathOp.MULT })
            }
        }
    }

    /**
     * Pick [count] blanks that equation propagation can fully determine
     * (see [forcedValue]). Random subsets first; the four-corners-known
     * pattern (blanks = edge centres + middle) is the guaranteed fallback
     * at count 5, and subsets of it serve smaller counts.
     */
    private fun chooseBlanks(
        count: Int,
        rowOps: List<MathOp>,
        colOps: List<MathOp>,
        random: Random,
    ): Set<Int> {
        val probe = CrossMathPuzzle(
            CrossMathDifficulty.MEDIUM,
            List(9) { 0 },
            List(9) { 0 },
            rowOps,
            colOps,
            seed = 0,
        )
        fun propagates(blanks: Set<Int>): Boolean {
            val known = (0..8).filter { it !in blanks }.toMutableSet()
            var progress = true
            while (progress) {
                progress = false
                for (equation in equations(probe)) {
                    val cells = listOf(equation.aIndex, equation.bIndex, equation.cIndex)
                    val unknown = cells.filter { it !in known }
                    if (unknown.size == 1) {
                        known.add(unknown[0])
                        progress = true
                    }
                }
            }
            return known.size == 9
        }
        repeat(200) {
            val candidate = (0..8).shuffled(random).take(count).toSet()
            if (propagates(candidate)) return candidate
        }
        val fallback = listOf(1, 3, 4, 5, 7).shuffled(random).take(count).toSet()
        check(propagates(fallback)) { "corner pattern must propagate" }
        return fallback
    }

    /** Solve `a op b = c` for a given b and c. */
    private fun invertLeft(op: MathOp, b: Int, c: Int): Int? = when (op) {
        MathOp.ADD -> c - b
        MathOp.SUB -> c + b
        MathOp.MULT -> if (b == 0 || c % b != 0) null else c / b
        MathOp.DIV -> c * b
    }

    /** Solve `a op b = c` for b given a and c. */
    private fun invertRight(op: MathOp, a: Int, c: Int): Int? = when (op) {
        MathOp.ADD -> c - a
        MathOp.SUB -> a - c
        MathOp.MULT -> if (a == 0 || c % a != 0) null else c / a
        MathOp.DIV -> if (c == 0 || a % c != 0) null else a / c
    }
}

/** One `a op b = c` line of a CrossMath grid (indices into the 3×3). */
data class CrossMathEquation(
    val aIndex: Int,
    val bIndex: Int,
    val cIndex: Int,
    val op: MathOp,
    val isRow: Boolean,
)
