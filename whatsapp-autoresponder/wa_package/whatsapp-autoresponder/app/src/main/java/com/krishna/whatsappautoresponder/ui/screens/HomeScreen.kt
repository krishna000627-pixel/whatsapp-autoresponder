package com.krishna.whatsappautoresponder.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.krishna.whatsappautoresponder.ui.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    navController: NavController,
    vm: MainViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsState()
    val repliedCount by vm.repliedCount.collectAsState()
    val skippedCount by vm.skippedCount.collectAsState()
    val testResult by vm.testResult.collectAsState()

    val hasPermission = vm.hasNotificationListenerPermission()
    val isBatteryOk = vm.isBatteryOptimizationIgnored()
    val isActive = settings.isEnabled && hasPermission

    val green = Color(0xFF25D366)
    val orange = Color(0xFFFFB347)

    // Pulse animation for active state
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f, targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "scale"
    )

    val bgColor by animateColorAsState(
        targetValue = if (isActive) green.copy(alpha = 0.06f) else Color.Transparent,
        animationSpec = tween(700), label = "bg"
    )

    // Groq test dialog
    if (testResult != null) {
        AlertDialog(
            onDismissRequest = { vm.clearTestResult() },
            title = {
                Text(when (testResult) {
                    is MainViewModel.TestResult.Loading -> "Testing Groq..."
                    is MainViewModel.TestResult.Success -> "✅ Groq is Working"
                    is MainViewModel.TestResult.Error   -> "❌ Groq Error"
                    null -> ""
                })
            },
            text = {
                when (val r = testResult) {
                    is MainViewModel.TestResult.Loading ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(12.dp))
                            Text("Sending test message to Groq...")
                        }
                    is MainViewModel.TestResult.Success ->
                        Column {
                            Text("Groq replied:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(0.6f))
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "\"${r.reply}\"",
                                fontWeight = FontWeight.Medium,
                                color = green
                            )
                        }
                    is MainViewModel.TestResult.Error ->
                        Text(r.message, color = MaterialTheme.colorScheme.error)
                    null -> {}
                }
            },
            confirmButton = {
                if (testResult !is MainViewModel.TestResult.Loading) {
                    TextButton(onClick = { vm.clearTestResult() }) { Text("OK") }
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("WA Auto Responder", fontWeight = FontWeight.Bold) },
                actions = {
                    // Test Groq button
                    IconButton(onClick = {
                        vm.testGroq(settings.groqApiKey, settings.groqModel, settings.systemPrompt)
                    }) {
                        Icon(Icons.Default.BugReport, "Test Groq", tint = orange)
                    }
                    IconButton(onClick = { navController.navigate("settings") }) {
                        Icon(Icons.Default.Settings, "Settings")
                    }
                    IconButton(onClick = { navController.navigate("logs") }) {
                        Icon(Icons.Default.History, "Logs")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(bgColor),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(28.dp))

            // ── Big tap-to-toggle power button ────────────────────────────
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(if (isActive) 160.dp else 150.dp)
                    .scale(if (isActive) pulseScale else 1f)
                    .clip(CircleShape)
                    .background(
                        if (isActive) green.copy(alpha = 0.18f)
                        else MaterialTheme.colorScheme.surface
                    )
                    .clickable {
                        if (!hasPermission) {
                            vm.openNotificationListenerSettings(context)
                        } else {
                            vm.toggleEnabled(!settings.isEnabled)
                        }
                    }
            ) {
                Icon(
                    imageVector = if (isActive) Icons.Default.Power else Icons.Default.PowerSettingsNew,
                    contentDescription = "Toggle",
                    tint = if (isActive) green else MaterialTheme.colorScheme.onSurface.copy(0.4f),
                    modifier = Modifier.size(72.dp)
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = when {
                    !hasPermission       -> "Tap to grant permission"
                    settings.isEnabled   -> "Active — tap to stop"
                    else                 -> "Inactive — tap to start"
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    isActive       -> green
                    !hasPermission -> MaterialTheme.colorScheme.error
                    else           -> MaterialTheme.colorScheme.onBackground.copy(0.5f)
                }
            )

            Spacer(Modifier.height(20.dp))

            // ── Warning banners ────────────────────────────────────────────
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!hasPermission) {
                    BannerCard(
                        icon = Icons.Default.Notifications,
                        title = "Notification Access Required",
                        subtitle = "Tap the power button above to grant",
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (settings.groqApiKey.isBlank()) {
                    BannerCard(
                        icon = Icons.Default.Key,
                        title = "Groq API Key Missing",
                        subtitle = "Go to Settings to add it",
                        color = orange,
                        onClick = { navController.navigate("settings") }
                    )
                }

                if (!isBatteryOk) {
                    BannerCard(
                        icon = Icons.Default.BatteryAlert,
                        title = "Battery Optimization On",
                        subtitle = "Tap to disable — keeps app alive in background",
                        color = Color(0xFF5C9EFF),
                        onClick = { vm.requestIgnoreBatteryOptimization(context) }
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // ── Stats ──────────────────────────────────────────────────────
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatCard(Modifier.weight(1f), "Replied", "$repliedCount", Icons.Default.CheckCircle, green)
                StatCard(Modifier.weight(1f), "Skipped", "$skippedCount", Icons.Default.SkipNext, orange)
            }

            Spacer(Modifier.height(16.dp))

            // ── Config summary card ────────────────────────────────────────
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Config", fontWeight = FontWeight.Bold, fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(0.5f))
                    ConfigRow("Model",    settings.groqModel)
                    ConfigRow("Delay",    "${settings.delaySeconds}s")
                    ConfigRow("Retrigger","max ${settings.maxRetriggers}x")
                }
            }

            Spacer(Modifier.weight(1f))

            // ── Bottom nav ─────────────────────────────────────────────────
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { navController.navigate("settings") },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Settings, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Settings")
                }
                OutlinedButton(
                    onClick = { navController.navigate("logs") },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.History, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Logs")
                }
            }
        }
    }
}

@Composable
private fun BannerCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    color: Color,
    onClick: (() -> Unit)? = null
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.1f)),
        shape = RoundedCornerShape(12.dp),
        modifier = if (onClick != null) Modifier.fillMaxWidth().clickable(onClick = onClick)
                   else Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = color)
                Text(subtitle, fontSize = 11.sp, color = color.copy(0.8f))
            }
            if (onClick != null) {
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, null, tint = color.copy(0.6f), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun StatCard(modifier: Modifier, label: String, value: String,
                     icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color) {
    Card(modifier = modifier, shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.1f))) {
        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(6.dp))
            Text(value, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = color)
            Text(label, fontSize = 11.sp, color = color.copy(0.8f))
        }
    }
}

@Composable
private fun ConfigRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurface.copy(0.6f), fontSize = 13.sp)
        Text(value, fontWeight = FontWeight.Medium, fontSize = 13.sp)
    }
}
