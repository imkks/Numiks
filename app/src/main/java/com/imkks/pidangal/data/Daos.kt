package com.imkks.pidangal.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * DAOs for Pi Dangal. Conventions:
 * - `observe*` returns a [Flow] for UI; plain `get*` is a one-shot suspend read.
 * - `insertIgnore` returns the new row id, or -1 when the row already existed
 *   (duplicate PK / unique idempotency key). Callers use -1 to detect
 *   "already credited" and skip double awards.
 */

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profile WHERE id = 1")
    fun observe(): Flow<Profile?>

    @Query("SELECT * FROM profile WHERE id = 1")
    suspend fun get(): Profile?

    @Upsert
    suspend fun upsert(profile: Profile)
}

@Dao
interface RatingDao {
    @Query("SELECT * FROM rating_state WHERE scope = :scope")
    fun observe(scope: String): Flow<RatingState?>

    @Query("SELECT * FROM rating_state ORDER BY scope")
    fun observeAll(): Flow<List<RatingState>>

    @Query("SELECT * FROM rating_state WHERE scope = :scope")
    suspend fun get(scope: String): RatingState?

    @Query("SELECT * FROM rating_state ORDER BY scope")
    suspend fun getAll(): List<RatingState>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(state: RatingState): Long

    @Upsert
    suspend fun upsert(state: RatingState)
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM game_session ORDER BY endedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<GameSession>>

    @Query("SELECT * FROM game_session WHERE gameType = :gameType ORDER BY endedAt DESC LIMIT :limit")
    fun observeRecentByGame(gameType: String, limit: Int): Flow<List<GameSession>>

    @Query("SELECT * FROM game_session WHERE id = :id")
    suspend fun get(id: String): GameSession?

    @Query("SELECT EXISTS(SELECT 1 FROM game_session WHERE id = :id)")
    suspend fun exists(id: String): Boolean

    @Query("SELECT COUNT(*) FROM game_session")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM game_session")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM game_session WHERE result = 'WIN'")
    fun observeTotalWins(): Flow<Int>

    @Query("SELECT COALESCE(SUM(correctCount), 0) FROM game_session")
    fun observeTotalCorrect(): Flow<Int>

    @Query("SELECT COALESCE(SUM(totalCount), 0) FROM game_session")
    fun observeTotalAttempted(): Flow<Int>

    @Query("SELECT COUNT(*) FROM game_session WHERE mode = 'placement' AND result = 'WIN'")
    fun observePlacementWins(): Flow<Int>

    @Query("SELECT COUNT(*) FROM game_session WHERE gameType = :gameType")
    fun observeCountByGame(gameType: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM game_session WHERE gameType = :gameType AND result = 'WIN'")
    fun observeWinsByGame(gameType: String): Flow<Int>

    @Query("SELECT MAX(correctCount) FROM game_session WHERE gameType = :gameType")
    fun observeBestCorrect(gameType: String): Flow<Int?>

    /** Wins with endedAt in [fromMs, untilMs). Pass start-of-day bounds for "wins today". */
    @Query(
        "SELECT COUNT(*) FROM game_session " +
            "WHERE result = 'WIN' AND endedAt >= :fromMs AND endedAt < :untilMs",
    )
    fun observeWinsBetween(fromMs: Long, untilMs: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM game_session WHERE endedAt >= :fromMs AND endedAt < :untilMs")
    fun observeCountBetween(fromMs: Long, untilMs: Long): Flow<Int>

    @Query("SELECT MAX(score) FROM game_session WHERE gameType = :gameType")
    fun observeBestScore(gameType: String): Flow<Int?>

    /** Returns -1 if a session with this UUID was already recorded. */
    @Query("SELECT * FROM game_session ORDER BY endedAt")
    suspend fun getAll(): List<GameSession>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(session: GameSession): Long
}

@Dao
interface AnswerDao {
    @Query("SELECT * FROM answer_row WHERE sessionId = :sessionId ORDER BY idx")
    fun observeBySession(sessionId: String): Flow<List<AnswerRow>>

    @Query("SELECT * FROM answer_row WHERE sessionId = :sessionId ORDER BY idx")
    suspend fun getBySession(sessionId: String): List<AnswerRow>

    @Query("SELECT * FROM answer_row ORDER BY id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<AnswerRow>>

    @Query("SELECT * FROM answer_row ORDER BY sessionId, idx")
    suspend fun getAll(): List<AnswerRow>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnoreAll(answers: List<AnswerRow>)

    @Insert
    suspend fun insertAll(answers: List<AnswerRow>)
}

@Dao
interface StreakDao {
    @Query("SELECT * FROM streak_day ORDER BY date DESC")
    fun observeAll(): Flow<List<StreakDay>>

    @Query("SELECT * FROM streak_day WHERE date = :date")
    fun observe(date: String): Flow<StreakDay?>

    @Query("SELECT * FROM streak_day WHERE date = :date")
    suspend fun get(date: String): StreakDay?

    @Query("SELECT * FROM streak_day ORDER BY date")
    suspend fun getAll(): List<StreakDay>

    @Upsert
    suspend fun upsert(day: StreakDay)
}

@Dao
interface QuestDao {
    @Query("SELECT * FROM quest_progress WHERE date = :date ORDER BY questId")
    fun observeByDate(date: String): Flow<List<QuestProgress>>

    @Query("SELECT * FROM quest_progress WHERE date = :date ORDER BY questId")
    suspend fun getByDate(date: String): List<QuestProgress>

    @Query("SELECT * FROM quest_progress WHERE date = :date AND questId = :questId")
    suspend fun get(date: String, questId: String): QuestProgress?

    /** Returns -1 if today's row for this quest already exists. */
    @Query("SELECT * FROM quest_progress ORDER BY date, questId")
    suspend fun getAll(): List<QuestProgress>

    @Upsert
    suspend fun upsert(progress: QuestProgress)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(progress: QuestProgress): Long

    /**
     * Adds [by] to progress, capped at the row's target. No-op when the row
     * does not exist yet (callers ensure the row first). Returns rows updated.
     */
    @Query(
        "UPDATE quest_progress SET progress = " +
            "CASE WHEN progress + :by > target THEN target ELSE progress + :by END " +
            "WHERE date = :date AND questId = :questId",
    )
    suspend fun bump(date: String, questId: String, by: Int): Int

    /**
     * Atomically flips claimed 0 -> 1. Returns 1 only for the caller that
     * actually claimed; 0 if already claimed or row missing. This is the
     * guard that makes quest rewards single-credit.
     */
    @Query(
        "UPDATE quest_progress SET claimed = 1 " +
            "WHERE date = :date AND questId = :questId AND claimed = 0",
    )
    suspend fun markClaimed(date: String, questId: String): Int
}

@Dao
interface LedgerDao {
    @Query("SELECT COALESCE(SUM(delta), 0) FROM pies_ledger")
    fun observePiesBalance(): Flow<Int>

    @Query("SELECT COALESCE(SUM(delta), 0) FROM pies_ledger")
    suspend fun piesBalance(): Int

    @Query("SELECT COALESCE(SUM(delta), 0) FROM xp_ledger")
    fun observeXpTotal(): Flow<Int>

    @Query("SELECT COALESCE(SUM(delta), 0) FROM xp_ledger")
    suspend fun xpTotal(): Int

    @Query("SELECT * FROM pies_ledger ORDER BY createdAt DESC, id DESC LIMIT :limit")
    fun observeRecentPies(limit: Int): Flow<List<PiesLedger>>

    @Query("SELECT * FROM xp_ledger ORDER BY createdAt DESC, id DESC LIMIT :limit")
    fun observeRecentXp(limit: Int): Flow<List<XpLedger>>

    @Query("SELECT EXISTS(SELECT 1 FROM pies_ledger WHERE idempotencyKey = :key)")
    suspend fun piesKeyExists(key: String): Boolean

    /** Returns -1 when [PiesLedger.idempotencyKey] was already credited. */
    @Query("SELECT * FROM pies_ledger ORDER BY createdAt, id")
    suspend fun getAllPies(): List<PiesLedger>

    @Query("SELECT * FROM xp_ledger ORDER BY createdAt, id")
    suspend fun getAllXp(): List<XpLedger>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPiesIgnore(entry: PiesLedger): Long

    /** Returns -1 when [XpLedger.idempotencyKey] was already credited. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertXpIgnore(entry: XpLedger): Long
}

@Dao
interface BadgeDao {
    @Query("SELECT * FROM badge ORDER BY earnedAt")
    fun observeAll(): Flow<List<Badge>>

    @Query("SELECT EXISTS(SELECT 1 FROM badge WHERE badgeId = :badgeId)")
    suspend fun exists(badgeId: String): Boolean

    /** Returns -1 if the badge was already earned. */
    @Query("SELECT * FROM badge ORDER BY earnedAt")
    suspend fun getAll(): List<Badge>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(badge: Badge): Long
}

@Dao
interface PersonalBestDao {
    @Query("SELECT * FROM personal_best ORDER BY gameType, metric")
    fun observeAll(): Flow<List<PersonalBest>>

    @Query("SELECT * FROM personal_best WHERE gameType = :gameType AND metric = :metric")
    fun observe(gameType: String, metric: String): Flow<PersonalBest?>

    @Query("SELECT * FROM personal_best WHERE gameType = :gameType AND metric = :metric")
    suspend fun get(gameType: String, metric: String): PersonalBest?

    @Query("SELECT * FROM personal_best ORDER BY gameType, metric")
    suspend fun getAll(): List<PersonalBest>

    @Upsert
    suspend fun upsert(best: PersonalBest)
}

@Dao
interface SeedhiDao {
    @Query("SELECT * FROM seedhi_progress WHERE id = 1")
    fun observe(): Flow<SeedhiProgress?>

    @Query("SELECT * FROM seedhi_progress WHERE id = 1")
    suspend fun get(): SeedhiProgress?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(progress: SeedhiProgress): Long

    @Upsert
    suspend fun upsert(progress: SeedhiProgress)
}

@Dao
interface ShieldDao {
    @Query("SELECT * FROM shield_state WHERE id = 1")
    fun observe(): Flow<ShieldState?>

    @Query("SELECT * FROM shield_state WHERE id = 1")
    suspend fun get(): ShieldState?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(state: ShieldState): Long

    @Upsert
    suspend fun upsert(state: ShieldState)
}
