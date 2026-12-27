# TaalMesh v3.7.0 → v4.2.1 Implementation Checklist

**Base Version:** v3.6.0  
**Current Release:** v4.2.1 (`Build 24`)  
**Start Date:** 2026-12-21  
**Status:** 🟢 Code Complete & Signed Releases Published (`v4.2.0` / `v4.2.1`; Physical Hardware Captures Pending)

---

## Legend
- ✅ Completed
- 🟡 In Progress
- ⏳ Not Started
- ⚠️ Blocked
- 🔍 Needs Review

---

## Phase 8: v3.7.0 — Foundation & Proof

### 8.1 Root Gradle Wrapper Setup
- [x] ✅ Verify `gradlew`, `gradlew.bat` exist
- [x] ✅ Align `gradle/wrapper/gradle-wrapper.properties` to Gradle 8.9
- [ ] ⏳ Add `gradle/wrapper/gradle-wrapper.jar` (omitted intentionally per F-Droid policy)
- [x] ✅ Verify clean CI debug build & signed APK builds (v3.6.0 tag verified)
- [x] ✅ Update `CONTRIBUTING.md` build documentation (NDK 28.2.13676358 + Gradle 8.9)

### 8.2 Benchmarking Infrastructure
- [x] ✅ Create comprehensive `docs/BENCHMARKS.md` template
- [x] ✅ Add mixed-OEM 5+ device test matrix structure
- [x] ✅ Implement automated benchmark CSV export (incl. `effective_jitter_ms`)
- [x] ✅ Add Audacity dual-mic waveform proof guide

### 8.3 Demo Assets
- [x] ✅ Add `docs/demos/README.md` shot list & `ffmpeg` GIF recipe
- [ ] ⏳ Record 20-30s demo video & create animated GIF on physical phones
- [ ] ⏳ Embed recorded media in `README.md`

### 8.4 Distribution Prep
- [x] ✅ Verify `dependenciesInfo` disabled
- [x] ✅ Create IzzyOnDroid / F-Droid metadata recipe (`metadata/com.syncwave.app.yml`)
- [x] ✅ Verify `fastlane/metadata/android/en-US/` store structure

**Progress:** 80% (12/15 prep/infra tasks done; 3 physical-capture/wrapper items deferred/optional)

---

## Phase 9: v3.8.0 — Reliability & Multi-Brand Survival

### 9.1 Silent-Capture Detection Enhancement
- [x] ✅ Enhanced AudioSourceMonitor with duration tracking
- [x] ✅ Created UI banner layout for blocked capture
- [x] ✅ Integrate banner in MainShellActivity/StudioFragment
- [x] ✅ Add detection telemetry

### 9.2 OEM Battery Survival Shield
- [x] ✅ Created OemBatteryHelper.kt with OEM detection
- [x] ✅ Created UI banner layout for OEM warnings
- [x] ✅ Created ReliabilityBannerManager.kt
- [x] ✅ Integrate with Home UI, Profile & Host battery flow
- [x] ✅ Add OEM-specific battery optimization guides (`UserManualActivity` Section 7)
- [x] ✅ Add partial WakeLock for active rooms (already exists)
- [x] ✅ WIFI_MODE_FULL_LOW_LATENCY already implemented

### 9.3 Walk-Out / Auto-Rejoin
- [x] ✅ Wi-Fi connection state monitoring
- [x] ✅ Automatic reconnection logic (3 retries)
- [x] ✅ Fast clock re-sync (<2s)
- [x] ✅ "Reconnecting..." UI state
- [ ] ⏳ Stress test: walk to another room

### 9.4 Connection Stability
- [x] ✅ Exponential backoff for retries
- [x] ✅ Network quality indicators
- [x] ✅ Fallback cascade (5 GHz -> 2.4 GHz -> Hotspot band detection & UI fallback prompt)
- [x] ✅ Packet loss statistics
- [x] ✅ Jitter buffer auto-adjustment

**Progress:** 95% (20/21 code & guide tasks; 1 physical walk-out stress test remaining)

---

## Phase 10: v3.9.0 — Audio Quality & Spatial Roles

### 10.1 Opus Codec Integration
- [x] ✅ Integrated static `libopus v1.5.2` (reproducible `third_party/opus` or `FetchContent`, `-Os --gc-sections`, 16 KB ELF aligned)
- [x] ✅ Created `OpusCodec.hpp` and implemented `OpusCodec.cpp` (`opus_encoder_create`, `opus_decode`, VBR)
- [x] ✅ Updated `CMakeLists.txt` (`BUILD_HOST_TESTS` + Android NDK)
- [x] ✅ Implemented AEAD UDP `0x33` encoder/decoder wrapper & RFC 6716 PLC (`UdpStreamSocket.cpp`)
- [x] ✅ Added codec & bitrate selection UI (`64/96/128/160 kbps`, ADPCM default) in Profile
- [ ] ⏳ Blind A/B listening check across 2+ physical phones (`Opus 128 kbps` vs `ADPCM`)

### 10.2 Stereo Zone Roles
- [x] ✅ Added `SpatialZoneRole` enum (`BOOST`/`LEFT`/`RIGHT`/`MONO`)
- [x] ✅ Channel routing in C++ `OboePlaybackEngine` & `LocalPlayerController`
- [x] ✅ Role assignment UI in Host peer sheet & Profile + `TYPE_ZONE_ROLE` wire sync
- [x] ✅ Visual indicators (`[L]`/`[R]`/`[M]` badges on peer cards)
- [x] ✅ Added `"Test Stereo"` L-R calibration sweep button (`nativePlayStereoTestTone`)
- [x] ✅ Persisted role preferences in `SharedPreferences`

### 10.3 Pass the Mic Mode
- [x] ✅ Reused `DJ_TOKEN` mechanism for authorized Mic broadcast
- [x] ✅ On-demand `RECORD_AUDIO` + Foreground `microphone` service support
- [x] ✅ Low-latency 48 kHz Mic -> UDP pipeline (`MicCaptureEngine.kt`)
- [x] ✅ Hold-to-Speak PTT button & Hands-Free filter chip in Studio
- [x] ✅ Voice Activity Detection (VAD) + Automatic Gain Control (AGC) in `VoiceDspProcessor.kt`

### 10.4 Audio Quality Telemetry
- [x] ✅ Extended `NativeAudioBridge.nativeGetSyncTelemetry()` (13 metrics)
- [x] ✅ Live codec bitrate, signal clarity (SNR dB), zone role & latency breakdown in Sync Speed Check

**Progress:** 96% (22/23 tasks — only subjective 2-phone A/B hardware listening test pending)

---

## Phase 11: v4.0.0 — Acoustic Sync & Silent Disco

### 11.1 Mic-Based Acoustic Auto-Calibration
- [x] ✅ Designed Hann-tapered `1-4 kHz` LFM chirp signal
- [x] ✅ Implemented chirp generator (`cpp/CalibrationChirp.cpp`)
- [x] ✅ Coarse-to-fine cross-correlation peak detection
- [x] ✅ Created `AcousticCalibrationEngine.kt` with noise rejection
- [x] ✅ Calibration flow (`TYPE_CALIBRATION_CHIRP` + capture engine)
- [x] ✅ Manual calibration trigger in Setup & Studio Timing Drawer
- [x] ✅ Opt-in auto-calibration flag on join (`PREF_AUTO_CALIBRATE_JOIN`)

### 11.2 Per-Device Offset Profiles
- [x] ✅ Created `DeviceAudioProfile` data class
- [x] ✅ SQLite `device_audio_profiles` table (`TeamDbHelper v2`)
- [x] ✅ Stored by `Build.MODEL` + detailed output type
- [x] ✅ Device profile editor UI (`WaveyDialogs.showAcousticCalibrationDialog`)
- [x] ✅ JSON import/export (`SessionDao`)

### 11.3 Output Type Profiles
- [x] ✅ Detect output type (`Speaker`/`Wired`/`BT A2DP`/`TWS Earbuds`)
- [x] ✅ Auto-apply saved offsets on output changes (`HeadsetStateReceiver`)
- [x] ✅ Added `±5 ms` fine-tune slider
- [x] ✅ Preset management UI in Profile & Calibration dialog
- [x] ✅ Room profile sharing (`TYPE_CALIBRATION_PROFILE`)

### 11.4 Silent-Disco Mode
- [x] ✅ Dedicated Silent Disco toggle (`Profile` + `Studio`)
- [x] ✅ Wired headphone jitter tightening & BT/TWS baseline offsets
- [x] ✅ Headphone detection & auto-unmute
- [x] ✅ Privacy mode (`0.0f` speaker mute when speakers active)
- [x] ✅ Calm lavender Silent Disco privacy banner styling
- [x] ✅ Setup integration (`SetupActivity`)

### 11.5 Acoustic Sync Verification
- [ ] ⏳ Dual-phone physical acoustic hardware test
- [x] ✅ `CalibrationScopeView` oscilloscope visualization
- [x] ✅ Alignment verification & Sync Speed Check integration
- [x] ✅ Sync quality score (`A`/`B`/`C`/`D`/`F` via `AcousticGrade`)

**Progress:** 97% (27/28 tasks — only physical 2-phone acoustic field verification remaining)

---

## Phase 12: v4.1.0 — Offline Virality

### 12.1 APK Self-Hosting Server
- [x] ✅ Extend `HttpAudioSidecarServer` with `/get`, `/get/apk`, `/get/sha256`, `/get/status.json`
- [x] ✅ Serve extracted `assets/apks/` or live Host installed APK (`ApkShareManager`)
- [x] ✅ ABI-specific selection (`User-Agent` & `?abi=`) + HTTP `206 Range`
- [x] ✅ Real-time download progress tracking (`ApkDownloadProgress`)
- [x] ✅ SHA-256 integrity verification (`X-TaalMesh-Sha256` & HTML card)
- [x] ✅ Loopback browser APK download verification (`Phase12OfflineViralityTest`)

### 12.2 Invite Friend QR Code
- [x] ✅ Distinct Coral-ink "Invite Friend (No App Needed)" QR (`generateInviteQrBitmap`)
- [x] ✅ Encode `http://<host-ip>:45457/get`
- [x] ✅ Self-contained offline landing page HTML (`buildInviteHtmlPage`)
- [x] ✅ 3-step Android unknown-apps installation guide
- [x] ✅ `"Downloaded? Open TaalMesh"` button (`syncwave://join` deep link in `SplashActivity` + `MemberJoinActivity`)

### 12.3 APK Embedding & Build
- [x] ✅ Opt-in `assets/apks/` bundle & Gradle `stageOfflineShareApk` task
- [x] ✅ First-run extraction (`extractBundledApksIfNeeded`) + live installed APK zero-bloat fallback
- [x] ✅ Multi-ABI inspection (`inspectApkAbis`)
- [x] ✅ Online fallback to GitHub Releases (`GITHUB_LATEST_RELEASE_URL`)
- [x] ✅ Keep default `arm64-v8a` release APK strictly `< 5 MB`
- [x] ✅ Build process updated (`app/build.gradle.kts`)

### 12.4 Viral Loop UX
- [x] ✅ Prominent `"Invite Friend (No App Needed)"` button in Room card (`TeamFragment`)
- [x] ✅ Live download progress bar in `WaveyDialogs.showInviteFriendDialog`
- [x] ✅ Celebration spring animation when invited friend joins (`onInviteFriendJoined`)
- [x] ✅ `"Friends joined via invite"` session & device counters (`friendsJoinedViaInvite`)
- [x] ✅ Privacy-safe `via_invite` referral flag (`TYPE_HANDSHAKE_AUTH`, zero PII)
- [ ] ⏳ Physical 2-phone Chrome sideload `< 30s` stopwatch verification

**Progress:** 96% (23/24 tasks — only physical 2-phone Chrome sideload field test remaining)

---

## Phase 13: v4.2.0 — Category Leadership & Launch

### 13.1 Real Mixed-OEM Benchmarks
- [x] ✅ Recorded first physical Samsung (Host) ↔ Redmi `22041219I` (Xiaomi HyperOS Member) Wi-Fi telemetry & CSV snapshot in `docs/BENCHMARKS.md` (`15–18 ms` RTT, `0–7 ms` skew, `0.11%` cumulative loss across `7,382` RX frames, `129.29 MB` PSS)
- [ ] ⏳ Test remaining flagship / budget phones (Opus 128 kbps, Instant Hotspot, Local `.mp3`, Android 12–15 physical matrix)
- [ ] ⏳ Audacity waveform screenshots (`docs/demos/`)
- [x] ✅ Staged benchmark matrix in `docs/BENCHMARKS.md`
- [x] ✅ Added benchmark status badge in `README.md`

### 13.2 Documentation Polish
- [x] ✅ Updated `README.md` with full `v4.2.0` features & architecture Mermaid diagram
- [x] ✅ "How It Works" technical deep-dive
- [x] ✅ Troubleshooting & OEM setup guide (`docs/TROUBLESHOOTING.md`)
- [x] ✅ FAQ section (`docs/TROUBLESHOOTING.md`)
- [x] ✅ Protocol & API versioning matrix (`docs/WIRE_PROTOCOL.md` Section 7)

### 13.3 F-Droid & IzzyOnDroid
- [x] ✅ Reproducible build configuration (`dependenciesInfo = false`, offline `third_party/opus` prebuild)
- [ ] ⏳ Submit to IzzyOnDroid & F-Droid data repo
- [x] ✅ Updated `metadata/com.syncwave.app.yml` (`4.2.1` / `24`)
- [x] ✅ Updated Fastlane listing & `changelogs/23.txt` / `changelogs/24.txt`

### 13.4 Launch, Field Stabilization & Community Building
- [x] ✅ Release notes & launch copy (`docs/RELEASE_NOTES_v4.2.0.md`, `docs/RELEASE_NOTES_v4.2.1.md`)
- [x] ✅ `v4.2.1` Field Stabilization: Room user avatar/name badge, non-repeating Xiaomi OEM flow, DJ banner & QR preserve, single Pause/Stop + Host Pause-All approval, and unified `Recent Rooms` / Profile / `Clear All` teardown (`IssueFixesRegressionTest`)
- [x] ✅ Updated `CONTRIBUTING.md`, `feature_request.md`, `config.yml` & acknowledgments
- [ ] ⏳ Publish YouTube tabletop demo, Reddit/HN posts & GitHub Discussions announcement

**Progress:** 72% (13/18 codebase/docs/packaging items complete; physical field captures & external submissions pending)

---

## Overall Progress Summary

| Phase | Version | Tasks Complete | Tasks Total | Progress | Status |
|-------|---------|----------------|-------------|----------|--------|
| 8 | v3.7.0 | 12 | 15 | 80% | 🟢 Infra & Metadata Complete (Physical Demo Pending) |
| 9 | v3.8.0 | 20 | 21 | 95% | 🟢 Code Complete (Hardware Stress Pending) |
| 10 | v3.9.0 | 22 | 23 | 96% | 🟢 Code Complete (Physical A/B Check Pending) |
| 11 | v4.0.0 | 27 | 28 | 97% | 🟢 Code Complete (Physical 2-Phone Test Pending) |
| 12 | v4.1.0 | 23 | 24 | 96% | 🟢 Code Complete (Physical Sideload Pending) |
| 13 | v4.2.0 / v4.2.1 | 13 | 18 | 72% | 🟢 Release Docs, Metadata & Signed `v4.2.1` Published |
| **Total** | | **117** | **130** | **90%** | 🟢 **Engineering & Signed APK Releases Complete** |

---

## Completed Engineering Architecture Foundations

1. **Bundled `libopus v1.5.2` (Phase 10.1):** Statically compiled via CMake + offline F-Droid prebuild (`arm64-v8a` APK verified at `4,153,529` bytes, `16 KB` ELF aligned).
2. **Wi-Fi Low-Latency & OEM Shield (Phase 9):** `WIFI_MODE_FULL_LOW_LATENCY`, `PARTIAL_WAKE_LOCK`, non-repeating OEM guidance banner, and 3-attempt exponential walk-out auto-rejoin.
3. **LFM Chirp Acoustic Calibration (Phase 11):** `CalibrationChirp` `1–4 kHz` matched-filter peak detector, SQLite `v2` per-output profiles, and Silent-Disco speaker mute guard.
4. **Offline APK Self-Hosting (Phase 12):** `:45457/get` server with `206` Range resume, ABI matching, SHA-256 verification, Coral Invite QR, and `syncwave://join` deep link.

---

## Remaining Physical Hardware & Store Submission Steps

1. ⏳ Capture 2-phone walk-out rejoin & mixed-OEM Sync Speed Check CSVs (`docs/BENCHMARKS.md`)
2. ⏳ Perform blind 2-phone A/B listening check (`Opus 128 kbps` vs `ADPCM`)
3. ⏳ Verify physical dual-phone `< 5 ms` acoustic chirp alignment & Audacity waveform screenshots (`docs/demos/README.md`)
4. ⏳ Time physical 2-phone Chrome APK sideload (`< 30 s`) and submit `v4.2.1` to IzzyOnDroid / F-Droid Data

---

## Notes

- **Verified APK Size (`v4.2.1`):** `4,153,529` bytes (`~4.0 MB`) for `arm64-v8a` (well within the `5.0 MB` budget even with `libopus v1.5.2` bundled).
- **Target Hardware Matrix:** Xiaomi (HyperOS/MIUI), Samsung (OneUI), Pixel (AOSP), OnePlus/Redmi/Realme budget devices.
- **Automated Verification:** `TaalMeshCoreTests` (`ctest`) + `70` JVM/Robolectric unit tests (`gradle testDebugUnitTest lintDebug`).

---

**Last Updated:** 2026-12-26  
**Status:** Signed `v4.2.0` & `v4.2.1` released; awaiting multi-phone hardware field captures
