package com.imkks.pidangal.domain

/**
 * Per-answer solve classes (plan §4.9; names recovered, thresholds ours).
 *
 * Classification is relative to the preset's par time:
 * - [ZAP]    correct in < 0.6 × par — instant recall
 * - [FLOW]   correct in 0.6–1.2 × par — healthy pace
 * - [GRIND]  correct in > 1.2 × par — got there, slowly
 * - [FREEZE] wrong in < 0.4 × par, or no answer at all — blanked / panic tap
 * - [CHOKE]  wrong in ≥ 0.4 × par — worked on it and still missed
 *
 * Note: the plan text defines choke as "wrong after > par" and freeze as
 * "wrong < 0.4 × par", leaving wrong answers between 0.4 × par and par
 * unclassified. We close the gap by calling every non-freeze wrong answer a
 * choke: the player engaged with the question and missed, which is the
 * actionable signal either way.
 */
enum class SolveClass(val label: String) {
    ZAP("Zap"),
    FLOW("Flow"),
    GRIND("Grind"),
    CHOKE("Choke"),
    FREEZE("Freeze"),
}

/**
 * One answered (or unanswered) question, reduced to what analysis needs.
 * [preset] is a stable string key (e.g. the sprint preset's enum name) so
 * domain code stays independent of any one game's preset type.
 */
data class PresetSample(
    val preset: String,
    val correct: Boolean,
    val ms: Long,
    val parMs: Long,
    val answered: Boolean = true,
)

/** Aggregated stats for one preset. [avgRatio] is mean ms/par (1.0 = par pace). */
data class PresetStats(
    val preset: String,
    val count: Int,
    val correct: Int,
    val accuracy: Double,
    val avgMs: Double,
    val avgRatio: Double,
    val classCounts: Map<SolveClass, Int>,
)

/** Solve-class breakdown over a set of answers (result-screen stacked bar). */
data class AnalysisSummary(
    val total: Int,
    val correct: Int,
    val counts: Map<SolveClass, Int>,
) {
    val accuracy: Double get() = if (total == 0) 0.0 else correct.toDouble() / total

    fun countOf(solveClass: SolveClass): Int = counts[solveClass] ?: 0

    fun fractionOf(solveClass: SolveClass): Double =
        if (total == 0) 0.0 else countOf(solveClass).toDouble() / total
}

object Analysis {

    /** Correct answers faster than this × par are [SolveClass.ZAP]. */
    const val ZAP_RATIO = 0.6

    /** Correct answers up to this × par are [SolveClass.FLOW]; slower is GRIND. */
    const val FLOW_MAX_RATIO = 1.2

    /** Wrong answers faster than this × par are [SolveClass.FREEZE]. */
    const val FREEZE_RATIO = 0.4

    /**
     * Minimum answers before any insight is shown (honest-data rule, plan
     * §4.9). Lowered 30 → 10 (difficulty report row 21) so weak-family
     * drill guidance reaches a beginner in their first session or two
     * instead of after ~30 answers; [MIN_PRESET_SAMPLE] still guards
     * calling out any single preset on thin data.
     */
    const val MIN_SAMPLE_FOR_INSIGHT = 10

    /** Minimum answers in one preset before it can be called out as weak. */
    const val MIN_PRESET_SAMPLE = 8

    /**
     * Classify one answer. [answered] = false (timeout / skipped / quit
     * mid-question) is always [SolveClass.FREEZE], whatever [ms] says.
     * [parMs] must be positive; non-positive values are treated as 1 ms so a
     * bad par can never crash analysis (everything becomes grind/choke).
     */
    fun classify(correct: Boolean, ms: Long, parMs: Long, answered: Boolean = true): SolveClass {
        if (!answered) return SolveClass.FREEZE
        val ratio = ms.coerceAtLeast(0).toDouble() / parMs.coerceAtLeast(1).toDouble()
        return if (correct) {
            when {
                ratio < ZAP_RATIO -> SolveClass.ZAP
                ratio <= FLOW_MAX_RATIO -> SolveClass.FLOW
                else -> SolveClass.GRIND
            }
        } else {
            if (ratio < FREEZE_RATIO) SolveClass.FREEZE else SolveClass.CHOKE
        }
    }

    fun classify(sample: PresetSample): SolveClass =
        classify(sample.correct, sample.ms, sample.parMs, sample.answered)

    /** Class breakdown over [samples]; every class key is present (0-filled). */
    fun summarize(samples: List<PresetSample>): AnalysisSummary {
        val counts = SolveClass.entries.associateWith { 0 }.toMutableMap()
        var correct = 0
        for (sample in samples) {
            val cls = classify(sample)
            counts[cls] = (counts[cls] ?: 0) + 1
            if (sample.correct) correct++
        }
        return AnalysisSummary(total = samples.size, correct = correct, counts = counts)
    }

    /** Per-preset stats, sorted weakest-first (accuracy asc, then avgRatio desc). */
    fun presetStats(samples: List<PresetSample>): List<PresetStats> {
        return samples.groupBy { it.preset }
            .map { (preset, group) ->
                val counts = SolveClass.entries.associateWith { 0 }.toMutableMap()
                for (sample in group) {
                    val cls = classify(sample)
                    counts[cls] = (counts[cls] ?: 0) + 1
                }
                val correct = group.count { it.correct }
                PresetStats(
                    preset = preset,
                    count = group.size,
                    correct = correct,
                    accuracy = if (group.isEmpty()) 0.0 else correct.toDouble() / group.size,
                    avgMs = group.map { it.ms }.average(),
                    avgRatio = group.map {
                        it.ms.coerceAtLeast(0).toDouble() / it.parMs.coerceAtLeast(1).toDouble()
                    }.average(),
                    classCounts = counts,
                )
            }
            .sortedWith(
                compareBy<PresetStats> { it.accuracy }
                    .thenByDescending { it.avgRatio }
                    .thenBy { it.preset }
            )
    }

    /**
     * The preset most worth drilling: lowest accuracy (ties broken by slower
     * average pace, then name for determinism). Returns null until there are
     * at least [minTotalSamples] answers overall and one preset with at least
     * [minPresetSamples] — no insight from thin data. Callers may still gate
     * the callout on the returned preset's accuracy via [presetStats] (e.g.
     * don't nag a player who is at 98% everywhere).
     */
    fun weakestPreset(
        samples: List<PresetSample>,
        minTotalSamples: Int = MIN_SAMPLE_FOR_INSIGHT,
        minPresetSamples: Int = MIN_PRESET_SAMPLE,
    ): String? {
        if (samples.size < minTotalSamples) return null
        return presetStats(samples)
            .firstOrNull { it.count >= minPresetSamples }
            ?.preset
    }
}
