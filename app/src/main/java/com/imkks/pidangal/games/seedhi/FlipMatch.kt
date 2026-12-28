package com.imkks.pidangal.games.seedhi

import kotlin.random.Random

/**
 * Flip Match: memory-pairs grid (Seedhi puzzle type, plan §4.4).
 *
 * [pairs] symbols (ids `0 until pairs`; the UI maps ids to icons/glyphs)
 * are dealt face-down, two cards each, deterministically from the seed.
 * Flip one card, then a second: a match stays face-up forever, a mismatch
 * stays visible until the next flip (or an explicit [resolveMismatch]) so
 * the player can memorize it — the UI animates the flip-back, the model
 * just holds the state. A **move** is one pair of flips.
 *
 * Pure Kotlin, no clock: elapsed time is the caller's business.
 */
class FlipMatchGame(
    val pairs: Int,
    seed: Long,
) {
    init {
        require(pairs >= 2) { "Flip Match needs at least 2 pairs, was $pairs" }
    }

    /** Symbol id per card position, row-major; each id appears exactly twice. */
    val deck: List<Int> = buildList {
        for (symbol in 0 until pairs) {
            add(symbol)
            add(symbol)
        }
    }.shuffled(Random(seed))

    val cardCount: Int get() = deck.size

    private val matched = BooleanArray(cardCount)
    private var firstUp: Int = -1
    private var secondUp: Int = -1 // set only while a mismatch is showing

    /** Pair-of-flips attempts so far. */
    var moves: Int = 0
        private set

    /** Individual card flips so far. */
    var flips: Int = 0
        private set

    /** Pairs matched so far. */
    var matchedPairs: Int = 0
        private set

    val isWon: Boolean get() = matchedPairs == pairs

    /** Positions currently face-up but not matched (0, 1 or 2 of them). */
    val faceUpUnmatched: List<Int>
        get() = listOf(firstUp, secondUp).filter { it >= 0 }

    fun isMatched(index: Int): Boolean = index in 0 until cardCount && matched[index]

    fun isFaceUp(index: Int): Boolean =
        index in 0 until cardCount && (matched[index] || index == firstUp || index == secondUp)

    /** Symbol at [index] if the card is face-up, else null (no peeking). */
    fun visibleSymbol(index: Int): Int? = if (isFaceUp(index)) deck[index] else null

    /**
     * Flip the card at [index]. Returns what happened; illegal flips
     * (out of range, already face-up/matched, game won) change nothing.
     * If a mismatch from the previous move is still showing, it is flipped
     * face-down first and this flip starts the next move.
     */
    fun flip(index: Int): FlipOutcome {
        if (isWon) return FlipOutcome.IGNORED_WON
        if (index !in 0 until cardCount) return FlipOutcome.IGNORED_OUT_OF_RANGE
        if (matched[index]) return FlipOutcome.IGNORED_MATCHED
        if (secondUp >= 0) resolveMismatch()
        if (index == firstUp) return FlipOutcome.IGNORED_FACE_UP

        flips++
        if (firstUp < 0) {
            firstUp = index
            return FlipOutcome.FIRST_CARD
        }
        moves++
        val first = firstUp
        return if (deck[first] == deck[index]) {
            matched[first] = true
            matched[index] = true
            matchedPairs++
            firstUp = -1
            if (isWon) FlipOutcome.WON else FlipOutcome.MATCH
        } else {
            secondUp = index
            FlipOutcome.MISMATCH
        }
    }

    /**
     * Flip a showing mismatch back face-down (UI calls this after its
     * reveal animation if the player hasn't flipped a third card yet).
     * No-op when no mismatch is showing.
     */
    fun resolveMismatch() {
        if (secondUp >= 0) {
            firstUp = -1
            secondUp = -1
        }
    }

    /**
     * Hint support: positions of one still-unmatched pair (the lowest
     * symbol id with both cards unmatched), or null when won. Pass
     * [excludingSymbols] (symbols already revealed by earlier hints) so
     * a repeat hint reveals a NEW pair instead of charging again for
     * the same two cards. The caller charges the hint through
     * [SeedhiLadder.onHint] before showing it.
     */
    fun hintPair(excludingSymbols: Set<Int> = emptySet()): Pair<Int, Int>? {
        for (symbol in 0 until pairs) {
            if (symbol in excludingSymbols) continue
            val positions = deck.indices.filter { deck[it] == symbol && !matched[it] }
            if (positions.size == 2) return positions[0] to positions[1]
        }
        return null
    }

    companion object {
        /** Deal for a Seedhi level definition (rows × cols from the ladder). */
        fun forLevel(def: SeedhiLevelDef, puzzleSeed: Long): FlipMatchGame {
            require(def.type == SeedhiPuzzleType.FLIP_MATCH) {
                "FlipMatchGame.forLevel needs a FLIP_MATCH def, was ${def.type}"
            }
            return FlipMatchGame(pairs = def.pairs, seed = puzzleSeed)
        }
    }
}

/** Result of one [FlipMatchGame.flip] call. */
enum class FlipOutcome {
    /** First card of a move is now face-up. */
    FIRST_CARD,

    /** Second card matched the first; both stay face-up. */
    MATCH,

    /** Second card did not match; both stay visible until resolved. */
    MISMATCH,

    /** The flip matched the final pair. */
    WON,

    IGNORED_OUT_OF_RANGE,
    IGNORED_MATCHED,
    IGNORED_FACE_UP,
    IGNORED_WON,
}
