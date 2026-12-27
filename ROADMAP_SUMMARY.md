# SyncWave Strategic Implementation - Quick Summary

**Current Release:** `v4.2.1` (`versionCode = 24`, Signed APKs Published on GitHub Releases)  
**Engineering Phases Completed:** Phases 8–13 + `v4.2.1` Field Stabilization  
**Checklist Progress:** `90%` (`116/129` code/docs/CI tasks complete; `13` physical hardware captures & external portal submissions remaining)

---

## 🎯 Strategic Vision

**Transform SyncWave from a working prototype into the category-leading offline synchronized audio app.**

**Position:** "Offline Party Speaker & Silent Disco Mesh — Turn 2–8 Android phones into one echo-free speaker wall or synced headphone party. No Wi-Fi router, no internet, no accounts, no ads."

---

## 📊 Implementation Phases

### ✅ Completed: v3.0.0 - v3.6.0
- Core mesh networking & clock sync
- Universal live audio capture
- DJ_TOKEN handoff
- ChaCha20-Poly1305 encryption
- Sync Lab benchmarking tools

### 🟢 Phase 8: v3.7.0 — Foundation & Proof (80% complete — Infra & Metadata Ready)
**Goal:** Establish credibility and F-Droid readiness

**Completed:**
- ✅ Strategic roadmap, mixed-OEM matrix, & Audacity waveform capture guide (`docs/BENCHMARKS.md`)
- ✅ Gradle wrapper aligned to 8.9 & `CONTRIBUTING.md` updated
- ✅ DependenciesInfo disabled, `fastlane/metadata`, & `metadata/com.syncwave.app.yml` ready
- ✅ CSV telemetry export enhanced with `effective_jitter_ms` & demo capture script (`docs/demos/README.md`)

**Pending Physical Capture:**
- ⏳ Record 20–30s multi-phone video/GIF & run mixed-OEM device matrix

### 🟢 Phase 9: v3.8.0 — Reliability (95% complete — Code Complete, Stress Test Pending)
**Goal:** Bulletproof multi-brand device compatibility

**Completed:**
- ✅ Enhanced silent-capture detection, blocked-capture Studio banner & Sync Speed Check telemetry
- ✅ OEM battery killer helper, Home banner, Profile/Host prompt & User Manual brand guides
- ✅ `WIFI_MODE_FULL_LOW_LATENCY` + partial `WakeLock` for active rooms
- ✅ Wi-Fi monitor & 3-attempt exponential-backoff walk-out auto-rejoin + fast clock resync + `"Reconnecting…"` UI
- ✅ Windowed packet-loss stats, `5 GHz -> 2.4 GHz -> Hotspot` band fallback cascade & adaptive jitter (`35–120 ms`)

**Pending Physical Hardware Field Verification:**
- ⏳ Multi-room walk-out stress test on physical devices

### 🟢 Phase 10: v3.9.0 — Audio Quality (96% complete — Code Complete, A/B Physical Check Pending)
**Goal:** Noticeably upgrade sound quality

**Completed:**
- ✅ Integrated static `libopus v1.5.2` VBR (`64/96/128/160 kbps`) + RFC 6716 PLC over AEAD UDP (`0x33`) while keeping ADPCM default
- ✅ Stereo zone roles (`Full Stereo`, `Left Speaker`, `Right Speaker`, `Center Mono`) with `[L]`/`[R]`/`[M]` badges & `"Test Stereo"` tone sweep
- ✅ Pass the Mic mode reusing `DJ_TOKEN` with `RECORD_AUDIO` on-demand, PTT Hold-to-Speak, Hands-Free VAD & AGC
- ✅ Sync Speed Check codec, SNR (dB), zone role & latency breakdown telemetry

**Pending Physical Hardware Verification:**
- ⏳ Subjective 2-phone A/B listening check (`Opus 128 kbps` vs `ADPCM`) & 4-phone spatial speaker setup

### ### 🟢 Phase 11: v4.0.0 — Acoustic Sync (97% complete — Code Complete, Physical Chirp Field Test Pending)
**Goal:** Solve real acoustic physics (biggest moat)

**Completed:**
- ✅ C++ `1-4 kHz` LFM `CalibrationChirp` synthesis, coarse-to-fine matched filter & `AcousticCalibrationEngine` (`confidence >= 4.5x`)
- ✅ Non-destructive SQLite `device_audio_profiles` v2 DB (`Build.MODEL` + `Speaker/Wired/BT A2DP/TWS`), JSON import/export & room sharing
- ✅ Auto-switching output offsets, `±5 ms` fine-tune slider, `CalibrationScopeView` oscilloscope & Grade A–F telemetry
- ✅ Silent-Disco privacy mode (mutes speakers automatically until headphones/earbuds connect)

**Pending Physical Hardware Verification:**
- ⏳ Dual-phone physical speaker-to-mic acoustic test (< 5 ms field confirmation)

### 🟢 Phase 12: v4.1.0 — Offline Virality (96% complete — Code Complete, Physical Sideload Stopwatch Check Pending)
**Goal:** Effortless offline installation

**Completed:**
- ✅ `ApkShareManager` & extended `:45457/get` server (`/get`, `/get/apk` with `206 Range` + ABI matching + SHA-256, `/get/sha256`, `/get/status.json`, 403 audio isolation when invite-only)
- ✅ Distinct Coral-ink `"Invite Friend (No App Needed)"` QR, offline landing HTML & `"Downloaded? Open SyncWave"` (`syncwave://join`) deep link
- ✅ Opt-in `assets/apks/` extraction + `stageOfflineShareApk` Gradle task alongside 0-bloat `sourceDir` self-hosting (`arm64-v8a` stays `< 5 MB`)
- ✅ Live Host transfer progress bar, spring celebration animation & privacy-safe `via_invite` counter

**Pending Physical Hardware Verification:**
- ⏳ Live 2-phone Chrome APK sideload & `<30s` stopwatch verification

### 🟢 Phase 13 & v4.2.1 — Release, UX Fixes & Packaging Complete (Hardware Benchmarks & Store Submissions Pending)
**Goal:** Public launch, reproducible F-Droid packaging, verified signed `v4.2.0` & `v4.2.1` APKs, and real-device UX hardening

**Completed:**
- ✅ Recorded first verified 2-phone hardware telemetry (`Samsung Host ↔ Redmi 22041219I HyperOS` in [`docs/BENCHMARKS.md`](./docs/BENCHMARKS.md): `15–18 ms` RTT, `0–7 ms` live sync skew, `8 / 7,382` = `0.11%` RX loss recovered to `0.0%` via `120 ms` adaptive jitter, `129.29 MB` PSS)
- ✅ Upgraded `README.md`, [`docs/TROUBLESHOOTING.md`](./docs/TROUBLESHOOTING.md), [`docs/WIRE_PROTOCOL.md`](./docs/WIRE_PROTOCOL.md), [`docs/RELEASE_NOTES_v4.2.0.md`](./docs/RELEASE_NOTES_v4.2.0.md), and [`docs/RELEASE_NOTES_v4.2.1.md`](./docs/RELEASE_NOTES_v4.2.1.md)
- ✅ Shipped `v4.2.1` (`Build 24`): Host/peer avatars & names in Room tab, non-repeating OEM battery prompt, non-sticky DJ banner + QR restoration, single dynamic Play/Pause & Stop + Host Pause-All approval (`TYPE_PAUSE_ALL_REQUEST`), and atomic `Recent Rooms` / Profile / `Clear All` teardown
- ✅ Bumped `metadata/com.syncwave.app.yml` (`4.2.1` / `24`, offline `opus v1.5.2` prebuild) and `fastlane/metadata/android/en-US/changelogs/24.txt`
- ✅ Added `.github/ISSUE_TEMPLATE/feature_request.md`, `config.yml`, updated `CONTRIBUTING.md`, and verified `Phase13ReleaseReadinessTest` & `IssueFixesRegressionTest` (`70` JVM/Robolectric tests + C++ `SyncWaveCoreTests`)

**Pending Hardware / External Actions:**
- ⏳ Mixed-OEM physical device Sync Speed Check captures + Audacity waveform screenshots
- ⏳ External IzzyOnDroid / F-Droid Data MR (`v4.2.1`) & community posts (Reddit / HN / YouTube)

---

## 🚀 5 Strategic Moves (Anti-Roadmap Compliant)

### 1. Acoustic Sync (Phase 11) — Biggest Competitive Moat ✨
Network clock sync alone isn't enough. Real hardware delays vary 20-250ms. We solve this with:
- Mic-based chirp calibration
- Per-device offset profiles
- Output-type awareness
- <5ms acoustic alignment target

**Status:** 🟢 Code & DSP complete (hardware field verification pending)

### 2. Offline APK Sharing (Phase 12) — Viral Growth 🔥
Every offline app dies at "wait, I need internet to download it." We fix this:
- Self-host APK on existing :45457 server
- QR code → browser download → install
- <30s friend onboarding, zero internet

**Status:** 🟢 Code & loopback HTTP/QR/deep-link verified (field Chrome sideload test pending)

### 3. Audio Quality & Spatial (Phase 10) — Premium Experience 🎵
- Opus codec option (64-160 kbps vs current ~48 kbps ADPCM)
- Stereo zone roles (turn 4 phones into proper stereo)
- Pass the Mic mode (reuse DJ_TOKEN for voice)

**Status:** 🟢 Opus, Stereo Roles & Pass the Mic implemented & verified on CI

### 4. Multi-Brand Reliability (Phase 9) — Zero Dropouts 💪
Apps die when they stop working after 2 minutes:
- Detect DRM/blocked capture → show helpful banner
- OEM battery killer detection (Xiaomi/Samsung/Vivo)
- One-tap deep-link to fix settings
- Walk-out/rejoin auto-catch-up

**Status:** 🟢 Implemented & verified on CI

### 5. Proof & Distribution (Phase 8 & 13) — Credibility 📈
- Real 5-device mixed-OEM benchmarks (`docs/BENCHMARKS.md` matrix & capture templates)
- Audacity waveform proof screenshots (`docs/demos/README.md`)
- 20-30s live demo video in README
- IzzyOnDroid → F-Droid pipeline (`metadata/com.syncwave.app.yml` + `fastlane/`)
- Target: 500+ GitHub stars, 1000+ downloads

**Status:** 🟢 `v4.2.0` Docs, F-Droid metadata & signed APK release ready (hardware matrix & external store submissions pending)

---

## 📋 What We Explicitly WON'T Build (Anti-Roadmap)

- ❌ DLNA/UPnP (home AV systems — different sector)
- ❌ Snapcast protocol (server-based, not peer mesh)
- ❌ Tasker/MacroDroid automation
- ❌ VPN interface selection
- ❌ Post-quantum crypto experiments
- ❌ Cloud servers, user accounts, ads, analytics
- ❌ iOS version
- ❌ Desktop client

**Why:** Our sector is offline, zero-infrastructure, multi-phone group listening. Focus wins.

---

## 🎯 Verified Engineering Metrics (`v4.2.1`)

| Metric | Baseline (v3.6.0) | Current (`v4.2.1`) | Target |
|--------|-------------------|--------------------|--------|
| GitHub Stars | ~50 | Launch-ready repo | 500+ |
| F-Droid Downloads | 0 | `com.syncwave.app.yml` (`4.2.1`) staged | 1,000+ |
| Clock Sync | ≤20ms LAN | LAN `≤20ms` + Chirp calibration built | ≤5ms (acoustic) |
| Audio Quality | ADPCM 48 KB/s | ADPCM default + `libopus 1.5.2` (`64–160 kbps`) | Opus 160 kbps |
| arm64 Release APK | ~4.8 MB | **`4,153,529` bytes (`~4.0 MB`)** | ≤5.0 MB budget |
| Offline Install | N/A | Built (`:45457/get` + `syncwave://join`) | <30s stopwatch |
| Reliability | ~85% | OEM shield + 3-retry auto-rejoin + `5→2.4 GHz` | >95% |

---

## 📅 Milestones

- **Phases 0–7 (`v3.0.0`–`v3.6.0`):** Local IP mesh, `ChaCha20-Poly1305` AEAD, Sync Speed Check, KISS UX ✅
- **Phase 8 (`v3.7.0`):** Foundation, Gradle 8.9 wrapper & F-Droid metadata ✅
- **Phase 9 (`v3.8.0`):** OEM Battery Survival Shield, Walk-Out Rejoin & Adaptive Jitter ✅
- **Phase 10 (`v3.9.0`):** Bundled `libopus v1.5.2`, Stereo Zone Roles & Pass the Mic ✅
- **Phase 11 (`v4.0.0`):** LFM Acoustic Chirp Calibration & Silent-Disco Mode ✅
- **Phase 12 (`v4.1.0`):** `:45457/get` Offline Friend APK Sharing & Invite QR ✅
- **Phase 13 (`v4.2.0` → `v4.2.1`):** Launch Docs, Signed Releases & Real-Device UX Fixes ✅ 🚀

---

## 🔥 Remaining Hardware & Release Verification Items

1. **Physical Mixed-OEM Benchmark Run:** Record 5-device matrix + Audacity screenshots into `docs/BENCHMARKS.md`.
2. **Tabletop Demo Capture:** Record 20–30s multi-phone demo GIF per `docs/demos/README.md`.
3. **2-Phone Field Checks:** Verify physical walk-out rejoin, Opus vs ADPCM A/B listening, `< 5 ms` chirp calibration, and `< 30 s` Chrome APK sideload.
4. **External Distribution:** Submit `v4.2.1` (`Build 24`) to IzzyOnDroid / F-Droid Data.

---

## 📂 Key Documentation & Implemented Modules

Planning & release tracking:
- `docs/STRATEGIC_ROADMAP.md` — Full multi-phase strategic plan
- `docs/IMPLEMENTATION_CHECKLIST.md` — 129-task engineering & hardware verification tracker
- `docs/RELEASE_NOTES_v4.2.1.md` & `docs/RELEASE_NOTES_v4.2.0.md` — Published release notes

Key native & Kotlin subsystems implemented:
- `app/src/main/cpp/OpusCodec.hpp` & `OpusCodec.cpp` — Full `libopus v1.5.2` VBR encoder + RFC 6716 PLC decoder
- `app/src/main/cpp/CalibrationChirp.hpp` & `CalibrationChirp.cpp` — `1–4 kHz` LFM chirp synthesis & matched filter
- `app/src/main/kotlin/.../mesh/ApkShareManager.kt` & `HttpAudioSidecarServer.kt` — Offline `:45457/get` APK distribution
- `app/src/main/kotlin/.../util/OemBatteryHelper.kt` & `cap/AudioSourceMonitor.kt` — OEM background survival & blocked-capture detection

---

## 🤝 Contributing

This roadmap is locked to the 5 strategic moves. Want to help?

**High Impact:**
- Test on Xiaomi/Samsung/Vivo devices
- Contribute OEM battery optimization testing
- Record demo videos
- Write OEM-specific setup guides

**Code Contributions:**
- Opus codec integration
- Acoustic calibration algorithm
- UI/UX improvements for new features

See `docs/IMPLEMENTATION_CHECKLIST.md` for specific tasks.

---

## 📞 Questions?

- **Why these 5 moves?** They're the only features that matter for our sector (offline group listening). Everything else dilutes focus.
- **Why no iOS?** Android-only keeps us lean. iOS has different constraints.
- **When F-Droid?** IzzyOnDroid first (~v3.7.0), F-Droid after benchmark proof (~v4.2.0).
- **Can I request features?** Only if they fit the 5 strategic moves. Check the anti-roadmap first.

---

**Next Review:** 2026-12-28  
**Status Dashboard:** `docs/IMPLEMENTATION_CHECKLIST.md`  
**Full Details:** `docs/STRATEGIC_ROADMAP.md`
