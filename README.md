# Nitro Apex 3D

Asphalt Nitro-inspired native Android 3D supercar racing game built with **Kotlin**, **OpenGL ES 3.0 (`#version 300 es`)**, **Jetpack Compose**, and a zero-dependency **Node.js WebSocket/REST multiplayer server** + **Wi-Fi LAN P2P**.

## Features
- **8 Real Supercars (Classes D → S)**: Nissan GT-R NISMO, Porsche 911 GT3 RS, Lamborghini Huracán, McLaren P1 GTR, Ferrari SF90 XX, Bugatti Chiron SS, Koenigsegg Jesko, Aston Martin Valkyrie AMR — each with custom multi-part sculpted geometry, animated wheels/spoilers/lights, metallic paints, neon underglows, and 4 upgradeable stats.
- **6 Global 3D Circuits**: Tokyo Neon (`TYO`), Nevada Canyon (`NVD`), Alpine Summit (`ALP`), Miami Coast (`MIA`), Iceland Caldera (`ISL`), and Monaco Riviera (`MCO`) — banked 3D Catmull-Rom splines, `BARREL_ROLL` & `FLAT_JUMP` ramps, boost pads, nitro bottles, and biome weather/landmarks.
- **120 Hz Physics & Stunts**: Pacejka-inspired grip & drifting, sequential gears, aero downforce, 3-stage Nitro (`NORMAL`, `PERFECT`, double-tap `SHOCKWAVE`), barrel rolls, 360° flat spins, slipstream drafting, and Takedowns.
- **OpenGL ES 3.0 PBR + PostFX**: Cook-Torrance metallic + clearcoat shaders, dynamic car headlight projection, 6-car contact shadows, wet asphalt reflections, 3D particle pools, and FBO PostFX (ACES Filmic tone mapping, radial speed motion blur, shockwave chromatic aberration, bloom, vignette).
- **4 Activated Play Modes**:
  - **Single Player + Offline**: Classic, Time Attack, Elimination vs 5 smart AI opponents + local Ghost replays.
  - **Single Player + Online**: Global track leaderboards and downloadable online Ghost racers.
  - **Multiplayer + Offline (Wi-Fi LAN P2P)**: Zero-internet `NsdManager` + UDP broadcast discovery (`45888`), Host/Join rooms, 25 Hz UDP telemetry + optional AI backfill.
  - **Multiplayer + Online**: Real-time WebSocket Quick Match and 4-digit private Room Codes + AI backfill.
- **Symbol-Driven Minimal-Text UI & 3 Control Schemes**: Touch Steer pads, Landscape Tilt Gyro, and Virtual Steering Wheel + Auto-Accel toggle + multi-touch simultaneous inputs.

## Building & Testing
```powershell
# 1. Run Node.js multiplayer server integration tests
node --test server/test/server.test.mjs

# 2. Run Android JVM unit tests
.\gradlew.bat testDebugUnitTest

# 3. Build debug APK (output: app/build/outputs/apk/debug/app-debug.apk)
.\gradlew.bat assembleDebug
```

## Running the Online Multiplayer Server
```bash
node server/server.js
```
Listens on port `8080` by default (`PORT` env var supported). On the Android emulator, `http://10.0.2.2:8080` connects automatically; on a physical phone on the same Wi-Fi, tap the Server IP icon in the Multiplayer Lobby and enter `http://<YOUR_PC_LAN_IP>:8080`.

## Unity 6.7 URP 3D Edition (`unity/`)
An upgraded **Unity `6000.7.1f1` URP 3D** edition lives alongside the native Android app in `unity/`, reusing the same `server/server.js` WebSocket/REST multiplayer backend.
- **16 Supercars in 4 Classes (`D`, `C`, `B`, `A`)**: 4 cars per class ordered by performance (`370Z`, `Supra`, `718 GT4`, `GT-R` → `R8 V10`, `AMG GT`, `GT3 RS`, `Huracan` → `296 GTB`, `765LT`, `Revuelto`, `SF90 XX` → `P1 GTR`, `Valkyrie`, `Chiron SS`, `Jesko`). **Only 1 starter car** (`Nissan 370Z NISMO`, `500 PTS`) is unlocked at the start.
- **Points + Value-Scaled Ad Unlocks & Mandatory Ad Upgrades**: Unlock additional cars by collecting **Points (`PTS`)** from class-matched races **or** watching value-scaled **non-skippable rewarded ads** (`2 × 30s` up to `16 × 60s`, progress persisted & tamper-clamped in `SecurityVault`). Car stat upgrades (`TOP SPEED`, `ACCELERATION`, `HANDLING`, `NITRO`, levels `0–5`) strictly require non-skippable **`30s`/`60s`** ads (`EconomyMath.UpgradeAdDurationSec`).
- **Landing Page & Realistic PBR Graphics**: Cinematic Landing Page showcasing the flagship `Koenigsegg Jesko` inside an enclosed architectural showroom with overhead softbox lighting and real-time `ReflectionProbe`. Procedural mipmapped PBR textures (`ProceduralTextureLibrary`: asphalt + Sobel normal + wet puddles, red/white FIA kerbs, corrugated Armco steel guardrails, 2×2 carbon twill, honed concrete studio floor, lit glass skyscrapers, cross-drilled brake rotors, contact shadow), upgraded clearcoat shader (`GlossyEnvironmentReflection`), volumetric fBM cloud skybox, 18-station sculpted cars with flared wheel arches/multi-spoke rims/painted calipers, URP HDR + MSAA + ACES Filmic + physical Bloom.
- **Privacy & Ads**: Created with `--no-cloud` (no Unity Developer Data), strips `com.google.android.gms.permission.AD_ID` via `tools:node="remove"`, sets `allowBackup="false"`, encrypts local profiles via AES-256-CBC + HMAC-SHA256 (`SecurityVault`), uses generic `User-Agent: NitroApex3D/1.0`, and enforces `10s` skippable post-mission interstitials plus strictly non-skippable `30s`/`60s` rewarded unlocks (`AdSessionStateMachine`).
- **Build & Test (Unity CLI)**:
  ```powershell
  # EditMode unit tests (7/7 passing)
  unity test unity --mode EditMode --output unity/Logs/editmode-results.xml

  # Android IL2CPP APK build (output: unity/Builds/Android/NitroApex3D_Unity.apk)
  unity build unity --profile Android --allow-dirty-build --output unity/Builds/Android/NitroApex3D_Unity.apk
  ```
