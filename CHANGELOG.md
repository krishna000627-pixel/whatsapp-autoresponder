# Version log

## v51 (Aria)
- Renamed Pebble -> Aria and Khushi -> Krishna (her -> his) across app name, UI text, notifications and AI persona; launcher icon "P" -> "A". Package name com.aria.reply unchanged.

## v40 (versionCode 40)
- Fix: single reply per message. The old "seen-gate" held every further reply to a sender until you opened/cleared the chat, so replies depended on marking as read. It is removed (the read-state flag and the notification-removed re-arm are gone). Each new message, or burst of messages inside the delay window, now gets one reply; duplicates are still blocked by the key (12 s) and content (20 s) dedupe.
- Clean source: removed 2 unused PNGs (aria_showcase, aria_concept, ~4 MB); aria_logo.png kept in branding/ (not packed into the APK), 2 unused icons, README_V25.md, the duplicate workflow, BUILD_TERMUX.sh and tools/make-keystore.sh. Project is now flat at the repo root, like QuestBlock.
- New: termux/setup.sh, termux/release.sh (waits for CI, saves build errors to ~/build_errors.txt), termux/vbump.sh. GitHub release and tag are named after the real version (v40.0).
- Zip naming: v40, not v400.
