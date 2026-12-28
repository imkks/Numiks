package com.imkks.pidangal.feature

import com.imkks.pidangal.data.PiSettings
import com.imkks.pidangal.data.withHowToSeen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Games-access invariants: the Games tab is the complete index
 * (12 Arena + 5 Seedhi + Drills = 18), nothing gated by placement,
 * first-play how-to shown exactly once.
 */
class GamesAccessTest {

    @Test
    fun `all 12 arena games route and match how-to ids`() {
        assertEquals(12, ARENA_GAMES.size)
        assertEquals(12, ARENA_GAMES.map { it.id }.distinct().size)
        assertEquals(HOW_TO_GAME_IDS.toSet(), ARENA_GAMES.map { it.id }.toSet())
    }

    @Test
    fun `games index aggregates all 18 playable entries exactly once`() {
        assertEquals(18, ALL_GAMES.size)
        assertEquals(18, ALL_GAMES.map { it.id }.distinct().size)
        assertEquals(12, ALL_GAMES.count { it.kind == GameEntryKind.ARENA })
        assertEquals(5, ALL_GAMES.count { it.kind == GameEntryKind.SEEDHI })
        assertEquals(1, ALL_GAMES.count { it.kind == GameEntryKind.DRILLS })
        assertEquals(
            listOf("queens", "tango", "zip", "sudoku_mini", "flip_match"),
            ALL_GAMES.filter { it.kind == GameEntryKind.SEEDHI }.map { it.id },
        )
        assertEquals("drills", ALL_GAMES.last().id)
        // Arena Sudoku and Seedhi Sudoku Mini are distinct entries.
        val sudoku = ALL_GAMES.first { it.id == "sudoku" }
        val mini = ALL_GAMES.first { it.id == "sudoku_mini" }
        assertEquals("Sudoku", sudoku.name)
        assertEquals("Puzzle", sudoku.category)
        assertEquals("Sudoku Mini", mini.name)
        assertEquals("Seedhi", mini.category)
    }

    @Test
    fun `categories cover all 18 entries exactly once`() {
        assertEquals(
            listOf("Math", "Puzzle", "Memory", "Strategy", "Seedhi"),
            GAME_CATEGORIES.map { it.label },
        )
        assertEquals(
            listOf("sprint", "ability", "timebank", "fastest", "flash_anzan", "drills"),
            GAME_CATEGORIES[0].gameIds,
        )
        assertEquals(
            listOf("crossmath", "kenken", "math_maze", "sudoku"),
            GAME_CATEGORIES[1].gameIds,
        )
        assertEquals(listOf("mindsnap", "pinball_recall"), GAME_CATEGORIES[2].gameIds)
        assertEquals(listOf("hex"), GAME_CATEGORIES[3].gameIds)
        assertEquals(
            listOf("queens", "tango", "zip", "sudoku_mini", "flip_match"),
            GAME_CATEGORIES[4].gameIds,
        )

        val covered = GAME_CATEGORIES.flatMap { it.gameIds }
        assertEquals(18, covered.size)
        assertEquals(ALL_GAMES.map { it.id }.toSet(), covered.toSet())
        // Every entry's printed category matches its filter membership.
        ALL_GAMES.forEach { entry ->
            val category = GAME_CATEGORIES.first { entry.id in it.gameIds }
            assertEquals(category.label, entry.category)
        }
    }

    @Test
    fun `filter chips counts sum to 18 and All is default catalogue`() {
        assertEquals(
            listOf("All", "Math", "Puzzle", "Memory", "Strategy", "Seedhi"),
            GAME_FILTERS,
        )
        assertEquals(18, gameFilterCount("All"))
        assertEquals(
            18,
            GAME_CATEGORIES.sumOf { gameFilterCount(it.label) },
        )
        assertEquals(ALL_GAMES, gamesForFilter("All"))
        GAME_CATEGORIES.forEach { category ->
            assertEquals(
                category.gameIds.toSet(),
                gamesForFilter(category.label).map { it.id }.toSet(),
            )
        }
        assertEquals(5, gamesForFilter("Seedhi").size)
        assertTrue(gamesForFilter("Math").any { it.id == "drills" })
    }

    @Test
    fun `placement pending never hides games`() {
        val duringPlacement = visibleGameIds(placementPending = true)
        val afterPlacement = visibleGameIds(placementPending = false)
        assertEquals(ALL_GAMES.map { it.id }, duringPlacement)
        assertEquals(afterPlacement, duringPlacement)
        assertEquals(18, duringPlacement.size)
    }

    @Test
    fun `tab order puts Games second`() {
        assertEquals(
            listOf("Play", "Games", "Seedhi", "Progress", "Profile"),
            Tab.entries.map { it.label },
        )
    }

    @Test
    fun `detail and drills back return to origin tab`() {
        assertEquals(Tab.GAMES, detailBackTab(fromGames = true))
        assertEquals(Tab.PLAY, detailBackTab(fromGames = false))
        assertEquals(Tab.GAMES, drillsBackTab(fromGames = true))
        assertEquals(Tab.PLAY, drillsBackTab(fromGames = false))
        // Sprint hero entry keeps the Play default.
        assertFalse(Screen.GameDetail("sprint").fromGames)
        assertTrue(Screen.GameDetail("kenken", fromGames = true).fromGames)
        assertFalse(Screen.Drills().fromGames)
        assertTrue(Screen.Drills(fromGames = true).fromGames)
    }

    @Test
    fun `seedhi and drills entries route to practice ladder and drills`() {
        // Seedhi practice ids are exactly the practice-routable types.
        assertEquals(
            PRACTICE_SEEDHI_TYPES.toSet(),
            ALL_GAMES.filter { it.kind == GameEntryKind.SEEDHI }.map { it.id }.toSet(),
        )
        ALL_GAMES.filter { it.kind == GameEntryKind.SEEDHI }.forEach { entry ->
            assertEquals(PracticeRoute.SEEDHI, practiceRouteFor(entry.id))
            // Practice entered from Games exits back to Games.
            val practice = Screen.Practice(entry.id, origin = Screen.Main(Tab.GAMES))
            assertEquals(Screen.Main(Tab.GAMES), practice.origin)
        }
        // Drills is not a practice-route game; its tile opens Drills.
        assertEquals(null, practiceRouteFor(DRILLS_GAME_ENTRY.id))
    }

    @Test
    fun `first play auto-shows how-to once, then never blocks`() {
        assertTrue(shouldAutoShowHowTo("kenken", emptySet()))
        assertFalse(shouldAutoShowHowTo("kenken", setOf("kenken")))
        // Seeing one game does not suppress another game's how-to.
        assertTrue(shouldAutoShowHowTo("hex", setOf("kenken")))
    }

    @Test
    fun `seen how-to reducer is additive and idempotent`() {
        val seen = withHowToSeen(emptySet(), "sprint")
        assertEquals(setOf("sprint"), seen)
        assertEquals(setOf("sprint", "hex"), withHowToSeen(seen, "hex"))
        assertEquals(seen, withHowToSeen(seen, "sprint"))
        // Default settings: nothing seen yet.
        assertEquals(emptySet<String>(), PiSettings().seenHowTo)
    }
}
