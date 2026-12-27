package com.imkks.pidangal.games.bots

import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.domain.Rating
import com.imkks.pidangal.domain.WarmUp
import com.imkks.pidangal.domain.placementTier
import com.imkks.pidangal.games.blitz.AbilityPar
import com.imkks.pidangal.games.blitz.AbilityPreset
import com.imkks.pidangal.games.blitz.AbilitySession
import com.imkks.pidangal.games.blitz.BlitzScoring
import com.imkks.pidangal.games.blitz.FastestFingerSession
import com.imkks.pidangal.games.blitz.FastestFingerWinner
import com.imkks.pidangal.games.sprint.Preset
import com.imkks.pidangal.games.sprint.SprintScoring
import com.imkks.pidangal.games.sprint.SprintSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt
import kotlin.random.Random

/** Batch 4 balance: scripted player with a tier's skill vs each bot tier. */
class BalanceSimulationTest {

    private fun winRate(playerTier: Int, botTier: Int, bouts: Int = 300): Double {
        val player = BotProfile.forTier(playerTier)
        val bot = BotProfile.forTier(botTier)
        val par = SprintScoring.botParMsFor(player.rating)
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
        // All-win placement under placementTier (row 2) escalates
        // Tier 1 -> 5 and the rating climbs materially from 1000.
        var rating = 1000
        var wins = 0
        repeat(5) { game ->
            val tier = placementTier(wins, 0)
            val bot = BotProfile.forTier(tier)
            rating = Rating.newRating(rating, bot.rating, game, 1.0)
            wins++
        }
        assertTrue("all-win placement rating $rating", rating >= 1100)
    }

    // -- Beginner fixture (difficulty report row 22) -------------------------
    //
    // Balance was previously validated bot-vs-bot only, which is how a
    // first-day player ended up winning 15-21% against the first-faced
    // bot. This fixture scripts a casual first-day beginner and asserts
    // the tuned package (start band-1 content, row 6 Ability gating +
    // bot scale 1.8, row 8 Fastest Finger bot scale/ties, row 9 par
    // fairness) keeps them in a winnable-but-real contest:
    // 65-85% vs Tier 1 (Chotu, the first/weakest bot) and >= 35% vs
    // Tier 2 (Munna) in Sprint / Ability / Fastest Finger.
    //
    // Beginner model [inferred, documented so it can be re-fit from
    // real first-bout data]: log-normal solve times (sigma 0.45, same
    // shape as bots), per-preset median/accuracy below. Sprint band-1
    // medians 4.8s ADD / 5.3s SUB at 85/83% — smaller operands than the
    // report's band-2 model (5.5/6.0s) but still phone-keypad entry by
    // someone who has never seen the UI. Ability adds unfamiliar-preset
    // costs (HCF 11s/50%, MOD 9.5s/55%, ROOT 8s/60%...). Fastest Finger
    // adds race hesitation (+0.8s) and rushing (-7pp accuracy) vs the
    // same content self-paced. Band-2 tables (for the Easy-vs-Standard
    // comparison) use the report's band-2 medians. Pre-simulated in
    // Python from the same constants: Sprint ~80%/~42%, Ability
    // ~75%/~47%, Fastest Finger ~79%/~50% vs Tier 1/Tier 2.
    // Deterministic seeds; N=1000 bouts per cell (SE ~1.3pp).

    private data class BeginnerPreset(val medianMs: Long, val accuracy: Double)

    private fun gaussian(rng: Random): Double {
        val u1 = 1.0 - rng.nextDouble()
        val u2 = rng.nextDouble()
        return sqrt(-2.0 * ln(u1)) * cos(2.0 * PI * u2)
    }

    private fun beginnerSolveMs(rng: Random, preset: BeginnerPreset): Long =
        (preset.medianMs * exp(0.45 * gaussian(rng))).toLong()
            .coerceIn(500L, 30_000L)

    private val sprintBand1 = mapOf(
        Preset.ADD to BeginnerPreset(4_800, 0.85),
        Preset.SUB to BeginnerPreset(5_300, 0.83),
        Preset.MULT to BeginnerPreset(6_500, 0.75),
        Preset.DIV to BeginnerPreset(7_000, 0.70),
        Preset.MIXED to BeginnerPreset(8_000, 0.65),
    )
    private val sprintBand2 = mapOf(
        Preset.ADD to BeginnerPreset(5_500, 0.85),
        Preset.SUB to BeginnerPreset(6_000, 0.83),
        Preset.MULT to BeginnerPreset(6_500, 0.82),
        Preset.DIV to BeginnerPreset(7_500, 0.75),
        Preset.MIXED to BeginnerPreset(8_500, 0.70),
    )
    private val fastestBand1 = mapOf(
        Preset.ADD to BeginnerPreset(5_600, 0.78),
        Preset.SUB to BeginnerPreset(6_100, 0.76),
        Preset.MULT to BeginnerPreset(7_300, 0.70),
        Preset.DIV to BeginnerPreset(7_800, 0.65),
        Preset.MIXED to BeginnerPreset(8_800, 0.60),
    )
    private val fastestBand2 = mapOf(
        Preset.ADD to BeginnerPreset(6_300, 0.78),
        Preset.SUB to BeginnerPreset(6_800, 0.76),
        Preset.MULT to BeginnerPreset(7_300, 0.75),
        Preset.DIV to BeginnerPreset(8_300, 0.68),
        Preset.MIXED to BeginnerPreset(9_300, 0.63),
    )
    private val abilityBand1 = mapOf(
        AbilityPreset.ADDSUB to BeginnerPreset(5_500, 0.82),
        AbilityPreset.MULT to BeginnerPreset(6_500, 0.75),
        AbilityPreset.DIV to BeginnerPreset(7_000, 0.70),
        AbilityPreset.HCF to BeginnerPreset(11_000, 0.50),
        AbilityPreset.LCM to BeginnerPreset(12_000, 0.45),
        AbilityPreset.ROOT to BeginnerPreset(8_000, 0.60),
        AbilityPreset.EXPO to BeginnerPreset(7_000, 0.65),
        AbilityPreset.SOS to BeginnerPreset(11_000, 0.50),
        AbilityPreset.PF to BeginnerPreset(14_000, 0.40),
        AbilityPreset.MOD to BeginnerPreset(9_500, 0.55),
    )
    private val abilityBand2 = abilityBand1.mapValues { (_, preset) ->
        BeginnerPreset(
            (preset.medianMs * 1.15).toLong(),
            (preset.accuracy - 0.03).coerceAtLeast(0.30),
        )
    }

    private fun sprintBout(
        seed: Long,
        rating: Int,
        botTier: Int,
        difficulty: BoutDifficulty,
        table: Map<Preset, BeginnerPreset>,
    ): Double {
        val session = SprintSession(rating = rating, seed = seed, difficulty = difficulty)
        val rng = Random(seed xor 0xBEEFL)
        var atMs = 0L
        while (atMs < 60_000L) {
            val preset = table.getValue(session.currentQuestion.preset)
            atMs += beginnerSolveMs(rng, preset)
            if (atMs > 60_000L) break
            val correct = rng.nextDouble() < preset.accuracy
            session.submit(
                if (correct) session.currentQuestion.answer
                else session.currentQuestion.answer + 1,
                atMs,
            )
        }
        val botScore = BotSimulator(seed xor 0x5DEECE66DL, BotProfile.forTier(botTier))
            .schedule(60_000, session.parMs)
            .lastOrNull()?.cumulativeScore ?: 0
        return when {
            session.score > botScore -> 1.0
            session.score == botScore -> 0.5
            else -> 0.0
        }
    }

    private fun abilityBout(
        seed: Long,
        rating: Int,
        botTier: Int,
        difficulty: BoutDifficulty,
        table: Map<AbilityPreset, BeginnerPreset>,
    ): Double {
        val session = AbilitySession(rating = rating, seed = seed, difficulty = difficulty)
        val rng = Random(seed xor 0xCAFE1L)
        var atMs = 0L
        while (atMs < 90_000L) {
            val preset = table.getValue(session.currentQuestion.preset)
            atMs += beginnerSolveMs(rng, preset)
            if (atMs > 90_000L) break
            val correct = rng.nextDouble() < preset.accuracy
            session.submit(
                if (correct) session.currentQuestion.answer
                else session.currentQuestion.answer + 1,
                atMs,
            )
        }
        val botScore = BotSimulator(seed xor 0x5DEECE66DL, BotProfile.forTier(botTier))
            .schedule(
                durationMs = 90_000L,
                parMs = AbilityPar.botParMsFor(session.contentRating),
                basePoints = BlitzScoring.ABILITY_BASE_POINTS,
                solveScale = BlitzScoring.ABILITY_BOT_SOLVE_SCALE,
            )
            .lastOrNull()?.cumulativeScore ?: 0
        return when {
            session.score > botScore -> 1.0
            session.score == botScore -> 0.5
            else -> 0.0
        }
    }

    private fun fastestBout(
        seed: Long,
        rating: Int,
        botTier: Int,
        difficulty: BoutDifficulty,
        table: Map<Preset, BeginnerPreset>,
    ): Double {
        val session = FastestFingerSession(
            rating = rating, seed = seed,
            botProfile = BotProfile.forTier(botTier),
            difficulty = difficulty,
        )
        val rng = Random(seed xor 0xF17E5L)
        var guard = 0
        while (!session.isFinished && guard++ < 500) {
            val index = session.questionIndex
            val preset = table.getValue(session.currentQuestion.preset)
            val playerAtMs = session.questionShownAtMs + beginnerSolveMs(rng, preset)
            val playerCorrect = rng.nextDouble() < preset.accuracy
            val answer = session.currentQuestion.answer
            // Let bot/timeout events land first (ties per engine rules).
            val advanceLimit = if (session.tiesToPlayer) playerAtMs - 1 else playerAtMs
            if (advanceLimit > session.questionShownAtMs) {
                session.advanceTo(minOf(advanceLimit, 60_000L))
            }
            if (session.isFinished) break
            if (session.questionIndex != index) continue // bot/expired; re-aim
            if (playerAtMs > 60_000L) {
                session.advanceTo(60_000L)
                break
            }
            val verdict = session.submit(
                if (playerCorrect) answer else answer + 1,
                playerAtMs,
            )
            if (!verdict.questionResolved && !session.isFinished &&
                session.questionIndex == index
            ) {
                // Player locked out (or bot already was): resolve the
                // question via the bot event / per-question timeout.
                session.advanceTo(minOf(session.questionDeadlineMs(), 60_000L))
                if (!session.isFinished && session.questionIndex == index) {
                    session.advanceTo(60_000L)
                }
            }
        }
        val result = session.result()
        return when (result.winner) {
            FastestFingerWinner.PLAYER -> 1.0
            FastestFingerWinner.DRAW -> 0.5
            FastestFingerWinner.BOT -> 0.0
        }
    }

    private fun beginnerWinRate(
        bouts: Int = 1000,
        bout: (Long) -> Double,
    ): Double {
        var wins = 0.0
        for (i in 1..bouts) {
            wins += bout(i * 1_000_003L + 17L)
        }
        return wins / bouts
    }

    @Test
    fun `beginner fixture - sprint winnable vs tier 1, contestable vs tier 2`() {
        // New-player defaults: rating 1000 (band-1 content), Standard.
        val vsTier1 = beginnerWinRate { seed ->
            sprintBout(seed, 1000, botTier = 1, BoutDifficulty.STANDARD, sprintBand1)
        }
        val vsTier2 = beginnerWinRate { seed ->
            sprintBout(seed, 1000, botTier = 2, BoutDifficulty.STANDARD, sprintBand1)
        }
        assertTrue("beginner Sprint vs Tier1 $vsTier1", vsTier1 in 0.65..0.85)
        assertTrue("beginner Sprint vs Tier2 $vsTier2", vsTier2 >= 0.35)
    }

    @Test
    fun `beginner fixture - ability winnable vs tier 1, contestable vs tier 2`() {
        val vsTier1 = beginnerWinRate { seed ->
            abilityBout(seed, 1000, botTier = 1, BoutDifficulty.STANDARD, abilityBand1)
        }
        val vsTier2 = beginnerWinRate { seed ->
            abilityBout(seed, 1000, botTier = 2, BoutDifficulty.STANDARD, abilityBand1)
        }
        assertTrue("beginner Ability vs Tier1 $vsTier1", vsTier1 in 0.65..0.85)
        assertTrue("beginner Ability vs Tier2 $vsTier2", vsTier2 >= 0.35)
    }

    @Test
    fun `beginner fixture - fastest finger winnable vs tier 1, contestable vs tier 2`() {
        val vsTier1 = beginnerWinRate { seed ->
            fastestBout(seed, 1000, botTier = 1, BoutDifficulty.STANDARD, fastestBand1)
        }
        val vsTier2 = beginnerWinRate { seed ->
            fastestBout(seed, 1000, botTier = 2, BoutDifficulty.STANDARD, fastestBand1)
        }
        assertTrue("beginner Fastest vs Tier1 $vsTier1", vsTier1 in 0.65..0.85)
        assertTrue("beginner Fastest vs Tier2 $vsTier2", vsTier2 >= 0.35)
    }

    @Test
    fun `beginner fixture - easy beats standard for same profile`() {
        // Same beginner, recommended base tier 3 at rating 1400: Standard
        // faces Tier 3 with band-2 content; Easy faces adjusted tier 1
        // (tier -2) with band-1 capped content. Easy must win clearly
        // more often in every math game.
        val baseTier = 3
        val easyTier = BoutDifficulty.EASY.adjustedTier(baseTier)
        assertEquals(1, easyTier)
        val sprintStandard = beginnerWinRate(bouts = 600) { seed ->
            sprintBout(seed, 1400, baseTier, BoutDifficulty.STANDARD, sprintBand2)
        }
        val sprintEasy = beginnerWinRate(bouts = 600) { seed ->
            sprintBout(seed, 1400, easyTier, BoutDifficulty.EASY, sprintBand1)
        }
        assertTrue(
            "Sprint easy $sprintEasy vs standard $sprintStandard",
            sprintEasy > sprintStandard + 0.20,
        )
        val abilityStandard = beginnerWinRate(bouts = 600) { seed ->
            abilityBout(seed, 1400, baseTier, BoutDifficulty.STANDARD, abilityBand2)
        }
        val abilityEasy = beginnerWinRate(bouts = 600) { seed ->
            abilityBout(seed, 1400, easyTier, BoutDifficulty.EASY, abilityBand1)
        }
        assertTrue(
            "Ability easy $abilityEasy vs standard $abilityStandard",
            abilityEasy > abilityStandard + 0.20,
        )
        val fastestStandard = beginnerWinRate(bouts = 600) { seed ->
            fastestBout(seed, 1400, baseTier, BoutDifficulty.STANDARD, fastestBand2)
        }
        val fastestEasy = beginnerWinRate(bouts = 600) { seed ->
            fastestBout(seed, 1400, easyTier, BoutDifficulty.EASY, fastestBand1)
        }
        assertTrue(
            "Fastest easy $fastestEasy vs standard $fastestStandard",
            fastestEasy > fastestStandard + 0.20,
        )
    }

    @Test
    fun `placement spread covers the bottom and climbs on wins`() {
        // Row 2: placementTier(wins, losses), game 1 vs Tier 1, wins
        // step up, losses relieve. Start rating 1000 (row 1).
        assertEquals(1, placementTier(0, 0))
        assertEquals(2, placementTier(1, 0))
        assertEquals(1, placementTier(0, 1))
        assertEquals(3, placementTier(2, 0))
        assertEquals(1, placementTier(2, 5))

        fun placementEndRating(win: Boolean): Pair<Int, List<Int>> {
            var rating = 1000
            var wins = 0
            var losses = 0
            val tiers = mutableListOf<Int>()
            repeat(5) { game ->
                val tier = placementTier(wins, losses)
                tiers.add(tier)
                rating = Rating.newRating(
                    rating, BotProfile.forTier(tier).rating, game,
                    if (win) 1.0 else 0.0,
                )
                if (win) wins++ else losses++
            }
            return rating to tiers
        }

        val (allLossRating, allLossTiers) = placementEndRating(win = false)
        assertEquals(listOf(1, 1, 1, 1, 1), allLossTiers)
        assertTrue("all-loss placement rating $allLossRating", allLossRating <= 950)
        // Default opponent after all-loss placement is Chotu (Tier 1),
        // with or without the warm-up step-down.
        assertEquals(1, Rating.recommendedBotTier(allLossRating))
        assertEquals(1, WarmUp.recommendedTier(allLossRating, gamesPlayed = 5, wins = 0))

        val (allWinRating, allWinTiers) = placementEndRating(win = true)
        assertEquals(listOf(1, 2, 3, 4, 5), allWinTiers)
        assertTrue("all-win placement rating $allWinRating", allWinRating >= 1100)
        assertTrue(
            "placement spread $allLossRating..$allWinRating",
            allWinRating > allLossRating + 200,
        )
    }
}
