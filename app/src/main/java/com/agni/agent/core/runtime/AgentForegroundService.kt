package com.agni.agent.core.runtime

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.agni.agent.AgniApp
import com.agni.agent.R
import com.agni.agent.core.agent.AgentEngine
import com.agni.agent.core.agent.AgentEvent
import com.agni.agent.core.agent.ProviderConfig
import com.agni.agent.core.storage.AppDatabase
import com.agni.agent.core.storage.ProviderProfileEntity
import com.agni.agent.core.storage.TaskEntity
import com.agni.agent.core.storage.UsageEntity
import com.agni.agent.ui.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service that runs the agent loop while a task is active.
 *
 * Required because:
 *   - On Android 14+, foreground services must declare a type (we use `specialUse`)
 *   - The accessibility service alone can't hold the CPU awake; this one can
 *     via the wake-lock implied by FOREGROUND_SERVICE
 *   - It gives us a persistent notification with a Stop button — the user
 *     always knows the agent is running and can halt it instantly
 *
 * When no task is running, the service still runs (foreground) but with an
 * "Agni is ready" idle notification. This keeps the service alive so the
 * accessibility service stays bound and snapshot-able.
 */
@AndroidEntryPoint
class AgentForegroundService : LifecycleService() {

    @Inject lateinit var agentEngine: AgentEngine
    @Inject lateinit var db: AppDatabase
    @Inject lateinit var keystore: com.agni.agent.core.security.KeystoreSecretBox

    private val _state = MutableStateFlow<RuntimeState>(RuntimeState.Idle)
    val state: StateFlow<RuntimeState> = _state.asStateFlow()

    private var currentTaskJob: kotlinx.coroutines.Job? = null

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null  // not bindable — started-mode service
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIF_ID, buildIdleNotification())
        // Subscribe to agent events → update notification
        lifecycleScope.launch {
            agentEngine.events.collect { ev -> handleAgentEvent(ev) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_START_TASK -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                val prompt = intent.getStringExtra(EXTRA_PROMPT).orEmpty()
                val providerId = intent.getLongExtra(EXTRA_PROVIDER_ID, -1L)
                if (taskId > 0) startTask(taskId, prompt, providerId)
            }
            ACTION_STOP_TASK -> stopCurrentTask()
            ACTION_STOP_SERVICE -> { stopCurrentTask(); stopSelf() }
        }
        return START_STICKY
    }

    private fun startTask(taskId: Long, prompt: String, providerId: Long) {
        if (currentTaskJob?.isActive == true) return
        currentTaskJob = lifecycleScope.launch {
            val profile = if (providerId > 0) db.providerProfileDao().getById(providerId) else db.providerProfileDao().getDefault()
            if (profile == null) {
                _state.value = RuntimeState.Error("No provider profile configured. Add one in Settings → Providers.")
                updateNotification(buildErrorNotification("No provider profile configured."))
                return@launch
            }
            try {
                _state.value = RuntimeState.Running(taskId, prompt)
                updateNotification(buildRunningNotification(prompt))

                // Mark task as running
                val task = db.taskDao().getById(taskId)
                if (task != null) {
                    db.taskDao().update(task.copy(status = "running", startedAt = System.currentTimeMillis(), providerProfileId = profile.id))
                }

                var tokensIn = 0L
                var tokensOut = 0L
                var stepCount = 0
                // Subscribe to events to track stats
                val statsJob = lifecycleScope.launch {
                    agentEngine.events.collect { ev ->
                        when (ev) {
                            is AgentEvent.StepStarted -> stepCount = ev.stepNumber
                            is AgentEvent.StepCompleted -> { tokensIn += ev.tokensIn; tokensOut += ev.tokensOut }
                            else -> {}
                        }
                    }
                }

                val finished = agentEngine.runTask(
                    taskId = taskId,
                    taskPrompt = prompt,
                    providerConfig = resolveProviderConfig(profile),
                    maxSteps = 25,
                ) { question ->
                    // For now, we auto-decline — proper UX will surface this in the UI later
                    null
                }

                statsJob.cancel()

                // Persist final state
                val finalTask = db.taskDao().getById(taskId)
                if (finalTask != null) {
                    db.taskDao().update(finalTask.copy(
                        status = if (finished.success) "completed" else "failed",
                        finishedAt = System.currentTimeMillis(),
                        stepCount = stepCount,
                        tokensIn = tokensIn,
                        tokensOut = tokensOut,
                        result = finished.result,
                        errorMessage = finished.error,
                    ))
                }
                if (tokensIn > 0 || tokensOut > 0) {
                    db.usageDao().insert(
                        UsageEntity(
                            providerProfileId = profile.id,
                            taskId = taskId,
                            tokensIn = tokensIn,
                            tokensOut = tokensOut,
                            model = profile.model,
                        )
                    )
                }
                _state.value = if (finished.success) RuntimeState.Completed(taskId, finished.result) else RuntimeState.Error(finished.error ?: "Task failed")
            } catch (e: Throwable) {
                _state.value = RuntimeState.Error(e.message ?: e.javaClass.simpleName)
                db.taskDao().setStatus(taskId, "failed", System.currentTimeMillis())
            } finally {
                updateNotification(buildIdleNotification())
                _state.value = RuntimeState.Idle
            }
        }
    }

    private fun stopCurrentTask() {
        currentTaskJob?.cancel()
        currentTaskJob = null
        _state.value = RuntimeState.Idle
        updateNotification(buildIdleNotification())
    }

    private fun handleAgentEvent(ev: AgentEvent) {
        when (ev) {
            is AgentEvent.StepStarted -> {
                updateNotification(buildRunningNotification((_state.value as? RuntimeState.Running)?.prompt ?: "Working", step = ev.stepNumber))
            }
            is AgentEvent.Error -> {
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(NOTIF_ERR_ID, buildErrorNotification(ev.message))
            }
            else -> { /* UI subscribes directly to agentEngine.events */ }
        }
    }

    // ───────────────────────── notifications ─────────────────────────

    private fun buildIdleNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, AgniApp.CHANNEL_AGENT)
            .setContentTitle(getString(R.string.notif_agent_idle))
            .setContentText("Tap to open Agni")
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .build()
    }

    private fun buildRunningNotification(prompt: String, step: Int? = null): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, AgentForegroundService::class.java).setAction(ACTION_STOP_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val title = if (step != null) "${getString(R.string.notif_agent_running)} · step $step"
                    else getString(R.string.notif_agent_running)
        return NotificationCompat.Builder(this, AgniApp.CHANNEL_AGENT)
            .setContentTitle(title)
            .setContentText(prompt.take(60))
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.notif_action_stop), stopIntent)
            .build()
    }

    private fun buildErrorNotification(message: String): Notification {
        return NotificationCompat.Builder(this, AgniApp.CHANNEL_ERRORS)
            .setContentTitle("Agni error")
            .setContentText(message.take(80))
            .setSmallIcon(R.drawable.ic_notification)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    }

    private fun updateNotification(n: Notification) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, n)
    }

    private fun resolveProviderConfig(profile: ProviderProfileEntity): ProviderConfig {
        val key = keystore.decrypt(profile.apiKeyCipher)
        return ProviderConfig(
            baseUrl = profile.baseUrl,
            apiKey = key,
            model = profile.model,
            visionSupported = profile.visionSupported,
            toolCallSupported = profile.toolCallSupported,
        )
    }

    companion object {
        const val NOTIF_ID = 1001
        const val NOTIF_ERR_ID = 1002

        const val ACTION_START_TASK = "com.agni.agent.START_TASK"
        const val ACTION_STOP_TASK = "com.agni.agent.STOP_TASK"
        const val ACTION_STOP_SERVICE = "com.agni.agent.STOP_SERVICE"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_PROMPT = "prompt"
        const val EXTRA_PROVIDER_ID = "provider_id"

        fun startTask(context: Context, taskId: Long, prompt: String, providerId: Long) {
            val intent = Intent(context, AgentForegroundService::class.java).apply {
                action = ACTION_START_TASK
                putExtra(EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_PROMPT, prompt)
                putExtra(EXTRA_PROVIDER_ID, providerId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopTask(context: Context) {
            val intent = Intent(context, AgentForegroundService::class.java).setAction(ACTION_STOP_TASK)
            context.startService(intent)
        }
    }
}

sealed class RuntimeState {
    object Idle : RuntimeState()
    data class Running(val taskId: Long, val prompt: String) : RuntimeState()
    data class Completed(val taskId: Long, val result: String?) : RuntimeState()
    data class Error(val message: String) : RuntimeState()
}
