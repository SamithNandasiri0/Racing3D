# Nitro Apex 3D — Play Store Security, Privacy & 60-Day Patch Guide

## 1. Zero-Tracking Privacy Architecture

Nitro Apex 3D (`com.nitroapex.racing3d`) is engineered to **collect and transmit zero personal device identifiers or unwanted permissions**:

- **Minimal Manifest Permissions** ([AndroidManifest.xml](file:///c:/Projects/Android_Apps/Racing3D/app/src/main/AndroidManifest.xml)):
  - Declares only `INTERNET`, `ACCESS_NETWORK_STATE`, `CHANGE_WIFI_MULTICAST_STATE` (LAN discovery), and `VIBRATE` (haptics).
  - Removed `ACCESS_WIFI_STATE` completely.
  - Explicitly strips Google Advertising ID using `<uses-permission android:name="com.google.android.gms.permission.AD_ID" tools:node="remove" />`.
- **Cloud Backup & Data Extraction Hardening**:
  - `android:allowBackup="false"`, paired with [data_extraction_rules.xml](file:///c:/Projects/Android_Apps/Racing3D/app/src/main/res/xml/data_extraction_rules.xml) and [backup_rules.xml](file:///c:/Projects/Android_Apps/Racing3D/app/src/main/res/xml/backup_rules.xml) excluding `sharedpref` and `file` domains from cloud backups and device-to-device transfers.
- **Local Data Encryption at Rest** ([SecurityVault.kt](file:///c:/Projects/Android_Apps/Racing3D/app/src/main/java/com/nitroapex/racing3d/security/SecurityVault.kt)):
  - Encrypts saved player profiles with **AES-256-GCM** (`AES/GCM/NoPadding`, 12-byte random IV, 128-bit authentication tag, AAD `"NitroApexVaultV2"`) using keys stored in `AndroidKeyStore`.
  - Automatically detects tampered ciphertext (`decryptOrMigrate` returns `null`) and seamlessly upgrades legacy plaintext profiles.
  - Enforces strict profile bounds via `sanitizeBadge` and `sanitizeProfileInvariants`.
- **Privacy-Preserving Networking** ([NetworkSecurityValidator.kt](file:///c:/Projects/Android_Apps/Racing3D/app/src/main/java/com/nitroapex/racing3d/security/NetworkSecurityValidator.kt) & [network_security_config.xml](file:///c:/Projects/Android_Apps/Racing3D/app/src/main/res/xml/network_security_config.xml)):
  - Sends generic `User-Agent: NitroApex3D/1.0` headers — never device model, OS build, ANDROID_ID, or hardware serials.
  - Enforces HTTPS/WSS (`cleartextTrafficPermitted="false"`) in release builds except explicit local loopback (`10.0.2.2`, `127.0.0.1`, `localhost`).
  - Validates URLs against dangerous schemes (`file://`, `javascript://`), credential stuffing (`@`), and validates private RFC 1918 LAN IPv4 addresses during local play.

---

## 2. Google Play Store Data Safety Form Reference

| Question / Category | Nitro Apex 3D Configuration |
|---|---|
| Does your app collect or share any of the required user data types? | **Yes / No per deployment** (Offline mode collects/shares **zero** data; Online mode transmits only user-chosen arcade badge, race time, car ID, and ghost frames when racing online — zero device IDs, location, contacts, or personal info). |
| Device or other IDs collected / Advertising ID (`AD_ID`) | **No** (`AD_ID` removed via `tools:node="remove"`). |
| Is all user data encrypted in transit? | **Yes** (HTTPS/WSS enforced in release `network_security_config.xml`). |
| Encrypted local storage | **Yes** (AES-256-GCM via `AndroidKeyStore`). |
| Targeted / Personalized Advertising | **No** (`privacyNonPersonalizedOnly = true`). |

---

## 3. Ad Monetization Architecture & Play Store Policy Compliance

Managed by [AdSessionStateMachine.kt](file:///c:/Projects/Android_Apps/Racing3D/app/src/main/java/com/nitroapex/racing3d/ads/AdSessionStateMachine.kt), [AdNetworkAdapter.kt](file:///c:/Projects/Android_Apps/Racing3D/app/src/main/java/com/nitroapex/racing3d/ads/AdNetworkAdapter.kt), and [AdPlaybackOverlay.kt](file:///c:/Projects/Android_Apps/Racing3D/app/src/main/java/com/nitroapex/racing3d/ui/AdPlaybackOverlay.kt):

1. **Post-Mission Mandatory Interstitial (`POST_MISSION_INTERSTITIAL`)**:
   - Launches automatically upon finishing every mission/level.
   - Skip is locked for the first **10 seconds**, unlocks (`SkipForwardIcon`) after 10s, or completes at **30 seconds**.
2. **Standard Item Rewarded Unlock (`REWARDED_PURCHASE_30S`)**:
   - **Strictly non-skippable 30s** countdown required to unlock standard metallic paints, wheels (`W2`, `W3`), diffusers (`D2`, `D3`), and light kits (`L2`, `L3`).
3. **High-Value Exotic / Supercar Rewarded Unlock (`REWARDED_PURCHASE_60S`)**:
   - **Strictly non-skippable 60s** countdown required for liquid chrome/gold & chameleon paints (`24K`, `CHR`, `QTM`, `PRS`), top-tier wheels (`W4`), diffusers (`D4`), light kits (`L4`, `L5`), and locked supercars.
4. **Tamper & Lifecycle Protections**:
   - Uses monotonic `System.nanoTime()` delta clamped at `<= 1,500ms` per tick to defeat system-clock manipulation.
   - Freezes countdown automatically during `onPause()` / backgrounding and prevents duplicate reward claims (`rewardClaimed`).
5. **Swapping in Production Google Mobile Ads (Optional)**:
   - Implement `AdNetworkAdapter` with Google Mobile Ads (`play-services-ads`) strictly passing `Bundle().apply { putString("npa", "1") }` (Non-Personalized Ads) while keeping `AD_ID` disabled if targeting non-tracked contextual inventory, OR update Play Console Ads & Data Safety disclosures accordingly before enabling any third-party ad SDK.

---

## 4. Bi-Monthly (Every 60 Days) Security Patch Release SOP

1. **Update Client Patch Metadata** in [build.gradle.kts](file:///c:/Projects/Android_Apps/Racing3D/app/build.gradle.kts):
   - Increment `versionCode` and `versionName`.
   - Update `buildConfigField("String", "SECURITY_PATCH_LEVEL", "\"YYYY.MM.patch\"")` (e.g., `"2027.02.1"`).
2. **Update Server Patch Metadata** in [server.js](file:///c:/Projects/Android_Apps/Racing3D/server/server.js):
   - Update `SECURITY_PATCH_LEVEL` and (if deprecation window ended) `MIN_SUPPORTED_PATCH_LEVEL` returned by `GET /api/security/patch-info`.
   - `PauseAndSettingsOverlay` surfaces the live `SecurityShieldIcon` indicator (`Emerald` current, `NitroAmber` update recommended, `RaceRed` force-update required).
3. **Dependency & CVE Hygiene Check**:
   - Review Jetpack Compose BOM, `androidx.core:core-ktx`, `okhttp`, and Node.js runtime security advisories prior to each 60-day cut.
4. **Pre-Release Verification Commands**:
   ```powershell
   node --test server\test\server.test.mjs
   .\gradlew.bat clean testDebugUnitTest lintDebug assembleDebug assembleRelease bundleRelease --no-daemon --stacktrace
   ```
   - Confirm `app/build/reports/lint-results-debug.xml` reports `<issues>` with 0 errors and 0 warnings.
   - Confirm all JUnit XML suites under `app/build/test-results/testDebugUnitTest/` report `0` failures and `0` skipped.
5. **Production Release Signing & Play Console Upload**:
   - Configure upload keystore via environment variables (never commit keystores or passwords to git):
     - `NITRO_KEYSTORE_PATH`
     - `NITRO_KEYSTORE_PASSWORD`
     - `NITRO_KEY_ALIAS`
     - `NITRO_KEY_PASSWORD`
   - Upload the signed R8-minified Android App Bundle `app/build/outputs/bundle/release/app-release.aab` to Google Play Console (Internal Testing -> Staged Rollout -> Production).
