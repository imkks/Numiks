package com.imkks.pidangal.data

/**
 * Daily quest definitions (plan §4.8: 3 quests, 15 Pies each, +25 bonus for
 * all three).
 *
 * Deviation note: the original daily set included a Seedhi/SNAC quest, but
 * Pi Seedhi gameplay is not built in Batch 2, so that slot is
 * [SPRINT_1500] — honest and trackable from Sprint sessions today. Swap it
 * back when the Seedhi ladder ships.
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

    /** Sprint score that completes [SPRINT_1500] in a single bout. */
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

    val SPRINT_1500 = QuestDefinition(
        id = "sprint1500",
        title = "Score 1500+ in Sprint",
        target = 1,
    )

    /** The 3 quests seeded for every local date. */
    val all: List<QuestDefinition> = listOf(WIN_2, PLAY_3, SPRINT_1500)

    fun byId(id: String): QuestDefinition? = all.firstOrNull { it.id == id }

    /** Ledger idempotency key for one quest reward: `quest:2026-12-25:win2`. */
    fun piesKey(date: String, questId: String): String = "quest:$date:$questId"

    /** Ledger idempotency key for the all-3 bonus: `questbonus:2026-12-25`. */
    fun bonusKey(date: String): String = "questbonus:$date"
}
