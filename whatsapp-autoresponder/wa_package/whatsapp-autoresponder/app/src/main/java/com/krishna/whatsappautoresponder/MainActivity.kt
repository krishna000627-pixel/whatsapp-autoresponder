package com.krishna.whatsappautoresponder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.krishna.whatsappautoresponder.ui.screens.HomeScreen
import com.krishna.whatsappautoresponder.ui.screens.LogsScreen
import com.krishna.whatsappautoresponder.ui.screens.SettingsScreen
import com.krishna.whatsappautoresponder.ui.theme.AutoResponderTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AutoResponderTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavigation()
                }
            }
        }
    }
}

@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = "home") {
        composable("home")     { HomeScreen(navController) }
        composable("settings") { SettingsScreen(navController) }
        composable("logs")     { LogsScreen(navController) }
    }
}
