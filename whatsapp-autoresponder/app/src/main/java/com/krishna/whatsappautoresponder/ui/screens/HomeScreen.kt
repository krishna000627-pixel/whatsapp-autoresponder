package com.krishna.whatsappautoresponder.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
    val hasPermission = vm.hasNotificationListenerPermission()

    val activeColor = Color(0xFF25D366)
    val inactiveColor = MaterialTheme.colorScheme.surface
    val bgColor by animateColorAsState(
        targetValue = if (settings.isEnabled && hasPermission) activeColor.copy(alpha = 0.08f) else Color.Transparent,
        animationSpec = tween(600), label = "bg"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("WA Auto Responder", fontWeight = FontWeight.Bold) },
                actions = {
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
            Spacer(Modifier.height(32.dp))

            // ── Big power button ──────────────────────────────────────────────
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(160.dp)
                    .clip(CircleShape)
                    .background(
                        if (settings.isEnabled && hasPermission)
                            Color(0xFF25D366).copy(alpha = 0.15f)
                        else
                            MaterialTheme.colorScheme.surface
                    )
            ) {
                Switch(
                    checked = settings.isEnabled && hasPermission,
                    onCheckedChange = {
                        if (!hasPermission) {
                            vm.openNotificationListenerSettings(context)
                        } else {
                            vm.toggleEnabled(it)
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF25D366)
                    )
                )
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = if (!hasPermission) "Permission Required"
                       else if (settings.isEnabled) "Active"
                       else "Inactive",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = if (settings.isEnabled && hasPermission) Color(0xFF25D366)
                        else MaterialTheme.colorScheme.onBackground
            )

            // ── Permission banner ─────────────────────────────────────────────
            if (!hasPermission) {
                Spacer(Modifier.height(16.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                "Notification Access Required",
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                "Tap the toggle to grant access",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }

            // ── API Key warning ───────────────────────────────────────────────
            if (settings.groqApiKey.isBlank()) {
                Spacer(Modifier.height(12.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Key, null)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Groq API Key Missing", fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { navController.navigate("settings") }) {
                                Text("Go to Settings →")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(32.dp))

            // ── Stats cards ───────────────────────────────────────────────────
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StatCard(
                    modifier = Modifier.weight(1f),
                    label = "Replied",
                    value = "$repliedCount",
                    icon = Icons.Default.CheckCircle,
                    color = Color(0xFF25D366)
                )
                StatCard(
                    modifier = Modifier.weight(1f),
                    label = "Skipped",
                    value = "$skippedCount",
                    icon = Icons.Default.SkipNext,
                    color = Color(0xFFFFB347)
                )
            }

            Spacer(Modifier.height(24.dp))

            // ── Config summary ────────────────────────────────────────────────
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Configuration", fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Spacer(Modifier.height(12.dp))
                    ConfigRow("Model", settings.groqModel)
                    ConfigRow("Delay", "${settings.delaySeconds}s")
                    ConfigRow("Max retriggers", "${settings.maxRetriggers}")
                }
            }

            Spacer(Modifier.weight(1f))

            // ── Quick navigate ─────────────────────────────────────────────────
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                    Text("View Logs")
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    modifier: Modifier,
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f))
    ) {
        Column(
            Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, null, tint = color, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(8.dp))
            Text(value, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = color)
            Text(label, fontSize = 12.sp, color = color.copy(alpha = 0.8f))
        }
    }
}

@Composable
private fun ConfigRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), fontSize = 14.sp)
        Text(value, fontWeight = FontWeight.Medium, fontSize = 14.sp)
    }
}
