package com.imkks.pidangal.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imkks.pidangal.data.AnswerRow
import com.imkks.pidangal.data.PiSettings
import com.imkks.pidangal.data.SessionResults
import com.imkks.pidangal.design.*
import com.imkks.pidangal.domain.Economy
import com.imkks.pidangal.domain.Rating
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.puzzle.*
import kotlinx.coroutines.delay
import java.util.UUID
import kotlin.math.abs
import kotlin.random.Random

val PUZZLE_GAMES = setOf("flash_anzan", "crossmath", "kenken", "math_maze", "sudoku", "mindsnap", "pinball_recall", "hex")

/** Bot solve-time pace (ms) for timed puzzles, tier-scaled. */
private fun botPaceMs(game: String, tier: Int, seed: Long): Long {
    val base = when (game) {
        "sudoku" -> 420_000L; "kenken" -> 300_000L; "crossmath" -> 210_000L; "math_maze" -> 150_000L
        else -> 180_000L
    }
    val scale = listOf(1.9, 1.55, 1.3, 1.1, 0.95, 0.82, 0.68, 0.55)[tier - 1]
    val jitter = 0.85 + Random(seed).nextDouble() * 0.3
    return (base * scale * jitter).toLong()
}

private fun basePoints(game: String) = when (game) {
    "sudoku" -> 400; "kenken", "crossmath" -> 300; "math_maze" -> 250; "hex" -> 300
    "mindsnap" -> 400; "pinball_recall" -> 360; "flash_anzan" -> 300; else -> 200
}

@Composable
internal fun PuzzleGameScreen(
    game: String, tier: Int, rating: Int, gamesPlayed: Int, settings: PiSettings,
    onFinish: (BoutOutcome) -> Unit,
) {
    val bot = BotProfile.forTier(tier)
    val seed = remember { System.nanoTime() }
    val sessionId = remember { UUID.randomUUID().toString() }
    val meta = GAME_META[game] ?: GameMeta(game, "", emptyList(), "")
    val timed = game in setOf("sudoku", "kenken", "crossmath", "math_maze")
    val paceMs = remember { botPaceMs(game, tier, seed) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    var showQuit by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val sfx = rememberSfxPlayer(enabled = settings.soundOn)
    val haptics = rememberArenaHaptics(enabled = settings.hapticsOn)

    fun finish(won: Boolean, score: Int, botScore: Int, correct: Int, attempted: Int, resigned: Boolean = false) {
        if (finished) return
        finished = true
        val result = when {
            resigned -> SessionResults.RESIGN
            won && score > botScore -> SessionResults.WIN
            score == botScore -> SessionResults.DRAW
            else -> SessionResults.LOSS
        }
        val rated = game != "flash_anzan" && (!resigned || elapsed >= 30_000)
        val fraction = when (result) { SessionResults.WIN -> 1.0; SessionResults.DRAW -> 0.5; else -> 0.0 }
        val ratingAfter = if (rated) Rating.newRating(rating, bot.rating, gamesPlayed, fraction) else rating
        if (result == SessionResults.WIN) { sfx.win(); haptics.win() }
        onFinish(BoutOutcome(
            sessionId = sessionId, bot = bot, score = score, botScore = botScore,
            correct = correct, attempted = attempted, ratingBefore = rating, ratingAfter = ratingAfter,
            piesEarned = if (result == SessionResults.WIN) Economy.winPies(tier) else 0,
            xpEarned = if (resigned && !rated) 0 else Economy.xpForBout(score, result == SessionResults.WIN),
            result = result, placement = false, placementGamesAfter = 0,
            gameType = game, gameName = meta.name, durationLabel = meta.durationLabel,
            rows = listOf(AnswerRow(sessionId = sessionId, idx = 0, preset = game.uppercase(),
                questionText = meta.name, correctAnswer = "", givenAnswer = null,
                correct = result == SessionResults.WIN, ms = elapsed, points = score)),
        ))
    }

    fun timedScore(): Int {
        val remain = ((paceMs - elapsed).coerceAtLeast(0).toDouble() / paceMs)
        return (basePoints(game) * (1.0 + remain)).toInt()
    }

    LaunchedEffect(paused, finished) {
        if (paused || finished) return@LaunchedEffect
        var last = System.nanoTime()
        while (!finished) {
            delay(100)
            val now = System.nanoTime()
            elapsed += (now - last) / 1_000_000
            last = now
            if (timed && elapsed >= paceMs) {
                finish(won = false, score = 0, botScore = basePoints(game), correct = 0, attempted = 1)
                break
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding()) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { paused = true }) { Icon(Icons.Filled.Pause, "Pause", tint = MidnightArena.Text) }
            Column(Modifier.weight(1f)) {
                Text(meta.name, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MidnightArena.Text)
                Text(if (timed) "Beat ${bot.name}: ${paceMs / 60000}:${"%02d".format((paceMs / 1000) % 60)} pace"
                     else "vs ${bot.name} · Tier ${bot.tier}",
                    color = MidnightArena.Muted, fontSize = 13.sp)
            }
            StatChip("${elapsed / 60000}:${"%02d".format((elapsed / 1000) % 60)}",
                tint = if (timed && elapsed > paceMs * 0.8) MidnightArena.Rose else MidnightArena.Lime)
        }
        if (timed) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { (elapsed.toFloat() / paceMs).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                color = MidnightArena.Violet, trackColor = MidnightArena.Elevated)
            Text("${bot.name} is solving…", color = MidnightArena.Faint, fontSize = 12.sp)
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.weight(1f)) {
            if (!paused) when (game) {
                "sudoku" -> SudokuBoard(rating, seed, settings) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "kenken" -> KenKenBoard(rating, seed, settings) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "crossmath" -> CrossMathBoard(rating, seed, settings) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "math_maze" -> MazeBoard(rating, seed) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "mindsnap" -> MindSnapPlay(tier, seed, bot) { s, b, c, a -> finish(s > b, s, b, c, a) }
                "pinball_recall" -> PinballPlay(tier, seed, bot) { s, b, c, a -> finish(s > b, s, b, c, a) }
                "flash_anzan" -> AnzanPlay(tier, seed, bot, settings) { s, b, c, a -> finish(s > b, s, b, c, a) }
                "hex" -> HexPlay(tier, seed, bot) { won, moves ->
                    finish(won, if (won) 300 + maxOf(0, 200 - moves * 4) else moves * 4,
                        if (won) moves * 4 else 300, if (won) 1 else 0, 1)
                }
            } else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Paused", color = MidnightArena.Muted, fontSize = 20.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (paused && !finished) {
        AlertDialog(
            onDismissRequest = { paused = false }, containerColor = MidnightArena.Elevated,
            title = { Text("Paused", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = { Text("Clock frozen. Board hidden while paused.", color = MidnightArena.Muted) },
            confirmButton = { TextButton(onClick = { paused = false }) { Text("Resume", color = MidnightArena.Lime, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showQuit = true }) { Text("Quit bout", color = MidnightArena.Rose) } },
        )
    }
    if (showQuit) {
        AlertDialog(
            onDismissRequest = { showQuit = false }, containerColor = MidnightArena.Elevated,
            title = { Text("Quit this bout?", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = { Text("Quitting after 30s counts as a loss for rating.", color = MidnightArena.Muted) },
            confirmButton = { TextButton(onClick = { showQuit = false; paused = false
                finish(false, 0, basePoints(game), 0, 1, resigned = true) }) {
                Text("Quit", color = MidnightArena.Rose, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showQuit = false }) { Text("Keep playing", color = MidnightArena.Lime) } },
        )
    }
}

@Composable
private fun DigitPad(maxDigit: Int, onDigit: (Int) -> Unit, onErase: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (1..maxDigit).chunked(5).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { d ->
                    Box(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(16.dp))
                        .background(MidnightArena.Card).border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                        .clickable { onDigit(d) }, contentAlignment = Alignment.Center) {
                        Text("$d", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                            fontSize = 26.sp, color = MidnightArena.Text)
                    }
                }
                if (row.size < 5) Spacer(Modifier.weight((5 - row.size).toFloat()))
            }
        }
        Text("Erase", color = MidnightArena.Rose, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().clickable { onErase() }.padding(8.dp),
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun SudokuBoard(rating: Int, seed: Long, settings: PiSettings, onSolved: () -> Unit) {
    val size = if (rating < 1800) SudokuSize.SIX else SudokuSize.NINE
    val puzzle = remember { SudokuEngine.generate(size, SudokuDifficulty.MEDIUM, seed) }
    var grid by remember { mutableStateOf(puzzle.givens) }
    var selected by remember { mutableIntStateOf(-1) }
    val conflicts = remember(grid) { SudokuEngine.conflicts(grid, size) }
    val n = size.size
    Column {
        Text(if (n == 6) "6×6 · every row, column & box 1–6" else "9×9 · every row, column & box 1–9",
            color = MidnightArena.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .border(1.5.dp, MidnightArena.Border, RoundedCornerShape(16.dp))) {
            for (r in 0 until n) {
                Row(Modifier.fillMaxWidth()) {
                    for (c in 0 until n) {
                        val i = r * n + c
                        val given = puzzle.isGiven(i)
                        Box(Modifier.weight(1f).aspectRatio(1f)
                            .background(when {
                                i == selected -> MidnightArena.Lime.copy(alpha = 0.18f)
                                i in conflicts -> MidnightArena.Rose.copy(alpha = 0.18f)
                                (r / size.boxRows + c / size.boxCols) % 2 == 0 -> MidnightArena.Card
                                else -> MidnightArena.Surface
                            })
                            .border(0.5.dp, MidnightArena.Border)
                            .clickable { if (!given) selected = i },
                            contentAlignment = Alignment.Center) {
                            if (grid[i] != 0) Text("${grid[i]}", fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold, fontSize = if (n == 9) 20.sp else 26.sp,
                                color = when { i in conflicts -> MidnightArena.Rose
                                    given -> MidnightArena.Muted; else -> MidnightArena.Lime })
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        DigitPad(n, onDigit = { d ->
            if (selected >= 0) {
                grid = grid.toMutableList().also { it[selected] = d }
                if (grid == puzzle.solution) onSolved()
            }
        }, onErase = {
            if (selected >= 0) grid = grid.toMutableList().also { it[selected] = 0 }
        })
    }
}

@Composable
private fun KenKenBoard(rating: Int, seed: Long, settings: PiSettings, onSolved: () -> Unit) {
    val n = if (rating < 1700) 4 else 5
    val puzzle = remember { KenKenEngine.generate(n, KenKenDifficulty.MEDIUM, seed) }
    var grid by remember { mutableStateOf(puzzle.givens) }
    var selected by remember { mutableIntStateOf(-1) }
    val conflicts = remember(grid) { KenKenEngine.conflicts(puzzle, grid) }
    val cageColors = listOf(MidnightArena.Lime, MidnightArena.Cyan, MidnightArena.Violet,
        Color(0xFFF59E0B), MidnightArena.Rose, Color(0xFF2DD4BF))
    Column {
        Text("${n}×$n · 1–$n each row & column, cages must hit their target",
            color = MidnightArena.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .border(1.5.dp, MidnightArena.Border, RoundedCornerShape(16.dp))) {
            for (r in 0 until n) {
                Row(Modifier.fillMaxWidth()) {
                    for (c in 0 until n) {
                        val i = r * n + c
                        val cage = puzzle.cageAt(i)
                        val given = puzzle.givens[i] != 0
                        val isLabelCell = cage.cells.min() == i
                        Box(Modifier.weight(1f).aspectRatio(1f)
                            .background(when {
                                i == selected -> MidnightArena.Lime.copy(alpha = 0.18f)
                                i in conflicts -> MidnightArena.Rose.copy(alpha = 0.18f)
                                else -> MidnightArena.Card
                            })
                            .border(1.dp, cageColors[cage.id % cageColors.size].copy(alpha = 0.45f))
                            .clickable { if (!given) selected = i }) {
                            if (isLabelCell && cage.op != KenKenOp.GIVEN) {
                                Text(cage.label, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    color = cageColors[cage.id % cageColors.size],
                                    modifier = Modifier.align(Alignment.TopStart).padding(3.dp))
                            }
                            if (grid[i] != 0) Text("${grid[i]}", fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold, fontSize = 28.sp,
                                color = when { i in conflicts -> MidnightArena.Rose
                                    given -> MidnightArena.Muted; else -> MidnightArena.Lime },
                                modifier = Modifier.align(Alignment.Center))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        DigitPad(n, onDigit = { d ->
            if (selected >= 0) {
                grid = grid.toMutableList().also { it[selected] = d }
                if (grid == puzzle.solution) onSolved()
            }
        }, onErase = { if (selected >= 0) grid = grid.toMutableList().also { it[selected] = 0 } })
    }
}

@Composable
private fun CrossMathBoard(rating: Int, seed: Long, settings: PiSettings, onSolved: () -> Unit) {
    val diff = when { rating < 1500 -> CrossMathDifficulty.EASY; rating < 2200 -> CrossMathDifficulty.MEDIUM; else -> CrossMathDifficulty.HARD }
    val puzzle = remember { CrossMathEngine.generate(diff, seed) }
    var fill by remember { mutableStateOf(puzzle.givens) }
    var selected by remember { mutableIntStateOf(puzzle.blankIndices.firstOrNull() ?: -1) }
    var input by remember { mutableStateOf("") }
    val conflicts = remember(fill) { CrossMathEngine.conflicts(puzzle, fill) }
    Column {
        Text("Fill the blanks — every row & column equation must balance",
            color = MidnightArena.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        puzzle.displayCells().chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { cell ->
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        when (cell) {
                            is CrossMathCell.Number -> {
                                val v = fill[cell.index]
                                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                                    .background(when {
                                        cell.index == selected -> MidnightArena.Lime.copy(alpha = 0.18f)
                                        cell.index in conflicts -> MidnightArena.Rose.copy(alpha = 0.18f)
                                        else -> MidnightArena.Card
                                    })
                                    .border(1.dp, if (cell.isBlank) MidnightArena.Lime.copy(alpha = 0.5f) else MidnightArena.Border,
                                        RoundedCornerShape(14.dp))
                                    .clickable { if (cell.isBlank) { selected = cell.index; input = v?.toString() ?: "" } },
                                    contentAlignment = Alignment.Center) {
                                    Text(v?.toString() ?: "?", fontFamily = BarlowCondensed,
                                        fontWeight = FontWeight.Bold, fontSize = 26.sp,
                                        color = when { cell.index in conflicts -> MidnightArena.Rose
                                            cell.isBlank -> MidnightArena.Lime; else -> MidnightArena.Text })
                                }
                            }
                            is CrossMathCell.Operator -> Text(cell.op.symbol, fontSize = 24.sp,
                                color = MidnightArena.Muted, fontWeight = FontWeight.Bold)
                            CrossMathCell.Equals -> Text("=", fontSize = 24.sp,
                                color = MidnightArena.Muted, fontWeight = FontWeight.Bold)
                            CrossMathCell.Empty -> {}
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(if (input.isEmpty()) "Tap a blank, type the number" else "Entering: $input",
            color = MidnightArena.Muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        NumericKeypad(
            onDigit = { d ->
                input = (input + d).take(4)
                val v = input.toIntOrNull()
                if (v != null && selected >= 0) {
                    fill = fill.toMutableList().also { it[selected] = v }
                    if (fill.map { it ?: -1 } == puzzle.solution) onSolved()
                }
            },
            onClear = { input = ""; if (selected >= 0) fill = fill.toMutableList().also { it[selected] = null } },
            onBackspace = { input = input.dropLast(1) },
            hapticsEnabled = settings.hapticsOn, keyHeight = 56.dp,
        )
    }
}

@Composable
private fun MazeBoard(rating: Int, seed: Long, onSolved: () -> Unit) {
    val diff = when { rating < 1500 -> MathMazeDifficulty.EASY; rating < 2200 -> MathMazeDifficulty.MEDIUM; else -> MathMazeDifficulty.HARD }
    val puzzle = remember { MathMazeEngine.generate(diff, seed) }
    var path by remember { mutableStateOf(listOf(puzzle.start)) }
    val result = remember(path) { MathMazeEngine.evaluatePath(puzzle, path) }
    Column {
        Text("Start at the lime tile, reach the gold tile = ${puzzle.targetValue}",
            color = MidnightArena.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Text("Path value: ${result.value?.toString() ?: "…"} · ${path.size} tiles",
            color = MidnightArena.Lime, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (r in 0 until puzzle.size) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in 0 until puzzle.size) {
                        val i = r * puzzle.size + c
                        val tile = puzzle.tileAt(i)
                        val inPath = i in path
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                            .background(when {
                                i == puzzle.start -> MidnightArena.Lime.copy(alpha = 0.25f)
                                i == puzzle.goal -> MidnightArena.Gold.copy(alpha = 0.25f)
                                inPath -> MidnightArena.Violet.copy(alpha = 0.30f)
                                else -> MidnightArena.Card
                            })
                            .border(1.dp, when {
                                i == puzzle.start -> MidnightArena.Lime
                                i == puzzle.goal -> MidnightArena.Gold
                                inPath -> MidnightArena.Violet
                                else -> MidnightArena.Border
                            }, RoundedCornerShape(12.dp))
                            .clickable {
                                val last = path.last()
                                val adjacent = abs(last / puzzle.size - r) + abs(last % puzzle.size - c) == 1
                                when {
                                    i == last && path.size > 1 -> path = path.dropLast(1)
                                    adjacent && i !in path -> {
                                        path = path + i
                                        val res = MathMazeEngine.evaluatePath(puzzle, path)
                                        if (res.error == MazePathError.NONE) onSolved()
                                    }
                                }
                            }, contentAlignment = Alignment.Center) {
                            Text(when (tile) {
                                is MazeTile.Number -> "${tile.value}"
                                is MazeTile.Operator -> tile.op.symbol
                            }, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                                color = if (tile is MazeTile.Operator) MidnightArena.Cyan else MidnightArena.Text)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryCta("Undo step", onClick = { if (path.size > 1) path = path.dropLast(1) }, modifier = Modifier.weight(1f))
            SecondaryCta("Restart path", onClick = { path = listOf(puzzle.start) }, modifier = Modifier.weight(1f))
        }
        if (path.last() == puzzle.goal && result.error != MazePathError.NONE) {
            Spacer(Modifier.height(8.dp))
            Text("Not ${puzzle.targetValue} yet — undo and try another route.",
                color = MidnightArena.Rose, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun MindSnapPlay(tier: Int, seed: Long, bot: BotProfile, onDone: (Int, Int, Int, Int) -> Unit) {
    val level = (tier + 1).coerceIn(1, 10)
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var botScore by remember { mutableIntStateOf(0) }
    var perfects by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf("flash") }
    var taps by remember { mutableStateOf<List<Int>>(emptyList()) }
    val current = remember(round) { MindSnapEngine.generate(level, seed, round) }
    val n = current.config.gridSize

    LaunchedEffect(round) {
        phase = "flash"; taps = emptyList()
        delay(current.config.flashMs + 400)
        phase = "recall"
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Round ${round + 1} of 5 · ${if (phase == "flash") "Memorise the lit tiles" else "Tap the lit tiles from memory"}",
            color = MidnightArena.Muted)
        Spacer(Modifier.height(8.dp))
        ScoreRaceBar(youScore = score, botScore = botScore, botName = bot.name)
        Spacer(Modifier.height(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(0.86f)) {
            for (r in 0 until n) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until n) {
                        val i = r * n + c
                        val lit = phase == "flash" && i in current.litSet
                        val tapped = i in taps
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                            .background(when {
                                lit -> MidnightArena.Lime
                                tapped -> MidnightArena.Violet
                                else -> MidnightArena.Card
                            })
                            .border(1.dp, MidnightArena.Border, RoundedCornerShape(14.dp))
                            .clickable(enabled = phase == "recall") {
                                if (i !in taps && taps.size < current.config.maxTaps) taps = taps + i
                            })
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (phase == "recall") {
            PrimaryCta("Lock in (${taps.size}/${current.config.litCount})", onClick = {
                val res = MindSnapEngine.score(current, taps)
                val botRes = if (Random(seed + round).nextDouble() < bot.memoryRecall)
                    MindSnapEngine.perfectPoints(level) else (MindSnapEngine.perfectPoints(level) * 0.5).toInt()
                val ns = score + res.points; val nb = botScore + botRes
                val np = perfects + if (res.perfect) 1 else 0
                if (round >= 4) onDone(ns, nb, np, 5)
                else { score = ns; botScore = nb; perfects = np; round++ }
            }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun PinballPlay(tier: Int, seed: Long, bot: BotProfile, onDone: (Int, Int, Int, Int) -> Unit) {
    val level = (tier + 1).coerceIn(1, 10)
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var botScore by remember { mutableIntStateOf(0) }
    var exact by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf("study") }
    val current = remember(round) { PinballEngine.generate(level, seed, round) }
    val cols = current.config.columns

    LaunchedEffect(round) {
        phase = "study"
        delay(current.config.studyMs)
        phase = "guess"
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Round ${round + 1} of 3 · ${if (phase == "study") "Study the pegs — ball drops at column ${current.entryColumn + 1}" else "Where does the ball exit?"}",
            color = MidnightArena.Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        ScoreRaceBar(youScore = score, botScore = botScore, botName = bot.name)
        Spacer(Modifier.height(14.dp))
        if (phase == "study") {
            Row(Modifier.fillMaxWidth(0.9f)) {
                for (c in 0 until cols) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(if (c == current.entryColumn) "▼" else "·",
                        color = if (c == current.entryColumn) MidnightArena.Lime else MidnightArena.Faint,
                        fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth(0.9f)) {
                for (r in 0 until current.config.rows) {
                    Row(Modifier.fillMaxWidth()) {
                        for (c in 0 until cols) {
                            val peg = current.pegAt(r, c)
                            Box(Modifier.weight(1f).height(30.dp), contentAlignment = Alignment.Center) {
                                if (peg != null) Text(if (peg.direction > 0) "╲" else "╱",
                                    color = MidnightArena.Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SecondaryCta("I've got it — guess now", onClick = { phase = "guess" }, modifier = Modifier.fillMaxWidth())
        } else {
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                for (c in 0 until cols) {
                    Box(Modifier.weight(1f).height(84.dp).clip(RoundedCornerShape(16.dp))
                        .background(MidnightArena.Card).border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                        .clickable {
                            val pts = when {
                                c == current.exitColumn -> PinballEngine.BASE_POINTS
                                abs(c - current.exitColumn) == 1 -> PinballEngine.OFF_BY_ONE_POINTS
                                else -> 0
                            }
                            val botPts = if (Random(seed + round * 31).nextDouble() < bot.memoryRecall)
                                PinballEngine.BASE_POINTS else PinballEngine.OFF_BY_ONE_POINTS
                            val ns = score + pts; val nb = botScore + botPts
                            val ne = exact + if (pts == PinballEngine.BASE_POINTS) 1 else 0
                            if (round >= 2) onDone(ns, nb, ne, 3)
                            else { score = ns; botScore = nb; exact = ne; round++ }
                        }, contentAlignment = Alignment.Center) {
                        Text("${c + 1}", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                            fontSize = 30.sp, color = MidnightArena.Text)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Exact exit = 120 · one slot off = 40", color = MidnightArena.Faint, fontSize = 13.sp)
        }
    }
}

@Composable
private fun AnzanPlay(tier: Int, seed: Long, bot: BotProfile, settings: PiSettings,
    onDone: (Int, Int, Int, Int) -> Unit) {
    val rounds = remember { AnzanEngine.generateSession((tier + 2).coerceIn(1, 10), seed) }
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var botScore by remember { mutableIntStateOf(0) }
    var correct by remember { mutableIntStateOf(0) }
    var flashIndex by remember { mutableIntStateOf(-1) }
    var input by remember { mutableStateOf("") }
    val current = rounds[round.coerceAtMost(2)]

    LaunchedEffect(round) {
        input = ""; flashIndex = -1
        delay(600)
        for (i in current.numbers.indices) { flashIndex = i; delay(850); flashIndex = -2; delay(180) }
        flashIndex = -3
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Round ${round + 1} of 3 · unrated · add the flashing numbers",
            color = MidnightArena.Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        ScoreRaceBar(youScore = score, botScore = botScore, botName = bot.name)
        Spacer(Modifier.height(24.dp))
        Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(32.dp))
            .background(MidnightArena.Card).border(1.dp, MidnightArena.Border, RoundedCornerShape(32.dp)),
            contentAlignment = Alignment.Center) {
            Text(when {
                flashIndex >= 0 -> "${current.numbers[flashIndex]}"
                flashIndex == -3 -> if (input.isEmpty()) "Total = ?" else input
                else -> "·"
            }, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 84.sp,
                color = if (flashIndex >= 0) MidnightArena.Lime else MidnightArena.Text)
        }
        Spacer(Modifier.height(16.dp))
        if (flashIndex == -3) {
            NumericKeypad(
                onDigit = { d ->
                    input = (input + d).take(6)
                    if (input.toIntOrNull() == current.sum) {
                        val ns = score + 100
                        val nb = botScore + if (Random(seed + round).nextDouble() < bot.accuracy) 100 else 0
                        if (round >= 2) onDone(ns, nb, correct + 1, 3)
                        else { score = ns; botScore = nb; correct++; round++ }
                    } else if (input.length >= current.sum.toString().length) {
                        val nb = botScore + if (Random(seed + round).nextDouble() < bot.accuracy) 100 else 0
                        if (round >= 2) onDone(score, nb, correct, 3)
                        else { botScore = nb; round++ }
                    }
                },
                onClear = { input = "" }, onBackspace = { input = input.dropLast(1) },
                hapticsEnabled = settings.hapticsOn, keyHeight = 56.dp,
            )
        }
    }
}

@Composable
private fun HexPlay(tier: Int, seed: Long, bot: BotProfile, onDone: (Boolean, Int) -> Unit) {
    val size = when { tier <= 3 -> 7; tier <= 6 -> 9; else -> 11 }
    var state by remember { mutableStateOf(HexEngine.newGame(size)) }
    var thinking by remember { mutableStateOf(false) }
    var moves by remember { mutableIntStateOf(0) }

    fun afterMove(next: HexState) {
        state = next
        when (next.winner) {
            HexPlayer.FIRST -> onDone(true, moves + 1)
            HexPlayer.SECOND -> onDone(false, moves + 1)
            null -> {
                if (next.toMove == HexPlayer.SECOND) {
                    thinking = true
                }
            }
        }
    }

    LaunchedEffect(thinking) {
        if (thinking) {
            delay(450)
            val move = HexEngine.chooseMove(state, bot, seed + moves * 131L)
            thinking = false
            moves++
            afterMove(HexEngine.applyMove(state, move))
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Connect top↔bottom (lime). ${bot.name} connects left↔right.",
            color = MidnightArena.Muted, textAlign = TextAlign.Center, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        Text(when {
            state.winner == HexPlayer.FIRST -> "You connected!"
            state.winner == HexPlayer.SECOND -> "${bot.name} connected."
            thinking -> "${bot.name} is thinking…"
            else -> "Your move"
        }, color = MidnightArena.Lime, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            for (r in 0 until size) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(start = (r * 12).dp)) {
                    for (c in 0 until size) {
                        val i = r * size + c
                        val cell = state.cells[i]
                        Box(Modifier.size(if (size == 11) 26.dp else if (size == 9) 32.dp else 40.dp)
                            .clip(CircleShape)
                            .background(when (cell) {
                                HexCell.FIRST -> MidnightArena.Lime
                                HexCell.SECOND -> MidnightArena.Violet
                                HexCell.EMPTY -> MidnightArena.Card
                            })
                            .border(1.dp, MidnightArena.Border, CircleShape)
                            .clickable(enabled = !thinking && state.winner == null && cell == HexCell.EMPTY &&
                                state.toMove == HexPlayer.FIRST) {
                                moves++
                                afterMove(HexEngine.applyMove(state, HexMove.Place(i)))
                            })
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Board ${size}×$size · swap rule on for ${bot.name}", color = MidnightArena.Faint, fontSize = 12.sp)
    }
}
