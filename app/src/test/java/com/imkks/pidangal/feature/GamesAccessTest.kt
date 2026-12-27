package com.imkks.pidangal.feature

import com.imkks.pidangal.data.PiSettings
import com.imkks.pidangal.data.withHowToSeen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Games-access invariants: every game reachable from the Games tab / Home
 * rail, nothing gated by placement, first-play how-to shown exactly once.
 */
class GamesAccessTest {

    @Test
    fun `all 12 arena games route and match how-to ids`() {
        assertEquals(12, ARENA_GAMES.size)
        assertEquals(12, ARENA_GAMES.map { it.id }.distinct().size)
        assertEquals(HOW_TO_GAME_IDS.toSet(), ARENA_GAMES.map { it.id }.toSet())
    }

    @Test
    fun `categories cover all 12 games exactly once`() {
        assertEquals(
            listOf("Math", "Puzzle", "Memory", "Strategy"),
            GAME_CATEGORIES.map { it.label },
        )
        assertEquals(
            listOf("sprint", "ability", "timebank", "fastest", "flash_anzan"),
            GAME_CATEGORIES[0].gameIds,
        )
        assertEquals(
            listOf("crossmath", "kenken", "math_maze", "sudoku"),
            GAME_CATEGORIES[1].gameIds,
        )
        assertEquals(listOf("mindsnap", "pinball_recall"), GAME_CATEGORIES[2].gameIds)
        assertEquals(listOf("hex"), GAME_CATEGORIES[3].gameIds)

        val covered = GAME_CATEGORIES.flatMap { it.gameIds }
        assertEquals(12, covered.size)
        assertEquals(ARENA_GAMES.map { it.id }.toSet(), covered.toSet())
        // Every category id resolves to a real tile.
        GAME_CATEGORIES.forEach { category ->
            assertEquals(category.gameIds.size, gamesInCategory(category).size)
        }
    }

    @Test
    fun `placement pending never hides games`() {
        val duringPlacement = visibleGameIds(placementPending = true)
        val afterPlacement = visibleGameIds(placementPending = false)
        assertEquals(ARENA_GAMES.map { it.id }, duringPlacement)
        assertEquals(afterPlacement, duringPlacement)
        assertEquals(12, duringPlacement.size)
    }

    @Test
    fun `tab order puts Games second`() {
        assertEquals(
            listOf("Play", "Games", "Seedhi", "Progress", "Profile"),
            Tab.entries.map { it.label },
        )
    }

    @Test
    fun `detail back returns to origin tab`() {
        assertEquals(Tab.GAMES, detailBackTab(fromGames = true))
        assertEquals(Tab.PLAY, detailBackTab(fromGames = false))
        // Sprint hero entry keeps the Play default.
        assertFalse(Screen.GameDetail("sprint").fromGames)
        assertTrue(Screen.GameDetail("kenken", fromGames = true).fromGames)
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
