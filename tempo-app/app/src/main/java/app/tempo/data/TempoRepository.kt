package app.tempo.data

import androidx.room.withTransaction
import app.tempo.planner.DaySlots
import app.tempo.planner.Days
import app.tempo.planner.Outcome
import app.tempo.planner.PlannedSession
import app.tempo.planner.Planner
import app.tempo.planner.Priority
import app.tempo.planner.Warning
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max

/**
 * Single source of truth for subjects, the plan and check-ins.
 *
 * Every change that affects the plan ends in [replan]. Rules for what may change:
 * - Checked-in sessions (Solid, Shaky, Couldn't finish, Missed) are never touched.
 * - A check-in replans from tomorrow, so today's remaining sessions stay put.
 * - Settings and subject changes replan from today, but only today's unstarted sessions move,
 *   and the session open in the focus timer is kept.
 */
class TempoRepository(
    private val db: TempoDatabase,
    private val settings: SettingsStore,
    private val clock: () -> LocalDate = { LocalDate.now() },
) {
    private companion object {
        /** Length of catch-up mode, today included. */
        const val EASE_DAYS = 3
        const val LOOKBACK_DAYS = 14
    }

    private val dao = db.dao()
    private val mutex = Mutex()
    private var warmed = false

    private val _warnings = MutableStateFlow<List<Warning>>(emptyList())
    val warnings: StateFlow<List<Warning>> = _warnings.asStateFlow()

    fun today(): Int = clock().toEpochDay().toInt()

    val subjects: Flow<List<SubjectEntity>> = dao.observeSubjects()
    val lastStudied: Flow<List<SubjectDay>> = dao.observeLastStudied()
    fun sessions(from: Int, to: Int): Flow<List<SessionEntity>> = dao.observeSessions(from, to)
    fun overrideFor(day: Int): Flow<OverrideEntity?> = dao.observeOverride(day)

    // ---------------------------------------------------------------------------------------------
    // Planning

    suspend fun replan(reason: String, includeToday: Boolean): String? =
        mutex.withLock { replanLocked(reason, includeToday) }

    private suspend fun replanLocked(reason: String, includeToday: Boolean): String? {
        val t = today()
        val s = settings.current()
        val rules = s.toRules()
        val startDay = if (includeToday) t else t + 1
        val endDay = startDay + Planner.WINDOW_DAYS - 1

        val last = dao.lastStudied().associate { it.subjectId to it.day }
        val entities = dao.activeSubjects()
        val subjects = entities.map { it.toPlanner(last[it.id]) }
        val names = entities.associate { it.id to it.name }
        val overrides = dao.overridesFrom(t).associate { it.day to it.slots }
        val existing = dao.sessions(t, endDay)
        val keepId = s.focusSessionId
        fun isFixed(e: SessionEntity) = e.status != SessionStatus.PLANNED.name || e.id == keepId

        val window = (startDay..endDay).map { d ->
            val fixed = existing.filter { it.day == d && isFixed(it) }
            DaySlots(
                day = d,
                slots = max(0, Days.capacity(d, rules, overrides) - fixed.size),
                taken = fixed.map { it.subjectId }.toSet(),
            )
        }
        val result = Planner.plan(subjects, window, rules)
        val oldPlanned = existing.filter { it.day >= startDay && !isFixed(it) }
        val summary = describeChange(oldPlanned, result.sessions, names)

        db.withTransaction {
            val runId = dao.insertRun(
                PlanRunEntity(
                    createdAt = System.currentTimeMillis(),
                    reason = reason,
                    algorithmVersion = Planner.ALGORITHM_VERSION,
                    summary = summary,
                ),
            )
            dao.deletePlannedFrom(startDay, keepId)
            val fixedPerDay = existing.filter(::isFixed).groupBy { it.day }.mapValues { (_, v) -> v.maxOf { it.position } + 1 }
            val rows = result.sessions.groupBy { it.day }.flatMap { (day, list) ->
                val offset = fixedPerDay[day] ?: 0
                list.mapIndexed { i, p ->
                    SessionEntity(
                        day = day,
                        position = offset + i,
                        subjectId = p.subjectId,
                        minutes = p.minutes,
                        role = p.role.name,
                        why = p.why.name,
                        whyValue = p.value,
                        planRunId = runId,
                    )
                }
            }
            dao.insertSessions(rows)
        }
        _warnings.value = result.warnings
        return summary
    }

    /** "Physics moved Fri → Sat · Biology gains a session", or null if nothing visible changed. */
    private fun describeChange(old: List<SessionEntity>, new: List<PlannedSession>, names: Map<Long, String>): String? {
        if (old.isEmpty()) return null
        val horizon = old.maxOf { it.day }
        val newInRange = new.filter { it.day <= horizon }
        val ids = (old.map { it.subjectId } + newInRange.map { it.subjectId }).distinct()
        val changes = ids.mapNotNull { id ->
            val name = names[id] ?: return@mapNotNull null
            val before = old.filter { it.subjectId == id }.map { it.day }.sorted()
            val after = newInRange.filter { it.subjectId == id }.map { it.day }.sorted()
            when {
                before == after -> null
                before.size == after.size -> {
                    val from = before - after.toSet()
                    val to = after - before.toSet()
                    if (from.size == 1 && to.size == 1) "$name moved ${dayName(from[0])} → ${dayName(to[0])}" else "$name rescheduled"
                }
                after.size > before.size -> {
                    val k = after.size - before.size
                    "$name gains ${if (k == 1) "a session" else "$k sessions"}"
                }
                else -> {
                    val k = before.size - after.size
                    "$name drops ${if (k == 1) "a session" else "$k sessions"}"
                }
            }
        }
        if (changes.isEmpty()) return null
        val shown = changes.take(2).joinToString(" · ")
        return if (changes.size > 2) "$shown · ${changes.size - 2} more" else shown
    }

    private fun dayName(epochDay: Int): String =
        LocalDate.ofEpochDay(epochDay.toLong()).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())

    // ---------------------------------------------------------------------------------------------
    // Day rollover

    /**
     * Called whenever the app comes to the foreground (and by the daily reminder).
     * On a new day: unchecked sessions from earlier days become Missed, subjects whose exam has
     * passed are archived, and the plan is rebuilt from today. Returns true if it was a new day.
     */
    suspend fun openDay(): Boolean = mutex.withLock {
        val t = today()
        val s = settings.current()
        if (!s.onboarded) return@withLock false
        if (s.lastOpenedDay == t) {
            if (!warmed) {
                // Same day, fresh process: refresh warnings without moving today's sessions.
                replanLocked("refresh", includeToday = false)
                warmed = true
            }
            return@withLock false
        }
        val missed = dao.plannedBefore(t)
        db.withTransaction {
            if (missed.isNotEmpty()) {
                dao.updateSessions(missed.map { it.copy(status = SessionStatus.MISSED.name) })
                val subjects = dao.allSubjects().associateBy { it.id }
                dao.insertLogs(
                    missed.map {
                        LogEntity(
                            sessionId = it.id,
                            subjectId = it.subjectId,
                            day = it.day,
                            outcome = Outcome.MISSED.name,
                            minutes = 0,
                            weaknessBefore = subjects[it.subjectId]?.weakness ?: 3.0,
                            shakyDayBefore = subjects[it.subjectId]?.shakyDay,
                            createdAt = System.currentTimeMillis(),
                        )
                    },
                )
            }
            dao.archivePassedExams(t)
        }
        val missedYesterday = missed.count { it.day == t - 1 }
        val streak = missedStreak(t)
        val examSoon = dao.activeSubjects().any { e -> e.examDay != null && e.examDay in (t + 1)..(t + EASE_DAYS) }
        // Two or more missed days in a row: lighten the next few days instead of piling everything back on.
        // Not when an exam is close: those days need every session.
        val ease = s.easeBackIn && streak >= 2 && s.easeUntilDay < t && !examSoon
        settings.update {
            it.copy(
                lastOpenedDay = t,
                missedNoticeDay = if (missedYesterday > 0 && !ease) t else it.missedNoticeDay,
                missedCount = if (missedYesterday > 0) missedYesterday else it.missedCount,
                easeUntilDay = if (ease) t + EASE_DAYS - 1 else it.easeUntilDay,
                easeNoticeDay = if (ease) t else it.easeNoticeDay,
                easeMissedDays = if (ease) streak else it.easeMissedDays,
                focusSprint = false,
                // A focus session left open from an earlier day is closed.
                focusSessionId = -1, focusEndAt = 0, focusRemaining = 0, focusCheckIn = false,
            )
        }
        replanLocked("new day", includeToday = true)
        warmed = true
        true
    }

    /**
     * Days in a row, up to yesterday, on which every planned session was missed.
     * Days with nothing planned (rest days) are skipped: they neither break nor extend the run.
     */
    private suspend fun missedStreak(t: Int): Int {
        val recent = dao.sessions(t - LOOKBACK_DAYS, t - 1).groupBy { it.day }
        var streak = 0
        for (d in t - 1 downTo t - LOOKBACK_DAYS) {
            val day = recent[d] ?: continue
            if (day.all { it.status == SessionStatus.MISSED.name }) streak++ else break
        }
        return streak
    }

    /** Leaves catch-up mode early and goes back to the full plan. */
    suspend fun endCatchUp(): String? {
        settings.update { it.copy(easeUntilDay = -1, easeNoticeDay = -1) }
        return replan("catch-up ended", includeToday = true)
    }

    suspend fun dismissCatchUpNotice() {
        settings.update { it.copy(easeNoticeDay = -1) }
    }

    // ---------------------------------------------------------------------------------------------
    // Check-ins

    suspend fun checkIn(sessionId: Long, outcome: Outcome): String? = mutex.withLock {
        val session = dao.session(sessionId) ?: return@withLock null
        val subject = dao.subject(session.subjectId) ?: return@withLock null
        db.withTransaction {
            dao.updateSession(session.copy(status = outcome.name))
            dao.insertLog(
                LogEntity(
                    sessionId = session.id,
                    subjectId = subject.id,
                    day = session.day,
                    outcome = outcome.name,
                    minutes = if (outcome == Outcome.UNFINISHED) 0 else session.minutes,
                    weaknessBefore = subject.weakness,
                    shakyDayBefore = subject.shakyDay,
                    createdAt = System.currentTimeMillis(),
                ),
            )
            dao.updateSubject(
                subject.copy(
                    weakness = Planner.applyCheckIn(subject.weakness, outcome),
                    shakyDay = if (outcome == Outcome.SHAKY) session.day else subject.shakyDay,
                ),
            )
        }
        replanLocked("check-in", includeToday = false)
    }

    suspend fun undoCheckIn(sessionId: Long): String? = mutex.withLock {
        val session = dao.session(sessionId) ?: return@withLock null
        if (session.status == SessionStatus.PLANNED.name) return@withLock null
        val log = dao.latestLogFor(sessionId)
        db.withTransaction {
            dao.updateSession(session.copy(status = SessionStatus.PLANNED.name))
            if (log != null) {
                dao.voidLog(log.id)
                dao.subject(session.subjectId)?.let {
                    dao.updateSubject(it.copy(weakness = log.weaknessBefore, shakyDay = log.shakyDayBefore))
                }
            }
        }
        replanLocked("undo", includeToday = false)
    }

    // ---------------------------------------------------------------------------------------------
    // Subjects

    suspend fun addSubject(name: String, priority: Priority, examDay: Int?, weakness: Double): String? {
        val t = today()
        dao.insertSubject(
            SubjectEntity(
                name = name.trim(),
                priority = priority.name,
                weakness = weakness.coerceIn(1.0, 5.0),
                examDay = examDay,
                addedDay = t,
                createdAt = System.currentTimeMillis(),
            ),
        )
        return replan("subject added", includeToday = true)
    }

    suspend fun updateSubject(subject: SubjectEntity): String? {
        dao.updateSubject(subject.copy(name = subject.name.trim(), weakness = subject.weakness.coerceIn(1.0, 5.0)))
        return replan("subject edited", includeToday = true)
    }

    suspend fun cyclePriority(id: Long): SubjectEntity? {
        val s = dao.subject(id) ?: return null
        val next = when (s.priorityEnum()) {
            Priority.HIGH -> Priority.MEDIUM
            Priority.MEDIUM -> Priority.LOW
            Priority.LOW -> Priority.HIGH
        }
        val updated = s.copy(priority = next.name)
        dao.updateSubject(updated)
        replan("priority", includeToday = true)
        return updated
    }

    suspend fun setArchived(id: Long, archived: Boolean): String? {
        val s = dao.subject(id) ?: return null
        dao.updateSubject(s.copy(archived = archived))
        return replan(if (archived) "archived" else "restored", includeToday = true)
    }

    suspend fun deleteSubject(id: Long): String? {
        val s = settings.current()
        val focused = if (s.focusSessionId >= 0) dao.session(s.focusSessionId) else null
        if (focused?.subjectId == id) clearFocus()
        dao.deleteSubject(id)
        return replan("subject deleted", includeToday = true)
    }

    // ---------------------------------------------------------------------------------------------
    // Rules

    suspend fun updateRules(transform: (Settings) -> Settings): String? {
        settings.update(transform)
        return replan("rules", includeToday = true)
    }

    /** Global daily maximum. Clears today's one-off override so the new maximum applies today too. */
    suspend fun setMaxPerDay(n: Int): String? {
        dao.deleteOverride(today())
        return updateRules { it.copy(maxPerDay = n.coerceIn(1, 3)) }
    }

    /** One-off number of sessions for today only ("Heavy lecture day?"). */
    suspend fun setTodayCap(n: Int): String? {
        dao.upsertOverride(OverrideEntity(today(), n.coerceIn(0, 3)))
        return replan("today cap", includeToday = true)
    }

    suspend fun completeOnboarding(): String? {
        settings.update { it.copy(onboarded = true, lastOpenedDay = today()) }
        warmed = true
        return replan("first plan", includeToday = true)
    }

    suspend fun clearFocus() {
        settings.update { it.copy(focusSessionId = -1, focusEndAt = 0, focusRemaining = 0, focusCheckIn = false, focusSprint = false) }
    }

    suspend fun dismissMissed() {
        settings.update { it.copy(missedNoticeDay = -1, missedCount = 0) }
    }

    /** The design's five sample subjects, with exam dates counted from today. */
    suspend fun addSampleSubjects() {
        val t = today()
        val now = System.currentTimeMillis()
        val samples = listOf(
            Triple("Thermodynamics", Priority.HIGH, 6) to 3.5,
            Triple("Signals & Systems", Priority.HIGH, 9) to 3.0,
            Triple("Fluid Mechanics", Priority.MEDIUM, 14) to 3.0,
            Triple("Linear Algebra", Priority.MEDIUM, 19) to 3.0,
            Triple("Engineering Ethics", Priority.LOW, 24) to 2.5,
        )
        dao.insertSubjects(
            samples.mapIndexed { i, (s, w) ->
                SubjectEntity(
                    name = s.first,
                    priority = s.second.name,
                    weakness = w,
                    examDay = t + s.third,
                    addedDay = t,
                    createdAt = now + i,
                )
            },
        )
    }

    suspend fun todaysPlannedNames(): List<String> {
        val t = today()
        val names = dao.allSubjects().associate { it.id to it.name }
        return dao.sessions(t, t).filter { it.status == SessionStatus.PLANNED.name }.mapNotNull { names[it.subjectId] }
    }

    // ---------------------------------------------------------------------------------------------
    // Backup

    suspend fun exportJson(): String = mutex.withLock {
        Backup.encode(
            settings = settings.current(),
            subjects = dao.allSubjects(),
            sessions = dao.allSessions(),
            logs = dao.allLogs(),
            overrides = dao.allOverrides(),
        )
    }

    /** Replaces everything with the backup. Throws [IllegalArgumentException] if the file is not a Tempo backup. */
    suspend fun importJson(text: String): String? {
        val backup = Backup.decode(text)
        mutex.withLock {
            db.withTransaction {
                dao.clearSubjects() // cascades to sessions and the log
                dao.clearOverrides()
                dao.clearRuns()
                dao.insertSubjects(backup.subjects)
                dao.insertSessions(backup.sessions)
                dao.insertLogs(backup.logs)
                dao.insertOverrides(backup.overrides)
            }
            settings.update {
                backup.settings.copy(
                    onboarded = true,
                    lastOpenedDay = -1, // run a day rollover against the restored plan
                    focusSessionId = -1, focusEndAt = 0, focusRemaining = 0, focusCheckIn = false, focusSprint = false,
                    theme = it.theme,
                )
            }
            warmed = false
        }
        openDay()
        return null
    }
}
