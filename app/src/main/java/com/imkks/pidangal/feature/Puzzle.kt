package com.imkks.pidangal.feature

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import com.imkks.pidangal.data.PiSettings
import com.imkks.pidangal.data.SessionResults
import com.imkks.pidangal.design.*
import com.imkks.pidangal.domain.Economy
import com.imkks.pidangal.domain.Rating
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.puzzle.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs
import kotlin.random.Random

val PUZZLE_GAMES = setOf("flash_anzan", "crossmath", "kenken", "math_maze", "sudoku", "mindsnap", "pinball_recall", "hex")

/** Smoothly map 8 bot tiers across all 10 memory-game levels (1..10). */
internal fun memoryLevelForTier(tier: Int): Int =
    listOf(1, 2, 4, 5, 6, 8, 9, 10)[tier.coerceIn(1, 8) - 1]

/** Arena Sudoku size + clue difficulty scaled smoothly by rating. */
internal fun sudokuShapeForRating(rating: Int): Pair<SudokuSize, SudokuDifficulty> = when {
    rating < 1300 -> SudokuSize.SIX to SudokuDifficulty.EASY
    rating < 1600 -> SudokuSize.SIX to SudokuDifficulty.MEDIUM
    rating < 1800 -> SudokuSize.SIX to SudokuDifficulty.HARD
    rating < 2200 -> SudokuSize.NINE to SudokuDifficulty.EASY
    rating < 2600 -> SudokuSize.NINE to SudokuDifficulty.MEDIUM
    rating < 3000 -> SudokuSize.NINE to SudokuDifficulty.HARD
    else -> SudokuSize.NINE to SudokuDifficulty.EXPERT
}

/** Arena KenKen size (4×4 → 6×6) + cage difficulty scaled by rating. */
internal fun kenKenShapeForRating(rating: Int): Pair<Int, KenKenDifficulty> = when {
    rating < 1400 -> 4 to KenKenDifficulty.EASY
    rating < 1700 -> 4 to KenKenDifficulty.MEDIUM
    rating < 2000 -> 5 to KenKenDifficulty.MEDIUM
    rating < 2400 -> 5 to KenKenDifficulty.HARD
    rating < 2800 -> 6 to KenKenDifficulty.MEDIUM
    else -> 6 to KenKenDifficulty.HARD
}

internal fun crossMathDifficultyForRating(rating: Int): CrossMathDifficulty = when {
    rating < 1500 -> CrossMathDifficulty.EASY
    rating < 2200 -> CrossMathDifficulty.MEDIUM
    else -> CrossMathDifficulty.HARD
}

internal fun mathMazeDifficultyForRating(rating: Int): MathMazeDifficulty = when {
    rating < 1500 -> MathMazeDifficulty.EASY
    rating < 2200 -> MathMazeDifficulty.MEDIUM
    else -> MathMazeDifficulty.HARD
}

/** Bot solve-time pace (ms) for timed puzzles, scaled by BOTH board size and bot tier. */
internal fun botPaceMs(game: String, tier: Int, rating: Int, seed: Long): Long {
    val base = when (game) {
        "sudoku" -> if (sudokuShapeForRating(rating).first == SudokuSize.SIX) 135_000L else 420_000L
        "kenken" -> when (kenKenShapeForRating(rating).first) {
            4 -> 140_000L
            5 -> 240_000L
            else -> 360_000L
        }
        "crossmath" -> when (crossMathDifficultyForRating(rating)) {
            CrossMathDifficulty.EASY -> 130_000L
            CrossMathDifficulty.MEDIUM -> 195_000L
            CrossMathDifficulty.HARD -> 260_000L
        }
        "math_maze" -> when (mathMazeDifficultyForRating(rating)) {
            MathMazeDifficulty.EASY -> 105_000L
            MathMazeDifficulty.MEDIUM -> 150_000L
            MathMazeDifficulty.HARD -> 200_000L
        }
        else -> 180_000L
    }
    val scale = listOf(1.9, 1.55, 1.3, 1.1, 0.95, 0.82, 0.68, 0.55)[tier.coerceIn(1, 8) - 1]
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
    difficultyRating: Int = rating,
    onFinish: (BoutOutcome) -> Unit,
) {
    val bot = BotProfile.forTier(tier)
    val seed = remember { System.nanoTime() }
    val startedAt = remember { System.currentTimeMillis() }
    val sessionId = remember { UUID.randomUUID().toString() }
    val meta = GAME_META[game] ?: GameMeta(game, "", emptyList(), "")
    val timed = game in setOf("sudoku", "kenken", "crossmath", "math_maze")
    val paceMs = remember { botPaceMs(game, tier, difficultyRating, seed) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    var showQuit by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val sfx = rememberSfxPlayer(enabled = settings.soundOn)
    val haptics = rememberArenaHaptics(enabled = settings.hapticsOn)

    BackHandler(enabled = !finished) {
        if (showQuit) showQuit = false
        else paused = !paused
    }

    fun finish(won: Boolean, score: Int, botScore: Int, correct: Int, attempted: Int, resigned: Boolean = false) {
        if (finished) return
        finished = true
        val result = when {
            resigned -> SessionResults.RESIGN
            won && score > botScore -> SessionResults.WIN
            score == botScore -> SessionResults.DRAW
            else -> SessionResults.LOSS
        }
        val unratedGame = game == "flash_anzan"
        val rated = !unratedGame && (!resigned || elapsed >= 30_000)
        val fraction = when (result) { SessionResults.WIN -> 1.0; SessionResults.DRAW -> 0.5; else -> 0.0 }
        val ratingAfter = if (rated) Rating.newRating(rating, bot.rating, gamesPlayed, fraction) else rating
        if (result == SessionResults.WIN) { sfx.win(); haptics.win() }
        onFinish(
            BoutOutcome(
                sessionId = sessionId, bot = bot, score = score, botScore = botScore,
                correct = correct, attempted = attempted, ratingBefore = rating, ratingAfter = ratingAfter,
                piesEarned = if (rated && result == SessionResults.WIN) Economy.winPies(tier) else 0,
                xpEarned = if (resigned && !rated) 0 else Economy.xpForBout(score, result == SessionResults.WIN),
                result = result, placement = false, placementGamesAfter = 0,
                gameType = game, gameName = meta.name, durationLabel = meta.durationLabel,
                rows = emptyList(),
                seed = seed, startedAt = startedAt, rated = rated,
            ),
        )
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
                Text(
                    if (timed) "Beat ${bot.name}: ${paceMs / 60000}:${"%02d".format((paceMs / 1000) % 60)} pace"
                    else if (game == "flash_anzan") "Unrated · Level ${memoryLevelForTier(tier)} practice"
                    else "vs ${bot.name} · Tier ${bot.tier}",
                    color = MidnightArena.Muted, fontSize = 13.sp,
                )
            }
            StatChip(
                "${elapsed / 60000}:${"%02d".format((elapsed / 1000) % 60)}",
                tint = if (timed && elapsed > paceMs * 0.8) MidnightArena.Rose else MidnightArena.Lime,
            )
        }
        if (timed) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { (elapsed.toFloat() / paceMs).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                color = MidnightArena.Violet, trackColor = MidnightArena.Elevated,
            )
            Text("${bot.name} is solving…", color = MidnightArena.Faint, fontSize = 12.sp)
        }
        Spacer(Modifier.height(14.dp))
        // Keep the board composable mounted while paused so state is never wiped; cover it with an opaque overlay.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (game) {
                "sudoku" -> SudokuBoard(difficultyRating, seed, settings) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "kenken" -> KenKenBoard(difficultyRating, seed, settings) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "crossmath" -> CrossMathBoard(difficultyRating, seed, settings) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "math_maze" -> MazeBoard(difficultyRating, seed) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "mindsnap" -> MindSnapPlay(tier, seed, bot, paused) { s, b, c, a -> finish(s > b, s, b, c, a) }
                "pinball_recall" -> PinballPlay(tier, seed, bot, paused) { s, b, c, a -> finish(s > b, s, b, c, a) }
                "flash_anzan" -> AnzanPlay(tier, seed, bot, settings, paused) { s, b, c, a -> finish(s > b, s, b, c, a) }
                "hex" -> HexPlay(tier, seed, bot, paused) { won, moves ->
                    finish(
                        won,
                        if (won) 300 + maxOf(0, 200 - moves * 4) else moves * 4,
                        if (won) moves * 4 else 300,
                        if (won) 1 else 0,
                        1,
                    )
                }
            }
            if (paused) {
                Box(
                    Modifier.fillMaxSize().background(MidnightArena.Bg).clickable(enabled = false) {},
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Paused", color = MidnightArena.Muted, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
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
            text = {
                Text(
                    if (game == "flash_anzan") "Unrated practice — quitting won't affect your rating."
                    else if (elapsed >= 30_000) "Past 30s — quitting counts as a loss for rating."
                    else "Before 30s — no rating change, no rewards.",
                    color = MidnightArena.Muted,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showQuit = false; paused = false
                        finish(false, 0, basePoints(game), 0, 1, resigned = true)
                    },
                ) {
                    Text("Quit", color = MidnightArena.Rose, fontWeight = FontWeight.Bold)
                }
            },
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
                    Box(
                        Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(16.dp))
                            .background(MidnightArena.Card).border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                            .clickable { onDigit(d) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "$d", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                            fontSize = 26.sp, color = MidnightArena.Text,
                        )
                    }
                }
                if (row.size < 5) Spacer(Modifier.weight((5 - row.size).toFloat()))
            }
        }
        Text(
            "Erase", color = MidnightArena.Rose, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().clickable { onErase() }.padding(8.dp),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ArenaPuzzleLoading(label: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = MidnightArena.Lime)
            Spacer(Modifier.height(12.dp))
            Text(label, color = MidnightArena.Muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun SudokuBoard(rating: Int, seed: Long, settings: PiSettings, onSolved: () -> Unit) {
    val (size, difficulty) = remember(rating) { sudokuShapeForRating(rating) }
    val puzzle by produceState<SudokuPuzzle?>(null, size, difficulty, seed) {
        value = withContext(Dispatchers.Default) { SudokuEngine.generate(size, difficulty, seed) }
    }
    val active = puzzle
    if (active == null) {
        ArenaPuzzleLoading("Generating ${size.size}×${size.size} Sudoku…")
        return
    }
    var grid by remember(seed) { mutableStateOf(active.givens) }
    var selected by remember(seed) { mutableIntStateOf(-1) }
    val conflicts = remember(grid) { SudokuEngine.conflicts(grid, size) }
    val n = size.size
    val diffLabel = difficulty.name.lowercase().replaceFirstChar { it.uppercase() }
    Column {
        Text(
            "${n}×$n $diffLabel · every row, column & box 1–$n",
            color = MidnightArena.Muted, fontSize = 13.sp,
        )
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .border(1.5.dp, MidnightArena.Border, RoundedCornerShape(16.dp)),
        ) {
            for (r in 0 until n) {
                Row(Modifier.fillMaxWidth()) {
                    for (c in 0 until n) {
                        val i = r * n + c
                        val given = active.isGiven(i)
                        Box(
                            Modifier.weight(1f).aspectRatio(1f)
                                .background(
                                    when {
                                        i == selected -> MidnightArena.Lime.copy(alpha = 0.18f)
                                        i in conflicts -> MidnightArena.Rose.copy(alpha = 0.18f)
                                        (r / size.boxRows + c / size.boxCols) % 2 == 0 -> MidnightArena.Card
                                        else -> MidnightArena.Surface
                                    },
                                )
                                .border(0.5.dp, MidnightArena.Border)
                                .clickable { if (!given) selected = i },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (grid[i] != 0) Text(
                                "${grid[i]}", fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold, fontSize = if (n == 9) 20.sp else 26.sp,
                                color = when {
                                    i in conflicts -> MidnightArena.Rose
                                    given -> MidnightArena.Muted
                                    else -> MidnightArena.Lime
                                },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        DigitPad(
            n,
            onDigit = { d ->
                if (selected >= 0) {
                    val next = grid.toMutableList().also { it[selected] = d }
                    grid = next
                    if (SudokuEngine.isSolved(next, size)) onSolved()
                }
            },
            onErase = {
                if (selected >= 0) grid = grid.toMutableList().also { it[selected] = 0 }
            },
        )
    }
}

@Composable
private fun KenKenBoard(rating: Int, seed: Long, settings: PiSettings, onSolved: () -> Unit) {
    val (n, difficulty) = remember(rating) { kenKenShapeForRating(rating) }
    val puzzle by produceState<KenKenPuzzle?>(null, n, difficulty, seed) {
        value = withContext(Dispatchers.Default) { KenKenEngine.generate(n, difficulty, seed) }
    }
    val active = puzzle
    if (active == null) {
        ArenaPuzzleLoading("Generating ${n}×$n KenKen…")
        return
    }
    var grid by remember(seed) { mutableStateOf(active.givens) }
    var selected by remember(seed) { mutableIntStateOf(-1) }
    val conflicts = remember(grid) { KenKenEngine.conflicts(active, grid) }
    val cageColors = listOf(
        MidnightArena.Lime, MidnightArena.Cyan, MidnightArena.Violet,
        Color(0xFFF59E0B), MidnightArena.Rose, Color(0xFF2DD4BF),
    )
    val diffLabel = difficulty.name.lowercase().replaceFirstChar { it.uppercase() }
    Column {
        Text(
            "${n}×$n $diffLabel · 1–$n each row & column, cages hit their target",
            color = MidnightArena.Muted, fontSize = 13.sp,
        )
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .border(1.5.dp, MidnightArena.Border, RoundedCornerShape(16.dp)),
        ) {
            for (r in 0 until n) {
                Row(Modifier.fillMaxWidth()) {
                    for (c in 0 until n) {
                        val i = r * n + c
                        val cage = active.cageAt(i)
                        val given = active.givens[i] != 0
                        val isLabelCell = cage.cells.min() == i
                        Box(
                            Modifier.weight(1f).aspectRatio(1f)
                                .background(
                                    when {
                                        i == selected -> MidnightArena.Lime.copy(alpha = 0.18f)
                                        i in conflicts -> MidnightArena.Rose.copy(alpha = 0.18f)
                                        else -> MidnightArena.Card
                                    },
                                )
                                .border(1.dp, cageColors[cage.id % cageColors.size].copy(alpha = 0.45f))
                                .clickable { if (!given) selected = i },
                        ) {
                            if (isLabelCell && cage.op != KenKenOp.GIVEN) {
                                Text(
                                    cage.label, fontSize = if (n >= 6) 10.sp else 11.sp, fontWeight = FontWeight.Bold,
                                    color = cageColors[cage.id % cageColors.size],
                                    modifier = Modifier.align(Alignment.TopStart).padding(3.dp),
                                )
                            }
                            if (grid[i] != 0) Text(
                                "${grid[i]}", fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold, fontSize = if (n >= 6) 22.sp else 28.sp,
                                color = when {
                                    i in conflicts -> MidnightArena.Rose
                                    given -> MidnightArena.Muted
                                    else -> MidnightArena.Lime
                                },
                                modifier = Modifier.align(Alignment.Center),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        DigitPad(
            n,
            onDigit = { d ->
                if (selected >= 0) {
                    val next = grid.toMutableList().also { it[selected] = d }
                    grid = next
                    if (KenKenEngine.isSolved(active, next)) onSolved()
                }
            },
            onErase = { if (selected >= 0) grid = grid.toMutableList().also { it[selected] = 0 } },
        )
    }
}

@Composable
private fun CrossMathBoard(rating: Int, seed: Long, settings: PiSettings, onSolved: () -> Unit) {
    val diff = remember(rating) { crossMathDifficultyForRating(rating) }
    val puzzle = remember(diff, seed) { CrossMathEngine.generate(diff, seed) }
    var fill by remember(seed) { mutableStateOf(puzzle.givens) }
    var selected by remember(seed) { mutableIntStateOf(puzzle.blankIndices.firstOrNull() ?: -1) }
    var input by remember(seed) { mutableStateOf("") }
    val conflicts = remember(fill) { CrossMathEngine.conflicts(puzzle, fill) }

    fun applyInput(newInput: String) {
        input = newInput
        if (selected >= 0) {
            val nextFill = fill.toMutableList().also { it[selected] = newInput.toIntOrNull() }
            fill = nextFill
            if (CrossMathEngine.isSolved(puzzle, nextFill)) onSolved()
        }
    }

    Column {
        Text(
            "Fill the blanks (${diff.name.lowercase()}) — every row & column equation must balance",
            color = MidnightArena.Muted, fontSize = 13.sp,
        )
        Spacer(Modifier.height(16.dp))
        puzzle.displayCells().chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { cell ->
                    Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                        when (cell) {
                            is CrossMathCell.Number -> {
                                val v = fill[cell.index]
                                Box(
                                    Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                                        .background(
                                            when {
                                                cell.index == selected -> MidnightArena.Lime.copy(alpha = 0.18f)
                                                cell.index in conflicts -> MidnightArena.Rose.copy(alpha = 0.18f)
                                                else -> MidnightArena.Card
                                            },
                                        )
                                        .border(
                                            1.dp,
                                            if (cell.isBlank) MidnightArena.Lime.copy(alpha = 0.5f) else MidnightArena.Border,
                                            RoundedCornerShape(14.dp),
                                        )
                                        .clickable { if (cell.isBlank) { selected = cell.index; input = v?.toString() ?: "" } },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        v?.toString() ?: "?", fontFamily = BarlowCondensed,
                                        fontWeight = FontWeight.Bold, fontSize = 26.sp,
                                        color = when {
                                            cell.index in conflicts -> MidnightArena.Rose
                                            cell.isBlank -> MidnightArena.Lime
                                            else -> MidnightArena.Text
                                        },
                                    )
                                }
                            }
                            is CrossMathCell.Operator -> Text(
                                cell.op.symbol, fontSize = 24.sp,
                                color = MidnightArena.Muted, fontWeight = FontWeight.Bold,
                            )
                            CrossMathCell.Equals -> Text(
                                "=", fontSize = 24.sp,
                                color = MidnightArena.Muted, fontWeight = FontWeight.Bold,
                            )
                            CrossMathCell.Empty -> {}
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (input.isEmpty()) "Tap a blank, type the number" else "Entering: $input",
            color = MidnightArena.Muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        NumericKeypad(
            onDigit = { d -> applyInput((input + d).take(4)) },
            onClear = { applyInput("") },
            onBackspace = { applyInput(input.dropLast(1)) },
            hapticsEnabled = settings.hapticsOn, keyHeight = 56.dp,
        )
    }
}

@Composable
private fun MazeBoard(rating: Int, seed: Long, onSolved: () -> Unit) {
    val diff = remember(rating) { mathMazeDifficultyForRating(rating) }
    val puzzle = remember(diff, seed) { MathMazeEngine.generate(diff, seed) }
    var path by remember(seed) { mutableStateOf(listOf(puzzle.start)) }
    val result = remember(path) { MathMazeEngine.evaluatePath(puzzle, path) }
    Column {
        Text(
            "Start at lime, reach gold = ${puzzle.targetValue} (left-to-right, no BODMAS)",
            color = MidnightArena.Muted, fontSize = 13.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Path value: ${result.value?.toString() ?: "…"} · ${path.size} tiles",
            color = MidnightArena.Lime, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (r in 0 until puzzle.size) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in 0 until puzzle.size) {
                        val i = r * puzzle.size + c
                        val tile = puzzle.tileAt(i)
                        val inPath = i in path
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                                .background(
                                    when {
                                        i == puzzle.start -> MidnightArena.Lime.copy(alpha = 0.25f)
                                        i == puzzle.goal -> MidnightArena.Gold.copy(alpha = 0.25f)
                                        inPath -> MidnightArena.Violet.copy(alpha = 0.30f)
                                        else -> MidnightArena.Card
                                    },
                                )
                                .border(
                                    1.dp,
                                    when {
                                        i == puzzle.start -> MidnightArena.Lime
                                        i == puzzle.goal -> MidnightArena.Gold
                                        inPath -> MidnightArena.Violet
                                        else -> MidnightArena.Border
                                    },
                                    RoundedCornerShape(12.dp),
                                )
                                .clickable {
                                    val last = path.last()
                                    val adjacent = abs(last / puzzle.size - r) + abs(last % puzzle.size - c) == 1
                                    when {
                                        i == last && path.size > 1 -> path = path.dropLast(1)
                                        adjacent && i !in path -> {
                                            val next = path + i
                                            path = next
                                            val res = MathMazeEngine.evaluatePath(puzzle, next)
                                            if (res.error == MazePathError.NONE) onSolved()
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                when (tile) {
                                    is MazeTile.Number -> "${tile.value}"
                                    is MazeTile.Operator -> tile.op.symbol
                                },
                                fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                                color = if (tile is MazeTile.Operator) MidnightArena.Cyan else MidnightArena.Text,
                            )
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
            Text(
                "Not ${puzzle.targetValue} yet — undo and try another route.",
                color = MidnightArena.Rose, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun MindSnapPlay(
    tier: Int, seed: Long, bot: BotProfile, paused: Boolean,
    onDone: (Int, Int, Int, Int) -> Unit,
) {
    val level = memoryLevelForTier(tier)
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var botScore by remember { mutableIntStateOf(0) }
    var perfects by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf("flash") }
    var seqStep by remember { mutableIntStateOf(-1) }
    var taps by remember { mutableStateOf<List<Int>>(emptyList()) }
    // Rounds 1-3: GRID recall; Rounds 4-5: SEQUENCE recall (order matters).
    val mode = if (round >= 3) MindSnapMode.SEQUENCE else MindSnapMode.GRID
    val current = remember(round) { MindSnapEngine.generate(level, seed, round, mode) }
    val n = current.config.gridSize

    LaunchedEffect(round, paused) {
        if (paused) return@LaunchedEffect
        if (phase != "flash") return@LaunchedEffect
        taps = emptyList()
        if (mode == MindSnapMode.GRID) {
            seqStep = -1
            delay(current.config.flashMs + 400)
        } else {
            val stepMs = (current.config.flashMs / current.litCells.size.coerceAtLeast(1)).coerceIn(320L, 650L)
            for (idx in current.litCells.indices) {
                seqStep = idx
                delay(stepMs)
            }
            seqStep = -1
            delay(200)
        }
        phase = "recall"
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "Round ${round + 1} of 5 · L$level · " + when {
                phase == "flash" && mode == MindSnapMode.SEQUENCE -> "Watch the sequence order"
                phase == "flash" -> "Memorise the lit tiles"
                mode == MindSnapMode.SEQUENCE -> "Tap tiles in exact flash order"
                else -> "Tap the lit tiles (tap again to undo)"
            },
            color = MidnightArena.Muted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        ScoreRaceBar(youScore = score, botScore = botScore, botName = bot.name)
        Spacer(Modifier.height(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(0.86f)) {
            for (r in 0 until n) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until n) {
                        val i = r * n + c
                        val lit = phase == "flash" && when (mode) {
                            MindSnapMode.GRID -> i in current.litSet
                            MindSnapMode.SEQUENCE -> seqStep in current.litCells.indices && current.litCells[seqStep] == i
                        }
                        val tapOrder = taps.indexOf(i)
                        val tapped = tapOrder >= 0
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                                .background(
                                    when {
                                        lit -> MidnightArena.Lime
                                        tapped -> MidnightArena.Violet
                                        else -> MidnightArena.Card
                                    },
                                )
                                .border(1.dp, MidnightArena.Border, RoundedCornerShape(14.dp))
                                .clickable(enabled = phase == "recall" && !paused) {
                                    if (tapped) {
                                        taps = taps.filterNot { it == i }
                                    } else if (taps.size < current.config.maxTaps) {
                                        taps = taps + i
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (tapped && mode == MindSnapMode.SEQUENCE) {
                                Text(
                                    "${tapOrder + 1}", fontFamily = BarlowCondensed,
                                    fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (phase == "recall") {
            PrimaryCta(
                "Lock in (${taps.size}/${current.config.litCount})",
                onClick = {
                    val res = MindSnapEngine.score(current, taps)
                    // Simulate bot per-tile recall using BotProfile.memoryRecall.
                    val botRng = Random(seed + round * 997L + 13L)
                    var botHits = 0
                    var botMisses = 0
                    repeat(current.config.litCount) {
                        if (botRng.nextDouble() < bot.memoryRecall) botHits++ else botMisses++
                    }
                    val perfectPts = MindSnapEngine.perfectPoints(level)
                    val botRes = if (botMisses == 0) perfectPts
                    else (perfectPts.toDouble() * (botHits - botMisses / 2.0) / current.config.litCount)
                        .toInt().coerceAtLeast(0)
                    val ns = score + res.points
                    val nb = botScore + botRes
                    val np = perfects + if (res.perfect) 1 else 0
                    if (round >= 4) onDone(ns, nb, np, 5)
                    else { score = ns; botScore = nb; perfects = np; phase = "flash"; round++ }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PinballPlay(
    tier: Int, seed: Long, bot: BotProfile, paused: Boolean,
    onDone: (Int, Int, Int, Int) -> Unit,
) {
    val level = memoryLevelForTier(tier)
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var botScore by remember { mutableIntStateOf(0) }
    var exact by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf("study") }
    val current = remember(round) { PinballEngine.generate(level, seed, round) }
    val cols = current.config.columns

    LaunchedEffect(round, paused) {
        if (paused || phase != "study") return@LaunchedEffect
        delay(current.config.studyMs)
        phase = "guess"
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "Round ${round + 1} of 3 · L$level · " +
                if (phase == "study") "Study the pegs — ball drops at column ${current.entryColumn + 1}"
                else "Where does the ball exit?",
            color = MidnightArena.Muted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        ScoreRaceBar(youScore = score, botScore = botScore, botName = bot.name)
        Spacer(Modifier.height(14.dp))
        if (phase == "study") {
            Row(Modifier.fillMaxWidth(0.9f)) {
                for (c in 0 until cols) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        if (c == current.entryColumn) "▼" else "·",
                        color = if (c == current.entryColumn) MidnightArena.Lime else MidnightArena.Faint,
                        fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth(0.9f)) {
                for (r in 0 until current.config.rows) {
                    Row(Modifier.fillMaxWidth()) {
                        for (c in 0 until cols) {
                            val peg = current.pegAt(r, c)
                            Box(Modifier.weight(1f).height(30.dp), contentAlignment = Alignment.Center) {
                                if (peg != null) Text(
                                    if (peg.direction > 0) "╲" else "╱",
                                    color = MidnightArena.Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                                )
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
                    Box(
                        Modifier.weight(1f).height(84.dp).clip(RoundedCornerShape(16.dp))
                            .background(MidnightArena.Card).border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                            .clickable(enabled = !paused) {
                                val pts = PinballEngine.pointsFor(current, c)
                                val roll = Random(seed + round * 31L + 7L).nextDouble()
                                val botPts = when {
                                    roll < bot.memoryRecall -> PinballEngine.BASE_POINTS
                                    roll < bot.memoryRecall + (1.0 - bot.memoryRecall) * 0.45 -> PinballEngine.OFF_BY_ONE_POINTS
                                    else -> 0
                                }
                                val ns = score + pts; val nb = botScore + botPts
                                val ne = exact + if (pts == PinballEngine.BASE_POINTS) 1 else 0
                                if (round >= 2) onDone(ns, nb, ne, 3)
                                else { score = ns; botScore = nb; exact = ne; phase = "study"; round++ }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${c + 1}", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                            fontSize = 30.sp, color = MidnightArena.Text,
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Exact exit = 120 · one slot off = 40", color = MidnightArena.Faint, fontSize = 13.sp)
        }
    }
}

@Composable
private fun AnzanPlay(
    tier: Int, seed: Long, bot: BotProfile, settings: PiSettings, paused: Boolean,
    onDone: (Int, Int, Int, Int) -> Unit,
) {
    val level = memoryLevelForTier(tier)
    val rounds = remember { AnzanEngine.generateSession(level, seed) }
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var botScore by remember { mutableIntStateOf(0) }
    var correct by remember { mutableIntStateOf(0) }
    var flashIndex by remember { mutableIntStateOf(-1) }
    var input by remember { mutableStateOf("") }
    val current = rounds[round.coerceAtMost(2)]

    LaunchedEffect(round, paused) {
        if (paused || flashIndex == -3) return@LaunchedEffect
        input = ""; flashIndex = -1
        delay(550)
        val gapMs = (current.config.intervalMs / 5).coerceIn(100L, 180L)
        for (i in current.numbers.indices) {
            flashIndex = i
            delay(current.config.intervalMs)
            flashIndex = -2
            delay(gapMs)
        }
        flashIndex = -3
    }

    fun submitSum() {
        val guessed = input.toIntOrNull() ?: return
        val isCorrect = guessed == current.sum
        val pts = AnzanEngine.pointsFor(current, isCorrect)
        val botCorrect = Random(seed + round * 53L).nextDouble() < bot.accuracy
        val botPts = AnzanEngine.pointsFor(current, botCorrect)
        val ns = score + pts
        val nb = botScore + botPts
        val nc = correct + if (isCorrect) 1 else 0
        if (round >= 2) {
            onDone(ns, nb, nc, 3)
        } else {
            score = ns; botScore = nb; correct = nc
            flashIndex = -1; input = ""; round++
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "Round ${round + 1} of 3 · L$level (${current.config.intervalMs}ms) · add the flashing numbers",
            color = MidnightArena.Muted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        ScoreRaceBar(youScore = score, botScore = botScore, botName = bot.name)
        Spacer(Modifier.height(20.dp))
        val flashedValue = if (flashIndex >= 0) current.numbers[flashIndex] else null
        Box(
            Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(32.dp))
                .background(MidnightArena.Card).border(1.dp, MidnightArena.Border, RoundedCornerShape(32.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                when {
                    flashedValue != null -> if (flashedValue < 0) "−${abs(flashedValue)}" else "$flashedValue"
                    flashIndex == -3 -> if (input.isEmpty()) "Total = ?" else input
                    else -> "·"
                },
                fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 80.sp,
                color = when {
                    flashedValue != null && flashedValue < 0 -> MidnightArena.Rose
                    flashedValue != null -> MidnightArena.Lime
                    else -> MidnightArena.Text
                },
            )
        }
        Spacer(Modifier.height(14.dp))
        if (flashIndex == -3) {
            PrimaryCta(
                text = "Submit total",
                onClick = { submitSum() },
                enabled = input.toIntOrNull() != null && !paused,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            NumericKeypad(
                onDigit = { d -> if (!paused) input = (input + d).take(6) },
                onClear = { if (!paused) input = "" },
                onBackspace = { if (!paused) input = input.dropLast(1) },
                enabled = !paused,
                hapticsEnabled = settings.hapticsOn, keyHeight = 56.dp,
            )
        }
    }
}

@Composable
private fun HexPlay(tier: Int, seed: Long, bot: BotProfile, paused: Boolean, onDone: (Boolean, Int) -> Unit) {
    val size = when { tier <= 3 -> 7; tier <= 6 -> 9; else -> 11 }
    var state by remember { mutableStateOf(HexEngine.newGame(size)) }
    var thinking by remember { mutableStateOf(false) }
    var moves by remember { mutableIntStateOf(0) }
    var swapNotice by remember { mutableStateOf(false) }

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

    LaunchedEffect(thinking, paused) {
        if (thinking && !paused) {
            delay(450)
            val move = HexEngine.chooseMove(state, bot, seed + moves * 131L)
            if (move is HexMove.Swap) swapNotice = true
            thinking = false
            moves++
            afterMove(HexEngine.applyMove(state, move))
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            "Connect top↔bottom (lime). ${bot.name} connects left↔right.",
            color = MidnightArena.Muted, textAlign = TextAlign.Center, fontSize = 13.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                state.winner == HexPlayer.FIRST -> "You connected!"
                state.winner == HexPlayer.SECOND -> "${bot.name} connected."
                thinking -> "${bot.name} is thinking…"
                swapNotice -> "${bot.name} invoked Swap! Your move."
                else -> "Your move"
            },
            color = if (swapNotice && state.winner == null) MidnightArena.Gold else MidnightArena.Lime,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(14.dp))
        // Compute responsive cell size so the full rhombus (including row stagger) always fits width.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 2.dp
            val totalCellsEquivalent = size + (size - 1) * 0.48f
            val available = maxWidth - gap * (size - 1)
            val cellSize = (available / totalCellsEquivalent).coerceIn(18.dp, 40.dp)
            val rowStep = cellSize * 0.48f
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                for (r in 0 until size) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        modifier = Modifier.padding(start = rowStep * r),
                    ) {
                        for (c in 0 until size) {
                            val i = r * size + c
                            val cell = state.cells[i]
                            Box(
                                Modifier.size(cellSize)
                                    .clip(CircleShape)
                                    .background(
                                        when (cell) {
                                            HexCell.FIRST -> MidnightArena.Lime
                                            HexCell.SECOND -> MidnightArena.Violet
                                            HexCell.EMPTY -> MidnightArena.Card
                                        },
                                    )
                                    .border(1.dp, MidnightArena.Border, CircleShape)
                                    .clickable(
                                        enabled = !paused && !thinking && state.winner == null &&
                                            cell == HexCell.EMPTY && state.toMove == HexPlayer.FIRST,
                                    ) {
                                        swapNotice = false
                                        moves++
                                        afterMove(HexEngine.applyMove(state, HexMove.Place(i)))
                                    },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Board ${size}×$size · swap rule on for ${bot.name}", color = MidnightArena.Faint, fontSize = 12.sp)
    }
}
