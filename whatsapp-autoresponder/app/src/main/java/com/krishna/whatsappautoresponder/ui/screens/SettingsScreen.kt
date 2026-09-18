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
fun SettingsScreen(
    navController: NavController,
    vm: MainViewModel = hiltViewModel()
) {
    val settings by vm.settings.collectAsState()

    // Local editable state
    var apiKey        by remember(settings.groqApiKey) { mutableStateOf(settings.groqApiKey) }
    var systemPrompt  by remember(settings.systemPrompt) { mutableStateOf(settings.systemPrompt) }
    var delaySeconds  by remember(settings.delaySeconds) { mutableStateOf(settings.delaySeconds.toString()) }
    var maxRetriggers by remember(settings.maxRetriggers) { mutableStateOf(settings.maxRetriggers.toString()) }
    var selectedModel by remember(settings.groqModel) { mutableStateOf(settings.groqModel) }
    var modelExpanded by remember { mutableStateOf(false) }
    var showApiKey    by remember { mutableStateOf(false) }
    var showSaved     by remember { mutableStateOf(false) }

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
                    if (showSaved) {
                        Text(
                            "✓ Saved",
                            color = Color(0xFF25D366),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(end = 16.dp)
                        )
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
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {

            // ── Groq API ───────────────────────────────────────────────────
            SectionHeader("🔑 Groq API")
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API Key") },
                placeholder = { Text("gsk_...") },
                modifier = Modifier.fillMaxWidth(),
                visualTransformation = if (showApiKey) VisualTransformation.None
                                       else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showApiKey = !showApiKey }) {
                        Icon(
                            if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            "Toggle visibility"
                        )
                    }
                },
                singleLine = true
            )

            // API key hint
            if (apiKey.isBlank()) {
                Text(
                    "Get your free key at console.groq.com",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            } else if (!apiKey.startsWith("gsk_")) {
                Text(
                    "⚠ Key should start with gsk_",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                Text(
                    "✓ Key looks valid",
                    fontSize = 12.sp,
                    color = Color(0xFF25D366)
                )
            }

            // ── Model selection ────────────────────────────────────────────
            SectionHeader("🤖 Model")
            ExposedDropdownMenuBox(
                expanded = modelExpanded,
                onExpandedChange = { modelExpanded = it }
            ) {
                OutlinedTextField(
                    value = selectedModel,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Groq Model") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(modelExpanded) },
                    modifier = Modifier
                        .menuAnchor()
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = modelExpanded,
                    onDismissRequest = { modelExpanded = false }
                ) {
                    vm.availableModels.forEach { model ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(model, fontWeight = FontWeight.Medium)
                                    Text(
                                        modelDescription(model),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                }
                            },
                            onClick = {
                                selectedModel = model
                                modelExpanded = false
                            }
                        )
                    }
                }
            }

            // ── Timing ────────────────────────────────────────────────────
            SectionHeader("⏱ Timing & Retrigger")

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = delaySeconds,
                    onValueChange = { if (it.all(Char::isDigit)) delaySeconds = it },
                    label = { Text("Delay (seconds)") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    suffix = { Text("s") }
                )
                OutlinedTextField(
                    value = maxRetriggers,
                    onValueChange = { if (it.all(Char::isDigit)) maxRetriggers = it },
                    label = { Text("Max retriggers") },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
            }

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "How retrigger works",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "1. Message arrives → wait ${delaySeconds.ifBlank{"10"}}s\n" +
                        "2. Ask Groq. If Groq says SKIP → wait ${delaySeconds.ifBlank{"10"}}s more\n" +
                        "3. If no new message → ask Groq again (up to ${maxRetriggers.ifBlank{"3"}}x)\n" +
                        "4. If new message arrives any time → restart window",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        lineHeight = 18.sp
                    )
                }
            }

            // ── System prompt ──────────────────────────────────────────────
            SectionHeader("📝 System Prompt")
            OutlinedTextField(
                value = systemPrompt,
                onValueChange = { systemPrompt = it },
                label = { Text("Prompt sent to Groq") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp),
                minLines = 8
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { systemPrompt = DEFAULT_SYSTEM_PROMPT },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Reset to Default", fontSize = 12.sp)
                }
            }

            Spacer(Modifier.height(8.dp))

            // ── Save button ────────────────────────────────────────────────
            Button(
                onClick = {
                    vm.saveSettings(
                        AppSettings(
                            isEnabled      = settings.isEnabled,
                            groqApiKey     = apiKey.trim(),
                            groqModel      = selectedModel,
                            systemPrompt   = systemPrompt,
                            delaySeconds   = delaySeconds.toIntOrNull() ?: 10,
                            maxRetriggers  = maxRetriggers.toIntOrNull() ?: 3,
                            replyOnlyWhenBusy = settings.replyOnlyWhenBusy
                        )
                    )
                    showSaved = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF25D366))
            ) {
                Icon(Icons.Default.Save, null)
                Spacer(Modifier.width(8.dp))
                Text("Save Settings", fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f)
    )
}

private fun modelDescription(model: String) = when (model) {
    "llama3-8b-8192"    -> "Fast, low latency — best for real-time replies"
    "llama3-70b-8192"   -> "Smarter, slower — better language understanding"
    "mixtral-8x7b-32768"-> "High context window, balanced speed"
    "gemma-7b-it"       -> "Lightweight Google model"
    else                -> ""
}
