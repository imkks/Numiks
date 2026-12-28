package com.imkks.pidangal.feature

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.imkks.pidangal.data.*
import com.imkks.pidangal.design.ArenaBackground
import com.imkks.pidangal.design.PiDangalTheme
import com.imkks.pidangal.domain.BoutDifficulty
import com.imkks.pidangal.domain.PresetSample
import com.imkks.pidangal.games.bots.BotProfile
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Manual screenshot capture for docs/Play listing (Batch 8 refresh).
 * Ignored in normal runs: native-graphics renders are minutes-slow.
 * Run explicitly: ./run-gradle.sh :app:testDebugUnitTest --tests '*ScreenshotTest*'
 * (remove @Ignore locally or use -D... ; see README). Reduced motion is on
 * so captures are deterministic and flame/combo animations don't block idle.
 */
@org.junit.Ignore("manual screenshot capture: native-graphics renders are minutes-slow on this VM")
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class ScreenshotTest {

    private fun shot(name: String, content: @Composable () -> Unit) {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    PiDangalTheme(reducedMotion = true) {
                        ArenaBackground { Box(Modifier.size(411.dp, 891.dp)) { content() } }
                    }
                }
                shadowOf(Looper.getMainLooper()).idleFor(700, TimeUnit.MILLISECONDS)
                val view = activity.window.decorView
                val w = 822; val h = 1782
                view.measure(
                    android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY),
                )
                view.layout(0, 0, w, h)
                shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bmp))
                val dir = File("../docs/screenshots").apply { mkdirs() }
                FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    private fun testRepo(): PiRepository {
        val db = PiDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        return PiRepository(db).also { runBlocking { it.ensureSeeded() } }
    }

    private val quests = listOf(
        QuestProgress("win2", "2026-12-25", 2, 2, false),
        QuestProgress("play3", "2026-12-25", 2, 3, false),
        QuestProgress("sprint1500", "2026-12-25", 0, 1, false),
    )
    private val sessions = listOf(
        GameSession("s1", "sprint", "bot_duel", 5, 1_000, 61_000, 2840, 2310, SessionResults.WIN, 1742, 1768, 42, 23, 25),
        GameSession("s2", "kenken", "bot_duel", 4, 2_000, 182_000, 420, 300, SessionResults.WIN, 1710, 1742, 43, 1, 1),
        GameSession("s3", "sprint", "bot_duel", 6, 3_000, 63_000, 1980, 2410, SessionResults.LOSS, 1768, 1740, 44, 16, 21),
    )
    @Composable private fun homeContent(listState: LazyListState? = null) =
        HomeScreen("Aarav", 1742, RatingState("OVERALL", 1742, 40, true, 5),
            340, 12, quests, sessions, 14, {}, {}, {}, onSeedhi = {}, onGame = {}, listState = listState)

    @Test fun welcome() = shot("01-welcome") { WelcomeScreen({}, {}) }
    @Test fun setup() = shot("02-setup") { SetupScreen({}, { _, _, _ -> }, { _, _, _ -> }) }
    @Test fun home() = shot("03-home") { homeContent() }
    @Test fun arena() = shot("04-games") { GamesScreen(onGame = {}) }
    @Test fun botPicker() = shot("05-bot-picker") { SprintDetailScreen(1742, sessions, {}, {}) }
    @Test fun sprint() = shot("06-sprint-game") {
        GameScreen(5, false, 1742, 5, 40, PiSettings(), {}, {}, freezeClock = true)
    }
    @Test fun kenken() = shot("07-kenken-game") {
        PuzzleGameScreen("kenken", 5, 1742, 40, PiSettings()) {}
    }
    @Test fun memory() = shot("08-memory-game") {
        PuzzleGameScreen("mindsnap", 5, 1742, 40, PiSettings()) {}
    }
    @Test fun result() = shot("09-result") {
        ResultScreen(BoutOutcome("shot", BotProfile.forTier(5), 2840, 2310, 23, 25, 1742, 1768,
            27, 304, SessionResults.WIN, false, 5, emptyList(), 12,
            samples = listOf(
                PresetSample("ADDSUB", true, 700, 2500), PresetSample("MULT", true, 1100, 2500),
                PresetSample("MULT", true, 2600, 2500), PresetSample("DIV", false, 1800, 2500),
                PresetSample("ADDSUB", true, 5200, 2500),
            ), fastestMs = 700), "Aarav", {}, {})
    }
    @Test fun seedhi() = shot("10-seedhi") {
        SeedhiScreen(testRepo(), SeedhiProgress(level = 14, puzzleIdx = 3, combo = 6,
            skipsDate = "", skipsUsed = 1, hintsUsed = 2), pies = 340, settings = PiSettings())
    }
    @Test fun drills() = shot("11-drills") { DrillsScreen(testRepo(), PiSettings()) {} }
    @Test fun progress() = shot("12-progress") { ProgressScreen(1742, 4820, sessions) }
    @Test fun streakQuests() = shot("13-streak-quests") {
        homeContent(LazyListState(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 1020))
    }
    @Test fun profile() = shot("14-profile") {
        ProfileScreen("Aarav", 1742, 340, 4820, 12, 1, sessions,
            listOf(Badge("band:Amateur", 1), Badge("first-win", 2), Badge("streak-7", 3)),
            PiSettings(), {}, {}, {})
    }
    @Test fun gamesTab() = shot("16-games-tab") {
        GamesScreen(difficulty = BoutDifficulty.EASY, onGame = {})
    }
    @Test fun gamesAll18() = shot("40-games-all18") {
        GamesScreen(difficulty = BoutDifficulty.EASY, onGame = {}, seedhiLevel = 14)
    }
    @Test fun gamesSeedhiFilter() = shot("41-games-seedhi") {
        GamesScreen(
            difficulty = BoutDifficulty.EASY, onGame = {}, seedhiLevel = 14,
            initialFilter = "Seedhi",
        )
    }
    @Test fun homeRail() = shot("17-home-rail") { homeContent() }
    @Test fun settings() = shot("15-settings") {
        ProfileScreen("Aarav", 1742, 340, 4820, 12, 1, sessions,
            listOf(Badge("band:Amateur", 1)), PiSettings(), {}, {}, {},
            backupStatus = "Backup saved. Keep it somewhere safe.",
            listState = LazyListState(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 2300))
    }

    @Test fun howToAnzan() = shot("18-howto-anzan") {
        Box(Modifier.size(411.dp, 891.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
            HowToSheetContent("Flash Anzan", howToCaptions("flash_anzan"), "flash_anzan", {}, {}, "START") { step, progress, mod ->
                MathHowToScene("flash_anzan", step, progress, mod)
            }
        }
    }
    @Test fun howToKenKen() = shot("19-howto-kenken") {
        Box(Modifier.size(411.dp, 891.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
            HowToSheetContent("KenKen", howToCaptions("kenken"), "kenken", {}, {}, "FIGHT") { step, progress, mod ->
                PuzzleHowToScene("kenken", step, progress, mod)
            }
        }
    }
    @Test fun howToHex() = shot("20-howto-hex") {
        Box(Modifier.size(411.dp, 891.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
            HowToSheetContent("Hex", howToCaptions("hex"), "hex", {}, {}, "FIGHT") { step, progress, mod ->
                PuzzleHowToScene("hex", step, progress, mod)
            }
        }
    }
    @Test fun detailPractice() = shot("22-detail-practice") {
        GameDetailScreen("kenken", 1742, sessions, {}, {},
            difficulty = BoutDifficulty.EASY, seenHowTo = setOf("kenken"))
    }
    @Test fun practiceSprint() = shot("23-practice-sprint") {
        PracticeMathScreen("sprint", BoutDifficulty.EASY, {}, {}, {})
    }
    @Test fun practiceKenKen() = shot("24-practice-kenken") {
        PracticePuzzleScreen("kenken", BoutDifficulty.EASY, {}, {}, {})
    }
    @Test fun practiceHex() = shot("25-practice-hex") {
        PracticePuzzleScreen("hex", BoutDifficulty.EASY, {}, {}, {})
    }
    @Test fun practiceSummary() = shot("26-practice-summary") {
        val session = PracticeSession().apply {
            repeat(8) { record(true) }; repeat(2) { record(false) }
        }
        PracticeSummary("Sprint", session, {}, {}, {})
    }
    @Test fun howToPinball() = shot("21-howto-pinball") {
        Box(Modifier.size(411.dp, 891.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
            HowToSheetContent("Pinball Recall", howToCaptions("pinball_recall"), "pinball_recall", {}, null, "FIGHT") { step, progress, mod ->
                PuzzleHowToScene("pinball_recall", step, progress, mod)
            }
        }
    }
    // Bug-hunt contact sheet (2026-12-27): every game bout + practice.
    @Test fun boutAbility() = shot("27-bout-ability") {
        BlitzGameScreen("ability", 3, 1200, 5, PiSettings(), difficulty = BoutDifficulty.EASY, onFinish = {})
    }
    @Test fun boutTimeBank() = shot("28-bout-timebank") {
        BlitzGameScreen("timebank", 2, 1000, 5, PiSettings(), difficulty = BoutDifficulty.EASY, onFinish = {})
    }
    @Test fun boutFastest() = shot("29-bout-fastest") {
        BlitzGameScreen("fastest", 2, 1000, 5, PiSettings(), difficulty = BoutDifficulty.EASY, onFinish = {})
    }
    @Test fun boutAnzan() = shot("30-bout-anzan") {
        PuzzleGameScreen("flash_anzan", 2, 1000, 5, PiSettings(), difficulty = BoutDifficulty.EASY, onFinish = {})
    }
    @Test fun boutCrossMath() = shot("31-bout-crossmath") {
        PuzzleGameScreen("crossmath", 2, 1000, 5, PiSettings(), difficulty = BoutDifficulty.EASY, onFinish = {})
    }
    @Test fun boutMaze() = shot("32-bout-maze") {
        PuzzleGameScreen("math_maze", 2, 1000, 5, PiSettings(), difficulty = BoutDifficulty.EASY, onFinish = {})
    }
    @Test fun boutSudoku() = shot("33-bout-sudoku") {
        PuzzleGameScreen("sudoku", 2, 1000, 5, PiSettings(), difficulty = BoutDifficulty.EASY, onFinish = {})
    }
    @Test fun boutPinball() = shot("34-bout-pinball") {
        PuzzleGameScreen("pinball_recall", 2, 1000, 5, PiSettings(), difficulty = BoutDifficulty.EASY, onFinish = {})
    }
    @Test fun boutHex() = shot("35-bout-hex") {
        PuzzleGameScreen("hex", 2, 1000, 5, PiSettings(), difficulty = BoutDifficulty.EASY, onFinish = {})
    }
    @Test fun practicePinball() = shot("36-practice-pinball") {
        PracticePuzzleScreen("pinball_recall", BoutDifficulty.EASY, {}, {}, {})
    }
    @Test fun practiceMindSnap() = shot("37-practice-mindsnap") {
        PracticePuzzleScreen("mindsnap", BoutDifficulty.EASY, {}, {}, {})
    }
    @Test fun practiceAnzan() = shot("38-practice-anzan") {
        PracticeMathScreen("flash_anzan", BoutDifficulty.EASY, {}, {}, {})
    }
    @Test fun practiceQueens() = shot("39-practice-queens") {
        PracticeSeedhiScreen("queens", BoutDifficulty.EASY, {}, {})
    }
}
