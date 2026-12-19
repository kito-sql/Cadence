package app.tempo.planner

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Calendar helpers on epoch days. */
object Days {
    /** 0 = Monday … 6 = Sunday. Epoch day 0 (1970-01-01) was a Thursday. */
    fun dayOfWeek(epochDay: Int): Int = (epochDay + 3).mod(7)

    const val SATURDAY = 5
    const val SUNDAY = 6

    fun isWeekend(epochDay: Int): Boolean = dayOfWeek(epochDay) >= SATURDAY

    /**
     * Slots the student's own rules allow on [day], ignoring one-off overrides and catch-up mode:
     * the daily maximum, the weekly pattern and Lighter Sunday.
     */
    fun usualCapacity(day: Int, rules: Rules): Int {
        val dow = dayOfWeek(day)
        var cap = min(rules.maxPerDay.coerceIn(0, 3), rules.weekdayCaps.getOrElse(dow) { 3 }.coerceIn(0, 3))
        if (rules.lighterSunday && dow == SUNDAY) cap = min(1, cap)
        return cap
    }

    /**
     * Slots available on [day]. A one-off override wins. Otherwise the usual capacity, less one
     * during catch-up mode (a day of one session stays at one).
     */
    fun capacity(day: Int, rules: Rules, overrides: Map<Int, Int> = emptyMap()): Int {
        overrides[day]?.let { return it.coerceIn(0, 3) }
        val cap = usualCapacity(day, rules)
        val easing = rules.easeUntilDay?.let { day <= it } ?: false
        return if (easing && cap >= 2) cap - 1 else cap
    }
}

/**
 * Orders a day's sessions around the student's best focus time.
 *
 * Sessions have no fixed clock times; Tempo assumes they run one after another from the usual start
 * time with a short break between. The hardest session goes to the position closest to the peak
 * window, the next hardest to the next closest, and so on. With no peak set, the hardest goes first.
 */
object Energy {
    const val BREAK_MINUTES = 10

    fun startMinute(day: Int, rules: Rules): Int =
        if (Days.isWeekend(day)) rules.weekendStartMinute else rules.weekdayStartMinute

    /** Minutes between a session starting at [minute] and the peak window; 0 inside it. */
    fun distanceToPeak(minute: Int, peak: Peak): Int = when {
        peak == Peak.NONE -> 0
        minute < peak.fromMinute -> peak.fromMinute - minute
        minute >= peak.toMinute -> minute - peak.toMinute + 1
        else -> 0
    }

    /** Suggested start times for sessions of the given lengths, run back to back from [from]. */
    fun startTimes(from: Int, minutes: List<Int>): List<Int> {
        var t = from
        return minutes.map { m -> t.also { t += m + BREAK_MINUTES } }
    }

    /**
     * Returns [hardestFirst] rearranged so harder sessions sit closer to the peak.
     * [offset] is the number of sessions already fixed earlier in the day, each assumed to be [slotMinutes] long.
     */
    fun <T> arrange(hardestFirst: List<T>, day: Int, rules: Rules, offset: Int, slotMinutes: Int): List<T> {
        if (rules.peak == Peak.NONE || hardestFirst.size < 2) return hardestFirst
        val first = startMinute(day, rules) + offset * (slotMinutes + BREAK_MINUTES)
        val times = hardestFirst.indices.map { first + it * (slotMinutes + BREAK_MINUTES) }
        // Positions nearest the peak first; ties keep the earlier position (hardest first).
        val bestPositions = times.indices.sortedWith(compareBy({ distanceToPeak(times[it], rules.peak) }, { it }))
        val result = MutableList<T?>(hardestFirst.size) { null }
        hardestFirst.forEachIndexed { rank, item -> result[bestPositions[rank]] = item }
        return result.map { it!! }
    }
}

/**
 * Builds a rolling 7-day revision plan.
 *
 * Steps (see the Product & Technical Plan, section 4):
 * 1. Score each subject: importance × weakness × exam urgency.
 * 2. Guarantee every subject one session, and medium/low subjects enough sessions to meet the safety net.
 * 3. Share the remaining slots by score (D'Hondt), shaped by the priority-compromise slider, with a cap per subject.
 * 4. Reserve the day before each exam for that subject.
 * 5. Place day by day: one session per subject per day, never on or after its exam.
 *    Overdue subjects go first, then Shaky returns, then the subjects with the least room left.
 * 6. Repair: a subject that could not be placed takes a slot from a subject with two or more.
 * 7. Fill any free slot with the subject that benefits most.
 *
 * The function is deterministic: the same inputs always give the same plan.
 */
object Planner {
    const val ALGORITHM_VERSION = 2
    const val WINDOW_DAYS = 7

    /** No active subject should ever go this many days without a session when capacity allows. */
    const val HARD_GAP_DAYS = 7

    /** A Shaky subject comes back within this many days. */
    const val SHAKY_RETURN_DAYS = 2

    private const val NEVER = -1_000_000

    fun urgency(daysToExam: Int?): Int = when {
        daysToExam == null -> 1
        daysToExam <= 7 -> 5
        daysToExam <= 14 -> 4
        daysToExam <= 30 -> 3
        daysToExam <= 60 -> 2
        else -> 1
    }

    fun score(subject: Subject, fromDay: Int): Double =
        subject.priority.importance *
            subject.weakness.coerceIn(1.0, 5.0) *
            urgency(subject.examDay?.let { it - fromDay })

    /** New weakness after a check-in: Solid −0.5, Shaky +0.5, otherwise unchanged; kept within 1–5. */
    fun applyCheckIn(weakness: Double, outcome: Outcome): Double = when (outcome) {
        Outcome.SOLID -> weakness - 0.5
        Outcome.SHAKY -> weakness + 0.5
        Outcome.UNFINISHED, Outcome.MISSED -> weakness
    }.coerceIn(1.0, 5.0)

    /** Balance slots are shorter (70% of the default, rounded to 5 minutes, at least 20). */
    fun minutesFor(role: Role, rules: Rules): Int =
        if (role == Role.BALANCE) max(20, (rules.sessionMinutes * 0.7 / 5.0).roundToInt() * 5) else rules.sessionMinutes

    /** Builds the window of free slots starting at [startDay], applying overrides and Lighter Sunday. */
    fun window(
        startDay: Int,
        rules: Rules,
        overrides: Map<Int, Int> = emptyMap(),
        days: Int = WINDOW_DAYS,
    ): List<DaySlots> = (startDay until startDay + days).map { DaySlots(it, Days.capacity(it, rules, overrides)) }

    private class Slot(val subjectId: Long, val role: Role, val why: Why, val value: Int)

    fun plan(subjects: List<Subject>, window: List<DaySlots>, rules: Rules): PlanResult {
        if (window.isEmpty()) return PlanResult(emptyList(), emptyMap(), listOf(Warning.NoCapacity))
        val start = window.first().day
        val n = window.size
        val totalSlots = window.sumOf { max(0, it.slots) }
        if (totalSlots == 0) return PlanResult(emptyList(), emptyMap(), listOf(Warning.NoCapacity))

        fun eligible(s: Subject, i: Int): Boolean {
            val w = window[i]
            return w.slots > 0 && (s.examDay == null || w.day < s.examDay) && s.id !in w.taken
        }

        val active = subjects.filter { s -> window.indices.any { eligible(s, it) } }
        if (active.isEmpty()) return PlanResult(emptyList(), emptyMap(), emptyList())

        val eligibleDays = active.associate { s -> s.id to window.indices.filter { eligible(s, it) } }
        val score = active.associate { it.id to score(it, start) }
        val b = rules.balance.coerceIn(0, 100) / 100.0
        // Strict (b = 0) sharpens differences between subjects; protective (b = 1) flattens them.
        val weight = score.mapValues { (_, v) -> v.pow(1.5 - b) }
        val capFraction = 0.6 - 0.3 * b
        val cap = active.associate { s ->
            s.id to min(eligibleDays.getValue(s.id).size, max(1, ceil(capFraction * totalSlots).toInt()))
        }
        val warnings = mutableListOf<Warning>()

        // --- 2. Guaranteed sessions ------------------------------------------------------------
        val net = rules.safetyNetDays.coerceIn(2, HARD_GAP_DAYS)
        val wanted = ceil(n.toDouble() / net).toInt()
        fun protectedCount(s: Subject, each: Int) = min(cap.getValue(s.id), if (s.priority == Priority.HIGH) 1 else each)
        // The safety net may use at most half the week (or one session per subject, if that is more).
        val budget = max(active.size, totalSlots / 2)
        var each = wanted
        while (each > 1 && active.sumOf { protectedCount(it, each) } > budget) each--
        val hasProtected = active.any { it.priority != Priority.HIGH }
        if (active.size > totalSlots) {
            warnings += Warning.TooManySubjects(active.size, totalSlots)
        } else if (each < wanted && hasProtected) {
            warnings += Warning.SafetyNetRelaxed(net, ceil(n.toDouble() / each).toInt())
        }

        // Never-revised subjects go first for the guaranteed session, but are not treated as overdue when placing:
        // otherwise a new user's first day would be all low-priority subjects.
        val floorLast = active.associate { it.id to (it.lastStudiedDay ?: NEVER) }
        val last = active.associate { it.id to (it.lastStudiedDay ?: min(start - 1, it.addedDay ?: (start - 1))) }.toMutableMap()
        val neverStudied = active.filter { it.lastStudiedDay == null }.map { it.id }.toMutableSet()
        val alloc = active.associate { it.id to 0 }.toMutableMap()
        val floorOrder = active.sortedWith(
            compareBy<Subject>({ floorLast.getValue(it.id) }, { -score.getValue(it.id) }, { it.id }),
        )
        var free = totalSlots
        for (s in floorOrder) {
            if (free == 0) break
            alloc[s.id] = 1
            free--
        }
        for (s in floorOrder) {
            if (alloc.getValue(s.id) == 0 || s.priority == Priority.HIGH) continue
            val give = min(protectedCount(s, each) - alloc.getValue(s.id), free)
            if (give > 0) {
                alloc[s.id] = alloc.getValue(s.id) + give
                free -= give
            }
        }

        // --- 3. Share the rest by score (D'Hondt) -------------------------------------------------
        while (free > 0) {
            val open = active.filter { alloc.getValue(it.id) < cap.getValue(it.id) }
            if (open.isEmpty()) break
            val pick = open.maxWith(
                compareBy<Subject>(
                    { weight.getValue(it.id) / (alloc.getValue(it.id) + 1) },
                    { score.getValue(it.id) },
                    { -it.id },
                ),
            )
            alloc[pick.id] = alloc.getValue(pick.id) + 1
            free--
        }

        // --- 4–5. Placement -----------------------------------------------------------------------
        val grid = Array(n) { mutableListOf<Slot>() }
        val remaining = alloc.toMutableMap()
        fun has(i: Int, id: Long) = grid[i].any { it.subjectId == id }
        fun room(i: Int) = grid[i].size < window[i].slots
        fun daysToExam(s: Subject, i: Int) = s.examDay?.let { it - window[i].day }
        fun roleFor(s: Subject, i: Int): Role {
            val dte = daysToExam(s, i)
            return when {
                s.priority == Priority.HIGH || (dte != null && dte <= 7) -> Role.MUST_REVISE
                s.priority == Priority.LOW -> Role.BALANCE
                else -> Role.STEADY
            }
        }

        val byScore = active.sortedWith(compareBy<Subject>({ -score.getValue(it.id) }, { it.id }))
        for (s in byScore) {
            val exam = s.examDay ?: continue
            val i = window.indexOfFirst { it.day == exam - 1 }
            if (i >= 0 && i in eligibleDays.getValue(s.id) && remaining.getValue(s.id) > 0 && room(i)) {
                grid[i] += Slot(s.id, Role.EXAM_EVE, Why.EXAM_TOMORROW, 1)
                remaining[s.id] = remaining.getValue(s.id) - 1
            }
        }

        for (i in 0 until n) {
            val day = window[i].day
            grid[i].forEach { last[it.subjectId] = day }
            while (room(i)) {
                val candidates = active.filter { remaining.getValue(it.id) > 0 && eligible(it, i) && !has(i, it.id) }
                if (candidates.isEmpty()) break
                fun gap(s: Subject) = day - last.getValue(s.id)
                fun shakyDue(s: Subject): Boolean {
                    val shaky = s.shakyDay ?: return false
                    return last.getValue(s.id) <= shaky && (day - shaky) in 1..SHAKY_RETURN_DAYS
                }
                fun daysLeft(s: Subject) = eligibleDays.getValue(s.id).count { it >= i && !has(it, s.id) }
                val pick = candidates.maxWith(
                    compareBy<Subject>(
                        { if (gap(it) >= HARD_GAP_DAYS) 1 else 0 },
                        { if (shakyDue(it)) 1 else 0 },
                        { if (it.priority != Priority.HIGH && gap(it) >= net) 1 else 0 },
                        { remaining.getValue(it.id).toDouble() / max(1, daysLeft(it)) },
                        { gap(it) },
                        { score.getValue(it.id) },
                        { -it.id },
                    ),
                )
                val g = gap(pick)
                val dte = daysToExam(pick, i)
                val never = pick.id in neverStudied
                val slot = when {
                    shakyDue(pick) -> Slot(pick.id, roleFor(pick, i), Why.SHAKY_RETURN, 0)
                    pick.priority != Priority.HIGH && never -> Slot(pick.id, Role.BALANCE, Why.NEVER_STUDIED, 0)
                    pick.priority != Priority.HIGH && g >= net -> Slot(pick.id, Role.BALANCE, Why.OVERDUE, g)
                    roleFor(pick, i) == Role.MUST_REVISE ->
                        if (dte != null) Slot(pick.id, Role.MUST_REVISE, Why.EXAM_SOON, dte)
                        else Slot(pick.id, Role.MUST_REVISE, Why.HIGH_WEIGHT, 0)
                    dte != null && dte <= 14 -> Slot(pick.id, roleFor(pick, i), Why.EXAM_SOON, dte)
                    else -> Slot(pick.id, roleFor(pick, i), Why.KEEP_WARM, 0)
                }
                grid[i] += slot
                neverStudied -= pick.id
                remaining[pick.id] = remaining.getValue(pick.id) - 1
                last[pick.id] = day
            }
        }

        // --- 6. Repair ----------------------------------------------------------------------------
        fun count(id: Long) = grid.sumOf { d -> d.count { it.subjectId == id } }
        for (s in active) {
            if (alloc.getValue(s.id) == 0 || count(s.id) > 0) continue
            for (i in eligibleDays.getValue(s.id).reversed()) {
                if (has(i, s.id)) continue
                val repaired = Slot(s.id, roleFor(s, i), Why.KEEP_WARM, 0)
                if (room(i)) {
                    grid[i] += repaired
                    break
                }
                val victim = grid[i]
                    .filter { it.role != Role.EXAM_EVE && count(it.subjectId) > 1 }
                    .maxByOrNull { count(it.subjectId) }
                if (victim != null) {
                    grid[i][grid[i].indexOf(victim)] = repaired
                    break
                }
            }
        }

        // --- 7. Fill ------------------------------------------------------------------------------
        for (i in 0 until n) {
            while (room(i)) {
                val candidates = active.filter { eligible(it, i) && !has(i, it.id) }
                if (candidates.isEmpty()) break
                val pick = candidates.maxWith(
                    compareBy<Subject>(
                        { weight.getValue(it.id) / (count(it.id) + 1) },
                        { score.getValue(it.id) },
                        { -it.id },
                    ),
                )
                grid[i] += Slot(pick.id, roleFor(pick, i), Why.EXTRA, 0)
            }
        }

        val missed = active.filter { alloc.getValue(it.id) > 0 && count(it.id) == 0 }.map { it.id }
        if (missed.isNotEmpty()) warnings += Warning.MinimumMissed(missed)

        // --- Order within each day ------------------------------------------------------------------
        // Hardest first: exam eve, must revise, steady, balance; weakest first. Then, if the student
        // has a best focus time, the hardest sessions move to the positions nearest it.
        val byId = active.associateBy { it.id }
        val sessions = grid.flatMapIndexed { i, slots ->
            val hardestFirst = slots.sortedWith(
                compareBy<Slot>(
                    { it.role.ordinal },
                    { -byId.getValue(it.subjectId).weakness },
                    { -score.getValue(it.subjectId) },
                    { it.subjectId },
                ),
            )
            Energy.arrange(hardestFirst, window[i].day, rules, offset = window[i].taken.size, slotMinutes = rules.sessionMinutes)
                .map { PlannedSession(window[i].day, it.subjectId, it.role, it.why, it.value, minutesFor(it.role, rules)) }
        }
        val allocation = active.associate { s -> s.id to sessions.count { it.subjectId == s.id } }
        return PlanResult(sessions, allocation, warnings)
    }
}
