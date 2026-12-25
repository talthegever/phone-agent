package com.phoneagent.app.ui

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.phoneagent.app.BuildConfig
import com.phoneagent.app.action.ActionExecutor
import com.phoneagent.app.action.ExecutionResult
import com.phoneagent.app.databinding.ActivityMainBinding
import com.phoneagent.app.diagnostics.AppLog
import com.phoneagent.app.diagnostics.Report
import com.phoneagent.app.intent.ActionIntent
import com.phoneagent.app.intent.CommandInterpreter
import com.phoneagent.app.intent.Interpretation
import com.phoneagent.app.network.BrainClient
import com.phoneagent.app.permissions.PermissionManager
import com.phoneagent.app.reminder.ReminderScheduler
import com.phoneagent.app.resolver.ResolvedContact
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
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
            AppLog.d("permissions answered: $answers")
            promptForMissingSpecialPermissions()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.versionText.text = "v${BuildConfig.VERSION_NAME}"

        settings = SettingsStore(this)
        speech = SpeechModule(this)
        executor = ActionExecutor(applicationContext)

        binding.sendButton.setOnClickListener {
            val text = binding.commandInput.text.toString().trim()
            if (text.isNotEmpty()) {
                binding.commandInput.text.clear()
                handleCommand(text)
            }
        }

        binding.micButton.setOnClickListener { startVoiceInput() }
        binding.reportButton.setOnClickListener { reportProblem() }
        binding.settingsButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        AppLog.d("screen opened: " + Report.state(this).joinToString("; "))
        // A force-stop drops the alarms, and MIUI may not deliver the restart
        // broadcast (BootReceiver), so opening the app sets them again too.
        lifecycleScope.launch(Dispatchers.IO) { ReminderScheduler(applicationContext).restore("app opened") }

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
        AppLog.d("screen closed" + if (openQuestion != null) ", dropping an open question" else "")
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
        AppLog.d((if (isVoiceInput) "spoken" else "typed") + ", retry $retryCount, question open: ${openQuestion != null}")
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
                    val outcome = run(result.action)
                    // Only names have one, and a name that wasn't found did nothing.
                    val alternative = result.alternative
                    if (outcome is ExecutionResult.Failure && alternative != null) {
                        appendLog("trying without the repeat: $alternative")
                        run(alternative)
                    }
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
                result.cause?.let { AppLog.e("server request failed", it) }
                appendLog("PhoneAgent: sorry, could you say that again?")
                // Bounded: an unreachable server or a persistently
                // unrecognized command must not re-trigger the mic forever.
                if (isVoiceInput && retryCount < MAX_VOICE_RETRIES) {
                    startVoiceInput(retryCount + 1)
                }
            }
        }
    }

    private suspend fun run(action: ActionIntent): ExecutionResult {
        val outcome = withContext(Dispatchers.IO) { executor.execute(action) }
        appendLog("did: ${outcome.message}")
        if (outcome is ExecutionResult.Choose) choose(outcome.contacts)
        return outcome
    }

    private fun choose(contacts: List<ResolvedContact>) {
        val labels = contacts.map { "${it.displayName}\n${it.phoneNumber}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Call who?")
            .setItems(labels) { _, at ->
                val chosen = contacts[at]
                appendLog("chosen: ${chosen.displayName}")
                lifecycleScope.launch { run(ActionIntent.Call(chosen.displayName, chosen.phoneNumber)) }
            }
            .setNegativeButton("Cancel") { _, _ -> appendLog("did: nobody chosen, so no call.") }
            .show()
    }

    /** The server request for [CommandInterpreter], or null when no server is configured. */
    private fun serverCall(): ((String) -> String)? {
        if (!settings.isConfigured) return null
        val host = settings.serverHost
        val port = settings.serverPort
        return { text ->
            AppLog.d("calling brain server at $host:$port")
            BrainClient(host, port).parseIntent(text).also { AppLog.d("raw response: $it") }
        }
    }

    /** Lets the user say what went wrong and send the log, with no debugging connection. */
    private fun reportProblem() {
        val note = EditText(this).apply { hint = "What went wrong? (optional)" }
        fun withNote(send: () -> Unit) {
            val text = note.text.toString().trim()
            AppLog.d("=== PROBLEM REPORTED: ${text.ifEmpty { "(no note)" }}")
            send()
        }
        AlertDialog.Builder(this)
            .setTitle("Report a problem")
            .setMessage("The log holds what you said, names of contacts and apps, numbers dialled and reminder titles.")
            .setView(note)
            .setPositiveButton("Send file") { _, _ -> withNote { Report.share(this) } }
            .setNeutralButton("Copy text") { _, _ ->
                withNote { Report.copy(this) }
                Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun appendLog(line: String) {
        AppLog.d(line)
        binding.logText.append("$line\n")
        binding.logScroll.post { binding.logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    companion object {
        private const val MAX_VOICE_RETRIES = 2
    }
}
