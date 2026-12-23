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
- **16 Unbranded Original Concept Vehicles in 4 Classes (`D`, `C`, `B`, `A`) — Zero Third-Party Trademarks**: 4 cars per class (`Vektor 88 GT`, `Kuro RS-6`, `Titan V8 GT`, `Apex Raid X` → `Shadow GT Black`, `Scorch Drift-R`, `Crimson Veloce`, `Quicksilver GT` → `Nocturne S7`, `Venom V12 RS`, `Solaris Apex`, `Phantom GT Pro` → `Stratos V12`, `Valkor Track-R`, `Hyperion EV-X`, `Apex LMH-01`). **Only 1 starter car** (`Vektor 88 GT`, `500 PTS`) is unlocked at the start. Flagship & starter vehicles (`lmh.glb` `247k` tris, `evx.glb` `196k` tris, `raid.glb` `127k` tris, `v88.glb` `71k` tris) are **hand-modeled, multi-material, wheel-separated CC BY 4.0 Blender cars** (`drcollect/collect-cars`) with live spinning/steering 3D wheels synced to `WheelCollider.GetWorldPose()`. Remaining 12 cars use `glTFast 6.6.0` + Android `ASTC_8x8`/`ASTC_10x10` external textures (**compressed `62.16 MB` Play Store-ready ARM64 APK**, down from `89.89 MB` pre-compression / `-30.85%`, **Target API 36**, **16 KB ELF page-size aligned**).
- **Play Store Compliance & Privacy**: See [`PLAY_STORE_COMPLIANCE.md`](PLAY_STORE_COMPLIANCE.md) for the complete account-safety checklist (`ZeroThirdPartyTrademarks_InCarCatalog` unit test, HTTPS-enforced `NetSec.androidlib` `net_sec.xml`, non-trapping production ad fallback, `AD_ID` removed, in-app **Privacy, Credits & Delete Save Data** modal).
- **Real Environment, Pure Sky Horizons & Seamless Showroom**: 9 real CC0 PBR `.gltf` landmarks/props under `Assets/Models/Env/` (`glass`, `office`, `deco`, `bridge`, `dealer`, `lamp`, `palm`, `cliff`, `spire`), Poly Haven HDRIs (`Textures/Sky/shop.exr` showroom + biome-tinted pure-sky `Textures/Sky/sky.exr` across all 6 tracks), 4 Poly Haven scanned PBR texture sets (`Textures/PBR/asphalt`, `floor`, `grass`, `rock` — downscaled to crisp `1024px`), sculpted `140×140` (`1600m×1600m`) 3D terrain, banked highway `MeshCollider`, FIA kerbs, Armco guardrails, and a seamless `240m × 240m` concrete showroom with circular pit perimeter ring & realtime `512px` `ReflectionProbe`.
- **Optimized Storage & Compressed APK Footprint**: Compressed Android ARM64 APK reduced from **`89.89 MB` → `62.16 MB`** (`65,179,763` bytes, **`-30.85%`**) via pruning 24 unused packages/modules, IL2CPP `OptimizeSize`, Managed Stripping `Medium` (`Assets/link.xml`), `stripEngineCode`, R8 DEX minification (`proguard-user.txt`), `NitroShaderStripper`, optimized `ASTC_8x8`/`ASTC_10x10` textures, and `CompressWithLz4HC` (`data.unity3d`: `52.43 MB` → `36.97 MB`, `libil2cpp.so`: `14.45 MB` → `7.93 MB`, `classes*.dex`: `7.23 MB` → `3.69 MB`, `Sounds`: `0.0 KB`). All regenerable caches (`unity/Library/`, `app/build/`, `.gradle/`) are gitignored.
- **Genuine 3D PhysX Vehicle Dynamics & Driving Feel**: `Rigidbody` + `BoxCollider` + 4 `WheelCollider`s per car (player + AI rivals), Pacejka grip curves, suspension springs/dampers, front/rear anti-roll bars, 7-speed sequential gearbox + torque curve, speed-sensitive Ackermann steering, drift yaw stability assist, rear-tire drift skidmark `TrailRenderer`s, dynamic cornering camera banking roll, guardrail scrape deflection, upright roll stabilization, aerodynamic downforce & drag, 3-stage physical nitro thrust, spline progress projection, and auto flip/fall recovery.
- **Dual Ad Mediation Engine (`Google AdMob 23.6.0` + `Unity Ads 4.22.0`) & Watch-Then-Skip Economy**: `DualAdMediationEngine` warms up both SDKs in parallel, selects the highest live ILRD eCPM network with a `+18%` anti-fatigue diversity boost after 2 consecutive same-network impressions, fails over instantly on no-fill/errors, and chains both networks for `60s` high-value car purchase pods. Exact ad rules enforced by tamper-resistant `AdSessionStateMachine`: **Post-Race (`10s` must watch, then skip)**, **Car Performance Upgrade (`30s` must watch, then skip & claim; `1` single ad per `+1` upgrade across all classes/levels)**, and **Buy New Car (`60s` must watch, then skip & claim; `1–2` ads for standard cars, `5` ads for the best-performing & most expensive flagship `Apex LMH-01`)**. Both engines ship in **test mode with non-personalized privacy metadata (`npa=1`, `nonbehavioral=true`)**.
- **Upgraded 48 kHz Stereo Procedural Motorsport Audio (`0 KB` APK Cost)**: `ProceduralAudioSynth` synthesizes 7 distinct multi-harmonic engine architectures (`V6_TT`, `FLAT_6`, `V8_HYBRID`, `V8_TT`, `V10`, `V12`, `W16`), turbo spool & blow-off flutter, gearshift ignition-cut exhaust pops, dual-biquad tire drift screech, high-speed aero wind rush, 3-stage nitro afterburner + shockwave boom, and a 16-voice polyphonic SFX queue (countdown, collisions, takedowns, ramps, boost pads, landings, nitro bottles, upgrade ratchet fanfare, car unlock fanfare, race finish, and ad-skip chime).
- **Privacy, Controls & Security**: Created with `--no-cloud`, strips `AD_ID` via `tools:node="remove"`, sets `allowBackup="false"`, encrypts local profiles via AES-256-CBC + HMAC-SHA256 (`SecurityVault`), uses generic `User-Agent: NitroApex3D/1.0`, supports 3 control modes (Touch Steer, Tilt Gyro via Input System, Virtual Steering Wheel), and ships a 60-day security patch cycle (`2026.12.1`).
- **Build & Test (Unity CLI)**:
  ```powershell
  # EditMode unit tests (10/10 passing)
  & "$env:LOCALAPPDATA\Unity\bin\unity.exe" test unity --mode EditMode --output unity/Logs/editmode-results.xml

  # Compressed Android IL2CPP ARM64 APK build (output: unity/Builds/Android/NitroApex3D_Unity.apk, 62.16 MB)
  & "$env:LOCALAPPDATA\Unity\bin\unity.exe" build unity --target Android --execute-method NitroApex.EditorTools.NitroSceneBuilder.BuildCompressedAndroidApk --timeout 1800

  # Standard Android profile build
  & "$env:LOCALAPPDATA\Unity\bin\unity.exe" build unity --profile Android --allow-dirty-build --timeout 1800 --output unity/Builds/Android/NitroApex3D_Unity.apk
  ```
- **Third-Party Credits**: All CC0 1.0 asset sources are listed in [`unity/Assets/THIRD_PARTY_NOTICES.md`](unity/Assets/THIRD_PARTY_NOTICES.md).
