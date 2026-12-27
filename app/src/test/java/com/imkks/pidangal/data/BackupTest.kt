package com.imkks.pidangal.data

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupTest {

    @Test fun exportImportRoundTripIsIdempotent() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val src = PiDatabase.createInMemory(ctx)
        val repo = PiRepository(src)
        repo.ensureSeeded()
        repo.completeOnboarding("Aarav", "speed", 5)
        repo.awardPies("session:x:win", 40, "win", "x")
        repo.awardXp("session:x:xp", 120, "bout", "x")
        src.sessionDao().insertIgnore(GameSession("x", "sprint", "bot_duel", 5,
            1_000, 61_000, 2840, 2310, SessionResults.WIN, 1742, 1768, 42, 23, 25))
        src.answerDao().insertAll(listOf(AnswerRow(sessionId = "x", idx = 0, preset = "ADDSUB",
            questionText = "7+8", correctAnswer = "15", givenAnswer = "15", correct = true, ms = 900, points = 110)))
        repo.qualifyStreak("2026-12-25")
        val json = repo.exportBackup()
        assertTrue(json.contains("pidangal-backup"))

        val dst = PiDatabase.createInMemory(ctx)
        val dstRepo = PiRepository(dst)
        dstRepo.ensureSeeded()
        val first = dstRepo.importBackup(json)
        assertEquals(1, first.sessionsAdded)
        assertEquals(40, first.piesBalance)
        // Second import of same file: nothing double-credits.
        val second = dstRepo.importBackup(json)
        assertEquals(0, second.sessionsAdded)
        assertEquals(40, second.piesBalance)
        assertEquals(120, dst.ledgerDao().xpTotal())
        assertEquals(1, dst.answerDao().getAll().size)
        assertEquals("Aarav", dst.profileDao().get()?.name)
        src.close(); dst.close()
    }

    @Test fun rejectsNonBackupFile() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = PiDatabase.createInMemory(ctx)
        try {
            PiRepository(db).importBackup("""{"hello":"world"}""")
            fail("expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        db.close()
    }

    @Test fun shieldImportDoesNotRegressLastEarnedStreakDay() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val src = PiDatabase.createInMemory(ctx)
        val srcRepo = PiRepository(src)
        srcRepo.ensureSeeded()
        src.shieldDao().upsert(ShieldState(count = 2, lastEarnedStreakDay = 7))
        val json = srcRepo.exportBackup()

        val dst = PiDatabase.createInMemory(ctx)
        val dstRepo = PiRepository(dst)
        dstRepo.ensureSeeded()
        dst.shieldDao().upsert(ShieldState(count = 1, lastEarnedStreakDay = 14))
        dstRepo.importBackup(json)

        val merged = dst.shieldDao().get()!!
        assertEquals(2, merged.count)
        assertEquals(14, merged.lastEarnedStreakDay)
        src.close(); dst.close()
    }

    @Test fun questAutoClaimsPiesAndXpOnceOnCompletion() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = PiDatabase.createInMemory(ctx)
        val repo = PiRepository(db)
        repo.ensureSeeded()
        val date = "2026-12-26"
        repo.ensureTodayQuests(date)
        // Completing the quest auto-claims (row 19): no manual claim needed.
        repo.bumpQuestProgress(date, DailyQuests.WIN_2.id, 2, DailyQuests.WIN_2.target)

        assertEquals(DailyQuests.REWARD_PIES, db.ledgerDao().piesBalance())
        assertEquals(com.imkks.pidangal.domain.Economy.QUEST_XP, db.ledgerDao().xpTotal())
        assertTrue(db.questDao().get(date, DailyQuests.WIN_2.id)!!.claimed)
        // Manual claim afterwards is a harmless idempotent no-op.
        assertEquals(false, repo.claimQuest(date, DailyQuests.WIN_2.id))
        assertEquals(DailyQuests.REWARD_PIES, db.ledgerDao().piesBalance())
        assertEquals(com.imkks.pidangal.domain.Economy.QUEST_XP, db.ledgerDao().xpTotal())
        db.close()
    }

    @Test fun categoryRatingsAreSeededAndUpdatedWithSession() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = PiDatabase.createInMemory(ctx)
        val repo = PiRepository(db)
        repo.ensureSeeded()

        for (scope in RatingScopes.CATEGORIES) {
            assertEquals(PiRepository.STARTING_RATING, repo.getRating(scope)?.value)
        }
        val session = GameSession("s-cat", "sudoku", "bot_duel", 3,
            1_000, 61_000, 800, 500, SessionResults.WIN, 1200, 1230, 11L, 1, 1)
        val overall = RatingState(RatingScopes.OVERALL, 1230, 1, true, 0)
        val puzzle = RatingState(RatingScopes.PUZZLE, 1242, 1, true, 0)
        assertTrue(repo.recordSession(session, emptyList(), emptyList(), null, overall, "2026-12-26", puzzle))
        assertEquals(1230, repo.getRating(RatingScopes.OVERALL)?.value)
        assertEquals(1242, repo.getRating(RatingScopes.PUZZLE)?.value)
        assertEquals(1, repo.getRating(RatingScopes.PUZZLE)?.gamesPlayed)
        assertEquals(PiRepository.STARTING_RATING, repo.getRating(RatingScopes.MATH)?.value)
        db.close()
    }

    @Test fun seedhiDailyQuestCompletesFullDailySetAndPaysBonus() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = PiDatabase.createInMemory(ctx)
        val repo = PiRepository(db)
        repo.ensureSeeded()
        val date = "2026-12-26"
        repo.ensureTodayQuests(date)

        repeat(2) { repo.applySessionToQuests(date, isWin = true) }
        repo.applySessionToQuests(date, isWin = false)
        repeat(3) { repo.applySeedhiSolveToQuests(date) }

        // No recorded first-play date -> first-week set (win1/play3/seedhi1),
        // and every reward plus the bonus auto-claimed on completion.
        val rows = db.questDao().getByDate(date)
        assertEquals(
            setOf(DailyQuests.WIN_1.id, DailyQuests.PLAY_3.id, DailyQuests.SEEDHI_1.id),
            rows.map { it.questId }.toSet(),
        )
        assertTrue(rows.all { it.claimed })
        assertEquals(false, repo.claimQuest(date, DailyQuests.WIN_1.id))
        assertEquals(false, repo.claimQuest(date, DailyQuests.PLAY_3.id))
        assertEquals(false, repo.claimQuest(date, DailyQuests.SEEDHI_1.id))

        val expectedPies = 3 * DailyQuests.REWARD_PIES + DailyQuests.ALL_BONUS_PIES
        assertEquals(expectedPies, db.ledgerDao().piesBalance())
        assertTrue(db.ledgerDao().piesKeyExists(DailyQuests.bonusKey(date)))
        db.close()
    }

    @Test fun repairStreakWithPiesSpendsScaledCostAtomicallyAndIsIdempotent() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = PiDatabase.createInMemory(ctx)
        val repo = PiRepository(db)
        repo.ensureSeeded()
        val yesterday = "2026-12-25"

        // Insufficient Pies fails cleanly without creating a streak row.
        assertEquals(false, repo.repairStreakWithPies(yesterday))
        assertEquals(null, db.streakDao().get(yesterday))

        // Credit 250 Pies -> repair succeeds. No prior streak rows, so the
        // restored streak is 1 day and the scaled cost is 50 (row 20).
        repo.awardPies("test:seed", 250, "test", null)
        assertTrue(repo.repairStreakWithPies(yesterday))
        assertEquals(200, db.ledgerDao().piesBalance())
        val repaired = db.streakDao().get(yesterday)!!
        assertEquals(false, repaired.qualified)
        assertEquals(true, repaired.shieldUsed)

        // Repeat call on same date is a no-op (does not charge again).
        repo.awardPies("test:topup", 300, "test", null)
        assertEquals(false, repo.repairStreakWithPies(yesterday))
        assertEquals(500, db.ledgerDao().piesBalance())
        db.close()
    }
}
