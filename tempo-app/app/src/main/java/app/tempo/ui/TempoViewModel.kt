package app.tempo.ui

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tempo.AppContainer
import app.tempo.data.SessionEntity
import app.tempo.data.SessionStatus
import app.tempo.data.Settings
import app.tempo.data.SubjectEntity
import app.tempo.data.ThemeMode
import app.tempo.planner.Days
import app.tempo.planner.Energy
import app.tempo.planner.Outcome
import app.tempo.planner.Peak
import app.tempo.planner.Priority
import app.tempo.planner.Role
import app.tempo.planner.Warning
import app.tempo.planner.Why
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

enum class Tab(val label: String) { TODAY("Today"), WEEK("Week"), FOCUS("Focus"), SUBJECTS("Subjects"), RULES("Rules") }

data class SessionUi(
    val id: Long,
    val subjectId: Long,
    val day: Int,
    val name: String,
    val priority: Priority,
    val role: Role,
    val why: Why,
    val whyValue: Int,
    val minutes: Int,
    val examIn: Int?,
    val status: SessionStatus,
    /** Suggested start, minutes after midnight, when the student has set a best focus time. */
    val startMinute: Int? = null,
) {
    val done: Boolean get() = status != SessionStatus.PLANNED
}

data class DayUi(
    val day: Int,
    val short: String,
    val number: String,
    val full: String,
    val sessions: List<SessionUi>,
)

data class SubjectUi(
    val entity: SubjectEntity,
    val priority: Priority,
    val examIn: Int?,
    val daysSince: Int?,
)

data class FocusUi(
    val session: SessionUi,
    /** True if the student opened this session; false if it is just the next suggestion. */
    val chosen: Boolean,
    val endAt: Long,
    val remaining: Int,
    val checkIn: Boolean,
    /** A 5-minute "just start" sprint rather than the full session. */
    val sprint: Boolean = false,
    /** A tiny first action for this session. */
    val step: String = "",
) {
    val running: Boolean get() = endAt > 0
}

data class ToastMsg(val id: Long, val text: String)

data class UiState(
    val loaded: Boolean = false,
    val settings: Settings = Settings(),
    val today: Int = 0,
    val week: List<DayUi> = emptyList(),
    val subjects: List<SubjectUi> = emptyList(),
    val archived: List<SubjectUi> = emptyList(),
    val warnings: List<String> = emptyList(),
    val missedYesterday: Int = 0,
    val todayCap: Int = 3,
    val focus: FocusUi? = null,
    /** Catch-up mode is on today; [easeUntil] is its last day, e.g. "Sun". */
    val easing: Boolean = false,
    val easeUntil: String = "",
    /** Missed days to mention in the welcome-back notice, or 0 for no notice. */
    val easeNotice: Int = 0,
    /** Usual sessions per weekday, Monday first, after the daily maximum and Lighter Sunday. */
    val weekPattern: List<Int> = List(7) { 3 },
)

// Formatters are built per use so a language change while the app runs is picked up.
private fun shortFmt() = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())
private fun fullFmt() = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())

@OptIn(ExperimentalCoroutinesApi::class)
class TempoViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = container.repository
    private val store = container.settings
    private val alarms = container.alarms

    private val todayFlow = MutableStateFlow(repo.today())
    private val _toast = MutableStateFlow<ToastMsg?>(null)
    val toast: StateFlow<ToastMsg?> = _toast.asStateFlow()
    private val _tab = MutableStateFlow(Tab.TODAY)
    val tab: StateFlow<Tab> = _tab.asStateFlow()

    private val sessionsFlow = todayFlow.flatMapLatest { t -> repo.sessions(t, t + 6) }
    private val overrideFlow = todayFlow.flatMapLatest { t -> repo.overrideFor(t) }

    /** Which starter step is showing: (session id, times "Another" was tapped). Not saved: it is only a suggestion. */
    private val stepShuffle = MutableStateFlow(-1L to 0)

    val state: StateFlow<UiState> = combine(
        combine(store.flow, overrideFlow, stepShuffle, ::Triple),
        repo.subjects,
        sessionsFlow,
        repo.lastStudied,
        repo.warnings,
    ) { (settings, override, shuffle), subjects, sessions, lastStudied, warnings ->
        build(settings, override?.slots, shuffle, subjects, sessions, lastStudied.associate { it.subjectId to it.day }, warnings)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    private fun build(
        settings: Settings,
        overrideSlots: Int?,
        shuffle: Pair<Long, Int>,
        subjects: List<SubjectEntity>,
        sessions: List<SessionEntity>,
        lastStudied: Map<Long, Int>,
        warnings: List<Warning>,
    ): UiState {
        val t = todayFlow.value
        val rules = settings.toRules()
        val byId = subjects.associateBy { it.id }
        fun ui(e: SessionEntity, startMinute: Int?): SessionUi? {
            val s = byId[e.subjectId] ?: return null
            return SessionUi(
                id = e.id, subjectId = s.id, day = e.day, name = s.name, priority = s.priorityEnum(),
                role = runCatching { Role.valueOf(e.role) }.getOrDefault(Role.STEADY),
                why = runCatching { Why.valueOf(e.why) }.getOrDefault(Why.KEEP_WARM),
                whyValue = e.whyValue, minutes = e.minutes,
                examIn = s.examDay?.let { it - e.day },
                status = runCatching { SessionStatus.valueOf(e.status) }.getOrDefault(SessionStatus.PLANNED),
                startMinute = startMinute,
            )
        }
        val week = (t until t + 7).map { d ->
            val date = LocalDate.ofEpochDay(d.toLong())
            val daySessions = sessions.filter { it.day == d && byId.containsKey(it.subjectId) }
            // Suggested times only make sense once the student has told Tempo when they study best.
            val times = if (settings.peak != Peak.NONE) {
                Energy.startTimes(Energy.startMinute(d, rules), daySessions.map { it.minutes })
            } else {
                null
            }
            DayUi(
                day = d,
                short = date.format(shortFmt()),
                number = date.dayOfMonth.toString(),
                full = date.format(fullFmt()),
                sessions = daySessions.mapIndexedNotNull { i, e -> ui(e, times?.get(i)) },
            )
        }
        val subjectUis = subjects.map {
            SubjectUi(it, it.priorityEnum(), it.examDay?.let { e -> e - t }, lastStudied[it.id]?.let { d -> t - d })
        }
        val todaySessions = week.first().sessions
        val chosen = todaySessions.firstOrNull { it.id == settings.focusSessionId }
        fun stepFor(s: SessionUi) =
            StarterSteps.pick(s.why, s.id, if (shuffle.first == s.id) shuffle.second else 0, settings.customSteps)
        val focus = if (chosen != null) {
            val remaining = if (settings.focusEndAt > 0) {
                max(0, ceil((settings.focusEndAt - System.currentTimeMillis()) / 1000.0).toInt())
            } else {
                settings.focusRemaining
            }
            FocusUi(chosen, true, settings.focusEndAt, remaining, settings.focusCheckIn, settings.focusSprint, stepFor(chosen))
        } else {
            todaySessions.firstOrNull { !it.done }?.let { FocusUi(it, false, 0, it.minutes * 60, false, step = stepFor(it)) }
        }
        val monday = t - Days.dayOfWeek(t)
        val easing = settings.easeUntilDay >= t
        return UiState(
            loaded = true,
            settings = settings,
            today = t,
            week = week,
            subjects = subjectUis.filter { !it.entity.archived },
            archived = subjectUis.filter { it.entity.archived },
            warnings = warnings.mapNotNull { describe(it, byId) },
            missedYesterday = if (settings.missedNoticeDay == t) settings.missedCount else 0,
            todayCap = overrideSlots ?: Days.capacity(t, rules),
            focus = focus,
            easing = easing,
            easeUntil = if (easing) LocalDate.ofEpochDay(settings.easeUntilDay.toLong()).format(shortFmt()) else "",
            easeNotice = if (settings.easeNoticeDay == t) settings.easeMissedDays else 0,
            weekPattern = (0..6).map { Days.usualCapacity(monday + it, rules) },
        )
    }

    private fun describe(w: Warning, byId: Map<Long, SubjectEntity>): String? = when (w) {
        Warning.NoCapacity -> "No sessions are available in the next 7 days. Raise the daily maximum to get a plan."
        is Warning.TooManySubjects -> {
            val every = ceil(7.0 * w.subjects / max(1, w.slots)).toInt()
            "${w.subjects} subjects but only ${w.slots} sessions this week, so each subject comes round about every $every days. Add a session per day to tighten that."
        }
        is Warning.SafetyNetRelaxed ->
            "Your safety net asks for every ${w.requestedDays} days, but the week is too full. Medium and low-priority subjects will come round about every ${w.achievableDays} days."
        is Warning.MinimumMissed -> {
            val names = w.subjectIds.mapNotNull { byId[it]?.name }
            if (names.isEmpty()) null else "${names.joinToString()} couldn't fit before the exam. Add sessions on the days before it."
        }
    }

    // ---------------------------------------------------------------------------------------------

    fun selectTab(tab: Tab) {
        _tab.value = tab
    }

    fun showToast(text: String) {
        _toast.value = ToastMsg(System.nanoTime(), text)
    }

    fun clearToast(id: Long) {
        if (_toast.value?.id == id) _toast.value = null
    }

    private fun launchWithSummary(fallback: String? = null, block: suspend () -> String?) {
        viewModelScope.launch {
            val summary = block()
            val text = listOfNotNull(fallback, summary?.let { "Plan updated: $it." }).joinToString(" ")
            if (text.isNotEmpty()) showToast(text)
        }
    }

    /** Called on every resume: catch a new day and refresh. */
    fun onResume() {
        todayFlow.value = repo.today()
        viewModelScope.launch {
            if (repo.openDay()) todayFlow.value = repo.today()
        }
    }

    // Onboarding --------------------------------------------------------------------------------

    fun loadSampleSubjects() = viewModelScope.launch { repo.addSampleSubjects() }

    fun completeOnboarding(maxPerDay: Int, sessionMinutes: Int, peak: Peak, weekdayStart: Int) = viewModelScope.launch {
        store.update { it.copy(maxPerDay = maxPerDay, sessionMinutes = sessionMinutes, peak = peak, weekdayStartMinute = weekdayStart) }
        repo.completeOnboarding()
        _tab.value = Tab.TODAY
        showToast("Your first week is ready.")
    }

    // Today -------------------------------------------------------------------------------------

    fun cycleMaxPerDay() {
        val next = when (state.value.settings.maxPerDay) { 3 -> 2; 2 -> 1; else -> 3 }
        launchWithSummary("Capped at $next ${if (next == 1) "session" else "sessions"}/day.") { repo.setMaxPerDay(next) }
    }

    fun setTodayCap(n: Int) =
        launchWithSummary("Today set to $n ${if (n == 1) "session" else "sessions"}.") { repo.setTodayCap(n) }

    fun dismissMissed() = viewModelScope.launch { repo.dismissMissed() }

    fun dismissCatchUp() = viewModelScope.launch { repo.dismissCatchUpNotice() }

    fun endCatchUp() = launchWithSummary("Back to your full plan.") { repo.endCatchUp() }

    fun undo(sessionId: Long) = launchWithSummary { repo.undoCheckIn(sessionId) }

    // Focus -------------------------------------------------------------------------------------

    fun startFocus(session: SessionUi) = viewModelScope.launch {
        val current = state.value.focus
        if (current?.chosen == true && current.session.id == session.id) {
            _tab.value = Tab.FOCUS
            return@launch
        }
        alarms.cancelFocusEnd()
        store.update {
            it.copy(focusSessionId = session.id, focusEndAt = 0, focusRemaining = session.minutes * 60, focusCheckIn = false, focusSprint = false)
        }
        _tab.value = Tab.FOCUS
    }

    fun toggleTimer() = viewModelScope.launch {
        val f = state.value.focus ?: return@launch
        val now = System.currentTimeMillis()
        if (f.running) {
            alarms.cancelFocusEnd()
            store.update { it.copy(focusEndAt = 0, focusRemaining = f.remaining) }
        } else {
            val endAt = now + f.remaining * 1000L
            store.update { it.copy(focusSessionId = f.session.id, focusEndAt = endAt, focusRemaining = f.remaining, focusCheckIn = false) }
            alarms.scheduleFocusEnd(endAt, f.session.name, f.sprint)
        }
    }

    fun addFiveMinutes() = viewModelScope.launch {
        val f = state.value.focus ?: return@launch
        if (f.running) {
            val endAt = f.endAt + 5 * 60_000L
            store.update { it.copy(focusEndAt = endAt) }
            alarms.scheduleFocusEnd(endAt, f.session.name, f.sprint)
        } else {
            store.update { it.copy(focusSessionId = f.session.id, focusRemaining = f.remaining + 300) }
        }
    }

    /** "Finish & check in", or the timer reaching zero. In a sprint this shows "Keep going?" instead of the check-in. */
    fun finishFocus() = viewModelScope.launch {
        val f = state.value.focus ?: return@launch
        alarms.cancelFocusEnd()
        // Keep the time left, so "Back to the timer" carries on where it stopped.
        val left = if (f.running) max(0, ceil((f.endAt - System.currentTimeMillis()) / 1000.0).toInt()) else f.remaining
        store.update { it.copy(focusSessionId = f.session.id, focusEndAt = 0, focusRemaining = left, focusCheckIn = true) }
    }

    /** "Just 5 minutes": a short sprint to get going. Afterwards the student chooses to continue or stop. */
    fun startSprint() = viewModelScope.launch {
        val f = state.value.focus ?: return@launch
        val endAt = System.currentTimeMillis() + SPRINT_SECONDS * 1000L
        store.update {
            it.copy(focusSessionId = f.session.id, focusEndAt = endAt, focusRemaining = SPRINT_SECONDS, focusCheckIn = false, focusSprint = true)
        }
        alarms.scheduleFocusEnd(endAt, f.session.name, sprint = true)
    }

    /** After a sprint: run the rest of the session. */
    fun keepGoing() = viewModelScope.launch {
        val f = state.value.focus ?: return@launch
        val rest = max(5 * 60, f.session.minutes * 60 - SPRINT_SECONDS)
        val endAt = System.currentTimeMillis() + rest * 1000L
        store.update { it.copy(focusEndAt = endAt, focusRemaining = rest, focusCheckIn = false, focusSprint = false) }
        alarms.scheduleFocusEnd(endAt, f.session.name)
    }

    /** After a sprint: stop here. It counts as a start, not a failure; the subject stays in the plan. */
    fun stopAfterSprint() = viewModelScope.launch {
        val f = state.value.focus ?: return@launch
        alarms.cancelFocusEnd()
        repo.clearFocus()
        val summary = repo.checkIn(f.session.id, Outcome.UNFINISHED)
        showToast(
            listOfNotNull("Good start on ${f.session.name}. It stays in your plan.", summary?.let { "Plan updated: $it." })
                .joinToString(" "),
        )
        _tab.value = Tab.TODAY
    }

    /** After a sprint that went well: skip straight to the normal check-in. */
    fun checkInAfterSprint() = viewModelScope.launch {
        store.update { it.copy(focusSprint = false, focusCheckIn = true) }
    }

    /** "Another": show a different starter step for this session. */
    fun shuffleStep() {
        val f = state.value.focus ?: return
        val (id, n) = stepShuffle.value
        stepShuffle.value = f.session.id to if (id == f.session.id) n + 1 else 1
    }

    fun checkIn(outcome: Outcome) = viewModelScope.launch {
        val f = state.value.focus ?: return@launch
        alarms.cancelFocusEnd()
        repo.clearFocus()
        val summary = repo.checkIn(f.session.id, outcome)
        val name = f.session.name
        val base = when (outcome) {
            Outcome.SOLID -> "$name marked Solid. Spaced out cleanly."
            Outcome.SHAKY -> "$name boosted: it returns within 48 hours."
            else -> "No penalty. $name stays in the plan."
        }
        showToast(listOfNotNull(base, summary?.let { "Plan updated: $it." }).joinToString(" "))
        _tab.value = Tab.TODAY
    }

    fun cancelCheckIn() = viewModelScope.launch {
        store.update { it.copy(focusCheckIn = false) }
    }

    // Week & rules ------------------------------------------------------------------------------

    fun setBalance(value: Int) = launchWithSummary { repo.updateRules { it.copy(balance = value.coerceIn(0, 100)) } }
    fun setMaxPerDay(n: Int) = launchWithSummary { repo.setMaxPerDay(n) }
    fun setSessionMinutes(m: Int) = launchWithSummary { repo.updateRules { it.copy(sessionMinutes = m) } }
    fun setSafetyNet(days: Int) = launchWithSummary { repo.updateRules { it.copy(safetyNetDays = days.coerceIn(2, 7)) } }
    fun setLighterSunday(on: Boolean) = launchWithSummary { repo.updateRules { it.copy(lighterSunday = on) } }

    /** Weekly pattern: tapping a day steps it down (3 → 2 → 1 → 0), then back up to the daily maximum. */
    fun cycleWeekday(dow: Int) {
        val s = state.value.settings
        val shown = state.value.weekPattern.getOrElse(dow) { 0 }
        val next = if (shown == 0) s.maxPerDay else shown - 1
        val caps = s.weekdayCaps.toMutableList().also { it[dow] = next }
        val name = listOf("Mondays", "Tuesdays", "Wednesdays", "Thursdays", "Fridays", "Saturdays", "Sundays")[dow]
        launchWithSummary(if (next == 0) "$name are now a rest day." else "$name: up to $next.") {
            repo.updateRules { it.copy(weekdayCaps = caps) }
        }
    }

    fun setPeak(peak: Peak) = launchWithSummary { repo.updateRules { it.copy(peak = peak) } }

    fun setStudyStart(weekend: Boolean, minute: Int) = launchWithSummary {
        repo.updateRules { if (weekend) it.copy(weekendStartMinute = minute) else it.copy(weekdayStartMinute = minute) }
    }

    fun setEaseBackIn(on: Boolean) = launchWithSummary {
        repo.updateRules { it.copy(easeBackIn = on, easeUntilDay = if (on) it.easeUntilDay else -1, easeNoticeDay = if (on) it.easeNoticeDay else -1) }
    }

    fun addCustomStep(text: String) = viewModelScope.launch {
        val step = StarterSteps.clean(text)
        if (step.isEmpty()) return@launch
        store.update {
            if (it.customSteps.size >= StarterSteps.MAX_CUSTOM || step in it.customSteps) it
            else it.copy(customSteps = it.customSteps + step)
        }
    }

    fun removeCustomStep(step: String) = viewModelScope.launch {
        store.update { it.copy(customSteps = it.customSteps - step) }
    }
    fun setTheme(mode: ThemeMode) = viewModelScope.launch { store.update { it.copy(theme = mode) } }

    fun setReminder(on: Boolean, minute: Int) = viewModelScope.launch {
        store.update { it.copy(reminderOn = on, reminderMinute = minute) }
        alarms.scheduleReminder(on, minute)
        if (on) showToast("Daily reminder set for %02d:%02d.".format(minute / 60, minute % 60))
    }

    // Subjects ----------------------------------------------------------------------------------

    fun addSubject(name: String, priority: Priority, examDay: Int?, weakness: Double, toast: Boolean = true) {
        launchWithSummary(if (toast) "Added $name. Weekly timetable updated." else null) {
            repo.addSubject(name, priority, examDay, weakness)
        }
    }

    fun saveSubject(entity: SubjectEntity) = launchWithSummary("Saved ${entity.name}.") { repo.updateSubject(entity) }

    fun cyclePriority(id: Long) = viewModelScope.launch {
        val s = repo.cyclePriority(id) ?: return@launch
        val label = when (s.priorityEnum()) { Priority.HIGH -> "high"; Priority.MEDIUM -> "medium"; Priority.LOW -> "low" }
        showToast("${s.name} set to $label priority.")
    }

    fun setArchived(id: Long, archived: Boolean) =
        launchWithSummary(if (archived) "Moved to finished exams." else "Back in the plan.") { repo.setArchived(id, archived) }

    fun deleteSubject(id: Long, name: String) = launchWithSummary("Deleted $name.") { repo.deleteSubject(id) }

    // Backup ------------------------------------------------------------------------------------

    fun exportTo(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        val ok = runCatching {
            val json = repo.exportJson()
            withContext(Dispatchers.IO) {
                resolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
            }
        }.isSuccess
        showToast(if (ok) "Backup saved." else "Couldn't save the backup.")
    }

    fun importFrom(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        val result = runCatching {
            val text = withContext(Dispatchers.IO) {
                resolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
            }
            repo.importJson(text)
        }
        todayFlow.value = repo.today()
        showToast(result.fold({ "Backup restored." }, { it.message ?: "Couldn't read that file." }))
    }
}

private const val SPRINT_SECONDS = 5 * 60

/** "17:50" for minutes after midnight. */
fun clockText(minute: Int): String = "%02d:%02d".format((minute / 60) % 24, minute % 60)

/** The one-line reason shown on a session card. */
fun reasonText(s: SessionUi): String = when (s.why) {
    Why.EXAM_TOMORROW -> "Exam tomorrow. Final review."
    Why.SHAKY_RETURN -> "Back within 48 hours after a shaky check-in."
    Why.OVERDUE -> "Untouched for ${s.whyValue}d. Rotated in so it doesn't fall behind."
    Why.NEVER_STUDIED -> "Not revised yet. Rotated in so it doesn't fall behind."
    Why.EXAM_SOON -> if (s.priority == Priority.HIGH) "Exam in ${s.whyValue}d · highest weight." else "Exam in ${s.whyValue}d."
    Why.HIGH_WEIGHT -> "High priority, no exam date set."
    Why.KEEP_WARM -> "Maintains recall without crowding urgent exams."
    Why.EXTRA -> "Spare slot: extra time where it helps most."
}

fun roleText(role: Role): String = when (role) {
    Role.EXAM_EVE -> "Exam eve"
    Role.MUST_REVISE -> "Must revise"
    Role.STEADY -> "Steady pace"
    Role.BALANCE -> "Balance slot"
}

fun statusText(status: SessionStatus): String = when (status) {
    SessionStatus.SOLID -> "Completed (Solid)"
    SessionStatus.SHAKY -> "Completed (Shaky)"
    SessionStatus.UNFINISHED -> "Couldn't finish"
    SessionStatus.MISSED -> "Missed"
    SessionStatus.PLANNED -> ""
}
