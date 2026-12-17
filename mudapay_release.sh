#!/data/data/com.termux/files/usr/bin/bash
# MudaPay: create signing key (only if none exists), set GitHub secrets, push, build the signed release APK.
# Run from inside your MudaPay repo folder:   bash mudapay_release.sh
set -euo pipefail

SIGN_DIR=/storage/emulated/0/Download/mudapay-signing
OUT_DIR=~/storage/downloads/MudaPay_Release
REGISTERED_SHA1="0b2fd771041a0c2a086bbe9958e719799f4f9d58"   # certificate_hash already in google-services.json

gh auth status >/dev/null 2>&1 || { echo "gh is not logged in. Run: gh auth login"; exit 1; }
REPO=$(gh repo view --json nameWithOwner -q .nameWithOwner) || { echo "Run this inside your MudaPay repo folder."; exit 1; }
echo "Repo: $REPO"
command -v keytool >/dev/null || pkg install -y openjdk-17

if gh secret list -R "$REPO" | awk '{print $1}' | grep -qx KEYSTORE_BASE64; then
  echo "A signing key is already set on GitHub (KEYSTORE_BASE64). Keeping it, so installed apps can still update."
  echo "Your SHA-1 and SHA-256 will be printed in the build log below."
else
  echo "No signing key found. Creating one."
  mkdir -p "$SIGN_DIR"; cd "$SIGN_DIR"
  [ -f mudapay.keystore ] && { echo "$SIGN_DIR/mudapay.keystore already exists. Move it away or set the secrets from it by hand."; exit 1; }
  PASS=$(head -c 48 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24)
  [ ${#PASS} -eq 24 ] || { echo "Password generation failed"; exit 1; }
  keytool -genkeypair -keystore mudapay.keystore -storetype PKCS12 -alias mudapay \
    -keyalg RSA -keysize 2048 -validity 10000 -storepass "$PASS" -keypass "$PASS" \
    -dname "CN=MudaPay, OU=Mobile, O=MudaPay, C=BI"
  B64=$(base64 -w0 mudapay.keystore)
  [ -n "$B64" ] || { echo "Keystore encoding is empty, stopping."; exit 1; }
  printf 'KEYSTORE_PASSWORD=%s\nKEY_ALIAS=mudapay\nKEY_PASSWORD=%s\n' "$PASS" "$PASS" > secrets.txt
  gh secret set KEYSTORE_BASE64   -R "$REPO" --body "$B64"
  gh secret set KEYSTORE_PASSWORD -R "$REPO" --body "$PASS"
  gh secret set KEY_ALIAS         -R "$REPO" --body "mudapay"
  gh secret set KEY_PASSWORD      -R "$REPO" --body "$PASS"
  echo; echo "=== Fingerprints of the NEW key ==="
  keytool -list -v -keystore mudapay.keystore -storepass "$PASS" | grep -E "SHA1|SHA256"
  echo "Registered in google-services.json today: $REGISTERED_SHA1"
  echo "Add the new SHA-1 and SHA-256 in Firebase (Project settings > Android app) and in Google Cloud (Android OAuth client), or Google sign-in will fail."
  echo "BACK UP $SIGN_DIR privately and never push it."
  cd - >/dev/null
fi

git pull --rebase origin main || true
git add -A
git commit -m "Signed release build" || echo "Nothing new to commit"
git push origin main

sleep 10
ID=$(gh run list --workflow android.yml --limit 1 --json databaseId -q '.[0].databaseId')
gh run watch "$ID" --exit-status || { echo "Build failed. Logs: gh run view $ID --log-failed"; exit 1; }
gh run view "$ID" --log | grep -E "SHA-1|SHA-256" | sort -u || true
mkdir -p "$OUT_DIR"
gh run download "$ID" -n MudaPay-release-apk -D "$OUT_DIR"
echo "Release APK saved in $OUT_DIR"
