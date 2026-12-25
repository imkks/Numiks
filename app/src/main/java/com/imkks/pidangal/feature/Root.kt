package com.imkks.pidangal.feature

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imkks.pidangal.data.*
import com.imkks.pidangal.design.*
import com.imkks.pidangal.domain.*
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.bots.BotSimulator
import com.imkks.pidangal.games.sprint.SprintSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlin.math.abs

enum class Tab(val label: String, val icon: ImageVector) {
    PLAY("Play", Icons.Filled.PlayArrow),
    SEEDHI("Seedhi", Icons.Filled.Stairs),
    PROGRESS("Progress", Icons.Filled.BarChart),
    PROFILE("Profile", Icons.Filled.Person),
}

sealed interface Screen {
    data object Welcome : Screen
    data object Setup : Screen
    data class Main(val tab: Tab = Tab.PLAY) : Screen
    data class GameDetail(val game: String = "sprint") : Screen
    data class Game(val tier: Int, val placement: Boolean = false, val game: String = "sprint") : Screen
    data class Result(val bout: BoutOutcome) : Screen
}

data class BoutOutcome(
    val sessionId: String,
    val bot: BotProfile,
    val score: Int,
    val botScore: Int,
    val correct: Int,
    val attempted: Int,
    val ratingBefore: Int,
    val ratingAfter: Int,
    val piesEarned: Int,
    val xpEarned: Int,
    val result: String,
    val placement: Boolean,
    val placementGamesAfter: Int,
    val answers: List<com.imkks.pidangal.games.sprint.AnswerRecord> = emptyList(),
    val streakDays: Int = 0,
    val gameType: String = "sprint",
    val gameName: String = "Sprint",
    val durationLabel: String = "60s",
    val rows: List<AnswerRow> = emptyList(),
    val samples: List<PresetSample> = emptyList(),
    val fastestMs: Long? = null,
)

@Composable
fun PiDangalRoot(repo: PiRepository, prefs: PiPrefs) {
    val settings by prefs.settings.collectAsState(initial = PiSettings())
    val profile by repo.profile.collectAsState(initial = null)
    val ratingState by repo.overallRating.collectAsState(initial = null)
    val pies by repo.piesBalance.collectAsState(initial = 0)
    val xp by repo.xpTotal.collectAsState(initial = 0)
    val streakRows by repo.streakDays.collectAsState(initial = emptyList())
    val quests by repo.todayQuests.collectAsState(initial = emptyList())
    val sessions by repo.recentSessions.collectAsState(initial = emptyList())
    val badges by repo.badges.collectAsState(initial = emptyList())
    val shields by repo.shields.collectAsState(initial = null)
    val seedhi by repo.seedhi.collectAsState(initial = null)
    val recentAnswers by repo.recentAnswers.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var screen by remember { mutableStateOf<Screen?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        repo.ensureSeeded()
        repo.ensureTodayQuests()
        // Shield auto-apply: yesterday missed but the day before qualified.
        val rows = repo.streakDays.first()
        val qualified = rows.filter { it.qualified }.map { it.date }.toSet()
        val yesterday = LocalDate.now().minusDays(1)
        if (yesterday.toString() !in qualified &&
            yesterday.minusDays(1).toString() in qualified) {
            repo.useShieldForDate(yesterday.toString())
        }
        loaded = true
    }
    // First destination once we know whether onboarding is done.
    LaunchedEffect(loaded, settings.onboardingDone, profile) {
        if (loaded && screen == null) {
            screen = if (settings.onboardingDone || profile != null) Screen.Main() else Screen.Welcome
        }
    }

    val rating = ratingState?.value ?: PiRepository.STARTING_RATING
    val qualifiedDates = streakRows.filter { it.qualified }.mapNotNull {
        runCatching { LocalDate.parse(it.date) }.getOrNull()
    }.toSet()
    val shieldDates = streakRows.filter { it.shieldUsed }.mapNotNull {
        runCatching { LocalDate.parse(it.date) }.getOrNull()
    }.toSet()
    val streak = Streak.currentStreak(qualifiedDates, LocalDate.now(), shieldDates)
    val name = profile?.name?.ifBlank { "Player" } ?: settings.playerName.ifBlank { "Player" }

    PiDangalTheme(reducedMotion = settings.reducedMotion) {
        ArenaBackground {
            when (val s = screen) {
                null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("π", color = MidnightArena.Lime, fontSize = 72.sp, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold)
                }
                Screen.Welcome -> WelcomeScreen(
                    onStart = { screen = Screen.Setup },
                    onSkip = { screen = Screen.Setup },
                )
                Screen.Setup -> SetupScreen(
                    onBack = { screen = Screen.Welcome },
                    onPlayPlacement = { playerName, goal, daily ->
                        scope.launch {
                            repo.completeOnboarding(playerName, goal, daily)
                            screen = Screen.Game(placementTier(rating, sessions), placement = true)
                        }
                    },
                    onSkipPlacement = { playerName, goal, daily ->
                        scope.launch {
                            repo.completeOnboarding(playerName, goal, daily)
                            screen = Screen.Main()
                        }
                    },
                )
                is Screen.Main -> MainShell(repo = repo, seedhiProgress = seedhi,
                    tab = s.tab,
                    onTab = { screen = Screen.Main(it) },
                    name = name, rating = rating, ratingState = ratingState,
                    pies = pies, xp = xp, streak = streak, quests = quests,
                    sessions = sessions, badges = badges, shields = shields?.count ?: 0,
                    seedhiLevel = seedhi?.level ?: 1, settings = settings, recentAnswers = recentAnswers,
                    onSprint = { screen = Screen.GameDetail("sprint") },
                    onGame = { g -> screen = Screen.GameDetail(g) },
                    onPlacement = { screen = Screen.Game(placementTier(rating, sessions), placement = true) },
                    onClaimQuest = { qid -> scope.launch { repo.claimQuest(DateKeys.today(), qid) } },
                    onToggleSound = { scope.launch { prefs.setSoundOn(it) } },
                    onToggleHaptics = { scope.launch { prefs.setHapticsOn(it) } },
                    onToggleMotion = { scope.launch { prefs.setReducedMotion(it) } },
                    onBuyShield = {
                        scope.launch {
                            val held = shields?.count ?: 0
                            if (held < 2 && repo.spendPies(
                                    "shield:buy:${System.currentTimeMillis()}", 150, "shield_buy", null)) {
                                repo.setShields(held + 1)
                            }
                        }
                    },
                )
                is Screen.GameDetail -> GameDetailScreen(
                    game = s.game, rating = rating, sessions = sessions,
                    onBack = { screen = Screen.Main() },
                    onStart = { tier -> screen = Screen.Game(tier, game = s.game) },
                )
                is Screen.Game -> if (s.game in PUZZLE_GAMES) PuzzleGameScreen(
                    game = s.game, tier = s.tier, rating = rating, gamesPlayed = ratingState?.gamesPlayed ?: 0,
                    settings = settings,
                    onFinish = { outcome -> scope.launch { screen = Screen.Result(recordBout(repo, outcome, ratingState)) } },
                ) else if (s.game != "sprint") BlitzGameScreen(
                    game = s.game, tier = s.tier, rating = rating, gamesPlayed = ratingState?.gamesPlayed ?: 0,
                    settings = settings,
                    onFinish = { outcome -> scope.launch { screen = Screen.Result(recordBout(repo, outcome, ratingState)) } },
                ) else GameScreen(
                    tier = s.tier, placement = s.placement, rating = rating,
                    placementGames = ratingState?.placementGames ?: 0,
                    gamesPlayed = ratingState?.gamesPlayed ?: 0,
                    settings = settings,
                    onFinish = { outcome ->
                        scope.launch {
                            val recorded = recordBout(repo, outcome, ratingState)
                            screen = Screen.Result(recorded)
                        }
                    },
                    onQuitToHome = { screen = Screen.Main() },
                )
                is Screen.Result -> ResultScreen(
                    bout = s.bout, name = name,
                    onRematch = { screen = Screen.Game(s.bout.bot.tier, placement = s.bout.placement && s.bout.placementGamesAfter < 5, game = s.bout.gameType) },
                    onHome = { screen = Screen.Main() },
                )
            }
        }
    }
}

/** Placement escalates: each placement win raises the next bot tier. */
internal fun placementTier(rating: Int, sessions: List<GameSession>): Int {
    val wins = sessions.count { it.mode == "placement" && it.result == SessionResults.WIN }
    return (Rating.recommendedBotTier(rating) + wins).coerceIn(1, 8)
}

private suspend fun recordBout(repo: PiRepository, o: BoutOutcome, before: RatingState?): BoutOutcome {
    val today = DateKeys.today()
    val session = GameSession(
        id = o.sessionId, gameType = o.gameType,
        mode = if (o.placement) "placement" else "bot_duel",
        botTier = o.bot.tier, startedAt = System.currentTimeMillis() - 60_000,
        endedAt = System.currentTimeMillis(), score = o.score, botScore = o.botScore,
        result = o.result, ratingBefore = o.ratingBefore, ratingAfter = o.ratingAfter,
        seed = o.sessionId.hashCode().toLong(), correctCount = o.correct, totalCount = o.attempted,
    )
    val answers = if (o.rows.isNotEmpty()) o.rows else o.answers.mapIndexed { i, a ->
        AnswerRow(sessionId = o.sessionId, idx = i, preset = a.question.preset.name,
            questionText = a.question.text, correctAnswer = a.question.answer.toString(),
            givenAnswer = a.givenAnswer?.toString(), correct = a.correct, ms = a.solveMs, points = a.points)
    }
    val placementGamesAfter = if (o.placement) ((before?.placementGames ?: 0) + 1).coerceAtMost(5)
        else (before?.placementGames ?: 0)
    val newRating = RatingState(
        scope = RatingScopes.OVERALL, value = o.ratingAfter,
        gamesPlayed = (before?.gamesPlayed ?: 0) + 1,
        placementDone = (before?.placementDone ?: false) || placementGamesAfter >= 5,
        placementGames = placementGamesAfter,
    )
    val piesAwards = mutableListOf<LedgerAward>()
    if (o.result == SessionResults.WIN) {
        piesAwards += LedgerAward(Economy.sessionWinKey(o.sessionId), Economy.winPies(o.bot.tier), "win", o.sessionId)
    }
    val bandBefore = Rating.bandFor(o.ratingBefore).name
    val bandAfter = Rating.bandFor(o.ratingAfter).name
    if (bandAfter != bandBefore && o.ratingAfter > o.ratingBefore) {
        piesAwards += LedgerAward(Economy.tierUpKey(bandAfter), Economy.TIER_UP_PIES, "tier_up", bandAfter)
    }
    if (o.placement && placementGamesAfter >= 5) {
        piesAwards += LedgerAward(Economy.placementKey(), Economy.PLACEMENT_COMPLETE_PIES, "placement", null)
    }
    val xpAward = if (o.xpEarned > 0) LedgerAward("session:${o.sessionId}:xp", o.xpEarned, "bout", o.sessionId) else null
    val recorded = repo.recordSession(session, answers, piesAwards, xpAward, newRating, today)
    if (recorded) {
        repo.ensureTodayQuests()
        repo.applySessionToQuests(today, o.result == SessionResults.WIN, o.gameType == "sprint" && o.score >= DailyQuests.SPRINT_QUEST_SCORE)
        if (bandAfter != bandBefore && o.ratingAfter > o.ratingBefore) repo.awardBadge("band:$bandAfter")
        // Streak milestone pies (once per milestone day count, keyed).
        val rows = repo.streakDays.first()
        val qualified = rows.filter { it.qualified }.mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.toSet()
        val streakNow = Streak.currentStreak(qualified, LocalDate.now(), emptySet())
        if (Streak.isMilestone(streakNow)) {
            repo.awardPies("streak:milestone:$streakNow", Streak.milestonePies(streakNow), "streak_milestone", streakNow.toString())
        }
        repo.earnShieldIfDue(streakNow)
        if (o.result == SessionResults.WIN) repo.awardBadge("first-win")
        if (streakNow >= 7) repo.awardBadge("streak-7")
        if (streakNow >= 30) repo.awardBadge("streak-30")
        if (o.bot.tier >= 7 && o.result == SessionResults.WIN) repo.awardBadge("giant-slayer")
        return o.copy(placementGamesAfter = placementGamesAfter, streakDays = streakNow)
    }
    return o.copy(placementGamesAfter = placementGamesAfter)
}

@Composable
internal fun WelcomeScreen(onStart: () -> Unit, onSkip: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp).statusBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PiLogo(size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Text("PI DANGAL", style = MaterialTheme.typography.titleLarge, color = MidnightArena.Text, letterSpacing = 2.sp)
            Spacer(Modifier.weight(1f))
            Text("Skip", color = MidnightArena.Muted, modifier = Modifier.clickable { onSkip() }.padding(8.dp))
        }
        Spacer(Modifier.height(48.dp))
        Text("YOUR BRAIN.", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 58.sp, lineHeight = 56.sp, color = MidnightArena.Text)
        Row {
            Text("YOUR ", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 58.sp, lineHeight = 56.sp, color = MidnightArena.Text)
            Text("AKHADA.", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 58.sp, lineHeight = 56.sp, color = MidnightArena.Lime)
        }
        Spacer(Modifier.height(16.dp))
        Text("60-second duels against Dangal Bots. No internet. No waiting. Just you getting faster.",
            color = MidnightArena.Muted, fontSize = 17.sp, lineHeight = 24.sp)
        Spacer(Modifier.height(28.dp))
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 32.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Sprint duel")
                Spacer(Modifier.weight(1f))
                ComboChip(combo = 8)
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text("47 × 6 = ", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 56.sp, color = MidnightArena.Text)
                Text("?", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 56.sp, color = MidnightArena.Lime)
            }
            Spacer(Modifier.height(20.dp))
            ScoreRaceBar(youScore = 12, botScore = 11, botName = "Bot")
        }
        Spacer(Modifier.height(28.dp))
        FeatureRow(Icons.Filled.GridView, "12 games, one arena")
        FeatureRow(Icons.Filled.SmartToy, "8 Dangal Bot tiers")
        FeatureRow(Icons.Filled.WifiOff, "Works fully offline")
        Spacer(Modifier.weight(1f))
        PrimaryCta("Start playing", onClick = onStart, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        Text("Free. Offline. Your data stays on your phone.", color = MidnightArena.Faint,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 7.dp)) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(MidnightArena.Card)
            .border(1.dp, MidnightArena.Border, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MidnightArena.Lime, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(text, color = MidnightArena.Text, fontSize = 16.sp)
    }
}

@Composable
internal fun SetupScreen(
    onBack: () -> Unit,
    onPlayPlacement: (String, String, Int) -> Unit,
    onSkipPlacement: (String, String, Int) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf("memory") }
    var daily by remember { mutableIntStateOf(10) }
    LazyColumn(Modifier.fillMaxSize().padding(20.dp).statusBarsPadding()) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MidnightArena.Text) }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) { i ->
                        Box(Modifier.size(if (i == 1) 28.dp else 8.dp, 8.dp).clip(RoundedCornerShape(4.dp))
                            .background(if (i == 1) MidnightArena.Lime else MidnightArena.Elevated))
                    }
                }
                Spacer(Modifier.weight(1f)); Spacer(Modifier.width(48.dp))
            }
            Spacer(Modifier.height(20.dp))
            Text("Find your level", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = MidnightArena.Text)
            Spacer(Modifier.height(20.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(72.dp).clip(RoundedCornerShape(20.dp)).background(MidnightArena.Lime.copy(alpha = 0.14f))
                        .border(1.dp, MidnightArena.Lime.copy(alpha = 0.5f), RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center) {
                        Text("5", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 44.sp, color = MidnightArena.Lime)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text("5 placement games", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MidnightArena.Text)
                        Text("We calibrate your rating from Rookie to Goated. About 5 minutes.",
                            color = MidnightArena.Muted, lineHeight = 21.sp)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(24) },
                label = { Text("Your name (optional)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MidnightArena.Text, unfocusedTextColor = MidnightArena.Text,
                    focusedBorderColor = MidnightArena.Lime, unfocusedBorderColor = MidnightArena.Border,
                    focusedLabelColor = MidnightArena.Lime, unfocusedLabelColor = MidnightArena.Muted,
                ),
            )
            Spacer(Modifier.height(24.dp))
            SectionLabel("Primary focus")
            Spacer(Modifier.height(10.dp))
        }
        items(listOf(
            Triple("speed", Icons.Filled.Calculate, "Get faster at math"),
            Triple("memory", Icons.Filled.Psychology, "Sharpen memory & logic"),
            Triple("streak", Icons.Filled.LocalFireDepartment, "Build a daily streak"),
        )) { (id, icon, label) ->
            val selected = goal == id
            GlassCard(
                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                borderColor = if (selected) MidnightArena.Lime else MidnightArena.Border,
                containerColor = if (selected) MidnightArena.Lime.copy(alpha = 0.08f) else MidnightArena.Card,
                onClick = { goal = id },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(MidnightArena.Elevated), contentAlignment = Alignment.Center) {
                        Icon(icon, null, tint = MidnightArena.Lime, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(label, color = MidnightArena.Text, fontSize = 17.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                    Spacer(Modifier.weight(1f))
                    if (selected) Icon(Icons.Filled.CheckCircle, null, tint = MidnightArena.Lime)
                }
            }
        }
        item {
            Spacer(Modifier.height(20.dp))
            SectionLabel("Daily goal")
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(MidnightArena.Card)
                .border(1.dp, MidnightArena.Border, RoundedCornerShape(50)).padding(4.dp)) {
                listOf(5, 10, 20).forEach { mins ->
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(50))
                        .background(if (daily == mins) MidnightArena.Lime else Color.Transparent)
                        .clickable { daily = mins }.padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                        Text("$mins min", color = if (daily == mins) MidnightArena.OnPrimary else MidnightArena.Muted,
                            fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            SectionLabel("Rating ladder")
            Spacer(Modifier.height(10.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("Rookie", "Amateur", "Expert", "Master", "Goated").forEachIndexed { i, label ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(if (i == 4) Icons.Filled.Diamond else Icons.Filled.Shield, null,
                                tint = if (i == 4) MidnightArena.Lime else MidnightArena.Faint)
                            Text(label, color = if (i == 4) MidnightArena.Lime else MidnightArena.Muted, fontSize = 12.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            PrimaryCta("Play placement game 1", onClick = { onPlayPlacement(name.trim(), goal, daily) },
                modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Text("Skip placement — start at 1,200", color = MidnightArena.Muted,
                modifier = Modifier.fillMaxWidth().clickable { onSkipPlacement(name.trim(), goal, daily) }.padding(10.dp),
                textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun MainShell(
    repo: PiRepository, seedhiProgress: SeedhiProgress?,
    tab: Tab, onTab: (Tab) -> Unit, name: String, rating: Int, ratingState: RatingState?,
    pies: Int, xp: Int, streak: Int, quests: List<QuestProgress>, sessions: List<GameSession>,
    badges: List<Badge>, shields: Int, seedhiLevel: Int, settings: PiSettings, recentAnswers: List<AnswerRow> = emptyList(),
    onSprint: () -> Unit, onPlacement: () -> Unit, onClaimQuest: (String) -> Unit, onGame: (String) -> Unit = {},
    onToggleSound: (Boolean) -> Unit, onToggleHaptics: (Boolean) -> Unit, onToggleMotion: (Boolean) -> Unit,
    onBuyShield: () -> Unit = {},
) {
    val context = LocalContext.current
    val shellScope = rememberCoroutineScope()
    var backupStatus by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) shellScope.launch {
            backupStatus = runCatching {
                val json = repo.exportBackup()
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                    ?: error("Could not open file")
                "Backup saved. Keep it somewhere safe."
            }.getOrElse { "Export failed: ${it.message}" }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) shellScope.launch {
            backupStatus = runCatching {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
                    ?: error("Could not read file")
                val res = repo.importBackup(json)
                "Imported: ${res.sessionsAdded} new bouts · rating ${res.rating} · ${res.piesBalance} Pies."
            }.getOrElse { "Import failed: ${it.message}" }
        }
    }
    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            NavigationBar(containerColor = MidnightArena.Surface.copy(alpha = 0.96f)) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t, onClick = { onTab(t) },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MidnightArena.OnPrimary,
                            selectedTextColor = MidnightArena.Lime,
                            indicatorColor = MidnightArena.Lime,
                            unselectedIconColor = MidnightArena.Muted,
                            unselectedTextColor = MidnightArena.Muted,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (tab) {
                Tab.PLAY -> HomeScreen(name, rating, ratingState, pies, streak, quests, sessions, seedhiLevel,
                    onSprint, onPlacement, onClaimQuest, onSeedhi = { onTab(Tab.SEEDHI) }, onGame = onGame)
                Tab.SEEDHI -> SeedhiScreen(repo, seedhiProgress, pies, settings)
                Tab.PROGRESS -> ProgressScreen(rating, xp, sessions, recentAnswers)
                Tab.PROFILE -> ProfileScreen(name, rating, pies, xp, streak, shields, sessions, badges, settings,
                    onToggleSound, onToggleHaptics, onToggleMotion, onBuyShield = onBuyShield,
                    backupStatus = backupStatus,
                    onExportBackup = { exportLauncher.launch("pidangal-backup.json") },
                    onImportBackup = { importLauncher.launch(arrayOf("application/json", "text/plain")) })
            }
        }
    }
}

@Composable
internal fun HomeScreen(
    name: String, rating: Int, ratingState: RatingState?, pies: Int, streak: Int,
    quests: List<QuestProgress>, sessions: List<GameSession>, seedhiLevel: Int,
    onSprint: () -> Unit, onPlacement: () -> Unit, onClaimQuest: (String) -> Unit, onGame: (String) -> Unit = {}, onSeedhi: () -> Unit,
    listState: LazyListState? = null,
) {
    val bot = BotProfile.forTier(Rating.recommendedBotTier(rating))
    val greeting = when (LocalTime.now().hour) { in 5..11 -> "Morning"; in 12..16 -> "Afternoon"; else -> "Evening" }
    val placementLeft = 5 - (ratingState?.placementGames ?: 0)
    val placementPending = ratingState != null && !ratingState.placementDone && placementLeft in 1..5 && sessions.isNotEmpty()
    LazyColumn(state = listState ?: rememberLazyListState(),
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("$greeting, $name", color = MidnightArena.Muted, fontSize = 16.sp)
                    Text("Aaj ka dangal?", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = 34.sp, color = MidnightArena.Text)
                }
                PlayerMedallion(initials = name.take(2).uppercase().ifBlank { "π" }, size = 52.dp)
            }
            Spacer(Modifier.height(16.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { StatChip(text = if (streak == 1) "1 day" else "$streak days",
                    icon = Icons.Filled.LocalFireDepartment, tint = MidnightArena.Lime) }
                item { PiesChip(amount = pies) }
                item { RatingChip(rating = rating, label = Rating.bandFor(rating).name) }
            }
            Spacer(Modifier.height(20.dp))
            val playedToday = sessions.any {
                java.time.Instant.ofEpochMilli(it.endedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == LocalDate.now()
            }
            if (streak > 0 && !playedToday && LocalTime.now().hour >= 17) {
                GlassCard(Modifier.fillMaxWidth(), borderColor = MidnightArena.Rose) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.LocalFireDepartment, null, tint = MidnightArena.Rose)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("$streak-day streak at risk", fontWeight = FontWeight.Bold,
                                fontSize = 19.sp, color = MidnightArena.Text)
                            Text("One bout today keeps the flame alive. No guilt — just a nudge.",
                                color = MidnightArena.Muted, fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    PrimaryCta("Save the streak · 60s", onClick = onSprint, modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(16.dp))
            }
            if (placementPending) {
                GlassCard(Modifier.fillMaxWidth(), borderColor = MidnightArena.Violet) {
                    SectionLabel("Placement", color = MidnightArena.Violet)
                    Spacer(Modifier.height(8.dp))
                    Text("$placementLeft placement ${if (placementLeft == 1) "game" else "games"} left",
                        fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MidnightArena.Text)
                    Text("Finish calibration to lock your rating band.", color = MidnightArena.Muted)
                    Spacer(Modifier.height(14.dp))
                    PrimaryCta("Continue placement", onClick = onPlacement, modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(16.dp))
            }
            // Today's duel hero
            GlassCard(Modifier.fillMaxWidth(), cornerRadius = 32.dp) {
                Row {
                    SectionLabel("Today's duel", color = MidnightArena.Lime)
                    Spacer(Modifier.weight(1f))
                    Text("Sprint · 60s", color = MidnightArena.Muted, fontSize = 13.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text("SPRINT VS ${bot.name.uppercase()}", fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.Bold, fontSize = 36.sp, color = MidnightArena.Text)
                Text("${bot.name} · Tier ${bot.tier} · rating ${bot.rating}", color = MidnightArena.Muted)
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PlayerMedallion(initials = name.take(2).uppercase().ifBlank { "π" }, size = 76.dp)
                        Spacer(Modifier.height(6.dp)); Text(name, color = MidnightArena.Muted)
                    }
                    Text("VS", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = 30.sp, color = MidnightArena.Faint)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        BotMedallion(tier = bot.tier, size = 76.dp, selected = true)
                        Spacer(Modifier.height(6.dp)); Text(bot.name, color = MidnightArena.Muted)
                    }
                }
                Spacer(Modifier.height(20.dp))
                PrimaryCta("Play now · 60s", onClick = onSprint, modifier = Modifier.fillMaxWidth(),
                    icon = Icons.AutoMirrored.Filled.ArrowForward)
            }
            Spacer(Modifier.height(16.dp))
            // Daily quest
            val done = quests.count { it.progress >= it.target }
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Daily quest", fontWeight = FontWeight.Bold, fontSize = 19.sp, color = MidnightArena.Text)
                    Spacer(Modifier.weight(1f))
                    Text("$done of ${quests.size.coerceAtLeast(3)}", color = MidnightArena.Muted)
                    Spacer(Modifier.width(10.dp))
                    QuestRing(progress = if (quests.isEmpty()) 0f else done.toFloat() / quests.size)
                }
                Spacer(Modifier.height(12.dp))
                if (quests.isEmpty()) {
                    Text("Quests load with your first bout today.", color = MidnightArena.Muted)
                }
                quests.forEach { q ->
                    val def = DailyQuests.byId(q.questId)
                    val complete = q.progress >= q.target
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                        Icon(if (complete) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
                            tint = if (complete) MidnightArena.Lime else MidnightArena.Faint)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(def?.title ?: q.questId, color = if (complete) MidnightArena.Muted else MidnightArena.Text)
                            Text("${q.progress.coerceAtMost(q.target)}/${q.target} · +${DailyQuests.REWARD_PIES} Pies",
                                color = MidnightArena.Faint, fontSize = 12.sp)
                        }
                        if (complete && !q.claimed) {
                            TextButton(onClick = { onClaimQuest(q.questId) }) {
                                Text("Claim", color = MidnightArena.Gold, fontWeight = FontWeight.Bold)
                            }
                        } else if (q.claimed) {
                            Text("Claimed", color = MidnightArena.Faint, fontSize = 12.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            GlassCard(Modifier.fillMaxWidth(), onClick = onSeedhi) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(MidnightArena.Violet.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Stairs, null, tint = MidnightArena.Violet)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Pi Seedhi · Level $seedhiLevel", fontWeight = FontWeight.Bold, color = MidnightArena.Text)
                        Text("Queens · Tango · Zip · Sudoku Mini · Flip Match", color = MidnightArena.Muted, fontSize = 13.sp)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = MidnightArena.Muted)
                }
            }
            Spacer(Modifier.height(24.dp))
            SectionLabel("Arena")
            Spacer(Modifier.height(12.dp))
        }
        items(ARENA_GAMES) { game ->
            GlassCard(Modifier.fillMaxWidth().padding(vertical = 5.dp),
                onClick = if (game.playable) ({ onGame(game.id) }) else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(game.tint.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center) {
                        Icon(game.icon, null, tint = game.tint)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(game.name, fontWeight = FontWeight.Bold, color = MidnightArena.Text, fontSize = 17.sp)
                        Text(game.mechanic, color = MidnightArena.Muted, fontSize = 13.sp)
                    }
                    if (game.playable) {
                        Icon(Icons.Filled.PlayCircle, "Play ${game.name}", tint = MidnightArena.Lime, modifier = Modifier.size(30.dp))
                    } else {
                        Text(game.batch, color = MidnightArena.Faint, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

private data class ArenaGame(val id: String, val name: String, val mechanic: String, val icon: ImageVector,
    val tint: Color, val playable: Boolean, val batch: String)

private val ARENA_GAMES = listOf(
    ArenaGame("sprint", "Sprint", "60s arithmetic race vs bot", Icons.Filled.Bolt, MidnightArena.Lime, true, ""),
    ArenaGame("ability", "Ability", "Presets: HCF, roots, primes…", Icons.Filled.Calculate, MidnightArena.Lime, true, ""),
    ArenaGame("timebank", "Time Bank", "Earn time, outlast the bot", Icons.Filled.HourglassTop, MidnightArena.Violet, true, ""),
    ArenaGame("fastest", "Fastest Finger", "First correct answer scores", Icons.Filled.TouchApp, MidnightArena.Lime, true, ""),
    ArenaGame("flash_anzan", "Flash Anzan", "Numbers flash, type the total", Icons.Filled.Visibility, MidnightArena.Cyan, true, ""),
    ArenaGame("crossmath", "CrossMath", "Fill the BODMAS grid", Icons.Filled.GridView, Color(0xFFF59E0B), true, ""),
    ArenaGame("kenken", "KenKen", "Cage puzzle race", Icons.Filled.Apps, Color(0xFFF59E0B), true, ""),
    ArenaGame("math_maze", "Math Maze", "Path to the target", Icons.Filled.Route, Color(0xFFF59E0B), true, ""),
    ArenaGame("sudoku", "Sudoku", "6×6 and 9×9 vs bot pace", Icons.Filled.BorderAll, Color(0xFFF59E0B), true, ""),
    ArenaGame("mindsnap", "MindSnap", "Tiles flash, tap from memory", Icons.Filled.Psychology, MidnightArena.Cyan, true, ""),
    ArenaGame("pinball_recall", "Pinball Recall", "Track the ball, recall exit", Icons.Filled.SportsBaseball, MidnightArena.Cyan, true, ""),
    ArenaGame("hex", "Hex", "Connect your sides vs AI", Icons.Filled.Hexagon, MidnightArena.Rose, true, ""),
)

@Composable
internal fun ProgressScreen(rating: Int, xp: Int, sessions: List<GameSession>, recentAnswers: List<AnswerRow> = emptyList()) {
    val wins = sessions.count { it.result == SessionResults.WIN }
    val correct = sessions.sumOf { it.correctCount }
    val attempted = sessions.sumOf { it.totalCount }
    val accuracy = if (attempted == 0) null else (100.0 * correct / attempted)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(24.dp))
            SectionLabel("Progress")
            Spacer(Modifier.height(10.dp))
            Text("Your climb", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                fontSize = 44.sp, color = MidnightArena.Text)
            Spacer(Modifier.height(18.dp))
            GlassCard(Modifier.fillMaxWidth(), cornerRadius = 32.dp) {
                SectionLabel("Rating", color = MidnightArena.Violet)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("%,d".format(rating), fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = 64.sp, color = MidnightArena.Text)
                    Spacer(Modifier.width(12.dp))
                    Text(Rating.bandFor(rating).name, color = MidnightArena.Lime, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 14.dp))
                }
                val next = Rating.nextBand(rating)
                if (next != null) {
                    LinearProgressIndicator(
                        progress = { Rating.progressInBand(rating) },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        color = MidnightArena.Lime, trackColor = MidnightArena.Elevated,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("${next.minRating - rating} points to ${next.name}", color = MidnightArena.Muted, fontSize = 13.sp)
                } else {
                    Text("Top band. Goated.", color = MidnightArena.Lime, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Bouts", sessions.size.toString(), Modifier.weight(1f))
                StatCard("Wins", wins.toString(), Modifier.weight(1f))
                StatCard("Accuracy", accuracy?.let { "%.0f%%".format(it) } ?: "—", Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Star, null, tint = MidnightArena.Lime)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Level ${Economy.levelForXp(xp)}", fontWeight = FontWeight.Bold, color = MidnightArena.Text)
                        Text("$xp XP total", color = MidnightArena.Muted, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(progress = { Economy.progressToNextLevel(xp) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = MidnightArena.Violet, trackColor = MidnightArena.Elevated)
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                SectionLabel("Insights", color = MidnightArena.Cyan)
                Spacer(Modifier.height(8.dp))
                val samples = recentAnswers.filter { it.ms > 0 }.map {
                    PresetSample(it.preset, it.correct, it.ms, 2500L)
                }
                val weakest = Analysis.presetStats(samples).firstOrNull { it.count >= 8 }
                if (samples.size < 30) {
                    Text("Play a few more bouts — insights unlock at 30 answers (${samples.size}/30). No guesses before that.",
                        color = MidnightArena.Muted, lineHeight = 21.sp)
                } else if (weakest != null) {
                    Text("Weakest area: ${weakest.preset}", fontWeight = FontWeight.Bold,
                        fontSize = 19.sp, color = MidnightArena.Text)
                    Text("${"%.0f".format(weakest.accuracy * 100)}% accuracy over ${weakest.count} answers. " +
                        "Akhada Drills and Ability presets target exactly this.",
                        color = MidnightArena.Muted, lineHeight = 21.sp)
                } else {
                    Text("No weak preset stands out yet — keep the streak going.",
                        color = MidnightArena.Muted, lineHeight = 21.sp)
                }
            }
            Spacer(Modifier.height(20.dp))
            SectionLabel("Recent bouts")
            Spacer(Modifier.height(10.dp))
            if (sessions.isEmpty()) {
                GlassCard(Modifier.fillMaxWidth()) {
                    EmptyState(Icons.Filled.SportsMartialArts, "No bouts yet",
                        "Your first Sprint result will land here — real numbers only, nothing seeded.")
                }
            }
        }
        items(sessions.take(10)) { s ->
            GlassCard(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotMedallion(tier = s.botTier ?: 1, size = 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${GAME_META[s.gameType]?.name ?: s.gameType} vs ${BotProfile.forTier(s.botTier ?: 1).name}",
                            fontWeight = FontWeight.Bold, color = MidnightArena.Text)
                        Text("${s.correctCount}/${s.totalCount} correct", color = MidnightArena.Muted, fontSize = 13.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${s.score}–${s.botScore}", fontFamily = BarlowCondensed,
                            fontWeight = FontWeight.Bold, fontSize = 22.sp,
                            color = if (s.result == SessionResults.WIN) MidnightArena.Lime else MidnightArena.Text)
                        Text(s.result.lowercase().replaceFirstChar { it.uppercase() },
                            color = MidnightArena.Muted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    GlassCard(modifier) {
        Text(value, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = MidnightArena.Text)
        Text(label, color = MidnightArena.Muted, fontSize = 13.sp)
    }
}

@Composable
internal fun ProfileScreen(
    name: String, rating: Int, pies: Int, xp: Int, streak: Int, shields: Int,
    sessions: List<GameSession>, badges: List<Badge>, settings: PiSettings,
    onToggleSound: (Boolean) -> Unit, onToggleHaptics: (Boolean) -> Unit, onToggleMotion: (Boolean) -> Unit,
    onBuyShield: () -> Unit = {},
    backupStatus: String? = null,
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    listState: LazyListState? = null,
) {
    LazyColumn(state = listState ?: rememberLazyListState(),
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerMedallion(initials = name.take(2).uppercase().ifBlank { "π" }, size = 72.dp)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(name, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = 36.sp, color = MidnightArena.Text)
                    Text("${Rating.bandFor(rating).name} · %,d".format(rating), color = MidnightArena.Muted)
                }
            }
            Spacer(Modifier.height(18.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { StatChip("$streak day streak", icon = Icons.Filled.LocalFireDepartment, tint = MidnightArena.Lime) }
                item { PiesChip(pies) }
                item { StatChip("$shields shields", icon = Icons.Filled.Shield, tint = MidnightArena.Cyan) }
                item { StatChip("Level ${Economy.levelForXp(xp)}", icon = Icons.Filled.Star, tint = MidnightArena.Violet) }
            }
            Spacer(Modifier.height(20.dp))
            SectionLabel("Rank collection")
            Spacer(Modifier.height(10.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                if (badges.isEmpty()) {
                    Text("No band badges yet — cross into a new rating band to earn your first medallion.",
                        color = MidnightArena.Muted, lineHeight = 21.sp)
                } else {
                    badges.forEach { b ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 5.dp)) {
                            Icon(Icons.Filled.MilitaryTech, null, tint = MidnightArena.Lime)
                            Spacer(Modifier.width(10.dp))
                            Text(b.badgeId.removePrefix("band:"), color = MidnightArena.Text, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Shield, null, tint = MidnightArena.Cyan)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Streak shields: $shields/2", fontWeight = FontWeight.Bold, color = MidnightArena.Text)
                        Text("Earn one every 7 streak days, or buy for 150 Pies. Auto-applies on a missed day.",
                            color = MidnightArena.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                    if (shields < 2) {
                        TextButton(onClick = onBuyShield, enabled = pies >= 150) {
                            Text("Buy · 150", color = if (pies >= 150) MidnightArena.Gold else MidnightArena.Faint,
                                fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            SectionLabel("Settings")
            Spacer(Modifier.height(10.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                SettingRow("Sound effects", "Synthesized arena sounds", settings.soundOn, onToggleSound)
                SettingRow("Haptics", "Keypad and result vibration", settings.hapticsOn, onToggleHaptics)
                SettingRow("Reduced motion", "Calm animations everywhere", settings.reducedMotion, onToggleMotion)
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Backup, null, tint = MidnightArena.Cyan)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Backup & restore", fontWeight = FontWeight.Bold, color = MidnightArena.Text)
                        Text("One JSON file with all progress. Import merges — never wipes, safe to repeat.",
                            color = MidnightArena.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onExportBackup, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Filled.Upload, null, tint = MidnightArena.Lime)
                        Spacer(Modifier.width(8.dp))
                        Text("Export", color = MidnightArena.Lime, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Icon(Icons.Filled.Download, null, tint = MidnightArena.Cyan)
                        Spacer(Modifier.width(8.dp))
                        Text("Import", color = MidnightArena.Cyan, fontWeight = FontWeight.Bold)
                    }
                }
                if (backupStatus != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(backupStatus, color = MidnightArena.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth(), borderColor = MidnightArena.Lime.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.WifiOff, null, tint = MidnightArena.Lime)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Fully offline", fontWeight = FontWeight.Bold, color = MidnightArena.Text)
                        Text("No account, no internet permission, no ads. ${sessions.size} bouts stored only on this phone.",
                            color = MidnightArena.Muted, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .clickable(role = Role.Switch) { onChange(!checked) }
            .semantics { contentDescription = "$title. $body" }
            .padding(vertical = 8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, color = MidnightArena.Text, fontWeight = FontWeight.Bold)
            Text(body, color = MidnightArena.Muted, fontSize = 13.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = MidnightArena.OnPrimary,
                checkedTrackColor = MidnightArena.Lime, uncheckedTrackColor = MidnightArena.Elevated))
    }
}

@Composable
internal fun SprintDetailScreen(rating: Int, sessions: List<GameSession>, onBack: () -> Unit, onStart: (Int) -> Unit) =
    GameDetailScreen("sprint", rating, sessions, onBack, onStart)

@Composable
internal fun GameDetailScreen(game: String, rating: Int, sessions: List<GameSession>, onBack: () -> Unit, onStart: (Int) -> Unit) {
    var tier by remember { mutableIntStateOf(Rating.recommendedBotTier(rating)) }
    val bot = BotProfile.forTier(tier)
    val sprintSessions = sessions.filter { it.gameType == game }
    val meta = GAME_META[game] ?: GAME_META.getValue("sprint")
    val best = sprintSessions.maxOfOrNull { it.correctCount }
    val winRate = if (sprintSessions.isEmpty()) null
        else (100.0 * sprintSessions.count { it.result == SessionResults.WIN } / sprintSessions.size)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MidnightArena.Text) }
                Text(meta.name, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = MidnightArena.Text)
                Spacer(Modifier.weight(1f))
                StatChip("BLITZ", icon = Icons.Filled.Bolt, tint = MidnightArena.Lime)
            }
            Text(meta.hero, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 92.sp,
                color = MidnightArena.Text, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            meta.rules.mapIndexed { i, rule ->
                listOf(Icons.Filled.CheckCircle, Icons.Filled.LocalFireDepartment, Icons.Filled.Close)[i] to rule
            }.forEach { (icon, text) ->
                GlassCard(Modifier.fillMaxWidth().padding(vertical = 5.dp), contentPadding = PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, tint = MidnightArena.Lime)
                        Spacer(Modifier.width(12.dp))
                        Text(text, color = MidnightArena.Text, fontSize = 16.sp)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    DetailStat("RATING", "%,d".format(rating), Rating.bandFor(rating).name)
                    DetailStat("BEST", best?.toString() ?: "—", "Solved")
                    DetailStat("WIN RATE", winRate?.let { "%.0f%%".format(it) } ?: "—", "vs bots")
                }
            }
            Spacer(Modifier.height(22.dp))
            Row { SectionLabel("Dangal Bot"); Spacer(Modifier.weight(1f))
                Text("8 tiers", color = MidnightArena.Muted, fontSize = 13.sp) }
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(BotProfile.TIERS) { b ->
                    val selected = b.tier == tier
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clip(RoundedCornerShape(24.dp))
                            .background(if (selected) MidnightArena.Lime.copy(alpha = 0.10f) else MidnightArena.Card)
                            .border(1.dp, if (selected) MidnightArena.Lime else MidnightArena.Border, RoundedCornerShape(24.dp))
                            .clickable(role = Role.RadioButton) { tier = b.tier }
                            .semantics { semanticsSelected = b.tier == tier; contentDescription = "${b.name}, tier ${b.tier} Dangal Bot" }
                            .padding(horizontal = 14.dp, vertical = 14.dp)) {
                        BotMedallion(tier = b.tier, size = 52.dp, selected = selected)
                        Spacer(Modifier.height(6.dp))
                        Text(b.name, color = if (selected) MidnightArena.Lime else MidnightArena.Muted,
                            fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotMedallion(tier = bot.tier, size = 68.dp, selected = true)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${bot.name} — Tier ${bot.tier}", fontWeight = FontWeight.Bold,
                            fontSize = 20.sp, color = MidnightArena.Text)
                        Text("Rating anchor ${bot.rating}", color = MidnightArena.Muted, fontSize = 13.sp)
                    }
                    if (abs(bot.rating - rating) <= 250) {
                        StatChip("Close to your level", tint = MidnightArena.Lime)
                    }
                }
                Spacer(Modifier.height(16.dp))
                StrengthBar("Speed", (7000 - bot.medianSolveMs).toFloat() / 5500f)
                StrengthBar("Accuracy", bot.accuracy.toFloat())
                StrengthBar("Memory", bot.memoryRecall.toFloat())
                Spacer(Modifier.height(8.dp))
                Text("Win pays ${Economy.winPies(bot.tier)} Pies · median solve ${"%.1f".format(bot.medianSolveMs / 1000.0)}s · accuracy ${(bot.accuracy * 100).toInt()}%",
                    color = MidnightArena.Faint, fontSize = 12.sp)
            }
            Spacer(Modifier.height(22.dp))
            PrimaryCta("Start duel", onClick = { onStart(tier) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun DetailStat(label: String, value: String, sub: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = MidnightArena.Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
        Text(value, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = MidnightArena.Text)
        Text(sub, color = MidnightArena.Lime, fontSize = 12.sp)
    }
}

@Composable
private fun StrengthBar(label: String, fraction: Float) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Text(label, color = MidnightArena.Muted, modifier = Modifier.width(76.dp), fontSize = 13.sp)
        LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(4.dp)),
            color = MidnightArena.Lime, trackColor = MidnightArena.Elevated)
        Spacer(Modifier.width(10.dp))
        Text("${(fraction.coerceIn(0f, 1f) * 100).toInt()}", color = MidnightArena.Text,
            fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
internal fun GameScreen(
    tier: Int, placement: Boolean, rating: Int, placementGames: Int, gamesPlayed: Int,
    settings: PiSettings, onFinish: (BoutOutcome) -> Unit, onQuitToHome: () -> Unit, freezeClock: Boolean = false,
) {
    val bot = BotProfile.forTier(tier)
    val seed = remember { System.nanoTime() }
    val sessionId = remember { UUID.randomUUID().toString() }
    val session = remember { SprintSession(rating = rating, seed = seed) }
    val botEvents = remember { BotSimulator(seed xor 0x5DEECE66DL, bot).schedule(60_000, session.parMs) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var paused by remember { mutableStateOf(false) }
    var showQuit by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var questionTick by remember { mutableIntStateOf(0) }
    var wrongTick by remember { mutableIntStateOf(0) }
    var lastPoints by remember { mutableIntStateOf(0) }
    var pointsTick by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(false) }
    val sfx = rememberSfxPlayer(enabled = settings.soundOn)
    val haptics = rememberArenaHaptics(enabled = settings.hapticsOn)

    fun finish(resigned: Boolean) {
        if (finished) return
        finished = true
        session.finish(elapsed.coerceAtMost(60_000))
        val botScore = botEvents.lastOrNull { it.atMs <= elapsed }?.cumulativeScore ?: 0
        val result = when {
            resigned -> SessionResults.RESIGN
            session.score > botScore -> SessionResults.WIN
            session.score < botScore -> SessionResults.LOSS
            else -> SessionResults.DRAW
        }
        val rated = !resigned || elapsed >= 30_000
        val fraction = when (result) { SessionResults.WIN -> 1.0; SessionResults.DRAW -> 0.5; else -> 0.0 }
        val ratingAfter = if (rated) Rating.newRating(rating, bot.rating, gamesPlayed, fraction) else rating
        val pies = if (result == SessionResults.WIN) Economy.winPies(tier) else 0
        val xp = if (resigned && !rated) 0 else Economy.xpForBout(session.score, result == SessionResults.WIN)
        onFinish(BoutOutcome(
            sessionId = sessionId, bot = bot, score = session.score, botScore = botScore,
            correct = session.correctCount, attempted = session.attemptedCount,
            ratingBefore = rating, ratingAfter = ratingAfter, piesEarned = pies, xpEarned = xp,
            result = result, placement = placement, placementGamesAfter = placementGames,
            answers = session.answers, streakDays = 0,
        ))
    }

    LaunchedEffect(paused, finished) {
        if (paused || finished || freezeClock) return@LaunchedEffect
        var last = System.nanoTime()
        while (elapsed < 60_000 && !finished) {
            delay(50)
            val now = System.nanoTime()
            elapsed = (elapsed + (now - last) / 1_000_000).coerceAtMost(60_000)
            last = now
        }
        if (elapsed >= 60_000 && !finished) finish(resigned = false)
    }

    val question = session.currentQuestion
    val botScoreNow = botEvents.lastOrNull { it.atMs <= elapsed }?.cumulativeScore ?: 0
    val secondsLeft = ((60_000 - elapsed + 999) / 1000).toInt().coerceIn(0, 60)

    fun submitInput(value: String) {
        val parsed = value.toIntOrNull() ?: return
        val verdict = session.submit(parsed, elapsed)
        if (!verdict.accepted) return
        if (verdict.correct) {
            lastPoints = verdict.points; pointsTick++
            sfx.correct(); haptics.correct()
            if (session.combo > 0 && session.combo % 5 == 0) { sfx.combo(session.combo / 5); haptics.combo() }
        } else {
            wrongTick++; sfx.wrong(); haptics.wrong()
        }
        input = ""
        questionTick++
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding()) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { paused = true }) {
                Icon(Icons.Filled.Pause, "Pause", tint = MidnightArena.Text)
            }
            Spacer(Modifier.weight(1f))
            TimerRing(secondsLeft = secondsLeft, totalSeconds = 60, size = 68.dp)
            Spacer(Modifier.weight(1f))
            ComboChip(combo = session.combo)
        }
        if (placement) {
            Spacer(Modifier.height(6.dp))
            Text("Placement game ${placementGames + 1} of 5", color = MidnightArena.Violet,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 13.sp,
                fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        ScoreRaceBar(youScore = session.score, botScore = botScoreNow, botName = bot.name)
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                key(questionTick) {
                    Text(question.text, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = 76.sp, color = MidnightArena.Text, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Minus toggle for negative answers (high bands).
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(MidnightArena.Card)
                        .border(1.dp, MidnightArena.Border, RoundedCornerShape(16.dp))
                        .clickable(enabled = !paused, role = Role.Button) {
                            input = if (input.startsWith("-")) input.drop(1) else "-$input"
                        }
                        .semantics { contentDescription = "Toggle negative sign" },
                        contentAlignment = Alignment.Center) {
                        Text("−", fontSize = 28.sp, color = MidnightArena.Muted, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.width(210.dp).height(72.dp).clip(RoundedCornerShape(24.dp))
                        .background(MidnightArena.Card)
                        .border(1.5.dp, MidnightArena.Lime.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
                        .shake(wrongTick),
                        contentAlignment = Alignment.Center) {
                        Text(if (input.isEmpty()) " " else input, fontFamily = BarlowCondensed,
                            fontWeight = FontWeight.Bold, fontSize = 42.sp, color = MidnightArena.Text)
                    }
                    Spacer(Modifier.width(64.dp))
                }
                Box(Modifier.height(34.dp), contentAlignment = Alignment.Center) {
                    if (pointsTick > 0) FloatingPoints(points = lastPoints, trigger = pointsTick)
                }
            }
        }
        NumericKeypad(
            onDigit = { d ->
                if (!paused && !finished) {
                    val next = (input + d).take(7)
                    input = next
                    val answerText = question.answer.toString()
                    val digits = next.removePrefix("-")
                    val answerDigits = answerText.removePrefix("-")
                    when {
                        next == answerText -> submitInput(next)
                        digits.length >= answerDigits.length && next != answerText -> submitInput(next)
                    }
                }
            },
            onClear = { if (!paused) input = "" },
            onBackspace = { if (!paused) input = input.dropLast(1) },
            enabled = !paused && !finished,
            hapticsEnabled = settings.hapticsOn,
        )
        Spacer(Modifier.height(10.dp))
        Text("Combo: every 5 streak +10% points", color = MidnightArena.Faint, fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Spacer(Modifier.height(14.dp))
    }

    if (paused && !finished) {
        AlertDialog(
            onDismissRequest = { paused = false },
            containerColor = MidnightArena.Elevated,
            title = { Text("Paused", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = { Text("Clock is frozen for you and ${bot.name}.", color = MidnightArena.Muted) },
            confirmButton = { TextButton(onClick = { paused = false }) { Text("Resume", color = MidnightArena.Lime, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showQuit = true }) { Text("Quit bout", color = MidnightArena.Rose) } },
        )
    }
    if (showQuit) {
        AlertDialog(
            onDismissRequest = { showQuit = false },
            containerColor = MidnightArena.Elevated,
            title = { Text("Quit this bout?", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = { Text(
                if (elapsed >= 30_000) "Past halfway — quitting counts as a loss for rating."
                else "Before halfway — no rating change, no rewards.",
                color = MidnightArena.Muted) },
            confirmButton = { TextButton(onClick = { showQuit = false; paused = false; finish(resigned = true) }) {
                Text("Quit", color = MidnightArena.Rose, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showQuit = false }) { Text("Keep playing", color = MidnightArena.Lime) } },
        )
    }
}

@Composable
internal fun ResultScreen(bout: BoutOutcome, name: String, onRematch: () -> Unit, onHome: () -> Unit) {
    val title = when (bout.result) {
        SessionResults.WIN -> "VICTORY"
        SessionResults.DRAW -> "DRAW"
        SessionResults.RESIGN -> "RESIGNED"
        else -> "DEFEAT"
    }
    val titleColor = if (bout.result == SessionResults.WIN) MidnightArena.Lime else MidnightArena.Text
    val summary = remember(bout.sessionId) {
        Analysis.summarize(bout.samples.ifEmpty { bout.answers.map { it.toPresetSample() } })
    }
    val fastest = bout.fastestMs ?: bout.answers.filter { it.correct }.minOfOrNull { it.solveMs }
    val delta = bout.ratingAfter - bout.ratingBefore
    val nextBand = Rating.nextBand(bout.ratingAfter)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(20.dp))
            Text(title, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = 64.sp,
                color = titleColor, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Text("${bout.gameName} vs ${bout.bot.name} · ${bout.durationLabel}" + if (bout.placement) " · Placement ${bout.placementGamesAfter}/5" else "",
                color = MidnightArena.Muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            GlassCard(Modifier.fillMaxWidth(), cornerRadius = 32.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PlayerMedallion(initials = name.take(2).uppercase().ifBlank { "π" }, size = 76.dp,
                            winner = bout.result == SessionResults.WIN)
                        Spacer(Modifier.height(6.dp))
                        Text("YOU", color = MidnightArena.Lime, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        CountUpText(target = bout.score, style = MaterialTheme.typography.displayMedium.copy(
                            fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold))
                    }
                    Text("VS", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        color = MidnightArena.Faint, fontSize = 22.sp)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        BotMedallion(tier = bout.bot.tier, size = 76.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(bout.bot.name.uppercase(), color = MidnightArena.Muted, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text("%,d".format(bout.botScore), fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                            fontSize = 44.sp, color = MidnightArena.Muted)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("${bout.correct} correct of ${bout.attempted} attempted", color = MidnightArena.Faint,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 13.sp)
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        SectionLabel("Rating")
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("%,d".format(bout.ratingBefore), color = MidnightArena.Muted, fontSize = 22.sp)
                            Text("  →  ", color = MidnightArena.Faint)
                            CountUpText(target = bout.ratingAfter, startFrom = bout.ratingBefore,
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold))
                            Spacer(Modifier.width(8.dp))
                            Text(if (delta >= 0) "+$delta" else "$delta",
                                color = if (delta >= 0) MidnightArena.Lime else MidnightArena.Rose,
                                fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                        }
                    }
                    StatChip(Rating.bandFor(bout.ratingAfter).name, icon = Icons.Filled.EmojiEvents,
                        tint = MidnightArena.Violet)
                }
                if (nextBand != null) {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(progress = { Rating.progressInBand(bout.ratingAfter) },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        color = MidnightArena.Lime, trackColor = MidnightArena.Elevated)
                    Spacer(Modifier.height(6.dp))
                    Text("Progress to ${nextBand.name} · ${bout.ratingAfter} / ${nextBand.minRating}",
                        color = MidnightArena.Muted, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("Solve quality")
                    Spacer(Modifier.weight(1f))
                    if (fastest != null) StatChip("Fastest ${"%.1f".format(fastest / 1000.0)}s",
                        icon = Icons.Filled.Bolt, tint = MidnightArena.Lime)
                }
                Spacer(Modifier.height(14.dp))
                if (summary.total == 0) {
                    Text("No answers recorded this bout.", color = MidnightArena.Muted)
                } else {
                    Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
                        SolveClass.entries.forEach { sc ->
                            val f = summary.fractionOf(sc).toFloat()
                            if (f > 0f) Box(Modifier.weight(f).fillMaxHeight().background(solveColor(sc)))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SolveClass.entries.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { sc ->
                                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(9.dp).clip(CircleShape).background(solveColor(sc)))
                                    Spacer(Modifier.width(6.dp))
                                    Text("${sc.label} ${summary.countOf(sc)}", color = MidnightArena.Muted, fontSize = 13.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (bout.xpEarned > 0) item { StatChip("+${bout.xpEarned} XP", icon = Icons.Filled.Star, tint = MidnightArena.Violet) }
                if (bout.piesEarned > 0) item { StatChip("+${bout.piesEarned} Pies", icon = Icons.Filled.Paid, tint = MidnightArena.Gold) }
                if (bout.streakDays > 0) item { StatChip("Streak day ${bout.streakDays}",
                    icon = Icons.Filled.LocalFireDepartment, tint = MidnightArena.Lime) }
            }
            Spacer(Modifier.height(22.dp))
            PrimaryCta(
                text = if (bout.placement && bout.placementGamesAfter < 5)
                    "Next placement game ${bout.placementGamesAfter + 1} of 5" else "Rematch",
                onClick = onRematch, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            val shareContext = LocalContext.current
            OutlinedButton(onClick = { ShareCard.share(shareContext, bout, name) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Filled.Share, null, tint = MidnightArena.Lime)
                Spacer(Modifier.width(8.dp))
                Text("Share result card", color = MidnightArena.Lime, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onHome, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Back to Arena", color = MidnightArena.Muted)
            }
        }
    }
}

private fun solveColor(sc: SolveClass): Color = when (sc) {
    SolveClass.ZAP -> MidnightArena.Lime
    SolveClass.FLOW -> MidnightArena.Cyan
    SolveClass.GRIND -> MidnightArena.Violet
    SolveClass.CHOKE -> Color(0xFFF59E0B)
    SolveClass.FREEZE -> MidnightArena.Rose
}
