package com.ankidrive.app.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ankidrive.app.AnkiDriveApp
import com.ankidrive.app.R
import com.ankidrive.app.anki.AnkiContract
import com.ankidrive.app.anki.AnkiRepository
import com.ankidrive.app.anki.DeckInfo
import com.ankidrive.app.anki.DisplayText
import com.ankidrive.app.databinding.ActivityMainBinding
import com.ankidrive.app.equation.EquationDrawing
import com.ankidrive.app.service.AnkiDriveService
import com.ankidrive.app.session.AppPrefs
import com.ankidrive.app.session.CardSide
import com.ankidrive.app.session.DriveSessionState
import com.ankidrive.app.session.SessionStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repository: AnkiRepository
    private lateinit var prefs: AppPrefs

    private var decks: List<DeckInfo> = emptyList()
    private var selectedDeck: DeckInfo? = null
    private var deckLoadJob: Job? = null

    // The UI drives the session through the MediaSession, exactly like Android Auto does. The
    // service deliberately accepts no private command intents (it's exported, so any app could
    // send them); MediaBrowser connections are restricted to this app and known media surfaces.
    private lateinit var mediaBrowser: MediaBrowserCompat
    private var controller: MediaControllerCompat? = null

    private val connectionCallback = object : MediaBrowserCompat.ConnectionCallback() {
        override fun onConnected() {
            controller = try {
                MediaControllerCompat(this@MainActivity, mediaBrowser.sessionToken)
            } catch (t: Throwable) {
                AnkiDriveApp.saveError(this@MainActivity, "MediaControllerInit", t)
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

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshStatusAndDecks()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repository = AnkiRepository(this)
        prefs = AppPrefs(this)
        mediaBrowser = MediaBrowserCompat(
            this,
            ComponentName(this, AnkiDriveService::class.java),
            connectionCallback,
            null
        )

        setupActionButtons()
        observeSessionState()
        requestStartupPermissionsIfNeeded()
    }

    override fun onStart() {
        super.onStart()
        connectToService()
    }

    override fun onStop() {
        controller = null
        try {
            mediaBrowser.disconnect()
        } catch (_: Throwable) {
        }
        super.onStop()
    }

    private fun connectToService() {
        if (mediaBrowser.isConnected) return
        try {
            mediaBrowser.connect()
        } catch (_: IllegalStateException) {
            // Already connecting.
        } catch (t: Throwable) {
            AnkiDriveApp.saveError(this, "MediaBrowserConnect", t)
        }
    }

    override fun onResume() {
        super.onResume()
        // Settings may have changed while the Settings screen was open.
        applyKeepScreenOn(prefs.keepScreenOn)
        refreshStatusAndDecks()
    }

    private fun requestStartupPermissionsIfNeeded() {
        val needed = mutableListOf<String>()
        if (!repository.hasPermission()) {
            needed.add(AnkiContract.PERMISSION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun applyKeepScreenOn(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun setupActionButtons() {
        binding.btnGrantPermission.setOnClickListener {
            permissionLauncher.launch(arrayOf(AnkiContract.PERMISSION))
        }

        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        binding.btnRefreshDecks.setOnClickListener {
            refreshStatusAndDecks()
        }

        binding.btnStartSession.setOnClickListener {
            try {
                val deck = selectedDeck ?: return@setOnClickListener
                // Don't clear the error log here: restarting after a crash would erase the evidence.
                // (Settings > Error log > Clear log clears it.)
                withTransport { it.playFromMediaId("${AnkiDriveService.DECK_PREFIX}${deck.id}", null) }
            } catch (t: Throwable) {
                AnkiDriveApp.saveError(this, "StartButton", t)
                binding.tvStatusBanner.text = "Falha ao iniciar: ${t.javaClass.simpleName}: ${t.message}"
            }
        }

        binding.btnShowAnswer.setOnClickListener {
            // On the answer side the same button reads the Extra text; see renderState.
            val onAnswer = SessionStateStore.state.value.side == CardSide.ANSWER
            sendCustomAction(if (onAnswer) AnkiDriveService.ACTION_NEXT_PART else AnkiDriveService.ACTION_FLIP)
        }

        binding.btnAgain.setOnClickListener { sendGrade(AnkiContract.EASE_AGAIN) }
        binding.btnHard.setOnClickListener { sendGrade(AnkiContract.EASE_HARD) }
        binding.btnGood.setOnClickListener { sendGrade(AnkiContract.EASE_GOOD) }
        binding.btnEasy.setOnClickListener { sendGrade(AnkiContract.EASE_EASY) }

        binding.btnReplay.setOnClickListener { sendCustomAction(AnkiDriveService.ACTION_REPLAY) }
        binding.btnSkip.setOnClickListener { sendCustomAction(AnkiDriveService.ACTION_SKIP) }
        binding.btnBury.setOnClickListener { sendCustomAction(AnkiDriveService.ACTION_BURY) }
        binding.btnPauseStop.setOnClickListener {
            val st = SessionStateStore.state.value
            if (st.isPaused) {
                // Play resumes the paused card (or reloads the deck if there is none).
                withTransport { it.play() }
            } else {
                sendCustomAction(AnkiDriveService.ACTION_STOP_SESSION)
            }
        }

        binding.btnClose.setOnClickListener {
            sendCustomAction(AnkiDriveService.ACTION_CLOSE)
        }

        binding.spinnerDecks.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position in decks.indices) {
                    selectedDeck = decks[position]
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun refreshStatusAndDecks() {
        if (!repository.isAnkiDroidInstalled()) {
            binding.tvStatusBanner.text = "O AnkiDroid não está instalado neste celular."
            binding.btnGrantPermission.visibility = View.GONE
            return
        }
        if (!repository.hasPermission()) {
            binding.tvStatusBanner.text =
                "Falta a permissão: toque abaixo para liberar o acesso e confira se a API está ativa em AnkiDroid > Configurações > Avançado."
            binding.btnGrantPermission.visibility = View.VISIBLE
            return
        }

        binding.btnGrantPermission.visibility = View.GONE
        binding.tvStatusBanner.text = if (AnkiDriveApp.getLastCrash(this).isNullOrBlank()) {
            "Conectado ao AnkiDroid. Pronto para o Android Auto ou para revisar no celular."
        } else {
            "Conectado ao AnkiDroid. Houve um erro: veja Configurações › Registro de erros."
        }

        deckLoadJob?.cancel()
        deckLoadJob = lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) { repository.getDecks() }
            res.onSuccess { list ->
                decks = list
                val labels = list.map { it.displayLabel() }
                val adapter = ArrayAdapter(
                    this@MainActivity,
                    android.R.layout.simple_spinner_item,
                    labels
                ).apply {
                    setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
                }
                binding.spinnerDecks.adapter = adapter

                val lastId = prefs.lastDeckId
                val idx = list.indexOfFirst { it.id == lastId }
                    .takeIf { it >= 0 }
                    ?: list.indexOfFirst { it.name.contains("ANZCA", ignoreCase = true) && it.totalDue > 0 }
                        .takeIf { it >= 0 }
                    ?: 0
                if (list.isNotEmpty()) {
                    binding.spinnerDecks.setSelection(idx)
                    selectedDeck = list[idx]
                }
                binding.btnStartSession.isEnabled = list.isNotEmpty()
            }.onFailure { err ->
                binding.tvStatusBanner.text = err.message ?: "Não foi possível carregar os baralhos."
                binding.btnStartSession.isEnabled = false
            }
        }
    }

    private fun observeSessionState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                SessionStateStore.state.collect { state ->
                    renderState(state)
                }
            }
        }
    }

    private fun renderState(state: DriveSessionState) {
        try {
            if (state.lastError != null) {
                binding.tvStatusBanner.text = state.lastError
            }

            binding.tvSessionStats.text = state.phoneStats
            binding.tvDeckProgress.text = if (state.deckName.isNotBlank()) {
                "${state.deckName} • ${state.statusMessage}"
            } else {
                state.statusMessage
            }

            // Close stays available after the deck is finished (no card), until it's pressed.
            binding.btnClose.isEnabled = !state.isClosed

            val card = state.currentCard
            if (card == null) {
                binding.tvCardSideBadge.text = when {
                    state.isClosed -> "FECHADO"
                    state.isActive -> "CARREGANDO"
                    else -> "PARADO"
                }
                binding.tvQuestionText.text = state.statusMessage
                binding.dividerAnswer.visibility = View.GONE
                binding.tvAnswerText.visibility = View.GONE
                binding.btnShowAnswer.visibility = View.VISIBLE
                binding.btnShowAnswer.setText(R.string.show_answer)
                binding.btnShowAnswer.isEnabled = false
                binding.layoutGradeButtons.visibility = View.GONE
                setUtilityButtonsEnabled(false)
                return
            }

            setUtilityButtonsEnabled(true)
            binding.btnPauseStop.text = if (state.isPaused) "Continuar" else "Pausar"

            showCardText(binding.tvQuestionText, card.questionText)
            if (state.side == CardSide.QUESTION) {
                binding.tvCardSideBadge.text = if (state.isPaused) "PAUSADO (P)" else "PERGUNTA"
                binding.dividerAnswer.visibility = View.VISIBLE
                binding.tvAnswerText.visibility = View.VISIBLE
                binding.tvAnswerText.text = "Toque em 'Mostrar resposta' ou aperte Próxima ou Play no volante."
                binding.btnShowAnswer.visibility = View.VISIBLE
                binding.btnShowAnswer.setText(R.string.show_answer)
                binding.btnShowAnswer.isEnabled = true
                binding.layoutGradeButtons.visibility = View.GONE
            } else {
                binding.tvCardSideBadge.text = if (state.isPaused) "PAUSADO (R)" else state.shownPart?.label?.uppercase()
                binding.dividerAnswer.visibility = View.VISIBLE
                binding.tvAnswerText.visibility = View.VISIBLE
                showCardText(binding.tvAnswerText, state.shownPart?.text ?: card.answerText)
                val nextPart = state.nextPart
                binding.btnShowAnswer.visibility = if (nextPart != null) View.VISIBLE else View.GONE
                binding.btnShowAnswer.isEnabled = true
                binding.btnShowAnswer.text = nextPart?.let { getString(R.string.read_part, it.buttonLabel) }
                binding.layoutGradeButtons.visibility = View.VISIBLE

                binding.btnHard.visibility = if (card.buttonCount >= 3) View.VISIBLE else View.GONE
                binding.btnEasy.visibility = if (card.buttonCount >= 4) View.VISIBLE else View.GONE
            }
        } catch (t: Throwable) {
            AnkiDriveApp.saveError(this, "RenderState", t)
            binding.tvStatusBanner.text = "Erro na tela: ${t.javaClass.simpleName}: ${t.message}"
        }
    }

    /** Equations are drawn in the text, and need the width of the view. */
    private fun showCardText(view: TextView, display: DisplayText) {
        if (display.equations.isEmpty()) {
            view.text = display.text
            return
        }
        // The state changes more often than the card: do not lay out the same equations again.
        val current = display to view.width
        if (view.getTag(R.id.equation_text) == current && view.text.toString() == display.text) return
        view.text = EquationDrawing.styled(
            this, display, view.textSize, view.currentTextColor,
            maxWidth = view.width - view.paddingLeft - view.paddingRight
        )
        view.setTag(R.id.equation_text, current)
        if (view.width == 0) view.doOnLayout { it.post { showCardText(view, display) } }
    }

    private fun setUtilityButtonsEnabled(enabled: Boolean) {
        binding.btnReplay.isEnabled = enabled
        binding.btnSkip.isEnabled = enabled
        binding.btnBury.isEnabled = enabled
        binding.btnPauseStop.isEnabled = enabled
    }

    private fun sendGrade(ease: Int) {
        sendCustomAction(
            AnkiDriveService.ACTION_GRADE,
            Bundle().apply { putInt(AnkiDriveService.EXTRA_EASE, ease) }
        )
    }

    private fun sendCustomAction(action: String, extras: Bundle? = null) {
        withTransport { it.sendCustomAction(action, extras) }
    }

    /** Runs [block] against the session's transport controls; never lets a failure crash the UI. */
    private fun withTransport(block: (MediaControllerCompat.TransportControls) -> Unit) {
        val c = controller
        if (c == null) {
            connectToService()
            Toast.makeText(this, "Conectando ao Anki Drive… tente de novo em instantes.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            block(c.transportControls)
        } catch (t: Throwable) {
            AnkiDriveApp.saveError(this, "TransportControl", t)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val state = SessionStateStore.state.value
        if (!state.isActive || state.currentCard == null) {
            return super.onKeyDown(keyCode, event)
        }
        // A key that is held down is one press.
        if (event != null && event.repeatCount > 0) return true
        when (keyCode) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER -> {
                if (state.side == CardSide.QUESTION) {
                    sendCustomAction(AnkiDriveService.ACTION_FLIP)
                } else {
                    sendGrade(AnkiContract.EASE_GOOD)
                }
                return true
            }
            KeyEvent.KEYCODE_1 -> {
                if (state.side == CardSide.ANSWER) sendGrade(AnkiContract.EASE_AGAIN)
                return true
            }
            KeyEvent.KEYCODE_2 -> {
                if (state.side == CardSide.ANSWER) sendGrade(AnkiContract.EASE_HARD)
                return true
            }
            KeyEvent.KEYCODE_3 -> {
                if (state.side == CardSide.ANSWER) sendGrade(AnkiContract.EASE_GOOD)
                return true
            }
            KeyEvent.KEYCODE_4 -> {
                if (state.side == CardSide.ANSWER) sendGrade(AnkiContract.EASE_EASY)
                return true
            }
            KeyEvent.KEYCODE_R -> {
                sendCustomAction(AnkiDriveService.ACTION_REPLAY)
                return true
            }
            KeyEvent.KEYCODE_E -> {
                sendCustomAction(AnkiDriveService.ACTION_NEXT_PART)
                return true
            }
            KeyEvent.KEYCODE_S -> {
                sendCustomAction(AnkiDriveService.ACTION_SKIP)
                return true
            }
            KeyEvent.KEYCODE_B -> {
                sendCustomAction(AnkiDriveService.ACTION_BURY)
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
