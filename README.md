# Pi Dangal

Offline single-player brain-games arena. Native Kotlin + Jetpack Compose.
"Dimaag ka dangal. Roz ka akhada."

- Package: `com.imkks.pidangal` · minSdk 26 · target/compile SDK 36
- **No INTERNET permission**, no account, no ads, no paywall, no analytics.
  All progress lives in Room/DataStore on the phone.
- Design: Midnight Arena (Stitch "Matiks Offline — Top 1% UX",
  `projects/12174398729378502789`), translated to native Compose.
- Plan: `~/workspace/your_files/PiDangal-Kotlin-Execution-Plan.md`

## Build (this VM)

```bash
./run-gradle.sh :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

`run-gradle.sh` wires JDK 17 + Android SDK 36 from `~/workspace/toolchains/`,
the egress proxy and a regenerated truststore (CA rotates on VM restart),
and Gradle 8.14.5 from toolchains (the VM's default Gradle 8.11.1 is below
AGP 8.13.2's minimum 8.13). Elsewhere, any Gradle 8.14.5+ / JDK 17 setup
with the version catalog pins works.

Toolchain pins (plan §3.1): AGP 8.13.2, Kotlin 2.2.21, KSP 2.2.21-2.0.4,
Compose BOM 2025.12.01, Room 2.8.4, Navigation 2.9.6, DataStore 1.1.7.
Deliberately not blind-latest (newer Compose needs compileSdk 37 / AGP 9).

## Status

- **Batch 0** foundation: scaffold, Midnight Arena tokens, bundled fonts,
  adaptive π icon, Room schema (profile/rating/sessions/answers/streak/
  quests/Pies+XP idempotent ledgers/badges/Seedhi/shields), DataStore.
- **Batch 1** design system: glass cards, pill CTAs, oversized keypad,
  timer ring, score-race bar, 8-tier bot medallion crests, streak flame,
  combo chip, count-ups, synthesized SFX + haptics, reduced-motion.
- **Batch 2 core loop (first playable)**: onboarding → goal/daily-goal →
  5 placement Sprint bouts (skippable, bot tier escalates per win) → Home
  (real streak/quests/Pies/rating) → Sprint detail + Dangal Bot picker
  (8 tiers) → 60s Sprint vs bot simulation → result/analysis (Elo-lite,
  zaps/flows/grinds/chokes/freezes, idempotent Pies/XP, rematch).
- **Batch 3** Arena blitz: Ability (90s presets), Time Bank, Fastest Finger.
- **Batch 4** bot balance simulations (mirror/monotonic/calibration).
- **Batch 5** all 12 games playable: Sudoku/KenKen (unique-solution
  generators), CrossMath, Math Maze, MindSnap, Pinball Recall, Flash
  Anzan (unrated), Hex vs tier AI. Timed puzzles race bot solve pace.
- **Batch 6** Pi Seedhi ladder (Queens/Tango/Zip/Sudoku Mini/Flip Match,
  journey, combo XP, club Pies, hint/skip) + Akhada Drills (11 families).
- **Batch 7** progression/polish: streak-at-risk banner, shield earn/buy/
  auto-apply, badges, Progress insights (30-answer guard), settings.
- **Batch 8** delight/release prep (v1.0.0): share-result card (offline
  PNG + text via share sheet), backup export/import JSON (merge,
  idempotent), splash, accessibility pass (labels, 48dp targets,
  reduced-motion truly stops infinite animation), env/keystore.properties
  release signing (no secrets in repo), Play listing + privacy drafts and
  manual-only CI workflow in `docs/` + `.github/workflows/` (user adds).
  Release steps: `docs/RELEASE.md`.

## Deviations from plan/design (documented, deliberate)

- Body font is Barlow (static OFL) instead of Inter — DESIGN.md allows
  Barlow/Inter; static Inter wasn't cleanly fetchable, variable Inter
  renders unreliably in Compose. Display remains Barlow Condensed.
- Daily quests: Win 2 duels / Play 3 bouts / Score 1500+ Sprint.
- Placement K=40 (plan 32) so all-win escalating placement calibrates
  into Amateur+; placement bot tier escalates per win.
- Scores are points (base 100/question, plan §4.1), not answer counts as
  in the Stitch sample data; correct/attempted counts shown alongside.
- Bot tier names are desi (Chotu→Goated, plan §4.6); medallion crests are
  geometric tier marks.
- Analysis gap closed: wrong answer ≥0.4×par = choke (plan left
  0.4–1.0×par unclassified).

## Screenshots

`docs/screenshots/` — 15 Robolectric native-graphics captures (welcome →
settings) refreshed at Batch 8, visually compared against Stitch PNGs.
Recapture: remove `@Ignore` in `ScreenshotTest` and run it explicitly
(minutes-slow; welcome/profile need reduced motion, already set there).
