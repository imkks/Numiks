package com.imkks.pidangal.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreakTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 25)

    private fun daysAgo(vararg offsets: Int): Set<LocalDate> =
        offsets.map { today.minusDays(it.toLong()) }.toSet()

    @Test
    fun `milestone table and pies`() {
        assertEquals(
            listOf(1, 3, 7, 14, 30, 50, 100, 150, 200, 300, 365, 700),
            Streak.MILESTONE_DAYS,
        )
        // Plan-fixed amounts.
        assertEquals(50, Streak.milestonePies(7))
        assertEquals(150, Streak.milestonePies(30))
        assertEquals(500, Streak.milestonePies(100))
        assertEquals(1500, Streak.milestonePies(365))
        // Non-milestones pay nothing; every milestone pays something.
        assertEquals(0, Streak.milestonePies(2))
        assertEquals(0, Streak.milestonePies(0))
        assertTrue(Streak.MILESTONE_DAYS.all { Streak.milestonePies(it) > 0 })
        assertTrue(Streak.isMilestone(30))
        assertFalse(Streak.isMilestone(31))
        assertEquals(3, Streak.nextMilestone(1))
        assertEquals(7, Streak.nextMilestone(3))
        assertNull(Streak.nextMilestone(700))
        assertEquals(listOf(1, 3, 7), Streak.milestonesReached(10))
    }

    @Test
    fun `qualifies day rules`() {
        assertTrue(Streak.qualifiesDay(ratedBouts = 1, seedhiLevels = 0, drillMinutes = 0))
        assertTrue(Streak.qualifiesDay(ratedBouts = 0, seedhiLevels = 1, drillMinutes = 0))
        assertTrue(Streak.qualifiesDay(ratedBouts = 0, seedhiLevels = 0, drillMinutes = 5))
        assertFalse(Streak.qualifiesDay(ratedBouts = 0, seedhiLevels = 0, drillMinutes = 4))
        assertFalse(Streak.qualifiesDay(ratedBouts = 0, seedhiLevels = 0, drillMinutes = 0))
    }

    @Test
    fun `current streak counts consecutive days ending today`() {
        assertEquals(0, Streak.currentStreak(emptySet(), today))
        assertEquals(1, Streak.currentStreak(daysAgo(0), today))
        assertEquals(4, Streak.currentStreak(daysAgo(0, 1, 2, 3), today))
        // Gap stops the count.
        assertEquals(2, Streak.currentStreak(daysAgo(0, 1, 3, 4), today))
    }

    @Test
    fun `unplayed today does not break the streak`() {
        assertEquals(3, Streak.currentStreak(daysAgo(1, 2, 3), today))
        assertTrue(Streak.isAtRisk(daysAgo(1, 2, 3), today))
        assertFalse(Streak.isAtRisk(daysAgo(0, 1, 2), today))
    }

    @Test
    fun `missed day breaks the streak`() {
        // Last qualified 2 days ago: streak is dead.
        assertEquals(0, Streak.currentStreak(daysAgo(2, 3, 4), today))
        assertFalse(Streak.isAtRisk(daysAgo(2, 3, 4), today))
    }

    @Test
    fun `shield bridges a missed day`() {
        // Qualified today and 2 days ago; shield covered yesterday.
        val qualified = daysAgo(0, 2, 3)
        val shields = daysAgo(1)
        assertEquals(4, Streak.currentStreak(qualified, today, shields))
        // Without the shield the same history is a 1-day streak.
        assertEquals(1, Streak.currentStreak(qualified, today))
        // Shield covering today: streak alive, not at risk.
        assertEquals(3, Streak.currentStreak(daysAgo(1, 2), today, daysAgo(0)))
        assertFalse(Streak.isAtRisk(daysAgo(1, 2), today, daysAgo(0)))
        // Two shielded gaps in one run.
        assertEquals(
            6,
            Streak.currentStreak(daysAgo(0, 2, 4, 5), today, daysAgo(1, 3)),
        )
    }

    @Test
    fun `future dates do not inflate the streak`() {
        val qualified = daysAgo(0, 1) + today.plusDays(1)
        assertEquals(2, Streak.currentStreak(qualified, today))
    }

    @Test
    fun `longest streak`() {
        assertEquals(0, Streak.longestStreak(emptySet()))
        assertEquals(1, Streak.longestStreak(daysAgo(5)))
        assertEquals(4, Streak.longestStreak(daysAgo(0, 1, 5, 6, 7, 8, 20)))
        assertEquals(5, Streak.longestStreak(daysAgo(0, 1, 3, 4), daysAgo(2)))
    }

    @Test
    fun `shield earn every 7 days capped at 2`() {
        assertFalse(Streak.earnsShieldOnDay(0))
        assertFalse(Streak.earnsShieldOnDay(6))
        assertTrue(Streak.earnsShieldOnDay(7))
        assertTrue(Streak.earnsShieldOnDay(14))
        assertFalse(Streak.earnsShieldOnDay(15))

        assertEquals(0, Streak.shieldsEarnedTotal(6))
        assertEquals(1, Streak.shieldsEarnedTotal(7))
        assertEquals(2, Streak.shieldsEarnedTotal(20))
        assertEquals(0, Streak.shieldsEarnedTotal(0))

        assertEquals(1, Streak.grantShieldIfEarned(streakDay = 7, shieldsHeld = 0))
        assertEquals(2, Streak.grantShieldIfEarned(streakDay = 14, shieldsHeld = 1))
        // Cap: earning while full is wasted.
        assertEquals(2, Streak.grantShieldIfEarned(streakDay = 21, shieldsHeld = 2))
        // No earn, no change.
        assertEquals(1, Streak.grantShieldIfEarned(streakDay = 8, shieldsHeld = 1))
        assertEquals(0, Streak.grantShieldIfEarned(streakDay = 8, shieldsHeld = 0))
    }
}
