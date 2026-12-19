package app.tempo.planner

/**
 * Pure-Kotlin model for the Tempo revision planner.
 *
 * Days are plain epoch days (days since 1970-01-01), so this module needs no date library
 * and can move to Kotlin Multiplatform unchanged.
 */

/** How much a subject matters. [importance] feeds the priority score. */
enum class Priority(val importance: Int) {
    HIGH(5),
    MEDIUM(3),
    LOW(2),
}

/** Result of a revision session, recorded by the one-tap check-in. */
enum class Outcome {
    /** Felt clear: weakness goes down. */
    SOLID,

    /** Felt unsure: weakness goes up and the subject returns within 48 hours. */
    SHAKY,

    /** Started but couldn't finish: no penalty, not counted as studied. */
    UNFINISHED,

    /** Never checked in by the end of the day: not counted as studied. */
    MISSED,
}

data class Subject(
    val id: Long,
    val name: String,
    val priority: Priority,
    /** 1.0 (solid) to 5.0 (very weak). Starts from the student's own rating, then moves with check-ins. */
    val weakness: Double,
    /** Epoch day of the exam, or null if the subject has no exam date. */
    val examDay: Int?,
    /** Epoch day of the last session checked in as Solid or Shaky, or null if never revised. */
    val lastStudiedDay: Int?,
    /** Epoch day of the most recent Shaky check-in, if any. */
    val shakyDay: Int? = null,
    /** Epoch day the subject was added. A never-revised subject ages from this day. */
    val addedDay: Int? = null,
)

/** When the student thinks most clearly. Used to put the hardest session of the day at that time. */
enum class Peak(
    /** The peak window, in minutes after midnight. */
    val fromMinute: Int,
    val toMinute: Int,
) {
    NONE(0, 0),
    MORNING(8 * 60, 12 * 60),
    AFTERNOON(12 * 60, 17 * 60),
    EVENING(17 * 60, 22 * 60),
}

/** The student's scheduling guardrails (the Rules screen). */
data class Rules(
    /** Hard ceiling of sessions per day, 1 to 3. */
    val maxPerDay: Int = 3,
    /** Default session length in minutes. */
    val sessionMinutes: Int = 45,
    /** Priority compromise, 0 = strict high-priority, 100 = rotate low-priority subjects. */
    val balance: Int = 50,
    /** Medium and low-priority subjects should come round at least this often, 2 to 7 days. */
    val safetyNetDays: Int = 4,
    /** Cap Sundays to one calm review session. */
    val lighterSunday: Boolean = true,
    /** Sessions allowed on each weekday, Monday first, 0 to 3. The daily maximum still applies. */
    val weekdayCaps: List<Int> = List(7) { 3 },
    /** Catch-up mode: up to and including this epoch day, days with 2 or more sessions get one fewer. */
    val easeUntilDay: Int? = null,
    /** Best focus time. [Peak.NONE] keeps the default order: hardest first. */
    val peak: Peak = Peak.NONE,
    /** Usual study start on Monday to Friday, in minutes after midnight. */
    val weekdayStartMinute: Int = 17 * 60,
    /** Usual study start on Saturday and Sunday, in minutes after midnight. */
    val weekendStartMinute: Int = 10 * 60,
)

/** Free slots on one day of the planning window. */
data class DaySlots(
    val day: Int,
    /** Slots still free on this day. */
    val slots: Int,
    /** Subjects already done (or being studied) on this day, which must not be planned again. */
    val taken: Set<Long> = emptySet(),
)

/** The label shown on a session card. */
enum class Role {
    EXAM_EVE,
    MUST_REVISE,
    STEADY,
    BALANCE,
}

/** Why the planner chose a session. Turned into a sentence by the UI. */
enum class Why {
    /** The exam is tomorrow. */
    EXAM_TOMORROW,

    /** Returning within 48 hours after a Shaky check-in. */
    SHAKY_RETURN,

    /** Not revised for [PlannedSession.value] days, past the safety net. */
    OVERDUE,

    /** Never revised yet. */
    NEVER_STUDIED,

    /** Exam in [PlannedSession.value] days. */
    EXAM_SOON,

    /** High priority with no exam date. */
    HIGH_WEIGHT,

    /** Keeps the subject warm without crowding urgent exams. */
    KEEP_WARM,

    /** A spare slot given to the subject that benefits most. */
    EXTRA,
}

data class PlannedSession(
    val day: Int,
    val subjectId: Long,
    val role: Role,
    val why: Why,
    /** Number used by [why]: days since last revised for OVERDUE, days to exam for EXAM_SOON. */
    val value: Int,
    val minutes: Int,
)

sealed interface Warning {
    /** No free slots at all in the window. */
    data object NoCapacity : Warning

    /** More subjects than slots this week: some subjects rotate less than weekly. */
    data class TooManySubjects(val subjects: Int, val slots: Int) : Warning

    /** The safety net is tighter than the week can hold. */
    data class SafetyNetRelaxed(val requestedDays: Int, val achievableDays: Int) : Warning

    /** Subjects that should have had a session but could not be placed before their exam. */
    data class MinimumMissed(val subjectIds: List<Long>) : Warning
}

data class PlanResult(
    val sessions: List<PlannedSession>,
    /** Sessions per subject in the window. */
    val allocation: Map<Long, Int>,
    val warnings: List<Warning>,
)
