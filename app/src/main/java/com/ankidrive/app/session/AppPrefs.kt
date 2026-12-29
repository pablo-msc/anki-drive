package com.ankidrive.app.session

import android.content.Context

class AppPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("anki_drive_prefs", Context.MODE_PRIVATE)

    var ttsSpeed: Float
        get() = prefs.getFloat(KEY_TTS_SPEED, 1.1f).coerceIn(0.7f, 1.5f)
        set(value) = prefs.edit().putFloat(KEY_TTS_SPEED, value.coerceIn(0.7f, 1.5f)).apply()

    var skipImages: Boolean
        get() = prefs.getBoolean(KEY_SKIP_MEDIA, true)
        set(value) = prefs.edit().putBoolean(KEY_SKIP_MEDIA, value).apply()

    /** Off by default: equations are read aloud. Equations that cannot be read are always skipped. */
    var skipEquations: Boolean
        get() = prefs.getBoolean(KEY_SKIP_EQUATIONS, false)
        set(value) = prefs.edit().putBoolean(KEY_SKIP_EQUATIONS, value).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()

    var bracketVoice: Boolean
        get() = prefs.getBoolean(KEY_BRACKET_VOICE, true)
        set(value) = prefs.edit().putBoolean(KEY_BRACKET_VOICE, value).apply()

    /** TTS voice name for normal text; blank = engine default. */
    var normalVoiceName: String
        get() = prefs.getString(KEY_NORMAL_VOICE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_NORMAL_VOICE, value).apply()

    /** TTS voice name for bracketed text; blank = normal voice at a lower pitch. */
    var bracketVoiceName: String
        get() = prefs.getString(KEY_BRACKET_VOICE_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_BRACKET_VOICE_NAME, value).apply()

    /** Pitch for bracketed text (1.0 = same as normal). */
    var bracketPitch: Float
        get() = prefs.getFloat(KEY_BRACKET_PITCH, DEFAULT_BRACKET_PITCH).coerceIn(MIN_BRACKET_PITCH, MAX_BRACKET_PITCH)
        set(value) = prefs.edit().putFloat(KEY_BRACKET_PITCH, value.coerceIn(MIN_BRACKET_PITCH, MAX_BRACKET_PITCH)).apply()

    /** The user's pronunciation fixes, one "word = how to say it" per line. */
    var pronunciations: String
        get() = prefs.getString(KEY_PRONUNCIATIONS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PRONUNCIATIONS, value).apply()

    /** How the bundled medical lexicon is used: "off", "phonetic" or "respelled". */
    var lexiconMode: String
        get() = prefs.getString(KEY_LEXICON_MODE, "off") ?: "off"
        set(value) = prefs.edit().putString(KEY_LEXICON_MODE, value).apply()

    /** What the error log records; a [com.ankidrive.app.log.LogLevel] value. */
    var logLevel: String
        get() = prefs.getString(KEY_LOG_LEVEL, "errors") ?: "errors"
        set(value) = prefs.edit().putString(KEY_LOG_LEVEL, value).apply()

    /** Set by Close; cleared by an explicit deck start. Survives process death so a later
     *  Bluetooth/steering-wheel Play can't silently restart the last deck. */
    var sessionClosed: Boolean
        get() = prefs.getBoolean(KEY_SESSION_CLOSED, false)
        set(value) = prefs.edit().putBoolean(KEY_SESSION_CLOSED, value).apply()

    var lastDeckId: Long
        get() = prefs.getLong(KEY_LAST_DECK_ID, -1L)
        set(value) = prefs.edit().putLong(KEY_LAST_DECK_ID, value).apply()

    var lastDeckName: String
        get() = prefs.getString(KEY_LAST_DECK_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_DECK_NAME, value).apply()

    companion object {
        const val DEFAULT_BRACKET_PITCH = 0.9f
        const val MIN_BRACKET_PITCH = 0.7f
        const val MAX_BRACKET_PITCH = 1.3f
        private const val KEY_BRACKET_PITCH = "bracket_pitch"
        private const val KEY_TTS_SPEED = "tts_speed"
        // The old name: it covered equations too, and keeps the choice of existing users.
        private const val KEY_SKIP_MEDIA = "skip_images_mathjax"
        private const val KEY_SKIP_EQUATIONS = "skip_equations"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_BRACKET_VOICE = "bracket_voice"
        private const val KEY_NORMAL_VOICE = "normal_voice_name"
        private const val KEY_BRACKET_VOICE_NAME = "bracket_voice_name"
        private const val KEY_SESSION_CLOSED = "session_closed"
        private const val KEY_PRONUNCIATIONS = "pronunciations"
        private const val KEY_LEXICON_MODE = "lexicon_mode"
        private const val KEY_LOG_LEVEL = "log_level"
        private const val KEY_LAST_DECK_ID = "last_deck_id"
        private const val KEY_LAST_DECK_NAME = "last_deck_name"
    }
}
