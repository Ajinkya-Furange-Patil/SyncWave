# SyncWave — Offline Synchronized Multi-Phone Audio Mesh

[![License](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](./LICENSE)
[![Android CI](https://github.com/Ajinkya-Furange-Patil/SyncWave/actions/workflows/android-ci-release.yml/badge.svg)](https://github.com/Ajinkya-Furange-Patil/SyncWave/actions/workflows/android-ci-release.yml)

**SyncWave** turns nearby Android phones into a synchronized speaker system over local Wi-Fi, Mobile Hotspot, or 1-tap Instant Hotspot — **zero cloud servers, zero accounts, and zero internet data required**.

Unlike one-to-many raw screen/audio cast apps, SyncWave solves **sample-aligned multi-device playback**:
- **Local File Sync Mode (`<= 20 ms` target skew):** Pre-caches verified `.mp3`/`.wav` tracks via SHA-256 across up to 8 peers, aligns local clocks with 5-sample asymmetric RTT filtering (`ClockSyncProtocol`), schedules `MediaPlayer.start()` to sub-3 ms accuracy, and runs a closed-loop 5s `POSITION_HEARTBEAT` (`±2%` `PlaybackParams` drift correction).
- **Universal Live Audio Mode (Android 10+):** Captures internal system audio from **YouTube, Instagram, Spotify, WhatsApp media, browsers, or games** via `AudioPlaybackCapture` (`USAGE_MEDIA` / `GAME` / `UNKNOWN`), compresses at `~48 KB/s` (`960`-frame `48 kHz` IMA ADPCM in C++17), and plays out via lock-free SPSC ring buffers and **Oboe (`AAudio` / OpenSL ES)** adaptive resampling.
- **`DJ_TOKEN` Multi-DJ Handoff:** Any peer can request the broadcast token (Host **Accept / Decline** approval by default) to stream audio through the Anchor's zero-decode C++ UDP relay in `< 150 ms` without reconnecting the room.

---

## Visual Design & Architecture

![SyncWave Wavey Pastel Design Baseline](./docs/image.png)

*(See [`docs/BENCHMARKS.md`](./docs/BENCHMARKS.md) and [`Phase 6` Verification Guide](./docs/IMPLEMENTATION_PLAN.md) for Sync Lab two-phone capture instructions.)*

---

## Key Capabilities (`v3.6.0`–`v3.8.0`)

| Area | Details |
|---|---|
| **Discovery & Pairing** | Direct `SW3\|` QR scan (`RoomQrCodec`), `NsdManager` mDNS (`_syncwave._tcp.`), UDP `45456` beacon, and 1-tap **Instant Hotspot** (`LocalOnlyHotspot` + `WifiNetworkSpecifier`) with `bindProcessToNetwork` Wi-Fi isolation |
| **Multi-Brand Reliability** | Xiaomi/Samsung/Vivo/Oppo/OnePlus OEM battery survival shield (`OemBatteryHelper` + Home banner), OS-blocked capture detection banner, 3-attempt Wi-Fi walk-out auto-rejoin (`1s → 3s → 7s`), 5 GHz → 2.4 GHz → Hotspot fallback guidance, and adaptive jitter buffering (`35–120 ms`) |
| **Security & Admission** | Ephemeral **ECDH P-256** + **HMAC-SHA256** challenge-response + **HKDF-SHA256**, **RFC 8439 ChaCha20-Poly1305** on TCP `45455` (`FRAME_ENC`) and C++17 UDP `45454` (`1,010 B` packets + 64-frame sliding replay bitmap), plus Host **Ask Host / Open / Key Locked** access modes ([`SECURITY.md`](./SECURITY.md)) |
| **Built-in Telemetry & Sync Speed Check** | Live C++ `JitterClockResampler` / `UdpStreamSocket` counters (`nativeGetSyncTelemetry()`), `MediaPlayer` start delta & drift readout, `15s`/`60s` empirical recorder, Markdown & `FileProvider` CSV export ([`docs/BENCHMARKS.md`](./docs/BENCHMARKS.md)) |
| **Browser Sidecar & Quick Controls** | Opt-in HTML5/WAV LAN receiver at `http://<host-ip>:45457/` (clearly marked unencrypted), Android **Quick Settings Tile**, and **Home Screen Widget** |
| **Privacy & Reproducibility** | `<= 5.0 MB` `arm64-v8a` R8 release APK (`16 KB` ELF page aligned), `dependenciesInfo = false` for **F-Droid / IzzyOnDroid / Obtainium** (`metadata/com.syncwave.app.yml`), `0 B` live audio disk cache, `allowBackup="false"` |

---

## Quick Start (2 Phones in 30 Seconds)

1. **Install APK** from [GitHub Releases](https://github.com/Ajinkya-Furange-Patil/SyncWave/releases) (`app-universal-release.apk` for all ARM phones, or ABI split).
2. **Host (`Phone A`):** Connect to shared Wi-Fi, turn on Mobile Hotspot, or tap **Host Room** -> **Instant Hotspot**.
3. **Member (`Phone B`):** Tap **Join Room** -> **Scan Room QR Code** (or enter the 4-digit Room ID `ROOM-XXXX`). Once connected, pick a local `.mp3`/`.wav` or tap **Share Any App Live**, and inspect live RTT/skew in **Profile -> Sync Lab & Benchmarks**.

---

## Why Does SyncWave Declare `INTERNET`?

Android's Linux kernel (`AID_INET`) blocks **every** `TCP` or `UDP` socket (`EACCES`) unless `android.permission.INTERNET` is declared — even for offline hotspot/LAN sockets. SyncWave also declares `CHANGE_WIFI_MULTICAST_STATE` for `NsdManager` mDNS. SyncWave opens **zero internet, cloud, or telemetry connections**. See [`SECURITY.md`](./SECURITY.md) for the full threat model.

---

## Documentation & Specifications

- [Wire & Discovery Protocol (`v3`)](./docs/WIRE_PROTOCOL.md)
- [Security Policy & Threat Model](./SECURITY.md)
- [Empirical Sync Lab Benchmarks](./docs/BENCHMARKS.md)
- [Documentation Hub (`SRS` / `PRD` / `TRD` / Traceability Matrix)](./docs/README.md)
- [Third-Party Open-Source Licenses](./THIRD_PARTY_LICENSES.md)
- [Contributing & Local CI Verification Guide](./CONTRIBUTING.md)

---

## License & Author

Licensed under the **[Apache License 2.0](./LICENSE)**.  
Developed by **Mst. Ajinkya Nitesh Furange** — Computer Engineering Department, Vidyavardhini's Bhausaheb Vartak Polytechnic.
