# SyncWave Strategic Implementation - Quick Summary

**Current Status:** v3.6.0 → v4.2.0 (In Progress)  
**Started:** 2026-12-21  
**Overall Progress:** 5% (7/141 tasks)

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

### 🟢 Phase 13: v4.2.0 — Category Leadership & Release (Packaging & Docs Complete — Field Hardware Benchmarks & External Submissions Pending)
**Goal:** Public launch, reproducible F-Droid packaging & verified signed `v4.2.0` APKs

**Completed:**
- ✅ Upgraded `README.md` (architecture diagram, badges, "How It Works"), [`docs/TROUBLESHOOTING.md`](./docs/TROUBLESHOOTING.md) (OEM guides + FAQ), [`docs/WIRE_PROTOCOL.md`](./docs/WIRE_PROTOCOL.md) Section 7 versioning matrix, and [`docs/RELEASE_NOTES_v4.2.0.md`](./docs/RELEASE_NOTES_v4.2.0.md)
- ✅ Bumped `versionCode = 23` / `versionName = "4.2.0"` across `app/build.gradle.kts`, `metadata/com.syncwave.app.yml` (offline `opus v1.5.2` prebuild), and `fastlane/metadata/android/en-US/`
- ✅ Added `.github/ISSUE_TEMPLATE/feature_request.md`, `config.yml`, updated `CONTRIBUTING.md`, and verified `Phase13ReleaseReadinessTest`

**Pending Hardware / External Actions:**
- ⏳ Mixed-OEM physical device Sync Speed Check captures + Audacity waveform screenshots
- ⏳ External IzzyOnDroid / F-Droid Data MR & community posts (Reddit / HN / YouTube)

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

## 🎯 Success Metrics

| Metric | Current (v3.6.0) | Target (v4.2.0) |
|--------|------------------|-----------------|
| GitHub Stars | ~50 | 500+ |
| F-Droid Downloads | 0 | 1,000+ |
| Clock Sync | ≤20ms | ≤5ms (acoustic) |
| Audio Quality | ADPCM 48 KB/s | Opus 160 kbps |
| APK Size | 4.8 MB | ≤5.5 MB |
| Offline Install | N/A | <30s |
| Reliability | ~85% | >95% |

---

## 📅 Timeline

- **Week 1-2:** Phase 8 (Foundation & Proof) → v3.7.0
- **Week 3-4:** Phase 9 (Reliability) → v3.8.0
- **Week 5-6:** Phase 10 (Audio Quality) → v3.9.0
- **Week 7-9:** Phase 11 (Acoustic Sync) → v4.0.0 🎯
- **Week 10-11:** Phase 12 (Virality) → v4.1.0
- **Week 12-14:** Phase 13 (Launch) → v4.2.0 🚀

**Target Public Launch:** ~14 weeks from start

---

## 🔥 Critical Path (Must Do First)

1. **Opus Integration Research** — Determine library strategy (blocks Phase 10)
2. **Wi-Fi LOW_LATENCY** — Implement for reliability (blocks Phase 9)
3. **Acoustic Calibration Algorithm** — Design chirp signal (blocks Phase 11)
4. **Benchmark Template** — Structure for empirical proof (blocks Phase 13)

---

## 📂 New Files Created

Strategic planning:
- `docs/STRATEGIC_ROADMAP.md` — Full 6-phase detailed plan
- `docs/IMPLEMENTATION_CHECKLIST.md` — 141-task tracking sheet
- `ROADMAP_SUMMARY.md` — This file (quick overview)

New code foundations:
- `app/src/main/cpp/OpusCodec.hpp` — Opus codec header
- `app/src/main/cpp/OpusCodec.cpp` — Opus codec implementation stub
- `app/src/main/kotlin/.../util/OemBatteryHelper.kt` — OEM battery killer detection
- Enhanced `AudioSourceMonitor.kt` — Better silent-capture detection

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
