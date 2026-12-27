# SyncWave Empirical Sync & Performance Benchmarks

> SyncWave **never reports simulated or estimated device skew figures as hardware benchmarks**. Every metric row below must come from real physical device pairs measured using the built-in **Sync Speed Check** (`Profile -> Sync Speed Check` or `Player -> Check Sync Speed ›`) on the shipped APK.

---

## 1. Measurement Methodology

### 1.1 Built-in Telemetry Sources (`v3.2.0`)
| Signal | Source Layer | Definition |
|---|---|---|
| **RTT (`min / p50 / p95 / max`)** | Kotlin `ClockSyncProtocol` (`TYPE_PING` / `TYPE_PONG` bursts every 2s during Sync Lab runs) | Asymmetric-filtered round-trip latency `(t4 - t1) - (t3 - t2)` in ms |
| **Clock Offset ($\theta$)** | Kotlin `ClockSyncProtocol` (Host <-> Peer) | $\theta = T_{\text{peer}} - T_{\text{host}}$ mapped via minimum-RTT burst sample |
| **Live Engine Skew ($\text{err}_{\text{ms}}$)** | C++ `JitterClockResampler` via JNI `nativeGetSyncTelemetry()` | Signed `ring.headTimestampMs() - expectedCaptureHostMs` on 48 kHz Oboe render callbacks |
| **Local Track Skew ($d_{\text{ms}}$)** | `LocalPlayerController` (`PlaybackParams` closed loop) | `actualPosMs - expectedPosMs` against Host `TYPE_POSITION_HEARTBEAT` (5s interval) |
| **Start Schedule Delta** | `PlaybackScheduler` + `LocalPlayerController` | `SystemClock.elapsedRealtime() - targetLocalMs` when `MediaPlayer.start()` fires |
| **UDP Packet Loss %** | C++ `UdpStreamSocket` sequence tracker | Reordering-aware unique frame span loss $\Delta \text{Lost} / (\Delta \text{RX} + \Delta \text{Lost}) \times 100$ |
| **Process RAM (PSS)** | Android `Debug.getPss()` | Total Proportional Set Size memory footprint (Avg / Peak MB) |

### 1.2 Drift Compensation Behavior
- **Live Audio Capture Engine (C++ Oboe, 48 kHz Stereo IMA ADPCM over ChaCha20-Poly1305):**
  - $|err| \le 3\text{ ms}$: Zero-intervention pass-through.
  - $3\text{ ms} < |err| \le 25\text{ ms}$: Smooth $\pm 0.5\%$ linear interpolation / frame drop (`resampleDrops`, `resampleInserts`).
  - $|err| > 25\text{ ms}$: Instant ring discard or silence hold (`hardSnaps`).
  - Buffer underrun: Exponential fade-to-zero Packet Loss Concealment (`lastSample * 15 >> 4`).
- **Local Pre-Cached File Engine (`MediaPlayer` + `PlaybackScheduler`):**
  - $|d| \le 5\text{ ms}$: Deadband hold (`1.0x` playback rate).
  - $5\text{ ms} < |d| \le 18\text{ ms}$: Imperceptible $\pm 2\%$ `PlaybackParams` speed nudge (`1.02x` behind / `0.98x` ahead) for up to `1.1s`, reverting cleanly to `1.0x`.
  - $|d| > 18\text{ ms}$: Hard `MediaPlayer.SEEK_CLOSEST` resync.

---

## 2. Automated Verification Gate (CI C++ & Robolectric Test Suites)
- **`test_adpcm_ringbuffer.cpp` (`TC-ADPCM-01`, `TRD-SYNC-05`):** Verifies `< 1472 B` UDP MTU (`992 B` v2, `1010 B` v3 AEAD), 5% simulated packet drop recovery with `> 36 dB` SNR, `libopus v1.5.2` VBR encode/decode/PLC (`0x33`), `CalibrationChirp` LFM matched-filter peak detection, odd-sized HAL `128`-frame callback accumulation over `1,000 ms` with `0 ms` truncation drift, `8 ms` micro-resampler drop convergence, `240`-frame PLC underrun fade accounting, and RFC 8439 §2.8.2 ChaCha20-Poly1305 test vectors + 1-bit tamper rejection.
- **Automated JVM / Robolectric Suites (`70` unit tests across `14` test files under `app/src/test/`):** Verifies `LocalSyncDriftMath` deadband/nudge/seek bounds, percentile & differential packet loss math, Markdown/CSV serialization, AEAD handshake cryptography, offline `:45457/get` APK serving, Opus & Stereo Zone roles, Acoustic Chirp / Silent Disco state transitions, OEM battery preflight, Pause-All approval, and clean `Recent Rooms` lifecycle teardown under Robolectric 4.13.

---

## 3. Empirical Physical Device Measurements (`v4.2.1`)

> **Measurement Notes (Zero Fabrication):**
> - Every value below is transcribed directly from a **physical Samsung (Host) ↔ Redmi `22041219I` (Member, Xiaomi HyperOS)** `SyncWave v4.2.1` live session (`ROOM-9785`, `Wi-Fi Router`, `Live: Music Stream`, `IMA ADPCM`, `Full Stereo`, `Phone Speaker • Offset 64 ms`, `38.0 dB SNR`).
> - Additional Opus (`0x33`), Hotspot, Local Track `.mp3`, and 5-device matrix rows remain explicitly marked `TBD` until captured cleanly.

### 3.1 Measured Summary Table

| Device Pair | Transport | Audio Mode (Jitter) | Nodes | RTT (Observed / Spike) | Live Skew \|err\| | Packet Loss % | PSS RAM Avg / Observed |
|---|---|---|---:|---|---|---|---|
| **Samsung (Host) ↔ Redmi `22041219I` (Member)** | Wi-Fi Router | Live AEAD ADPCM (`50→120 ms Auto`) | 2 | **`15–18 ms`** normal (`146 ms` congestion spike) | **`0–7 ms`** normal (`0 ms` at CSV snapshot; `11–58 ms` transient recovery) | **`0.11%`** cumulative (`8 / 7,382` RX; `0.0%` after auto-jitter `120 ms`) | **`129.29 MB`** (`126.5–151.8 MB` range) |
| *Pending two-phone capture* | Wi-Fi 5 GHz | Live AEAD Opus 128 kbps | 2 | TBD | TBD | TBD | TBD |
| *Pending two-phone capture* | Mobile Hotspot | Live AEAD / Pass the Mic | 2 | TBD | TBD | TBD | TBD |
| *Pending two-phone capture* | Wi-Fi 5 GHz | Local Track `.mp3` | 2 | TBD | TBD (Local `\|d\|`) | TBD | TBD |

### 3.2 Captured Exported CSV Snapshot & Live Telemetry (`Samsung ↔ Redmi 22041219I`, `v4.2.1`)

```csv
elapsed_s,rtt_ms,theta_ms,live_err_ms,ring_fill_ms,rx_packets,lost_packets,auth_rejects,plc_frames,resample_drops,resample_inserts,hard_snaps,local_drift_ms,local_start_delta_ms,pss_mb,effective_jitter_ms
0.00,146,-1181892049,0,155,7382,8,0,3186253,3188,8497,275,0,0,129.29,120
```

- **Key Physical Observations (46s Redmi Screen Recording + CSV Export):**
  - **Steady-State Wi-Fi Sync (`00:00`–`00:08` & `00:31`–`00:35`):** `Sync Delay (RTT)` measured `15–18 ms` (Strong Signal) with `|live_err_ms| = 0–7 ms` (`Grade A / B`) and `0` lost frames (`5,135 → 5,529` & `6,691 → 6,846` RX packets).
  - **Congestion Recovery (`AdaptiveJitterController`):** During a real Wi-Fi RTT spike (`146 ms`) and brief loss burst (`24.7% -> 5.4% -> 10.0%`, `8` cumulative lost packets), the auto-jitter cushion stepped up from `80 ms` to **`120 ms`**, restoring `0.0%` windowed loss and converging `|live_err_ms|` back to **`0–3 ms` (`Grade A`)** with `0` blocked-capture faults and `0` `auth_rejects`.
  - **Real Memory Footprint Note:** Xiaomi HyperOS `Debug.getPss()` on `Redmi 22041219I` measured **`129.29 MB`** (`126.5–151.8 MB` including Android Framework/ART/Oboe/ViewBinding RSS+PSS), documenting an accurate hardware baseline above early native-only `<= 40 MB` estimates.

---

## 4. Mixed-OEM 5+ Device Test Matrix (Phase 13 Hardware Target)

Record heterogeneous device pairs across OEM battery managers and Android versions (12–15):

| Device Pair / Group | Android Versions | Transport | Clock Skew / Live `\|err\|` | Acoustic Chirp Alignment | Offline Sideload (`:45457/get`) | Rejoin Time (Walk-Out) | Dynamic Jitter Range | Notes |
|---|---|---|---|---|---|---|---|---|
| **Samsung (Host) ↔ Redmi `22041219I` (Xiaomi HyperOS)** | HyperOS / Android 14+ | Wi-Fi Router | **`0–7 ms`** normal (`15–18 ms` RTT; `0 ms` post-recovery CSV) | `Offset 64 ms` active (`Phone Speaker`) | TBD | TBD | **`50–120 ms (Auto)`** | Survived `146 ms` RTT spike (`8/7382 = 0.11%` loss); zero auth/block errors |
| *Pixel / Samsung Flagship* | Android 14 / 15 | Wi-Fi 5 GHz | TBD | TBD | TBD | TBD | TBD | Baseline + Opus 128 kbps check |
| *OnePlus / Moto ↔ Redmi / Realme Budget* | Android 12 / 14 | Quick Hotspot | TBD | TBD | TBD | TBD | TBD | Verify 2.4 GHz / adaptive buffer |
| *4-Phone Stereo Zone Room* | Mixed 12–15 | Shared Wi-Fi | TBD | TBD | — | — | TBD | `LEFT`/`RIGHT`/`BOOST` + `DJ_TOKEN` handoff latency |

---

## 5. Audacity Dual-Mic Acoustic Waveform Proof Guide

To publish visual proof alongside telemetry CSVs:
1. Place Phone A (Host) and Phone B (Member) 20 cm apart in a quiet room.
2. Start a `120 BPM` click track or sharp percussion loop on SyncWave (`Local Track Sync` or `Live App Sound`).
3. Record both speakers simultaneously using a USB stereo mic / recorder in **Audacity** at `48 kHz`.
4. Zoom to millisecond scale (`View -> Zoom -> Selection`), measure peak-to-peak onset offset ($\Delta t$ ms) between left/right speaker bursts, and save the annotated screenshot under `docs/demos/`.
