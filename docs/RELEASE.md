# Pi Dangal — Release Guide (developer-only steps)

Package `com.imkks.pidangal` · first Play release target: **v1.0.0**.
These are steps only the developer can do (keystore, Play Console,
signing secrets). Nothing in this file contains a real secret — keep it
that way. Never commit a keystore, a password, or a filled-in
`keystore.properties`.

> Note: the repo currently ships `versionName = "0.2.0"`,
> `versionCode = 2` in `app/build.gradle.kts`. Bump to 1.0.0 as part of
> the release (see "Version bump" below) — that edit is deliberately not
> done by this doc.

## 1. Generate the upload keystore (once, ever)

Play uses two keys: the **app signing key** (held by Google under Play App
Signing) and your **upload key** (held by you, signs what you upload).
Generate the upload keystore once and guard it — losing it means a support
request to Google to reset it; leaking it means someone else can upload
as you.

```bash
# Run this OUTSIDE the repo, e.g. in a private folder you back up.
keytool -genkeypair -v \
  -keystore ~/keys/pidangal-upload.jks \
  -alias pidangal-upload \
  -keyalg RSA -keysize 2048 -validity 10000
```

- Use strong, unique passwords for the keystore and the key; store them in
  a password manager, not in a text file next to the keystore.
- Keep the `.jks` file **outside the repo**, backed up in at least two
  places (e.g. password-manager attachment + encrypted offline copy).
- **Never commit** `*.jks` / `*.keystore` / `keystore.properties`. Add
  them to `.gitignore` as a safety net:

  ```gitignore
  *.jks
  *.keystore
  keystore.properties
  ```

## 2. Wire signing into the build (no secrets in git)

Pick ONE pattern. Both read secrets from outside version control; the
build file itself only references names.

### Pattern A — `keystore.properties` (local builds)

Create `keystore.properties` in the repo root (gitignored, never commit):

```properties
storeFile=/absolute/path/outside/repo/pidangal-upload.jks
storePassword=...
keyAlias=pidangal-upload
keyPassword=...
```

Then in `app/build.gradle.kts` (developer adds this code):

```kotlin
import java.util.Properties
import java.io.FileInputStream

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) load(FileInputStream(f))
}

android {
    signingConfigs {
        create("release") {
            if (keystoreProps.isNotEmpty()) {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            // existing minify/shrink settings stay as they are
        }
    }
}
```

Guard it (as above) so machines without the file — CI, other clones —
can still build debug and run tests; only the signed release needs it.

### Pattern B — environment variables (CI or local)

Read `PIDANGAL_STORE_FILE`, `PIDANGAL_STORE_PASSWORD`,
`PIDANGAL_KEY_ALIAS`, `PIDANGAL_KEY_PASSWORD` via `System.getenv(...)`
in the same signing config, and set them in your shell / CI secret store.
Same rule: values live in the environment, never in the repo.

## 3. Play App Signing

- When creating the app in Play Console and uploading the first AAB,
  **opt in to Play App Signing** (the default for new apps): Google holds
  the app signing key, you sign uploads with the upload key from step 1.
- If the upload key is ever lost or compromised, you can request an upload
  key reset from Play Console support — another reason Play App Signing
  beats signing with your own final key.
- Keep the upload keystore + passwords backed up regardless (step 1).

## 4. Version bump process

In `app/build.gradle.kts` → `defaultConfig`:

- `versionName`: user-visible, e.g. `"1.0.0"` for first release, then
  `1.0.1`, `1.1.0`, … (semver-ish: fixes / features / big changes).
- `versionCode`: integer, **must increase with every upload** to Play
  (including closed-testing uploads). Current: `2`. Suggested scheme:
  `10000` for 1.0.0, then +1 per upload (10001, 10002…), or simply keep
  incrementing from 3 — either works if it never goes backwards and never
  repeats. Pick one and note it here when decided: _scheme: TBD_.
- Commit the bump with the release changes; tag the release commit
  (e.g. `v1.0.0`) so the exact shipped source is findable later.

## 5. Build the signed AAB

Play requires an Android App Bundle (`.aab`), not an APK, for new apps.

```bash
# Local machine with JDK 17 + Android SDK 36 and signing configured.
# This repo has no Gradle wrapper; use Gradle 8.14.5.
gradle :app:testDebugUnitTest :app:lintRelease :app:bundleRelease

# Output:
# app/build/outputs/bundle/release/app-release.aab
```

(On the dev VM, `./run-gradle.sh` provides the pinned toolchain — but the
upload keystore should not live on shared infrastructure; prefer building
the signed bundle on your own machine.)

Sanity-check the bundle before upload:

- Confirm it is signed with the upload key (Play Console will reject an
  unsigned/debug-signed bundle, but check locally first):
  `keytool -printcert -jarfile app/build/outputs/bundle/release/app-release.aab`
- Install a release build on a real phone
  (`gradle :app:installRelease` or sideload a release APK built with
  `assembleRelease`) and run the QA checklist below on the **release**
  (minified/R8) build — R8-only bugs do not show up in debug.

## 6. Manual CI workflow

`.github/workflows/android-ci.yml` (in this repo) is **manual-only**
(`workflow_dispatch`) — it never runs on push or PR. To use it:

1. Add the file to GitHub yourself if it is not there yet (the automation
   that prepared these docs cannot push workflow files).
2. GitHub repo → **Actions** tab → **Android CI** → **Run workflow** →
   pick the branch → Run.
3. It runs unit tests + lint + `assembleDebug` on JDK 17 / SDK 36 with
   pinned Gradle 8.14.5 (no wrapper in repo), and uploads the debug APK
   as an artifact kept for **14 days** — download it from the run page
   for on-device testing.
4. It does **not** build or sign a release bundle. Release signing stays
   local (steps 1–5); do not put the upload keystore in CI secrets unless
   that decision is made deliberately later.

## 7. Play Console checklist

Create the app (package `com.imkks.pidangal` — this is permanent), then:

- [ ] **Store listing:** title, short/full description, screenshots,
      feature graphic, app icon (512×512) — drafts in
      `docs/PLAY_LISTING.md`.
- [ ] **Privacy policy URL:** host `docs/PRIVACY_POLICY.md` (filled in and
      reviewed) at a public URL; paste it in Console. Required even
      though the app collects nothing.
- [ ] **Data safety:** answer "No data collected or shared" per
      `docs/PLAY_LISTING.md`; re-verify against the release manifest
      (no INTERNET permission, no analytics/ads SDKs).
- [ ] **Content rating:** complete the IARC questionnaire (notes in
      `docs/PLAY_LISTING.md`).
- [ ] **Target audience & content:** age group, "contains ads: No",
      in-app purchases: No, government/news/health declarations as
      applicable (all "no" for this app).
- [ ] **Closed testing first:** upload the signed AAB to the Closed
      testing track. If this is a personal developer account created
      after 13 Nov 2023, production access requires **12+ testers opted
      in for 14 continuous days** — start that clock ASAP with real
      testers. (Organisation accounts are exempt; verify the current
      rule in Console.)
- [ ] **Pre-launch report:** check Play's automated test results on the
      uploaded bundle; fix crashes/accessibility flags it finds.
- [ ] **Production rollout:** after closed-testing requirements are met,
      apply for production access, then promote the tested build (or a
      newer one) to Production. Consider a staged rollout (e.g. 20% →
      100%) even for v1.0.0.
- [ ] **Post-release:** watch Android Vitals for crashes/ANRs; keep the
      upload keystore backed up; bump `versionCode` for every fix upload.

## 8. On-device QA checklist (release build, real phone)

Run on the signed/minified release build, ideally on a low-end device as
well as your main phone:

- [ ] **Airplane-mode full loop:** enable airplane mode, cold-start the
      app, complete onboarding → play a full bout vs a bot → result/
      analysis → Pi Seedhi rung → Akhada Drill → check streak/quests/
      Pies/rating updated. Everything must work with zero connectivity
      (there is no INTERNET permission — this proves it end to end).
- [ ] **Keypad latency:** rapid-fire answers in a timed sprint; keypad
      must register every tap with no visible lag or dropped digits,
      including delete/clear spamming.
- [ ] **Bot fairness:** play several bouts at your tier and one above/
      below; bot pace should feel beatable-but-challenging at your tier,
      results and rating movement should match who actually scored more,
      and rematch should reset cleanly.
- [ ] **Streak rollover:** play, then check streak/quest state across a
      day boundary (change device date forward a day to simulate, then
      restore it): streak increments once, quests reset, shield
      earn/buy/auto-apply behaves, no double-counted Pies/XP on relaunch.
- [ ] **Reminders / widget (only if present in the build):** reminder
      fires at the set time (including after reboot), tapping it opens
      the right screen; widget shows current streak and updates after a
      bout. Skip if the build has neither.
- [ ] **Font scaling:** set system font size to largest; all screens
      (home, game, keypad, result) remain usable — no clipped timers,
      overlapping text, or unreachable buttons.
- [ ] **TalkBack:** navigate home → start a bout → answer with TalkBack
      on; controls are labelled, focus order is sane, timer/score changes
      don't spam announcements.
- [ ] **Interruption:** background the app mid-bout (call, notification,
      recents), return; timer/score state is sane (paused or fairly
      resolved, never a free win/loss). Rotate / split-screen if supported.
- [ ] **Fresh-install + upgrade:** uninstall, reinstall release build,
      first-run flow is clean; then install over the previous build and
      confirm profile/rating/streak survive the upgrade.
- [ ] **Sound/haptics/reduced-motion settings:** each toggle takes effect
      immediately and persists after relaunch.
