package com.imkks.pidangal.games.bots

import com.imkks.pidangal.domain.Rating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BotSimulatorTest {

    @Test
    fun `tier table matches plan and rating anchors`() {
        assertEquals(8, BotProfile.TIERS.size)
        assertEquals(
            listOf("Chotu", "Munna", "Sheru", "Bheem", "Arjun", "Vikram", "Sultan", "Goated"),
            BotProfile.TIERS.map { it.name },
        )
        assertEquals(Rating.BOT_TIER_ANCHORS, BotProfile.TIERS.map { it.rating })
        assertEquals(
            listOf(6000L, 4800L, 3900L, 3200L, 2700L, 2300L, 1900L, 1500L),
            BotProfile.TIERS.map { it.medianSolveMs },
        )
        assertEquals(
            listOf(0.78, 0.84, 0.88, 0.91, 0.93, 0.95, 0.97, 0.985),
            BotProfile.TIERS.map { it.accuracy },
        )
        // Every strength dimension strictly improves with tier.
        for (i in 1 until BotProfile.TIERS.size) {
            val prev = BotProfile.TIERS[i - 1]
            val curr = BotProfile.TIERS[i]
            assertEquals(prev.tier + 1, curr.tier)
            assertTrue(curr.rating > prev.rating)
            assertTrue(curr.medianSolveMs < prev.medianSolveMs)
            assertTrue(curr.accuracy > prev.accuracy)
            assertTrue(curr.memoryRecall > prev.memoryRecall)
        }
        assertEquals(BotProfile.TIERS[0], BotProfile.forTier(1))
        assertEquals(BotProfile.TIERS[7], BotProfile.forTier(8))
        assertEquals(BotProfile.TIERS[7], BotProfile.forTier(99))
    }

    @Test
    fun `deterministic for a given seed`() {
        val profile = BotProfile.forTier(5)
        val a = BotSimulator(seed = 42L, profile = profile)
        val b = BotSimulator(seed = 42L, profile = profile)
        assertEquals(
            List(200) { a.nextSolveMs() to a.willAnswerCorrectly() },
            List(200) { b.nextSolveMs() to b.willAnswerCorrectly() },
        )
        val scheduleA = BotSimulator(7L, profile).schedule(60_000, parMs = 2000)
        val scheduleB = BotSimulator(7L, profile).schedule(60_000, parMs = 2000)
        assertEquals(scheduleA, scheduleB)
        // Different seed, (almost certainly) different stream.
        val c = BotSimulator(seed = 43L, profile = profile)
        val d = BotSimulator(seed = 42L, profile = profile)
        assertTrue(List(50) { c.nextSolveMs() } != List(50) { d.nextSolveMs() })
    }

    @Test
    fun `solve time median approximates tier median over 20k draws`() {
        for (profile in BotProfile.TIERS) {
            val sim = BotSimulator(seed = 1234L, profile = profile)
            val draws = LongArray(20_000) { sim.nextSolveMs() }.sortedArray()
            val median = draws[draws.size / 2].toDouble()
            val ratio = median / profile.medianSolveMs
            assertTrue(
                "${profile.name} median $median vs ${profile.medianSolveMs} (ratio $ratio)",
                ratio in 0.92..1.08,
            )
            assertTrue(draws.first() >= BotSimulator.MIN_SOLVE_MS)
            assertTrue(draws.last() <= BotSimulator.MAX_SOLVE_MS)
        }
    }

    @Test
    fun `accuracy approximates tier accuracy over 20k rolls`() {
        for (profile in BotProfile.TIERS) {
            val sim = BotSimulator(seed = 987L, profile = profile)
            val correct = (1..20_000).count { sim.willAnswerCorrectly() }
            val observed = correct / 20_000.0
            assertTrue(
                "${profile.name} accuracy $observed vs ${profile.accuracy}",
                kotlin.math.abs(observed - profile.accuracy) < 0.015,
            )
        }
    }

    @Test
    fun `schedule is a sane race timeline`() {
        val profile = BotProfile.forTier(4) // Bheem, median 3.2s
        val events = BotSimulator(seed = 2026L, profile = profile)
            .schedule(durationMs = 60_000, parMs = 2200)
        assertTrue(events.isNotEmpty())
        // Roughly 60s / ~3.5s mean ≈ 17 answers; allow wide bounds.
        assertTrue("events=${events.size}", events.size in 8..30)
        var previousAt = 0L
        var runningTotal = 0
        for (event in events) {
            assertTrue(event.atMs > previousAt)
            assertTrue(event.atMs <= 60_000)
            assertEquals(event.atMs - previousAt, event.solveMs)
            if (event.correct) assertTrue(event.points > 0) else assertEquals(0, event.points)
            runningTotal += event.points
            assertEquals(runningTotal, event.cumulativeScore)
            previousAt = event.atMs
        }
    }

    @Test
    fun `stronger tier outscores weaker tier on average`() {
        fun averageScore(tier: Int): Double =
            (1L..40L).map { seed ->
                BotSimulator(seed, BotProfile.forTier(tier))
                    .schedule(60_000, parMs = 2000)
                    .lastOrNull()?.cumulativeScore ?: 0
            }.average()

        val chotu = averageScore(1)
        val bheem = averageScore(4)
        val goated = averageScore(8)
        assertTrue("chotu=$chotu bheem=$bheem goated=$goated", chotu < bheem && bheem < goated)
    }
}
