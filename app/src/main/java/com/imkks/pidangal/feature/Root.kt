package com.imkks.pidangal.feature

import androidx.activity.compose.BackHandler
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
import com.imkks.pidangal.games.blitz.AbilityPreset
import com.imkks.pidangal.games.bots.BotProfile
import com.imkks.pidangal.games.bots.BotSimulator
import com.imkks.pidangal.games.drills.DrillInsights
import com.imkks.pidangal.games.sprint.SprintScoring
import com.imkks.pidangal.games.seedhi.SeedhiLadder
import com.imkks.pidangal.games.sprint.SprintSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Tab(val label: String, val icon: ImageVector) {
    PLAY("Play", Icons.Filled.PlayArrow),
    GAMES("Games", Icons.Filled.SportsEsports),
    SEEDHI("Seedhi", Icons.Filled.Stairs),
    PROGRESS("Progress", Icons.Filled.BarChart),
    PROFILE("Profile", Icons.Filled.Person),
}

sealed interface Screen {
    data object Welcome : Screen
    data object Setup : Screen
    data class Main(val tab: Tab = Tab.PLAY) : Screen
    /** [fromGames]: entered via Games tab / Home rail, so back lands on Games. */
    data class GameDetail(val game: String = "sprint", val fromGames: Boolean = false) : Screen
    data class Game(
        val tier: Int,
        val placement: Boolean = false,
        val game: String = "sprint",
        /** Chosen bout difficulty; placement always runs STANDARD (honest calibration). */
        val difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    ) : Screen
    data class Result(val bout: BoutOutcome) : Screen
    /** [fromGames]: entered via the all-games index, so back lands on Games. */
    data class Drills(val fromGames: Boolean = false) : Screen
    /**
     * Solo practice for [game] (Arena id or Seedhi type). [origin] is the
     * exact screen exit returns to: Games tab, game detail, Seedhi tab or
     * Play. Practice never writes rating/Pies/streak/quests.
     */
    data class Practice(val game: String, val origin: Screen) : Screen
}

/** Tab a game detail returns to: Games when entered from Games/rail, else Play. */
internal fun detailBackTab(fromGames: Boolean): Tab =
    if (fromGames) Tab.GAMES else Tab.PLAY

/** Tab Drills returns to: Games from the all-games index, else Play. */
internal fun drillsBackTab(fromGames: Boolean): Tab =
    if (fromGames) Tab.GAMES else Tab.PLAY

// PRACTICE-DISPATCH-BEGIN
/**
 * Practice content dispatch. Difficulty is local state for this sitting
 * only (seeded by [startDifficulty]); changing it never writes the global
 * bout-difficulty pref. Exit returns to [origin] exactly; FIGHT (Arena
 * games) goes to that game's detail. No economy writes happen here.
 */
@Composable
private fun PracticeRouteScreen(
    game: String,
    origin: Screen,
    startDifficulty: BoutDifficulty,
    onExit: () -> Unit,
    onFight: (String) -> Unit,
) {
    var practiceDifficulty by remember(game, origin) { mutableStateOf(startDifficulty) }
    val onPracticeDifficultyChange: (BoutDifficulty) -> Unit = { practiceDifficulty = it }
    when (practiceRouteFor(game)) {
        PracticeRoute.MATH -> PracticeMathScreen(
            game = game,
            difficulty = practiceDifficulty,
            onDifficultyChange = onPracticeDifficultyChange,
            onExit = onExit,
            onFight = onFight,
        )
        PracticeRoute.PUZZLE -> PracticePuzzleScreen(
            game = game,
            difficulty = practiceDifficulty,
            onDifficultyChange = onPracticeDifficultyChange,
            onExit = onExit,
            onFight = onFight,
        )
        PracticeRoute.SEEDHI -> PracticeSeedhiScreen(
            type = game,
            difficulty = practiceDifficulty,
            onDifficultyChange = onPracticeDifficultyChange,
            onExit = onExit,
        )
        null -> Column(
            Modifier.fillMaxSize().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                "Unknown game",
                fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                fontSize = 36.sp, color = MidnightArena.Text,
            )
            Spacer(Modifier.height(16.dp))
            PrimaryCta("Done", onClick = onExit)
        }
    }
}
// PRACTICE-DISPATCH-END

/** First FIGHT/START on a game auto-shows its visual how-to, once. */
internal fun shouldAutoShowHowTo(game: String, seenHowTo: Set<String>): Boolean =
    game !in seenHowTo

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
    val seed: Long = 0L,
    val startedAt: Long = 0L,
    val rated: Boolean = true,
    /** Difficulty the bout was played at (drives rating/Pies adjustment + result copy). */
    val difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    val placementWinsAfter: Int = 0,
    val placementLossesAfter: Int = 0,
)

@Composable
fun PiDangalRoot(repo: PiRepository, prefs: PiPrefs) {
    val settings by prefs.settings.collectAsState(initial = PiSettings())
    val profile by repo.profile.collectAsState(initial = null)
    val ratingState by repo.overallRating.collectAsState(initial = null)
    val allRatings by repo.ratings.collectAsState(initial = emptyList())
    val pies by repo.piesBalance.collectAsState(initial = 0)
    val xp by repo.xpTotal.collectAsState(initial = 0)
    val streakRows by repo.streakDays.collectAsState(initial = emptyList())
    val quests by repo.todayQuests.collectAsState(initial = emptyList())
    val sessions by repo.recentSessions.collectAsState(initial = emptyList())
    val totalSessions by repo.sessionCount.collectAsState(initial = 0)
    val totalWins by repo.totalWins.collectAsState(initial = 0)
    val totalCorrect by repo.totalCorrect.collectAsState(initial = 0)
    val totalAttempted by repo.totalAttempted.collectAsState(initial = 0)
    val placementWins by repo.placementWins.collectAsState(initial = 0)
    val badges by repo.badges.collectAsState(initial = emptyList())
    val shields by repo.shields.collectAsState(initial = null)
    val seedhi by repo.seedhi.collectAsState(initial = null)
    val recentAnswers by repo.recentAnswers.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var screen by remember { mutableStateOf<Screen?>(null) }
    var loaded by remember { mutableStateOf(false) }
    // Bout difficulty: persisted choice, else the new-player default.
    // Local override keeps the selector responsive before DataStore emits.
    val storedDifficulty by prefs.boutDifficulty.collectAsState(initial = null)
    var localDifficulty by remember { mutableStateOf<BoutDifficulty?>(null) }
    var pendingSkillRating by remember { mutableIntStateOf(1000) }

    LaunchedEffect(Unit) {
        repo.ensureSeeded()
        repo.ensureTodayQuests()
        // Auto-apply streak shields across up to MAX_SHIELDS consecutive missed days
        // bridging back to the last covered (qualified or shielded) date.
        val rows = repo.streakDays.first()
        val covered = rows.filter { it.qualified || it.shieldUsed }
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
            .toMutableSet()
        val today = LocalDate.now()
        val heldShields = repo.shields.first()?.count ?: 0
        if (today !in covered && today.minusDays(1) !in covered && heldShields > 0) {
            val missing = mutableListOf<LocalDate>()
            var probe = today.minusDays(1)
            while (missing.size <= heldShields && probe !in covered) {
                missing.add(probe)
                probe = probe.minusDays(1)
            }
            // Bridge only if an active covered day sits directly before the gap.
            if (probe in covered && missing.size <= heldShields) {
                for (day in missing.asReversed()) {
                    if (repo.useShieldForDate(day.toString())) covered.add(day)
                }
            }
        }
        // Reset shield-earn milestone tracking when the streak is actually broken.
        val refreshedRows = repo.streakDays.first()
        val qDates = refreshedRows.filter { it.qualified }
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.toSet()
        val sDates = refreshedRows.filter { it.shieldUsed }
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.toSet()
        if (Streak.currentStreak(qDates, today, sDates) == 0) {
            repo.onStreakBroken()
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
    val gamesPlayed = ratingState?.gamesPlayed ?: 0
    val difficulty = localDifficulty ?: storedDifficulty
        ?: BoutDifficulty.defaultFor(rating, gamesPlayed)
    fun onDifficultyChange(next: BoutDifficulty) {
        localDifficulty = next
        scope.launch { prefs.setBoutDifficulty(next) }
    }
    val ratingsByScope = remember(allRatings) { allRatings.associateBy { it.scope } }
    // Row 4 + easy variety: category difficulty is seeded/capped from the
    // overall rating (never a fresh 1200 ambush). Return the RAW base:
    // every engine/shape helper applies difficulty.contentRating itself,
    // so lifting here too double-applied Hard's +200 (bug hunt 2026-12-27).
    fun difficultyRatingFor(gameType: String): Int {
        val cat = ratingsByScope[RatingScopes.forGame(gameType)]
        return PiRepository.categoryDifficultyRating(
            rating, cat?.value ?: PiRepository.STARTING_RATING,
        )
    }
    // Row 2 placement counts: draws count as relief, like losses.
    val placementGamesDone = ratingState?.placementGames ?: 0
    val placementLosses = (placementGamesDone - placementWins).coerceAtLeast(0)
    val nextPlacementTier = placementTier(placementWins, placementLosses)
    val qualifiedDates = streakRows.filter { it.qualified }.mapNotNull {
        runCatching { LocalDate.parse(it.date) }.getOrNull()
    }.toSet()
    val shieldDates = streakRows.filter { it.shieldUsed }.mapNotNull {
        runCatching { LocalDate.parse(it.date) }.getOrNull()
    }.toSet()
    val coveredDates = qualifiedDates + shieldDates
    val today = LocalDate.now()
    val yesterday = today.minusDays(1)
    val streak = Streak.currentStreak(qualifiedDates, today, shieldDates)
    val streakAtRisk = Streak.isAtRisk(qualifiedDates, today, shieldDates)
    val canRepairYesterday = yesterday !in coveredDates && yesterday.minusDays(1) in coveredDates
    val repairedStreakPreview = if (canRepairYesterday) {
        Streak.currentStreak(qualifiedDates, today, shieldDates + yesterday)
    } else 0
    val name = profile?.name?.ifBlank { "Player" } ?: settings.playerName.ifBlank { "Player" }

    // Weak Ability presets derived from recent arithmetic answers for Ability auto-mix weighting.
    val weakAbilityPresets = remember(recentAnswers, rating) {
        val abilityNames = AbilityPreset.entries.map { it.name }.toSet()
        val samples = recentAnswers
            .filter { it.ms > 0 && it.preset in abilityNames }
            .map { PresetSample(it.preset, it.correct, it.ms, SprintScoring.parMsFor(rating)) }
        if (samples.size < Analysis.MIN_SAMPLE_FOR_INSIGHT) emptySet()
        else Analysis.presetStats(samples)
            .filter { it.count >= Analysis.MIN_PRESET_SAMPLE && it.accuracy < DrillInsights.STRONG_ACCURACY }
            .take(2)
            .mapNotNull { stat -> AbilityPreset.entries.firstOrNull { it.name == stat.preset } }
            .toSet()
    }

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
                    onSkillSelected = { pendingSkillRating = it },
                    onPlayPlacement = { playerName, goal, daily ->
                        scope.launch {
                            repo.completeOnboarding(playerName, goal, daily)
                            // Row 5: New 900 / Okay 1000 / Fast 1200.
                            repo.applyOnboardingSkill(pendingSkillRating)
                            screen = Screen.Game(
                                placementTier(0, 0), placement = true,
                                difficulty = BoutDifficulty.STANDARD,
                            )
                        }
                    },
                    onSkipPlacement = { playerName, goal, daily ->
                        scope.launch {
                            repo.completeOnboarding(playerName, goal, daily)
                            repo.applyOnboardingSkill(pendingSkillRating)
                            val cur = repo.overallRating.first() ?: RatingState(
                                scope = RatingScopes.OVERALL,
                                value = pendingSkillRating,
                                gamesPlayed = 0,
                                placementDone = true,
                                placementGames = 0,
                            )
                            repo.saveRating(cur.copy(placementDone = true))
                            screen = Screen.Main()
                        }
                    },
                )
                is Screen.Main -> MainShell(
                    repo = repo, seedhiProgress = seedhi,
                    tab = s.tab,
                    onTab = { screen = Screen.Main(it) },
                    name = name, rating = rating, ratingState = ratingState, ratings = allRatings,
                    pies = pies, xp = xp, streak = streak, streakAtRisk = streakAtRisk, quests = quests,
                    sessions = sessions, totalSessions = totalSessions, totalWins = totalWins,
                    totalCorrect = totalCorrect, totalAttempted = totalAttempted,
                    badges = badges, shields = shields?.count ?: 0,
                    seedhiLevel = seedhi?.level ?: 1, settings = settings, recentAnswers = recentAnswers,
                    onSprint = { screen = Screen.GameDetail("sprint") },
                    onGame = { g -> screen = Screen.GameDetail(g) },
                    onGameFromGames = { g -> screen = Screen.GameDetail(g, fromGames = true) },
                    onPracticeFromGames = { g ->
                        screen = Screen.Practice(g, origin = Screen.Main(Tab.GAMES))
                    },
                    onPracticeSeedhi = { type ->
                        screen = Screen.Practice(type, origin = Screen.Main(Tab.SEEDHI))
                    },
                    onHowToSeen = { g -> scope.launch { prefs.setHowToSeen(g) } },
                    onPlacement = {
                        screen = Screen.Game(nextPlacementTier, placement = true,
                            difficulty = BoutDifficulty.STANDARD)
                    },
                    difficulty = difficulty,
                    onDifficultyChange = { onDifficultyChange(it) },
                    onDrills = { screen = Screen.Drills() },
                    onDrillsFromGames = { screen = Screen.Drills(fromGames = true) },
                    onClaimQuest = { qid -> scope.launch { repo.claimQuest(DateKeys.today(), qid) } },
                    onToggleSound = { scope.launch { prefs.setSoundOn(it) } },
                    onToggleHaptics = { scope.launch { prefs.setHapticsOn(it) } },
                    onToggleMotion = { scope.launch { prefs.setReducedMotion(it) } },
                    onBuyShield = {
                        scope.launch {
                            val held = shields?.count ?: 0
                            if (held < 2 && repo.spendPies(
                                    "shield:buy:${System.currentTimeMillis()}",
                                    Economy.STREAK_SHIELD_COST_PIES, "shield_buy", null,
                                )
                            ) {
                                repo.setShields(held + 1)
                            }
                        }
                    },
                    canRepairStreak = canRepairYesterday,
                    repairedStreakPreview = repairedStreakPreview,
                    onRepairStreak = {
                        scope.launch {
                            repo.repairStreakWithPies(yesterday.toString(), restoredStreakDays = repairedStreakPreview)
                        }
                    },
                )
                is Screen.GameDetail -> {
                    val gameCount by repo.countByGame(s.game).collectAsState(initial = 0)
                    val gameWins by repo.winsByGame(s.game).collectAsState(initial = 0)
                    val gameBestScore by repo.bestScore(s.game).collectAsState(initial = null)
                    val gameBestCorrect by repo.bestCorrect(s.game).collectAsState(initial = null)
                    GameDetailScreen(
                        game = s.game, rating = rating, sessions = sessions,
                        onBack = { screen = Screen.Main(detailBackTab(s.fromGames)) },
                        onStart = { tier ->
                            screen = Screen.Game(tier, game = s.game, difficulty = difficulty)
                        },
                        gameCount = gameCount, gameWins = gameWins,
                        gameBestScore = gameBestScore, gameBestCorrect = gameBestCorrect,
                        difficulty = difficulty,
                        onDifficultyChange = { onDifficultyChange(it) },
                        gamesPlayed = gamesPlayed, totalWins = totalWins,
                        seenHowTo = settings.seenHowTo,
                        onHowToSeen = { g -> scope.launch { prefs.setHowToSeen(g) } },
                        onPractice = { screen = Screen.Practice(s.game, origin = s) },
                    )
                }
                is Screen.Game -> if (s.game in PUZZLE_GAMES) PuzzleGameScreen(
                    game = s.game, tier = s.tier, rating = rating, gamesPlayed = gamesPlayed,
                    settings = settings,
                    onFinish = { outcome ->
                        scope.launch {
                            screen = Screen.Result(
                                recordBout(repo, outcome, ratingState, s.difficulty, placementWins),
                            )
                        }
                    },
                    difficultyRating = difficultyRatingFor(s.game),
                    difficulty = s.difficulty,
                ) else if (s.game != "sprint") BlitzGameScreen(
                    game = s.game, tier = s.tier, rating = rating, gamesPlayed = gamesPlayed,
                    settings = settings,
                    weakPresets = if (s.game == "ability") weakAbilityPresets else emptySet(),
                    onFinish = { outcome ->
                        scope.launch {
                            screen = Screen.Result(
                                recordBout(repo, outcome, ratingState, s.difficulty, placementWins),
                            )
                        }
                    },
                    difficultyRating = difficultyRatingFor(s.game),
                    difficulty = s.difficulty,
                ) else GameScreen(
                    tier = s.tier, placement = s.placement, rating = rating,
                    placementGames = placementGamesDone,
                    gamesPlayed = gamesPlayed,
                    settings = settings,
                    onFinish = { outcome ->
                        scope.launch {
                            val recorded = recordBout(
                                repo, outcome, ratingState, s.difficulty, placementWins,
                            )
                            screen = Screen.Result(recorded)
                        }
                    },
                    onQuitToHome = { screen = Screen.Main() },
                    // Placement content follows the overall rating directly;
                    // Arena Sprint uses the category + difficulty content rating.
                    difficultyRating = if (s.placement) rating else difficultyRatingFor(s.game),
                    difficulty = s.difficulty,
                )
                is Screen.Result -> ResultScreen(
                    bout = s.bout, name = name,
                    onRematch = {
                        val continuingPlacement = s.bout.placement && s.bout.placementGamesAfter < Rating.PLACEMENT_GAMES
                        val nextTier = if (continuingPlacement) {
                            // Row 2: wins step up, losses relieve back down.
                            placementTier(s.bout.placementWinsAfter, s.bout.placementLossesAfter)
                        } else {
                            s.bout.bot.tier
                        }
                        screen = Screen.Game(
                            nextTier, placement = continuingPlacement, game = s.bout.gameType,
                            difficulty = if (continuingPlacement) BoutDifficulty.STANDARD
                                else s.bout.difficulty,
                        )
                    },
                    onHome = { screen = Screen.Main() },
                    onGames = { screen = Screen.Main(Tab.GAMES) },
                )
                is Screen.Drills -> DrillsScreen(
                    repo, settings,
                    onBack = { screen = Screen.Main(drillsBackTab(s.fromGames)) },
                )
                // PRACTICE-DISPATCH-BEGIN
                is Screen.Practice -> {
                    // Solo practice: local difficulty only. A never-played
                    // game starts Easy; the global bout-difficulty pref is
                    // neither read as a write target nor overwritten here.
                    // Seedhi types have no per-type play count, so a type
                    // whose how-to was never seen counts as never played.
                    val playedCount by repo.countByGame(s.game)
                        .collectAsState(initial = null)
                    val effectivePlayedCount = if (s.game in PRACTICE_SEEDHI_TYPES) {
                        if (s.game in settings.seenHowTo) 1 else 0
                    } else {
                        playedCount
                    }
                    if (effectivePlayedCount == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "π", color = MidnightArena.Lime, fontSize = 72.sp,
                                fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                            )
                        }
                    } else {
                        PracticeRouteScreen(
                            game = s.game,
                            origin = s.origin,
                            startDifficulty = practiceStartDifficulty(
                                difficulty, effectivePlayedCount,
                            ),
                            onExit = { screen = s.origin },
                            onFight = { g -> screen = practiceFightDetail(g, s.origin) },
                        )
                    }
                }
                // PRACTICE-DISPATCH-END
            }
        }
    }
}

/**
 * Placement opponent (row 2): game 1 vs Tier 1 Chotu, a win steps the next
 * bot up, a loss (or draw) relieves it back down — never the old ratchet
 * that punished winning and never relieved losing.
 */
internal fun placementTierFromSessions(sessions: List<GameSession>): Int {
    val placement = sessions.filter { it.mode == "placement" }
    val wins = placement.count { it.result == SessionResults.WIN }
    val losses = placement.count { it.result != SessionResults.WIN }
    return placementTier(wins, losses)
}

/** Recommended base tier before the difficulty offset (row 3 warm-up). */
internal fun recommendedBaseTier(
    rating: Int, gamesPlayed: Int, wins: Int, difficulty: BoutDifficulty,
): Int = if (difficulty == BoutDifficulty.HARD) {
    Rating.recommendedBotTier(rating)
} else {
    WarmUp.recommendedTier(rating, gamesPlayed, wins)
}

/** True when the warm-up rule actually stepped the default opponent down. */
internal fun isWarmUpOpponent(
    rating: Int, gamesPlayed: Int, wins: Int, difficulty: BoutDifficulty,
): Boolean = difficulty != BoutDifficulty.HARD &&
    WarmUp.applies(gamesPlayed, wins) &&
    WarmUp.recommendedTier(rating, gamesPlayed, wins) < Rating.recommendedBotTier(rating)

/** Default bot tier for a bout at [difficulty] (manual picks bypass this). */
internal fun defaultBoutTier(
    rating: Int, gamesPlayed: Int, wins: Int, difficulty: BoutDifficulty,
): Int = difficulty.adjustedTier(recommendedBaseTier(rating, gamesPlayed, wins, difficulty))

// ---------------------------------------------------------------------------
// Visual-first helpers: icon + number, rival ladder. Words stay 1–3.
// ---------------------------------------------------------------------------

/** Glyph + big number chip. The unit of information in the redesign. */
@Composable
private fun IconNumber(
    kind: GlyphKind,
    text: String,
    tint: Color = MidnightArena.Text,
    modifier: Modifier = Modifier,
    glyphSize: androidx.compose.ui.unit.Dp = 22.dp,
    fontSize: androidx.compose.ui.unit.TextUnit = 18.sp,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(MidnightArena.Card.copy(alpha = 0.85f))
            .border(1.dp, MidnightArena.Border, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .semantics { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(kind = kind, modifier = Modifier.size(glyphSize))
        Spacer(Modifier.width(7.dp))
        Text(text, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
            fontSize = fontSize, color = tint)
    }
}

/** Bare glyph + number, no chip chrome (inside cards). */
@Composable
private fun GlyphNumber(
    kind: GlyphKind,
    text: String,
    tint: Color = MidnightArena.Text,
    glyphSize: androidx.compose.ui.unit.Dp = 26.dp,
    fontSize: androidx.compose.ui.unit.TextUnit = 24.sp,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Glyph(kind = kind, modifier = Modifier.size(glyphSize))
        Spacer(Modifier.width(6.dp))
        Text(text, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
            fontSize = fontSize, color = tint)
    }
}

/**
 * The 8 computer rivals as a visual ladder. [selectedTier] is ringed;
 * rivals above [lockedAboveTier] render as locked silhouettes (tease only,
 * still tappable when [onPick] is set — manual pick is never blocked).
 */
@Composable
private fun RivalLadderRow(
    selectedTier: Int,
    modifier: Modifier = Modifier,
    avatarSize: androidx.compose.ui.unit.Dp = 52.dp,
    lockedAboveTier: Int = 8,
    showNames: Boolean = true,
    onPick: ((Int) -> Unit)? = null,
) {
    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 2.dp),
    ) {
        items(BotProfile.TIERS) { rival ->
            val selected = rival.tier == selectedTier
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        if (selected) MidnightArena.Lime.copy(alpha = 0.12f)
                        else Color.Transparent,
                    )
                    .border(
                        if (selected) 2.dp else 1.dp,
                        if (selected) MidnightArena.Lime else MidnightArena.Border,
                        RoundedCornerShape(20.dp),
                    )
                    .then(
                        if (onPick != null) Modifier.clickable(role = Role.RadioButton) {
                            onPick(rival.tier)
                        } else Modifier,
                    )
                    .semantics {
                        semanticsSelected = selected
                        contentDescription = "Rival ${rival.name}" +
                            if (rival.tier > lockedAboveTier) ", locked" else ""
                    }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                RivalAvatar(
                    tier = rival.tier,
                    modifier = Modifier.size(avatarSize),
                    mood = if (selected) RivalMood.FIERCE else RivalMood.NEUTRAL,
                    locked = rival.tier > lockedAboveTier,
                )
                if (showNames) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        rival.name,
                        color = if (selected) MidnightArena.Lime else MidnightArena.Muted,
                        fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

/** Short quest label + glyph, keyed by stored quest id. */
private fun questGlyph(questId: String): GlyphKind = when {
    questId.startsWith("win") -> GlyphKind.TROPHY
    questId.startsWith("seedhi") -> GlyphKind.PATH
    questId.startsWith("sprint") -> GlyphKind.TARGET
    else -> GlyphKind.BOLT
}

private fun questShortLabel(questId: String, target: Int): String = when {
    questId.startsWith("win") -> "Win $target"
    questId.startsWith("seedhi") -> "Seedhi $target"
    questId.startsWith("sprint") -> "1500+"
    else -> "Play $target"
}

private fun difficultyGlyph(difficulty: BoutDifficulty): GlyphKind = when (difficulty) {
    BoutDifficulty.EASY -> GlyphKind.LEAF
    BoutDifficulty.STANDARD -> GlyphKind.BALANCE
    BoutDifficulty.HARD -> GlyphKind.FLAME
}

private suspend fun recordBout(
    repo: PiRepository,
    o: BoutOutcome,
    before: RatingState?,
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    placementWinsBefore: Int = 0,
): BoutOutcome {
    // Easy variety: the game screens compute the raw rating delta; the
    // chosen difficulty adjusts it here (Easy defeat = 0) and scales Pies.
    val rawDelta = o.ratingAfter - o.ratingBefore
    val adjustedRatingAfter = if (o.rated) {
        o.ratingBefore + difficulty.adjustRatingDelta(rawDelta.toDouble()).roundToInt()
    } else {
        o.ratingAfter
    }
    val basePies = when (o.result) {
        SessionResults.WIN -> Economy.winPies(o.bot.tier)
        SessionResults.DRAW -> Economy.DRAW_PIES
        else -> Economy.LOSS_PIES
    }
    val piesAwarded = if (o.rated) difficulty.adjustPies(basePies) else 0
    val placementWinsAfter = placementWinsBefore +
        if (o.placement && o.rated && o.result == SessionResults.WIN) 1 else 0
    val placementGamesAfterCount = (before?.placementGames ?: 0) +
        (if (o.placement && o.rated) 1 else 0)
    val placementLossesAfter = (placementGamesAfterCount - placementWinsAfter).coerceAtLeast(0)
    val today = DateKeys.today()
    val now = System.currentTimeMillis()
    val session = GameSession(
        id = o.sessionId, gameType = o.gameType,
        mode = if (o.placement) "placement" else if (!o.rated && o.gameType == "flash_anzan") "practice" else "bot_duel",
        botTier = o.bot.tier,
        startedAt = if (o.startedAt > 0L) o.startedAt else now - 60_000L,
        endedAt = now, score = o.score, botScore = o.botScore,
        result = o.result, ratingBefore = o.ratingBefore, ratingAfter = adjustedRatingAfter,
        seed = if (o.seed != 0L) o.seed else o.sessionId.hashCode().toLong(),
        correctCount = o.correct, totalCount = o.attempted,
    )
    val answers = if (o.rows.isNotEmpty()) o.rows else o.answers.mapIndexed { i, a ->
        AnswerRow(
            sessionId = o.sessionId, idx = i, preset = a.question.preset.name,
            questionText = a.question.text, correctAnswer = a.question.answer.toString(),
            givenAnswer = a.givenAnswer?.toString(), correct = a.correct, ms = a.solveMs, points = a.points,
        )
    }
    val placementGamesBefore = before?.placementGames ?: 0
    val placementGamesAfter = if (o.placement && o.rated) {
        (placementGamesBefore + 1).coerceAtMost(Rating.PLACEMENT_GAMES)
    } else {
        placementGamesBefore
    }
    val gamesPlayedAfter = (before?.gamesPlayed ?: 0) + if (o.rated) 1 else 0
    val newRating = RatingState(
        scope = RatingScopes.OVERALL,
        value = if (o.rated) adjustedRatingAfter else (before?.value ?: o.ratingBefore),
        gamesPlayed = gamesPlayedAfter,
        placementDone = (before?.placementDone ?: false) || placementGamesAfter >= Rating.PLACEMENT_GAMES,
        placementGames = placementGamesAfter,
    )
    val catScope = RatingScopes.forGame(o.gameType)
    val categoryRating = if (o.rated && catScope != RatingScopes.OVERALL) {
        val catBefore = repo.getRating(catScope) ?: RatingState(
            scope = catScope,
            value = PiRepository.STARTING_RATING,
            gamesPlayed = 0,
            placementDone = true,
            placementGames = 0,
        )
        val fraction = when (o.result) {
            SessionResults.WIN -> 1.0
            SessionResults.DRAW -> 0.5
            else -> 0.0
        }
        // Row 4: seed/cap from overall, K from overall games (no per-category
        // K=40 re-arm), same difficulty adjustment as the overall delta.
        val overallBefore = before ?: RatingState(
            scope = RatingScopes.OVERALL, value = o.ratingBefore,
            gamesPlayed = 0, placementDone = true, placementGames = 0,
        )
        val catBase = if (catBefore.gamesPlayed == 0) {
            PiRepository.categoryDifficultyRating(o.ratingBefore, catBefore.value)
        } else {
            catBefore.value
        }
        val catDelta = PiRepository.categoryRatingDelta(
            catBefore, overallBefore, o.bot.rating, fraction,
        )
        catBefore.copy(
            value = (catBase + difficulty.adjustRatingDelta(catDelta).roundToInt())
                .coerceAtLeast(Rating.MIN_RATING),
            gamesPlayed = catBefore.gamesPlayed + 1,
            placementDone = true,
        )
    } else null
    val piesAwards = mutableListOf<LedgerAward>()
    if (o.rated && piesAwarded > 0) {
        // Row 18: losses/draws pay too; same idempotent session key.
        val reason = when (o.result) {
            SessionResults.WIN -> "win"
            SessionResults.DRAW -> "draw"
            else -> "loss"
        }
        piesAwards += LedgerAward(Economy.sessionWinKey(o.sessionId), piesAwarded, reason, o.sessionId)
    }
    val bandBefore = Rating.bandFor(o.ratingBefore).name
    val bandAfter = Rating.bandFor(adjustedRatingAfter).name
    if (o.rated && bandAfter != bandBefore && adjustedRatingAfter > o.ratingBefore) {
        piesAwards += LedgerAward(Economy.tierUpKey(bandAfter), Economy.TIER_UP_PIES, "tier_up", bandAfter)
    }
    if (o.placement && o.rated && placementGamesAfter >= Rating.PLACEMENT_GAMES) {
        piesAwards += LedgerAward(Economy.placementKey(), Economy.PLACEMENT_COMPLETE_PIES, "placement", null)
    }
    val xpAward = if (o.xpEarned > 0) LedgerAward("session:${o.sessionId}:xp", o.xpEarned, "bout", o.sessionId) else null
    val qualifyDate = if (o.rated) today else null
    val recorded = repo.recordSession(session, answers, piesAwards, xpAward, newRating, qualifyDate, categoryRating)
    if (recorded) {
        if (o.rated) {
            repo.ensureTodayQuests()
            repo.applySessionToQuests(
                today,
                o.result == SessionResults.WIN,
                o.gameType == "sprint" && o.score >= DailyQuests.SPRINT_QUEST_SCORE,
            )
            if (bandAfter != bandBefore && adjustedRatingAfter > o.ratingBefore) repo.awardBadge("band:$bandAfter")
            // Streak milestone pies (once per milestone day count, keyed) including shielded days!
            val rows = repo.streakDays.first()
            val qualified = rows.filter { it.qualified }
                .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.toSet()
            val shieldDates = rows.filter { it.shieldUsed }
                .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.toSet()
            val streakNow = Streak.currentStreak(qualified, LocalDate.now(), shieldDates)
            if (Streak.isMilestone(streakNow)) {
                repo.awardPies(
                    "streak:milestone:$streakNow",
                    Streak.milestonePies(streakNow),
                    "streak_milestone",
                    streakNow.toString(),
                )
            }
            repo.earnShieldIfDue(streakNow)
            if (o.result == SessionResults.WIN) repo.awardBadge("first-win")
            if (streakNow >= 7) repo.awardBadge("streak-7")
            if (streakNow >= 30) repo.awardBadge("streak-30")
            if (o.bot.tier >= 7 && o.result == SessionResults.WIN) repo.awardBadge("giant-slayer")
            return o.copy(
                ratingAfter = adjustedRatingAfter, piesEarned = piesAwarded,
                difficulty = difficulty,
                placementGamesAfter = placementGamesAfter, streakDays = streakNow,
                placementWinsAfter = placementWinsAfter,
                placementLossesAfter = placementLossesAfter,
            )
        }
        return o.copy(
            ratingAfter = adjustedRatingAfter, piesEarned = piesAwarded,
            difficulty = difficulty, placementGamesAfter = placementGamesAfter,
            placementWinsAfter = placementWinsAfter,
            placementLossesAfter = placementLossesAfter,
        )
    }
    return o.copy(
        ratingAfter = adjustedRatingAfter, piesEarned = piesAwarded,
        difficulty = difficulty, placementGamesAfter = placementGamesAfter,
        placementWinsAfter = placementWinsAfter,
        placementLossesAfter = placementLossesAfter,
    )
}

@Composable
internal fun WelcomeScreen(onStart: () -> Unit, onSkip: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        ArenaBackdrop(
            modifier = Modifier.fillMaxSize(),
            accent = MidnightArena.Violet,
        )
        Column(
            Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PiLogo(size = 40.dp)
                Spacer(Modifier.width(10.dp))
                Text("PI DANGAL", style = MaterialTheme.typography.titleLarge,
                    color = MidnightArena.Text, letterSpacing = 2.sp)
                Spacer(Modifier.weight(1f))
                Text("Skip", color = MidnightArena.Muted,
                    modifier = Modifier.clickable { onSkip() }.padding(8.dp))
            }
            Spacer(Modifier.weight(1f))
            // The rival is the pitch: one giant computer opponent to beat.
            RivalAvatar(
                tier = 4,
                modifier = Modifier.size(230.dp),
                mood = RivalMood.FIERCE,
            )
            Spacer(Modifier.height(18.dp))
            Text(
                "Dimaag ka dangal.",
                fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                fontSize = 52.sp, lineHeight = 52.sp, color = MidnightArena.Text,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text("Beat the computer.", color = MidnightArena.Muted, fontSize = 16.sp)
            Spacer(Modifier.height(22.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(1, 2, 3, 5, 6, 7, 8).forEach { tier ->
                    RivalAvatar(
                        tier = tier,
                        modifier = Modifier.size(40.dp),
                        mood = RivalMood.NEUTRAL,
                        locked = tier > 5,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            PrimaryCta("PLAY", onClick = onStart, modifier = Modifier.fillMaxWidth(),
                icon = Icons.AutoMirrored.Filled.ArrowForward)
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlyphNumber(GlyphKind.CLOCK, "60s", MidnightArena.Muted, 20.dp, 17.sp)
                GlyphNumber(GlyphKind.BOLT, "18 games", MidnightArena.Muted, 20.dp, 17.sp)
                GlyphNumber(GlyphKind.SHIELD, "Offline", MidnightArena.Muted, 20.dp, 17.sp)
            }
            Spacer(Modifier.height(22.dp))
        }
    }
}

@Composable
internal fun SetupScreen(
    onBack: () -> Unit,
    onPlayPlacement: (String, String, Int) -> Unit,
    onSkipPlacement: (String, String, Int) -> Unit,
    onSkillSelected: (Int) -> Unit = {},
) {
    BackHandler(onBack = onBack)
    var name by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf("memory") }
    var daily by remember { mutableIntStateOf(10) }
    // Row 5: self-selected starting point. Okay (1000) is the default;
    // Fast (1200) preserves the original harder start.
    var skillRating by remember { mutableIntStateOf(1000) }
    LaunchedEffect(skillRating) { onSkillSelected(skillRating) }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MidnightArena.Text)
                }
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) { i ->
                        Box(Modifier.size(if (i == 1) 28.dp else 8.dp, 8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (i == 1) MidnightArena.Lime else MidnightArena.Elevated))
                    }
                }
                Spacer(Modifier.weight(1f)); Spacer(Modifier.width(48.dp))
            }
            Spacer(Modifier.height(18.dp))
            Text("5 games.", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                fontSize = 48.sp, lineHeight = 48.sp, color = MidnightArena.Text)
            Text("Find your level.", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                fontSize = 48.sp, lineHeight = 48.sp, color = MidnightArena.Lime)
            Spacer(Modifier.height(18.dp))
            // Who you will meet: the rival ladder, Chotu first.
            RivalLadderRow(selectedTier = 1, avatarSize = 48.dp, lockedAboveTier = 4)
            Spacer(Modifier.height(8.dp))
            Text("First: Chotu · Computer rival", color = MidnightArena.Muted, fontSize = 13.sp)
            Spacer(Modifier.height(26.dp))
            SectionLabel("Your speed?")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    Triple(900, "New", GlyphKind.TURTLE),
                    Triple(1000, "Okay", GlyphKind.RABBIT),
                    Triple(1200, "Fast", GlyphKind.CHEETAH),
                ).forEach { (value, label, glyph) ->
                    val selected = skillRating == value
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(24.dp))
                            .background(
                                if (selected) MidnightArena.Lime.copy(alpha = 0.14f)
                                else MidnightArena.Card,
                            )
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) MidnightArena.Lime else MidnightArena.Border,
                                RoundedCornerShape(24.dp),
                            )
                            .clickable(role = Role.RadioButton) { skillRating = value }
                            .semantics {
                                semanticsSelected = selected
                                contentDescription = "$label at mental math"
                            }
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Glyph(kind = glyph, modifier = Modifier.size(56.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(label, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                            color = if (selected) MidnightArena.Lime else MidnightArena.Text)
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(24) },
                label = { Text("Name (optional)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MidnightArena.Text, unfocusedTextColor = MidnightArena.Text,
                    focusedBorderColor = MidnightArena.Lime, unfocusedBorderColor = MidnightArena.Border,
                    focusedLabelColor = MidnightArena.Lime, unfocusedLabelColor = MidnightArena.Muted,
                ),
            )
            Spacer(Modifier.height(26.dp))
            SectionLabel("Focus")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    Triple("speed", GlyphKind.BOLT, "Speed"),
                    Triple("memory", GlyphKind.STAR, "Memory"),
                    Triple("streak", GlyphKind.FLAME, "Streak"),
                ).forEach { (id, glyph, label) ->
                    val selected = goal == id
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(24.dp))
                            .background(
                                if (selected) MidnightArena.Lime.copy(alpha = 0.14f)
                                else MidnightArena.Card,
                            )
                            .border(
                                if (selected) 2.dp else 1.dp,
                                if (selected) MidnightArena.Lime else MidnightArena.Border,
                                RoundedCornerShape(24.dp),
                            )
                            .clickable(role = Role.RadioButton) { goal = id }
                            .semantics { semanticsSelected = selected }
                            .padding(vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Glyph(kind = glyph, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(6.dp))
                        Text(label, fontWeight = FontWeight.Bold, fontSize = 16.sp,
                            color = if (selected) MidnightArena.Lime else MidnightArena.Text)
                    }
                }
            }
            Spacer(Modifier.height(26.dp))
            SectionLabel("Daily")
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(MidnightArena.Card)
                    .border(1.dp, MidnightArena.Border, RoundedCornerShape(50)).padding(4.dp),
            ) {
                listOf(5, 10, 20).forEach { mins ->
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(50))
                            .background(if (daily == mins) MidnightArena.Lime else Color.Transparent)
                            .clickable(role = Role.RadioButton) { daily = mins }
                            .semantics {
                                semanticsSelected = daily == mins
                                contentDescription = "$mins minutes a day"
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("$mins min",
                            color = if (daily == mins) MidnightArena.OnPrimary else MidnightArena.Muted,
                            fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
            PrimaryCta("PLAY", onClick = { onPlayPlacement(name.trim(), goal, daily) },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.AutoMirrored.Filled.ArrowForward)
            Spacer(Modifier.height(6.dp))
            Text(
                "Skip · start ${"%,d".format(skillRating)}",
                color = MidnightArena.Muted,
                modifier = Modifier.fillMaxWidth()
                    .clickable { onSkipPlacement(name.trim(), goal, daily) }.padding(10.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Easy / Standard / Hard segmented control: glyph + one word, trade-offs
 * as icon + number chips underneath (shield = no rating loss, coin =
 * Pies multiplier). Honest numbers, no sentences.
 */
@Composable
internal fun DifficultySelector(
    difficulty: BoutDifficulty,
    onDifficultyChange: (BoutDifficulty) -> Unit,
    modifier: Modifier = Modifier,
    /** Solo practice: question difficulty only — no Pies/rating trade-offs. */
    practice: Boolean = false,
) {
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(MidnightArena.Card)
                .border(1.dp, MidnightArena.Border, RoundedCornerShape(20.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BoutDifficulty.entries.forEach { option ->
                val selected = option == difficulty
                Column(
                    Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp))
                        .background(if (selected) MidnightArena.Lime else Color.Transparent)
                        .clickable(role = Role.RadioButton) { onDifficultyChange(option) }
                        .semantics {
                            semanticsSelected = selected
                            contentDescription = if (practice) when (option) {
                                BoutDifficulty.EASY -> "Easy practice questions."
                                BoutDifficulty.STANDARD -> "Standard practice questions."
                                BoutDifficulty.HARD -> "Hard practice questions."
                            } else when (option) {
                                BoutDifficulty.EASY ->
                                    "Easy. Gentler rival, no rating loss, fewer Pies."
                                BoutDifficulty.STANDARD ->
                                    "Standard. Full Pies and rating."
                                BoutDifficulty.HARD ->
                                    "Hard. Stronger rival, bonus Pies and rating."
                            }
                        }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Glyph(kind = difficultyGlyph(option), modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(
                        option.label, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        color = if (selected) MidnightArena.OnPrimary else MidnightArena.Muted,
                    )
                }
            }
        }
        if (!practice) {
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (difficulty) {
                BoutDifficulty.EASY -> {
                    IconNumber(GlyphKind.SHIELD, "No loss", MidnightArena.Cyan)
                    IconNumber(GlyphKind.COIN, "×0.6", MidnightArena.Gold)
                }
                BoutDifficulty.STANDARD -> {
                    IconNumber(GlyphKind.COIN, "×1", MidnightArena.Gold)
                    IconNumber(GlyphKind.TROPHY, "Full rating", MidnightArena.Text)
                }
                BoutDifficulty.HARD -> {
                    IconNumber(GlyphKind.FLAME, "Stronger", MidnightArena.Rose)
                    IconNumber(GlyphKind.COIN, "×1.25", MidnightArena.Gold)
                }
            }
        }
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
    /** Games tab / Home rail entry: detail back returns to the Games tab. */
    onGameFromGames: (String) -> Unit = onGame,
    /** Solo practice entry from the Games tab (tile target / how-to sheet). */
    onPracticeFromGames: (String) -> Unit = {},
    /** Solo practice entry from the Seedhi tab (free, no ladder impact). */
    onPracticeSeedhi: (String) -> Unit = {},
    onHowToSeen: (String) -> Unit = {},
    onToggleSound: (Boolean) -> Unit, onToggleHaptics: (Boolean) -> Unit, onToggleMotion: (Boolean) -> Unit,
    onBuyShield: () -> Unit = {},
    streakAtRisk: Boolean? = null,
    totalSessions: Int = sessions.size,
    totalWins: Int = sessions.count { it.result == SessionResults.WIN },
    totalCorrect: Int = sessions.sumOf { it.correctCount },
    totalAttempted: Int = sessions.sumOf { it.totalCount },
    ratings: List<RatingState> = emptyList(),
    canRepairStreak: Boolean = false,
    repairedStreakPreview: Int = 0,
    onRepairStreak: () -> Unit = {},
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    onDifficultyChange: (BoutDifficulty) -> Unit = {},
    onDrills: () -> Unit = {},
    /** Drills entry from Games; back returns to the Games tab. */
    onDrillsFromGames: () -> Unit = onDrills,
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
                Tab.PLAY -> HomeScreen(
                    name, rating, ratingState, pies, streak, quests, sessions, seedhiLevel,
                    onSprint, onPlacement, onClaimQuest, onSeedhi = { onTab(Tab.SEEDHI) },
                    onGame = onGameFromGames, onGames = { onTab(Tab.GAMES) },
                    streakAtRisk = streakAtRisk,
                    canRepairStreak = canRepairStreak,
                    repairedStreakPreview = repairedStreakPreview,
                    onRepairStreak = onRepairStreak,
                    difficulty = difficulty,
                    onDifficultyChange = onDifficultyChange,
                    totalWins = totalWins,
                    onDrills = onDrills,
                )
                Tab.GAMES -> GamesScreen(
                    difficulty = difficulty,
                    onDifficultyChange = onDifficultyChange,
                    onGame = onGameFromGames,
                    onPractice = onPracticeFromGames,
                    seedhiLevel = seedhiLevel,
                    onSeedhiLadder = { onTab(Tab.SEEDHI) },
                    onDrills = onDrillsFromGames,
                )
                Tab.SEEDHI -> SeedhiScreen(
                    repo, seedhiProgress, pies, settings,
                    seenHowTo = settings.seenHowTo,
                    onHowToSeen = onHowToSeen,
                    onPracticeType = onPracticeSeedhi,
                )
                Tab.PROGRESS -> ProgressScreen(
                    rating, xp, sessions, recentAnswers,
                    totalSessions = totalSessions, totalWins = totalWins,
                    totalCorrect = totalCorrect, totalAttempted = totalAttempted,
                    ratings = ratings,
                    streak = streak,
                    badges = badges,
                )
                Tab.PROFILE -> ProfileScreen(
                    name, rating, pies, xp, streak, shields, sessions, badges, settings,
                    onToggleSound, onToggleHaptics, onToggleMotion, onBuyShield = onBuyShield,
                    backupStatus = backupStatus,
                    onExportBackup = { exportLauncher.launch("pidangal-backup.json") },
                    onImportBackup = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
                    totalSessions = totalSessions,
                    canRepairStreak = canRepairStreak,
                    onRepairStreak = onRepairStreak,
                    repairedStreakPreview = repairedStreakPreview,
                )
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
    streakAtRisk: Boolean? = null,
    canRepairStreak: Boolean = false,
    repairedStreakPreview: Int = 0,
    onRepairStreak: () -> Unit = {},
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    onDifficultyChange: (BoutDifficulty) -> Unit = {},
    totalWins: Int = sessions.count { it.result == SessionResults.WIN },
    onDrills: () -> Unit = {},
    /** Opens the Games tab (rail "All" chip + bottom card). */
    onGames: () -> Unit = {},
) {
    val gamesPlayed = ratingState?.gamesPlayed ?: 0
    val bot = BotProfile.forTier(defaultBoutTier(rating, gamesPlayed, totalWins, difficulty))
    val warmUp = isWarmUpOpponent(rating, gamesPlayed, totalWins, difficulty)
    val placementLeft = Rating.PLACEMENT_GAMES - (ratingState?.placementGames ?: 0)
    val placementPending = ratingState != null && !ratingState.placementDone && placementLeft in 1..Rating.PLACEMENT_GAMES &&
        (ratingState.placementGames > 0 || sessions.isEmpty())
    val placementDone = Rating.PLACEMENT_GAMES - placementLeft
    val bestSprint = sessions.filter { it.gameType == "sprint" }.maxOfOrNull { it.score }
    val nextRival = if (bot.tier < 8) BotProfile.forTier(bot.tier + 1) else null
    // Honest tease progress: rating position between this rival's anchor
    // and the next rival's anchor.
    val nextRivalFraction = if (nextRival != null) {
        ((rating - bot.rating).toFloat() / (nextRival.rating - bot.rating))
            .coerceIn(0f, 1f)
    } else 1f
    LazyColumn(state = listState ?: rememberLazyListState(),
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(14.dp))
            // Top strip: icon + number only.
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerMedallion(initials = name.take(2).uppercase().ifBlank { "π" }, size = 44.dp)
                Spacer(Modifier.width(10.dp))
                IconNumber(GlyphKind.FLAME, streak.toString(), MidnightArena.Lime)
                Spacer(Modifier.width(8.dp))
                IconNumber(GlyphKind.COIN, "%,d".format(pies), MidnightArena.Gold)
                Spacer(Modifier.weight(1f))
                IconNumber(GlyphKind.TROPHY, "%,d".format(rating), MidnightArena.Text)
            }
            Spacer(Modifier.height(16.dp))
            // Every game, one tap away — above placement + hero, never gated.
            GamesRail(
                difficulty = difficulty,
                placementPending = placementPending,
                onGame = onGame,
                onGames = onGames,
                onSeedhi = onSeedhi,
                onDrills = onDrills,
            )
            Spacer(Modifier.height(16.dp))
            if (canRepairStreak) {
                val repairCost = Economy.streakRepairCost(maxOf(streak, repairedStreakPreview))
                val canAfford = pies >= repairCost
                GlassCard(Modifier.fillMaxWidth(), borderColor = MidnightArena.Gold) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Glyph(kind = GlyphKind.FLAME, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Yesterday missed", fontWeight = FontWeight.Bold,
                                fontSize = 19.sp, color = MidnightArena.Text)
                            GlyphNumber(GlyphKind.FLAME, "$repairedStreakPreview days",
                                MidnightArena.Muted, 18.dp, 16.sp)
                        }
                        TextButton(onClick = onRepairStreak, enabled = canAfford) {
                            GlyphNumber(
                                GlyphKind.COIN, repairCost.toString(),
                                if (canAfford) MidnightArena.Gold else MidnightArena.Faint,
                                20.dp, 18.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
            val atRisk = streakAtRisk ?: (streak > 0 && !sessions.any {
                java.time.Instant.ofEpochMilli(it.endedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == LocalDate.now()
            })
            if (streak > 0 && atRisk && LocalTime.now().hour >= 17) {
                GlassCard(Modifier.fillMaxWidth(), borderColor = MidnightArena.Rose,
                    onClick = onSprint) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Glyph(kind = GlyphKind.FLAME, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("$streak-day flame. 60s saves it.",
                            fontWeight = FontWeight.Bold, fontSize = 18.sp,
                            color = MidnightArena.Text, modifier = Modifier.weight(1f))
                        Icon(Icons.Filled.PlayCircle, "Play", tint = MidnightArena.Lime,
                            modifier = Modifier.size(34.dp))
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
            if (placementPending) {
                GlassCard(Modifier.fillMaxWidth(), borderColor = MidnightArena.Violet) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RivalAvatar(tier = bot.tier, modifier = Modifier.size(64.dp),
                            mood = RivalMood.FIERCE)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Find your level", fontWeight = FontWeight.Bold,
                                fontSize = 20.sp, color = MidnightArena.Text)
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                repeat(Rating.PLACEMENT_GAMES) { i ->
                                    Box(
                                        Modifier.size(12.dp).clip(CircleShape)
                                            .background(
                                                when {
                                                    i < placementDone -> MidnightArena.Lime
                                                    i == placementDone -> MidnightArena.Violet
                                                    else -> MidnightArena.Elevated
                                                },
                                            ),
                                    )
                                }
                            }
                        }
                        Text("$placementDone/5", fontFamily = BarlowCondensed,
                            fontWeight = FontWeight.Bold, fontSize = 26.sp,
                            color = MidnightArena.Text)
                    }
                    Spacer(Modifier.height(14.dp))
                    PrimaryCta("PLAY", onClick = onPlacement, modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(14.dp))
            }
            // ONE hero: the rival to beat.
            GlassCard(Modifier.fillMaxWidth(), cornerRadius = 32.dp,
                contentPadding = PaddingValues(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("Sprint · 60s", color = MidnightArena.Lime)
                    Spacer(Modifier.weight(1f))
                    if (warmUp) IconNumber(GlyphKind.LEAF, "Warm-up", MidnightArena.Cyan,
                        glyphSize = 18.dp, fontSize = 15.sp)
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    ArenaBackdrop(
                        modifier = Modifier.fillMaxWidth().height(210.dp)
                            .clip(RoundedCornerShape(24.dp)),
                        accent = MidnightArena.Lime,
                    )
                    RivalAvatar(tier = bot.tier, modifier = Modifier.size(190.dp),
                        mood = RivalMood.FIERCE)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Beat ${bot.name}",
                    fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                    fontSize = 44.sp, lineHeight = 44.sp, color = MidnightArena.Text,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StrengthFlames(tier = bot.tier, modifier = Modifier.height(24.dp))
                    Spacer(Modifier.width(14.dp))
                    if (bestSprint != null) {
                        GlyphNumber(GlyphKind.TARGET, "Best %,d".format(bestSprint),
                            MidnightArena.Muted, 20.dp, 17.sp)
                    } else {
                        GlyphNumber(GlyphKind.TROPHY, "%,d".format(bot.rating),
                            MidnightArena.Muted, 20.dp, 17.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                DifficultySelector(difficulty, onDifficultyChange)
                Spacer(Modifier.height(16.dp))
                PrimaryCta("PLAY", onClick = onSprint, modifier = Modifier.fillMaxWidth(),
                    icon = Icons.AutoMirrored.Filled.ArrowForward)
                if (nextRival != null) {
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RivalAvatar(tier = nextRival.tier, modifier = Modifier.size(48.dp),
                            mood = RivalMood.NEUTRAL, locked = true)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Next: ${nextRival.name}", color = MidnightArena.Muted,
                                fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { nextRivalFraction },
                                modifier = Modifier.fillMaxWidth().height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = MidnightArena.Violet,
                                trackColor = MidnightArena.Elevated,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Glyph(kind = GlyphKind.LOCK, modifier = Modifier.size(22.dp))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            // Daily quests: three rings.
            val hasSeedhiQuest = quests.any { it.questId == DailyQuests.SEEDHI_3.id }
            val visibleQuests = if (hasSeedhiQuest) {
                quests.filter { it.questId != DailyQuests.SPRINT_1500.id || it.progress > 0 || it.claimed }
            } else {
                quests
            }
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Today", fontWeight = FontWeight.Bold, fontSize = 19.sp,
                        color = MidnightArena.Text)
                    Spacer(Modifier.weight(1f))
                    GlyphNumber(GlyphKind.COIN, "+${DailyQuests.REWARD_PIES}",
                        MidnightArena.Gold, 20.dp, 17.sp)
                }
                Spacer(Modifier.height(14.dp))
                if (visibleQuests.isEmpty()) {
                    Text("Play once. Quests appear.", color = MidnightArena.Muted)
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        visibleQuests.take(3).forEach { q ->
                            val complete = q.progress >= q.target
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f),
                            ) {
                                QuestRing(
                                    fraction = if (q.target == 0) 0f
                                        else q.progress.toFloat() / q.target,
                                    kind = questGlyph(q.questId),
                                    modifier = Modifier.size(76.dp),
                                    done = complete,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(questShortLabel(q.questId, q.target),
                                    color = MidnightArena.Text, fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp)
                                Text("${q.progress.coerceAtMost(q.target)}/${q.target}",
                                    color = MidnightArena.Faint, fontSize = 12.sp)
                                if (complete && !q.claimed) {
                                    TextButton(onClick = { onClaimQuest(q.questId) }) {
                                        GlyphNumber(GlyphKind.COIN,
                                            "+${DailyQuests.REWARD_PIES}",
                                            MidnightArena.Gold, 18.dp, 16.sp)
                                    }
                                } else if (q.claimed) {
                                    Icon(Icons.Filled.CheckCircle, "Claimed",
                                        tint = MidnightArena.Lime,
                                        modifier = Modifier.size(20.dp)
                                            .padding(top = 4.dp))
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            // Seedhi + Drills visual tiles.
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassCard(Modifier.weight(1f), onClick = onSeedhi) {
                    Glyph(kind = GlyphKind.PATH, modifier = Modifier.size(52.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Seedhi", fontWeight = FontWeight.Bold, fontSize = 20.sp,
                        color = MidnightArena.Text)
                    val seedhiDef = SeedhiLadder.levelDef(seedhiLevel)
                    Text("Level $seedhiLevel · ${seedhiDef.puzzles}",
                        color = MidnightArena.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(5) { i ->
                            PathNode(
                                state = when {
                                    i < (seedhiLevel - 1) % 5 -> PathNodeState.DONE
                                    i == (seedhiLevel - 1) % 5 -> PathNodeState.CURRENT
                                    else -> PathNodeState.LOCKED
                                },
                                label = "",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
                GlassCard(Modifier.weight(1f), onClick = onDrills) {
                    Glyph(kind = GlyphKind.DUMBBELL, modifier = Modifier.size(52.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Drills", fontWeight = FontWeight.Bold, fontSize = 20.sp,
                        color = MidnightArena.Text)
                    Text("10 questions", color = MidnightArena.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    GlyphNumber(GlyphKind.COIN, "+${Economy.DRILL_SET_PIES}",
                        MidnightArena.Gold, 20.dp, 17.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            // The full grid lives on the Games tab; Home just points there.
            GlassCard(Modifier.fillMaxWidth(), onClick = onGames) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.SportsEsports, contentDescription = null,
                        tint = MidnightArena.Lime, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("All 18 games", fontWeight = FontWeight.Bold,
                            fontSize = 20.sp, color = MidnightArena.Text)
                        Text("Arena · Seedhi · Drills",
                            color = MidnightArena.Muted, fontSize = 13.sp)
                    }
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, "All games",
                        tint = MidnightArena.Muted)
                }
            }
        }
    }
}

internal data class ArenaGame(
    val id: String,
    val name: String,
    /** Display difficulty 1–5 for DifficultyDots. */
    val dots: Int,
    /** Short duration label from game meta. */
    val time: String,
)

internal val ARENA_GAMES = listOf(
    ArenaGame("sprint", "Sprint", 2, "60s"),
    ArenaGame("ability", "Ability", 3, "90s"),
    ArenaGame("timebank", "Time Bank", 2, "30s"),
    ArenaGame("fastest", "Fastest Finger", 2, "60s"),
    ArenaGame("flash_anzan", "Flash Anzan", 2, "3×"),
    ArenaGame("crossmath", "CrossMath", 3, "Grid"),
    ArenaGame("kenken", "KenKen", 4, "Cage"),
    ArenaGame("math_maze", "Math Maze", 3, "Path"),
    ArenaGame("sudoku", "Sudoku", 4, "Grid"),
    ArenaGame("mindsnap", "MindSnap", 2, "5×"),
    ArenaGame("pinball_recall", "Pinball Recall", 3, "5×"),
    ArenaGame("hex", "Hex", 4, "Duel"),
)

/** What tapping a Games tile opens. */
internal enum class GameEntryKind { ARENA, SEEDHI, DRILLS }

/**
 * One entry in the complete Games index: 12 Arena games + 5 Seedhi types
 * + Akhada Drills = 18. Nothing playable lives outside this list.
 */
internal data class GameEntry(
    val id: String,
    val name: String,
    val shortName: String,
    val kind: GameEntryKind,
    val category: String,
    /** Canvas motif id (Seedhi types reuse their practice motif mapping). */
    val motifId: String,
    /** Short meta under the name, e.g. "60s", "Free", "10 Qs". */
    val meta: String,
)

/**
 * Games filters. Every one of the 18 entries appears in exactly one
 * category (Drills sits in Math, where its questions live); filter
 * counts therefore sum to 18.
 */
internal data class GameCategory(val label: String, val gameIds: List<String>)

internal val GAME_CATEGORIES: List<GameCategory> = listOf(
    GameCategory(
        "Math",
        listOf("sprint", "ability", "timebank", "fastest", "flash_anzan", "drills"),
    ),
    GameCategory("Puzzle", listOf("crossmath", "kenken", "math_maze", "sudoku")),
    GameCategory("Memory", listOf("mindsnap", "pinball_recall")),
    GameCategory("Strategy", listOf("hex")),
    GameCategory("Seedhi", listOf("queens", "tango", "zip", "sudoku_mini", "flip_match")),
)

internal val SEEDHI_GAME_ENTRIES: List<GameEntry> = listOf(
    GameEntry("queens", "Queens", "Queens", GameEntryKind.SEEDHI, "Seedhi", "hex", "Free"),
    GameEntry("tango", "Tango", "Tango", GameEntryKind.SEEDHI, "Seedhi", "mindsnap", "Free"),
    GameEntry("zip", "Zip", "Zip", GameEntryKind.SEEDHI, "Seedhi", "math_maze", "Free"),
    // Distinct from Arena "Sudoku" (Puzzle): this is the Seedhi mini grid.
    GameEntry("sudoku_mini", "Sudoku Mini", "Sudoku Mini", GameEntryKind.SEEDHI, "Seedhi", "sudoku", "Mini"),
    GameEntry("flip_match", "Flip Match", "Flip", GameEntryKind.SEEDHI, "Seedhi", "pinball_recall", "Free"),
)

internal val DRILLS_GAME_ENTRY = GameEntry(
    "drills", "Akhada Drills", "Drills", GameEntryKind.DRILLS, "Math", "ability", "10 Qs",
)

/** Arena entries derived from [ARENA_GAMES] so ids/names never drift. */
internal fun arenaGameEntries(): List<GameEntry> = ARENA_GAMES.map { game ->
    GameEntry(
        id = game.id,
        name = game.name,
        shortName = shortGameName(game),
        kind = GameEntryKind.ARENA,
        category = GAME_CATEGORIES.first { game.id in it.gameIds }.label,
        motifId = game.id,
        meta = game.time,
    )
}

/** The complete index, in All-filter order: Arena, then Seedhi, then Drills. */
internal val ALL_GAMES: List<GameEntry> =
    arenaGameEntries() + SEEDHI_GAME_ENTRIES + DRILLS_GAME_ENTRY

/** Filter chips: All first, then each category, each with its count. */
internal val GAME_FILTERS: List<String> = listOf("All") + GAME_CATEGORIES.map { it.label }

internal fun gameFilterCount(filter: String): Int =
    if (filter == "All") ALL_GAMES.size
    else GAME_CATEGORIES.firstOrNull { it.label == filter }?.gameIds?.size ?: 0

/** Entries shown for [filter]; All keeps catalogue order. */
internal fun gamesForFilter(filter: String): List<GameEntry> =
    if (filter == "All") ALL_GAMES
    else ALL_GAMES.filter { it.category == filter }

/**
 * Games are never gated: placement pending or not, all 18 stay visible
 * and playable (placement only calibrates the Sprint rival).
 */
internal fun visibleGameIds(placementPending: Boolean): List<String> =
    ALL_GAMES.map { it.id }

private fun shortGameName(game: ArenaGame): String = when (game.id) {
    "fastest" -> "Fastest"
    "flash_anzan" -> "Anzan"
    "math_maze" -> "Maze"
    "pinball_recall" -> "Pinball"
    "timebank" -> "Time Bank"
    else -> game.name
}

/**
 * Compact tile action: 44dp touch target, quiet 28dp visual chip, so
 * how-to (?) and practice (target) survive on 3-column tiles.
 */
@Composable
private fun TileAction(
    description: String,
    modifier: Modifier = Modifier,
    practice: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .size(44.dp)
            .clickable(role = Role.Button) { onClick() }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(28.dp)
                .clip(CircleShape)
                .background(
                    if (practice) MidnightArena.Cyan.copy(alpha = 0.18f)
                    else MidnightArena.Elevated,
                )
                .border(
                    1.dp,
                    if (practice) MidnightArena.Cyan.copy(alpha = 0.55f)
                    else MidnightArena.Border,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (practice) {
                Icon(
                    Icons.Filled.TrackChanges,
                    contentDescription = null,
                    tint = MidnightArena.Cyan,
                    modifier = Modifier.size(17.dp),
                )
            } else {
                Text(
                    "?", fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    color = MidnightArena.Lime,
                )
            }
        }
    }
}

/**
 * Compact motif tile for the aggregated Games grid. Category is printed
 * on every tile, so All never reads as a mystery pile. All open, always.
 */
@Composable
private fun GameTile(
    modifier: Modifier,
    entry: GameEntry,
    onClick: () -> Unit,
    onHowTo: (() -> Unit)?,
    onPractice: () -> Unit,
) {
    Box(modifier) {
        GlassCard(
            Modifier.fillMaxWidth().height(124.dp)
                .semantics { contentDescription = "Open ${entry.name}" },
            cornerRadius = 20.dp,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            onClick = onClick,
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (entry.kind == GameEntryKind.DRILLS) {
                    Box(
                        Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))
                            .background(MidnightArena.Lime.copy(alpha = 0.12f))
                            .border(
                                1.dp, MidnightArena.Lime.copy(alpha = 0.38f),
                                RoundedCornerShape(16.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Glyph(kind = GlyphKind.DUMBBELL, modifier = Modifier.size(42.dp))
                    }
                } else {
                    GameMotif(gameId = entry.motifId, modifier = Modifier.size(64.dp))
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(
                entry.shortName, fontWeight = FontWeight.Bold,
                color = MidnightArena.Text, fontSize = 13.sp, lineHeight = 15.sp,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Text(
                "${entry.category} · ${entry.meta}",
                color = MidnightArena.Muted, fontSize = 11.sp, lineHeight = 13.sp,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        TileAction(
            description = "Practice ${entry.name} solo, no rating",
            modifier = Modifier.align(Alignment.TopStart),
            practice = true,
            onClick = onPractice,
        )
        if (onHowTo != null) {
            TileAction(
                description = "How to play ${entry.name}",
                modifier = Modifier.align(Alignment.TopEnd),
                onClick = onHowTo,
            )
        }
    }
}

/** Filter chip with honest count; selected chip carries the lime. */
@Composable
private fun GameFilterChip(label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 44.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) MidnightArena.Lime else MidnightArena.Card)
            .border(
                1.dp,
                if (selected) MidnightArena.Lime else MidnightArena.Border,
                RoundedCornerShape(50),
            )
            .clickable(role = Role.RadioButton) { onClick() }
            .semantics {
                semanticsSelected = selected
                contentDescription = "$label games, $count"
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$label $count",
            fontWeight = FontWeight.Bold, fontSize = 14.sp,
            color = if (selected) MidnightArena.OnPrimary else MidnightArena.Muted,
        )
    }
}

/**
 * Seedhi tile choice: free practice for this type, or the ladder at the
 * current level. One tap each, no hunting through tabs.
 */
@Composable
private fun SeedhiChoiceSheet(
    entry: GameEntry,
    seedhiLevel: Int,
    onDismiss: () -> Unit,
    onPractice: () -> Unit,
    onLadder: () -> Unit,
    onHowTo: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        GlassCard(
            Modifier.fillMaxWidth(),
            cornerRadius = 28.dp,
            contentPadding = PaddingValues(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GameMotif(gameId = entry.motifId, modifier = Modifier.size(64.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        entry.name,
                        fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = 34.sp, lineHeight = 34.sp, color = MidnightArena.Text,
                    )
                    Text(
                        "Seedhi · Level $seedhiLevel",
                        color = MidnightArena.Muted, fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                    )
                }
                TileAction(
                    description = "How to play ${entry.name}",
                    onClick = onHowTo,
                )
            }
            Spacer(Modifier.height(18.dp))
            PrimaryCta("PRACTICE FREE", onClick = onPractice, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            SecondaryCta(
                "SEEDHI LADDER · LEVEL $seedhiLevel",
                onClick = onLadder,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Close", color = MidnightArena.Muted, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Games tab: the complete index — 12 Arena + 5 Seedhi + Drills = 18,
 * compact 3-column tiles, category filters with counts. No locks, no
 * placement gate, nothing playable hidden in another tab.
 */
@Composable
internal fun GamesScreen(
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    onDifficultyChange: (BoutDifficulty) -> Unit = {},
    onGame: (String) -> Unit = {},
    /** Solo practice for an Arena/Seedhi id; exit returns to the Games tab. */
    onPractice: (String) -> Unit = {},
    seedhiLevel: Int = 1,
    /** Seedhi choice sheet ladder entry: jumps to the Seedhi tab. */
    onSeedhiLadder: () -> Unit = {},
    /** Drills tile; back returns to the Games tab. */
    onDrills: () -> Unit = {},
    /** Screenshot/test entry point; All is the real default. */
    initialFilter: String = "All",
) {
    var filter by remember { mutableStateOf(initialFilter) }
    var howToFor by remember { mutableStateOf<GameEntry?>(null) }
    var seedhiChoice by remember { mutableStateOf<GameEntry?>(null) }
    val entries = gamesForFilter(filter)
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Games",
                    fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                    fontSize = 40.sp, lineHeight = 40.sp, color = MidnightArena.Text,
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(MidnightArena.Lime)
                        .padding(horizontal = 11.dp, vertical = 3.dp),
                ) {
                    Text(
                        ALL_GAMES.size.toString(), fontWeight = FontWeight.Bold,
                        fontSize = 15.sp, color = MidnightArena.OnPrimary,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "All open", color = MidnightArena.Muted,
                    fontWeight = FontWeight.Bold, fontSize = 14.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            DifficultySelector(difficulty, onDifficultyChange)
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(GAME_FILTERS) { label ->
                    GameFilterChip(
                        label = label,
                        count = gameFilterCount(label),
                        selected = filter == label,
                        onClick = { filter = label },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        items(entries.chunked(3)) { row ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { entry ->
                    GameTile(
                        modifier = Modifier.weight(1f),
                        entry = entry,
                        onClick = {
                            when (entry.kind) {
                                GameEntryKind.ARENA -> onGame(entry.id)
                                GameEntryKind.SEEDHI -> seedhiChoice = entry
                                GameEntryKind.DRILLS -> onDrills()
                            }
                        },
                        onHowTo = if (entry.kind == GameEntryKind.DRILLS) null
                        else ({ howToFor = entry }),
                        onPractice = {
                            if (entry.kind == GameEntryKind.DRILLS) onDrills()
                            else onPractice(entry.id)
                        },
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    seedhiChoice?.let { entry ->
        SeedhiChoiceSheet(
            entry = entry,
            seedhiLevel = seedhiLevel,
            onDismiss = { seedhiChoice = null },
            onPractice = {
                seedhiChoice = null
                onPractice(entry.id)
            },
            onLadder = {
                seedhiChoice = null
                onSeedhiLadder()
            },
            onHowTo = {
                seedhiChoice = null
                howToFor = entry
            },
        )
    }
    howToFor?.let { entry ->
        if (entry.kind == GameEntryKind.SEEDHI) {
            SeedhiHowToSheet(
                type = entry.id,
                typeName = entry.name,
                onDismiss = { howToFor = null },
                onPractice = {
                    howToFor = null
                    onPractice(entry.id)
                },
            )
        } else {
            HowToPlaySheet(
                game = entry.id,
                gameName = entry.name,
                onDismiss = { howToFor = null },
                onPractice = {
                    howToFor = null
                    onPractice(entry.id)
                },
            )
        }
    }
}

/**
 * Compact Home rail: all 18 entries reachable without scrolling past
 * the hero, plus an "All 18" chip into the complete Games index.
 */
@Composable
private fun GamesRail(
    difficulty: BoutDifficulty,
    placementPending: Boolean,
    onGame: (String) -> Unit,
    onGames: () -> Unit,
    onSeedhi: () -> Unit = onGames,
    onDrills: () -> Unit = onGames,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Games")
            Spacer(Modifier.weight(1f))
            if (difficulty == BoutDifficulty.EASY) {
                IconNumber(GlyphKind.LEAF, "Easy", MidnightArena.Lime,
                    glyphSize = 18.dp, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(end = 4.dp),
        ) {
            items(visibleGameIds(placementPending)) { id ->
                val game = ALL_GAMES.first { it.id == id }
                Column(
                    Modifier.width(80.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MidnightArena.Card)
                        .border(1.dp, MidnightArena.Border, RoundedCornerShape(20.dp))
                        .clickable(role = Role.Button) {
                            when (game.kind) {
                                GameEntryKind.ARENA -> onGame(game.id)
                                GameEntryKind.SEEDHI -> onSeedhi()
                                GameEntryKind.DRILLS -> onDrills()
                            }
                        }
                        .semantics { contentDescription = "Open ${game.name}" }
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (game.kind == GameEntryKind.DRILLS) {
                        Box(
                            Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))
                                .background(MidnightArena.Lime.copy(alpha = 0.12f))
                                .border(
                                    1.dp, MidnightArena.Lime.copy(alpha = 0.38f),
                                    RoundedCornerShape(14.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Glyph(kind = GlyphKind.DUMBBELL, modifier = Modifier.size(34.dp))
                        }
                    } else {
                        GameMotif(gameId = game.motifId, modifier = Modifier.size(52.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        game.shortName, fontWeight = FontWeight.Bold,
                        fontSize = 13.sp, color = MidnightArena.Text,
                        maxLines = 1, textAlign = TextAlign.Center,
                    )
                }
            }
            item {
                Column(
                    Modifier.width(80.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MidnightArena.Elevated)
                        .border(1.dp, MidnightArena.Lime, RoundedCornerShape(20.dp))
                        .clickable(role = Role.Button) { onGames() }
                        .semantics { contentDescription = "All 18 games" }
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.SportsEsports, contentDescription = null,
                            tint = MidnightArena.Lime, modifier = Modifier.size(40.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "All 18 →", fontWeight = FontWeight.Bold,
                        fontSize = 13.sp, color = MidnightArena.Lime,
                        maxLines = 1, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ProgressScreen(
    rating: Int, xp: Int, sessions: List<GameSession>, recentAnswers: List<AnswerRow> = emptyList(),
    totalSessions: Int = sessions.size,
    totalWins: Int = sessions.count { it.result == SessionResults.WIN },
    totalCorrect: Int = sessions.sumOf { it.correctCount },
    totalAttempted: Int = sessions.sumOf { it.totalCount },
    ratings: List<RatingState> = emptyList(),
    streak: Int = 0,
    badges: List<Badge> = emptyList(),
) {
    val reducedMotion = LocalReducedMotion.current
    val accuracy = if (totalAttempted == 0) null else (100.0 * totalCorrect / totalAttempted)
    val categoryMap = remember(ratings) { ratings.associateBy { it.scope } }
    val hasCategories = RatingScopes.CATEGORIES.any { it in categoryMap }
    val currentRivalTier = Rating.recommendedBotTier(rating)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Climb", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                    fontSize = 44.sp, color = MidnightArena.Text)
                Spacer(Modifier.weight(1f))
                if (streak > 0) IconNumber(GlyphKind.FLAME, streak.toString(),
                    MidnightArena.Lime)
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth(), cornerRadius = 32.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        CountUpNumber(
                            value = rating,
                            modifier = Modifier,
                            fontSize = 64.sp,
                            color = MidnightArena.Text,
                            animate = !reducedMotion,
                        )
                        Text(Rating.bandFor(rating).name, color = MidnightArena.Lime,
                            fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    }
                    CategoryRing(
                        fraction = Economy.progressToNextLevel(xp),
                        color = MidnightArena.Violet,
                        modifier = Modifier.size(88.dp),
                        centerText = "Lv ${Economy.levelForXp(xp)}",
                    )
                }
                val next = Rating.nextBand(rating)
                Spacer(Modifier.height(14.dp))
                if (next != null) {
                    LinearProgressIndicator(
                        progress = { Rating.progressInBand(rating) },
                        modifier = Modifier.fillMaxWidth().height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = MidnightArena.Lime, trackColor = MidnightArena.Elevated,
                    )
                    Spacer(Modifier.height(8.dp))
                    GlyphNumber(GlyphKind.TARGET, "${next.minRating - rating} to ${next.name}",
                        MidnightArena.Muted, 18.dp, 16.sp)
                } else {
                    GlyphNumber(GlyphKind.TROPHY, "Goated", MidnightArena.Lime, 22.dp, 19.sp)
                }
                Spacer(Modifier.height(16.dp))
                // Rating ladder as rivals: where you stand, who is next.
                RivalLadderRow(
                    selectedTier = currentRivalTier,
                    avatarSize = 44.dp,
                    lockedAboveTier = (currentRivalTier + 1).coerceAtMost(8),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard(GlyphKind.BOLT, totalSessions.toString(), "Bouts", Modifier.weight(1f))
                StatCard(GlyphKind.TROPHY, totalWins.toString(), "Wins", Modifier.weight(1f))
                StatCard(GlyphKind.TARGET,
                    accuracy?.let { "%.0f%%".format(it) } ?: "—",
                    "Accuracy", Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            if (hasCategories) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        RatingScopes.CATEGORIES.forEach { scopeKey ->
                            val st = categoryMap[scopeKey]
                            val v = st?.value ?: PiRepository.STARTING_RATING
                            val played = st?.gamesPlayed ?: 0
                            val accent = when (scopeKey) {
                                RatingScopes.MATH -> MidnightArena.Lime
                                RatingScopes.PUZZLE -> Color(0xFFF59E0B)
                                RatingScopes.MEMORY -> MidnightArena.Cyan
                                else -> MidnightArena.Rose
                            }
                            val glyph = when (scopeKey) {
                                RatingScopes.MATH -> GlyphKind.BOLT
                                RatingScopes.PUZZLE -> GlyphKind.PATH
                                RatingScopes.MEMORY -> GlyphKind.STAR
                                else -> GlyphKind.TARGET
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f),
                            ) {
                                Glyph(kind = glyph, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.height(6.dp))
                                CategoryRing(
                                    // Unplayed: empty ring, honest dash.
                                    fraction = if (played == 0) 0f
                                        else Rating.progressInBand(v),
                                    color = accent,
                                    modifier = Modifier.size(72.dp),
                                    centerText = if (played == 0) "—" else "%,d".format(v),
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(RatingScopes.label(scopeKey), color = accent,
                                    fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
            if (badges.isNotEmpty()) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        badges.take(6).forEach { b ->
                            Medallion(
                                kind = badgeGlyph(b.badgeId),
                                earned = true,
                                modifier = Modifier.size(52.dp),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text("${badges.size}", fontFamily = BarlowCondensed,
                            fontWeight = FontWeight.Bold, fontSize = 30.sp,
                            color = MidnightArena.Text)
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
            GlassCard(Modifier.fillMaxWidth()) {
                val puzzlePresetKeys = PUZZLE_GAMES.map { it.uppercase() }.toSet()
                val parMs = SprintScoring.parMsFor(rating)
                val samples = recentAnswers
                    .filter { it.ms > 0 && it.preset !in puzzlePresetKeys }
                    .map { PresetSample(it.preset, it.correct, it.ms, parMs) }
                val weakest = Analysis.presetStats(samples)
                    .firstOrNull { it.count >= Analysis.MIN_PRESET_SAMPLE && it.accuracy < DrillInsights.STRONG_ACCURACY }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(kind = GlyphKind.TARGET, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        when {
                            samples.size < Analysis.MIN_SAMPLE_FOR_INSIGHT -> {
                                Text("Weak spot: ?", fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp, color = MidnightArena.Text)
                                Text("${samples.size}/${Analysis.MIN_SAMPLE_FOR_INSIGHT} answers",
                                    color = MidnightArena.Muted, fontSize = 13.sp)
                            }
                            weakest != null -> {
                                Text("Weak: ${weakest.preset}", fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp, color = MidnightArena.Text)
                                Text("${"%.0f".format(weakest.accuracy * 100)}% · ${weakest.count} answers",
                                    color = MidnightArena.Muted, fontSize = 13.sp)
                            }
                            else -> {
                                Text("Strong everywhere", fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp, color = MidnightArena.Text)
                                Text("≥92% every preset", color = MidnightArena.Muted,
                                    fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            SectionLabel("Recent")
            Spacer(Modifier.height(10.dp))
            if (sessions.isEmpty()) {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RivalAvatar(tier = 1, modifier = Modifier.size(64.dp),
                            mood = RivalMood.NEUTRAL)
                        Spacer(Modifier.width(14.dp))
                        Text("No games yet. Beat Chotu first.",
                            color = MidnightArena.Muted, fontSize = 16.sp)
                    }
                }
            }
        }
        items(sessions.take(10)) { s ->
            val won = s.result == SessionResults.WIN
            GlassCard(Modifier.fillMaxWidth().padding(vertical = 5.dp),
                contentPadding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RivalAvatar(
                        tier = s.botTier ?: 1,
                        modifier = Modifier.size(52.dp),
                        mood = if (won) RivalMood.BEATEN else RivalMood.HAPPY,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${GAME_META[s.gameType]?.name ?: s.gameType} · " +
                                BotProfile.forTier(s.botTier ?: 1).name,
                            fontWeight = FontWeight.Bold, color = MidnightArena.Text,
                        )
                        Text("${s.correctCount}/${s.totalCount}",
                            color = MidnightArena.Muted, fontSize = 13.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${s.score}–${s.botScore}", fontFamily = BarlowCondensed,
                            fontWeight = FontWeight.Bold, fontSize = 24.sp,
                            color = if (won) MidnightArena.Lime else MidnightArena.Text)
                        Text(
                            when (s.result) {
                                SessionResults.WIN -> "JEET"
                                SessionResults.DRAW -> "DRAW"
                                else -> "LOSS"
                            },
                            color = if (won) MidnightArena.Lime else MidnightArena.Muted,
                            fontWeight = FontWeight.Bold, fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}

private fun badgeGlyph(badgeId: String): GlyphKind = when {
    badgeId.startsWith("band:") -> GlyphKind.TROPHY
    badgeId.startsWith("streak") -> GlyphKind.FLAME
    badgeId == "giant-slayer" -> GlyphKind.BOLT
    else -> GlyphKind.STAR
}

@Composable
private fun StatCard(
    glyph: GlyphKind,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    GlassCard(modifier, contentPadding = PaddingValues(16.dp)) {
        Glyph(kind = glyph, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(8.dp))
        Text(value, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
            fontSize = 34.sp, color = MidnightArena.Text)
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
    totalSessions: Int = sessions.size,
    canRepairStreak: Boolean = false,
    onRepairStreak: () -> Unit = {},
    repairedStreakPreview: Int = 0,
) {
    LazyColumn(state = listState ?: rememberLazyListState(),
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerMedallion(initials = name.take(2).uppercase().ifBlank { "π" }, size = 72.dp)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(name, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = 36.sp, color = MidnightArena.Text)
                    Text("${Rating.bandFor(rating).name} · %,d".format(rating),
                        color = MidnightArena.Muted)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconNumber(GlyphKind.FLAME, streak.toString(), MidnightArena.Lime)
                IconNumber(GlyphKind.COIN, "%,d".format(pies), MidnightArena.Gold)
                IconNumber(GlyphKind.SHIELD, shields.toString(), MidnightArena.Cyan)
                IconNumber(GlyphKind.STAR, "Lv ${Economy.levelForXp(xp)}", MidnightArena.Text)
            }
            Spacer(Modifier.height(22.dp))
            SectionLabel("Medals")
            Spacer(Modifier.height(10.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                if (badges.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Medallion(kind = GlyphKind.TROPHY, earned = false,
                            modifier = Modifier.size(52.dp))
                        Spacer(Modifier.width(14.dp))
                        Text("Win. Climb. Earn medals.", color = MidnightArena.Muted,
                            fontSize = 16.sp)
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(badges) { b ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Medallion(kind = badgeGlyph(b.badgeId), earned = true,
                                    modifier = Modifier.size(60.dp))
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    b.badgeId.removePrefix("band:")
                                        .replace('-', ' ')
                                        .replaceFirstChar { it.uppercase() },
                                    color = MidnightArena.Muted, fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(kind = GlyphKind.SHIELD, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Shields $shields/2", fontWeight = FontWeight.Bold,
                            color = MidnightArena.Text, fontSize = 18.sp)
                        Text("Miss a day? Shield saves flame.",
                            color = MidnightArena.Muted, fontSize = 13.sp)
                    }
                    if (shields < 2) {
                        TextButton(
                            onClick = onBuyShield,
                            enabled = pies >= Economy.STREAK_SHIELD_COST_PIES,
                        ) {
                            GlyphNumber(
                                GlyphKind.COIN,
                                Economy.STREAK_SHIELD_COST_PIES.toString(),
                                if (pies >= Economy.STREAK_SHIELD_COST_PIES)
                                    MidnightArena.Gold else MidnightArena.Faint,
                                20.dp, 18.sp,
                            )
                        }
                    }
                }
            }
            if (canRepairStreak) {
                Spacer(Modifier.height(14.dp))
                val repairCost = Economy.streakRepairCost(maxOf(streak, repairedStreakPreview))
                val canAfford = pies >= repairCost
                GlassCard(Modifier.fillMaxWidth(), borderColor = MidnightArena.Gold.copy(alpha = 0.6f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Glyph(kind = GlyphKind.FLAME, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Yesterday missed", fontWeight = FontWeight.Bold,
                                color = MidnightArena.Text, fontSize = 18.sp)
                            Text("Restore $repairedStreakPreview-day flame.",
                                color = MidnightArena.Muted, fontSize = 13.sp)
                        }
                        TextButton(onClick = onRepairStreak, enabled = canAfford) {
                            GlyphNumber(
                                GlyphKind.COIN, repairCost.toString(),
                                if (canAfford) MidnightArena.Gold else MidnightArena.Faint,
                                20.dp, 18.sp,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            SectionLabel("Settings")
            Spacer(Modifier.height(10.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                SettingRow("Sound", "Arena sounds", settings.soundOn, onToggleSound)
                SettingRow("Haptics", "Vibration", settings.hapticsOn, onToggleHaptics)
                SettingRow("Reduced motion", "Calm animations", settings.reducedMotion, onToggleMotion)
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
                    Glyph(kind = GlyphKind.SHIELD, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Fully offline", fontWeight = FontWeight.Bold, color = MidnightArena.Text)
                        Text("No account. No ads. $totalSessions games, phone only.",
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

/** Two-word rules per game (visual detail screen; full rules live in-game). */
private fun shortRulesFor(game: String): List<Pair<GlyphKind, String>> = when (game) {
    "sprint" -> listOf(GlyphKind.BOLT to "Most points wins", GlyphKind.FLAME to "Streak = combo")
    "ability" -> listOf(GlyphKind.BOLT to "Hard = more points", GlyphKind.FLAME to "Streak = combo")
    "timebank" -> listOf(GlyphKind.CLOCK to "Right: +3s", GlyphKind.CLOCK to "Wrong: −3s")
    "fastest" -> listOf(GlyphKind.BOLT to "First right scores", GlyphKind.SHIELD to "Wrong locks you")
    "flash_anzan" -> listOf(GlyphKind.BOLT to "Numbers flash", GlyphKind.TARGET to "Type total")
    "crossmath" -> listOf(GlyphKind.PATH to "Rows balance", GlyphKind.PATH to "Columns balance")
    "kenken" -> listOf(GlyphKind.TARGET to "Cages hit target", GlyphKind.BOLT to "Beat rival pace")
    "math_maze" -> listOf(GlyphKind.PATH to "Walk tiles", GlyphKind.TARGET to "Land on gold")
    "sudoku" -> listOf(GlyphKind.TARGET to "One solution", GlyphKind.BOLT to "Beat rival pace")
    "mindsnap" -> listOf(GlyphKind.STAR to "Tiles flash", GlyphKind.TARGET to "Tap memory")
    "pinball_recall" -> listOf(GlyphKind.STAR to "Watch ball", GlyphKind.TARGET to "Call exit")
    "hex" -> listOf(GlyphKind.PATH to "Connect top–bottom", GlyphKind.SHIELD to "Block rival")
    else -> listOf(GlyphKind.BOLT to "Beat rival")
}

@Composable
internal fun GameDetailScreen(
    game: String, rating: Int, sessions: List<GameSession>, onBack: () -> Unit, onStart: (Int) -> Unit,
    gameCount: Int? = null,
    gameWins: Int? = null,
    gameBestScore: Int? = null,
    gameBestCorrect: Int? = null,
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
    onDifficultyChange: (BoutDifficulty) -> Unit = {},
    gamesPlayed: Int = sessions.size,
    totalWins: Int = sessions.count { it.result == SessionResults.WIN },
    /** Games whose how-to was already seen; first FIGHT auto-shows it once. */
    seenHowTo: Set<String> = emptySet(),
    onHowToSeen: (String) -> Unit = {},
    /** Solo practice for this game; exit returns to this detail screen. */
    onPractice: () -> Unit = {},
) {
    BackHandler(onBack = onBack)
    var showHowToReplay by remember(game) { mutableStateOf(false) }
    var showFirstPlayHowTo by remember(game) { mutableStateOf(false) }
    // Difficulty offsets the recommended default only. A manual rival pick
    // is respected exactly (the ladder always shows the effective rival);
    // difficulty still adjusts content, rating and Pies for that bout.
    var manualTier by remember(game) { mutableStateOf<Int?>(null) }
    val tier = manualTier ?: defaultBoutTier(rating, gamesPlayed, totalWins, difficulty)
    val warmUp = manualTier == null &&
        isWarmUpOpponent(rating, gamesPlayed, totalWins, difficulty)
    val bot = BotProfile.forTier(tier)
    val fallbackSessions = sessions.filter { it.gameType == game }
    val count = gameCount ?: fallbackSessions.size
    val wins = gameWins ?: fallbackSessions.count { it.result == SessionResults.WIN }
    val meta = GAME_META[game] ?: GAME_META.getValue("sprint")
    val bestValue = if (meta.usesScoreAsBest) {
        gameBestScore ?: fallbackSessions.maxOfOrNull { it.score }
    } else {
        gameBestCorrect ?: fallbackSessions.maxOfOrNull { it.correctCount }
    }
    val winRate = if (count == 0) null else (100.0 * wins / count)
    val dots = ARENA_GAMES.firstOrNull { it.id == game }?.dots ?: 3
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MidnightArena.Text)
                }
                Text(meta.name, fontWeight = FontWeight.Bold, fontSize = 24.sp,
                    color = MidnightArena.Text)
                Spacer(Modifier.width(10.dp))
                TileAction(description = "How to play ${meta.name}") {
                    showHowToReplay = true
                }
                Spacer(Modifier.weight(1f))
                DifficultyDots(level = dots, modifier = Modifier.height(16.dp))
                Spacer(Modifier.width(12.dp))
                GlyphNumber(GlyphKind.CLOCK, meta.durationLabel,
                    MidnightArena.Muted, 18.dp, 16.sp)
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ArenaBackdrop(
                    modifier = Modifier.fillMaxWidth().height(250.dp)
                        .clip(RoundedCornerShape(32.dp)),
                    accent = MidnightArena.Violet,
                )
                RivalAvatar(tier = bot.tier, modifier = Modifier.size(220.dp),
                    mood = RivalMood.FIERCE)
                GameMotif(
                    gameId = game,
                    modifier = Modifier.size(76.dp).align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 10.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Beat ${bot.name}",
                fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                fontSize = 48.sp, lineHeight = 48.sp, color = MidnightArena.Text,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
            Text(
                "Computer rival" + when {
                    warmUp -> " · Warm-up"
                    manualTier != null -> " · Your pick"
                    else -> ""
                },
                color = MidnightArena.Muted, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StrengthFlames(tier = bot.tier, modifier = Modifier.height(26.dp))
                Spacer(Modifier.width(16.dp))
                GlyphNumber(GlyphKind.TROPHY, "%,d".format(bot.rating),
                    MidnightArena.Muted, 20.dp, 18.sp)
                if (bestValue != null) {
                    Spacer(Modifier.width(16.dp))
                    GlyphNumber(GlyphKind.TARGET, "Best %,d".format(bestValue),
                        MidnightArena.Lime, 20.dp, 18.sp)
                }
                if (winRate != null) {
                    Spacer(Modifier.width(16.dp))
                    GlyphNumber(GlyphKind.STAR, "%.0f%%".format(winRate),
                        MidnightArena.Muted, 20.dp, 18.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                shortRulesFor(game).forEachIndexed { i, (glyph, text) ->
                    if (i > 0) Spacer(Modifier.width(10.dp))
                    IconNumber(glyph, text, MidnightArena.Text,
                        glyphSize = 18.dp, fontSize = 15.sp)
                }
            }
            Spacer(Modifier.height(20.dp))
            // Rewards as icon + number. Unrated practice pays XP only.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (meta.rated) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GlyphNumber(GlyphKind.COIN,
                            "+${difficulty.adjustPies(Economy.winPies(bot.tier))}",
                            MidnightArena.Gold, 26.dp, 26.sp)
                        Text("Win", color = MidnightArena.Muted, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GlyphNumber(GlyphKind.COIN,
                            "+${difficulty.adjustPies(Economy.LOSS_PIES)}",
                            MidnightArena.Muted, 26.dp, 26.sp)
                        Text("Loss", color = MidnightArena.Muted, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GlyphNumber(
                            if (difficulty == BoutDifficulty.EASY) GlyphKind.SHIELD
                            else GlyphKind.TROPHY,
                            if (difficulty == BoutDifficulty.EASY) "No loss"
                            else "%,d".format(rating),
                            MidnightArena.Text, 26.dp, 26.sp,
                        )
                        Text("Rating", color = MidnightArena.Muted, fontSize = 12.sp)
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GlyphNumber(GlyphKind.STAR, "XP", MidnightArena.Violet, 26.dp, 26.sp)
                        Text("Practice · Lv ${memoryLevelForTier(bot.tier)}",
                            color = MidnightArena.Muted, fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            DifficultySelector(difficulty, onDifficultyChange)
            Spacer(Modifier.height(18.dp))
            // PRACTICE beside FIGHT, equal dignity: solo reps (cyan target,
            // no rating) or the rival bout (lime). Both before the ladder:
            // no scrolling past rivals to play.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(60.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MidnightArena.Cyan.copy(alpha = 0.14f))
                        .border(
                            1.5.dp, MidnightArena.Cyan.copy(alpha = 0.7f),
                            RoundedCornerShape(50),
                        )
                        .clickable(role = Role.Button) { onPractice() }
                        .semantics {
                            contentDescription =
                                "Practice ${meta.name} solo. No rating, no rival."
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.TrackChanges,
                            contentDescription = null,
                            tint = MidnightArena.Cyan,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "PRACTICE",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MidnightArena.Text,
                            maxLines = 1,
                        )
                    }
                }
                PrimaryCta(
                    if (meta.rated) "FIGHT" else "START",
                    onClick = {
                        if (shouldAutoShowHowTo(game, seenHowTo)) {
                            showFirstPlayHowTo = true
                        } else {
                            onStart(tier)
                        }
                    },
                    modifier = Modifier.weight(1f),
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                )
            }
            Spacer(Modifier.height(22.dp))
            SectionLabel("Rival")
            Spacer(Modifier.height(10.dp))
            RivalLadderRow(
                selectedTier = tier,
                avatarSize = 56.dp,
                lockedAboveTier = (tier + 2).coerceAtMost(8),
                onPick = { manualTier = it },
            )
        }
    }
    if (showHowToReplay) {
        HowToPlaySheet(
            game = game,
            gameName = meta.name,
            onDismiss = { showHowToReplay = false },
            onPractice = {
                showHowToReplay = false
                onPractice()
            },
        )
    }
    if (showFirstPlayHowTo) {
        HowToPlaySheet(
            game = game,
            gameName = meta.name,
            onDismiss = { showFirstPlayHowTo = false },
            // Sheet Skip also lands here: mark seen, then start.
            onStart = {
                showFirstPlayHowTo = false
                onHowToSeen(game)
                onStart(tier)
            },
            startLabel = if (meta.rated) "FIGHT" else "START",
            // Learn -> Practice -> Fight: they saw the how-to, mark it seen
            // so FIGHT later goes straight in.
            onPractice = {
                showFirstPlayHowTo = false
                onHowToSeen(game)
                onPractice()
            },
        )
    }
}

@Composable
internal fun GameScreen(
    tier: Int, placement: Boolean, rating: Int, placementGames: Int, gamesPlayed: Int,
    settings: PiSettings, onFinish: (BoutOutcome) -> Unit, onQuitToHome: () -> Unit, freezeClock: Boolean = false,
    difficultyRating: Int = rating,
    difficulty: BoutDifficulty = BoutDifficulty.STANDARD,
) {
    val bot = BotProfile.forTier(tier)
    val seed = remember { System.nanoTime() }
    val startedAt = remember { System.currentTimeMillis() }
    val sessionId = remember { UUID.randomUUID().toString() }
    val session = remember { SprintSession(rating = if (placement) rating else difficultyRating, seed = seed, difficulty = if (placement) BoutDifficulty.STANDARD else difficulty) }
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
    var wrongFeedback by remember { mutableStateOf("") }
    val sfx = rememberSfxPlayer(enabled = settings.soundOn)
    val haptics = rememberArenaHaptics(enabled = settings.hapticsOn)

    BackHandler(enabled = !finished) {
        if (showQuit) showQuit = false
        else paused = !paused
    }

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
        // recordBout recomputes the authoritative award (loss/draw Pies +
        // difficulty multiplier); this is the display estimate.
        val pies = if (rated) difficulty.adjustPies(
            when (result) {
                SessionResults.WIN -> Economy.winPies(tier)
                SessionResults.DRAW -> Economy.DRAW_PIES
                else -> Economy.LOSS_PIES
            },
        ) else 0
        val xp = if (resigned && !rated) 0 else Economy.xpForBout(session.score, result == SessionResults.WIN)
        onFinish(BoutOutcome(
            sessionId = sessionId, bot = bot, score = session.score, botScore = botScore,
            correct = session.correctCount, attempted = session.attemptedCount,
            ratingBefore = rating, ratingAfter = ratingAfter, piesEarned = pies, xpEarned = xp,
            result = result, placement = placement, placementGamesAfter = placementGames,
            answers = session.answers, streakDays = 0,
            seed = seed, startedAt = startedAt, rated = rated,
            difficulty = difficulty,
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
            wrongFeedback = ""
            lastPoints = verdict.points; pointsTick++
            sfx.correct(); haptics.correct()
            if (session.combo > 0 && session.combo % 5 == 0) { sfx.combo(session.combo / 5); haptics.combo() }
        } else {
            // Stays up until the next answer: shake alone is 120 ms and
            // absent under reduced motion.
            wrongFeedback = wrongAnswerFeedback(verdict.correctAnswer)
            wrongTick++; sfx.wrong(); haptics.wrong()
        }
        input = ""
        questionTick++
    }

    // Short screens: shrink chrome so the keypad never clips off-screen.
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 720
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding()) {
        Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { paused = true }) {
                Icon(Icons.Filled.Pause, "Pause", tint = MidnightArena.Text)
            }
            Spacer(Modifier.weight(1f))
            TimerRing(secondsLeft = secondsLeft, totalSeconds = 60, size = if (compact) 56.dp else 68.dp)
            Spacer(Modifier.weight(1f))
            ComboFlame(combo = session.combo, modifier = Modifier.size(52.dp))
        }
        if (placement) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Game ${placementGames + 1}/5" +
                    if (placementGames == 0) " · Beat Chotu" else "",
                color = MidnightArena.Violet,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 13.sp,
                fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        ScoreRaceBar(youScore = session.score, botScore = botScoreNow, botName = bot.name)
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                key(questionTick) {
                    Text(
                        // Hidden while paused: no free thinking time.
                        if (paused) "Paused" else question.text,
                        fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = questionFontSp(question.text.length, compact).sp,
                        color = MidnightArena.Text, textAlign = TextAlign.Center)
                }
                Spacer(Modifier.height(if (compact) 8.dp else 18.dp))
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
                    Box(Modifier.width(210.dp).height(if (compact) 60.dp else 72.dp).clip(RoundedCornerShape(24.dp))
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
                    if (wrongFeedback.isNotEmpty()) {
                        Text(wrongFeedback, color = MidnightArena.Rose,
                            fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    if (pointsTick > 0) FloatingPoints(points = lastPoints, trigger = pointsTick)
                }
            }
        }
        NumericKeypad(
            onDigit = { d ->
                if (!paused && !finished) {
                    val next = appendAnswerDigit(input, d, maxLength = 7)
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
            keyHeight = if (compact) 64.dp else 68.dp,
        )
        Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
        Text("×5 streak = +10%", color = MidnightArena.Faint, fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        Spacer(Modifier.height(if (compact) 6.dp else 14.dp))
    }

    if (paused && !finished) {
        AlertDialog(
            onDismissRequest = { paused = false },
            containerColor = MidnightArena.Elevated,
            title = { Text("Paused", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = { Text("Clock frozen.", color = MidnightArena.Muted) },
            confirmButton = { TextButton(onClick = { paused = false }) { Text("Resume", color = MidnightArena.Lime, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showQuit = true }) { Text("Quit", color = MidnightArena.Rose) } },
        )
    }
    if (showQuit) {
        AlertDialog(
            onDismissRequest = { showQuit = false },
            containerColor = MidnightArena.Elevated,
            title = { Text("Quit?", color = MidnightArena.Text, fontWeight = FontWeight.Bold) },
            text = { Text(
                if (elapsed >= 30_000) "Past halfway: counts as loss."
                else "Early quit: no rating change.",
                color = MidnightArena.Muted) },
            confirmButton = { TextButton(onClick = { showQuit = false; paused = false; finish(resigned = true) }) {
                Text("Quit", color = MidnightArena.Rose, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showQuit = false }) { Text("Keep playing", color = MidnightArena.Lime) } },
        )
    }
}

@Composable
internal fun ResultScreen(bout: BoutOutcome, name: String, onRematch: () -> Unit, onHome: () -> Unit, onGames: (() -> Unit)? = null) {
    BackHandler(onBack = onHome)
    val reducedMotion = LocalReducedMotion.current
    val won = bout.result == SessionResults.WIN
    val draw = bout.result == SessionResults.DRAW
    val margin = bout.score - bout.botScore
    val nearLoss = !won && !draw && bout.botScore > 0 &&
        -margin <= maxOf(50, (bout.botScore * 0.10).toInt())
    val title = when {
        won -> "JEET!"
        draw -> "DRAW"
        bout.result == SessionResults.RESIGN -> "QUIT"
        nearLoss -> "Close!"
        else -> "Again!"
    }
    val titleColor = if (won) MidnightArena.Lime else MidnightArena.Text
    val summary = remember(bout.sessionId) {
        Analysis.summarize(bout.samples.ifEmpty { bout.answers.map { it.toPresetSample() } })
    }
    val fastest = bout.fastestMs ?: bout.answers.filter { it.correct }.minOfOrNull { it.solveMs }
    val delta = bout.ratingAfter - bout.ratingBefore
    val nextBand = Rating.nextBand(bout.ratingAfter)
    // Honest stars: win, big margin, sharp accuracy.
    val accuracy = if (bout.attempted == 0) 0.0
        else bout.correct.toDouble() / bout.attempted
    val stars = if (!won) 0 else 1 +
        (if (bout.botScore > 0 && margin >= bout.botScore * 0.15) 1 else 0) +
        (if (accuracy >= 0.9 && bout.attempted >= 5) 1 else 0)
    val nextRival = if (won && bout.bot.tier < 8 && !bout.placement)
        BotProfile.forTier(bout.bot.tier + 1) else null
    var showDetails by remember(bout.sessionId) { mutableStateOf(false) }
    val raceMax = maxOf(bout.score, bout.botScore, 1).toFloat()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp).statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                VictoryBurst(
                    modifier = Modifier.fillMaxWidth().height(240.dp),
                    animate = !reducedMotion,
                    victory = won,
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    RivalAvatar(
                        tier = bout.bot.tier,
                        modifier = Modifier.size(150.dp),
                        mood = if (won) RivalMood.BEATEN else RivalMood.HAPPY,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(title, fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        fontSize = 72.sp, lineHeight = 72.sp, color = titleColor)
                }
            }
            Text(
                "${bout.gameName} · ${bout.bot.name}" +
                    if (bout.placement) " · ${bout.placementGamesAfter}/5" else "",
                color = MidnightArena.Muted, modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center, fontSize = 14.sp,
            )
            if (stars > 0) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    repeat(3) { i ->
                        Glyph(
                            kind = GlyphKind.STAR,
                            modifier = Modifier.size(40.dp),
                            tint = if (i < stars) MidnightArena.Gold
                                else MidnightArena.Faint,
                        )
                    }
                }
            }
            if (nearLoss) {
                Spacer(Modifier.height(8.dp))
                Text("${-margin} pts short", fontFamily = BarlowCondensed,
                    fontWeight = FontWeight.Bold, fontSize = 26.sp,
                    color = MidnightArena.Rose, modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(18.dp))
            GlassCard(Modifier.fillMaxWidth(), cornerRadius = 32.dp) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        PlayerMedallion(
                            initials = name.take(2).uppercase().ifBlank { "π" },
                            size = 64.dp, winner = won,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("YOU", color = MidnightArena.Lime,
                            fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        CountUpNumber(
                            value = bout.score, modifier = Modifier, fontSize = 52.sp,
                            color = MidnightArena.Text, animate = !reducedMotion,
                        )
                    }
                    Text("VS", fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold,
                        color = MidnightArena.Faint, fontSize = 22.sp)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        RivalAvatar(
                            tier = bout.bot.tier, modifier = Modifier.size(64.dp),
                            mood = if (won) RivalMood.BEATEN else RivalMood.HAPPY,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(bout.bot.name.uppercase(), color = MidnightArena.Muted,
                            fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text("%,d".format(bout.botScore), fontFamily = BarlowCondensed,
                            fontWeight = FontWeight.Bold, fontSize = 44.sp,
                            color = MidnightArena.Muted)
                    }
                }
                Spacer(Modifier.height(14.dp))
                RaceTrack(
                    playerFraction = bout.score / raceMax,
                    rivalFraction = bout.botScore / raceMax,
                    rivalTier = bout.bot.tier,
                    modifier = Modifier.fillMaxWidth().height(64.dp),
                    animate = !reducedMotion,
                )
                Spacer(Modifier.height(10.dp))
                Text("${bout.correct}/${bout.attempted} correct",
                    color = MidnightArena.Faint, modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center, fontSize = 13.sp)
            }
            Spacer(Modifier.height(14.dp))
            // Rewards: icon + number only.
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (bout.piesEarned > 0) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GlyphNumber(GlyphKind.COIN, "+${bout.piesEarned}",
                            MidnightArena.Gold, 28.dp, 28.sp)
                        Text("Pies", color = MidnightArena.Muted, fontSize = 12.sp)
                    }
                }
                if (bout.xpEarned > 0) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GlyphNumber(GlyphKind.STAR, "+${bout.xpEarned}",
                            MidnightArena.Violet, 28.dp, 28.sp)
                        Text("XP", color = MidnightArena.Muted, fontSize = 12.sp)
                    }
                }
                if (bout.rated) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GlyphNumber(
                            if (delta < 0) GlyphKind.SHIELD else GlyphKind.TROPHY,
                            if (delta >= 0) "+$delta" else "$delta",
                            when {
                                delta > 0 -> MidnightArena.Lime
                                delta < 0 -> MidnightArena.Rose
                                else -> MidnightArena.Muted
                            },
                            28.dp, 28.sp,
                        )
                        Text("Rating %,d".format(bout.ratingAfter),
                            color = MidnightArena.Muted, fontSize = 12.sp)
                    }
                }
                if (bout.streakDays > 0) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GlyphNumber(GlyphKind.FLAME, bout.streakDays.toString(),
                            MidnightArena.Lime, 28.dp, 28.sp)
                        Text("Streak", color = MidnightArena.Muted, fontSize = 12.sp)
                    }
                }
            }
            if (nextBand != null && bout.rated) {
                Spacer(Modifier.height(16.dp))
                LinearProgressIndicator(
                    progress = { Rating.progressInBand(bout.ratingAfter) },
                    modifier = Modifier.fillMaxWidth().height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = MidnightArena.Lime, trackColor = MidnightArena.Elevated,
                )
                Spacer(Modifier.height(6.dp))
                GlyphNumber(GlyphKind.TARGET,
                    "${nextBand.minRating - bout.ratingAfter} to ${nextBand.name}",
                    MidnightArena.Muted, 18.dp, 16.sp)
            }
            if (nextRival != null) {
                Spacer(Modifier.height(16.dp))
                GlassCard(Modifier.fillMaxWidth(), borderColor = MidnightArena.Violet) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RivalAvatar(tier = nextRival.tier, modifier = Modifier.size(60.dp),
                            mood = RivalMood.FIERCE, locked = true)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Next: ${nextRival.name}", fontWeight = FontWeight.Bold,
                                fontSize = 20.sp, color = MidnightArena.Text)
                            StrengthFlames(tier = nextRival.tier,
                                modifier = Modifier.height(20.dp))
                        }
                        Glyph(kind = GlyphKind.LOCK, modifier = Modifier.size(24.dp))
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            PrimaryCta(
                text = if (bout.placement && bout.placementGamesAfter < 5)
                    "NEXT · ${bout.placementGamesAfter + 1}/5" else "REMATCH",
                onClick = onRematch, modifier = Modifier.fillMaxWidth(),
                icon = Icons.AutoMirrored.Filled.ArrowForward,
            )
            Spacer(Modifier.height(12.dp))
            val shareContext = LocalContext.current
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { ShareCard.share(shareContext, bout, name) }) {
                    Icon(Icons.Filled.Share, "Share", tint = MidnightArena.Lime)
                }
                Spacer(Modifier.width(18.dp))
                IconButton(onClick = onHome) {
                    Icon(Icons.Filled.Home, "Home", tint = MidnightArena.Muted)
                }
                if (onGames != null) {
                    Spacer(Modifier.width(18.dp))
                    IconButton(onClick = onGames) {
                        Icon(Icons.Filled.SportsEsports, "Games", tint = MidnightArena.Lime)
                    }
                }
                Spacer(Modifier.width(18.dp))
                IconButton(onClick = { showDetails = !showDetails }) {
                    Icon(
                        if (showDetails) Icons.Filled.ExpandLess
                        else Icons.Filled.ExpandMore,
                        "Details", tint = MidnightArena.Muted,
                    )
                }
            }
            if (showDetails) {
                Spacer(Modifier.height(8.dp))
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel("Solve quality")
                        Spacer(Modifier.weight(1f))
                        if (fastest != null) {
                            GlyphNumber(GlyphKind.BOLT,
                                "%.1fs".format(fastest / 1000.0),
                                MidnightArena.Lime, 18.dp, 16.sp)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    if (summary.total == 0) {
                        Text("No answers recorded.", color = MidnightArena.Muted)
                    } else {
                        Row(Modifier.fillMaxWidth().height(14.dp)
                            .clip(RoundedCornerShape(7.dp))) {
                            SolveClass.entries.forEach { sc ->
                                val f = summary.fractionOf(sc).toFloat()
                                if (f > 0f) Box(
                                    Modifier.weight(f).fillMaxHeight()
                                        .background(solveColor(sc)),
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        SolveClass.entries.chunked(3).forEach { row ->
                            Row(Modifier.fillMaxWidth()) {
                                row.forEach { sc ->
                                    Row(Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(9.dp).clip(CircleShape)
                                            .background(solveColor(sc)))
                                        Spacer(Modifier.width(6.dp))
                                        Text("${sc.label} ${summary.countOf(sc)}",
                                            color = MidnightArena.Muted, fontSize = 13.sp)
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    if (bout.difficulty != BoutDifficulty.STANDARD && bout.rated) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Glyph(kind = difficultyGlyph(bout.difficulty),
                                modifier = Modifier.size(20.dp))
                            Text(
                                when {
                                    bout.difficulty == BoutDifficulty.EASY && delta == 0 && !won ->
                                        "Easy · no rating lost"
                                    bout.difficulty == BoutDifficulty.EASY ->
                                        "Easy · gentler rival"
                                    else -> "Hard · bonus rewards"
                                },
                                color = MidnightArena.Muted, fontSize = 13.sp,
                            )
                        }
                    }
                }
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
