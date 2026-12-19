package app.tempo.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

private const val STUDIED = "('SOLID','SHAKY')"

@Dao
interface TempoDao {
    // Subjects
    @Query("SELECT * FROM subjects ORDER BY archived, createdAt")
    fun observeSubjects(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects WHERE archived = 0")
    suspend fun activeSubjects(): List<SubjectEntity>

    @Query("SELECT * FROM subjects")
    suspend fun allSubjects(): List<SubjectEntity>

    @Query("SELECT * FROM subjects WHERE id = :id")
    suspend fun subject(id: Long): SubjectEntity?

    @Insert
    suspend fun insertSubject(subject: SubjectEntity): Long

    @Insert
    suspend fun insertSubjects(subjects: List<SubjectEntity>)

    @Update
    suspend fun updateSubject(subject: SubjectEntity)

    @Query("DELETE FROM subjects WHERE id = :id")
    suspend fun deleteSubject(id: Long)

    @Query("UPDATE subjects SET archived = 1 WHERE archived = 0 AND examDay IS NOT NULL AND examDay < :today")
    suspend fun archivePassedExams(today: Int): Int

    // Sessions
    @Query("SELECT * FROM sessions WHERE day BETWEEN :from AND :to ORDER BY day, position")
    fun observeSessions(from: Int, to: Int): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE day BETWEEN :from AND :to ORDER BY day, position")
    suspend fun sessions(from: Int, to: Int): List<SessionEntity>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun session(id: Long): SessionEntity?

    @Query("SELECT * FROM sessions WHERE status = 'PLANNED' AND day < :day")
    suspend fun plannedBefore(day: Int): List<SessionEntity>

    @Query("DELETE FROM sessions WHERE status = 'PLANNED' AND day >= :from AND id != :keep")
    suspend fun deletePlannedFrom(from: Int, keep: Long)

    @Insert
    suspend fun insertSessions(sessions: List<SessionEntity>)

    @Update
    suspend fun updateSession(session: SessionEntity)

    @Update
    suspend fun updateSessions(sessions: List<SessionEntity>)

    @Query("SELECT * FROM sessions")
    suspend fun allSessions(): List<SessionEntity>

    // Log
    @Insert
    suspend fun insertLog(log: LogEntity): Long

    @Insert
    suspend fun insertLogs(logs: List<LogEntity>)

    @Query("SELECT * FROM session_log WHERE sessionId = :sessionId AND voided = 0 ORDER BY id DESC LIMIT 1")
    suspend fun latestLogFor(sessionId: Long): LogEntity?

    @Query("UPDATE session_log SET voided = 1 WHERE id = :id")
    suspend fun voidLog(id: Long)

    @Query("SELECT subjectId, MAX(day) AS day FROM session_log WHERE voided = 0 AND outcome IN $STUDIED GROUP BY subjectId")
    suspend fun lastStudied(): List<SubjectDay>

    @Query("SELECT subjectId, MAX(day) AS day FROM session_log WHERE voided = 0 AND outcome IN $STUDIED GROUP BY subjectId")
    fun observeLastStudied(): Flow<List<SubjectDay>>

    @Query("SELECT * FROM session_log")
    suspend fun allLogs(): List<LogEntity>

    // Overrides
    @Query("SELECT * FROM day_overrides WHERE day >= :from")
    suspend fun overridesFrom(from: Int): List<OverrideEntity>

    @Query("SELECT * FROM day_overrides WHERE day = :day")
    fun observeOverride(day: Int): Flow<OverrideEntity?>

    @Upsert
    suspend fun upsertOverride(override: OverrideEntity)

    @Query("DELETE FROM day_overrides WHERE day = :day")
    suspend fun deleteOverride(day: Int)

    @Query("SELECT * FROM day_overrides")
    suspend fun allOverrides(): List<OverrideEntity>

    @Insert
    suspend fun insertOverrides(overrides: List<OverrideEntity>)

    // Plan runs
    @Insert
    suspend fun insertRun(run: PlanRunEntity): Long

    // Restore
    @Query("DELETE FROM subjects")
    suspend fun clearSubjects()

    @Query("DELETE FROM day_overrides")
    suspend fun clearOverrides()

    @Query("DELETE FROM plan_runs")
    suspend fun clearRuns()
}

@Database(
    entities = [SubjectEntity::class, SessionEntity::class, LogEntity::class, OverrideEntity::class, PlanRunEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class TempoDatabase : RoomDatabase() {
    abstract fun dao(): TempoDao

    companion object {
        fun build(context: Context): TempoDatabase =
            Room.databaseBuilder(context, TempoDatabase::class.java, "tempo.db").build()
    }
}
