package com.imkks.pidangal.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RatingTest {

    @Test
    fun `expected score known values`() {
        assertEquals(0.5, Rating.expectedScore(1500, 1500), 1e-9)
        // 400 points up: 10/11.
        assertEquals(10.0 / 11.0, Rating.expectedScore(1900, 1500), 1e-9)
        assertEquals(1.0 / 11.0, Rating.expectedScore(1500, 1900), 1e-9)
        // Symmetry: expected(a,b) + expected(b,a) == 1.
        assertEquals(
            1.0,
            Rating.expectedScore(1730, 2210) + Rating.expectedScore(2210, 1730),
            1e-9,
        )
    }

    @Test
    fun `k factor steps`() {
        assertEquals(40, Rating.kFactor(0))
        assertEquals(40, Rating.kFactor(4))
        assertEquals(24, Rating.kFactor(5))
        assertEquals(24, Rating.kFactor(29))
        assertEquals(16, Rating.kFactor(30))
        assertEquals(16, Rating.kFactor(500))
    }

    @Test
    fun `delta known values`() {
        // Even match, placement K=40: win +20, draw 0, loss -20.
        assertEquals(20.0, Rating.delta(1500, 1500, gamesPlayed = 0, scoreFraction = 1.0), 1e-9)
        assertEquals(0.0, Rating.delta(1500, 1500, gamesPlayed = 0, scoreFraction = 0.5), 1e-9)
        assertEquals(-20.0, Rating.delta(1500, 1500, gamesPlayed = 0, scoreFraction = 0.0), 1e-9)
        // Established player (K=16) beating a 400-higher bot: 16 * (1 - 1/11).
        assertEquals(
            16.0 * 10.0 / 11.0,
            Rating.delta(1500, 1900, gamesPlayed = 40, scoreFraction = 1.0),
            1e-9,
        )
        // Losing to a much weaker bot costs almost the full K.
        val loss = Rating.delta(1900, 1500, gamesPlayed = 10, scoreFraction = 0.0)
        assertEquals(24.0 * -10.0 / 11.0, loss, 1e-9)
    }

    @Test
    fun `new rating rounds and floors at zero`() {
        assertEquals(1520, Rating.newRating(1500, 1500, 0, 1.0))
        assertEquals(1480, Rating.newRating(1500, 1500, 0, 0.0))
        // Losing an even-ish bout from rating 5 would take it negative; floored.
        assertEquals(0, Rating.newRating(5, 0, 0, 0.0))
        // Losing to a far stronger bot costs ~nothing.
        assertEquals(5, Rating.newRating(5, 3200, 0, 0.0))
    }

    @Test
    fun `band table is exactly the recovered ladder`() {
        val expected = listOf(
            0 to "Rookie", 1000 to "Novice",
            1200 to "Amateur I", 1300 to "Amateur II", 1500 to "Amateur III",
            1600 to "Expert I", 1700 to "Expert II", 1900 to "Expert III",
            2000 to "Candidate I", 2100 to "Candidate II", 2300 to "Candidate III",
            2500 to "Master I", 2600 to "Master II", 2800 to "Master III",
            3000 to "Grand Master I", 3200 to "Grand Master II", 3400 to "Grand Master III",
            3500 to "Goated",
        )
        assertEquals(expected, Rating.BANDS.map { it.minRating to it.name })
    }

    @Test
    fun `band edges`() {
        assertEquals("Rookie", Rating.bandFor(0).name)
        assertEquals("Rookie", Rating.bandFor(999).name)
        assertEquals("Novice", Rating.bandFor(1000).name)
        assertEquals("Novice", Rating.bandFor(1199).name)
        assertEquals("Amateur I", Rating.bandFor(1200).name)
        assertEquals("Grand Master III", Rating.bandFor(3499).name)
        assertEquals("Goated", Rating.bandFor(3500).name)
        assertEquals("Goated", Rating.bandFor(9999).name)
        assertEquals("Rookie", Rating.bandFor(-50).name)
    }

    @Test
    fun `next band and progress`() {
        assertEquals("Novice", Rating.nextBand(999)?.name)
        assertEquals("Amateur I", Rating.nextBand(1000)?.name)
        assertNull(Rating.nextBand(3500))
        assertNull(Rating.nextBand(4000))

        assertEquals(0f, Rating.progressInBand(1000), 1e-6f)
        assertEquals(0.5f, Rating.progressInBand(1100), 1e-6f) // Novice 1000..1200
        assertEquals(0.99f, Rating.progressInBand(1198), 1e-6f)
        assertEquals(1f, Rating.progressInBand(3500), 1e-6f)
        assertTrue(Rating.progressInBand(500) in 0f..1f)
    }

    @Test
    fun `recommended bot tier is nearest anchor, ties go lower`() {
        assertEquals(0, Rating.recommendedBotTierIndex(0))
        assertEquals(0, Rating.recommendedBotTierIndex(800))
        assertEquals(0, Rating.recommendedBotTierIndex(950)) // midpoint 800/1100
        assertEquals(1, Rating.recommendedBotTierIndex(951))
        assertEquals(4, Rating.recommendedBotTierIndex(2000))
        assertEquals(7, Rating.recommendedBotTierIndex(3200))
        assertEquals(7, Rating.recommendedBotTierIndex(4000))
        assertEquals(1, Rating.recommendedBotTier(800))
        assertEquals(8, Rating.recommendedBotTier(3200))
    }
}
