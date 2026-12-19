package app.tempo.data

import app.tempo.planner.Peak
import org.json.JSONArray
import org.json.JSONObject

/** JSON export/import so a student can move their plan to a new phone by hand. */
object Backup {
    private const val FORMAT = "tempo-backup"
    private const val VERSION = 1

    data class Contents(
        val settings: Settings,
        val subjects: List<SubjectEntity>,
        val sessions: List<SessionEntity>,
        val logs: List<LogEntity>,
        val overrides: List<OverrideEntity>,
    )

    fun encode(
        settings: Settings,
        subjects: List<SubjectEntity>,
        sessions: List<SessionEntity>,
        logs: List<LogEntity>,
        overrides: List<OverrideEntity>,
    ): String {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("exportedAt", System.currentTimeMillis())
            .put(
                "rules",
                JSONObject()
                    .put("maxPerDay", settings.maxPerDay)
                    .put("sessionMinutes", settings.sessionMinutes)
                    .put("balance", settings.balance)
                    .put("safetyNetDays", settings.safetyNetDays)
                    .put("lighterSunday", settings.lighterSunday)
                    .put("reminderOn", settings.reminderOn)
                    .put("reminderMinute", settings.reminderMinute)
                    .put("weekdayCaps", JSONArray(settings.weekdayCaps))
                    .put("peak", settings.peak.name)
                    .put("weekdayStartMinute", settings.weekdayStartMinute)
                    .put("weekendStartMinute", settings.weekendStartMinute)
                    .put("easeBackIn", settings.easeBackIn)
                    .put("customSteps", JSONArray(settings.customSteps)),
            )
            .put("subjects", JSONArray(subjects.map {
                JSONObject().put("id", it.id).put("name", it.name).put("priority", it.priority)
                    .put("weakness", it.weakness).put("examDay", it.examDay ?: JSONObject.NULL)
                    .put("shakyDay", it.shakyDay ?: JSONObject.NULL).put("archived", it.archived)
                    .put("addedDay", it.addedDay).put("createdAt", it.createdAt)
            }))
            .put("sessions", JSONArray(sessions.map {
                JSONObject().put("id", it.id).put("day", it.day).put("position", it.position)
                    .put("subjectId", it.subjectId).put("minutes", it.minutes).put("role", it.role)
                    .put("why", it.why).put("whyValue", it.whyValue).put("status", it.status)
                    .put("planRunId", it.planRunId)
            }))
            .put("log", JSONArray(logs.map {
                JSONObject().put("id", it.id).put("sessionId", it.sessionId ?: JSONObject.NULL)
                    .put("subjectId", it.subjectId).put("day", it.day).put("outcome", it.outcome)
                    .put("minutes", it.minutes).put("weaknessBefore", it.weaknessBefore)
                    .put("shakyDayBefore", it.shakyDayBefore ?: JSONObject.NULL)
                    .put("voided", it.voided).put("createdAt", it.createdAt)
            }))
            .put("overrides", JSONArray(overrides.map { JSONObject().put("day", it.day).put("slots", it.slots) }))
        return root.toString(2)
    }

    fun decode(text: String): Contents {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw IllegalArgumentException("This file isn't a Tempo backup.", e)
        }
        require(root.optString("format") == FORMAT) { "This file isn't a Tempo backup." }
        require(root.optInt("version") in 1..VERSION) { "This backup was made by a newer version of Tempo." }
        val r = root.getJSONObject("rules")
        val settings = Settings(
            maxPerDay = r.optInt("maxPerDay", 3).coerceIn(1, 3),
            sessionMinutes = r.optInt("sessionMinutes", 45),
            balance = r.optInt("balance", 50).coerceIn(0, 100),
            safetyNetDays = r.optInt("safetyNetDays", 4).coerceIn(2, 7),
            lighterSunday = r.optBoolean("lighterSunday", true),
            reminderOn = r.optBoolean("reminderOn", false),
            reminderMinute = r.optInt("reminderMinute", 17 * 60),
            weekdayCaps = r.optJSONArray("weekdayCaps")?.let { a -> parseCaps((0 until a.length()).joinToString(",") { a.optInt(it, 3).toString() }) }
                ?: Settings().weekdayCaps,
            peak = runCatching { Peak.valueOf(r.optString("peak")) }.getOrDefault(Peak.NONE),
            weekdayStartMinute = r.optInt("weekdayStartMinute", 17 * 60).coerceIn(0, 23 * 60 + 59),
            weekendStartMinute = r.optInt("weekendStartMinute", 10 * 60).coerceIn(0, 23 * 60 + 59),
            easeBackIn = r.optBoolean("easeBackIn", true),
            customSteps = r.optJSONArray("customSteps")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }
                ?: emptyList(),
        )
        fun JSONObject.intOrNull(key: String) = if (isNull(key)) null else getInt(key)
        fun JSONObject.longOrNull(key: String) = if (isNull(key)) null else getLong(key)
        val subjects = root.getJSONArray("subjects").objects().map {
            SubjectEntity(
                id = it.getLong("id"), name = it.getString("name"), priority = it.getString("priority"),
                weakness = it.getDouble("weakness"), examDay = it.intOrNull("examDay"),
                shakyDay = it.intOrNull("shakyDay"), archived = it.getBoolean("archived"),
                addedDay = it.getInt("addedDay"), createdAt = it.getLong("createdAt"),
            )
        }
        val ids = subjects.map { it.id }.toSet()
        val sessions = root.getJSONArray("sessions").objects().map {
            SessionEntity(
                id = it.getLong("id"), day = it.getInt("day"), position = it.getInt("position"),
                subjectId = it.getLong("subjectId"), minutes = it.getInt("minutes"), role = it.getString("role"),
                why = it.getString("why"), whyValue = it.getInt("whyValue"), status = it.getString("status"),
                planRunId = it.getLong("planRunId"),
            )
        }.filter { it.subjectId in ids }
        val logs = root.getJSONArray("log").objects().map {
            LogEntity(
                id = it.getLong("id"), sessionId = it.longOrNull("sessionId"), subjectId = it.getLong("subjectId"),
                day = it.getInt("day"), outcome = it.getString("outcome"), minutes = it.getInt("minutes"),
                weaknessBefore = it.getDouble("weaknessBefore"), shakyDayBefore = it.intOrNull("shakyDayBefore"),
                voided = it.getBoolean("voided"), createdAt = it.getLong("createdAt"),
            )
        }.filter { it.subjectId in ids }
        val overrides = root.getJSONArray("overrides").objects().map {
            OverrideEntity(day = it.getInt("day"), slots = it.getInt("slots"))
        }
        return Contents(settings, subjects, sessions, logs, overrides)
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
}
