# MudaPay for Android

> **AI assistants and new developers: read `AI_HANDOFF.md` first.** It says where the project stands and how to continue.

Native Android wallet app (Kotlin + Jetpack Compose) for members in 34 African countries.
Package `io.mudapay.mobile` · version **3.18.0** (versionCode 41) · minSdk 23 · targetSdk 35.

The app talks only to the MudaPay server over HTTPS (`<site>/api/v1`). Every money rule (balances, fees, limits,
rewards, rates) is decided by the server; the app displays what the server returns. Server docs live in the server
package (`README_SERVER.md`, `README_API.md`). The route list used by the app is in `BACKEND_API_CONTRACT.md`.

## Features

**Money**
- Wallet in the member's own currency, history with filters, receipts (image / PDF / WhatsApp), statements.
- Send money (same country and cross-border with a live quote), payment requests, group / split requests.
- Scan to pay and Receive with dot-style QR codes (`mudapay://pay?...`), merchant shop mode with verified business name.
- Payment links: a business creates a link, sends it on WhatsApp and is paid when the customer opens it in MudaPay (`PayLinks.kt`; links open from `https://<site>/pay/CODE` or `mudapay://paylink?c=CODE`).
- Deposits: mobile money (Payfonte, Lumicash, Airtel Money), card (Visa / Mastercard via hosted checkout), crypto (NOWPayments).
- Withdrawals: mobile money, crypto, or cash through MudaPay agents and bureaus (with an agent locator map).
- Mandatory 4 to 6 digit transaction PIN for transfers, requests and withdrawals.

**Markets and trading**
- Markets: crypto prices and charts, currency rates with flags and history, "add my coin" search.
- Trade: buy / sell / convert coins in the wallet (market and limit orders, receipts, PDF statements).
- Invest: US stocks and crypto through the Alpaca Broker API (when enabled on the server).

**Earn and learn**
- Weekly login bonus, tasks, official videos, share campaigns, referrals (counted, bonus switched off for now), leaderboard.
- Muda AI coach with text and voice chat, and AI-written share captions.

**Account and security**
- Phone + password and Continue with Google (both can be linked to one account).
- App lock (fingerprint / face / PIN), encrypted token storage, optional certificate pinning, `FLAG_SECURE` on sensitive screens.
- KYC document scan (OpenCV + ML Kit, on device). The member confirms every value; a MudaPay admin verifies the document by eye. Nothing is ever verified automatically.
- Profile photos, e-mail verification, password reset by e-mail code, delete account in the app.

**Experience**
- English and French. Dark by default (midnight blue); light and pure-black themes and accent colours in Settings → Preferences → Appearance.
- Design v6: flat tonal cards, large balance on the page, square action tiles, floating bottom bar with a Scan button, list-style Menu, Profile and Settings (Preferences, Security, Notifications, Account).
- Offline cache and retry queue, Lite / data-saver mode, pull to refresh, home-screen widget.
- Push notifications (FCM, data-only) with per-category switches and background sync after reboot.
- In-app update prompts and share-the-app screen (APK or invite link).

## Crypto Wallet (self-custody, BNB Chain)
Menu > Crypto Wallet. A 12-word BIP-39 phrase is created (or restored) on the phone, encrypted with an Android Keystore key and unlocked with fingerprint / face / phone PIN. Address: BNB Chain `m/44'/60'/0'/0/0` (the same as MetaMask / Trust Wallet for the same phrase). Assets: BNB and USDT (BEP20). Tron is switched off (its code is dormant; see `Pinned` in `WalletCrypto.kt` to switch it on again). The server only sees public addresses and already-signed transactions (`/wallet/*`, see `BACKEND_API_CONTRACT.md`). Code: `WalletCrypto.kt` (keys + signing), `WalletVault.kt` (Keystore), `WalletScreens.kt` (screens). Needs the `org.web3j:crypto:4.8.7-android` dependency (see `app/build.gradle.kts`) and the R8 rules in `proguard-rules.pro`. Test on a small amount first. On Android 6-10 the key is not hardware auth-bound (the in-app fingerprint / PIN prompt is the gate); on Android 11+ the secure hardware enforces it.

## Project layout

```
app/src/main/java/io/mudapay/mobile/   all screens and logic (one file per feature)
  Config.kt                             site address, Google client ID, certificate pins, debug tools switch
  Language.kt                           English / French strings
  Design.kt, AppTheme.kt                design tokens and theme
  Net.kt, Offline.kt                    API client, cache, retry queue
app/google-services.json                Firebase config (push)
app/build.gradle.kts                    versions, signing, dependencies
.github/workflows/                      android.yml (build) and create-keystore.yml (one-time signing key)
```

## Configuration (`Config.kt`)

| Value | Purpose |
|---|---|
| `SITE`, `API_BASE`, `DELETE_URL` | Server address and public delete-account page |
| `GOOGLE_WEB_CLIENT_ID` | Google OAuth Web client ID. Must be identical to `MP_GOOGLE_WEB_CLIENT_ID` on the server. Empty hides the Google buttons |
| `CERT_PINS` | Optional TLS public-key pins. Empty = pinning off |
| `DEBUG_TOOLS` | Shows the second launcher icon "MudaPay Debug". Keep `false` in releases |

### Certificate pinning (optional)
```
openssl s_client -connect <site-host>:443 -servername <site-host> -showcerts </dev/null
# save the ISSUER (intermediate) certificate as ca.pem, then:
openssl x509 -in ca.pem -pubkey -noout | openssl pkey -pubin -outform der | openssl dgst -sha256 -binary | openssl enc -base64
```
Use `sha256/<value>` and always add a second backup pin. A wrong pin blocks every user until they update.

## Build and release system (GitHub Actions, signed release only)

We build **only signed release APKs**, on GitHub, driven from Termux on the phone. There is no debug build in CI.

**Repository:** `WinterPlot/Userlabltd` (branch `main`). Workflow: `.github/workflows/android.yml`.

**Signing key.** One key signs every build, forever (alias `mudapay`, PKCS12). It lives in four GitHub Actions secrets:
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (plus optional `GOOGLE_SERVICES_JSON`).
The workflow decodes `KEYSTORE_BASE64` to `app/mudapay.keystore` and `app/build.gradle.kts` signs with it. If the secret is missing the build stops with a clear message (an unsigned APK cannot be installed).
Never regenerate or replace the key: Android refuses updates signed with a different key, and every member would have to uninstall.

**Key fingerprints** (public values, safe to share; used in Firebase and Google Cloud):

- SHA-1: `C3:29:C0:A5:AB:CA:E5:F5:04:CE:04:A5:46:00:EA:49:75:27:89:35`
- SHA-256: `34:E6:13:BA:E6:A4:9B:29:D0:99:2D:42:47:37:D2:BE:7E:88:E2:CE:AC:28:4C:6C:1D:DB:A1:05:D5:04:F7:EF`

**Backup.** The key file, its password and the fingerprints are kept in `signing-private/` inside the full app zip. That folder is listed in `.gitignore` and must never be pushed or shared. Keep a second private copy (cloud drive or another device). GitHub never shows secrets back.

**Publish a new version (Termux).**

1. Raise `versionCode` (and `versionName`) in `app/build.gradle.kts`. It must be higher than the published build.
2. Push: `git add -A && git commit -m "message" && git push origin HEAD`
3. Build and download:
   ```
   sleep 15
   ID=$(gh run list --workflow android.yml --limit 1 --json databaseId -q '.[0].databaseId')
   gh run watch $ID --exit-status && gh run download $ID -n MudaPay-release-apk -D ~/storage/downloads/MudaPay_Release
   ```
4. Upload that APK in the server admin (App updates). Members get the in-app update prompt and install over the old app.
5. If the build fails: `gh run view $ID --log-failed | tail -40`. If the push is refused for the workflow file: `gh auth refresh -h github.com -s workflow`.

**Setting the secrets again (only if the secrets were deleted).** From the extracted `signing-private/` folder:
```
R=WinterPlot/Userlabltd
base64 -w0 mudapay.keystore | gh secret set KEYSTORE_BASE64 -R $R
gh secret set KEYSTORE_PASSWORD -R $R < password.txt
gh secret set KEY_ALIAS -R $R --body "mudapay"
gh secret set KEY_PASSWORD -R $R < password.txt
gh secret list -R $R
```

**What the workflow does:** checks out, installs Java 17 and Gradle 8.10.2, writes `google-services.json` from the secret if present (otherwise the file in the repo is used), writes the keystore, runs `gradle :app:assembleRelease` (R8 minify and resource shrinking on), prints the APK's SHA-1 and SHA-256, and uploads the `MudaPay-release-apk` artifact. On failure it uploads `build-reports`.

**Android Studio:** open the project, sync Gradle, run `app` (local debug runs are only for developers).
The APK targets `arm64-v8a` and `armeabi-v7a` only (OpenCV native libraries).

**First install after a key change:** members must uninstall once; later updates install over the app.

## Google sign-in setup

**Auto-fill at first Google sign-up (3.18.0, versionCode 41):** the full name comes from Google (editable), the Google profile picture is copied to the MudaPay profile photo when the member has none, and the date of birth is typed by the member (Settings > Account > Date of birth, custom `Birthday` screen, saved with `POST /account/birthday`). Optional: the date can instead be read from Google's birthday permission (`GoogleAuth.ASK_BIRTHDAY`, off) and read by the server (stored in `member_birthdays`, returned as `birth_date` by `/me`). The phone number must still be typed: the account is based on it. Needs the People API enabled and the `user.birthday.read` scope added in Google Cloud, plus the SQL file in the server zip. Details and caveats (unverified-app screen, 100-user cap): `AI_HANDOFF.md` section 3. Switch off with `GoogleAuth.ASK_BIRTHDAY = false`.

1. Google Cloud Console → **OAuth consent screen**: fill app name, support e-mail and logo, then **publish** the app (in "Testing", only listed test users can sign in).
2. Credentials → **OAuth client ID → Web application**. Put its ID in `Config.GOOGLE_WEB_CLIENT_ID` and in `db/google_config.php` on the server.
3. Credentials → **OAuth client ID → Android**: package `io.mudapay.mobile` and the SHA-1 of the signing key. Create one per key (your CI key, and the Play App Signing key from Play Console → App integrity).
   The CI log prints the release APK's SHA-1 and SHA-256 in the step **Show the release APK's SHA-1 and SHA-256**; they must equal the fingerprints above.
   Also add both fingerprints in **Firebase Console → Project settings → Your apps → io.mudapay.mobile → Add fingerprint** (project `mudapay`). Keep the old fingerprint entries; wait a few minutes for Google to apply the change.
4. Test with a real Google account on a real phone with Google Play services.

Troubleshooting: "Google sign-in is not available right now" means a wrong Web client ID or an unregistered SHA-1 (`adb logcat -s MudaPay`). "No Google account was found" means the phone has no Google account.

## Push notifications

FCM data-only messages. The app builds each notification itself, so category switches work and the same event is never shown twice.
Needs `app/google-services.json` (or the `GOOGLE_SERVICES_JSON` secret in CI). Without it the app builds and push stays off.
After a reboot or app update, `BootReceiver` restarts the background checks. On some brands (Xiaomi, Tecno, Infinix) the member must also enable "Autostart" for MudaPay; Settings → Push notifications has a test button and a battery-setting shortcut.

## Offline behaviour

Successful reads (profile, dashboard, tasks, videos, history, withdrawals, notifications, referrals, transfers, deposits) are cached encrypted on the phone and shown when the network fails.
Task answers and video rewards made offline are queued for 72 hours; the server stays the judge. Transfers, requests, deposits and withdrawals are never queued: they need a live rate, PIN and balance check.
Money calls carry an `Idempotency-Key` and are retried only when the request never reached the server, so nothing is executed twice.

## Security notes

- Access token 1 h, refresh token 30 days and rotated on every use; tokens are stored with an Android Keystore AES-GCM key.
- The transaction PIN is never stored on the phone; the server keeps only a hash and locks after 5 wrong tries.
- QR codes only carry a phone number (optional amount / note). The server's name for that number is what the payer confirms; the QR text is never trusted.
- KYC photos and details stay in memory on the phone and go only to the MudaPay server.
- Credentials (keystore, `google-services.json`, signing values, `Config.kt` values) must never be removed or replaced: see `README_AI_NEVER_REMOVE_CREDENTIALS.md`.

## Release checklist

- [ ] `versionCode` is higher than the published build and the APK is signed with the production keystore.
- [ ] Release APK built by the CI workflow (`assembleRelease`); there is no debug build.
- [ ] `Config.DEBUG_TOOLS = false`.
- [ ] `SITE` points to the production server; `GOOGLE_WEB_CLIENT_ID` matches the server; the Google OAuth app is published and the production SHA-1 is registered.
- [ ] Server side go-live items done (see `README_SERVER.md`, "Go-live checklist").
- [ ] The new key's SHA-1 and SHA-256 are registered in Firebase and in the Google Cloud Android OAuth client.
- [ ] Upload the APK in the server admin (App updates) and check the download page and the in-app update prompt.

## Release notes

**3.14.x** Dark mode and appearance settings; currency flags served by the server.
**3.12 – 3.13** Markets (crypto charts, currency rates, add-your-own coin), Trade (buy / sell / convert, receipts, statements).
**3.11** KYC document scan; Honeycoin removed; alphabetical country list; crypto-only countries handled automatically.
**3.9 – 3.10** Profile photos, merchant payments and shop mode.
**3.5** Full visual redesign.
**3.0 – 3.4** Cross-border transfers, mandatory transaction PIN, payment requests, group requests, agents and bureaus.
**2.x** Scan to pay and dot QR codes, share-the-app and Muda AI captions, voice chat with Muda AI, Continue with Google, push notifications, app lock, offline mode, send / receive money, crypto deposits.

### Connect external wallet (WalletConnect / Reown AppKit)
Crypto Wallet > Connect external wallet. The member connects MetaMask, Trust Wallet, Rainbow ... and approves BNB / USDT (BEP20) payments inside that wallet app. BNB Chain only (AppKit for Android supports EVM chains only). MudaPay sees only the public address while connected. Code: `ExternalWallet.kt` (self-contained; starts only when the screen opens). Needs the Reown lines in `app/build.gradle.kts`, the JitPack repository in `settings.gradle.kts`, the `mudapay-wc://request` link and wallet `<queries>` in `AndroidManifest.xml`, and the Reown R8 rules. The Reown Project ID is the constant `ExternalWallet.PROJECT_ID` (public id from dashboard.reown.com: replace it when you regenerate it). UNVERIFIED until the first compile: the SDK calls were written from the Reown docs without a compiler.
