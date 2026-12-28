package com.imkks.pidangal.feature

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imkks.pidangal.data.DateKeys
import com.imkks.pidangal.data.PiRepository
import com.imkks.pidangal.data.PiSettings
import com.imkks.pidangal.data.SeedhiProgress
import com.imkks.pidangal.design.*
import com.imkks.pidangal.domain.Economy
import com.imkks.pidangal.domain.Streak
import com.imkks.pidangal.games.drills.*
import com.imkks.pidangal.games.puzzle.SudokuEngine
import com.imkks.pidangal.games.seedhi.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
internal fun SeedhiScreen(
    repo: PiRepository,
    progress: SeedhiProgress?,
    pies: Int,
    settings: PiSettings,
    seenHowTo: Set<String> = emptySet(),
    onHowToSeen: (String) -> Unit = {},
    // Solo practice entry (lane 3): type id is queens/tango/zip/
    // sudoku_mini/flip_match. Practice never touches ladder progress,
    // hints or Pies — it only fires this callback; Root owns routing.
    onPracticeType: (String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf(false) }
    var drills by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var lastSkip by remember { mutableStateOf<SeedhiSkipResult?>(null) }
    var lastSkipSpendKey by remember { mutableStateOf("") }
    var replayDef by remember { mutableStateOf<SeedhiLevelDef?>(null) }
    var replayPuzzleIdx by remember { mutableIntStateOf(0) }
    var showAllCompleted by remember { mutableStateOf(false) }
    var completion by remember { mutableStateOf<SeedhiCompletion?>(null) }
    val persistedState = (progress ?: SeedhiProgress(level = 1, puzzleIdx = 0, combo = 0, skipsDate = "", skipsUsed = 0)).toState()
    var localState by remember(persistedState) { mutableStateOf(persistedState) }
    var localPies by remember(pies) { mutableIntStateOf(pies) }
    val state = localState
    val def = SeedhiLadder.levelDef(state.level)
    val today = LocalDate.now()

    // How-to: auto-show once per puzzle type before its first play; the
    // "?" buttons replay it any time. Locally-seen mirrors the callback so
    // the sheet never re-shows while the persisted set catches up.
    var locallySeenHowTo by remember { mutableStateOf<Set<String>>(emptySet()) }
    var manualHowTo by remember { mutableStateOf<SeedhiPuzzleType?>(null) }
    var autoHowTo by remember { mutableStateOf(false) }
    val seenHowToEffective = seenHowTo + locallySeenHowTo
    fun markHowToSeen(type: SeedhiPuzzleType) {
        val id = seedhiHowToId(type)
        if (id !in locallySeenHowTo) locallySeenHowTo = locallySeenHowTo + id
        onHowToSeen(id)
    }
    // Once-only solve/skip per play session (double-tap safe) and a
    // serialized write queue so hint/solve/skip/undo persistence can
    // never land out of order (e.g. undo overwritten by the skip write).
    val playGate = remember { SeedhiPlaySessionGate() }
    val replayGate = remember { SeedhiPlaySessionGate() }
    var writeJob by remember { mutableStateOf<Job?>(null) }
    fun enqueueWrite(block: suspend () -> Unit) {
        val previous = writeJob
        writeJob = scope.launch {
            previous?.join()
            block()
        }
    }
    fun startPlay() {
        message = ""
        completion = null
        lastSkip = null
        playGate.begin()
        playing = true
    }
    // Dialogs are emitted before the early returns below so the "?" sheet
    // also opens over the in-puzzle and replay screens.
    val manualType = manualHowTo
    if (manualType != null) {
        SeedhiHowToSheet(
            type = seedhiHowToId(manualType),
            typeName = manualType.displayName,
            onDismiss = { markHowToSeen(manualType); manualHowTo = null },
            onPractice = {
                markHowToSeen(manualType); manualHowTo = null
                onPracticeType(seedhiHowToId(manualType))
            },
        )
    }
    if (autoHowTo) {
        // Skip (X / backdrop) and PLAY both mark seen and proceed: the
        // sheet teaches, it never blocks.
        SeedhiHowToSheet(
            type = seedhiHowToId(def.type),
            typeName = def.type.displayName,
            onDismiss = { markHowToSeen(def.type); autoHowTo = false; startPlay() },
            onStart = { markHowToSeen(def.type); autoHowTo = false; startPlay() },
            onPractice = {
                markHowToSeen(def.type); autoHowTo = false
                onPracticeType(seedhiHowToId(def.type))
            },
        )
    }

    if (drills) {
        DrillsScreen(repo, settings, onBack = { drills = false })
        return
    }
    if (replayDef != null) {
        val activeReplay = replayDef!!
        LaunchedEffect(activeReplay.level, replayPuzzleIdx) { replayGate.begin() }
        SeedhiReplayPlay(
            def = activeReplay,
            puzzleIdx = replayPuzzleIdx,
            onBack = { replayDef = null },
            onHowTo = { manualHowTo = activeReplay.type },
            onSolved = {
                if (!replayGate.tryHandle()) {
                    // Double-tap Next / solve re-fire: advance once only.
                } else if (replayPuzzleIdx + 1 >= activeReplay.puzzles) {
                    message = "Level ${activeReplay.level} replayed ✓"
                    replayDef = null
                } else {
                    replayPuzzleIdx++
                }
            },
        )
        return
    }
    if (playing) {
        SeedhiPlay(
            state = state, pies = localPies, settings = settings,
            onBack = { playing = false },
            onHowTo = { manualHowTo = def.type },
            onSolved = {
                if (playGate.tryHandle()) {
                val res = SeedhiLadder.onSolve(state, today)
                localState = res.state
                lastSkip = null
                enqueueWrite {
                    val todayKey = DateKeys.today()
                    repo.updateSeedhi(res.state.toProgress())
                    repo.awardXp(res.xpKey, res.xpAwarded, "seedhi", null)
                    // Row 20: Club 1 solves pay Pies so hints/skips are
                    // affordable in week one. Stable per-puzzle key; the
                    // repository returns 0 if already paid.
                    if (def.club == 1) {
                        val earned = repo.awardSeedhiClub1SolvePies(
                            "seedhi:club1:${state.level}:${state.puzzleIdx}",
                        )
                        if (earned > 0) {
                            localPies += earned
                            val card = completion
                            if (card != null && card.level == state.level) {
                                completion = card.copy(pies = card.pies + earned)
                            }
                        }
                    }
                    if (res.piesKey != null) repo.awardPies(res.piesKey, res.piesAwarded, "seedhi_club", null)
                    repo.applySeedhiSolveToQuests(todayKey)
                    if (res.levelCompleted) repo.qualifyStreak(todayKey)
                }
                completion = SeedhiCompletion(
                    xp = res.xpAwarded, pies = res.piesAwarded,
                    level = state.level, levelCompleted = res.levelCompleted,
                    clubCompleted = res.clubCompleted,
                )
                message = ""
                playing = false
                }
            },
            onSkip = {
                val res = SeedhiLadder.onSkip(state, today, localPies)
                if (res.accepted && playGate.tryHandle()) {
                    val spendKey = "seedhi:skip:${state.level}:${state.puzzleIdx}:${System.currentTimeMillis()}"
                    localState = res.state
                    localPies -= res.piesSpent
                    lastSkip = if (!res.clubCompleted) res else null
                    lastSkipSpendKey = spendKey
                    enqueueWrite {
                        if (res.piesSpent > 0) repo.spendPies(spendKey, res.piesSpent, "seedhi_skip", null)
                        repo.updateSeedhi(res.state.toProgress())
                        if (res.piesKey != null) repo.awardPies(res.piesKey, res.piesAwarded, "seedhi_club", null)
                    }
                    message = if (res.freeSkip) "Skipped · free" else "Skipped · −${res.piesSpent} Pies"
                    playing = false
                    true
                } else if (res.accepted) {
                    true // repeat tap after the skip already handled
                } else {
                    message = "Not enough Pies"
                    false
                }
            },
            onHint = {
                // A hint tap queued behind the solving/skip tap must not
                // charge the NEXT puzzle (state has already advanced).
                if (playGate.isHandled()) {
                    false
                } else {
                val res = SeedhiLadder.onHint(localState, localPies)
                if (res.accepted) {
                    val hintIdx = localState.hintsUsed
                    localState = res.state
                    localPies -= res.piesSpent
                    enqueueWrite {
                        if (res.piesSpent > 0) repo.spendPies(
                            "seedhi:hint:${state.level}:${state.puzzleIdx}:$hintIdx",
                            res.piesSpent, "seedhi_hint", null,
                        )
                        repo.updateSeedhi(res.state.toProgress())
                    }
                    true
                } else {
                    message = "Not enough Pies"
                    false
                }
                }
            },
        )
        return
    }

    val liveCombo = SeedhiLadder.effectiveCombo(state, today)
    val liveMult = SeedhiLadder.comboMultiplier(liveCombo)
    val journeyStart = if (showAllCompleted) 1 else maxOf(1, state.level - 3)
    val journeyCount = (state.level + 8 - journeyStart + 1).coerceAtLeast(12)

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glyph(kind = GlyphKind.PATH, modifier = Modifier.size(44.dp), tint = MidnightArena.Violet)
                Spacer(Modifier.width(10.dp))
                Column {
                    SectionLabel("Pi Seedhi", color = MidnightArena.Violet)
                    Text(
                        "Seedhi chadho.", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = 40.sp, color = MidnightArena.Text,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                item { IconNumber(GlyphKind.TROPHY, "Club ${def.club}", tint = MidnightArena.Violet, fontSize = 19.sp) }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ComboFlame(combo = liveCombo, modifier = Modifier.height(30.dp))
                        if (liveCombo > 0) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "×$liveMult", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                                fontSize = 19.sp, color = MidnightArena.Lime,
                            )
                        }
                    }
                }
                item { IconNumber(GlyphKind.COIN, "$localPies", tint = MidnightArena.Gold, fontSize = 19.sp) }
                item {
                    IconNumber(
                        GlyphKind.BOLT, "${SeedhiLadder.freeSkipsRemaining(state, today)} free",
                        tint = MidnightArena.Cyan, fontSize = 19.sp,
                    )
                }
            }
            val doneCard = completion
            if (doneCard != null) {
                Spacer(Modifier.height(14.dp))
                GlassCard(Modifier.fillMaxWidth(), cornerRadius = 28.dp, borderColor = MidnightArena.Lime) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        VictoryBurst(
                            modifier = Modifier.size(120.dp),
                            animate = !LocalReducedMotion.current, victory = true,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            // Stars mark completion depth, not a performance grade:
                            // puzzle = 1, level clear = 2, club complete = 3.
                            val stars = when {
                                doneCard.clubCompleted -> 3
                                doneCard.levelCompleted -> 2
                                else -> 1
                            }
                            repeat(3) { i ->
                                Glyph(
                                    kind = GlyphKind.STAR, modifier = Modifier.size(34.dp),
                                    tint = if (i < stars) MidnightArena.Gold else MidnightArena.Faint,
                                )
                            }
                        }
                    }
                    Text(
                        when {
                            doneCard.clubCompleted -> "Club complete!"
                            doneCard.levelCompleted -> "Level ${doneCard.level} clear!"
                            else -> "Solved!"
                        },
                        fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 32.sp,
                        color = MidnightArena.Text, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        IconNumber(GlyphKind.BOLT, "+${doneCard.xp} XP", tint = MidnightArena.Lime, fontSize = 20.sp)
                        if (doneCard.pies > 0) {
                            Spacer(Modifier.width(20.dp))
                            IconNumber(GlyphKind.COIN, "+${doneCard.pies}", tint = MidnightArena.Gold, fontSize = 20.sp)
                        }
                    }
                }
            }
            if (message.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(message, color = MidnightArena.Lime, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    val undoable = lastSkip
                    if (undoable != null) {
                        TextButton(
                            onClick = {
                                localState = undoable.previousState
                                localPies += undoable.piesSpent
                                val refundKey = "seedhi:skip-undo:$lastSkipSpendKey"
                                lastSkip = null
                                enqueueWrite {
                                    repo.updateSeedhi(undoable.previousState.toProgress())
                                    if (undoable.piesSpent > 0) {
                                        repo.awardPies(refundKey, undoable.piesSpent, "seedhi_skip_undo", null)
                                    }
                                }
                                message = if (undoable.piesSpent > 0) "Skip undone · +${undoable.piesSpent} Pies"
                                else "Skip undone"
                            },
                        ) {
                            Text("Undo", color = MidnightArena.Gold, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            GlassCard(Modifier.fillMaxWidth(), cornerRadius = 32.dp, borderColor = MidnightArena.Violet) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GameMotif(gameId = seedhiMotifId(def.type), modifier = Modifier.size(84.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        SectionLabel("Level ${state.level}", color = MidnightArena.Violet)
                        Text(
                            def.type.displayName, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                            fontSize = 40.sp, color = MidnightArena.Text,
                        )
                        DifficultyDots(level = def.difficulty, modifier = Modifier.height(16.dp))
                    }
                    SeedhiHowToButton(def.type.displayName) { manualHowTo = def.type }
                }
                Spacer(Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    item {
                        IconNumber(
                            GlyphKind.TARGET,
                            "${(state.puzzleIdx + 1).coerceAtMost(def.puzzles)}/${def.puzzles} puzzles",
                            tint = MidnightArena.Text, fontSize = 18.sp,
                        )
                    }
                    item { IconNumber(GlyphKind.PATH, "${def.rows}×${def.cols}", tint = MidnightArena.Muted, fontSize = 18.sp) }
                    if (def.isClubFinale) {
                        item {
                            IconNumber(
                                GlyphKind.COIN, "+${Economy.SEEDHI_CLUB_COMPLETE_PIES}",
                                tint = MidnightArena.Gold, fontSize = 18.sp,
                            )
                        }
                    }
                    if (def.club == 1) {
                        item {
                            IconNumber(
                                GlyphKind.COIN, "+${Economy.SEEDHI_CLUB1_SOLVE_PIES}/solve",
                                tint = MidnightArena.Gold, fontSize = 18.sp,
                            )
                        }
                        item {
                            IconNumber(
                                GlyphKind.STAR, "${SeedhiLadder.freeHintsPerPuzzle(def.club)} free hints",
                                tint = MidnightArena.Cyan, fontSize = 18.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(def.puzzles) { i ->
                        Box(
                            Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (i < state.puzzleIdx) MidnightArena.Lime
                                    else if (i == state.puzzleIdx) MidnightArena.Violet else MidnightArena.Elevated,
                                ),
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                PrimaryCta(
                    "Play",
                    onClick = {
                        // First play of a type: teach first, then play.
                        // Replays of finished levels are never gated.
                        if (seedhiHowToId(def.type) !in seenHowToEffective) {
                            autoHowTo = true
                        } else {
                            startPlay()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                SecondaryCta(
                    "Practice · free",
                    onClick = { onPracticeType(seedhiHowToId(def.type)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                SectionLabel("Journey", modifier = Modifier.weight(1f))
                if (state.level > 4) {
                    Text(
                        if (showAllCompleted) "Recent" else "All levels",
                        color = MidnightArena.Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { showAllCompleted = !showAllCompleted }.padding(4.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        items(SeedhiLadder.levelDefs(journeyStart, journeyCount)) { d ->
            val current = d.level == state.level
            val done = d.level < state.level
            // Winding path: node swings left-centre-right as levels climb.
            val swing = listOf(0f, 0.32f, 0.58f, 0.32f)[(d.level - 1) % 4]
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                if (swing > 0f) Spacer(Modifier.weight(swing))
                PathNode(
                    state = when {
                        done -> PathNodeState.DONE
                        current -> PathNodeState.CURRENT
                        else -> PathNodeState.LOCKED
                    },
                    label = "${d.level}",
                    modifier = Modifier.size(64.dp)
                        .semantics {
                            contentDescription = "Level ${d.level}, ${d.type.displayName}" + when {
                                done -> ", done, tap to replay"
                                current -> ", current level"
                                else -> ", locked"
                            }
                        },
                    // No per-level star record exists — never invent one.
                    stars = 0,
                    onClick = if (done) {
                        { replayDef = d; replayPuzzleIdx = 0 }
                    } else null,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        d.type.displayName,
                        color = if (current) MidnightArena.Text else MidnightArena.Muted,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 16.sp,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DifficultyDots(level = d.difficulty, modifier = Modifier.height(12.dp))
                        if (d.isClubFinale) {
                            Spacer(Modifier.width(8.dp))
                            IconNumber(
                                GlyphKind.COIN, "+${Economy.SEEDHI_CLUB_COMPLETE_PIES}",
                                tint = MidnightArena.Gold, fontSize = 14.sp,
                            )
                        }
                        if (done) {
                            Spacer(Modifier.width(8.dp))
                            Text("Replay", color = MidnightArena.Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.weight(1f - swing))
            }
        }
        item {
            Spacer(Modifier.height(20.dp))
            // Free solo practice for every type, any time. Fires only the
            // callback — no ladder progress, hints or Pies are touched.
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(kind = GlyphKind.TARGET, modifier = Modifier.size(36.dp), tint = MidnightArena.Cyan)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Practice", fontFamily = BarlowCondensed,
                            fontWeight = FontWeight.Bold, fontSize = 24.sp,
                            color = MidnightArena.Text,
                        )
                        Text(
                            "Solo · free hints · no ladder",
                            color = MidnightArena.Muted, fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    IconNumber(GlyphKind.STAR, "FREE", tint = MidnightArena.Lime, fontSize = 17.sp)
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SeedhiPuzzleType.entries.forEach { type ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MidnightArena.Card)
                                .border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                                .clickable(role = Role.Button) {
                                    onPracticeType(seedhiHowToId(type))
                                }
                                .semantics {
                                    contentDescription = "Practice ${type.displayName}, free"
                                }
                                .padding(vertical = 10.dp, horizontal = 2.dp),
                        ) {
                            GameMotif(gameId = seedhiMotifId(type), modifier = Modifier.size(44.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(
                                when (type) {
                                    SeedhiPuzzleType.QUEENS -> "Queens"
                                    SeedhiPuzzleType.TANGO -> "Tango"
                                    SeedhiPuzzleType.ZIP -> "Zip"
                                    SeedhiPuzzleType.SUDOKU_MINI -> "Sudoku"
                                    SeedhiPuzzleType.FLIP_MATCH -> "Flip"
                                },
                                color = MidnightArena.Text, fontSize = 12.sp,
                                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            GlassCard(Modifier.fillMaxWidth(), onClick = { drills = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(kind = GlyphKind.DUMBBELL, modifier = Modifier.size(52.dp), tint = MidnightArena.Lime)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Akhada Drills", fontWeight = FontWeight.Bold, fontSize = 19.sp, color = MidnightArena.Text)
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            IconNumber(
                                GlyphKind.TARGET, "${DrillConfig.DEFAULT_QUESTION_COUNT} Qs",
                                tint = MidnightArena.Muted,
                            )
                            IconNumber(
                                GlyphKind.COIN, "+${Economy.DRILL_SET_PIES}/set",
                                tint = MidnightArena.Gold,
                            )
                        }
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
    onBack: () -> Unit, onHowTo: () -> Unit,
    onSolved: () -> Unit, onSkip: () -> Boolean, onHint: () -> Boolean,
) {
    BackHandler(onBack = onBack)
    val def = SeedhiLadder.levelDef(state.level)
    val seed = SeedhiLadder.currentPuzzleSeed(state)
    var hintTick by remember(state.level, state.puzzleIdx) { mutableIntStateOf(0) }
    var feedback by remember(state.level, state.puzzleIdx) { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding()) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MidnightArena.Text) }
            GameMotif(gameId = seedhiMotifId(def.type), modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(def.type.displayName, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MidnightArena.Text)
                Text(
                    "L${state.level} · ${(state.puzzleIdx + 1).coerceAtMost(def.puzzles)}/${def.puzzles}",
                    color = MidnightArena.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                )
            }
            SeedhiHowToButton(def.type.displayName, onHowTo)
            Spacer(Modifier.width(10.dp))
            IconNumber(GlyphKind.COIN, "$pies", tint = MidnightArena.Gold, fontSize = 19.sp)
        }
        Spacer(Modifier.height(8.dp))
        RuleSteps(seedhiRuleSteps(def.type))
        if (feedback.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(feedback, color = MidnightArena.Rose, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.weight(1f)) {
            key(state.level, state.puzzleIdx, seed) {
                when (def.type) {
                    SeedhiPuzzleType.QUEENS -> QueensPlay(def, seed, hintTick, onSolved)
                    SeedhiPuzzleType.TANGO -> TangoPlay(def, seed, hintTick, onSolved)
                    SeedhiPuzzleType.ZIP -> ZipPlay(def, seed, hintTick, onSolved)
                    SeedhiPuzzleType.SUDOKU_MINI -> SudokuMiniPlay(def, seed, hintTick, onSolved)
                    SeedhiPuzzleType.FLIP_MATCH -> FlipPlay(def, seed, hintTick, onSolved)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CoinActionButton(
                label = "Hint", kind = GlyphKind.STAR, cost = SeedhiLadder.nextHintCost(state),
                onClick = {
                    if (onHint()) {
                        feedback = ""
                        hintTick++
                    } else {
                        feedback = "Not enough Pies"
                    }
                },
                modifier = Modifier.weight(1f),
            )
            CoinActionButton(
                label = "Skip", kind = GlyphKind.BOLT,
                cost = SeedhiLadder.nextSkipCost(state, LocalDate.now()),
                onClick = {
                    // Insufficient Pies must say so here, in the puzzle —
                    // the ladder screen's message is not visible from here.
                    if (!onSkip()) feedback = "Not enough Pies"
                },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SeedhiReplayPlay(
    def: SeedhiLevelDef,
    puzzleIdx: Int,
    onBack: () -> Unit,
    onHowTo: () -> Unit,
    onSolved: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val seed = SeedhiLadder.puzzleSeed(def.level, puzzleIdx)
    var hintTick by remember(def.level, puzzleIdx) { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding()) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MidnightArena.Text) }
            GameMotif(gameId = seedhiMotifId(def.type), modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(def.type.displayName, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MidnightArena.Text)
                Text(
                    "Replay · L${def.level} · ${puzzleIdx + 1}/${def.puzzles}",
                    color = MidnightArena.Cyan, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                )
            }
            SeedhiHowToButton(def.type.displayName, onHowTo)
        }
        Spacer(Modifier.height(8.dp))
        RuleSteps(seedhiRuleSteps(def.type))
        Spacer(Modifier.height(14.dp))
        Box(Modifier.weight(1f)) {
            key(def.level, puzzleIdx, seed) {
                when (def.type) {
                    SeedhiPuzzleType.QUEENS -> QueensPlay(def, seed, hintTick, onSolved)
                    SeedhiPuzzleType.TANGO -> TangoPlay(def, seed, hintTick, onSolved)
                    SeedhiPuzzleType.ZIP -> ZipPlay(def, seed, hintTick, onSolved)
                    SeedhiPuzzleType.SUDOKU_MINI -> SudokuMiniPlay(def, seed, hintTick, onSolved)
                    SeedhiPuzzleType.FLIP_MATCH -> FlipPlay(def, seed, hintTick, onSolved)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CoinActionButton(
                label = "Hint", kind = GlyphKind.STAR, cost = 0,
                onClick = { hintTick++ }, modifier = Modifier.weight(1f),
            )
            SecondaryCta(
                text = "Next",
                onClick = onSolved,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PuzzleLoading(label: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = MidnightArena.Violet)
            Spacer(Modifier.height(12.dp))
            Text(label, color = MidnightArena.Muted, fontSize = 14.sp)
        }
    }
}

private val REGION_COLORS = listOf(
    Color(0xFF7C3AED), Color(0xFF22D3EE), Color(0xFFF59E0B), Color(0xFFFB7185),
    Color(0xFF2DD4BF), Color(0xFFA3E635), Color(0xFF818CF8), Color(0xFFF472B6),
)

@Composable
private fun QueensPlay(def: SeedhiLevelDef, seed: Long, hintTick: Int, onSolved: () -> Unit) {
    val puzzle by produceState<QueensPuzzle?>(null, def.gridSize, seed) {
        value = withContext(Dispatchers.Default) { QueensGenerator.generate(def.gridSize, seed) }
    }
    val active = puzzle
    if (active == null) {
        PuzzleLoading("${def.gridSize}×${def.gridSize}")
        return
    }
    var queens by remember(seed) { mutableStateOf<Set<Cell>>(emptySet()) }
    var hinted by remember(seed) { mutableStateOf<Set<Cell>>(emptySet()) }
    var appliedHints by remember(seed) { mutableIntStateOf(0) }
    var solvedFired by remember(seed) { mutableStateOf(false) }
    fun fireSolved() {
        if (!solvedFired) { solvedFired = true; onSolved() }
    }
    // Apply every paid hint, including taps made while the puzzle was
    // still generating (they collapse into one effect run on load).
    LaunchedEffect(hintTick) {
        while (appliedHints < hintTick && !solvedFired) {
            appliedHints++
            var next = queens
            val wrong = active.wrongQueens(next)
            if (wrong.isNotEmpty()) next = next - wrong.first()
            active.hintCell(next)?.let { target ->
                hinted = hinted + target
                next = next + target
            }
            queens = next
            // Removing the last wrong queen can itself solve the board
            // (hintCell then returns null) — still advance.
            if (active.check(next).isSolved) fireSolved()
        }
    }
    val check = active.check(queens)
    Column {
        Spacer(Modifier.height(2.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in 0 until def.gridSize) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until def.gridSize) {
                        val cell = Cell(r, c)
                        val isConflict = cell in check.conflictCells
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isConflict) MidnightArena.Rose.copy(alpha = 0.35f)
                                    else REGION_COLORS[active.regionAt(cell) % REGION_COLORS.size].copy(alpha = 0.28f),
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
                                .clickable(role = Role.Button) {
                                    val next = if (cell in queens) queens - cell else queens + cell
                                    queens = next
                                    if (active.check(next).isSolved) fireSolved()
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
                            if (cell in queens) Text(
                                "♛", fontSize = if (def.gridSize >= 8) 22.sp else 28.sp,
                                color = if (isConflict) MidnightArena.Rose else MidnightArena.Text,
                            ) else if (cell in hinted) Text("·", fontSize = 28.sp, color = MidnightArena.Lime)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "♛ ${queens.size}/${def.gridSize}" +
                if (check.problem != null) " · conflict!" else "",
            color = if (check.problem != null) MidnightArena.Rose else MidnightArena.Muted,
        )
    }
}

@Composable
private fun TangoPlay(def: SeedhiLevelDef, seed: Long, hintTick: Int, onSolved: () -> Unit) {
    val puzzle by produceState<TangoPuzzle?>(null, def.gridSize, def.difficulty, def.isSecondHalf, seed) {
        value = withContext(Dispatchers.Default) {
            val (targetConstraints, targetGivens) = TangoGenerator.targetsFor(def.gridSize, def.difficulty, def.isSecondHalf)
            TangoGenerator.generate(def.gridSize, seed, targetConstraints, targetGivens)
        }
    }
    val active = puzzle
    if (active == null) {
        PuzzleLoading("${def.gridSize}×${def.gridSize}")
        return
    }
    var grid by remember(seed) { mutableStateOf(active.startGrid()) }
    var appliedHints by remember(seed) { mutableIntStateOf(0) }
    var solvedFired by remember(seed) { mutableStateOf(false) }
    fun fireSolved() {
        if (!solvedFired) { solvedFired = true; onSolved() }
    }
    LaunchedEffect(hintTick) {
        while (appliedHints < hintTick && !solvedFired) {
            appliedHints++
            active.hintCell(grid)?.let { (cell, symbol) ->
                val nextGrid = grid.mapIndexed { rr, row ->
                    row.mapIndexed { cc, v -> if (rr == cell.row && cc == cell.col) symbol else v }
                }
                grid = nextGrid
                if (active.check(nextGrid).isSolved) fireSolved()
            }
        }
    }
    val check = active.check(grid)
    val n = def.gridSize
    Column {
        Spacer(Modifier.height(2.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 6.dp
            val cellSize = (maxWidth - gap * (n - 1)) / n
            val boardSide = cellSize * n + gap * (n - 1)
            Box(Modifier.size(boardSide).align(Alignment.Center)) {
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    for (r in 0 until n) {
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            for (c in 0 until n) {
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
                                        .clickable(enabled = !given) {
                                            val next = when (v) {
                                                null -> TangoCell.SUN
                                                TangoCell.SUN -> TangoCell.MOON
                                                TangoCell.MOON -> null
                                            }
                                            val nextGrid = grid.mapIndexed { rr, row ->
                                                row.mapIndexed { cc, old -> if (rr == r && cc == c) next else old }
                                            }
                                            grid = nextGrid
                                            if (active.check(nextGrid).isSolved) fireSolved()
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
                                        v?.glyph ?: "", fontSize = if (n >= 8) 20.sp else 26.sp,
                                        color = if (v == TangoCell.SUN) MidnightArena.Gold else MidnightArena.Cyan,
                                    )
                                }
                            }
                        }
                    }
                }
                // Render = and × constraint badges directly on shared borders between adjacent cells.
                val badgeSize = if (n >= 8) 18.dp else 22.dp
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
                                if (violated) MidnightArena.Rose else MidnightArena.Gold.copy(alpha = 0.7f),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (constraint.equal) "=" else "×",
                            fontSize = if (n >= 8) 11.sp else 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (violated) Color.White else MidnightArena.Gold,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val hintText = when (check.problem) {
            TangoProblem.CONSTRAINT_VIOLATED -> "= / × broken"
            TangoProblem.THREE_IN_A_LINE -> "Three in line!"
            TangoProblem.COUNT_EXCEEDED -> "Too many ☀/☾"
            TangoProblem.GIVEN_CHANGED, TangoProblem.WRONG_SIZE -> "Rule broken"
            null -> "Tap: ☀ → ☾ → ·"
        }
        Text(
            hintText,
            color = if (check.problem != null) MidnightArena.Rose else MidnightArena.Muted, fontSize = 13.sp,
        )
    }
}

@Composable
private fun ZipPlay(def: SeedhiLevelDef, seed: Long, hintTick: Int, onSolved: () -> Unit) {
    val puzzle by produceState<ZipPuzzle?>(null, def.gridSize, def.difficulty, def.isSecondHalf, seed) {
        value = withContext(Dispatchers.Default) {
            val waypoints = ZipGenerator.waypointsFor(def.gridSize, def.difficulty, def.isSecondHalf)
            ZipGenerator.generate(def.gridSize, seed, waypoints)
        }
    }
    val active = puzzle
    if (active == null) {
        PuzzleLoading("${def.gridSize}×${def.gridSize}")
        return
    }
    var path by remember(seed) { mutableStateOf(listOf(active.startCell)) }
    var appliedHints by remember(seed) { mutableIntStateOf(0) }
    var solvedFired by remember(seed) { mutableStateOf(false) }
    fun fireSolved() {
        if (!solvedFired) { solvedFired = true; onSolved() }
    }
    LaunchedEffect(hintTick) {
        while (appliedHints < hintTick && !solvedFired) {
            appliedHints++
            val directNext = active.hintNext(path)
            val nextPath = if (directNext != null) {
                path + directNext
            } else {
                // Rewind to longest matching prefix of solution and step forward one cell.
                var common = 0
                while (common < path.size && common < active.solution.size && path[common] == active.solution[common]) {
                    common++
                }
                val base = if (common == 0) listOf(active.startCell) else path.take(common)
                val step = active.hintNext(base)
                if (step != null) base + step else base
            }
            path = nextPath
            if (active.check(nextPath).isSolved) fireSolved()
        }
    }
    val check = active.check(path)
    Column {
        Spacer(Modifier.height(2.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in 0 until def.gridSize) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until def.gridSize) {
                        val cell = Cell(r, c)
                        val wp = active.waypointAt(cell)
                        val inPath = cell in path
                        val isHead = cell == path.last()
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        isHead && check.problem != null -> MidnightArena.Rose.copy(alpha = 0.35f)
                                        isHead -> MidnightArena.Lime.copy(alpha = 0.35f)
                                        inPath -> MidnightArena.Violet.copy(alpha = 0.35f)
                                        else -> MidnightArena.Card
                                    },
                                )
                                .border(
                                    if (wp != null) 1.5.dp else 1.dp,
                                    if (wp != null) MidnightArena.Gold else MidnightArena.Border,
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable {
                                    val last = path.last()
                                    val adjacent = abs(last.row - r) + abs(last.col - c) == 1
                                    when {
                                        cell == last && path.size > 1 -> path = path.dropLast(1)
                                        adjacent && cell !in path -> {
                                            val next = path + cell
                                            path = next
                                            if (active.check(next).isSolved) fireSolved()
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
                            if (wp != null) Text(
                                "$wp", fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold, fontSize = if (def.gridSize >= 8) 18.sp else 22.sp,
                                color = MidnightArena.Gold,
                            ) else if (inPath) Box(Modifier.size(10.dp).clip(CircleShape).background(MidnightArena.Text))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    check.problem == ZipProblem.WAYPOINT_OUT_OF_ORDER -> "Out of order — undo"
                    active.isDeadEnd(path) -> "Dead end — undo"
                    else -> "${path.size}/${active.cellCount}"
                },
                color = if (check.problem != null || active.isDeadEnd(path)) {
                    MidnightArena.Rose
                } else {
                    MidnightArena.Muted
                },
                modifier = Modifier.weight(1f),
            )
            Text(
                "Undo", color = MidnightArena.Lime, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { if (path.size > 1) path = path.dropLast(1) }.padding(6.dp),
            )
            Text(
                "Restart", color = MidnightArena.Rose, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { path = listOf(active.startCell) }.padding(6.dp),
            )
        }
    }
}

@Composable
private fun SudokuMiniPlay(def: SeedhiLevelDef, seed: Long, hintTick: Int, onSolved: () -> Unit) {
    val size = def.sudokuSize()
    val difficulty = def.sudokuDifficulty()
    val puzzle by produceState<com.imkks.pidangal.games.puzzle.SudokuPuzzle?>(null, size, difficulty, seed) {
        value = withContext(Dispatchers.Default) { SudokuEngine.generate(size, difficulty, seed) }
    }
    val active = puzzle
    if (active == null) {
        PuzzleLoading("${size.size}×${size.size}")
        return
    }
    val n = size.size
    var grid by remember(seed) { mutableStateOf(active.givens) }
    // Preselect the first blank so digit taps work immediately.
    var selected by remember(seed) { mutableIntStateOf(active.givens.indexOfFirst { it == 0 }) }
    var appliedHints by remember(seed) { mutableIntStateOf(0) }
    var solvedFired by remember(seed) { mutableStateOf(false) }
    fun fireSolved() {
        if (!solvedFired) { solvedFired = true; onSolved() }
    }
    val conflicts = remember(grid) { SudokuEngine.conflicts(grid, size) }
    LaunchedEffect(hintTick) {
        while (appliedHints < hintTick && !solvedFired) {
            appliedHints++
            val target = grid.indices.firstOrNull { grid[it] != active.solution[it] }
            if (target != null) {
                val next = grid.toMutableList().also { it[target] = active.solution[target] }
                grid = next
                if (SudokuEngine.isSolved(next, size)) fireSolved()
            }
        }
    }
    Column {
        IconNumber(
            GlyphKind.TARGET,
            "${n}×$n ${difficulty.name.lowercase().replaceFirstChar { it.uppercase() }}",
            tint = MidnightArena.Muted,
        )
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (r in 0 until n) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until n) {
                        val i = r * n + c
                        val given = active.isGiven(i)
                        val isConflict = i in conflicts
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                                .background(
                                    when {
                                        i == selected -> MidnightArena.Lime.copy(alpha = 0.22f)
                                        isConflict -> MidnightArena.Rose.copy(alpha = 0.20f)
                                        (r / size.boxRows + c / size.boxCols) % 2 == 0 -> MidnightArena.Card
                                        else -> MidnightArena.Surface
                                    },
                                )
                                .border(
                                    if (isConflict || i == selected) 1.5.dp else 1.dp,
                                    when {
                                        isConflict -> MidnightArena.Rose
                                        i == selected -> MidnightArena.Lime
                                        else -> MidnightArena.Border
                                    },
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable(role = Role.Button) { if (!given) selected = i }
                                .semantics {
                                    contentDescription = "Sudoku row ${r + 1} column ${c + 1}" + when {
                                        given -> ", given ${grid[i]}"
                                        grid[i] != 0 -> ", ${grid[i]}"
                                        else -> ", empty"
                                    } + if (isConflict) ", conflict" else ""
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (grid[i] != 0) Text(
                                "${grid[i]}", fontFamily = BarlowCondensed,
                                fontWeight = FontWeight.Bold, fontSize = if (n == 4) 32.sp else 26.sp,
                                color = when {
                                    isConflict -> MidnightArena.Rose
                                    given -> MidnightArena.Muted
                                    else -> MidnightArena.Lime
                                },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            for (d in 1..n) {
                Box(
                    Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(14.dp))
                        .background(MidnightArena.Card).border(1.dp, MidnightArena.Border, RoundedCornerShape(14.dp))
                        .clickable {
                            if (selected >= 0) {
                                val next = grid.toMutableList().also { it[selected] = d }
                                grid = next
                                if (SudokuEngine.isSolved(next, size)) fireSolved()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$d", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = 24.sp, color = MidnightArena.Text,
                    )
                }
            }
            Box(
                Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(14.dp))
                    .background(MidnightArena.Card).border(1.dp, MidnightArena.Border, RoundedCornerShape(14.dp))
                    .clickable {
                        if (selected >= 0) grid = grid.toMutableList().also { it[selected] = 0 }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("⌫", fontSize = 20.sp, color = MidnightArena.Rose, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun FlipPlay(def: SeedhiLevelDef, seed: Long, hintTick: Int, onSolved: () -> Unit) {
    val game = remember(def.pairs, seed) { FlipMatchGame(def.pairs, seed) }
    var tick by remember(seed) { mutableIntStateOf(0) }
    var busy by remember(seed) { mutableStateOf(false) }
    var hintedPair by remember(seed) { mutableStateOf<Set<Int>>(emptySet()) }
    val symbols = listOf("π", "★", "◆", "●", "▲", "■", "♥", "♠", "♣", "♦", "✿", "☀")

    var appliedHints by remember(seed) { mutableIntStateOf(0) }
    var solvedFired by remember(seed) { mutableStateOf(false) }
    fun fireSolved() {
        if (!solvedFired) { solvedFired = true; onSolved() }
    }
    LaunchedEffect(hintTick) {
        while (appliedHints < hintTick && !solvedFired) {
            appliedHints++
            // Repeat hints reveal a NEW pair, never re-charge the same one.
            val hintedSymbols = hintedPair.map { game.deck[it] }.toSet()
            game.hintPair(hintedSymbols)?.let { (a, b) ->
                hintedPair = hintedPair + a + b
            }
        }
    }

    Column {
        Spacer(Modifier.height(2.dp))
        key(tick, hintedPair) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (r in 0 until def.rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        for (c in 0 until def.cols) {
                            val i = r * def.cols + c
                            val faceUp = game.isFaceUp(i)
                            val isHinted = i in hintedPair && !game.isMatched(i)
                            Box(
                                Modifier.weight(1f).aspectRatio(0.8f).clip(RoundedCornerShape(14.dp))
                                    .background(
                                        when {
                                            faceUp -> MidnightArena.Violet.copy(alpha = 0.3f)
                                            isHinted -> MidnightArena.Lime.copy(alpha = 0.22f)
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
                                    .clickable(enabled = !busy) {
                                        val outcome = game.flip(i)
                                        if (outcome == FlipOutcome.MATCH || outcome == FlipOutcome.WON) {
                                            hintedPair = hintedPair.filterNot { game.isMatched(it) }.toSet()
                                        }
                                        tick++
                                        // Only the winning flip advances; taps on a
                                        // won board (IGNORED_WON) must not re-fire.
                                        if (outcome == FlipOutcome.WON) fireSolved()
                                        else if (outcome == FlipOutcome.MISMATCH) busy = true
                                    }
                                    .semantics {
                                        contentDescription = "Card row ${r + 1} column ${c + 1}" + when {
                                            game.isMatched(i) -> ", matched"
                                            faceUp -> ", face up"
                                            isHinted -> ", hinted pair"
                                            else -> ", face down"
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    if (faceUp || isHinted) symbols[game.deck[i] % symbols.size] else "?",
                                    fontSize = if (def.cols >= 6) 22.sp else 28.sp, fontWeight = FontWeight.Bold,
                                    color = when {
                                        faceUp -> MidnightArena.Text
                                        isHinted -> MidnightArena.Lime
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
        IconNumber(GlyphKind.STAR, "${game.matchedPairs}/${def.pairs} pairs · ${game.moves} moves", tint = MidnightArena.Muted)
    }
    LaunchedEffect(busy) {
        if (busy) {
            delay(def.flipMismatchDelayMs())
            game.resolveMismatch()
            busy = false
            tick++
        }
    }
}

@Composable
internal fun DrillsScreen(repo: PiRepository, settings: PiSettings, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val todayKey = remember { DateKeys.today() }
    var family by remember { mutableStateOf<DrillFamily?>(null) }
    var difficulty by remember { mutableIntStateOf(1) }
    var timedMode by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf<DrillSummary?>(null) }
    val persistedMsToday = if (settings.drillDate == todayKey) settings.drillMsToday else 0L
    var localMsToday by remember(persistedMsToday) { mutableLongStateOf(persistedMsToday) }
    val persistedSamples = remember(settings.drillSamplesEncoded) {
        DrillSampleCodec.decode(settings.drillSamplesEncoded)
    }
    var localSamples by remember(persistedSamples) { mutableStateOf(persistedSamples) }
    var streakQualifiedByDrill by remember { mutableStateOf(false) }
    var drillPiesEarned by remember { mutableStateOf<Int?>(null) }

    val recommendation = remember(localSamples, difficulty) {
        DrillInsights.recommend(localSamples, currentDifficulty = difficulty)
    }
    val statsByFamily = remember(localSamples) {
        DrillInsights.familyStats(localSamples).associateBy { it.family }
    }

    if (family != null && summary == null) {
        val mode = if (timedMode) DrillMode.Timed(DrillConfig.DEFAULT_DURATION_MS)
        else DrillMode.Count(DrillConfig.DEFAULT_QUESTION_COUNT)
        DrillPlay(
            family!!, difficulty, mode, settings,
            onBack = { family = null },
            onDone = { sum, records, sessionMs ->
                summary = sum
                drillPiesEarned = null
                val newSamples = records.map { it.toSample() }
                localSamples = (localSamples + newSamples).takeLast(com.imkks.pidangal.data.PiPrefs.MAX_STORED_DRILL_SAMPLES)
                localMsToday += sessionMs
                val thresholdMs = Streak.DRILL_MINUTES_TO_QUALIFY * 60_000L
                val qualifies = localMsToday >= thresholdMs
                streakQualifiedByDrill = qualifies
                scope.launch {
                    val encoded = DrillSampleCodec.encodeAll(newSamples)
                    val persistedTotal = repo.prefs?.recordDrillProgress(todayKey, sessionMs, encoded) ?: localMsToday
                    if (sum.correct > 0) {
                        repo.awardXp(
                            "drill:${family!!.name}:${System.currentTimeMillis() / 1000}",
                            sum.correct * 2, "drill", family!!.name,
                        )
                    }
                    if (persistedTotal >= thresholdMs) {
                        repo.qualifyStreak(todayKey)
                    }
                    // Row 21: a completed set pays Pies (daily cap in repo).
                    drillPiesEarned = if (sum.attempted > 0) {
                        repo.awardDrillSetPies(setKey = java.util.UUID.randomUUID().toString())
                    } else 0
                }
            },
        )
        return
    }

    val goalMs = Streak.DRILL_MINUTES_TO_QUALIFY * 60_000L
    val secToday = (localMsToday / 1000L).toInt()
    val goalReached = localMsToday >= goalMs

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MidnightArena.Text) }
                Glyph(kind = GlyphKind.DUMBBELL, modifier = Modifier.size(44.dp), tint = MidnightArena.Lime)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Akhada Drills", fontWeight = FontWeight.Bold, fontSize = 26.sp, color = MidnightArena.Text)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        IconNumber(GlyphKind.TARGET, "${DrillConfig.DEFAULT_QUESTION_COUNT} Qs", tint = MidnightArena.Muted)
                        IconNumber(GlyphKind.COIN, "+${Economy.DRILL_SET_PIES}/set", tint = MidnightArena.Gold)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuestRing(
                        fraction = (localMsToday.toFloat() / goalMs).coerceIn(0f, 1f),
                        kind = GlyphKind.FLAME, modifier = Modifier.size(56.dp),
                        done = goalReached,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            if (goalReached) "Streak goal met!" else "Today",
                            fontWeight = FontWeight.Bold, fontSize = 18.sp,
                            color = if (goalReached) MidnightArena.Lime else MidnightArena.Text,
                        )
                        IconNumber(
                            GlyphKind.CLOCK,
                            "${secToday / 60}m ${secToday % 60}s / ${Streak.DRILL_MINUTES_TO_QUALIFY}m",
                            tint = MidnightArena.Muted, fontSize = 18.sp,
                        )
                    }
                }
            }
            if (summary != null) {
                Spacer(Modifier.height(14.dp))
                GlassCard(Modifier.fillMaxWidth(), borderColor = MidnightArena.Lime) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        VictoryBurst(
                            modifier = Modifier.size(72.dp),
                            animate = !LocalReducedMotion.current, victory = true,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            SectionLabel("Drill done · L${summary!!.difficulty}", color = MidnightArena.Lime)
                            Text(
                                "${summary!!.correct}/${summary!!.attempted}",
                                fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                                fontSize = 44.sp, color = MidnightArena.Text,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        item { IconNumber(GlyphKind.FLAME, "×${summary!!.bestStreak}", tint = MidnightArena.Lime, fontSize = 18.sp) }
                        item {
                            IconNumber(
                                GlyphKind.TARGET, "${"%.0f".format(summary!!.accuracy * 100)}%",
                                tint = MidnightArena.Text, fontSize = 18.sp,
                            )
                        }
                        item {
                            IconNumber(
                                GlyphKind.CLOCK, "${"%.1f".format(summary!!.avgMs / 1000.0)}s avg",
                                tint = MidnightArena.Muted, fontSize = 18.sp,
                            )
                        }
                        if (streakQualifiedByDrill) {
                            item { IconNumber(GlyphKind.SHIELD, "Streak ✓", tint = MidnightArena.Lime, fontSize = 18.sp) }
                        }
                    }
                    val earned = drillPiesEarned
                    if (earned != null) {
                        Spacer(Modifier.height(6.dp))
                        if (earned > 0) {
                            IconNumber(GlyphKind.COIN, "+$earned", tint = MidnightArena.Gold, fontSize = 19.sp)
                        } else {
                            Text("Daily cap hit · XP counts", color = MidnightArena.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (recommendation != null) {
                Spacer(Modifier.height(14.dp))
                GlassCard(Modifier.fillMaxWidth(), borderColor = MidnightArena.Violet) {
                    SectionLabel("Next up", color = MidnightArena.Violet)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        recommendation.family.displayName,
                        fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MidnightArena.Text,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        IconNumber(
                            GlyphKind.TARGET,
                            "${"%.0f".format(recommendation.stats.accuracy * 100)}% · ${recommendation.stats.count} Qs",
                            tint = MidnightArena.Muted,
                        )
                        DifficultyDots(level = recommendation.suggestedDifficulty, modifier = Modifier.height(14.dp))
                    }
                    Spacer(Modifier.height(12.dp))
                    PrimaryCta(
                        text = "Train · L${recommendation.suggestedDifficulty}",
                        onClick = {
                            summary = null
                            difficulty = recommendation.suggestedDifficulty
                            family = recommendation.family
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            SectionLabel("Difficulty")
            Spacer(Modifier.height(8.dp))
            val labels = listOf("1", "2", "3", "4", "5")
            val subLabels = listOf("Easy", "Basic", "Med", "Hard", "Max")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (d in 1..5) {
                    Column(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(18.dp))
                            .background(if (difficulty == d) MidnightArena.Lime else MidnightArena.Card)
                            .border(1.dp, MidnightArena.Border, RoundedCornerShape(18.dp))
                            .clickable(role = Role.RadioButton) { difficulty = d }
                            .semantics {
                                semanticsSelected = difficulty == d
                                contentDescription = "Drill difficulty $d, ${subLabels[d - 1]}"
                            }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            labels[d - 1],
                            color = if (difficulty == d) MidnightArena.OnPrimary else MidnightArena.Text,
                            fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                        )
                        Text(
                            subLabels[d - 1],
                            color = if (difficulty == d) MidnightArena.OnPrimary else MidnightArena.Muted,
                            fontSize = 11.sp,
                        )
                        DifficultyDots(level = d, modifier = Modifier.height(10.dp))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            SectionLabel("Mode")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false to "${DrillConfig.DEFAULT_QUESTION_COUNT} Qs", true to "2 min").forEach { (isTimed, label) ->
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(50))
                            .background(if (timedMode == isTimed) MidnightArena.Violet else MidnightArena.Card)
                            .border(1.dp, MidnightArena.Border, RoundedCornerShape(50))
                            .clickable(role = Role.RadioButton) { timedMode = isTimed }
                            .semantics {
                                semanticsSelected = timedMode == isTimed
                                contentDescription = "Drill mode $label"
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label,
                            color = if (timedMode == isTimed) Color.White else MidnightArena.Muted,
                            fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            SectionLabel("Pick one")
            Spacer(Modifier.height(10.dp))
        }
        items(DrillFamily.entries) { fam ->
            val famStats = statsByFamily[fam]
            GlassCard(
                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                onClick = { summary = null; family = fam },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(kind = GlyphKind.DUMBBELL, modifier = Modifier.size(48.dp), tint = MidnightArena.Lime)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(fam.displayName, fontWeight = FontWeight.Bold, color = MidnightArena.Text, fontSize = 17.sp)
                        if (famStats != null) {
                            IconNumber(
                                GlyphKind.TARGET,
                                "${"%.0f".format(famStats.accuracy * 100)}% · ${famStats.count} Qs",
                                tint = MidnightArena.Muted,
                            )
                        } else {
                            Text(fam.description, color = MidnightArena.Muted, fontSize = 13.sp)
                        }
                        DifficultyDots(level = difficulty, modifier = Modifier.height(12.dp))
                    }
                    Icon(Icons.Filled.PlayCircle, null, tint = MidnightArena.Lime)
                }
            }
        }
    }
}

@Composable
private fun DrillPlay(
    family: DrillFamily, difficulty: Int, mode: DrillMode, settings: PiSettings,
    onBack: () -> Unit, onDone: (DrillSummary, List<DrillAnswerRecord>, Long) -> Unit,
) {
    var showQuit by remember { mutableStateOf(false) }
    BackHandler {
        // Quitting mid-set discards it; confirm instead of vanishing.
        if (showQuit) showQuit = false else showQuit = true
    }
    val session = remember(family, difficulty, mode) {
        DrillSession(DrillConfig(family, difficulty, mode, System.nanoTime()))
    }
    var elapsed by remember { mutableLongStateOf(0L) }
    var input by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    var wrongTick by remember { mutableIntStateOf(0) }
    var completed by remember { mutableStateOf(false) }
    var wrongFeedback by remember { mutableStateOf("") }
    val sfx = rememberSfxPlayer(enabled = settings.soundOn)
    val haptics = rememberArenaHaptics(enabled = settings.hapticsOn)

    fun finishDrill() {
        if (completed) return
        completed = true
        session.finish(elapsed)
        onDone(session.summary(), session.answers, elapsed)
    }

    LaunchedEffect(mode, showQuit) {
        if (showQuit) return@LaunchedEffect
        var last = System.nanoTime()
        while (!completed) {
            delay(50)
            val now = System.nanoTime()
            elapsed += (now - last) / 1_000_000
            last = now
            if (mode is DrillMode.Timed && elapsed >= mode.durationMs) {
                finishDrill()
                break
            }
        }
    }

    val q = session.currentQuestion
    val needsExplicitSubmit = q.tolerance > 0

    fun submitAnswer(value: Int) {
        val verdict = session.submit(value, elapsed)
        if (!verdict.accepted) {
            if (session.isFinished) finishDrill()
            return
        }
        if (verdict.correct) { wrongFeedback = ""; sfx.correct(); haptics.correct() }
        else {
            // Stays up until the next answer (shake alone is 120 ms and
            // absent under reduced motion); drills are for learning.
            wrongFeedback = wrongAnswerFeedback(verdict.correctAnswer)
            wrongTick++; sfx.wrong(); haptics.wrong()
        }
        input = ""; tick++
        if (session.isFinished) finishDrill()
    }

    val progressFraction = when (mode) {
        is DrillMode.Count -> session.attemptedCount.toFloat() / mode.questionCount.coerceAtLeast(1)
        is DrillMode.Timed -> (elapsed.toFloat() / mode.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
    }
    val subtitle = when (mode) {
        is DrillMode.Count -> "Q ${session.attemptedCount + 1}/${mode.questionCount} · L$difficulty"
        is DrillMode.Timed -> {
            val remSec = ((mode.durationMs - elapsed).coerceAtLeast(0L) + 999) / 1000
            "${remSec / 60}:${"%02d".format(remSec % 60)} · L$difficulty · ✓${session.correctCount}"
        }
    }

    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 720
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding()) {
        Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { showQuit = true }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MidnightArena.Text) }
            Column(Modifier.weight(1f)) {
                Text(family.displayName, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MidnightArena.Text)
                Text(subtitle, color = MidnightArena.Muted, fontSize = 13.sp)
            }
            ComboFlame(combo = session.streak, modifier = Modifier.height(40.dp))
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { progressFraction },
            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
            color = MidnightArena.Lime, trackColor = MidnightArena.Elevated,
        )
        Spacer(Modifier.weight(1f))
        key(tick) {
            Text(
                if (showQuit) "Paused" else q.text,
                fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                fontSize = if (q.text.length > 22) 38.sp else if (q.text.length > 14) 48.sp else if (compact) 56.sp else 68.sp,
                color = MidnightArena.Text,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(if (compact) 8.dp else 18.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(MidnightArena.Card)
                    .border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button) {
                        input = if (input.startsWith("-")) input.drop(1) else "-$input"
                        if (!needsExplicitSubmit && shouldAutoSubmitDrill(input, q.answer)) {
                            input.toIntOrNull()?.let { submitAnswer(it) }
                        }
                    }
                    .semantics { contentDescription = "Toggle negative sign" },
                contentAlignment = Alignment.Center,
            ) {
                Text("−", fontSize = 28.sp, color = MidnightArena.Muted, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.width(210.dp).height(if (compact) 60.dp else 72.dp)
                    .clip(RoundedCornerShape(24.dp)).background(MidnightArena.Card)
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
        Box(Modifier.fillMaxWidth().height(30.dp), contentAlignment = Alignment.Center) {
            if (wrongFeedback.isNotEmpty()) {
                Text(wrongFeedback, color = MidnightArena.Rose,
                    fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
        if (needsExplicitSubmit) {
            Spacer(Modifier.height(10.dp))
            PrimaryCta(
                text = "Submit",
                onClick = { input.toIntOrNull()?.let { submitAnswer(it) } },
                enabled = input.toIntOrNull() != null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.weight(1f))
        NumericKeypad(
            onDigit = { d ->
                input = appendAnswerDigit(input, d, maxLength = 7)
                if (!needsExplicitSubmit && shouldAutoSubmitDrill(input, q.answer)) {
                    input.toIntOrNull()?.let { submitAnswer(it) }
                }
            },
            onClear = { input = "" }, onBackspace = { input = input.dropLast(1) },
            enabled = !showQuit,
            hapticsEnabled = settings.hapticsOn,
            keyHeight = if (compact) 64.dp else 68.dp,
        )
        Spacer(Modifier.height(if (compact) 8.dp else 14.dp))
    }
    if (showQuit) {
        AlertDialog(
            onDismissRequest = { showQuit = false },
            containerColor = MidnightArena.Elevated,
            title = { Text("Quit set?", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = { Text("Progress in this set is lost.", color = MidnightArena.Muted) },
            confirmButton = {
                TextButton(onClick = { showQuit = false; onBack() }) {
                    Text("Quit", color = MidnightArena.Rose, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showQuit = false }) {
                    Text("Keep going", color = MidnightArena.Lime)
                }
            },
        )
    }
}

/** Last Seedhi solve, for the burst + stars + rewards card. */
private data class SeedhiCompletion(
    val xp: Int,
    val pies: Int,
    val level: Int,
    val levelCompleted: Boolean,
    val clubCompleted: Boolean,
)

/** How-to scene / seen-set id for a Seedhi puzzle type (HowToPlay.kt). */
private fun seedhiHowToId(type: SeedhiPuzzleType): String = when (type) {
    SeedhiPuzzleType.QUEENS -> "queens"
    SeedhiPuzzleType.TANGO -> "tango"
    SeedhiPuzzleType.ZIP -> "zip"
    SeedhiPuzzleType.SUDOKU_MINI -> "sudoku_mini"
    SeedhiPuzzleType.FLIP_MATCH -> "flip_match"
}

/** Round "?" that opens the visual how-to for the current puzzle type. */
@Composable
private fun SeedhiHowToButton(typeName: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .background(MidnightArena.Card)
            .border(1.dp, MidnightArena.Violet.copy(alpha = 0.65f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "How to play $typeName" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "?", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
            fontSize = 24.sp, color = MidnightArena.Violet,
        )
    }
}

/**
 * Seedhi types have no arena motif of their own; map each to the closest
 * arena motif (path / memory / grid / duel) so the intro stays graphic.
 */
private fun seedhiMotifId(type: SeedhiPuzzleType): String = when (type) {
    SeedhiPuzzleType.QUEENS -> "hex"
    SeedhiPuzzleType.TANGO -> "mindsnap"
    SeedhiPuzzleType.ZIP -> "math_maze"
    SeedhiPuzzleType.SUDOKU_MINI -> "sudoku"
    SeedhiPuzzleType.FLIP_MATCH -> "pinball_recall"
}

/** Max 3 icon steps per type: glyph + 2–3 words, no sentences. */
private fun seedhiRuleSteps(type: SeedhiPuzzleType): List<Pair<GlyphKind, String>> = when (type) {
    SeedhiPuzzleType.QUEENS -> listOf(
        GlyphKind.STAR to "1 per row",
        GlyphKind.BALANCE to "1 per colour",
        GlyphKind.TARGET to "No touching",
    )
    SeedhiPuzzleType.TANGO -> listOf(
        GlyphKind.BALANCE to "Equal ☀ ☾",
        GlyphKind.TARGET to "Never three",
        GlyphKind.STAR to "= same · × diff",
    )
    SeedhiPuzzleType.ZIP -> listOf(
        GlyphKind.PATH to "One path",
        GlyphKind.TARGET to "Every cell",
        GlyphKind.BOLT to "Numbers in order",
    )
    SeedhiPuzzleType.SUDOKU_MINI -> listOf(
        GlyphKind.TARGET to "1–N lines",
        GlyphKind.BALANCE to "Boxes too",
        GlyphKind.STAR to "No repeats",
    )
    SeedhiPuzzleType.FLIP_MATCH -> listOf(
        GlyphKind.LEAF to "Flip two",
        GlyphKind.STAR to "Match pairs",
        GlyphKind.TARGET to "Clear board",
    )
}

@Composable
private fun RuleSteps(steps: List<Pair<GlyphKind, String>>) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
            .semantics { contentDescription = steps.joinToString(", ") { it.second } },
    ) {
        steps.forEach { (kind, label) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
                    .clip(RoundedCornerShape(14.dp)).background(MidnightArena.Card)
                    .border(1.dp, MidnightArena.Border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 8.dp, vertical = 7.dp),
            ) {
                Glyph(kind = kind, modifier = Modifier.size(20.dp), tint = MidnightArena.Violet)
                Spacer(Modifier.width(6.dp))
                Text(label, color = MidnightArena.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Hint/Skip: glyph + word + coin icon-number (or FREE). Cost is real. */
@Composable
private fun CoinActionButton(
    label: String,
    kind: GlyphKind,
    cost: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.heightIn(min = 52.dp)
            .clip(RoundedCornerShape(18.dp)).background(MidnightArena.Card)
            .border(1.dp, MidnightArena.Border, RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = if (cost == 0) "$label, free" else "$label, $cost Pies"
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(kind = kind, modifier = Modifier.size(22.dp), tint = MidnightArena.Cyan)
            Spacer(Modifier.width(7.dp))
            Text(label, color = MidnightArena.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.width(10.dp))
            if (cost == 0) {
                Text("FREE", color = MidnightArena.Lime, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            } else {
                IconNumber(GlyphKind.COIN, "$cost", tint = MidnightArena.Gold, fontSize = 17.sp)
            }
        }
    }
}
