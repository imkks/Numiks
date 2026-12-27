package com.imkks.pidangal.feature

import com.imkks.pidangal.domain.BoutDifficulty
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Solo Practice invariants (v1.4.0): every Arena game + Seedhi type routes
 * to exactly one practice screen, titles cover all 17 ids, session stats
 * math is exact, entry difficulty never rewrites the global pref, exit
 * returns to the origin, and the practice route performs no economy
 * writes (rating / Pies / streak / quests).
 */
class PracticeRoutingTest {

    @Test
    fun `routing sets cover 12 arena games and 5 seedhi types exactly once`() {
        assertEquals(
            listOf("sprint", "ability", "timebank", "fastest", "flash_anzan"),
            PRACTICE_MATH_GAMES,
        )
        assertEquals(
            listOf(
                "crossmath", "kenken", "math_maze", "sudoku",
                "mindsnap", "pinball_recall", "hex",
            ),
            PRACTICE_PUZZLE_GAMES,
        )
        assertEquals(HOW_TO_SEEDHI_TYPES, PRACTICE_SEEDHI_TYPES)
        assertEquals(
            listOf("queens", "tango", "zip", "sudoku_mini", "flip_match"),
            PRACTICE_SEEDHI_TYPES,
        )

        val arena = PRACTICE_MATH_GAMES + PRACTICE_PUZZLE_GAMES
        assertEquals(12, arena.size)
        assertEquals(12, arena.distinct().size)
        assertEquals(ARENA_GAMES.map { it.id }.toSet(), arena.toSet())
        assertEquals(HOW_TO_GAME_IDS.toSet(), arena.toSet())

        val all = arena + PRACTICE_SEEDHI_TYPES
        assertEquals(17, all.size)
        assertEquals(17, all.distinct().size)

        PRACTICE_MATH_GAMES.forEach {
            assertEquals(PracticeRoute.MATH, practiceRouteFor(it))
        }
        PRACTICE_PUZZLE_GAMES.forEach {
            assertEquals(PracticeRoute.PUZZLE, practiceRouteFor(it))
        }
        PRACTICE_SEEDHI_TYPES.forEach {
            assertEquals(PracticeRoute.SEEDHI, practiceRouteFor(it))
        }
        assertNull(practiceRouteFor("not_a_game"))
        assertNull(practiceRouteFor(""))
    }

    @Test
    fun `practiceTitle covers all 17 ids with distinct names`() {
        val ids = PRACTICE_MATH_GAMES + PRACTICE_PUZZLE_GAMES + PRACTICE_SEEDHI_TYPES
        val titles = ids.map { practiceTitle(it) }
        assertTrue(titles.all { it.isNotBlank() })
        assertEquals(17, titles.distinct().size)
        // Spot-check the names players already know from tiles/detail.
        assertEquals("Sprint", practiceTitle("sprint"))
        assertEquals("Flash Anzan", practiceTitle("flash_anzan"))
        assertEquals("Pinball Recall", practiceTitle("pinball_recall"))
        assertEquals("Sudoku", practiceTitle("sudoku"))
        assertEquals("Sudoku Mini", practiceTitle("sudoku_mini"))
        assertEquals("Flip Match", practiceTitle("flip_match"))
        ARENA_GAMES.forEach { assertEquals(it.name, practiceTitle(it.id)) }
        assertTrue(practiceTitle("unknown").isNotBlank())
    }

    @Test
    fun `session record reset and accuracy math`() {
        val session = PracticeSession()
        assertEquals(0, session.attempts)
        assertEquals(0, session.correct)
        assertEquals(0, session.streak)
        assertEquals(0, session.bestStreak)
        assertEquals(0f, session.accuracy, 0.0001f)

        session.record(true)
        session.record(true)
        session.record(false)
        assertEquals(3, session.attempts)
        assertEquals(2, session.correct)
        assertEquals(0, session.streak)
        assertEquals(2, session.bestStreak)
        assertEquals(2f / 3f, session.accuracy, 0.0001f)

        session.record(true)
        session.record(true)
        session.record(true)
        assertEquals(6, session.attempts)
        assertEquals(5, session.correct)
        assertEquals(3, session.streak)
        assertEquals(3, session.bestStreak)
        assertEquals(5f / 6f, session.accuracy, 0.0001f)

        session.reset()
        assertEquals(0, session.attempts)
        assertEquals(0, session.correct)
        assertEquals(0, session.streak)
        assertEquals(0, session.bestStreak)
        assertEquals(0f, session.accuracy, 0.0001f)

        // Wrong first: accuracy stays 0, streak never negative.
        session.record(false)
        assertEquals(1, session.attempts)
        assertEquals(0f, session.accuracy, 0.0001f)
        assertEquals(0, session.bestStreak)
    }

    @Test
    fun `never-played game starts practice on Easy, played keeps global`() {
        assertEquals(
            BoutDifficulty.EASY,
            practiceStartDifficulty(BoutDifficulty.STANDARD, playedCount = 0),
        )
        assertEquals(
            BoutDifficulty.EASY,
            practiceStartDifficulty(BoutDifficulty.HARD, playedCount = 0),
        )
        assertEquals(
            BoutDifficulty.HARD,
            practiceStartDifficulty(BoutDifficulty.HARD, playedCount = 3),
        )
        assertEquals(
            BoutDifficulty.STANDARD,
            practiceStartDifficulty(BoutDifficulty.STANDARD, playedCount = 1),
        )
        // Unknown count: respect the player's global choice.
        assertEquals(
            BoutDifficulty.HARD,
            practiceStartDifficulty(BoutDifficulty.HARD, playedCount = null),
        )
    }

    @Test
    fun `practice origin is remembered and fight lands on detail`() {
        val fromGames = Screen.Practice("kenken", origin = Screen.Main(Tab.GAMES))
        assertEquals(Screen.Main(Tab.GAMES), fromGames.origin)
        assertEquals(
            Screen.GameDetail("kenken", fromGames = true),
            practiceFightDetail("kenken", fromGames.origin),
        )

        val detail = Screen.GameDetail("hex", fromGames = true)
        val fromDetail = Screen.Practice("hex", origin = detail)
        assertEquals(detail, fromDetail.origin)
        assertEquals(detail, practiceFightDetail("hex", fromDetail.origin))

        val playDetail = Screen.GameDetail("sprint", fromGames = false)
        assertEquals(
            playDetail,
            practiceFightDetail("sprint", Screen.Main(Tab.PLAY)),
        )
        assertEquals(
            playDetail,
            practiceFightDetail("sprint", playDetail),
        )

        val fromSeedhi = Screen.Practice("queens", origin = Screen.Main(Tab.SEEDHI))
        assertEquals(Screen.Main(Tab.SEEDHI), fromSeedhi.origin)
    }

    /**
     * No-economy invariant, checked at the source level: the shared
     * practice shell and Root's practice dispatch (between the
     * PRACTICE-DISPATCH markers) must not reference any rating/Pies/
     * streak/quest write path.
     */
    @Test
    fun `practice route performs no economy writes`() {
        val banned = listOf(
            "recordBout", "PiRepository", "claimQuest", "spendPies",
            "saveRating", "repairStreak", "useShield", "setShields",
            "completeSeedhi", "recordSession", "awardPies",
        )
        val common = readSource("feature/PracticeCommon.kt")
        banned.forEach { token ->
            assertFalse("PracticeCommon.kt must not reference $token", token in common)
        }

        val root = readSource("feature/Root.kt")
        val dispatch = root.split("// PRACTICE-DISPATCH-BEGIN")
            .drop(1)
            .joinToString("\n") { it.substringBefore("// PRACTICE-DISPATCH-END") }
        assertTrue("practice dispatch markers missing", dispatch.isNotBlank())
        // All three content screens are dispatched.
        assertTrue("PracticeMathScreen" in dispatch)
        assertTrue("PracticePuzzleScreen" in dispatch)
        assertTrue("PracticeSeedhiScreen" in dispatch)
        banned.forEach { token ->
            assertFalse("practice dispatch must not reference $token", token in dispatch)
        }
        // The only repo read allowed in dispatch is the play count.
        assertFalse("repo." in dispatch.replace("repo.countByGame", ""))
    }

    /** Locate a main-source file from the unit-test working directory. */
    private fun readSource(relative: String): String {
        val suffixes = listOf(
            "src/main/java/com/imkks/pidangal/$relative",
            "app/src/main/java/com/imkks/pidangal/$relative",
        )
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            for (suffix in suffixes) {
                val candidate = File(dir, suffix)
                if (candidate.isFile) return candidate.readText()
            }
            dir = dir.parentFile
        }
        fail("Could not locate source file $relative from ${System.getProperty("user.dir")}")
        error("unreachable")
    }
}
