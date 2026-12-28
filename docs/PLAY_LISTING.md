# Pi Dangal — Play listing, updated for v1.4.2

Prepared 2026-12-28 morning, after v1.4.2 (versionCode 9) was pushed to
imkks/Numiks main `09a1c5f`. This supersedes the v1.2.0 pack from last
evening: that copy and its feature graphic said "12 offline games", but
the shipped app now opens one Games index with all 18 entries
(12 Arena + 5 Seedhi + Akhada Drills), solo practice for every game, and
a visual how-to-play. Counts and names below were checked against the
shipped code (`ALL_GAMES` in Root.kt, GamesAccessTest: 18 entries,
exactly once). Nothing pushed; this replaces the repo draft only when
you say so.

## App title (max 30 characters)

```
Pi Dangal: Brain Games
```

## Short description (max 80 characters)

```
Dimaag ka dangal. 18 offline brain games. Beat the rival. No ads.
```

## Full description (max 4,000 characters)

```
Dimaag ka dangal. Roz ka akhada. 🥧

One rival. One minute. Beat the score.

Pi Dangal is 18 offline brain games against the computer — speed,
memory, logic and number bouts in a midnight akhada. No account.
No ads. No internet. Bas khelo.

⚔️ BEAT THE RIVAL
Chotu first. Then Munna, Sheru, Bheem… eight rivals, each harder
than the last. Win, unlock the next. Lose close? Rematch.

🍃 EASY. ⚖️ STANDARD. 🔥 HARD.
New here? Start Easy — gentler rival, smaller boards, no rating
lost on a defeat. Feeling sharp? Hard pays more Pies.

🎮 ALL 18 GAMES, ALL OPEN
Sprint, Ability, Time Bank, Fastest Finger, Flash Anzan, CrossMath,
KenKen, Math Maze, Sudoku, MindSnap, Pinball Recall, Hex — plus
Queens, Tango, Zip, Sudoku Mini, Flip Match and Akhada Drills.
Nothing buried. One Games tab, every game one tap away.

👀 SEE IT. THEN PLAY IT.
Every game shows a quick visual how-to before your first bout.
Practice any game solo, bina pressure ke — no rating at stake.

🪜 PI SEEDHI
A puzzle ladder that starts gentle. Three puzzles a level.
Seedhi chadho.

🔥 STREAK. QUESTS. PIES.
Daily streak with shields. Three quests a day. Pies and XP earned
from real results — nothing to buy, ever.

🔒 FULLY OFFLINE. FULLY YOURS.
No internet permission. No account, no analytics, no server.
Your rating, streak and scores live only on your phone.

Train, bus, village, airplane mode — the akhada is always open.

Dimaag ka dangal. Roz ka akhada.
```

## Screenshots — upload in this order

In `screenshots/` beside this file, all 822×1782.

1. `01-home-beat-sheru.png` — Beat Sheru, Easy/Standard/Hard, PLAY
2. `02-games-all18.png` — Games tab, all 18 open (new in v1.4.2;
   this closes the Arena-shot gap left in the v1.2.0 pack)
3. `03-result-jeet.png` — JEET!, stars, next rival tease
4. `04-seedhi.png` — Seedhi chadho, puzzle path
5. `05-progress-climb.png` — rating, rival row, accuracy
6. `06-welcome.png` — Dimaag ka dangal. Beat the computer.

Honest note: #2 is from the v1.4.2 build; the other five are the
v1.2.0 renders (played-in sample profile). Swap in on-device captures
before submission if the shipped UI differs on your phone.

## Feature graphic and icon

- `pi-dangal-feature-graphic-1024x500.png` — same graphic, pill
  updated "12 OFFLINE GAMES" → "18 OFFLINE GAMES". The copy in the
  repo (`docs/play-assets/`) still says 12.
- `pi-dangal-icon-512.png` — unchanged.

## Still valid from the v1.2.0 pack

- Category: Games → Puzzle. Contains ads: No. In-app purchases: No.
- Data safety: collects/shares nothing — still true while the app
  has no INTERNET permission (verified in the v1.4.2 manifest), no
  analytics/ads SDKs, no account. Re-verify against the release
  build's merged manifest.
- Content rating: no violence depiction (wrestling is a metaphor),
  no gambling (Pies/XP cannot be bought or cashed out), no UGC, no
  location/personal data.
- Closed testing: a personal Play account created after 13 Nov 2023
  needs 12 testers opted in for 14 continuous days before production
  access. Start that clock early.
- Honesty guardrails: no IQ/memory-improvement claims, no invented
  players/ratings — none are in this copy; keep it that way.

## Still open before submission (not changed by this pack)

- Manual Android CI run on `09a1c5f` (also covers the lint that
  OOM'd locally).
- Upload keystore / signing secrets, hosted privacy-policy URL.
- On-device captures if you want to replace the v1.2.0 renders.
