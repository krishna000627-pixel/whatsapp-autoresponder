package com.krishna.whatsappautoresponder.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

// ─── Room Entity: message log ────────────────────────────────────────────────
@Entity(tableName = "reply_logs")
data class ReplyLog(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val sender: String,
    val incomingMessage: String,
    val outgoingReply: String?,          // null = Groq decided to skip
    val skipped: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

// ─── Groq API request/response ───────────────────────────────────────────────
data class GroqRequest(
    val model: String,
    val messages: List<GroqMessage>,
    val temperature: Double = 0.7,
    val max_tokens: Int = 300
)

data class GroqMessage(
    val role: String,   // "system" | "user" | "assistant"
    val content: String
)

data class GroqResponse(
    val choices: List<GroqChoice>
)

data class GroqChoice(
    val message: GroqMessage
)

// ─── Pending message (waiting for re-trigger window) ─────────────────────────
data class PendingMessage(
    val sender: String,
    val conversationKey: String,   // packageName + sender
    val lastMessage: String,
    val receivedAt: Long = System.currentTimeMillis(),
    val retriggerCount: Int = 0
)

// ─── App Settings ─────────────────────────────────────────────────────────────
data class AppSettings(
    val isEnabled: Boolean = false,
    val groqApiKey: String = "",
    val groqModel: String = "llama3-8b-8192",
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val delaySeconds: Int = 10,
    val maxRetriggers: Int = 3,        // how many times to wait before giving up
    val replyOnlyWhenBusy: Boolean = false
)

const val DEFAULT_SYSTEM_PROMPT = """You are an AI auto-responder for WhatsApp. 
Your job is to reply politely and briefly to incoming messages on behalf of the user.

IMPORTANT: If a message is spam, requires the user's personal decision, is not directed at you, 
or you're unsure — reply ONLY with the text: SKIP

Otherwise reply naturally in 1-3 sentences. Keep replies short and friendly."""
