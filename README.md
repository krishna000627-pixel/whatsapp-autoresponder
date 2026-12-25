# Aria Reply

Kotlin Android app (`com.aria.reply`) that auto-replies to WhatsApp notifications with AI — Groq or Gemini — without you opening WhatsApp. It keeps its own per-chat context, so replies follow the conversation instead of answering every message cold.

## How a reply happens

```
WhatsApp notification
  → dedupe (same key / same content inside a short window)
  → resolve who it is (contact lookup)
  → contact/group filters
  → burst engine (several messages in a row become one reply)
  → per-chat context window
  → AI generation (your Groq or Gemini key)
  → RemoteInput direct reply
  → follow-up tag extraction (things the AI promised to do later)
```

Replies are delivered through Android's `RemoteInput` on the notification itself, which is also why dedupe matters: one new message (or one burst) gets one reply, not one per re-posted notification.

## Setup on the phone

1. Install the latest APK from [Releases](https://github.com/krishna000627-pixel/whatsapp-autoresponder/releases).
2. Grant **notification access** — Aria is a `NotificationListenerService`, and without that permission it cannot see WhatsApp notifications at all. Contacts permission is optional; it is only used to resolve sender names.
3. Open Aria and add an API key: a Groq key (default model `openai/gpt-oss-120b`) or a Gemini key (default model `gemini-2.5-flash`). Keys are stored encrypted on the device, not in plain preferences.
4. Set who it may reply to (contact/group filters), the persona prompt, and how much chat context to keep.
5. Use **Test notification** in the app to send yourself a fake WhatsApp-style notification and watch the whole pipeline run before trusting it with real chats.

Other permissions in the manifest: internet (the AI call), notifications, foreground service, boot-completed and battery-optimisation exemption so the listener survives restarts and battery savers.

One honest privacy note: when a reply is generated, the relevant message text is sent to Groq or Gemini with your key. If that is not acceptable for a chat, filter that chat out.

## Release flow (Termux)

- First time only: `bash termux/setup.sh`
- Every change: `bash termux/release.sh "what I changed"` (commit, push, wait for CI, download the signed APK)
- New version number: `bash termux/vbump.sh` (or `bash termux/vbump.sh 45`)
- Zip name: `aria_reply_v<N>.zip` (N = versionCode, e.g. v40)

CI signs with the repo secrets `ARIA_KEYSTORE_BASE64`, `ARIA_KEYSTORE_PASSWORD`, `ARIA_KEY_ALIAS`, `ARIA_KEY_PASSWORD`. Version history is in [CHANGELOG.md](CHANGELOG.md).

## Build

Kotlin, `compileSdk`/`targetSdk` 35, `minSdk` 26, JDK 17, no committed Gradle wrapper (CI installs Gradle 8.9 and the Android 35 SDK). The workflow verifies the built APK with `apksigner` before publishing the `v<versionName>` GitHub Release.
