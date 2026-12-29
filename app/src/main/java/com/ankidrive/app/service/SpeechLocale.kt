package com.ankidrive.app.service

import android.speech.tts.TextToSpeech
import java.util.Locale

/** Picks the accent of the default voice: Australian, else British, else American, else the phone's language. */
internal object SpeechLocale {

    val AUSTRALIAN: Locale = Locale.forLanguageTag("en-AU")

    /** [setLanguage] is [TextToSpeech.setLanguage]; returns the first locale the engine accepted. */
    fun choose(phoneDefault: Locale, setLanguage: (Locale) -> Int): Locale {
        // LANG_AVAILABLE alone means "English, but not this country", i.e. possibly another accent.
        for (locale in listOf(AUSTRALIAN, Locale.UK)) {
            if (setLanguage(locale) >= TextToSpeech.LANG_COUNTRY_AVAILABLE) return locale
        }
        if (setLanguage(Locale.US) >= TextToSpeech.LANG_AVAILABLE) return Locale.US
        setLanguage(phoneDefault)
        return phoneDefault
    }
}
