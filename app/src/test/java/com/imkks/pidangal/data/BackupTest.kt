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
}
