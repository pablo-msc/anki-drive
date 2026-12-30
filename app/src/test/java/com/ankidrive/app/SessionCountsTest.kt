package com.ankidrive.app

import com.ankidrive.app.session.DriveSessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionCountsTest {

    private val state = DriveSessionState(reviewedCount = 12, skippedCount = 3, remainingCount = 45)

    @Test
    fun showsRemainingNextToReviewed() {
        assertEquals("Reviewed: 12 | Remaining: 45\nSkipped: 3", state.phoneStats)
        assertEquals("12 done \u2022 45 left", state.carStats)
    }

    @Test
    fun unknownCountIsNotShownAsZero() {
        val unknown = DriveSessionState()
        assertEquals("Reviewed: 0 | Remaining: \u2013\nSkipped: 0", unknown.phoneStats)
        assertEquals("0 done", unknown.carStats)
        assertNull(unknown.remainingAfterCard())
        assertNull(unknown.remainingWithCard(null))
    }

    @Test
    fun ankiDroidCountReplacesTheEstimate() {
        // A card graded Again comes back, so the count does not go down.
        val graded = state.copy(remainingCount = state.remainingAfterCard())
        assertEquals(44, graded.remainingCount)
        assertEquals(45, graded.remainingWithCard(45))
        assertEquals(44, graded.remainingWithCard(null))
    }

    @Test
    fun cardsSetAsideLeaveTheCount() {
        assertEquals(43, state.remainingAfterCards(2))
        assertEquals(45, state.remainingAfterCards(0))
        assertNull(state.copy(remainingCount = 1).remainingAfterCards(1))
        assertNull(DriveSessionState().remainingAfterCards(1))
    }

    @Test
    fun cardOnScreenIsAlwaysCounted() {
        assertEquals(1, state.remainingWithCard(0))
        assertNull(state.copy(remainingCount = 0).remainingWithCard(null))
        assertEquals(0, state.copy(remainingCount = 0).remainingAfterCard())
    }
}
