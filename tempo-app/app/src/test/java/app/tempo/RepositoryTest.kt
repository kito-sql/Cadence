package app.tempo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tempo.data.SessionStatus
import app.tempo.data.SettingsStore
import app.tempo.data.TempoDatabase
import app.tempo.data.TempoRepository
import app.tempo.planner.Days
import app.tempo.planner.Outcome
import app.tempo.planner.Peak
import app.tempo.planner.Priority
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Exercises the repository against a real Room database (in memory) and real DataStore, with a controllable clock. */
@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    private lateinit var db: TempoDatabase
    private lateinit var settings: SettingsStore
    private lateinit var repo: TempoRepository
    private var date: LocalDate = LocalDate.of(2026, 12, 14) // a Monday
    private val today get() = date.toEpochDay().toInt()

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TempoDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsStore(context)
        settings.update { app.tempo.data.Settings() } // reset between tests
        repo = TempoRepository(db, settings) { date }
    }

    @After
    fun tearDown() = db.close()

    private suspend fun onboardWithSamples() {
        repo.addSampleSubjects()
        repo.completeOnboarding()
    }

    private suspend fun sessionsOn(day: Int) = db.dao().sessions(day, day)

    @Test
    fun firstPlanFillsTodayAndTheWeek() = runBlocking {
        onboardWithSamples()
        val week = db.dao().sessions(today, today + 6)
        val rules = settings.current().toRules()
        for (d in today..today + 6) {
            assertEquals("day ${d - today}", Days.capacity(d, rules), week.count { it.day == d })
        }
        val todays = sessionsOn(today)
        assertTrue("urgent subjects first on day one", todays.first().role == "MUST_REVISE")
    }

    @Test
    fun checkInKeepsTodayAndReplansFromTomorrow() = runBlocking {
        onboardWithSamples()
        val before = sessionsOn(today)
        val first = before.first()
        val weakness = db.dao().subject(first.subjectId)!!.weakness

        repo.checkIn(first.id, Outcome.SOLID)

        val after = sessionsOn(today)
        assertEquals("today's sessions keep their ids", before.map { it.id }, after.map { it.id })
        assertEquals(SessionStatus.SOLID.name, after.first().status)
        assertEquals(weakness - 0.5, db.dao().subject(first.subjectId)!!.weakness, 1e-9)
        assertEquals(today, db.dao().lastStudied().single { it.subjectId == first.subjectId }.day)
    }

    @Test
    fun undoRestoresWeaknessAndStatusExactly() = runBlocking {
        onboardWithSamples()
        val s = sessionsOn(today).first()
        val subject = db.dao().subject(s.subjectId)!!
        repo.checkIn(s.id, Outcome.SHAKY)
        assertEquals(today, db.dao().subject(s.subjectId)!!.shakyDay)

        repo.undoCheckIn(s.id)

        val restored = db.dao().subject(s.subjectId)!!
        assertEquals(subject.weakness, restored.weakness, 1e-9)
        assertEquals(subject.shakyDay, restored.shakyDay)
        assertEquals(SessionStatus.PLANNED.name, db.dao().session(s.id)!!.status)
        assertTrue("undone check-in no longer counts as studied", db.dao().lastStudied().none { it.subjectId == s.subjectId })
        assertTrue("log entry kept but voided", db.dao().allLogs().single().voided)
    }

    @Test
    fun newDayMarksUncheckedSessionsMissedAndShowsNotice() = runBlocking {
        onboardWithSamples()
        val yesterday = sessionsOn(today)
        date = date.plusDays(1)

        assertTrue(repo.openDay())

        assertTrue(sessionsOn(today - 1).all { it.status == SessionStatus.MISSED.name })
        val s = settings.current()
        assertEquals(today, s.missedNoticeDay)
        assertEquals(yesterday.size, s.missedCount)
        assertEquals(Days.capacity(today, s.toRules()), sessionsOn(today).size)
        assertTrue("second open on the same day is not a new day", !repo.openDay())
    }

    @Test
    fun passedExamsAreArchived() = runBlocking {
        onboardWithSamples() // Thermodynamics exam in 6 days
        date = date.plusDays(7)
        repo.openDay()
        val thermo = db.dao().allSubjects().single { it.name == "Thermodynamics" }
        assertTrue(thermo.archived)
        assertTrue(sessionsOn(today).none { it.subjectId == thermo.id })
    }

    @Test
    fun todayCapKeepsTheSessionInFocus() = runBlocking {
        onboardWithSamples()
        val todays = sessionsOn(today)
        val focused = todays[1]
        settings.update { it.copy(focusSessionId = focused.id) }

        repo.setTodayCap(1)

        val after = sessionsOn(today)
        assertEquals(1, after.size)
        assertEquals("the focused session survives the replan", focused.id, after.single().id)
    }

    @Test
    fun deletingASubjectRemovesItsSessions() = runBlocking {
        onboardWithSamples()
        val victim = db.dao().allSubjects().first()
        repo.deleteSubject(victim.id)
        assertTrue(db.dao().allSessions().none { it.subjectId == victim.id })
        assertNull(db.dao().subject(victim.id))
    }

    @Test
    fun priorityChangeProducesAChangeSummary() = runBlocking {
        onboardWithSamples()
        val ethics = db.dao().allSubjects().single { it.name == "Engineering Ethics" }
        repo.updateSubject(ethics.copy(priority = Priority.HIGH.name, weakness = 5.0))
        val after = db.dao().sessions(today, today + 6)
        assertTrue("a weak high-priority subject gains sessions", after.count { it.subjectId == ethics.id } >= 3)
    }

    @Test
    fun exportThenImportRoundTrips() = runBlocking {
        onboardWithSamples()
        val s = sessionsOn(today).first()
        repo.checkIn(s.id, Outcome.SOLID)
        settings.update { it.copy(balance = 30, safetyNetDays = 5) }
        val json = repo.exportJson()

        // Wipe and restore into the same database.
        db.dao().clearSubjects()
        settings.update { app.tempo.data.Settings() }
        repo.importJson(json)

        assertEquals(5, db.dao().allSubjects().size)
        assertEquals(1, db.dao().allLogs().size)
        assertEquals(SessionStatus.SOLID.name, db.dao().session(s.id)!!.status)
        val restored = settings.current()
        assertEquals(30, restored.balance)
        assertEquals(5, restored.safetyNetDays)
        assertTrue(restored.onboarded)
    }

    @Test(expected = IllegalArgumentException::class)
    fun importRejectsOtherFiles() {
        runBlocking { repo.importJson("""{"hello":"world"}""") }
    }

    @Test
    fun lighterSundayAndMaxPerDayShapeTheWeek() = runBlocking {
        onboardWithSamples()
        repo.setMaxPerDay(2)
        val week = db.dao().sessions(today, today + 6)
        val sunday = (today..today + 6).single { Days.dayOfWeek(it) == Days.SUNDAY }
        assertEquals(1, week.count { it.day == sunday })
        assertTrue(week.groupBy { it.day }.values.all { it.size <= 2 })
        assertNotEquals(0, week.size)
    }

    // --- Phase 1 ------------------------------------------------------------------------------------

    @Test
    fun twoMissedDaysStartCatchUpMode() = runBlocking {
        onboardWithSamples() // Monday; nearest exam (Thermodynamics) is in 6 days
        date = date.plusDays(2) // Monday and Tuesday missed entirely

        repo.openDay()

        val s = settings.current()
        assertEquals(today + 2, s.easeUntilDay)
        assertEquals(today, s.easeNoticeDay)
        assertEquals(2, s.easeMissedDays)
        assertEquals("the welcome-back notice replaces the missed strip", -1, s.missedNoticeDay)
        val usual = Days.usualCapacity(today, s.toRules())
        assertEquals("one session lighter today", usual - 1, sessionsOn(today).size)
        assertEquals("full again after catch-up", Days.usualCapacity(today + 3, s.toRules()), sessionsOn(today + 3).size)
    }

    @Test
    fun oneMissedDayDoesNotStartCatchUp() = runBlocking {
        onboardWithSamples()
        date = date.plusDays(1)
        repo.openDay()
        assertEquals(-1, settings.current().easeUntilDay)
        assertEquals(today, settings.current().missedNoticeDay)
    }

    @Test
    fun aCheckInBreaksTheMissedRun() = runBlocking {
        onboardWithSamples()
        repo.checkIn(sessionsOn(today).first().id, Outcome.SOLID) // Monday: one session done
        date = date.plusDays(2) // Tuesday missed, open on Wednesday
        repo.openDay()
        assertEquals(-1, settings.current().easeUntilDay)
    }

    @Test
    fun noCatchUpWhenAnExamIsClose() = runBlocking {
        onboardWithSamples() // Thermodynamics exam on day +6
        date = date.plusDays(4) // four days missed; the exam is now 2 days away
        repo.openDay()
        assertEquals(-1, settings.current().easeUntilDay)
        assertEquals("the ordinary missed strip shows instead", today, settings.current().missedNoticeDay)
    }

    @Test
    fun catchUpCanBeTurnedOffOrEndedEarly() = runBlocking {
        onboardWithSamples()
        date = date.plusDays(2)
        repo.openDay()
        val rules = settings.current().toRules()

        repo.endCatchUp()
        assertEquals(-1, settings.current().easeUntilDay)
        assertEquals(Days.usualCapacity(today, rules), sessionsOn(today).size)

        // With the rule switched off, a later run of missed days changes nothing.
        settings.update { it.copy(easeBackIn = false) }
        date = date.plusDays(3)
        repo.openDay()
        assertEquals(-1, settings.current().easeUntilDay)
    }

    @Test
    fun weeklyPatternAndBestFocusTimeShapeThePlan() = runBlocking {
        onboardWithSamples()
        repo.updateRules {
            it.copy(weekdayCaps = listOf(3, 0, 3, 3, 3, 3, 3), peak = Peak.EVENING, weekdayStartMinute = 16 * 60)
        }
        assertTrue("Tuesday is a rest day", sessionsOn(today + 1).isEmpty())
        val monday = sessionsOn(today).sortedBy { it.position }
        assertEquals("with an evening peak the must-revise sessions come last", "BALANCE", monday.first().role)
        assertEquals("MUST_REVISE", monday.last().role)
    }

    @Test
    fun newRulesSurviveExportAndImport() = runBlocking {
        onboardWithSamples()
        settings.update {
            it.copy(
                weekdayCaps = listOf(3, 2, 1, 0, 3, 2, 1),
                peak = Peak.MORNING,
                weekdayStartMinute = 7 * 60,
                weekendStartMinute = 9 * 60 + 30,
                easeBackIn = false,
                customSteps = listOf("Open tutorial sheet 4", "Redo lab 2 graph"),
            )
        }
        val json = repo.exportJson()
        settings.update { app.tempo.data.Settings() }
        repo.importJson(json)
        val s = settings.current()
        assertEquals(listOf(3, 2, 1, 0, 3, 2, 1), s.weekdayCaps)
        assertEquals(Peak.MORNING, s.peak)
        assertEquals(7 * 60, s.weekdayStartMinute)
        assertEquals(9 * 60 + 30, s.weekendStartMinute)
        assertEquals(false, s.easeBackIn)
        assertEquals(listOf("Open tutorial sheet 4", "Redo lab 2 graph"), s.customSteps)
    }
}
