#!/data/data/com.termux/files/usr/bin/bash
# One-time setup for the clean source, run from Termux inside this folder:
#   bash termux/setup.sh
# Connects to the EXISTING repo (history kept), makes sure the signing secrets exist
# (never creates a new keystore: a new one could not update the installed app), pushes, builds.
set -euo pipefail

GH_USER="krishna000627-pixel"
REPO="${1:-whatsapp-autoresponder}"
KS_FILE="${ARIA_KS:-$HOME/wa_responder.jks}"
KS_ALIAS="${ARIA_ALIAS:-wa_key}"

cd "$(dirname "$0")/.."

echo "==> Installing tools"
pkg install -y git gh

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

BR="main"
if git ls-remote --exit-code --heads origin >/dev/null 2>&1; then
  BR="$(git remote show origin | sed -n 's/.*HEAD branch: //p')"
  git fetch origin "$BR"
  git checkout -B "$BR"
  git reset --soft "origin/$BR"   # keep history; old files show up as deleted in the next commit
fi

echo "==> Signing secrets"
if gh secret list --repo "$GH_USER/$REPO" | grep -q '^ARIA_KEYSTORE_BASE64'; then
  echo "Secrets already set, leaving them as they are."
else
  [ -f "$KS_FILE" ] || { echo "Keystore not found at $KS_FILE (set ARIA_KS=path and retry)"; exit 1; }
  read -r -s -p "Keystore password: " PASS; echo
  base64 -w0 "$KS_FILE" | gh secret set ARIA_KEYSTORE_BASE64 --repo "$GH_USER/$REPO"
  gh secret set ARIA_KEYSTORE_PASSWORD --repo "$GH_USER/$REPO" --body "$PASS"
  gh secret set ARIA_KEY_PASSWORD      --repo "$GH_USER/$REPO" --body "$PASS"
  gh secret set ARIA_KEY_ALIAS         --repo "$GH_USER/$REPO" --body "$KS_ALIAS"
fi

echo "==> Pushing"
git add -A
git diff --cached --quiet || git commit -m "Clean source v40"
git push -u origin "$BR"

bash termux/release.sh --no-commit
