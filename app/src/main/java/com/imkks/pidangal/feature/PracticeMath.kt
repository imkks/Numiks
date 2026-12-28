package com.imkks.pidangal.feature

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imkks.pidangal.design.BarlowCondensed
import com.imkks.pidangal.design.ComboFlame
import com.imkks.pidangal.design.GlyphKind
import com.imkks.pidangal.design.LocalReducedMotion
import com.imkks.pidangal.design.MidnightArena
import com.imkks.pidangal.design.NumericKeypad
import com.imkks.pidangal.design.PrimaryCta
import com.imkks.pidangal.design.shake
import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.games.blitz.AbilityGenerator
import com.imkks.pidangal.games.blitz.AbilityPreset
import com.imkks.pidangal.games.blitz.AbilityQuestion
import com.imkks.pidangal.games.blitz.TimeBankRules
import com.imkks.pidangal.games.puzzle.AnzanConfig
import com.imkks.pidangal.games.puzzle.AnzanEngine
import com.imkks.pidangal.games.sprint.Op
import com.imkks.pidangal.games.sprint.Preset
import com.imkks.pidangal.games.sprint.Question
import com.imkks.pidangal.games.sprint.SprintGenerator
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.delay

/**
 * Solo practice for the math/blitz games: Sprint, Ability, Time Bank,
 * Fastest Finger, Flash Anzan.
 *
 * Practice is alone and endless: no rival, no verdict, and nothing here
 * writes rating / Pies / streak / quest / bout state — the only record is
 * [PracticeSession.record], exactly once per attempted answer (a revealed
 * solution counts as a missed attempt; hints and skips never record).
 * Exit is the shell's job, available at any moment.
 *
 * Reuse note: the bout *sessions* (SprintSession, AbilitySession,
 * TimeBankSession, FastestFingerSession) encode bout death — 60/90 s
 * clocks, bank bust, bot race, lockout — so practice wraps the underlying
 * *generators* (SprintGenerator, AbilityGenerator, AnzanEngine) plus
 * TimeBankRules constants, and owns its own gentle clocks. Difficulty
 * drives content through [BoutDifficulty.contentRating] of a fixed base
 * rating per game (see [practiceBaseRating]); changing difficulty
 * re-deals a fresh question at the new level and keeps the session tally.
 */
@Composable
fun PracticeMathScreen(
    game: String,
    difficulty: BoutDifficulty,
    onDifficultyChange: (BoutDifficulty) -> Unit,
    onExit: () -> Unit,
    onFight: (String) -> Unit,
) {
    when (game) {
        "sprint" -> SprintPractice(difficulty, onDifficultyChange, onExit, onFight)
        "ability" -> AbilityPractice(difficulty, onDifficultyChange, onExit, onFight)
        "timebank" -> TimeBankPractice(difficulty, onDifficultyChange, onExit, onFight)
        "fastest" -> FastestPractice(difficulty, onDifficultyChange, onExit, onFight)
        "flash_anzan" -> AnzanPractice(difficulty, onDifficultyChange, onExit, onFight)
        else -> UnknownPractice(game, difficulty, onDifficultyChange, onExit, onFight)
    }
}

@Composable
private fun UnknownPractice(
    game: String,
    difficulty: BoutDifficulty,
    onDifficultyChange: (BoutDifficulty) -> Unit,
    onExit: () -> Unit,
    onFight: (String) -> Unit,
) {
    val session = remember { PracticeSession() }
    PracticeShell(
        title = practiceTitle(game),
        gameId = game,
        difficulty = difficulty,
        onDifficultyChange = onDifficultyChange,
        session = session,
        onExit = onExit,
        onFight = onFight,
    ) {
        Text(
            "Pick a game to practise.",
            color = MidnightArena.Muted,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
    }
}

private enum class PracticePhase { Answering, Feedback }

private fun nowMs(): Long = System.nanoTime() / 1_000_000L

// ---------------------------------------------------------------------------
// Sprint — endless questions, clock counts up, nothing dies at 60 s.
// ---------------------------------------------------------------------------

@Composable
private fun SprintPractice(
    difficulty: BoutDifficulty,
    onDifficultyChange: (BoutDifficulty) -> Unit,
    onExit: () -> Unit,
    onFight: (String) -> Unit,
) {
    val session = remember { PracticeSession() }
    PracticeShell(
        title = practiceTitle("sprint"),
        gameId = "sprint",
        difficulty = difficulty,
        onDifficultyChange = onDifficultyChange,
        session = session,
        onExit = onExit,
        onFight = onFight,
    ) {
        SprintPracticeBody(session, difficulty)
    }
}

@Composable
private fun SprintPracticeBody(session: PracticeSession, difficulty: BoutDifficulty) {
    val seed = remember { System.nanoTime() }
    val generator = remember(difficulty) {
        SprintGenerator(rating = practiceBaseRating("sprint"), seed = seed, difficulty = difficulty)
    }
    var question by remember(difficulty) { mutableStateOf(generator.next()) }
    var input by remember(difficulty) { mutableStateOf("") }
    var phase by remember(difficulty) { mutableStateOf(PracticePhase.Answering) }
    var feedbackCorrect by remember(difficulty) { mutableStateOf<Boolean?>(null) }
    var feedbackMessage by remember(difficulty) { mutableStateOf("Type the answer") }
    var shownAtMs by remember(difficulty) { mutableLongStateOf(nowMs()) }
    var wrongTick by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }
    var elapsedMs by remember { mutableLongStateOf(0L) }

    // Elapsed practice clock: counts up forever, freezes for nothing.
    LaunchedEffect(Unit) {
        val start = System.nanoTime()
        while (true) {
            delay(250)
            elapsedMs = (System.nanoTime() - start) / 1_000_000L
        }
    }

    fun resolve(ok: Boolean, message: String) {
        if (phase != PracticePhase.Answering) return
        phase = PracticePhase.Feedback
        session.record(ok)
        streak = if (ok) streak + 1 else 0
        feedbackCorrect = ok
        feedbackMessage = message
        if (!ok) wrongTick++
    }

    fun submit(value: String) {
        val given = value.toIntOrNull() ?: return
        val ok = given == question.answer
        val solve = formatSolveSeconds(nowMs() - shownAtMs)
        resolve(
            ok,
            if (ok) "✓ ${question.answer} · $solve\n${sprintBreakdown(question)}"
            else "✗ Answer ${question.answer} · you $given\n${sprintBreakdown(question)}",
        )
    }

    fun next() {
        question = generator.next()
        input = ""
        phase = PracticePhase.Answering
        feedbackCorrect = null
        feedbackMessage = "Type the answer"
        shownAtMs = nowMs()
    }

    Column(
        // Scrollable so Hint/Solution/Next stay reachable on short screens.
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconNumber(GlyphKind.CLOCK, formatPracticeClock(elapsedMs), tint = MidnightArena.Cyan)
            Spacer(Modifier.weight(1f))
            ComboFlame(combo = streak, modifier = Modifier.height(40.dp))
        }
        PracticeQuestionCard(question.text)
        PracticeFeedbackSlot(feedbackCorrect, feedbackMessage)
        PracticeAnswerEntry(
            input = input,
            answer = question.answer,
            enabled = phase == PracticePhase.Answering,
            wrongTick = wrongTick,
            borderColor = feedbackBorderColor(feedbackCorrect),
            onInput = { input = it },
            onSubmit = { submit(it) },
        )
        PracticeActionRow(
            onHint = {
                if (phase == PracticePhase.Answering) feedbackCorrect = null
                feedbackMessage = sprintHint(question)
            },
            onSolution = {
                if (phase == PracticePhase.Answering) {
                    resolve(false, "Answer ${question.answer}\n${sprintBreakdown(question)}")
                } else {
                    feedbackMessage = sprintBreakdown(question)
                }
            },
            onNext = { next() },
        )
    }
}

// ---------------------------------------------------------------------------
// Ability — mixed presets endless, feedback names the preset, combo flame.
// ---------------------------------------------------------------------------

@Composable
private fun AbilityPractice(
    difficulty: BoutDifficulty,
    onDifficultyChange: (BoutDifficulty) -> Unit,
    onExit: () -> Unit,
    onFight: (String) -> Unit,
) {
    val session = remember { PracticeSession() }
    PracticeShell(
        title = practiceTitle("ability"),
        gameId = "ability",
        difficulty = difficulty,
        onDifficultyChange = onDifficultyChange,
        session = session,
        onExit = onExit,
        onFight = onFight,
    ) {
        AbilityPracticeBody(session, difficulty)
    }
}

@Composable
private fun AbilityPracticeBody(session: PracticeSession, difficulty: BoutDifficulty) {
    val seed = remember { System.nanoTime() }
    val generator = remember(difficulty) {
        AbilityGenerator(rating = practiceBaseRating("ability"), seed = seed, difficulty = difficulty)
    }
    var question by remember(difficulty) { mutableStateOf(generator.next()) }
    var input by remember(difficulty) { mutableStateOf("") }
    var phase by remember(difficulty) { mutableStateOf(PracticePhase.Answering) }
    var feedbackCorrect by remember(difficulty) { mutableStateOf<Boolean?>(null) }
    var feedbackMessage by remember(difficulty) { mutableStateOf("Type the answer") }
    var shownAtMs by remember(difficulty) { mutableLongStateOf(nowMs()) }
    var wrongTick by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }
    var bestStreak by remember { mutableIntStateOf(0) }

    fun resolve(ok: Boolean, message: String) {
        if (phase != PracticePhase.Answering) return
        phase = PracticePhase.Feedback
        session.record(ok)
        streak = if (ok) streak + 1 else 0
        if (streak > bestStreak) bestStreak = streak
        feedbackCorrect = ok
        feedbackMessage = message
        if (!ok) wrongTick++
    }

    fun submit(value: String) {
        val given = value.toIntOrNull() ?: return
        val ok = given == question.answer
        val solve = formatSolveSeconds(nowMs() - shownAtMs)
        resolve(
            ok,
            if (ok) "✓ ${question.preset.label} · ${question.answer} · $solve\n${abilityBreakdown(question)}"
            else "✗ ${question.preset.label} · Answer ${question.answer} · you $given\n${abilityBreakdown(question)}",
        )
    }

    fun next() {
        question = generator.next()
        input = ""
        phase = PracticePhase.Answering
        feedbackCorrect = null
        feedbackMessage = "Type the answer"
        shownAtMs = nowMs()
    }

    Column(
        // Scrollable so Hint/Solution/Next stay reachable on short screens.
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            PracticeChip(question.preset.label)
            if (bestStreak >= 2) {
                Spacer(Modifier.width(8.dp))
                IconNumber(GlyphKind.FLAME, "best x$bestStreak", tint = MidnightArena.Muted)
            }
            Spacer(Modifier.weight(1f))
            ComboFlame(combo = streak, modifier = Modifier.height(40.dp))
        }
        PracticeQuestionCard(question.text)
        PracticeFeedbackSlot(feedbackCorrect, feedbackMessage)
        PracticeAnswerEntry(
            input = input,
            answer = question.answer,
            enabled = phase == PracticePhase.Answering,
            wrongTick = wrongTick,
            borderColor = feedbackBorderColor(feedbackCorrect),
            onInput = { input = it },
            onSubmit = { submit(it) },
        )
        PracticeActionRow(
            onHint = {
                if (phase == PracticePhase.Answering) feedbackCorrect = null
                feedbackMessage = abilityHint(question.preset)
            },
            onSolution = {
                if (phase == PracticePhase.Answering) {
                    resolve(
                        false,
                        "${question.preset.label} · Answer ${question.answer}\n${abilityBreakdown(question)}",
                    )
                } else {
                    feedbackMessage = abilityBreakdown(question)
                }
            },
            onNext = { next() },
        )
    }
}

// ---------------------------------------------------------------------------
// Time Bank — endless bank, +3 s / −3 s, floored at 5 s so it never busts.
// The bank freezes while feedback is on screen (reading time is free);
// hints are free but the bank keeps draining while you think.
// ---------------------------------------------------------------------------

@Composable
private fun TimeBankPractice(
    difficulty: BoutDifficulty,
    onDifficultyChange: (BoutDifficulty) -> Unit,
    onExit: () -> Unit,
    onFight: (String) -> Unit,
) {
    val session = remember { PracticeSession() }
    PracticeShell(
        title = practiceTitle("timebank"),
        gameId = "timebank",
        difficulty = difficulty,
        onDifficultyChange = onDifficultyChange,
        session = session,
        onExit = onExit,
        onFight = onFight,
    ) {
        TimeBankPracticeBody(session, difficulty)
    }
}

@Composable
private fun TimeBankPracticeBody(session: PracticeSession, difficulty: BoutDifficulty) {
    val seed = remember { System.nanoTime() }
    val generator = remember(difficulty) {
        SprintGenerator(rating = practiceBaseRating("timebank"), seed = seed, difficulty = difficulty)
    }
    val maxBankMs = TimeBankRules.maxBankMsFor(difficulty)
    var question by remember(difficulty) { mutableStateOf(generator.next()) }
    var input by remember(difficulty) { mutableStateOf("") }
    var phase by remember(difficulty) { mutableStateOf(PracticePhase.Answering) }
    var feedbackCorrect by remember(difficulty) { mutableStateOf<Boolean?>(null) }
    var feedbackMessage by remember(difficulty) { mutableStateOf("Correct +3s · Wrong −3s") }
    var elapsedMs by remember(difficulty) { mutableLongStateOf(0L) }
    var bankAnchorMs by remember(difficulty) {
        mutableLongStateOf(TimeBankRules.startBankMsFor(difficulty))
    }
    var anchorAtMs by remember(difficulty) { mutableLongStateOf(0L) }
    var lastDeltaMs by remember(difficulty) { mutableStateOf<Long?>(null) }
    var wrongTick by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }

    val bankMs = practiceBankDrained(bankAnchorMs, anchorAtMs, elapsedMs, maxBankMs)

    // Bank clock: advances only while answering, so feedback reading is free.
    LaunchedEffect(phase, difficulty) {
        if (phase != PracticePhase.Answering) return@LaunchedEffect
        var last = System.nanoTime()
        while (true) {
            delay(50)
            val now = System.nanoTime()
            elapsedMs += (now - last) / 1_000_000L
            last = now
        }
    }

    fun resolve(ok: Boolean, head: String) {
        if (phase != PracticePhase.Answering) return
        val (newBank, applied) = practiceBankAfterAnswer(bankMs, ok, maxBankMs)
        bankAnchorMs = newBank
        anchorAtMs = elapsedMs
        lastDeltaMs = applied
        phase = PracticePhase.Feedback
        session.record(ok)
        streak = if (ok) streak + 1 else 0
        feedbackCorrect = ok
        feedbackMessage =
            "$head · ${practiceBankDeltaLabel(applied, ok, newBank, maxBankMs)}" +
                " · bank ${bankSecondsLabel(newBank)}\n${sprintBreakdown(question)}"
        if (!ok) wrongTick++
    }

    fun submit(value: String) {
        val given = value.toIntOrNull() ?: return
        val ok = given == question.answer
        resolve(ok, if (ok) "✓ ${question.answer}" else "✗ Answer ${question.answer} · you $given")
    }

    fun next() {
        question = generator.next()
        input = ""
        phase = PracticePhase.Answering
        feedbackCorrect = null
        feedbackMessage = "Correct +3s · Wrong −3s"
        lastDeltaMs = null
    }

    Column(
        // Scrollable so Hint/Solution/Next stay reachable on short screens.
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconNumber(
                GlyphKind.CLOCK,
                bankSecondsLabel(bankMs),
                tint = if (bankMs < 10_000L) MidnightArena.Rose else MidnightArena.Cyan,
            )
            lastDeltaMs?.let { delta ->
                Spacer(Modifier.width(10.dp))
                Text(
                    practiceBankDeltaLabel(delta, delta >= 0, bankMs, maxBankMs),
                    fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = if (delta >= 0) MidnightArena.Lime else MidnightArena.Rose,
                )
            }
            Spacer(Modifier.weight(1f))
            IconNumber(GlyphKind.TARGET, formatPracticeClock(elapsedMs), tint = MidnightArena.Muted)
            Spacer(Modifier.width(10.dp))
            ComboFlame(combo = streak, modifier = Modifier.height(40.dp))
        }
        PracticeBankBar(bankMs = bankMs, maxBankMs = maxBankMs)
        PracticeQuestionCard(question.text)
        PracticeFeedbackSlot(feedbackCorrect, feedbackMessage)
        PracticeAnswerEntry(
            input = input,
            answer = question.answer,
            enabled = phase == PracticePhase.Answering,
            wrongTick = wrongTick,
            borderColor = feedbackBorderColor(feedbackCorrect),
            onInput = { input = it },
            onSubmit = { submit(it) },
        )
        PracticeActionRow(
            onHint = {
                if (phase == PracticePhase.Answering) feedbackCorrect = null
                feedbackMessage = sprintHint(question)
            },
            onSolution = {
                if (phase == PracticePhase.Answering) {
                    resolve(false, "Answer ${question.answer}")
                } else {
                    feedbackMessage = sprintBreakdown(question)
                }
            },
            onNext = { next() },
        )
    }
}

// ---------------------------------------------------------------------------
// Fastest Finger — one question, four options, tap. No lockout, no rival:
// feedback races your time against par, wrong highlights the answer.
// ---------------------------------------------------------------------------

private data class FastestPracticeRound(val question: Question, val options: List<Int>)

@Composable
private fun FastestPractice(
    difficulty: BoutDifficulty,
    onDifficultyChange: (BoutDifficulty) -> Unit,
    onExit: () -> Unit,
    onFight: (String) -> Unit,
) {
    val session = remember { PracticeSession() }
    PracticeShell(
        title = practiceTitle("fastest"),
        gameId = "fastest",
        difficulty = difficulty,
        onDifficultyChange = onDifficultyChange,
        session = session,
        onExit = onExit,
        onFight = onFight,
    ) {
        FastestPracticeBody(session, difficulty)
    }
}

@Composable
private fun FastestPracticeBody(session: PracticeSession, difficulty: BoutDifficulty) {
    val seed = remember { System.nanoTime() }
    val generator = remember(difficulty) {
        SprintGenerator(rating = practiceBaseRating("fastest"), seed = seed, difficulty = difficulty)
    }
    var roundIndex by remember(difficulty) { mutableIntStateOf(0) }
    var round by remember(difficulty) {
        val q = generator.next()
        mutableStateOf(FastestPracticeRound(q, fastestOptions(q.answer, seed)))
    }
    var phase by remember(difficulty) { mutableStateOf(PracticePhase.Answering) }
    var feedbackCorrect by remember(difficulty) { mutableStateOf<Boolean?>(null) }
    var feedbackMessage by remember(difficulty) { mutableStateOf("Tap the answer") }
    var selected by remember(difficulty) { mutableStateOf<Int?>(null) }
    var eliminated by remember(difficulty) { mutableStateOf<Int?>(null) }
    var shownAtMs by remember(difficulty) { mutableLongStateOf(nowMs()) }
    var questionElapsedMs by remember(difficulty) { mutableLongStateOf(0L) }
    var lastSolveMs by remember(difficulty) { mutableLongStateOf(0L) }
    var streak by remember { mutableIntStateOf(0) }

    val question = round.question
    // Clock text and par bar read the same value; in feedback that is the
    // recorded solve time, not the last 50 ms tick before the tap.
    val shownSolveMs = if (phase == PracticePhase.Answering) questionElapsedMs else lastSolveMs

    LaunchedEffect(phase, difficulty, roundIndex) {
        if (phase != PracticePhase.Answering) return@LaunchedEffect
        val start = System.nanoTime()
        while (true) {
            delay(50)
            questionElapsedMs = (System.nanoTime() - start) / 1_000_000L
        }
    }

    fun resolve(ok: Boolean, message: String) {
        if (phase != PracticePhase.Answering) return
        phase = PracticePhase.Feedback
        session.record(ok)
        streak = if (ok) streak + 1 else 0
        feedbackCorrect = ok
        feedbackMessage = message
    }

    fun tap(option: Int) {
        if (phase != PracticePhase.Answering || option == eliminated) return
        selected = option
        val ok = option == question.answer
        val solveMs = nowMs() - shownAtMs
        lastSolveMs = solveMs
        resolve(
            ok,
            if (ok) {
                "✓ ${formatSolveSeconds(solveMs)} · par ${formatSolveSeconds(question.parMs)}" +
                    "\n${sprintBreakdown(question)}"
            } else {
                "✗ Answer ${question.answer} · ${formatSolveSeconds(solveMs)}" +
                    " vs par ${formatSolveSeconds(question.parMs)}\n${sprintBreakdown(question)}"
            },
        )
    }

    fun next() {
        roundIndex++
        val q = generator.next()
        round = FastestPracticeRound(q, fastestOptions(q.answer, seed + roundIndex * 7_919L))
        phase = PracticePhase.Answering
        feedbackCorrect = null
        feedbackMessage = "Tap the answer"
        selected = null
        eliminated = null
        questionElapsedMs = 0L
        lastSolveMs = 0L
        shownAtMs = nowMs()
    }

    Column(
        // Scrollable so Hint/Solution/Next stay reachable on short screens.
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconNumber(
                GlyphKind.BOLT,
                "par ${formatSolveSeconds(question.parMs)}",
                tint = MidnightArena.Lime,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                formatSolveSeconds(shownSolveMs),
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = if (shownSolveMs > question.parMs) {
                    MidnightArena.Rose
                } else {
                    MidnightArena.Text
                },
            )
            Spacer(Modifier.weight(1f))
            ComboFlame(combo = streak, modifier = Modifier.height(40.dp))
        }
        PracticeParBar(
            fraction = shownSolveMs.toFloat() / question.parMs.coerceAtLeast(1L).toFloat(),
            overPar = shownSolveMs > question.parMs,
        )
        PracticeQuestionCard(question.text)
        PracticeFeedbackSlot(feedbackCorrect, feedbackMessage)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (rowOptions in round.options.chunked(2)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (option in rowOptions) {
                        PracticeOptionButton(
                            value = option,
                            state = when {
                                phase == PracticePhase.Feedback && option == question.answer ->
                                    OptionState.Correct
                                phase == PracticePhase.Feedback && option == selected ->
                                    OptionState.Wrong
                                option == eliminated -> OptionState.Eliminated
                                else -> OptionState.Idle
                            },
                            enabled = phase == PracticePhase.Answering && option != eliminated,
                            modifier = Modifier.weight(1f),
                            onClick = { tap(option) },
                        )
                    }
                }
            }
        }
        PracticeActionRow(
            onHint = {
                when {
                    phase == PracticePhase.Answering && eliminated == null -> {
                        eliminated = pickEliminatedOption(round.options, question.answer)
                        feedbackCorrect = null
                        feedbackMessage = "One wrong option gone"
                    }
                    phase == PracticePhase.Answering -> {
                        feedbackCorrect = null
                        feedbackMessage = sprintHint(question)
                    }
                    else -> feedbackMessage = sprintHint(question)
                }
            },
            onSolution = {
                if (phase == PracticePhase.Answering) {
                    lastSolveMs = nowMs() - shownAtMs
                    resolve(false, "Answer ${question.answer}\n${sprintBreakdown(question)}")
                } else {
                    feedbackMessage = sprintBreakdown(question)
                }
            },
            onNext = { next() },
        )
    }
}

// ---------------------------------------------------------------------------
// Flash Anzan — numbers flash, type the total, endless rounds. Replay
// re-flashes the same sequence free; reduced motion flashes longer and
// offers a static list instead.
// ---------------------------------------------------------------------------

private enum class AnzanPhase { Flashing, Answering, Feedback }

@Composable
private fun AnzanPractice(
    difficulty: BoutDifficulty,
    onDifficultyChange: (BoutDifficulty) -> Unit,
    onExit: () -> Unit,
    onFight: (String) -> Unit,
) {
    val session = remember { PracticeSession() }
    PracticeShell(
        title = practiceTitle("flash_anzan"),
        gameId = "flash_anzan",
        difficulty = difficulty,
        onDifficultyChange = onDifficultyChange,
        session = session,
        onExit = onExit,
        onFight = onFight,
    ) {
        AnzanPracticeBody(session, difficulty)
    }
}

@Composable
private fun AnzanPracticeBody(session: PracticeSession, difficulty: BoutDifficulty) {
    val seed = remember { System.nanoTime() }
    val config = anzanPracticeConfig(difficulty)
    val reducedMotion = LocalReducedMotion.current
    var roundIndex by remember(difficulty) { mutableIntStateOf(0) }
    var replayTick by remember(difficulty) { mutableIntStateOf(0) }
    var listMode by remember(difficulty) { mutableStateOf(false) }
    var phase by remember(difficulty) { mutableStateOf(AnzanPhase.Flashing) }
    var flashIndex by remember(difficulty) { mutableIntStateOf(-1) }
    var input by remember(difficulty) { mutableStateOf("") }
    var feedbackCorrect by remember(difficulty) { mutableStateOf<Boolean?>(null) }
    var feedbackMessage by remember(difficulty) { mutableStateOf("Watch · add · type total") }
    var wrongTick by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }

    val round = remember(difficulty, roundIndex) {
        AnzanEngine.generateRound(config, seed, roundIndex)
    }

    LaunchedEffect(difficulty, roundIndex, replayTick, listMode) {
        if (phase == AnzanPhase.Feedback) return@LaunchedEffect
        if (listMode) {
            flashIndex = -3
            phase = AnzanPhase.Answering
            return@LaunchedEffect
        }
        phase = AnzanPhase.Flashing
        flashIndex = -1
        input = ""
        delay(550)
        val intervalMs = anzanFlashMs(config, reducedMotion)
        val gapMs = (intervalMs / 5).coerceIn(100L, 180L)
        for (i in round.numbers.indices) {
            if (phase != AnzanPhase.Flashing) return@LaunchedEffect
            flashIndex = i
            delay(intervalMs)
            if (phase != AnzanPhase.Flashing) return@LaunchedEffect
            flashIndex = -2
            delay(gapMs)
        }
        flashIndex = -3
        phase = AnzanPhase.Answering
    }

    fun resolve(ok: Boolean, message: String) {
        if (phase == AnzanPhase.Feedback) return
        phase = AnzanPhase.Feedback
        flashIndex = -3
        session.record(ok)
        streak = if (ok) streak + 1 else 0
        feedbackCorrect = ok
        feedbackMessage = message
        if (!ok) wrongTick++
    }

    fun submit() {
        if (phase != AnzanPhase.Answering) return
        val given = input.toIntOrNull() ?: return
        val ok = given == round.sum
        resolve(
            ok,
            if (ok) "✓ Total ${round.sum}\n${anzanBreakdown(round.numbers)}"
            else "✗ Total ${round.sum} · you $given\n${anzanBreakdown(round.numbers)}",
        )
    }

    fun replay() {
        if (phase == AnzanPhase.Feedback) {
            feedbackMessage = anzanBreakdown(round.numbers)
            return
        }
        input = ""
        feedbackCorrect = null
        feedbackMessage = "Watch again · same numbers"
        listMode = false
        phase = AnzanPhase.Flashing
        flashIndex = -1
        replayTick++
    }

    fun next() {
        roundIndex++
        input = ""
        feedbackCorrect = null
        feedbackMessage = "Watch · add · type total"
        flashIndex = -1
        phase = if (listMode) AnzanPhase.Answering else AnzanPhase.Flashing
    }

    Column(
        // Scrollable so Hint/Solution/Next stay reachable on short screens.
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconNumber(GlyphKind.BOLT, "${config.count} numbers", tint = MidnightArena.Cyan)
            Spacer(Modifier.weight(1f))
            ComboFlame(combo = streak, modifier = Modifier.height(40.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PracticePillButton(
                text = "↻ Replay",
                selected = false,
                modifier = Modifier.weight(1f),
                onClick = { replay() },
            )
            PracticePillButton(
                text = if (listMode) "Flash" else "Show list",
                selected = listMode,
                modifier = Modifier.weight(1f),
                onClick = { listMode = !listMode },
            )
        }
        // Stage: flashing number, static list, typed total, or the equation.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(MidnightArena.Card)
                .border(1.dp, MidnightArena.Border, RoundedCornerShape(32.dp))
                .padding(horizontal = 16.dp)
                .semantics {
                    contentDescription = when {
                        listMode || phase == AnzanPhase.Feedback ->
                            "Numbers ${round.numbers.joinToString(", ")}"
                        flashIndex >= 0 -> "Number ${round.numbers[flashIndex]}"
                        phase == AnzanPhase.Answering -> "Type the total"
                        else -> "Get ready"
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val flashed = if (flashIndex >= 0) round.numbers[flashIndex] else null
            Text(
                text = when {
                    phase == AnzanPhase.Feedback -> anzanBreakdown(round.numbers)
                    listMode -> anzanListText(round.numbers)
                    flashed != null -> if (flashed < 0) "−${abs(flashed)}" else "$flashed"
                    phase == AnzanPhase.Answering -> if (input.isEmpty()) "Total = ?" else input
                    flashIndex == -1 -> "Ready"
                    else -> "·"
                },
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = when {
                    phase == AnzanPhase.Feedback -> 34.sp
                    listMode -> 40.sp
                    flashed != null -> 84.sp
                    else -> 48.sp
                },
                color = when {
                    flashed != null && flashed < 0 -> MidnightArena.Rose
                    flashed != null -> MidnightArena.Lime
                    phase == AnzanPhase.Feedback && feedbackCorrect == true -> MidnightArena.Lime
                    phase == AnzanPhase.Feedback && feedbackCorrect == false -> MidnightArena.Rose
                    else -> MidnightArena.Text
                },
                textAlign = TextAlign.Center,
            )
        }
        // Flash progress dots.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            for (i in round.numbers.indices) {
                val lit = listMode || phase != AnzanPhase.Flashing || i <= flashIndex
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (lit) MidnightArena.Lime else MidnightArena.Elevated),
                )
            }
        }
        PracticeFeedbackSlot(feedbackCorrect, feedbackMessage)
        PrimaryCta(
            text = "Submit",
            onClick = { submit() },
            enabled = phase == AnzanPhase.Answering && input.toIntOrNull() != null,
            modifier = Modifier.fillMaxWidth(),
        )
        PracticeAnswerEntry(
            input = input,
            answer = round.sum,
            enabled = phase == AnzanPhase.Answering,
            wrongTick = wrongTick,
            autoSubmit = false,
            showMinus = false,
            showInputBox = false,
            borderColor = feedbackBorderColor(feedbackCorrect),
            onInput = { input = it },
            onSubmit = { submit() },
        )
        PracticeActionRow(
            onHint = { replay() },
            onSolution = {
                if (phase != AnzanPhase.Feedback) {
                    resolve(
                        false,
                        "Total ${round.sum}\n${anzanBreakdown(round.numbers)}" +
                            "\nRunning ${anzanRunningTotals(round.numbers)}",
                    )
                } else {
                    feedbackMessage =
                        "${anzanBreakdown(round.numbers)}\nRunning ${anzanRunningTotals(round.numbers)}"
                }
            },
            onNext = { next() },
        )
    }
}

// ---------------------------------------------------------------------------
// Shared practice UI pieces (visual-first, short copy, existing tokens).
// ---------------------------------------------------------------------------

private fun feedbackBorderColor(correct: Boolean?): Color = when (correct) {
    true -> MidnightArena.Lime
    false -> MidnightArena.Rose
    null -> MidnightArena.Lime.copy(alpha = 0.65f)
}

@Composable
private fun PracticeQuestionCard(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 104.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(MidnightArena.Card)
            .border(1.dp, MidnightArena.Border, RoundedCornerShape(32.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = when {
                text.length > 18 -> 40.sp
                text.length > 12 -> 52.sp
                else -> 68.sp
            },
            color = MidnightArena.Text,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PracticeFeedbackSlot(correct: Boolean?, message: String) {
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (practiceFeedbackKind(correct, message)) {
            PracticeFeedbackKind.Hidden -> Unit
            // Hints and prompts arrive with correct == null; rendering
            // only the correct/wrong banner made every hint invisible.
            PracticeFeedbackKind.Neutral -> Text(
                message,
                color = MidnightArena.Cyan,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MidnightArena.Cyan.copy(alpha = 0.12f))
                    .border(1.dp, MidnightArena.Cyan.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .semantics { contentDescription = message },
            )
            PracticeFeedbackKind.Correct, PracticeFeedbackKind.Wrong ->
                PracticeFeedback(correct = correct, message = message)
        }
    }
}

@Composable
private fun PracticeChip(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(MidnightArena.Card)
            .border(1.dp, MidnightArena.Border, RoundedCornerShape(percent = 50))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text,
            color = MidnightArena.Cyan,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun PracticePillButton(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(
                if (selected) MidnightArena.Lime.copy(alpha = 0.18f)
                else MidnightArena.Card.copy(alpha = 0.65f),
            )
            .border(
                1.dp,
                if (selected) MidnightArena.Lime else MidnightArena.Border,
                shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (selected) MidnightArena.Lime else MidnightArena.Text,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
        )
    }
}

private enum class OptionState { Idle, Correct, Wrong, Eliminated }

@Composable
private fun PracticeOptionButton(
    value: Int,
    state: OptionState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val (bg, border, fg) = when (state) {
        OptionState.Correct -> Triple(
            MidnightArena.Lime.copy(alpha = 0.20f), MidnightArena.Lime, MidnightArena.Lime,
        )
        OptionState.Wrong -> Triple(
            MidnightArena.Rose.copy(alpha = 0.20f), MidnightArena.Rose, MidnightArena.Rose,
        )
        OptionState.Eliminated -> Triple(
            MidnightArena.Surface, MidnightArena.Border, MidnightArena.Faint,
        )
        OptionState.Idle -> Triple(
            MidnightArena.Card, MidnightArena.Border, MidnightArena.Text,
        )
    }
    Box(
        modifier = modifier
            .height(76.dp)
            .clip(shape)
            .background(bg)
            .border(if (state == OptionState.Idle) 1.dp else 1.5.dp, border, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = when (state) {
                    OptionState.Correct -> "Option $value, correct"
                    OptionState.Wrong -> "Option $value, wrong"
                    OptionState.Eliminated -> "Option $value, eliminated"
                    OptionState.Idle -> "Option $value"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$value",
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 36.sp,
            color = fg,
            textDecoration = if (state == OptionState.Eliminated) {
                TextDecoration.LineThrough
            } else {
                null
            },
        )
    }
}

/** Animated bank bar: drains live, jumps ±3 s on answers, never empties. */
@Composable
private fun PracticeBankBar(bankMs: Long, maxBankMs: Long) {
    val reducedMotion = LocalReducedMotion.current
    val fraction = (bankMs.toFloat() / maxBankMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(durationMillis = 350),
        label = "practiceBank",
    )
    val shown = if (reducedMotion) fraction else animated
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(MidnightArena.Elevated)
            .semantics { contentDescription = "Bank ${bankSecondsLabel(bankMs)}" },
    ) {
        Box(
            Modifier
                .fillMaxWidth(shown)
                .fillMaxHeight()
                .clip(RoundedCornerShape(7.dp))
                .background(
                    when {
                        bankMs < 10_000L -> MidnightArena.Rose
                        bankMs < 20_000L -> MidnightArena.Cyan
                        else -> MidnightArena.Lime
                    },
                ),
        )
    }
}

/** Time-vs-par bar for Fastest Finger: fills to par, then turns rose. */
@Composable
private fun PracticeParBar(fraction: Float, overPar: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(MidnightArena.Elevated)
            .semantics {
                contentDescription =
                    if (overPar) "Over par" else "Under par"
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(5.dp))
                .background(if (overPar) MidnightArena.Rose else MidnightArena.Lime),
        )
    }
}

/**
 * Typed-answer entry: minus toggle (high bands can go negative), answer
 * box, shared [NumericKeypad]. With [autoSubmit] the arena rule applies —
 * submit the moment the typed digit count reaches the answer's — so speed
 * games keep their feel; Anzan turns it off (digit count would leak the
 * total) and uses an explicit Submit instead.
 */
@Composable
private fun PracticeAnswerEntry(
    input: String,
    answer: Int,
    enabled: Boolean,
    wrongTick: Int,
    borderColor: Color,
    autoSubmit: Boolean = true,
    showMinus: Boolean = true,
    showInputBox: Boolean = true,
    onInput: (String) -> Unit,
    onSubmit: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showInputBox) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showMinus) {
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MidnightArena.Card)
                            .border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                            .clickable(enabled = enabled, role = Role.Button) {
                                onInput(
                                    if (input.startsWith("-")) input.drop(1) else "-$input",
                                )
                            }
                            .semantics { contentDescription = "Toggle negative sign" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "−",
                            fontSize = 28.sp,
                            color = MidnightArena.Muted,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Box(
                    Modifier
                        .width(210.dp)
                        .height(64.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(MidnightArena.Card)
                        .border(1.5.dp, borderColor, RoundedCornerShape(24.dp))
                        .shake(wrongTick)
                        .semantics {
                            contentDescription =
                                if (input.isEmpty()) "Your answer, empty" else "Your answer $input"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (input.isEmpty()) "?" else input,
                        fontFamily = BarlowCondensed,
                        fontWeight = FontWeight.Bold,
                        fontSize = 40.sp,
                        color = if (input.isEmpty()) MidnightArena.Faint else MidnightArena.Text,
                    )
                }
                if (showMinus) Spacer(Modifier.width(64.dp))
            }
        }
        NumericKeypad(
            onDigit = { d ->
                if (enabled) {
                    val next = appendAnswerDigit(input, d, maxLength = 7)
                    onInput(next)
                    if (autoSubmit && shouldAutoSubmitPractice(next, answer)) onSubmit(next)
                }
            },
            onClear = { if (enabled) onInput("") },
            onBackspace = { if (enabled) onInput(input.dropLast(1)) },
            enabled = enabled,
            keyHeight = 64.dp,
        )
    }
}

// ---------------------------------------------------------------------------
// Pure practice logic (unit-tested in PracticeMathTest).
// ---------------------------------------------------------------------------

/**
 * Fixed base rating per game, fed through [BoutDifficulty.contentRating]:
 * Easy caps at 1150 (band 1, gentle), Standard serves the base band, Hard
 * lifts +200 (next band up). Ability's base is higher so Standard practice
 * reaches band 3, where all ten presets unlock (PF/SOS/LCM are gated below
 * band 3 in the generator) — practice is where you meet them; Easy still
 * gates them away.
 */
internal fun practiceBaseRating(game: String): Int = when (game) {
    "ability" -> 1700
    else -> 1400
}

/** Content rating actually generated at for [game] on [difficulty]. */
internal fun practiceContentRating(game: String, difficulty: BoutDifficulty): Int =
    difficulty.contentRating(practiceBaseRating(game))

/** Which feedback banner a practice slot shows. */
internal enum class PracticeFeedbackKind { Hidden, Neutral, Correct, Wrong }

/**
 * Feedback decision: correct/wrong verdicts get their banner; a message
 * with no verdict (hint, prompt) is Neutral and must still render —
 * hints set correct = null, and dropping those made hints invisible.
 */
internal fun practiceFeedbackKind(correct: Boolean?, message: String): PracticeFeedbackKind =
    when {
        correct == true -> PracticeFeedbackKind.Correct
        correct == false -> PracticeFeedbackKind.Wrong
        message.isNotBlank() -> PracticeFeedbackKind.Neutral
        else -> PracticeFeedbackKind.Hidden
    }

/** Arena auto-submit rule: exact match, or digit count reached. */
internal fun shouldAutoSubmitPractice(input: String, answer: Int): Boolean {
    val digits = input.removePrefix("-")
    if (digits.isEmpty()) return false
    if (input == answer.toString()) return true
    return digits.length >= answer.toString().removePrefix("-").length
}

/** "2.1s" — one decimal, locale-stable. */
internal fun formatSolveSeconds(ms: Long): String =
    String.format(Locale.US, "%.1fs", ms.coerceAtLeast(0L) / 1000.0)

/** "1:23" counting-up clock. */
internal fun formatPracticeClock(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    return String.format(Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

// --- Time Bank practice bank ------------------------------------------------

/** Practice bank floor: the bank can never empty, so it can never bust. */
internal const val PRACTICE_BANK_FLOOR_MS = 5_000L

/**
 * Bank after an answer: +[TimeBankRules.CORRECT_BONUS_MS] correct,
 * −[TimeBankRules.PLAYER_WRONG_PENALTY_MS] wrong, clamped to
 * [PRACTICE_BANK_FLOOR_MS]..[maxBankMs]. Returns (newBank, appliedDelta);
 * the applied delta is smaller at the floor/cap so the UI can say so.
 */
internal fun practiceBankAfterAnswer(
    bankMs: Long,
    correct: Boolean,
    maxBankMs: Long,
): Pair<Long, Long> {
    val nominal = if (correct) {
        TimeBankRules.CORRECT_BONUS_MS
    } else {
        -TimeBankRules.PLAYER_WRONG_PENALTY_MS
    }
    val next = (bankMs + nominal).coerceIn(PRACTICE_BANK_FLOOR_MS, maxBankMs)
    return next to (next - bankMs)
}

/** Bank drained from its anchor to [nowMs], floored — never game over. */
internal fun practiceBankDrained(
    anchorBankMs: Long,
    anchorAtMs: Long,
    nowMs: Long,
    maxBankMs: Long,
): Long {
    val elapsed = (nowMs - anchorAtMs).coerceAtLeast(0L)
    return (anchorBankMs - elapsed).coerceIn(PRACTICE_BANK_FLOOR_MS, maxBankMs)
}

/** Whole seconds left, rounded up like the arena bank readout. */
internal fun bankSecondsLabel(bankMs: Long): String = "${(bankMs + 999L) / 1000L}s"

/** Short applied-delta label: "+3s", "−3s", "Floor 5s", "Bank full". */
internal fun practiceBankDeltaLabel(
    appliedMs: Long,
    correct: Boolean,
    bankAfterMs: Long,
    maxBankMs: Long,
): String = when {
    appliedMs > 0L -> "+${trimmedSeconds(appliedMs)}"
    appliedMs < 0L -> "−${trimmedSeconds(-appliedMs)}"
    // A correct answer at the floor still applies +3 s, so applied == 0
    // at the floor can only be a wrong answer the floor absorbed — even
    // when a caller derives `correct` from the (zero) delta's sign.
    bankAfterMs <= PRACTICE_BANK_FLOOR_MS -> "Floor 5s"
    correct && bankAfterMs >= maxBankMs -> "Bank full"
    else -> "0s"
}

/** "3s" for whole seconds, "1.2s" otherwise. */
private fun trimmedSeconds(ms: Long): String {
    val formatted = formatSolveSeconds(ms)
    return if (formatted.endsWith(".0s")) formatted.removeSuffix(".0s") + "s" else formatted
}

// --- Fastest Finger options -------------------------------------------------

/**
 * Four tap options for [answer]: the answer plus three plausible near
 * misses (±1/±2/±5/±10/±20, digit transposition), distinct, shuffled
 * deterministically for [seed]. Non-negative answers get non-negative
 * options only.
 */
internal fun fastestOptions(answer: Int, seed: Long): List<Int> {
    val candidates = linkedSetOf<Int>()
    for (offset in listOf(1, -1, 10, -10, 2, -2, 5, -5, 20, -20, 3, -3, 100, -100)) {
        candidates.add(answer + offset)
    }
    transposedDigits(answer)?.let { candidates.add(it) }
    val distractors = candidates
        .filter { it != answer && (answer < 0 || it >= 0) }
        .shuffled(Random(seed))
        .take(3)
    return (distractors + answer).shuffled(Random(seed xor 0x5DEECE66DL))
}

/** Swap the last two digits (47 → 74); null when that changes nothing. */
internal fun transposedDigits(value: Int): Int? {
    val sign = if (value < 0) -1 else 1
    val digits = abs(value).toString()
    if (digits.length < 2) return null
    val swapped = digits.dropLast(2) + digits.last() + digits[digits.length - 2]
    if (swapped.startsWith("0")) return null
    val result = sign * swapped.toInt()
    return if (result == value) null else result
}

/** The wrong option a hint eliminates: first wrong in display order. */
internal fun pickEliminatedOption(options: List<Int>, answer: Int): Int? =
    options.firstOrNull { it != answer }

// --- Flash Anzan ------------------------------------------------------------

/**
 * Practice Anzan shape: fixed level 4 through the engine's own difficulty
 * adjustment — Easy 6 single digits at 1400 ms, Standard 8 at 1120 ms,
 * Hard 10 at 952 ms (count/speed ladder, digits stay single).
 */
internal fun anzanPracticeConfig(difficulty: BoutDifficulty): AnzanConfig =
    AnzanEngine.configForLevel(4, difficulty)

/** Flash interval; reduced motion holds each number 1.6× longer. */
internal fun anzanFlashMs(config: AnzanConfig, reducedMotion: Boolean): Long =
    if (reducedMotion) config.intervalMs * 8 / 5 else config.intervalMs

/** "7+4−2+9=18" — the full equation behind a flash sequence. */
internal fun anzanBreakdown(numbers: List<Int>): String {
    if (numbers.isEmpty()) return ""
    val sb = StringBuilder(numbers.first().toString())
    for (n in numbers.drop(1)) {
        if (n >= 0) sb.append("+$n") else sb.append("−${abs(n)}")
    }
    sb.append("=${numbers.sum()}")
    return sb.toString()
}

/** "7 → 11 → 9 → 18" — running total after each flashed number. */
internal fun anzanRunningTotals(numbers: List<Int>): String {
    var running = 0
    return numbers.joinToString(" → ") { n ->
        running += n
        running.toString()
    }
}

/** Static-list rendering of a sequence: "7   4   −2   9". */
internal fun anzanListText(numbers: List<Int>): String =
    numbers.joinToString("   ") { n -> if (n < 0) "−${abs(n)}" else "$n" }

// --- Hints & breakdowns (the teaching line) ---------------------------------

/** One short strategy line for a Sprint/TimeBank/Fastest question. */
internal fun sprintHint(question: Question): String = when (question.preset) {
    Preset.ADD -> {
        val (a, b) = question.operands[0] to question.operands[1]
        if ((a % 10) + (b % 10) >= 10) "Make a ten first" else "Add tens, then ones"
    }
    Preset.SUB -> "Subtract tens, then ones"
    Preset.MULT -> "Split into tens + ones"
    Preset.DIV -> "Which × gives ${question.operands[0]}?"
    Preset.MIXED -> "× ÷ before + −"
}

/** One short strategy line per Ability preset. */
internal fun abilityHint(preset: AbilityPreset): String = when (preset) {
    AbilityPreset.ADDSUB -> "Tens first, then ones"
    AbilityPreset.MULT -> "Split into tens + ones"
    AbilityPreset.DIV -> "Which × gives the big number?"
    AbilityPreset.HCF -> "Largest number dividing both"
    AbilityPreset.LCM -> "Smallest multiple of both"
    AbilityPreset.ROOT -> "Undo the power"
    AbilityPreset.EXPO -> "Multiply it out"
    AbilityPreset.SOS -> "Square each, then add"
    AbilityPreset.PF -> "Break it into primes"
    AbilityPreset.MOD -> "Remainder after dividing"
}

/** Worked one-liner for a Sprint-shaped question, e.g. "47+3=50 → +35=85". */
internal fun sprintBreakdown(question: Question): String {
    val operands = question.operands
    val ops = question.ops
    return when {
        operands.size == 3 && ops.size == 2 -> {
            val (a, b, c) = Triple(operands[0], operands[1], operands[2])
            if ((ops[1] == Op.MULT || ops[1] == Op.DIV) &&
                (ops[0] == Op.ADD || ops[0] == Op.SUB)
            ) {
                val mid = evalBinary(b, ops[1], c)
                "$b ${ops[1].symbol} $c = $mid → $a ${ops[0].symbol} $mid = ${question.answer}"
            } else {
                val mid = evalBinary(a, ops[0], b)
                "$a ${ops[0].symbol} $b = $mid → $mid ${ops[1].symbol} $c = ${question.answer}"
            }
        }
        operands.size >= 2 && ops.isNotEmpty() ->
            binaryBreakdown(operands[0], ops[0], operands[1], question.answer)
        else -> "${question.text} = ${question.answer}"
    }
}

/** Worked one-liner for an Ability question, naming its preset's method. */
internal fun abilityBreakdown(question: AbilityQuestion): String {
    val ops = question.operands
    val answer = question.answer
    return when (question.preset) {
        AbilityPreset.ADDSUB -> binaryBreakdown(
            ops[0], if (question.operator == "-") Op.SUB else Op.ADD, ops[1], answer,
        )
        AbilityPreset.MULT -> binaryBreakdown(ops[0], Op.MULT, ops[1], answer)
        AbilityPreset.DIV -> binaryBreakdown(ops[0], Op.DIV, ops[1], answer)
        AbilityPreset.HCF ->
            if (answer > 0) {
                "${ops[0]}=${answer}×${ops[0] / answer} · ${ops[1]}=${answer}×${ops[1] / answer}" +
                    " → HCF $answer"
            } else {
                "HCF = $answer"
            }
        AbilityPreset.LCM ->
            if (ops[0] > 0 && ops[1] > 0) {
                "${ops[0]}×${answer / ops[0]}=$answer · ${ops[1]}×${answer / ops[1]}=$answer" +
                    " → LCM $answer"
            } else {
                "LCM = $answer"
            }
        AbilityPreset.ROOT ->
            if (ops.getOrElse(1) { 2 } == 3) "$answer³=${ops[0]}" else "$answer²=${ops[0]}"
        AbilityPreset.EXPO -> {
            val base = ops[0]
            val exponent = ops.getOrElse(1) { 2 }
            if (exponent in 2..6) {
                List(exponent) { base }.joinToString("×") + "=$answer"
            } else {
                "$base^$exponent=$answer"
            }
        }
        AbilityPreset.SOS -> "${ops[0]}²+${ops[1]}²=${ops[0] * ops[0]}+${ops[1] * ops[1]}=$answer"
        AbilityPreset.PF -> {
            val factors = primeFactorization(ops[0])
            if (factors.isEmpty()) {
                "Largest prime factor = $answer"
            } else {
                "${ops[0]}=${factors.joinToString("×")} → largest $answer"
            }
        }
        AbilityPreset.MOD -> {
            val (a, b) = ops[0] to ops[1]
            if (b > 0) "$a=${a / b}×$b+$answer → remainder $answer" else "Remainder $answer"
        }
    }
}

private fun evalBinary(a: Int, op: Op, b: Int): Int = when (op) {
    Op.ADD -> a + b
    Op.SUB -> a - b
    Op.MULT -> a * b
    Op.DIV -> if (b == 0) 0 else a / b
}

/** Split-into-tens worked line for one binary operation. */
private fun binaryBreakdown(a: Int, op: Op, b: Int, answer: Int): String = when (op) {
    Op.ADD -> {
        val need = (10 - (a % 10)) % 10
        when {
            need in 1 until b && (a % 10) + (b % 10) >= 10 ->
                "$a+$need=${a + need} → +${b - need}=$answer"
            b >= 10 && b % 10 != 0 -> {
                val tens = b / 10 * 10
                "$a+$tens=${a + tens} → +${b % 10}=$answer"
            }
            else -> "$a+$b=$answer"
        }
    }
    Op.SUB -> {
        val tens = b / 10 * 10
        when {
            b >= 10 && b % 10 != 0 -> "$a-$tens=${a - tens} → -${b % 10}=$answer"
            else -> "$a-$b=$answer"
        }
    }
    Op.MULT -> {
        val (x, y) = if (b >= 10 || a < 10) a to b else b to a
        val tens = y / 10 * 10
        val ones = y % 10
        when {
            y >= 10 && ones != 0 ->
                "$x×$tens=${x * tens} → +$x×$ones=${x * ones} → $answer"
            y >= 10 -> "$x×$y=$answer"
            else -> "$a×$b=$answer"
        }
    }
    Op.DIV -> "$a÷$b=$answer · $b×$answer=$a"
}

/** Prime factors with multiplicity, ascending; empty for n < 2. */
private fun primeFactorization(n: Int): List<Int> {
    if (n < 2) return emptyList()
    val factors = mutableListOf<Int>()
    var rest = n
    var p = 2
    while (p * p <= rest) {
        while (rest % p == 0) {
            factors.add(p)
            rest /= p
        }
        p++
    }
    if (rest > 1) factors.add(rest)
    return factors
}
