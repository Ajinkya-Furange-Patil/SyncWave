# SyncWave v4.2.0 Release & Launch Kit

**Tag:** `v4.2.0` (`versionCode = 23`)  
**License:** `Apache-2.0`  
**Targets:** GitHub Releases • IzzyOnDroid • F-Droid • Obtainium

---

## 1. Release Announcement (`v4.2.0`)

SyncWave `v4.2.0` completes the 13-phase roadmap turning nearby Android phones into a synchronized offline multi-speaker mesh over local Wi-Fi, Hotspot, or 1-tap Instant Hotspot:

- **High-Quality Audio & Spatial Sound (Phase 10):**
  - Statically bundled **Xiph libopus v1.5.2** (`64 / 96 / 128 / 160 kbps` VBR + RFC 6716 PLC over AEAD UDP `0x33`), alongside battery-saving `48 kHz` IMA ADPCM (`~48 KB/s`).
  - Per-phone **Stereo Zone Roles** (`Full Stereo`, `Left Only`, `Right Only`, `Mono`) with `"Test Stereo"` sweep.
  - **Pass the Mic** (`Hold-to-Talk` PTT & `Hands-Free VAD + AGC` voice DSP) reusing the encrypted `DJ_TOKEN` relay.
- **Acoustic Auto-Calibration & Silent Disco (Phase 11):**
  - C++ `1–4 kHz` Hann-tapered LFM chirp synthesis + coarse-to-fine matched filter (`CalibrationChirp`) for hardware speaker/Bluetooth/TWS lag alignment.
  - Per-output SQLite `device_audio_profiles` (`Speaker`, `Wired Headset`, `Bluetooth Speaker`, `TWS Earbuds`), `±5 ms` live fine-tuning oscilloscope (`CalibrationScopeView`), JSON import/export, room sharing, and `A–F` acoustic grading.
  - **Silent-Disco Mode:** Automatically mutes phone speakers (`0.0f` gain) until wired or wireless headphones attach.
- **Offline Virality — Zero-Internet Friend Invites (Phase 12):**
  - Self-hosted `:45457/get` offline portal serving ABI-matched APKs with SHA-256 verification headers, HTTP `206 Range` resume, a 3-step Android install card, `"Downloaded? Open SyncWave"` (`syncwave://join`) auto-join deep link, Coral Invite QR, live download progress bar, and privacy-safe `via_invite` celebration counter.
- **Multi-Brand Reliability & Category Documentation (Phases 8, 9 & 13):**
  - OEM battery survival shield (Xiaomi, Samsung, Vivo, Oppo, OnePlus, Huawei), OS protected-capture alerts, 3-attempt Wi-Fi walk-out auto-rejoin (`1s -> 3s -> 7s`), `5 GHz -> 2.4 GHz -> Hotspot` fallback alerts, adaptive jitter (`35–120 ms`), Sync Speed Check CSV/Markdown export, F-Droid/IzzyOnDroid reproducible metadata (`arm64-v8a` `< 5 MB`, `16 KB` ELF aligned), and [Troubleshooting & FAQ](./TROUBLESHOOTING.md).

---

## 2. Community Launch Copy (Reddit / Hacker News / Social Summary)

> **r/Android & r/opensource / Hacker News Summary:**  
> *Show / Release: SyncWave v4.2.0 — Synchronize up to 8 Android phones into a local multi-speaker system with zero internet, ECDH+ChaCha20 encryption, libopus/Oboe C++ NDK, acoustic chirp alignment, Silent Disco mode, and `:45457/get` offline friend APK sharing (< 5 MB, Apache-2.0).*
> - **Key differentiator:** Unlike screen/audio cast apps, SyncWave targets sample-aligned simultaneous playback (`AudioPlaybackCapture` + C++ `JitterClockResampler` + Oboe `AAudio`), handles hardware Bluetooth/speaker lag via `1–4 kHz` matched-filter acoustic chirps, and stays 100% open-source (`Apache-2.0`) with zero proprietary SDKs and reproducible F-Droid metadata.

---

## 3. F-Droid / IzzyOnDroid Verification Checklist

- [x] `dependenciesInfo { includeInApk = false }` verified in `app/build.gradle.kts`
- [x] `com.syncwave.app.yml` aligned to `v4.2.0` (`versionCode: 23`) with offline `opus v1.5.2` prebuild staging under `src/main/cpp/third_party/opus`
- [x] Fastlane store metadata & `changelogs/23.txt` (`<= 500` bytes) ready under `fastlane/metadata/android/en-US/`
- [x] `16 KB` ELF `LOAD` alignment verified in CI (`llvm-readelf -lW`) on `libc++_shared.so`, `liboboe.so`, and `libsyncwave_core.so`
- [ ] Submit IzzyOnDroid / F-Droid Data MR with signed tag `v4.2.0`
- [ ] Capture tabletop demo GIF & multi-phone empirical CSV table in `docs/BENCHMARKS.md`
