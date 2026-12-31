package com.ankidrive.app.service

import android.speech.tts.TextToSpeech
import java.util.Locale

/** Escolhe o idioma da voz padrão: português do Brasil, senão de Portugal, senão o idioma do celular. */
internal object SpeechLocale {

    val BRAZILIAN: Locale = Locale.forLanguageTag("pt-BR")
    val PORTUGUESE: Locale = Locale.forLanguageTag("pt-PT")

    /** [setLanguage] is [TextToSpeech.setLanguage]; returns the first locale the engine accepted. */
    fun choose(phoneDefault: Locale, setLanguage: (Locale) -> Int): Locale {
        // LANG_AVAILABLE alone means "português, mas não deste país", ou seja, talvez outro sotaque.
        for (locale in listOf(BRAZILIAN, PORTUGUESE)) {
            if (setLanguage(locale) >= TextToSpeech.LANG_COUNTRY_AVAILABLE) return locale
        }
        if (setLanguage(BRAZILIAN) >= TextToSpeech.LANG_AVAILABLE) return BRAZILIAN
        setLanguage(phoneDefault)
        return phoneDefault
    }
}
