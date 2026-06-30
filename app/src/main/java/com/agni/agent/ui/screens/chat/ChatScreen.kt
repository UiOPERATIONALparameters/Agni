package com.agni.agent.ui.screens.chat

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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.agni.agent.core.accessibility.ServiceHub
import com.agni.agent.core.runtime.AgentForegroundService
import com.agni.agent.ui.Routes
import com.agni.agent.ui.components.AgniMark
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(nav: NavController, vm: ChatViewModel = hiltViewModel()) {
    val state by vm.state.collectAsState()
    val openSettings by vm.openSettingsFlag.collectAsState()
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }

    LaunchedEffect(openSettings) {
        if (openSettings) {
            val intent = android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            nav.context.startActivity(intent)
            vm.consumeOpenSettingsFlag()
        }
    }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AgniMark()
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { nav.navigate(Routes.HISTORY) }) {
                    Icon(Icons.Default.History, contentDescription = "History")
                }
                IconButton(onClick = { nav.navigate(Routes.PROVIDERS) }) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings")
                }
            }
        },
        bottomBar = {
            Surface(
                tonalElevation = 2.dp,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .navigationBarsPadding(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        placeholder = { Text("Tell Agni what to do…") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(20.dp),
                        maxLines = 5,
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledIconButton(
                        onClick = {
                            if (prompt.isNotBlank()) {
                                vm.startTask(prompt)
                                prompt = ""
                                nav.navigate(Routes.RUNNING)
                            }
                        },
                        shape = RoundedCornerShape(20.dp),
                        enabled = prompt.isNotBlank() && state.accessibilityEnabled && state.hasProvider,
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Send")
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
            // Status badges
            if (!state.accessibilityEnabled || !state.hasProvider) {
                Spacer(Modifier.height(16.dp))
                SetupWarnings(
                    accessibilityEnabled = state.accessibilityEnabled,
                    hasProvider = state.hasProvider,
                    onEnableAccessibility = { vm.openAccessibilitySettings() },
                    onAddProvider = { nav.navigate(Routes.PROVIDERS) },
                )
            }

            // Suggestions
            Spacer(Modifier.height(24.dp))
            Text(
                "Try",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(Suggestions) { s ->
                    SuggestionCard(
                        title = s.title,
                        description = s.description,
                        icon = s.icon,
                        onClick = {
                            prompt = s.title
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupWarnings(
    accessibilityEnabled: Boolean,
    hasProvider: Boolean,
    onEnableAccessibility: () -> Unit,
    onAddProvider: () -> Unit,
) {
    if (!accessibilityEnabled) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Accessibility not enabled", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Agni needs accessibility to control your phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onEnableAccessibility) { Text("Enable") }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    if (!hasProvider) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.VpnKey, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("No LLM provider", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Add an API key + base URL to use Agni.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onAddProvider) { Text("Add") }
            }
        }
    }
}

@Composable
private fun SuggestionCard(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class Suggestion(val title: String, val description: String, val icon: ImageVector)

private val Suggestions = listOf(
    Suggestion(
        title = "Open YouTube and play lofi music",
        description = "Agni will open the YouTube app, search 'lofi', and tap the first result",
        icon = Icons.Default.PlayCircle,
    ),
    Suggestion(
        title = "Reply to the last WhatsApp message with 'ok'",
        description = "Opens WhatsApp, taps the most recent chat, types 'ok', and sends",
        icon = Icons.Default.Forum,
    ),
    Suggestion(
        title = "Set a 10-minute timer",
        description = "Opens the Clock app, navigates to Timer, sets 10 minutes, starts",
        icon = Icons.Default.Timer,
    ),
    Suggestion(
        title = "Search 'best ramen near me' on Google Maps",
        description = "Opens Maps, types the query, and shows results",
        icon = Icons.Default.Map,
    ),
)
