package com.imkks.pidangal.domain

import java.time.LocalDate

/**
 * Daily-streak math over sets of qualified dates (plan §4.8).
 *
 * A day qualifies with any rated bout, any Seedhi level, or a 5-minute drill
 * day (see [qualifiesDay]). A streak shield auto-applies to a missed day:
 * callers pass the dates a shield covered as [shieldDates] and those days
 * count as covered for streak purposes (they are not "qualified" days for
 * any other purpose). All functions are pure; "today" is always injected.
 */
object Streak {

    /** Milestone streak lengths that pay Pies (plan §4.8). */
    val MILESTONE_DAYS: List<Int> =
        listOf(1, 3, 7, 14, 30, 50, 100, 150, 200, 300, 365, 700)

    /** Drill minutes in a day that qualify the day on their own. */
    const val DRILL_MINUTES_TO_QUALIFY = 5

    /** A shield is earned every this many streak days. */
    const val SHIELD_EARN_INTERVAL_DAYS = 7

    /** Maximum shields held at once; earning beyond the cap is wasted. */
    const val MAX_SHIELDS = 2

    /**
     * Pies paid when a streak first reaches [day]. Plan §4.8 fixes
     * 7→50, 30→150, 100→500, 365→1500; the rest interpolate the same curve.
     * Non-milestone days pay 0.
     */
    fun milestonePies(day: Int): Int = when (day) {
        1 -> 10
        3 -> 25
        7 -> 50
        14 -> 75
        30 -> 150
        50 -> 250
        100 -> 500
        150 -> 700
        200 -> 900
        300 -> 1200
        365 -> 1500
        700 -> 3000
        else -> 0
    }

    fun isMilestone(day: Int): Boolean = day in MILESTONE_DAYS

    /** Smallest milestone strictly greater than [currentStreak], or null past 700. */
    fun nextMilestone(currentStreak: Int): Int? =
        MILESTONE_DAYS.firstOrNull { it > currentStreak }

    /** Milestones reached by a streak of [streakDays] (for backfill/display). */
    fun milestonesReached(streakDays: Int): List<Int> =
        MILESTONE_DAYS.filter { it <= streakDays }

    /** Whether a day's activity qualifies it for the streak (plan §4.8). */
    fun qualifiesDay(ratedBouts: Int, seedhiLevels: Int, drillMinutes: Int): Boolean =
        ratedBouts > 0 || seedhiLevels > 0 || drillMinutes >= DRILL_MINUTES_TO_QUALIFY

    fun hasQualifiedOn(qualifiedDates: Set<LocalDate>, date: LocalDate): Boolean =
        date in qualifiedDates

    /**
     * Current streak length in days.
     *
     * Counts consecutive covered days (qualified ∪ shield-covered) ending
     * today, or ending yesterday if today is not covered yet — an
     * as-yet-unplayed today does not break the streak. Returns 0 when
     * neither today nor yesterday is covered. Future dates are ignored.
     */
    fun currentStreak(
        qualifiedDates: Set<LocalDate>,
        today: LocalDate,
        shieldDates: Set<LocalDate> = emptySet(),
    ): Int {
        val covered = coveredDates(qualifiedDates, shieldDates)
        var day = if (today in covered) today else today.minusDays(1)
        if (day !in covered) return 0
        var count = 0
        while (day in covered) {
            count++
            day = day.minusDays(1)
        }
        return count
    }

    /** Longest run of consecutive covered days anywhere in the sets. */
    fun longestStreak(
        qualifiedDates: Set<LocalDate>,
        shieldDates: Set<LocalDate> = emptySet(),
    ): Int {
        val covered = coveredDates(qualifiedDates, shieldDates).sorted()
        if (covered.isEmpty()) return 0
        var best = 1
        var run = 1
        for (i in 1 until covered.size) {
            run = if (covered[i] == covered[i - 1].plusDays(1)) run + 1 else 1
            if (run > best) best = run
        }
        return best
    }

    /**
     * True when the streak is alive but today is not yet qualified — the
     * "play today to keep your streak" state. A shield already covering
     * today means it is not at risk.
     */
    fun isAtRisk(
        qualifiedDates: Set<LocalDate>,
        today: LocalDate,
        shieldDates: Set<LocalDate> = emptySet(),
    ): Boolean {
        if (today in qualifiedDates || today in shieldDates) return false
        return currentStreak(qualifiedDates, today, shieldDates) > 0
    }

    // ---- Shields ----------------------------------------------------------

    /** True when reaching [streakDay] (the new streak length) earns a shield. */
    fun earnsShieldOnDay(streakDay: Int): Boolean =
        streakDay > 0 && streakDay % SHIELD_EARN_INTERVAL_DAYS == 0

    /** Total shields earned over an unbroken streak of [streakLength] days. */
    fun shieldsEarnedTotal(streakLength: Int): Int =
        if (streakLength <= 0) 0 else streakLength / SHIELD_EARN_INTERVAL_DAYS

    /**
     * Shields held after reaching [streakDay]: +1 on an earn day, capped at
     * [MAX_SHIELDS] (earning while full is wasted, per plan §4.8 hold max 2).
     */
    fun grantShieldIfEarned(streakDay: Int, shieldsHeld: Int): Int {
        val held = shieldsHeld.coerceIn(0, MAX_SHIELDS)
        return if (earnsShieldOnDay(streakDay)) (held + 1).coerceAtMost(MAX_SHIELDS) else held
    }

    private fun coveredDates(
        qualifiedDates: Set<LocalDate>,
        shieldDates: Set<LocalDate>,
    ): Set<LocalDate> = if (shieldDates.isEmpty()) qualifiedDates else qualifiedDates + shieldDates
}
