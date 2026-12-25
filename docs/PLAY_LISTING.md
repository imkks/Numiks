# Pi Dangal — Google Play Listing Draft

> Draft for Play Console. Review every line against the shipped build before
> submitting. Nothing here claims users, ratings, downloads, or results the
> app has not earned — keep it that way when editing.
>
> App: Pi Dangal · package `com.imkks.pidangal` · version 1.0.0 ·
> offline Kotlin brain-games app, Midnight Arena design.
> Tagline: "Dimaag ka dangal. Roz ka akhada."

## App title (max 30 characters)

```
Pi Dangal: Brain Games
```

**22 / 30 characters** (verified).

## Short description (max 80 characters)

```
Dimaag ka dangal. 12 offline brain games vs bots — no ads, no account.
```

**70 / 80 characters** (verified; the em dash counts as one character).

## Full description (max 4,000 characters)

Paste the block below into Play Console. It is written to stay well under
the 4,000-character limit; confirm the live counter in Console after pasting.

```
Dimaag ka dangal. Roz ka akhada. 🥧

Pi Dangal is an offline brain-games arena where you wrestle Dangal Bots —
on-device opponents that get tougher as your rating climbs. No account, no
ads, no paywall, no internet needed. Bas phone uthao, akhade mein utro.

⚔️ 12 SOLO GAMES, ONE ARENA
Speed, logic, memory and number games in one place — timed sprints, puzzle
races and recall challenges, each played against a bot matched to your
level. Pick your opponent tier, from easy warm-up bouts to full dangal.

🪜 PI SEEDHI — THE DAILY LADDER
Climb a fresh ladder of bite-size puzzles. Clear a rung, earn combo XP,
and see how high today's seedhi takes you. Stuck? Use a hint or skip —
the climb continues.

🏋️ AKHADA DRILLS
Short, focused training drills to sharpen specific skills between bouts.
Roz ki practice, bina pressure ke.

🔥 STREAKS, QUESTS, PIES & RATING
- Daily streaks with shields, so one missed day doesn't end the run
- Daily quests that reward showing up and playing well
- Pies and XP earned from real results — no purchases, ever
- A rating that moves with your wins and losses against bot tiers
- Badges and progress insights computed from your own play history

🌙 MIDNIGHT ARENA
A dark, arena-style design built for focus: big keypad, clear timers,
score-race bars, and bot medallions that show exactly who you're facing.

🔒 PRIVATE BY DESIGN
Pi Dangal has no internet permission. There is no account to create, no
analytics, no ads, and no server. Your profile, rating, streaks and scores
are stored only on your device. Uninstall the app and the data goes with it.

Play in airplane mode, on a train, in a village with one bar of signal —
the akhada is always open, because it lives on your phone.

Dimaag ka dangal. Roz ka akhada.
```

Honesty notes for whoever edits this:

- Do not add claims like "improves IQ/memory", "millions of players",
  star ratings, or "#1 brain game" — Play policy and basic honesty both
  forbid unverifiable claims, and we have no such evidence.
- "12 solo games" must match the shipped build; update the number if the
  game count changes.
- Keep the no-internet / no-ads / no-account lines only while they remain
  true in the manifest and the build.

## Category and tags

- **Category:** Games → Puzzle (primary suggestion).
  - Alternative if Puzzle feels crowded: Games → Educational. Puzzle fits
    better — these are competitive brain games, not a curriculum.
- **Tags (pick up to 5 in Console, closest available):**
  Brain Games, Puzzle, Logic, Math, Offline / Single Player.
  If "Offline" is not offered as a tag, prefer: Number Puzzle, Sudoku,
  Trivia-style alternatives only if they genuinely describe a shipped game.
- **Content type:** Game. **Contains ads:** No. **In-app purchases:** No.
- **Target audience:** general / teen-and-up casual players; do not opt
  into the Designed for Families programme unless that decision is made
  deliberately (it adds extra policy requirements).

## Screenshots — order and mapping

Upload in this order (first two matter most — they show in search results).
Filenames refer to `docs/screenshots/` in this repo. All 15 screens were captured at Batch 8 (822×1782, Play-accepted size)
with a played-in sample profile; re-capture on a real device before
submission if the UI changes.

| # | Screen to show | File in `docs/screenshots/` | Caption idea (optional, baked-in or none) |
|---|----------------|------------------------------|--------------------------------------------|
| 1 | Home / arena hub with streak, quests, rating | `03-home.png` ✓ | Dimaag ka dangal. Roz ka akhada. |
| 2 | Sprint bout in play vs a Dangal Bot (timer + score race) | `06-sprint-game.png` ✓ | Race the bot. Beat the clock. |
| 3 | Game picker / Sprint detail with bot tiers | `05-bot-picker.png` ✓ | 12 games. Pick your opponent. |
| 4 | Pi Seedhi ladder | `10-seedhi.png` ✓ | Climb today's Pi Seedhi. |
| 5 | Akhada Drills | `11-drills.png` ✓ | Roz ki practice, bina pressure. |
| 6 | Result / analysis after a bout | `09-result.png` ✓ | Every bout, analysed. |
| 7 | Progress / badges / rating history | `12-progress.png` ✓ | Your rating, earned bout by bout. |
| 8 | Welcome / onboarding | `01-welcome.png` ✓ | No account. No ads. Fully offline. |

`02-setup.png` ✓ (goal/daily-goal setup) is a spare — use it only if a slot
above cannot be captured; setup screens convert poorly as lead images.
Play allows 2–8 phone screenshots; 6–8 good ones beat 8 padded ones.
Do not use device frames or text overlays that misrepresent gameplay, and
make sure every screenshot is from the actual v1.0.0 build.

## Feature graphic brief (1024 × 500 px)

- **Motif:** a glowing π as the centre of a wrestling akhada ring, seen
  slightly from above — a circular ring of light on dark midnight-blue
  arena floor, π standing in the middle like a pehlwan entering the pit.
- **Palette:** Midnight Arena — deep midnight navy background, warm
  gold/amber ring light, one accent (arena teal or magenta) used sparingly.
  Match the in-app tokens; do not invent a new colour story for the store.
- **Text:** "Pi Dangal" in the display face (Barlow Condensed), with the
  tagline "Dimaag ka dangal. Roz ka akhada." beneath it, smaller. Keep text
  in the centre-safe zone (Play crops/overlays edges on some surfaces);
  nothing important within ~10% of any edge.
- **Avoid:** stock photos, fake phone mockups with UI that isn't in the
  app, rating stars, "free download" badges, or clutter — one π, one ring,
  one line of text.
- **Format:** PNG or JPEG, exactly 1024 × 500, no transparency.

## Data safety form answers

Answer in Play Console → App content → Data safety. These answers are only
valid while the app truly has no INTERNET permission, no analytics/ads
SDKs, and no account system — re-verify against the release build's merged
manifest before submitting.

- **Does your app collect or share any of the required user data types?**
  **No.**
- Data collected: **none.** Data shared: **none.**
- (Because the answer above is No, the per-type table, encryption-in-transit,
  and deletion-request questions are not applicable / should not appear.
  If Console still asks: data is not transmitted off the device at all, so
  there is nothing to encrypt in transit and no server-side deletion flow;
  users delete everything by clearing app data or uninstalling.)
- **Security practices:** no data leaves the device; the app does not even
  request the INTERNET permission, which users can verify in system
  settings.
- Note: if a future version adds crash reporting, analytics, cloud backup
  of its own, or any network feature, this form **must** be redone before
  that version ships.

## Content rating notes

Complete the IARC questionnaire in Play Console → App content → Content
ratings. Expected honest answers for v1.0.0:

- Category: Game.
- Violence: none — "dangal/akhada" is a wrestling metaphor; there is no
  depiction of violence, injury, or combat.
- Sexual content / nudity: none. Language: none (Hinglish tagline is clean).
- Gambling: none — Pies/XP are earned in-app points with no purchases, no
  cash-out, no chance-based wagering. Answer "no" to simulated gambling;
  there is no betting mechanic.
- User-generated content / user interaction: none — fully offline, no
  chat, no sharing of user content with other users. (The system share
  sheet, if used to share a result, sends text the user chooses to an app
  the user picks; it is not in-app social interaction.)
- Location, personal info, purchases: none collected, no in-app purchases.
- Expected outcome: Everyone / PEGI 3-equivalent, but the rating is
  whatever IARC assigns from the answers — do not print a rating in the
  listing text.

## Closed-testing note

If the Play developer account is a **personal account created after
13 Nov 2023**, Google requires a closed test with **at least 12 testers
opted in for 14 continuous days** before you can apply for production
access. Plan for this early: recruit 12+ real testers (friends/family with
Android phones), publish to the Closed testing track, and keep them opted
in for the full 14 days — the clock is about continuous opt-in, so start it
as soon as a stable build exists, not when everything else is finished.
Organisation accounts are exempt from this requirement. Verify the current
rule in Play Console when you get there, as Google adjusts it.
