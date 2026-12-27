package com.imkks.pidangal.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entities for Pi Dangal (plan §3.3).
 *
 * Honest-data rule: no entity is seeded with fake progress. The only seeded
 * rows are starting states (rating 1000 before placement (900/1200 via onboarding skill), Seedhi level 1,
 * 0 shields) created by [PiRepository.ensureSeeded]. [Profile] stays absent
 * (null) until onboarding completes.
 *
 * All timestamps are epoch milliseconds. All dates are local `yyyy-MM-dd`
 * strings (see [DateKeys]).
 */

/** Rating scopes stored in [RatingState.scope]. Per-game scopes use the game type id. */
object RatingScopes {
    const val OVERALL = "OVERALL"
    const val MATH = "MATH"
    const val MEMORY = "MEMORY"
    const val PUZZLE = "PUZZLE"
    const val STRATEGY = "STRATEGY"

    val CATEGORIES: List<String> = listOf(MATH, PUZZLE, MEMORY, STRATEGY)

    /** Category rating scope for an Arena [gameType]. */
    fun forGame(gameType: String): String = when (gameType) {
        "sprint", "ability", "timebank", "fastest" -> MATH
        "sudoku", "kenken", "crossmath", "math_maze" -> PUZZLE
        "mindsnap", "pinball_recall", "flash_anzan" -> MEMORY
        "hex" -> STRATEGY
        else -> OVERALL
    }

    fun label(scope: String): String = when (scope) {
        MATH -> "Math"
        PUZZLE -> "Puzzle"
        MEMORY -> "Memory"
        STRATEGY -> "Strategy"
        else -> "Overall"
    }
}

/** Values stored in [GameSession.result]. */
object SessionResults {
    const val WIN = "WIN"
    const val LOSS = "LOSS"
    const val DRAW = "DRAW"
    const val RESIGN = "RESIGN"
}

/** Single-row local profile. Absent until onboarding completes. */
@Entity(tableName = "profile")
data class Profile(
    @PrimaryKey val id: Int = 1,
    val name: String,
    /** Onboarding goal id, e.g. "speed", "focus", "exam" (authored in UI copy). */
    val goal: String,
    val dailyGoalMin: Int,
    val createdAt: Long,
)

/**
 * One rating per [scope] (OVERALL / category / per-game).
 * Seeded for OVERALL at 1000 (or onboarding-skill seed) with [placementDone] = false; placement games
 * move it from there. Bands are derived in domain, never stored.
 */
@Entity(tableName = "rating_state")
data class RatingState(
    @PrimaryKey val scope: String,
    val value: Int,
    val gamesPlayed: Int,
    val placementDone: Boolean,
    /** Placement bouts completed so far (0..5). */
    val placementGames: Int,
)

/**
 * One finished bout. [id] is a client-generated UUID; inserting the same id
 * twice is ignored, which makes session recording idempotent end-to-end.
 * [seed] is stored so any bout can be replayed/debugged deterministically.
 */
@Entity(
    tableName = "game_session",
    indices = [Index("startedAt"), Index("gameType")],
)
data class GameSession(
    @PrimaryKey val id: String,
    /** Game type id, e.g. "sprint" (owned by games lane). */
    val gameType: String,
    /** Mode id, e.g. "bot_duel", "placement", "solo". */
    val mode: String,
    /** Dangal Bot tier 1..8, null for solo/clock modes. */
    val botTier: Int?,
    val startedAt: Long,
    val endedAt: Long,
    val score: Int,
    val botScore: Int,
    /** One of [SessionResults]. */
    val result: String,
    val ratingBefore: Int,
    val ratingAfter: Int,
    val seed: Long,
    val correctCount: Int,
    val totalCount: Int,
)

/** One answered (or timed-out) question inside a [GameSession]. Powers analysis/Insights. */
@Entity(
    tableName = "answer_row",
    foreignKeys = [
        ForeignKey(
            entity = GameSession::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sessionId")],
)
data class AnswerRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    /** 0-based position within the session. */
    val idx: Int,
    /** Question preset/family id, e.g. "ADDSUB", "MULT" (owned by games lane). */
    val preset: String,
    val questionText: String,
    val correctAnswer: String,
    /** Null when the player gave no answer (timeout / bout ended). */
    val givenAnswer: String?,
    val correct: Boolean,
    /** Milliseconds from question shown to answer submitted. */
    val ms: Long,
    val points: Int,
)

/**
 * One local calendar day of streak state. A day counts toward the streak when
 * [qualified] is true, or when a shield covered it ([shieldUsed] true,
 * [qualified] false). Streak math itself lives in domain.
 */
@Entity(tableName = "streak_day")
data class StreakDay(
    /** Local date, `yyyy-MM-dd`. */
    @PrimaryKey val date: String,
    val qualified: Boolean,
    val shieldUsed: Boolean,
)

/** Daily quest progress. Claim is idempotent: [claimed] flips 0 -> 1 exactly once. */
@Entity(
    tableName = "quest_progress",
    primaryKeys = ["questId", "date"],
    indices = [Index("date")],
)
data class QuestProgress(
    val questId: String,
    /** Local date, `yyyy-MM-dd`. */
    val date: String,
    val progress: Int,
    val target: Int,
    val claimed: Boolean,
)

/**
 * Append-only Pies ledger. Balance is always SUM(delta); never update a
 * balance column directly. [idempotencyKey] is UNIQUE and inserts use
 * IGNORE, so re-crediting the same award is a no-op (returns -1 row id).
 * Key shape: `session:<uuid>:win`, `quest:2026-12-25:win2`, `questbonus:2026-12-25`.
 */
@Entity(
    tableName = "pies_ledger",
    indices = [Index(value = ["idempotencyKey"], unique = true)],
)
data class PiesLedger(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val idempotencyKey: String,
    /** Signed: positive = earn, negative = spend. */
    val delta: Int,
    /** Reason id, e.g. "win", "quest", "hint", "shield_buy" (owned by domain). */
    val reason: String,
    /** Optional reference: session UUID, quest id, badge id, ... */
    val refId: String?,
    val createdAt: Long,
)

/** Append-only XP ledger, same shape/idempotency contract as [PiesLedger]. Level is derived. */
@Entity(
    tableName = "xp_ledger",
    indices = [Index(value = ["idempotencyKey"], unique = true)],
)
data class XpLedger(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val idempotencyKey: String,
    val delta: Int,
    val reason: String,
    val refId: String?,
    val createdAt: Long,
)

/** Earned badge. Insert-ignore makes awarding the same badge twice a no-op. */
@Entity(tableName = "badge")
data class Badge(
    @PrimaryKey val badgeId: String,
    val earnedAt: Long,
)

/** Best value per (gameType, metric), e.g. ("sprint", "score"). */
@Entity(
    tableName = "personal_best",
    primaryKeys = ["gameType", "metric"],
)
data class PersonalBest(
    val gameType: String,
    val metric: String,
    val value: Int,
    /** Session that set the best, if any. */
    val sessionId: String?,
)

/**
 * Pi Seedhi ladder state (schema-ready; ladder gameplay lands in a later
 * batch). Seeded at level 1, puzzle 0, combo 0, no skips used.
 */
@Entity(tableName = "seedhi_progress")
data class SeedhiProgress(
    @PrimaryKey val id: Int = 1,
    val level: Int,
    val puzzleIdx: Int,
    val combo: Int,
    /** Local date the skip counter belongs to (`yyyy-MM-dd`, "" before first skip). */
    val skipsDate: String,
    val skipsUsed: Int,
    val hintsUsed: Int = 0,
    val lastSolveDate: String = "",
)

/**
 * Streak shield inventory. Earn 1 per 7-day streak milestone, hold max 2
 * (see [PiRepository.MAX_SHIELDS]). Starts at 0 — shields are earned, not gifted.
 */
@Entity(tableName = "shield_state")
data class ShieldState(
    @PrimaryKey val id: Int = 1,
    val count: Int,
    /**
     * Streak length (7, 14, 21, ...) at which the last shield was earned;
     * 0 = none earned in the current streak run. Domain resets this to 0 via
     * [PiRepository.onStreakBroken] when a streak breaks, so the next run can
     * earn again at day 7.
     */
    val lastEarnedStreakDay: Int,
)
