package app.tempo.ui

import app.tempo.planner.Why

/**
 * A tiny, concrete first action for a session: the hardest part of studying is starting.
 *
 * These are fixed, proven revision actions rather than generated text, so they are never wrong
 * or vague. The session's reason picks a fitting first suggestion; "Another" rotates through the
 * general list and the student's own steps.
 */
object StarterSteps {
    const val MAX_CUSTOM = 20
    const val MAX_LENGTH = 120

    private val forReason: Map<Why, String> = mapOf(
        Why.SHAKY_RETURN to "Redo the question that felt shaky last time, without your notes.",
        Why.EXAM_TOMORROW to "Read your summary sheet once, then do one timed question.",
        Why.NEVER_STUDIED to "List this subject's topics and star the one you're least sure about.",
        Why.OVERDUE to "Write down everything you remember about one topic, then check your notes.",
    )

    val general: List<String> = listOf(
        "Write the 3 key formulas or facts from memory, then check them.",
        "Do question 1 of a past paper. Just question 1.",
        "Explain one topic out loud for 2 minutes, as if teaching it.",
        "Redo the last question you got wrong.",
        "Skim one topic, close your notes, and write 5 bullet points.",
        "Make 5 flashcards on the topic you understand least.",
        "Pick the past-paper question type you avoid and try one.",
    )

    /**
     * The step to show. [shuffle] is 0 for the first suggestion and goes up each time the student
     * taps "Another"; [sessionId] spreads different sessions across the list.
     */
    fun pick(why: Why, sessionId: Long, shuffle: Int, custom: List<String>): String {
        val specific = forReason[why]
        if (shuffle == 0 && specific != null) return specific
        val pool = custom + general
        val start = (sessionId % pool.size).toInt()
        val skip = if (specific != null) shuffle - 1 else shuffle
        return pool[(start + skip).mod(pool.size)]
    }

    /** Cleans a step the student typed: one line, trimmed, at most [MAX_LENGTH] characters. */
    fun clean(text: String): String = text.replace(Regex("\\s+"), " ").trim().take(MAX_LENGTH)
}
