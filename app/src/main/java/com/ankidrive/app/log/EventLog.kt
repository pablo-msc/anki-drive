package com.ankidrive.app.log

import android.content.Context
import android.util.Log
import com.ankidrive.app.session.AppPrefs
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The warning, info and debug lines of the error log. Errors have their own store in AnkiDriveApp,
 * so that many debug lines cannot push an error out.
 *
 * Lines are appended to a file on a background thread, so a button press in the car never waits for
 * the storage. The size is limited: when the file is full it replaces the previous one, and the
 * oldest lines go. Never throws. Callers must not pass card text: use note numbers instead.
 */
object EventLog {
    /** Limit for each of the two files, so the log uses at most twice this. */
    const val MAX_FILE_BYTES = 32 * 1024L
    private const val MAX_LINE_CHARS = 500
    private const val FLUSH_TIMEOUT_MS = 500L

    private val writer = Executors.newSingleThreadExecutor { task ->
        Thread(task, "EventLog").apply { isDaemon = true }
    }

    fun warn(context: Context, tag: String, message: String) {
        Log.w(tag, message)
        record(context, LogLevel.WARNINGS, message)
    }

    fun info(context: Context, tag: String, message: String) {
        Log.i(tag, message)
        record(context, LogLevel.INFO, message)
    }

    fun debug(context: Context, tag: String, message: String) {
        // Info in logcat, as before log levels existed.
        Log.i(tag, message)
        record(context, LogLevel.DEBUG, message)
    }

    /**
     * Marks an error (stored in full by AnkiDriveApp) among the events, so its place in the sequence
     * is clear. Only when events are recorded at all.
     */
    fun markError(context: Context, tag: String, throwable: Throwable) {
        if (level(context) > LogLevel.ERRORS) append(context, "ERROR", "$tag: ${throwable.javaClass.simpleName}")
    }

    fun level(context: Context): LogLevel = LogLevel.fromPref(AppPrefs(context).logLevel)

    /** The recorded lines, newest first; empty if there are none. */
    fun read(context: Context): List<String> {
        flush()
        return try {
            val app = context.applicationContext
            listOf(previousFile(app), currentFile(app))
                .filter { it.exists() }
                .flatMap { it.readLines() }
                .asReversed()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun clear(context: Context) {
        val app = context.applicationContext
        writer.execute {
            try {
                currentFile(app).delete()
                previousFile(app).delete()
            } catch (_: Throwable) {
            }
        }
        flush()
    }

    /** Waits a short time for lines not written yet, e.g. before the process dies. */
    fun flush() {
        try {
            writer.submit {}.get(FLUSH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: Throwable) {
        }
    }

    private fun record(context: Context, entry: LogLevel, message: String) {
        try {
            if (level(context).records(entry)) append(context, entry.name.removeSuffix("S"), message)
        } catch (_: Throwable) {
        }
    }

    private fun append(context: Context, label: String, message: String) {
        val app = context.applicationContext
        val at = Date()
        writer.execute {
            try {
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(at)
                // One line per event, whatever the message holds.
                val text = message.take(MAX_LINE_CHARS).replace('\n', ' ').replace('\r', ' ')
                val current = currentFile(app)
                if (current.length() >= MAX_FILE_BYTES) {
                    val previous = previousFile(app)
                    previous.delete()
                    current.renameTo(previous)
                }
                current.appendText("[$stamp] $label $text\n")
            } catch (_: Throwable) {
            }
        }
    }

    // Not in device backups: the log is only about this phone.
    private fun currentFile(app: Context) = File(app.noBackupFilesDir, "event_log.txt")
    private fun previousFile(app: Context) = File(app.noBackupFilesDir, "event_log_previous.txt")
}
