package com.imkks.pidangal.feature

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imkks.pidangal.data.PiSettings
import com.imkks.pidangal.data.SessionResults
import com.imkks.pidangal.design.*
import com.imkks.pidangal.domain.BoutDifficulty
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

/**
 * Arena Sudoku size + clue difficulty by content rating (row 10):
 * below 1400 the board is 4×4 (Easy under 1200, Medium 1200–1399)
 * instead of the old 6×6-from-day-one; 1400+ keeps the previous ladder.
 * Easy's content cap (1150) therefore always serves 4×4 Easy, Hard's
 * +200 lift can step the board up.
 */
internal fun sudokuShapeForRating(
    rating: Int,
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
): Pair<SudokuSize, SudokuDifficulty> =
    when {
        difficulty.contentRating(rating) < 1200 -> SudokuSize.FOUR to SudokuDifficulty.EASY
        difficulty.contentRating(rating) < 1400 -> SudokuSize.FOUR to SudokuDifficulty.MEDIUM
        difficulty.contentRating(rating) < 1600 -> SudokuSize.SIX to SudokuDifficulty.MEDIUM
        difficulty.contentRating(rating) < 1800 -> SudokuSize.SIX to SudokuDifficulty.HARD
        difficulty.contentRating(rating) < 2200 -> SudokuSize.NINE to SudokuDifficulty.EASY
        difficulty.contentRating(rating) < 2600 -> SudokuSize.NINE to SudokuDifficulty.MEDIUM
        difficulty.contentRating(rating) < 3000 -> SudokuSize.NINE to SudokuDifficulty.HARD
        else -> SudokuSize.NINE to SudokuDifficulty.EXPERT
    }

/**
 * Arena KenKen size (4×4 → 6×6) + cage difficulty by content rating.
 * Easy always lands on 4×4 EASY, whose multi-cell cages are
 * addition-only in the engine.
 */
internal fun kenKenShapeForRating(
    rating: Int,
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
): Pair<Int, KenKenDifficulty> = when {
    difficulty.contentRating(rating) < 1400 -> 4 to KenKenDifficulty.EASY
    difficulty.contentRating(rating) < 1700 -> 4 to KenKenDifficulty.MEDIUM
    difficulty.contentRating(rating) < 2000 -> 5 to KenKenDifficulty.MEDIUM
    difficulty.contentRating(rating) < 2400 -> 5 to KenKenDifficulty.HARD
    difficulty.contentRating(rating) < 2800 -> 6 to KenKenDifficulty.MEDIUM
    else -> 6 to KenKenDifficulty.HARD
}

internal fun crossMathDifficultyForRating(
    rating: Int,
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
): CrossMathDifficulty = when {
    difficulty.contentRating(rating) < 1500 -> CrossMathDifficulty.EASY
    difficulty.contentRating(rating) < 2200 -> CrossMathDifficulty.MEDIUM
    else -> CrossMathDifficulty.HARD
}

internal fun mathMazeDifficultyForRating(
    rating: Int,
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
): MathMazeDifficulty = when {
    // Easy variety: smaller 4×4 BEGINNER grid at any rating.
    difficulty == BoutDifficulty.EASY -> MathMazeDifficulty.BEGINNER
    difficulty.contentRating(rating) < 1500 -> MathMazeDifficulty.EASY
    difficulty.contentRating(rating) < 2200 -> MathMazeDifficulty.MEDIUM
    else -> MathMazeDifficulty.HARD
}

/**
 * Bot solve-time pace (ms) for timed puzzles, scaled by board size, bot
 * tier and bout difficulty (row 10): KenKen 4×4 base 140 s → 240 s and
 * Math Maze Easy base 105 s → 180 s so first-contact puzzles are
 * winnable; 4×4 Sudoku base 90 s. Higher-size bases are unchanged.
 * Easy relaxes the clock ×1.5, Hard tightens it ×0.85, on top of the
 * smaller/larger boards the shape functions serve. [rating] is the
 * player's difficulty rating; content rating is derived inside.
 */
internal fun botPaceMs(
    game: String,
    tier: Int,
    rating: Int,
    seed: Long,
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
): Long {
    val base = when (game) {
        "sudoku" -> when (sudokuShapeForRating(rating, difficulty).first) {
            SudokuSize.FOUR -> 90_000L
            SudokuSize.SIX -> 135_000L
            SudokuSize.NINE -> 420_000L
        }
        "kenken" -> when (kenKenShapeForRating(rating, difficulty).first) {
            4 -> 240_000L
            5 -> 240_000L
            else -> 360_000L
        }
        "crossmath" -> when (crossMathDifficultyForRating(rating, difficulty)) {
            CrossMathDifficulty.EASY -> 130_000L
            CrossMathDifficulty.MEDIUM -> 195_000L
            CrossMathDifficulty.HARD -> 260_000L
        }
        "math_maze" -> when (mathMazeDifficultyForRating(rating, difficulty)) {
            MathMazeDifficulty.BEGINNER -> 140_000L
            MathMazeDifficulty.EASY -> 180_000L
            MathMazeDifficulty.MEDIUM -> 150_000L
            MathMazeDifficulty.HARD -> 200_000L
        }
        else -> 180_000L
    }
    val scale = listOf(1.9, 1.55, 1.3, 1.1, 0.95, 0.82, 0.68, 0.55)[tier.coerceIn(1, 8) - 1]
    val difficultyScale = when (difficulty) {
        BoutDifficulty.EASY -> 1.5
        BoutDifficulty.STANDARD -> 1.0
        BoutDifficulty.HARD -> 0.85
    }
    val jitter = 0.85 + Random(seed).nextDouble() * 0.3
    return (base * scale * difficultyScale * jitter).toLong()
}

private fun basePoints(game: String) = when (game) {
    "sudoku" -> 400; "kenken", "crossmath" -> 300; "math_maze" -> 250; "hex" -> 300
    "mindsnap" -> 400; "pinball_recall" -> PinballEngine.DROPS * PinballEngine.BASE_POINTS
    "flash_anzan" -> 300; else -> 200
}

@Composable
internal fun PuzzleGameScreen(
    game: String, tier: Int, rating: Int, gamesPlayed: Int, settings: PiSettings,
    difficultyRating: Int = rating,
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    onFinish: (BoutOutcome) -> Unit,
) {
    // [tier] arrives already difficulty-adjusted from Root; [difficulty]
    // drives content rating, board size, pace and memory-game gentleness
    // here — do not re-adjust the tier.
    val bot = BotProfile.forTier(tier)
    val seed = remember { System.nanoTime() }
    val startedAt = remember { System.currentTimeMillis() }
    val sessionId = remember { UUID.randomUUID().toString() }
    val meta = GAME_META[game] ?: GameMeta(game, "", emptyList(), "")
    val timed = game in setOf("sudoku", "kenken", "crossmath", "math_maze")
    val paceMs = remember { botPaceMs(game, tier, difficultyRating, seed, difficulty) }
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
                seed = seed, startedAt = startedAt, rated = rated, difficulty = difficulty,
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
            GameMotif(gameId = game, modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(meta.name, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MidnightArena.Text)
                Text(
                    when {
                        timed -> "Beat ${bot.name}"
                        game == "flash_anzan" -> "Practice · L${memoryLevelForTier(tier)}"
                        else -> bot.name
                    },
                    color = MidnightArena.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                )
            }
            if (timed) {
                val remainSec = ((paceMs - elapsed).coerceAtLeast(0) + 999) / 1000
                TimerRing(
                    fraction = (1f - elapsed.toFloat() / paceMs).coerceIn(0f, 1f),
                    modifier = Modifier.size(64.dp)
                        .semantics { contentDescription = "$remainSec seconds to beat ${bot.name}" },
                    color = if (elapsed > paceMs * 0.8) MidnightArena.Rose else MidnightArena.Lime,
                    centerText = "${remainSec / 60}:${"%02d".format(remainSec % 60)}",
                )
            } else {
                RivalAvatar(
                    tier = tier, modifier = Modifier.size(44.dp),
                    mood = RivalMood.FIERCE,
                )
                Spacer(Modifier.width(8.dp))
                IconNumber(
                    GlyphKind.CLOCK,
                    "${elapsed / 60000}:${"%02d".format((elapsed / 1000) % 60)}",
                    tint = MidnightArena.Lime,
                )
            }
        }
        if (timed) {
            Spacer(Modifier.height(10.dp))
            RivalPaceTrack(
                fraction = (elapsed.toFloat() / paceMs).coerceIn(0f, 1f),
                rivalTier = tier, rivalName = bot.name,
                targetLabel = "${paceMs / 60000}:${"%02d".format((paceMs / 1000) % 60)}",
            )
        }
        Spacer(Modifier.height(14.dp))
        // Keep the board composable mounted while paused so state is never wiped; cover it with an opaque overlay.
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (game) {
                "sudoku" -> SudokuBoard(difficultyRating, seed, settings, difficulty) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "kenken" -> KenKenBoard(difficultyRating, seed, settings, difficulty) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "crossmath" -> CrossMathBoard(difficultyRating, seed, settings, difficulty) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "math_maze" -> MazeBoard(difficultyRating, seed, difficulty) { finish(true, timedScore(), basePoints(game), 1, 1) }
                "mindsnap" -> MindSnapPlay(tier, seed, bot, paused, difficulty) { s, b, c, a -> finish(s > b, s, b, c, a) }
                "pinball_recall" -> PinballPlay(tier, seed, bot, paused, difficulty) { s, b, c, a -> finish(s > b, s, b, c, a) }
                "flash_anzan" -> AnzanPlay(tier, seed, bot, settings, paused, difficulty) { s, b, c, a -> finish(s > b, s, b, c, a) }
                "hex" -> HexPlay(tier, seed, bot, paused, difficulty) { won, moves ->
                    val (score, botScore) = hexBoutScores(won, moves)
                    finish(won, score, botScore, if (won) 1 else 0, 1)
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
            text = { Text("Clock frozen. Board hidden.", color = MidnightArena.Muted) },
            confirmButton = { TextButton(onClick = { paused = false }) { Text("Resume", color = MidnightArena.Lime, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showQuit = true }) { Text("Quit", color = MidnightArena.Rose) } },
        )
    }
    if (showQuit) {
        AlertDialog(
            onDismissRequest = { showQuit = false }, containerColor = MidnightArena.Elevated,
            title = { Text("Quit?", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (game == "flash_anzan") "Practice — no rating change."
                    else if (elapsed >= 30_000) "Counts as rated loss."
                    else "No rating change.",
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
            dismissButton = { TextButton(onClick = { showQuit = false }) { Text("Keep going", color = MidnightArena.Lime) } },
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
        Box(
            Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button) { onErase() }
                .semantics { contentDescription = "Erase" },
            contentAlignment = Alignment.Center,
        ) {
            Text("⌫", color = MidnightArena.Rose, fontWeight = FontWeight.Bold, fontSize = 24.sp)
        }
    }
}

@Composable
private fun ArenaPuzzleLoading(label: String, gameId: String? = null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (gameId != null) {
                GameMotif(gameId = gameId, modifier = Modifier.size(88.dp))
                Spacer(Modifier.height(14.dp))
            }
            CircularProgressIndicator(color = MidnightArena.Lime)
            Spacer(Modifier.height(12.dp))
            Text(label, color = MidnightArena.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SudokuBoard(rating: Int, seed: Long, settings: PiSettings, boutDifficulty: BoutDifficulty, onSolved: () -> Unit) {
    val (size, difficulty) = remember(rating, boutDifficulty) { sudokuShapeForRating(rating, boutDifficulty) }
    val puzzle by produceState<SudokuPuzzle?>(null, size, difficulty, seed) {
        value = withContext(Dispatchers.Default) { SudokuEngine.generate(size, difficulty, seed) }
    }
    val active = puzzle
    if (active == null) {
        ArenaPuzzleLoading("${size.size}×${size.size}", gameId = "sudoku")
        return
    }
    var grid by remember(seed) { mutableStateOf(active.givens) }
    var selected by remember(seed) { mutableIntStateOf(active.givens.indexOfFirst { it == 0 }) }
    val conflicts = remember(grid) { SudokuEngine.conflicts(grid, size) }
    val n = size.size
    val diffLabel = difficulty.name.lowercase().replaceFirstChar { it.uppercase() }
    // Scrollable: 9×9 board + digit pad exceeds small-height screens.
    Column(Modifier.verticalScroll(rememberScrollState())) {
        IconNumber(
            GlyphKind.TARGET,
            if (conflicts.isNotEmpty()) "Repeat in a line/box" else "${n}×$n $diffLabel · 1–$n",
            tint = if (conflicts.isNotEmpty()) MidnightArena.Rose else MidnightArena.Muted,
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
private fun KenKenBoard(rating: Int, seed: Long, settings: PiSettings, boutDifficulty: BoutDifficulty, onSolved: () -> Unit) {
    val (n, difficulty) = remember(rating, boutDifficulty) { kenKenShapeForRating(rating, boutDifficulty) }
    val puzzle by produceState<KenKenPuzzle?>(null, n, difficulty, seed) {
        value = withContext(Dispatchers.Default) { KenKenEngine.generate(n, difficulty, seed) }
    }
    val active = puzzle
    if (active == null) {
        ArenaPuzzleLoading("${n}×$n", gameId = "kenken")
        return
    }
    var grid by remember(seed) { mutableStateOf(active.givens) }
    var selected by remember(seed) { mutableIntStateOf(active.givens.indexOfFirst { it == 0 }) }
    val conflicts = remember(grid) { KenKenEngine.conflicts(active, grid) }
    val cageColors = listOf(
        MidnightArena.Lime, MidnightArena.Cyan, MidnightArena.Violet,
        Color(0xFFF59E0B), MidnightArena.Rose, Color(0xFF2DD4BF),
    )
    val diffLabel = difficulty.name.lowercase().replaceFirstChar { it.uppercase() }
    // Scrollable: 6×6 board + digit pad exceeds small-height screens.
    Column(Modifier.verticalScroll(rememberScrollState())) {
        IconNumber(
            GlyphKind.TARGET,
            if (conflicts.isNotEmpty()) "Check the rose cells" else "${n}×$n $diffLabel · cages = target",
            tint = if (conflicts.isNotEmpty()) MidnightArena.Rose else MidnightArena.Muted,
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
private fun CrossMathBoard(rating: Int, seed: Long, settings: PiSettings, boutDifficulty: BoutDifficulty, onSolved: () -> Unit) {
    val diff = remember(rating, boutDifficulty) { crossMathDifficultyForRating(rating, boutDifficulty) }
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

    // Scrollable: square 5×5 board + keypad exceeds most phone heights.
    Column(Modifier.verticalScroll(rememberScrollState())) {
        IconNumber(GlyphKind.BALANCE, "Rows + columns balance", tint = MidnightArena.Muted)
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
            when {
                conflicts.isNotEmpty() -> "A line doesn't balance"
                input.isEmpty() -> "Tap a blank"
                else -> input
            },
            color = if (conflicts.isNotEmpty()) MidnightArena.Rose else MidnightArena.Muted,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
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

/**
 * Running left-to-right value of a maze [path] for display: when the path
 * ends on an operator tile the value so far (prefix ending on the last
 * number tile) still shows, instead of evaluatePath's null for the
 * even-length path. Null only when malformed / inexact division.
 */
internal fun mazeRunningValue(puzzle: MathMazePuzzle, path: List<Int>): Int? {
    val prefix = if (path.size % 2 == 0) path.dropLast(1) else path
    if (prefix.isEmpty()) return null
    return MathMazeEngine.evaluatePath(puzzle, prefix).value
}

@Composable
private fun MazeBoard(rating: Int, seed: Long, boutDifficulty: BoutDifficulty, onSolved: () -> Unit) {
    val diff = remember(rating, boutDifficulty) { mathMazeDifficultyForRating(rating, boutDifficulty) }
    val puzzle = remember(diff, seed) { MathMazeEngine.generate(diff, seed) }
    var path by remember(seed) { mutableStateOf(listOf(puzzle.start)) }
    val result = remember(path) { MathMazeEngine.evaluatePath(puzzle, path) }
    // Scrollable: 6×6 board + controls can exceed small-height screens.
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconNumber(GlyphKind.TARGET, "= ${puzzle.targetValue}", tint = MidnightArena.Gold, fontSize = 20.sp)
            Spacer(Modifier.weight(1f))
            IconNumber(
                GlyphKind.PATH,
                "${mazeRunningValue(puzzle, path)?.toString() ?: "…"} · ${path.size}",
                tint = MidnightArena.Lime, fontSize = 20.sp,
            )
        }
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
            SecondaryCta("Undo", onClick = { if (path.size > 1) path = path.dropLast(1) }, modifier = Modifier.weight(1f))
            SecondaryCta("Restart", onClick = { path = listOf(puzzle.start) }, modifier = Modifier.weight(1f))
        }
        if (result.error == MazePathError.INEXACT_DIVISION ||
            (path.last() == puzzle.goal && result.error != MazePathError.NONE)
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                if (result.error == MazePathError.INEXACT_DIVISION) {
                    "÷ must divide exactly — undo."
                } else {
                    "Not ${puzzle.targetValue} yet — undo."
                },
                color = MidnightArena.Rose, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun MindSnapPlay(
    tier: Int, seed: Long, bot: BotProfile, paused: Boolean,
    difficulty: BoutDifficulty,
    onDone: (Int, Int, Int, Int) -> Unit,
) {
    val level = memoryLevelForTier(tier)
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var botScore by remember { mutableIntStateOf(0) }
    var perfects by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf("flash") } // flash | recall | reveal
    var seqStep by remember { mutableIntStateOf(-1) }
    var taps by remember { mutableStateOf<List<Int>>(emptyList()) }
    var lastResult by remember { mutableStateOf<MindSnapResult?>(null) }
    // Rounds 1-3: GRID recall; Rounds 4-5: SEQUENCE recall (order matters).
    val mode = if (round >= 3) MindSnapMode.SEQUENCE else MindSnapMode.GRID
    val current = remember(round) { MindSnapEngine.generate(level, seed, round, mode, difficulty) }
    val n = current.config.gridSize
    val reveal = if (phase == "reveal") MindSnapEngine.revealCells(current, taps) else null

    LaunchedEffect(round, paused) {
        if (paused) return@LaunchedEffect
        if (phase != "flash") return@LaunchedEffect
        taps = emptyList()
        seqStep = -1
        // Lead-in: eyes move from the Lock-in button to the grid before
        // anything lights up, so the first tile is never missed.
        delay(450)
        if (mode == MindSnapMode.GRID) {
            seqStep = -2 // grid lit (seqStep unused in GRID)
            delay(current.config.flashMs)
            seqStep = -1
        } else {
            val stepMs = MindSnapEngine.sequenceStepMs(current.config) // row 17: 450ms floor
            for (idx in current.litCells.indices) {
                seqStep = idx
                delay(stepMs - 90)
                seqStep = -1 // brief blank so consecutive tiles read as steps
                delay(90)
            }
            delay(150)
        }
        if (phase == "flash") phase = "recall"
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "${round + 1}/5", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                fontSize = 30.sp, color = MidnightArena.Text,
            )
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    phase == "flash" -> "Watch!"
                    phase == "reveal" -> if (lastResult?.perfect == true) "Perfect!" else "Reveal"
                    mode == MindSnapMode.SEQUENCE -> "Tap in order!"
                    else -> "Tap tiles!"
                },
                color = MidnightArena.Lime, fontWeight = FontWeight.Bold, fontSize = 18.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        RivalScoreHud(
            playerScore = score, rivalScore = botScore, rivalTier = tier,
            rivalName = bot.name, animate = !LocalReducedMotion.current,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(0.86f)) {
            for (r in 0 until n) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until n) {
                        val i = r * n + c
                        val lit = phase == "flash" && when (mode) {
                            MindSnapMode.GRID -> seqStep == -2 && i in current.litSet
                            MindSnapMode.SEQUENCE -> seqStep in current.litCells.indices && current.litCells[seqStep] == i
                        }
                        val tapOrder = taps.indexOf(i)
                        val tapped = tapOrder >= 0
                        val isCorrect = reveal != null && i in reveal.correct
                        val isWrong = reveal != null && i in reveal.wrong
                        val isMissed = reveal != null && i in reveal.missed
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                                .background(
                                    when {
                                        lit -> MidnightArena.Lime
                                        isCorrect -> MidnightArena.Lime.copy(alpha = 0.55f)
                                        isWrong -> MidnightArena.Rose.copy(alpha = 0.55f)
                                        tapped -> MidnightArena.Violet
                                        else -> MidnightArena.Card
                                    },
                                )
                                .border(
                                    if (isMissed) 2.dp else 1.dp,
                                    if (isMissed) MidnightArena.Gold else MidnightArena.Border,
                                    RoundedCornerShape(14.dp),
                                )
                                .clickable(enabled = phase == "recall" && !paused, role = Role.Button) {
                                    if (tapped) {
                                        taps = taps.filterNot { it == i }
                                    } else if (taps.size < current.config.maxTaps) {
                                        taps = taps + i
                                    }
                                }
                                .semantics {
                                    contentDescription = "Tile row ${r + 1} column ${c + 1}" + when {
                                        lit -> ", lit"
                                        isCorrect -> ", correct"
                                        isWrong -> ", wrong"
                                        isMissed -> ", missed, was lit"
                                        tapped -> ", selected ${tapOrder + 1}"
                                        else -> ""
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                tapped && mode == MindSnapMode.SEQUENCE -> Text(
                                    "${tapOrder + 1}", fontFamily = BarlowCondensed,
                                    fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Color.White,
                                )
                                isMissed -> Text("·", fontSize = 28.sp, color = MidnightArena.Gold)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        when (phase) {
            "recall" -> PrimaryCta(
                "Lock in ${taps.size}/${current.config.litCount}",
                onClick = {
                    if (phase != "recall" || paused) return@PrimaryCta
                    val res = MindSnapEngine.score(current, taps)
                    // Simulate bot per-tile recall using BotProfile.memoryRecall.
                    val botRng = Random(seed + round * 997L + 13L)
                    var botHits = 0
                    var botMisses = 0
                    repeat(current.config.litCount) {
                        if (botRng.nextDouble() < bot.memoryRecall) botHits++ else botMisses++
                    }
                    // Row 17: bot misses cancel hits at the full rate.
                    val botRes = MindSnapEngine.botPoints(
                        level, current.config.litCount, botHits, botMisses,
                    )
                    score += res.points
                    botScore += botRes
                    if (res.perfect) perfects++
                    lastResult = res
                    phase = "reveal"
                },
                modifier = Modifier.fillMaxWidth(),
            )
            "reveal" -> {
                val res = lastResult
                Text(
                    if (res == null) "" else "+${res.points} · ${res.hits} right · ${res.misses} off",
                    color = if (res?.perfect == true) MidnightArena.Lime else MidnightArena.Text,
                    fontWeight = FontWeight.Bold, fontSize = 18.sp,
                    modifier = Modifier.semantics { contentDescription = "Round result, plus ${res?.points ?: 0} points" },
                )
                Spacer(Modifier.height(10.dp))
                PrimaryCta(
                    if (round >= 4) "Finish" else "Next",
                    onClick = {
                        if (phase != "reveal") return@PrimaryCta
                        if (round >= 4) onDone(score, botScore, perfects, 5)
                        else { phase = "flash"; round++ }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> Text(
                "${current.config.litCount} tiles",
                color = MidnightArena.Muted, fontWeight = FontWeight.Bold, fontSize = 16.sp,
            )
        }
    }
}

/**
 * Pinball Recall — Watch → Call → Reveal.
 *
 * Watch: a big glowing ball drops through real Canvas pegs with a trail,
 * bouncing per peg direction (2.5–4 s). Call: ball + trail hide, entry
 * marker stays, tap the exit column (pegs dimmed-visible on Easy,
 * hidden on Standard/Hard — see [PinballTrace.pegsVisibleInCall]).
 * Reveal: the ball flows again to the exit, pick vs actual marked,
 * points shown, explicit Next (never auto-advance). Reduced motion:
 * the full path is drawn statically and Call is an explicit tap.
 * Scoring / bot roll / difficulty math are exactly as before.
 */
@Composable
private fun PinballPlay(
    tier: Int, seed: Long, bot: BotProfile, paused: Boolean,
    difficulty: BoutDifficulty,
    onDone: (Int, Int, Int, Int) -> Unit,
) {
    val level = memoryLevelForTier(tier)
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var botScore by remember { mutableIntStateOf(0) }
    var exact by remember { mutableIntStateOf(0) }
    var phase by remember { mutableStateOf("watch") } // watch | call | reveal
    var guess by remember { mutableIntStateOf(-1) }
    var lastPoints by remember { mutableIntStateOf(0) }
    var progress by remember { mutableFloatStateOf(0f) }
    var revealTick by remember { mutableIntStateOf(0) }
    val reducedMotion = LocalReducedMotion.current
    val current = remember(round) { PinballEngine.generate(level, seed, round, difficulty) }

    LaunchedEffect(round, phase, revealTick, paused) {
        if (paused) return@LaunchedEffect
        when (phase) {
            "watch" -> {
                if (reducedMotion) {
                    progress = 1f // static full path; Call is explicit
                } else {
                    progress = 0f
                    animatePinballFlow(PinballTrace.durationMs(current.config.rows)) { progress = it }
                    delay(450) // hold on the exit so the landing registers
                    if (phase == "watch") phase = "call"
                }
            }
            "reveal" -> {
                if (reducedMotion) progress = 1f
                else {
                    progress = 0f
                    animatePinballFlow(PinballTrace.durationMs(current.config.rows)) { progress = it }
                }
            }
            else -> progress = 0f
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "${round + 1}/${PinballEngine.DROPS}", fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold, fontSize = 30.sp, color = MidnightArena.Text,
            )
            Spacer(Modifier.weight(1f))
            Text(
                when (phase) {
                    "watch" -> "Watch ↓${current.entryColumn + 1}"
                    "call" -> "Call exit"
                    else -> "Exit ${current.exitColumn + 1}"
                },
                color = MidnightArena.Lime, fontWeight = FontWeight.Bold, fontSize = 18.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        RivalScoreHud(
            playerScore = score, rivalScore = botScore, rivalTier = tier,
            rivalName = bot.name, animate = !reducedMotion,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        PinballBoard(
            round = current,
            ballProgress = if (phase == "call") null else progress,
            pegAlpha = when {
                phase != "call" -> 1f
                PinballTrace.pegsVisibleInCall(difficulty, practice = false) -> 0.35f
                else -> 0f
            },
            guessColumn = guess,
            showExit = phase == "reveal",
            boardDescription = when (phase) {
                "watch" -> "Watch the ball drop from column ${current.entryColumn + 1} through the pegs"
                "call" -> "Ball hidden. Entry column ${current.entryColumn + 1}. Tap an exit column."
                else -> "Ball exited column ${current.exitColumn + 1}. You picked ${guess + 1}."
            },
            onCall = if (phase == "call" && !paused) {
                { c ->
                    if (phase == "call") {
                        val pts = PinballEngine.pointsFor(current, c)
                        val roll = Random(seed + round * 31L + 7L).nextDouble()
                        // Row 15: exact = recall² (Easy recall³), off-by-one share 0.35.
                        val botPts = PinballEngine.botPointsForRoll(roll, bot.memoryRecall, difficulty)
                        score += pts
                        botScore += botPts
                        if (pts == PinballEngine.BASE_POINTS) exact++
                        guess = c
                        lastPoints = pts
                        progress = 0f
                        phase = "reveal"
                    }
                }
            } else null,
        )
        Spacer(Modifier.height(14.dp))
        when (phase) {
            "watch" -> SecondaryCta(
                if (reducedMotion) "Call exit →" else "Call now",
                onClick = { if (phase == "watch") phase = "call" },
                modifier = Modifier.fillMaxWidth(),
            )
            "call" -> IconNumber(GlyphKind.TARGET, "Tap exit · 120 exact · 40 near", tint = MidnightArena.Faint)
            else -> {
                Text(
                    when {
                        lastPoints == PinballEngine.BASE_POINTS -> "Exact! +$lastPoints"
                        lastPoints > 0 -> "Close +$lastPoints · Exit ${current.exitColumn + 1}"
                        else -> "Exit ${current.exitColumn + 1} · You ${guess + 1} · +0"
                    },
                    color = if (lastPoints > 0) MidnightArena.Lime else MidnightArena.Rose,
                    fontWeight = FontWeight.Bold, fontSize = 19.sp,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    SecondaryCta(
                        "Replay",
                        onClick = { if (phase == "reveal") revealTick++ },
                        modifier = Modifier.weight(1f),
                    )
                    PrimaryCta(
                        if (round >= PinballEngine.DROPS - 1) "Finish" else "Next",
                        onClick = {
                            if (phase != "reveal") return@PrimaryCta
                            if (round >= PinballEngine.DROPS - 1) {
                                onDone(score, botScore, exact, PinballEngine.DROPS)
                            } else {
                                guess = -1
                                progress = 0f
                                phase = "watch"
                                round++
                            }
                        },
                        enabled = progress >= 1f,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Frame-driven ball-flow animation; [set] receives progress 0..1. */
internal suspend fun animatePinballFlow(durationMs: Long, set: (Float) -> Unit) {
    val start = withFrameMillis { it }
    while (true) {
        val now = withFrameMillis { it }
        val fraction = ((now - start).toFloat() / durationMs).coerceIn(0f, 1f)
        set(fraction)
        if (fraction >= 1f) break
    }
}

/**
 * Canvas pinball board shared by arena + practice: entry marker, real
 * pegs (slanted bar + arrowhead per direction), glowing ball + trail,
 * and the numbered exit slots below. [ballProgress] null hides ball and
 * trail (Call beat). Exit slots are tappable only when [onCall] is set.
 */
@Composable
internal fun PinballBoard(
    round: PinballRound,
    ballProgress: Float?,
    pegAlpha: Float,
    guessColumn: Int = -1,
    showExit: Boolean = false,
    hintHalf: IntRange? = null,
    boardDescription: String,
    onCall: ((Int) -> Unit)? = null,
) {
    val cols = round.config.columns
    val rows = round.config.rows
    val rowHeight = when {
        rows <= 4 -> 44.dp
        rows <= 6 -> 38.dp
        rows <= 8 -> 34.dp
        else -> 30.dp
    }
    val entryHeight = 34.dp
    Column(Modifier.fillMaxWidth()) {
        Canvas(
            Modifier.fillMaxWidth().height(entryHeight + rowHeight * (rows + 1))
                .clip(RoundedCornerShape(20.dp))
                .background(MidnightArena.Card)
                .border(1.dp, MidnightArena.Border, RoundedCornerShape(20.dp))
                .semantics { contentDescription = boardDescription },
        ) {
            val colW = size.width / cols
            val rowH = rowHeight.toPx()
            val entryH = entryHeight.toPx()
            fun colX(c: Float) = (c + 0.5f) * colW
            fun rowY(r: Float) = entryH + (r + 0.5f) * rowH

            // Column guides; entry column lit.
            for (c in 0 until cols) {
                val isEntry = c == round.entryColumn
                drawLine(
                    if (isEntry) MidnightArena.Lime.copy(alpha = 0.20f)
                    else Color.White.copy(alpha = 0.05f),
                    Offset(colX(c.toFloat()), entryH * 0.7f),
                    Offset(colX(c.toFloat()), size.height - rowH * 0.25f),
                    strokeWidth = if (isEntry) 3f else 1.5f,
                    cap = StrokeCap.Round,
                )
            }
            // Entry marker: glowing chevron that stays through every beat.
            val entryX = colX(round.entryColumn.toFloat())
            drawCircle(MidnightArena.Lime.copy(alpha = 0.25f), colW * 0.34f, Offset(entryX, entryH * 0.45f))
            val chevron = Path().apply {
                moveTo(entryX - colW * 0.22f, entryH * 0.18f)
                lineTo(entryX + colW * 0.22f, entryH * 0.18f)
                lineTo(entryX, entryH * 0.72f)
                close()
            }
            drawPath(chevron, MidnightArena.Lime)

            // Pegs: slanted bar + centre dot + arrowhead at the low end.
            val ballSegment = if (ballProgress == null) -1
                else (ballProgress.coerceIn(0f, 1f) * (rows + 1)).toInt()
            for (peg in round.pegs) {
                if (pegAlpha <= 0.01f) break
                val ctr = Offset(colX(peg.col.toFloat()), rowY(peg.row.toFloat()))
                val hit = ballProgress != null &&
                    peg.col == round.pathColumns[peg.row] && ballSegment > peg.row
                val base = if (hit) MidnightArena.Lime else MidnightArena.Cyan
                if (hit) {
                    drawCircle(
                        MidnightArena.Lime.copy(alpha = 0.22f * pegAlpha),
                        colW * 0.36f, ctr,
                    )
                }
                val len = colW * 0.62f
                val slope = peg.direction * rowH * 0.34f
                val lowEnd = ctr + Offset(peg.direction * len / 2f, slope / 2f)
                drawLine(
                    base.copy(alpha = pegAlpha),
                    ctr + Offset(-peg.direction * len / 2f, -slope / 2f),
                    lowEnd,
                    strokeWidth = rowH * 0.20f,
                    cap = StrokeCap.Round,
                )
                // Arrowhead: ball leaves toward the low end.
                drawLine(
                    base.copy(alpha = pegAlpha), lowEnd,
                    lowEnd + Offset(-peg.direction * colW * 0.16f, -rowH * 0.04f),
                    strokeWidth = rowH * 0.13f, cap = StrokeCap.Round,
                )
                drawLine(
                    base.copy(alpha = pegAlpha), lowEnd,
                    lowEnd + Offset(-peg.direction * colW * 0.03f, -rowH * 0.20f),
                    strokeWidth = rowH * 0.13f, cap = StrokeCap.Round,
                )
                drawCircle(Color.White.copy(alpha = 0.85f * pegAlpha), rowH * 0.09f, ctr)
            }

            // Trail + big glowing ball.
            if (ballProgress != null) {
                val trail = PinballTrace.trailPoints(round, ballProgress)
                    .map { (r, c) -> Offset(colX(c), rowY(r)) }
                for (i in 1 until trail.size) {
                    val fade = i.toFloat() / trail.size.coerceAtLeast(1)
                    drawLine(
                        MidnightArena.Cyan.copy(alpha = 0.25f + 0.65f * fade),
                        trail[i - 1], trail[i],
                        strokeWidth = colW * 0.11f, cap = StrokeCap.Round,
                    )
                }
                val (ballRow, ballCol) = PinballTrace.ballPosition(round, ballProgress)
                val ball = Offset(colX(ballCol), rowY(ballRow))
                drawCircle(MidnightArena.Cyan.copy(alpha = 0.32f), colW * 0.38f, ball)
                drawCircle(Color.White, colW * 0.21f, ball)
                drawCircle(
                    MidnightArena.Cyan, colW * 0.21f, ball,
                    style = Stroke(width = colW * 0.06f),
                )
                drawCircle(
                    MidnightArena.Cyan.copy(alpha = 0.55f), colW * 0.07f,
                    ball + Offset(-colW * 0.07f, -colW * 0.07f),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            for (c in 0 until cols) {
                val isExit = showExit && c == round.exitColumn
                val isGuess = c == guessColumn
                val wrongGuess = showExit && isGuess && c != round.exitColumn
                val inHintHalf = hintHalf != null && c in hintHalf
                Box(
                    Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(14.dp))
                        .background(
                            when {
                                isExit -> MidnightArena.Lime.copy(alpha = 0.35f)
                                wrongGuess -> MidnightArena.Rose.copy(alpha = 0.30f)
                                inHintHalf -> MidnightArena.Gold.copy(alpha = 0.18f)
                                else -> MidnightArena.Card
                            },
                        )
                        .border(
                            if (isExit || wrongGuess || inHintHalf) 2.dp else 1.dp,
                            when {
                                isExit -> MidnightArena.Lime
                                wrongGuess -> MidnightArena.Rose
                                inHintHalf -> MidnightArena.Gold
                                else -> MidnightArena.Border
                            },
                            RoundedCornerShape(14.dp),
                        )
                        .clickable(enabled = onCall != null, role = Role.Button) { onCall?.invoke(c) }
                        .semantics {
                            contentDescription = "Exit column ${c + 1}" + when {
                                isExit && isGuess -> ", your pick, correct"
                                isExit -> ", actual exit"
                                wrongGuess -> ", your pick, wrong"
                                inHintHalf -> ", hinted half"
                                else -> ""
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            when {
                                isExit -> "✓"
                                wrongGuess -> "✕"
                                else -> " "
                            },
                            fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            color = if (isExit) MidnightArena.Lime else MidnightArena.Rose,
                        )
                        Text(
                            "${c + 1}", fontFamily = BarlowCondensed,
                            fontWeight = FontWeight.Bold, fontSize = 24.sp,
                            color = if (isExit) MidnightArena.Lime else MidnightArena.Text,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnzanPlay(
    tier: Int, seed: Long, bot: BotProfile, settings: PiSettings, paused: Boolean,
    difficulty: BoutDifficulty,
    onDone: (Int, Int, Int, Int) -> Unit,
) {
    val level = memoryLevelForTier(tier)
    val rounds = remember { AnzanEngine.generateSession(level, seed, difficulty) }
    var round by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var botScore by remember { mutableIntStateOf(0) }
    var correct by remember { mutableIntStateOf(0) }
    var flashIndex by remember { mutableIntStateOf(-1) }
    var input by remember { mutableStateOf("") }
    // Reveal beat after submit (bug hunt: rounds used to advance instantly
    // with no correct/total feedback). Non-null = showing reveal, Next only.
    var reveal by remember { mutableStateOf<Triple<Boolean, Int, Int>?>(null) }
    val current = rounds[round.coerceAtMost(2)]
    val reducedMotion = LocalReducedMotion.current
    val pausedState = rememberUpdatedState(paused)

    LaunchedEffect(round) {
        input = ""; flashIndex = -1; reveal = null
        // Pause freezes the flash in place instead of restarting it on
        // resume (restart was a free replay of numbers already seen).
        suspend fun waitWhilePaused() { while (pausedState.value) delay(80) }
        waitWhilePaused()
        delay(550)
        // Reduced motion: slower flashes, same memory task.
        val intervalMs = if (reducedMotion) current.config.intervalMs * 3 / 2
            else current.config.intervalMs
        val gapMs = (intervalMs / 5).coerceIn(100L, 220L)
        for (i in current.numbers.indices) {
            waitWhilePaused()
            flashIndex = i
            delay(intervalMs)
            flashIndex = -2
            delay(gapMs)
        }
        flashIndex = -3
    }

    fun submitSum() {
        if (reveal != null) return // double-tap guard
        val guessed = input.toIntOrNull() ?: return
        val isCorrect = guessed == current.sum
        val pts = AnzanEngine.pointsFor(current, isCorrect)
        // Row 16: bot round prob = accuracy − 0.35 (floor 0.05).
        val botCorrect = Random(seed + round * 53L).nextDouble() <
            AnzanEngine.botRoundProbability(bot.accuracy)
        val botPts = AnzanEngine.pointsFor(current, botCorrect)
        score += pts; botScore += botPts
        if (isCorrect) correct++
        reveal = Triple(isCorrect, pts, botPts)
    }

    fun nextRound() {
        if (round >= 2) onDone(score, botScore, correct, 3)
        else { flashIndex = -1; input = ""; round++ }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "${round + 1}/3", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                fontSize = 30.sp, color = MidnightArena.Text,
            )
            Spacer(Modifier.weight(1f))
            IconNumber(GlyphKind.BOLT, "${current.config.intervalMs}ms", tint = MidnightArena.Cyan)
        }
        Spacer(Modifier.height(8.dp))
        RivalScoreHud(
            playerScore = score, rivalScore = botScore, rivalTier = tier,
            rivalName = bot.name, animate = !LocalReducedMotion.current,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
        val flashedValue = if (flashIndex >= 0) current.numbers[flashIndex] else null
        Box(
            Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(32.dp))
                .background(MidnightArena.Card).border(1.dp, MidnightArena.Border, RoundedCornerShape(32.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                when {
                    reveal != null -> "${current.sum}"
                    flashedValue != null -> if (flashedValue < 0) "−${abs(flashedValue)}" else "$flashedValue"
                    flashIndex == -3 -> if (input.isEmpty()) "Total = ?" else input
                    else -> "·"
                },
                fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 80.sp,
                color = when {
                    reveal != null && reveal!!.first -> MidnightArena.Lime
                    reveal != null -> MidnightArena.Rose
                    flashedValue != null && flashedValue < 0 -> MidnightArena.Rose
                    flashedValue != null -> MidnightArena.Lime
                    else -> MidnightArena.Text
                },
            )
        }
        Spacer(Modifier.height(14.dp))
        if (reveal != null) {
            val (isCorrect, pts, botPts) = reveal!!
            Text(
                current.numbers.joinToString(" + ") { if (it < 0) "−${abs(it)}" else "$it" } +
                    " = ${current.sum}",
                color = MidnightArena.Muted, fontWeight = FontWeight.Bold, fontSize = 18.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (isCorrect) "✓ +$pts" else "✗ You said $input · +$pts",
                color = if (isCorrect) MidnightArena.Lime else MidnightArena.Rose,
                fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 30.sp,
            )
            Text(
                "${bot.name} +$botPts",
                color = MidnightArena.Muted, fontWeight = FontWeight.Bold, fontSize = 16.sp,
            )
            Spacer(Modifier.height(14.dp))
            PrimaryCta(
                text = if (round >= 2) "Finish" else "Next",
                onClick = { nextRound() },
                enabled = !paused,
                modifier = Modifier.fillMaxWidth(),
            )
        } else if (flashIndex == -3) {
            PrimaryCta(
                text = "Submit",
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

/**
 * Hex bout scores (player to bot). The move-count term is capped below
 * the 300 win base: on an 11×11 board a long game passes 75 moves, where
 * uncapped `moves * 4` would tie or outscore the winner and the shared
 * finish() score comparison would record a win as draw/loss (and a loss
 * as a draw).
 */
internal fun hexBoutScores(won: Boolean, moves: Int): Pair<Int, Int> =
    if (won) {
        (300 + maxOf(0, 200 - moves * 4)) to (moves * 4).coerceAtMost(299)
    } else {
        (moves * 4).coerceAtMost(299) to 300
    }

@Composable
private fun HexPlay(tier: Int, seed: Long, bot: BotProfile, paused: Boolean, difficulty: BoutDifficulty, onDone: (Boolean, Int) -> Unit) {
    val size = HexEngine.boardSizeForTier(tier, difficulty) // row 10: tier 1 / Easy ≤3 → 5×5
    var state by remember { mutableStateOf(HexEngine.newGame(size)) }
    var thinking by remember { mutableStateOf(false) }
    var moves by remember { mutableIntStateOf(0) }
    var swapNotice by remember { mutableStateOf(false) }

    fun afterMove(next: HexState, totalMoves: Int) {
        state = next
        when (next.winner) {
            HexPlayer.FIRST -> onDone(true, totalMoves)
            HexPlayer.SECOND -> onDone(false, totalMoves)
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
            val totalMoves = moves + 1
            moves = totalMoves
            afterMove(HexEngine.applyMove(state, move), totalMoves)
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            IconNumber(GlyphKind.TARGET, "Top → bottom", tint = MidnightArena.Lime)
            Spacer(Modifier.width(18.dp))
            RivalAvatar(tier = tier, modifier = Modifier.size(32.dp), mood = RivalMood.FIERCE)
            Spacer(Modifier.width(6.dp))
            Text("Left → right", color = MidnightArena.Muted, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                state.winner == HexPlayer.FIRST -> "You connected!"
                state.winner == HexPlayer.SECOND -> "${bot.name} connected"
                thinking -> "${bot.name} thinking…"
                swapNotice -> "Swap! Your move"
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
            // Floor below 18dp: an 18dp floor overflows narrow screens
            // at 11×11 and clips the right-hand cells.
            val cellSize = (available / totalCellsEquivalent).coerceIn(12.dp, 40.dp)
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
                                        val totalMoves = moves + 1
                                        moves = totalMoves
                                        afterMove(HexEngine.applyMove(state, HexMove.Place(i)), totalMoves)
                                    },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        IconNumber(GlyphKind.BALANCE, "${size}×$size · Swap on", tint = MidnightArena.Faint)
    }
}

/**
 * Rival pace marker: the rival face travels the track as their target
 * solve time runs down; TARGET flag = the time to beat. Fraction is
 * elapsed / rival pace — real data, player progress is the board itself.
 */
@Composable
private fun RivalPaceTrack(fraction: Float, rivalTier: Int, rivalName: String, targetLabel: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .semantics { contentDescription = "$rivalName pace ${(fraction * 100).toInt()} percent" },
    ) {
        BoxWithConstraints(Modifier.weight(1f).height(40.dp)) {
            val travel = (maxWidth - 40.dp).coerceAtLeast(0.dp)
            Box(
                Modifier.fillMaxWidth().height(7.dp).align(Alignment.Center)
                    .clip(RoundedCornerShape(4.dp)).background(MidnightArena.Elevated),
            ) {
                Box(
                    Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp)).background(MidnightArena.Violet),
                )
            }
            RivalAvatar(
                tier = rivalTier,
                modifier = Modifier.size(40.dp).align(Alignment.CenterStart)
                    .offset(x = travel * fraction.coerceIn(0f, 1f)),
                mood = if (fraction > 0.8f) RivalMood.HAPPY else RivalMood.FIERCE,
            )
        }
        Spacer(Modifier.width(8.dp))
        IconNumber(GlyphKind.TARGET, targetLabel, tint = MidnightArena.Gold)
    }
}
