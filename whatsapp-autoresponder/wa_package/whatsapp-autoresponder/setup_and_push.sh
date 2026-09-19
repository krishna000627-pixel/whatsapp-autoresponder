#!/data/data/com.termux/files/usr/bin/bash
# ─────────────────────────────────────────────────────────────────────────────
# setup_and_push.sh  —  Run once from Termux to initialise the repo & push
# Usage: bash setup_and_push.sh
#
# Works from anywhere — if the zip is in Downloads it extracts it first.
# ─────────────────────────────────────────────────────────────────────────────

set -e

REPO_NAME="whatsapp-autoresponder"
GITHUB_USER="krishna000627-pixel"
TOKEN_FILE="$HOME/questphone_token"   # reuse your existing PAT
ZIP_NAME="whatsapp-autoresponder.zip"

# ── Step 0: Storage permission ───────────────────────────────────────────────
echo "── Checking storage permission ─────────────────────────────────────────"
if [ ! -d "/sdcard/Download" ]; then
  echo "Requesting storage access..."
  termux-setup-storage
  sleep 3
fi

# ── Step 1: Find & extract zip from Downloads if needed ──────────────────────
DEST="$HOME/$REPO_NAME"

if [ ! -d "$DEST" ]; then
  ZIP_PATH=""

  # Look in common Download locations
  for candidate in \
    "/sdcard/Download/$ZIP_NAME" \
    "/sdcard/Downloads/$ZIP_NAME" \
    "$HOME/storage/downloads/$ZIP_NAME" \
    "$HOME/storage/shared/Download/$ZIP_NAME"
  do
    if [ -f "$candidate" ]; then
      ZIP_PATH="$candidate"
      break
    fi
  done

  if [ -n "$ZIP_PATH" ]; then
    echo "✓ Found zip at: $ZIP_PATH"
    echo "── Extracting to $HOME ─────────────────────────────────────────────"
    pkg install -y unzip 2>/dev/null || true
    unzip -q "$ZIP_PATH" -d "$HOME"
    # The zip extracts to whatsapp-autoresponder/ subfolder already
    echo "✓ Extracted to $DEST"
  else
    echo ""
    echo "❌ Could not find $ZIP_NAME in Downloads."
    echo "   Download the zip from Claude and try again."
    echo "   Expected path: /sdcard/Download/$ZIP_NAME"
    exit 1
  fi
else
  echo "✓ Project already at $DEST — skipping extraction"
fi

# ── Read PAT ────────────────────────────────────────────────────────────────
if [ ! -f "$TOKEN_FILE" ]; then
  echo ""
  echo "GitHub PAT not found at $TOKEN_FILE"
  echo -n "Paste your GitHub PAT (input hidden): "
  read -s TOKEN
  echo ""
  echo "$TOKEN" > "$TOKEN_FILE"
  chmod 600 "$TOKEN_FILE"
  echo "✓ PAT saved to $TOKEN_FILE"
else
  TOKEN=$(cat "$TOKEN_FILE")
  echo "✓ PAT loaded from $TOKEN_FILE"
fi

echo ""
echo "── Creating GitHub repo ────────────────────────────────────────────────"
curl -s -X POST \
  -H "Authorization: token $TOKEN" \
  -H "Accept: application/vnd.github.v3+json" \
  https://api.github.com/user/repos \
  -d "{\"name\":\"$REPO_NAME\",\"private\":true,\"description\":\"WhatsApp AI Auto Responder using Groq\"}" \
  | python3 -c "import sys,json; r=json.load(sys.stdin); print('✓ Repo:', r.get('html_url','already exists or check token'))"

echo ""
echo "── Setting up GitHub Secrets ───────────────────────────────────────────"
echo "You need a keystore. Generating one now if not present..."

KEYSTORE="$HOME/wa_responder.jks"
KEY_ALIAS="wa_key"
KEYSTORE_PASSWORD="WaGroq@2024"
KEY_PASSWORD="WaGroq@2024"

if [ ! -f "$KEYSTORE" ]; then
  keytool -genkey -v \
    -keystore "$KEYSTORE" \
    -alias "$KEY_ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Krishna, OU=Dev, O=Krishna, L=IN, ST=IN, C=IN" \
    -storepass "$KEYSTORE_PASSWORD" \
    -keypass "$KEY_PASSWORD"
  echo "✓ Keystore generated at $KEYSTORE"
fi

# Install PyNaCl for secret encryption (same as your QuestPhone workflow)
pip install PyNaCl --quiet 2>/dev/null || pip install PyNaCl --break-system-packages --quiet

# Helper: upload a secret to GitHub
upload_secret() {
  local SECRET_NAME="$1"
  local SECRET_VALUE="$2"

  # Get repo public key
  KEY_JSON=$(curl -s \
    -H "Authorization: token $TOKEN" \
    "https://api.github.com/repos/$GITHUB_USER/$REPO_NAME/actions/secrets/public-key")
  PUB_KEY=$(echo "$KEY_JSON" | python3 -c "import sys,json; print(json.load(sys.stdin)['key'])")
  KEY_ID=$(echo "$KEY_JSON"  | python3 -c "import sys,json; print(json.load(sys.stdin)['key_id'])")

  # Encrypt
  ENCRYPTED=$(python3 - <<PYEOF
from base64 import b64encode
from nacl import encoding, public
pk = public.PublicKey(b"$PUB_KEY", encoding.Base64Encoder)
box = public.SealedBox(pk)
enc = box.encrypt(b"$SECRET_VALUE")
print(b64encode(enc).decode())
PYEOF
)

  # Upload
  curl -s -X PUT \
    -H "Authorization: token $TOKEN" \
    -H "Accept: application/vnd.github.v3+json" \
    "https://api.github.com/repos/$GITHUB_USER/$REPO_NAME/actions/secrets/$SECRET_NAME" \
    -d "{\"encrypted_value\":\"$ENCRYPTED\",\"key_id\":\"$KEY_ID\"}" > /dev/null
  echo "✓ Secret $SECRET_NAME uploaded"
}

KEYSTORE_B64=$(base64 -w 0 "$KEYSTORE")
upload_secret "KEYSTORE_BASE64"   "$KEYSTORE_B64"
upload_secret "KEYSTORE_PASSWORD" "$KEYSTORE_PASSWORD"
upload_secret "KEY_ALIAS"         "$KEY_ALIAS"
upload_secret "KEY_PASSWORD"      "$KEY_PASSWORD"

echo ""
echo "── Pushing code ────────────────────────────────────────────────────────"
cd "$HOME/$REPO_NAME" 2>/dev/null || { echo "Project dir not found — copy it to ~/$REPO_NAME first"; exit 1; }

git init -b main
git add .
git commit -m "feat: initial WA auto responder with Groq"
git remote remove origin 2>/dev/null || true
git remote add origin "https://$GITHUB_USER:$TOKEN@github.com/$GITHUB_USER/$REPO_NAME.git"
git push -u origin main --force

echo ""
echo "════════════════════════════════════════════════════════════════════════"
echo "✅ Done! CI/CD will build your APK automatically."
echo "   Watch it at: https://github.com/$GITHUB_USER/$REPO_NAME/actions"
echo ""
echo "To trigger a release build, create a version tag:"
echo "  git tag v1.0.0 && git push origin v1.0.0"
echo "════════════════════════════════════════════════════════════════════════"
