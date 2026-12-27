package com.imkks.pidangal.feature

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.imkks.pidangal.design.BarlowCondensed
import com.imkks.pidangal.design.GameMotif
import com.imkks.pidangal.design.LocalReducedMotion
import com.imkks.pidangal.design.MidnightArena
import com.imkks.pidangal.design.PrimaryCta
import com.imkks.pidangal.design.SecondaryCta
import kotlinx.coroutines.delay

/**
 * Visual how-to-play: three animated mini-scenes per game, max four words
 * per step. Scene art lives in HowToScenesMath.kt / HowToScenesPuzzle.kt;
 * this file owns captions, the sheet, and step navigation.
 *
 * [progress] handed to scenes runs 0..1 and loops; reduced motion pins it
 * at 1f so every scene shows its finished, readable frame.
 */

val HOW_TO_GAME_IDS: List<String> = listOf(
    "sprint", "ability", "timebank", "fastest", "flash_anzan",
    "crossmath", "kenken", "math_maze", "sudoku", "mindsnap",
    "pinball_recall", "hex",
)

val HOW_TO_SEEDHI_TYPES: List<String> = listOf(
    "queens", "tango", "zip", "sudoku_mini", "flip_match",
)

private val HOW_TO_CAPTIONS: Map<String, List<String>> = mapOf(
    "sprint" to listOf("Solve fast", "Tap answer", "Beat rival"),
    "ability" to listOf("Mixed maths", "Solve each", "Streak = combo"),
    "timebank" to listOf("Right: +3s", "Wrong: −3s", "Outlast rival"),
    "fastest" to listOf("One question", "First right scores", "Wrong locks you"),
    "flash_anzan" to listOf("Watch numbers", "Add in head", "Type total"),
    "crossmath" to listOf("Fill blanks", "Rows balance", "Columns balance"),
    "kenken" to listOf("Cage = target", "No repeats", "Fill grid"),
    "math_maze" to listOf("Walk tiles", "Maths left→right", "Land on gold"),
    "sudoku" to listOf("1–4 each line", "No repeats", "Fill grid"),
    "mindsnap" to listOf("Tiles flash", "Remember spots", "Tap them back"),
    "pinball_recall" to listOf("Watch ball", "Track bounces", "Call exit"),
    "hex" to listOf("Place stones", "Connect your sides", "Block rival"),
)

private val HOW_TO_SEEDHI_CAPTIONS: Map<String, List<String>> = mapOf(
    "queens" to listOf("One queen each", "No touching", "Fill board"),
    "tango" to listOf("Sun or moon", "Equals match", "Cross differs"),
    "zip" to listOf("Start at 1", "Visit every cell", "End at last"),
    "sudoku_mini" to listOf("1–4 each line", "No repeats", "Fill grid"),
    "flip_match" to listOf("Flip two", "Match pairs", "Clear board"),
)

fun howToCaptions(game: String): List<String> =
    HOW_TO_CAPTIONS[game] ?: listOf("Beat rival")

fun howToSeedhiCaptions(type: String): List<String> =
    HOW_TO_SEEDHI_CAPTIONS[type] ?: listOf("Solve it")

private val MATH_SCENE_GAMES = setOf(
    "sprint", "ability", "timebank", "fastest", "flash_anzan",
)

@Composable
private fun HowToScene(game: String, step: Int, progress: Float, modifier: Modifier) {
    if (game in MATH_SCENE_GAMES) {
        MathHowToScene(game = game, step = step, progress = progress, modifier = modifier)
    } else {
        PuzzleHowToScene(game = game, step = step, progress = progress, modifier = modifier)
    }
}

/**
 * How-to sheet for an Arena game. [onStart] non-null shows a FIGHT/START
 * call-to-action on the last step (first-play auto-show); null shows
 * "Got it" (replay from tile/detail). [onPractice] non-null adds a
 * "Practice first" button beside it on the last step: Learn -> Practice
 * -> Fight.
 */
@Composable
internal fun HowToPlaySheet(
    game: String,
    gameName: String,
    onDismiss: () -> Unit,
    onStart: (() -> Unit)? = null,
    startLabel: String = "FIGHT",
    onPractice: (() -> Unit)? = null,
) {
    HowToSheet(
        title = gameName,
        captions = howToCaptions(game),
        motifGameId = game,
        onDismiss = onDismiss,
        onStart = onStart,
        startLabel = startLabel,
        onPractice = onPractice,
    ) { step, progress, modifier ->
        HowToScene(game = game, step = step, progress = progress, modifier = modifier)
    }
}

/** How-to sheet for a Seedhi puzzle type. [onPractice] adds "Practice first". */
@Composable
internal fun SeedhiHowToSheet(
    type: String,
    typeName: String,
    onDismiss: () -> Unit,
    onStart: (() -> Unit)? = null,
    onPractice: (() -> Unit)? = null,
) {
    HowToSheet(
        title = typeName,
        captions = howToSeedhiCaptions(type),
        motifGameId = null,
        onDismiss = onDismiss,
        onStart = onStart,
        startLabel = "PLAY",
        onPractice = onPractice,
    ) { step, progress, modifier ->
        SeedhiHowToScene(type = type, step = step, progress = progress, modifier = modifier)
    }
}

@Composable
internal fun HowToSheet(
    title: String,
    captions: List<String>,
    motifGameId: String?,
    onDismiss: () -> Unit,
    onStart: (() -> Unit)?,
    startLabel: String,
    onPractice: (() -> Unit)? = null,
    scene: @Composable (step: Int, progress: Float, modifier: Modifier) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        HowToSheetContent(
            title, captions, motifGameId, onDismiss, onStart, startLabel, onPractice, scene,
        )
    }
}

@Composable
internal fun HowToSheetContent(
    title: String,
    captions: List<String>,
    motifGameId: String?,
    onDismiss: () -> Unit,
    onStart: (() -> Unit)?,
    startLabel: String,
    onPractice: (() -> Unit)? = null,
    scene: @Composable (step: Int, progress: Float, modifier: Modifier) -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current
    var step by remember(title) { mutableIntStateOf(0) }
    val last = captions.lastIndex
    val progress = if (reducedMotion) {
        1f
    } else {
        val transition = rememberInfiniteTransition(label = "howto")
        val p by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "howtoProgress",
        )
        p
    }
    LaunchedEffect(step, reducedMotion) {
        if (!reducedMotion && step < last) {
            delay(2600)
            step += 1
        }
    }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(MidnightArena.Surface)
                .border(1.dp, MidnightArena.Border, RoundedCornerShape(32.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (motifGameId != null) {
                    GameMotif(gameId = motifGameId, modifier = Modifier.size(44.dp))
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        fontFamily = BarlowCondensed,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        lineHeight = 34.sp,
                        color = MidnightArena.Text,
                    )
                    Text(
                        "How to play",
                        color = MidnightArena.Muted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, "Close", tint = MidnightArena.Muted)
                }
            }
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MidnightArena.Card)
                    .semantics {
                        contentDescription = "$title step ${step + 1}: ${captions[step]}"
                    },
                contentAlignment = Alignment.Center,
            ) {
                scene(step, progress, Modifier.fillMaxWidth().height(250.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(
                captions[step],
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 32.sp,
                lineHeight = 32.sp,
                color = MidnightArena.Text,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                captions.indices.forEach { i ->
                    Box(
                        Modifier
                            .size(if (i == step) 12.dp else 9.dp)
                            .clip(CircleShape)
                            .background(
                                if (i == step) MidnightArena.Lime
                                else MidnightArena.Elevated,
                            )
                            .clickable { step = i }
                            .semantics {
                                contentDescription = "Step ${i + 1}: ${captions[i]}"
                            },
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step > 0) {
                    IconButton(onClick = { step -= 1 }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            "Previous step",
                            tint = MidnightArena.Text,
                        )
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
                if (step < last) {
                    Spacer(Modifier.weight(1f))
                    PrimaryCta(
                        "NEXT",
                        onClick = { step += 1 },
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                    )
                    Spacer(Modifier.weight(1f))
                } else if (onPractice != null) {
                    // Learn -> Practice -> Fight: solo reps first, equal dignity.
                    Spacer(Modifier.width(4.dp))
                    SecondaryCta(
                        "Practice first",
                        onClick = onPractice,
                        modifier = Modifier.weight(1.4f),
                        icon = Icons.Filled.TrackChanges,
                    )
                    Spacer(Modifier.width(10.dp))
                    PrimaryCta(
                        if (onStart != null) startLabel else "GOT IT",
                        onClick = onStart ?: onDismiss,
                        modifier = Modifier.weight(1f),
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                    if (onStart != null) {
                        PrimaryCta(
                            startLabel,
                            onClick = onStart,
                            icon = Icons.AutoMirrored.Filled.ArrowForward,
                        )
                    } else {
                        PrimaryCta("GOT IT", onClick = onDismiss)
                    }
                    Spacer(Modifier.weight(1f))
                }
                if (step < last || onPractice == null) Spacer(Modifier.width(48.dp))
            }
            if (onStart != null && step < last) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Skip",
                    color = MidnightArena.Muted,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onStart() }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .semantics { contentDescription = "Skip how to play" },
                )
            }
        }
    }
