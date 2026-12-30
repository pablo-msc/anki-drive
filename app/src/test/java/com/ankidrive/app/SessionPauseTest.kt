package com.ankidrive.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import com.ankidrive.app.anki.AnkiContract
import com.ankidrive.app.log.EventLog
import com.ankidrive.app.log.LogLevel
import com.ankidrive.app.service.AnkiDriveService
import com.ankidrive.app.session.AppPrefs
import com.ankidrive.app.session.CardSide
import com.ankidrive.app.session.DriveSessionState
import com.ankidrive.app.session.SessionStateStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowTextToSpeech
import org.robolectric.util.ReflectionHelpers
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Runs the real service against a simulated AnkiDroid: pauses during a load, repeated presses, the count, no presses, and Extra. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = AnkiDriveApp::class, shadows = [SessionPauseTest.SpeakingTts::class])
class SessionPauseTest {

    /** An engine that can be busy, which Robolectric's own shadow does not simulate. */
    @Implements(TextToSpeech::class)
    class SpeakingTts : ShadowTextToSpeech() {
        @Implementation
        fun isSpeaking(): Boolean = speaking

        /** The shadow reports the start and the end of a text through this. */
        override fun getUtteranceProgressListener(): UtteranceProgressListener? {
            val listener = super.getUtteranceProgressListener() ?: return null
            return object : UtteranceProgressListener() {
                override fun onStart(id: String?) = listener.onStart(id)
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) = Unit
                override fun onDone(id: String?) {
                    if (holdBack) held += listener to id!! else listener.onDone(id)
                }
            }
        }

        companion object {
            @Volatile
            var holdBack = false
            val held = CopyOnWriteArrayList<Pair<UtteranceProgressListener, String>>()

            @Volatile
            var speaking = false
        }
    }

    /** Holds [CARDS]. [countGate] holds back the count, and [gate] holds back the answer to "which card is next?". */
    class FakeAnkiDroid : ContentProvider() {
        override fun onCreate() = true

        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? =
            when (uri.pathSegments[0]) {
                // As in AnkiDroid: only the columns asked for, and no value for an unknown name.
                "decks" -> (projection.also { if (it != null) countGate?.await(5, TimeUnit.SECONDS) } ?: arrayOf("deck_name", "deck_id", "deck_count")).let { columns ->
                    MatrixCursor(columns).apply {
                        addRow(columns.map { name ->
                            when (name) {
                                "deck_id" -> DECK
                                "deck_name" -> "Med::Primary::10 Acid-Base"
                                "deck_count" -> "[1,${queue.size},$newCards]"
                                else -> null
                            }
                        })
                    }
                }
                "schedule" -> {
                    gate?.await(5, TimeUnit.SECONDS)
                    MatrixCursor(arrayOf("note_id", "ord", "button_count")).apply {
                        queue.firstOrNull()?.let { addRow(arrayOf<Any>(it, 0, 4)) }
                    }
                }
                "notes" -> uri.pathSegments[1].let { id ->
                    MatrixCursor(arrayOf("flds", "mid")).apply {
                        addRow(arrayOf<Any>(CARDS.getValue(id.toLong()) + "\u001f$extra\u001fSource: not read", NOTE_TYPE))
                    }
                }
                "models" -> fieldNames?.let { MatrixCursor(arrayOf("field_names")).apply { addRow(arrayOf<Any>(it)) } }
                else -> null
            }

        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?): Int {
            val note = values!!.getAsLong(AnkiContract.ReviewInfo.NOTE_ID)
            changes += (if (values.containsKey(AnkiContract.ReviewInfo.BURY)) "bury" else "grade") + " $note"
            values.getAsInteger(AnkiContract.ReviewInfo.EASE)?.let { grades += "grade $note ease $it" }
            queue.remove(note)
            return 1
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0

        companion object {
            val queue = CopyOnWriteArrayList<Long>()
            val changes = CopyOnWriteArrayList<String>()
            val grades = CopyOnWriteArrayList<String>()

            @Volatile
            var gate: CountDownLatch? = null

            @Volatile
            var countGate: CountDownLatch? = null

            @Volatile
            var newCards = 20

            /** The Extra field of each card. */
            @Volatile
            var extra = ""

            /** Null: AnkiDroid gives no answer. */
            @Volatile
            var fieldNames: String? = FIELD_NAMES
        }
    }

    private lateinit var controller: ServiceController<AnkiDriveService>
    private lateinit var service: AnkiDriveService
    private lateinit var controls: MediaSessionCompat.Callback
    private val state get() = SessionStateStore.state.value

    @Before
    fun startSession() {
        FakeAnkiDroid.queue.clear()
        FakeAnkiDroid.queue.addAll(listOf(1L, 2L, 3L))
        FakeAnkiDroid.changes.clear()
        FakeAnkiDroid.grades.clear()
        SpeakingTts.held.clear()
        FakeAnkiDroid.gate = null
        FakeAnkiDroid.countGate = null
        FakeAnkiDroid.newCards = 20
        FakeAnkiDroid.extra = ""
        FakeAnkiDroid.fieldNames = FIELD_NAMES
        SpeakingTts.speaking = false
        SessionStateStore.update { DriveSessionState() }

        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(AnkiContract.PERMISSION)
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = AnkiContract.ANKIDROID_PACKAGE
            applicationInfo = ApplicationInfo().apply { packageName = AnkiContract.ANKIDROID_PACKAGE }
        })
        Robolectric.buildContentProvider(FakeAnkiDroid::class.java).create(AnkiContract.AUTHORITY)

        controller = Robolectric.buildService(AnkiDriveService::class.java).create()
        service = controller.get()
        controls = privateField(service, "sessionCallback")
        tts().onInitListener.onInit(TextToSpeech.SUCCESS)
        press { onPlayFromMediaId("${AnkiDriveService.DECK_PREFIX}$DECK", null) }
        waitUntil("first card") { state.currentCard?.noteId == 1L }
    }

    @After
    fun endSession() {
        FakeAnkiDroid.gate?.countDown()
        FakeAnkiDroid.countGate?.countDown()
        controller.destroy()
    }

    @Test
    fun withoutPauseTheNextCardIsRead() {
        gradeAndHoldNextCard()
        loadNextCard()
        assertFalse(state.isPaused)
        assertEquals(SECOND_QUESTION, tts().lastSpokenText)
    }

    @Test
    fun remainingIsLearningPlusReviewPlusNew() {
        assertEquals(1 + 3 + 20, state.remainingCount)
        gradeAndHoldNextCard()
        loadNextCard()
        assertEquals(1 + 2 + 20, state.remainingCount)
        assertEquals("Reviewed: 1 | Remaining: 23\nSkipped: 0", state.phoneStats)
    }

    @Test
    fun theQuestionDoesNotWaitForTheCount() {
        val gate = holdCountOfSecondCard()
        assertEquals(SECOND_QUESTION, tts().lastSpokenText)
        assertEquals("calculated", 1 + 2 + 20, state.remainingCount)
        // The controls work too while AnkiDroid counts.
        press { onSkipToNext() }
        assertEquals(CardSide.ANSWER, state.side)
        gate.countDown()
        waitUntil("count") { state.remainingCount == 1 + 2 + 15 }
        assertEquals(CardSide.ANSWER, state.side)
        assertTrue(carLine(), carLine().endsWith("1 done \u2022 18 left"))
    }

    @Test
    fun aLateCountDoesNotReplaceTheCountOfALaterCard() {
        val gate = holdCountOfSecondCard()
        press { onSkipToNext() }
        FakeAnkiDroid.countGate = null
        FakeAnkiDroid.newCards = 10
        press { onSkipToNext() }
        waitUntil("count of third card") { state.currentCard?.noteId == 3L && state.remainingCount == 1 + 1 + 10 }
        FakeAnkiDroid.newCards = 5
        gate.countDown()
        Thread.sleep(100)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1 + 1 + 10, state.remainingCount)
    }

    @Test
    fun aSkippedCardLeavesTheCountAtOnce() {
        val gate = CountDownLatch(1)
        FakeAnkiDroid.countGate = gate
        press { onCustomAction(AnkiDriveService.ACTION_SKIP, null) }
        waitUntil("next card") { state.currentCard?.noteId == 2L }
        assertEquals(1 + 2 + 20, state.remainingCount)
    }

    @Test
    fun pausesAfterTenMinutesWithNoPress() {
        press { onSkipToNext() } // The answer is shown: the next Next would grade.
        idleFor(IDLE_MS - 1000)
        assertFalse(state.isPaused)
        idleFor(1000)
        assertTrue(state.isPaused)
        assertTrue(state.statusMessage, state.statusMessage.startsWith("Paused after 10 minutes"))

        tts().clearLastSpokenText()
        press { onSkipToNext() }
        assertFalse(state.isPaused)
        assertEquals(1L, state.currentCard?.noteId)
        assertEquals(CardSide.ANSWER, state.side)
        assertTrue(tts().lastSpokenText, tts().lastSpokenText.startsWith("7.35 to 7.45"))
        assertEquals(emptyList<String>(), FakeAnkiDroid.changes.toList())

        idleFor(IDLE_MS)
        assertTrue("the time starts again after the press", state.isPaused)
    }

    @Test
    fun everyPressStartsTheTimeAgain() {
        idleFor(IDLE_MS - 5000)
        press { onSkipToPrevious() }
        idleFor(IDLE_MS - 5000)
        assertFalse(state.isPaused)
        press { onSkipToNext() }
        idleFor(100)
        controls.onSkipToNext() // ignored as a double press, but somebody is there
        idleFor(IDLE_MS - 50)
        assertFalse(state.isPaused)
        idleFor(50)
        assertTrue(state.isPaused)
    }

    @Test
    fun theAutomaticPauseDoesNotCutOffSpeech() {
        SpeakingTts.speaking = true
        idleFor(IDLE_MS + 20_000)
        assertFalse(state.isPaused)
        SpeakingTts.speaking = false
        idleFor(5000)
        assertTrue(state.isPaused)
    }

    @Test
    fun aLongCallIsNotCountedAsNoPress() {
        val focus = privateField<AudioManager.OnAudioFocusChangeListener>(service, "focusChangeListener")
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        idleFor(2 * IDLE_MS)
        assertFalse(state.isPaused)
        tts().clearLastSpokenText()
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        idleFor(IDLE_MS - 5000)
        assertFalse(state.isPaused)
        assertEquals("What is the normal range of arterial pH?", tts().lastSpokenText)
        idleFor(10_000)
        assertTrue(state.isPaused)
    }

    @Test
    fun aClosedSessionStaysClosed() {
        press { onCustomAction(AnkiDriveService.ACTION_CLOSE, null) }
        val closed = state
        idleFor(2 * IDLE_MS)
        assertEquals(closed, state)
    }

    @Test
    fun pauseDuringLoadStaysPaused() {
        gradeAndHoldNextCard()
        pause()
        loadNextCard()
        assertTrue(state.isPaused)
        assertEquals(CardSide.QUESTION, state.side)
        assertNull(tts().lastSpokenText)
        assertEquals(listOf("grade 1"), FakeAnkiDroid.changes.toList())
        assertEquals(1, state.reviewedCount)

        press { onPlay() }
        assertFalse(state.isPaused)
        assertEquals(SECOND_QUESTION, tts().lastSpokenText)
    }

    @Test
    fun playDuringLoadTakesBackThePause() {
        gradeAndHoldNextCard()
        pause()
        press { onPlay() }
        assertFalse(state.isPaused)
        assertNull("the graded card must not be read again", tts().lastSpokenText)
        loadNextCard()
        assertFalse(state.isPaused)
        assertEquals(SECOND_QUESTION, tts().lastSpokenText)
    }

    @Test
    fun callDuringLoadPausesAndPlayContinuesAfterIt() {
        gradeAndHoldNextCard()
        privateField<AudioManager.OnAudioFocusChangeListener>(service, "focusChangeListener")
            .onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        waitUntil("pause") { state.isPaused }
        audio().setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        loadNextCard()
        assertTrue(state.isPaused)
        assertNull(tts().lastSpokenText)

        audio().setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        press { onPlay() }
        assertEquals(SECOND_QUESTION, tts().lastSpokenText)
    }

    @Test
    fun refusedAudioLeavesTheNextCardPaused() {
        pause()
        FakeAnkiDroid.gate = CountDownLatch(1)
        tts().clearLastSpokenText()
        audio().setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        press { onCustomAction(AnkiDriveService.ACTION_SKIP, null) }
        loadNextCard()
        assertTrue(state.isPaused)
        assertNull(tts().lastSpokenText)
    }

    @Test
    fun skipWhilePausedStillReadsTheNextCard() {
        pause()
        tts().clearLastSpokenText()
        press { onCustomAction(AnkiDriveService.ACTION_SKIP, null) }
        waitUntil("next card") { state.currentCard?.noteId == 2L }
        assertFalse(state.isPaused)
        assertEquals(SECOND_QUESTION, tts().lastSpokenText)
    }

    @Test
    fun pauseBeforeTheDeckIsCompleteIsSilent() {
        FakeAnkiDroid.queue.removeAll(listOf(2L, 3L))
        gradeAndHoldNextCard()
        pause()
        FakeAnkiDroid.gate!!.countDown()
        waitUntil("deck complete") { !state.isActive }
        assertNull(tts().lastSpokenText)
        assertTrue(state.statusMessage.startsWith("Deck complete"))
    }

    @Test
    fun debugLogShowsTheSessionWithoutCardText() {
        val app = RuntimeEnvironment.getApplication()
        EventLog.clear(app)
        AppPrefs(app).logLevel = LogLevel.DEBUG.prefValue
        gradeAndHoldNextCard()
        loadNextCard()
        val log = EventLog.read(app).joinToString("\n")
        assertTrue(log, log.contains("INFO grade ease=3 note=1"))
        assertTrue(log, log.contains("DEBUG input"))
        for (text in listOf("arterial", "plasma", "nmol")) assertFalse(log, log.contains(text))
    }

    @Test
    fun doublePressShowsTheAnswerButDoesNotGradeIt() {
        press { onSkipToNext() }
        pressAfter(500) { onSkipToNext() }
        // Another control, and the phone's Good button, are ignored too.
        pressAfter(500) { onSkipToPrevious() }
        pressAfter(400) { onCustomAction(AnkiDriveService.ACTION_GRADE, Bundle().apply { putInt(AnkiDriveService.EXTRA_EASE, 3) }) }
        assertEquals(CardSide.ANSWER, state.side)
        assertEquals(emptyList<String>(), FakeAnkiDroid.changes.toList())

        // 1.5 seconds after the first press: the ignored presses did not make the time longer.
        pressAfter(100) { onSkipToNext() }
        waitUntil("next card") { state.currentCard?.noteId == 2L }
        assertEquals(listOf("grade 1"), FakeAnkiDroid.changes.toList())
    }

    @Test
    fun theSettingChangesTheTimeAtOnce() {
        AppPrefs(service).repeatPressMs = 3000
        press { onSkipToNext() }
        assertEquals("2 seconds after the start press", CardSide.QUESTION, state.side)
        pressAfter(1000) { onSkipToNext() }
        assertEquals(CardSide.ANSWER, state.side)

        AppPrefs(service).repeatPressMs = 400
        pressAfter(399) { onSkipToNext() }
        assertEquals(emptyList<String>(), FakeAnkiDroid.changes.toList())
        pressAfter(1) { onSkipToNext() }
        waitUntil("next card") { state.currentCard?.noteId == 2L }
    }

    @Test
    fun pauseAndCloseAreNeverIgnored() {
        press { onSkipToNext() }
        pressAfter(10) { onCustomAction(AnkiDriveService.ACTION_STOP_SESSION, null) }
        assertTrue(state.isPaused)
        // The phone's Pause button becomes Resume: its second press must not resume.
        pressAfter(300) { onPlay() }
        assertTrue(state.isPaused)
        press { onPlay() }
        assertFalse(state.isPaused)
        pressAfter(10) { onStop() }
        assertTrue(state.isPaused)
        pressAfter(10) { onCustomAction(AnkiDriveService.ACTION_CLOSE, null) }
        assertTrue(state.isClosed)
    }

    @Test
    fun ignoredPressIsInTheDebugLog() {
        val app = RuntimeEnvironment.getApplication()
        EventLog.clear(app)
        AppPrefs(app).logLevel = LogLevel.DEBUG.prefValue
        press { onSkipToNext() }
        pressAfter(500) { onSkipToNext() }
        val log = EventLog.read(app).joinToString("\n")
        assertTrue(log, log.contains("input 'next' IGNORED: 500ms after the last press, minimum 1500ms"))
    }

    @Test
    fun extraIsReadOnlyOnRequest() {
        loadSecondCardWith("The notes attribute it to the <b>parasternal</b> intercostals.")
        assertEquals("Replay", firstIcon())
        press { onCustomAction(AnkiDriveService.ACTION_NEXT_PART, null) }
        assertEquals("the question must not give the answer away", CardSide.QUESTION, state.side)
        assertEquals(SECOND_QUESTION, tts().lastSpokenText)

        press { onSkipToNext() }
        assertEquals("40 nanomoles per litre", tts().lastSpokenText)
        assertEquals("Extra", firstIcon())

        press { onCustomAction(AnkiDriveService.ACTION_NEXT_PART, null) }
        assertEquals(EXTRA_SPEECH, tts().lastSpokenText)
        assertTrue(carLine(), carLine().startsWith("EXTRA"))
        assertEquals("Answer", firstIcon())

        // Play repeats the text that was read last, also after a pause and after a navigation prompt.
        tts().clearLastSpokenText()
        press { onPlay() }
        assertEquals(EXTRA_SPEECH, tts().lastSpokenText)
        pause()
        tts().clearLastSpokenText()
        press { onPlay() }
        assertEquals(EXTRA_SPEECH, tts().lastSpokenText)
        tts().clearLastSpokenText()
        val focus = privateField<AudioManager.OnAudioFocusChangeListener>(service, "focusChangeListener")
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        focus.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(EXTRA_SPEECH, tts().lastSpokenText)

        press { onCustomAction(AnkiDriveService.ACTION_NEXT_PART, null) }
        assertEquals("40 nanomoles per litre", tts().lastSpokenText)
    }

    @Test
    fun aCardCanBeGradedFromItsExtra() {
        loadSecondCardWith("Text")
        press { onSkipToNext() }
        press { onCustomAction(AnkiDriveService.ACTION_NEXT_PART, null) }
        press { onSkipToNext() }
        waitUntil("third card") { state.currentCard?.noteId == 3L }
        assertEquals(listOf("grade 1", "grade 2"), FakeAnkiDroid.changes.toList())
        press { onSkipToNext() }
        assertEquals("the next card starts with its answer", "Answer", state.shownPart?.label)
    }

    @Test
    fun aLongExtraIsReadSectionBySection() {
        loadSecondCardWith(LONG_EXTRA)
        press { onSkipToNext() }
        assertEquals("Extra", firstIcon())
        engineIsSlow {
            press { onCustomAction(AnkiDriveService.ACTION_NEXT_PART, null) }
            assertEquals("Extra 1/3", state.shownPart?.label)
            assertTrue(tts().lastSpokenText.toString().startsWith("Bicarbonate."))
            assertEquals("Next section", firstIcon())

            finishSpeech()
            assertEquals("the next section needs no press", "Extra 2/3", state.shownPart?.label)
            assertEquals("Carbamino. See the diagram on your phone.", tts().lastSpokenText)

            // A pause does not end the section, and Play starts the same one again.
            pause()
            finishSpeech()
            assertEquals("Extra 2/3", state.shownPart?.label)
            tts().clearLastSpokenText()
            press { onPlay() }
            assertEquals("Carbamino. See the diagram on your phone.", tts().lastSpokenText)

            press { onCustomAction(AnkiDriveService.ACTION_NEXT_PART, null) }
            assertEquals("a press goes to the next section", "Extra 3/3", state.shownPart?.label)
            assertEquals("Answer", firstIcon())
            finishSpeech()
            assertEquals("nothing follows the last section", "Extra 3/3", state.shownPart?.label)

            press { onCustomAction(AnkiDriveService.ACTION_NEXT_PART, null) }
            assertEquals("40 nanomoles per litre", tts().lastSpokenText)
            finishSpeech()
            assertEquals("Extra starts only with a press", "Answer", state.shownPart?.label)
        }
        assertEquals("a picture in Extra does not bury the card", listOf("grade 1"), FakeAnkiDroid.changes.toList())
    }

    @Test
    fun backAndSkipStillGradeDuringALongExtra() {
        loadSecondCardWith(LONG_EXTRA)
        press { onSkipToNext() }
        engineIsSlow {
            press { onCustomAction(AnkiDriveService.ACTION_NEXT_PART, null) }
            finishSpeech()
            assertEquals("Extra 2/3", state.shownPart?.label)
            press { onSkipToPrevious() }
            waitUntil("third card") { state.currentCard?.noteId == 3L }
            finishSpeech()
            assertEquals(CardSide.QUESTION, state.side)
        }
        assertEquals(listOf("grade 1 ease 3", "grade 2 ease 1"), FakeAnkiDroid.grades.toList())
    }

    @Test
    fun anUnreadableEquationTakesOnlyItsOwnSectionAway() {
        loadSecondCardWith(LONG_EXTRA.replace("Henry's law", """\\(\begin{matrix}a & b\end{matrix}\\)"""))
        press { onSkipToNext() }
        val speech = state.currentCard!!.moreParts.map { it.speech }
        assertEquals(3, speech.size)
        assertEquals("Dissolved. This section has an equation. See it on your phone.", speech[2])
    }

    @Test
    fun noExtraButtonIfThereIsNothingToRead() {
        // A card of the primary deck that has only a picture with its caption.
        loadSecondCardWith(
            "<img src=\"anzca_c04_kp_30_5_msfp.png\" style=\"max-width:100%;background:#fff;\"><br>" +
                "<span style=\"font-size:0.8em;\">Kam &amp; Power, Fig 30.5: Effect of mean systemic filling pressure.</span>"
        )
        assertEquals("a picture in Extra does not bury the card", listOf("grade 1"), FakeAnkiDroid.changes.toList())
        assertNoExtra()
    }

    @Test
    fun anEquationInExtraThatCannotBeReadDoesNotBuryTheCard() {
        loadSecondCardWith("""\(\begin{matrix}a & b\end{matrix}\)""")
        assertEquals(listOf("grade 1"), FakeAnkiDroid.changes.toList())
        assertNoExtra()
    }

    @Test
    fun aThirdFieldWithADifferentNameIsNotExtra() {
        FakeAnkiDroid.fieldNames = "Front\u001fBack\u001fNotes\u001fSource"
        loadSecondCardWith("Text")
        assertNoExtra()
    }

    @Test
    fun noFieldNamesOnlyMeansNoExtra() {
        FakeAnkiDroid.fieldNames = null
        loadSecondCardWith("Text")
        assertNoExtra()
    }

    @Test
    fun theCarShowsTheShortDeckName() {
        assertEquals("10 Acid-Base", state.deckName)
        assertTrue(carLine(), carLine().startsWith("QUESTION \u2022 10 Acid-Base \u2022"))
    }

    /** Robolectric's engine says at once that a text is finished; here only [finishSpeech] says it. */
    private fun engineIsSlow(block: () -> Unit) {
        SpeakingTts.holdBack = true
        try {
            block()
        } finally {
            SpeakingTts.holdBack = false
        }
    }

    /** Also sends the end of texts that were stopped or replaced, as a slow engine can do. */
    private fun finishSpeech() {
        val ended = SpeakingTts.held.toList()
        SpeakingTts.held.clear()
        ended.forEach { (listener, id) -> listener.onDone(id) }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun assertNoExtra() {
        press { onSkipToNext() }
        assertEquals("Replay", firstIcon())
        press { onCustomAction(AnkiDriveService.ACTION_NEXT_PART, null) }
        assertEquals("Answer", state.shownPart?.label)
    }

    /** Grades the first card (which has no Extra); the second card then has [extra]. */
    private fun loadSecondCardWith(extra: String) {
        FakeAnkiDroid.extra = extra
        // The names of the first card's note type are already known: forget them.
        privateField<MutableMap<Long, List<String>>>(privateField(service, "repository"), "fieldNames").clear()
        press { onSkipToNext() }
        press { onSkipToNext() }
        waitUntil("second card") { state.currentCard?.noteId == 2L }
    }

    /** The first of the app's own icons in the car. */
    private fun firstIcon(): String {
        val session = privateField<Any>(privateField(service, "mediaSession"), "mImpl")
        return ReflectionHelpers.getField<PlaybackStateCompat>(session, "mPlaybackState").customActions.first().name.toString()
    }

    /** Grades the first card "Good"; the second card is then read, but AnkiDroid still counts. */
    private fun holdCountOfSecondCard(): CountDownLatch {
        press { onSkipToNext() }
        val gate = CountDownLatch(1)
        FakeAnkiDroid.countGate = gate
        FakeAnkiDroid.newCards = 15
        tts().clearLastSpokenText()
        press { onSkipToNext() }
        waitUntil("next card") { state.currentCard?.noteId == 2L }
        return gate
    }

    private fun idleFor(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** The small line that the car got. Robolectric does not send it on to a controller. */
    private fun carLine(): String {
        val session = privateField<Any>(privateField(service, "mediaSession"), "mImpl")
        return ReflectionHelpers.getField<MediaMetadataCompat>(session, "mMetadata").getString(MediaMetadataCompat.METADATA_KEY_ALBUM)
    }

    private fun gradeAndHoldNextCard() {
        press { onSkipToNext() }
        FakeAnkiDroid.gate = CountDownLatch(1)
        tts().clearLastSpokenText()
        press { onSkipToNext() }
    }

    private fun loadNextCard() {
        FakeAnkiDroid.gate!!.countDown()
        waitUntil("next card") { state.currentCard?.noteId == 2L }
    }

    private fun pause() = press { onCustomAction(AnkiDriveService.ACTION_STOP_SESSION, null) }

    private fun press(control: MediaSessionCompat.Callback.() -> Unit) {
        pressAfter(2000, control) // past the double-press filter
    }

    private fun pressAfter(ms: Long, control: MediaSessionCompat.Callback.() -> Unit) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(ms))
        controls.control()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            check(System.nanoTime() < end) { "Timed out: $what; $state" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun audio() = shadowOf(service.getSystemService(Context.AUDIO_SERVICE) as AudioManager)

    private fun tts(): ShadowTextToSpeech = shadowOf(privateField<TextToSpeech>(privateField(service, "tts"), "tts"))

    @Suppress("UNCHECKED_CAST")
    private fun <T> privateField(owner: Any, name: String): T =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner) as T

    private companion object {
        const val DECK = 7L
        const val NOTE_TYPE = 9L
        const val FIELD_NAMES = "Question\u001fAnswer\u001fExtra\u001fSourceNote"
        const val EXTRA_SPEECH = "The notes attribute it to the parasternal intercostals."
        val LONG_EXTRA = "<ul><li><b>Bicarbonate</b><ul><li>" + "Carbonic anhydrase is in the red cell. ".repeat(20) + "</li></ul></li>" +
            "<li><b>Carbamino</b><br><img src=\"west_6-6.png\"><br><span class=\"cap\" style=\"font-size:13px\">Curves</span></li>" +
            "<li><b>Dissolved</b><ul><li>Henry's law</li></ul></li></ul>"
        const val IDLE_MS = AnkiDriveService.IDLE_PAUSE_MS

        /** Real cards of the ANZCA primary deck: Question and Answer. The tests add Extra and SourceNote. */
        val CARDS = mapOf(
            1L to "What is the normal range of arterial pH?\u001f7.35\u20137.45",
            2L to "What is the plasma hydrogen ion concentration at pH 7.4?\u001f40 nmol/L",
            3L to "Which buffer system accounts for more than 50% of the total buffering capacity of blood?\u001f" +
                "The bicarbonate (CO<sub>2</sub>\u2013HCO<sub>3</sub><sup>-</sup>) system"
        )
        const val SECOND_QUESTION = "What is the plasma hydrogen ion concentration at pH 7.4?"
    }
}
