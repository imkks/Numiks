package com.imkks.pidangal.games.puzzle

import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.games.bots.BotProfile
import java.util.PriorityQueue
import kotlin.random.Random

/**
 * Hex players. [FIRST] connects the top edge to the bottom edge, [SECOND]
 * connects left to right (the UI colours edges accordingly). FIRST moves
 * first; the swap rule compensates.
 */
enum class HexPlayer {
    FIRST, SECOND;

    val opponent: HexPlayer get() = if (this == FIRST) SECOND else FIRST
}

enum class HexCell { EMPTY, FIRST, SECOND }

fun HexPlayer.toCell(): HexCell = if (this == HexPlayer.FIRST) HexCell.FIRST else HexCell.SECOND

/** A Hex turn: place a stone, or invoke the swap rule (see [HexEngine.swap]). */
sealed interface HexMove {
    data class Place(val index: Int) : HexMove
    data object Swap : HexMove
}

/**
 * Immutable Hex position. [cells] is flat row-major on a rhombus board:
 * cell (r, c) neighbours (r−1,c), (r−1,c+1), (r,c−1), (r,c+1), (r+1,c−1),
 * (r+1,c). [swapAvailable] is true only for SECOND's first turn.
 * [winner] is derived, never stored stale.
 */
data class HexState(
    val size: Int,
    val cells: List<HexCell>,
    val toMove: HexPlayer,
    val moveCount: Int,
    val swapAvailable: Boolean,
) {
    val winner: HexPlayer? get() = HexEngine.winnerOf(size, cells)
    val isFinished: Boolean get() = winner != null || cells.none { it == HexCell.EMPTY }

    fun cellAt(row: Int, col: Int): HexCell = cells[row * size + col]
}

/**
 * Hex engine + tier-scaled bot (plan §4.2: 7×7→11×11, swap rule, win/loss
 * only, rating by bot tier).
 *
 * The bot is a connection-distance player: for each empty cell it computes
 * both sides' shortest connection cost (Dijkstra where own stones cost 0,
 * empty cells 1, opponent stones are walls) after playing there, and
 * scores `−3.0·ownDistance + 2.2·opponentDistance` plus small centrality
 * and friendly-adjacency terms. That naturally takes immediate wins,
 * blocks immediate threats, and builds bridges — at the top tier it
 * crushes random play (asserted in tests). Tier scaling (plan §4.6, no
 * hidden rubber-banding — a tier is a tier):
 *
 * | Tier | Random-move chance | Score noise |
 * |------|--------------------|-------------|
 * | 1    | 70%                | ±6.0        |
 * | 2    | 50%                | ±4.0        |
 * | 3    | 30%                | ±2.5        |
 * | 4    | 15%                | ±1.5        |
 * | 5    | 5%                 | ±0.8        |
 * | 6    | 0%                 | ±0.4        |
 * | 7    | 0%                 | ±0.15       |
 * | 8    | 0%                 | ±0.02 (tie-break only) |
 */
object HexEngine {

    /** Standard board sizes; the engine itself accepts 3..13. */
    val STANDARD_SIZES = listOf(7, 9, 11)

    /**
     * Arena board size for a bot [tier] and bout [difficulty] (row 10):
     * tier 1 plays 5×5 (was 7×7 — a big first board for an unfamiliar
     * game), Easy stays 5×5 through tier 3, Standard grows 7→9→11, and
     * Hard steps one size up where the UI still fits it (tier 1 → 7×7,
     * tiers 4–6 → 11×11; tiers 7–8 already play 11×11).
     */
    fun boardSizeForTier(
        tier: Int,
        difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    ): Int = when {
        difficulty == BoutDifficulty.EASY && tier <= 3 -> 5
        difficulty == BoutDifficulty.HARD && tier <= 1 -> 7
        difficulty == BoutDifficulty.HARD && tier in 4..6 -> 11
        tier <= 1 -> 5
        tier <= 3 -> 7
        tier <= 6 -> 9
        else -> 11
    }

    fun newGame(size: Int = 9): HexState {
        require(size in 3..13) { "Hex size must be 3..13" }
        return HexState(
            size = size,
            cells = List(size * size) { HexCell.EMPTY },
            toMove = HexPlayer.FIRST,
            moveCount = 0,
            swapAvailable = false,
        )
    }

    /** All legal moves in [state] (placements, plus Swap when available). */
    fun legalMoves(state: HexState): List<HexMove> {
        if (state.isFinished) return emptyList()
        val moves = mutableListOf<HexMove>()
        if (state.swapAvailable) moves.add(HexMove.Swap)
        for (index in state.cells.indices) {
            if (state.cells[index] == HexCell.EMPTY) moves.add(HexMove.Place(index))
        }
        return moves
    }

    /** Apply [move]; throws IllegalArgumentException if it is not legal. */
    fun applyMove(state: HexState, move: HexMove): HexState = when (move) {
        is HexMove.Place -> place(state, move.index)
        HexMove.Swap -> swap(state)
    }

    fun place(state: HexState, index: Int): HexState {
        require(!state.isFinished) { "game is already finished" }
        require(index in state.cells.indices) { "index out of board" }
        require(state.cells[index] == HexCell.EMPTY) { "cell is occupied" }
        val cells = state.cells.toMutableList()
        cells[index] = state.toMove.toCell()
        return state.copy(
            cells = cells,
            toMove = state.toMove.opponent,
            moveCount = state.moveCount + 1,
            // Swap is offered exactly once: to SECOND, right after the
            // opening stone.
            swapAvailable = state.moveCount == 0,
        )
    }

    /**
     * Swap (pie) rule: instead of placing, SECOND takes over FIRST's
     * opening stone. Because the two players connect opposite edge pairs,
     * the stone is mirrored across the main diagonal ((r,c) → (c,r)) as it
     * changes colour, preserving its strategic value. Play then continues
     * with FIRST to move and no further swap.
     */
    fun swap(state: HexState): HexState {
        require(state.swapAvailable) { "swap is only available on the second turn" }
        val opening = state.cells.indexOfFirst { it == HexCell.FIRST }
        check(opening >= 0) { "swap requires an opening stone" }
        val row = opening / state.size
        val col = opening % state.size
        val cells = MutableList(state.size * state.size) { HexCell.EMPTY }
        cells[col * state.size + row] = HexCell.SECOND
        return state.copy(
            cells = cells,
            toMove = HexPlayer.FIRST,
            moveCount = state.moveCount + 1,
            swapAvailable = false,
        )
    }

    /** Winner of a raw board, or null. FIRST: top↔bottom, SECOND: left↔right. */
    fun winnerOf(size: Int, cells: List<HexCell>): HexPlayer? {
        for (player in HexPlayer.entries) {
            if (connects(size, cells, player)) return player
        }
        return null
    }

    private fun connects(size: Int, cells: List<HexCell>, player: HexPlayer): Boolean {
        val target = player.toCell()
        val visited = BooleanArray(size * size)
        val stack = mutableListOf<Int>()
        for (i in 0 until size) {
            val start = if (player == HexPlayer.FIRST) i else i * size
            if (cells[start] == target) stack.add(start)
        }
        while (stack.isNotEmpty()) {
            val cell = stack.removeAt(stack.lastIndex)
            if (visited[cell]) continue
            visited[cell] = true
            val row = cell / size
            val col = cell % size
            val reached = if (player == HexPlayer.FIRST) row == size - 1 else col == size - 1
            if (reached) return true
            for (next in neighbours(size, cell)) {
                if (!visited[next] && cells[next] == target) stack.add(next)
            }
        }
        return false
    }

    /** Hex neighbours of a flat [index] (see [HexState] doc). */
    fun neighbours(size: Int, index: Int): List<Int> {
        val row = index / size
        val col = index % size
        val result = mutableListOf<Int>()
        for ((dr, dc) in DIRS) {
            val r = row + dr
            val c = col + dc
            if (r in 0 until size && c in 0 until size) result.add(r * size + c)
        }
        return result
    }

    /**
     * Shortest connection cost for [player]: minimum number of empty cells
     * they must still claim to connect their edges (own stones free,
     * opponent stones impassable). 0 means already connected; a large
     * value ([Int.MAX_VALUE]/4) means the opponent has sealed them off
     * (which in Hex means the opponent has already won).
     */
    fun connectionDistance(size: Int, cells: List<HexCell>, player: HexPlayer): Int {
        val own = player.toCell()
        val blocked = player.opponent.toCell()
        val dist = IntArray(size * size) { UNREACHABLE }
        // (cost, index) min-heap; 0/1 costs would allow a deque, a PQ is
        // plenty fast at 11×11 and clearer.
        val queue = PriorityQueue<Pair<Int, Int>>(compareBy { it.first })
        for (i in 0 until size) {
            val start = if (player == HexPlayer.FIRST) i else i * size
            if (cells[start] == blocked) continue
            val cost = if (cells[start] == own) 0 else 1
            if (cost < dist[start]) {
                dist[start] = cost
                queue.add(cost to start)
            }
        }
        while (queue.isNotEmpty()) {
            val (cost, cell) = queue.poll() ?: break
            if (cost != dist[cell]) continue
            for (next in neighbours(size, cell)) {
                if (cells[next] == blocked) continue
                val nextCost = cost + if (cells[next] == own) 0 else 1
                if (nextCost < dist[next]) {
                    dist[next] = nextCost
                    queue.add(nextCost to next)
                }
            }
        }
        var best = UNREACHABLE
        for (i in 0 until size) {
            val end = if (player == HexPlayer.FIRST) (size - 1) * size + i else i * size + (size - 1)
            if (dist[end] < best) best = dist[end]
        }
        return best
    }

    /**
     * The bot's move in [state] for tier [profile]. Deterministic per
     * (state, profile, seed) — the board hash is mixed in, so passing the
     * same bout seed every turn still varies play as the board changes.
     * Always returns a legal move; throws if the game is finished.
     */
    fun chooseMove(state: HexState, profile: BotProfile, seed: Long): HexMove {
        require(!state.isFinished) { "game is already finished" }
        val tier = profile.tier.coerceIn(1, 8)
        val random = Random(seed xor (state.cells.hashCode().toLong() shl 1) xor tier.toLong())

        if (state.swapAvailable) {
            val opening = state.cells.indexOfFirst { it == HexCell.FIRST }
            val row = opening / state.size
            val col = opening % state.size
            val centre = (state.size - 1) / 2.0
            val centrality = kotlin.math.abs(row - centre) + kotlin.math.abs(col - centre)
            // A central opening stone is strong: strong bots steal it,
            // weak bots rarely recognise the moment.
            val swapChance = when {
                centrality <= state.size / 4.0 -> listOf(0.05, 0.1, 0.25, 0.45, 0.7, 0.9, 1.0, 1.0)[tier - 1]
                centrality <= state.size / 2.0 -> listOf(0.0, 0.05, 0.1, 0.2, 0.35, 0.5, 0.65, 0.8)[tier - 1]
                else -> 0.0
            }
            if (random.nextDouble() < swapChance) return HexMove.Swap
        }

        val empties = state.cells.indices.filter { state.cells[it] == HexCell.EMPTY }
        val randomChance = listOf(0.70, 0.50, 0.30, 0.15, 0.05, 0.0, 0.0, 0.0)[tier - 1]
        if (random.nextDouble() < randomChance) {
            return HexMove.Place(empties[random.nextInt(empties.size)])
        }

        val noise = listOf(6.0, 4.0, 2.5, 1.5, 0.8, 0.4, 0.15, 0.02)[tier - 1]
        val me = state.toMove
        var bestIndex = empties.first()
        var bestScore = Double.NEGATIVE_INFINITY
        val cells = state.cells.toMutableList()
        for (index in empties) {
            cells[index] = me.toCell()
            val ownDistance = connectionDistance(state.size, cells, me)
            val opponentDistance = connectionDistance(state.size, cells, me.opponent)
            cells[index] = HexCell.EMPTY
            val row = index / state.size
            val col = index % state.size
            val centre = (state.size - 1) / 2.0
            val centrality = -(kotlin.math.abs(row - centre) + kotlin.math.abs(col - centre)) * 0.05
            val friendly = neighbours(state.size, index)
                .count { state.cells[it] == me.toCell() } * 0.08
            val score = -3.0 * ownDistance.coerceAtMost(state.size) +
                2.2 * opponentDistance.coerceAtMost(state.size) +
                centrality + friendly +
                (random.nextDouble() * 2 - 1) * noise
            if (score > bestScore) {
                bestScore = score
                bestIndex = index
            }
        }
        return HexMove.Place(bestIndex)
    }

    private const val UNREACHABLE = Int.MAX_VALUE / 4

    private val DIRS = listOf(-1 to 0, -1 to 1, 0 to -1, 0 to 1, 1 to -1, 1 to 0)
}
