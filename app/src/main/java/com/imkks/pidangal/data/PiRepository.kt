package com.imkks.pidangal.data

import androidx.room.withTransaction
import com.imkks.pidangal.domain.Economy
import com.imkks.pidangal.domain.Rating
import com.imkks.pidangal.domain.Streak
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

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

    /** OVERALL rating; seeded at [STARTING_RATING] / placement not done by [ensureSeeded]. */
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
     * Seeds: OVERALL rating [STARTING_RATING] (1000, placement not done),
     * category ratings at `min(overall, 1000)`, Seedhi level 1, 0 shields.
     * Deliberately does NOT create a [Profile] — that appears only when the
     * player finishes onboarding.
     *
     * Existing installs (seeded at the old 1200): the OVERALL rating is never
     * rewritten here, but unplayed category rows that would ambush the
     * player (value more than overall + 100) are clamped down to
     * `min(value, overall, 1000)` — migration-free, no schema change. The
     * `overall + 100` condition is what preserves a Fast onboarding seed
     * (overall 1200 / categories 1200, see [applyOnboardingSkill]) and any
     * category already within reach of the overall rating; difficulty is
     * additionally capped at read time by [categoryDifficultyRating].
     *
     * Also records the first-play date in prefs on first launch (backfilled
     * from the earliest recorded activity for existing installs) so the
     * first-week quest set has a stable start.
     */
    suspend fun ensureSeeded() {
        db.withTransaction { seedStartingRows() }
        resolveFirstPlayDate(DateKeys.today())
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
        val overall = ratingDao.get(RatingScopes.OVERALL)?.value ?: STARTING_RATING
        for (scope in RatingScopes.CATEGORIES) {
            ratingDao.insertIgnore(
                RatingState(
                    scope = scope,
                    value = categorySeedRating(overall),
                    gamesPlayed = 0,
                    placementDone = true,
                    placementGames = 0,
                ),
            )
            val row = ratingDao.get(scope) ?: continue
            if (row.gamesPlayed == 0 && row.value > overall + CATEGORY_DIFFICULTY_HEADROOM) {
                val clamped = minOf(row.value, overall, CATEGORY_SEED_MAX_RATING)
                if (clamped < row.value) {
                    ratingDao.upsert(row.copy(value = clamped))
                }
            }
        }
        seedhiDao.insertIgnore(
            SeedhiProgress(id = 1, level = 1, puzzleIdx = 0, combo = 0, skipsDate = "", skipsUsed = 0),
        )
        shieldDao.insertIgnore(ShieldState(id = 1, count = 0, lastEarnedStreakDay = 0))
    }

    /**
     * Applies the onboarding skill choice (difficulty report row 5):
     * New = 900, Okay = 1000, Fast = 1200. Sets the OVERALL rating and every
     * unplayed category seed to [startRating] (coerced into 900..1200).
     *
     * Only applies before any rated game and while placement is not done —
     * after that it is a no-op returning false, so re-running onboarding or
     * a double-tap can never rewrite an earned rating. Calling it again
     * with a different value before the first game simply re-seeds (the
     * player changed their mind in setup). Returns true when applied.
     */
    suspend fun applyOnboardingSkill(startRating: Int): Boolean = db.withTransaction {
        seedStartingRows()
        val overall = ratingDao.get(RatingScopes.OVERALL) ?: return@withTransaction false
        if (overall.placementDone || overall.placementGames > 0 || overall.gamesPlayed > 0) {
            return@withTransaction false
        }
        val start = startRating.coerceIn(ONBOARDING_MIN_RATING, ONBOARDING_MAX_RATING)
        ratingDao.upsert(overall.copy(value = start))
        for (scope in RatingScopes.CATEGORIES) {
            val row = ratingDao.get(scope) ?: continue
            if (row.gamesPlayed == 0) {
                ratingDao.upsert(row.copy(value = start))
            }
        }
        true
    }

    /**
     * First-play local date (`yyyy-MM-dd`) for the first-week quest window:
     * the value persisted in prefs, backfilled from the earliest recorded
     * activity (profile creation, session, streak day, quest row) for
     * installs that predate the pref. Null only when prefs are absent and
     * no activity exists yet.
     */
    suspend fun firstPlayDate(): String? =
        prefs?.firstPlayDate?.first() ?: derivedFirstPlayDate()

    /**
     * Resolves (and, when prefs are available, persists set-once) the
     * first-play date, falling back to [forDate] when nothing is recorded.
     * Existing installs get their earliest activity date, so a player who
     * started weeks ago goes straight to the standard quest set instead of
     * restarting a "first week" on upgrade.
     */
    private suspend fun resolveFirstPlayDate(forDate: String): String {
        prefs?.firstPlayDate?.first()?.let { return it }
        val candidate = derivedFirstPlayDate() ?: forDate
        return prefs?.ensureFirstPlayDate(candidate) ?: candidate
    }

    /** Earliest activity date in Room, or null for a brand-new install. */
    private suspend fun derivedFirstPlayDate(): String? {
        val candidates = mutableListOf<String>()
        profileDao.get()?.let { candidates += DateKeys.of(it.createdAt) }
        sessionDao.getAll().minOfOrNull { it.endedAt }?.let { candidates += DateKeys.of(it) }
        streakDao.getAll().minOfOrNull { it.date }?.let { candidates += it }
        questDao.getAll().minOfOrNull { it.date }?.let { candidates += it }
        return candidates.minOrNull()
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
        resolveFirstPlayDate(DateKeys.today())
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

    /**
     * Awards [Economy.SEEDHI_CLUB1_SOLVE_PIES] for solving one Club-1 Pi
     * Seedhi puzzle (row 20), once per puzzle. [levelKey] must stably
     * identify the puzzle (e.g. `"L3:P2"` for level 3, puzzle index 2) —
     * replays/retries of the same puzzle pay 0. Returns Pies credited
     * (2 or 0). Callers must only call this for Club-1 solves.
     */
    suspend fun awardSeedhiClub1SolvePies(levelKey: String): Int {
        // Tolerate callers passing the full ledger key already.
        val key = levelKey.trim().removePrefix("seedhi:club1:")
        if (key.isEmpty()) return 0
        val inserted = ledgerDao.insertPiesIgnore(
            PiesLedger(
                idempotencyKey = Economy.seedhiClub1SolveKey(key),
                delta = Economy.SEEDHI_CLUB1_SOLVE_PIES,
                reason = "seedhi_club1_solve",
                refId = key,
                createdAt = System.currentTimeMillis(),
            ),
        )
        return if (inserted != -1L) Economy.SEEDHI_CLUB1_SOLVE_PIES else 0
    }

    /**
     * Awards [Economy.DRILL_SET_PIES] for one completed Akhada Drill set
     * (row 21), capped at [Economy.DRILL_DAILY_PIES_CAP] per local [date]
     * (so at most 3 paid sets a day). Returns Pies credited (5 or 0 when
     * this set already paid or the daily cap is reached).
     *
     * Pass [setKey] as a stable id for the set, generated when the set
     * starts and reused on retry — that makes the award idempotent per set
     * (`drill:<date>:set:<setKey>`) while still allowing 3 distinct sets a
     * day to pay. With no [setKey] (legacy call sites) the next free daily
     * slot key (`drill:<date>:set:1..3`) is allocated instead: the cap is
     * still enforced, but a retry is indistinguishable from a new set and
     * consumes another slot, so new call sites should pass [setKey].
     */
    suspend fun awardDrillSetPies(
        setKey: String? = null,
        date: String = DateKeys.today(),
    ): Int {
        val parsedDate = runCatching { LocalDate.parse(date) }.getOrNull() ?: return 0
        return db.withTransaction {
            val prefix = "drill:$parsedDate:set:"
            val todaysKeys = ledgerDao.getAllPies()
                .filter { it.idempotencyKey.startsWith(prefix) }
            val paidToday = todaysKeys.sumOf { it.delta }
            if (paidToday >= Economy.DRILL_DAILY_PIES_CAP) return@withTransaction 0
            val key = setKey?.trim()?.ifEmpty { null } ?: run {
                val taken = todaysKeys.map { it.idempotencyKey }.toSet()
                val maxSlots = Economy.DRILL_DAILY_PIES_CAP / Economy.DRILL_SET_PIES
                (1..maxSlots).firstOrNull { slot ->
                    Economy.drillSetKey(parsedDate, slot.toString()) !in taken
                }?.toString() ?: return@withTransaction 0
            }
            val ledgerKey = Economy.drillSetKey(parsedDate, key)
            if (ledgerDao.piesKeyExists(ledgerKey)) return@withTransaction 0
            val inserted = ledgerDao.insertPiesIgnore(
                PiesLedger(
                    idempotencyKey = ledgerKey,
                    delta = Economy.DRILL_SET_PIES,
                    reason = "drill_set",
                    refId = key,
                    createdAt = System.currentTimeMillis(),
                ),
            )
            if (inserted != -1L) Economy.DRILL_SET_PIES else 0
        }
    }

    // ------------------------------------------------------------------ Quests

    /**
     * Seeds [date]'s quest rows if absent. Idempotent; existing progress is
     * kept. With [definitions] null (the normal path) the set is chosen by
     * [DailyQuests.definitionsFor]: Win 1 / Play 3 / Seedhi 1 during the
     * first week from the first-play date, Win 2 / Play 3 / Seedhi 3 after
     * (row 19). If rows already exist for [date] — e.g. seeded as the
     * standard set earlier today, before an upgrade — only missing rows of
     * that same set are added, never a second competing set. Any already
     * complete but unclaimed rows auto-claim here too, so upgrading players
     * collect rewards without hunting for a Claim button.
     */
    suspend fun ensureTodayQuests(
        date: String = DateKeys.today(),
        definitions: List<QuestDefinition>? = null,
    ) {
        val chosen = definitions ?: run {
            val existingIds = questDao.getByDate(date).map { it.questId }.toSet()
            when {
                DailyQuests.WIN_1.id in existingIds || DailyQuests.SEEDHI_1.id in existingIds ->
                    DailyQuests.firstWeek
                DailyQuests.WIN_2.id in existingIds || DailyQuests.SEEDHI_3.id in existingIds ->
                    DailyQuests.standard
                else -> DailyQuests.definitionsFor(resolveFirstPlayDate(date), date)
            }
        }
        db.withTransaction {
            for (definition in chosen) {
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
            autoClaimCompletedQuests(date)
        }
    }

    /**
     * Adds [by] to a quest's progress (capped at target), creating the row
     * with [target] first if needed, and auto-claims in the same transaction
     * when the bump completes the quest (row 19): Pies + XP credit exactly
     * once under the quest ledger keys, plus the all-dailies bonus when the
     * set completes. Already-claimed quests still track progress but never
     * pay again.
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
            claimQuestLocked(date, questId)
        }
    }

    /**
     * Bumps daily quests for one recorded bout: play3 always, the seeded win
     * quest (win1 in the first week, win2 after) on a win. Legacy
     * sprint1500 rows are still bumped if already present for [date].
     * Completion auto-claims. Call ONLY after [recordSession] returned true
     * for that bout.
     */
    suspend fun applySessionToQuests(
        date: String,
        isWin: Boolean,
        isSprintScore1500Plus: Boolean = false,
    ) {
        ensureTodayQuests(date)
        bumpQuestProgress(date, DailyQuests.PLAY_3.id, by = 1, target = DailyQuests.PLAY_3.target)
        if (isWin) {
            val winQuest = seededQuest(date, DailyQuests.WIN_1, DailyQuests.WIN_2)
            bumpQuestProgress(date, winQuest.id, by = 1, target = winQuest.target)
        }
        if (isSprintScore1500Plus && questDao.get(date, DailyQuests.SPRINT_1500.id) != null) {
            bumpQuestProgress(
                date,
                DailyQuests.SPRINT_1500.id,
                by = 1,
                target = DailyQuests.SPRINT_1500.target,
            )
        }
    }

    /**
     * Bumps [date]'s Pi Seedhi daily quest (seedhi1 in the first week,
     * seedhi3 after) on each puzzle solve. Completion auto-claims.
     */
    suspend fun applySeedhiSolveToQuests(date: String) {
        ensureTodayQuests(date)
        val seedhiQuest = seededQuest(date, DailyQuests.SEEDHI_1, DailyQuests.SEEDHI_3)
        bumpQuestProgress(date, seedhiQuest.id, by = 1, target = seedhiQuest.target)
    }

    /** Whichever of [firstWeek]/[standard] is actually seeded for [date]. */
    private suspend fun seededQuest(
        date: String,
        firstWeek: QuestDefinition,
        standard: QuestDefinition,
    ): QuestDefinition =
        if (questDao.get(date, firstWeek.id) != null) firstWeek else standard

    /**
     * Manual claim, kept for existing UI: rewards now auto-claim on
     * completion, so this is normally a harmless idempotent no-op returning
     * false. It still pays out a complete-but-unclaimed row (e.g. seeded
     * before auto-claim existed) exactly once.
     */
    suspend fun claimQuest(date: String, questId: String): Boolean =
        db.withTransaction { claimQuestLocked(date, questId) }

    /** Auto-claims every complete unclaimed quest row for [date]. Caller holds the transaction. */
    private suspend fun autoClaimCompletedQuests(date: String) {
        for (row in questDao.getByDate(date)) {
            if (!row.claimed && row.progress >= row.target) {
                claimQuestLocked(date, row.questId)
            }
        }
    }

    /**
     * Claims a completed quest inside the caller's transaction: flips
     * claimed atomically and credits the quest's Pies under
     * `quest:<date>:<questId>` and [Economy.QUEST_XP] XP. When this claim
     * completes a full daily set (first-week or standard), also credits
     * [DailyQuests.ALL_BONUS_PIES] under `quest:<date>:all`. Returns true
     * only for the call that actually claimed.
     */
    private suspend fun claimQuestLocked(date: String, questId: String): Boolean {
        val row = questDao.get(date, questId) ?: return false
        if (row.claimed || row.progress < row.target) return false
        if (questDao.markClaimed(date, questId) == 0) return false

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
                delta = Economy.QUEST_XP,
                reason = "quest",
                refId = questId,
                createdAt = System.currentTimeMillis(),
            ),
        )

        val rowsById = questDao.getByDate(date).associateBy { it.questId }
        val setComplete = listOf(DailyQuests.firstWeek, DailyQuests.standard).any { set ->
            set.all { definition -> rowsById[definition.id]?.claimed == true }
        }
        if (setComplete) {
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
        return true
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
     * Repairs a missed [date] (typically yesterday) by spending Pies
     * atomically and covering [date] so the streak resumes intact.
     * The price scales with the streak being restored
     * ([Economy.streakRepairCost]: 50 for ≤7 days up to the 200 cap) instead
     * of the old flat 200. Pass [restoredStreakDays] when the UI already
     * computed the streak this repair restores (so the displayed price and
     * the charged price match exactly); when null it is derived from the
     * streak rows. Idempotent by date key; returns false if already covered
     * or balance is insufficient.
     */
    suspend fun repairStreakWithPies(
        date: String,
        restoredStreakDays: Int? = null,
    ): Boolean = db.withTransaction {
        val day = streakDao.get(date)
        if (day != null && (day.qualified || day.shieldUsed)) return@withTransaction false
        val streakDays = restoredStreakDays ?: restoredStreakLength(date)
        val cost = Economy.streakRepairCost(streakDays)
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
     * Length of the streak that covering [date] would restore: the covered
     * run ending the day after [date] with [date] counted as covered (an
     * unplayed "today" does not break it). At least 1.
     */
    private suspend fun restoredStreakLength(date: String): Int {
        val parsed = runCatching { LocalDate.parse(date) }.getOrNull() ?: return 1
        val rows = streakDao.getAll()
        val qualified = rows.filter { it.qualified }
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.toSet()
        val shielded = rows.filter { it.shieldUsed }
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.toSet()
        return Streak.currentStreak(qualified, parsed.plusDays(1), shielded + parsed)
            .coerceAtLeast(1)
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
        /**
         * Rating before placement: 1000, the Novice floor (difficulty
         * report row 1; was 1200, which meant band-2 questions, a Tier-2
         * default opponent and an instant Amateur I → Novice demotion on
         * the first loss). Existing installs keep their stored overall
         * rating — this only seeds new rows.
         */
        const val STARTING_RATING = 1000

        /** Category seeds never start above this, however strong the overall. */
        const val CATEGORY_SEED_MAX_RATING = 1000

        /** Category difficulty may sit at most this far above the overall rating. */
        const val CATEGORY_DIFFICULTY_HEADROOM = 100

        /** Onboarding skill seeds (row 5): New 900 / Okay 1000 / Fast 1200. */
        const val ONBOARDING_MIN_RATING = 900
        const val ONBOARDING_MAX_RATING = 1200

        const val MAX_SHIELDS = 2
        const val SHIELD_EARN_EVERY_DAYS = 7
        const val METRIC_SCORE = "score"
        const val RECENT_SESSION_LIMIT = 20

        /** Seed for a category first played at [overall] rating (row 4). */
        fun categorySeedRating(overall: Int): Int =
            minOf(overall, CATEGORY_SEED_MAX_RATING)

        /**
         * Rating that should drive category difficulty (question band,
         * board size, opponent): the stored [category] value capped at
         * overall + [CATEGORY_DIFFICULTY_HEADROOM], so a stale 1200 seed can
         * never ambush a player whose overall rating already says weaker.
         * Feature code must use this instead of the raw category value.
         */
        fun categoryDifficultyRating(overall: Int, category: Int): Int =
            minOf(category, overall + CATEGORY_DIFFICULTY_HEADROOM)

        /**
         * Rating delta for a category bout. The K factor uses the OVERALL
         * games played (row 4) — a new category must not re-arm K=40
         * calibration swings on a player the overall rating already knows.
         * For an unplayed category the delta is computed from the capped
         * difficulty rating; for a played category from its stored value
         * (a genuine specialist keeps their rating; only difficulty is
         * capped). Pair with [categoryRatingAfter] to persist.
         */
        fun categoryRatingDelta(
            category: RatingState,
            overall: RatingState,
            botRating: Int,
            scoreFraction: Double,
        ): Double {
            val base = if (category.gamesPlayed == 0) {
                categoryDifficultyRating(overall.value, category.value)
            } else {
                category.value
            }
            return Rating.delta(base, botRating, overall.gamesPlayed, scoreFraction)
        }

        /**
         * Stored category value after a bout: [categoryRatingDelta] applied
         * to the same base it was computed from (so an unplayed legacy 1200
         * seed rebases to the capped difficulty rating instead of staying
         * inflated), floored at [Rating.MIN_RATING]. Feature code should
         * persist `category.copy(value = categoryRatingAfter(...),
         * gamesPlayed = category.gamesPlayed + 1)`.
         */
        fun categoryRatingAfter(
            category: RatingState,
            overall: RatingState,
            botRating: Int,
            scoreFraction: Double,
        ): Int {
            val base = if (category.gamesPlayed == 0) {
                categoryDifficultyRating(overall.value, category.value)
            } else {
                category.value
            }
            val delta = Rating.delta(base, botRating, overall.gamesPlayed, scoreFraction)
            return (base + delta.roundToInt()).coerceAtLeast(Rating.MIN_RATING)
        }
    }
}
