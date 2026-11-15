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
import com.phoneagent.app.action.ExecutionResult
import com.phoneagent.app.databinding.ActivityMainBinding
import com.phoneagent.app.intent.ActionIntent
import com.phoneagent.app.intent.IntentMapper
import com.phoneagent.app.network.BrainClient
import com.phoneagent.app.network.BrainServerException
import com.phoneagent.app.permissions.PermissionManager
import com.phoneagent.app.settings.SettingsStore
import com.phoneagent.app.speech.SpeechModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
            "Server not configured - open Settings"
        }
    }

    private fun startVoiceInput(retryCount: Int = 0) {
        appendLog("listening...")
        speech.startListening(
            onResult = { text -> runOnUiThread { handleCommand(text, isVoiceInput = true, retryCount = retryCount) } },
            onError = { message -> runOnUiThread { appendLog("error: $message") } },
        )
    }

    private fun handleCommand(text: String, isVoiceInput: Boolean = false, retryCount: Int = 0) {
        appendLog("heard: $text")

        if (!settings.isConfigured) {
            appendLog("did: server not configured - open Settings first")
            return
        }

        Log.d(TAG, "calling brain server at ${settings.serverHost}:${settings.serverPort}")

        lifecycleScope.launch {
            var action: ActionIntent? = null
            val result = withContext(Dispatchers.IO) {
                try {
                    val client = BrainClient(settings.serverHost, settings.serverPort)
                    val raw = client.parseIntent(text)
                    Log.d(TAG, "raw response: $raw")

                    val parsed = IntentMapper.fromJson(raw)
                    action = parsed
                    withContext(Dispatchers.Main) { appendLog("understood: $parsed") }

                    executor.execute(parsed)
                } catch (e: BrainServerException) {
                    // The server was reached but couldn't answer - most
                    // often its model provider (bad API key, rate limit).
                    Log.e(TAG, "server reported an error", e)
                    ExecutionResult.Failure("the server couldn't process that (${e.message})")
                } catch (e: Exception) {
                    Log.e(TAG, "request failed", e)
                    ExecutionResult.Failure("couldn't reach the server (${e.message})")
                }
            }

            appendLog("did: ${result.message}")

            // "Could you say that again?" only makes sense when we genuinely
            // didn't understand the command - the server was unreachable, or
            // the model itself returned Unknown. Once the model correctly
            // mapped the command to a real action (OpenApp, CloseApp, ...),
            // any Failure from here on is an *execution* problem - missing
            // permission, no matching app/contact, a time already in the
            // past, CloseApp not being supported, etc. Repeating the exact
            // same voice command changes nothing in those cases, so we show
            // the reason (already in the "did:" line above) and stop,
            // instead of re-prompting and re-opening the mic.
            val commandWasUnderstood = action != null && action !is ActionIntent.Unknown
            if (result is ExecutionResult.Failure && !commandWasUnderstood) {
                appendLog("PhoneAgent: sorry, could you say that again?")
                // Bounded: an unreachable server or a persistently
                // unrecognized command must not re-trigger the mic forever.
                if (isVoiceInput && retryCount < MAX_VOICE_RETRIES) {
                    startVoiceInput(retryCount + 1)
                }
            }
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
