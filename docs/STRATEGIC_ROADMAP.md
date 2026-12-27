# TaalMesh Strategic Roadmap — Category Leadership Implementation

| Metadata           | Value                                          |
| ------------------ | ---------------------------------------------- |
| **Document ID**    | `SW-STRAT-001`                                 |
| **Version**        | `1.1.0`                                        |
| **Base Version**   | `v3.6.0`                                       |
| **Current / Release** | `v4.2.1` (`Build 24`)                       |
| **Status**         | Code & Signed Release Complete (Hardware Field Runs Pending) |
| **Last Updated**   | 2026-12-26                                     |

---

## Strategic Vision

**Position:** Offline Party Speaker & Silent Disco Mesh — Turn 2–8 Android phones into one echo-free speaker wall or synced headphone party. No Wi-Fi router, no internet, no accounts, no ads.

**Sector:** Offline, zero-router, multi-phone synchronized group listening — the open-source, zero-cloud alternative to AmpMe and commercial party-speaker meshes.

---

## Implementation Phases Overview

```mermaid
flowchart TD
    V36[v3.6.0 Base UX] --> V37[v3.7.0 Foundation]
    V37 --> V38[v3.8.0 Reliability]
    V38 --> V39[v3.9.0 Audio Quality]
    V39 --> V40[v4.0.0 Acoustic Sync]
    V40 --> V41[v4.1.0 Virality]
    V41 --> V42[v4.2.0 Category Leader]
    V42 --> V421[v4.2.1 Field UX & Lifecycle Fixes]
```

---

## Phase 8: v3.7.0 — Foundation & Proof (Weeks 1-2)

**Goal:** Establish credibility through empirical proof and ensure clean buildability for F-Droid/IzzyOnDroid submission.

### Tasks

#### 8.1 Root Gradle Wrapper Setup

- [x] Verify `gradlew`, `gradlew.bat` exist in repo root
- [ ] Add `gradle/wrapper/gradle-wrapper.jar` _(omitted intentionally per F-Droid reproducibility policy; see `CONTRIBUTING.md`)_
- [x] Add `gradle/wrapper/gradle-wrapper.properties` _(aligned to Gradle 8.9)_
- [x] Update `.gitignore` to exclude temporary build outputs while keeping wrapper scripts
- [x] Verify clean build: `gradle assembleRelease` / `gradle assembleDebug` (CI & signed `v4.2.0` / `v4.2.1` verified)
- [x] Document build instructions in `CONTRIBUTING.md`

#### 8.2 Benchmarking Infrastructure

- [x] Create `docs/BENCHMARKS.md` comprehensive template
- [x] Implement automated benchmark data collection (`SyncBenchmarkActivity` / `SyncBenchmarkRecorder`)
- [x] Add mixed-OEM test matrix structure (`docs/BENCHMARKS.md` Section 4)
- [x] Create benchmark CSV export enhancement (added `effective_jitter_ms`)
- [x] Add Audacity screenshot guide (`docs/demos/README.md` & `docs/BENCHMARKS.md` Section 5)

#### 8.3 Demo Assets

- [ ] Record 20-30s live demo video (table-top setup — hardware capture pending)
- [ ] Create animated GIF showing:
  - Side-by-side phones playing synchronized beat
  - QR code scanning to join
  - DJ_TOKEN handoff visual
- [x] Add demo capture script/guide to `docs/demos/README.md`
- [ ] Update README.md with embedded demo GIF after hardware recording

#### 8.4 Distribution Preparation

- [x] Verify `dependenciesInfo { includeInApk = false }`
- [x] Create IzzyOnDroid / F-Droid submission metadata (`metadata/com.syncwave.app.yml`)
- [x] Prepare F-Droid `fastlane/metadata/android/en-US/` structure
- [x] Generate Obtainium-compatible release tags (`v3.0.0`–`v4.2.1`)
- [x] Create SHA-256 checksums for releases (`SHA256SUMS.txt` automated in GitHub Actions)

**Traces To:** Strategic Move #5 (Proof & Distribution)  
**Exit Gate:** Clean build from scratch, demo video in README, IzzyOnDroid submission ready

---

## Phase 9: v3.8.0 — Reliability & Multi-Brand Survival (Weeks 3-4)

**Goal:** Make TaalMesh bulletproof across OEM-specific battery killers and real-world connectivity scenarios.

### Tasks

#### 9.1 Silent-Capture Detection Enhancement

- [x] Add zero-energy buffer detection in `UniversalCaptureEngine` & `AudioSourceMonitor`
- [x] Implement sustained silence (`1500 ms` standby / `2000 ms` OS-blocked threshold per `TRD-CAP`)
- [x] Create & integrate clear UI banner (`banner_capture_blocked.xml` + `ReliabilityBannerManager` in `StudioFragment`)
- [x] List compatible apps: YouTube, Browser, Local Files, Spotify, Instagram
- [x] Add detection telemetry to Sync Speed Check (`SyncBenchmarkActivity` + `SyncWaveMeshManager.captureBlockedCount`)

#### 9.2 OEM Background Survival Shield

- [x] Acquire `WifiManager.WIFI_MODE_FULL_LOW_LATENCY` (API 29+)
- [x] Implement partial `WakeLock` while room is live
- [x] Detect aggressive battery killers:
  - Xiaomi/HyperOS
  - Realme/ColorOS
  - Vivo/FunTouch
  - Samsung/OneUI
- [x] Create one-tap pre-flight prompt & Home banner (`HomeFragment` + `ProfileFragment` + `MainShellActivity`) with deep-link to settings
- [x] Add OEM-specific battery optimization guides (`UserManualActivity` Section 7)

#### 9.3 Walk-Out / Auto-Rejoin Catch-Up

- [x] Implement Wi-Fi connection state monitoring (`LocalNetworkHelper.startWifiMonitor`)
- [x] Add automatic reconnection logic (3 retry attempts via `LanMeshTransport.startJoiningFastReconnect`)
- [x] Implement fast clock re-sync (< 2s catch-up via immediate calibration burst)
- [x] Add "Reconnecting..." UI state (`TeamFragment`, `StudioFragment` & FGS notification)
- [ ] Test stress scenario: walk to another room and back _(logic tested in `Phase9ReliabilityTest`; physical multi-room test pending hardware)_
- [x] Add connection resilience metrics to Sync Speed Check (`Auto-rejoins`, `Protected blocks`)

#### 9.4 Connection Stability Enhancements

- [x] Implement exponential backoff for retries (`1s → 3s → 7s`)
- [x] Add network quality indicators in UI (`TeamFragment`, `StudioFragment`, `SyncBenchmarkActivity`)
- [x] Create fallback cascade (`5 GHz → 2.4 GHz → Hotspot` detection in `RadioCheckHelper` & fallback prompt in `MemberJoinActivity` / `TeamFragment`)
- [x] Add packet loss recovery statistics (`NativeSyncTelemetry.plcFrames` & windowed loss %)
- [x] Implement jitter buffer auto-adjustment (`AdaptiveJitterController`: `35–120 ms`)

**Traces To:** Strategic Move #4 (Reliability)  
**Exit Gate:** 60-minute stress test passes on 3+ OEM brands, reconnection < 2s

---

## Phase 10: v3.9.0 — Audio Quality & Spatial Roles (Weeks 5-6)

**Goal:** Noticeably upgrade audio quality and enable spatial speaker arrangements.

### Tasks

#### 10.1 Opus Codec Integration

- [x] Bundle static `libopus v1.5.2` C library via CMake (`-Os --gc-sections`, 16 KB ELF aligned)
- [x] Complete `cpp/OpusCodec.hpp` and `cpp/OpusCodec.cpp`
- [x] Implement encoder: 48kHz, 20ms frames, VBR mode (`UdpStreamSocket.cpp`)
- [x] Implement decoder with RFC 6716 PLC (`decodeLost`)
- [x] Add codec selection UI: "Standard (Ultra-Low CPU)" vs "High Quality (Opus)"
- [x] Add bitrate selector: 64/96/128/160 kbps (`WaveyDialogs` + `ProfileFragment`)
- [x] Keep ADPCM as default for compatibility
- [ ] Run subjective A/B comparison across 2 physical phones (`Opus 128 kbps` vs `ADPCM`)

#### 10.2 Stereo Zone Roles

- [x] Add device role enum: `LEFT`, `RIGHT`, `MONO`, `BOOST` (`SpatialZoneRole`)
- [x] Channel extraction / mixing in C++ `OboePlaybackEngine` & `LocalPlayerController`
- [x] Implement role assignment UI in Host peer details & Profile (`TYPE_ZONE_ROLE`)
- [x] Add visual indicators (`[L]` / `[R]` / `[M]` badges on `PeerListAdapter` cards)
- [x] Real-time channel separation / mono blend filter
- [x] Add "Test Stereo" button (`nativePlayStereoTestTone` 440Hz/880Hz L-R sweep)
- [x] Save role preferences per device (`PREF_SPATIAL_ROLE`)

#### 10.3 Pass the Mic Mode

- [x] Reuse DJ_TOKEN handoff mechanism
- [x] Add Pass-the-Mic option to DJ Source Chooser (with on-demand `RECORD_AUDIO`)
- [x] Implement low-latency mic → UDP pipeline (`MicCaptureEngine.kt`)
- [x] Create PTT ("Hold to Speak") UI button & Hands-Free filter chip in Studio
- [x] Add voice activity detection (VAD) & automatic gain control (AGC) (`VoiceDspProcessor.kt`)

#### 10.4 Audio Quality Telemetry

- [x] Add codec & bitrate performance metrics (`NativeSyncTelemetry`)
- [x] Implement real-time signal clarity (SNR dB) & latency breakdown in Sync Speed Check

**Traces To:** Strategic Move #3 (Audio Quality)  
**Exit Gate:** Opus quality noticeably better in blind A/B test, stereo roles working with 4+ phones

---

## Phase 11: v4.0.0 — Acoustic Sync & Silent Disco (Weeks 7-9)

**Goal:** Solve real acoustic physics that competing apps ignore — achieve true time-aligned sound across diverse hardware.

### Tasks

#### 11.1 Mic-Based Acoustic Auto-Calibration

- [x] Design calibration chirp signal (1kHz → 4kHz Hann-tapered LFM pulse)
- [x] Implement chirp generator in `cpp/CalibrationChirp.hpp` & `cpp/CalibrationChirp.cpp`
- [x] Add coarse-to-fine cross-correlation peak detection (`detectChirpOffset`)
- [x] Create `AcousticCalibrationEngine.kt` with background noise guard (`confidence >= 4.5x`)
- [x] Implement calibration flow (`TYPE_CALIBRATION_CHIRP` + `runAcousticCalibrationCapture`)
- [x] Add manual calibration trigger in Setup (`SetupActivity`) & Player Timing Drawer
- [x] Support opt-in auto-calibration on first join (`PREF_AUTO_CALIBRATE_JOIN`)

#### 11.2 Per-Device Offset Profiles

- [x] Create `DeviceAudioProfile` & `DetailedOutputType` data classes
- [x] Store offsets by `Build.MODEL` + detailed output type
- [x] Implement non-destructive SQLite `device_audio_profiles` migration (`TeamDbHelper v2`)
- [x] Add room profile sharing (`TYPE_CALIBRATION_PROFILE`)
- [x] Create device profile editor dialog (`WaveyDialogs.showAcousticCalibrationDialog`)
- [x] Add clipboard JSON import/export (`SessionDao.exportProfilesJson` / `importProfilesJson`)

#### 11.3 Output Type Profiles & Fine-Tune

- [x] Detect output type (`Phone Speaker`, `Wired 3.5mm / USB-C`, `Bluetooth A2DP`, `TWS Wireless Earbuds`)
- [x] Automatically load & apply per-output offset on plug/BT transitions
- [x] Add `±5 ms` fine-tune slider per profile
- [x] Create profile preset management in Calibration modal & Profile
- [x] Add "Share Profile with Room Friends" / "Copy from Device" flow

#### 11.4 Silent-Disco Mode

- [x] Create dedicated "Silent Disco" toggle in Profile & Studio Timing Drawer
- [x] Optimize wired headphone jitter cushion (`35 ms`) & BT/TWS offsets
- [x] Automatic headphone detection & gain unmute
- [x] Implement privacy mode (`0.0f` speaker mute until headphones/earbuds connect)
- [x] Add calm lavender Silent Disco privacy banner styling
- [x] Mention output detection & Silent Disco in Quick Setup (`SetupActivity`)

#### 11.5 Acoustic Sync Verification

- [ ] Run dual-phone physical acoustic chirp verification (< 5 ms check on real speakers)
- [x] Add `CalibrationScopeView` oscilloscope matched-filter pulse display
- [x] Create A–F Acoustic Sync Grade badge (`AcousticGrade` in Calibration & Sync Speed Check)

**Traces To:** Strategic Move #1 (Acoustic Sync — Biggest Moat)  
**Exit Gate:** Acoustic alignment < 5ms on mixed hardware, Silent Disco mode working with 8+ headphones

---

## Phase 12: v4.1.0 — Offline Virality (Weeks 10-11)

**Goal:** Make installing TaalMesh in a group effortless without internet connection.

### Tasks

#### 12.1 APK Self-Hosting Server

- [x] Extend `HttpAudioSidecarServer` with `/get` endpoint (`/get`, `/get/apk`, `/get/sha256`, `/get/status.json`)
- [x] Serve embedded universal/bundled or live-installed APK (`ApkShareManager`)
- [x] Handle ABI-specific APK selection (`User-Agent` & `?abi=` matching `arm64-v8a` / `armeabi-v7a` / `x86_64` / `universal`)
- [x] Implement download progress tracking (`ApkDownloadProgress` live bar + `/get/status.json` + HTTP `206 Range`)
- [x] Add APK integrity verification (SHA-256 checksum header `X-TaalMesh-Sha256` & `/get/sha256`)
- [x] Verify browser-based APK download flow (`Phase12OfflineViralityTest`)

#### 12.2 Invite Friend QR Code

- [x] Create "Invite Friend (No Internet)" QR code
- [x] Encode: `http://<host-ip>:45457/get` (`RoomQrCodec.encodeInviteUrl`)
- [x] Generate distinct Coral-ink QR (`RoomQrCodec.generateInviteQrBitmap`) from dark Room Join QR
- [x] Add self-contained offline download landing page HTML (`buildInviteHtmlPage`)
- [x] Create clear 3-step Android installation instructions card
- [x] Add `"Downloaded? Open TaalMesh"` button (`syncwave://join?...` deep link in `SplashActivity` & `MemberJoinActivity`)

#### 12.3 APK Embedding & Build

- [x] Support optional companion/universal APKs in `assets/apks/` (`stageOfflineShareApk` Gradle task)
- [x] Implement first-run extraction (`ApkShareManager.extractBundledApksIfNeeded`) with live `applicationInfo.sourceDir` zero-bloat fallback
- [x] Handle multi-ABI APK inspection (`ZipFile` `lib/<abi>/` inspection + compatibility banner)
- [x] Add online fallback button to GitHub Releases (`Constants.GITHUB_LATEST_RELEASE_URL`)
- [x] Keep default `arm64-v8a` release APK strictly under 5 MB total
- [x] Update Gradle build process with opt-in `stageOfflineShareApk` kiosk helper

#### 12.4 Viral Loop UX

- [x] Add prominent `"Invite Friend (No App Needed)"` button in Host Room card (`TeamFragment`)
- [x] Show live download progress bar for joining friends (`WaveyDialogs.showInviteFriendDialog`)
- [x] Create celebration spring animation when invited friend joins (`onInviteFriendJoined`)
- [x] Add `"Friends joined via invite"` session & device counters (`friendsJoinedViaInvite`)
- [x] Implement privacy-safe boolean referral flag (`via_invite` in `TYPE_HANDSHAKE_AUTH`, zero PII)
- [ ] Physical two-phone real Chrome browser APK sideload & `<30s` stopwatch check

**Traces To:** Strategic Move #2 (Offline APK Sharing)  
**Exit Gate:** Code & Robolectric/socket tests complete; physical zero-internet two-phone sideload stopwatch check scheduled alongside Phase 13 hardware matrix

---

## Phase 13: v4.2.0 — Category Leadership & Launch (Weeks 12-14)

**Goal:** Publish comprehensive benchmarks, launch on F-Droid/IzzyOnDroid, and establish TaalMesh as the reference app.

### Tasks

#### 13.1 Real Mixed-OEM Benchmark Matrix

- [ ] Test on 5+ device combinations *(Samsung Host ↔ Redmi `22041219I` measured in `docs/BENCHMARKS.md`; remaining Flagship/Budget combinations staged)*:
  - Flagship (Samsung S-series — Host verified with Redmi)
  - Mid-range (Redmi Note / POCO HyperOS — Member verified: `15–18 ms` RTT, `0–7 ms` live err, `0.11%` total loss across `7,382` RX frames)
  - Budget (Realme / OnePlus Nord)
  - Different Android versions (12-15)
- [x] Record physical two-device Samsung ↔ Redmi results (`Sync Speed Check` CSV + screen capture in `docs/BENCHMARKS.md` §3–4: `129.29 MB` PSS, `120 ms` adaptive jitter recovery)
- [ ] Record remaining 4+ phone Opus 128 kbps, Acoustic Chirp, Walk-out, and Audacity waveform screenshots *(capture guide in `docs/demos/README.md`)*
- [x] Document empirical methodology & Opus/Acoustic/Offline tables in `docs/BENCHMARKS.md`
- [x] Add Sync Lab benchmark status badge to `README.md`

#### 13.2 Documentation Polish

- [x] Update `README.md` with full `v4.2.0` features & badges
- [x] Add "How It Works" technical deep-dive to `README.md`
- [x] Create troubleshooting guide (`docs/TROUBLESHOOTING.md`)
- [x] Write OEM-specific setup guides (`UserManualActivity` + `docs/TROUBLESHOOTING.md`)
- [x] Add FAQ section (`docs/TROUBLESHOOTING.md`)
- [x] Create Mermaid architecture diagram (`README.md`)
- [x] Document API/protocol versioning matrix (`docs/WIRE_PROTOCOL.md` Section 7)

#### 13.3 F-Droid & IzzyOnDroid Submission

- [x] Configure reproducible offline build flags (`dependenciesInfo = false`, offline `third_party/opus` prebuild)
- [ ] Submit IzzyOnDroid / F-Droid repository merge request *(external portal submission post-release tag)*
- [x] Update F-Droid metadata to `v4.2.0` (`metadata/com.syncwave.app.yml`)
- [x] Update `fastlane/metadata/android/en-US/` (`full_description.txt`, `changelogs/23.txt`, `changelogs/24.txt`)
- [x] Release `v4.2.1` field stabilization (`Build 24`: Room user avatar/name badge, non-repeating Xiaomi OEM battery flow, sticky DJ banner + QR tab restore fix, single Pause/Stop + Host-approved Pause Everyone, and unified `Recent Rooms` / Profile / `Clear All` room teardown)
- [x] Document Anti-Features status (`Apache-2.0`, zero proprietary anti-features)

#### 13.4 Launch Preparation

- [x] Create release announcement & launch copy (`docs/RELEASE_NOTES_v4.2.0.md`)
- [x] Prepare launch factsheet & release checklist (`docs/RELEASE_NOTES_v4.2.0.md`)
- [ ] Publish demo YouTube video & community threads (`r/Android`, `r/opensource`, Hacker News)

#### 13.5 Community Building

- [x] Configure Discussions / Troubleshooting / Security links (`.github/ISSUE_TEMPLATE/config.yml`)
- [x] Update contribution guidelines (`CONTRIBUTING.md`)
- [x] Add Bug, Sync Benchmark & Feature Request templates (`.github/ISSUE_TEMPLATE/`)
- [x] Maintain roadmap visualization (`docs/STRATEGIC_ROADMAP.md` & `ROADMAP_SUMMARY.md`)
- [x] Define starter contributor scope & labels (`CONTRIBUTING.md`)
- [x] Write contributor & upstream acknowledgments (`CONTRIBUTING.md` & `THIRD_PARTY_LICENSES.md`)

**Traces To:** Strategic Move #5 (Proof & Distribution)  
**Exit Gate:** Signed `v4.2.0` & `v4.2.1` (`Build 24`) releases published on GitHub Releases (`4,153,529 B` `arm64-v8a` + universal APK); hardware benchmarks & external store/social submissions tracked for live device run

---

## Success Metrics

| Metric                     | Baseline (v3.6.0) | Current (v4.2.1 Built & Signed)             | Target / Gate        |
| -------------------------- | ----------------- | ------------------------------------------- | -------------------- |
| **GitHub Stars**           | ~50               | Open-source launch ready                    | 500+                 |
| **F-Droid / IzzyOnDroid**  | 0 downloads       | `metadata/com.syncwave.app.yml` ready       | 1,000+ downloads     |
| **Clock Sync Accuracy**    | `<= 20 ms` LAN    | LAN `<= 20 ms` + LFM Chirp Calibration built| `<= 5 ms` (acoustic) |
| **Supported Devices**      | Android 8.0+ / 10+ Host | `minSdk 26` / `targetSdk 34` (16 KB ELF)| 95% Android 10+      |
| **Audio Quality**          | ADPCM (`~48 KB/s`)| ADPCM default + `libopus 1.5.2` (`64–160 kbps`)| Opus 160 kbps option |
| **arm64 Release APK Size** | `~4.8 MB`         | **`4,153,529` bytes (`~4.0 MB`)**           | `<= 5.0 MB` (`<= 5.5 MB` cap) |
| **Offline Friend Install** | N/A               | `:45457/get` + Coral QR + `syncwave://join` | `< 30 s` field stopwatch |
| **Connection Reliability** | `LanMeshTransport`| OEM battery shield + 3-retry auto-rejoin + `5->2.4 GHz` prompt | `> 95%`              |

---

## Anti-Roadmap (Explicitly Out of Scope)

The following features are **NOT** planned and will not be implemented:

- ❌ DLNA/UPnP support
- ❌ Snapcast protocol compatibility
- ❌ Tasker/MacroDroid automation
- ❌ VPN interface selection
- ❌ Post-quantum cryptography experiments
- ❌ Cloud sync or server infrastructure
- ❌ User accounts or authentication
- ❌ Ads, analytics, or tracking
- ❌ iOS version
- ❌ Desktop client

---

## Risk Mitigation

| Risk                                                  | Probability | Impact | Mitigation                                            |
| ----------------------------------------------------- | ----------- | ------ | ----------------------------------------------------- |
| Opus increases APK > 5MB                              | Medium      | High   | Use system Opus if available, fallback to bundled     |
| Acoustic calibration unreliable in noisy environments | High        | Medium | Add noise detection, require quiet space              |
| OEM battery killers too aggressive                    | High        | High   | Provide clear user instructions, detect and warn      |
| F-Droid review delays                                 | Medium      | Low    | Submit to IzzyOnDroid first (faster)                  |
| Complex UX confuses users                             | Medium      | High   | A/B test, provide guided tour, default to simple mode |

---

## Implementation Priorities

**High Priority (Must Have for v4.0)**

1. Acoustic auto-calibration
2. Silent-disco mode
3. OEM battery survival
4. Opus codec

**Medium Priority (Should Have for v4.1)**

1. Offline APK sharing
2. Stereo zone roles
3. Walk-out rejoin
4. Pass the Mic

**Low Priority (Nice to Have for v4.2)**

1. Advanced telemetry
2. Crowd-sourced profiles
3. Demo video in-app
4. Multi-language support

---

## Next Actions

**Completed Engineering & Release Milestones:**

1. ✅ Phases 8–13 implemented, verified on GitHub Actions (`TaalMeshCoreTests`, 70 JVM/Robolectric tests, Lint, 16 KB ELF alignment, and R8 ABI splits)
2. ✅ Signed `v4.2.0` (`Build 23`) and `v4.2.1` (`Build 24` real-device UX & lifecycle fixes) published on GitHub Releases

**Pending Physical Hardware & External Submissions:**

1. ⏳ Capture dual-phone tabletop demo video/GIF (`docs/demos/README.md`) & Audacity waveform proof
2. ⏳ Record 5-device mixed-OEM empirical metrics in `docs/BENCHMARKS.md` (walk-out rejoin, Opus vs ADPCM, chirp alignment, `:45457/get` <30s sideload)
3. ⏳ Submit `metadata/com.syncwave.app.yml` for tag `v4.2.1` to IzzyOnDroid / F-Droid Data and publish community launch threads

---

**Document Owner:** Development Team  
**Review Cycle:** Weekly during active development  
**Stakeholders:** Open-source community, F-Droid maintainers, end users
