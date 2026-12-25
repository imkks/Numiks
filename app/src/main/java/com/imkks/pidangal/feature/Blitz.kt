package com.imkks.pidangal.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imkks.pidangal.data.AnswerRow
import com.imkks.pidangal.data.PiSettings
import com.imkks.pidangal.data.SessionResults
import com.imkks.pidangal.design.*
import com.imkks.pidangal.domain.Economy
import com.imkks.pidangal.domain.PresetSample
import com.imkks.pidangal.domain.Rating
import com.imkks.pidangal.games.blitz.*
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.bots.BotSimulator
import kotlinx.coroutines.delay
import java.util.UUID

data class GameMeta(val name: String, val hero: String, val rules: List<String>, val durationLabel: String)

val GAME_META = mapOf(
    "sprint" to GameMeta("Sprint", "60s", listOf(
        "Most points wins the bout", "Streaks build combo points", "Wrong answer breaks combo"), "60s"),
    "ability" to GameMeta("Ability", "90s", listOf(
        "HCF, LCM, roots, powers, mod & more", "Harder presets, bigger points (base 120)",
        "Wrong answer breaks combo"), "90s"),
    "timebank" to GameMeta("Time Bank", "30s bank", listOf(
        "Correct answer: +3s bank", "Wrong answer: −5s bank",
        "Bank hits zero — bout over"), "bank"),
    "fastest" to GameMeta("Fastest Finger", "60s", listOf(
        "Same question, first correct scores", "Wrong answer locks you out",
        "Bot is racing you on every question"), "60s"),
    "flash_anzan" to GameMeta("Flash Anzan", "3 rounds", listOf(
        "Numbers flash one by one", "Type the running total", "Unrated — pure speed practice"), "3 rounds"),
    "crossmath" to GameMeta("CrossMath", "Grid", listOf(
        "Fill blanks so rows balance", "Columns must balance too", "Beat the bot's solve pace"), "puzzle"),
    "kenken" to GameMeta("KenKen", "Cages", listOf(
        "1–N in every row and column", "Cages hit their target", "Beat the bot's solve pace"), "puzzle"),
    "math_maze" to GameMeta("Math Maze", "Path", listOf(
        "Walk adjacent tiles", "Alternate number and operator", "Land on gold at the target value"), "puzzle"),
    "sudoku" to GameMeta("Sudoku", "Grid", listOf(
        "Unique solution, always", "Conflicts glow rose", "Beat the bot's solve pace"), "puzzle"),
    "mindsnap" to GameMeta("MindSnap", "5 rounds", listOf(
        "Tiles flash, then vanish", "Tap them from memory", "Perfect rounds pay full points"), "5 rounds"),
    "pinball_recall" to GameMeta("Pinball Recall", "3 drops", listOf(
        "Study the peg board", "Ball deflects off pegs", "Call the exit column"), "3 drops"),
    "hex" to GameMeta("Hex", "Connect", listOf(
        "Connect top to bottom", "Bot connects left to right", "Swap rule keeps it fair"), "duel"),
)

/** Batch 3 blitz modes: Ability / Time Bank / Fastest Finger. */
@Composable
internal fun BlitzGameScreen(
    game: String, tier: Int, rating: Int, gamesPlayed: Int, settings: PiSettings,
    onFinish: (BoutOutcome) -> Unit,
) {
    val bot = BotProfile.forTier(tier)
    val seed = remember { System.nanoTime() }
    val sessionId = remember { UUID.randomUUID().toString() }
    val meta = GAME_META[game] ?: GAME_META.getValue("sprint")
    val durationMs = when (game) { "ability" -> 90_000L; "timebank" -> Long.MAX_VALUE; else -> 60_000L }

    val ability = remember { if (game == "ability") AbilitySession(rating = rating, seed = seed) else null }
    val timeBank = remember { if (game == "timebank") TimeBankSession(rating = rating, seed = seed) else null }
    val fastest = remember { if (game == "fastest") FastestFingerSession(rating, seed, bot) else null }
    val botEvents = remember {
        when (game) {
            "ability" -> BotSimulator(seed xor 0x5DEECE66DL, bot)
                .schedule(90_000, AbilityPar.parMsFor(rating, AbilityPreset.MULT))
                .map { it.atMs to it.cumulativeScore }
            "timebank" -> simulateTimeBankBot(bot, seed xor 0x5DEECE66DL)
                .events.map { it.atMs to it.cumulativeScore }
            else -> emptyList()
        }
    }
    val botFinalScore = remember {
        if (game == "timebank") simulateTimeBankBot(bot, seed xor 0x5DEECE66DL).score else 0
    }

    var elapsed by remember { mutableLongStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    var showQuit by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    var wrongTick by remember { mutableIntStateOf(0) }
    var lastPoints by remember { mutableIntStateOf(0) }
    var pointsTick by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(false) }
    var statusLine by remember { mutableStateOf("") }
    val sfx = rememberSfxPlayer(enabled = settings.soundOn)
    val haptics = rememberArenaHaptics(enabled = settings.hapticsOn)

    val questionText: String
    val answer: Int
    val playerScore: Int
    val combo: Int
    when {
        ability != null -> { questionText = ability.currentQuestion.text; answer = ability.currentQuestion.answer
            playerScore = ability.score; combo = ability.combo }
        timeBank != null -> { questionText = timeBank.currentQuestion.text; answer = timeBank.currentQuestion.answer
            playerScore = timeBank.score; combo = timeBank.combo }
        else -> { questionText = fastest!!.currentQuestion.text; answer = fastest.currentQuestion.answer
            playerScore = fastest.playerScore; combo = 0 }
    }
    val botScoreNow = when {
        fastest != null -> fastest.botScore
        else -> botEvents.lastOrNull { it.first <= elapsed }?.second ?: 0
    }

    fun finish(resigned: Boolean) {
        if (finished) return
        finished = true
        val (score, botScore, correct, attempted, rows, samples, fastestMs) = when {
            ability != null -> {
                ability.finish(elapsed.coerceAtMost(90_000))
                val bs = botEvents.lastOrNull { it.first <= 90_000 }?.second ?: 0
                OutcomeParts(ability.score, bs, ability.correctCount, ability.attemptedCount,
                    ability.answers.mapIndexed { i, a -> AnswerRow(sessionId = sessionId, idx = i, preset = a.question.preset.name,
                        questionText = a.question.text, correctAnswer = a.question.answer.toString(), givenAnswer = a.givenAnswer?.toString(),
                        correct = a.correct, ms = a.solveMs, points = a.points) },
                    ability.answers.map { it.toPresetSample() },
                    ability.answers.filter { it.correct }.minOfOrNull { it.solveMs })
            }
            timeBank != null -> {
                if (!timeBank.isFinished) timeBank.finish(elapsed)
                OutcomeParts(timeBank.score, botFinalScore, timeBank.correctCount, timeBank.attemptedCount,
                    timeBank.answers.mapIndexed { i, a -> AnswerRow(sessionId = sessionId, idx = i, preset = a.question.preset.name,
                        questionText = a.question.text, correctAnswer = a.question.answer.toString(), givenAnswer = a.givenAnswer?.toString(),
                        correct = a.correct, ms = a.solveMs, points = a.points) },
                    timeBank.answers.map { it.toPresetSample() },
                    timeBank.answers.filter { it.correct }.minOfOrNull { it.solveMs })
            }
            else -> {
                fastest!!.finish(elapsed.coerceAtMost(60_000))
                val recs = fastest.answers
                OutcomeParts(fastest.playerScore, fastest.botScore,
                    recs.count { it.outcome == FastestFingerOutcome.PLAYER }, recs.size,
                    recs.mapIndexed { i, r -> AnswerRow(sessionId = sessionId, idx = i, preset = r.question.preset.name,
                        questionText = r.question.text, correctAnswer = r.question.answer.toString(), givenAnswer = r.playerAnswer?.toString(),
                        correct = r.outcome == FastestFingerOutcome.PLAYER, ms = r.playerSolveMs ?: 0, points = r.playerPoints) },
                    recs.mapNotNull { it.toPresetSample() },
                    recs.filter { it.outcome == FastestFingerOutcome.PLAYER }.mapNotNull { it.playerSolveMs }.minOrNull())
            }
        }
        val result = when {
            resigned -> SessionResults.RESIGN
            score > botScore -> SessionResults.WIN
            score < botScore -> SessionResults.LOSS
            else -> SessionResults.DRAW
        }
        val halfMs = when (game) { "ability" -> 45_000L; "timebank" -> 15_000L; else -> 30_000L }
        val rated = !resigned || elapsed >= halfMs
        val fraction = when (result) { SessionResults.WIN -> 1.0; SessionResults.DRAW -> 0.5; else -> 0.0 }
        val ratingAfter = if (rated) Rating.newRating(rating, bot.rating, gamesPlayed, fraction) else rating
        onFinish(BoutOutcome(
            sessionId = sessionId, bot = bot, score = score, botScore = botScore,
            correct = correct, attempted = attempted, ratingBefore = rating, ratingAfter = ratingAfter,
            piesEarned = if (result == SessionResults.WIN) Economy.winPies(tier) else 0,
            xpEarned = if (resigned && !rated) 0 else Economy.xpForBout(score, result == SessionResults.WIN),
            result = result, placement = false, placementGamesAfter = 0,
            gameType = game, gameName = meta.name, durationLabel = meta.durationLabel,
            rows = rows, samples = samples, fastestMs = fastestMs,
        ))
    }

    LaunchedEffect(paused, finished) {
        if (paused || finished) return@LaunchedEffect
        var last = System.nanoTime()
        while (!finished) {
            delay(50)
            val now = System.nanoTime()
            elapsed += (now - last) / 1_000_000
            last = now
            when {
                ability != null && elapsed >= 90_000 -> { finish(false); break }
                fastest != null -> {
                    val events = fastest.advanceTo(elapsed)
                    if (events.isNotEmpty()) { tick++; input = "" }
                    if (elapsed >= 60_000) { finish(false); break }
                }
                timeBank != null && timeBank.checkBust(elapsed) -> { finish(false); break }
            }
        }
    }

    fun submitInput(value: String) {
        val parsed = value.toIntOrNull() ?: return
        var correct = false
        var points = 0
        when {
            ability != null -> { val v = ability.submit(parsed, elapsed); if (!v.accepted) return
                correct = v.correct; points = v.points }
            timeBank != null -> { val v = timeBank.submit(parsed, elapsed); if (!v.accepted) return
                correct = v.correct; points = v.points
                statusLine = if (v.bankDeltaMs >= 0) "+${v.bankDeltaMs / 1000}s bank" else "${v.bankDeltaMs / 1000}s bank"
                if (v.finished) { input = ""; finish(false); return } }
            else -> { val v = fastest!!.submit(parsed, elapsed)
                correct = v.correct; points = v.points
                statusLine = when {
                    v.botTookIt -> "${bot.name} took it!"
                    v.outcome == FastestFingerSubmitOutcome.PLAYER_WRONG_LOCKED -> "Locked out — bot racing…"
                    else -> ""
                }
                if (!v.questionResolved && v.outcome == FastestFingerSubmitOutcome.PLAYER_WRONG_LOCKED) {
                    input = ""; wrongTick++; sfx.wrong(); haptics.wrong(); return
                } }
        }
        if (correct) { lastPoints = points; pointsTick++; sfx.correct(); haptics.correct() }
        else { wrongTick++; sfx.wrong(); haptics.wrong() }
        input = ""; tick++
    }

    val bankMs = timeBank?.bankMs(elapsed)
    val secondsLeft = when {
        bankMs != null -> ((bankMs + 999) / 1000).toInt()
        else -> (((durationMs - elapsed).coerceAtLeast(0) + 999) / 1000).toInt()
    }
    val totalSeconds = when (game) { "ability" -> 90; "timebank" -> 45; else -> 60 }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding()) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { paused = true }) { Icon(Icons.Filled.Pause, "Pause", tint = MidnightArena.Text) }
            Spacer(Modifier.weight(1f))
            TimerRing(secondsLeft = secondsLeft, totalSeconds = totalSeconds, size = 68.dp)
            Spacer(Modifier.weight(1f))
            if (game == "fastest") StatChip("First correct wins", tint = MidnightArena.Lime) else ComboChip(combo = combo)
        }
        Spacer(Modifier.height(6.dp))
        Text(meta.name + if (bankMs != null) " · bank ${(bankMs / 1000)}s" else "",
            color = MidnightArena.Muted, modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        ScoreRaceBar(youScore = playerScore, botScore = botScoreNow, botName = bot.name)
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            key(tick) {
                Text(questionText, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                    fontSize = if (questionText.length > 12) 52.sp else 76.sp,
                    color = MidnightArena.Text, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(MidnightArena.Card)
                    .border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                    .clickable(enabled = !paused) {
                        input = if (input.startsWith("-")) input.drop(1) else "-$input"
                    }, contentAlignment = Alignment.Center) {
                    Text("−", fontSize = 28.sp, color = MidnightArena.Muted, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Box(Modifier.width(210.dp).height(72.dp).clip(RoundedCornerShape(24.dp))
                    .background(MidnightArena.Card)
                    .border(1.5.dp, MidnightArena.Lime.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                    .shake(wrongTick), contentAlignment = Alignment.Center) {
                    Text(if (input.isEmpty()) " " else input, fontFamily = BarlowCondensed,
                        fontWeight = FontWeight.Bold, fontSize = 42.sp, color = MidnightArena.Text)
                }
                Spacer(Modifier.width(64.dp))
            }
            Box(Modifier.height(34.dp), contentAlignment = Alignment.Center) {
                if (pointsTick > 0) FloatingPoints(points = lastPoints, trigger = pointsTick)
                else if (statusLine.isNotEmpty()) Text(statusLine, color = MidnightArena.Rose, fontWeight = FontWeight.Bold)
            }
        }
        NumericKeypad(
            onDigit = { d ->
                if (!paused && !finished) {
                    val next = (input + d).take(8)
                    input = next
                    val digits = next.removePrefix("-")
                    val answerDigits = answer.toString().removePrefix("-")
                    if (next == answer.toString() || digits.length >= answerDigits.length) submitInput(next)
                }
            },
            onClear = { if (!paused) input = "" },
            onBackspace = { if (!paused) input = input.dropLast(1) },
            enabled = !paused && !finished,
            hapticsEnabled = settings.hapticsOn,
        )
        Spacer(Modifier.height(14.dp))
    }

    if (paused && !finished) {
        AlertDialog(
            onDismissRequest = { paused = false },
            containerColor = MidnightArena.Elevated,
            title = { Text("Paused", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = { Text("Clock is frozen for you and ${bot.name}.", color = MidnightArena.Muted) },
            confirmButton = { TextButton(onClick = { paused = false }) { Text("Resume", color = MidnightArena.Lime, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showQuit = true }) { Text("Quit bout", color = MidnightArena.Rose) } },
        )
    }
    if (showQuit) {
        AlertDialog(
            onDismissRequest = { showQuit = false },
            containerColor = MidnightArena.Elevated,
            title = { Text("Quit this bout?", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = { Text("Quitting late counts as a loss for rating; early quits don't.", color = MidnightArena.Muted) },
            confirmButton = { TextButton(onClick = { showQuit = false; paused = false; finish(resigned = true) }) {
                Text("Quit", color = MidnightArena.Rose, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showQuit = false }) { Text("Keep playing", color = MidnightArena.Lime) } },
        )
    }
}

private data class OutcomeParts(
    val score: Int, val botScore: Int, val correct: Int, val attempted: Int,
    val rows: List<AnswerRow>, val samples: List<PresetSample>, val fastestMs: Long?,
)
