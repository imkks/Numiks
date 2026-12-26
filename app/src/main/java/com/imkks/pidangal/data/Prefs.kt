package com.imkks.pidangal.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * DataStore preferences: settings and flags only (plan §3.3).
 * Room is the source of truth for game data — rating, streak, ledger, quest
 * and placement state live there, never mirrored here. [playerName], [goal]
 * and [dailyGoalMin] are onboarding mirrors for cheap reads; [Profile] in
 * Room wins if they ever disagree.
 */
private val Context.piDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pidangal_prefs",
)

/** Snapshot of all preferences, for screens that want one Flow. */
data class PiSettings(
    val onboardingDone: Boolean = false,
    val playerName: String = "",
    val goal: String = "",
    val dailyGoalMin: Int = PiPrefs.DEFAULT_DAILY_GOAL_MIN,
    val soundOn: Boolean = true,
    val hapticsOn: Boolean = true,
    val reducedMotion: Boolean = false,
    val drillDate: String = "",
    val drillMsToday: Long = 0L,
    val drillSamplesEncoded: String = "",
)

class PiPrefs(context: Context) {

    private val store: DataStore<Preferences> = context.applicationContext.piDataStore

    private val data: Flow<Preferences> = store.data.catch { error ->
        // A corrupted prefs file must not crash the app; fall back to defaults.
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val settings: Flow<PiSettings> = data.map { prefs ->
        PiSettings(
            onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false,
            playerName = prefs[Keys.PLAYER_NAME] ?: "",
            goal = prefs[Keys.GOAL] ?: "",
            dailyGoalMin = prefs[Keys.DAILY_GOAL_MIN] ?: DEFAULT_DAILY_GOAL_MIN,
            soundOn = prefs[Keys.SOUND_ON] ?: true,
            hapticsOn = prefs[Keys.HAPTICS_ON] ?: true,
            reducedMotion = prefs[Keys.REDUCED_MOTION] ?: false,
            drillDate = prefs[Keys.DRILL_DATE] ?: "",
            drillMsToday = prefs[Keys.DRILL_MS_TODAY] ?: 0L,
            drillSamplesEncoded = prefs[Keys.DRILL_SAMPLES] ?: "",
        )
    }

    val onboardingDone: Flow<Boolean> = settings.map { it.onboardingDone }
    val playerName: Flow<String> = settings.map { it.playerName }
    val goal: Flow<String> = settings.map { it.goal }
    val dailyGoalMin: Flow<Int> = settings.map { it.dailyGoalMin }
    val soundOn: Flow<Boolean> = settings.map { it.soundOn }
    val hapticsOn: Flow<Boolean> = settings.map { it.hapticsOn }
    val reducedMotion: Flow<Boolean> = settings.map { it.reducedMotion }

    suspend fun setOnboardingDone(done: Boolean) = edit { it[Keys.ONBOARDING_DONE] = done }

    suspend fun setPlayerName(name: String) = edit { it[Keys.PLAYER_NAME] = name }

    suspend fun setGoal(goal: String) = edit { it[Keys.GOAL] = goal }

    suspend fun setDailyGoalMin(minutes: Int) = edit { it[Keys.DAILY_GOAL_MIN] = minutes }

    suspend fun setSoundOn(on: Boolean) = edit { it[Keys.SOUND_ON] = on }

    suspend fun setHapticsOn(on: Boolean) = edit { it[Keys.HAPTICS_ON] = on }

    suspend fun setReducedMotion(on: Boolean) = edit { it[Keys.REDUCED_MOTION] = on }

    /**
     * Atomically accumulates today's drill duration (resetting when [date] rolls over)
     * and appends encoded drill samples (ring-buffered to [MAX_STORED_DRILL_SAMPLES]).
     * Returns the updated total drill milliseconds for [date].
     */
    suspend fun recordDrillProgress(date: String, durationMs: Long, newEncodedSamples: List<String>): Long {
        var totalMs = 0L
        edit { prefs ->
            val prevDate = prefs[Keys.DRILL_DATE] ?: ""
            val prevMs = if (prevDate == date) (prefs[Keys.DRILL_MS_TODAY] ?: 0L) else 0L
            totalMs = prevMs + durationMs.coerceAtLeast(0L)
            prefs[Keys.DRILL_DATE] = date
            prefs[Keys.DRILL_MS_TODAY] = totalMs
            if (newEncodedSamples.isNotEmpty()) {
                val existing = (prefs[Keys.DRILL_SAMPLES] ?: "")
                    .split(";")
                    .filter { it.isNotBlank() }
                val merged = (existing + newEncodedSamples).takeLast(MAX_STORED_DRILL_SAMPLES)
                prefs[Keys.DRILL_SAMPLES] = merged.joinToString(";")
            }
        }
        return totalMs
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        store.edit(block)
    }

    private object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val PLAYER_NAME = stringPreferencesKey("player_name")
        val GOAL = stringPreferencesKey("goal")
        val DAILY_GOAL_MIN = intPreferencesKey("daily_goal_min")
        val SOUND_ON = booleanPreferencesKey("sound_on")
        val HAPTICS_ON = booleanPreferencesKey("haptics_on")
        val REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val DRILL_DATE = stringPreferencesKey("drill_date")
        val DRILL_MS_TODAY = androidx.datastore.preferences.core.longPreferencesKey("drill_ms_today")
        val DRILL_SAMPLES = stringPreferencesKey("drill_samples")
    }

    companion object {
        const val DEFAULT_DAILY_GOAL_MIN = 10
        const val MAX_STORED_DRILL_SAMPLES = 250
    }
}
