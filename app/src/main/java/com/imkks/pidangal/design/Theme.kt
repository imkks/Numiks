package com.imkks.pidangal.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imkks.pidangal.R

/**
 * Midnight Arena design tokens (Stitch "Midnight Arena", DESIGN.md).
 *
 * OLED midnight + electric-lime primary action + violet ambient depth.
 * Gold is reserved for Pies currency only — never use it for generic accents.
 * Gameplay screens in Stitch drifted olive; these tokens are the corrected
 * midnight values and must not drift back.
 */
object MidnightArena {
    val Bg = Color(0xFF070812)
    val Background: Color get() = Bg
    val Surface = Color(0xFF0E0F1D)
    val Card = Color(0xFF14162A)
    val Elevated = Color(0xFF1B1E36)
    val Border = Color.White.copy(alpha = 0.08f)

    val Lime = Color(0xFFA3E635)
    val Primary: Color get() = Lime
    val OnPrimary = Color(0xFF101603)
    val Violet = Color(0xFF7C3AED)
    val Secondary: Color get() = Violet
    /** Pies currency only. */
    val Gold = Color(0xFFF5B544)
    val Rose = Color(0xFFFB7185)
    val Error: Color get() = Rose
    val Cyan = Color(0xFF22D3EE)
    val Success: Color get() = Lime

    val Text = Color(0xFFF4F6FF)
    val Muted = Color(0xFF9AA3C0)
    val Faint = Color(0xFF626B8C)

    // Category hues — small chips/icons only, never large fills.
    val CategoryBlitz: Color get() = Lime
    val CategoryClassical: Color get() = Violet
    val CategoryMemory: Color get() = Cyan
    val CategoryPuzzle = Color(0xFFF59E0B)
    val CategoryStrategy: Color get() = Rose

    // Radius scale.
    val RadiusCard: Dp = 24.dp
    val RadiusHero: Dp = 32.dp
    val RadiusKey: Dp = 20.dp

    /** Screen horizontal padding. */
    val ScreenPadding: Dp = 20.dp
}

/**
 * Whether decorative motion (flame flicker, pulses, count-ups) should be
 * reduced. Screens read the user's setting and provide it here; components
 * also accept an explicit `reducedMotion` parameter which wins when set.
 */
val LocalReducedMotion = compositionLocalOf { false }

/** Barlow Condensed — display type and huge numerals. */
val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_medium, FontWeight.Medium),
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)

/**
 * Barlow — body type.
 * Documented deviation from the Stitch design (Inter body): Barlow is bundled
 * instead so the app ships one type family, fully offline, no network fonts.
 */
val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_bold, FontWeight.Bold),
)

private fun displayStyle(size: Int, lineHeight: Int, weight: FontWeight = FontWeight.SemiBold) =
    TextStyle(
        fontFamily = BarlowCondensed,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
        letterSpacing = 0.5.sp,
        fontFeatureSettings = "tnum",
    )

private fun bodyStyle(size: Int, lineHeight: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(
        fontFamily = Barlow,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
    )

/**
 * Type scale: display 44–72 condensed uppercase, headline 28–34,
 * title 18–20, body 15–16, label 12–13 uppercase with wide tracking.
 * Numerals are tabular ("tnum") so timers/scores don't jitter.
 */
val PiDangalTypography = Typography(
    displayLarge = displayStyle(72, 72, FontWeight.Bold),
    displayMedium = displayStyle(56, 56, FontWeight.Bold),
    displaySmall = displayStyle(44, 46),
    headlineLarge = displayStyle(34, 38),
    headlineMedium = displayStyle(30, 34),
    headlineSmall = displayStyle(28, 32),
    titleLarge = TextStyle(
        fontFamily = BarlowCondensed,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = bodyStyle(18, 24, FontWeight.Bold),
    titleSmall = bodyStyle(16, 22, FontWeight.Bold),
    bodyLarge = bodyStyle(16, 24),
    bodyMedium = bodyStyle(15, 22),
    bodySmall = bodyStyle(13, 18),
    labelLarge = TextStyle(
        fontFamily = Barlow,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.6.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Barlow,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 1.6.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Barlow,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.4.sp,
    ),
)

private val PiDangalColorScheme = darkColorScheme(
    primary = MidnightArena.Lime,
    onPrimary = MidnightArena.OnPrimary,
    primaryContainer = MidnightArena.Lime.copy(alpha = 0.16f),
    onPrimaryContainer = MidnightArena.Lime,
    secondary = MidnightArena.Violet,
    onSecondary = MidnightArena.Text,
    secondaryContainer = MidnightArena.Violet.copy(alpha = 0.22f),
    onSecondaryContainer = Color(0xFFC4B5FD),
    tertiary = MidnightArena.Gold,
    onTertiary = MidnightArena.OnPrimary,
    background = MidnightArena.Bg,
    onBackground = MidnightArena.Text,
    surface = MidnightArena.Surface,
    onSurface = MidnightArena.Text,
    surfaceVariant = MidnightArena.Card,
    onSurfaceVariant = MidnightArena.Muted,
    surfaceContainerLowest = MidnightArena.Bg,
    surfaceContainerLow = MidnightArena.Surface,
    surfaceContainer = MidnightArena.Card,
    surfaceContainerHigh = MidnightArena.Elevated,
    surfaceContainerHighest = MidnightArena.Elevated,
    outline = MidnightArena.Border,
    outlineVariant = MidnightArena.Border,
    error = MidnightArena.Rose,
    onError = MidnightArena.OnPrimary,
    errorContainer = MidnightArena.Rose.copy(alpha = 0.16f),
    onErrorContainer = MidnightArena.Rose,
)

@Composable
fun PiDangalTheme(
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    androidx.compose.runtime.CompositionLocalProvider(
        LocalReducedMotion provides reducedMotion,
    ) {
        MaterialTheme(
            colorScheme = PiDangalColorScheme,
            typography = PiDangalTypography,
            content = content,
        )
    }
}

/**
 * Full-screen midnight background with subtle violet (top) and lime
 * (lower) radial glows. Glows stay faint and cool — no olive drift.
 * Content is laid out in a [BoxScope] on top of the glow layer.
 */
@Composable
fun ArenaBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightArena.Bg),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Violet ambient depth, top-right (home / result screens).
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        MidnightArena.Violet.copy(alpha = 0.30f),
                        MidnightArena.Violet.copy(alpha = 0.10f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.92f, size.height * -0.05f),
                    radius = size.width * 1.05f,
                ),
            )
            // Faint cool violet wash, top-left, keeps the top from going flat black.
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        MidnightArena.Violet.copy(alpha = 0.12f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * -0.10f, size.height * 0.08f),
                    radius = size.width * 0.85f,
                ),
            )
            // Lime arena glow low on screen, behind the primary CTA zone.
            // Kept very faint so it reads as light, not an olive background.
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        MidnightArena.Lime.copy(alpha = 0.10f),
                        MidnightArena.Lime.copy(alpha = 0.03f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.50f, size.height * 1.08f),
                    radius = size.width * 1.10f,
                ),
            )
        }
        content()
    }
}
