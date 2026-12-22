package com.retainwise

/**
 * What happened to a survey. The same events as the widget's `retainwise:*` DOM events:
 * shown, answered (an answer was saved), completed (the last answer was saved), thanks (the thank-you step is on
 * screen) and closed (the survey went away; [completed] says whether it was finished).
 */
class RetainwiseEvent(
    val type: Type,
    val surveyId: String,
    /** For ANSWERED and COMPLETED: the response id the answers were saved under. */
    val responseId: String? = null,
    /** For CLOSED: whether the person finished the survey. */
    val completed: Boolean? = null,
) {
    enum class Type { SHOWN, ANSWERED, COMPLETED, THANKS, CLOSED }

    override fun toString(): String =
        "RetainwiseEvent(type=$type, surveyId=$surveyId, responseId=$responseId, completed=$completed)"
}

/** Receives [RetainwiseEvent]s on the main thread. Add one with `Retainwise.addListener`. */
fun interface RetainwiseListener {
    fun onEvent(event: RetainwiseEvent)
}
