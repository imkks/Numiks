package com.imkks.pidangal.games.bots

import com.imkks.pidangal.domain.Rating
import com.imkks.pidangal.games.sprint.SprintScoring
import org.junit.Assert.assertTrue
import org.junit.Test

/** Batch 4 balance: scripted player with a tier's skill vs each bot tier. */
class BalanceSimulationTest {

    private fun winRate(playerTier: Int, botTier: Int, bouts: Int = 300): Double {
        val player = BotProfile.forTier(playerTier)
        val bot = BotProfile.forTier(botTier)
        val par = SprintScoring.parMsFor(player.rating)
        var wins = 0.0
        for (seed in 1..bouts) {
            val pScore = BotSimulator(seed * 7919L, player).schedule(60_000, par).lastOrNull()?.cumulativeScore ?: 0
            val bScore = BotSimulator(seed * 104729L, bot).schedule(60_000, par).lastOrNull()?.cumulativeScore ?: 0
            wins += when { pScore > bScore -> 1.0; pScore == bScore -> 0.5; else -> 0.0 }
        }
        return wins / bouts
    }

    @Test fun `mirror match is roughly even`() {
        for (tier in 1..8) {
            val rate = winRate(tier, tier)
            assertTrue("tier $tier mirror win rate $rate", rate in 0.35..0.65)
        }
    }

    @Test fun `win rate falls as bot tier rises`() {
        val rates = (1..8).map { winRate(4, it, bouts = 200) }
        assertTrue("rates $rates", rates.first() > 0.8)
        assertTrue("rates $rates", rates.last() < 0.2)
        for (i in 1 until rates.size) {
            assertTrue("monotonic-ish $rates", rates[i] <= rates[i - 1] + 0.08)
        }
    }

    @Test fun `recommended tier gives a contestable bout`() {
        for (rating in listOf(900, 1200, 1500, 1800, 2100, 2500, 3000)) {
            val tier = Rating.recommendedBotTier(rating)
            assertTrue("rating $rating tier $tier", kotlin.math.abs(BotProfile.forTier(tier).rating - rating) <= 300)
        }
    }

    @Test fun `placement elo moves toward true skill`() {
        // Player truly at 2000, starts 1200, plays recommended bot, wins with
        // Elo-true probability; rating should climb materially in 5 games when winning.
        var rating = 1200
        var wins = 0
        repeat(5) { game ->
            val tier = (Rating.recommendedBotTier(rating) + wins).coerceIn(1, 8)
            val bot = BotProfile.forTier(tier)
            rating = Rating.newRating(rating, bot.rating, game, 1.0)
            wins++
        }
        assertTrue("all-win placement rating $rating", rating > 1350)
    }
}
