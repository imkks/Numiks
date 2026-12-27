package com.imkks.pidangal.games.puzzle

import kotlin.random.Random

/** A maze tile: number tiles and operator tiles checkerboard the board. */
sealed interface MazeTile {
    data class Number(val value: Int) : MazeTile
    data class Operator(val op: MathOp) : MazeTile
}

/**
 * Difficulty = board size + intended path length (in tiles, always odd so
 * the path starts and ends on number tiles) + operand size.
 */
enum class MathMazeDifficulty(val size: Int, val pathTiles: Int, val maxOperand: Int) {
    /** Easy-bout board (row 10 easy variety): smaller 4×4 search space. */
    BEGINNER(4, 7, 9),
    EASY(5, 7, 9),
    MEDIUM(6, 9, 12),
    HARD(6, 11, 15),
}

/**
 * One Math Maze (plan §4.2, base 250).
 *
 * Rules for the UI to state: draw a path from [start] to [goal] moving
 * orthogonally, never revisiting a cell. The path alternates
 * number/operator/number… (the checkerboard guarantees this) and is
 * evaluated **strictly left-to-right, no BODMAS** — `2 + 3 × 4` along a
 * path is 20, not 14. Division must be exact at the step where it occurs
 * or the path is invalid. Reach [goal] with exactly [targetValue] to win;
 * any winning path counts, not just [intendedPath] (kept for hints/tests).
 */
data class MathMazePuzzle(
    val difficulty: MathMazeDifficulty,
    val size: Int,
    val tiles: List<MazeTile>,
    val start: Int,
    val goal: Int,
    val targetValue: Int,
    val intendedPath: List<Int>,
    val seed: Long,
) {
    fun tileAt(index: Int): MazeTile = tiles[index]
}

/** Why a chosen path is not (yet) a win; [NONE] means it wins. */
enum class MazePathError {
    NONE,
    EMPTY_PATH,
    WRONG_START,
    WRONG_GOAL,
    NOT_ADJACENT,
    REVISITS_CELL,
    WRONG_TILE_KIND,
    INEXACT_DIVISION,
    WRONG_VALUE,
}

/**
 * Result of evaluating a player's path. [value] is the left-to-right
 * result when the path is well-formed (null when it is malformed or hits
 * an inexact division). [isWinning] is the only thing scoring needs.
 */
data class MazePathResult(
    val value: Int?,
    val error: MazePathError,
) {
    val isWinning: Boolean get() = error == MazePathError.NONE
}

/**
 * Math Maze generator + path evaluation + solver.
 *
 * Generation is path-first: a random self-avoiding path of the difficulty
 * length is laid down, numbers/operators are assigned along it keeping
 * every intermediate value in 1..[MAX_INTERMEDIATE] with exact divisions
 * (so the final value becomes the target), then decoy tiles fill the rest
 * of the checkerboard. A valid path therefore exists by construction;
 * [findPath] re-proves it by search (used for hints and tests).
 * Deterministic per (difficulty, seed).
 */
object MathMazeEngine {

    const val BASE_POINTS = 250
    const val MAX_INTERMEDIATE = 300

    fun generate(
        difficulty: MathMazeDifficulty = MathMazeDifficulty.MEDIUM,
        seed: Long,
    ): MathMazePuzzle {
        val random = Random(seed)
        val size = difficulty.size
        while (true) {
            val path = randomPath(size, difficulty.pathTiles, random) ?: continue
            val assignment = assignValues(path.size, difficulty.maxOperand, random) ?: continue
            val (pathTiles, target) = assignment
            // A target the start tile already equals (or a trivially small
            // one) makes a dull maze; redraw.
            val startValue = (pathTiles.first() as MazeTile.Number).value
            if (target < 10 || target == startValue) continue

            val tiles = arrayOfNulls<MazeTile>(size * size)
            path.forEachIndexed { i, cell -> tiles[cell] = pathTiles[i] }
            val startParity = parity(path.first(), size)
            for (cell in tiles.indices) {
                if (tiles[cell] != null) continue
                tiles[cell] = if (parity(cell, size) == startParity) {
                    MazeTile.Number(random.nextInt(1, difficulty.maxOperand + 1))
                } else {
                    MazeTile.Operator(MathOp.entries[random.nextInt(MathOp.entries.size)])
                }
            }
            return MathMazePuzzle(
                difficulty = difficulty,
                size = size,
                tiles = tiles.map { it!! },
                start = path.first(),
                goal = path.last(),
                targetValue = target,
                intendedPath = path,
                seed = seed,
            )
        }
    }

    /**
     * Evaluate a player's [path] (flat cell indices in tap order) against
     * [puzzle]. Checks, in order: non-empty, starts at start, no revisits,
     * orthogonal steps, number/operator alternation, exact divisions,
     * ends at goal, value equals target. A well-formed path that simply
     * lands on the wrong value reports [MazePathError.WRONG_VALUE] with
     * the value it did reach — the UI can show "you made 37, need 42".
     */
    fun evaluatePath(puzzle: MathMazePuzzle, path: List<Int>): MazePathResult {
        if (path.isEmpty()) return MazePathResult(null, MazePathError.EMPTY_PATH)
        if (path.first() != puzzle.start) return MazePathResult(null, MazePathError.WRONG_START)
        if (path.toSet().size != path.size) return MazePathResult(null, MazePathError.REVISITS_CELL)
        for (i in 1 until path.size) {
            if (!adjacent(path[i - 1], path[i], puzzle.size)) {
                return MazePathResult(null, MazePathError.NOT_ADJACENT)
            }
        }
        // Alternation: even positions number tiles, odd positions operators.
        for ((i, cell) in path.withIndex()) {
            val tile = puzzle.tiles[cell]
            val ok = if (i % 2 == 0) tile is MazeTile.Number else tile is MazeTile.Operator
            if (!ok) return MazePathResult(null, MazePathError.WRONG_TILE_KIND)
        }
        if (path.size % 2 == 0) return MazePathResult(null, MazePathError.WRONG_TILE_KIND)

        var value = (puzzle.tiles[path[0]] as MazeTile.Number).value
        var i = 1
        while (i < path.size) {
            val op = (puzzle.tiles[path[i]] as MazeTile.Operator).op
            val operand = (puzzle.tiles[path[i + 1]] as MazeTile.Number).value
            value = op.apply(value, operand)
                ?: return MazePathResult(null, MazePathError.INEXACT_DIVISION)
            i += 2
        }
        if (path.last() != puzzle.goal) return MazePathResult(value, MazePathError.WRONG_GOAL)
        if (value != puzzle.targetValue) return MazePathResult(value, MazePathError.WRONG_VALUE)
        return MazePathResult(value, MazePathError.NONE)
    }

    /**
     * Search for a winning path of at most [maxTiles] tiles (default: the
     * intended length). Returns one such path, or null if none exists
     * within the bound. Depth-bounded DFS with value pruning; the bound is
     * what keeps 6×6 search instant.
     */
    fun findPath(
        puzzle: MathMazePuzzle,
        maxTiles: Int = puzzle.intendedPath.size,
    ): List<Int>? {
        val size = puzzle.size
        val visited = BooleanArray(size * size)
        val path = mutableListOf<Int>()

        fun dfs(cell: Int, value: Int): Boolean {
            if (cell == puzzle.goal && path.size >= 3 && value == puzzle.targetValue) return true
            if (path.size + 2 > maxTiles) return false
            // Step number -> operator -> number, allowing a turn at the
            // operator tile (the path may bend on any cell).
            for (opCell in neighbours(cell, size)) {
                if (visited[opCell]) continue
                val op = (puzzle.tiles[opCell] as? MazeTile.Operator)?.op ?: continue
                for (numCell in neighbours(opCell, size)) {
                    if (visited[numCell]) continue
                    val operand = (puzzle.tiles[numCell] as? MazeTile.Number)?.value ?: continue
                    val next = op.apply(value, operand) ?: continue
                    if (next !in -MAX_INTERMEDIATE..MAX_INTERMEDIATE) continue
                    visited[opCell] = true
                    visited[numCell] = true
                    path.add(opCell)
                    path.add(numCell)
                    if (dfs(numCell, next)) return true
                    path.removeAt(path.lastIndex)
                    path.removeAt(path.lastIndex)
                    visited[opCell] = false
                    visited[numCell] = false
                }
            }
            return false
        }

        val startValue = (puzzle.tiles[puzzle.start] as MazeTile.Number).value
        visited[puzzle.start] = true
        path.add(puzzle.start)
        return if (dfs(puzzle.start, startValue)) path.toList() else null
    }

    // -- generation internals ----------------------------------------------

    private fun neighbours(cell: Int, size: Int): List<Int> {
        val row = cell / size
        val col = cell % size
        return DIRS.map { (dr, dc) -> (row + dr) to (col + dc) }
            .filter { (r, c) -> r in 0 until size && c in 0 until size }
            .map { (r, c) -> r * size + c }
    }

    private fun parity(cell: Int, size: Int): Int = (cell / size + cell % size) % 2

    private fun adjacent(a: Int, b: Int, size: Int): Boolean {
        val dr = kotlin.math.abs(a / size - b / size)
        val dc = kotlin.math.abs(a % size - b % size)
        return dr + dc == 1
    }

    /**
     * Random self-avoiding path of [tiles] cells starting on an edge.
     * Backtracking walk; null only if the board is too tight (caller
     * redraws — with our sizes this is rare).
     */
    private fun randomPath(size: Int, tiles: Int, random: Random): List<Int>? {
        val edgeCells = (0 until size * size).filter { cell ->
            val row = cell / size
            val col = cell % size
            row == 0 || col == 0 || row == size - 1 || col == size - 1
        }
        repeat(40) {
            val start = edgeCells[random.nextInt(edgeCells.size)]
            val path = mutableListOf(start)
            val visited = BooleanArray(size * size)
            visited[start] = true
            fun walk(): Boolean {
                if (path.size == tiles) return true
                val cell = path.last()
                val row = cell / size
                val col = cell % size
                val options = DIRS.map { (dr, dc) -> (row + dr) to (col + dc) }
                    .filter { (r, c) -> r in 0 until size && c in 0 until size }
                    .map { (r, c) -> r * size + c }
                    .filter { !visited[it] }
                    .shuffled(random)
                for (next in options) {
                    visited[next] = true
                    path.add(next)
                    if (walk()) return true
                    path.removeAt(path.lastIndex)
                    visited[next] = false
                }
                return false
            }
            if (walk()) return path.toList()
        }
        return null
    }

    /**
     * Assign alternating number/operator tiles along a path of [tiles]
     * cells so left-to-right evaluation stays in 1..[MAX_INTERMEDIATE]
     * with exact divisions. Returns the tiles and the final value (the
     * target), or null to redraw.
     */
    private fun assignValues(
        tiles: Int,
        maxOperand: Int,
        random: Random,
    ): Pair<List<MazeTile>, Int>? {
        val result = mutableListOf<MazeTile>()
        var value = random.nextInt(2, maxOperand + 1)
        result.add(MazeTile.Number(value))
        var step = 1
        while (step < tiles) {
            // Try operators in random order until one admits a good operand.
            var placed = false
            for (op in MathOp.entries.shuffled(random)) {
                val operand = when (op) {
                    MathOp.ADD -> random.nextInt(1, maxOperand + 1)
                    MathOp.SUB -> if (value > 2) random.nextInt(1, minOf(maxOperand, value - 1) + 1) else continue
                    MathOp.MULT -> {
                        val cap = minOf(maxOperand, MAX_INTERMEDIATE / maxOf(value, 1))
                        if (cap < 2) continue
                        random.nextInt(2, cap + 1)
                    }
                    MathOp.DIV -> {
                        val divisors = (2..maxOperand).filter { value % it == 0 }
                        if (divisors.isEmpty()) continue
                        divisors[random.nextInt(divisors.size)]
                    }
                }
                val next = op.apply(value, operand) ?: continue
                if (next !in 1..MAX_INTERMEDIATE) continue
                result.add(MazeTile.Operator(op))
                result.add(MazeTile.Number(operand))
                value = next
                placed = true
                break
            }
            if (!placed) return null
            step += 2
        }
        return result to value
    }

    private val DIRS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
}
