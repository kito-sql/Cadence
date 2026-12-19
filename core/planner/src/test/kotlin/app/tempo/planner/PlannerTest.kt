package app.tempo.planner

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlannerTest {

    private val monday = 20_437 // 2025-12-15, a Monday

    /** The five subjects from the Tempo design prototype. */
    private fun designSubjects(today: Int) = listOf(
        Subject(1, "Thermodynamics", Priority.HIGH, 3.5, today + 6, null),
        Subject(2, "Signals & Systems", Priority.HIGH, 3.0, today + 9, null),
        Subject(3, "Fluid Mechanics", Priority.MEDIUM, 3.0, today + 14, null),
        Subject(4, "Linear Algebra", Priority.MEDIUM, 3.0, today + 19, null),
        Subject(5, "Engineering Ethics", Priority.LOW, 3.0, today + 24, null),
    )

    @Test
    fun `day of week is anchored correctly`() {
        assertEquals(3, Days.dayOfWeek(0)) // 1970-01-01 was a Thursday
        assertEquals(0, Days.dayOfWeek(monday))
        assertEquals(6, Days.dayOfWeek(monday + 6))
        assertEquals(6, Days.dayOfWeek(-4)) // 1969-12-28 was a Sunday
    }

    @Test
    fun `lighter Sunday caps Sunday at one session and overrides win`() {
        val rules = Rules(maxPerDay = 3, lighterSunday = true)
        assertEquals(1, Days.capacity(monday + 6, rules))
        assertEquals(3, Days.capacity(monday + 5, rules))
        assertEquals(3, Days.capacity(monday + 6, rules.copy(lighterSunday = false)))
        assertEquals(2, Days.capacity(monday + 6, rules, mapOf(monday + 6 to 2)))
        assertEquals(0, Days.capacity(monday, rules, mapOf(monday to 0)))
    }

    @Test
    fun `check-in moves weakness by half a point within bounds`() {
        assertEquals(2.5, Planner.applyCheckIn(3.0, Outcome.SOLID))
        assertEquals(3.5, Planner.applyCheckIn(3.0, Outcome.SHAKY))
        assertEquals(3.0, Planner.applyCheckIn(3.0, Outcome.UNFINISHED))
        assertEquals(1.0, Planner.applyCheckIn(1.0, Outcome.SOLID))
        assertEquals(5.0, Planner.applyCheckIn(5.0, Outcome.SHAKY))
    }

    @Test
    fun `balance slots are shorter`() {
        val rules = Rules(sessionMinutes = 45)
        assertEquals(30, Planner.minutesFor(Role.BALANCE, rules))
        assertEquals(45, Planner.minutesFor(Role.MUST_REVISE, rules))
        assertEquals(20, Planner.minutesFor(Role.BALANCE, rules.copy(sessionMinutes = 25)))
    }

    @Test
    fun `plan is deterministic`() {
        val rules = Rules()
        val a = Planner.plan(designSubjects(monday), Planner.window(monday, rules), rules)
        val b = Planner.plan(designSubjects(monday).reversed(), Planner.window(monday, rules), rules)
        assertEquals(a, b)
    }

    @Test
    fun `design example gives high priority most time and every subject a session`() {
        val rules = Rules()
        val result = Planner.plan(designSubjects(monday), Planner.window(monday, rules), rules)
        val counts = result.allocation
        println("Design example allocation (19 slots): $counts")
        result.sessions.groupBy { it.day }.forEach { (d, s) ->
            println("  day ${d - monday}: " + s.joinToString { "${it.subjectId}/${it.role}/${it.why}" })
        }
        assertTrue(counts.values.all { it >= 1 }, "every subject gets a session")
        assertTrue(counts.getValue(1) > counts.getValue(5), "high-priority Thermodynamics beats low-priority Ethics")
        assertTrue(counts.getValue(2) > counts.getValue(5))
        assertEquals(19, result.sessions.size, "3 a day for 6 days plus a light Sunday")
        assertTrue(result.warnings.isEmpty(), "no warnings: ${result.warnings}")
    }

    @Test
    fun `exam eve is reserved`() {
        val rules = Rules()
        val subjects = designSubjects(monday)
        val result = Planner.plan(subjects, Planner.window(monday, rules), rules)
        val eve = result.sessions.single { it.subjectId == 1L && it.day == monday + 5 }
        assertEquals(Role.EXAM_EVE, eve.role)
        assertTrue(result.sessions.none { it.subjectId == 1L && it.day >= monday + 6 }, "nothing on or after the exam")
    }

    @Test
    fun `shaky subject returns within 48 hours`() {
        val rules = Rules()
        val today = monday
        val subjects = designSubjects(today).map {
            if (it.id == 4L) it.copy(lastStudiedDay = today - 1, shakyDay = today - 1, weakness = 3.5)
            else it.copy(lastStudiedDay = today - 1)
        }
        val result = Planner.plan(subjects, Planner.window(today, rules), rules)
        val back = result.sessions.filter { it.subjectId == 4L }.minOf { it.day }
        assertTrue(back <= today + 1, "Linear Algebra should return by tomorrow, came back on day ${back - today}")
        assertTrue(result.sessions.any { it.subjectId == 4L && it.why == Why.SHAKY_RETURN })
    }

    @Test
    fun `strict balance gives high priority a larger share than protective balance`() {
        fun highShare(balance: Int): Double {
            val rules = Rules(balance = balance)
            val r = Planner.plan(designSubjects(monday).map { it.copy(examDay = it.examDay!! + 40) }, Planner.window(monday, rules), rules)
            val high = r.sessions.count { it.subjectId == 1L || it.subjectId == 2L }
            return high.toDouble() / r.sessions.size
        }
        val strict = highShare(0)
        val protective = highShare(100)
        println("High-priority share: strict=$strict protective=$protective")
        assertTrue(strict > protective, "strict $strict should exceed protective $protective")
    }

    @Test
    fun `too many subjects for the week is reported`() {
        val rules = Rules(maxPerDay = 1, lighterSunday = false)
        val subjects = (1L..9L).map { Subject(it, "S$it", Priority.MEDIUM, 3.0, null, null) }
        val result = Planner.plan(subjects, Planner.window(monday, rules), rules)
        assertTrue(result.warnings.any { it is Warning.TooManySubjects })
        assertEquals(7, result.sessions.size)
    }

    @Test
    fun `zero capacity is reported`() {
        val rules = Rules()
        val window = Planner.window(monday, rules, (monday until monday + 7).associateWith { 0 })
        assertEquals(listOf<Warning>(Warning.NoCapacity), Planner.plan(designSubjects(monday), window, rules).warnings)
    }

    @Test
    fun `taken subjects are not planned again that day`() {
        val rules = Rules()
        val window = Planner.window(monday, rules).toMutableList()
        window[0] = window[0].copy(slots = 2, taken = setOf(1L))
        val result = Planner.plan(designSubjects(monday), window, rules)
        assertTrue(result.sessions.none { it.day == monday && it.subjectId == 1L })
        assertEquals(2, result.sessions.count { it.day == monday })
    }

    /** Invariants over many random scenarios, ported from the prototype checks in the plan (section 4.6). */
    @Test
    fun `random scenarios respect every hard rule`() {
        val random = Random(42)
        var minimumMisses = 0
        val runs = 20_000
        repeat(runs) {
            val count = random.nextInt(1, 11)
            val today = monday + random.nextInt(0, 7)
            val subjects = (1L..count).map { id ->
                Subject(
                    id = id,
                    name = "S$id",
                    priority = Priority.entries[random.nextInt(3)],
                    weakness = random.nextInt(2, 11) / 2.0,
                    examDay = if (random.nextInt(5) == 0) null else today + random.nextInt(1, 91),
                    lastStudiedDay = if (random.nextBoolean()) null else today - random.nextInt(1, 21),
                    shakyDay = if (random.nextInt(6) == 0) today - 1 else null,
                )
            }
            val rules = Rules(
                maxPerDay = random.nextInt(1, 4),
                balance = random.nextInt(0, 11) * 10,
                safetyNetDays = random.nextInt(2, 8),
                lighterSunday = random.nextBoolean(),
            )
            val overrides = (today until today + 7).filter { random.nextInt(6) == 0 }.associateWith { random.nextInt(0, 4) }
            val window = Planner.window(today, rules, overrides)
            val result = Planner.plan(subjects, window, rules)
            val byDay = result.sessions.groupBy { it.day }
            for (w in window) {
                val onDay = byDay[w.day].orEmpty()
                assertTrue(onDay.size <= w.slots, "overbooked day")
                assertEquals(onDay.size, onDay.map { it.subjectId }.toSet().size, "subject twice in a day")
                // No avoidable empty slot: if a slot is free, no eligible subject was left out.
                if (onDay.size < w.slots) {
                    val leftOut = subjects.any { s ->
                        (s.examDay == null || w.day < s.examDay) && onDay.none { it.subjectId == s.id }
                    }
                    assertTrue(!leftOut, "empty slot while an eligible subject existed")
                }
            }
            for (s in result.sessions) {
                val exam = subjects.single { it.id == s.subjectId }.examDay
                assertTrue(exam == null || s.day < exam, "session on or after exam")
            }
            val slots = window.sumOf { it.slots }
            val active = subjects.filter { s -> window.any { it.slots > 0 && (s.examDay == null || it.day < s.examDay) } }
            if (slots >= active.size && active.any { s -> result.sessions.none { it.subjectId == s.id } }) {
                minimumMisses++
                assertTrue(result.warnings.any { it is Warning.MinimumMissed }, "a missed minimum must be reported")
            }
        }
        println("Guaranteed minimum missed in $minimumMisses of $runs runs (all reported as warnings)")
        assertTrue(minimumMisses < runs / 100, "minimum missed too often: $minimumMisses")
    }

    /**
     * Regression test for the starvation bug found while prototyping: when the plan is rebuilt every day,
     * low-priority subjects must not keep sliding to "later in the window".
     */
    @Test
    fun `daily replanning never starves a subject`() {
        val rules = Rules(maxPerDay = 2, lighterSunday = false, balance = 0, safetyNetDays = 7)
        var subjects = listOf(
            Subject(1, "Maths", Priority.HIGH, 4.0, monday + 40, null, addedDay = monday - 1),
            Subject(2, "Physics", Priority.HIGH, 4.0, monday + 42, null, addedDay = monday - 1),
            Subject(3, "Biology", Priority.MEDIUM, 3.0, monday + 45, null, addedDay = monday - 1),
            Subject(4, "English", Priority.LOW, 2.0, monday + 50, null, addedDay = monday - 1),
            Subject(5, "History", Priority.LOW, 2.0, monday + 55, null, addedDay = monday - 1),
        )
        val seen = mutableMapOf<Long, MutableList<Int>>()
        for (t in monday until monday + 35) {
            val today = Planner.plan(subjects, Planner.window(t, rules), rules).sessions.filter { it.day == t }
            for (s in today) seen.getOrPut(s.subjectId) { mutableListOf() } += t
            subjects = subjects.map { s -> if (today.any { it.subjectId == s.id }) s.copy(lastStudiedDay = t) else s }
        }
        for (s in subjects) {
            val days = listOf(monday - 1) + seen[s.id].orEmpty() + (monday + 35)
            val maxGap = days.zipWithNext { a, b -> b - a }.max()
            println("${s.name}: ${seen[s.id].orEmpty().size} sessions, longest gap $maxGap days")
            assertTrue(maxGap <= Planner.HARD_GAP_DAYS + 1, "${s.name} went $maxGap days without a session")
        }
    }

    /** The safety net slider: medium/low subjects should come round about every N days when the week has room. */
    @Test
    fun `safety net keeps medium and low subjects in rotation`() {
        for (net in 3..5) {
            val rules = Rules(safetyNetDays = net)
            var subjects = designSubjects(monday).map { it.copy(examDay = it.examDay!! + 30, addedDay = monday - 1) }
            val seen = mutableMapOf<Long, MutableList<Int>>()
            for (t in monday until monday + 28) {
                val today = Planner.plan(subjects, Planner.window(t, rules), rules).sessions.filter { it.day == t }
                for (s in today) seen.getOrPut(s.subjectId) { mutableListOf() } += t
                subjects = subjects.map { s -> if (today.any { it.subjectId == s.id }) s.copy(lastStudiedDay = t) else s }
            }
            for (s in subjects.filter { it.priority != Priority.HIGH }) {
                val days = seen[s.id].orEmpty()
                val maxGap = days.zipWithNext { a, b -> b - a }.maxOrNull() ?: 99
                println("net=$net ${s.name}: ${days.size} sessions in 28 days, longest gap $maxGap")
                assertTrue(maxGap <= net + 1, "${s.name} gap $maxGap exceeds safety net $net by more than a day")
            }
        }
    }

    // --- Phase 1: weekly pattern, catch-up mode, best focus time ----------------------------------

    @Test
    fun `weekly pattern limits each weekday under the daily maximum`() {
        val caps = listOf(3, 0, 3, 1, 3, 2, 3) // Tue off, Thu 1, Sat 2
        val rules = Rules(maxPerDay = 2, lighterSunday = true, weekdayCaps = caps)
        val week = (0..6).map { Days.capacity(monday + it, rules) }
        assertEquals(listOf(2, 0, 2, 1, 2, 2, 1), week)
        // A one-off override still wins over the pattern.
        assertEquals(3, Days.capacity(monday + 1, rules, mapOf(monday + 1 to 3)))

        val subjects = designSubjects(monday)
        val plan = Planner.plan(subjects, Planner.window(monday, rules), rules)
        assertTrue(plan.sessions.none { it.day == monday + 1 }, "no sessions on a day set to 0")
        assertEquals(week.sum(), plan.sessions.size)
    }

    @Test
    fun `catch-up mode removes one session from busy days only, then ends`() {
        val rules = Rules(maxPerDay = 3, lighterSunday = true, easeUntilDay = monday + 2)
        assertEquals(listOf(2, 2, 2, 3), (0..3).map { Days.capacity(monday + it, rules) })
        val oneADay = rules.copy(maxPerDay = 1)
        assertEquals(1, Days.capacity(monday, oneADay), "a one-session day is never eased to zero")
        val sunday = rules.copy(easeUntilDay = monday + 6)
        assertEquals(1, Days.capacity(monday + 6, sunday), "Lighter Sunday stays at one")
        assertEquals(3, Days.usualCapacity(monday, rules), "usual capacity ignores catch-up")
    }

    @Test
    fun `catch-up mode still protects an exam the next day`() {
        val subjects = designSubjects(monday).map { if (it.id == 1L) it.copy(examDay = monday + 2) else it }
        val rules = Rules(easeUntilDay = monday + 2)
        val plan = Planner.plan(subjects, Planner.window(monday, rules), rules)
        val eve = plan.sessions.filter { it.day == monday + 1 }
        assertTrue(eve.any { it.subjectId == 1L && it.role == Role.EXAM_EVE }, "exam eve kept: $eve")
    }

    @Test
    fun `distance to the peak window`() {
        assertEquals(0, Energy.distanceToPeak(18 * 60, Peak.EVENING))
        assertEquals(60, Energy.distanceToPeak(16 * 60, Peak.EVENING))
        assertEquals(0, Energy.distanceToPeak(9 * 60, Peak.MORNING))
        assertEquals(241, Energy.distanceToPeak(16 * 60, Peak.MORNING))
        assertEquals(0, Energy.distanceToPeak(3 * 60, Peak.NONE))
        assertEquals(listOf(960, 1015, 1070), Energy.startTimes(16 * 60, listOf(45, 45, 30)))
    }

    @Test
    fun `hardest session moves to the peak`() {
        // Weekday start 16:00, 45-minute slots: positions at 16:00, 16:55, 17:50.
        val base = Rules(weekdayStartMinute = 16 * 60, sessionMinutes = 45)
        val items = listOf("hard", "medium", "easy")
        assertEquals(items, Energy.arrange(items, monday, base, offset = 0, slotMinutes = 45), "no peak: hardest first")
        assertEquals(
            listOf("easy", "medium", "hard"),
            Energy.arrange(items, monday, base.copy(peak = Peak.EVENING), offset = 0, slotMinutes = 45),
            "evening peak: warm up first, hardest inside the peak",
        )
        assertEquals(
            listOf("hard", "medium", "easy"),
            Energy.arrange(items, monday, base.copy(peak = Peak.MORNING), offset = 0, slotMinutes = 45),
            "morning peak already passed: hardest as early as possible",
        )
        // Saturday uses the weekend start (10:00), inside a morning peak: hardest first.
        val weekend = base.copy(peak = Peak.MORNING, weekendStartMinute = 10 * 60)
        assertEquals(items, Energy.arrange(items, monday + 5, weekend, offset = 0, slotMinutes = 45))
    }

    @Test
    fun `peak only reorders a day, never changes what is planned`() {
        val subjects = designSubjects(monday)
        val plain = Rules()
        val peaked = Rules(peak = Peak.EVENING, weekdayStartMinute = 15 * 60)
        val a = Planner.plan(subjects, Planner.window(monday, plain), plain)
        val b = Planner.plan(subjects, Planner.window(monday, peaked), peaked)
        assertEquals(a.allocation, b.allocation)
        for (d in monday until monday + 7) {
            assertEquals(
                a.sessions.filter { it.day == d }.map { it.subjectId }.toSet(),
                b.sessions.filter { it.day == d }.map { it.subjectId }.toSet(),
            )
        }
        val day0 = b.sessions.filter { it.day == monday }
        assertEquals(Role.MUST_REVISE, day0.last().role, "with an evening peak the must-revise session comes last: $day0")
    }
}
