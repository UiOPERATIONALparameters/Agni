package com.agni.agent.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.agni.agent.ui.screens.chat.ChatScreen
import com.agni.agent.ui.screens.history.HistoryScreen
import com.agni.agent.ui.screens.onboarding.OnboardingScreen
import com.agni.agent.ui.screens.providers.ProvidersScreen
import com.agni.agent.ui.screens.running.RunningScreen
import com.agni.agent.ui.theme.AgniTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AgniTheme {
                AgniApp()
            }
        }
    }
}

@Composable
fun AgniApp() {
    val nav = rememberNavController()
    Surface(modifier = Modifier.fillMaxSize()) {
        NavHost(navController = nav, startDestination = Routes.CHAT) {
            composable(Routes.ONBOARDING) { OnboardingScreen(nav) }
            composable(Routes.CHAT) { ChatScreen(nav) }
            composable(Routes.RUNNING) { RunningScreen(nav) }
            composable(Routes.PROVIDERS) { ProvidersScreen(nav) }
            composable(Routes.HISTORY) { HistoryScreen(nav) }
        }
    }
}

object Routes {
    const val ONBOARDING = "onboarding"
    const val CHAT = "chat"
    const val RUNNING = "running"
    const val PROVIDERS = "providers"
    const val HISTORY = "history"
}
