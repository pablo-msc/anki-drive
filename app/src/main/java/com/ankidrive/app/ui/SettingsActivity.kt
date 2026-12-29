package com.ankidrive.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import android.view.View
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.ankidrive.app.AnkiDriveApp
import com.ankidrive.app.R
import com.ankidrive.app.anki.BundledLexicon
import com.ankidrive.app.anki.PronunciationDictionary
import androidx.core.widget.doAfterTextChanged
import com.ankidrive.app.log.EventLog
import com.ankidrive.app.log.LogLevel
import com.ankidrive.app.databinding.ActivitySettingsBinding
import com.ankidrive.app.service.AnkiDriveService
import com.ankidrive.app.session.AppPrefs
import com.ankidrive.app.session.SessionStateStore
import com.ankidrive.app.session.SettingsFile
import com.ankidrive.app.session.SettingsFile.ReadResult
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import java.util.Locale

/** Speech, review and diagnostics settings, kept off the main screen so the card has room. */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: AppPrefs

    // Only needed for "Preview voices", which speaks through the service like a real card.
    private lateinit var mediaBrowser: MediaBrowserCompat
    private var controller: MediaControllerCompat? = null

    private val connectionCallback = object : MediaBrowserCompat.ConnectionCallback() {
        override fun onConnected() {
            controller = try {
                MediaControllerCompat(this@SettingsActivity, mediaBrowser.sessionToken)
            } catch (t: Throwable) {
                AnkiDriveApp.saveError(this@SettingsActivity, "SettingsControllerInit", t)
                null
            }
        }

        override fun onConnectionSuspended() {
            controller = null
        }

        override fun onConnectionFailed() {
            controller = null
        }
    }

    /** Used only to list installed voices; speech itself goes through the service. */
    private var voiceListTts: TextToSpeech? = null

    /** Voice names in spinner order; index 0 of each spinner is the "automatic" option (""). */
    private var voiceNames: List<String> = emptyList()

    /** False until the speech engine has given its list, and if it gives none. */
    private val voicesKnown: Boolean get() = voiceNames.isNotEmpty()

    private val saveFilePicker =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            uri?.let { saveSettingsTo(it) }
        }

    private val importFilePicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { readSettingsFrom(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.toolbar.setNavigationOnClickListener { finish() }

        prefs = AppPrefs(this)
        mediaBrowser = MediaBrowserCompat(
            this,
            ComponentName(this, AnkiDriveService::class.java),
            connectionCallback,
            null
        )

        setupSpeechControls()
        setupPronunciationControls()
        setupReviewControls()
        setupSettingsFile()
        setupErrorLog()
    }

    override fun onStart() {
        super.onStart()
        if (!mediaBrowser.isConnected) {
            try {
                mediaBrowser.connect()
            } catch (_: IllegalStateException) {
                // Already connecting.
            } catch (t: Throwable) {
                AnkiDriveApp.saveError(this, "SettingsBrowserConnect", t)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyKeepScreenOn(prefs.keepScreenOn)
        renderErrorLog()
    }

    override fun onStop() {
        controller = null
        try {
            mediaBrowser.disconnect()
        } catch (_: Throwable) {
        }
        super.onStop()
    }

    override fun onDestroy() {
        try {
            voiceListTts?.shutdown()
        } catch (_: Throwable) {
        }
        voiceListTts = null
        super.onDestroy()
    }

    // ---- Speech ----------------------------------------------------------------------------

    private fun setupSpeechControls() {
        binding.sliderSpeed.value = (Math.round(prefs.ttsSpeed * 20f) / 20f).coerceIn(0.7f, 1.5f)
        binding.tvSpeedValue.text = String.format(Locale.US, "%.2fx", prefs.ttsSpeed)
        binding.sliderSpeed.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                prefs.ttsSpeed = value
                binding.tvSpeedValue.text = String.format(Locale.US, "%.2fx", value)
                pushSettingsToStore()
            }
        }

        binding.switchBracketVoice.isChecked = prefs.bracketVoice
        binding.switchBracketVoice.setOnCheckedChangeListener { _, isChecked ->
            prefs.bracketVoice = isChecked
            applyBracketPickerEnabled(isChecked)
        }

        showBracketPitch(roundPitch(prefs.bracketPitch))
        binding.sliderBracketPitch.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                val pitch = roundPitch(value)
                prefs.bracketPitch = pitch
                binding.tvBracketPitchValue.text = formatPitch(pitch)
            }
        }
        binding.tvBracketPitchValue.setOnClickListener { showBracketPitchDialog() }
        binding.tvBracketPitchLabel.setOnClickListener { showBracketPitchDialog() }

        binding.btnPreviewVoices.setOnClickListener { previewVoices() }

        setupVoicePickers()
    }

    /** Pitch to 2 decimal places, within range: the slider's step is 0.01 and rejects other values. */
    private fun roundPitch(value: Float): Float =
        (Math.round(value * 100f) / 100f).coerceIn(AppPrefs.MIN_BRACKET_PITCH, AppPrefs.MAX_BRACKET_PITCH)

    private fun formatPitch(value: Float) = String.format(Locale.US, "%.2f", value)

    private fun showBracketPitch(pitch: Float) {
        binding.sliderBracketPitch.value = pitch
        binding.tvBracketPitchValue.text = formatPitch(pitch)
    }

    /** Type an exact bracket pitch instead of dragging the slider. */
    private fun showBracketPitchDialog() {
        if (!binding.sliderBracketPitch.isEnabled) return
        val min = formatPitch(AppPrefs.MIN_BRACKET_PITCH)
        val max = formatPitch(AppPrefs.MAX_BRACKET_PITCH)
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(formatPitch(roundPitch(prefs.bracketPitch)))
            selectAll()
            hint = "$min – $max"
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = FrameLayout(this).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.bracket_pitch_label)
            .setMessage("Enter a value from $min to $max (1.00 = same as normal speech).")
            .setView(container)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            input.requestFocus()
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
            // Validate before closing, so a bad entry can be corrected in place.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                // Accept a comma decimal separator too.
                val typed = input.text.toString().trim().replace(',', '.').toFloatOrNull()
                if (typed == null || typed < AppPrefs.MIN_BRACKET_PITCH - 0.0001f ||
                    typed > AppPrefs.MAX_BRACKET_PITCH + 0.0001f
                ) {
                    input.error = "Enter a number from $min to $max"
                    return@setOnClickListener
                }
                val pitch = roundPitch(typed)
                prefs.bracketPitch = pitch
                showBracketPitch(pitch)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun previewVoices() {
        val c = controller
        if (c == null) {
            Toast.makeText(this, "Connecting to Anki Drive service… try again in a moment.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            c.transportControls.sendCustomAction(AnkiDriveService.ACTION_PREVIEW_VOICES, null)
        } catch (t: Throwable) {
            AnkiDriveApp.saveError(this, "PreviewVoices", t)
        }
    }

    private fun setupVoicePickers() {
        binding.spinnerNormalVoice.isEnabled = false
        binding.spinnerBracketVoice.isEnabled = false
        setVoiceSpinnerItems(listOf("Loading voices…"), listOf("Loading voices…"))
        applyBracketPickerEnabled(prefs.bracketVoice)

        try {
            var created: TextToSpeech? = null
            created = TextToSpeech(applicationContext) { status ->
                runOnUiThread {
                    if (isDestroyed) return@runOnUiThread
                    if (status == TextToSpeech.SUCCESS) {
                        populateVoicePickers(created)
                    } else {
                        setVoiceSpinnerItems(listOf(DEFAULT_VOICE_LABEL), listOf("Same as normal voice"))
                    }
                }
            }
            voiceListTts = created
        } catch (t: Throwable) {
            AnkiDriveApp.saveError(this, "VoiceListInit", t)
        }
    }

    private fun populateVoicePickers(engine: TextToSpeech?) {
        val voices = try {
            engine?.voices.orEmpty()
        } catch (t: Throwable) {
            AnkiDriveApp.saveError(this, "VoiceList", t)
            emptySet()
        }
        // Card text is English; show installed English voices, offline ones first.
        val usable = voices
            .filter { it.locale.language == "en" }
            .filterNot { it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true }
            .sortedWith(
                compareBy<android.speech.tts.Voice>(
                    { it.locale.displayName },
                    { it.isNetworkConnectionRequired },
                    { VoiceNaming.shortName(it.name) }
                )
            )
        voiceNames = usable.map { it.name }
        val labels = usable.map {
            VoiceNaming.label(it.locale.displayName, it.name, it.isNetworkConnectionRequired)
        }
        setVoiceSpinnerItems(listOf(DEFAULT_VOICE_LABEL) + labels, listOf("Same as normal voice") + labels)

        binding.spinnerNormalVoice.setSelection(indexForVoice(prefs.normalVoiceName), false)
        binding.spinnerBracketVoice.setSelection(indexForVoice(prefs.bracketVoiceName), false)
        binding.spinnerNormalVoice.isEnabled = true
        applyBracketPickerEnabled(prefs.bracketVoice)

        binding.spinnerNormalVoice.onItemSelectedListener = voiceListener { name -> prefs.normalVoiceName = name }
        binding.spinnerBracketVoice.onItemSelectedListener = voiceListener { name -> prefs.bracketVoiceName = name }

        // Shut the listing engine down; it's not needed after this.
        try {
            engine?.shutdown()
        } catch (_: Throwable) {
        }
        if (voiceListTts === engine) voiceListTts = null
    }

    /** 0 = automatic option; a saved voice that's no longer installed also falls back to 0. */
    private fun indexForVoice(name: String): Int {
        if (name.isBlank()) return 0
        val i = voiceNames.indexOf(name)
        return if (i >= 0) i + 1 else 0
    }

    private fun voiceListener(save: (String) -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
            save(if (position <= 0) "" else voiceNames.getOrNull(position - 1) ?: "")
        }

        override fun onNothingSelected(parent: AdapterView<*>?) {}
    }

    private fun setVoiceSpinnerItems(normal: List<String>, bracket: List<String>) {
        fun adapter(items: List<String>) =
            ArrayAdapter(this, android.R.layout.simple_spinner_item, items).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
        binding.spinnerNormalVoice.adapter = adapter(normal)
        binding.spinnerBracketVoice.adapter = adapter(bracket)
    }

    private fun applyBracketPickerEnabled(enabled: Boolean) {
        binding.spinnerBracketVoice.isEnabled = enabled && voiceNames.isNotEmpty()
        binding.tvBracketVoiceLabel.alpha = if (enabled) 1f else 0.5f
        binding.sliderBracketPitch.isEnabled = enabled
        binding.tvBracketPitchLabel.alpha = if (enabled) 1f else 0.5f
        binding.tvBracketPitchValue.isEnabled = enabled
        binding.tvBracketPitchValue.alpha = if (enabled) 1f else 0.5f
    }

    // ---- Pronunciation ---------------------------------------------------------------------

    private fun setupPronunciationControls() {
        val lexicon = BundledLexicon.get(this)
        binding.tvLexiconLabel.text = getString(R.string.lexicon_label, lexicon.size)
        val modes = LEXICON_MODES
        val labels = listOf("Off", "Phonetic (exact, if your voice supports it)", "Respelled (approximate)")
        binding.spinnerLexiconMode.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
        binding.spinnerLexiconMode.setSelection(modes.indexOf(BundledLexicon.Mode.fromPref(prefs.lexiconMode)).coerceAtLeast(0), false)
        binding.spinnerLexiconMode.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                modes.getOrNull(position)?.let { prefs.lexiconMode = it.prefValue }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        binding.btnPhoneticCheck.setOnClickListener {
            val c = controller
            if (c == null) {
                Toast.makeText(this, "Connecting to Anki Drive service… try again in a moment.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            try {
                c.transportControls.sendCustomAction(AnkiDriveService.ACTION_PHONETIC_CHECK, null)
            } catch (t: Throwable) {
                AnkiDriveApp.saveError(this, "PhoneticCheck", t)
            }
        }

        binding.etPronunciations.setText(prefs.pronunciations)
        showPronunciationWarning(prefs.pronunciations)
        binding.etPronunciations.doAfterTextChanged { editable ->
            val text = editable?.toString().orEmpty()
            prefs.pronunciations = text
            showPronunciationWarning(text)
        }

        binding.btnSpeakTest.setOnClickListener { speakTest() }
        binding.etTestSpeech.setOnEditorActionListener { _, _, _ ->
            speakTest()
            true
        }
    }

    private fun showPronunciationWarning(raw: String) {
        val bad = PronunciationDictionary.invalidLines(raw)
        binding.tvPronunciationWarning.visibility = if (bad.isEmpty()) View.GONE else View.VISIBLE
        if (bad.isNotEmpty()) {
            binding.tvPronunciationWarning.text =
                "Ignored (needs word = how to say it): " + bad.take(3).joinToString(", ") { "\"${it.take(30)}\"" }
        }
    }

    private fun speakTest() {
        val text = binding.etTestSpeech.text?.toString().orEmpty()
        if (text.isBlank()) return
        val c = controller
        if (c == null) {
            Toast.makeText(this, "Connecting to Anki Drive service… try again in a moment.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            c.transportControls.sendCustomAction(
                AnkiDriveService.ACTION_SPEAK_TEST,
                Bundle().apply { putString(AnkiDriveService.EXTRA_TEXT, text) }
            )
        } catch (t: Throwable) {
            AnkiDriveApp.saveError(this, "SpeakTest", t)
        }
    }

    // ---- Review ----------------------------------------------------------------------------

    private fun setupReviewControls() {
        binding.switchSkipMedia.isChecked = prefs.skipImages
        binding.switchSkipMedia.setOnCheckedChangeListener { _, isChecked ->
            prefs.skipImages = isChecked
            pushSettingsToStore()
        }

        binding.switchSkipEquations.isChecked = prefs.skipEquations
        binding.switchSkipEquations.setOnCheckedChangeListener { _, isChecked ->
            prefs.skipEquations = isChecked
            pushSettingsToStore()
        }

        binding.switchKeepScreenOn.isChecked = prefs.keepScreenOn
        binding.switchKeepScreenOn.setOnCheckedChangeListener { _, isChecked ->
            prefs.keepScreenOn = isChecked
            applyKeepScreenOn(isChecked)
            pushSettingsToStore()
        }

        val choices = AppPrefs.REPEAT_PRESS_CHOICES_MS
        val labels = choices.map { ms ->
            val seconds = if (ms % 1000 == 0) "${ms / 1000}" else String.format(Locale.US, "%.1f", ms / 1000f)
            val unit = if (ms == 1000) "second" else "seconds"
            "$seconds $unit" + when (ms) {
                AppPrefs.DEFAULT_REPEAT_PRESS_MS -> " (default)"
                AppPrefs.MIN_REPEAT_PRESS_MS -> " (minimum)"
                else -> ""
            }
        }
        binding.spinnerRepeatPress.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
        binding.spinnerRepeatPress.setSelection(choices.indexOf(prefs.repeatPressMs).coerceAtLeast(0), false)
        binding.spinnerRepeatPress.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                choices.getOrNull(position)?.let { prefs.repeatPressMs = it }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun applyKeepScreenOn(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /** Settings live in SharedPreferences (read by the service at use time); mirror them into the
     *  in-process state store so the UI and service agree immediately. */
    private fun pushSettingsToStore() {
        SessionStateStore.update {
            it.copy(
                ttsSpeed = prefs.ttsSpeed,
                skipImages = prefs.skipImages,
                skipEquations = prefs.skipEquations,
                keepScreenOn = prefs.keepScreenOn
            )
        }
    }

    // ---- Save and import -------------------------------------------------------------------

    private fun setupSettingsFile() {
        binding.btnSaveSettings.setOnClickListener {
            openPicker { saveFilePicker.launch("anki-drive-settings-${LocalDate.now()}.json") }
        }
        // All types: some file apps do not know that a .json file is JSON and would not let the
        // user choose it. The content is checked instead.
        binding.btnImportSettings.setOnClickListener { openPicker { importFilePicker.launch(arrayOf("*/*")) } }
    }

    private fun openPicker(open: () -> Unit) {
        try {
            open()
        } catch (e: ActivityNotFoundException) {
            AnkiDriveApp.saveError(this, "SettingsFilePicker", e)
            showMessage("No file app", "This phone has no app that can choose a file.")
        }
    }

    private fun saveSettingsTo(uri: Uri) {
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        val bytes = SettingsFile.write(prefs.settings(), version, LocalDate.now().toString()).toByteArray()
        withFile("SaveSettings", {
            // "wt" also removes the old content if the user chose an existing file.
            (contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No output")).use { it.write(bytes) }
            // Read it again: the user may uninstall the app and rely on this file.
            try {
                contentResolver.openInputStream(uri)?.use { SettingsFile.readBytes(it) }.contentEquals(bytes)
            } catch (_: Exception) {
                false
            }
        }) { checked ->
            when {
                checked == null -> showMessage(
                    "Settings not saved",
                    "The file could not be written. Do not use this file. Try again, or choose a different folder."
                )
                checked -> showMessage("Settings saved", "The app read the file again and it is correct.")
                else -> showMessage(
                    "Settings saved, but not checked",
                    "The app could not read the file again. Before you uninstall the app, use Import settings to make sure that the file is correct."
                )
            }
        }
    }

    private fun readSettingsFrom(uri: Uri) {
        withFile("ImportSettings", {
            val bytes = try {
                (contentResolver.openInputStream(uri) ?: throw IOException("No input")).use { SettingsFile.readBytes(it) }
            } catch (_: SettingsFile.TooLarge) {
                null
            }
            if (bytes == null) ReadResult.NotSettings else SettingsFile.read(bytes, prefs.settings())
        }) { result ->
            when (result) {
                null -> showNotImported("The file could not be read.")
                is ReadResult.Ok -> confirmImport(result)
                is ReadResult.Damaged -> showNotImported(
                    if (result.setting == null) "The file is damaged or not complete."
                    else "The file is damaged, or it is from a different version of the app. The value of \"${result.setting}\" is not correct."
                )
                ReadResult.NotSettings -> showNotImported("This is not an Anki Drive settings file.")
                is ReadResult.NewerFormat -> showNotImported(
                    "The file is from a newer version of the app (${result.appVersion}). Update the app, then import the file again."
                )
            }
        }
    }

    /** Runs [work] away from the screen's thread, because a file can be in the cloud. [done] gets null after an error. */
    private fun <T : Any> withFile(what: String, work: () -> T, done: (T?) -> Unit) {
        setFileButtonsEnabled(false)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    work()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AnkiDriveApp.saveError(applicationContext, what, e)
                    null
                }
            }
            setFileButtonsEnabled(true)
            renderErrorLog()
            done(result)
        }
    }

    private fun setFileButtonsEnabled(enabled: Boolean) {
        binding.btnSaveSettings.isEnabled = enabled
        binding.btnImportSettings.isEnabled = enabled
    }

    private fun confirmImport(file: ReadResult.Ok) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Import these settings?")
            .setMessage(
                "Saved on ${file.savedOn} by version ${file.appVersion}. " +
                    "They replace all present settings, and your present pronunciation list."
            )
            .setPositiveButton("Import") { _, _ -> applyImport(file) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun applyImport(file: ReadResult.Ok) {
        val notes = mutableListOf<String>()
        var settings = file.settings
        val chosen = listOf(settings.normalVoiceName, settings.bracketVoiceName).filter { it.isNotBlank() }.distinct()
        if (voicesKnown) {
            val absent = chosen.filterNot { it in voiceNames }
            if (absent.isNotEmpty()) {
                settings = settings.copy(
                    normalVoiceName = settings.normalVoiceName.takeUnless { it in absent }.orEmpty(),
                    bracketVoiceName = settings.bracketVoiceName.takeUnless { it in absent }.orEmpty()
                )
                notes += "Not on this phone: voice ${absent.joinToString(", ")}. The app uses the default voice. " +
                    "To use the voice, install it in the phone's text-to-speech settings, then import the file again."
            }
        } else if (chosen.isNotEmpty()) {
            notes += "The app could not get the list of voices from the phone. Make sure that the voices are correct."
        }
        if (file.missing.isNotEmpty()) notes += "Not in the file, so not changed: ${file.missing.joinToString(", ")}."
        if (file.unknown.isNotEmpty()) {
            notes += "Not imported, because this version of the app does not have them: ${file.unknown.joinToString(", ")}."
        }

        prefs.replaceSettings(settings)
        showSettings()
        showMessage("Settings imported", notes.joinToString("\n\n").ifEmpty { "All settings are imported." })
    }

    /**
     * Shows the stored settings on the screen after an import. Do not use recreate() for this:
     * Android then puts the old text and switches back, and their listeners store the old values.
     */
    private fun showSettings() {
        // Read first: each control stores its own value when it changes.
        val s = prefs.settings()
        binding.sliderSpeed.value = (Math.round(s.ttsSpeed * 20f) / 20f).coerceIn(0.7f, 1.5f)
        binding.tvSpeedValue.text = String.format(Locale.US, "%.2fx", s.ttsSpeed)
        binding.switchBracketVoice.isChecked = s.bracketVoice
        showBracketPitch(roundPitch(s.bracketPitch))
        if (voicesKnown) {
            binding.spinnerNormalVoice.setSelection(indexForVoice(s.normalVoiceName), false)
            binding.spinnerBracketVoice.setSelection(indexForVoice(s.bracketVoiceName), false)
        }
        binding.spinnerLexiconMode.setSelection(LEXICON_MODES.indexOf(BundledLexicon.Mode.fromPref(s.lexiconMode)), false)
        binding.etPronunciations.setText(s.pronunciations)
        binding.switchSkipMedia.isChecked = s.skipImages
        binding.switchSkipEquations.isChecked = s.skipEquations
        binding.switchKeepScreenOn.isChecked = s.keepScreenOn
        binding.spinnerRepeatPress.setSelection(
            AppPrefs.REPEAT_PRESS_CHOICES_MS.indexOf(s.repeatPressMs).coerceAtLeast(0), false
        )
        binding.spinnerLogLevel.setSelection(LogLevel.entries.indexOf(LogLevel.fromPref(s.logLevel)), false)
        pushSettingsToStore()
    }

    private fun showNotImported(reason: String) =
        showMessage("Settings not imported", "$reason Your present settings did not change.")

    private fun showMessage(title: String, text: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    // ---- Error log -------------------------------------------------------------------------

    private fun setupErrorLog() {
        val levels = LogLevel.entries
        val labels = levels.map {
            when (it) {
                LogLevel.OFF -> "Off"
                LogLevel.ERRORS -> "Errors (default)"
                LogLevel.WARNINGS -> "Warnings"
                LogLevel.INFO -> "Info"
                LogLevel.DEBUG -> "Debug"
            }
        }
        binding.spinnerLogLevel.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_item, labels).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
        binding.spinnerLogLevel.setSelection(levels.indexOf(LogLevel.fromPref(prefs.logLevel)), false)
        binding.spinnerLogLevel.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                levels.getOrNull(position)?.let { prefs.logLevel = it.prefValue }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        binding.tvErrorLog.setOnClickListener {
            // Tap to expand / collapse the full log.
            val expanded = binding.tvErrorLog.maxLines == Int.MAX_VALUE
            binding.tvErrorLog.maxLines = if (expanded) COLLAPSED_LOG_LINES else Int.MAX_VALUE
        }
        binding.btnCopyError.setOnClickListener {
            val log = logText(EventLog.read(this))
            if (log.isBlank()) return@setOnClickListener
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("AnkiDrive Error", log))
            Toast.makeText(this, "Error log copied to clipboard", Toast.LENGTH_SHORT).show()
        }
        binding.btnClearError.setOnClickListener {
            AnkiDriveApp.clearLastCrash(this)
            EventLog.clear(this)
            renderErrorLog()
            Toast.makeText(this, "Error log cleared", Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderErrorLog() {
        val events = EventLog.read(this)
        val shown = events.take(MAX_SHOWN_EVENTS)
        val more = events.size - shown.size
        val log = logText(shown) + if (more > 0) "\n… $more older events: use Copy log." else ""
        val hasLog = log.isNotBlank()
        binding.tvErrorLog.text = if (hasLog) log else getString(R.string.error_log_empty)
        binding.btnCopyError.isEnabled = hasLog
        binding.btnClearError.isEnabled = hasLog
    }

    /** The errors, then [events], each newest first. */
    private fun logText(events: List<String>): String {
        val errors = AnkiDriveApp.getLastCrash(this)?.takeIf { it.isNotBlank() }
        val eventText = events.takeIf { it.isNotEmpty() }?.joinToString("\n", prefix = "EVENTS (newest first)\n")
        return listOfNotNull(errors, eventText).joinToString("\n\n==========\n\n")
    }

    private companion object {
        /** The rest is only in "Copy log": a very long text makes the screen slow. */
        const val MAX_SHOWN_EVENTS = 200
        const val COLLAPSED_LOG_LINES = 12

        /** In the order of the list on the screen. */
        val LEXICON_MODES = listOf(BundledLexicon.Mode.OFF, BundledLexicon.Mode.PHONETIC, BundledLexicon.Mode.RESPELLED)
    }
}

private const val DEFAULT_VOICE_LABEL = "Default (Australian, if installed)"
