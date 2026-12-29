package com.ankidrive.app

import android.content.Context
import com.ankidrive.app.log.EventLog
import com.ankidrive.app.log.LogLevel
import com.ankidrive.app.session.AppPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = AnkiDriveApp::class)
class LogLevelTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun emptyLog() {
        AnkiDriveApp.clearLastCrash(context)
        EventLog.clear(context)
    }

    private fun recordOneOfEach(level: LogLevel) {
        AppPrefs(context).logLevel = level.prefValue
        AnkiDriveApp.saveError(context, "Test", IllegalStateException("error"))
        EventLog.warn(context, "T", "slow")
        EventLog.info(context, "T", "graded")
        EventLog.debug(context, "T", "pressed")
    }

    /** The recorded events, oldest first, without their times. */
    private fun events() = EventLog.read(context).map { it.substringAfter("] ") }.asReversed()

    @Test
    fun newInstallRecordsErrorsOnly() {
        assertEquals(LogLevel.ERRORS, EventLog.level(context))
        assertEquals(LogLevel.ERRORS, LogLevel.fromPref("unknown"))
    }

    @Test
    fun offRecordsNothing() {
        recordOneOfEach(LogLevel.OFF)
        assertNull(AnkiDriveApp.getLastCrash(context))
        assertEquals(emptyList<String>(), events())
    }

    @Test
    fun eachLevelAddsToTheOneBefore() {
        val error = "ERROR Test: IllegalStateException"
        val expected = mapOf(
            LogLevel.ERRORS to emptyList(),
            LogLevel.WARNINGS to listOf(error, "WARNING slow"),
            LogLevel.INFO to listOf(error, "WARNING slow", "INFO graded"),
            LogLevel.DEBUG to listOf(error, "WARNING slow", "INFO graded", "DEBUG pressed")
        )
        for ((level, lines) in expected) {
            emptyLog()
            recordOneOfEach(level)
            assertTrue("$level", AnkiDriveApp.getLastCrash(context)!!.contains("IllegalStateException: error"))
            assertEquals("$level", lines, events())
        }
    }

    @Test
    fun sizeIsLimitedAndErrorsStay() {
        recordOneOfEach(LogLevel.DEBUG)
        repeat(3000) {
            EventLog.debug(context, "T", "event $it " + "x".repeat(60))
            // read() waits only a short time, so do not let thousands of lines queue up.
            if (it % 100 == 99) EventLog.flush()
        }
        val lines = EventLog.read(context)
        assertTrue(lines.sumOf { it.length + 1L } <= 2 * EventLog.MAX_FILE_BYTES + 1200)
        assertTrue(lines.first().contains("event 2999 "))
        assertFalse(lines.any { it.contains("event 0 ") })
        assertTrue(AnkiDriveApp.getLastCrash(context)!!.contains("IllegalStateException: error"))
    }

    @Test
    fun anEventIsAlwaysOneShortLine() {
        AppPrefs(context).logLevel = LogLevel.DEBUG.prefValue
        EventLog.debug(context, "T", "a\nb " + "x".repeat(5000))
        assertEquals(1, EventLog.read(context).size)
        assertTrue(EventLog.read(context).single().length < 600)
    }
}
