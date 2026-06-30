package com.agni.agent

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import dagger.hilt.android.HiltAndroidApp

/**
 * Agni application entry point.
 *
 * Agni is an Android AI agent APK that controls your phone via the AccessibilityService,
 * powered by cloud or local LLMs. Bring your own API key + base URL — works with
 * OpenAI, Anthropic, Google Gemini, DeepSeek, OpenRouter, Groq, Mistral, Qwen,
 * Doubao, local Ollama, llama.cpp, and more.
 *
 * Inspired by the Doubao AI Phone's "Obric" assistant — but as a standalone,
 * sideloadable APK. Trade-off: we cannot use platform-signature permissions or
 * a headless VirtualDisplay, so the agent is foreground-modal (it brings the
 * target app forward to tap it). Everything else — multi-step planning, vision,
 * fast loop, BYO-key, safety guards — is fully achievable.
 */
@HiltAndroidApp
class AgniApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return

        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_AGENT,
                getString(R.string.notif_channel_agent),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_agent_desc)
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ERRORS,
                getString(R.string.notif_channel_errors),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notif_channel_errors_desc)
            }
        )
    }

    companion object {
        const val CHANNEL_AGENT = "agni.agent"
        const val CHANNEL_ERRORS = "agni.errors"
    }
}
