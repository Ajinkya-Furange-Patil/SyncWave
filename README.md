# SyncWave — Offline Synchronized Multi-Phone Audio Mesh

[![Version](https://img.shields.io/badge/Version-v4.2.1-EB5A47.svg)](https://github.com/Ajinkya-Furange-Patil/SyncWave/releases/latest)
[![License](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](./LICENSE)
[![Android CI](https://github.com/Ajinkya-Furange-Patil/SyncWave/actions/workflows/android-ci-release.yml/badge.svg)](https://github.com/Ajinkya-Furange-Patil/SyncWave/actions/workflows/android-ci-release.yml)
[![Benchmarks](https://img.shields.io/badge/Sync_Lab-Empirical_Protocol-2E9E5B.svg)](./docs/BENCHMARKS.md)
[![F-Droid Ready](https://img.shields.io/badge/F--Droid_%2F_IzzyOnDroid-Reproducible_Metadata-1976D2.svg)](./metadata/com.syncwave.app.yml)

**SyncWave** turns up to 8 nearby Android phones into a synchronized multi-speaker system over local Wi-Fi, Mobile Hotspot, or 1-tap Instant Hotspot — **zero cloud servers, zero accounts, and zero internet data required**.

Unlike one-to-many raw audio cast tools, SyncWave solves **sample-aligned multi-device playback**:
- **Local File Sync Mode (`<= 20 ms` target skew):** Pre-caches SHA-256 verified `.mp3`/`.wav` tracks across peers, aligns clocks with 5-sample asymmetric RTT filtering (`ClockSyncProtocol`), schedules `MediaPlayer.start()` cleanly, and runs a 5s closed-loop `POSITION_HEARTBEAT` (`±2%` `PlaybackParams` drift correction).
- **Universal Live Audio Mode (Android 10+):** Captures internal media audio from **YouTube, Spotify, Instagram, WhatsApp media, browsers, or games** via `AudioPlaybackCapture` (`USAGE_MEDIA` / `GAME` / `UNKNOWN`), streams over encrypted UDP with selectable **IMA ADPCM (`~48 KB/s`)** or **High-Quality libopus `v1.5.2` (`64–160 kbps` + RFC 6716 PLC)**, and plays out through lock-free SPSC ring buffers and **Google Oboe (`AAudio` / OpenSL ES)**.
- **Acoustic Auto-Calibration & Silent-Disco Mode:** Uses a `1–4 kHz` C++ LFM chirp & coarse-to-fine matched filter (`CalibrationChirp`) to measure speaker/Bluetooth/TWS offsets, stores per-output SQLite profiles (`device_audio_profiles`), shares room profiles across identical phone models, and automatically mutes phone speakers until headphones connect when **Silent Disco** is ON.
- **Stereo Zone Roles & Pass the Mic:** Assign each phone as **Full Stereo**, **Left**, **Right**, or **Mono** (`BOOST` / `LEFT` / `RIGHT` / `MONO`) with a `"Test Stereo"` tone sweep, or hold **Pass the Mic** (PTT & Hands-Free VAD/AGC) using the `DJ_TOKEN` handoff pipeline in `< 150 ms`.
- **Zero-Internet Offline Friend Invites (`:45457/get`):** Tap **Invite Friend (No App Needed)** to display a Coral QR code serving SyncWave's offline installer page, SHA-256 verification checksum, ABI-matched APK download, and a 1-tap `"Downloaded? Open SyncWave"` (`syncwave://join`) auto-join link.

---

## Visual Design

![SyncWave Wavey Pastel Design Baseline](./docs/image.png)

*(See [`docs/demos/README.md`](./docs/demos/README.md) and [`docs/BENCHMARKS.md`](./docs/BENCHMARKS.md) for Sync Speed Check & two-phone Audacity capture instructions.)*

---

## Capabilities (`v4.2.1`)

| Area | Details |
|---|---|
| **Discovery & Pairing** | Direct `SW3\|` QR scan (`RoomQrCodec`), `NsdManager` mDNS (`_syncwave._tcp.`), UDP `45456` beacon, and 1-tap **Instant Hotspot** (`LocalOnlyHotspot` + `WifiNetworkSpecifier`) with `bindProcessToNetwork` Wi-Fi isolation |
| **Audio Codecs & Spatial Routing** | Default `48 kHz` IMA ADPCM + statically bundled **Xiph libopus v1.5.2** (`64/96/128/160 kbps` VBR + PLC over AEAD `0x33`), plus `BOOST`/`LEFT`/`RIGHT`/`MONO` channel routing & Pass-the-Mic voice DSP (`MicCaptureEngine` + `VoiceDspProcessor`) |
| **Acoustic Calibration & Silent Disco** | `1–4 kHz` C++ chirp cross-correlation (`AcousticCalibrationEngine`), `±5 ms` fine-tune oscilloscope (`CalibrationScopeView`), per-output SQLite `v2` profiles (`SPEAKER`/`WIRED_HEADSET`/`BLUETOOTH_A2DP`/`TWS_EARBUDS`), and Silent-Disco speaker mute guard |
| **Offline Virality (`:45457/get`)** | Built-in offline APK download portal (`/get`, `/get/apk`, `/get/sha256`, `/get/status.json`), HTTP `206` Range resume, Coral Invite QR, `syncwave://join` deep link, live Host progress bar & privacy-safe `via_invite` celebration counter |
| **Multi-Brand Reliability** | Xiaomi/Samsung/Vivo/Oppo/OnePlus OEM battery shield (`OemBatteryHelper`), OS-blocked capture banner, 3-attempt Wi-Fi walk-out auto-rejoin (`1s -> 3s -> 7s`), `5 GHz -> 2.4 GHz -> Hotspot` fallback prompt, and adaptive jitter (`35–120 ms`) |
| **Security & Admission** | Ephemeral **ECDH P-256** + **HMAC-SHA256** + **HKDF-SHA256**, **RFC 8439 ChaCha20-Poly1305** on TCP `45455` (`FRAME_ENC`) and C++ UDP `45454` (`1,010 B` ADPCM / VBR Opus + 64-frame replay window), plus **Ask Host / Open / Key Locked** room modes ([`SECURITY.md`](./SECURITY.md)) |
| **Telemetry & Sync Speed Check** | Live C++ `JitterClockResampler` / `UdpStreamSocket` counters (`nativeGetSyncTelemetry()`), `AcousticGrade` (`A–F`), `15s`/`60s` empirical recorder, Markdown & `FileProvider` CSV export ([`docs/BENCHMARKS.md`](./docs/BENCHMARKS.md)) |
| **Browser Sidecar & System Shortcuts** | Opt-in HTML5/WAV browser stream at `http://<host-ip>:45457/` (disabled unless toggled ON), Android **Quick Settings Tile**, and **Home Screen Widget** |
| **Room UI, Controls & History Sync** | Personalized avatar/name badge in Room & peer grid, non-sticky DJ & Pause-All approval banners (`Pause Only Me` with auto-catch-up vs `Pause Everyone`), clean Play/Pause + Stop controls, unified **Recent Rooms** (`Home -> Recent Rooms` / `Profile -> Rooms`), and atomic active-session teardown (`v4.2.1`) |
| **Reproducibility & Footprint** | `4,153,529` B (`~4.0 MB`) `arm64-v8a` R8 release APK (`16 KB` ELF aligned), `dependenciesInfo = false`, zero proprietary Google Play Services SDKs ([`metadata/com.syncwave.app.yml`](./metadata/com.syncwave.app.yml)) |

---

## How It Works (Architecture Deep-Dive)

```mermaid
flowchart LR
    subgraph Host["Host / Active DJ Phone"]
        Cap["AudioPlaybackCapture / Local MP3 / Mic"] --> Enc["C++ IMA ADPCM or libopus 1.5.2"]
        Enc --> AEAD["ChaCha20-Poly1305 AEAD (UDP 45454)"]
        HostClk["Master Elapsed Clock + TYPE_PING/PONG RTT"]
        HttpSrv["HTTP :45457 (/stream.wav & Offline /get APK)"]
    end

    subgraph Peer["Receiver Phone(s)"]
        AEAD -->|"ECDH + HKDF Session Key"| UdpRx["C++ UdpStreamSocket (Replay Window)"]
        UdpRx --> Jitter["AdaptiveJitterController (35-120 ms) + JitterClockResampler"]
        Jitter --> Cal["DeviceAudioProfile + AcousticChirp Offset"]
        Cal --> Zone["SpatialZoneRole (BOOST / LEFT / RIGHT / MONO) + Silent-Disco Mute"]
        Zone --> Oboe["Google Oboe AAudio / OpenSL ES (48 kHz)"]
    end

    HostClk -.->|"TCP 45455 (FRAME_ENC)"| Jitter
```

1. **Zero-Config Local Discovery:** Host binds TCP `45455`, publishes `_syncwave._tcp.` via `NsdManager` + UDP `45456` beacon, and generates `SW3|<code >|<lanIps>|<ssid>|<pass>|<secret>` QR payloads prioritizing SoftAP/hotspot interfaces (`ap*`, `swlan*`).
2. **Encrypted Session Setup:** Peers execute an ephemeral ECDH P-256 + HMAC-SHA256 handshake (`HANDSHAKE_CHALLENGE` / `AUTH` / `OK`), derive directional TCP control keys (`HKDF-SHA256`), and unwrap the room audio key (`ChaCha20-Poly1305`).
3. **Adaptive Clock & Playout:** Host stamps every `20 ms` (`960`-sample) frame with `elapsedRealtime()`. Receivers compute clock offset $\theta$ using the minimum-RTT sample from 5-packet bursts, absorb Wi-Fi jitter inside an adaptive lock-free SPSC ring buffer (`35–120 ms`), apply fine `±0.5%` rational resampling + acoustic output profile offset (`SPEAKER` / `WIRED` / `BT` / `TWS`), and keep speakers muted if Silent Disco is active.

---

## Quick Start (2 Phones in 30 Seconds)

1. **Install APK** from [GitHub Releases](https://github.com/Ajinkya-Furange-Patil/SyncWave/releases) (`app-arm64-v8a-release.apk` or `app-universal-release.apk`), **OR** if a friend already has SyncWave, tap **Invite Friend (No App Needed)** inside the Host Room card and scan the offline `:45457/get` QR!
2. **Host (`Phone A`):** Connect to shared Wi-Fi, turn on Mobile Hotspot, or tap **Create Room** -> **Quick Hotspot**.
3. **Member (`Phone B`):** Tap **Join Room** -> **Scan Room QR Code** (or enter the 4-digit Room Code). Pick a local `.mp3`/`.wav` (**Play Song**), tap **Play Any App Sound**, or hold **Pass the Mic** in Player.
4. **Calibrate / Inspect:** Run **Profile -> Sound Profiles & Calibration** for Bluetooth/mixed phones and check live RTT/skew/grade in **Profile -> Sync Speed Check**.

---

## Why Does SyncWave Declare `INTERNET`?

Android's Linux kernel (`AID_INET`) blocks **every** `TCP` or `UDP` socket (`EACCES`) unless `android.permission.INTERNET` is declared — even for offline hotspot/LAN sockets. SyncWave also declares `CHANGE_WIFI_MULTICAST_STATE` for `NsdManager` mDNS, `RECORD_AUDIO` strictly on-demand (for Pass the Mic & optional Acoustic Chirp Calibration), and zero analytics, ad SDKs, or cloud endpoints. See [`SECURITY.md`](./SECURITY.md) for the full threat model.

---

## Documentation, Guides & Community

- [Troubleshooting, OEM Battery Guides & FAQ](./docs/TROUBLESHOOTING.md)
- [Wire, Discovery & Protocol Versioning Spec (`v3` / `/get`)](./docs/WIRE_PROTOCOL.md)
- [Security Policy & Threat Model](./SECURITY.md)
- [Web Download Portal (`web/`)](./web/README.md) • [Empirical Sync Lab Benchmarks](./docs/BENCHMARKS.md)
- [Documentation Hub (`SRS` / `PRD` / `TRD` / Traceability Matrix)](./docs/README.md)
- [Release Notes (`v4.2.1` & `v4.2.0`)](./docs/RELEASE_NOTES_v4.2.1.md) • [Full Checklist & Roadmap](./docs/STRATEGIC_ROADMAP.md)
- [Third-Party Open-Source Licenses](./THIRD_PARTY_LICENSES.md)
- [Contributing, Good First Issues & Acknowledgements](./CONTRIBUTING.md)

---

## License & Author

Licensed under the **[Apache License 2.0](./LICENSE)**.  
Developed by **Mst. Ajinkya Nitesh Furange** — Computer Engineering Department, Vidyavardhini's Bhausaheb Vartak Polytechnic.
