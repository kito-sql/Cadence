package app.tempo

import app.tempo.planner.Why
import app.tempo.ui.StarterSteps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterStepsTest {
    @Test
    fun firstSuggestionFitsTheReason() {
        assertTrue(StarterSteps.pick(Why.SHAKY_RETURN, 7, 0, emptyList()).contains("shaky"))
        assertTrue(StarterSteps.pick(Why.EXAM_TOMORROW, 7, 0, emptyList()).contains("timed question"))
        assertTrue(StarterSteps.pick(Why.EXAM_SOON, 7, 0, emptyList()) in StarterSteps.general)
    }

    @Test
    fun anotherRotatesThroughEveryStepWithoutRepeats() {
        val custom = listOf("Open tutorial sheet 4")
        val pool = custom.size + StarterSteps.general.size
        val seen = (1..pool).map { StarterSteps.pick(Why.SHAKY_RETURN, 3, it, custom) }
        assertEquals(pool, seen.toSet().size)
        assertTrue(custom.first() in seen)
        assertNotEquals(seen[0], StarterSteps.pick(Why.SHAKY_RETURN, 3, 0, custom))
    }

    @Test
    fun differentSessionsStartAtDifferentSteps() {
        val a = StarterSteps.pick(Why.KEEP_WARM, 1, 0, emptyList())
        val b = StarterSteps.pick(Why.KEEP_WARM, 2, 0, emptyList())
        assertNotEquals(a, b)
    }

    @Test
    fun typedStepsAreCleaned() {
        assertEquals("Open sheet 4", StarterSteps.clean("  Open \n sheet   4 "))
        assertEquals(StarterSteps.MAX_LENGTH, StarterSteps.clean("x".repeat(500)).length)
    }
}
