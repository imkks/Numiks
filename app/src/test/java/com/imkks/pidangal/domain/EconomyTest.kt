package com.imkks.pidangal.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EconomyTest {

    @Test
    fun `win pies scale 10 to 40 across tiers`() {
        assertEquals(10, Economy.winPies(1))
        assertEquals(40, Economy.winPies(8))
        val all = (1..8).map { Economy.winPies(it) }
        assertEquals(all.sorted(), all) // monotonic
        assertEquals(10, Economy.winPies(0)) // coerced
        assertEquals(40, Economy.winPies(99)) // coerced
    }

    @Test
    fun `fixed award amounts match plan`() {
        assertEquals(100, Economy.PLACEMENT_COMPLETE_PIES)
        assertEquals(15, Economy.QUEST_PIES)
        assertEquals(25, Economy.ALL_DAILIES_BONUS_PIES)
        assertEquals(100, Economy.TIER_UP_PIES)
    }

    @Test
    fun `loss and draw pay a little, help prices are beginner-affordable`() {
        // Difficulty report rows 18/20/21.
        assertEquals(4, Economy.LOSS_PIES)
        assertEquals(6, Economy.DRAW_PIES)
        assertTrue(Economy.LOSS_PIES < Economy.winPies(1)) // winning still pays more
        assertEquals(10, Economy.SEEDHI_HINT_COST_PIES)
        assertEquals(20, Economy.EXTRA_SKIP_COST_PIES)
        assertEquals(100, Economy.STREAK_SHIELD_COST_PIES)
        assertEquals(2, Economy.SEEDHI_CLUB1_SOLVE_PIES)
        assertEquals(5, Economy.DRILL_SET_PIES)
        assertEquals(15, Economy.DRILL_DAILY_PIES_CAP)
        assertEquals(0, Economy.DRILL_DAILY_PIES_CAP % Economy.DRILL_SET_PIES)
    }

    @Test
    fun `streak repair cost scales with the streak being restored`() {
        assertEquals(50, Economy.streakRepairCost(0))
        assertEquals(50, Economy.streakRepairCost(1))
        assertEquals(50, Economy.streakRepairCost(7))
        assertEquals(100, Economy.streakRepairCost(8))
        assertEquals(100, Economy.streakRepairCost(14))
        assertEquals(150, Economy.streakRepairCost(15))
        assertEquals(150, Economy.streakRepairCost(30))
        assertEquals(200, Economy.streakRepairCost(31))
        assertEquals(200, Economy.streakRepairCost(365))
        // Legacy constant remains the cap.
        assertEquals(Economy.STREAK_REPAIR_COST_PIES, Economy.streakRepairCost(10_000))
        // Monotonic non-decreasing.
        val costs = (0..400).map { Economy.streakRepairCost(it) }
        assertEquals(costs.sorted(), costs)
    }

    @Test
    fun `seedhi club1 and drill award keys are stable`() {
        val date = LocalDate.of(2026, 12, 27)
        assertEquals("seedhi:club1:L3:P2", Economy.seedhiClub1SolveKey("L3:P2"))
        assertEquals("drill:2026-12-27:set:abc", Economy.drillSetKey(date, "abc"))
        assertTrue(Economy.drillSetKey(date, "a") != Economy.drillSetKey(date, "b"))
        assertTrue(
            Economy.drillSetKey(date, "a") != Economy.drillSetKey(date.plusDays(1), "a"),
        )
    }

    @Test
    fun `xp for bout is score over 10 rounded plus win bonus`() {
        assertEquals(0, Economy.xpForBout(0, win = false))
        assertEquals(20, Economy.xpForBout(0, win = true))
        assertEquals(100, Economy.xpForBout(1000, win = false))
        assertEquals(120, Economy.xpForBout(1000, win = true))
        assertEquals(10, Economy.xpForBout(104, win = false)) // rounds down
        assertEquals(11, Economy.xpForBout(105, win = false)) // half up
        assertEquals(0, Economy.xpForBout(-50, win = false))
    }

    @Test
    fun `level curve values`() {
        assertEquals(0, Economy.xpForLevel(1))
        assertEquals(100, Economy.xpForLevel(2))
        assertEquals(283, Economy.xpForLevel(3)) // 100 * 2^1.5
        assertEquals(520, Economy.xpForLevel(4)) // 100 * 3^1.5
        assertEquals(800, Economy.xpForLevel(5)) // 100 * 4^1.5
        assertEquals(2700, Economy.xpForLevel(10)) // 100 * 9^1.5
    }

    @Test
    fun `levelForXp is the exact inverse of xpForLevel`() {
        assertEquals(1, Economy.levelForXp(0))
        assertEquals(1, Economy.levelForXp(99))
        assertEquals(2, Economy.levelForXp(100))
        assertEquals(2, Economy.levelForXp(282))
        assertEquals(3, Economy.levelForXp(283))
        for (level in 1..60) {
            val threshold = Economy.xpForLevel(level)
            assertEquals(level, Economy.levelForXp(threshold))
            if (level > 1) assertEquals(level - 1, Economy.levelForXp(threshold - 1))
        }
        // Monotonic over a sweep.
        var previous = 1
        for (xp in 0..20_000 step 37) {
            val level = Economy.levelForXp(xp)
            assertTrue(level >= previous)
            previous = level
        }
    }

    @Test
    fun `xp progress helpers`() {
        assertEquals(0, Economy.xpIntoLevel(100))
        assertEquals(50, Economy.xpIntoLevel(150))
        assertEquals(183, Economy.xpSpanOfLevel(100)) // 283 - 100
        assertEquals(0f, Economy.progressToNextLevel(100), 1e-6f)
        val mid = Economy.progressToNextLevel(191)
        assertTrue(mid in 0.49f..0.51f)
    }

    @Test
    fun `idempotency keys are stable and distinct`() {
        val date = LocalDate.of(2026, 12, 25)
        assertEquals("session:abc-123:win", Economy.sessionWinKey("abc-123"))
        assertEquals("quest:2026-12-25:q1", Economy.questKey(date, "q1"))
        assertEquals("quest:2026-12-25:all", Economy.allDailiesKey(date))
        assertEquals("placement:complete", Economy.placementKey())
        assertEquals("tierup:amateur-i", Economy.tierUpKey("Amateur I"))
        assertEquals("tierup:grand-master-iii", Economy.tierUpKey("Grand Master III"))
        assertEquals("tierup:goated", Economy.tierUpKey("Goated"))

        // Same inputs -> same key (double-claim impossible); different
        // session/date/quest/band -> different key.
        assertEquals(Economy.questKey(date, "q1"), Economy.questKey(date, "q1"))
        val keys = setOf(
            Economy.sessionWinKey("s1"),
            Economy.sessionWinKey("s2"),
            Economy.questKey(date, "q1"),
            Economy.questKey(date, "q2"),
            Economy.questKey(date.plusDays(1), "q1"),
            Economy.allDailiesKey(date),
            Economy.placementKey(),
            Economy.tierUpKey("Novice"),
            Economy.tierUpKey("Amateur I"),
        )
        assertEquals(9, keys.size)
        // Tier-up key is date-free: re-climbing a band never re-pays.
        assertEquals(Economy.tierUpKey("Expert II"), Economy.tierUpKey("Expert II"))
    }
}
