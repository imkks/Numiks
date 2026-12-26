package com.imkks.pidangal.data

import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject

/**
 * Offline backup export/import (Batch 8): one JSON file the user saves
 * wherever they like (Files/Drive/share sheet). No network involved.
 *
 * Import is a merge, never a wipe, and idempotent: sessions/ledgers/badges
 * insert-ignore on their natural keys, answers only import for sessions
 * that were newly inserted, streak/quest rows keep the better progress,
 * and profile/rating/Seedhi/shields only move forward. Importing the same
 * file twice changes nothing the second time.
 */
object Backup {
    const val FORMAT = "pidangal-backup"
    const val VERSION = 1

    suspend fun exportJson(db: PiDatabase): String {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", VERSION)
        root.put("exportedAt", System.currentTimeMillis())
        db.profileDao().get()?.let {
            root.put("profile", JSONObject().put("name", it.name).put("goal", it.goal)
                .put("dailyGoalMin", it.dailyGoalMin).put("createdAt", it.createdAt))
        }
        root.put("ratings", JSONArray().apply {
            db.ratingDao().getAll().forEach { r -> put(JSONObject()
                .put("scope", r.scope).put("value", r.value).put("gamesPlayed", r.gamesPlayed)
                .put("placementDone", r.placementDone).put("placementGames", r.placementGames)) }
        })
        root.put("sessions", JSONArray().apply {
            db.sessionDao().getAll().forEach { s -> put(JSONObject()
                .put("id", s.id).put("gameType", s.gameType).put("mode", s.mode)
                .put("botTier", s.botTier ?: JSONObject.NULL).put("startedAt", s.startedAt)
                .put("endedAt", s.endedAt).put("score", s.score).put("botScore", s.botScore)
                .put("result", s.result).put("ratingBefore", s.ratingBefore)
                .put("ratingAfter", s.ratingAfter).put("seed", s.seed)
                .put("correctCount", s.correctCount).put("totalCount", s.totalCount)) }
        })
        root.put("answers", JSONArray().apply {
            db.answerDao().getAll().forEach { a -> put(JSONObject()
                .put("sessionId", a.sessionId).put("idx", a.idx).put("preset", a.preset)
                .put("questionText", a.questionText).put("correctAnswer", a.correctAnswer)
                .put("givenAnswer", a.givenAnswer ?: JSONObject.NULL).put("correct", a.correct)
                .put("ms", a.ms).put("points", a.points)) }
        })
        root.put("streakDays", JSONArray().apply {
            db.streakDao().getAll().forEach { d -> put(JSONObject()
                .put("date", d.date).put("qualified", d.qualified).put("shieldUsed", d.shieldUsed)) }
        })
        root.put("quests", JSONArray().apply {
            db.questDao().getAll().forEach { q -> put(JSONObject()
                .put("questId", q.questId).put("date", q.date).put("progress", q.progress)
                .put("target", q.target).put("claimed", q.claimed)) }
        })
        root.put("piesLedger", JSONArray().apply {
            db.ledgerDao().getAllPies().forEach { e -> put(ledgerJson(e.idempotencyKey, e.delta, e.reason, e.refId, e.createdAt)) }
        })
        root.put("xpLedger", JSONArray().apply {
            db.ledgerDao().getAllXp().forEach { e -> put(ledgerJson(e.idempotencyKey, e.delta, e.reason, e.refId, e.createdAt)) }
        })
        root.put("badges", JSONArray().apply {
            db.badgeDao().getAll().forEach { b -> put(JSONObject()
                .put("badgeId", b.badgeId).put("earnedAt", b.earnedAt)) }
        })
        root.put("personalBests", JSONArray().apply {
            db.personalBestDao().getAll().forEach { b -> put(JSONObject()
                .put("gameType", b.gameType).put("metric", b.metric).put("value", b.value)
                .put("sessionId", b.sessionId ?: JSONObject.NULL)) }
        })
        db.seedhiDao().get()?.let {
            root.put("seedhi", JSONObject().put("level", it.level).put("puzzleIdx", it.puzzleIdx)
                .put("combo", it.combo).put("skipsDate", it.skipsDate).put("skipsUsed", it.skipsUsed)
                .put("hintsUsed", it.hintsUsed).put("lastSolveDate", it.lastSolveDate))
        }
        db.shieldDao().get()?.let {
            root.put("shields", JSONObject().put("count", it.count)
                .put("lastEarnedStreakDay", it.lastEarnedStreakDay))
        }
        return root.toString(2)
    }

    private fun ledgerJson(key: String, delta: Int, reason: String, refId: String?, createdAt: Long) =
        JSONObject().put("key", key).put("delta", delta).put("reason", reason)
            .put("refId", refId ?: JSONObject.NULL).put("createdAt", createdAt)

    data class ImportResult(val sessionsAdded: Int, val piesBalance: Int, val rating: Int)

    /** @throws IllegalArgumentException on a file that is not a Pi Dangal backup. */
    suspend fun importJson(db: PiDatabase, json: String): ImportResult {
        val root = try { JSONObject(json) } catch (e: Exception) {
            throw IllegalArgumentException("Not a Pi Dangal backup file")
        }
        require(root.optString("format") == FORMAT) { "Not a Pi Dangal backup file" }
        require(root.optInt("version", -1) in 1..VERSION) { "Backup version not supported" }
        var sessionsAdded = 0
        db.withTransaction {
            root.optJSONObject("profile")?.let { p ->
                if (db.profileDao().get() == null) db.profileDao().upsert(Profile(
                    name = p.optString("name", "Player"), goal = p.optString("goal", "speed"),
                    dailyGoalMin = p.optInt("dailyGoalMin", 5), createdAt = p.optLong("createdAt", System.currentTimeMillis())))
            }
            root.optJSONArray("ratings")?.forEachObj { r ->
                val incoming = RatingState(r.getString("scope"), r.optInt("value", 1200),
                    r.optInt("gamesPlayed"), r.optBoolean("placementDone"), r.optInt("placementGames"))
                val current = db.ratingDao().get(incoming.scope)
                if (current == null || incoming.gamesPlayed > current.gamesPlayed) {
                    db.ratingDao().upsert(incoming)
                } else if (incoming.gamesPlayed == current.gamesPlayed &&
                    ((incoming.placementDone && !current.placementDone) || incoming.placementGames > current.placementGames)
                ) {
                    db.ratingDao().upsert(
                        current.copy(
                            placementDone = current.placementDone || incoming.placementDone,
                            placementGames = maxOf(current.placementGames, incoming.placementGames),
                        ),
                    )
                }
            }
            val newSessionIds = mutableSetOf<String>()
            root.optJSONArray("sessions")?.forEachObj { s ->
                val rowId = db.sessionDao().insertIgnore(GameSession(
                    id = s.getString("id"), gameType = s.optString("gameType", "sprint"),
                    mode = s.optString("mode", "bot_duel"),
                    botTier = if (s.isNull("botTier")) null else s.optInt("botTier"),
                    startedAt = s.optLong("startedAt"), endedAt = s.optLong("endedAt"),
                    score = s.optInt("score"), botScore = s.optInt("botScore"),
                    result = s.optString("result", SessionResults.DRAW),
                    ratingBefore = s.optInt("ratingBefore"), ratingAfter = s.optInt("ratingAfter"),
                    seed = s.optLong("seed"), correctCount = s.optInt("correctCount"),
                    totalCount = s.optInt("totalCount")))
                if (rowId != -1L) { sessionsAdded++; newSessionIds += s.getString("id") }
            }
            root.optJSONArray("answers")?.let { arr ->
                val rows = mutableListOf<AnswerRow>()
                arr.forEachObj { a ->
                    if (a.optString("sessionId") in newSessionIds) rows += AnswerRow(
                        sessionId = a.getString("sessionId"), idx = a.optInt("idx"),
                        preset = a.optString("preset"), questionText = a.optString("questionText"),
                        correctAnswer = a.optString("correctAnswer"),
                        givenAnswer = if (a.isNull("givenAnswer")) null else a.optString("givenAnswer"),
                        correct = a.optBoolean("correct"), ms = a.optLong("ms"), points = a.optInt("points"))
                }
                if (rows.isNotEmpty()) db.answerDao().insertIgnoreAll(rows)
            }
            root.optJSONArray("streakDays")?.forEachObj { d ->
                val date = d.getString("date")
                val cur = db.streakDao().get(date)
                db.streakDao().upsert(StreakDay(date,
                    qualified = d.optBoolean("qualified") || (cur?.qualified ?: false),
                    shieldUsed = d.optBoolean("shieldUsed") || (cur?.shieldUsed ?: false)))
            }
            root.optJSONArray("quests")?.forEachObj { q ->
                val cur = db.questDao().get(q.getString("date"), q.getString("questId"))
                db.questDao().upsert(QuestProgress(q.getString("questId"), q.getString("date"),
                    progress = maxOf(q.optInt("progress"), cur?.progress ?: 0),
                    target = maxOf(q.optInt("target"), cur?.target ?: 0),
                    claimed = q.optBoolean("claimed") || (cur?.claimed ?: false)))
            }
            root.optJSONArray("piesLedger")?.forEachObj { e ->
                db.ledgerDao().insertPiesIgnore(PiesLedger(idempotencyKey = e.getString("key"),
                    delta = e.optInt("delta"), reason = e.optString("reason", "import"),
                    refId = if (e.isNull("refId")) null else e.optString("refId"),
                    createdAt = e.optLong("createdAt")))
            }
            root.optJSONArray("xpLedger")?.forEachObj { e ->
                db.ledgerDao().insertXpIgnore(XpLedger(idempotencyKey = e.getString("key"),
                    delta = e.optInt("delta"), reason = e.optString("reason", "import"),
                    refId = if (e.isNull("refId")) null else e.optString("refId"),
                    createdAt = e.optLong("createdAt")))
            }
            root.optJSONArray("badges")?.forEachObj { b ->
                db.badgeDao().insertIgnore(Badge(b.getString("badgeId"), b.optLong("earnedAt")))
            }
            root.optJSONArray("personalBests")?.forEachObj { b ->
                val cur = db.personalBestDao().get(b.getString("gameType"), b.getString("metric"))
                if (cur == null || b.optInt("value") > cur.value) db.personalBestDao().upsert(
                    PersonalBest(b.getString("gameType"), b.getString("metric"), b.optInt("value"),
                        if (b.isNull("sessionId")) null else b.optString("sessionId")))
            }
            root.optJSONObject("seedhi")?.let { s ->
                val incoming = SeedhiProgress(level = s.optInt("level", 1), puzzleIdx = s.optInt("puzzleIdx"),
                    combo = s.optInt("combo"), skipsDate = s.optString("skipsDate"),
                    skipsUsed = s.optInt("skipsUsed"), hintsUsed = s.optInt("hintsUsed"),
                    lastSolveDate = s.optString("lastSolveDate"))
                val cur = db.seedhiDao().get()
                val ahead = cur == null || incoming.level > cur.level ||
                    (incoming.level == cur.level && incoming.puzzleIdx > cur.puzzleIdx)
                if (ahead) db.seedhiDao().upsert(incoming)
            }
            root.optJSONObject("shields")?.let { s ->
                val cur = db.shieldDao().get()
                val incomingCount = s.optInt("count").coerceIn(0, PiRepository.MAX_SHIELDS)
                val incomingLastEarned = s.optInt("lastEarnedStreakDay").coerceAtLeast(0)
                if (cur == null) {
                    db.shieldDao().upsert(ShieldState(count = incomingCount, lastEarnedStreakDay = incomingLastEarned))
                } else {
                    val mergedCount = maxOf(cur.count, incomingCount)
                    val mergedLastEarned = maxOf(cur.lastEarnedStreakDay, incomingLastEarned)
                    if (mergedCount != cur.count || mergedLastEarned != cur.lastEarnedStreakDay) {
                        db.shieldDao().upsert(ShieldState(count = mergedCount, lastEarnedStreakDay = mergedLastEarned))
                    }
                }
            }
        }
        return ImportResult(sessionsAdded, db.ledgerDao().piesBalance(),
            db.ratingDao().get(RatingScopes.OVERALL)?.value ?: PiRepository.STARTING_RATING)
    }

    private inline fun JSONArray.forEachObj(block: (JSONObject) -> Unit) {
        for (i in 0 until length()) optJSONObject(i)?.let(block)
    }
}
