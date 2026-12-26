# SyncWave Empirical Sync & Performance Benchmarks

> SyncWave **never reports simulated or estimated device skew figures as hardware benchmarks**. Every metric row below must come from real physical device pairs measured using the built-in **Sync Lab & Benchmarks** (`Profile -> Sync Lab & Benchmarks` or `Studio -> Sync Lab & Telemetry`) on the shipped APK.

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
- **`test_adpcm_ringbuffer.cpp` (`TC-ADPCM-01`, `TRD-SYNC-05`):** Verifies `< 1472 B` UDP MTU (`992 B` v2, `1010 B` v3 AEAD), 5% simulated packet drop recovery with `> 36 dB` SNR, odd-sized HAL `128`-frame callback accumulation over `1,000 ms` with `0 ms` truncation drift, `8 ms` micro-resampler drop convergence, `240`-frame PLC underrun fade accounting, and RFC 8439 §2.8.2 ChaCha20-Poly1305 test vectors + 1-bit tamper rejection.
- **`Phase3TelemetryAndBenchmarkTest.kt`:** Verifies `LocalSyncDriftMath` deadband (`[-5, +5] ms`), `0.98x / 1.02x` nudge bounds (`6..18 ms`), `HARD_SEEK` bounds (`> 18 ms`), percentile/distribution math, differential packet loss calculation, Markdown/CSV serialization, and `SyncBenchmarkActivity` lifecycle & UI triggers under Robolectric 4.13.

---

## 3. Empirical Physical Device Measurements (60-Second Runs)

> **Collection Protocol (executed on final release APK in Phase 6):**
> 1. Install the same signed release APK on Device A (Host) and Device B (Member).
> 2. Pair via **Wi-Fi Router (5 GHz)**, **Mobile Hotspot**, or **Instant Hotspot** using the QR code.
> 3. Run **Live System Audio** for 60s and **Local Pre-Cached `.mp3` Track** for 60s in `Profile -> Sync Lab & Benchmarks`.
> 4. Tap **Copy Markdown** and **Export CSV** cleanly, then paste the measured table rows below and attach CSV logs alongside release artifacts.

| Device Pair | Transport | Audio Mode (Jitter) | Nodes | RTT p50 / p95 | Live Skew \|err\| p50 / p95 | Local Start Delta (Max \|d\|) | Packet Loss % | PSS RAM Avg / Peak |
|---|---|---|---:|---|---|---|---|---|
| *Pending two-phone capture* | Wi-Fi 5 GHz | Live AEAD ADPCM (50 ms) | 2 | TBD | TBD | — | TBD | TBD |
| *Pending two-phone capture* | Wi-Fi 5 GHz | Live AEAD Opus 128 kbps | 2 | TBD | TBD | — | TBD | TBD |
| *Pending two-phone capture* | Mobile Hotspot | Live AEAD / Pass the Mic | 2 | TBD | TBD | — | TBD | TBD |
| *Pending two-phone capture* | Wi-Fi 5 GHz | Local Track (N/A) | 2 | TBD | — | TBD | TBD | TBD |

---

## 4. Mixed-OEM 5+ Device Test Matrix (Phase 13 Hardware Target)

Record heterogeneous device pairs across OEM battery managers and Android versions (12–15):

| Device Pair / Group | Android Versions | Transport | Clock Skew P95 | Acoustic Chirp Alignment | Offline Sideload (`:45457/get`) | Rejoin Time (Walk-Out) | Dynamic Jitter Range | Notes |
|---|---|---|---|---|---|---|---|---|
| *Pixel / Samsung Flagship* | Android 14 / 15 | Wi-Fi 5 GHz | TBD | TBD | TBD | TBD | TBD | Baseline + Grade A check |
| *Samsung OneUI <-> Xiaomi HyperOS* | Android 13 / 14 | Mobile Hotspot | TBD | TBD | TBD | TBD | TBD | Verify OEM banner fixed sleep |
| *OnePlus / Moto <-> Redmi / Realme Budget* | Android 12 / 14 | Instant Hotspot | TBD | TBD | TBD | TBD | TBD | Verify 2.4 GHz / adaptive buffer |
| *4-Phone Stereo Zone Room* | Mixed 12–15 | Shared Wi-Fi | TBD | TBD | — | — | TBD | `LEFT`/`RIGHT`/`BOOST` + `DJ_TOKEN` handoff latency |

---

## 5. Audacity Dual-Mic Acoustic Waveform Proof Guide

To publish visual proof alongside telemetry CSVs:
1. Place Phone A (Host) and Phone B (Member) 20 cm apart in a quiet room.
2. Start a `120 BPM` click track or sharp percussion loop on SyncWave (`Local Track Sync` or `Live App Sound`).
3. Record both speakers simultaneously using a USB stereo mic / recorder in **Audacity** at `48 kHz`.
4. Zoom to millisecond scale (`View -> Zoom -> Selection`), measure peak-to-peak onset offset ($\Delta t$ ms) between left/right speaker bursts, and save the annotated screenshot under `docs/demos/`.
