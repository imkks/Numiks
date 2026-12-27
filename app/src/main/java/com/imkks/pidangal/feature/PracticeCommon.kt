package com.imkks.pidangal.feature

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imkks.pidangal.design.BarlowCondensed
import com.imkks.pidangal.design.CategoryRing
import com.imkks.pidangal.design.Glyph
import com.imkks.pidangal.design.GlyphKind
import com.imkks.pidangal.design.MidnightArena
import com.imkks.pidangal.design.PrimaryCta
import com.imkks.pidangal.design.SecondaryCta
import com.imkks.pidangal.domain.BoutDifficulty
import kotlin.math.roundToInt

/**
 * Solo Practice shell (v1.4.0): practise any game alone — no rival, no
 * rating, no Pies, no streak/quest impact. This file owns the shared
 * session stats, routing sets, shell chrome (header / difficulty / stats /
 * exit summary), feedback banner and hint/solution/next row. The per-game
 * content lives in PracticeMath.kt / PracticePuzzle.kt (other lanes);
 * Root.kt owns navigation into and out of practice.
 *
 * No-economy invariant: nothing here (or in Root's practice dispatch)
 * writes rating, Pies, streaks or quests. Session stats are in-memory
 * only and die with the screen.
 */

/** In-memory stats for one practice sitting. */
class PracticeSession {
    var attempts by mutableStateOf(0)
        private set
    var correct by mutableStateOf(0)
        private set
    var streak by mutableStateOf(0)
        private set
    var bestStreak by mutableStateOf(0)
        private set

    /** 0f before the first attempt; otherwise correct / attempts. */
    val accuracy: Float
        get() = if (attempts == 0) 0f else correct.toFloat() / attempts.toFloat()

    fun record(ok: Boolean) {
        attempts += 1
        if (ok) {
            correct += 1
            streak += 1
            if (streak > bestStreak) bestStreak = streak
        } else {
            streak = 0
        }
    }

    fun reset() {
        attempts = 0
        correct = 0
        streak = 0
        bestStreak = 0
    }
}

/** Arena games practised in PracticeMath.kt. */
val PRACTICE_MATH_GAMES: List<String> =
    listOf("sprint", "ability", "timebank", "fastest", "flash_anzan")

/** Arena games practised in PracticePuzzle.kt. */
val PRACTICE_PUZZLE_GAMES: List<String> =
    listOf("crossmath", "kenken", "math_maze", "sudoku", "mindsnap", "pinball_recall", "hex")

/** Seedhi puzzle types practised in PracticePuzzle.kt (lane 3). */
val PRACTICE_SEEDHI_TYPES: List<String> = HOW_TO_SEEDHI_TYPES

/** Which practice content screen a game id routes to. */
internal enum class PracticeRoute { MATH, PUZZLE, SEEDHI }

internal fun practiceRouteFor(game: String): PracticeRoute? = when (game) {
    in PRACTICE_MATH_GAMES -> PracticeRoute.MATH
    in PRACTICE_PUZZLE_GAMES -> PracticeRoute.PUZZLE
    in PRACTICE_SEEDHI_TYPES -> PracticeRoute.SEEDHI
    else -> null
}

/** Display name for every practiceable id (12 Arena games + 5 Seedhi types). */
fun practiceTitle(game: String): String = when (game) {
    "sprint" -> "Sprint"
    "ability" -> "Ability"
    "timebank" -> "Time Bank"
    "fastest" -> "Fastest Finger"
    "flash_anzan" -> "Flash Anzan"
    "crossmath" -> "CrossMath"
    "kenken" -> "KenKen"
    "math_maze" -> "Math Maze"
    "sudoku" -> "Sudoku"
    "mindsnap" -> "MindSnap"
    "pinball_recall" -> "Pinball Recall"
    "hex" -> "Hex"
    "queens" -> "Queens"
    "tango" -> "Tango"
    "zip" -> "Zip"
    "sudoku_mini" -> "Sudoku Mini"
    "flip_match" -> "Flip Match"
    else -> "Practice"
}

/**
 * Difficulty a practice sitting starts at: a game never played before
 * ([playedCount] == 0, where a count is available) starts on Easy content
 * without touching the player's global bout-difficulty preference — the
 * practice difficulty is local state in Root's practice wrapper, so
 * changing it here never rewrites the pref either.
 */
internal fun practiceStartDifficulty(
    global: BoutDifficulty,
    playedCount: Int?,
): BoutDifficulty = if (playedCount == 0) BoutDifficulty.EASY else global

/**
 * Where summary FIGHT lands for an Arena [game]: its detail screen (rival
 * pick + difficulty live there), keeping the Games-tab back behaviour when
 * practice was entered from Games or from a Games-entered detail.
 */
internal fun practiceFightDetail(game: String, origin: Screen): Screen.GameDetail =
    Screen.GameDetail(
        game = game,
        fromGames = when (origin) {
            is Screen.Main -> origin.tab == Tab.GAMES
            is Screen.GameDetail -> origin.fromGames
            else -> false
        },
    )

/**
 * Practice chrome around one game's solo content.
 *
 * Header: close, title, honest "Practice · No rating" chip, difficulty
 * selector, big session numbers (correct/attempts, streak flame, accuracy).
 * Exit (close or system back): with at least one attempt it shows the
 * summary first — accuracy ring, attempts/correct/best streak, Again
 * (reset stats, remount content, stay), FIGHT (Arena games only, when
 * [onFight] is non-null), Done (back to wherever practice was entered
 * from). With zero attempts it exits directly. Back on the summary is Done.
 */
@Composable
fun PracticeShell(
    title: String,
    gameId: String,
    difficulty: BoutDifficulty,
    onDifficultyChange: (BoutDifficulty) -> Unit,
    session: PracticeSession,
    onExit: () -> Unit,
    onFight: ((String) -> Unit)?,
    content: @Composable () -> Unit,
) {
    var showSummary by remember(gameId) { mutableStateOf(false) }
    // Bumped by Again so the game content remounts fresh with the stats.
    var contentGeneration by remember(gameId) { mutableIntStateOf(0) }

    fun requestExit() {
        if (showSummary || session.attempts == 0) onExit() else showSummary = true
    }
    BackHandler(onBack = ::requestExit)

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::requestExit, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Exit practice",
                    tint = MidnightArena.Text,
                )
            }
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.Bold,
                    fontSize = 30.sp,
                    lineHeight = 30.sp,
                    color = MidnightArena.Text,
                    maxLines = 1,
                )
                Spacer(Modifier.width(10.dp))
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MidnightArena.Cyan.copy(alpha = 0.16f))
                        .border(1.dp, MidnightArena.Cyan.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                        .semantics {
                            contentDescription = "Practice. No rating, no Pies, no streak impact."
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.TrackChanges,
                        contentDescription = null,
                        tint = MidnightArena.Cyan,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "Practice · No rating",
                        color = MidnightArena.Cyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        DifficultySelector(difficulty, onDifficultyChange, practice = true)
        Spacer(Modifier.height(8.dp))
        PracticeStatsRow(session)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (showSummary) {
                PracticeSummary(
                    title = title,
                    session = session,
                    onAgain = {
                        session.reset()
                        contentGeneration += 1
                        showSummary = false
                    },
                    onFight = onFight?.let { fight -> { fight(gameId) } },
                    onDone = onExit,
                )
            } else {
                key(contentGeneration) { content() }
            }
        }
    }
}

/** Big visual session numbers: correct/attempts, streak flame, accuracy. */
@Composable
private fun PracticeStatsRow(session: PracticeSession) {
    val accuracyPct = (session.accuracy * 100).roundToInt()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MidnightArena.Card)
            .border(1.dp, MidnightArena.Border, RoundedCornerShape(20.dp))
            .padding(vertical = 5.dp)
            .semantics(mergeDescendants = true) {
                contentDescription =
                    "${session.correct} correct of ${session.attempts} attempts. " +
                        "Streak ${session.streak}. Accuracy $accuracyPct percent."
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PracticeStat(
            value = "${session.correct}/${session.attempts}",
            label = "Correct",
            modifier = Modifier.weight(1f),
        )
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(kind = GlyphKind.FLAME, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(4.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${session.streak}",
                    fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    lineHeight = 26.sp,
                    color = MidnightArena.Text,
                )
                Text("Streak", color = MidnightArena.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        PracticeStat(
            value = if (session.attempts == 0) "—" else "$accuracyPct%",
            label = "Accuracy",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun PracticeStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            lineHeight = 26.sp,
            color = MidnightArena.Text,
        )
        Text(label, color = MidnightArena.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** Exit summary: accuracy ring + big numbers + Again / FIGHT / Done. */
@Composable
internal fun PracticeSummary(
    title: String,
    session: PracticeSession,
    onAgain: () -> Unit,
    onFight: (() -> Unit)?,
    onDone: () -> Unit,
) {
    val accuracyPct = (session.accuracy * 100).roundToInt()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                session.accuracy >= 0.9f -> "Sharp."
                session.accuracy >= 0.6f -> "Good reps."
                else -> "Keep going."
            },
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 44.sp,
            lineHeight = 44.sp,
            color = MidnightArena.Text,
            textAlign = TextAlign.Center,
        )
        Text(
            "$title practice",
            color = MidnightArena.Muted,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
        )
        Spacer(Modifier.height(20.dp))
        CategoryRing(
            fraction = session.accuracy,
            color = MidnightArena.Cyan,
            modifier = Modifier.size(168.dp),
            centerText = "$accuracyPct%",
        )
        Spacer(Modifier.height(20.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MidnightArena.Card)
                .border(1.dp, MidnightArena.Border, RoundedCornerShape(20.dp))
                .padding(vertical = 14.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription =
                        "${session.attempts} attempts, ${session.correct} correct, " +
                            "best streak ${session.bestStreak}."
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PracticeStat("${session.attempts}", "Attempts", Modifier.weight(1f))
            PracticeStat("${session.correct}", "Correct", Modifier.weight(1f))
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(kind = GlyphKind.FLAME, modifier = Modifier.size(30.dp))
                Spacer(Modifier.width(4.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "${session.bestStreak}",
                        fontFamily = BarlowCondensed,
                        fontWeight = FontWeight.Bold,
                        fontSize = 32.sp,
                        lineHeight = 32.sp,
                        color = MidnightArena.Text,
                    )
                    Text("Best streak", color = MidnightArena.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        SecondaryCta(
            "Again",
            onClick = onAgain,
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Filled.Refresh,
        )
        if (onFight != null) {
            Spacer(Modifier.height(12.dp))
            PrimaryCta(
                "FIGHT",
                onClick = onFight,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.AutoMirrored.Filled.ArrowForward,
            )
        }
        Spacer(Modifier.height(12.dp))
        SecondaryCta(
            "Done",
            onClick = onDone,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Correct/wrong banner. [correct] null reserves the same space empty, so
 * the game below never jumps when feedback lands. Short message only.
 */
@Composable
fun PracticeFeedback(correct: Boolean?, message: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (correct != null) {
            val accent = if (correct) MidnightArena.Lime else MidnightArena.Rose
            val text = message.ifBlank { if (correct) "Correct" else "Not quite" }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = text
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (correct) Icons.Filled.Check else Icons.Filled.Close,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text,
                    color = MidnightArena.Text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                )
            }
        }
    }
}

/**
 * Free help row for practice content: Hint / Show solution / Next.
 * Practice help is never rationed or charged — pass only the actions the
 * game supports; Next is the lime primary. Every target is >= 56dp tall.
 */
@Composable
fun PracticeActionRow(
    onHint: (() -> Unit)? = null,
    onSolution: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    nextLabel: String = "Next",
) {
    if (onHint == null && onSolution == null && onNext == null) return
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onHint != null) {
            SecondaryCta(
                "Hint",
                onClick = onHint,
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.Lightbulb,
            )
        }
        if (onSolution != null) {
            SecondaryCta(
                "Solution",
                onClick = onSolution,
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.Visibility,
            )
        }
        if (onNext != null) {
            PrimaryCta(
                nextLabel,
                onClick = onNext,
                modifier = Modifier.weight(1f),
                icon = Icons.AutoMirrored.Filled.ArrowForward,
            )
        }
    }
}
