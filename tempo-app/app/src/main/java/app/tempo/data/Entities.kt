package app.tempo.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.tempo.planner.Priority
import app.tempo.planner.Subject

@Entity(tableName = "subjects")
data class SubjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** [Priority] name. */
    val priority: String,
    /** 1.0 (solid) to 5.0 (very weak). */
    val weakness: Double,
    /** Epoch day of the exam, or null. */
    val examDay: Int?,
    /** Epoch day of the last Shaky check-in, or null. */
    val shakyDay: Int? = null,
    val archived: Boolean = false,
    /** Epoch day the subject was added. */
    val addedDay: Int,
    val createdAt: Long,
) {
    fun priorityEnum(): Priority = runCatching { Priority.valueOf(priority) }.getOrDefault(Priority.MEDIUM)

    fun toPlanner(lastStudiedDay: Int?): Subject = Subject(
        id = id,
        name = name,
        priority = priorityEnum(),
        weakness = weakness,
        examDay = examDay,
        lastStudiedDay = lastStudiedDay,
        shakyDay = shakyDay,
        addedDay = addedDay,
    )
}

/** A session in the plan. Planned rows are replaced on every replan; checked-in rows are kept. */
@Entity(
    tableName = "sessions",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("subjectId"), Index("day")],
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val day: Int,
    val position: Int,
    val subjectId: Long,
    val minutes: Int,
    /** [app.tempo.planner.Role] name. */
    val role: String,
    /** [app.tempo.planner.Why] name. */
    val why: String,
    val whyValue: Int,
    /** [SessionStatus] name. */
    val status: String = SessionStatus.PLANNED.name,
    val planRunId: Long,
)

enum class SessionStatus { PLANNED, SOLID, SHAKY, UNFINISHED, MISSED }

/** Append-only history of check-ins. An undone check-in is marked [voided] rather than deleted. */
@Entity(
    tableName = "session_log",
    foreignKeys = [
        ForeignKey(
            entity = SubjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("subjectId"), Index("sessionId")],
)
data class LogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long?,
    val subjectId: Long,
    val day: Int,
    /** [app.tempo.planner.Outcome] name. */
    val outcome: String,
    val minutes: Int,
    /** Weakness before this check-in, so Undo can restore it exactly. */
    val weaknessBefore: Double,
    /** Shaky day before this check-in, so Undo can restore it exactly. */
    val shakyDayBefore: Int?,
    val voided: Boolean = false,
    val createdAt: Long,
)

/** A one-off number of sessions for a specific day ("Heavy lecture day?"). */
@Entity(tableName = "day_overrides")
data class OverrideEntity(
    @PrimaryKey val day: Int,
    val slots: Int,
)

/** One run of the planner, kept for the "what changed" summary and for debugging. */
@Entity(tableName = "plan_runs")
data class PlanRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val reason: String,
    val algorithmVersion: Int,
    val summary: String?,
)

data class SubjectDay(val subjectId: Long, val day: Int)
