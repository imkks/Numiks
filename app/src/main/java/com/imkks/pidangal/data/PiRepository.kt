package com.imkks.pidangal.data

import androidx.room.withTransaction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.Flow

/**
 * Local-date helpers. Streak/quest dates are local `yyyy-MM-dd` strings in
 * the device timezone; session timestamps stay epoch millis.
 */
object DateKeys {
    private val formatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun today(zone: ZoneId = ZoneId.systemDefault()): String =
        LocalDate.now(zone).format(formatter)

    fun of(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate().format(formatter)

    /** Epoch millis at local midnight starting [date] (`yyyy-MM-dd`). */
    fun startOfDayMs(date: String, zone: ZoneId = ZoneId.systemDefault()): Long =
        LocalDate.parse(date, formatter).atStartOfDay(zone).toInstant().toEpochMilli()

    /** Epoch millis at local midnight starting the day after [date]. */
    fun startOfNextDayMs(date: String, zone: ZoneId = ZoneId.systemDefault()): Long =
        LocalDate.parse(date, formatter).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
}

/**
 * One ledger credit/debit to apply. [key] is the idempotency key — applying
 * the same key twice credits once. Key shapes: `session:<uuid>:win`,
 * `session:<uuid>:xp`, `quest:2026-12-25:win2`, `badge:<id>`, ...
 */
data class LedgerAward(
    val key: String,
    val delta: Int,
    val reason: String,
    val refId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * Facade over Room (+ optional [PiPrefs] mirror writes) that the coordinator
 * and feature ViewModels use. All multi-row writes run in one transaction;
 * all money/XP movement goes through the append-only ledgers with
 * idempotency keys, so retries and double-taps cannot double-credit.
 *
 * Construct as `PiRepository(db)` or `PiRepository(db, prefs)` — when prefs
 * are supplied, [completeOnboarding] also writes the onboarding mirrors.
 */
class PiRepository(
    private val db: PiDatabase,
    val prefs: PiPrefs? = null,
) {
    private val profileDao get() = db.profileDao()
    private val ratingDao get() = db.ratingDao()
    private val sessionDao get() = db.sessionDao()
    private val answerDao get() = db.answerDao()
    private val streakDao get() = db.streakDao()
    private val questDao get() = db.questDao()
    private val ledgerDao get() = db.ledgerDao()
    private val badgeDao get() = db.badgeDao()
    private val personalBestDao get() = db.personalBestDao()
    private val seedhiDao get() = db.seedhiDao()
    private val shieldDao get() = db.shieldDao()

    // ------------------------------------------------------------------ Flows

    /** Null until onboarding completes — UI shows the first-run state, never fake data. */
    val profile: Flow<Profile?> = profileDao.observe()

    /** OVERALL rating; seeded at 1200 / placement not done by [ensureSeeded]. */
    val overallRating: Flow<RatingState?> = ratingDao.observe(RatingScopes.OVERALL)

    val ratings: Flow<List<RatingState>> = ratingDao.observeAll()

    fun rating(scope: String): Flow<RatingState?> = ratingDao.observe(scope)

    /** Current Pies balance = SUM of the ledger. Starts at 0. */
    val piesBalance: Flow<Int> = ledgerDao.observePiesBalance()

    /** Lifetime XP = SUM of the XP ledger. Level is derived in domain. */
    val xpTotal: Flow<Int> = ledgerDao.observeXpTotal()

    /** All streak days, newest first. Streak length is computed in domain. */
    val streakDays: Flow<List<StreakDay>> = streakDao.observeAll()

    /** Today's quest rows. Re-read this property after midnight; see [questsFor]. */
    val todayQuests: Flow<List<QuestProgress>>
        get() = questsFor(DateKeys.today())

    fun questsFor(date: String): Flow<List<QuestProgress>> = questDao.observeByDate(date)

    val recentSessions: Flow<List<GameSession>> = sessionDao.observeRecent(RECENT_SESSION_LIMIT)

    fun recentSessions(limit: Int): Flow<List<GameSession>> = sessionDao.observeRecent(limit)

    val sessionCount: Flow<Int> = sessionDao.observeCount()
    val totalWins: Flow<Int> = sessionDao.observeTotalWins()
    val totalCorrect: Flow<Int> = sessionDao.observeTotalCorrect()
    val totalAttempted: Flow<Int> = sessionDao.observeTotalAttempted()
    val placementWins: Flow<Int> = sessionDao.observePlacementWins()

    fun countByGame(gameType: String): Flow<Int> = sessionDao.observeCountByGame(gameType)
    fun winsByGame(gameType: String): Flow<Int> = sessionDao.observeWinsByGame(gameType)
    fun bestCorrect(gameType: String): Flow<Int?> = sessionDao.observeBestCorrect(gameType)

    /** Wins in bouts that ended today (local date). */
    val winsToday: Flow<Int>
        get() {
            val today = DateKeys.today()
            return sessionDao.observeWinsBetween(
                DateKeys.startOfDayMs(today),
                DateKeys.startOfNextDayMs(today),
            )
        }

    /** Bouts that ended today (local date). */
    val sessionsToday: Flow<Int>
        get() {
            val today = DateKeys.today()
            return sessionDao.observeCountBetween(
                DateKeys.startOfDayMs(today),
                DateKeys.startOfNextDayMs(today),
            )
        }

    fun bestScore(gameType: String): Flow<Int?> = sessionDao.observeBestScore(gameType)

    val badges: Flow<List<Badge>> = badgeDao.observeAll()

    val personalBests: Flow<List<PersonalBest>> = personalBestDao.observeAll()

    fun personalBest(gameType: String, metric: String): Flow<PersonalBest?> =
        personalBestDao.observe(gameType, metric)

    val seedhi: Flow<SeedhiProgress?> = seedhiDao.observe()

    val shields: Flow<ShieldState?> = shieldDao.observe()

    val recentAnswers: Flow<List<AnswerRow>> = answerDao.observeRecent(500)

    fun answersFor(sessionId: String): Flow<List<AnswerRow>> =
        answerDao.observeBySession(sessionId)

    fun recentPies(limit: Int = 50): Flow<List<PiesLedger>> =
        ledgerDao.observeRecentPies(limit)

    // ------------------------------------------------------------------ Seed / onboarding

    /**
     * Creates starting-state rows if absent. Idempotent; safe on every launch.
     * Seeds: OVERALL rating 1200 (placement not done), Seedhi level 1,
     * 0 shields. Deliberately does NOT create a [Profile] — that appears only
     * when the player finishes onboarding.
     */
    suspend fun ensureSeeded() {
        db.withTransaction { seedStartingRows() }
    }

    private suspend fun seedStartingRows() {
        ratingDao.insertIgnore(
            RatingState(
                scope = RatingScopes.OVERALL,
                value = STARTING_RATING,
                gamesPlayed = 0,
                placementDone = false,
                placementGames = 0,
            ),
        )
        for (scope in RatingScopes.CATEGORIES) {
            ratingDao.insertIgnore(
                RatingState(
                    scope = scope,
                    value = STARTING_RATING,
                    gamesPlayed = 0,
                    placementDone = true,
                    placementGames = 0,
                ),
            )
        }
        seedhiDao.insertIgnore(
            SeedhiProgress(id = 1, level = 1, puzzleIdx = 0, combo = 0, skipsDate = "", skipsUsed = 0),
        )
        shieldDao.insertIgnore(ShieldState(id = 1, count = 0, lastEarnedStreakDay = 0))
    }

    /**
     * Persists the onboarding profile (preserving the original createdAt on
     * re-onboarding), ensures starting rows exist, and mirrors name/goal into
     * prefs when available.
     */
    suspend fun completeOnboarding(name: String, goal: String, dailyGoalMin: Int) {
        db.withTransaction {
            seedStartingRows()
            val existing = profileDao.get()
            profileDao.upsert(
                Profile(
                    id = 1,
                    name = name.trim(),
                    goal = goal,
                    dailyGoalMin = dailyGoalMin,
                    createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                ),
            )
        }
        prefs?.let {
            it.setPlayerName(name.trim())
            it.setGoal(goal)
            it.setDailyGoalMin(dailyGoalMin)
            it.setOnboardingDone(true)
        }
    }

    // ------------------------------------------------------------------ Sessions

    /**
     * Records a finished bout and all its side effects in ONE transaction:
     * session + answers, Pies/XP ledger awards (idempotent by key), the new
     * overall + optional category rating states, streak qualification for
     * [qualifyStreakDate], and the per-game "score" personal best.
     *
     * Returns false — applying NO side effects — when a session with the same
     * UUID was already recorded, so a retried save can never double-award.
     * Callers should bump daily quests (see [applySessionToQuests]) only when
     * this returns true.
     *
     * [answers] may carry any sessionId; rows are stored under [session]'s id.
     * Pass [qualifyStreakDate] = null for bouts that must not qualify the
     * streak (e.g. an early resign under the rating/reward threshold).
     */
    suspend fun recordSession(
        session: GameSession,
        answers: List<AnswerRow>,
        piesAwards: List<LedgerAward>,
        xpAward: LedgerAward?,
        newRating: RatingState,
        qualifyStreakDate: String?,
        categoryRating: RatingState? = null,
    ): Boolean = db.withTransaction {
        val rowId = sessionDao.insertIgnore(session)
        if (rowId == -1L) return@withTransaction false

        if (answers.isNotEmpty()) {
            answerDao.insertAll(answers.map { it.copy(id = 0, sessionId = session.id) })
        }
        for (award in piesAwards) {
            ledgerDao.insertPiesIgnore(award.toPiesLedger())
        }
        if (xpAward != null) {
            ledgerDao.insertXpIgnore(xpAward.toXpLedger())
        }
        ratingDao.upsert(newRating)
        if (categoryRating != null) {
            ratingDao.upsert(categoryRating)
        }

        if (qualifyStreakDate != null) {
            qualifyStreakDay(qualifyStreakDate)
        }

        val best = personalBestDao.get(session.gameType, METRIC_SCORE)
        if (best == null || session.score > best.value) {
            personalBestDao.upsert(
                PersonalBest(
                    gameType = session.gameType,
                    metric = METRIC_SCORE,
                    value = session.score,
                    sessionId = session.id,
                ),
            )
        }
        true
    }

    suspend fun sessionById(id: String): GameSession? = sessionDao.get(id)

    suspend fun answersList(sessionId: String): List<AnswerRow> =
        answerDao.getBySession(sessionId)

    suspend fun getRating(scope: String): RatingState? = ratingDao.get(scope)

    /** Persists a rating state outside a session (e.g. placement bookkeeping). */
    suspend fun saveRating(state: RatingState) = ratingDao.upsert(state)

    // ------------------------------------------------------------------ Ledger

    /** Credits Pies once per [key]. Returns true only when newly credited. */
    suspend fun awardPies(
        key: String,
        delta: Int,
        reason: String,
        refId: String? = null,
    ): Boolean =
        ledgerDao.insertPiesIgnore(
            PiesLedger(
                idempotencyKey = key,
                delta = delta,
                reason = reason,
                refId = refId,
                createdAt = System.currentTimeMillis(),
            ),
        ) != -1L

    /** Credits XP once per [key]. Returns true only when newly credited. */
    suspend fun awardXp(
        key: String,
        delta: Int,
        reason: String,
        refId: String? = null,
    ): Boolean =
        ledgerDao.insertXpIgnore(
            XpLedger(
                idempotencyKey = key,
                delta = delta,
                reason = reason,
                refId = refId,
                createdAt = System.currentTimeMillis(),
            ),
        ) != -1L

    /**
     * Spends [amount] Pies (positive number) if the balance covers it.
     * Returns true only when newly debited; false when the key was already
     * spent or the balance is insufficient. Balance can never go negative.
     */
    suspend fun spendPies(
        key: String,
        amount: Int,
        reason: String,
        refId: String? = null,
    ): Boolean {
        require(amount > 0) { "spendPies amount must be positive, was $amount" }
        return db.withTransaction {
            if (ledgerDao.piesKeyExists(key)) return@withTransaction false
            if (ledgerDao.piesBalance() < amount) return@withTransaction false
            ledgerDao.insertPiesIgnore(
                PiesLedger(
                    idempotencyKey = key,
                    delta = -amount,
                    reason = reason,
                    refId = refId,
                    createdAt = System.currentTimeMillis(),
                ),
            ) != -1L
        }
    }

    // ------------------------------------------------------------------ Quests

    /** Seeds today's quest rows if absent. Idempotent; existing progress is kept. */
    suspend fun ensureTodayQuests(
        date: String = DateKeys.today(),
        definitions: List<QuestDefinition> = DailyQuests.all,
    ) {
        db.withTransaction {
            for (definition in definitions) {
                questDao.insertIgnore(
                    QuestProgress(
                        questId = definition.id,
                        date = date,
                        progress = 0,
                        target = definition.target,
                        claimed = false,
                    ),
                )
            }
        }
    }

    /**
     * Adds [by] to a quest's progress (capped at target), creating the row
     * with [target] first if needed. Already-claimed quests still track
     * progress but cannot be claimed again.
     */
    suspend fun bumpQuestProgress(date: String, questId: String, by: Int, target: Int) {
        if (by <= 0) return
        db.withTransaction {
            questDao.insertIgnore(
                QuestProgress(
                    questId = questId,
                    date = date,
                    progress = 0,
                    target = target,
                    claimed = false,
                ),
            )
            questDao.bump(date, questId, by)
        }
    }

    /**
     * Bumps daily quests for one recorded bout: play3 always, win2 on a win.
     * Legacy sprint1500 rows are still bumped if already present for [date].
     * Call ONLY after [recordSession] returned true for that bout.
     */
    suspend fun applySessionToQuests(
        date: String,
        isWin: Boolean,
        isSprintScore1500Plus: Boolean = false,
    ) {
        ensureTodayQuests(date)
        bumpQuestProgress(date, DailyQuests.PLAY_3.id, by = 1, target = DailyQuests.PLAY_3.target)
        if (isWin) {
            bumpQuestProgress(date, DailyQuests.WIN_2.id, by = 1, target = DailyQuests.WIN_2.target)
        }
        if (isSprintScore1500Plus && questDao.get(date, DailyQuests.SPRINT_1500.id) != null) {
            questDao.bump(date, DailyQuests.SPRINT_1500.id, by = 1)
        }
    }

    /** Bumps today's Pi Seedhi daily quest (`seedhi3`) on each puzzle solve. */
    suspend fun applySeedhiSolveToQuests(date: String) {
        ensureTodayQuests(date)
        bumpQuestProgress(date, DailyQuests.SEEDHI_3.id, by = 1, target = DailyQuests.SEEDHI_3.target)
    }

    /**
     * Claims a completed quest: flips claimed atomically and credits
     * [DailyQuests.REWARD_PIES] Pies under `quest:<date>:<questId>` and
     * [com.imkks.pidangal.domain.Economy.QUEST_XP] XP. When this claim
     * completes the full daily set, also credits [DailyQuests.ALL_BONUS_PIES]
     * under `quest:<date>:all`.
     */
    suspend fun claimQuest(date: String, questId: String): Boolean = db.withTransaction {
        val row = questDao.get(date, questId) ?: return@withTransaction false
        if (row.claimed || row.progress < row.target) return@withTransaction false
        if (questDao.markClaimed(date, questId) == 0) return@withTransaction false

        val reward = DailyQuests.byId(questId)?.piesReward ?: DailyQuests.REWARD_PIES
        ledgerDao.insertPiesIgnore(
            PiesLedger(
                idempotencyKey = DailyQuests.piesKey(date, questId),
                delta = reward,
                reason = "quest",
                refId = questId,
                createdAt = System.currentTimeMillis(),
            ),
        )
        ledgerDao.insertXpIgnore(
            XpLedger(
                idempotencyKey = "quest:xp:$date:$questId",
                delta = com.imkks.pidangal.domain.Economy.QUEST_XP,
                reason = "quest",
                refId = questId,
                createdAt = System.currentTimeMillis(),
            ),
        )

        val todays = questDao.getByDate(date)
        val dailyIds = DailyQuests.all.map { it.id }.toSet()
        val dailyRows = todays.filter { it.questId in dailyIds }
        if (dailyRows.size == dailyIds.size && dailyRows.all { it.claimed }) {
            ledgerDao.insertPiesIgnore(
                PiesLedger(
                    idempotencyKey = DailyQuests.bonusKey(date),
                    delta = DailyQuests.ALL_BONUS_PIES,
                    reason = "quest_bonus",
                    refId = date,
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
        true
    }

    // ------------------------------------------------------------------ Streak / shields

    /** Marks [date] streak-qualified, preserving any shield already used that day. */
    suspend fun qualifyStreak(date: String) {
        db.withTransaction { qualifyStreakDay(date) }
    }

    private suspend fun qualifyStreakDay(date: String) {
        val existing = streakDao.get(date)
        streakDao.upsert(
            StreakDay(
                date = date,
                qualified = true,
                shieldUsed = existing?.shieldUsed ?: false,
            ),
        )
    }

    /**
     * Applies one shield to a missed [date]: decrements inventory and marks
     * the day shieldUsed (qualified stays false; domain streak math treats a
     * shielded day as covered). Returns false when no shield is held, the day
     * is already qualified, or a shield was already used that day.
     */
    suspend fun useShieldForDate(date: String): Boolean = db.withTransaction {
        val day = streakDao.get(date)
        if (day != null && (day.qualified || day.shieldUsed)) return@withTransaction false
        val state = shieldDao.get() ?: ShieldState(id = 1, count = 0, lastEarnedStreakDay = 0)
        if (state.count <= 0) return@withTransaction false
        shieldDao.upsert(state.copy(count = state.count - 1))
        streakDao.upsert(StreakDay(date = date, qualified = false, shieldUsed = true))
        true
    }

    /**
     * Repairs a missed [date] (typically yesterday) by spending
     * [com.imkks.pidangal.domain.Economy.STREAK_REPAIR_COST_PIES] (200 Pies)
     * atomically and covering [date] so the streak resumes intact.
     * Idempotent by date key; returns false if already covered or balance is
     * insufficient.
     */
    suspend fun repairStreakWithPies(date: String): Boolean = db.withTransaction {
        val day = streakDao.get(date)
        if (day != null && (day.qualified || day.shieldUsed)) return@withTransaction false
        val cost = com.imkks.pidangal.domain.Economy.STREAK_REPAIR_COST_PIES
        val key = "streak:repair:$date"
        if (ledgerDao.piesKeyExists(key)) return@withTransaction false
        if (ledgerDao.piesBalance() < cost) return@withTransaction false
        val inserted = ledgerDao.insertPiesIgnore(
            PiesLedger(
                idempotencyKey = key,
                delta = -cost,
                reason = "streak_repair",
                refId = date,
                createdAt = System.currentTimeMillis(),
            ),
        )
        if (inserted == -1L) return@withTransaction false
        streakDao.upsert(StreakDay(date = date, qualified = false, shieldUsed = true))
        true
    }

    /**
     * Earns one shield when [currentStreakDays] reaches a new 7-day milestone
     * (7, 14, 21, ...) and inventory is below [MAX_SHIELDS]. Returns true when
     * a shield was earned. If inventory is full at a milestone, that milestone
     * is not banked for later.
     */
    suspend fun earnShieldIfDue(currentStreakDays: Int): Boolean = db.withTransaction {
        if (currentStreakDays < SHIELD_EARN_EVERY_DAYS) return@withTransaction false
        val milestone = (currentStreakDays / SHIELD_EARN_EVERY_DAYS) * SHIELD_EARN_EVERY_DAYS
        val state = shieldDao.get() ?: ShieldState(id = 1, count = 0, lastEarnedStreakDay = 0)
        if (state.lastEarnedStreakDay >= milestone) return@withTransaction false
        if (state.count >= MAX_SHIELDS) {
            // Record the milestone as passed so a later spend does not
            // retroactively earn from an old milestone.
            shieldDao.upsert(state.copy(lastEarnedStreakDay = milestone))
            return@withTransaction false
        }
        shieldDao.upsert(
            state.copy(count = state.count + 1, lastEarnedStreakDay = milestone),
        )
        true
    }

    /** Resets shield-earn tracking after a streak break; held shields are kept. */
    suspend fun onStreakBroken() {
        db.withTransaction {
            val state = shieldDao.get() ?: return@withTransaction
            if (state.lastEarnedStreakDay != 0) {
                shieldDao.upsert(state.copy(lastEarnedStreakDay = 0))
            }
        }
    }

    /** Directly sets shield inventory (clamped to 0..[MAX_SHIELDS]), e.g. after a purchase. */
    suspend fun setShields(count: Int) {
        db.withTransaction {
            val state = shieldDao.get() ?: ShieldState(id = 1, count = 0, lastEarnedStreakDay = 0)
            shieldDao.upsert(state.copy(count = count.coerceIn(0, MAX_SHIELDS)))
        }
    }

    // ------------------------------------------------------------------ Badges / Seedhi

    /** Awards a badge once. Returns true only when newly earned. */
    suspend fun awardBadge(
        badgeId: String,
        earnedAt: Long = System.currentTimeMillis(),
    ): Boolean =
        badgeDao.insertIgnore(Badge(badgeId = badgeId, earnedAt = earnedAt)) != -1L

    suspend fun updateSeedhi(progress: SeedhiProgress) = seedhiDao.upsert(progress)

    /** Offline JSON backup of all progress (Batch 8). See [Backup]. */
    suspend fun exportBackup(): String = Backup.exportJson(db)

    /** Merge-import a backup file; idempotent, never wipes. See [Backup]. */
    suspend fun importBackup(json: String): Backup.ImportResult = Backup.importJson(db, json)

    private fun LedgerAward.toPiesLedger() = PiesLedger(
        idempotencyKey = key,
        delta = delta,
        reason = reason,
        refId = refId,
        createdAt = createdAt,
    )

    private fun LedgerAward.toXpLedger() = XpLedger(
        idempotencyKey = key,
        delta = delta,
        reason = reason,
        refId = refId,
        createdAt = createdAt,
    )

    companion object {
        /** Rating before placement (Amateur I floor in the recovered bands). */
        const val STARTING_RATING = 1200
        const val MAX_SHIELDS = 2
        const val SHIELD_EARN_EVERY_DAYS = 7
        const val METRIC_SCORE = "score"
        const val RECENT_SESSION_LIMIT = 20
    }
}
