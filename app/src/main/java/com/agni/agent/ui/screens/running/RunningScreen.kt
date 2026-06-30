package com.agni.agent.ui.screens.running

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.agni.agent.core.agent.AgentEvent
import com.agni.agent.core.runtime.AgentForegroundService
import com.agni.agent.core.runtime.RuntimeState
import com.agni.agent.ui.components.AgniMark
import java.io.File

@Composable
fun RunningScreen(nav: NavController, vm: RunningViewModel = hiltViewModel()) {
    val events by vm.events.collectAsState()
    val state by vm.runtimeState.collectAsState()

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { nav.popBackStack() }) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
                Spacer(Modifier.weight(1f))
                AgniMark()
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(48.dp))
            }
        },
        bottomBar = {
            Surface(
                tonalElevation = 2.dp,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val ctx = nav.context
                            AgentForegroundService.stopTask(ctx)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Stop task")
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 20.dp),
        ) {
            // Header — current step indicator
            val latestStep = events.lastOrNull { it is AgentEvent.StepStarted } as? AgentEvent.StepStarted
            val isRunning = state is RuntimeState.Running
            val headerText = when (state) {
                is RuntimeState.Running -> "Working${if (latestStep != null) " · step ${latestStep.stepNumber}" else ""}"
                is RuntimeState.Completed -> "Done"
                is RuntimeState.Error -> "Stopped"
                RuntimeState.Idle -> "Ready"
            }
            Text(
                headerText,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                state.toString().substringAfter('.').substringBefore('('),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Latest screenshot
            val latestSnapshot = events.lastOrNull { it is AgentEvent.Snapshot } as? AgentEvent.Snapshot
            if (latestSnapshot != null) {
                Spacer(Modifier.height(16.dp))
                latestSnapshot.snapshot.screenshotPath?.let { path ->
                    ScreenshotCard(path)
                }
            }

            // Latest thought
            val latestAction = events.lastOrNull { it is AgentEvent.ActionDecided } as? AgentEvent.ActionDecided
            if (latestAction != null) {
                Spacer(Modifier.height(16.dp))
                ThoughtCard(
                    thought = latestAction.action.thought,
                    action = latestAction.action.action,
                    confidence = latestAction.action.confidence,
                )
            }

            // Action log
            Spacer(Modifier.height(24.dp))
            Text(
                "Log",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(events.reversed()) { ev -> LogRow(ev) }
            }
        }
    }
}

@Composable
private fun ScreenshotCard(path: String) {
    val bmp = remember(path) {
        try { BitmapFactory.decodeFile(path) } catch (_: Throwable) { null }
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Current screen",
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp)),
            )
        } else {
            Text(
                "Screenshot unavailable",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun ThoughtCard(thought: String, action: String, confidence: Float) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                thought,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssistChip(
                    onClick = {},
                    label = { Text(action, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace) },
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "confidence ${(confidence * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LogRow(ev: AgentEvent) {
    val (icon, text) = when (ev) {
        is AgentEvent.StepStarted -> Icons.Default.PlayArrow to "Step ${ev.stepNumber}"
        is AgentEvent.Snapshot -> Icons.Default.Image to "Snapshot (${ev.snapshot.elements.size} elements)"
        is AgentEvent.LlmThinking -> Icons.Default.Psychology to "LLM: ${ev.partial}"
        is AgentEvent.ActionDecided -> Icons.Default.Lightbulb to "Decided: ${ev.action.action} — ${ev.action.thought.take(80)}"
        is AgentEvent.ActionExecuting -> Icons.Default.Build to "Executing: ${ev.action.action}"
        is AgentEvent.ActionDone -> (if (ev.success) Icons.Default.Check else Icons.Default.Close) to
            "${ev.action.action} → ${if (ev.success) "OK" else "FAIL"}${ev.note?.let { " ($it)" } ?: ""}"
        is AgentEvent.StepCompleted -> Icons.Default.Done to "Step ${ev.stepNumber} done (in=${ev.tokensIn} out=${ev.tokensOut})"
        is AgentEvent.AskUser -> Icons.Default.Person to "Asking user: ${ev.message}"
        is AgentEvent.Finished -> (if (ev.success) Icons.Default.CheckCircle else Icons.Default.Error) to
            if (ev.success) "Completed: ${ev.result ?: ""}"
            else "Stopped: ${ev.error ?: ""}"
        is AgentEvent.Error -> Icons.Default.Warning to "Error: ${ev.message}"
        is AgentEvent.TaskStarted -> Icons.Default.RocketLaunch to "Task started: ${ev.taskPrompt}"
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}
