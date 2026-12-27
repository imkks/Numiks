package com.imkks.pidangal.data

import androidx.test.core.app.ApplicationProvider
import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.domain.Economy
import com.imkks.pidangal.domain.Rating
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Batch 1 (data/domain) of the easier-difficulty work: rows 1, 3, 4, 18,
 * 19, 20, 21 of PiDangal-difficulty-analysis-2026-12-27.md. All dates are
 * injected explicitly — no LocalDate.now() in assertions.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EasyDifficultyDataTest {

    private fun freshRepo(): Pair<PiDatabase, PiRepository> {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = PiDatabase.createInMemory(ctx)
        return db to PiRepository(db)
    }

    // ---- Row 1 + 4: starting rating and category seeding -------------------

    @Test fun newInstallSeedsOverallAndCategoriesAt1000() = runBlocking {
        val (db, repo) = freshRepo()
        repo.ensureSeeded()
        assertEquals(1000, PiRepository.STARTING_RATING)
        assertEquals(1000, repo.getRating(RatingScopes.OVERALL)?.value)
        for (scope in RatingScopes.CATEGORIES) {
            assertEquals(1000, repo.getRating(scope)?.value)
            assertEquals(0, repo.getRating(scope)?.gamesPlayed)
        }
        db.close()
    }

    @Test fun categorySeedIsMinOfOverallAnd1000() = runBlocking {
        assertEquals(850, PiRepository.categorySeedRating(850))
        assertEquals(1000, PiRepository.categorySeedRating(1000))
        assertEquals(1000, PiRepository.categorySeedRating(1500))

        // Existing strong player with no category rows yet: seeds cap at 1000.
        val (db, repo) = freshRepo()
        db.ratingDao().upsert(RatingState(RatingScopes.OVERALL, 1500, 40, true, 5))
        repo.ensureSeeded()
        for (scope in RatingScopes.CATEGORIES) {
            assertEquals(1000, repo.getRating(scope)?.value)
        }
        assertEquals(1500, repo.getRating(RatingScopes.OVERALL)?.value)
        db.close()
    }

    @Test fun legacyUnplayedCategoriesClampButOverallAndPlayedRowsStay() = runBlocking {
        val (db, repo) = freshRepo()
        // Pre-update install: overall fell to 850, categories still seeded 1200.
        db.ratingDao().upsert(RatingState(RatingScopes.OVERALL, 850, 10, true, 5))
        db.ratingDao().upsert(RatingState(RatingScopes.MATH, 1200, 0, true, 0))
        db.ratingDao().upsert(RatingState(RatingScopes.PUZZLE, 1200, 3, true, 0))
        db.ratingDao().upsert(RatingState(RatingScopes.MEMORY, 1100, 0, true, 0))
        db.ratingDao().upsert(RatingState(RatingScopes.STRATEGY, 940, 0, true, 0))

        repo.ensureSeeded()

        assertEquals(850, repo.getRating(RatingScopes.OVERALL)?.value) // never rewritten
        assertEquals(850, repo.getRating(RatingScopes.MATH)?.value) // clamped to overall
        assertEquals(1200, repo.getRating(RatingScopes.PUZZLE)?.value) // played: untouched
        assertEquals(850, repo.getRating(RatingScopes.MEMORY)?.value)
        assertEquals(940, repo.getRating(RatingScopes.STRATEGY)?.value) // within overall+100
        db.close()
    }

    @Test fun categoryDifficultyRatingCapsAtOverallPlus100() {
        assertEquals(950, PiRepository.categoryDifficultyRating(overall = 850, category = 1200))
        assertEquals(1000, PiRepository.categoryDifficultyRating(overall = 1000, category = 1000))
        assertEquals(900, PiRepository.categoryDifficultyRating(overall = 1400, category = 900))
        assertEquals(1400, PiRepository.categoryDifficultyRating(overall = 1300, category = 1600))
    }

    @Test fun categoryDeltaUsesOverallGamesForK() {
        val overall = RatingState(RatingScopes.OVERALL, 850, gamesPlayed = 40, true, 5)
        val unplayed = RatingState(RatingScopes.MATH, 1200, gamesPlayed = 0, true, 0)
        // Base is the capped difficulty rating (950), K from overall games (16).
        val expected = Rating.delta(950, 1100, gamesPlayed = 40, scoreFraction = 1.0)
        assertEquals(
            expected,
            PiRepository.categoryRatingDelta(unplayed, overall, 1100, 1.0),
            1e-9,
        )
        // Persisted value rebases off the capped base, not the stale 1200.
        assertEquals(
            950 + expected.roundToInt(),
            PiRepository.categoryRatingAfter(unplayed, overall, 1100, 1.0),
        )

        // A played specialist category keeps its stored value as the base.
        val specialist = RatingState(RatingScopes.PUZZLE, 1600, gamesPlayed = 10, true, 0)
        val strongOverall = RatingState(RatingScopes.OVERALL, 1300, gamesPlayed = 40, true, 5)
        assertEquals(
            Rating.delta(1600, 1400, gamesPlayed = 40, scoreFraction = 0.0),
            PiRepository.categoryRatingDelta(specialist, strongOverall, 1400, 0.0),
            1e-9,
        )
    }

    // ---- Row 5 (data half): onboarding skill seed ---------------------------

    @Test fun onboardingSkillSeedsOverallAndUnplayedCategories() = runBlocking {
        val (db, repo) = freshRepo()
        repo.ensureSeeded()
        assertTrue(repo.applyOnboardingSkill(900))
        assertEquals(900, repo.getRating(RatingScopes.OVERALL)?.value)
        for (scope in RatingScopes.CATEGORIES) {
            assertEquals(900, repo.getRating(scope)?.value)
        }
        // Changing your mind before the first game re-seeds, and the Fast
        // 1200 seed survives ensureSeeded's legacy clamp.
        assertTrue(repo.applyOnboardingSkill(1200))
        repo.ensureSeeded()
        assertEquals(1200, repo.getRating(RatingScopes.OVERALL)?.value)
        for (scope in RatingScopes.CATEGORIES) {
            assertEquals(1200, repo.getRating(scope)?.value)
        }
        db.close()
    }

    @Test fun onboardingSkillIsNoOpAfterGamesOrPlacementDone() = runBlocking {
        val (db, repo) = freshRepo()
        repo.ensureSeeded()
        assertTrue(repo.applyOnboardingSkill(1000))
        val overall = repo.getRating(RatingScopes.OVERALL)!!
        repo.saveRating(overall.copy(value = 1030, gamesPlayed = 1, placementGames = 1))
        assertFalse(repo.applyOnboardingSkill(900))
        assertEquals(1030, repo.getRating(RatingScopes.OVERALL)?.value)
        db.close()

        val (db2, repo2) = freshRepo()
        repo2.ensureSeeded()
        val skipped = repo2.getRating(RatingScopes.OVERALL)!!
        repo2.saveRating(skipped.copy(placementDone = true))
        assertFalse(repo2.applyOnboardingSkill(900))
        assertEquals(1000, repo2.getRating(RatingScopes.OVERALL)?.value)
        db2.close()
    }

    // ---- Row 19: first-week quests + auto-claim -----------------------------

    @Test fun questSetSelectionBoundary() {
        val firstPlay = LocalDate.of(2026, 12, 21)
        assertEquals(
            listOf("win1", "play3", "seedhi1"),
            DailyQuests.definitionsFor(firstPlay, LocalDate.of(2026, 12, 21)).map { it.id },
        )
        // Day 6 of the window is still first week; day 7 is standard.
        assertEquals(
            DailyQuests.firstWeek,
            DailyQuests.definitionsFor(firstPlay, LocalDate.of(2026, 12, 27)),
        )
        assertEquals(
            DailyQuests.standard,
            DailyQuests.definitionsFor(firstPlay, LocalDate.of(2026, 12, 28)),
        )
        // No recorded play yet -> gentler set.
        assertEquals(
            DailyQuests.firstWeek,
            DailyQuests.definitionsFor(null, LocalDate.of(2026, 12, 27)),
        )
        // Legacy ids still resolve for historical rows.
        assertEquals(2, DailyQuests.byId("win2")?.target)
        assertEquals(3, DailyQuests.byId("seedhi3")?.target)
        assertEquals(1, DailyQuests.byId("win1")?.target)
        assertEquals(1, DailyQuests.byId("seedhi1")?.target)
    }

    @Test fun repositorySeedsFirstWeekThenStandardFromEarliestActivity() = runBlocking {
        // Earliest activity 2026-12-01: 12-07 is day 6 (first week)...
        val (db, repo) = freshRepo()
        repo.ensureSeeded()
        db.streakDao().upsert(StreakDay("2026-12-01", qualified = true, shieldUsed = false))
        repo.ensureTodayQuests("2026-12-07")
        assertEquals(
            setOf("win1", "play3", "seedhi1"),
            db.questDao().getByDate("2026-12-07").map { it.questId }.toSet(),
        )
        db.close()

        // ...and 12-08 is day 7 (standard), so an upgrading veteran is not
        // put back into a "first week".
        val (db2, repo2) = freshRepo()
        repo2.ensureSeeded()
        db2.streakDao().upsert(StreakDay("2026-12-01", qualified = true, shieldUsed = false))
        repo2.ensureTodayQuests("2026-12-08")
        assertEquals(
            setOf("win2", "play3", "seedhi3"),
            db2.questDao().getByDate("2026-12-08").map { it.questId }.toSet(),
        )
        db2.close()
    }

    @Test fun existingStandardRowsAreNotDuplicatedByFirstWeekSet() = runBlocking {
        val (db, repo) = freshRepo()
        repo.ensureSeeded()
        val date = "2026-12-27"
        // Rows seeded earlier today under the old standard set; win2 already
        // complete but unclaimed (pre-auto-claim state).
        db.questDao().upsert(QuestProgress("win2", date, progress = 2, target = 2, claimed = false))
        db.questDao().upsert(QuestProgress("play3", date, progress = 1, target = 3, claimed = false))
        db.questDao().upsert(QuestProgress("seedhi3", date, progress = 0, target = 3, claimed = false))

        repo.ensureTodayQuests(date)

        val rows = db.questDao().getByDate(date)
        assertEquals(setOf("win2", "play3", "seedhi3"), rows.map { it.questId }.toSet())
        // The complete row auto-claimed during ensure; progress is preserved.
        assertTrue(rows.first { it.questId == "win2" }.claimed)
        assertEquals(1, rows.first { it.questId == "play3" }.progress)
        assertEquals(DailyQuests.REWARD_PIES, db.ledgerDao().piesBalance())
        db.close()
    }

    @Test fun autoClaimAndBonusAreIdempotentUnderRepeatedBumps() = runBlocking {
        val (db, repo) = freshRepo()
        repo.ensureSeeded()
        val date = "2026-12-27"
        repo.ensureTodayQuests(date)
        repo.applySessionToQuests(date, isWin = true) // win1 done, play 1/3
        repo.applySessionToQuests(date, isWin = false) // play 2/3
        repo.applySessionToQuests(date, isWin = false) // play3 done
        repo.applySeedhiSolveToQuests(date) // seedhi1 done -> bonus

        val expected = 3 * DailyQuests.REWARD_PIES + DailyQuests.ALL_BONUS_PIES
        assertEquals(expected, db.ledgerDao().piesBalance())
        assertEquals(3 * Economy.QUEST_XP, db.ledgerDao().xpTotal())
        assertTrue(db.questDao().getByDate(date).all { it.claimed })

        // Retries / extra play / manual claims never pay twice.
        repo.applySessionToQuests(date, isWin = true)
        repo.applySeedhiSolveToQuests(date)
        assertFalse(repo.claimQuest(date, DailyQuests.WIN_1.id))
        assertEquals(expected, db.ledgerDao().piesBalance())
        assertEquals(3 * Economy.QUEST_XP, db.ledgerDao().xpTotal())
        db.close()
    }

    // ---- Rows 20/21: Seedhi Club-1 and drill Pies ---------------------------

    @Test fun seedhiClub1SolvePiesPayOncePerPuzzle() = runBlocking {
        val (db, repo) = freshRepo()
        repo.ensureSeeded()
        assertEquals(2, repo.awardSeedhiClub1SolvePies("L1:P0"))
        assertEquals(0, repo.awardSeedhiClub1SolvePies("L1:P0")) // replay
        // Full-key form from the Seedhi screen resolves to the same award.
        assertEquals(0, repo.awardSeedhiClub1SolvePies("seedhi:club1:L1:P0"))
        assertEquals(2, repo.awardSeedhiClub1SolvePies("L1:P1"))
        assertEquals(0, repo.awardSeedhiClub1SolvePies("  "))
        assertEquals(4, db.ledgerDao().piesBalance())
        assertTrue(db.ledgerDao().piesKeyExists("seedhi:club1:L1:P0"))
        db.close()
    }

    @Test fun drillSetPiesCapAt15PerDayAndAreIdempotentPerSet() = runBlocking {
        val (db, repo) = freshRepo()
        repo.ensureSeeded()
        val date = "2026-12-27"
        assertEquals(5, repo.awardDrillSetPies("set-a", date))
        assertEquals(0, repo.awardDrillSetPies("set-a", date)) // retry
        assertEquals(5, repo.awardDrillSetPies("set-b", date))
        assertEquals(5, repo.awardDrillSetPies("set-c", date))
        assertEquals(0, repo.awardDrillSetPies("set-d", date)) // daily cap
        assertEquals(15, db.ledgerDao().piesBalance())
        // Next day pays again.
        assertEquals(5, repo.awardDrillSetPies("set-d", "2026-12-28"))
        assertEquals(20, db.ledgerDao().piesBalance())
        db.close()
    }

    @Test fun keylessDrillSetPiesAllocateDailySlotsUpToCap() = runBlocking {
        val (db, repo) = freshRepo()
        repo.ensureSeeded()
        val date = "2026-12-27"
        assertEquals(5, repo.awardDrillSetPies(date = date))
        assertEquals(5, repo.awardDrillSetPies(date = date))
        assertEquals(5, repo.awardDrillSetPies(date = date))
        assertEquals(0, repo.awardDrillSetPies(date = date))
        assertEquals(15, db.ledgerDao().piesBalance())
        db.close()
    }

    // ---- Row 20: scaled streak repair ---------------------------------------

    @Test fun repairCostScalesWithRestoredStreakLength() = runBlocking {
        val (db, repo) = freshRepo()
        repo.ensureSeeded()
        // 20 qualified days ending 2026-12-24; repairing 12-25 restores a
        // 21-day streak -> 150 Pies tier.
        var day = LocalDate.of(2026, 12, 5)
        repeat(20) {
            db.streakDao().upsert(StreakDay(day.toString(), qualified = true, shieldUsed = false))
            day = day.plusDays(1)
        }
        repo.awardPies("test:seed", 200, "test", null)
        assertTrue(repo.repairStreakWithPies("2026-12-25"))
        assertEquals(50, db.ledgerDao().piesBalance())
        db.close()
    }

    @Test fun repairWithExplicitStreakDaysMatchesDisplayedPrice() = runBlocking {
        val (db, repo) = freshRepo()
        repo.ensureSeeded()
        repo.awardPies("test:seed", 100, "test", null)
        // UI preview says a 5-day streak is restored -> 50 Pies.
        assertTrue(repo.repairStreakWithPies("2026-12-25", restoredStreakDays = 5))
        assertEquals(50, db.ledgerDao().piesBalance())
        db.close()
    }

    // ---- Prefs: bout difficulty + first-play date ---------------------------

    @Test fun boutDifficultyPrefRoundTrips() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = PiPrefs(ctx)
        // Default snapshot: never chosen.
        assertNull(PiSettings().boutDifficulty)
        prefs.setBoutDifficulty(BoutDifficulty.EASY)
        assertEquals(BoutDifficulty.EASY, prefs.boutDifficulty.first())
        assertEquals(BoutDifficulty.EASY, prefs.settings.first().boutDifficulty)
        prefs.setBoutDifficulty(BoutDifficulty.HARD)
        assertEquals(BoutDifficulty.HARD, prefs.boutDifficulty.first())
    }

    @Test fun firstPlayDateIsSetOnce() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = PiPrefs(ctx)
        val stored = prefs.ensureFirstPlayDate("2026-12-20")
        // A later call never moves it, whatever date it passes.
        assertEquals(stored, prefs.ensureFirstPlayDate("2027-01-15"))
        assertEquals(stored, prefs.firstPlayDate.first())
    }
}
