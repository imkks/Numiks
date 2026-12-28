package com.imkks.pidangal.games.seedhi

import com.imkks.pidangal.domain.Economy
import java.time.LocalDate

/**
 * Pi Seedhi ladder definitions + economy state machine (plan §4.4, §4.8).
 *
 * Shape of the ladder (authored, transparent):
 * - A **club** is [LEVELS_PER_CLUB] levels; completing a club pays
 *   [Economy.SEEDHI_CLUB_COMPLETE_PIES] Pies once (idempotency key in the
 *   result, ledger insert-ignore does the rest).
 * - A **level** is [puzzlesPerLevel] puzzles of one type (3 in Clubs 1–2,
 *   4 in Clubs 3–4, 5 from Club 5 — difficulty report row 11); the type
 *   rotates Flip Match → Sudoku Mini → Tango → Zip → Queens by level
 *   (row 12: familiar/gentle first, one new mechanic per level), so every
 *   club contains each type exactly twice, opens with Flip Match and ends
 *   with a Queens finale.
 * - Grid size and difficulty scale with the club and cap at club 5
 *   (Queens 4×4 in Club 1's first half → 8×8, Tango 4×4 through Club 2,
 *   6×6 from Club 3, 8×8 from Club 4 — rows 13–14 stagger the jumps so no
 *   club boundary doubles two board types at once); past the cap the
 *   ladder is endless at max difficulty with fresh deterministic seeds.
 * - Every solve pays [Economy.SEEDHI_SOLVE_XP] × combo multiplier. Combo is
 *   the count of consecutive solves; the multiplier steps ×1 → ×2 at a
 *   3-streak and ×3 at a 5-streak (one perfect level). Combo does not carry
 *   across days (plan: idle-reset next day) and a skip resets it.
 * - Hints: first [freeHintsPerPuzzle] hints on a puzzle are free (2 in
 *   Club 1, 1 after — row 20), then [Economy.SEEDHI_HINT_COST_PIES] Pies
 *   each. Skips: [FREE_SKIPS_PER_DAY]
 *   free per day, then [Economy.EXTRA_SKIP_COST_PIES] Pies each.
 *
 * This file is a pure state machine: it never touches the DB or the ledger.
 * Callers persist [SeedhiState] (it mirrors `SeedhiProgress` plus
 * [SeedhiState.hintsUsed] / [SeedhiState.lastSolveDate], which the entity
 * does not carry yet) and credit/spend Pies/XP using the amounts and
 * idempotency keys returned in the result objects. A spend the balance
 * cannot cover is rejected with the state unchanged — the caller shows the
 * insufficient-Pies sheet; nothing here can drive a balance negative.
 */

/** Puzzle types. Declaration order is seed-salt only; rotation is [SeedhiLadder.ROTATION]. */
enum class SeedhiPuzzleType(val displayName: String) {
    QUEENS("Queens"),
    TANGO("Tango"),
    ZIP("Zip"),
    SUDOKU_MINI("Sudoku Mini"),
    FLIP_MATCH("Flip Match"),
}

/**
 * One ladder level. [gridSize] is the headline board dimension (Queens/
 * Tango/Zip/Sudoku-mini are square; for Flip Match it is the column count
 * and [rows] × [cols] gives the card grid). [difficulty] is 1..5.
 * [seed] is the level's base seed; per-puzzle seeds come from
 * [SeedhiLadder.puzzleSeed].
 */
data class SeedhiLevelDef(
    val level: Int,
    val club: Int,
    val levelInClub: Int,
    val type: SeedhiPuzzleType,
    val gridSize: Int,
    val rows: Int,
    val cols: Int,
    val difficulty: Int,
    val seed: Long,
    /** Puzzles in this level ([SeedhiLadder.puzzlesPerLevel] for its club). */
    val puzzles: Int = SeedhiLadder.puzzlesPerLevel(club),
) {
    /** True for level 10, 20, … — finishing it completes the club. */
    val isClubFinale: Boolean get() = levelInClub == SeedhiLadder.LEVELS_PER_CLUB

    /** True for levels 6..10 inside a club — slightly tighter than levels 1..5. */
    val isSecondHalf: Boolean get() = levelInClub > SeedhiLadder.LEVELS_PER_CLUB / 2

    /** Card pairs for Flip Match levels; 0 for other types. */
    val pairs: Int get() = if (type == SeedhiPuzzleType.FLIP_MATCH) rows * cols / 2 else 0

    /** Board size for Sudoku Mini (4×4 through Club 2's first half, then 6×6). */
    fun sudokuSize(): com.imkks.pidangal.games.puzzle.SudokuSize =
        if (gridSize <= 4) com.imkks.pidangal.games.puzzle.SudokuSize.FOUR
        else com.imkks.pidangal.games.puzzle.SudokuSize.SIX

    /** Sudoku Mini clue difficulty scaling across clubs 1..5 and club halves. */
    fun sudokuDifficulty(): com.imkks.pidangal.games.puzzle.SudokuDifficulty = when {
        club == 1 -> if (isSecondHalf) com.imkks.pidangal.games.puzzle.SudokuDifficulty.MEDIUM
            else com.imkks.pidangal.games.puzzle.SudokuDifficulty.EASY
        // Row 14 stagger: Club 2 first half stays 4x4 but Hard givens;
        // the 6x6 board arrives in the second half at Easy.
        club == 2 -> if (isSecondHalf) com.imkks.pidangal.games.puzzle.SudokuDifficulty.EASY
            else com.imkks.pidangal.games.puzzle.SudokuDifficulty.HARD
        club == 3 -> if (isSecondHalf) com.imkks.pidangal.games.puzzle.SudokuDifficulty.HARD
            else com.imkks.pidangal.games.puzzle.SudokuDifficulty.MEDIUM
        club == 4 -> com.imkks.pidangal.games.puzzle.SudokuDifficulty.HARD
        else -> com.imkks.pidangal.games.puzzle.SudokuDifficulty.EXPERT
    }

    /** Reveal duration for mismatched Flip Match cards (tighter on higher clubs). */
    fun flipMismatchDelayMs(): Long =
        (900L - (difficulty - 1) * 90L - if (isSecondHalf) 50L else 0L).coerceAtLeast(450L)
}

/**
 * Persistable ladder state. [level] ≥ 1, [puzzleIdx] in
 * 0 until [SeedhiLadder.puzzlesPerLevel] of the level's club (legacy states
 * past the new, shorter count complete the level on the next solve/skip),
 * [combo] = consecutive solves in
 * the current run, [hintsUsed] = hints taken on the current puzzle,
 * [skipsDate]/[skipsUsed] = free-skip counter for that local date
 * (`yyyy-MM-dd`, "" before the first skip), [lastSolveDate] = local date of
 * the last solve (`yyyy-MM-dd`, "" if none) for the daily combo reset.
 */
data class SeedhiState(
    val level: Int = 1,
    val puzzleIdx: Int = 0,
    val combo: Int = 0,
    val hintsUsed: Int = 0,
    val skipsDate: String = "",
    val skipsUsed: Int = 0,
    val lastSolveDate: String = "",
)

/** Outcome of [SeedhiLadder.onSolve]; [state] is the next state to persist. */
data class SeedhiSolveResult(
    val state: SeedhiState,
    val xpAwarded: Int,
    val comboAfter: Int,
    val comboMultiplier: Int,
    val levelCompleted: Boolean,
    val clubCompleted: Boolean,
    val piesAwarded: Int,
    /** Ledger idempotency key for the XP award (unique per puzzle). */
    val xpKey: String,
    /** Ledger idempotency key for the club Pies, null unless [clubCompleted]. */
    val piesKey: String?,
)

/**
 * Outcome of [SeedhiLadder.onSkip]. When [accepted] is false the balance
 * could not cover a paid skip and [state] equals the input state.
 * [previousState] is kept so the UI can offer undo (plan: skips are
 * undoable) by restoring it and refunding [piesSpent] if it was > 0.
 */
data class SeedhiSkipResult(
    val accepted: Boolean,
    val state: SeedhiState,
    val previousState: SeedhiState,
    val freeSkip: Boolean,
    val piesSpent: Int,
    val freeSkipsRemainingToday: Int,
    val levelCompleted: Boolean,
    val clubCompleted: Boolean,
    val piesAwarded: Int,
    val piesKey: String?,
)

/** Outcome of [SeedhiLadder.onHint]; rejected hints leave the state unchanged. */
data class SeedhiHintResult(
    val accepted: Boolean,
    val state: SeedhiState,
    val freeHint: Boolean,
    val piesSpent: Int,
)

/**
 * Once-only gate for one ladder play session: the first solve/skip
 * handles, repeats (double-tap, board re-firing onSolved while it
 * unmounts) are ignored. Without this a double Skip spends Pies twice
 * (its ledger key carries a timestamp) and a double solve bumps the
 * daily quest twice (quest progress is not idempotency-keyed).
 * [begin] starts a fresh session for the next puzzle played.
 */
class SeedhiPlaySessionGate {
    private var session = 0
    private var handledSession = -1

    fun begin() {
        session++
    }

    /** True once the current session's solve/skip has handled. */
    fun isHandled(): Boolean = handledSession == session

    /** True exactly once per [begin] session. */
    fun tryHandle(): Boolean {
        if (handledSession == session) return false
        handledSession = session
        return true
    }
}

object SeedhiLadder {

    const val LEVELS_PER_CLUB = 10

    /** Legacy maximum puzzles per level (Club 5+); prefer [puzzlesPerLevel]. */
    const val PUZZLES_PER_LEVEL = 5
    const val FREE_SKIPS_PER_DAY = 5

    /** Free hints per puzzle outside Club 1; Club 1 gets one extra (row 20). */
    const val FREE_HINTS_PER_PUZZLE = 1
    const val FREE_HINTS_CLUB_1 = 2

    /** Gentle-first rotation (row 12): familiar types before new mechanics. */
    val ROTATION: List<SeedhiPuzzleType> = listOf(
        SeedhiPuzzleType.FLIP_MATCH,
        SeedhiPuzzleType.SUDOKU_MINI,
        SeedhiPuzzleType.TANGO,
        SeedhiPuzzleType.ZIP,
        SeedhiPuzzleType.QUEENS,
    )

    /** Puzzles per level by club (row 11): Club 1 = 30 puzzles, not 50. */
    fun puzzlesPerLevel(club: Int): Int = when {
        club <= 2 -> 3
        club <= 4 -> 4
        else -> 5
    }

    /** Free hints on one puzzle in [club] (row 20). */
    fun freeHintsPerPuzzle(club: Int): Int =
        if (club <= 1) FREE_HINTS_CLUB_1 else FREE_HINTS_PER_PUZZLE

    /** Combo streak at which the XP multiplier steps to ×2 / ×3. */
    const val COMBO_X2_STREAK = 3
    const val COMBO_X3_STREAK = 5
    const val MAX_COMBO_MULTIPLIER = 3

    // ---- Level definitions ------------------------------------------------

    /** Club containing [level] (levels 1–10 → club 1, 11–20 → club 2, …). */
    fun clubForLevel(level: Int): Int = (level.coerceAtLeast(1) - 1) / LEVELS_PER_CLUB + 1

    /** Position of [level] inside its club, 1..[LEVELS_PER_CLUB]. */
    fun levelInClub(level: Int): Int = (level.coerceAtLeast(1) - 1) % LEVELS_PER_CLUB + 1

    /** Puzzle type for [level]: [ROTATION], level 1 = Flip Match. */
    fun typeForLevel(level: Int): SeedhiPuzzleType =
        ROTATION[(level.coerceAtLeast(1) - 1) % ROTATION.size]

    /** Difficulty band 1..5 for [level]; rises one band per club, then caps. */
    fun difficultyForLevel(level: Int): Int = clubForLevel(level).coerceAtMost(5)

    /** Full definition of [level] (level < 1 clamps to level 1). */
    fun levelDef(level: Int): SeedhiLevelDef {
        val lvl = level.coerceAtLeast(1)
        val club = clubForLevel(lvl)
        val type = typeForLevel(lvl)
        val secondHalf = levelInClub(lvl) > LEVELS_PER_CLUB / 2
        // Board dimensions per type, scaling with club and capping.
        // Flip Match grids always have an even cell count (whole pairs).
        val (rows, cols) = when (type) {
            SeedhiPuzzleType.QUEENS -> {
                // Row 13: 4x4 teaches in Club 1's first half, 5x5 after.
                val n = if (club == 1 && !secondHalf) 4 else (4 + club).coerceAtMost(8)
                n to n
            }
            SeedhiPuzzleType.TANGO -> {
                // Row 14: 6x6 delayed to Club 3; Club 2 stays 4x4, sparser.
                val n = when (club) {
                    1, 2 -> 4
                    3 -> 6
                    else -> 8
                }
                n to n
            }
            SeedhiPuzzleType.ZIP -> {
                val n = if (club == 1 && !secondHalf) 4 else (4 + club).coerceAtMost(8)
                n to n
            }
            SeedhiPuzzleType.SUDOKU_MINI -> {
                // Row 14: 4x4 through Club 2's first half, 6x6 from its second.
                val n = if (club == 1 || (club == 2 && !secondHalf)) 4 else 6
                n to n
            }
            SeedhiPuzzleType.FLIP_MATCH -> when (club) {
                1 -> 3 to 4 // 6 pairs
                2 -> 4 to 4 // 8 pairs
                3 -> 4 to 5 // 10 pairs
                else -> 4 to 6 // 12 pairs
            }
        }
        return SeedhiLevelDef(
            level = lvl,
            club = club,
            levelInClub = levelInClub(lvl),
            type = type,
            gridSize = cols,
            rows = rows,
            cols = cols,
            difficulty = difficultyForLevel(lvl),
            seed = seedForLevel(lvl),
        )
    }

    /** Definitions for a window of levels, e.g. for the journey-map UI. */
    fun levelDefs(fromLevel: Int, count: Int): List<SeedhiLevelDef> =
        (0 until count.coerceAtLeast(0)).map { levelDef(fromLevel.coerceAtLeast(1) + it) }

    /**
     * Deterministic base seed for [level] (splitmix64 of the level number,
     * salted per puzzle type so types never share a stream).
     */
    fun seedForLevel(level: Int): Long {
        val lvl = level.coerceAtLeast(1)
        return splitMix64(lvl.toLong() * GOLDEN + typeForLevel(lvl).ordinal.toLong() * TYPE_SALT)
    }

    /** Deterministic seed for one puzzle of a level; feed it to the engine. */
    fun puzzleSeed(level: Int, puzzleIdx: Int): Long =
        splitMix64(seedForLevel(level) + puzzleIdx.coerceAtLeast(0).toLong() * PUZZLE_SALT)

    /** Definition of the level [state] is currently on. */
    fun currentDef(state: SeedhiState): SeedhiLevelDef = levelDef(state.level)

    /** Seed of the puzzle [state] is currently on. */
    fun currentPuzzleSeed(state: SeedhiState): Long = puzzleSeed(state.level, state.puzzleIdx)

    // ---- Combo ------------------------------------------------------------

    /**
     * XP multiplier for a solve that extends the streak to [comboStreak]
     * (including that solve): streak 1–2 → ×1, 3–4 → ×2, 5+ → ×3.
     */
    fun comboMultiplier(comboStreak: Int): Int = when {
        comboStreak >= COMBO_X3_STREAK -> MAX_COMBO_MULTIPLIER
        comboStreak >= COMBO_X2_STREAK -> 2
        else -> 1
    }

    /**
     * Combo that is actually live on [today]: a combo built on an earlier
     * day has idled out (plan §4.4), so it reads as 0 until the next solve.
     */
    fun effectiveCombo(state: SeedhiState, today: LocalDate): Int =
        if (state.lastSolveDate == today.toString()) state.combo.coerceAtLeast(0) else 0

    /** Free skips left on [today] (counter resets when the date rolls over). */
    fun freeSkipsRemaining(state: SeedhiState, today: LocalDate): Int {
        val used = if (state.skipsDate == today.toString()) state.skipsUsed else 0
        return (FREE_SKIPS_PER_DAY - used).coerceAtLeast(0)
    }

    /** Pies the next hint on the current puzzle would cost (0 = free hint). */
    fun nextHintCost(state: SeedhiState): Int =
        if (state.hintsUsed < freeHintsPerPuzzle(clubForLevel(state.level))) 0
        else Economy.SEEDHI_HINT_COST_PIES

    /** Pies a skip right now would cost (0 while free skips remain today). */
    fun nextSkipCost(state: SeedhiState, today: LocalDate): Int =
        if (freeSkipsRemaining(state, today) > 0) 0 else Economy.EXTRA_SKIP_COST_PIES

    // ---- Transitions ------------------------------------------------------

    /**
     * Record a solve of the current puzzle on [today]: combo grows (from 0
     * if the last solve was on an earlier day), XP = 15 × multiplier, and
     * the ladder advances one puzzle — rolling into the next level after
     * [puzzlesPerLevel] puzzles and paying club Pies when a club finale
     * level is finished. Hints reset for the new puzzle.
     */
    fun onSolve(state: SeedhiState, today: LocalDate): SeedhiSolveResult {
        val comboAfter = effectiveCombo(state, today) + 1
        val multiplier = comboMultiplier(comboAfter)
        val advanced = advance(state)
        val clubCompleted = advanced.levelCompleted && levelDef(state.level).isClubFinale
        return SeedhiSolveResult(
            state = advanced.state.copy(combo = comboAfter, lastSolveDate = today.toString()),
            xpAwarded = Economy.SEEDHI_SOLVE_XP * multiplier,
            comboAfter = comboAfter,
            comboMultiplier = multiplier,
            levelCompleted = advanced.levelCompleted,
            clubCompleted = clubCompleted,
            piesAwarded = if (clubCompleted) Economy.SEEDHI_CLUB_COMPLETE_PIES else 0,
            xpKey = xpKey(state.level, state.puzzleIdx),
            piesKey = if (clubCompleted) clubKey(clubForLevel(state.level)) else null,
        )
    }

    /**
     * Skip the current puzzle. Free while today's free skips last, then
     * [Economy.EXTRA_SKIP_COST_PIES] Pies; rejected (state unchanged) when
     * [piesBalance] cannot cover a paid skip. A skip advances the ladder
     * exactly like a solve but pays no XP and resets the combo. Club Pies
     * still pay when the skip finishes a club — the skip was already paid
     * for in allowance/Pies, and stranding the club reward forever would
     * punish using a sanctioned feature (the idempotency key prevents any
     * double-pay).
     */
    fun onSkip(state: SeedhiState, today: LocalDate, piesBalance: Int): SeedhiSkipResult {
        val freeRemainingBefore = freeSkipsRemaining(state, today)
        val free = freeRemainingBefore > 0
        val cost = if (free) 0 else Economy.EXTRA_SKIP_COST_PIES
        if (piesBalance < cost) {
            return SeedhiSkipResult(
                accepted = false,
                state = state,
                previousState = state,
                freeSkip = false,
                piesSpent = 0,
                freeSkipsRemainingToday = freeRemainingBefore,
                levelCompleted = false,
                clubCompleted = false,
                piesAwarded = 0,
                piesKey = null,
            )
        }
        val usedToday = if (state.skipsDate == today.toString()) state.skipsUsed else 0
        val advanced = advance(state)
        val clubCompleted = advanced.levelCompleted && levelDef(state.level).isClubFinale
        val next = advanced.state.copy(
            combo = 0,
            skipsDate = today.toString(),
            skipsUsed = usedToday + 1,
        )
        return SeedhiSkipResult(
            accepted = true,
            state = next,
            previousState = state,
            freeSkip = free,
            piesSpent = cost,
            freeSkipsRemainingToday = freeSkipsRemaining(next, today),
            levelCompleted = advanced.levelCompleted,
            clubCompleted = clubCompleted,
            piesAwarded = if (clubCompleted) Economy.SEEDHI_CLUB_COMPLETE_PIES else 0,
            piesKey = if (clubCompleted) clubKey(clubForLevel(state.level)) else null,
        )
    }

    /**
     * Take a hint on the current puzzle: first [freeHintsPerPuzzle] free, then
     * [Economy.SEEDHI_HINT_COST_PIES] Pies; rejected (state unchanged) when
     * [piesBalance] cannot cover it. What the hint *shows* is the puzzle
     * engine's business (each engine exposes its solution for hint cells).
     */
    fun onHint(state: SeedhiState, piesBalance: Int): SeedhiHintResult {
        val cost = nextHintCost(state)
        if (piesBalance < cost) {
            return SeedhiHintResult(
                accepted = false,
                state = state,
                freeHint = false,
                piesSpent = 0,
            )
        }
        return SeedhiHintResult(
            accepted = true,
            state = state.copy(hintsUsed = state.hintsUsed + 1),
            freeHint = cost == 0,
            piesSpent = cost,
        )
    }

    // ---- Ledger keys ------------------------------------------------------

    /** XP award key for one puzzle; unique per (level, puzzle) forever. */
    fun xpKey(level: Int, puzzleIdx: Int): String = "seedhi:xp:$level:$puzzleIdx"

    /** Club-complete Pies key; once per club, ever. */
    fun clubKey(club: Int): String = "seedhi:club:$club:complete"

    // ---- Internals --------------------------------------------------------

    private class Advanced(val state: SeedhiState, val levelCompleted: Boolean)

    /**
     * Move one puzzle forward, rolling into the next level; hints reset.
     * A legacy [SeedhiState.puzzleIdx] at/past the club's (now shorter)
     * puzzle count completes the level on this step — existing progress is
     * never rewound or stranded.
     */
    private fun advance(state: SeedhiState): Advanced {
        val level = state.level.coerceAtLeast(1)
        val perLevel = puzzlesPerLevel(clubForLevel(level))
        val idx = state.puzzleIdx.coerceAtLeast(0)
        return if (idx + 1 >= perLevel) {
            Advanced(
                state = state.copy(level = level + 1, puzzleIdx = 0, hintsUsed = 0),
                levelCompleted = true,
            )
        } else {
            Advanced(
                state = state.copy(level = level, puzzleIdx = idx + 1, hintsUsed = 0),
                levelCompleted = false,
            )
        }
    }

    private const val GOLDEN: Long = -7046029254386353131L // 0x9E3779B97F4A7C15
    private const val TYPE_SALT: Long = 0x2545F4914F6CDD1DL
    private const val PUZZLE_SALT: Long = -4658895280553007687L // 0xBF58476D1CE4E5B9

    /** splitmix64 finalizer — deterministic, well-distributed seeds. */
    private fun splitMix64(x0: Long): Long {
        var x = x0 + GOLDEN
        x = (x xor (x ushr 30)) * -4658895280553007687L
        x = (x xor (x ushr 27)) * -7723592293110705685L
        return x xor (x ushr 31)
    }
}
