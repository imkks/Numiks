package com.imkks.pidangal.data

/**
 * Daily quest definitions (plan §4.8: 3 quests, 15 Pies each, +25 bonus for
 * all three).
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

    /** Legacy Sprint score threshold (kept for historical rows). */
    const val SPRINT_QUEST_SCORE = 1500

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

    /** The 3 quests seeded for every local date. */
    val all: List<QuestDefinition> = listOf(WIN_2, PLAY_3, SEEDHI_3)

    private val allKnown: List<QuestDefinition> = all + SPRINT_1500

    fun byId(id: String): QuestDefinition? = allKnown.firstOrNull { it.id == id }

    /** Ledger idempotency key for one quest reward: `quest:2026-12-25:win2`. */
    fun piesKey(date: String, questId: String): String = "quest:$date:$questId"

    /** Ledger idempotency key for the all-3 bonus: `quest:2026-12-25:all` (matches Economy.allDailiesKey). */
    fun bonusKey(date: String): String = "quest:$date:all"
}
