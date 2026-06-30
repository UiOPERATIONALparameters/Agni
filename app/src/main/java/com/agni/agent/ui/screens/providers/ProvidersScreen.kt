package com.agni.agent.ui.screens.providers

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.agni.agent.ui.components.AgniMark
import com.agni.agent.ui.components.SectionHeader

@Composable
fun ProvidersScreen(nav: NavController, vm: ProvidersViewModel = hiltViewModel()) {
    val state by vm.state.collectAsState()

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AgniMark()
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { nav.popBackStack() }) { Text("Done") }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Text(
                "Providers",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium),
            )
            Text(
                "Bring your own API key + base URL. Any OpenAI-compatible endpoint works.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            SectionHeader("Your providers")
            if (state.profiles.isEmpty()) {
                Text(
                    "No providers yet. Add one below to start using Agni.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                state.profiles.forEach { p ->
                    ProfileRow(
                        name = p.name,
                        model = p.model,
                        baseUrl = p.baseUrl,
                        isDefault = p.isDefault,
                        onSetDefault = { vm.setDefault(p.id) },
                        onDelete = { vm.delete(p.id) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            SectionHeader("Add new provider")
            ProviderForm(
                state = state.formState,
                onStateChange = vm::updateForm,
                onSave = vm::saveProfile,
                onTest = vm::testConnection,
                testResult = state.testResult,
            )

            SectionHeader("Quick presets")
            PresetsList(onPick = vm::applyPreset)

            Spacer(Modifier.height(80.dp))
        }
    }
}

@Composable
private fun ProfileRow(
    name: String,
    model: String,
    baseUrl: String,
    isDefault: Boolean,
    onSetDefault: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    if (isDefault) {
                        Spacer(Modifier.width(8.dp))
                        AssistChip(
                            onClick = {},
                            label = { Text("default", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.height(20.dp),
                        )
                    }
                }
                Text(model, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(baseUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!isDefault) {
                IconButton(onClick = onSetDefault) {
                    Icon(Icons.Default.StarBorder, contentDescription = "Set as default")
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun ProviderForm(
    state: ProviderFormState,
    onStateChange: (ProviderFormState) -> Unit,
    onSave: () -> Unit,
    onTest: () -> Unit,
    testResult: TestResult?,
) {
    var showKey by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = state.name,
            onValueChange = { onStateChange(state.copy(name = it)) },
            label = { Text("Name") },
            placeholder = { Text("My OpenAI") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = state.baseUrl,
            onValueChange = { onStateChange(state.copy(baseUrl = it)) },
            label = { Text("Base URL") },
            placeholder = { Text("https://api.openai.com/v1") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = state.apiKey,
            onValueChange = { onStateChange(state.copy(apiKey = it)) },
            label = { Text("API key") },
            placeholder = { Text("sk-...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = "Toggle key visibility",
                    )
                }
            }
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = state.model,
            onValueChange = { onStateChange(state.copy(model = it)) },
            label = { Text("Model") },
            placeholder = { Text("gpt-4o-mini") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = state.visionSupported,
                onClick = { onStateChange(state.copy(visionSupported = !state.visionSupported)) },
                label = { Text("Vision") },
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = state.toolCallSupported,
                onClick = { onStateChange(state.copy(toolCallSupported = !state.toolCallSupported)) },
                label = { Text("Tool calls") },
            )
        }
        Spacer(Modifier.height(16.dp))
        Row {
            OutlinedButton(onClick = onTest, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                Text("Test connection")
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onSave, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f)) {
                Text("Save")
            }
        }
        when (testResult) {
            TestResult.Running -> Text("Testing…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            TestResult.Success -> Text("✓ Connected", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
            is TestResult.Failed -> Text("✗ ${testResult.message}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            null -> {}
        }
    }
}

@Composable
private fun PresetsList(onPick: (ProviderPreset) -> Unit) {
    Column {
        ProviderPreset.values().forEach { preset ->
            TextButton(
                onClick = { onPick(preset) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(preset.displayName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
                    Text("${preset.baseUrl} · ${preset.defaultModel}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
