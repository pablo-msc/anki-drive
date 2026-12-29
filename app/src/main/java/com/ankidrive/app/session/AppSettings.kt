package com.ankidrive.app.session

/** All settings that the user can change. Session data (last deck, closed) is not part of this. */
data class AppSettings(
    val ttsSpeed: Float,
    val bracketVoice: Boolean,
    val normalVoiceName: String,
    val bracketVoiceName: String,
    val bracketPitch: Float,
    val lexiconMode: String,
    val pronunciations: String,
    val skipImages: Boolean,
    val skipEquations: Boolean,
    val keepScreenOn: Boolean,
    val repeatPressMs: Int,
    val logLevel: String
)
