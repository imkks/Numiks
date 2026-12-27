package com.imkks.pidangal.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisTest {

    private val par = 2000L

    @Test
    fun `correct answer thresholds`() {
        assertEquals(SolveClass.ZAP, Analysis.classify(true, 0, par))
        assertEquals(SolveClass.ZAP, Analysis.classify(true, 1199, par)) // < 0.6 par
        assertEquals(SolveClass.FLOW, Analysis.classify(true, 1200, par)) // = 0.6 par
        assertEquals(SolveClass.FLOW, Analysis.classify(true, 2000, par)) // = par
        assertEquals(SolveClass.FLOW, Analysis.classify(true, 2400, par)) // = 1.2 par
        assertEquals(SolveClass.GRIND, Analysis.classify(true, 2401, par)) // > 1.2 par
        assertEquals(SolveClass.GRIND, Analysis.classify(true, 20_000, par))
    }

    @Test
    fun `wrong answer thresholds close the plan gap as choke`() {
        assertEquals(SolveClass.FREEZE, Analysis.classify(false, 0, par))
        assertEquals(SolveClass.FREEZE, Analysis.classify(false, 799, par)) // < 0.4 par
        assertEquals(SolveClass.CHOKE, Analysis.classify(false, 800, par)) // = 0.4 par
        assertEquals(SolveClass.CHOKE, Analysis.classify(false, 1500, par)) // 0.4..1.0 par gap
        assertEquals(SolveClass.CHOKE, Analysis.classify(false, 2001, par)) // > par
    }

    @Test
    fun `no answer is always freeze`() {
        assertEquals(SolveClass.FREEZE, Analysis.classify(false, 60_000, par, answered = false))
        assertEquals(SolveClass.FREEZE, Analysis.classify(true, 100, par, answered = false))
    }

    @Test
    fun `summary counts every class`() {
        val samples = listOf(
            PresetSample("ADD", correct = true, ms = 500, parMs = par), // zap
            PresetSample("ADD", correct = true, ms = 2000, parMs = par), // flow
            PresetSample("SUB", correct = true, ms = 4000, parMs = par), // grind
            PresetSample("SUB", correct = false, ms = 3000, parMs = par), // choke
            PresetSample("MULT", correct = false, ms = 100, parMs = par), // freeze
            PresetSample("MULT", correct = false, ms = 9000, parMs = par, answered = false), // freeze
        )
        val summary = Analysis.summarize(samples)
        assertEquals(6, summary.total)
        assertEquals(3, summary.correct)
        assertEquals(0.5, summary.accuracy, 1e-9)
        assertEquals(1, summary.countOf(SolveClass.ZAP))
        assertEquals(1, summary.countOf(SolveClass.FLOW))
        assertEquals(1, summary.countOf(SolveClass.GRIND))
        assertEquals(1, summary.countOf(SolveClass.CHOKE))
        assertEquals(2, summary.countOf(SolveClass.FREEZE))
        assertEquals(2.0 / 6.0, summary.fractionOf(SolveClass.FREEZE), 1e-9)

        val empty = Analysis.summarize(emptyList())
        assertEquals(0, empty.total)
        assertEquals(0.0, empty.accuracy, 1e-9)
        assertTrue(empty.counts.values.all { it == 0 })
    }

    @Test
    fun `weakest preset needs minimum sample`() {
        fun sample(preset: String, correct: Boolean) =
            PresetSample(preset, correct, ms = 1500, parMs = par)

        // Guidance gate lowered 30 -> 10 (difficulty report row 21).
        assertEquals(10, Analysis.MIN_SAMPLE_FOR_INSIGHT)

        // 9 answers: under the insight guard even with an obvious weakness.
        val thin = List(5) { sample("ADD", true) } + List(4) { sample("DIV", false) }
        assertNull(Analysis.weakestPreset(thin))

        // 10 answers but the weak preset itself is thin (< 8): the preset
        // with enough samples is reported instead of guessing on DIV.
        val thinPreset = List(8) { sample("ADD", true) } + List(2) { sample("DIV", false) }
        assertEquals("ADD", Analysis.weakestPreset(thinPreset))

        // Clear weakness with enough data.
        val clear = List(20) { sample("ADD", true) } +
            List(10) { sample("MULT", it % 2 == 0) } + // 50%
            List(10) { sample("DIV", it % 5 == 0) } // 20%
        assertEquals("DIV", Analysis.weakestPreset(clear))
    }

    @Test
    fun `preset stats sorted weakest first with pace tiebreak`() {
        fun sample(preset: String, correct: Boolean, ms: Long) =
            PresetSample(preset, correct, ms = ms, parMs = par)

        val samples = listOf(
            sample("ADD", true, 1000), sample("ADD", true, 1000), // 100%, ratio .5
            sample("SUB", true, 3000), sample("SUB", false, 3000), // 50%, ratio 1.5
            sample("MULT", true, 1000), sample("MULT", false, 1000), // 50%, ratio .5
        )
        val stats = Analysis.presetStats(samples)
        assertEquals(listOf("SUB", "MULT", "ADD"), stats.map { it.preset })
        assertEquals(0.5, stats[0].accuracy, 1e-9)
        assertEquals(1.5, stats[0].avgRatio, 1e-9)
        assertEquals(3000.0, stats[0].avgMs, 1e-9)
        assertEquals(1, stats[0].classCounts[SolveClass.GRIND])
        assertEquals(1, stats[0].classCounts[SolveClass.CHOKE])
    }
}
