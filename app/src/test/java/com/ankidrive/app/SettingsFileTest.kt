package com.ankidrive.app

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.ankidrive.app.service.AnkiDriveService
import com.ankidrive.app.session.AppPrefs
import com.ankidrive.app.session.AppSettings
import com.ankidrive.app.session.SettingsFile
import com.ankidrive.app.session.SettingsFile.ReadResult
import com.ankidrive.app.ui.SettingsActivity
import com.google.android.material.materialswitch.MaterialSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowTextToSpeech
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale

/** The settings file: what it holds, bad files, and the real Settings screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = AnkiDriveApp::class)
class SettingsFileTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val stored get() = context.getSharedPreferences("anki_drive_prefs", Context.MODE_PRIVATE)
    private val uri = Uri.parse("content://test/settings.json")

    /** No value is the default. */
    private val changed = AppSettings(
        ttsSpeed = 1.35f, bracketVoice = false, normalVoiceName = "en-au-x-aub-local",
        bracketVoiceName = "en-gb-x-rjs-local", bracketPitch = 0.83f, lexiconMode = "phonetic",
        pronunciations = "PaO2 = P little a O 2\n# \"note\" µ → é\nsux = sux", skipImages = false, skipEquations = true,
        keepScreenOn = true, repeatPressMs = 3000, logLevel = "debug"
    )
    private val defaults get() = AppPrefs(context).settings()

    private fun file(settings: AppSettings = changed) = SettingsFile.write(settings, "1.0.9", "2026-12-30")
    private fun read(text: String) = SettingsFile.read(text.toByteArray(), defaults)

    @Test
    fun fileGivesBackEachSetting() {
        val ok = read(file()) as ReadResult.Ok
        assertEquals(changed, ok.settings)
        assertEquals("1.0.9", ok.appVersion)
        assertTrue(ok.missing.isEmpty() && ok.unknown.isEmpty())
    }

    /** Fails if a new setting is added to AppPrefs but not to the file. */
    @Test
    fun everyStoredSettingIsInTheFile() {
        val keys = AppPrefs::class.java.declaredFields
            .filter { it.name.startsWith("KEY_") }
            .map { it.isAccessible = true; it.get(null) as String }.toSet()
        AppPrefs(context).replaceSettings(changed)
        assertEquals(keys - setOf("session_closed", "last_deck_id", "last_deck_name"), stored.all.keys)
        assertEquals(changed, AppPrefs(context).settings())
    }

    @Test
    fun damagedFilesAreRefused() {
        val good = file()
        for (cut in listOf(0, 1, good.length / 2, good.length - 1)) {
            assertEquals("cut at $cut", ReadResult.Damaged(), read(good.take(cut)))
        }
        assertEquals(ReadResult.Damaged(), SettingsFile.read(byteArrayOf(0x50, 0x4B, -1, -2), defaults))
        assertEquals(ReadResult.NotSettings, read("{\"a\": 1}"))
        assertEquals(ReadResult.Damaged("speed"), read(good.replace("1.35", "9")))
        assertEquals(ReadResult.Damaged("speed"), read(good.replace("1.35", "\"fast\"")))
        assertEquals(ReadResult.Damaged("repeatPressMs"), read(good.replace("3000", "7")))
        assertEquals(ReadResult.Damaged("logLevel"), read(good.replace("\"debug\"", "\"all\"")))
        assertEquals(ReadResult.Damaged("skipImages"), read(good.replace("\"skipImages\": false", "\"skipImages\": null")))
    }

    @Test
    fun filesFromOtherVersions() {
        val newer = read(file().replace("\"format\": 1", "\"format\": 2").replace("1.0.9", "2.0"))
        assertEquals(ReadResult.NewerFormat("2.0"), newer)

        val other = read(file().replace("\"skipEquations\": true", "\"newSetting\": true")) as ReadResult.Ok
        assertEquals(listOf("skipEquations"), other.missing)
        assertEquals(listOf("newSetting"), other.unknown)
        assertEquals(changed.copy(skipEquations = defaults.skipEquations), other.settings)
    }

    @Test(expected = SettingsFile.TooLarge::class)
    fun largeFileIsRefused() {
        SettingsFile.readBytes(ByteArrayInputStream(ByteArray(SettingsFile.MAX_BYTES + 1)))
    }

    @After
    fun tearDown() = ShadowTextToSpeech.reset()

    // ---- The Settings screen ---------------------------------------------------------------

    private fun openSettings(): SettingsActivity {
        // The speech service is not part of this test.
        shadowOf(RuntimeEnvironment.getApplication())
            .declareComponentUnbindable(ComponentName(context, AnkiDriveService::class.java))
        return Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
    }

    private fun choose(activity: SettingsActivity, button: Int) {
        activity.findViewById<android.view.View>(button).performClick()
        val request = shadowOf(activity as Activity).nextStartedActivityForResult
        shadowOf(activity as Activity).receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(uri))
        val end = System.currentTimeMillis() + 5000
        val importButton = activity.findViewById<android.view.View>(R.id.btnImportSettings)
        do {
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        } while (!importButton.isEnabled && System.currentTimeMillis() < end)
    }

    private fun dialogText(): String =
        (ShadowDialog.getLatestDialog() as AlertDialog).findViewById<TextView>(android.R.id.message)!!.text.toString()

    private fun importFile(activity: SettingsActivity, text: String) {
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(text.toByteArray()))
        choose(activity, R.id.btnImportSettings)
    }

    private fun pressImport() {
        (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun importReplacesTheSettingsAndTheScreen() {
        AppPrefs(context).pronunciations = "old = entry"
        AppPrefs(context).lastDeckId = 5
        val activity = openSettings()
        importFile(activity, file())
        assertEquals("nothing changes before the user agrees", "old = entry", AppPrefs(context).pronunciations)
        pressImport()

        assertEquals(changed, AppPrefs(context).settings())
        assertEquals(5L, AppPrefs(context).lastDeckId)
        assertEquals(changed.pronunciations, activity.findViewById<EditText>(R.id.etPronunciations).text.toString())
        assertTrue(activity.findViewById<MaterialSwitch>(R.id.switchSkipEquations).isChecked)
    }

    @Test
    fun voiceThatIsNotOnThePhoneBecomesTheDefault() {
        ShadowTextToSpeech.addVoice(Voice(changed.normalVoiceName, Locale.forLanguageTag("en-AU"), 400, 200, false, emptySet()))
        val activity = openSettings()
        shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(TextToSpeech.SUCCESS)
        shadowOf(Looper.getMainLooper()).idle()
        importFile(activity, file())
        pressImport()

        assertTrue(dialogText(), dialogText().contains(changed.bracketVoiceName))
        assertFalse(dialogText(), dialogText().contains(changed.normalVoiceName))
        assertEquals(changed.copy(bracketVoiceName = ""), AppPrefs(context).settings())
    }

    @Test
    fun damagedFileChangesNothing() {
        AppPrefs(context).pronunciations = "old = entry"
        val before = AppPrefs(context).settings()
        importFile(openSettings(), file().dropLast(20))
        assertTrue(dialogText(), dialogText().contains("damaged"))
        assertEquals(before, AppPrefs(context).settings())
    }

    @Test
    fun saveWritesAFileThatCanBeImported() {
        AppPrefs(context).replaceSettings(changed)
        val out = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(uri, out)
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { ByteArrayInputStream(out.toByteArray()) }
        val activity = openSettings()
        choose(activity, R.id.btnSaveSettings)
        assertTrue(dialogText(), dialogText().contains("correct"))
        assertEquals(changed, (SettingsFile.read(out.toByteArray(), defaults) as ReadResult.Ok).settings)
    }
}
