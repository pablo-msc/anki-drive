package com.ankidrive.app

import com.ankidrive.app.anki.AnswerResult
import com.ankidrive.app.anki.GradeQueue
import com.ankidrive.app.anki.GradeSaver
import org.junit.Assert.assertEquals
import org.junit.Test

class GradeSaverTest {

    /**
     * Copies how AnkiDroid behaves: a query builds a queue and restores the selected deck, a change
     * of deck discards the queue, and a rejected grade still looks like a success.
     */
    private class FakeAnkiDroid(var selected: Long, var due: List<Pair<Long, Int>>) : GradeQueue {
        var decks = listOf(STUDY, OTHER)
        var responds = true
        var takesGrades = true
        var throwsOnGrade = false
        var buries = true
        val buried = mutableListOf<Pair<Long, Int>>()
        val saved = mutableListOf<Pair<Pair<Long, Int>, Int>>()
        private var builtQueue: List<Pair<Long, Int>>? = null

        override fun topCard(deckId: Long): Pair<Long, Int>? {
            if (!responds) return null
            val before = selected
            selectDeck(deckId)
            build()
            val top = builtQueue!!.firstOrNull() ?: (-1L to -1)
            selectDeck(before)
            return top
        }

        override fun selectedDeck(): Long? {
            build()
            return selected
        }

        override fun selectDeck(deckId: Long): Boolean {
            if (deckId !in decks) return false
            if (deckId != selected) builtQueue = null
            selected = deckId
            return true
        }

        override fun otherDeck(deckId: Long): Long? = decks.firstOrNull { it != deckId }

        override fun sendGrade(noteId: Long, cardOrd: Int, ease: Int, timeTakenMs: Long): Boolean {
            if (throwsOnGrade) throw IllegalStateException("AnkiDroid error")
            if (!takesGrades) return false
            val card = noteId to cardOrd
            if (builtQueue == null || builtQueue!!.firstOrNull() == card) saved += card to ease
            return true
        }

        override fun bury(noteId: Long, cardOrd: Int): Boolean {
            if (buries) buried += noteId to cardOrd
            return buries
        }

        private fun build() {
            if (builtQueue == null) builtQueue = if (selected == STUDY) due else emptyList()
        }
    }

    private fun FakeAnkiDroid.good(card: Pair<Long, Int>) =
        GradeSaver(this).save(STUDY, card.first, card.second, GOOD, 5_000L)

    @Test
    fun topCardIsSaved() {
        for (selected in listOf(STUDY, OTHER)) {
            val anki = FakeAnkiDroid(selected, listOf(SHOWN, LEARNING))
            assertEquals(AnswerResult.SAVED, anki.good(SHOWN))
            assertEquals(listOf(SHOWN to GOOD), anki.saved)
            assertEquals(selected, anki.selected)
        }
    }

    @Test
    fun gradeIsSavedWhenLearningCardMovedToTheTop() {
        for (selected in listOf(STUDY, OTHER)) {
            val anki = FakeAnkiDroid(selected, listOf(LEARNING, SHOWN))
            assertEquals(AnswerResult.SAVED, anki.good(SHOWN))
            assertEquals(listOf(SHOWN to GOOD), anki.saved)
            assertEquals("selected deck must be restored", selected, anki.selected)
        }
    }

    @Test
    fun gradeIsSavedWhenCardIsNoLongerQueued() {
        for (selected in listOf(STUDY, OTHER)) {
            for (due in listOf(emptyList(), listOf(LEARNING), listOf(SHOWN.first to 1))) {
                val anki = FakeAnkiDroid(selected, due)
                assertEquals(AnswerResult.SAVED, anki.good(SHOWN))
                assertEquals(listOf(SHOWN to GOOD), anki.saved)
                assertEquals(selected, anki.selected)
            }
        }
    }

    @Test
    fun cardIsBuriedWhenGradeCannotBeSaved() {
        val noAnswer = FakeAnkiDroid(OTHER, listOf(SHOWN)).apply { responds = false }
        val rejected = FakeAnkiDroid(OTHER, listOf(SHOWN)).apply { takesGrades = false }
        val throws = FakeAnkiDroid(OTHER, listOf(SHOWN)).apply { throwsOnGrade = true }
        val onlyDeck = FakeAnkiDroid(STUDY, listOf(LEARNING, SHOWN)).apply { decks = listOf(STUDY) }
        for (anki in listOf(noAnswer, rejected, throws, onlyDeck)) {
            assertEquals(AnswerResult.BURIED, anki.good(SHOWN))
            assertEquals(emptyList<Any>(), anki.saved)
            assertEquals(listOf(SHOWN), anki.buried)
        }
    }

    @Test
    fun savedCardIsNotBuried() {
        val anki = FakeAnkiDroid(OTHER, listOf(SHOWN))
        anki.good(SHOWN)
        assertEquals(emptyList<Any>(), anki.buried)
    }

    @Test
    fun failureIsReportedWhenBuryAlsoFails() {
        val anki = FakeAnkiDroid(OTHER, listOf(SHOWN)).apply { takesGrades = false; buries = false }
        assertEquals(AnswerResult.FAILED, anki.good(SHOWN))
    }

    private companion object {
        const val STUDY = 10L
        const val OTHER = 20L
        const val GOOD = 3
        val SHOWN = 100L to 0
        val LEARNING = 200L to 0
    }
}
