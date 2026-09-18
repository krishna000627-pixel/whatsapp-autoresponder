# WhatsApp AI Auto Responder 🤖

AI-powered WhatsApp auto-responder using **Groq API** (llama3, mixtral etc).  
Groq reads the message, decides whether to reply or wait, and re-triggers if needed.

---

## Features
- ✅ Reads WhatsApp notifications via `NotificationListenerService`
- ✅ Sends replies via `RemoteInput` (notification reply action — no Accessibility Service needed)
- ✅ **10s delay** before replying — waits for the conversation to settle
- ✅ **Groq decides** — if Groq returns `SKIP`, it re-waits and re-asks (up to N retriggers)
- ✅ **Re-trigger logic** — new message during wait restarts the window
- ✅ Supports WhatsApp & WhatsApp Business
- ✅ Room DB logs every reply/skip
- ✅ Settings screen — API key, model, prompt, delay, max retriggers
- ✅ Foreground service + boot receiver (survives reboot)
- ✅ CI/CD via GitHub Actions (debug on every push, release APK on `v*` tags)

---

## How the reply flow works

```
Message arrives
      │
      ▼
  Wait 10s ◄──── New message? → restart window
      │
      ▼
  Ask Groq
      │
   ┌──┴──────────┐
   │             │
SKIP           REPLY
   │             │
Wait 10s      Send via
(re-trigger)  RemoteInput
   │
retrigger < max?
   │         │
  Yes        No
   │         │
 Ask Groq  Log skip,
  again     give up
```

---

## Setup

### 1. Get a Groq API key
Go to [console.groq.com](https://console.groq.com) → free account → create API key.

### 2. Install the app
Build via Android Studio or CI/CD. On first launch:

1. Tap the toggle → it opens **Notification Access settings**
2. Enable **WA Auto Responder**
3. Go to **Settings** → paste your Groq API key → Save
4. Toggle the app ON from the home screen

### 3. From Termux (push to GitHub + CI/CD)
```bash
cp -r /path/to/whatsapp-autoresponder ~/whatsapp-autoresponder
cd ~/whatsapp-autoresponder
bash setup_and_push.sh
```
This will:
- Create a private GitHub repo
- Generate a signing keystore
- Upload all CI/CD secrets (keystore, passwords)
- Push code → GitHub Actions builds the APK automatically

### 4. Release a new version
```bash
git tag v1.0.0
git push origin v1.0.0
```
GitHub Actions will build a signed release APK and attach it to the GitHub Release.

---

## Customising the system prompt
In Settings → System Prompt, tell Groq how to behave.

To skip a reply, Groq just needs to return `SKIP` as its response.

Example prompt additions:
```
- Reply only in Hindi
- Never discuss politics
- If they ask about price, say "Krishna will get back to you"
- If message is from a number you don't know, always SKIP
```

---

## GitHub Secrets needed for CI/CD
| Secret | Description |
|--------|-------------|
| `KEYSTORE_BASE64` | Base64-encoded keystore file |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias inside keystore |
| `KEY_PASSWORD` | Key password |

The `setup_and_push.sh` script uploads all of these automatically.

---

## Project structure
```
app/src/main/java/com/krishna/whatsappautoresponder/
├── data/
│   ├── model/        Models.kt — ReplyLog, GroqRequest/Response, AppSettings
│   └── repository/   Database.kt, SettingsRepository.kt, GroqApiService.kt
├── di/               AppModule.kt — Hilt DI
├── service/
│   ├── AutoReplyEngine.kt                   ← Core logic (delay + retrigger)
│   ├── WhatsAppNotificationListenerService  ← Reads WA notifications
│   ├── AutoReplyForegroundService           ← Keeps app alive
│   └── BootReceiver                         ← Restart after reboot
├── ui/
│   ├── MainViewModel.kt
│   └── screens/
│       ├── HomeScreen.kt     ← Master toggle + stats
│       ├── SettingsScreen.kt ← API key, model, prompt, timing
│       └── LogsScreen.kt     ← Reply history
└── MainActivity.kt
```
