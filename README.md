# Aria Reply (aria-reply-native)

Kotlin Android app, package `com.aria.reply`. Auto-replies to WhatsApp notifications with AI (Groq / Gemini), keeping its own per-chat context.

Pipeline: WA notification → dedupe (key + content) → contact resolve → group/contact filters → burst engine → context window → AI generation → RemoteInput delivery → follow-up tag extraction.

## Release flow (Termux)
- First time only: `bash termux/setup.sh`
- Every change: `bash termux/release.sh "what I changed"` (commit, push, wait for CI, download the signed APK)
- New version number: `bash termux/vbump.sh` (or `bash termux/vbump.sh 45`)
- Zip name: `aria_reply_native_v<N>.zip` (N = versionCode, e.g. v40)

CI signs with the repo secrets `ARIA_KEYSTORE_BASE64`, `ARIA_KEYSTORE_PASSWORD`, `ARIA_KEY_ALIAS`, `ARIA_KEY_PASSWORD`. Version history is in CHANGELOG.md.
