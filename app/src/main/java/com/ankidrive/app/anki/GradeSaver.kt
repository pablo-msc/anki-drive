package com.ankidrive.app.anki

/** The AnkiDroid calls that [GradeSaver] needs. An interface so the rules can be unit tested. */
interface GradeQueue {
    /** (noteId, cardOrd) of the first card in the queue for [deckId], (-1, -1) if empty; null on no response. */
    fun topCard(deckId: Long): Pair<Long, Int>?

    /** The deck selected in AnkiDroid, or null if unknown. */
    fun selectedDeck(): Long?

    fun selectDeck(deckId: Long): Boolean

    /** Any existing deck other than [deckId], or null if there is none. */
    fun otherDeck(deckId: Long): Long?

    /** Sends the grade. True only means that AnkiDroid took the call, not that it saved the grade. */
    fun sendGrade(noteId: Long, cardOrd: Int, ease: Int, timeTakenMs: Long): Boolean

    fun bury(noteId: Long, cardOrd: Int): Boolean
}

/** BURIED: the grade was not saved, so the card was buried until tomorrow. FAILED: neither worked. */
enum class AnswerResult { SAVED, BURIED, FAILED }

/**
 * Always saves the grade for the card that was read aloud, wherever it now is in the queue. The
 * caller then asks AnkiDroid for the next card.
 *
 * While a card is read, the step timer of a learning card can run out. AnkiDroid builds a new queue
 * for each query if its own selected deck is not the deck being reviewed, so that learning card is
 * then first. The grade must still be saved: dropping it made cards graded "Good" come back minutes
 * later.
 *
 * AnkiDroid checks the position of a card only while it holds a built queue, and it hides the
 * failure ("not at top of queue") from callers. Selecting a different deck discards the built queue,
 * after which it accepts a grade for any card. So we change the selected deck, send the grade, and
 * select the original deck again.
 *
 * If the grade can't be saved, the card is buried so that it does not come back today.
 */
class GradeSaver(private val queue: GradeQueue) {

    fun save(deckId: Long, noteId: Long, cardOrd: Int, ease: Int, timeTakenMs: Long): AnswerResult {
        val saved = runCatching { trySave(deckId, noteId, cardOrd, ease, timeTakenMs) }.getOrDefault(false)
        return when {
            saved -> AnswerResult.SAVED
            queue.bury(noteId, cardOrd) -> AnswerResult.BURIED
            else -> AnswerResult.FAILED
        }
    }

    private fun trySave(deckId: Long, noteId: Long, cardOrd: Int, ease: Int, timeTakenMs: Long): Boolean {
        val top = queue.topCard(deckId) ?: return false
        if (top == noteId to cardOrd) return queue.sendGrade(noteId, cardOrd, ease, timeTakenMs)

        val selected = queue.selectedDeck() ?: return false
        // Reading the selected deck builds its queue, so a real change of deck is always necessary.
        val temporary = (if (selected == deckId) queue.otherDeck(deckId) else deckId)
            ?: return false
        if (!queue.selectDeck(temporary)) return false
        try {
            return queue.sendGrade(noteId, cardOrd, ease, timeTakenMs)
        } finally {
            // The grade is already sent: a failure here must not make the caller send it again.
            runCatching { queue.selectDeck(selected) }
        }
    }
}
