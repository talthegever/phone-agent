package com.phoneagent.app.ui

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.phoneagent.app.action.ActionExecutor
import com.phoneagent.app.databinding.ActivityMainBinding
import com.phoneagent.app.intent.CommandInterpreter
import com.phoneagent.app.intent.Interpretation
import com.phoneagent.app.network.BrainClient
import com.phoneagent.app.permissions.PermissionManager
import com.phoneagent.app.settings.SettingsStore
import com.phoneagent.app.speech.SpeechModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * The whole v1 UI: type or speak a command, see heard -> understood -> did
 * in the log. See design.txt section 4 for the component breakdown this
 * wires together.
 */
class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var settings: SettingsStore
    private lateinit var speech: SpeechModule
    private lateinit var executor: ActionExecutor

    /** The am-or-pm question waiting for a reply, if any. */
    private var openQuestion: Interpretation.Asks? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            promptForMissingSpecialPermissions()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        settings = SettingsStore(this)
        speech = SpeechModule(this)
        executor = ActionExecutor(applicationContext)

        binding.sendButton.setOnClickListener {
            Log.d(TAG, "sendButton clicked")
            val text = binding.commandInput.text.toString().trim()
            if (text.isNotEmpty()) {
                binding.commandInput.text.clear()
                handleCommand(text)
            } else {
                Log.d(TAG, "sendButton clicked with empty input, ignoring")
            }
        }

        binding.micButton.setOnClickListener { startVoiceInput() }
        binding.settingsButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        // Ask for everything the fixed v1 action set can possibly need up
        // front, on first open - not lazily when a command happens to fail.
        // Standard runtime permissions go through the system dialog first;
        // exact alarms can't be requested that way, so it's chained as an
        // explanatory prompt once the runtime dialog is out of the way.
        val missing = PermissionManager.missingPermissions(this)
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            promptForMissingSpecialPermissions()
        }
    }

    private data class SpecialPermissionPrompt(val title: String, val message: String, val settingsIntent: Intent)

    private fun promptForMissingSpecialPermissions() {
        val prompts = buildList {
            if (!PermissionManager.canScheduleExactAlarms(this@MainActivity)) {
                add(
                    SpecialPermissionPrompt(
                        title = "Exact alarms needed",
                        message = "PhoneAgent needs \"Alarms & reminders\" access to fire CreateReminder " +
                            "notifications on time.",
                        settingsIntent = Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:$packageName"),
                        ),
                    ),
                )
            }
        }
        showPromptsSequentially(prompts)
    }

    private fun showPromptsSequentially(prompts: List<SpecialPermissionPrompt>) {
        val prompt = prompts.firstOrNull() ?: return
        AlertDialog.Builder(this)
            .setTitle(prompt.title)
            .setMessage(prompt.message)
            .setPositiveButton("Open Settings") { _, _ -> startActivity(prompt.settingsIntent) }
            .setNegativeButton("Later", null)
            .setOnDismissListener { showPromptsSequentially(prompts.drop(1)) }
            .show()
    }

    override fun onResume() {
        super.onResume()
        updateServerStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
        speech.stop()
    }

    private fun updateServerStatus() {
        binding.serverStatusText.text = if (settings.isConfigured) {
            "Server: ${settings.serverHost}:${settings.serverPort}"
        } else {
            "No server - simple commands only (add one in Settings)"
        }
    }

    private fun startVoiceInput(retryCount: Int = 0) {
        appendLog("listening...")
        speech.startListening(
            onResult = { text -> runOnUiThread { handleCommand(text, isVoiceInput = true, retryCount = retryCount) } },
            onError = { message ->
                runOnUiThread {
                    appendLog("error: $message")
                    // Silence is no answer: ask again, or give up and say so.
                    openQuestion?.let { respond(it.unanswered(), isVoiceInput = true, retryCount = 0) }
                }
            },
        )
    }

    private fun handleCommand(text: String, isVoiceInput: Boolean = false, retryCount: Int = 0) {
        appendLog("heard: $text")
        val interpreter = CommandInterpreter(serverCall())
        val open = openQuestion

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { interpreter.interpret(text, open = open) }
            respond(result, isVoiceInput, retryCount)
        }
    }

    /**
     * Decision 2. NotUnderstood: ask again, since a misheard command is worth
     * repeating. Asks: only am or pm is missing, so ask for just that.
     * Understood but the execution failed (no such app, missing permission, a
     * past time, ...): show why and stop, as repeating changes nothing.
     */
    private fun respond(result: Interpretation, isVoiceInput: Boolean, retryCount: Int) {
        openQuestion = result as? Interpretation.Asks
        when (result) {
            is Interpretation.Understood -> {
                appendLog("understood (${result.source.name.lowercase(Locale.ROOT)}): ${result.action}")
                lifecycleScope.launch {
                    val outcome = withContext(Dispatchers.IO) { executor.execute(result.action) }
                    appendLog("did: ${outcome.message}")
                }
            }
            is Interpretation.Asks -> {
                appendLog("PhoneAgent: ${result.question.text}")
                // Bounded by retriesLeft.
                if (isVoiceInput) startVoiceInput()
            }
            is Interpretation.Dropped -> appendLog("did: ${result.reason}")
            is Interpretation.NotUnderstood -> {
                appendLog("did: ${result.reason}")
                result.cause?.let { Log.e(TAG, "server request failed", it) }
                appendLog("PhoneAgent: sorry, could you say that again?")
                // Bounded: an unreachable server or a persistently
                // unrecognized command must not re-trigger the mic forever.
                if (isVoiceInput && retryCount < MAX_VOICE_RETRIES) {
                    startVoiceInput(retryCount + 1)
                }
            }
        }
    }

    /** The server request for [CommandInterpreter], or null when no server is configured. */
    private fun serverCall(): ((String) -> String)? {
        if (!settings.isConfigured) return null
        val host = settings.serverHost
        val port = settings.serverPort
        return { text ->
            Log.d(TAG, "calling brain server at $host:$port")
            BrainClient(host, port).parseIntent(text).also { Log.d(TAG, "raw response: $it") }
        }
    }

    private fun appendLog(line: String) {
        Log.d(TAG, line)
        binding.logText.append("$line\n")
        binding.logScroll.post { binding.logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    companion object {
        private const val TAG = "PhoneAgent"
        private const val MAX_VOICE_RETRIES = 2
    }
}
