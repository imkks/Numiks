package com.imkks.pidangal.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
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
import com.imkks.pidangal.data.PiRepository
import com.imkks.pidangal.data.PiSettings
import com.imkks.pidangal.data.SeedhiProgress
import com.imkks.pidangal.design.*
import com.imkks.pidangal.games.drills.*
import com.imkks.pidangal.games.puzzle.SudokuDifficulty
import com.imkks.pidangal.games.puzzle.SudokuEngine
import com.imkks.pidangal.games.puzzle.SudokuSize
import com.imkks.pidangal.games.seedhi.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs

internal fun SeedhiProgress.toState() = SeedhiState(
    level = level, puzzleIdx = puzzleIdx, combo = combo,
    hintsUsed = hintsUsed, skipsDate = skipsDate, skipsUsed = skipsUsed,
    lastSolveDate = lastSolveDate,
)

internal fun SeedhiState.toProgress() = SeedhiProgress(
    level = level, puzzleIdx = puzzleIdx, combo = combo,
    skipsDate = skipsDate, skipsUsed = skipsUsed,
    hintsUsed = hintsUsed, lastSolveDate = lastSolveDate,
)

@Composable
internal fun SeedhiScreen(repo: PiRepository, progress: SeedhiProgress?, pies: Int, settings: PiSettings) {
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf(false) }
    var drills by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val state = (progress ?: SeedhiProgress(level = 1, puzzleIdx = 0, combo = 0, skipsDate = "", skipsUsed = 0)).toState()
    val def = SeedhiLadder.levelDef(state.level)
    val today = LocalDate.now()

    if (drills) {
        DrillsScreen(repo, settings, onBack = { drills = false })
        return
    }
    if (playing) {
        SeedhiPlay(
            state = state, pies = pies, settings = settings,
            onBack = { playing = false },
            onSolved = {
                val res = SeedhiLadder.onSolve(state, today)
                scope.launch {
                    repo.updateSeedhi(res.state.toProgress())
                    repo.awardXp(res.xpKey, res.xpAwarded, "seedhi", null)
                    if (res.piesKey != null) repo.awardPies(res.piesKey, res.piesAwarded, "seedhi_club", null)
                    repo.qualifyStreak(com.imkks.pidangal.data.DateKeys.today())
                }
                message = "+${res.xpAwarded} XP" + if (res.clubCompleted) " · Club complete +${res.piesAwarded} Pies!" else ""
                playing = false
            },
            onSkip = {
                val res = SeedhiLadder.onSkip(state, today, pies)
                if (res.accepted) {
                    scope.launch {
                        if (res.piesSpent > 0) repo.spendPies(
                            "seedhi:skip:${state.level}:${state.puzzleIdx}:${System.currentTimeMillis()}",
                            res.piesSpent, "seedhi_skip", null)
                        repo.updateSeedhi(res.state.toProgress())
                        if (res.piesKey != null) repo.awardPies(res.piesKey, res.piesAwarded, "seedhi_club", null)
                    }
                    message = if (res.freeSkip) "Skipped (free)" else "Skipped (−${res.piesSpent} Pies)"
                    playing = false
                } else message = "Not enough Pies to skip"
            },
            onHint = {
                val res = SeedhiLadder.onHint(state, pies)
                if (res.accepted) {
                    scope.launch {
                        if (res.piesSpent > 0) repo.spendPies(
                            "seedhi:hint:${state.level}:${state.puzzleIdx}:${state.hintsUsed}",
                            res.piesSpent, "seedhi_hint", null)
                        repo.updateSeedhi(res.state.toProgress())
                    }
                    true
                } else { message = "Not enough Pies for a hint"; false }
            },
        )
        return
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(24.dp))
            SectionLabel("Pi Seedhi", color = MidnightArena.Violet)
            Spacer(Modifier.height(8.dp))
            Text("Seedhi chadho.", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                fontSize = 44.sp, color = MidnightArena.Text)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { StatChip("Club ${def.club}", icon = Icons.Filled.EmojiEvents, tint = MidnightArena.Violet) }
                item { StatChip("Combo ×${SeedhiLadder.comboMultiplier(SeedhiLadder.effectiveCombo(state, today) + 1)}",
                    icon = Icons.Filled.LocalFireDepartment, tint = MidnightArena.Lime) }
                item { PiesChip(pies) }
                item { StatChip("${SeedhiLadder.freeSkipsRemaining(state, today)} free skips",
                    icon = Icons.Filled.SkipNext, tint = MidnightArena.Cyan) }
            }
            if (message.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(message, color = MidnightArena.Lime, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(18.dp))
            GlassCard(Modifier.fillMaxWidth(), cornerRadius = 32.dp, borderColor = MidnightArena.Violet) {
                SectionLabel("Level ${state.level} · Puzzle ${state.puzzleIdx + 1} of ${SeedhiLadder.PUZZLES_PER_LEVEL}",
                    color = MidnightArena.Violet)
                Spacer(Modifier.height(8.dp))
                Text(def.type.displayName, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                    fontSize = 44.sp, color = MidnightArena.Text)
                Text("${def.rows}×${def.cols} · difficulty ${def.difficulty}" +
                    if (def.isClubFinale) " · club finale — 75 Pies" else "",
                    color = MidnightArena.Muted)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(SeedhiLadder.PUZZLES_PER_LEVEL) { i ->
                        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp))
                            .background(if (i < state.puzzleIdx) MidnightArena.Lime
                                else if (i == state.puzzleIdx) MidnightArena.Violet else MidnightArena.Elevated))
                    }
                }
                Spacer(Modifier.height(18.dp))
                PrimaryCta("Play ${def.type.displayName}", onClick = { playing = true },
                    modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(20.dp))
            SectionLabel("Journey")
            Spacer(Modifier.height(12.dp))
        }
        items(SeedhiLadder.levelDefs(maxOf(1, state.level - 2), 12)) { d ->
            val current = d.level == state.level
            val done = d.level < state.level
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 5.dp)) {
                Box(Modifier.size(48.dp).clip(CircleShape)
                    .background(when { current -> MidnightArena.Violet; done -> MidnightArena.Lime.copy(alpha = 0.2f); else -> MidnightArena.Card })
                    .border(1.dp, if (current) MidnightArena.Violet else MidnightArena.Border, CircleShape),
                    contentAlignment = Alignment.Center) {
                    if (done) Icon(Icons.Filled.Check, null, tint = MidnightArena.Lime)
                    else Text("${d.level}", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        color = if (current) Color.White else MidnightArena.Muted, fontSize = 18.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Level ${d.level} · ${d.type.displayName}",
                        color = if (current) MidnightArena.Text else MidnightArena.Muted,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
                    Text("Club ${d.club}" + if (d.isClubFinale) " · finale +75 Pies" else "",
                        color = MidnightArena.Faint, fontSize = 12.sp)
                }
                if (current) StatChip("You are here", tint = MidnightArena.Violet)
            }
        }
        item {
            Spacer(Modifier.height(20.dp))
            GlassCard(Modifier.fillMaxWidth(), onClick = { drills = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))
                        .background(MidnightArena.Lime.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.FitnessCenter, null, tint = MidnightArena.Lime)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Akhada Drills", fontWeight = FontWeight.Bold, fontSize = 19.sp, color = MidnightArena.Text)
                        Text("Tables, squares, HCF, percentages… 20-question sets", color = MidnightArena.Muted, fontSize = 13.sp)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = MidnightArena.Muted)
                }
            }
        }
    }
}

@Composable
private fun SeedhiPlay(
    state: SeedhiState, pies: Int, settings: PiSettings,
    onBack: () -> Unit, onSolved: () -> Unit, onSkip: () -> Unit, onHint: () -> Boolean,
) {
    val def = SeedhiLadder.levelDef(state.level)
    val seed = SeedhiLadder.currentPuzzleSeed(state)
    var hintTick by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding()) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MidnightArena.Text) }
            Column(Modifier.weight(1f)) {
                Text(def.type.displayName, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MidnightArena.Text)
                Text("Level ${state.level} · puzzle ${state.puzzleIdx + 1}/${SeedhiLadder.PUZZLES_PER_LEVEL}",
                    color = MidnightArena.Muted, fontSize = 13.sp)
            }
            PiesChip(pies)
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.weight(1f)) {
            when (def.type) {
                SeedhiPuzzleType.QUEENS -> QueensPlay(def, seed, hintTick, onSolved)
                SeedhiPuzzleType.TANGO -> TangoPlay(def, seed, hintTick, onSolved)
                SeedhiPuzzleType.ZIP -> ZipPlay(def, seed, hintTick, onSolved)
                SeedhiPuzzleType.SUDOKU_MINI -> SudokuMiniPlay(def, seed, hintTick, onSolved)
                SeedhiPuzzleType.FLIP_MATCH -> FlipPlay(def, seed, onSolved)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryCta(
                text = "Hint" + if (SeedhiLadder.nextHintCost(state) == 0) " (free)" else " (${SeedhiLadder.nextHintCost(state)} Pies)",
                onClick = { if (onHint()) hintTick++ }, modifier = Modifier.weight(1f))
            SecondaryCta(
                text = "Skip" + if (SeedhiLadder.nextSkipCost(state, LocalDate.now()) == 0) " (free)"
                    else " (${SeedhiLadder.nextSkipCost(state, LocalDate.now())} Pies)",
                onClick = onSkip, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
    }
}

private val REGION_COLORS = listOf(
    Color(0xFF7C3AED), Color(0xFF22D3EE), Color(0xFFF59E0B), Color(0xFFFB7185),
    Color(0xFF2DD4BF), Color(0xFFA3E635), Color(0xFF818CF8), Color(0xFFF472B6),
)

@Composable
private fun QueensPlay(def: SeedhiLevelDef, seed: Long, hintTick: Int, onSolved: () -> Unit) {
    val puzzle = remember { QueensGenerator.generate(def.gridSize, seed) }
    var queens by remember { mutableStateOf<Set<Cell>>(emptySet()) }
    var hinted by remember { mutableStateOf<Set<Cell>>(emptySet()) }
    LaunchedEffect(hintTick) {
        if (hintTick > 0) puzzle.solution.firstOrNull { it !in queens }?.let { hinted = hinted + it }
    }
    val check = puzzle.check(queens)
    Column {
        Text("One queen per row, column & colour region. Queens can't touch, even diagonally.",
            color = MidnightArena.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in 0 until def.gridSize) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until def.gridSize) {
                        val cell = Cell(r, c)
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                            .background(REGION_COLORS[puzzle.regionAt(cell) % REGION_COLORS.size].copy(alpha = 0.28f))
                            .border(1.dp, if (cell in hinted) MidnightArena.Lime else MidnightArena.Border, RoundedCornerShape(10.dp))
                            .clickable {
                                queens = if (cell in queens) queens - cell else queens + cell
                                if (puzzle.check(queens).complete) onSolved()
                            }, contentAlignment = Alignment.Center) {
                            if (cell in queens) Text("♛", fontSize = 28.sp, color = MidnightArena.Text)
                            else if (cell in hinted) Text("·", fontSize = 28.sp, color = MidnightArena.Lime)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("${queens.size}/${def.gridSize} queens" +
            if (check.problem != null) " · conflict!" else "",
            color = if (check.problem != null) MidnightArena.Rose else MidnightArena.Muted)
    }
}

@Composable
private fun TangoPlay(def: SeedhiLevelDef, seed: Long, hintTick: Int, onSolved: () -> Unit) {
    val puzzle = remember { TangoGenerator.generate(def.gridSize, seed) }
    var grid by remember { mutableStateOf(puzzle.startGrid()) }
    LaunchedEffect(hintTick) {
        if (hintTick > 0) {
            outer@ for (r in 0 until def.gridSize) for (c in 0 until def.gridSize) {
                if (grid[r][c] == null) {
                    grid = grid.mapIndexed { rr, row -> row.mapIndexed { cc, v ->
                        if (rr == r && cc == c) puzzle.solution[r][c] else v } }
                    break@outer
                }
            }
        }
    }
    Column {
        Text("Fill ☀/☾ — equal numbers per row & column, never three in a row. = same, × different.",
            color = MidnightArena.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in 0 until def.gridSize) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until def.gridSize) {
                        val given = puzzle.givens.containsKey(Cell(r, c))
                        val v = grid[r][c]
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                            .background(if (given) MidnightArena.Elevated else MidnightArena.Card)
                            .border(1.dp, MidnightArena.Border, RoundedCornerShape(10.dp))
                            .clickable(enabled = !given) {
                                val next = when (v) { null -> TangoCell.SUN; TangoCell.SUN -> TangoCell.MOON; TangoCell.MOON -> null }
                                grid = grid.mapIndexed { rr, row -> row.mapIndexed { cc, old ->
                                    if (rr == r && cc == c) next else old } }
                                if (puzzle.check(grid).complete) onSolved()
                            }, contentAlignment = Alignment.Center) {
                            Text(v?.glyph ?: "", fontSize = 26.sp,
                                color = if (v == TangoCell.SUN) MidnightArena.Gold else MidnightArena.Cyan)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val check = puzzle.check(grid)
        Text(if (check.problem != null) "Rule broken — adjust a cell" else "Tap a cell: ☀ → ☾ → empty",
            color = if (check.problem != null) MidnightArena.Rose else MidnightArena.Muted, fontSize = 13.sp)
    }
}

@Composable
private fun ZipPlay(def: SeedhiLevelDef, seed: Long, hintTick: Int, onSolved: () -> Unit) {
    val puzzle = remember { ZipGenerator.generate(def.gridSize, seed) }
    var path by remember { mutableStateOf(listOf(puzzle.startCell)) }
    Column {
        Text("Draw one path through every cell, hitting numbers in order.",
            color = MidnightArena.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in 0 until def.gridSize) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until def.gridSize) {
                        val cell = Cell(r, c)
                        val wp = puzzle.waypointAt(cell)
                        val inPath = cell in path
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                            .background(when {
                                cell == path.last() -> MidnightArena.Lime.copy(alpha = 0.35f)
                                inPath -> MidnightArena.Violet.copy(alpha = 0.35f)
                                else -> MidnightArena.Card
                            })
                            .border(1.dp, if (wp != null) MidnightArena.Gold else MidnightArena.Border, RoundedCornerShape(10.dp))
                            .clickable {
                                val last = path.last()
                                val adjacent = abs(last.row - r) + abs(last.col - c) == 1
                                when {
                                    cell == last && path.size > 1 -> path = path.dropLast(1)
                                    adjacent && cell !in path -> {
                                        path = path + cell
                                        if (puzzle.check(path).complete) onSolved()
                                    }
                                }
                            }, contentAlignment = Alignment.Center) {
                            if (wp != null) Text("$wp", fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MidnightArena.Gold)
                            else if (inPath) Box(Modifier.size(10.dp).clip(CircleShape).background(MidnightArena.Text))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("${path.size}/${puzzle.cellCount} cells", color = MidnightArena.Muted,
                modifier = Modifier.weight(1f))
            Text("Undo", color = MidnightArena.Lime, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { if (path.size > 1) path = path.dropLast(1) }.padding(4.dp))
            Text("Restart", color = MidnightArena.Rose, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { path = listOf(puzzle.startCell) }.padding(4.dp))
        }
    }
}

@Composable
private fun SudokuMiniPlay(def: SeedhiLevelDef, seed: Long, hintTick: Int, onSolved: () -> Unit) {
    val size = if (def.gridSize <= 4) SudokuSize.SIX else SudokuSize.SIX
    val puzzle = remember { SudokuEngine.generate(size, SudokuDifficulty.EASY, seed) }
    var grid by remember { mutableStateOf(puzzle.givens) }
    var selected by remember { mutableIntStateOf(-1) }
    LaunchedEffect(hintTick) {
        if (hintTick > 0) {
            val i = grid.indices.firstOrNull { grid[it] == 0 }
            if (i != null) grid = grid.toMutableList().also { it[i] = puzzle.solution[i] }
        }
    }
    Column {
        Text("Sudoku Mini 6×6 — 1–6 in every row, column & box.", color = MidnightArena.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in 0 until 6) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until 6) {
                        val i = r * 6 + c
                        val given = puzzle.isGiven(i)
                        Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                            .background(if (i == selected) MidnightArena.Lime.copy(alpha = 0.18f) else MidnightArena.Card)
                            .border(1.dp, MidnightArena.Border, RoundedCornerShape(10.dp))
                            .clickable { if (!given) selected = i }, contentAlignment = Alignment.Center) {
                            if (grid[i] != 0) Text("${grid[i]}", fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold, fontSize = 26.sp,
                                color = if (given) MidnightArena.Muted else MidnightArena.Lime)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            for (d in 1..6) {
                Box(Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(14.dp))
                    .background(MidnightArena.Card).border(1.dp, MidnightArena.Border, RoundedCornerShape(14.dp))
                    .clickable {
                        if (selected >= 0) {
                            grid = grid.toMutableList().also { it[selected] = d }
                            if (grid == puzzle.solution) onSolved()
                        }
                    }, contentAlignment = Alignment.Center) {
                    Text("$d", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = 24.sp, color = MidnightArena.Text)
                }
            }
        }
    }
}

@Composable
private fun FlipPlay(def: SeedhiLevelDef, seed: Long, onSolved: () -> Unit) {
    val game = remember { FlipMatchGame(def.pairs, seed) }
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val symbols = listOf("π", "★", "◆", "●", "▲", "■", "♥", "♠", "♣", "♦", "✿", "☀")
    Column {
        Text("Flip two cards — match all ${def.pairs} pairs.", color = MidnightArena.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        key(tick) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (r in 0 until def.rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        for (c in 0 until def.cols) {
                            val i = r * def.cols + c
                            val faceUp = game.isFaceUp(i)
                            Box(Modifier.weight(1f).aspectRatio(0.8f).clip(RoundedCornerShape(14.dp))
                                .background(if (faceUp) MidnightArena.Violet.copy(alpha = 0.3f) else MidnightArena.Card)
                                .border(1.dp, if (faceUp) MidnightArena.Violet else MidnightArena.Border, RoundedCornerShape(14.dp))
                                .clickable(enabled = !busy) {
                                    val outcome = game.flip(i)
                                    tick++
                                    if (game.isWon) onSolved()
                                    else if (outcome == FlipOutcome.MISMATCH) busy = true
                                }, contentAlignment = Alignment.Center) {
                                Text(if (faceUp) symbols[game.deck[i] % symbols.size] else "?",
                                    fontSize = 28.sp, fontWeight = FontWeight.Bold,
                                    color = if (faceUp) MidnightArena.Text else MidnightArena.Faint)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Moves: ${game.moves} · pairs ${game.matchedPairs}/${def.pairs}", color = MidnightArena.Muted)
    }
    LaunchedEffect(busy) {
        if (busy) { delay(800); game.resolveMismatch(); busy = false; tick++ }
    }
}

@Composable
internal fun DrillsScreen(repo: PiRepository, settings: PiSettings, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var family by remember { mutableStateOf<DrillFamily?>(null) }
    var difficulty by remember { mutableIntStateOf(1) }
    var summary by remember { mutableStateOf<DrillSummary?>(null) }

    if (family != null && summary == null) {
        DrillPlay(family!!, difficulty, settings,
            onBack = { family = null },
            onDone = { sum ->
                summary = sum
                scope.launch {
                    repo.awardXp("drill:${family!!.name}:${System.currentTimeMillis() / 60000}",
                        sum.correct * 2, "drill", family!!.name)
                    repo.qualifyStreak(com.imkks.pidangal.data.DateKeys.today())
                }
            })
        return
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MidnightArena.Text) }
                Column {
                    Text("Akhada Drills", fontWeight = FontWeight.Bold, fontSize = 26.sp, color = MidnightArena.Text)
                    Text("20 questions · +2 XP per correct", color = MidnightArena.Muted, fontSize = 13.sp)
                }
            }
            if (summary != null) {
                Spacer(Modifier.height(16.dp))
                GlassCard(Modifier.fillMaxWidth(), borderColor = MidnightArena.Lime) {
                    SectionLabel("Drill complete", color = MidnightArena.Lime)
                    Spacer(Modifier.height(8.dp))
                    Text("${summary!!.correct}/${summary!!.attempted} correct · best streak ${summary!!.bestStreak}",
                        fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MidnightArena.Text)
                    Text("Accuracy ${"%.0f".format(summary!!.accuracy * 100)}% · avg ${"%.1f".format(summary!!.avgMs / 1000.0)}s",
                        color = MidnightArena.Muted)
                }
            }
            Spacer(Modifier.height(16.dp))
            SectionLabel("Difficulty")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in 1..3) {
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(50))
                        .background(if (difficulty == d) MidnightArena.Lime else MidnightArena.Card)
                        .border(1.dp, MidnightArena.Border, RoundedCornerShape(50))
                        .clickable { difficulty = d }.padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center) {
                        Text(listOf("Easy", "Medium", "Hard")[d - 1],
                            color = if (difficulty == d) MidnightArena.OnPrimary else MidnightArena.Muted,
                            fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            SectionLabel("Families")
            Spacer(Modifier.height(10.dp))
        }
        items(DrillFamily.entries) { fam ->
            GlassCard(Modifier.fillMaxWidth().padding(vertical = 5.dp),
                onClick = { summary = null; family = fam }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                        .background(MidnightArena.Lime.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.FitnessCenter, null, tint = MidnightArena.Lime)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(fam.displayName, fontWeight = FontWeight.Bold, color = MidnightArena.Text, fontSize = 17.sp)
                        Text(fam.description, color = MidnightArena.Muted, fontSize = 13.sp)
                    }
                    Icon(Icons.Filled.PlayCircle, null, tint = MidnightArena.Lime)
                }
            }
        }
    }
}

@Composable
private fun DrillPlay(family: DrillFamily, difficulty: Int, settings: PiSettings,
    onBack: () -> Unit, onDone: (DrillSummary) -> Unit) {
    val session = remember { DrillSession(DrillConfig(family, difficulty, DrillMode.Count(20), System.nanoTime())) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var input by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    var wrongTick by remember { mutableIntStateOf(0) }
    val sfx = rememberSfxPlayer(enabled = settings.soundOn)
    val haptics = rememberArenaHaptics(enabled = settings.hapticsOn)
    LaunchedEffect(Unit) {
        var last = System.nanoTime()
        while (true) {
            delay(50)
            val now = System.nanoTime()
            elapsed += (now - last) / 1_000_000
            last = now
        }
    }
    val q = session.currentQuestion
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding()) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MidnightArena.Text) }
            Column(Modifier.weight(1f)) {
                Text(family.displayName, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MidnightArena.Text)
                Text("Question ${session.attemptedCount + 1} of 20 · streak ${session.streak}",
                    color = MidnightArena.Muted, fontSize = 13.sp)
            }
            ComboChip(combo = session.streak)
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(progress = { session.attemptedCount / 20f },
            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
            color = MidnightArena.Lime, trackColor = MidnightArena.Elevated)
        Spacer(Modifier.weight(1f))
        key(tick) {
            Text(q.text, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                fontSize = if (q.text.length > 14) 48.sp else 68.sp, color = MidnightArena.Text,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(18.dp))
        Box(Modifier.width(220.dp).height(72.dp).align(Alignment.CenterHorizontally)
            .clip(RoundedCornerShape(24.dp)).background(MidnightArena.Card)
            .border(1.5.dp, MidnightArena.Lime.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
            .shake(wrongTick), contentAlignment = Alignment.Center) {
            Text(if (input.isEmpty()) " " else input, fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold, fontSize = 42.sp, color = MidnightArena.Text)
        }
        Spacer(Modifier.weight(1f))
        NumericKeypad(
            onDigit = { d ->
                input = (input + d).take(7)
                val v = input.toIntOrNull()
                if (v != null && (abs(v - q.answer) <= q.tolerance ||
                        input.removePrefix("-").length >= q.answer.toString().removePrefix("-").length)) {
                    val verdict = session.submit(v, elapsed)
                    if (verdict.correct) { sfx.correct(); haptics.correct() }
                    else { wrongTick++; sfx.wrong(); haptics.wrong() }
                    input = ""; tick++
                    if (session.isFinished) onDone(session.summary())
                }
            },
            onClear = { input = "" }, onBackspace = { input = input.dropLast(1) },
            hapticsEnabled = settings.hapticsOn,
        )
        Spacer(Modifier.height(14.dp))
    }
}
