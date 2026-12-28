package com.imkks.pidangal.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imkks.pidangal.design.BarlowCondensed
import com.imkks.pidangal.design.GlyphKind
import com.imkks.pidangal.design.LocalReducedMotion
import com.imkks.pidangal.design.MidnightArena
import com.imkks.pidangal.design.PrimaryCta
import com.imkks.pidangal.design.SecondaryCta
import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.puzzle.CageState
import com.imkks.pidangal.games.puzzle.CrossMathCell
import com.imkks.pidangal.games.puzzle.CrossMathDifficulty
import com.imkks.pidangal.games.puzzle.CrossMathEngine
import com.imkks.pidangal.games.puzzle.CrossMathPuzzle
import com.imkks.pidangal.games.puzzle.HexCell
import com.imkks.pidangal.games.puzzle.HexEngine
import com.imkks.pidangal.games.puzzle.HexMove
import com.imkks.pidangal.games.puzzle.HexPlayer
import com.imkks.pidangal.games.puzzle.HexState
import com.imkks.pidangal.games.puzzle.KenKenEngine
import com.imkks.pidangal.games.puzzle.KenKenOp
import com.imkks.pidangal.games.puzzle.KenKenPuzzle
import com.imkks.pidangal.games.puzzle.MathMazeDifficulty
import com.imkks.pidangal.games.puzzle.MathMazeEngine
import com.imkks.pidangal.games.puzzle.MathMazePuzzle
import com.imkks.pidangal.games.puzzle.MazePathError
import com.imkks.pidangal.games.puzzle.MazeTile
import com.imkks.pidangal.games.puzzle.MindSnapEngine
import com.imkks.pidangal.games.puzzle.MindSnapMode
import com.imkks.pidangal.games.puzzle.MindSnapRound
import com.imkks.pidangal.games.puzzle.PinballEngine
import com.imkks.pidangal.games.puzzle.PinballRound
import com.imkks.pidangal.games.puzzle.PinballTrace
import com.imkks.pidangal.games.puzzle.SudokuDifficulty
import com.imkks.pidangal.games.puzzle.SudokuEngine
import com.imkks.pidangal.games.puzzle.SudokuPuzzle
import com.imkks.pidangal.games.puzzle.SudokuSize
import com.imkks.pidangal.games.seedhi.Cell
import com.imkks.pidangal.games.seedhi.FlipMatchGame
import com.imkks.pidangal.games.seedhi.FlipOutcome
import com.imkks.pidangal.games.seedhi.QueensGenerator
import com.imkks.pidangal.games.seedhi.QueensPuzzle
import com.imkks.pidangal.games.seedhi.TangoCell
import com.imkks.pidangal.games.seedhi.TangoGenerator
import com.imkks.pidangal.games.seedhi.TangoProblem
import com.imkks.pidangal.games.seedhi.TangoPuzzle
import com.imkks.pidangal.games.seedhi.ZipGenerator
import com.imkks.pidangal.games.seedhi.ZipProblem
import com.imkks.pidangal.games.seedhi.ZipPuzzle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Solo practice for the puzzle / memory / Hex arena games and the five
 * Seedhi puzzle types (lane 3).
 *
 * Practice contract, honoured by every board below:
 * - Alone, untimed, exit any time (the shell owns exit), endless Next.
 * - Free unlimited hints and a free Show-solution on every puzzle.
 * - NOTHING is written anywhere persistent: no rating, Pies, streak,
 *   quest, ladder progress or hint cost. The only record is the
 *   in-memory [PracticeSession] handed to the shell.
 * - No win/loss verdict. Feedback says what happened on the board
 *   ("Balanced!", "Exit 4", "Lime connected"), never that you lost.
 *
 * Session record rule (per puzzle, exactly once — see [PracticeAttempt]):
 * solving records `true`; showing the solution and then completing (or
 * moving on) records `false` once. Hints and replays are free and never
 * spoil the record. Wrong entries inside a grid never record — only
 * solve / give-up-via-solution does. Next before solving (and before
 * showing the solution) records nothing. The two recall games record on
 * submit: MindSnap perfect = true, anything else = false; Pinball exact
 * exit = true, off-by-one or worse = false. Hex records when a
 * connection is made (see [PracticeHexBoard]).
 *
 * Difficulty only shapes the board: Easy = smallest board / most
 * givens, Hard = largest / sparsest. Engines and generators are the
 * arena/Seedhi ones, reused as-is; board rendering follows the existing
 * Puzzle.kt / Seedhi.kt patterns (those boards are private and wired to
 * rival/ladder state, so practice re-renders rather than reuses them).
 */

// ---------------------------------------------------------------------------
// Screens (contract entry points)
// ---------------------------------------------------------------------------

@Composable
fun PracticePuzzleScreen(
    game: String,
    difficulty: BoutDifficulty,
    onDifficultyChange: (BoutDifficulty) -> Unit,
    onExit: () -> Unit,
    onFight: (String) -> Unit,
) {
    val session = remember(game) { PracticeSession() }
    var nonce by remember(game) { mutableIntStateOf(0) }
    val baseSeed = remember(game) { System.nanoTime() }
    PracticeShell(
        title = practiceTitle(game),
        gameId = game,
        difficulty = difficulty,
        onDifficultyChange = onDifficultyChange,
        session = session,
        onExit = onExit,
        onFight = onFight,
    ) {
        key(game, difficulty, nonce) {
            val seed = baseSeed + nonce * 1_000_003L
            val onNext: () -> Unit = { nonce++ }
            when (game) {
                "crossmath" -> PracticeCrossMathBoard(difficulty, seed, session, onNext)
                "kenken" -> PracticeKenKenBoard(difficulty, seed, session, onNext)
                "math_maze" -> PracticeMazeBoard(difficulty, seed, session, onNext)
                "sudoku" -> PracticeSudokuBoard(difficulty, seed, session, onNext, mini = false)
                "mindsnap" -> PracticeMindSnapBoard(difficulty, seed, nonce, session, onNext)
                "pinball_recall" -> PracticePinballBoard(difficulty, seed, nonce, session, onNext)
                "hex" -> PracticeHexBoard(difficulty, seed, session, onNext)
                else -> PracticeFeedback(correct = null, message = "Pick a game")
            }
        }
    }
}

@Composable
fun PracticeSeedhiScreen(
    type: String,
    difficulty: BoutDifficulty,
    onDifficultyChange: (BoutDifficulty) -> Unit,
    onExit: () -> Unit,
) {
    val session = remember(type) { PracticeSession() }
    var nonce by remember(type) { mutableIntStateOf(0) }
    val baseSeed = remember(type) { System.nanoTime() }
    PracticeShell(
        title = practiceSeedhiTitle(type),
        // Seedhi types have no motif of their own; same mapping Seedhi.kt uses.
        gameId = practiceSeedhiMotifId(type),
        difficulty = difficulty,
        onDifficultyChange = onDifficultyChange,
        session = session,
        onExit = onExit,
        onFight = null,
    ) {
        key(type, difficulty, nonce) {
            val seed = baseSeed + nonce * 999_983L
            val onNext: () -> Unit = { nonce++ }
            when (type) {
                "queens" -> PracticeQueensBoard(difficulty, seed, session, onNext)
                "tango" -> PracticeTangoBoard(difficulty, seed, session, onNext)
                "zip" -> PracticeZipBoard(difficulty, seed, session, onNext)
                "sudoku_mini" -> PracticeSudokuBoard(difficulty, seed, session, onNext, mini = true)
                "flip_match" -> PracticeFlipBoard(difficulty, seed, session, onNext)
                else -> PracticeFeedback(correct = null, message = "Pick a puzzle")
            }
        }
    }
}

private fun practiceSeedhiTitle(type: String): String = when (type) {
    "queens" -> "Queens"
    "tango" -> "Tango"
    "zip" -> "Zip"
    "sudoku_mini" -> "Sudoku Mini"
    "flip_match" -> "Flip Match"
    else -> practiceTitle(type)
}

private fun practiceSeedhiMotifId(type: String): String = when (type) {
    "queens" -> "hex"
    "tango" -> "mindsnap"
    "zip" -> "math_maze"
    "sudoku_mini" -> "sudoku"
    "flip_match" -> "pinball_recall"
    else -> type
}

// ---------------------------------------------------------------------------
// Shared bits
// ---------------------------------------------------------------------------

@Composable
private fun PracticeLoading(label: String) {
    Box(Modifier.fillMaxWidth().height(280.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = MidnightArena.Lime)
            Spacer(Modifier.height(12.dp))
            Text(label, color = MidnightArena.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Compact digit pad (Puzzle.kt's is private and arena-sized). */
@Composable
private fun PracticeDigitPad(maxDigit: Int, onDigit: (Int) -> Unit, onErase: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (1..maxDigit).chunked(5).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { d ->
                    Box(
                        Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(16.dp))
                            .background(MidnightArena.Card)
                            .border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                            .clickable(role = Role.Button) { onDigit(d) }
                            .semantics { contentDescription = "$d" },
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
            Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button) { onErase() }
                .semantics { contentDescription = "Erase" },
            contentAlignment = Alignment.Center,
        ) {
            Text("⌫", color = MidnightArena.Rose, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        }
    }
}

/** Small toggle chip pair (Hex solo/AI). */
@Composable
private fun PracticeToggleRow(
    left: String,
    right: String,
    rightSelected: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        listOf(false to left, true to right).forEach { (value, label) ->
            val selected = value == rightSelected
            Box(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(percent = 50))
                    .background(if (selected) MidnightArena.Lime else MidnightArena.Card)
                    .border(
                        1.dp,
                        if (selected) MidnightArena.Lime else MidnightArena.Border,
                        RoundedCornerShape(percent = 50),
                    )
                    .clickable(role = Role.Button) { onSelect(value) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    color = if (selected) MidnightArena.OnPrimary else MidnightArena.Text,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// CrossMath — fill blanks, every row + column balances
// ---------------------------------------------------------------------------

@Composable
private fun PracticeCrossMathBoard(
    difficulty: BoutDifficulty,
    seed: Long,
    session: PracticeSession,
    onNext: () -> Unit,
) {
    val engineDifficulty = when (difficulty) {
        BoutDifficulty.EASY -> CrossMathDifficulty.EASY
        BoutDifficulty.STANDARD -> CrossMathDifficulty.MEDIUM
        BoutDifficulty.HARD -> CrossMathDifficulty.HARD
    }
    val puzzle = remember(engineDifficulty, seed) { CrossMathEngine.generate(engineDifficulty, seed) }
    var fill by remember(seed) { mutableStateOf(puzzle.givens) }
    var selected by remember(seed) { mutableIntStateOf(puzzle.blankIndices.firstOrNull() ?: -1) }
    var input by remember(seed) { mutableStateOf("") }
    var finished by remember(seed) { mutableStateOf(false) }
    var solutionShown by remember(seed) { mutableStateOf(false) }
    val attempt = remember(seed) { PracticeAttempt() }
    val conflicts = remember(fill) { CrossMathEngine.conflicts(puzzle, fill) }
    val lines = remember(fill) { practiceCrossMathLineStatus(puzzle, fill) }

    fun applyFill(next: List<Int?>) {
        fill = next
        if (!finished && CrossMathEngine.isSolved(puzzle, next)) {
            finished = true
            attempt.complete()?.let { session.record(it) }
        }
    }

    Column {
        IconNumber(GlyphKind.BALANCE, "Rows + columns balance", tint = MidnightArena.Muted)
        Spacer(Modifier.height(12.dp))
        puzzle.displayCells().chunked(5).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { cell ->
                    Box(Modifier.weight(1f).height(56.dp), contentAlignment = Alignment.Center) {
                        when (cell) {
                            is CrossMathCell.Number -> {
                                val v = fill[cell.index]
                                Box(
                                    Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                                        .background(
                                            when {
                                                cell.index == selected && !finished ->
                                                    MidnightArena.Lime.copy(alpha = 0.18f)
                                                cell.index in conflicts ->
                                                    MidnightArena.Rose.copy(alpha = 0.18f)
                                                finished -> MidnightArena.Lime.copy(alpha = 0.10f)
                                                else -> MidnightArena.Card
                                            },
                                        )
                                        .border(
                                            1.dp,
                                            if (cell.isBlank) MidnightArena.Lime.copy(alpha = 0.5f)
                                            else MidnightArena.Border,
                                            RoundedCornerShape(14.dp),
                                        )
                                        .clickable(enabled = cell.isBlank && !finished) {
                                            selected = cell.index
                                            input = v?.toString() ?: ""
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        v?.toString() ?: "?",
                                        fontFamily = BarlowCondensed,
                                        fontWeight = FontWeight.Bold, fontSize = 24.sp,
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
        // Per-line balance: ✓ balances, ✗ complete but wrong, · still open.
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            lines.forEachIndexed { i, status ->
                val label = (if (i < 3) "R${i + 1}" else "C${i - 2}") + when (status) {
                    true -> " ✓"
                    false -> " ✗"
                    null -> " ·"
                }
                Box(
                    Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(10.dp))
                        .background(
                            when (status) {
                                true -> MidnightArena.Lime.copy(alpha = 0.16f)
                                false -> MidnightArena.Rose.copy(alpha = 0.16f)
                                null -> MidnightArena.Card
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        color = when (status) {
                            true -> MidnightArena.Lime
                            false -> MidnightArena.Rose
                            null -> MidnightArena.Muted
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        PracticeFeedback(
            correct = when {
                finished && !solutionShown -> true
                finished -> false
                conflicts.isNotEmpty() -> false
                else -> null
            },
            message = when {
                finished && !solutionShown -> "Balanced! ✓"
                finished -> "Solution shown"
                conflicts.isNotEmpty() -> "A line doesn't balance"
                input.isEmpty() -> "Tap a blank"
                else -> input
            },
        )
        Spacer(Modifier.height(8.dp))
        // Compact keypad: digits, clear, backspace (answers can be 3 digits).
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(listOf(1, 2, 3, 4, 5), listOf(6, 7, 8, 9, 0)).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { d ->
                        Box(
                            Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(16.dp))
                                .background(MidnightArena.Card)
                                .border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                                .clickable(enabled = !finished && selected >= 0) {
                                    val nextInput = (input + d).take(4)
                                    input = nextInput
                                    applyFill(
                                        fill.toMutableList()
                                            .also { it[selected] = nextInput.toIntOrNull() },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "$d", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                                fontSize = 24.sp, color = MidnightArena.Text,
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SecondaryCta(
                    "Clear",
                    onClick = {
                        if (!finished && selected >= 0) {
                            input = ""
                            applyFill(fill.toMutableList().also { it[selected] = null })
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                SecondaryCta(
                    "⌫",
                    onClick = {
                        if (!finished && selected >= 0) {
                            val nextInput = input.dropLast(1)
                            input = nextInput
                            applyFill(
                                fill.toMutableList()
                                    .also { it[selected] = nextInput.toIntOrNull() },
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        PracticeActionRow(
            onHint = {
                if (!finished) {
                    practiceCrossMathHint(puzzle, fill)?.let { (index, value) ->
                        selected = index
                        input = value.toString()
                        applyFill(fill.toMutableList().also { it[index] = value })
                    }
                }
            },
            onSolution = {
                if (!finished) {
                    attempt.showSolution()
                    solutionShown = true
                    applyFill(puzzle.solution.map { it })
                }
            },
            onNext = {
                attempt.abandonAfterSolution()?.let { session.record(it) }
                onNext()
            },
        )
    }
}

// ---------------------------------------------------------------------------
// KenKen — cages hit their target, digits once per row/column
// ---------------------------------------------------------------------------

@Composable
private fun PracticeKenKenBoard(
    difficulty: BoutDifficulty,
    seed: Long,
    session: PracticeSession,
    onNext: () -> Unit,
) {
    val (n, engineDifficulty) = practiceKenKenShape(difficulty)
    val puzzle by produceState<KenKenPuzzle?>(null, n, engineDifficulty, seed) {
        value = withContext(Dispatchers.Default) {
            com.imkks.pidangal.games.puzzle.KenKenEngine.generate(n, engineDifficulty, seed)
        }
    }
    val active = puzzle
    if (active == null) {
        PracticeLoading("${n}×$n")
        return
    }
    var grid by remember(seed) { mutableStateOf(active.givens) }
    var selected by remember(seed) { mutableIntStateOf(active.givens.indexOfFirst { it == 0 }) }
    var finished by remember(seed) { mutableStateOf(false) }
    var solutionShown by remember(seed) { mutableStateOf(false) }
    val attempt = remember(seed) { PracticeAttempt() }
    val conflicts = remember(grid) { KenKenEngine.conflicts(active, grid) }
    val cageStates = remember(grid) {
        active.cages.map { KenKenEngine.cageState(it, grid, n) }
    }
    val satisfied = cageStates.count { it == CageState.SATISFIED }
    val cageColors = listOf(
        MidnightArena.Lime, MidnightArena.Cyan, MidnightArena.Violet,
        Color(0xFFF59E0B), MidnightArena.Rose, Color(0xFF2DD4BF),
    )

    fun applyGrid(next: List<Int>) {
        grid = next
        if (!finished && KenKenEngine.isSolved(active, next)) {
            finished = true
            attempt.complete()?.let { session.record(it) }
        }
    }

    Column {
        IconNumber(
            GlyphKind.TARGET,
            "${n}×$n · cages = target · 1–$n",
            tint = MidnightArena.Muted,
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
                        val state = cageStates[cage.id]
                        Box(
                            Modifier.weight(1f).aspectRatio(1f)
                                .background(
                                    when {
                                        i == selected && !finished ->
                                            MidnightArena.Lime.copy(alpha = 0.18f)
                                        i in conflicts -> MidnightArena.Rose.copy(alpha = 0.18f)
                                        state == CageState.SATISFIED ->
                                            MidnightArena.Lime.copy(alpha = 0.07f)
                                        else -> MidnightArena.Card
                                    },
                                )
                                .border(
                                    1.dp,
                                    when (state) {
                                        CageState.VIOLATED -> MidnightArena.Rose
                                        CageState.SATISFIED -> MidnightArena.Lime.copy(alpha = 0.6f)
                                        CageState.INCOMPLETE ->
                                            cageColors[cage.id % cageColors.size].copy(alpha = 0.45f)
                                    },
                                )
                                .clickable(enabled = !given && !finished) { selected = i },
                        ) {
                            if (isLabelCell && cage.op != KenKenOp.GIVEN) {
                                Text(
                                    cage.label,
                                    fontSize = if (n >= 6) 10.sp else 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = when (state) {
                                        CageState.VIOLATED -> MidnightArena.Rose
                                        CageState.SATISFIED -> MidnightArena.Lime
                                        CageState.INCOMPLETE -> cageColors[cage.id % cageColors.size]
                                    },
                                    modifier = Modifier.align(Alignment.TopStart).padding(3.dp),
                                )
                            }
                            if (grid[i] != 0) Text(
                                "${grid[i]}", fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (n >= 6) 22.sp else 28.sp,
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
        Spacer(Modifier.height(10.dp))
        PracticeFeedback(
            correct = when {
                finished && !solutionShown -> true
                finished -> false
                conflicts.isNotEmpty() -> false
                else -> null
            },
            message = when {
                finished && !solutionShown -> "Every cage hits ✓"
                finished -> "Solution shown"
                conflicts.isNotEmpty() -> "Check the rose cells"
                else -> "Cages $satisfied/${active.cages.size} ✓"
            },
        )
        Spacer(Modifier.height(10.dp))
        PracticeDigitPad(
            maxDigit = n,
            onDigit = { d ->
                if (!finished && selected >= 0) {
                    applyGrid(grid.toMutableList().also { it[selected] = d })
                }
            },
            onErase = {
                if (!finished && selected >= 0) {
                    grid = grid.toMutableList().also { it[selected] = 0 }
                }
            },
        )
        Spacer(Modifier.height(12.dp))
        PracticeActionRow(
            onHint = {
                if (!finished) {
                    practiceGridHint(active.solution, grid, active.givens)?.let { index ->
                        selected = index
                        applyGrid(grid.toMutableList().also { it[index] = active.solution[index] })
                    }
                }
            },
            onSolution = {
                if (!finished) {
                    attempt.showSolution()
                    solutionShown = true
                    applyGrid(active.solution)
                }
            },
            onNext = {
                attempt.abandonAfterSolution()?.let { session.record(it) }
                onNext()
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Sudoku (arena) + Sudoku Mini (Seedhi) — one board, two shapes.
// The existing arena/Seedhi Sudoku UIs have no notes/pencil marks, so
// practice has none either; hint + solution carry the learning load.
// ---------------------------------------------------------------------------

@Composable
private fun PracticeSudokuBoard(
    difficulty: BoutDifficulty,
    seed: Long,
    session: PracticeSession,
    onNext: () -> Unit,
    mini: Boolean,
) {
    val (size, engineDifficulty) = practiceSudokuShape(difficulty, mini)
    val puzzle by produceState<SudokuPuzzle?>(null, size, engineDifficulty, seed) {
        value = withContext(Dispatchers.Default) {
            SudokuEngine.generate(size, engineDifficulty, seed)
        }
    }
    val active = puzzle
    if (active == null) {
        PracticeLoading("${size.size}×${size.size}")
        return
    }
    val n = size.size
    var grid by remember(seed) { mutableStateOf(active.givens) }
    var selected by remember(seed) { mutableIntStateOf(active.givens.indexOfFirst { it == 0 }) }
    var finished by remember(seed) { mutableStateOf(false) }
    var solutionShown by remember(seed) { mutableStateOf(false) }
    val attempt = remember(seed) { PracticeAttempt() }
    val conflicts = remember(grid) { SudokuEngine.conflicts(grid, size) }
    val filled = grid.count { it != 0 }

    fun applyGrid(next: List<Int>) {
        grid = next
        if (!finished && SudokuEngine.isSolved(next, size)) {
            finished = true
            attempt.complete()?.let { session.record(it) }
        }
    }

    Column {
        IconNumber(GlyphKind.TARGET, "${n}×$n · 1–$n · no repeats", tint = MidnightArena.Muted)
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
                        // Same row/column/box as the selected cell: soft guide.
                        val peer = selected >= 0 && i != selected && (
                            r == selected / n || c == selected % n ||
                                (r / size.boxRows == selected / n / size.boxRows &&
                                    c / size.boxCols == selected % n / size.boxCols)
                            )
                        Box(
                            Modifier.weight(1f).aspectRatio(1f)
                                .background(
                                    when {
                                        i == selected && !finished ->
                                            MidnightArena.Lime.copy(alpha = 0.20f)
                                        i in conflicts -> MidnightArena.Rose.copy(alpha = 0.18f)
                                        peer -> MidnightArena.Cyan.copy(alpha = 0.07f)
                                        (r / size.boxRows + c / size.boxCols) % 2 == 0 ->
                                            MidnightArena.Card
                                        else -> MidnightArena.Surface
                                    },
                                )
                                .border(
                                    if (i in conflicts) 1.5.dp else 0.5.dp,
                                    if (i in conflicts) MidnightArena.Rose else MidnightArena.Border,
                                )
                                .clickable(enabled = !given && !finished, role = Role.Button) { selected = i }
                                .semantics {
                                    contentDescription = "Sudoku row ${r + 1} column ${c + 1}" + when {
                                        given -> ", given ${grid[i]}"
                                        grid[i] != 0 -> ", ${grid[i]}"
                                        else -> ", empty"
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (grid[i] != 0) Text(
                                "${grid[i]}", fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (n == 9) 20.sp else 26.sp,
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
        Spacer(Modifier.height(10.dp))
        PracticeFeedback(
            correct = when {
                finished && !solutionShown -> true
                finished -> false
                conflicts.isNotEmpty() -> false
                else -> null
            },
            message = when {
                finished && !solutionShown -> "Clean grid ✓"
                finished -> "Solution shown"
                conflicts.isNotEmpty() -> "Repeat in a line/box"
                else -> "$filled/${n * n} filled"
            },
        )
        Spacer(Modifier.height(10.dp))
        PracticeDigitPad(
            maxDigit = n,
            onDigit = { d ->
                if (!finished && selected >= 0) {
                    applyGrid(grid.toMutableList().also { it[selected] = d })
                }
            },
            onErase = {
                if (!finished && selected >= 0) {
                    grid = grid.toMutableList().also { it[selected] = 0 }
                }
            },
        )
        Spacer(Modifier.height(12.dp))
        PracticeActionRow(
            onHint = {
                if (!finished) {
                    practiceGridHint(active.solution, grid, active.givens)?.let { index ->
                        selected = index
                        applyGrid(grid.toMutableList().also { it[index] = active.solution[index] })
                    }
                }
            },
            onSolution = {
                if (!finished) {
                    attempt.showSolution()
                    solutionShown = true
                    applyGrid(active.solution)
                }
            },
            onNext = {
                attempt.abandonAfterSolution()?.let { session.record(it) }
                onNext()
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Math Maze — tap a path, left-to-right, land on the target
// ---------------------------------------------------------------------------

@Composable
private fun PracticeMazeBoard(
    difficulty: BoutDifficulty,
    seed: Long,
    session: PracticeSession,
    onNext: () -> Unit,
) {
    val engineDifficulty = when (difficulty) {
        BoutDifficulty.EASY -> MathMazeDifficulty.BEGINNER
        BoutDifficulty.STANDARD -> MathMazeDifficulty.MEDIUM
        BoutDifficulty.HARD -> MathMazeDifficulty.HARD
    }
    val puzzle = remember(engineDifficulty, seed) { MathMazeEngine.generate(engineDifficulty, seed) }
    var path by remember(seed) { mutableStateOf(listOf(puzzle.start)) }
    var wrongCell by remember(seed) { mutableIntStateOf(-1) }
    var hintCell by remember(seed) { mutableIntStateOf(-1) }
    var finished by remember(seed) { mutableStateOf(false) }
    var solutionShown by remember(seed) { mutableStateOf(false) }
    val attempt = remember(seed) { PracticeAttempt() }
    val result = remember(path) { MathMazeEngine.evaluatePath(puzzle, path) }

    fun applyPath(next: List<Int>) {
        path = next
        wrongCell = -1
        if (!finished && MathMazeEngine.evaluatePath(puzzle, next).isWinning) {
            finished = true
            attempt.complete()?.let { session.record(it) }
        }
    }

    Column {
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
                        val isHead = i == path.last()
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                                .background(
                                    when {
                                        i == wrongCell -> MidnightArena.Rose.copy(alpha = 0.35f)
                                        i == hintCell && !inPath -> MidnightArena.Gold.copy(alpha = 0.30f)
                                        i == puzzle.start -> MidnightArena.Lime.copy(alpha = 0.25f)
                                        i == puzzle.goal -> MidnightArena.Gold.copy(alpha = 0.25f)
                                        inPath -> MidnightArena.Violet.copy(alpha = 0.30f)
                                        else -> MidnightArena.Card
                                    },
                                )
                                .border(
                                    if (isHead || i == wrongCell || i == hintCell) 2.dp else 1.dp,
                                    when {
                                        i == wrongCell -> MidnightArena.Rose
                                        i == hintCell -> MidnightArena.Gold
                                        i == puzzle.start -> MidnightArena.Lime
                                        i == puzzle.goal -> MidnightArena.Gold
                                        inPath -> MidnightArena.Violet
                                        else -> MidnightArena.Border
                                    },
                                    RoundedCornerShape(12.dp),
                                )
                                .clickable(enabled = !finished) {
                                    val last = path.last()
                                    val adjacent =
                                        abs(last / puzzle.size - r) + abs(last % puzzle.size - c) == 1
                                    when {
                                        i == last && path.size > 1 -> {
                                            hintCell = -1
                                            applyPath(path.dropLast(1))
                                        }
                                        adjacent && i !in path -> {
                                            hintCell = -1
                                            applyPath(path + i)
                                        }
                                        else -> wrongCell = i
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    when (tile) {
                                        is MazeTile.Number -> "${tile.value}"
                                        is MazeTile.Operator -> tile.op.symbol
                                    },
                                    fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                                    fontSize = 22.sp,
                                    color = if (tile is MazeTile.Operator) MidnightArena.Cyan
                                    else MidnightArena.Text,
                                )
                                if (i == puzzle.start || i == puzzle.goal) {
                                    Text(
                                        if (i == puzzle.start) "START" else "GOAL",
                                        fontSize = 8.sp, fontWeight = FontWeight.Bold,
                                        color = MidnightArena.Muted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        PracticeFeedback(
            correct = when {
                finished && !solutionShown -> true
                finished -> false
                wrongCell >= 0 -> false
                path.last() == puzzle.goal -> false
                else -> null
            },
            message = when {
                finished && !solutionShown -> "= ${puzzle.targetValue} ✓"
                finished -> "Solution path shown"
                wrongCell >= 0 -> "Next tile touches your path"
                path.last() == puzzle.goal ->
                    "Made ${result.value ?: "…"} · need ${puzzle.targetValue} — undo"
                result.error == MazePathError.INEXACT_DIVISION -> "÷ must divide exactly — undo"
                else -> "Tap tiles · left → right"
            },
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryCta(
                "Undo",
                onClick = {
                    if (!finished && path.size > 1) {
                        hintCell = -1
                        applyPath(path.dropLast(1))
                    }
                },
                modifier = Modifier.weight(1f),
            )
            SecondaryCta(
                "Restart",
                onClick = {
                    if (!finished) {
                        hintCell = -1
                        applyPath(listOf(puzzle.start))
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        PracticeActionRow(
            onHint = {
                if (!finished) {
                    val next = practiceMazeHintPath(puzzle, path)
                    hintCell = next.lastOrNull() ?: -1
                    applyPath(next)
                }
            },
            onSolution = {
                if (!finished) {
                    attempt.showSolution()
                    solutionShown = true
                    hintCell = -1
                    applyPath(puzzle.intendedPath)
                }
            },
            onNext = {
                attempt.abandonAfterSolution()?.let { session.record(it) }
                onNext()
            },
        )
    }
}

// ---------------------------------------------------------------------------
// MindSnap — tiles flash, tap them back. Replay + hint free.
// Every 3rd round is SEQUENCE (order matters), like the arena's 4–5.
// ---------------------------------------------------------------------------

@Composable
private fun PracticeMindSnapBoard(
    difficulty: BoutDifficulty,
    seed: Long,
    roundIndex: Int,
    session: PracticeSession,
    onNext: () -> Unit,
) {
    val level = when (difficulty) {
        BoutDifficulty.EASY -> 2
        BoutDifficulty.STANDARD -> 4
        BoutDifficulty.HARD -> 6
    }
    val mode = if (roundIndex % 3 == 2) MindSnapMode.SEQUENCE else MindSnapMode.GRID
    val round = remember(level, seed, mode, difficulty) {
        MindSnapEngine.generate(level, seed, roundIndex, mode, difficulty)
    }
    val n = round.config.gridSize
    var phase by remember(seed) { mutableStateOf("flash") } // flash | recall | done
    var seqStep by remember(seed) { mutableIntStateOf(-1) }
    var taps by remember(seed) { mutableStateOf<List<Int>>(emptyList()) }
    var replayTick by remember(seed) { mutableIntStateOf(0) }
    var hintCell by remember(seed) { mutableIntStateOf(-1) }
    var solutionShown by remember(seed) { mutableStateOf(false) }
    var submittedPerfect by remember(seed) { mutableStateOf<Boolean?>(null) }
    val attempt = remember(seed) { PracticeAttempt() }
    val result = remember(taps, phase) {
        if (phase == "done") MindSnapEngine.score(round, taps) else null
    }

    LaunchedEffect(seed, replayTick) {
        phase = "flash"
        taps = emptyList()
        hintCell = -1
        seqStep = -1
        // Lead-in so the first lit tile is never missed (eyes on grid).
        delay(450)
        if (mode == MindSnapMode.GRID) {
            seqStep = -2 // grid lit (seqStep unused in GRID)
            delay(round.config.flashMs)
            seqStep = -1
        } else {
            val stepMs = MindSnapEngine.sequenceStepMs(round.config)
            for (idx in round.litCells.indices) {
                seqStep = idx
                delay(stepMs - 90)
                seqStep = -1 // brief blank so steps read as steps
                delay(90)
            }
            delay(150)
        }
        // A solution/submit during the flash wins over the timer.
        if (phase == "flash") phase = "recall"
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconNumber(
                GlyphKind.TARGET,
                "${round.config.litCount} tiles",
                tint = MidnightArena.Muted, fontSize = 19.sp,
            )
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    phase == "flash" -> "Watch!"
                    phase == "done" -> "Done"
                    mode == MindSnapMode.SEQUENCE -> "Tap in order!"
                    else -> "Tap tiles!"
                },
                color = MidnightArena.Lime, fontWeight = FontWeight.Bold, fontSize = 18.sp,
            )
        }
        Spacer(Modifier.height(14.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(0.86f),
        ) {
            for (r in 0 until n) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until n) {
                        val i = r * n + c
                        val lit = when {
                            phase == "flash" && mode == MindSnapMode.GRID ->
                                seqStep == -2 && i in round.litSet
                            phase == "flash" ->
                                seqStep in round.litCells.indices && round.litCells[seqStep] == i
                            phase == "done" && solutionShown -> i in round.litSet
                            else -> false
                        }
                        val tapOrder = taps.indexOf(i)
                        val tapped = tapOrder >= 0
                        val revealCells = if (phase == "done" && !solutionShown) {
                            MindSnapEngine.revealCells(round, taps)
                        } else {
                            null
                        }
                        val correctSpot = revealCells != null && i in revealCells.correct
                        val wrongSpot = revealCells != null && i in revealCells.wrong
                        val missedSpot = revealCells != null && i in revealCells.missed
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                                .background(
                                    when {
                                        lit -> MidnightArena.Lime
                                        correctSpot -> MidnightArena.Lime.copy(alpha = 0.55f)
                                        wrongSpot -> MidnightArena.Rose.copy(alpha = 0.55f)
                                        tapped -> MidnightArena.Violet
                                        else -> MidnightArena.Card
                                    },
                                )
                                .border(
                                    if (i == hintCell || missedSpot) 2.dp else 1.dp,
                                    when {
                                        i == hintCell || missedSpot -> MidnightArena.Gold
                                        else -> MidnightArena.Border
                                    },
                                    RoundedCornerShape(14.dp),
                                )
                                .clickable(enabled = phase == "recall", role = Role.Button) {
                                    hintCell = -1
                                    taps = if (tapped) {
                                        taps.filterNot { it == i }
                                    } else if (taps.size < round.config.maxTaps) {
                                        taps + i
                                    } else {
                                        taps
                                    }
                                }
                                .semantics {
                                    contentDescription = "Tile row ${r + 1} column ${c + 1}" + when {
                                        lit -> ", lit"
                                        correctSpot -> ", correct"
                                        wrongSpot -> ", wrong"
                                        missedSpot -> ", missed, was lit"
                                        tapped -> ", selected ${tapOrder + 1}"
                                        else -> ""
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (tapped && mode == MindSnapMode.SEQUENCE) {
                                Text(
                                    "${tapOrder + 1}", fontFamily = BarlowCondensed,
                                    fontWeight = FontWeight.Bold, fontSize = 22.sp,
                                    color = Color.White,
                                )
                            } else if (missedSpot) {
                                Text("·", fontSize = 28.sp, color = MidnightArena.Gold)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        PracticeFeedback(
            correct = when {
                phase != "done" -> null
                solutionShown -> false
                else -> submittedPerfect
            },
            message = when {
                phase == "flash" -> "Remember the spots"
                phase == "recall" -> "${taps.size}/${round.config.litCount} tapped"
                solutionShown -> "Those were the tiles"
                result?.perfect == true -> "Perfect recall ✓"
                result != null -> "${result.hits} right · ${result.misses} off"
                else -> ""
            },
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryCta(
                "Replay",
                onClick = {
                    if (phase != "done") {
                        submittedPerfect = null
                        replayTick++
                    }
                },
                enabled = phase != "done",
                modifier = Modifier.weight(1f),
            )
            PrimaryCta(
                "Lock in ${taps.size}/${round.config.litCount}",
                onClick = {
                    if (phase == "recall") {
                        val res = MindSnapEngine.score(round, taps)
                        submittedPerfect = res.perfect
                        phase = "done"
                        hintCell = -1
                        // Record on submit only: perfect true, else false, once.
                        val record = if (res.perfect) attempt.complete() else attempt.fail()
                        record?.let { session.record(it) }
                    }
                },
                enabled = phase == "recall",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        PracticeActionRow(
            onHint = {
                if (phase == "recall") {
                    hintCell = practiceMindSnapHint(round, taps) ?: -1
                } else if (phase == "flash") {
                    // Hint during the flash is just a longer look: replay.
                    replayTick++
                }
            },
            onSolution = {
                if (phase != "done") {
                    attempt.showSolution()
                    solutionShown = true
                    phase = "done"
                    hintCell = -1
                    attempt.complete()?.let { session.record(it) }
                }
            },
            onNext = {
                attempt.abandonAfterSolution()?.let { session.record(it) }
                onNext()
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Pinball Recall — Watch → Call → Reveal, same ball flow as the arena.
// Watch: big glowing ball drops through the pegs with a trail; Replay is
// unlimited and free. Call: ball + trail hide, pegs stay dimmed-visible
// (practice scaffold), entry marker stays, tap the exit. Reveal: ball
// flows again, pick vs actual marked, explicit Next. Reduced motion:
// full path drawn statically, Call is an explicit tap. Record on the
// call only: exact = true, anything else = false, exactly once.
// ---------------------------------------------------------------------------

@Composable
private fun PracticePinballBoard(
    difficulty: BoutDifficulty,
    seed: Long,
    roundIndex: Int,
    session: PracticeSession,
    onNext: () -> Unit,
) {
    val level = when (difficulty) {
        BoutDifficulty.EASY -> 2
        BoutDifficulty.STANDARD -> 4
        BoutDifficulty.HARD -> 6
    }
    val round = remember(level, seed, difficulty) {
        PinballEngine.generate(level, seed, roundIndex, difficulty)
    }
    var phase by remember(seed) { mutableStateOf("watch") } // watch | call | reveal
    var guess by remember(seed) { mutableIntStateOf(-1) }
    var hintShown by remember(seed) { mutableStateOf(false) }
    var solutionShown by remember(seed) { mutableStateOf(false) }
    var progress by remember(seed) { mutableFloatStateOf(0f) }
    var replayTick by remember(seed) { mutableIntStateOf(0) }
    val reducedMotion = LocalReducedMotion.current
    val attempt = remember(seed) { PracticeAttempt() }
    val hintHalf = remember(round) { practicePinballHintHalf(round) }

    LaunchedEffect(phase, replayTick) {
        when (phase) {
            "watch" -> {
                if (reducedMotion) {
                    progress = 1f // static full path; Call is explicit
                } else {
                    progress = 0f
                    animatePinballFlow(PinballTrace.durationMs(round.config.rows)) { progress = it }
                    delay(450) // hold on the exit so the landing registers
                    if (phase == "watch") phase = "call"
                }
            }
            "reveal" -> {
                if (reducedMotion) progress = 1f
                else {
                    progress = 0f
                    animatePinballFlow(PinballTrace.durationMs(round.config.rows)) { progress = it }
                }
            }
            else -> progress = 0f
        }
    }

    fun next() {
        attempt.abandonAfterSolution()?.let { session.record(it) }
        onNext()
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconNumber(GlyphKind.PATH, "In ↓${round.entryColumn + 1}", tint = MidnightArena.Muted, fontSize = 19.sp)
            Spacer(Modifier.weight(1f))
            Text(
                when (phase) {
                    "watch" -> "Watch the ball"
                    "call" -> "Call exit"
                    else -> "Exit ${round.exitColumn + 1}"
                },
                color = MidnightArena.Lime, fontWeight = FontWeight.Bold, fontSize = 18.sp,
            )
        }
        Spacer(Modifier.height(12.dp))
        PinballBoard(
            round = round,
            ballProgress = if (phase == "call") null else progress,
            // Practice always keeps pegs dimmed-visible in Call.
            pegAlpha = if (phase == "call") 0.35f else 1f,
            guessColumn = guess,
            showExit = phase == "reveal",
            hintHalf = if (hintShown && phase == "call") hintHalf else null,
            boardDescription = when (phase) {
                "watch" -> "Watch the ball drop from column ${round.entryColumn + 1} through the pegs"
                "call" -> "Ball hidden. Entry column ${round.entryColumn + 1}. Tap an exit column."
                else -> "Ball exited column ${round.exitColumn + 1}" +
                    if (guess >= 0) ". You picked ${guess + 1}." else "."
            },
            onCall = if (phase == "call") {
                { c ->
                    if (phase == "call") {
                        guess = c
                        progress = 0f
                        phase = "reveal"
                        // Record on the call: exact true, else false, once.
                        val record = if (c == round.exitColumn) {
                            attempt.complete()
                        } else {
                            attempt.fail()
                        }
                        record?.let { session.record(it) }
                    }
                }
            } else null,
        )
        Spacer(Modifier.height(14.dp))
        PracticeFeedback(
            correct = when {
                phase != "reveal" -> null
                solutionShown -> false
                else -> guess == round.exitColumn
            },
            message = when {
                phase == "watch" && reducedMotion -> "Path shown — call the exit"
                phase == "watch" -> "Track the bounces"
                phase == "call" && hintShown ->
                    "Exit is in ${hintHalf.first + 1}–${hintHalf.last + 1}"
                phase == "call" -> "Tap the exit"
                solutionShown -> "Watch the ball"
                guess == round.exitColumn -> "Exact exit ✓"
                abs(guess - round.exitColumn) == 1 -> "Close! Exit ${round.exitColumn + 1}"
                else -> "Exit ${round.exitColumn + 1} — watch"
            },
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryCta(
                "Replay",
                onClick = {
                    when (phase) {
                        // Unlimited watch replays; from Call, watch again.
                        "watch", "call" -> { phase = "watch"; replayTick++ }
                        "reveal" -> replayTick++
                    }
                },
                modifier = Modifier.weight(1f),
            )
            PrimaryCta(
                when (phase) {
                    "watch" -> "Call exit →"
                    "reveal" -> "Next →"
                    else -> "Tap exit"
                },
                onClick = {
                    when (phase) {
                        "watch" -> phase = "call"
                        "reveal" -> next()
                        else -> {}
                    }
                },
                enabled = phase != "call" && (phase != "reveal" || progress >= 1f),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        PracticeActionRow(
            onHint = {
                if (phase != "reveal") {
                    hintShown = true
                    if (phase == "watch") phase = "call"
                }
            },
            onSolution = {
                if (phase != "reveal") {
                    attempt.showSolution()
                    solutionShown = true
                    progress = 0f
                    phase = "reveal"
                    attempt.complete()?.let { session.record(it) }
                }
            },
            onNext = { next() },
        )
    }
}

// ---------------------------------------------------------------------------
// Hex — free placement, both sides alternate. Optional gentle AI
// (reuse HexEngine.chooseMove at a low tier) plays Violet; solo mode
// you place both colours. Undo always available, swap rule off in
// practice (undo teaches more, and the AI's swap is still applied if it
// chooses it). Record: a connection ends the attempt — solo mode any
// connection records true (false if the solution route was shown);
// AI mode Lime connection true, Violet connection false. Once only:
// undoing past a connection and reconnecting never re-records.
// ---------------------------------------------------------------------------

@Composable
private fun PracticeHexBoard(
    difficulty: BoutDifficulty,
    seed: Long,
    session: PracticeSession,
    onNext: () -> Unit,
) {
    val size = when (difficulty) {
        BoutDifficulty.EASY -> 5
        BoutDifficulty.STANDARD -> 7
        BoutDifficulty.HARD -> 9
    }
    val aiTier = when (difficulty) {
        BoutDifficulty.EASY -> 1
        BoutDifficulty.STANDARD -> 2
        BoutDifficulty.HARD -> 3
    }
    var state by remember(size, seed) { mutableStateOf(HexEngine.newGame(size)) }
    var history by remember(size, seed) { mutableStateOf<List<HexState>>(emptyList()) }
    var aiOn by remember(seed) { mutableStateOf(false) }
    var thinking by remember(seed) { mutableStateOf(false) }
    var hintCell by remember(seed) { mutableIntStateOf(-1) }
    var routeCells by remember(seed) { mutableStateOf<Set<Int>>(emptySet()) }
    var solutionShown by remember(seed) { mutableStateOf(false) }
    var swapNotice by remember(seed) { mutableStateOf(false) }
    val attempt = remember(seed) { PracticeAttempt() }
    val winner = state.winner
    val winningPath = remember(state) {
        winner?.let { practiceHexConnectionPath(size, state.cells, it).toSet() } ?: emptySet()
    }

    fun recordIfConnected(next: HexState) {
        val w = next.winner ?: return
        val record = if (aiOn && w == HexPlayer.SECOND) attempt.fail() else attempt.complete()
        record?.let { session.record(it) }
    }

    fun applyState(next: HexState) {
        history = history + state
        state = next
        hintCell = -1
        routeCells = emptySet()
        recordIfConnected(next)
        if (aiOn && next.winner == null && next.toMove == HexPlayer.SECOND) {
            thinking = true
        }
    }

    LaunchedEffect(thinking, aiOn, state) {
        if (thinking && aiOn && state.winner == null && state.toMove == HexPlayer.SECOND) {
            delay(450)
            val move = HexEngine.chooseMove(state, BotProfile.forTier(aiTier), seed + state.moveCount * 131L)
            if (move is HexMove.Swap) swapNotice = true
            thinking = false
            applyState(HexEngine.applyMove(state, move))
        } else if (thinking && (!aiOn || state.toMove != HexPlayer.SECOND)) {
            thinking = false
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        PracticeToggleRow(
            left = "Solo · both sides",
            right = "Gentle AI",
            rightSelected = aiOn,
            onSelect = { on ->
                aiOn = on
                if (on && state.winner == null && state.toMove == HexPlayer.SECOND) {
                    thinking = true
                }
            },
        )
        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(Modifier.size(16.dp).clip(CircleShape).background(MidnightArena.Lime))
            Spacer(Modifier.width(6.dp))
            Text("Top → bottom", color = MidnightArena.Lime, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.width(18.dp))
            Box(Modifier.size(16.dp).clip(CircleShape).background(MidnightArena.Violet))
            Spacer(Modifier.width(6.dp))
            Text("Left → right", color = MidnightArena.Muted, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                winner == HexPlayer.FIRST -> "Lime connected ↑↓"
                winner == HexPlayer.SECOND -> "Violet connected ←→"
                thinking -> "AI thinking…"
                state.toMove == HexPlayer.FIRST -> "Lime to place"
                aiOn -> "Violet to place"
                else -> "Violet to place"
            },
            color = when {
                winner == HexPlayer.FIRST -> MidnightArena.Lime
                winner == HexPlayer.SECOND -> MidnightArena.Violet
                state.toMove == HexPlayer.FIRST -> MidnightArena.Lime
                else -> MidnightArena.Violet
            },
            fontWeight = FontWeight.Bold, fontSize = 17.sp,
        )
        Spacer(Modifier.height(14.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 2.dp
            val totalCellsEquivalent = size + (size - 1) * 0.48f
            val available = maxWidth - gap * (size - 1)
            val cellSize = (available / totalCellsEquivalent).coerceIn(12.dp, 44.dp)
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
                            val onWinningPath = i in winningPath
                            val onRoute = i in routeCells && cell == HexCell.EMPTY
                            Box(
                                Modifier.size(cellSize)
                                    .clip(CircleShape)
                                    .background(
                                        when (cell) {
                                            HexCell.FIRST -> MidnightArena.Lime
                                            HexCell.SECOND -> MidnightArena.Violet
                                            HexCell.EMPTY ->
                                                if (onRoute) MidnightArena.Gold.copy(alpha = 0.35f)
                                                else MidnightArena.Card
                                        },
                                    )
                                    .border(
                                        if (onWinningPath || i == hintCell || onRoute) 2.5.dp else 1.dp,
                                        when {
                                            onWinningPath -> MidnightArena.Gold
                                            i == hintCell -> MidnightArena.Cyan
                                            onRoute -> MidnightArena.Gold
                                            // Edge hints: lime top/bottom rows, violet side columns.
                                            r == 0 || r == size - 1 -> MidnightArena.Lime.copy(alpha = 0.45f)
                                            c == 0 || c == size - 1 -> MidnightArena.Violet.copy(alpha = 0.55f)
                                            else -> MidnightArena.Border
                                        },
                                        CircleShape,
                                    )
                                    .clickable(
                                        enabled = !thinking && winner == null &&
                                            cell == HexCell.EMPTY &&
                                            (!aiOn || state.toMove == HexPlayer.FIRST),
                                    ) {
                                        swapNotice = false
                                        applyState(HexEngine.place(state, i))
                                    }
                                    .semantics {
                                        contentDescription = "Hex cell ${r + 1}, ${c + 1}"
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (onRoute) {
                                    Box(
                                        Modifier.size(cellSize * 0.32f).clip(CircleShape)
                                            .background(MidnightArena.Gold),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PracticeFeedback(
            correct = when {
                winner == null -> null
                solutionShown -> false
                aiOn && winner == HexPlayer.SECOND -> false
                else -> true
            },
            message = when {
                winner != null && solutionShown -> "Connected — route was shown"
                winner == HexPlayer.FIRST -> "Top to bottom ✓"
                winner == HexPlayer.SECOND -> "Left to right ✓"
                swapNotice -> "Swap! Violet stole the stone"
                hintCell >= 0 -> "Try the ringed cell"
                routeCells.isNotEmpty() -> "Gold dots: shortest Lime route"
                else -> "${size}×$size · connect your sides"
            },
        )
        // Solo swap rule: Violet may steal Lime's opening stone instead
        // of placing (the AI does this on its own in AI mode).
        if (!aiOn && state.swapAvailable && winner == null) {
            Spacer(Modifier.height(10.dp))
            SecondaryCta(
                "Swap — Violet steals stone",
                onClick = {
                    swapNotice = true
                    applyState(HexEngine.swap(state))
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryCta(
                "Undo",
                onClick = {
                    if (!thinking && history.isNotEmpty()) {
                        // AI mode: take back the AI reply and your stone.
                        val steps = if (aiOn && history.size >= 2 &&
                            state.toMove == HexPlayer.FIRST
                        ) {
                            2
                        } else {
                            1
                        }
                        val target = history[history.size - steps]
                        history = history.dropLast(steps)
                        state = target
                        hintCell = -1
                        routeCells = emptySet()
                        swapNotice = false
                    }
                },
                enabled = history.isNotEmpty() && !thinking,
                modifier = Modifier.weight(1f),
            )
            SecondaryCta(
                "Clear",
                onClick = {
                    if (!thinking && history.isNotEmpty()) {
                        state = HexEngine.newGame(size)
                        history = emptyList()
                        hintCell = -1
                        routeCells = emptySet()
                        swapNotice = false
                        solutionShown = false
                    }
                },
                enabled = history.isNotEmpty() && !thinking,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        PracticeActionRow(
            onHint = {
                if (winner == null && !thinking) {
                    swapNotice = false
                    hintCell = practiceHexHintCell(state) ?: -1
                    routeCells = emptySet()
                }
            },
            onSolution = {
                if (winner == null) {
                    attempt.showSolution()
                    solutionShown = true
                    swapNotice = false
                    hintCell = -1
                    routeCells = practiceHexRoute(size, state.cells, HexPlayer.FIRST).toSet()
                }
            },
            onNext = {
                attempt.abandonAfterSolution()?.let { session.record(it) }
                onNext()
            },
            nextLabel = "New board",
        )
    }
}

// ---------------------------------------------------------------------------
// Seedhi practice boards. Fresh gentle puzzles from the same generators;
// ladder state is never read or written here.
// ---------------------------------------------------------------------------

private val PRACTICE_REGION_COLORS = listOf(
    Color(0xFF7C3AED), Color(0xFF22D3EE), Color(0xFFF59E0B), Color(0xFFFB7185),
    Color(0xFF2DD4BF), Color(0xFFA3E635), Color(0xFF818CF8), Color(0xFFF472B6),
)

@Composable
private fun PracticeQueensBoard(
    difficulty: BoutDifficulty,
    seed: Long,
    session: PracticeSession,
    onNext: () -> Unit,
) {
    val size = practiceSeedhiSize("queens", difficulty)
    val puzzle by produceState<QueensPuzzle?>(null, size, seed) {
        value = withContext(Dispatchers.Default) { QueensGenerator.generate(size, seed) }
    }
    val active = puzzle
    if (active == null) {
        PracticeLoading("${size}×$size")
        return
    }
    var queens by remember(seed) { mutableStateOf<Set<Cell>>(emptySet()) }
    var hinted by remember(seed) { mutableStateOf<Set<Cell>>(emptySet()) }
    var finished by remember(seed) { mutableStateOf(false) }
    var solutionShown by remember(seed) { mutableStateOf(false) }
    val attempt = remember(seed) { PracticeAttempt() }
    val check = active.check(queens)

    fun applyQueens(next: Set<Cell>) {
        queens = next
        if (!finished && active.check(next).isSolved) {
            finished = true
            attempt.complete()?.let { session.record(it) }
        }
    }

    Column {
        IconNumber(GlyphKind.STAR, "1 per row · column · colour", tint = MidnightArena.Muted)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in 0 until size) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until size) {
                        val cell = Cell(r, c)
                        val isConflict = cell in check.conflictCells
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isConflict) MidnightArena.Rose.copy(alpha = 0.35f)
                                    else PRACTICE_REGION_COLORS[active.regionAt(cell) % PRACTICE_REGION_COLORS.size]
                                        .copy(alpha = 0.28f),
                                )
                                .border(
                                    if (isConflict || cell in hinted) 2.dp else 1.dp,
                                    when {
                                        isConflict -> MidnightArena.Rose
                                        cell in hinted -> MidnightArena.Lime
                                        else -> MidnightArena.Border
                                    },
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable(enabled = !finished, role = Role.Button) {
                                    applyQueens(if (cell in queens) queens - cell else queens + cell)
                                }
                                .semantics {
                                    contentDescription = "Queens row ${r + 1} column ${c + 1}, " +
                                        "colour ${active.regionAt(cell) + 1}" + when {
                                            isConflict -> ", queen, conflict"
                                            cell in queens -> ", queen"
                                            cell in hinted -> ", hinted"
                                            else -> ""
                                        }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (cell in queens) {
                                Text(
                                    "♛", fontSize = if (size >= 8) 22.sp else 28.sp,
                                    color = if (isConflict) MidnightArena.Rose else MidnightArena.Text,
                                )
                            } else if (cell in hinted) {
                                Text("·", fontSize = 28.sp, color = MidnightArena.Lime)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        PracticeFeedback(
            correct = when {
                finished && !solutionShown -> true
                finished -> false
                check.problem != null -> false
                else -> null
            },
            message = when {
                finished && !solutionShown -> "Every colour crowned ✓"
                finished -> "Solution shown"
                check.problem != null -> "Queens clash — no touching"
                else -> "♛ ${queens.size}/$size"
            },
        )
        Spacer(Modifier.height(12.dp))
        PracticeActionRow(
            onHint = {
                if (!finished) {
                    val next = practiceQueensHintQueens(active, queens)
                    hinted = hinted + (next - queens)
                    applyQueens(next)
                }
            },
            onSolution = {
                if (!finished) {
                    attempt.showSolution()
                    solutionShown = true
                    applyQueens(active.solution.toSet())
                }
            },
            onNext = {
                attempt.abandonAfterSolution()?.let { session.record(it) }
                onNext()
            },
        )
    }
}

@Composable
private fun PracticeTangoBoard(
    difficulty: BoutDifficulty,
    seed: Long,
    session: PracticeSession,
    onNext: () -> Unit,
) {
    val size = practiceSeedhiSize("tango", difficulty)
    val puzzle by produceState<TangoPuzzle?>(null, size, difficulty, seed) {
        value = withContext(Dispatchers.Default) {
            val (constraints, givens) = practiceTangoTargets(size, difficulty)
            TangoGenerator.generate(size, seed, constraints, givens)
        }
    }
    val active = puzzle
    if (active == null) {
        PracticeLoading("${size}×$size")
        return
    }
    var grid by remember(seed) { mutableStateOf(active.startGrid()) }
    var finished by remember(seed) { mutableStateOf(false) }
    var solutionShown by remember(seed) { mutableStateOf(false) }
    val attempt = remember(seed) { PracticeAttempt() }
    val check = active.check(grid)
    val filled = grid.sumOf { row -> row.count { it != null } }

    fun applyGrid(next: List<List<TangoCell?>>) {
        grid = next
        if (!finished && active.check(next).isSolved) {
            finished = true
            attempt.complete()?.let { session.record(it) }
        }
    }

    Column {
        IconNumber(GlyphKind.BALANCE, "Equal ☀ ☾ · never three", tint = MidnightArena.Muted)
        Spacer(Modifier.height(10.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 6.dp
            val cellSize = (maxWidth - gap * (size - 1)) / size
            val boardSide = cellSize * size + gap * (size - 1)
            Box(Modifier.size(boardSide).align(Alignment.Center)) {
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    for (r in 0 until size) {
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            for (c in 0 until size) {
                                val cell = Cell(r, c)
                                val given = active.givens.containsKey(cell)
                                val v = grid[r][c]
                                val conflict = cell in check.conflictCells
                                Box(
                                    Modifier.size(cellSize).clip(RoundedCornerShape(10.dp))
                                        .background(
                                            when {
                                                conflict -> MidnightArena.Rose.copy(alpha = 0.24f)
                                                given -> MidnightArena.Elevated
                                                else -> MidnightArena.Card
                                            },
                                        )
                                        .border(
                                            if (conflict) 1.5.dp else 1.dp,
                                            if (conflict) MidnightArena.Rose else MidnightArena.Border,
                                            RoundedCornerShape(10.dp),
                                        )
                                        .clickable(enabled = !given && !finished) {
                                            val next = when (v) {
                                                null -> TangoCell.SUN
                                                TangoCell.SUN -> TangoCell.MOON
                                                TangoCell.MOON -> null
                                            }
                                            applyGrid(
                                                grid.mapIndexed { rr, row ->
                                                    row.mapIndexed { cc, old ->
                                                        if (rr == r && cc == c) next else old
                                                    }
                                                },
                                            )
                                        }
                                        .semantics {
                                            contentDescription = "Tango row ${r + 1} column ${c + 1}" + when {
                                                given -> ", given ${if (v == TangoCell.SUN) "sun" else "moon"}"
                                                v == TangoCell.SUN -> ", sun"
                                                v == TangoCell.MOON -> ", moon"
                                                else -> ", empty"
                                            } + if (conflict) ", conflict" else ""
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        v?.glyph ?: "",
                                        fontSize = if (size >= 8) 20.sp else 26.sp,
                                        color = if (v == TangoCell.SUN) MidnightArena.Gold
                                        else MidnightArena.Cyan,
                                    )
                                }
                            }
                        }
                    }
                }
                // = / × badges on shared borders, as in Seedhi.kt.
                val badgeSize = if (size >= 8) 18.dp else 22.dp
                for (constraint in active.constraints) {
                    val horizontal = constraint.a.row == constraint.b.row
                    val minR = minOf(constraint.a.row, constraint.b.row)
                    val minC = minOf(constraint.a.col, constraint.b.col)
                    val centerX = if (horizontal) {
                        (cellSize + gap) * minC + cellSize + gap / 2
                    } else {
                        (cellSize + gap) * minC + cellSize / 2
                    }
                    val centerY = if (horizontal) {
                        (cellSize + gap) * minR + cellSize / 2
                    } else {
                        (cellSize + gap) * minR + cellSize + gap / 2
                    }
                    val va = grid[constraint.a.row][constraint.a.col]
                    val vb = grid[constraint.b.row][constraint.b.col]
                    val violated = va != null && vb != null && (va == vb) != constraint.equal
                    Box(
                        Modifier
                            .offset(x = centerX - badgeSize / 2, y = centerY - badgeSize / 2)
                            .size(badgeSize)
                            .clip(CircleShape)
                            .background(if (violated) MidnightArena.Rose else MidnightArena.Surface)
                            .border(
                                1.dp,
                                if (violated) MidnightArena.Rose
                                else MidnightArena.Gold.copy(alpha = 0.7f),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (constraint.equal) "=" else "×",
                            fontSize = if (size >= 8) 11.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (violated) Color.White else MidnightArena.Gold,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        PracticeFeedback(
            correct = when {
                finished && !solutionShown -> true
                finished -> false
                check.problem != null -> false
                else -> null
            },
            message = when {
                finished && !solutionShown -> "Sun and moon balanced ✓"
                finished -> "Solution shown"
                check.problem == TangoProblem.CONSTRAINT_VIOLATED -> "= / × broken"
                check.problem == TangoProblem.THREE_IN_A_LINE -> "Three in a line!"
                check.problem == TangoProblem.COUNT_EXCEEDED -> "Too many ☀/☾ in a line"
                check.problem != null -> "Rule broken"
                else -> "Tap: ☀ → ☾ → ·  ($filled/${size * size})"
            },
        )
        Spacer(Modifier.height(12.dp))
        PracticeActionRow(
            onHint = {
                if (!finished) {
                    active.hintCell(grid)?.let { (cell, symbol) ->
                        applyGrid(
                            grid.mapIndexed { rr, row ->
                                row.mapIndexed { cc, v ->
                                    if (rr == cell.row && cc == cell.col) symbol else v
                                }
                            },
                        )
                    }
                }
            },
            onSolution = {
                if (!finished) {
                    attempt.showSolution()
                    solutionShown = true
                    applyGrid(active.solution.map { row -> row.map { it as TangoCell? } })
                }
            },
            onNext = {
                attempt.abandonAfterSolution()?.let { session.record(it) }
                onNext()
            },
        )
    }
}

@Composable
private fun PracticeZipBoard(
    difficulty: BoutDifficulty,
    seed: Long,
    session: PracticeSession,
    onNext: () -> Unit,
) {
    val size = practiceSeedhiSize("zip", difficulty)
    val puzzle = remember(size, difficulty, seed) {
        ZipGenerator.generate(size, seed, practiceZipWaypoints(size, difficulty))
    }
    var path by remember(seed) { mutableStateOf(listOf(puzzle.startCell)) }
    var hintCell by remember(seed) { mutableStateOf<Cell?>(null) }
    var finished by remember(seed) { mutableStateOf(false) }
    var solutionShown by remember(seed) { mutableStateOf(false) }
    val attempt = remember(seed) { PracticeAttempt() }
    val check = puzzle.check(path)

    fun applyPath(next: List<Cell>) {
        path = next
        if (!finished && puzzle.check(next).isSolved) {
            finished = true
            attempt.complete()?.let { session.record(it) }
        }
    }

    Column {
        IconNumber(GlyphKind.PATH, "One path · numbers in order", tint = MidnightArena.Muted)
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in 0 until size) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until size) {
                        val cell = Cell(r, c)
                        val wp = puzzle.waypointAt(cell)
                        val inPath = cell in path
                        val isHead = cell == path.last()
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        isHead && check.problem != null ->
                                            MidnightArena.Rose.copy(alpha = 0.35f)
                                        isHead -> MidnightArena.Lime.copy(alpha = 0.35f)
                                        inPath -> MidnightArena.Violet.copy(alpha = 0.35f)
                                        cell == hintCell -> MidnightArena.Gold.copy(alpha = 0.30f)
                                        else -> MidnightArena.Card
                                    },
                                )
                                .border(
                                    if (wp != null || cell == hintCell) 1.5.dp else 1.dp,
                                    when {
                                        cell == hintCell -> MidnightArena.Gold
                                        wp != null -> MidnightArena.Gold
                                        else -> MidnightArena.Border
                                    },
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable(enabled = !finished) {
                                    val last = path.last()
                                    val adjacent = abs(last.row - r) + abs(last.col - c) == 1
                                    when {
                                        cell == last && path.size > 1 -> {
                                            hintCell = null
                                            applyPath(path.dropLast(1))
                                        }
                                        adjacent && cell !in path -> {
                                            hintCell = null
                                            applyPath(path + cell)
                                        }
                                    }
                                }
                                .semantics {
                                    contentDescription = "Zip row ${r + 1} column ${c + 1}" + when {
                                        wp != null -> ", waypoint $wp"
                                        else -> ""
                                    } + when {
                                        isHead -> ", path head"
                                        inPath -> ", in path"
                                        else -> ""
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (wp != null) {
                                Text(
                                    "$wp", fontFamily = BarlowCondensed,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (size >= 8) 18.sp else 22.sp,
                                    color = MidnightArena.Gold,
                                )
                            } else if (inPath) {
                                Box(
                                    Modifier.size(10.dp).clip(CircleShape)
                                        .background(MidnightArena.Text),
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        PracticeFeedback(
            correct = when {
                finished && !solutionShown -> true
                finished -> false
                check.problem != null || puzzle.isDeadEnd(path) -> false
                else -> null
            },
            message = when {
                finished && !solutionShown -> "Every cell, in order ✓"
                finished -> "Solution path shown"
                check.problem == ZipProblem.WAYPOINT_OUT_OF_ORDER -> "Out of order — undo"
                check.problem != null -> "Path broken — undo"
                puzzle.isDeadEnd(path) -> "Dead end — undo"
                else -> "${path.size}/${puzzle.cellCount} cells"
            },
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryCta(
                "Undo",
                onClick = {
                    if (!finished && path.size > 1) {
                        hintCell = null
                        applyPath(path.dropLast(1))
                    }
                },
                modifier = Modifier.weight(1f),
            )
            SecondaryCta(
                "Restart",
                onClick = {
                    if (!finished) {
                        hintCell = null
                        applyPath(listOf(puzzle.startCell))
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        PracticeActionRow(
            onHint = {
                if (!finished) {
                    val next = practiceZipHintPath(puzzle, path)
                    hintCell = next.lastOrNull()
                    applyPath(next)
                }
            },
            onSolution = {
                if (!finished) {
                    attempt.showSolution()
                    solutionShown = true
                    hintCell = null
                    applyPath(puzzle.solution)
                }
            },
            onNext = {
                attempt.abandonAfterSolution()?.let { session.record(it) }
                onNext()
            },
        )
    }
}

@Composable
private fun PracticeFlipBoard(
    difficulty: BoutDifficulty,
    seed: Long,
    session: PracticeSession,
    onNext: () -> Unit,
) {
    val (rows, cols) = practiceFlipShape(difficulty)
    val pairs = rows * cols / 2
    val game = remember(pairs, seed) { FlipMatchGame(pairs, seed) }
    var tick by remember(seed) { mutableIntStateOf(0) }
    var busy by remember(seed) { mutableStateOf(false) }
    var hintedPair by remember(seed) { mutableStateOf<Set<Int>>(emptySet()) }
    var revealAll by remember(seed) { mutableStateOf(false) }
    var finished by remember(seed) { mutableStateOf(false) }
    val attempt = remember(seed) { PracticeAttempt() }
    val symbols = listOf("π", "★", "◆", "●", "▲", "■", "♥", "♠", "♣", "♦", "✿", "☀")

    LaunchedEffect(busy) {
        if (busy) {
            delay(850)
            game.resolveMismatch()
            busy = false
            tick++
        }
    }

    Column {
        IconNumber(GlyphKind.LEAF, "Flip two · match pairs", tint = MidnightArena.Muted)
        Spacer(Modifier.height(10.dp))
        key(tick, hintedPair, revealAll) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (r in 0 until rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        for (c in 0 until cols) {
                            val i = r * cols + c
                            val faceUp = game.isFaceUp(i)
                            val isHinted = i in hintedPair && !game.isMatched(i)
                            val shown = faceUp || isHinted || revealAll
                            Box(
                                Modifier.weight(1f).aspectRatio(0.8f).clip(RoundedCornerShape(14.dp))
                                    .background(
                                        when {
                                            game.isMatched(i) -> MidnightArena.Lime.copy(alpha = 0.22f)
                                            faceUp -> MidnightArena.Violet.copy(alpha = 0.30f)
                                            isHinted || revealAll -> MidnightArena.Gold.copy(alpha = 0.18f)
                                            else -> MidnightArena.Card
                                        },
                                    )
                                    .border(
                                        if (isHinted) 2.dp else 1.dp,
                                        when {
                                            isHinted -> MidnightArena.Lime
                                            faceUp -> MidnightArena.Violet
                                            else -> MidnightArena.Border
                                        },
                                        RoundedCornerShape(14.dp),
                                    )
                                    .clickable(enabled = !busy && !finished) {
                                        val outcome = game.flip(i)
                                        if (outcome == FlipOutcome.MATCH ||
                                            outcome == FlipOutcome.WON
                                        ) {
                                            hintedPair =
                                                hintedPair.filterNot { game.isMatched(it) }.toSet()
                                        }
                                        tick++
                                        if (game.isWon && !finished) {
                                            finished = true
                                            attempt.complete()?.let { session.record(it) }
                                        } else if (outcome == FlipOutcome.MISMATCH) {
                                            busy = true
                                        }
                                    }
                                    .semantics {
                                        contentDescription = "Card row ${r + 1} column ${c + 1}" + when {
                                            game.isMatched(i) -> ", matched"
                                            faceUp -> ", face up"
                                            isHinted -> ", hinted pair"
                                            revealAll -> ", revealed"
                                            else -> ", face down"
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (shown) symbols[game.deck[i] % symbols.size] else "?",
                                    fontSize = if (cols >= 6) 22.sp else 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = when {
                                        faceUp -> MidnightArena.Text
                                        isHinted || revealAll -> MidnightArena.Gold
                                        else -> MidnightArena.Faint
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        PracticeFeedback(
            correct = when {
                finished && !revealAll -> true
                finished -> false
                else -> null
            },
            message = when {
                finished && !revealAll -> "Board cleared ✓"
                finished -> "Cleared with the reveal"
                revealAll -> "All pairs shown — tap them home"
                else -> "${game.matchedPairs}/$pairs pairs · ${game.moves} moves"
            },
        )
        Spacer(Modifier.height(12.dp))
        PracticeActionRow(
            onHint = {
                if (!finished) {
                    val hintedSymbols = hintedPair.map { game.deck[it] }.toSet()
                    game.hintPair(hintedSymbols)?.let { (a, b) ->
                        hintedPair = hintedPair + a + b
                    }
                }
            },
            onSolution = {
                if (!finished && !revealAll) {
                    attempt.showSolution()
                    revealAll = true
                }
            },
            onNext = {
                attempt.abandonAfterSolution()?.let { session.record(it) }
                onNext()
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Pure practice logic (unit-tested in PracticePuzzleTest)
// ---------------------------------------------------------------------------

/**
 * One puzzle's session-record gate. Exactly one record per puzzle:
 * [complete] records true unless the solution was shown (then false);
 * [fail] records false (recall miss, AI connection); moving on after
 * showing the solution records false via [abandonAfterSolution];
 * moving on without solving or showing the solution records nothing.
 * Hints/replays never touch this gate.
 */
internal class PracticeAttempt {
    var solutionShown: Boolean = false
        private set
    var recorded: Boolean = false
        private set

    fun showSolution() {
        solutionShown = true
    }

    /** Value to pass to `PracticeSession.record`, or null if already recorded. */
    fun complete(): Boolean? {
        if (recorded) return null
        recorded = true
        return !solutionShown
    }

    fun fail(): Boolean? {
        if (recorded) return null
        recorded = true
        return false
    }

    fun abandonAfterSolution(): Boolean? {
        if (recorded || !solutionShown) return null
        recorded = true
        return false
    }
}

/** Board shapes by practice difficulty: Easy smallest/most givens. */
internal fun practiceKenKenShape(difficulty: BoutDifficulty): Pair<Int, com.imkks.pidangal.games.puzzle.KenKenDifficulty> =
    when (difficulty) {
        BoutDifficulty.EASY -> 4 to com.imkks.pidangal.games.puzzle.KenKenDifficulty.EASY
        BoutDifficulty.STANDARD -> 5 to com.imkks.pidangal.games.puzzle.KenKenDifficulty.MEDIUM
        BoutDifficulty.HARD -> 6 to com.imkks.pidangal.games.puzzle.KenKenDifficulty.HARD
    }

internal fun practiceSudokuShape(
    difficulty: BoutDifficulty,
    mini: Boolean,
): Pair<SudokuSize, SudokuDifficulty> = if (mini) {
    when (difficulty) {
        BoutDifficulty.EASY -> SudokuSize.FOUR to SudokuDifficulty.EASY
        BoutDifficulty.STANDARD -> SudokuSize.FOUR to SudokuDifficulty.HARD
        BoutDifficulty.HARD -> SudokuSize.SIX to SudokuDifficulty.MEDIUM
    }
} else {
    when (difficulty) {
        BoutDifficulty.EASY -> SudokuSize.FOUR to SudokuDifficulty.EASY
        BoutDifficulty.STANDARD -> SudokuSize.SIX to SudokuDifficulty.MEDIUM
        BoutDifficulty.HARD -> SudokuSize.NINE to SudokuDifficulty.MEDIUM
    }
}

/** Seedhi practice board size (square types); Flip uses [practiceFlipShape]. */
internal fun practiceSeedhiSize(type: String, difficulty: BoutDifficulty): Int = when (type) {
    "queens" -> when (difficulty) {
        BoutDifficulty.EASY -> 4
        BoutDifficulty.STANDARD -> 5
        BoutDifficulty.HARD -> 6
    }
    "tango" -> when (difficulty) {
        BoutDifficulty.EASY, BoutDifficulty.STANDARD -> 4
        BoutDifficulty.HARD -> 6
    }
    "zip" -> when (difficulty) {
        BoutDifficulty.EASY -> 4
        BoutDifficulty.STANDARD -> 5
        BoutDifficulty.HARD -> 6
    }
    "sudoku_mini" -> practiceSudokuShape(difficulty, mini = true).first.size
    else -> 4
}

internal fun practiceFlipShape(difficulty: BoutDifficulty): Pair<Int, Int> = when (difficulty) {
    BoutDifficulty.EASY -> 3 to 4 // 6 pairs
    BoutDifficulty.STANDARD -> 4 to 4 // 8 pairs
    BoutDifficulty.HARD -> 4 to 5 // 10 pairs
}

/** (constraints, givens): Easy keeps the most clues on the board. */
internal fun practiceTangoTargets(size: Int, difficulty: BoutDifficulty): Pair<Int, Int> =
    when (difficulty) {
        BoutDifficulty.EASY -> TangoGenerator.targetsFor(size, difficulty = 1)
        BoutDifficulty.STANDARD -> TangoGenerator.targetsFor(size, difficulty = 2)
        BoutDifficulty.HARD -> TangoGenerator.targetsFor(size, difficulty = 3)
    }

/** More waypoints = gentler Zip. */
internal fun practiceZipWaypoints(size: Int, difficulty: BoutDifficulty): Int = when (difficulty) {
    BoutDifficulty.EASY -> ZipGenerator.waypointsFor(size, difficulty = 1)
    BoutDifficulty.STANDARD -> ZipGenerator.waypointsFor(size, difficulty = 3)
    BoutDifficulty.HARD -> ZipGenerator.waypointsFor(size, difficulty = 5)
}

/**
 * CrossMath per-line status, rows then columns: true = complete and
 * balances, false = complete but wrong, null = still has a blank.
 */
internal fun practiceCrossMathLineStatus(
    puzzle: CrossMathPuzzle,
    fill: List<Int?>,
): List<Boolean?> = CrossMathEngine.equations(puzzle).map { eq ->
    val a = fill[eq.aIndex]
    val b = fill[eq.bIndex]
    val c = fill[eq.cIndex]
    if (a == null || b == null || c == null) null else eq.op.apply(a, b) == c
}

/**
 * CrossMath hint: first blank that is empty or wrong, with its value.
 * Prefers a value forced by a completed line (the teachable one);
 * falls back to the solution value. Null when already solved.
 */
internal fun practiceCrossMathHint(
    puzzle: CrossMathPuzzle,
    fill: List<Int?>,
): Pair<Int, Int>? {
    val wrongOrEmpty = puzzle.blankIndices.filter { fill[it] != puzzle.solution[it] }
    if (wrongOrEmpty.isEmpty()) return null
    val forced = wrongOrEmpty.firstOrNull { CrossMathEngine.forcedValue(puzzle, fill, it) != null }
    val index = forced ?: wrongOrEmpty.first()
    return index to puzzle.solution[index]
}

/**
 * Grid hint (Sudoku / KenKen): first non-given cell that is empty or
 * wrong. [givens] uses 0 for blanks. Null when the grid matches.
 */
internal fun practiceGridHint(solution: List<Int>, grid: List<Int>, givens: List<Int>): Int? =
    grid.indices.firstOrNull { givens[it] == 0 && grid[it] != solution[it] }

/**
 * Math Maze hint: step one tile along the intended path. If the player
 * diverged, rewind to the longest shared prefix first, then step —
 * the hint never leaves them on a dead branch.
 */
internal fun practiceMazeHintPath(puzzle: MathMazePuzzle, path: List<Int>): List<Int> {
    var common = 0
    while (common < path.size && common < puzzle.intendedPath.size &&
        path[common] == puzzle.intendedPath[common]
    ) {
        common++
    }
    val base = if (common == 0) listOf(puzzle.start) else path.take(common)
    return if (base.size < puzzle.intendedPath.size) {
        base + puzzle.intendedPath[base.size]
    } else {
        base
    }
}

/** Zip hint: same rewind-then-step along the stored solution. */
internal fun practiceZipHintPath(puzzle: ZipPuzzle, path: List<Cell>): List<Cell> {
    var common = 0
    while (common < path.size && common < puzzle.solution.size &&
        path[common] == puzzle.solution[common]
    ) {
        common++
    }
    val base = if (common == 0) listOf(puzzle.startCell) else path.take(common)
    return if (base.size < puzzle.solution.size) base + puzzle.solution[base.size] else base
}

/**
 * Queens hint: remove one wrong queen if any (teach by subtraction),
 * otherwise place the next solution queen. Returns the new queen set.
 */
internal fun practiceQueensHintQueens(puzzle: QueensPuzzle, queens: Set<Cell>): Set<Cell> {
    val wrong = puzzle.wrongQueens(queens)
    if (wrong.isNotEmpty()) return queens - wrong.first()
    val target = puzzle.hintCell(queens) ?: return queens
    return queens + target
}

/**
 * MindSnap hint: one lit tile not yet tapped (in SEQUENCE mode, the
 * next expected tile). Null when everything lit is already tapped.
 */
internal fun practiceMindSnapHint(round: MindSnapRound, taps: List<Int>): Int? =
    when (round.mode) {
        MindSnapMode.GRID -> round.litCells.firstOrNull { it !in taps }
        MindSnapMode.SEQUENCE -> {
            var next = 0
            for (tap in taps.distinct()) {
                if (next < round.litCells.size && tap == round.litCells[next]) next++
            }
            round.litCells.getOrNull(next)
        }
    }

/** Pinball hint: the half of the exit slots that contains the exit. */
internal fun practicePinballHintHalf(round: PinballRound): IntRange {
    val cols = round.config.columns
    val mid = cols / 2
    return if (round.exitColumn < mid) 0 until mid else mid until cols
}

/**
 * Hex winning connection: a shortest own-stone path from [player]'s
 * start edge to their far edge, or empty if not connected. This is
 * what gets highlighted gold when a connection is made.
 */
internal fun practiceHexConnectionPath(
    size: Int,
    cells: List<HexCell>,
    player: HexPlayer,
): List<Int> {
    val own = if (player == HexPlayer.FIRST) HexCell.FIRST else HexCell.SECOND
    val parent = IntArray(size * size) { -2 }
    val queue = ArrayDeque<Int>()
    for (i in 0 until size) {
        val start = if (player == HexPlayer.FIRST) i else i * size
        if (cells[start] == own && parent[start] == -2) {
            parent[start] = -1
            queue.add(start)
        }
    }
    while (queue.isNotEmpty()) {
        val cell = queue.removeFirst()
        val row = cell / size
        val col = cell % size
        val reached = if (player == HexPlayer.FIRST) row == size - 1 else col == size - 1
        if (reached) {
            val path = mutableListOf<Int>()
            var cur = cell
            while (cur != -1) {
                path.add(cur)
                cur = parent[cur]
            }
            return path.reversed()
        }
        for (next in HexEngine.neighbours(size, cell)) {
            if (parent[next] == -2 && cells[next] == own) {
                parent[next] = cell
                queue.add(next)
            }
        }
    }
    return emptyList()
}

/**
 * Hex solution route: a cheapest connection route for [player] through
 * own stones (free) and empty cells (cost 1); opponent stones are
 * walls. 0-1 BFS. Empty only if fully sealed off (opponent connected).
 */
internal fun practiceHexRoute(
    size: Int,
    cells: List<HexCell>,
    player: HexPlayer,
): List<Int> {
    val own = if (player == HexPlayer.FIRST) HexCell.FIRST else HexCell.SECOND
    val blocked = if (player == HexPlayer.FIRST) HexCell.SECOND else HexCell.FIRST
    val dist = IntArray(size * size) { Int.MAX_VALUE }
    val parent = IntArray(size * size) { -2 }
    val deque = ArrayDeque<Int>()
    for (i in 0 until size) {
        val start = if (player == HexPlayer.FIRST) i else i * size
        if (cells[start] == blocked) continue
        val cost = if (cells[start] == own) 0 else 1
        if (cost < dist[start]) {
            dist[start] = cost
            parent[start] = -1
            if (cost == 0) deque.addFirst(start) else deque.addLast(start)
        }
    }
    while (deque.isNotEmpty()) {
        val cell = deque.removeFirst()
        for (next in HexEngine.neighbours(size, cell)) {
            if (cells[next] == blocked) continue
            val step = if (cells[next] == own) 0 else 1
            val nextDist = dist[cell] + step
            if (nextDist < dist[next]) {
                dist[next] = nextDist
                parent[next] = cell
                if (step == 0) deque.addFirst(next) else deque.addLast(next)
            }
        }
    }
    var best = -1
    var bestDist = Int.MAX_VALUE
    for (i in 0 until size) {
        val end = if (player == HexPlayer.FIRST) (size - 1) * size + i else i * size + (size - 1)
        if (dist[end] < bestDist) {
            bestDist = dist[end]
            best = end
        }
    }
    if (best == -1 || bestDist == Int.MAX_VALUE) return emptyList()
    val path = mutableListOf<Int>()
    var cur = best
    while (cur != -1) {
        path.add(cur)
        cur = parent[cur]
    }
    return path.reversed()
}

/**
 * Hex hint: the empty cell that most shortens the side-to-move's
 * connection (ties: most lengthens the opponent's, then centre).
 * Deterministic; takes an immediate winning move when one exists.
 * Null when the game is finished or the board is full.
 */
internal fun practiceHexHintCell(state: HexState): Int? {
    if (state.winner != null) return null
    val me = state.toMove
    val opponent = me.opponent
    var best: Int? = null
    var bestScore = Double.NEGATIVE_INFINITY
    val cells = state.cells.toMutableList()
    val centre = (state.size - 1) / 2.0
    for (index in cells.indices) {
        if (cells[index] != HexCell.EMPTY) continue
        cells[index] = if (me == HexPlayer.FIRST) HexCell.FIRST else HexCell.SECOND
        val ownDistance = HexEngine.connectionDistance(state.size, cells, me)
        val opponentDistance = HexEngine.connectionDistance(state.size, cells, opponent)
        cells[index] = HexCell.EMPTY
        val row = index / state.size
        val col = index % state.size
        val centrality = -(abs(row - centre) + abs(col - centre)) * 0.01
        val score = -3.0 * ownDistance.coerceAtMost(state.size) +
            2.2 * opponentDistance.coerceAtMost(state.size) + centrality
        if (score > bestScore) {
            bestScore = score
            best = index
        }
    }
    return best
}
