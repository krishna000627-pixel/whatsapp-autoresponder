#!/data/data/com.termux/files/usr/bin/bash
# One-time setup for the Aria build (separate PRIVATE repo, own keystore).
#   bash termux/setup.sh            -> repo "aria-reply"
#   bash termux/setup.sh my-repo    -> custom repo name
# Creates a NEW private repo and signs with your DEFAULT dev keystore (~/wa_responder.jks,
# same one as the original Aria), so both install over each other (same package).
# Override with ARIA_KS=path ARIA_ALIAS=alias. If the file is missing, a new one is created there.
set -euo pipefail

GH_USER="krishna000627-pixel"
REPO="${1:-aria-reply}"
KS_FILE="${ARIA_KS:-$HOME/wa_responder.jks}"
KS_ALIAS="${ARIA_ALIAS:-wa_key}"

cd "$(dirname "$0")/.."

echo "==> Installing tools"
pkg install -y git gh
command -v keytool >/dev/null || pkg install -y openjdk-17

echo "==> GitHub login"
gh auth status >/dev/null 2>&1 || gh auth login
gh auth setup-git

echo "==> Git repo"
[ -d .git ] || git init -b main
git config user.name >/dev/null || git config user.name "$GH_USER"
git config user.email >/dev/null || git config user.email "$GH_USER@users.noreply.github.com"
if ! gh repo view "$GH_USER/$REPO" >/dev/null 2>&1; then
  gh repo create "$GH_USER/$REPO" --private
fi
git remote get-url origin >/dev/null 2>&1 || git remote add origin "https://github.com/$GH_USER/$REPO.git"

echo "==> Signing key"
if gh secret list --repo "$GH_USER/$REPO" | grep -q '^ARIA_KEYSTORE_BASE64'; then
  echo "Secrets already set, leaving them as they are."
else
  if [ ! -f "$KS_FILE" ]; then
    read -r -s -p "Choose a keystore password (min 6 chars): " PASS; echo
    keytool -genkeypair -v -keystore "$KS_FILE" -alias "$KS_ALIAS" -keyalg RSA -keysize 2048 \
      -validity 10000 -storepass "$PASS" -keypass "$PASS" -dname "CN=Aria Reply"
    echo "==> Created $KS_FILE  (back it up!)"
  else
    for TRY in 1 2 3; do
      read -r -s -p "Keystore password for $KS_FILE: " PASS; echo
      TMP="$(mktemp -u).p12"
      if keytool -importkeystore -srckeystore "$KS_FILE" -srcalias "$KS_ALIAS" -srcstorepass "$PASS" -srckeypass "$PASS" \
           -destkeystore "$TMP" -deststoretype PKCS12 -deststorepass "$PASS" -destkeypass "$PASS" -noprompt >/dev/null 2>&1; then
        rm -f "$TMP"; echo "==> Password OK"; break
      fi
      rm -f "$TMP"; PASS=""
      echo "Wrong password, or alias "$KS_ALIAS" is not in this keystore. Try again."
    done
    [ -n "${PASS:-}" ] || { echo "Giving up. To use a fresh key instead: ARIA_KS=\$HOME/aria.jks bash termux/setup.sh"; exit 1; }
  fi
  base64 -w0 "$KS_FILE" | gh secret set ARIA_KEYSTORE_BASE64 --repo "$GH_USER/$REPO"
  gh secret set ARIA_KEYSTORE_PASSWORD --repo "$GH_USER/$REPO" --body "$PASS"
  gh secret set ARIA_KEY_PASSWORD      --repo "$GH_USER/$REPO" --body "$PASS"
  gh secret set ARIA_KEY_ALIAS         --repo "$GH_USER/$REPO" --body "$KS_ALIAS"
fi

echo "==> Pushing"
git add -A
git diff --cached --quiet || git commit -m "Aria v$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts | head -1)"
git push -u origin HEAD

bash termux/release.sh --no-commit
