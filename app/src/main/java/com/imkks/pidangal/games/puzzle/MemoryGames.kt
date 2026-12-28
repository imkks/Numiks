package com.imkks.pidangal.games.puzzle

import com.imkks.pidangal.domain.BoutDifficulty
import kotlin.math.roundToInt
import kotlin.random.Random

// ---------------------------------------------------------------------------
// MindSnap — tile-grid flash recall (plan §4.2, base 80/round)
// ---------------------------------------------------------------------------

/** GRID: recall the set of lit tiles. SEQUENCE: recall them in flash order. */
enum class MindSnapMode { GRID, SEQUENCE }

/**
 * Level shape: grid grows 3×3 → 5×5, lit count 3 → 10, flash shrinks.
 * [maxTaps] caps recall taps (lit + 2 slack) so tap-spamming the whole
 * grid cannot brute-force a round; the UI ends the round at [maxTaps].
 */
data class MindSnapConfig(
    val level: Int,
    val gridSize: Int,
    val litCount: Int,
    val flashMs: Long,
    val maxTaps: Int,
)

/**
 * One MindSnap round. [litCells] are flat indices in flash order (order
 * matters only in [MindSnapMode.SEQUENCE]; in GRID mode it is just the set
 * to recall). Show them lit for [MindSnapConfig.flashMs], hide, collect taps.
 */
data class MindSnapRound(
    val config: MindSnapConfig,
    val mode: MindSnapMode,
    val litCells: List<Int>,
    val seed: Long,
    val roundIndex: Int,
) {
    val litSet: Set<Int> get() = litCells.toSet()
}

/** Outcome of one MindSnap recall attempt. */
data class MindSnapResult(
    val hits: Int,
    val misses: Int,
    val perfect: Boolean,
    val points: Int,
)

object MindSnapEngine {

    /** Points for a perfect round at level 1; scales +10%/level (plan). */
    const val BASE_POINTS = 80

    const val MAX_LEVEL = 10

    /**
     * Level shape, adjusted by bout [difficulty] (easy variety): Easy
     * shrinks the grid one step (floor 3×3), lights one fewer tile and
     * flashes 1.5× longer; Hard lights one more tile and flashes 0.85×.
     * Standard is the tuned table. Perfect-round points stay level-based.
     */
    fun configForLevel(
        level: Int,
        difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    ): MindSnapConfig {
        val clamped = level.coerceIn(1, MAX_LEVEL)
        // (gridSize, litCount, flashMs) per level 1..10.
        val table = listOf(
            Triple(3, 3, 1600L),
            Triple(3, 4, 1500L),
            Triple(4, 5, 1500L),
            Triple(4, 6, 1400L),
            Triple(4, 7, 1300L),
            Triple(5, 7, 1300L),
            Triple(5, 8, 1200L),
            Triple(5, 9, 1100L),
            Triple(5, 10, 1000L),
            Triple(5, 11, 900L),
        )
        val (baseGrid, baseLit, baseFlash) = table[clamped - 1]
        val (gridSize, litCount, flashMs) = when (difficulty) {
            BoutDifficulty.EASY -> Triple(
                (baseGrid - 1).coerceAtLeast(3),
                (baseLit - 1).coerceAtLeast(2),
                baseFlash * 3 / 2,
            )
            BoutDifficulty.STANDARD -> Triple(baseGrid, baseLit, baseFlash)
            BoutDifficulty.HARD -> Triple(
                baseGrid,
                (baseLit + 1).coerceAtMost(baseGrid * baseGrid - 1),
                (baseFlash * 0.85).toLong(),
            )
        }
        return MindSnapConfig(clamped, gridSize, litCount, flashMs, maxTaps = litCount + 2)
    }

    /**
     * Per-tile step for SEQUENCE rounds (row 17): flash spread over the
     * lit tiles, floored at 450 ms (was 320 ms — too fast to encode
     * order) and capped at 650 ms.
     */
    fun sequenceStepMs(config: MindSnapConfig): Long =
        (config.flashMs / config.litCount.coerceAtLeast(1))
            .coerceIn(SEQUENCE_STEP_FLOOR_MS, SEQUENCE_STEP_CAP_MS)

    const val SEQUENCE_STEP_FLOOR_MS = 450L
    const val SEQUENCE_STEP_CAP_MS = 650L

    /**
     * Bot points for one MindSnap round from its per-tile recall rolls
     * (row 17): misses now cancel hits at the full rate, exactly like
     * the player's partial-credit formula — the old half-rate miss
     * penalty quietly inflated the bot. Perfect recall pays full.
     */
    fun botPoints(level: Int, litCount: Int, hits: Int, misses: Int): Int {
        val perfect = perfectPoints(level)
        if (misses == 0) return perfect
        return (perfect.toDouble() * (hits - misses) / litCount.coerceAtLeast(1))
            .toInt().coerceAtLeast(0)
    }

    /** Perfect-round points at [level]: base 80 scaling +10% per level. */
    fun perfectPoints(level: Int): Int =
        (BASE_POINTS * (1.0 + 0.10 * (level.coerceIn(1, MAX_LEVEL) - 1))).roundToInt()

    /**
     * Deterministic round for (level, seed, roundIndex): same triple,
     * same pattern — a bout replays exactly, and bot recall rolls can be
     * scheduled against the same lit set.
     */
    fun generate(
        level: Int,
        seed: Long,
        roundIndex: Int = 0,
        mode: MindSnapMode = MindSnapMode.GRID,
        difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    ): MindSnapRound {
        val config = configForLevel(level, difficulty)
        val random = Random(seed * 1_000_003L + roundIndex * 97L + config.level)
        val cells = (0 until config.gridSize * config.gridSize)
            .shuffled(random)
            .take(config.litCount)
        return MindSnapRound(config, mode, cells, seed, roundIndex)
    }

    /**
     * Score a recall. [taps] are flat indices in tap order (duplicates
     * ignored after the first). GRID: hits = tapped lit tiles, misses =
     * tapped dark tiles. SEQUENCE: a tap is a hit only if it is the next
     * expected tile in flash order; anything else is a miss and does not
     * advance the sequence.
     *
     * Points: perfect = [perfectPoints]; otherwise partial credit
     * `perfect × (hits − misses) / litCount`, floored at 0 — guessing
     * extra tiles costs exactly what a correct tile earns.
     */
    fun score(round: MindSnapRound, taps: List<Int>): MindSnapResult {
        val distinct = taps.distinct().take(round.config.maxTaps)
        var hits = 0
        var misses = 0
        when (round.mode) {
            MindSnapMode.GRID -> {
                for (tap in distinct) {
                    if (tap in round.litSet) hits++ else misses++
                }
            }
            MindSnapMode.SEQUENCE -> {
                var next = 0
                for (tap in distinct) {
                    if (next < round.litCells.size && tap == round.litCells[next]) {
                        hits++
                        next++
                    } else {
                        misses++
                    }
                }
            }
        }
        val perfect = hits == round.config.litCount && misses == 0
        val points = if (perfect) {
            perfectPoints(round.config.level)
        } else {
            (perfectPoints(round.config.level).toDouble() *
                (hits - misses) / round.config.litCount)
                .roundToInt()
                .coerceAtLeast(0)
        }
        return MindSnapResult(hits, misses, perfect, points)
    }

    /**
     * Reveal classification for the feedback beat after Lock in.
     * GRID: tapped lit = correct, tapped dark = wrong, untapped lit =
     * missed. SEQUENCE is order-aware (matching [score]): a tap is
     * correct only when it is the next expected tile; a lit tile tapped
     * out of order is wrong, and lit tiles never tapped in order are
     * missed. The three sets are disjoint.
     */
    fun revealCells(round: MindSnapRound, taps: List<Int>): MindSnapReveal {
        val distinct = taps.distinct().take(round.config.maxTaps)
        val correct = mutableSetOf<Int>()
        val wrong = mutableSetOf<Int>()
        when (round.mode) {
            MindSnapMode.GRID -> for (tap in distinct) {
                if (tap in round.litSet) correct.add(tap) else wrong.add(tap)
            }
            MindSnapMode.SEQUENCE -> {
                var next = 0
                for (tap in distinct) {
                    if (next < round.litCells.size && tap == round.litCells[next]) {
                        correct.add(tap)
                        next++
                    } else {
                        wrong.add(tap)
                    }
                }
            }
        }
        return MindSnapReveal(
            correct = correct,
            wrong = wrong,
            missed = round.litSet - correct - wrong,
        )
    }
}

/** Tile sets for the MindSnap reveal beat; see [MindSnapEngine.revealCells]. */
data class MindSnapReveal(
    val correct: Set<Int>,
    val wrong: Set<Int>,
    val missed: Set<Int>,
)

// ---------------------------------------------------------------------------
// Pinball Recall — deterministic peg-grid ball drop (plan §4.2, base 120)
// ---------------------------------------------------------------------------

/**
 * One peg. When the falling ball is in [col] on [row], the peg deflects it
 * one column in [direction] (−1 left, +1 right) as it drops to the next
 * row. Think of `/` and `\` bumpers.
 */
data class PinballPeg(val row: Int, val col: Int, val direction: Int)

/**
 * Level shape: exit slots ([columns]) and peg rows grow, peg density
 * rises. Level 1 is a gentle 5-slot/4-row board; level 10 is 7×10 dense.
 */
data class PinballConfig(
    val level: Int,
    val columns: Int,
    val rows: Int,
    val pegDensity: Double,
    val studyMs: Long,
)

/**
 * One Pinball Recall round.
 *
 * Physics-lite rules (deterministic, documented for the UI animation):
 * the ball enters above [entryColumn], then for each row top-to-bottom:
 * if a peg sits at the ball's current column in that row, the ball shifts
 * one column in the peg's direction (reflecting off a side wall: a shift
 * that would leave the board reverses instead); otherwise it falls
 * straight. After the last row it exits at [exitColumn] — the answer the
 * player must recall after the board is hidden. [pathColumns] is the
 * ball's column before row 0 and after each row (length rows+1), exactly
 * what the drop animation should trace.
 */
data class PinballRound(
    val config: PinballConfig,
    val pegs: List<PinballPeg>,
    val entryColumn: Int,
    val exitColumn: Int,
    val pathColumns: List<Int>,
    val deflections: Int,
    val seed: Long,
    val roundIndex: Int,
) {
    private val pegGrid: Map<Pair<Int, Int>, PinballPeg> =
        pegs.associateBy { it.row to it.col }

    fun pegAt(row: Int, col: Int): PinballPeg? = pegGrid[row to col]
}

object PinballEngine {

    /** Points for calling the exact exit column. */
    const val BASE_POINTS = 120

    /** Partial credit for being one slot off — close recall still pays. */
    const val OFF_BY_ONE_POINTS = 40

    const val MAX_LEVEL = 10

    /** Drops per bout (row 15: 3 → 5, so one miss is not the bout). */
    const val DROPS = 5

    /** Share of the bot's non-exact drops that land one slot off (row 15: 0.45 → 0.35). */
    const val BOT_OFF_BY_ONE_SHARE = 0.35

    /**
     * Bot exact-exit probability from per-tile [memoryRecall] (row 15):
     * tracing a whole peg board is not one recall roll, so Standard/Hard
     * square it (tier 2: 0.63 → 0.40) and Easy cubes it (→ 0.25).
     */
    fun botExactProbability(
        memoryRecall: Double,
        difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    ): Double = when (difficulty) {
        BoutDifficulty.EASY -> memoryRecall * memoryRecall * memoryRecall
        else -> memoryRecall * memoryRecall
    }

    /** Bot points for one drop given a uniform [roll] in [0, 1). */
    fun botPointsForRoll(
        roll: Double,
        memoryRecall: Double,
        difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    ): Int {
        val exact = botExactProbability(memoryRecall, difficulty)
        return when {
            roll < exact -> BASE_POINTS
            roll < exact + (1.0 - exact) * BOT_OFF_BY_ONE_SHARE -> OFF_BY_ONE_POINTS
            else -> 0
        }
    }

    /**
     * Level shape, adjusted by bout [difficulty]: Easy drops one column
     * (floor 4) and one row, thins the pegs and studies 1.3× longer;
     * Hard is the standard board (its extra difficulty is the bot tier).
     */
    fun configForLevel(
        level: Int,
        difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    ): PinballConfig {
        val clamped = level.coerceIn(1, MAX_LEVEL)
        val baseColumns = when {
            clamped <= 3 -> 5
            clamped <= 6 -> 6
            else -> 7
        }
        val baseRows = (3 + clamped).coerceAtMost(10) // 4 rows at L1 → 10 from L7
        val baseDensity = 0.30 + 0.04 * (clamped - 1) // 0.30 .. 0.66
        val baseStudyMs = (6000L - 300L * (clamped - 1)).coerceAtLeast(3000L)
        return if (difficulty == BoutDifficulty.EASY) {
            PinballConfig(
                level = clamped,
                columns = (baseColumns - 1).coerceAtLeast(4),
                rows = (baseRows - 1).coerceAtLeast(3),
                pegDensity = (baseDensity - 0.05).coerceAtLeast(0.20),
                studyMs = baseStudyMs * 13 / 10,
            )
        } else {
            PinballConfig(
                level = clamped,
                columns = baseColumns,
                rows = baseRows,
                pegDensity = baseDensity,
                studyMs = baseStudyMs,
            )
        }
    }

    /**
     * Deterministic round for (level, seed, roundIndex). Boards are
     * redrawn until the ball deflects at least twice and exits away from
     * its entry column — a straight drop is not a memory test.
     */
    fun generate(
        level: Int,
        seed: Long,
        roundIndex: Int = 0,
        difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    ): PinballRound {
        val config = configForLevel(level, difficulty)
        val random = Random(seed * 31_557L + roundIndex * 131L + config.level)
        while (true) {
            val pegs = mutableListOf<PinballPeg>()
            for (row in 0 until config.rows) {
                for (col in 0 until config.columns) {
                    if (random.nextDouble() >= config.pegDensity) continue
                    // Edge pegs only point inward; an outward edge peg
                    // would be indistinguishable from an inward one after
                    // wall reflection, which reads as a bug to players.
                    val direction = when (col) {
                        0 -> 1
                        config.columns - 1 -> -1
                        else -> if (random.nextBoolean()) 1 else -1
                    }
                    pegs.add(PinballPeg(row, col, direction))
                }
            }
            val entry = random.nextInt(config.columns)
            val (path, deflections) = simulate(config, pegs, entry)
            val exit = path.last()
            if (deflections >= 2 && exit != entry) {
                return PinballRound(
                    config, pegs, entry, exit, path, deflections, seed, roundIndex,
                )
            }
        }
    }

    /**
     * Simulate a drop on an arbitrary board (also used to animate a
     * player's guessed path). Returns path columns (entry, then after
     * each row) and the deflection count.
     */
    fun simulate(
        config: PinballConfig,
        pegs: List<PinballPeg>,
        entryColumn: Int,
    ): Pair<List<Int>, Int> {
        val pegGrid = pegs.associateBy { it.row to it.col }
        var col = entryColumn
        var deflections = 0
        val path = mutableListOf(col)
        for (row in 0 until config.rows) {
            val peg = pegGrid[row to col]
            if (peg != null) {
                var next = col + peg.direction
                if (next !in 0 until config.columns) next = col - peg.direction
                if (next in 0 until config.columns && next != col) {
                    col = next
                    deflections++
                }
            }
            path.add(col)
        }
        return path to deflections
    }

    /** Points for guessing [guessedColumn] as the exit. */
    fun pointsFor(round: PinballRound, guessedColumn: Int): Int = when {
        guessedColumn == round.exitColumn -> BASE_POINTS
        kotlin.math.abs(guessedColumn - round.exitColumn) == 1 -> OFF_BY_ONE_POINTS
        else -> 0
    }
}

// ---------------------------------------------------------------------------
// Pinball ball-flow trace — pure path/timing logic for Watch→Call→Reveal.
// Scoring, bot rolls and difficulty math live in PinballEngine and are
// untouched by the redesign; this only describes how the ball is shown.
// ---------------------------------------------------------------------------

/**
 * One row of the drop: the ball arrives at ([row], [fromColumn]), meets
 * a peg with [pegDirection] (null = no peg / straight fall) and leaves
 * toward [toColumn] on the next row (or the exit slots after the last).
 */
data class PinballTraceStep(
    val row: Int,
    val fromColumn: Int,
    val toColumn: Int,
    val pegDirection: Int?,
) {
    val deflected: Boolean get() = fromColumn != toColumn
}

object PinballTrace {

    /** Watch/Reveal duration bounds: long enough to track every bounce. */
    const val MIN_DURATION_MS = 2_500L
    const val MAX_DURATION_MS = 4_000L

    /** Ball-flow duration for a board with [rows] peg rows (2.5–4 s). */
    fun durationMs(rows: Int): Long =
        (900L + rows.coerceAtLeast(1) * 320L).coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)

    /** Per-row steps of [round]'s drop, top to bottom. */
    fun steps(round: PinballRound): List<PinballTraceStep> =
        (0 until round.config.rows).map { row ->
            val from = round.pathColumns[row]
            PinballTraceStep(
                row = row,
                fromColumn = from,
                toColumn = round.pathColumns[row + 1],
                pegDirection = round.pegAt(row, from)?.direction,
            )
        }

    /**
     * Ball waypoints as (rowFloat, columnFloat): above the entry slot
     * (row −1), each peg row at the column the ball arrives in, then the
     * exit slots (row = rows) at [PinballRound.exitColumn]. Length is
     * rows + 2; consecutive waypoints are one animation segment.
     */
    fun waypoints(round: PinballRound): List<Pair<Float, Float>> {
        val points = mutableListOf(-1f to round.entryColumn.toFloat())
        for (row in 0 until round.config.rows) {
            points.add(row.toFloat() to round.pathColumns[row].toFloat())
        }
        points.add(round.config.rows.toFloat() to round.exitColumn.toFloat())
        return points
    }

    /**
     * Ball position (rowFloat, columnFloat) at [progress] 0..1 along
     * [waypoints]. Each segment is smoothstep-eased so the ball visibly
     * slows into every peg, bounces, then accelerates away — the bounce
     * reads at a glance instead of sliding at constant speed.
     */
    fun ballPosition(round: PinballRound, progress: Float): Pair<Float, Float> {
        val points = waypoints(round)
        val clamped = progress.coerceIn(0f, 1f)
        val scaled = clamped * (points.size - 1)
        val segment = scaled.toInt().coerceIn(0, points.size - 2)
        val local = (scaled - segment).coerceIn(0f, 1f)
        val eased = local * local * (3f - 2f * local)
        val (r0, c0) = points[segment]
        val (r1, c1) = points[segment + 1]
        return (r0 + (r1 - r0) * eased) to (c0 + (c1 - c0) * eased)
    }

    /** Trail waypoints up to [progress]: full segments plus the ball. */
    fun trailPoints(round: PinballRound, progress: Float): List<Pair<Float, Float>> {
        val points = waypoints(round)
        val clamped = progress.coerceIn(0f, 1f)
        val fullSegments = (clamped * (points.size - 1)).toInt()
            .coerceIn(0, points.size - 1)
        return points.take(fullSegments + 1) + ballPosition(round, clamped)
    }

    /**
     * Peg visibility during the Call beat. Practice and Easy arena keep
     * the pegs dimmed-visible as a learning scaffold (you just watched
     * the flow; the board is the memory aid). Standard/Hard arena hides
     * them so the call stays a recall test at the difficulty the bot
     * math was tuned for. The entry marker stays visible either way.
     */
    fun pegsVisibleInCall(difficulty: BoutDifficulty, practice: Boolean): Boolean =
        practice || difficulty == BoutDifficulty.EASY
}

// ---------------------------------------------------------------------------
// Flash Anzan — flashing-number mental addition (plan §4.2, unrated, 3 rounds)
// ---------------------------------------------------------------------------

/**
 * Anzan shape, player-configurable in drills (plan: digits/speed/negatives
 * are player settings). [intervalMs] is how long each number stays up.
 */
data class AnzanConfig(
    val count: Int,
    val digits: Int,
    val intervalMs: Long,
    val allowNegatives: Boolean = false,
) {
    init {
        require(count in 2..30) { "count must be 2..30" }
        require(digits in 1..4) { "digits must be 1..4" }
        require(intervalMs in 100..3000) { "intervalMs must be 100..3000" }
    }
}

/** One Anzan round: flash [numbers] in order, player types [sum]. */
data class AnzanRound(
    val config: AnzanConfig,
    val numbers: List<Int>,
    val roundIndex: Int,
) {
    val sum: Int get() = numbers.sum()
}

object AnzanEngine {

    /** Rounds per bout (recovered from the original; unrated). */
    const val ROUNDS = 3

    /** Base points for a correct round before digit/count scaling. */
    const val BASE_POINTS = 50

    const val MAX_LEVEL = 10

    /**
     * Bot all-or-nothing round-success probability from per-question
     * [accuracy] (row 16): summing a whole flash sequence is harder
     * than one question, so subtract 0.35 (tier 2: 0.84 → 0.49),
     * floored at 0.05.
     */
    fun botRoundProbability(accuracy: Double): Double =
        (accuracy - 0.35).coerceAtLeast(0.05)

    /**
     * Level presets: count 5→14, digits 1→3, interval
     * 1400 − 70·level ms (row 16: was 1050 − 70·level, so level 2
     * flashes at 1,260 ms instead of 910 ms). Bout [difficulty]: Easy
     * flashes two fewer numbers (floor 4), single digits, 1.25× slower;
     * Hard flashes two more numbers 0.85× faster.
     */
    fun configForLevel(
        level: Int,
        difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    ): AnzanConfig {
        val clamped = level.coerceIn(1, MAX_LEVEL)
        val baseCount = 4 + clamped
        val baseDigits = when {
            clamped <= 4 -> 1
            clamped <= 8 -> 2
            else -> 3
        }
        val baseIntervalMs = (1400L - 70L * clamped).coerceAtLeast(350L)
        return when (difficulty) {
            BoutDifficulty.EASY -> AnzanConfig(
                count = (baseCount - 2).coerceAtLeast(4),
                digits = 1,
                intervalMs = (baseIntervalMs * 5 / 4).coerceAtMost(3000L),
                allowNegatives = false,
            )
            BoutDifficulty.STANDARD -> AnzanConfig(
                count = baseCount,
                digits = baseDigits,
                intervalMs = baseIntervalMs,
                allowNegatives = clamped >= 7,
            )
            BoutDifficulty.HARD -> AnzanConfig(
                count = baseCount + 2,
                digits = baseDigits,
                intervalMs = (baseIntervalMs * 0.85).toLong().coerceAtLeast(350L),
                allowNegatives = clamped >= 7,
            )
        }
    }

    /** A full 3-round bout, deterministic per (level, seed, difficulty). */
    fun generateSession(
        level: Int,
        seed: Long,
        difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    ): List<AnzanRound> =
        generateSession(configForLevel(level, difficulty), seed)

    /** A full 3-round bout from an explicit drill [config]. */
    fun generateSession(config: AnzanConfig, seed: Long): List<AnzanRound> =
        (0 until ROUNDS).map { roundIndex -> generateRound(config, seed, roundIndex) }

    /**
     * One round, deterministic per (config, seed, roundIndex). Numbers
     * have exactly [AnzanConfig.digits] digits (never zero, never the
     * same twice in a row — a repeat reads as a rendering glitch when
     * flashing). With negatives enabled ~30% of terms are negative but
     * the running total never drops to/below zero, so the answer is
     * always a positive number the player can sanity-check.
     */
    fun generateRound(config: AnzanConfig, seed: Long, roundIndex: Int = 0): AnzanRound {
        val random = Random(seed * 7_919L + roundIndex * 17L + config.count * 131L + config.digits)
        val low = pow10(config.digits - 1)
        val high = pow10(config.digits) - 1
        val numbers = mutableListOf<Int>()
        var running = 0
        while (numbers.size < config.count) {
            var magnitude = random.nextInt(low, high + 1)
            if (numbers.isNotEmpty() && magnitude == kotlin.math.abs(numbers.last())) {
                magnitude = if (magnitude < high) magnitude + 1 else magnitude - 1
            }
            val negative = config.allowNegatives &&
                numbers.isNotEmpty() &&
                random.nextDouble() < 0.30 &&
                running - magnitude > 0
            val value = if (negative) -magnitude else magnitude
            numbers.add(value)
            running += value
        }
        return AnzanRound(config, numbers, roundIndex)
    }

    /**
     * Points for one round: correct pays base scaled by digits and count
     * (`50 × digits + 5 × (count − 5)`, floored at the base), wrong pays 0.
     * Unrated — points feed personal bests only.
     */
    fun pointsFor(round: AnzanRound, correct: Boolean): Int {
        if (!correct) return 0
        return (BASE_POINTS * round.config.digits + 5 * (round.config.count - 5))
            .coerceAtLeast(BASE_POINTS)
    }

    private fun pow10(exponent: Int): Int {
        var result = 1
        repeat(exponent) { result *= 10 }
        return result
    }
}
