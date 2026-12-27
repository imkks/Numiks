package com.imkks.pidangal.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Daily quest definitions (plan §4.8: 3 quests, 15 Pies each, +25 bonus for
 * all three).
 *
 * Difficulty report row 19: the first [FIRST_WEEK_DAYS] days use a gentler
 * set (Win 1 / Play 3 / Seedhi 1) so a beginner reliably completes 2–3 of 3
 * and the all-dailies bonus is reachable; after that the standard set
 * (Win 2 / Play 3 / Seedhi 3) applies. Rewards auto-claim on completion in
 * [PiRepository] — there is no manual claim step any more (the manual path
 * remains as a harmless idempotent no-op).
 *
 * Quest-id design (migration-safe, no Room schema change): the gentler
 * variants get their own ids (`win1`, `seedhi1`) instead of reusing
 * `win2`/`seedhi3` with a lowered target, so a row's id always matches its
 * stored target and historical rows keep displaying/claiming correctly.
 * `play3` is shared by both sets. [all] stays the standard set for
 * backwards compatibility; use [definitionsFor] to pick the set for a date.
 */
data class QuestDefinition(
    val id: String,
    val title: String,
    val target: Int,
    val piesReward: Int = DailyQuests.REWARD_PIES,
)

object DailyQuests {

    const val REWARD_PIES = 15
    const val ALL_BONUS_PIES = 25

    /** Days from (and including) the first-play date that use [firstWeek]. */
    const val FIRST_WEEK_DAYS = 7

    /** Legacy Sprint score threshold (kept for historical rows). */
    const val SPRINT_QUEST_SCORE = 1500

    // ---- First-week set ----------------------------------------------------

    val WIN_1 = QuestDefinition(
        id = "win1",
        title = "Win 1 bot duel",
        target = 1,
    )

    val SEEDHI_1 = QuestDefinition(
        id = "seedhi1",
        title = "Solve 1 Pi Seedhi puzzle",
        target = 1,
    )

    // ---- Standard set ------------------------------------------------------

    val WIN_2 = QuestDefinition(
        id = "win2",
        title = "Win 2 bot duels",
        target = 2,
    )

    val PLAY_3 = QuestDefinition(
        id = "play3",
        title = "Play 3 bouts",
        target = 3,
    )

    val SEEDHI_3 = QuestDefinition(
        id = "seedhi3",
        title = "Solve 3 Pi Seedhi puzzles",
        target = 3,
    )

    /** Legacy quest kept in [byId] so historical rows still display a readable title. */
    val SPRINT_1500 = QuestDefinition(
        id = "sprint1500",
        title = "Score 1500+ in Sprint",
        target = 1,
    )

    /** Gentler set for the first [FIRST_WEEK_DAYS] days (row 19). */
    val firstWeek: List<QuestDefinition> = listOf(WIN_1, PLAY_3, SEEDHI_1)

    /** Standard set once the first week is over. */
    val standard: List<QuestDefinition> = listOf(WIN_2, PLAY_3, SEEDHI_3)

    /**
     * The standard 3 quests. Kept under its historical name for existing
     * callers/tests; new code should use [definitionsFor] so first-week
     * players get [firstWeek].
     */
    val all: List<QuestDefinition> = standard

    private val allKnown: List<QuestDefinition> =
        (firstWeek + standard + SPRINT_1500).distinctBy { it.id }

    fun byId(id: String): QuestDefinition? = allKnown.firstOrNull { it.id == id }

    /**
     * True when [date] falls in the first [FIRST_WEEK_DAYS] days starting at
     * [firstPlayDate] (day 0 through day 6). A null [firstPlayDate] means
     * "no play recorded yet", which is treated as the first week. Dates
     * before [firstPlayDate] (clock skew) also count as first week.
     */
    fun isFirstWeek(firstPlayDate: LocalDate?, date: LocalDate): Boolean {
        if (firstPlayDate == null) return true
        return ChronoUnit.DAYS.between(firstPlayDate, date) < FIRST_WEEK_DAYS
    }

    /** Quest set to seed for [date] given the player's [firstPlayDate]. */
    fun definitionsFor(firstPlayDate: LocalDate?, date: LocalDate): List<QuestDefinition> =
        if (isFirstWeek(firstPlayDate, date)) firstWeek else standard

    /**
     * String-date (`yyyy-MM-dd`) variant of [definitionsFor]. Unparseable
     * dates fall back to [firstWeek] — gentler is the safe failure mode.
     */
    fun definitionsFor(firstPlayDate: String?, date: String): List<QuestDefinition> {
        val parsedDate = runCatching { LocalDate.parse(date) }.getOrNull()
            ?: return firstWeek
        val parsedFirst = firstPlayDate?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()
        }
        return definitionsFor(parsedFirst, parsedDate)
    }

    /** Ledger idempotency key for one quest reward: `quest:2026-12-25:win2`. */
    fun piesKey(date: String, questId: String): String = "quest:$date:$questId"

    /** Ledger idempotency key for the all-3 bonus: `quest:2026-12-25:all` (matches Economy.allDailiesKey). */
    fun bonusKey(date: String): String = "quest:$date:all"
}
