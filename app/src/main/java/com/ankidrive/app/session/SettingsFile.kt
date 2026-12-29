package com.ankidrive.app.session

import com.ankidrive.app.anki.BundledLexicon
import com.ankidrive.app.log.LogLevel
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/**
 * The settings as a small JSON text file, so they can be kept when the app is uninstalled:
 *
 *     { "type": "anki-drive-settings", "format": 1, "appVersion": "1.0.9", "savedOn": "2026-12-30",
 *       "settings": { "speed": 1.1, ... } }
 *
 * A new setting needs no new [FORMAT]: older apps report it as unknown and import the rest.
 * Increase [FORMAT] only if the meaning of an existing setting changes.
 */
object SettingsFile {
    private const val TYPE = "anki-drive-settings"
    private const val FORMAT = 1

    /** Much more than any real settings file; stops a wrongly chosen large file. */
    const val MAX_BYTES = 1024 * 1024

    sealed interface ReadResult {
        /**
         * [settings] is complete: a setting that is not in the file keeps its present value and is
         * in [missing]. [unknown] holds the names that this version does not know.
         */
        data class Ok(
            val settings: AppSettings,
            val appVersion: String,
            val savedOn: String,
            val missing: List<String>,
            val unknown: List<String>
        ) : ReadResult

        /** Not a complete settings file. [setting] is the one with an incorrect value, if known. */
        data class Damaged(val setting: String? = null) : ReadResult

        data object NotSettings : ReadResult

        data class NewerFormat(val appVersion: String) : ReadResult
    }

    fun write(settings: AppSettings, appVersion: String, savedOn: String): String {
        val values = JSONObject()
            .put("speed", decimals(settings.ttsSpeed))
            .put("bracketVoiceOn", settings.bracketVoice)
            .put("normalVoice", settings.normalVoiceName)
            .put("bracketVoice", settings.bracketVoiceName)
            .put("bracketPitch", decimals(settings.bracketPitch))
            .put("builtInPronunciations", settings.lexiconMode)
            .put("pronunciations", settings.pronunciations)
            .put("skipImages", settings.skipImages)
            .put("skipEquations", settings.skipEquations)
            .put("keepScreenOn", settings.keepScreenOn)
            .put("repeatPressMs", settings.repeatPressMs)
            .put("logLevel", settings.logLevel)
        return JSONObject()
            .put("type", TYPE)
            .put("format", FORMAT)
            .put("appVersion", appVersion)
            .put("savedOn", savedOn)
            .put("settings", values)
            .toString(2)
    }

    /** Checks the full file; it never changes a setting. [current] supplies values the file lacks. */
    fun read(bytes: ByteArray, current: AppSettings): ReadResult {
        val root = try {
            // Strict: bytes that are not valid text mean a damaged file, not strange characters.
            val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            JSONObject(text.removePrefix("\uFEFF"))
        } catch (_: CharacterCodingException) {
            return ReadResult.Damaged()
        } catch (_: JSONException) {
            return ReadResult.Damaged()
        }
        if (root.opt("type") != TYPE) return ReadResult.NotSettings
        val appVersion = root.optString("appVersion")
        val format = root.opt("format") as? Int ?: return ReadResult.Damaged()
        if (format > FORMAT) return ReadResult.NewerFormat(appVersion)
        val values = root.optJSONObject("settings") ?: return ReadResult.Damaged()

        val reader = ValueReader(values)
        val settings = try {
            AppSettings(
                ttsSpeed = reader.decimal("speed", current.ttsSpeed, 0.7f, 1.5f),
                bracketVoice = reader.value("bracketVoiceOn", current.bracketVoice) { it as? Boolean },
                normalVoiceName = reader.value("normalVoice", current.normalVoiceName) { it as? String },
                bracketVoiceName = reader.value("bracketVoice", current.bracketVoiceName) { it as? String },
                bracketPitch = reader.decimal(
                    "bracketPitch", current.bracketPitch, AppPrefs.MIN_BRACKET_PITCH, AppPrefs.MAX_BRACKET_PITCH
                ),
                lexiconMode = reader.value("builtInPronunciations", current.lexiconMode) { v ->
                    BundledLexicon.Mode.entries.firstOrNull { it.prefValue == v }?.prefValue
                },
                pronunciations = reader.value("pronunciations", current.pronunciations) { it as? String },
                skipImages = reader.value("skipImages", current.skipImages) { it as? Boolean },
                skipEquations = reader.value("skipEquations", current.skipEquations) { it as? Boolean },
                keepScreenOn = reader.value("keepScreenOn", current.keepScreenOn) { it as? Boolean },
                repeatPressMs = reader.value("repeatPressMs", current.repeatPressMs) { v ->
                    (v as? Int)?.takeIf { it in AppPrefs.REPEAT_PRESS_CHOICES_MS }
                },
                logLevel = reader.value("logLevel", current.logLevel) { v ->
                    LogLevel.entries.firstOrNull { it.prefValue == v }?.prefValue
                }
            )
        } catch (e: IncorrectValue) {
            return ReadResult.Damaged(e.name)
        }
        if (reader.found.isEmpty()) return ReadResult.Damaged()
        return ReadResult.Ok(
            settings = settings,
            appVersion = appVersion,
            savedOn = root.optString("savedOn"),
            missing = reader.missing,
            unknown = values.keys().asSequence().filterNot { it in reader.found }.toList()
        )
    }

    /** All of [input], but stops with an error after [MAX_BYTES]. */
    fun readBytes(input: InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
            if (out.size() > MAX_BYTES) throw TooLarge()
        }
    }

    class TooLarge : IOException("The file is too large to be a settings file")

    /** 1.1f as 1.1, not 1.10000002. */
    private fun decimals(value: Float): Double = Math.round(value * 100f) / 100.0

    private class IncorrectValue(val name: String) : Exception()

    private class ValueReader(private val values: JSONObject) {
        val found = mutableSetOf<String>()
        val missing = mutableListOf<String>()

        /** [check] gives null for a value that is not correct. */
        fun <T : Any> value(name: String, current: T, check: (Any) -> T?): T {
            val raw = values.opt(name)
            if (raw == null) {
                missing += name
                return current
            }
            found += name
            return check(raw) ?: throw IncorrectValue(name)
        }

        fun decimal(name: String, current: Float, min: Float, max: Float): Float =
            value(name, current) { raw -> (raw as? Number)?.toFloat()?.takeIf { it in min..max } }
    }
}
