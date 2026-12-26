# PHASE-BY-PHASE IMPLEMENTATION & RELEASE PLAN

## SyncWave — Offline Mesh Multi-Device Synchronized Audio System

| Metadata Field | Value |
| :--- | :--- |
| **Document ID** | `SW-PLAN-001` |
| **Version** | `4.2.1` |
| **Effective Date** | `2026-12-26` |
| **Target Specification** | [PRD.md](./PRD.md) (`v4.2.1`), [TRD.md](./TRD.md) (`v4.2.1`), [TRACEABILITY_MATRIX.md](./TRACEABILITY_MATRIX.md) (`v4.2.1`), [image.png](./image.png) |
| **Stack** | Native Android (`Kotlin / JVM 17` + `C++17 NDK 28.2.13676358` + `Oboe 1.9.3` + static `libopus 1.5.2`), XML `ViewBinding`, SQLite (`v2`), Unified Local IP Mesh (`TCP/UDP` + `NsdManager` mDNS + `LocalOnlyHotspot` + `:45457/get` Offline Portal) |
| **Delivery Target** | Signed, R8-Minified Production `.apk` (`4,153,529 B` `arm64-v8a <= 5.0 MB`) built & released via **GitHub Actions CI/CD (`v4.2.1`)** |

---

## 1. Execution Strategy & GitHub Branching Model

All development proceeded cleanly from **`Phase 0` → `Phase 13`** + **`v4.2.1` Field Stabilization**, with every layer verified by C++ `SyncWaveCoreTests`, `70` JVM/Robolectric unit tests, Android Lint, and `16 KB` ELF alignment checks.

> **Historical Note on Section 2 (`Phases 0–4`):** Section 2 documents the original bootstrap phases (`v1.0`–`v2.0`, including initial `NDK r26`, `Oboe 1.9.0`, `WifiDirectSocketTransport`, and omitted `INTERNET` experiments). All architectural upgrades and bug fixes (`INTERNET` + `CHANGE_WIFI_MULTICAST_STATE` kernel restoration, `LanMeshTransport`, `ChaCha20-Poly1305` `1,010 B` AEAD, `NDK 28.2.13676358`, `Oboe 1.9.3`, `c++_shared`, `libopus 1.5.2`, `CalibrationChirp`, `:45457/get`, and `v4.2.1` fixes) are documented chronologically in **Section 3** (`v3.0.1` → `v4.2.1`).

### 1.1 GitHub Repository & Branch Workflow
- **`main`:** Protected production branch; accepts merges only from `develop` or release PRs passing CI (`ci-verify`). Tagged releases (`v3.0.0`) trigger automated signed `.apk` publishing (Universal + `arm64-v8a` + `armeabi-v7a`).
- **`develop`:** Integration branch for completed phases.
- **`feat/phase-<N>-<slug>`:** Short-lived phase/feature branches (e.g., `feat/phase-2-cpp-audio-core`, `feat/phase-6-dj-token`).
- **Rule of Done per Phase:** Code compiles without warnings, all phase `TC-*` tests pass, R8/footprint check shows no regression, and PR links back to `PRD-*` / `TRD-*` IDs.

```mermaid
flowchart LR
    P0[Phase 0: Bootstrap & GitHub] --> P1[Phase 1: Foundation & SQLite]
    P1 --> P2[Phase 2: C++17 NDK Audio Core]
    P2 --> P3[Phase 3: Wi-Fi Direct & Clock Sync]
    P3 --> P4[Phase 4: FGS & Local File Sync]
    P4 --> P5[Phase 5: Universal Live Capture]
    P5 --> P6[Phase 6: DJ_TOKEN & Zero-Decode Relay]
    P6 --> P7[Phase 7: Profiling & Full 39-Test QA]
    P7 --> P8[Phase 8: Keystore & GitHub Actions APK Release]
```

---

## 2. Phase-by-Phase Engineering Roadmap

### Phase 0 — Project Bootstrap, Toolchain & GitHub Setup
**Goal:** Establish the minimal-footprint Gradle + NDK CMake skeleton and GitHub repository hygiene before writing feature code.

- **Key Tasks:**
  1. Initialize Git repository (`git init`), create `.gitignore` (excluding `local.properties`, `.gradle/`, `build/`, `*.jks`, `*.keystore`, `keystore.properties`), and push initial `docs/` baseline to GitHub (`main` + `develop`).
  2. Create Android project (`com.syncwave.app`) with `compileSdk = 34`, `minSdk = 26`, `targetSdk = 34`, `JavaVersion.VERSION_17`, `viewBinding = true` (explicitly **omitting** Compose, Hilt, Room, and Flutter/RN runtimes).
  3. Configure `ndkVersion` (`26.x`), `CMakeLists.txt`, `Oboe 1.9.0` (`prefab = true`), `ANDROID_STL = c++_static`, `-Os` size optimization, ABI splits (`arm64-v8a`, `armeabi-v7a`), and R8 full-mode shrinking (`isMinifyEnabled = true`, `isShrinkResources = true` for `release`).
  4. Author `AndroidManifest.xml` declaring API-versioned permissions (`TRD-PERM-01`), omitting `android.permission.INTERNET` (`TRD-SEC-03`), and declaring `SyncWaveCoreService` (`android:foregroundServiceType="mediaProjection|mediaPlayback"`, `android:exported="false"`).
  5. Configure GitHub branch protection on `main` (require PR + passing CI check).
- **Traces To:** `TRD §1.1`, `TRD §2`, `TRD-PERM-01`, `TRD-SEC-03`
- **Exit Gate:** `./gradlew assembleDebug` compiles Kotlin + dummy JNI `native_bridge.cpp` cleanly; initial commit pushed to GitHub.

---

### Phase 1 — Foundation Layer: Wavey Theme, Permissions, Radio Gate, UI Shell & SQLite
**Goal:** Build the Wavey visual theme system (`TRD-THEME-01`), onboarding/setup screens, hardware pre-flight checks, and SQLite session history persistence.

- **Key Tasks:**
  1. Author `res/values/colors.xml`, `dimens.xml`, `themes.xml`, and clean `strings.xml` implementing the exact Wavey palette (`#EB5A47` coral, `#FAF5EC` cream, `#D9D2F5`/`#B8D9FA`/`#BBE5C8`/`#F7C6DB`/`#FBE29D`/`#F9C9A3`/`#B2E4DF` pastel cards, `20dp`/`28dp` pill radii, Edge-to-Edge insets), plus `<vector>` drawables (`ic_wavey_mascot.xml`, `bg_wavey_onboarding.xml`, `ic_card_eyes.xml`, `ic_dj_crown.xml`, `<= 15 KB` total).
  2. Implement `util/Constants.kt`, `util/HashUtils.kt` (SHA-256), `util/PermissionHelper.kt` (`TRD-PERM-01..02`), and `util/RadioCheckHelper.kt` (`TRD-PERM-03`).
  3. Implement `data/TeamDbHelper.kt` (`DATABASE_VERSION = 1`, `PRAGMA foreign_keys = ON`, `GLOB '[0-9][0-9][0-9][0-9]'`, `ON DELETE CASCADE`, `onUpgrade()`), `data/SessionDao.kt` (live `peer_count` updates + `200`-row auto-prune), and `data/TrackCacheManager.kt` (`getCacheDir()/syncwave_tracks/`).
  4. Build `ui/SplashActivity.kt` (`01`/`02`), `ui/SetupActivity.kt` (`04` 2×3 `"Pick your setup"` grid), and `ui/MainShellActivity.kt` + `HomeFragment.kt` (`05` `"Hello <Name>"`, `"100% Sync Ready"`, 2×2 eye pastel cards, peeking `"Share Any App Live"`, `SessionHistoryAdapter` sheet, and persistent 4-tab `BottomNavigationView` `Home | Team | Studio | Profile` per `TRD-ARCH-05`).
- **Traces To:** `PRD-FR-01.*`, `PRD-FR-08.*`, `PRD-UX-01..02`, `PRD-UX-06`, `PRD-UX-09`, `TRD-ARCH-05`, `TRD-THEME-01`, `TRD-DB-01..03`, `TRD-SEC-02`
- **Exit Gate:** Pass `TC-DB-01`, `TC-DB-02`, `TC-SEC-03`, `TC-FUNC-01`, `TC-FUNC-02`, `TC-UI-04`.

---

### Phase 2 — C++17 NDK Real-Time Audio DSP & UDP Socket Core
**Goal:** Implement the zero-GC native audio engine (`libsyncwave_core.so`) for lowest CPU, RAM, and packet overhead.

- **Key Tasks:**
  1. Implement `cpp/LockFreeRingBuffer.hpp` (`256 KB` SPSC lock-free circular RAM buffer, zero heap allocation after init).
  2. Implement `cpp/ImaAdpcmCodec.hpp/.cpp` encoding/decoding stereo `48 kHz` `960`-frame (`20 ms`) blocks into self-contained `992 B` UDP datagrams (`32 B` header with `predL/R`, `idxL/R`, `capture_ts_host_ms`, `rms_meta` + `960 B` interleaved nibbles, `TRD-PROT-06`, `TRD-AUDIO-10`).
  3. Implement `cpp/JitterClockResampler.cpp` (`|err| <= 3 ms` pass-through, `3–20 ms` 0.5% micro-resampling, `> 25 ms` fast align + fade PLC, `TRD-SYNC-05`).
  4. Implement `cpp/OboePlaybackEngine.cpp` (`AAudio` low-latency `API 27+` with OpenSL ES `API 26` fallback, `setSampleRate(48000)` + `SampleRateConversionQuality::Medium` for `44.1 kHz` HALs).
  5. Implement `cpp/UdpStreamSocket.cpp` (POSIX UDP `45454`: binary `PING`/`PONG`, TX/RX audio frames, and Anchor zero-decode relay stub).
  6. Implement `cpp/native_bridge.cpp` + `audio/NativeAudioBridge.kt` using direct `ByteBuffer` zero-copy JNI calls.
- **Traces To:** `PRD-OBJ-06`, `PRD-FR-09.4`, `TRD-ARCH-02`, `TRD-SYNC-05`, `TRD-AUDIO-10`, `TRD-PROT-06`
- **Exit Gate:** Native GoogleTest / JNI unit suite passes `TC-ADPCM-01` (`SNR > 36 dB`, `0` audio-thread allocations, `5%` packet-drop recovery).

---

### Phase 3 — Offline Mesh Transport & P2P Clock Synchronization
**Goal:** Establish offline Wi-Fi Direct discovery, room security, TCP control framing, and 5-sample clock sync.

- **Key Tasks:**
  1. Define `mesh/MeshTransport.kt` (`TRD-ARCH-03`) and implement `mesh/WifiDirectSocketTransport.kt` (`WifiP2pManager.createGroup()` at `192.168.49.1`, 3-stage discovery: DNS-SD `_syncwave._udp` 6s -> `discoverPeers()` `SW_XXXX_` fallback -> `Nearby`, `ContextCompat.RECEIVER_EXPORTED` per `TRD-PERM-04`, TCP port `45455`, `15 s` discovery & `3 s` handshake timeouts, `MAX_PEERS = 8`).
  2. Implement `mesh/NearbyConnectionsTransport.kt` as secondary fallback behind `MeshTransport` (`SRS-2.6`).
  3. Implement `model/ControlPacket.kt` + `mesh/SyncWaveMeshManager.kt` (`HANDSHAKE` SHA-256 token verification, `ERROR_REJECT`, `OUTPUT_UPDATE`, `SESSION_ENDED`).
  4. Implement `sync/ClockSyncProtocol.kt` (5-sample `PING`/`PONG` burst, min-RTT filter, $\theta = T_{\text{peer}} - T_{\text{host}}$, $T_{\text{virtual}} = \text{elapsedRealtime}() - \theta$, `30 s`/`60 s` periodic recalibration).
- **Traces To:** `PRD-FR-02.*`, `PRD-FR-03.*`, `PRD-FR-05.*`, `TRD-MESH-01..06`, `TRD-SYNC-01..04`, `TRD-PROT-01..02`, `TRD-SEC-01`
- **Exit Gate:** Pass `TC-SYNC-01`, `TC-SYNC-03`, `TC-PROT-01`, `TC-NET-01` (offline Airplane-mode Wi-Fi connect `<= 8 s`), `TC-SEC-01`.

---

### Phase 4 — Background Foreground Service & Local Audio File Sync (`Mode B`)
**Goal:** Complete background-resilient local `.mp3`/`.wav` file sharing, `MediaPlayer` scheduling, headset sensing, and UI studio.

- **Key Tasks:**
  1. Implement `service/SyncWaveCoreService.kt` (persistent notification, `PARTIAL_WAKE_LOCK`, `WIFI_MODE_FULL_LOW_LATENCY`, `AudioFocusRequest` for playback).
  2. Implement `audio/HeadsetStateReceiver.kt` (`ACTION_HEADSET_PLUG`, Bluetooth A2DP/HFP broadcasts registered via `RECEIVER_EXPORTED` per `TRD-PERM-04`, `AudioDeviceCallback` -> `OUTPUT_UPDATE` `< 500 ms`).
  3. Implement `audio/LocalPlayerController.kt`, `audio/PlaybackScheduler.kt` (`PLAY_LEAD_TIME_MS = 1200L`, `SEEK_CLOSEST`, `Handler` + sub-3ms spin trigger), and `audio/WaveformExtractor.kt` (`float[128]` peaks, zero `RECORD_AUDIO`).
  4. Build the remaining Wavey XML screens inside `MainShellActivity` + `MemberJoinActivity`: `ui/MemberJoinActivity.kt` (`03` Wavey + `"Connect Mesh"`), `ui/TeamFragment.kt` (`06` 2×3 pastel eye `PeerListAdapter` + `07` `AudioBufferFragment` `"Connected Peers"` list), `ui/StudioFragment.kt` (`08` coral delay header, `WaveformView`, `[-10, +10 ms]` slider + `±200ms BT` chip), and `ui/ProfileFragment.kt` (`09` avatar, stat pills, badges, `Mesh settings` / `Device settings` / `Notifications`).
- **Traces To:** `PRD-FR-04.*`, `PRD-FR-06.*`, `PRD-FR-07.*`, `PRD-UX-03..08`, `TRD-ARCH-05`, `TRD-PERM-04`, `TRD-AUDIO-01..09`, `TRD-BG-01..03`
- **Exit Gate:** Pass `TC-FUNC-03..06`, `TC-NET-02..03`, `TC-SYNC-02` (`<= 25 ms` skew), `TC-AUDIO-01..03`, `TC-SEC-02`, `TC-UI-01..03`, `TC-ARCH-01`, `TC-DB-03`.

---

### Phase 5 — Universal Live System Audio Capture & Auto-Detection (`Mode A`)
**Goal:** Add the universal OS capture core (`API 29+`) supporting YouTube, Instagram, WhatsApp media/voice notes, and any active media player while running in the background.

- **Key Tasks:**
  1. Implement `cap/UniversalCaptureEngine.kt` (`MediaProjection` + `AudioPlaybackCaptureConfiguration` for `USAGE_MEDIA`, `USAGE_GAME`, `USAGE_UNKNOWN`, `excludeUid(Process.myUid())`, enforcing Android 14 `startForeground(MEDIA_PROJECTION)` order prior to `getMediaProjection()`).
  2. Implement `cap/AudioSourceMonitor.kt` (`AudioPlaybackCallback` universal detector, `1,500 ms` silence standby `STREAM_SILENCE`, `2,000 ms` all-zero PCM detector `ERR_CAPTURE_BLOCKED_OS` for DRM/VoIP calls) + permission-free `service/MediaSessionTrackerService.kt` (`AudioManager.activePlaybackConfigurations` content classifier — zero `NotificationListenerService` for Google Play Protect compliance).
  3. Integrate non-focus-stealing Host capture in `SyncWaveCoreService.kt`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` onboarding prompt (`TRD-BG-04`), and live `rms_meta` waveform rendering in `WaveformView`.
- **Traces To:** `PRD-FR-09.*`, `PRD-FR-10.*`, `TRD-CAP-01..04`, `TRD-BG-01..04`
- **Exit Gate:** Pass `TC-LIVE-01` (YouTube → Instagram → WhatsApp sequential detection), `TC-LIVE-02` (`<= 25 ms` Member-to-Member skew), `TC-LIVE-03`, `TC-LIVE-04`.

---

### Phase 6 — Fixed-Anchor `DJ_TOKEN` Broadcaster Handoff & C++ Zero-Decode Relay
**Goal:** Enable any Member to take over audio playback/broadcast in `<= 150 ms` under Host Tap-to-Approve default policy without dropping Wi-Fi Direct or resetting clocks.

- **Key Tasks:**
  1. Implement `mesh/DjTokenManager.kt` (`REQUIRE_APPROVAL = true` default, `10 s` expiry timer, `"Open DJ"` Host toggle, `"Reclaim DJ"` override, automatic token reclaim on DJ dropout, Anchor-exit `SESSION_ENDED` stop, and `PARKED-01` interface placeholder).
  2. Wire `TRD-PROT-07` JSON messages (`DJ_REQUEST`, `DJ_DECISION`, `DJ_CHANGED`, `DJ_REVOKE`) and Anchor clock timestamp translation ($T_{\text{capture\_anchor}} = \text{elapsedRealtime}_{\text{DJ}}() - \theta_{\text{DJ}}$).
  3. Enable `UdpStreamSocket.cpp` Anchor zero-decode UDP relay mode (validating both `src_ip == activeDjIp` and `stream_id == activeStreamId` -> raw `sendto` forward to all listeners + copy to Anchor `LockFreeRingBuffer`).
  4. Handle dynamic Member `SyncWaveCoreService` FGS promotion (`mediaPlayback` -> `mediaProjection|mediaPlayback`) upon acquiring `DJ_TOKEN` (requesting fresh Android 14 single-use `MediaProjection` consent and calling `mediaProjection.stop()` on `DJ_REVOKE` per `TRD-DJ-04`), plus UI banners/buttons in `TeamFragment` & `StudioFragment`.
- **Traces To:** `PRD-FR-11.*`, `TRD-DJ-01..05`, `TRD-PROT-07`, `AMB-12`, `PARKED-01`
- **Exit Gate:** Pass `TC-DJ-01`, `TC-DJ-02`, `TC-DJ-03`, `TC-DJ-04`.

---

### Phase 7 — Profiling, Footprint Hardening & Full QA Regression
**Goal:** Verify compute, RAM, APK size, battery/screen-off endurance, and run all `39` test cases (`TC-*`) end-to-end.

- **Key Tasks:**
  1. Tune `app/proguard-rules.pro` with explicit `-keep` rules for JNI `NativeAudioBridge`, `SyncWaveCoreService`, `HeadsetStateReceiver`, `TeamDbHelper`, and `ControlPacket` fields; strip verbose debug logs (`assumenosideeffects` on `android.util.Log.d/v`) in release.
  2. Run Android Studio APK Analyzer on `assembleRelease`: verify `arm64-v8a` APK `<= 5.0 MB`, `res/drawable/ic_wavey_*.xml` `<= 15 KB` (`TC-UI-04`), and merged `AndroidManifest.xml` contains zero `INTERNET` permission (`TRD-SEC-03`).
  3. Profile `SyncWaveCoreService` under live 48 kHz streaming via Android Studio Profiler & `adb shell dumpsys meminfo com.syncwave.app`: verify PSS/RSS `<= 40 MB`, CPU `<= 6%`, `0 B` live disk writes (`TC-RES-01`, `TC-RES-02`).
  4. Execute `60-minute` screen-off endurance soak (`TC-BG-01`) across >= 2 OEM Android devices (e.g., Pixel/AOSP + MIUI/OneUI) and `44.1 kHz` HAL check (`TC-AUDIO-03`).
  5. Complete full 39-case regression sign-off against [TRACEABILITY_MATRIX.md](./TRACEABILITY_MATRIX.md).
- **Traces To:** `PRD-NFR-01..10`, `TRD-NFR-01..08`, all `TC-*`
- **Exit Gate:** `39/39` `TC-*` tests PASS; all quantitative SLAs verified.

---

### Phase 8 — Release Keystore Signing, GitHub Actions CI/CD & Final `.apk` Release
**Goal:** Automate repeatable verification and cryptographically signed final `.apk` generation directly via GitHub Actions.

#### 8.1 Release Keystore Setup (One-Time Local Security Step)
1. Generate a dedicated release signing keystore **outside** the repository directory:
   ```bash
   keytool -genkeypair -v -keystore syncwave-release.jks \
     -keyalg RSA -keysize 2048 -validity 10000 -alias syncwave-key
   ```
2. **NEVER commit `syncwave-release.jks` or `keystore.properties` to Git.** Encode the keystore to Base64 locally:
   - Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("syncwave-release.jks")) | Set-Clipboard`
   - Linux/macOS: `base64 -w 0 syncwave-release.jks`
3. Add four encrypted **Repository Secrets** in GitHub (`Settings -> Secrets and variables -> Actions`):
   - `SIGNING_KEYSTORE_BASE64`
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS` (`syncwave-key`)
   - `KEY_PASSWORD`

#### 8.2 Gradle Release Signing Block (`app/build.gradle.kts`)
Configure `signingConfigs.create("release")` to read `System.getenv("SIGNING_STORE_FILE")` / `SIGNING_STORE_PASSWORD` / `SIGNING_KEY_ALIAS` / `SIGNING_KEY_PASSWORD` (with local `keystore.properties` fallback), enabling `isV1SigningEnabled = true` and `isV2SigningEnabled = true` (`v2`/`v3` APK Signature Scheme).

#### 8.3 GitHub Actions Workflow (`.github/workflows/android-ci-release.yml`)
Create `.github/workflows/android-ci-release.yml` with two jobs:

```yaml
name: SyncWave Android CI & Signed APK Release

on:
  push:
    branches: [ main, develop ]
    tags: [ 'v*.*.*' ]
  pull_request:
    branches: [ main, develop ]
  workflow_dispatch:

jobs:
  ci-verify:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout repository
        uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
          cache: gradle

      - name: Setup Android SDK & NDK
        uses: android-actions/setup-android@v3

      - name: Install NDK & CMake
        run: sdkmanager "ndk;26.3.11579264" "cmake;3.22.1"

      - name: Grant Gradle Wrapper Execute Permission
        run: chmod +x gradlew

      - name: Run C++ Native Host Unit Tests (TC-ADPCM-01)
        run: |
          cmake -S app/src/main/cpp -B build-host-tests -DBUILD_HOST_TESTS=ON
          cmake --build build-host-tests --parallel
          ctest --test-dir build-host-tests --output-on-failure

      - name: Run JVM Unit Tests & Lint
        run: ./gradlew testDebugUnitTest lintDebug

      - name: Build Debug APK
        run: ./gradlew assembleDebug

      - name: Upload Debug APK Artifact
        uses: actions/upload-artifact@v4
        with:
          name: syncwave-debug-apk
          path: app/build/outputs/apk/debug/*.apk

  build-signed-release-apk:
    needs: ci-verify
    if: startsWith(github.ref, 'refs/tags/v') || github.event_name == 'workflow_dispatch'
    runs-on: ubuntu-latest
    permissions:
      contents: write
    steps:
      - name: Checkout repository
        uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
          cache: gradle

      - name: Accept Android Licenses & Install SDK, NDK, and CMake
        run: |
          yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses > /dev/null || true
          "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platform-tools" "platforms;android-34" "build-tools;34.0.0" "ndk;28.2.13676358" "cmake;3.22.1"

      - name: Setup Gradle 8.9
        uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '8.9'

      - name: Decode Release Keystore
        env:
          KEYSTORE_B64: ${{ secrets.SIGNING_KEYSTORE_BASE64 }}
        run: echo "$KEYSTORE_B64" | base64 --decode > "${{ runner.temp }}/release.jks"

      - name: Build Signed Release APK (R8 + ABI Splits)
        env:
          SIGNING_STORE_FILE: ${{ runner.temp }}/release.jks
          SIGNING_STORE_PASSWORD: ${{ secrets.KEYSTORE_PASSWORD }}
          SIGNING_KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
          SIGNING_KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
        run: gradle assembleRelease

      - name: Verify APK Signature & Footprint Budget (<= 5 MB arm64)
        run: |
          set -euo pipefail
          APKSIGNER=$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -n 1)
          UNSIGNED=$(find app/build/outputs/apk/release -name "*-unsigned.apk" || true)
          if [ -n "$UNSIGNED" ]; then
            echo "ERROR: Unsigned APK found: $UNSIGNED"
            exit 1
          fi
          while IFS= read -r apk; do
            echo "Verifying $apk"
            "$APKSIGNER" verify --verbose "$apk"
          done < <(find app/build/outputs/apk/release -name "*-release.apk")
          ARM64_APK=$(find app/build/outputs/apk/release -name "*arm64-v8a*-release.apk" | head -n 1)
          if [ -z "$ARM64_APK" ]; then
            echo "ERROR: arm64-v8a release APK not found!"
            exit 1
          fi
          SIZE_BYTES=$(stat -c%s "$ARM64_APK")
          echo "arm64-v8a APK size: $SIZE_BYTES bytes"
          if [ "$SIZE_BYTES" -gt 5242880 ]; then
            echo "ERROR: arm64-v8a APK exceeds 5.0 MB budget ($SIZE_BYTES bytes)"
            exit 1
          fi

      - name: Generate SHA-256 Checksums
        run: |
          cd app/build/outputs/apk/release
          sha256sum *-release.apk > SHA256SUMS.txt

      - name: Shred Temporary Keystore
        if: always()
        run: rm -f "${{ runner.temp }}/release.jks"

      - name: Upload Signed Release APKs as Artifact
        uses: actions/upload-artifact@v4
        with:
          name: syncwave-release-apks
          path: |
            app/build/outputs/apk/release/*-release.apk
            app/build/outputs/apk/release/SHA256SUMS.txt

      - name: Publish GitHub Release
        if: startsWith(github.ref, 'refs/tags/v')
        uses: softprops/action-gh-release@v2
        with:
          files: |
            app/build/outputs/apk/release/*-release.apk
            app/build/outputs/apk/release/SHA256SUMS.txt
          generate_release_notes: true
```

#### 8.4 Final Release, Empirical Benchmark & IzzyOnDroid Verification Checklist (`v3.5.0` / `CR-2026-017`)
1. Commit all QA remediation phases (`DEF-01`–`DEF-18`), push to `main`, and verify `ci-verify` (`cmake`/`ctest`, `gradle testDebugUnitTest lintDebug`, `assembleDebug`, and `llvm-readelf` 16 KB alignment check on all `arm64-v8a` `.so` files) passes green on GitHub Actions.
2. Tag and push `v3.5.0` to trigger `build-signed-release-apk` (`arm64-v8a <= 5.0 MB`, `armeabi-v7a`, `x86_64`, `universal`, `SHA256SUMS.txt`).
3. Confirm physical two-phone empirical benchmarks (`docs/BENCHMARKS.md`) and submit to IzzyOnDroid / F-Droid.

---

## 3. Multi-Phase Completeness Roadmap (`v3.0.1` → `v3.5.0`)

- **Phase 1 (`v3.0.1` — Implemented):** In-app Connection Diagnostics (`LanMeshTransport.getDiagnosticsSnapshot()`, `SyncWaveMeshManager.getDiagnosticsReport()`, `WaveyDialogs.showDiagnostics`) + Host Peer Inspector & Remove Peer (`kickPeer`).
- **Phase 2 (`v3.1.0` — Implemented):** `ECDH P-256` + `HMAC-SHA256` challenge-response + `HKDF-SHA256` + C++17/Kotlin `ChaCha20-Poly1305` wire encryption (`FRAME_ENC` + `UDP v3`) + Host Member Admission (`Ask Host`/`Open`/`Key Locked`) + `LICENSE` (`Apache-2.0`) + `SECURITY.md` + `docs/WIRE_PROTOCOL.md`.
- **Phase 3 (`v3.2.0` — Implemented):** JNI `JitterClockResampler` / `UdpStreamSocket` live atomic telemetry (`nativeGetSyncTelemetry`), closed-loop `POSITION_HEARTBEAT` + `PlaybackParams` drift control (`LocalSyncDriftMath`), and `SyncBenchmarkActivity` (`15s`/`60s` runner + Markdown & `FileProvider` CSV export) documented in [BENCHMARKS.md](./BENCHMARKS.md).
- **Phase 4 (`v3.3.0` — Implemented):** Unencrypted Opt-In HTTP Browser Audio Sidecar (`HttpAudioSidecarServer` `:45457`), Quick Settings Tile (`SyncWaveTileService`), and Home Widget (`SyncWaveWidgetProvider`), verified via `Phase4SidecarAndSystemUiTest`.
- **Phase 5 (`v3.4.0` — Implemented):** Root `README.md`, `THIRD_PARTY_LICENSES.md`, `CONTRIBUTING.md`, `.github/ISSUE_TEMPLATE/`, `fastlane/metadata/android/en-US/`, and `dependenciesInfo { includeInApk = false }` F-Droid / IzzyOnDroid packaging.
- **Phase 6 (`v3.5.0` — QA Hardening Implemented):** Remediated all 18 QA defects (`DEF-01`–`DEF-18`) — 16 KB ELF alignment (`NDK r28c` + `Oboe 1.9.3`), pre-auth allowlist, monotonic UDP `streamId`, cellular-only readiness guard, rotation & executor cleanup, synchronous `SESSION_ENDED` flush, `BottomNav` fix, streamlined onboarding, distinct Home card icons, `DiffUtil` adapters, and accessibility/i18n cleanup.
- **Phase 7 (`v3.6.0` — UX & Handoff Implemented):** KISS plain-language copy & collapsible settings drawers across Room/Player/Profile/Tour/Manual, Receiver Connected Room card + Host `ROOM_ROSTER` broadcast + `MainShellActivity` state seeding, full multi-device DJ/song relay & C++ SPSC ring flush on stream switch, and `MediaCodec` PCM `WaveformExtractor` + auto-gain Bezier `WaveformView`.
- **Phase 8 (`v3.7.0` — Completed):** Gradle `8.9` wrapper scripts/properties, F-Droid `dependenciesInfo` disabled, `docs/BENCHMARKS.md` capture matrix, and roadmap baselines (`STRATEGIC_ROADMAP.md`, `IMPLEMENTATION_CHECKLIST.md`, `OPUS_INTEGRATION_PLAN.md`).
- **Phase 9 (`v3.8.0` — Implemented):** OS blocked-capture detection + dismissible Player banner & Sync Speed Check telemetry (`9.1`), Xiaomi/Samsung/Vivo/Oppo/Huawei/OnePlus OEM battery warning banner in `HomeFragment` & `ProfileFragment` / Host preflight + `UserManualActivity` brand guides (`9.2`), `ConnectivityManager` Wi-Fi monitoring + 3-attempt exponential backoff (`1s → 3s → 7s`) walk-out auto-rejoin & fast clock resync + `"Reconnecting…"` UI state (`9.3`), and `AdaptiveJitterController` packet-loss/RTT window monitoring with dynamic jitter cushion (`35–120 ms`) + `5 GHz → 2.4 GHz → Hotspot` fallback guidance (`9.4`), verified via `Phase9ReliabilityTest`.
- **Phase 10 (`v3.9.0` — Implemented):** Statically linked `libopus v1.5.2` VBR (`64/96/128/160 kbps`) encoder/decoder + RFC 6716 PLC over AEAD UDP `0x33` preserving default IMA ADPCM compatibility (`10.1`), C++ `OboePlaybackEngine` & `LocalPlayerController` Stereo Zone Roles (`BOOST`/`LEFT`/`RIGHT`/`MONO`) with `TYPE_ZONE_ROLE` & `"Test Stereo"` tone sweep (`10.2`), on-demand `RECORD_AUDIO` Pass-the-Mic (`MicCaptureEngine` + `VoiceDspProcessor` VAD/AGC + PTT/Hands-Free controls) reusing `DJ_TOKEN` (`10.3`), and 13-metric Sync Speed Check codec/SNR/latency telemetry (`10.4`), verified via C++ `SyncWaveCoreTests` + `Phase10AudioQualityTest`.
- **Phase 11 (`v4.0.0` — Implemented):** C++ LFM `1–4 kHz` chirp synthesis & coarse-to-fine matched-filter cross-correlation (`CalibrationChirp.hpp/.cpp`) with noise rejection (`confidence >= 4.5x`) and `AcousticCalibrationEngine` (`11.1`), non-destructive SQLite `TeamDbHelper` v2 `device_audio_profiles` table (`DeviceAudioProfile`) with JSON import/export & room sharing (`11.2`), detailed `SPEAKER` / `WIRED_HEADSET` / `BLUETOOTH_A2DP` / `TWS_EARBUDS` auto-detection (`HeadsetStateReceiver`) + `±5 ms` fine-tune slider (`11.3`), Silent-Disco privacy speaker mute (`0.0f` gain until headphones attach) & tight headphone optimization (`11.4`), and `CalibrationScopeView` oscilloscope + A–F acoustic sync grading (`11.5`), verified via C++ `SyncWaveCoreTests` + `Phase11AcousticAndSilentDiscoTest`.
- **Phase 12 (`v4.1.0` — Implemented):** Zero-internet APK self-hosting via `ApkShareManager` & extended `HttpAudioSidecarServer` (`:45457/get`, `/get/apk` with HTTP `206` Range resume, `/get/sha256`, `/get/status.json`) preferring extracted ABI APKs or the Host's live `sourceDir` without exceeding the 5 MB release APK limit (`12.1` & `12.3`), Coral-accented `"Invite Friend (No App Needed)"` QR (`RoomQrCodec.generateInviteQrBitmap`), offline HTML install page + `syncwave://join` deep link in `SplashActivity` & `MemberJoinActivity` (`12.2`), and live Host download progress bar, spring join celebration, and privacy-safe `via_invite` referral counter (`12.4`), verified via `Phase12OfflineViralityTest`.
- **Phase 13 (`v4.2.0` — Signed Release Published):** Bumped `versionCode = 23` / `versionName = "4.2.0"`, polished root `README.md`, added [`docs/TROUBLESHOOTING.md`](./TROUBLESHOOTING.md), documented API/protocol versioning in [`docs/WIRE_PROTOCOL.md`](./WIRE_PROTOCOL.md), updated F-Droid/IzzyOnDroid metadata (`metadata/com.syncwave.app.yml`) & Fastlane listing (`changelogs/23.txt`), added community templates (`feature_request.md`, `config.yml`, `RELEASE_NOTES_v4.2.0.md`), and published signed `v4.2.0`.
- **Field Stabilization (`v4.2.1` / `Build 24` — Current Signed Release):** Added self avatar/name chip & `"avatar_id"` roster sync across peers, non-repeating Xiaomi/OEM battery acknowledgment (`PREF_OEM_BATTERY_ACKNOWLEDGED`), immediate DJ approval banner clearing + preserved QR across tabs, removed Prev/Next in favor of dynamic Play/Pause + Stop (`TYPE_PAUSE_ALL_REQUEST` / `DECISION`), unified Activity-hosted launchers (`MainShellActivity`), and atomic `Recent Rooms` / Profile / `Clear All` teardown (`IssueFixesRegressionTest` + `Phase13ReleaseReadinessTest`; `arm64-v8a` APK = `4,153,529` B).
