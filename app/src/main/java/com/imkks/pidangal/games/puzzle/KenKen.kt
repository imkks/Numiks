package com.imkks.pidangal.games.puzzle

import kotlin.random.Random

/**
 * Cage operators. [GIVEN] is a single-cell cage: the target is the digit
 * itself, shown as a given. − and ÷ cages are always exactly 2 cells and
 * read larger-from-smaller / larger-by-smaller (standard KenKen), so cell
 * order inside a cage never matters.
 */
enum class KenKenOp(val symbol: String) {
    ADD("+"),
    MULT("×"),
    SUB("−"),
    DIV("÷"),
    GIVEN(""),
}

/**
 * Difficulty shapes the cage mix, not the board: EASY leans on singletons
 * and + cages, HARD leans on 3-cell cages and the full operator set.
 * Board size (4/5/6) is chosen separately.
 */
enum class KenKenDifficulty {
    EASY, MEDIUM, HARD,
}

/** One cage: orthogonally connected [cells] (flat indices) + clue. */
data class KenKenCage(
    val id: Int,
    val cells: List<Int>,
    val target: Int,
    val op: KenKenOp,
) {
    /** Clue label for the cage's top-left cell, e.g. "12×", "3−", "4". */
    val label: String get() = "$target${op.symbol}"
}

/**
 * One served KenKen. [cages] partition the board; [solution] is the unique
 * Latin square satisfying every cage (solver-verified before serving).
 * Digits are 1..[size], each once per row and column.
 */
data class KenKenPuzzle(
    val size: Int,
    val difficulty: KenKenDifficulty,
    val cages: List<KenKenCage>,
    val solution: List<Int>,
    val seed: Long,
) {
    /** Cage id per flat cell index — what the board UI draws borders from. */
    val cageIdAt: List<Int> = run {
        val ids = IntArray(size * size)
        for (cage in cages) for (cell in cage.cells) ids[cell] = cage.id
        ids.toList()
    }

    fun cageAt(index: Int): KenKenCage = cages[cageIdAt[index]]

    /** Cells the player starts with filled (single-cell cages). */
    val givens: List<Int> = run {
        val grid = IntArray(size * size)
        for (cage in cages) {
            if (cage.op == KenKenOp.GIVEN) grid[cage.cells[0]] = cage.target
        }
        grid.toList()
    }
}

/** State of one cage against a (possibly partial) player grid. */
enum class CageState { INCOMPLETE, SATISFIED, VIOLATED }

/**
 * KenKen generator + solver + validation (plan §4.2, base 300, 4×4→6×6).
 *
 * Generation: random Latin square → partition into connected cages of
 * 1–3 cells → pick a feasible operator per cage from the solution values →
 * count solutions with a backtracking solver (cap 2). If a second solution
 * exists, one cell where it differs from the intended solution is split
 * out as a singleton given (its old cage keeps a recomputed clue), which
 * kills that alternative outright; repeat until the count is exactly 1.
 * In practice this takes 0–2 repairs. Deterministic per (size, difficulty,
 * seed).
 */
object KenKenEngine {

    const val BASE_POINTS = 300

    fun generate(
        size: Int = 4,
        difficulty: KenKenDifficulty = KenKenDifficulty.MEDIUM,
        seed: Long,
    ): KenKenPuzzle {
        require(size in 4..6) { "KenKen size must be 4, 5 or 6" }
        val random = Random(seed)
        val solution = randomLatinSquare(size, random)
        var cages = partition(size, difficulty, random)
            .map { cells -> clueFor(cells, solution, difficulty, random) }

        // Uniqueness repair loop (see class doc). Each repair removes at
        // least the alternative solution just found, so this terminates;
        // the bound is a safety net, after which singletons force it.
        var repairs = 0
        while (true) {
            val solutions = findSolutions(size, cages, cap = 2)
            check(solutions.isNotEmpty()) { "intended solution must satisfy its cages" }
            if (solutions.size == 1) break
            val alternative = solutions.first { it != solution }
            val differing = alternative.indices.filter { alternative[it] != solution[it] }
            val cell = differing[random.nextInt(differing.size)]
            cages = splitOutSingleton(cages, cell, solution, difficulty, random, size)
            if (++repairs > size * size) {
                // Fallback that cannot fail: every cell a given.
                cages = solution.indices.map { listOf(it) }
                    .map { cells -> clueFor(cells, solution, difficulty, random) }
                break
            }
        }

        val numbered = cages.mapIndexed { id, cage -> cage.copy(id = id) }
        return KenKenPuzzle(size, difficulty, numbered, solution, seed)
    }

    /** Number of solutions of [puzzle], stopping early at [cap]. */
    fun countSolutions(puzzle: KenKenPuzzle, cap: Int = 2): Int =
        findSolutions(puzzle.size, puzzle.cages, cap).size

    /** The (unique) solution, recomputed from the cages alone. */
    fun solve(puzzle: KenKenPuzzle): List<Int>? =
        findSolutions(puzzle.size, puzzle.cages, cap = 1).firstOrNull()

    /**
     * Indices breaking a rule in the player's [grid] (0 = blank): repeated
     * digit in a row/column, digit outside 1..size, or a cell of a cage
     * that is already arithmetically impossible (see [cageState]).
     */
    fun conflicts(puzzle: KenKenPuzzle, grid: List<Int>): Set<Int> {
        require(grid.size == puzzle.size * puzzle.size) { "grid must match puzzle size" }
        val n = puzzle.size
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
        }
        for (cage in puzzle.cages) {
            if (cageState(cage, grid, n) == CageState.VIOLATED) {
                bad.addAll(cage.cells.filter { grid[it] != 0 })
            }
        }
        return bad
    }

    /**
     * [CageState.VIOLATED] means no completion of the blank cells can meet
     * the clue (checked arithmetically, ignoring row/column rules) — safe
     * to flag live while the player types.
     */
    fun cageState(cage: KenKenCage, grid: List<Int>, size: Int): CageState {
        val filled = cage.cells.count { grid[it] != 0 }
        if (!cageFeasible(cage, grid, size)) return CageState.VIOLATED
        return if (filled == cage.cells.size) CageState.SATISFIED else CageState.INCOMPLETE
    }

    /** True when [grid] is full, Latin, and every cage is satisfied. */
    fun isSolved(puzzle: KenKenPuzzle, grid: List<Int>): Boolean =
        grid.all { it in 1..puzzle.size } && conflicts(puzzle, grid).isEmpty()

    // -- generation internals ----------------------------------------------

    private fun randomLatinSquare(size: Int, random: Random): List<Int> {
        val grid = IntArray(size * size)
        fun fill(index: Int): Boolean {
            if (index == grid.size) return true
            val row = index / size
            val col = index % size
            val used = BooleanArray(size + 1)
            for (k in 0 until size) {
                used[grid[row * size + k]] = true
                used[grid[k * size + col]] = true
            }
            for (value in (1..size).shuffled(random)) {
                if (used[value]) continue
                grid[index] = value
                if (fill(index + 1)) return true
                grid[index] = 0
            }
            return false
        }
        check(fill(0)) { "Latin square generation cannot fail" }
        return grid.toList()
    }

    /** Random partition into orthogonally connected cages of 1–3 cells. */
    private fun partition(
        size: Int,
        difficulty: KenKenDifficulty,
        random: Random,
    ): List<List<Int>> {
        // Weights for cage sizes 1/2/3 by difficulty.
        val weights = when (difficulty) {
            KenKenDifficulty.EASY -> listOf(3, 5, 2)
            KenKenDifficulty.MEDIUM -> listOf(1, 5, 4)
            KenKenDifficulty.HARD -> listOf(1, 3, 6)
        }
        val unassigned = (0 until size * size).toMutableSet()
        val cages = mutableListOf<List<Int>>()
        for (start in (0 until size * size).shuffled(random)) {
            if (start !in unassigned) continue
            var roll = random.nextInt(weights.sum())
            var wanted = 1
            for ((i, weight) in weights.withIndex()) {
                if (roll < weight) {
                    wanted = i + 1
                    break
                }
                roll -= weight
            }
            val cage = mutableListOf(start)
            unassigned.remove(start)
            while (cage.size < wanted) {
                val frontier = mutableListOf<Int>()
                for (cell in cage) {
                    val row = cell / size
                    val col = cell % size
                    for ((dr, dc) in DIRS) {
                        val r = row + dr
                        val c = col + dc
                        if (r in 0 until size && c in 0 until size) {
                            val next = r * size + c
                            if (next in unassigned) frontier.add(next)
                        }
                    }
                }
                if (frontier.isEmpty()) break
                val next = frontier[random.nextInt(frontier.size)]
                cage.add(next)
                unassigned.remove(next)
            }
            cages.add(cage)
        }
        return cages
    }

    /** Pick a feasible operator for [cells] from the solution values. */
    private fun clueFor(
        cells: List<Int>,
        solution: List<Int>,
        difficulty: KenKenDifficulty,
        random: Random,
    ): KenKenCage {
        val values = cells.map { solution[it] }
        val (target, op) = when (cells.size) {
            1 -> values[0] to KenKenOp.GIVEN
            2 -> {
                val (a, b) = values
                val options = mutableListOf(a + b to KenKenOp.ADD)
                // EASY stays addition-only on multi-cell cages.
                if (difficulty != KenKenDifficulty.EASY) {
                    options.add(a * b to KenKenOp.MULT)
                    if (a != b) options.add(kotlin.math.abs(a - b) to KenKenOp.SUB)
                    val (big, small) = maxOf(a, b) to minOf(a, b)
                    if (a != b && big % small == 0) options.add(big / small to KenKenOp.DIV)
                }
                options[random.nextInt(options.size)]
            }
            else -> {
                // − and ÷ are 2-cell only (standard KenKen).
                if (difficulty == KenKenDifficulty.EASY || random.nextBoolean()) {
                    values.sum() to KenKenOp.ADD
                } else {
                    values.fold(1) { acc, v -> acc * v } to KenKenOp.MULT
                }
            }
        }
        return KenKenCage(id = -1, cells = cells, target = target, op = op)
    }

    /**
     * Split [cell] out of its cage as a singleton given; the remainder of
     * the cage (1–2 cells) gets a fresh clue from the solution.
     */
    private fun splitOutSingleton(
        cages: List<KenKenCage>,
        cell: Int,
        solution: List<Int>,
        difficulty: KenKenDifficulty,
        random: Random,
        size: Int,
    ): List<KenKenCage> {
        val result = mutableListOf<KenKenCage>()
        for (cage in cages) {
            if (cell !in cage.cells || cage.cells.size == 1) {
                result.add(cage)
            } else {
                val rest = cage.cells - cell
                // Splitting the middle cell of an L-tromino would leave a
                // disconnected remainder; split those into singletons too.
                val connected = rest.size < 2 || run {
                    val a = rest[0]; val b = rest[1]
                    kotlin.math.abs(a / size - b / size) + kotlin.math.abs(a % size - b % size) == 1
                }
                if (connected) {
                    result.add(clueFor(rest, solution, difficulty, random))
                } else {
                    rest.forEach { result.add(clueFor(listOf(it), solution, difficulty, random)) }
                }
                result.add(clueFor(listOf(cell), solution, difficulty, random))
            }
        }
        return result
    }

    // -- solver --------------------------------------------------------------

    /**
     * Backtracking solver (MRV cell choice) returning up to [cap]
     * solutions. Candidate digits must respect row/column Latin rules and
     * keep their cage arithmetically feasible.
     */
    private fun findSolutions(size: Int, cages: List<KenKenCage>, cap: Int): List<List<Int>> {
        val cageOf = IntArray(size * size)
        cages.forEachIndexed { id, cage -> cage.cells.forEach { cageOf[it] = id } }
        val grid = IntArray(size * size)
        // Seed singleton givens so search starts from them.
        for (cage in cages) {
            if (cage.op == KenKenOp.GIVEN) grid[cage.cells[0]] = cage.target
        }
        val solutions = mutableListOf<List<Int>>()

        fun candidates(index: Int): List<Int> {
            val row = index / size
            val col = index % size
            val used = BooleanArray(size + 1)
            for (k in 0 until size) {
                used[grid[row * size + k]] = true
                used[grid[k * size + col]] = true
            }
            val cage = cages[cageOf[index]]
            val result = mutableListOf<Int>()
            for (value in 1..size) {
                if (used[value]) continue
                grid[index] = value
                if (cageFeasible(cage, grid, size)) result.add(value)
                grid[index] = 0
            }
            return result
        }

        fun recurse() {
            if (solutions.size >= cap) return
            var bestIndex = -1
            var bestCandidates: List<Int> = emptyList()
            for (index in grid.indices) {
                if (grid[index] != 0) continue
                val options = candidates(index)
                if (options.isEmpty()) return
                if (bestIndex == -1 || options.size < bestCandidates.size) {
                    bestIndex = index
                    bestCandidates = options
                    if (options.size == 1) break
                }
            }
            if (bestIndex == -1) {
                // Full grid: feasible cages at full fill are satisfied cages.
                solutions.add(grid.toList())
                return
            }
            for (value in bestCandidates) {
                grid[bestIndex] = value
                recurse()
                grid[bestIndex] = 0
                if (solutions.size >= cap) return
            }
        }
        recurse()
        return solutions
    }

    /**
     * Can the filled cells of [cage] still be completed to meet the clue?
     * Arithmetic only (digits 1..[size] for blanks); Latin rules are the
     * solver's / [conflicts]' job. At full fill this is exact satisfaction.
     */
    private fun cageFeasible(cage: KenKenCage, grid: List<Int>, size: Int): Boolean =
        cageFeasible(cage, grid.toIntArray(), size)

    private fun cageFeasible(cage: KenKenCage, grid: IntArray, size: Int): Boolean {
        val filled = cage.cells.map { grid[it] }.filter { it != 0 }
        val blanks = cage.cells.size - filled.size
        return when (cage.op) {
            KenKenOp.GIVEN -> filled.isEmpty() || filled[0] == cage.target
            KenKenOp.ADD -> {
                val sum = filled.sum()
                sum + blanks <= cage.target && cage.target <= sum + blanks * size
            }
            KenKenOp.MULT -> {
                val product = filled.fold(1L) { acc, v -> acc * v }
                if (product > cage.target || cage.target.toLong() % product != 0L) return false
                if (blanks == 0) return product == cage.target.toLong()
                var maxProduct = product
                repeat(blanks) { maxProduct *= size }
                maxProduct >= cage.target
            }
            KenKenOp.SUB -> when (filled.size) {
                2 -> kotlin.math.abs(filled[0] - filled[1]) == cage.target
                1 -> (1..size).any { kotlin.math.abs(filled[0] - it) == cage.target }
                else -> cage.target in 1 until size
            }
            KenKenOp.DIV -> when (filled.size) {
                2 -> {
                    val big = maxOf(filled[0], filled[1])
                    val small = minOf(filled[0], filled[1])
                    small != 0 && big % small == 0 && big / small == cage.target
                }
                1 -> (1..size).any { other ->
                    val big = maxOf(filled[0], other)
                    val small = minOf(filled[0], other)
                    big % small == 0 && big / small == cage.target
                }
                else -> cage.target in 1..size
            }
        }
    }

    private val DIRS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
}
