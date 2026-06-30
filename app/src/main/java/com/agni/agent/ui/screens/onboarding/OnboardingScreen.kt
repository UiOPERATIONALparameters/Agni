package com.agni.agent.ui.screens.onboarding

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavController
import com.agni.agent.ui.Routes
import com.agni.agent.ui.components.AgniMark
import kotlinx.coroutines.launch

/**
 * First-run onboarding flow.
 *
 * Walks the user through:
 *   1. What Agni is
 *   2. Enable accessibility (links to system Settings)
 *   3. Allow restricted settings (Android 14+ sideload workaround)
 *   4. Add an LLM provider (BYO API key + base URL)
 *   5. Privacy warning (screenshots go to cloud)
 */
@Composable
fun OnboardingScreen(nav: NavController) {
    val pages = remember { OnboardingPages }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val accessibilityEnabled by remember { mutableStateOf(false) }  // TODO: observe from ServiceHub

    Scaffold(
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { nav.navigate(Routes.CHAT) { popUpTo(0) } }) {
                    Text("Skip")
                }
                Button(
                    onClick = {
                        if (pagerState.currentPage < pages.size - 1) {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        } else {
                            nav.navigate(Routes.CHAT) { popUpTo(0) }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(if (pagerState.currentPage < pages.size - 1) "Next" else "Get started")
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            // Progress dots
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                repeat(pages.size) { i ->
                    val active = i == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (active) 8.dp else 6.dp)
                            .clip(RoundedCornerShape(50))
                            .padding(0.dp),
                    ) {
                        Surface(
                            color = if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxSize(),
                        ) {}
                    }
                }
            }

            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { i ->
                OnboardingPage(
                    page = pages[i],
                    accessibilityEnabled = accessibilityEnabled,
                    onEnableAccessibility = {
                        // Open system Accessibility settings
                        val intent = android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        nav.context.startActivity(intent)
                    },
                    onAddProvider = { nav.navigate(Routes.PROVIDERS) },
                    onOpenBatterySettings = {
                        val intent = android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        nav.context.startActivity(intent)
                    },
                )
            }
        }
    }
}

@Composable
private fun OnboardingPage(
    page: OnboardingPage,
    accessibilityEnabled: Boolean,
    onEnableAccessibility: () -> Unit,
    onAddProvider: () -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp).padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AgniMark()
        Spacer(Modifier.height(48.dp))
        Icon(
            imageVector = page.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp),
        )
        Spacer(Modifier.height(24.dp))
        Text(
            text = page.title,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = page.body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        if (page.action != null) {
            Spacer(Modifier.height(28.dp))
            when (page.action) {
                OnboardingAction.ENABLE_ACCESSIBILITY -> Button(
                    onClick = onEnableAccessibility,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.Accessibility, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open Accessibility settings")
                }
                OnboardingAction.ADD_PROVIDER -> OutlinedButton(
                    onClick = onAddProvider,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.VpnKey, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add an LLM provider")
                }
                OnboardingAction.OPEN_BATTERY -> OutlinedButton(
                    onClick = onOpenBatterySettings,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.BatteryFull, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Allow background running")
                }
            }
        }
    }
}

data class OnboardingPageData(
    val title: String,
    val body: String,
    val icon: ImageVector,
    val action: OnboardingAction? = null,
)

enum class OnboardingAction { ENABLE_ACCESSIBILITY, ADD_PROVIDER, OPEN_BATTERY }

private val OnboardingPages = listOf(
    OnboardingPageData(
        title = "Agni controls your phone",
        body = "Tell Agni what you want done in plain English. It reads your screen, taps buttons, types text, and navigates apps to complete the task for you. Bring your own AI provider — OpenAI, DeepSeek, OpenRouter, Anthropic, Gemini, or local Ollama.",
        icon = Icons.Default.LocalFireDepartment,
    ),
    OnboardingPageData(
        title = "Enable accessibility",
        body = "Agni uses Android's Accessibility Service to see your screen and tap on your behalf. This is the same permission Tasker and MacroDroid use. Tap below, find 'Agni Agent' in the list, and toggle it on.",
        icon = Icons.Default.Accessibility,
        action = OnboardingAction.ENABLE_ACCESSIBILITY,
    ),
    OnboardingPageData(
        title = "Allow restricted settings",
        body = "On Android 14+, sideloaded apps can't enable accessibility by default. After installing, long-press Agni in Settings → App info → tap the menu (⋮) → 'Allow restricted settings'. Then come back and enable accessibility.",
        icon = Icons.Default.Security,
    ),
    OnboardingPageData(
        title = "Add your AI provider",
        body = "Agni works with any OpenAI-compatible endpoint. Bring a base URL, an API key, and a model name. Works with OpenAI, OpenRouter, DeepSeek, Groq, Mistral, Qwen, Doubao, local Ollama, llama.cpp server, and more.",
        icon = Icons.Default.VpnKey,
        action = OnboardingAction.ADD_PROVIDER,
    ),
    OnboardingPageData(
        title = "A note on privacy",
        body = "When you use a cloud LLM, Agni sends screenshots of your screen to that provider to figure out what to tap. Your API key is encrypted on-device. For sensitive tasks, switch to local mode (Ollama / llama.cpp) — screenshots stay on your phone.",
        icon = Icons.Default.PrivacyTip,
    ),
    OnboardingPageData(
        title = "Let it run in background",
        body = "To keep Agni running while the screen is off, allow it to bypass battery optimization. This is optional but recommended for long tasks.",
        icon = Icons.Default.BatteryFull,
        action = OnboardingAction.OPEN_BATTERY,
    ),
)

private typealias OnboardingPage = OnboardingPageData
