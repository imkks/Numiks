package com.imkks.pidangal.games.seedhi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlipMatchTest {

    @Test
    fun `deal is deterministic with each symbol exactly twice`() {
        val a = FlipMatchGame(pairs = 8, seed = 42L)
        val b = FlipMatchGame(pairs = 8, seed = 42L)
        assertEquals(a.deck, b.deck)
        assertEquals(16, a.cardCount)
        for (symbol in 0 until 8) {
            assertEquals(2, a.deck.count { it == symbol })
        }
        val c = FlipMatchGame(pairs = 8, seed = 43L)
        assertTrue(a.deck != c.deck)
    }

    @Test
    fun `match stays up, mismatch flips back on next flip or resolve`() {
        val game = FlipMatchGame(pairs = 6, seed = 7L)
        val first = 0
        val mate = game.deck.indices.first { it != first && game.deck[it] == game.deck[first] }
        val other = game.deck.indices.first { game.deck[it] != game.deck[first] }
        val otherMate = game.deck.indices.first { it != other && game.deck[it] == game.deck[other] }

        // Mismatch: both visible until resolved.
        assertEquals(FlipOutcome.FIRST_CARD, game.flip(first))
        assertEquals(game.deck[first], game.visibleSymbol(first))
        assertEquals(FlipOutcome.IGNORED_FACE_UP, game.flip(first))
        assertEquals(FlipOutcome.MISMATCH, game.flip(other))
        assertEquals(1, game.moves)
        assertEquals(2, game.flips)
        assertEquals(setOf(first, other), game.faceUpUnmatched.toSet())
        assertTrue(game.isFaceUp(first))
        assertFalse(game.isMatched(first))

        // Flipping a third card flips the mismatch down first.
        assertEquals(FlipOutcome.FIRST_CARD, game.flip(mate))
        assertFalse(game.isFaceUp(first))
        assertFalse(game.isFaceUp(other))
        assertNull(game.visibleSymbol(first))

        // Match: both stay up and matched; reflipping is ignored.
        assertEquals(FlipOutcome.MATCH, game.flip(first))
        assertEquals(2, game.moves)
        assertEquals(1, game.matchedPairs)
        assertTrue(game.isMatched(first))
        assertTrue(game.isMatched(mate))
        assertEquals(FlipOutcome.IGNORED_MATCHED, game.flip(first))

        // Explicit resolve path.
        assertEquals(FlipOutcome.FIRST_CARD, game.flip(other))
        val third = game.deck.indices.first {
            it != other && it != otherMate && !game.isMatched(it)
        }
        assertEquals(FlipOutcome.MISMATCH, game.flip(third))
        game.resolveMismatch()
        assertTrue(game.faceUpUnmatched.isEmpty())
        assertFalse(game.isFaceUp(other))
    }

    @Test
    fun `perfect play wins in exactly pairs moves`() {
        val game = FlipMatchGame(pairs = 10, seed = 99L)
        var lastOutcome: FlipOutcome? = null
        for (symbol in 0 until 10) {
            val positions = game.deck.indices.filter { game.deck[it] == symbol }
            assertEquals(FlipOutcome.FIRST_CARD, game.flip(positions[0]))
            lastOutcome = game.flip(positions[1])
        }
        assertEquals(FlipOutcome.WON, lastOutcome)
        assertTrue(game.isWon)
        assertEquals(10, game.moves)
        assertEquals(20, game.flips)
        assertEquals(10, game.matchedPairs)
        assertEquals(FlipOutcome.IGNORED_WON, game.flip(0))
        assertNull(game.hintPair())
    }

    @Test
    fun `illegal flips change nothing and hint points at a real pair`() {
        val game = FlipMatchGame(pairs = 6, seed = 3L)
        assertEquals(FlipOutcome.IGNORED_OUT_OF_RANGE, game.flip(-1))
        assertEquals(FlipOutcome.IGNORED_OUT_OF_RANGE, game.flip(game.cardCount))
        assertEquals(0, game.flips)
        assertEquals(0, game.moves)

        val hint = game.hintPair()!!
        assertEquals(game.deck[hint.first], game.deck[hint.second])
        assertTrue(hint.first != hint.second)
        // After matching the hinted pair, the next hint is a different pair.
        game.flip(hint.first)
        assertEquals(FlipOutcome.MATCH, game.flip(hint.second))
        val nextHint = game.hintPair()!!
        assertTrue(game.deck[nextHint.first] != game.deck[hint.first])
    }

    @Test
    fun `level factory uses ladder grid`() {
        val def = SeedhiLadder.levelDef(1) // club 1 opens with Flip Match, 3x4
        val game = FlipMatchGame.forLevel(def, SeedhiLadder.puzzleSeed(1, 0))
        assertEquals(6, game.pairs)
        assertEquals(12, game.cardCount)
    }
}
