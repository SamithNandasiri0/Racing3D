# Google Play Store Policy & Account-Safety Checklist — Nitro Apex 3D

**Package Name:** `com.nitroapex.racing3d.unity`  
**Target SDK:** Android 16 (**API Level 36** — installed & configured in `NitroSceneBuilder.cs`)  
**Min SDK:** Android 8.0 (**API Level 26**)  
**Architecture:** 64-bit `ARM64` (`arm64-v8a`) IL2CPP, **16 KB ELF page-size aligned**

> [!IMPORTANT]
> Follow every item below before uploading to Google Play Console so your developer account remains in good standing with zero IP, Ads, or Data Safety policy strikes.

## 1. Intellectual Property & Trademarks (Account Suspension Risk: Eliminated)
- **Zero third-party car brands, logos, or OEM names** in code, enums, UI, or store listing.
  - Automated unit test `ZeroThirdPartyTrademarks_InCarCatalog()` enforces zero occurrences of `Nissan`, `Toyota`, `Supra`, `Porsche`, `Audi`, `AMG`, `Lamborghini`, `Huracan`, `Revuelto`, `Ferrari`, `McLaren`, `Aston`, `Valkyrie`, `Bugatti`, `Chiron`, `Koenigsegg`, `Jesko`, `Asphalt`, etc.
- **Openly licensed 3D assets with in-app attribution:**
  - `drcollect/collect-cars` — **CC BY 4.0** (attributed in `THIRD_PARTY_NOTICES.md` AND inside the in-app **Privacy & Credits** modal).
  - `mintdotgg/free-3d-models` — **CC0 1.0 Public Domain**.
  - `Poly Haven` HDRIs & PBR textures — **CC0 1.0 Public Domain**.
- **Store Listing Rule:** Never put real car brands or competitor game names (e.g., "Asphalt", "Need for Speed", "Forza") in your Play Store title, short description, full description, or keywords.

## 2. Better Ads Experiences, Dual Mediation & Rewarded Ads Policy
- **Dual Ad Engines:** **Google AdMob (`com.google.android.gms:play-services-ads:23.6.0`)** + **Unity Ads (`com.unity.ads@4.22.0`)**, mediated by `DualAdMediationEngine` with live ILRD eCPM auction, anti-fatigue rotation, instant failover, and 60s pod chaining.
- **Post-Race Interstitials (`10s` must watch, then skip):** Shown only at natural race-finish breaks; never on app launch or before gameplay. Skippable strictly at **10s** (`<= 15s` Google Play Better Ads limit).
- **Car Performance Upgrades (`30s` must watch, then skip & claim):** Strictly user-initiated opt-in; **1 single ad per +1 stat upgrade** across all classes (`D/C/B/A`) and levels (`0–4`).
- **Buy New Car (`60s` must watch, then skip & claim):** Strictly user-initiated opt-in; **1–2 ads** for standard locked cars and **5 ads** for the best-performing & most expensive flagship (`Apex LMH-01`). Under `#if !UNITY_EDITOR && !DEVELOPMENT_BUILD`, if both ad networks have no fill or are offline, the app shows a dismissible `AD UNAVAILABLE` notice instead of trapping users in a fake timer.
- **Target Audience Setting in Play Console (Critical!):**
  - If you select **13+** (Teen/Adult), the standard 15s interstitial rule applies.
  - If you select **under 13 / Children / Mixed**, Google Play's **Families Policy** requires **5-second dismissible ads** and Families-certified ad SDKs only. Set your Play Console Target Audience accurately to **13+**, and add a neutral age gate before ads if you ever expand to younger ages.
- **Before Production Launch:**
  - Replace Google AdMob test App ID (`ca-app-pub-3940256099942544~3347511713`) in `Assets/Plugins/Android/AndroidManifest.xml` (`com.google.android.gms.ads.APPLICATION_ID`) and `GoogleAdMobService.cs` (`AndroidAppId`, `Interstitial10sUnitId`, `Rewarded30sUpgradeUnitId`, `Rewarded60sBuyCarUnitId`) with your live **AdMob Dashboard** IDs, and publish `app-ads.txt` on your developer domain.
  - Replace development `AndroidGameId = "5724981"` in `UnityAdsService.cs` with your live **Unity Dashboard** Game ID.
  - Switch `Advertisement.Initialize(gameId, false, this)` (`testMode = false`) ONLY for the final Play Store release build.

## 3. Privacy, Data Safety Form & Minimal Permissions
- **Minimal Permissions (`AndroidManifest.xml`):**
  - `INTERNET`, `ACCESS_NETWORK_STATE`, `CHANGE_WIFI_MULTICAST_STATE`, `VIBRATE` only.
  - `com.google.android.gms.permission.AD_ID` explicitly stripped via `tools:node="remove"`.
  - `android:allowBackup="false"`.
- **Network Security (`res/xml/network_security_config.xml`):**
  - `<base-config cleartextTrafficPermitted="false">` enforces HTTPS/WSS globally; loopback allowed solely for local development (`127.0.0.1`, `10.0.2.2`, `localhost`).
- **Non-Personalized Ads Metadata:** Google AdMob sends `npa=1` via `AdMobAdapter` extras bundle (`MAX_AD_CONTENT_RATING_T`), and Unity Ads sets `gdpr.consent=false`, `privacy.consent=false`, `privacy.mode=mixed`, `user.nonbehavioral=true` **before** `Advertisement.Initialize`.
- **In-App Data Deletion:** Accessible via **Settings (`⚙`) → `PRIVACY` → `DELETE SAVE DATA`**.
- **Required Play Console Action:** Host a public HTTPS Privacy Policy webpage describing (a) local AES-256 encrypted save data, (b) Google AdMob + Unity Ads non-personalized ad delivery, (c) zero collection of personal identity/location/contacts/device IDs, and paste its URL into Play Console → App Content → Privacy Policy.

## 4. Technical Build Requirements (2026 Google Play Mandates)
- **Target API Level:** `36` (Android 16) — set in `NitroSceneBuilder.cs`.
- **64-bit ARM64 IL2CPP:** Enabled (`AndroidArchitecture.ARM64`).
- **16 KB Memory Page Size:** Verified `PT_LOAD p_align = 16384` on all native `.so` libraries inside the built APK (`libunity.so`, `libil2cpp.so`, `libgame.so`, `libc++_shared.so`, `lib_burst_generated.so`, `libunitycoherencenative.so`).
- **Publish Format (`.aab`):** Google Play requires **Android App Bundle (`.aab`)** for new apps:
  ```powershell
  & "$env:LOCALAPPDATA\Unity\bin\unity.exe" build unity --profile Android --allow-dirty-build --android-keystore-base64 <KEY> --android-keystore-password <PASS> --android-key-alias <ALIAS> --output unity/Builds/Android/NitroApex3D.aab
  ```
- **60-Day Security Patch Cadence:** `SecurityPatchManager` tracks patch version `2026.12.1` (update every ~2 months alongside Unity/package security updates).
