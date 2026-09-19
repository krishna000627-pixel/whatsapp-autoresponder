#!/data/data/com.termux/files/usr/bin/bash
# ============================================================
#  WA Auto Responder Push Tool
#  Usage:
#    bash waautopush.sh                          <- push zip, no build
#    bash waautopush.sh myzip.zip "msg"          <- custom zip + message
#    bash waautopush.sh release                  <- trigger release build
# ============================================================

GH_USER="krishna000627-pixel"
REPO="whatsapp-autoresponder"
DL="/sdcard/Download"
TOKEN_FILE="$HOME/questphone_token"   # reuse same token file as QuestPhone

# ── Token ──────────────────────────────────────────────────
if [ ! -f "$TOKEN_FILE" ]; then
  read -p "GitHub token: " T && echo "$T" > "$TOKEN_FILE" && chmod 600 "$TOKEN_FILE"
fi
GH_TOKEN=$(tr -d '[:space:]' < "$TOKEN_FILE")

# ── Release mode ───────────────────────────────────────────
if [ "$1" = "release" ]; then
  echo "→ Fetching latest release..."
  RELEASE=$(curl -sf -H "Authorization: token $GH_TOKEN" \
    "https://api.github.com/repos/$GH_USER/$REPO/releases/latest")
  TAG=$(echo "$RELEASE" | python3 -c "import sys,json; print(json.load(sys.stdin).get('tag_name',''))")
  APK_URL=$(echo "$RELEASE" | python3 -c "
import sys,json
d=json.load(sys.stdin)
a=next((x for x in d.get('assets',[]) if x['name'].endswith('.apk')),None)
print(a['browser_download_url'] if a else '')
")

  if [ -z "$APK_URL" ]; then
    echo "❌ No APK found in latest release ($TAG)"
    exit 1
  fi

  echo "✅ Latest release: $TAG"
  echo "   APK: $APK_URL"
  exit 0
fi

# ── Push zip ───────────────────────────────────────────────
# Auto-find zip if not given — picks newest .zip in Downloads matching repo name
if [ -z "$1" ]; then
  ZIP_PATH=$(find "$DL" -maxdepth 3 -name "*.zip" 2>/dev/null \
    | grep -i "whatsapp\|wauto\|autorespond" \
    | sort -t_ -k1,1 | tail -1)
  # fallback: any zip
  [ -z "$ZIP_PATH" ] && ZIP_PATH=$(ls -t "$DL"/*.zip 2>/dev/null | head -1)
else
  # could be a filename or full path
  if [ -f "$1" ]; then
    ZIP_PATH="$1"
  else
    ZIP_PATH="$DL/$1"
  fi
fi

[ -z "$ZIP_PATH" ] || [ ! -f "$ZIP_PATH" ] && echo "❌ No zip found in $DL" && exit 1
ZIP_NAME=$(basename "$ZIP_PATH")
COMMIT_MSG="${2:-fix: $(date '+%Y-%m-%d %H:%M')}"

echo ""
echo "  WA Auto Responder Push"
echo "  Repo : $GH_USER/$REPO"
echo "  Zip  : $ZIP_NAME"
echo "  Path : $ZIP_PATH"
echo "  Msg  : $COMMIT_MSG"
echo ""

# ── Create repo if it doesn't exist ────────────────────────
echo "→ Ensuring repo exists..."
REPO_CHECK=$(curl -sf -H "Authorization: token $GH_TOKEN" \
  "https://api.github.com/repos/$GH_USER/$REPO" 2>/dev/null | python3 -c \
  "import sys,json; print(json.load(sys.stdin).get('full_name',''))" 2>/dev/null || true)

if [ -z "$REPO_CHECK" ]; then
  echo "→ Creating repo $REPO..."
  curl -s -X POST \
    -H "Authorization: token $GH_TOKEN" \
    -H "Accept: application/vnd.github.v3+json" \
    https://api.github.com/user/repos \
    -d "{\"name\":\"$REPO\",\"private\":true,\"description\":\"WhatsApp AI Auto Responder using Groq\"}" \
    | python3 -c "import sys,json; r=json.load(sys.stdin); print('✅ Created:', r.get('html_url','error'))"
  sleep 2
else
  echo "✅ Repo exists: $REPO_CHECK"
fi

# ── Keystore & Secrets ─────────────────────────────────────
KEYSTORE="$HOME/wa_responder.jks"
KEY_ALIAS="wa_key"
KEYSTORE_PASSWORD="WaGroq@2024"
KEY_PASSWORD="WaGroq@2024"

if [ ! -f "$KEYSTORE" ]; then
  echo "→ Generating keystore..."
  keytool -genkeypair -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
    -keystore "$KEYSTORE" \
    -storepass "$KEYSTORE_PASSWORD" -keypass "$KEY_PASSWORD" \
    -dname "CN=Krishna,O=Dev,C=IN" -noprompt 2>/dev/null
  echo "✅ Keystore: $KEYSTORE"
fi

# Upload secrets (only if not already set)
echo "→ Uploading secrets..."
pip install PyNaCl --break-system-packages -q 2>/dev/null || pip install PyNaCl -q 2>/dev/null || true

upload_secret() {
  local NAME="$1" VALUE="$2"
  KEY_JSON=$(curl -sf -H "Authorization: token $GH_TOKEN" \
    "https://api.github.com/repos/$GH_USER/$REPO/actions/secrets/public-key")
  PUB_KEY=$(echo "$KEY_JSON" | python3 -c "import sys,json; print(json.load(sys.stdin)['key'])")
  KEY_ID=$(echo  "$KEY_JSON" | python3 -c "import sys,json; print(json.load(sys.stdin)['key_id'])")
  ENCRYPTED=$(python3 - "$PUB_KEY" "$VALUE" << 'PYEOF'
import sys
from base64 import b64encode
from nacl import encoding, public
pk = public.PublicKey(sys.argv[1].encode(), encoding.Base64Encoder)
print(b64encode(public.SealedBox(pk).encrypt(sys.argv[2].encode())).decode())
PYEOF
)
  HTTP=$(curl -s -o /dev/null -w "%{http_code}" -X PUT \
    -H "Authorization: token $GH_TOKEN" \
    -H "Accept: application/vnd.github.v3+json" \
    "https://api.github.com/repos/$GH_USER/$REPO/actions/secrets/$NAME" \
    -d "{\"encrypted_value\":\"$ENCRYPTED\",\"key_id\":\"$KEY_ID\"}")
  [ "$HTTP" = "201" ] || [ "$HTTP" = "204" ] && echo "  ✅ $NAME" || echo "  ⚠ $NAME (HTTP $HTTP)"
}

KEYSTORE_B64=$(base64 -w 0 "$KEYSTORE")
upload_secret "KEYSTORE_B64"       "$KEYSTORE_B64"
upload_secret "KEYSTORE_PASSWORD"  "$KEYSTORE_PASSWORD"
upload_secret "KEY_ALIAS"          "$KEY_ALIAS"
upload_secret "KEY_PASSWORD"       "$KEY_PASSWORD"

# ── Extract zip ────────────────────────────────────────────
PROJ="$HOME/push_workspace_wa"
rm -rf "$PROJ" && mkdir -p "$PROJ"
unzip -o "$ZIP_PATH" -d "$PROJ" > /dev/null
cd "$PROJ"

# Flatten single nested folder if present (same logic as QuestPhone script)
ROOT=$(find . -maxdepth 4 -name "gradlew" | head -1 | xargs dirname 2>/dev/null)
if [ -n "$ROOT" ] && [ "$ROOT" != "." ]; then
  echo "→ Flattening $ROOT..."
  cp -a "$ROOT"/. .
  rm -rf "./$(echo "$ROOT" | cut -d'/' -f2)"
fi

# ── .gitignore ─────────────────────────────────────────────
cat > .gitignore << 'EOF'
local.properties
*.jks
*.keystore
.gradle/
build/
**/.DS_Store
app/keystore.jks
EOF

# ── Inject CI/CD workflow ──────────────────────────────────
mkdir -p .github/workflows
cat > .github/workflows/build.yml << 'WORKFLOW'
name: WA Auto Responder CI

on:
  push:
    branches: [ main ]
  workflow_dispatch:
    inputs:
      release:
        description: 'Create GitHub Release'
        required: false
        default: 'false'

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4

      - uses: actions/setup-java@v4
        with:
          java-version: '17'
          distribution: 'temurin'

      - name: Cache Gradle
        uses: actions/cache@v4
        with:
          path: |
            ~/.gradle/caches
            ~/.gradle/wrapper
          key: ${{ runner.os }}-gradle-${{ hashFiles('**/*.gradle*', '**/gradle-wrapper.properties') }}

      - name: Setup Keystore
        env:
          KEYSTORE_B64:      ${{ secrets.KEYSTORE_B64 }}
          KEYSTORE_PASSWORD: ${{ secrets.KEYSTORE_PASSWORD }}
          KEY_ALIAS:         ${{ secrets.KEY_ALIAS }}
          KEY_PASSWORD:      ${{ secrets.KEY_PASSWORD }}
        run: |
          mkdir -p app
          if [ -n "$KEYSTORE_B64" ]; then
            echo "$KEYSTORE_B64" | base64 --decode > app/keystore.jks
          else
            keytool -genkeypair -alias "${KEY_ALIAS:-wa_key}" -keyalg RSA -keysize 2048 \
              -validity 10000 -keystore app/keystore.jks \
              -storepass "${KEYSTORE_PASSWORD:-WaGroq@2024}" \
              -keypass "${KEY_PASSWORD:-WaGroq@2024}" \
              -dname "CN=Krishna,O=Dev,C=IN" -noprompt
          fi
          cat >> local.properties << EOF
          KEYSTORE_FILE=app/keystore.jks
          KEYSTORE_PASSWORD=${KEYSTORE_PASSWORD}
          KEY_ALIAS=${KEY_ALIAS}
          KEY_PASSWORD=${KEY_PASSWORD}
          EOF

      - name: Build Release APK
        run: chmod +x gradlew && ./gradlew assembleRelease --stacktrace

      - name: Upload APK artifact
        uses: actions/upload-artifact@v4
        with:
          name: WA-AutoResponder-${{ github.run_number }}
          path: app/build/outputs/apk/release/*.apk
          retention-days: 30

      - name: Get version info
        if: github.event.inputs.release == 'true'
        id: version
        run: |
          CODE=$(grep 'versionCode' app/build.gradle | grep -o '[0-9]*' | head -1)
          NAME=$(grep 'versionName' app/build.gradle | grep -o '".*"' | tr -d '"' | head -1)
          echo "code=$CODE" >> $GITHUB_OUTPUT
          echo "name=$NAME" >> $GITHUB_OUTPUT
          echo "tag=v$NAME-$CODE" >> $GITHUB_OUTPUT

      - name: Create GitHub Release
        if: github.event.inputs.release == 'true'
        uses: softprops/action-gh-release@v2
        with:
          tag_name: ${{ steps.version.outputs.tag }}
          name: WA Auto Responder v${{ steps.version.outputs.name }}
          body: "Build #${{ github.run_number }}"
          files: app/build/outputs/apk/release/*.apk
        env:
          GITHUB_TOKEN: ${{ secrets.GITHUB_TOKEN }}
WORKFLOW

# ── Git push ───────────────────────────────────────────────
rm -rf .git
git init -q
git config user.email "build@waresponder.dev"
git config user.name "Krishna Build"
git remote add origin "https://$GH_USER:$GH_TOKEN@github.com/$GH_USER/$REPO.git"
git branch -M main
git add .
git commit -q -m "$COMMIT_MSG [skip ci]"

echo ""
echo "→ Pushing to $REPO..."
if git push -u -f origin main; then
  echo ""
  echo "✅ Pushed (no build triggered)"
  echo ""
  read -p "  Trigger build? (y=build / r=build+release / n=skip): " ANS
  if [[ "$ANS" == "y" ]]; then
    HTTP=$(curl -s -o /dev/null -w "%{http_code}" -X POST \
      "https://api.github.com/repos/$GH_USER/$REPO/actions/workflows/build.yml/dispatches" \
      -H "Authorization: token $GH_TOKEN" \
      -H "Content-Type: application/json" \
      -d '{"ref":"main","inputs":{"release":"false"}}')
    [[ "$HTTP" == "204" ]] && echo "✅ Build triggered" || echo "❌ Failed (HTTP $HTTP)"
  elif [[ "$ANS" == "r" ]]; then
    HTTP=$(curl -s -o /dev/null -w "%{http_code}" -X POST \
      "https://api.github.com/repos/$GH_USER/$REPO/actions/workflows/build.yml/dispatches" \
      -H "Authorization: token $GH_TOKEN" \
      -H "Content-Type: application/json" \
      -d '{"ref":"main","inputs":{"release":"true"}}')
    [[ "$HTTP" == "204" ]] && echo "✅ Release build triggered" || echo "❌ Failed (HTTP $HTTP)"
  else
    echo "⏭ Skipped"
  fi
  echo "→ https://github.com/$GH_USER/$REPO/actions"
else
  echo "❌ Push failed. Check token in $TOKEN_FILE"
fi
