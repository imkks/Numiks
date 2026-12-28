package com.imkks.pidangal.feature

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imkks.pidangal.data.AnswerRow
import com.imkks.pidangal.data.PiSettings
import com.imkks.pidangal.data.SessionResults
import com.imkks.pidangal.design.*
import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.domain.Economy
import com.imkks.pidangal.domain.PresetSample
import com.imkks.pidangal.domain.Rating
import com.imkks.pidangal.games.blitz.*
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.bots.BotSimulator
import com.imkks.pidangal.games.sprint.SprintScoring
import kotlinx.coroutines.delay
import java.util.UUID

data class GameMeta(
    val name: String,
    val hero: String,
    val rules: List<String>,
    val durationLabel: String,
    val category: String = "BLITZ",
    val usesScoreAsBest: Boolean = false,
    val rated: Boolean = true,
)

val GAME_META = mapOf(
    "sprint" to GameMeta(
        "Sprint", "60s",
        listOf("Most points wins", "Streaks = combo points", "Wrong breaks combo"),
        "60s", category = "BLITZ",
    ),
    "ability" to GameMeta(
        "Ability", "90s",
        listOf("HCF · LCM · roots · powers", "Fast = bigger points", "Wrong breaks combo"),
        "90s", category = "BLITZ",
    ),
    "timebank" to GameMeta(
        "Time Bank", "30s bank",
        listOf("Correct: +3s", "Wrong: −3s", "Outlast your rival"),
        "bank", category = "BLITZ",
    ),
    "fastest" to GameMeta(
        "Fastest Finger", "60s",
        listOf("First correct scores", "Wrong = locked out", "Race every question"),
        "60s", category = "BLITZ",
    ),
    "flash_anzan" to GameMeta(
        "Flash Anzan", "3 rounds",
        listOf("Numbers flash fast", "Type the total", "Practice · unrated"),
        "3 rounds", category = "PRACTICE", usesScoreAsBest = true, rated = false,
    ),
    "crossmath" to GameMeta(
        "CrossMath", "Grid",
        listOf("Rows must balance", "Columns too", "Beat rival's pace"),
        "puzzle", category = "PUZZLE", usesScoreAsBest = true,
    ),
    "kenken" to GameMeta(
        "KenKen", "Cages",
        listOf("1–N every line", "Cages hit target", "Beat rival's pace"),
        "puzzle", category = "PUZZLE", usesScoreAsBest = true,
    ),
    "math_maze" to GameMeta(
        "Math Maze", "Path",
        listOf("Walk adjacent tiles", "Number, operator, repeat", "Land gold = target"),
        "puzzle", category = "PUZZLE", usesScoreAsBest = true,
    ),
    "sudoku" to GameMeta(
        "Sudoku", "Grid",
        listOf("One solution, always", "Conflicts glow rose", "Beat rival's pace"),
        "puzzle", category = "PUZZLE", usesScoreAsBest = true,
    ),
    "mindsnap" to GameMeta(
        "MindSnap", "5 rounds",
        listOf("Tiles flash, vanish", "Recall them all", "Perfect = full points"),
        "5 rounds", category = "MEMORY", usesScoreAsBest = true,
    ),
    "pinball_recall" to GameMeta(
        "Pinball Recall", "5 drops",
        listOf("Study the pegs", "Ball bounces down", "Call exit column"),
        "5 drops", category = "MEMORY", usesScoreAsBest = true,
    ),
    "hex" to GameMeta(
        "Hex", "Connect",
        listOf("You: top → bottom", "Rival: left → right", "Swap keeps fair"),
        "duel", category = "STRATEGY", usesScoreAsBest = true,
    ),
)

/** Batch 3 blitz modes: Ability / Time Bank / Fastest Finger. */
@Composable
internal fun BlitzGameScreen(
    game: String, tier: Int, rating: Int, gamesPlayed: Int, settings: PiSettings,
    weakPresets: Set<AbilityPreset> = emptySet(),
    difficultyRating: Int = rating,
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    onFinish: (BoutOutcome) -> Unit,
) {
    // [tier] arrives already difficulty-adjusted from Root
    // (BoutDifficulty.adjustedTier); [difficulty] here drives content
    // rating, banks and bot pacing inside the engines — do not
    // re-adjust the tier or Easy/Hard would apply twice.
    val bot = BotProfile.forTier(tier)
    val seed = remember { System.nanoTime() }
    val startedAt = remember { System.currentTimeMillis() }
    val sessionId = remember { UUID.randomUUID().toString() }
    val meta = GAME_META[game] ?: GAME_META.getValue("sprint")
    val durationMs = when (game) { "ability" -> 90_000L; "timebank" -> Long.MAX_VALUE; else -> 60_000L }

    val ability = remember {
        if (game == "ability") AbilitySession(rating = difficultyRating, seed = seed, weakPresets = weakPresets, difficulty = difficulty) else null
    }
    val timeBank = remember { if (game == "timebank") TimeBankSession(rating = difficultyRating, seed = seed, difficulty = difficulty) else null }
    val fastest = remember { if (game == "fastest") FastestFingerSession(difficultyRating, seed, bot, difficulty = difficulty) else null }

    val contentRating = difficulty.contentRating(difficultyRating)

    // Single deterministic Time Bank bot simulation scored against the
    // player's average preset par (row 9).
    val timeBankBot = remember {
        if (game == "timebank") {
            simulateTimeBankBot(
                profile = bot,
                seed = seed xor 0x5DEECE66DL,
                parMs = SprintScoring.botParMsFor(contentRating),
            )
        } else null
    }
    // Ability bot: base 120, average-preset par (row 9), solve pacing
    // 1.8× its Sprint median (row 6).
    val botEvents = remember {
        when (game) {
            "ability" -> BotSimulator(seed xor 0x5DEECE66DL, bot)
                .schedule(
                    durationMs = 90_000L,
                    parMs = AbilityPar.botParMsFor(contentRating),
                    basePoints = BlitzScoring.ABILITY_BASE_POINTS,
                    solveScale = BlitzScoring.ABILITY_BOT_SOLVE_SCALE,
                )
                .map { it.atMs to it.cumulativeScore }
            "timebank" -> timeBankBot!!.events.map { it.atMs to it.cumulativeScore }
            else -> emptyList()
        }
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
    var statusPositive by remember { mutableStateOf(false) }
    val sfx = rememberSfxPlayer(enabled = settings.soundOn)
    val haptics = rememberArenaHaptics(enabled = settings.hapticsOn)

    BackHandler(enabled = !finished) {
        if (showQuit) showQuit = false
        else paused = !paused
    }

    val questionText: String
    val answer: Int
    val playerScore: Int
    val combo: Int
    when {
        ability != null -> {
            questionText = ability.currentQuestion.text; answer = ability.currentQuestion.answer
            playerScore = ability.score; combo = ability.combo
        }
        timeBank != null -> {
            questionText = timeBank.currentQuestion.text; answer = timeBank.currentQuestion.answer
            playerScore = timeBank.score; combo = timeBank.combo
        }
        else -> {
            questionText = fastest!!.currentQuestion.text; answer = fastest.currentQuestion.answer
            playerScore = fastest.playerScore; combo = fastest.playerCombo
        }
    }
    val botScoreNow = when {
        fastest != null -> fastest.botScore
        else -> botEvents.lastOrNull { it.first <= elapsed }?.second ?: 0
    }

    fun finish(resigned: Boolean) {
        if (finished) return
        finished = true
        var resultLabelOverride: String? = null
        var timeBankWinOverride: String? = null
        val (score, botScore, correct, attempted, rows, samples, fastestMs) = when {
            ability != null -> {
                ability.finish(elapsed.coerceAtMost(90_000))
                val bs = botEvents.lastOrNull { it.first <= elapsed.coerceAtMost(90_000) }?.second ?: 0
                OutcomeParts(
                    ability.score, bs, ability.correctCount, ability.attemptedCount,
                    ability.answers.mapIndexed { i, a ->
                        AnswerRow(
                            sessionId = sessionId, idx = i, preset = a.question.preset.name,
                            questionText = a.question.text, correctAnswer = a.question.answer.toString(),
                            givenAnswer = a.givenAnswer?.toString(), correct = a.correct,
                            ms = a.solveMs, points = a.points,
                        )
                    },
                    ability.answers.map { it.toPresetSample() },
                    ability.answers.filter { it.correct }.minOfOrNull { it.solveMs },
                )
            }
            timeBank != null -> {
                if (!timeBank.isFinished) timeBank.finish(elapsed)
                val playerRes = timeBank.result()
                val botRes = timeBankBot!!
                // Plan §4.2: compare survivedMs first, score as tiebreak.
                val botDisplayScore = if (botRes.busted) {
                    botRes.score
                } else {
                    botEvents.lastOrNull { it.first <= playerRes.survivedMs }?.second ?: botRes.score
                }
                timeBankWinOverride = when {
                    resigned -> SessionResults.RESIGN
                    playerRes.survivedMs > botRes.survivedMs -> SessionResults.WIN
                    playerRes.survivedMs < botRes.survivedMs -> SessionResults.LOSS
                    playerRes.score > botDisplayScore -> SessionResults.WIN
                    playerRes.score < botDisplayScore -> SessionResults.LOSS
                    else -> SessionResults.DRAW
                }
                val botSurvLabel = if (botRes.busted) "${botRes.survivedMs / 1000}s" else "${botRes.survivedMs / 1000}s+"
                resultLabelOverride = "${playerRes.survivedMs / 1000}s vs $botSurvLabel"
                OutcomeParts(
                    playerRes.score, botDisplayScore, timeBank.correctCount, timeBank.attemptedCount,
                    timeBank.answers.mapIndexed { i, a ->
                        AnswerRow(
                            sessionId = sessionId, idx = i, preset = a.question.preset.name,
                            questionText = a.question.text, correctAnswer = a.question.answer.toString(),
                            givenAnswer = a.givenAnswer?.toString(), correct = a.correct,
                            ms = a.solveMs, points = a.points,
                        )
                    },
                    timeBank.answers.map { it.toPresetSample() },
                    timeBank.answers.filter { it.correct }.minOfOrNull { it.solveMs },
                )
            }
            else -> {
                fastest!!.finish(elapsed.coerceAtMost(60_000))
                val recs = fastest.answers
                OutcomeParts(
                    fastest.playerScore, fastest.botScore,
                    recs.count { it.outcome == FastestFingerOutcome.PLAYER }, recs.size,
                    recs.mapIndexed { i, r ->
                        AnswerRow(
                            sessionId = sessionId, idx = i, preset = r.question.preset.name,
                            questionText = r.question.text, correctAnswer = r.question.answer.toString(),
                            givenAnswer = r.playerAnswer?.toString(),
                            correct = r.outcome == FastestFingerOutcome.PLAYER,
                            ms = r.playerSolveMs ?: 0, points = r.playerPoints,
                        )
                    },
                    recs.mapNotNull { it.toPresetSample() },
                    recs.filter { it.outcome == FastestFingerOutcome.PLAYER }.mapNotNull { it.playerSolveMs }.minOrNull(),
                )
            }
        }
        val result = timeBankWinOverride ?: when {
            resigned -> SessionResults.RESIGN
            score > botScore -> SessionResults.WIN
            score < botScore -> SessionResults.LOSS
            else -> SessionResults.DRAW
        }
        val halfMs = when (game) { "ability" -> 45_000L; "timebank" -> 15_000L; else -> 30_000L }
        val rated = !resigned || elapsed >= halfMs
        val fraction = when (result) { SessionResults.WIN -> 1.0; SessionResults.DRAW -> 0.5; else -> 0.0 }
        val ratingAfter = if (rated) Rating.newRating(rating, bot.rating, gamesPlayed, fraction) else rating
        onFinish(
            BoutOutcome(
                sessionId = sessionId, bot = bot, score = score, botScore = botScore,
                correct = correct, attempted = attempted, ratingBefore = rating, ratingAfter = ratingAfter,
                piesEarned = if (rated && result == SessionResults.WIN) Economy.winPies(tier) else 0,
                xpEarned = if (resigned && !rated) 0 else Economy.xpForBout(score, result == SessionResults.WIN),
                result = result, placement = false, placementGamesAfter = 0,
                gameType = game, gameName = meta.name, durationLabel = resultLabelOverride ?: meta.durationLabel,
                rows = rows, samples = samples, fastestMs = fastestMs,
                seed = seed, startedAt = startedAt, rated = rated, difficulty = difficulty,
            ),
        )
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
                    if (events.isNotEmpty()) {
                        val questionEnded = events.any {
                            it.type == FastestFingerEventType.BOT_WON ||
                                it.type == FastestFingerEventType.QUESTION_EXPIRED ||
                                it.type == FastestFingerEventType.QUESTION_DEAD ||
                                it.type == FastestFingerEventType.SESSION_FINISHED
                        }
                        if (questionEnded) {
                            tick++
                            input = ""
                            val lastEv = events.last()
                            statusPositive = false
                            statusLine = when (lastEv.type) {
                                FastestFingerEventType.BOT_WON ->
                                    "${bot.name} took it! ✗ ${lastEv.correctAnswer}"
                                FastestFingerEventType.QUESTION_EXPIRED ->
                                    "Timed out ✗ ${lastEv.correctAnswer}"
                                FastestFingerEventType.QUESTION_DEAD ->
                                    "Both missed! ✗ ${lastEv.correctAnswer}"
                                else -> ""
                            }
                        } else if (events.any { it.type == FastestFingerEventType.BOT_WRONG_LOCKED }) {
                            // Keep player's typed input intact when bot misses!
                            statusPositive = true
                            statusLine = "${bot.name} missed — steal!"
                        }
                    }
                    if (elapsed >= 60_000) { finish(false); break }
                }
                timeBank != null -> {
                    // Bot-busted is derived from elapsed at render time
                    // (see bank row below), not latched into statusLine:
                    // statusLine holds the ±bank delta after every answer,
                    // so a latched message here would never show.
                    if (timeBank.checkBust(elapsed)) { finish(false); break }
                }
            }
        }
    }

    fun submitInput(value: String) {
        val parsed = value.toIntOrNull() ?: return
        var correct = false
        var points = 0
        when {
            ability != null -> {
                val v = ability.submit(parsed, elapsed)
                if (!v.accepted) return
                correct = v.correct; points = v.points
                statusPositive = v.correct
                // Wrong feedback must outlive the 120 ms shake (and exist
                // at all under reduced motion): show the answer until the
                // next submit replaces it.
                statusLine = if (v.correct) "" else wrongAnswerFeedback(v.correctAnswer)
            }
            timeBank != null -> {
                val v = timeBank.submit(parsed, elapsed)
                if (!v.accepted) return
                correct = v.correct; points = v.points
                statusPositive = v.bankDeltaMs >= 0
                statusLine = if (v.correct) {
                    bankDeltaLabel(v.bankDeltaMs)
                } else {
                    "${wrongAnswerFeedback(v.correctAnswer)} · ${bankDeltaLabel(v.bankDeltaMs)}"
                }
                if (v.finished) { input = ""; finish(false); return }
            }
            else -> {
                val v = fastest!!.submit(parsed, elapsed)
                correct = v.correct; points = v.points
                statusPositive = v.correct
                statusLine = when {
                    v.botTookIt -> "${bot.name} took it! ${wrongAnswerFeedback(v.correctAnswer)}"
                    v.outcome == FastestFingerSubmitOutcome.ALREADY_RESOLVED &&
                        v.resolvedOutcome == FastestFingerOutcome.EXPIRED ->
                        "Timed out ${wrongAnswerFeedback(v.correctAnswer)}"
                    v.outcome == FastestFingerSubmitOutcome.ALREADY_RESOLVED ->
                        "Both missed! ${wrongAnswerFeedback(v.correctAnswer)}"
                    v.outcome == FastestFingerSubmitOutcome.PLAYER_WRONG_LOCKED &&
                        v.questionResolved ->
                        "Both missed! ${wrongAnswerFeedback(v.correctAnswer)}"
                    v.outcome == FastestFingerSubmitOutcome.PLAYER_WRONG_LOCKED ->
                        "Locked out! ${wrongAnswerFeedback(v.correctAnswer)}"
                    v.outcome == FastestFingerSubmitOutcome.REJECTED_LOCKED -> "Locked out!"
                    else -> ""
                }
                if (v.outcome == FastestFingerSubmitOutcome.ALREADY_RESOLVED ||
                    v.outcome == FastestFingerSubmitOutcome.REJECTED_FINISHED
                ) {
                    // Answer was discarded (question already gone / bout
                    // over): clear it without a wrong shake — it may have
                    // been right, just late.
                    input = ""; tick++; return
                }
                if (!v.questionResolved && (v.outcome == FastestFingerSubmitOutcome.PLAYER_WRONG_LOCKED ||
                        v.outcome == FastestFingerSubmitOutcome.REJECTED_LOCKED)
                ) {
                    input = ""; wrongTick++; sfx.wrong(); haptics.wrong(); return
                }
            }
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
    val totalSeconds = when (game) { "ability" -> 90; "timebank" -> (TimeBankRules.maxBankMsFor(difficulty) / 1000).toInt(); else -> 60 }

    val animateHud = !LocalReducedMotion.current
    // Short screens: shrink chrome so the keypad never clips off-screen.
    val compact = LocalConfiguration.current.screenHeightDp < 720
    val playerLockedOut = fastest?.playerLockedOut == true
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding()) {
        Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { paused = true }) { Icon(Icons.Filled.Pause, "Pause", tint = MidnightArena.Text) }
            GameMotif(gameId = game, modifier = Modifier.size(38.dp))
            Spacer(Modifier.width(8.dp))
            Text(meta.name, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MidnightArena.Text)
            Spacer(Modifier.weight(1f))
            ComboFlame(combo = combo, modifier = Modifier.height(40.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(24.dp)).background(MidnightArena.Card)
                .border(1.dp, MidnightArena.Border, RoundedCornerShape(24.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            TimerRing(
                fraction = if (totalSeconds > 0) (secondsLeft.toFloat() / totalSeconds).coerceIn(0f, 1f) else 0f,
                modifier = Modifier.size(if (compact) 52.dp else 64.dp)
                    .semantics { contentDescription = "$secondsLeft seconds left" },
                color = if (secondsLeft < 10) MidnightArena.Rose else MidnightArena.Lime,
                centerText = "$secondsLeft",
            )
            Spacer(Modifier.width(12.dp))
            RivalScoreHud(
                playerScore = playerScore, rivalScore = botScoreNow,
                rivalTier = tier, rivalName = bot.name, animate = animateHud,
                modifier = Modifier.weight(1f),
            )
        }
        if (bankMs != null) {
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconNumber(GlyphKind.CLOCK, "${elapsed / 1000}s", tint = MidnightArena.Cyan)
                if (timeBankBot != null &&
                    isBotBustedAt(timeBankBot.busted, timeBankBot.survivedMs, elapsed)
                ) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "${bot.name} busted!",
                        color = MidnightArena.Lime, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            key(tick) {
                Text(
                    // Hidden while paused: no free thinking time.
                    if (paused) "Paused" else questionText,
                    fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                    fontSize = questionFontSp(questionText.length, compact).sp,
                    color = MidnightArena.Text, textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(if (compact) 8.dp else 18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(MidnightArena.Card)
                        .border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                        .clickable(enabled = !paused && !playerLockedOut) {
                            input = if (input.startsWith("-")) input.drop(1) else "-$input"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("−", fontSize = 28.sp, color = MidnightArena.Muted, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.width(210.dp).height(if (compact) 60.dp else 72.dp).clip(RoundedCornerShape(24.dp))
                        .background(MidnightArena.Card)
                        .border(1.5.dp, MidnightArena.Lime.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                        .shake(wrongTick),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (input.isEmpty()) " " else input, fontFamily = BarlowCondensed,
                        fontWeight = FontWeight.Bold, fontSize = 42.sp, color = MidnightArena.Text,
                    )
                }
                Spacer(Modifier.width(64.dp))
            }
            Box(Modifier.height(if (compact) 32.dp else 38.dp), contentAlignment = Alignment.Center) {
                if (statusLine.isNotEmpty()) {
                    Text(
                        statusLine,
                        color = if (statusPositive) MidnightArena.Lime else MidnightArena.Rose,
                        fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    )
                }
                if (pointsTick > 0) FloatingPoints(points = lastPoints, trigger = pointsTick)
            }
        }
        NumericKeypad(
            onDigit = { d ->
                if (!paused && !finished && !playerLockedOut) {
                    val next = appendAnswerDigit(input, d, maxLength = 8)
                    input = next
                    val digits = next.removePrefix("-")
                    val answerDigits = answer.toString().removePrefix("-")
                    if (next == answer.toString() || digits.length >= answerDigits.length) submitInput(next)
                }
            },
            onClear = { if (!paused && !playerLockedOut) input = "" },
            onBackspace = { if (!paused && !playerLockedOut) input = input.dropLast(1) },
            enabled = !paused && !finished && !playerLockedOut,
            hapticsEnabled = settings.hapticsOn,
            keyHeight = if (compact) 64.dp else 68.dp,
        )
        Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
    }

    if (paused && !finished) {
        AlertDialog(
            onDismissRequest = { paused = false },
            containerColor = MidnightArena.Elevated,
            title = { Text("Paused", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = { Text("Clock frozen.", color = MidnightArena.Muted) },
            confirmButton = { TextButton(onClick = { paused = false }) { Text("Resume", color = MidnightArena.Lime, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showQuit = true }) { Text("Quit", color = MidnightArena.Rose) } },
        )
    }
    if (showQuit) {
        AlertDialog(
            onDismissRequest = { showQuit = false },
            containerColor = MidnightArena.Elevated,
            title = { Text("Quit?", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (elapsed >= when (game) { "ability" -> 45_000L; "timebank" -> 15_000L; else -> 30_000L })
                        "Counts as rated loss." else "No rating change.",
                    color = MidnightArena.Muted,
                )
            },
            confirmButton = {
                TextButton(onClick = { showQuit = false; paused = false; finish(resigned = true) }) {
                    Text("Quit", color = MidnightArena.Rose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { showQuit = false }) { Text("Keep going", color = MidnightArena.Lime) } },
        )
    }
}

private data class OutcomeParts(
    val score: Int, val botScore: Int, val correct: Int, val attempted: Int,
    val rows: List<AnswerRow>, val samples: List<PresetSample>, val fastestMs: Long?,
)

/** Rival face mood from the live score gap — honest, data-driven. */
internal fun rivalMood(playerScore: Int, rivalScore: Int): RivalMood = when {
    rivalScore > playerScore -> RivalMood.HAPPY
    playerScore > rivalScore -> RivalMood.BEATEN
    else -> RivalMood.FIERCE
}

/**
 * Append a keypad [digit] to [input], normalising a lone leading zero:
 * "0" then 5 is "5", not "05" — otherwise the digit-count auto-submit
 * judges "05" (or a first "0" against a 1-digit answer) before the player
 * has typed the number they meant. "10" then 0 stays "100"; "-0" then 5
 * is "-5". Result is capped at [maxLength] characters.
 */
internal fun appendAnswerDigit(input: String, digit: Int, maxLength: Int = 7): String {
    val base = when (input) {
        "0" -> ""
        "-0" -> "-"
        else -> input
    }
    return (base + digit).take(maxLength)
}

/** Short wrong-answer feedback that stays up until the next answer. */
internal fun wrongAnswerFeedback(correctAnswer: Int): String = "✗ $correctAnswer"

/**
 * Bank delta label with honest sub-second precision: a capped +500 ms is
 * "+0.5s", not "+0s"; a busting −2,500 ms is "−2.5s", not "−2s".
 */
internal fun bankDeltaLabel(deltaMs: Long): String {
    val sign = if (deltaMs < 0) "−" else "+"
    val absMs = kotlin.math.abs(deltaMs)
    return if (absMs % 1000L == 0L) {
        "$sign${absMs / 1000}s"
    } else {
        val tenths = (absMs + 50) / 100
        "$sign${tenths / 10}.${tenths % 10}s"
    }
}

/** True once the Time Bank bot's bank has emptied on the bout clock. */
internal fun isBotBustedAt(botBusted: Boolean, botSurvivedMs: Long, elapsedMs: Long): Boolean =
    botBusted && elapsedMs >= botSurvivedMs

/**
 * Question font size (sp) by text length, so long questions
 * ("Largest prime factor of 2400", two-step mixed) fit one line instead
 * of wrapping and pushing the keypad off short screens.
 */
internal fun questionFontSp(textLength: Int, compact: Boolean = false): Int {
    val base = when {
        textLength > 18 -> 40
        textLength > 12 -> 52
        else -> 76
    }
    return if (compact) minOf(base, 56) else base
}

/**
 * You-vs-rival race HUD: big count-up scores, race track, rival face.
 * Fractions are score / current leader (floor 100) — real relative
 * progress, no invented target.
 */
@Composable
internal fun RivalScoreHud(
    playerScore: Int,
    rivalScore: Int,
    rivalTier: Int,
    rivalName: String,
    animate: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val ceiling = maxOf(playerScore, rivalScore, 100).toFloat()
    Column(
        modifier = modifier.semantics {
            contentDescription = "You $playerScore, $rivalName $rivalScore"
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column {
                Text("YOU", color = MidnightArena.Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                CountUpNumber(
                    value = playerScore, modifier = Modifier,
                    fontSize = 34.sp, color = MidnightArena.Text, animate = animate,
                )
            }
            Spacer(Modifier.weight(1f))
            RivalAvatar(
                tier = rivalTier, modifier = Modifier.size(44.dp),
                mood = rivalMood(playerScore, rivalScore),
            )
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(rivalName.uppercase(), color = MidnightArena.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                CountUpNumber(
                    value = rivalScore, modifier = Modifier,
                    fontSize = 34.sp, color = MidnightArena.Muted, animate = animate,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        RaceTrack(
            playerFraction = (playerScore / ceiling).coerceIn(0f, 1f),
            rivalFraction = (rivalScore / ceiling).coerceIn(0f, 1f),
            rivalTier = rivalTier, modifier = Modifier.fillMaxWidth().height(34.dp),
            animate = animate,
        )
    }
}

/** Glyph + short number/word — the icon-number unit used across HUDs. */
@Composable
internal fun IconNumber(
    kind: GlyphKind,
    text: String,
    tint: Color = MidnightArena.Text,
    modifier: Modifier = Modifier,
    fontSize: androidx.compose.ui.unit.TextUnit = 16.sp,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Glyph(kind = kind, modifier = Modifier.size(20.dp), tint = tint)
        Spacer(Modifier.width(5.dp))
        Text(
            text, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
            fontSize = fontSize, color = tint,
        )
    }
}
