package com.ankidrive.app.log

/** How much the error log records. Each level also records everything the levels before it do. */
enum class LogLevel(val prefValue: String) {
    /** Nothing, not even crashes. */
    OFF("off"),

    /** Errors, crashes, hangs and unexpected shutdowns. */
    ERRORS("errors"),

    /** Also slow AnkiDroid calls, speech faults and refused connections. */
    WARNINGS("warnings"),

    /** Also what the session did: start, pause, close, grade, skip, bury. */
    INFO("info"),

    /** Also each button press, AnkiDroid call, audio focus change and speech start or stop. */
    DEBUG("debug");

    /** True if a log set to this level keeps an entry of level [entry]. */
    fun records(entry: LogLevel): Boolean = entry != OFF && entry <= this

    companion object {
        val DEFAULT = ERRORS

        fun fromPref(value: String?): LogLevel = entries.firstOrNull { it.prefValue == value } ?: DEFAULT
    }
}
