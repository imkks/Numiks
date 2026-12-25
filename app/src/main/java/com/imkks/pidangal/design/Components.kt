package com.imkks.pidangal.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Motion helpers
// ---------------------------------------------------------------------------

/**
 * Tactile press scale. Observes pointer presses without consuming them, so it
 * can be chained onto any clickable. Springs back on release.
 */
@Composable
fun Modifier.pressScale(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
): Modifier {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "pressScale",
    )
    return this
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    pressed = event.changes.any { it.pressed }
                }
            }
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
}

/** Press scale driven by a shared [MutableInteractionSource] (e.g. a Button's). */
@Composable
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "pressScaleSource",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Short horizontal shake (wrong answer, ~120ms). Increments of [trigger]
 * replay it; trigger 0 is the resting state.
 */
@Composable
fun Modifier.shake(trigger: Int, reducedMotion: Boolean = LocalReducedMotion.current): Modifier {
    val offsetX = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger > 0 && !reducedMotion) {
            val steps = listOf(-10f, 9f, -6f, 4f, 0f)
            for (step in steps) {
                offsetX.animateTo(step, tween(durationMillis = 24, easing = LinearEasing))
            }
        } else {
            offsetX.snapTo(0f)
        }
    }
    return this.offset { IntOffset(offsetX.value.roundToInt(), 0) }
}

/**
 * Floating "+points" that rises and fades each time [trigger] increments.
 * Place it in a Box over the answer area; it renders nothing at rest.
 */
@Composable
fun FloatingPoints(
    points: Int,
    trigger: Int,
    modifier: Modifier = Modifier,
    color: Color = MidnightArena.Lime,
    reducedMotion: Boolean = LocalReducedMotion.current,
) {
    FloatingPoints(
        text = if (points >= 0) "+$points" else "$points",
        trigger = trigger,
        modifier = modifier,
        color = color,
        reducedMotion = reducedMotion,
    )
}

@Composable
fun FloatingPoints(
    text: String,
    trigger: Int,
    modifier: Modifier = Modifier,
    color: Color = MidnightArena.Lime,
    reducedMotion: Boolean = LocalReducedMotion.current,
) {
    val progress = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            if (reducedMotion) {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(durationMillis = 450, easing = LinearEasing))
            } else {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(durationMillis = 750, easing = FastOutSlowInEasing))
            }
        }
    }
    if (trigger <= 0 || progress.value >= 1f) return
    val p = progress.value
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        color = color,
        modifier = modifier.graphicsLayer {
            translationY = if (reducedMotion) 0f else -56f * p
            alpha = when {
                p < 0.15f -> p / 0.15f
                p > 0.65f -> 1f - (p - 0.65f) / 0.35f
                else -> 1f
            }
            val s = 0.85f + 0.15f * minOf(p / 0.2f, 1f)
            scaleX = s
            scaleY = s
        },
    )
}

// ---------------------------------------------------------------------------
// Cards & CTAs
// ---------------------------------------------------------------------------

/**
 * Glassy elevated card: midnight card fill, hairline border, 24dp radius
 * (32dp for hero cards via [cornerRadius]).
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = MidnightArena.RadiusCard,
    containerColor: Color = MidnightArena.Card,
    borderColor: Color = MidnightArena.Border,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    var boxModifier = modifier
        .clip(shape)
        .background(
            Brush.verticalGradient(
                colors = listOf(
                    containerColor.copy(alpha = 0.92f),
                    containerColor,
                ),
            ),
        )
        .border(1.dp, borderColor, shape)
    if (onClick != null) {
        boxModifier = boxModifier
            .pressScale(pressedScale = 0.985f)
            .clickable(role = Role.Button, onClick = onClick)
    }
    Box(modifier = boxModifier) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

/** Full-width lime pill, dark text, subtle lime glow, press scale. One per screen. */
@Composable
fun PrimaryCta(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val shape = RoundedCornerShape(percent = 50)
    val interactionSource = remember { MutableInteractionSource() }
    val container = if (enabled) MidnightArena.Lime else MidnightArena.Elevated
    val contentColor = if (enabled) MidnightArena.OnPrimary else MidnightArena.Faint
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .pressScale(interactionSource, pressedScale = 0.97f, enabled = enabled)
            .shadow(
                elevation = if (enabled) 18.dp else 0.dp,
                shape = shape,
                clip = false,
                ambientColor = MidnightArena.Lime.copy(alpha = 0.35f),
                spotColor = MidnightArena.Lime.copy(alpha = 0.45f),
            )
            .clip(shape)
            .background(container)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 17.sp),
                color = contentColor,
            )
            if (icon != null) {
                Spacer(Modifier.width(8.dp))
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Glass outline pill — the quiet alternative next to a [PrimaryCta]. */
@Composable
fun SecondaryCta(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val shape = RoundedCornerShape(percent = 50)
    val interactionSource = remember { MutableInteractionSource() }
    val contentColor = if (enabled) MidnightArena.Text else MidnightArena.Faint
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .pressScale(interactionSource, pressedScale = 0.97f, enabled = enabled)
            .clip(shape)
            .background(MidnightArena.Card.copy(alpha = 0.65f))
            .border(1.dp, MidnightArena.Border, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = text },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp),
                color = contentColor,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Chips & labels
// ---------------------------------------------------------------------------

/** Small glass stat pill: tinted icon + text. Max 3 in any header. */
@Composable
fun StatChip(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = MidnightArena.Lime,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(percent = 50)
    var chipModifier = modifier
        .clip(shape)
        .background(MidnightArena.Card.copy(alpha = 0.80f))
        .border(1.dp, MidnightArena.Border, shape)
    if (onClick != null) {
        chipModifier = chipModifier
            .pressScale(pressedScale = 0.95f)
            .clickable(role = Role.Button, onClick = onClick)
    }
    Row(
        modifier = chipModifier.padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MidnightArena.Text,
        )
    }
}

/** Uppercase wide-tracked section label ("TODAY'S DUEL", "QUICK PLAY"). */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MidnightArena.Muted,
) {
    Text(
        text = text.uppercase(Locale.getDefault()),
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = modifier,
    )
}

/** π in a hairline ring — the Pi Dangal mark. */
@Composable
fun PiLogo(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    ringColor: Color = MidnightArena.Border,
    piColor: Color = MidnightArena.Lime,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MidnightArena.Card.copy(alpha = 0.70f))
            .border(1.dp, ringColor, CircleShape)
            .semantics { contentDescription = "Pi Dangal" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "π",
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.52f).sp,
            color = piColor,
            textAlign = TextAlign.Center,
        )
    }
}

/** Gold π coin + amount. Gold appears here and nowhere else. */
@Composable
fun PiesChip(
    amount: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(percent = 50)
    var chipModifier = modifier
        .clip(shape)
        .background(MidnightArena.Card.copy(alpha = 0.80f))
        .border(1.dp, MidnightArena.Gold.copy(alpha = 0.35f), shape)
        .semantics { contentDescription = "$amount Pies" }
    if (onClick != null) {
        chipModifier = chipModifier
            .pressScale(pressedScale = 0.95f)
            .clickable(role = Role.Button, onClick = onClick)
    }
    Row(
        modifier = chipModifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFFFFD98A), MidnightArena.Gold),
                    ),
                )
                .border(1.dp, MidnightArena.Gold.copy(alpha = 0.8f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "π",
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = Color(0xFF4A2E00),
            )
        }
        Spacer(Modifier.width(7.dp))
        Text(
            text = formatCount(amount),
            style = MaterialTheme.typography.labelLarge,
            color = MidnightArena.Gold,
        )
    }
}

/** Violet rating badge: trophy + optional tier label + tabular rating. */
@Composable
fun RatingChip(
    rating: Int,
    modifier: Modifier = Modifier,
    label: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(percent = 50)
    var chipModifier = modifier
        .clip(shape)
        .background(MidnightArena.Violet.copy(alpha = 0.18f))
        .border(1.dp, MidnightArena.Violet.copy(alpha = 0.45f), shape)
        .semantics {
            contentDescription = if (label != null) "$label rating $rating" else "Rating $rating"
        }
    if (onClick != null) {
        chipModifier = chipModifier
            .pressScale(pressedScale = 0.95f)
            .clickable(role = Role.Button, onClick = onClick)
    }
    Row(
        modifier = chipModifier.padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.EmojiEvents,
            contentDescription = null,
            tint = Color(0xFFC4B5FD),
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = if (label != null) "$label ${formatCount(rating)}" else formatCount(rating),
            style = MaterialTheme.typography.labelLarge,
            color = MidnightArena.Text,
        )
    }
}

/** Combo pill (flame + ×N). Pulses when the combo value changes. */
@Composable
fun ComboChip(
    combo: Int,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = LocalReducedMotion.current,
) {
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(combo) {
        if (combo > 1 && !reducedMotion) {
            pulse.snapTo(1.22f)
            pulse.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 500f))
        }
    }
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = pulse.value
                scaleY = pulse.value
            }
            .clip(shape)
            .background(MidnightArena.Lime.copy(alpha = 0.12f))
            .border(1.dp, MidnightArena.Lime.copy(alpha = 0.45f), shape)
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .semantics { contentDescription = "Combo times $combo" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StreakFlame(size = 16.dp, reducedMotion = reducedMotion)
        Spacer(Modifier.width(5.dp))
        Text(
            text = "×$combo",
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            color = MidnightArena.Lime,
        )
    }
}

internal fun formatCount(value: Int): String = String.format(Locale.US, "%,d", value)

// ---------------------------------------------------------------------------
// Streak flame
// ---------------------------------------------------------------------------

/**
 * Canvas flame with a gentle flicker (scale + tip sway). Pass
 * [reducedMotion] = true (or provide [LocalReducedMotion]) for a static flame.
 */
@Composable
fun StreakFlame(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    color: Color = MidnightArena.Lime,
    reducedMotion: Boolean = LocalReducedMotion.current,
) {
    // Reduced motion must not even start the infinite transition
    // (battery + accessibility); static mid-phase flame instead.
    val phase = if (reducedMotion) 0.5f else {
        val transition = rememberInfiniteTransition(label = "flameFlicker")
        val flicker by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 620, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "flamePhase",
        )
        flicker
    }
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Streak flame" },
    ) {
        val w = this.size.width
        val h = this.size.height
        val sway = (phase - 0.5f) * w * 0.10f
        val stretch = 1f + (phase - 0.5f) * 0.08f
        // Outer flame.
        val outer = Path().apply {
            moveTo(w * 0.50f + sway, h * (1f - 0.98f * stretch))
            cubicTo(
                w * 0.58f + sway, h * 0.30f,
                w * 0.88f, h * 0.48f,
                w * 0.86f, h * 0.70f,
            )
            cubicTo(
                w * 0.84f, h * 0.90f,
                w * 0.68f, h * 1.00f,
                w * 0.50f, h * 1.00f,
            )
            cubicTo(
                w * 0.32f, h * 1.00f,
                w * 0.16f, h * 0.90f,
                w * 0.14f, h * 0.70f,
            )
            cubicTo(
                w * 0.12f, h * 0.52f,
                w * 0.30f, h * 0.40f,
                w * 0.38f, h * 0.28f,
            )
            cubicTo(
                w * 0.42f, h * 0.38f,
                w * 0.46f, h * 0.42f,
                w * 0.50f + sway, h * (1f - 0.98f * stretch),
            )
            close()
        }
        drawPath(
            path = outer,
            brush = Brush.verticalGradient(
                colors = listOf(color, color.copy(alpha = 0.75f)),
                startY = 0f,
                endY = h,
            ),
        )
        // Inner core — brighter, smaller, offset toward the base.
        val inner = Path().apply {
            moveTo(w * 0.50f + sway * 0.6f, h * 0.48f)
            cubicTo(w * 0.62f, h * 0.62f, w * 0.68f, h * 0.72f, w * 0.66f, h * 0.82f)
            cubicTo(w * 0.64f, h * 0.93f, w * 0.57f, h * 0.98f, w * 0.50f, h * 0.98f)
            cubicTo(w * 0.43f, h * 0.98f, w * 0.36f, h * 0.93f, w * 0.34f, h * 0.82f)
            cubicTo(w * 0.32f, h * 0.72f, w * 0.40f, h * 0.60f, w * 0.50f + sway * 0.6f, h * 0.48f)
            close()
        }
        drawPath(path = inner, color = Color.White.copy(alpha = 0.85f))
    }
}

// ---------------------------------------------------------------------------
// Medallions — Alpha Bot tiers & player
// ---------------------------------------------------------------------------

/** One Alpha Bot tier's crest identity. Tiers are 1 (easiest) .. 8 (hardest). */
data class BotTier(
    val tier: Int,
    val name: String,
    val hue: Color,
    /** Polygon sides of the crest; higher tiers earn more sides / a star. */
    val sides: Int,
)

/**
 * The real tier crest set (replaces the Stitch geometric placeholders).
 * Each tier has a distinct hue and crest geometry: polygon sides grow with
 * tier, tier 7 becomes an 8-point star, tier 8 a crowned double-ring star.
 * Gold is deliberately absent — it belongs to Pies only.
 */
val BotTiers: List<BotTier> = listOf(
    BotTier(1, "Chotu", Color(0xFF94A3B8), sides = 3),
    BotTier(2, "Munna", Color(0xFF22D3EE), sides = 4),
    BotTier(3, "Sheru", Color(0xFF2DD4BF), sides = 5),
    BotTier(4, "Bheem", Color(0xFF818CF8), sides = 6),
    BotTier(5, "Arjun", Color(0xFFA3E635), sides = 7),
    BotTier(6, "Vikram", Color(0xFFFB923C), sides = 8),
    BotTier(7, "Sultan", Color(0xFFFB7185), sides = 8),
    BotTier(8, "Goated", Color(0xFFE879F9), sides = 8),
)

/** Crest identity for [tier], clamped to 1..8. */
fun botTier(tier: Int): BotTier = BotTiers[tier.coerceIn(1, 8) - 1]

private fun polygonPath(center: Offset, radius: Float, sides: Int, rotationDeg: Float): Path {
    val path = Path()
    for (i in 0 until sides) {
        val angle = Math.toRadians(rotationDeg.toDouble() + i * 360.0 / sides)
        val x = center.x + (radius * cos(angle)).toFloat()
        val y = center.y + (radius * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

private fun starPath(center: Offset, outerRadius: Float, innerRadius: Float, points: Int): Path {
    val path = Path()
    val total = points * 2
    for (i in 0 until total) {
        val radius = if (i % 2 == 0) outerRadius else innerRadius
        val angle = Math.toRadians(-90.0 + i * 360.0 / total)
        val x = center.x + (radius * cos(angle)).toFloat()
        val y = center.y + (radius * sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

/**
 * Geometric Canvas crest for an Alpha Bot [tier] (1..8): tinted squircle
 * backing, hue polygon/star crest, tier initial, and rank pips along the
 * base (one pip per tier). [selected] adds a lime ring + glow for pickers.
 */
@Composable
fun BotMedallion(
    tier: Int,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    selected: Boolean = false,
) {
    val identity = botTier(tier)
    val shape = RoundedCornerShape(percent = 30)
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (selected) {
                    Modifier.shadow(
                        elevation = 14.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = MidnightArena.Lime.copy(alpha = 0.35f),
                        spotColor = MidnightArena.Lime.copy(alpha = 0.45f),
                    )
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .background(identity.hue.copy(alpha = 0.13f))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MidnightArena.Lime else identity.hue.copy(alpha = 0.45f),
                shape = shape,
            )
            .semantics {
                contentDescription = "Alpha Bot tier ${identity.tier}, ${identity.name}"
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val outer = this.size.minDimension * 0.40f
            val strokeWidth = this.size.minDimension * 0.045f
            when (identity.tier) {
                7 -> {
                    val star = starPath(center, outer, outer * 0.72f, points = 8)
                    drawPath(star, color = identity.hue.copy(alpha = 0.16f))
                    drawPath(star, color = identity.hue, style = Stroke(width = strokeWidth))
                }
                8 -> {
                    // Crowned apex: double ring + 8-point star + crown spikes.
                    drawCircle(
                        color = identity.hue.copy(alpha = 0.55f),
                        radius = outer * 1.08f,
                        center = center,
                        style = Stroke(width = strokeWidth * 0.7f),
                    )
                    val star = starPath(center, outer * 0.94f, outer * 0.66f, points = 8)
                    drawPath(star, color = identity.hue.copy(alpha = 0.18f))
                    drawPath(star, color = identity.hue, style = Stroke(width = strokeWidth))
                    for (spike in -1..1) {
                        val baseX = center.x + spike * outer * 0.42f
                        val spikePath = Path().apply {
                            moveTo(baseX - outer * 0.13f, center.y - outer * 0.92f)
                            lineTo(baseX, center.y - outer * 1.22f)
                            lineTo(baseX + outer * 0.13f, center.y - outer * 0.92f)
                            close()
                        }
                        drawPath(spikePath, color = identity.hue)
                    }
                }
                else -> {
                    // Diamond orientation for even-sided crests, point-up otherwise.
                    val rotation = if (identity.sides % 2 == 0) -90f + 180f / identity.sides else -90f
                    val crest = polygonPath(center, outer, identity.sides, rotation)
                    drawPath(crest, color = identity.hue.copy(alpha = 0.15f))
                    drawPath(crest, color = identity.hue, style = Stroke(width = strokeWidth))
                    val inner = polygonPath(center, outer * 0.68f, identity.sides, rotation)
                    drawPath(
                        inner,
                        color = identity.hue.copy(alpha = 0.40f),
                        style = Stroke(width = strokeWidth * 0.6f),
                    )
                }
            }
            // Rank pips: one per tier, centred along the base of the crest.
            val pipRadius = this.size.minDimension * 0.028f
            val pipSpacing = pipRadius * 3.1f
            val pipY = center.y + outer * 0.86f
            val startX = center.x - pipSpacing * (identity.tier - 1) / 2f
            for (i in 0 until identity.tier) {
                drawCircle(
                    color = identity.hue,
                    radius = pipRadius,
                    center = Offset(startX + i * pipSpacing, pipY),
                )
            }
        }
        Text(
            text = identity.name.first().toString(),
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.34f).sp,
            color = identity.hue,
            textAlign = TextAlign.Center,
            modifier = Modifier.offset(y = (-size.value * 0.06f).dp),
        )
    }
}

/**
 * Player squircle medallion with [initials] (lime identity). [winner] adds
 * the lime check badge from the result screen.
 */
@Composable
fun PlayerMedallion(
    initials: String,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    winner: Boolean = false,
) {
    val shape = RoundedCornerShape(percent = 30)
    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .then(
                    if (winner) {
                        Modifier.shadow(
                            elevation = 16.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = MidnightArena.Lime.copy(alpha = 0.40f),
                            spotColor = MidnightArena.Lime.copy(alpha = 0.50f),
                        )
                    } else {
                        Modifier
                    },
                )
                .clip(shape)
                .background(MidnightArena.Lime.copy(alpha = 0.12f))
                .border(
                    width = if (winner) 2.dp else 1.dp,
                    color = if (winner) MidnightArena.Lime else MidnightArena.Lime.copy(alpha = 0.55f),
                    shape = shape,
                )
                .semantics { contentDescription = "You, $initials" },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initials.take(2).uppercase(Locale.getDefault()),
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.36f).sp,
                color = MidnightArena.Lime,
                textAlign = TextAlign.Center,
            )
        }
        if (winner) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 4.dp)
                    .size(size * 0.34f)
                    .clip(CircleShape)
                    .background(MidnightArena.Lime)
                    .border(2.dp, MidnightArena.Bg, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = MidnightArena.OnPrimary,
                    modifier = Modifier.size(size * 0.20f),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Score race, timer, quest ring
// ---------------------------------------------------------------------------

/**
 * Live score race: your lime bar vs the bot's violet bar, animated as scores
 * change. Bars scale to [maxScore] when given, else to the current leader.
 */
@Composable
fun ScoreRaceBar(
    youScore: Int,
    botScore: Int,
    botName: String,
    modifier: Modifier = Modifier,
    youLabel: String = "You",
    maxScore: Int? = null,
) {
    val ceiling = max(1, maxScore ?: max(youScore, botScore))
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "$youLabel $youScore, $botName $botScore"
            },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RaceRow(
            label = youLabel.uppercase(Locale.getDefault()),
            score = youScore,
            fraction = youScore.toFloat() / ceiling,
            barColor = MidnightArena.Lime,
            labelColor = MidnightArena.Lime,
            scoreColor = MidnightArena.Lime,
        )
        RaceRow(
            label = botName,
            score = botScore,
            fraction = botScore.toFloat() / ceiling,
            barColor = Color(0xFF8B7CF0),
            labelColor = MidnightArena.Muted,
            scoreColor = MidnightArena.Muted,
        )
    }
}

@Composable
private fun RaceRow(
    label: String,
    score: Int,
    fraction: Float,
    barColor: Color,
    labelColor: Color,
    scoreColor: Color,
) {
    val animatedFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
        label = "raceBar",
    )
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = labelColor,
            )
            Text(
                text = score.toString(),
                fontFamily = BarlowCondensed,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = scoreColor,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(MidnightArena.Elevated),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedFraction)
                    .height(8.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(barColor),
            )
        }
    }
}

/**
 * Thin timer ring with centred m:ss. Lime while comfortable, rose under
 * 10 seconds. Never obscures the question — it is just a ring + numerals.
 */
@Composable
fun TimerRing(
    secondsLeft: Int,
    totalSeconds: Int,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
) {
    val fraction = if (totalSeconds > 0) {
        (secondsLeft.toFloat() / totalSeconds).coerceIn(0f, 1f)
    } else {
        0f
    }
    val animatedFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(durationMillis = 300, easing = LinearEasing),
        label = "timerRing",
    )
    val ringColor = if (secondsLeft < 10) MidnightArena.Rose else MidnightArena.Lime
    val minutes = secondsLeft.coerceAtLeast(0) / 60
    val seconds = secondsLeft.coerceAtLeast(0) % 60
    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "$secondsLeft seconds left" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = this.size.minDimension * 0.075f
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(
                color = MidnightArena.Elevated,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (animatedFraction > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedFraction,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Text(
            text = String.format(Locale.US, "%d:%02d", minutes, seconds),
            fontFamily = BarlowCondensed,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.30f).sp,
            color = if (secondsLeft < 10) MidnightArena.Rose else MidnightArena.Text,
            textAlign = TextAlign.Center,
        )
    }
}

/** Small quest progress ring; shows a check when [progress] reaches 1. */
@Composable
fun QuestRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    color: Color = MidnightArena.Lime,
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "questRing",
    )
    Box(
        modifier = modifier
            .size(size)
            .semantics {
                contentDescription = "Quest ${(progress.coerceIn(0f, 1f) * 100).roundToInt()} percent complete"
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = this.size.minDimension * 0.11f
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(
                color = MidnightArena.Elevated,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (animated > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * animated,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        if (progress >= 1f) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(size * 0.45f),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Count-up & empty state
// ---------------------------------------------------------------------------

/**
 * Animated count from [startFrom] to [target] (rating 1,742 → 1,768).
 * Re-animates when [target] changes; jumps instantly under reduced motion.
 */
@Composable
fun CountUpText(
    target: Int,
    modifier: Modifier = Modifier,
    startFrom: Int = 0,
    format: (Int) -> String = { formatCount(it) },
    style: TextStyle? = null,
    color: Color = MidnightArena.Text,
    durationMillis: Int = 900,
    reducedMotion: Boolean = LocalReducedMotion.current,
) {
    val animated = remember { Animatable(startFrom.toFloat()) }
    LaunchedEffect(target, reducedMotion) {
        if (reducedMotion) {
            animated.snapTo(target.toFloat())
        } else {
            animated.animateTo(
                targetValue = target.toFloat(),
                animationSpec = tween(durationMillis = durationMillis, easing = FastOutSlowInEasing),
            )
        }
    }
    Text(
        text = format(animated.value.roundToInt()),
        style = style ?: MaterialTheme.typography.displaySmall,
        color = color,
        modifier = modifier.semantics { contentDescription = format(target) },
    )
}

/** Honest first-run / no-data state: icon squircle, title, body, optional CTA. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    ctaText: String? = null,
    onCta: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(percent = 30))
                .background(MidnightArena.Violet.copy(alpha = 0.16f))
                .border(1.dp, MidnightArena.Violet.copy(alpha = 0.40f), RoundedCornerShape(percent = 30)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = Color(0xFFC4B5FD),
                modifier = Modifier.size(34.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MidnightArena.Text,
            textAlign = TextAlign.Center,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MidnightArena.Muted,
            textAlign = TextAlign.Center,
        )
        if (ctaText != null && onCta != null) {
            Spacer(Modifier.height(4.dp))
            PrimaryCta(text = ctaText, onClick = onCta)
        }
    }
}
