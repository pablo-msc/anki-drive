package com.ankidrive.app.session

import com.ankidrive.app.anki.CardPart
import com.ankidrive.app.anki.ReviewCard
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class CardSide {
    QUESTION,
    ANSWER
}

data class DriveSessionState(
    val isActive: Boolean = false,
    val isPaused: Boolean = false,
    val deckId: Long = -1L,
    val deckName: String = "",
    val currentCard: ReviewCard? = null,
    val side: CardSide = CardSide.QUESTION,
    /** Which of the card's answer parts is shown; 0 is the answer. Only used on the answer side. */
    val answerPart: Int = 0,
    val reviewedCount: Int = 0,
    val skippedCount: Int = 0,
    /** Cards still due today in the deck, with the current card; null while not known. */
    val remainingCount: Int? = null,
    val statusMessage: String = "Escolha um baralho e toque em Iniciar (ou escolha no Android Auto).",
    val ttsSpeed: Float = 1.1f,
    val skipImages: Boolean = true,
    val skipEquations: Boolean = false,
    val keepScreenOn: Boolean = false,
    val lastError: String? = null,
    /** The user pressed Close: nothing but an explicit deck start may begin a session. */
    val isClosed: Boolean = false
) {
    /** The text that is on the screen, and that Play and Replay read. */
    val shownPart: CardPart?
        get() = currentCard?.let { if (side == CardSide.QUESTION) it.question else it.answerParts[answerPart] }

    private val nextPartIndex: Int
        get() = if (currentCard == null || side == CardSide.QUESTION) 0 else (answerPart + 1) % currentCard.answerParts.size

    /** What the "next part" button reads; after the last part, the answer again. Null if there is only an answer. */
    val nextPart: CardPart?
        get() = currentCard?.takeIf { side == CardSide.ANSWER && it.moreParts.isNotEmpty() }?.answerParts?.get(nextPartIndex)

    fun withNextPart(): DriveSessionState = copy(answerPart = nextPartIndex)

    /** The counts on the phone screen. Skipped is on its own line so that long counts fit. */
    val phoneStats: String
        get() = "Revisados: $reviewedCount | Restantes: ${remainingCount ?: "\u2013"}\nPulados: $skippedCount"

    /** The counts on the small line of the car screen. */
    val carStats: String
        get() = "$reviewedCount feitos" + (remainingCount?.let { " \u2022 faltam $it" } ?: "")

    /** One card left the queue. AnkiDroid's own count replaces this after the next card loads. */
    fun remainingAfterCard(): Int? = remainingCount?.let { (it - 1).coerceAtLeast(0) }

    /** The count to show with a new card, before AnkiDroid's own count comes: [setAside] cards were buried. */
    fun remainingAfterCards(setAside: Int): Int? = remainingCount?.minus(setAside)?.takeIf { it > 0 }

    /**
     * The count to show with a card on screen: [counted] from AnkiDroid, or the last known count if
     * AnkiDroid gave none. The card on screen is always one of the remaining cards, so a last known
     * count of 0 is wrong: then the count is not known.
     */
    fun remainingWithCard(counted: Int?): Int? = counted?.coerceAtLeast(1) ?: remainingCount?.takeIf { it > 0 }
}

object SessionStateStore {
    private val _state = MutableStateFlow(DriveSessionState())
    val state: StateFlow<DriveSessionState> = _state.asStateFlow()

    fun update(transform: (DriveSessionState) -> DriveSessionState) {
        _state.update(transform)
    }
}
