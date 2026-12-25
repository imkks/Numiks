package com.imkks.pidangal.design

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Synthesized sound effects — sine blips generated into [AudioTrack] buffers.
 * No audio assets, no network. Each effect is one short PCM buffer that is
 * played once and released when it finishes; [release] tears everything down.
 *
 * Keep one instance per screen (see [rememberSfxPlayer]) and flip [enabled]
 * from the user's sound setting.
 */
class SfxPlayer(enabled: Boolean = true) {

    @Volatile
    var enabled: Boolean = enabled

    @Volatile
    private var released = false

    private val activeTracks = mutableSetOf<AudioTrack>()
    private val handler = Handler(Looper.getMainLooper())

    /** Bright two-tone confirm (E6 → B6). */
    fun correct() = play(
        notes = listOf(Note(1318.5, 70), Note(1975.5, 110)),
        amplitude = 0.22,
    )

    /** Low buzz with a harmonic, so it reads as "wrong" without being harsh. */
    fun wrong() = play(
        notes = listOf(Note(196.0, 140, harmonic = 0.5), Note(147.0, 160, harmonic = 0.5)),
        amplitude = 0.20,
    )

    /** Rising blip; pitch climbs with the combo level (capped). */
    fun combo(level: Int = 2) {
        val steps = level.coerceIn(2, 12) - 2
        val base = 880.0 * Math.pow(2.0, steps / 12.0)
        play(
            notes = listOf(Note(base, 60), Note(base * 1.5, 100)),
            amplitude = 0.22,
        )
    }

    /** Short win arpeggio (C5 E5 G5 C6). Restrained, under half a second. */
    fun win() = play(
        notes = listOf(
            Note(523.25, 110),
            Note(659.25, 110),
            Note(783.99, 110),
            Note(1046.5, 220),
        ),
        amplitude = 0.24,
    )

    /** Quiet key tick. */
    fun tap() = play(
        notes = listOf(Note(740.0, 35)),
        amplitude = 0.10,
    )

    /** Stops and releases every live track. The player cannot be reused after. */
    fun release() {
        released = true
        handler.removeCallbacksAndMessages(null)
        val tracks: List<AudioTrack>
        synchronized(activeTracks) {
            tracks = activeTracks.toList()
            activeTracks.clear()
        }
        tracks.forEach { track ->
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private data class Note(
        val frequencyHz: Double,
        val durationMs: Int,
        val harmonic: Double = 0.0,
    )

    private fun play(notes: List<Note>, amplitude: Double) {
        if (!enabled || released) return
        val sampleRate = 44_100
        val totalSamples = notes.sumOf { it.durationMs * sampleRate / 1000 }
        if (totalSamples <= 0) return
        val pcm = ShortArray(totalSamples)
        var offset = 0
        for (note in notes) {
            val noteSamples = note.durationMs * sampleRate / 1000
            for (i in 0 until noteSamples) {
                val t = i.toDouble() / sampleRate
                // Fast attack, exponential decay — a blip, not a beep.
                val attack = minOf(1.0, i / (sampleRate * 0.004))
                val decay = exp(-3.2 * i.toDouble() / noteSamples)
                val envelope = attack * decay
                var sample = sin(2.0 * PI * note.frequencyHz * t)
                if (note.harmonic > 0.0) {
                    sample += note.harmonic * sin(2.0 * PI * note.frequencyHz * 2.0 * t)
                    sample /= (1.0 + note.harmonic)
                }
                val value = (sample * envelope * amplitude * Short.MAX_VALUE).toInt()
                pcm[offset + i] = value.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            offset += noteSamples
        }
        val durationMs = notes.sumOf { it.durationMs }
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        } catch (e: Exception) {
            return // No audio route — feedback is best-effort, never a crash.
        }
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track.release() }
            return
        }
        synchronized(activeTracks) { activeTracks.add(track) }
        runCatching {
            track.write(pcm, 0, pcm.size)
            track.play()
        }.onFailure {
            synchronized(activeTracks) { activeTracks.remove(track) }
            runCatching { track.release() }
            return
        }
        handler.postDelayed(
            {
                synchronized(activeTracks) { activeTracks.remove(track) }
                runCatching { track.stop() }
                runCatching { track.release() }
            },
            durationMs + 80L,
        )
    }
}

/**
 * Remembers an [SfxPlayer] bound to the composition: [enabled] is kept in
 * sync and the player is released on dispose. Leak-free by construction.
 */
@Composable
fun rememberSfxPlayer(enabled: Boolean = true): SfxPlayer {
    val player = remember { SfxPlayer(enabled) }
    SideEffect { player.enabled = enabled }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    return player
}

/**
 * Haptic patterns via [View.performHapticFeedback] constants.
 * CONFIRM/REJECT need API 30+; older devices fall back to VIRTUAL_KEY /
 * LONG_PRESS. All calls are best-effort.
 */
object Haptics {
    fun tap(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun correct(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    fun wrong(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.REJECT)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    fun combo(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun win(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        }
        // Second, longer pulse a beat later reads as celebration.
        view.postDelayed(
            { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) },
            140L,
        )
    }
}

/**
 * Composition-friendly haptics: wraps the current view + the user's setting.
 * Get one via [rememberArenaHaptics] and call [tap]/[correct]/[wrong]/[win].
 */
class ArenaHaptics internal constructor(
    private val view: View,
    var enabled: Boolean = true,
) {
    fun tap() {
        if (enabled) Haptics.tap(view)
    }

    fun correct() {
        if (enabled) Haptics.correct(view)
    }

    fun wrong() {
        if (enabled) Haptics.wrong(view)
    }

    fun combo() {
        if (enabled) Haptics.combo(view)
    }

    fun win() {
        if (enabled) Haptics.win(view)
    }
}

@Composable
fun rememberArenaHaptics(enabled: Boolean = true): ArenaHaptics {
    val view = LocalView.current
    val haptics = remember(view) { ArenaHaptics(view, enabled) }
    SideEffect { haptics.enabled = enabled }
    return haptics
}

/** Simple Compose-native tick for call sites without a view handy. */
@Composable
fun rememberTapHaptic(enabled: Boolean = true): () -> Unit {
    val hapticFeedback = LocalHapticFeedback.current
    return remember(hapticFeedback, enabled) {
        {
            if (enabled) hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
}
