package com.imkks.pidangal.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Oversized 3×4 numeric keypad: 1–9, C, 0, backspace.
 *
 * Keys are at least 64dp tall (68dp by default), glassy with hairline
 * borders and 20dp radius, with press scale + haptic tick on every key.
 * Clear/backspace are visually distinct (muted). Every key carries a
 * content description for accessibility.
 */
@Composable
fun NumericKeypad(
    onDigit: (Int) -> Unit,
    onClear: () -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hapticsEnabled: Boolean = true,
    keyHeight: Dp = 68.dp,
) {
    val view = LocalView.current
    val tick: () -> Unit = {
        if (hapticsEnabled) Haptics.tap(view)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val rows = listOf(
            listOf(1, 2, 3),
            listOf(4, 5, 6),
            listOf(7, 8, 9),
        )
        for (row in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for (digit in row) {
                    KeypadKey(
                        modifier = Modifier.weight(1f),
                        keyHeight = keyHeight,
                        enabled = enabled,
                        description = digit.toString(),
                        onClick = {
                            tick()
                            onDigit(digit)
                        },
                    ) {
                        Text(
                            text = digit.toString(),
                            fontFamily = BarlowCondensed,
                            fontWeight = FontWeight.Bold,
                            fontSize = 32.sp,
                            color = if (enabled) MidnightArena.Text else MidnightArena.Faint,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KeypadKey(
                modifier = Modifier.weight(1f),
                keyHeight = keyHeight,
                enabled = enabled,
                description = "Clear",
                onClick = {
                    tick()
                    onClear()
                },
            ) {
                Text(
                    text = "C",
                    fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 26.sp,
                    color = if (enabled) MidnightArena.Muted else MidnightArena.Faint,
                )
            }
            KeypadKey(
                modifier = Modifier.weight(1f),
                keyHeight = keyHeight,
                enabled = enabled,
                description = "0",
                onClick = {
                    tick()
                    onDigit(0)
                },
            ) {
                Text(
                    text = "0",
                    fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                    color = if (enabled) MidnightArena.Text else MidnightArena.Faint,
                )
            }
            KeypadKey(
                modifier = Modifier.weight(1f),
                keyHeight = keyHeight,
                enabled = enabled,
                description = "Backspace",
                onClick = {
                    tick()
                    onBackspace()
                },
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                    contentDescription = null,
                    tint = if (enabled) MidnightArena.Muted else MidnightArena.Faint,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun KeypadKey(
    modifier: Modifier,
    keyHeight: Dp,
    enabled: Boolean,
    description: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(MidnightArena.RadiusKey)
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(keyHeight.coerceAtLeast(64.dp))
            .pressScale(interactionSource, pressedScale = 0.94f, enabled = enabled)
            .clip(shape)
            .background(
                if (enabled) {
                    MidnightArena.Card.copy(alpha = 0.78f)
                } else {
                    MidnightArena.Surface.copy(alpha = 0.60f)
                },
            )
            .border(1.dp, MidnightArena.Border, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
