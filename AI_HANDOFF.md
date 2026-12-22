# AI / developer handoff (APP SIDE) — read this first

Last updated: 17 Dec 2026. Owner: DJ / UserLab Ltd. Project: MudaPay (`io.mudapay.mobile`), a mobile wallet. App = Kotlin + Jetpack Compose. Server = PHP/MySQL (separate zip `MudaPay_Server_v3_18_0_full.zip`, see its `AI_HANDOFF_SERVER.md`).

## 1. Rules (non-negotiable)
- Obey `README_AI_NEVER_REMOVE_CREDENTIALS.md`. Never remove, replace, rename or regenerate: `app/google-services.json`, the signing key, `signing-private/`, `Config.kt` values, secret names in `.github/workflows/`.
- Never print passwords in chat or commit them. `signing-private/` is git-ignored: never push it.
- Return the project complete (every file, including `app/google-services.json` and `signing-private/`).
- The owner works from a **phone with Termux** and GitHub CLI (`gh`). Give copy-paste Termux commands, no desktop-only steps. Nothing here has been compiled by an AI: CI on GitHub is the compiler.

## 2. How we build and release (summary; full detail in README.md "Build and release system")
- Repo: `WinterPlot/Userlabltd`, branch `main`. Build only a **signed release APK** with `.github/workflows/android.yml` (artifact `MudaPay-release-apk`). No debug builds.
- One signing key (alias `mudapay`) lives in 4 GitHub secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. They were set on 17 Dec 2026 from the key in `signing-private/`. Backup of the key + password + fingerprints is in `signing-private/` (private).
- Fingerprints: SHA-1 `C3:29:C0:A5:AB:CA:E5:F5:04:CE:04:A5:46:00:EA:49:75:27:89:35`; SHA-256 `34:E6:13:BA:E6:A4:9B:29:D0:99:2D:42:47:37:D2:BE:7E:88:E2:CE:AC:28:4C:6C:1D:DB:A1:05:D5:04:F7:EF`.
- Current version: `versionName` 3.20.0, `versionCode` **43** (raised from 38 because the server README says 39 was already published; Android and the server refuse a lower code). Always raise `versionCode` before each release.
- Publish: raise versionCode, `git add -A && git commit -m "..." && git push origin HEAD`, wait for the run, download `MudaPay-release-apk`, upload it in the server admin page **App updates** (`admin_updates.php`). Members then get the in-app update prompt (`AppUpdate.kt`, `UpdateScreens.kt`, server `api/v1/lib_update.php`).
- Termux commands are in README.md; `mudapay_release.sh` automates key check + push + build + download.

## 3. Status at handoff
Done:
- Signed-release-only workflow, GitHub secrets set, key backed up, README and handoff written.
- Static checks on this zip: all 89 Kotlin files have balanced braces, all XML parses. **Not compiled.**

To do (in this order):
1. Push this project to GitHub and wait for the first release build. If it fails, run `gh run view <id> --log-failed | tail -40` and fix. Likeliest cause: R8 (minify/shrink is on) with web3j, OpenCV or Reown AppKit; add `-keep` / `-dontwarn` rules in `app/proguard-rules.pro` (only add lines).
2. Firebase Console, project `mudapay` (number 935330728556): Project settings > Your apps > `io.mudapay.mobile` > Add fingerprint: add the SHA-1 and SHA-256 above. Keep the old fingerprint (`0b2fd771...`, the one in `google-services.json`).
3. Google Cloud Console, same project: APIs & Services > Credentials. Make sure an Android OAuth client exists for package `io.mudapay.mobile` with the new SHA-1 (Firebase often creates it). Keep the Web client (its ID = `Config.GOOGLE_WEB_CLIENT_ID` and server `db/google_config.php`). OAuth consent screen must be published, not Testing. Allow a few minutes.
4. Install the release APK. Members with an older build must **uninstall once** (different signing key), which removes offline data on the phone. Later updates install over the app.
5. Test Google sign-in, push notification, and the in-app update on a real phone. Then upload the APK in server admin > App updates.
6. If Google Play is used later: also register the Play App Signing SHA-1.

### Google sign-up auto-fill (added 18 Dec 2026, versionCode 41, NOT yet tested on a phone)
- Name: prefilled from Google (editable). Photo: `GoogleAuth.autoPhoto()` copies the Google picture to the MudaPay profile photo when the member has none (uses `POST /account/avatar`).
- Date of birth is now TYPED BY THE MEMBER: Settings > Account has a card (`BirthdaySettingsCard`) that opens the custom screen route `Birthday` (`Birthday.kt`: day / month / year fields, 18+ check, `POST /account/birthday`, `GET /me` returns `birth_date`). The Google birthday permission below is switched OFF (`GoogleAuth.ASK_BIRTHDAY = false`) to avoid Google's unverified-app warning; the code is kept if you ever want it.
- (Optional, off) Date of birth from Google: on the "One last step" screen the app opens Google's birthday permission (`GoogleAuth.birthdayAccess`, scope `user.birthday.read`) and sends the access token as `birthday_token` to `POST /auth/google/complete`; the server (`api_google_store_birthday` in `lib_google.php`) reads it from the People API, checks it belongs to the same Google account, and stores it in table `member_birthdays` (also returned as `birth_date` in `/me`). Only collected at first sign-up; failures never block sign-up. Switch off with `GoogleAuth.ASK_BIRTHDAY = false`.
- Needs (owner): (1) enable **People API** in Google Cloud project `mudapay`; (2) Google Auth Platform > Data Access > add scope `https://www.googleapis.com/auth/user.birthday.read`; (3) run `db_add_member_birthdays.sql` in phpMyAdmin; (4) upload server files `api/v1/lib_google.php`, `api/v1/lib_core.php`, `privacy.php`, `db.sql`. Without (3) the birthday is simply not saved.
- This scope is "sensitive": until Google verifies the app, members see an "unverified app" screen on that permission and only 100 users can grant it. Members can cancel it and still sign up. Verification needs a public privacy policy (`privacy.php` is updated) and a short demo video.

## 4. Known risks and facts
- Key identity: if the GitHub secrets are ever lost, the key in `signing-private/` restores them (README: "Setting the secrets again"). If both are lost, updates are impossible.
- `app/build.gradle.kts` signs both build types when `app/mudapay.keystore` exists; CI writes that file from the secret.
- `ndk abiFilters` = arm64-v8a, armeabi-v7a only (OpenCV).
- `Config.DEBUG_TOOLS` must stay `false`.
- The server README (`README.md` in the server zip) is the source for admin and API details.
- `README.md` release notes may lag behind; update them when you ship.

## 5. File map (where to look)
- `app/build.gradle.kts` versions, signing, dependencies. `app/proguard-rules.pro` R8 rules.
- `.github/workflows/android.yml` release build. `create-keystore.yml` one-time key creator (do NOT run: the key already exists and the secrets are set).
- `app/src/main/java/io/mudapay/mobile/` all code (entry `MainActivity.kt`, `MudaApp.kt`; config `Config.kt`; updates `AppUpdate.kt`, `UpdateScreens.kt`; Google sign-in `GoogleAuth.kt`; push `Push.kt`).
- `BACKEND_API_CONTRACT.md` routes the app calls. `WALLET_STATUS_AND_TODO.md` crypto wallet state.

## 6. How to continue as an AI
Read section 1, then section 3 "To do". Ask the owner for the output of the last GitHub run or his Termux error, answer with short copy-paste Termux commands, and edit only what the task needs.


## Changes of 19 Dec 2026 (versionCode 42, NOT compiled, NOT tested on a phone)
- `AuthScreens.kt`: removed the round logo/icon tile above the title on the Login and Create-account pages, and the "MudaPay / Simple, secure payments" brand in the sign-up top bar (back button and theme button kept).
- `Selfie.kt`: `SelfieOffer` is now a full custom screen "Protect your account" with two buttons: Approve (opens the selfie camera flow) and Skip (closes it, never shown again). Shown once after the first login following sign-up.
- Server side (separate zip): automatic crypto withdrawals through NOWPayments payouts, P2P (BirrFX / Binance) rate for withdrawals. No app change needed for it.
- No credential, secret name, `Config.kt` value, `google-services.json` or `signing-private/` was touched.

## Change of 22 Dec 2026 (versionCode 43, NOT compiled)
- Leaderboard removed completely (owner's decision): `LeaderboardScreen` deleted from `SocialScreens.kt`, route `Leaderboard` removed from `MainActivity.kt`, menu entries removed from `HomeScreens.kt` (More list, groups, Rewards menu), `/leaderboard` removed from the offline cache list, marketing text in `CaptionEngine.kt` / `Push.kt` cleaned. The `leaderboard_prize` transaction type is kept in `MoneyScreens.kt` only so old history rows still display. Unused translation strings stay in `Language.kt`/`Tr*.kt`. No credential or signing file touched.
