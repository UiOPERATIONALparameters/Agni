package com.agni.agent.ui.screens.history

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.agni.agent.core.storage.TaskEntity
import com.agni.agent.ui.components.AgniMark
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun HistoryScreen(nav: NavController, vm: HistoryViewModel = hiltViewModel()) {
    val tasks by vm.tasks.collectAsState()
    val tokensIn by vm.tokensIn.collectAsState()
    val tokensOut by vm.tokensOut.collectAsState()

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { nav.popBackStack() }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
                Spacer(Modifier.weight(1f))
                AgniMark()
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(48.dp))
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 20.dp),
        ) {
            Text(
                "History",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium),
            )
            Text(
                "Total: ${(tokensIn + tokensOut).formatWithCommas()} tokens (${tokensIn.formatWithCommas()} in, ${tokensOut.formatWithCommas()} out)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(16.dp))
            if (tasks.isEmpty()) {
                Text(
                    "No tasks yet. Try one from the chat screen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(tasks) { task -> TaskRow(task) }
                }
            }
        }
    }
}

@Composable
private fun TaskRow(task: TaskEntity) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(task.status)
                Spacer(Modifier.width(12.dp))
                Text(
                    task.userPrompt,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    formatTime(task.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (task.result != null || task.errorMessage != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    task.result ?: task.errorMessage ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (task.stepCount > 0 || task.tokensIn > 0 || task.tokensOut > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "${task.stepCount} steps · ${task.tokensIn + task.tokensOut} tokens",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatusDot(status: String) {
    val color = when (status) {
        "completed" -> MaterialTheme.colorScheme.primary
        "running" -> MaterialTheme.colorScheme.tertiary
        "failed" -> MaterialTheme.colorScheme.error
        "cancelled" -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.outline
    }
    Surface(color = color, shape = RoundedCornerShape(50), modifier = Modifier.size(10.dp)) {}
}

private fun formatTime(ts: Long): String {
    val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    return fmt.format(Date(ts))
}

private fun Long.formatWithCommas(): String =
    String.format("%,d", this)
