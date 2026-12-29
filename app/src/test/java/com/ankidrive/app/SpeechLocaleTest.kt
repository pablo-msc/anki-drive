package com.ankidrive.app.service

import android.speech.tts.TextToSpeech
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechLocaleTest {

    private val asked = mutableListOf<Locale>()

    private fun choose(vararg results: Pair<Locale, Int>): Locale {
        val known = results.toMap()
        return SpeechLocale.choose(Locale.FRANCE) {
            asked += it
            known[it] ?: TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    @Test
    fun `Australian voice is used when the phone has one`() {
        assertEquals(SpeechLocale.AUSTRALIAN, choose(SpeechLocale.AUSTRALIAN to TextToSpeech.LANG_COUNTRY_AVAILABLE))
        assertEquals(listOf(SpeechLocale.AUSTRALIAN), asked)
    }

    @Test
    fun `English without an Australian accent falls back to British`() {
        assertEquals(
            Locale.UK,
            choose(
                SpeechLocale.AUSTRALIAN to TextToSpeech.LANG_AVAILABLE,
                Locale.UK to TextToSpeech.LANG_COUNTRY_AVAILABLE
            )
        )
    }

    @Test
    fun `American, then the phone's language, are the last resorts`() {
        assertEquals(
            Locale.US,
            choose(SpeechLocale.AUSTRALIAN to TextToSpeech.LANG_MISSING_DATA, Locale.US to TextToSpeech.LANG_AVAILABLE)
        )
        asked.clear()
        assertEquals(Locale.FRANCE, choose())
        assertEquals(listOf(SpeechLocale.AUSTRALIAN, Locale.UK, Locale.US, Locale.FRANCE), asked)
    }
}
