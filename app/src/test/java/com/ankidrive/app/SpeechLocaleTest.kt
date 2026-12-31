package com.ankidrive.app

import android.speech.tts.TextToSpeech
import com.ankidrive.app.service.SpeechLocale
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechLocaleTest {

    private fun choose(vararg results: Pair<Locale, Int>): Locale =
        SpeechLocale.choose(Locale.FRANCE) { results.toMap()[it] ?: TextToSpeech.LANG_NOT_SUPPORTED }

    @Test
    fun prefersBrazilThenPortugalThenPhone() {
        assertEquals(SpeechLocale.BRAZILIAN, choose(SpeechLocale.BRAZILIAN to TextToSpeech.LANG_COUNTRY_AVAILABLE))
        assertEquals(SpeechLocale.PORTUGUESE, choose(SpeechLocale.PORTUGUESE to TextToSpeech.LANG_COUNTRY_AVAILABLE))
        assertEquals(Locale.FRANCE, choose())
    }
}
