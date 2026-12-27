package com.imkks.pidangal.games.puzzle

import com.imkks.pidangal.domain.BoutDifficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MemoryGamesTest {

    // -- MindSnap ---------------------------------------------------------------

    @Test
    fun `mindsnap config grows grid and lit count with level`() {
        var previousGrid = 0
        var previousLit = 0
        var previousFlash = Long.MAX_VALUE
        for (level in 1..MindSnapEngine.MAX_LEVEL) {
            val config = MindSnapEngine.configForLevel(level)
            assertTrue(config.gridSize in 3..5)
            assertTrue(config.gridSize >= previousGrid)
            assertTrue(config.litCount > previousLit || level == 6) // 7 lit on a bigger grid
            assertTrue(config.litCount >= previousLit)
            assertTrue(config.flashMs <= previousFlash)
            assertTrue(config.litCount < config.gridSize * config.gridSize)
            assertEquals(config.litCount + 2, config.maxTaps)
            previousGrid = config.gridSize
            previousLit = config.litCount
            previousFlash = config.flashMs
        }
        assertEquals(3, MindSnapEngine.configForLevel(1).gridSize)
        assertEquals(5, MindSnapEngine.configForLevel(10).gridSize)
        // Out-of-range levels clamp instead of crashing.
        assertEquals(1, MindSnapEngine.configForLevel(0).level)
        assertEquals(10, MindSnapEngine.configForLevel(99).level)
    }

    @Test
    fun `mindsnap rounds deterministic with distinct in-range lit cells`() {
        for (level in listOf(1, 4, 7, 10)) {
            for (seed in 1L..20L) {
                val a = MindSnapEngine.generate(level, seed, roundIndex = 2)
                val b = MindSnapEngine.generate(level, seed, roundIndex = 2)
                assertEquals(a.litCells, b.litCells)
                assertEquals(a.config.litCount, a.litCells.size)
                assertEquals(a.litCells.size, a.litCells.toSet().size)
                assertTrue(a.litCells.all { it in 0 until a.config.gridSize * a.config.gridSize })
            }
        }
        // Different rounds of one bout give different patterns (in general).
        val patterns = (0..9).map { MindSnapEngine.generate(5, seed = 1L, roundIndex = it).litSet }
        assertTrue(patterns.toSet().size > 5)
    }

    @Test
    fun `mindsnap scoring - perfect, partial, miss penalty, tap cap`() {
        val round = MindSnapEngine.generate(level = 3, seed = 9L)
        val perfect = MindSnapEngine.score(round, round.litCells)
        assertTrue(perfect.perfect)
        assertEquals(round.config.litCount, perfect.hits)
        assertEquals(0, perfect.misses)
        assertEquals(MindSnapEngine.perfectPoints(3), perfect.points)
        assertEquals(80, MindSnapEngine.perfectPoints(1))

        // Order does not matter in GRID mode.
        assertTrue(MindSnapEngine.score(round, round.litCells.reversed()).perfect)

        // Half the tiles, no misses: roughly half the points.
        val half = MindSnapEngine.score(round, round.litCells.take(round.config.litCount / 2))
        assertFalse(half.perfect)
        assertTrue(half.points in 1 until perfect.points)

        // Misses cancel hits; all-miss floors at zero, never negative.
        val dark = (0 until round.config.gridSize * round.config.gridSize)
            .filter { it !in round.litSet }
        val sloppy = MindSnapEngine.score(round, round.litCells.take(2) + dark.take(2))
        assertEquals(2, sloppy.hits)
        assertEquals(2, sloppy.misses)
        assertEquals(0, sloppy.points)
        assertEquals(0, MindSnapEngine.score(round, dark).points)

        // Duplicate taps count once; taps beyond maxTaps are ignored.
        val dupes = MindSnapEngine.score(round, round.litCells + round.litCells)
        assertTrue(dupes.perfect)
    }

    @Test
    fun `mindsnap sequence mode requires flash order`() {
        val round = MindSnapEngine.generate(
            level = 4, seed = 3L, mode = MindSnapMode.SEQUENCE,
        )
        assertTrue(MindSnapEngine.score(round, round.litCells).perfect)
        val reversed = MindSnapEngine.score(round, round.litCells.reversed())
        assertFalse(reversed.perfect)
        // A wrong tap does not advance the sequence: recover and finish.
        val dark = (0 until round.config.gridSize * round.config.gridSize)
            .first { it !in round.litSet }
        val recovered = MindSnapEngine.score(round, listOf(dark) + round.litCells)
        assertEquals(round.config.litCount, recovered.hits)
        assertEquals(1, recovered.misses)
        assertFalse(recovered.perfect)
    }

    // -- Pinball Recall -----------------------------------------------------------

    @Test
    fun `pinball deterministic, path consistent, always deflects`() {
        for (level in listOf(1, 3, 6, 10)) {
            for (seed in 1L..20L) {
                val a = PinballEngine.generate(level, seed, roundIndex = 1)
                val b = PinballEngine.generate(level, seed, roundIndex = 1)
                assertEquals(a.pegs, b.pegs)
                assertEquals(a.entryColumn, b.entryColumn)
                assertEquals(a.exitColumn, b.exitColumn)
                assertEquals(a.config.rows + 1, a.pathColumns.size)
                assertEquals(a.entryColumn, a.pathColumns.first())
                assertEquals(a.exitColumn, a.pathColumns.last())
                assertTrue(a.deflections >= 2)
                assertTrue(a.exitColumn != a.entryColumn)
                assertTrue(a.pathColumns.all { it in 0 until a.config.columns })
                // Path steps by at most one column per row.
                for (i in 1 until a.pathColumns.size) {
                    assertTrue(abs(a.pathColumns[i] - a.pathColumns[i - 1]) <= 1)
                }
                // Re-simulating the board reproduces the round exactly.
                val (path, deflections) = PinballEngine.simulate(a.config, a.pegs, a.entryColumn)
                assertEquals(a.pathColumns, path)
                assertEquals(a.deflections, deflections)
                // pegAt agrees with the peg list.
                for (peg in a.pegs) assertEquals(peg, a.pegAt(peg.row, peg.col))
            }
        }
    }

    @Test
    fun `pinball config scales and scoring pays exact and off-by-one`() {
        var previousRows = 0
        var previousDensity = 0.0
        for (level in 1..PinballEngine.MAX_LEVEL) {
            val config = PinballEngine.configForLevel(level)
            assertTrue(config.rows >= previousRows)
            assertTrue(config.pegDensity > previousDensity)
            assertTrue(config.columns in 5..7)
            previousRows = config.rows
            previousDensity = config.pegDensity
        }
        val round = PinballEngine.generate(level = 5, seed = 2L)
        assertEquals(120, PinballEngine.pointsFor(round, round.exitColumn))
        val neighbour = if (round.exitColumn > 0) round.exitColumn - 1 else round.exitColumn + 1
        assertEquals(40, PinballEngine.pointsFor(round, neighbour))
        val far = (0 until round.config.columns)
            .firstOrNull { abs(it - round.exitColumn) > 1 }
        if (far != null) assertEquals(0, PinballEngine.pointsFor(round, far))
    }

    @Test
    fun `pinball wall reflection on a hand-built board`() {
        val config = PinballConfig(level = 1, columns = 5, rows = 2, pegDensity = 0.0, studyMs = 1000)
        // Peg at the left wall pointing outward reflects the ball inward.
        val pegs = listOf(PinballPeg(row = 0, col = 0, direction = -1))
        val (path, deflections) = PinballEngine.simulate(config, pegs, entryColumn = 0)
        assertEquals(listOf(0, 1, 1), path)
        assertEquals(1, deflections)
        // No peg in the ball's column: straight drop.
        val (straight, none) = PinballEngine.simulate(config, pegs, entryColumn = 3)
        assertEquals(listOf(3, 3, 3), straight)
        assertEquals(0, none)
    }

    // -- Flash Anzan ----------------------------------------------------------------

    @Test
    fun `anzan session is 3 rounds with correct sums, deterministic`() {
        for (level in listOf(1, 5, 10)) {
            val a = AnzanEngine.generateSession(level, seed = 77L)
            val b = AnzanEngine.generateSession(level, seed = 77L)
            assertEquals(AnzanEngine.ROUNDS, a.size)
            assertEquals(a.map { it.numbers }, b.map { it.numbers })
            for (round in a) {
                assertEquals(round.numbers.sum(), round.sum)
                assertEquals(round.config.count, round.numbers.size)
                assertTrue(round.sum > 0)
                // No zero, no immediate repeat (reads as a glitch when flashing).
                assertTrue(round.numbers.none { it == 0 })
                for (i in 1 until round.numbers.size) {
                    assertTrue(abs(round.numbers[i]) != abs(round.numbers[i - 1]))
                }
            }
        }
    }

    @Test
    fun `anzan digit counts and negative running total`() {
        for (level in 1..AnzanEngine.MAX_LEVEL) {
            val config = AnzanEngine.configForLevel(level)
            for (seed in 1L..10L) {
                for (round in AnzanEngine.generateSession(level, seed)) {
                    var running = 0
                    for (number in round.numbers) {
                        val digits = abs(number).toString().length
                        assertEquals(config.digits, digits)
                        running += number
                        assertTrue("running total must stay positive", running > 0)
                    }
                }
            }
        }
        // Negatives appear at high levels, never at low levels.
        val lowNumbers = (1L..20L).flatMap {
            AnzanEngine.generateSession(3, it).flatMap { round -> round.numbers }
        }
        assertTrue(lowNumbers.all { it > 0 })
        val highNumbers = (1L..20L).flatMap {
            AnzanEngine.generateSession(10, it).flatMap { round -> round.numbers }
        }
        assertTrue(highNumbers.any { it < 0 })
    }

    @Test
    fun `anzan config monotonic and points scale`() {
        var previousCount = 0
        var previousInterval = Long.MAX_VALUE
        for (level in 1..AnzanEngine.MAX_LEVEL) {
            val config = AnzanEngine.configForLevel(level)
            assertTrue(config.count > previousCount)
            assertTrue(config.intervalMs < previousInterval || config.intervalMs == 350L)
            previousCount = config.count
            previousInterval = config.intervalMs
        }
        val easy = AnzanEngine.generateSession(1, seed = 1L).first()
        val hard = AnzanEngine.generateSession(10, seed = 1L).first()
        assertEquals(0, AnzanEngine.pointsFor(easy, correct = false))
        assertTrue(AnzanEngine.pointsFor(easy, correct = true) >= AnzanEngine.BASE_POINTS)
        assertTrue(
            AnzanEngine.pointsFor(hard, correct = true) >
                AnzanEngine.pointsFor(easy, correct = true),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `anzan config rejects nonsense`() {
        AnzanConfig(count = 1, digits = 1, intervalMs = 500)
    }

    // -- Difficulty tuning rows 15-17 -------------------------------------------

    @Test
    fun `pinball bot exact probability is recall squared, 5 drops`() {
        assertEquals(5, PinballEngine.DROPS)
        // Tier 2 recall 0.63 -> exact 0.3969 (was 0.63); Easy cubes it.
        assertEquals(0.63 * 0.63, PinballEngine.botExactProbability(0.63), 1e-9)
        assertEquals(
            0.63 * 0.63 * 0.63,
            PinballEngine.botExactProbability(0.63, BoutDifficulty.EASY), 1e-9,
        )
        assertEquals(0.35, PinballEngine.BOT_OFF_BY_ONE_SHARE, 1e-9)
        val exact = PinballEngine.botExactProbability(0.63)
        assertEquals(120, PinballEngine.botPointsForRoll(exact - 0.01, 0.63))
        assertEquals(
            40,
            PinballEngine.botPointsForRoll(
                exact + (1.0 - exact) * 0.35 - 0.01, 0.63,
            ),
        )
        assertEquals(0, PinballEngine.botPointsForRoll(0.99, 0.63))
        // Easy board is smaller with longer study time.
        val standard = PinballEngine.configForLevel(2)
        val easy = PinballEngine.configForLevel(2, BoutDifficulty.EASY)
        assertTrue(easy.columns < standard.columns)
        assertTrue(easy.studyMs > standard.studyMs)
    }

    @Test
    fun `anzan bot probability accuracy minus 0_35 and slower flash`() {
        // Tier 2 accuracy 0.84 -> 0.49 (was 0.84); floor 0.05.
        assertEquals(0.49, AnzanEngine.botRoundProbability(0.84), 1e-9)
        assertEquals(0.05, AnzanEngine.botRoundProbability(0.30), 1e-9)
        // Row 16 interval: 1400 - 70*level (level 2: 910 -> 1260ms).
        assertEquals(1260L, AnzanEngine.configForLevel(2).intervalMs)
        assertEquals(1330L, AnzanEngine.configForLevel(1).intervalMs)
        // Easy: fewer numbers, slower; Hard: more numbers, faster.
        val standard = AnzanEngine.configForLevel(2)
        val easy = AnzanEngine.configForLevel(2, BoutDifficulty.EASY)
        val hard = AnzanEngine.configForLevel(2, BoutDifficulty.HARD)
        assertEquals(4, easy.count)
        assertTrue(easy.intervalMs > standard.intervalMs)
        assertTrue(hard.count > standard.count)
        assertTrue(hard.intervalMs < standard.intervalMs)
    }

    @Test
    fun `mindsnap sequence step floor 450 and bot miss penalty full`() {
        // Level 2: flash 1500ms over 4 lit -> 375ms raw, floored to 450.
        assertEquals(
            450L,
            MindSnapEngine.sequenceStepMs(MindSnapEngine.configForLevel(2)),
        )
        // Bot misses cancel hits fully (was half rate): 3 hits 1 miss of
        // 4 at level 2 (perfect 88) -> 88 * 2/4 = 44, not 55.
        assertEquals(88, MindSnapEngine.perfectPoints(2))
        assertEquals(44, MindSnapEngine.botPoints(level = 2, litCount = 4, hits = 3, misses = 1))
        assertEquals(88, MindSnapEngine.botPoints(level = 2, litCount = 4, hits = 4, misses = 0))
        assertEquals(0, MindSnapEngine.botPoints(level = 2, litCount = 4, hits = 1, misses = 3))
        // Easy: fewer lit, longer flash.
        val standard = MindSnapEngine.configForLevel(4)
        val easy = MindSnapEngine.configForLevel(4, BoutDifficulty.EASY)
        assertTrue(easy.litCount < standard.litCount)
        assertTrue(easy.flashMs > standard.flashMs)
        assertTrue(easy.gridSize <= standard.gridSize)
    }
}
