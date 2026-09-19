package com.krishna.whatsappautoresponder.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.krishna.whatsappautoresponder.data.model.AppSettings
import com.krishna.whatsappautoresponder.data.model.DEFAULT_SYSTEM_PROMPT
import com.krishna.whatsappautoresponder.ui.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(navController: NavController, vm: MainViewModel = hiltViewModel()) {
    val settings by vm.settings.collectAsState()
    val testResult by vm.testResult.collectAsState()

    var apiKey        by remember(settings.groqApiKey)    { mutableStateOf(settings.groqApiKey) }
    var systemPrompt  by remember(settings.systemPrompt)  { mutableStateOf(settings.systemPrompt) }
    var delaySeconds  by remember(settings.delaySeconds)  { mutableStateOf(settings.delaySeconds.toString()) }
    var maxRetriggers by remember(settings.maxRetriggers) { mutableStateOf(settings.maxRetriggers.toString()) }
    var selectedModel by remember(settings.groqModel)     { mutableStateOf(settings.groqModel) }
    var modelExpanded by remember { mutableStateOf(false) }
    var showApiKey    by remember { mutableStateOf(false) }
    var showSaved     by remember { mutableStateOf(false) }

    val green = Color(0xFF25D366)

    // Test result snackbar/dialog
    if (testResult != null) {
        AlertDialog(
            onDismissRequest = { vm.clearTestResult() },
            title = {
                Text(when (testResult) {
                    is MainViewModel.TestResult.Loading -> "Testing..."
                    is MainViewModel.TestResult.Success -> "✅ Groq Working"
                    is MainViewModel.TestResult.Error   -> "❌ Error"
                    null -> ""
                })
            },
            text = {
                when (val r = testResult) {
                    is MainViewModel.TestResult.Loading ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Calling Groq API...")
                        }
                    is MainViewModel.TestResult.Success ->
                        Text("Reply: \"${r.reply}\"", color = green)
                    is MainViewModel.TestResult.Error ->
                        Text(r.message, color = MaterialTheme.colorScheme.error)
                    null -> {}
                }
            },
            confirmButton = {
                if (testResult !is MainViewModel.TestResult.Loading)
                    TextButton(onClick = { vm.clearTestResult() }) { Text("OK") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Default.ArrowBack, "Back")
                    }
                },
                actions = {
                    AnimatedVisibility(visible = showSaved) {
                        Text("✓ Saved", color = green, fontSize = 13.sp,
                            modifier = Modifier.padding(end = 12.dp))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {

            // ── API Key ──────────────────────────────────────────────────
            SettingSection("🔑 Groq API Key")
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API Key") },
                placeholder = { Text("gsk_...") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showApiKey = !showApiKey }) {
                        Icon(if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                    }
                }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Key status
                val keyOk = apiKey.startsWith("gsk_") && apiKey.length > 20
                Text(
                    if (apiKey.isBlank()) "Get free key at console.groq.com"
                    else if (keyOk) "✓ Key looks valid"
                    else "⚠ Should start with gsk_",
                    fontSize = 12.sp,
                    color = if (apiKey.isBlank()) MaterialTheme.colorScheme.primary
                            else if (keyOk) green
                            else MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
                // Test button
                OutlinedButton(
                    onClick = { vm.testGroq(apiKey, selectedModel, systemPrompt) },
                    enabled = apiKey.startsWith("gsk_"),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Test", fontSize = 12.sp)
                }
            }

            // ── Model ─────────────────────────────────────────────────────
            SettingSection("🤖 Model")
            ExposedDropdownMenuBox(expanded = modelExpanded, onExpandedChange = { modelExpanded = it }) {
                OutlinedTextField(
                    value = selectedModel, onValueChange = {}, readOnly = true,
                    label = { Text("Groq Model") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(modelExpanded) },
                    modifier = Modifier.menuAnchor().fillMaxWidth()
                )
                ExposedDropdownMenu(expanded = modelExpanded, onDismissRequest = { modelExpanded = false }) {
                    vm.availableModels.forEach { model ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(model, fontWeight = FontWeight.Medium)
                                    Text(modelDesc(model), fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(0.5f))
                                }
                            },
                            onClick = { selectedModel = model; modelExpanded = false }
                        )
                    }
                }
            }

            // ── Timing ────────────────────────────────────────────────────
            SettingSection("⏱ Timing & Retrigger")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = delaySeconds,
                    onValueChange = { if (it.all(Char::isDigit) && it.length <= 3) delaySeconds = it },
                    label = { Text("Delay (s)") }, singleLine = true,
                    suffix = { Text("s") }, modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = maxRetriggers,
                    onValueChange = { if (it.all(Char::isDigit) && it.length <= 2) maxRetriggers = it },
                    label = { Text("Max retriggers") }, singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Card(colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(0.5f))) {
                Text(
                    "Wait ${delaySeconds.ifBlank{"10"}}s → ask Groq → if SKIP wait ${delaySeconds.ifBlank{"10"}}s more → retry up to ${maxRetriggers.ifBlank{"3"}}x",
                    fontSize = 12.sp, modifier = Modifier.padding(12.dp), lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(0.7f)
                )
            }

            // ── System Prompt ─────────────────────────────────────────────
            SettingSection("📝 System Prompt")
            OutlinedTextField(
                value = systemPrompt, onValueChange = { systemPrompt = it },
                label = { Text("Prompt sent to Groq") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp), minLines = 7
            )
            OutlinedButton(onClick = { systemPrompt = DEFAULT_SYSTEM_PROMPT },
                modifier = Modifier.fillMaxWidth()) {
                Text("Reset to Default", fontSize = 12.sp)
            }

            Spacer(Modifier.height(4.dp))

            // ── Save ──────────────────────────────────────────────────────
            Button(
                onClick = {
                    vm.saveSettings(AppSettings(
                        isEnabled     = settings.isEnabled,
                        groqApiKey    = apiKey.trim(),
                        groqModel     = selectedModel,
                        systemPrompt  = systemPrompt,
                        delaySeconds  = delaySeconds.toIntOrNull() ?: 10,
                        maxRetriggers = maxRetriggers.toIntOrNull() ?: 3,
                        replyOnlyWhenBusy = settings.replyOnlyWhenBusy
                    ))
                    showSaved = true
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = green)
            ) {
                Icon(Icons.Default.Save, null)
                Spacer(Modifier.width(8.dp))
                Text("Save Settings", fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SettingSection(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onBackground.copy(0.6f))
}

private fun modelDesc(model: String) = when (model) {
    "llama3-8b-8192"     -> "Fast · best for real-time replies"
    "llama3-70b-8192"    -> "Smarter · slower"
    "mixtral-8x7b-32768" -> "High context window"
    "gemma2-9b-it"       -> "Lightweight Google model"
    else -> ""
}
