#!/data/data/com.termux/files/usr/bin/bash
# Bump the version:  bash termux/vbump.sh      (40 -> 41)
#                    bash termux/vbump.sh 45   (set to 45)
# Zip name rule: aria_reply_native_v<N>.zip  (v40, not v400)
set -euo pipefail
cd "$(dirname "$0")/.."
F=app/build.gradle.kts
CUR="$(sed -n 's/.*versionCode = \([0-9]*\).*/\1/p' "$F" | head -1)"
NEW="${1:-$((CUR + 1))}"
sed -i "s/versionCode = $CUR/versionCode = $NEW/; s/versionName = \"[^\"]*\"/versionName = \"$NEW.0\"/" "$F"
echo "version $CUR -> $NEW  (zip: aria_reply_native_v$NEW.zip)"
