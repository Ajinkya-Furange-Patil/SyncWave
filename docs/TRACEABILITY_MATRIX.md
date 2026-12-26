# REQUIREMENTS TRACEABILITY MATRIX (RTM) & RESOLUTION LOG

## SyncWave — Offline Mesh Multi-Device Synchronized Audio System

| Metadata Field | Value |
| :--- | :--- |
| **Document ID** | `SW-RTM-001` |
| **Version** | `4.2.1` |
| **Effective Date** | `2026-12-26` |
| **Status** | `Released & Verified (v4.2.1 Build 24)` |
| **Linked Specifications** | [SRS.md](./SRS.md), [PRD.md](./PRD.md), [TRD.md](./TRD.md), [WIRE_PROTOCOL.md](./WIRE_PROTOCOL.md), [README.md](./README.md) |

---

## Revision & Modification History

| Version | Date | Change ID | Summary of Modification | Author |
| :--- | :--- | :--- | :--- | :--- |
| `1.0.0` | `2026-12-15` | `CR-2026-001` | Initial end-to-end bidirectional traceability matrix, SRS ambiguity resolution register (`AMB-01..08`), and future-change impact matrix. | SyncWave Systems QA & Architecture |
| `2.0.0` | `2026-12-15` | `CR-2026-002` | Added Stakeholder Evolution Requirements (`STK-01..03`), `PRD-FR-09..10` / `TRD-CAP/BG/RES` mappings, `AMB-09..11` Android OS architectural resolutions, and live capture/footprint test cases (`TC-LIVE-*`, `TC-BG-01`, `TC-RES-*`, `TC-ADPCM-01`). | SyncWave Systems QA & Architecture |
| `2.1.0` | `2026-12-15` | `CR-2026-003` | Added Fixed-Anchor `DJ_TOKEN` Broadcaster Handoff (`STK-04`, `PRD-FR-11.1..11.5`, `TRD-DJ-01..05`, `TRD-PROT-07`), `AMB-12` OEM `ap_isolate` resolution, `TC-DJ-01..04`, and parked `PARKED-01` Anchor Failover backlog entry. | SyncWave Systems QA & Architecture |
| `2.2.0` | `2026-12-15` | `CR-2026-004` | Locked 9-screen Wavey coral/cream pastel UI design system (`STK-05`, `PRD-UX-01..09`, `TRD-THEME-01`, `TRD-UI-01..08`, `TC-UI-04`) grounded in [image.png](./image.png). | SyncWave Systems QA & Architecture |
| `2.3.0` | `2026-12-15` | `CR-2026-005` | PM & Systems Audit upgrades: Single-Shell navigation (`TRD-ARCH-05`), Android 14 `RECEIVER_EXPORTED` (`TRD-PERM-04`) & single-use `MediaProjection` (`TRD-DJ-04`), 3-stage Wi-Fi Direct discovery, `Oboe` `44.1/48 kHz` SRC (`TC-AUDIO-03`), and `TC-ARCH-01`. | SyncWave Systems QA & Architecture |
| `2.4.2` | `2026-12-16` | `CR-2026-006` | Play Protect compliance (`NotificationListenerService` removed), `BottomNavigationView` recursion fix & symmetric pill (`MainShellNavigationTest`), custom `WaveyDialogs` & `ProfileAvatarHelper` (6 Wavey avatars + Gallery picker), infinite `AnimatedCoralWaveView`, zero-fake-state UI, and live capture peak/standby sync. | SyncWave Systems QA & Architecture |
| `2.5.0` | `2026-12-16` | `CR-2026-007` | Multi-path P2P + LAN UDP `45456` discovery, offline Camera2 + ZXing Room QR join (`RoomQrCodec`, `QrScannerActivity`), direct API 29+ Wi-Fi P2P group join, and full UI rename from `"Team"` to `"Room"`. | SyncWave Systems QA & Architecture |
| `2.6.0` | `2026-12-16` | `CR-2026-008` | Added first-install 4-step interactive App Tour (`AppTourActivity`), expandable **User Manual** (`UserManualActivity`), **Privacy Policy** & **Contact Us** (`InfoPageActivity`), and organized Profile settings layout (`PREFERENCES & AUDIO` + `HELP, GUIDE & LEGAL`). | SyncWave Systems QA & Architecture |
| `2.7.0` | `2026-12-17` | `CR-2026-009` | Paced Studio `WaveformView` (`72` bars @ `140 ms`), fixed Home `NestedScrollView` history height, `10`-item pagination + `SavedLogsActivity`, live source SQLite logging, and tap-to-open Saved Room directly in **Room** tab (`openSavedRoom`). | SyncWave Systems QA & Architecture |
| `2.8.0` | `2026-12-17` | `CR-2026-010` | Regenerate QR Code + group refresh, stale notification reset, hybrid dual-transport mesh (`MulticastLock`, Gateway/LAN TCP sweep, `isGroupOwner`, concurrent `Nearby`), `16 KB` ARM64 ELF alignment, and Universal APK (`arm64-v8a` + `armeabi-v7a`). | SyncWave Systems QA & Architecture |
| `3.0.0` | `2026-12-17` | `CR-2026-011` | Root-cause networking overhaul: restored kernel-required `INTERNET` + `CHANGE_WIFI_MULTICAST_STATE` + `CHANGE_NETWORK_STATE` manifest permissions; removed colliding `WifiP2pManager` + `NearbyConnectionsTransport` main path & `192.168.49.1` assumption; replaced with `LanMeshTransport` (`NsdManager` `_syncwave._tcp.` mDNS + QR Direct IP + UDP `45456` beacon + `LocalOnlyHotspot` / `WifiNetworkSpecifier` Instant Hotspot + `bindProcessToNetwork` Wi-Fi routing + cellular/CGNAT IP filter + late-joiner catch-up). | SyncWave Systems QA & Architecture |
| `3.0.1` | `2026-12-17` | `CR-2026-012` | Phase 1 diagnostics & peer kick (`LanMeshTransport.getDiagnosticsSnapshot`, `SyncWaveMeshManager.getDiagnosticsReport` / `kickPeer`, `WaveyDialogs.showDiagnostics`, `PeerListAdapter` tap handler). | SyncWave Systems QA & Architecture |
| `3.1.0` | `2026-12-17` | `CR-2026-013` | Phase 2 AEAD cryptography & admission (`ChaCha20Poly1305` C++/Kotlin, `RoomCrypto` ECDH/HMAC/HKDF, `SW3\|`, `UdpEncryptedAudioPacket`, `SecurityCryptoTest`, `LICENSE`, `SECURITY.md`, `WIRE_PROTOCOL.md`). | SyncWave Systems QA & Architecture |
| `4.2.0` | `2026-12-26` | `CR-2026-014..019` | Full Phase 3–13 evolution mapped (`STK-13`–`STK-21`): Sync Speed Check & HTTP `:45457` sidecar + Tile/Widget (`v3.2`–`3.4`), `16 KB` ELF alignment + QA remediation (`v3.5`), KISS UX + `TYPE_ROOM_ROSTER` (`v3.6`), OEM Battery Survival + Walk-Out Rejoin + Adaptive Jitter (`v3.8`), static `libopus v1.5.2` + Stereo Zone Roles + Pass the Mic (`v3.9`), `1–4 kHz` LFM Acoustic Chirp Calibration + SQLite `v2` profiles + Silent Disco (`v4.0`), offline `:45457/get` APK sharing + Coral Invite QR (`v4.1`), and F-Droid reproducible metadata + signed `v4.2.0` launch (`v4.2.0`). | SyncWave Systems QA & Architecture |
| `4.2.1` | `2026-12-26` | `CR-2026-020` | Field UX & lifecycle fixes (`STK-22`): Room self-identity chip + `"avatar_id"` peer roster, `PREF_OEM_BATTERY_ACKNOWLEDGED`, immediate DJ banner clear + QR restore, single Play/Pause + Stop + Pause-All Host approval (`TYPE_PAUSE_ALL_*`), Activity-hosted launchers, atomic `SessionDao` teardown, and `IssueFixesRegressionTest`. | SyncWave Systems QA & Architecture |

---

## 1. Stakeholder Evolution Requirements (`STK-*`, `CR-2026-002` & `CR-2026-003`)

| STK ID | Stakeholder Mandate | PRD Mapping | TRD Mapping |
| :--- | :--- | :--- | :--- |
| `STK-01` | **Lowest Compute, Storage & Background-First Android Approach** (language-agnostic permission granted by supervisor; minimize CPU/RAM/APK size and survive background execution reliably) | `PRD-OBJ-06`, `PRD-FR-01.4`, `PRD-FR-09.3..09.4`, `PRD-FR-10.1..10.3`, `PRD-NFR-09..10` | `TRD §1.1`, `TRD-ARCH-01..04`, `TRD §2`, `TRD-BG-01..04`, `TRD-AUDIO-10`, `TRD-NFR-06..08` |
| `STK-02` | **Universal Any-App Audio/Video Core Point** (single core OS audio entry point supporting YouTube, Instagram, WhatsApp, and any playing media app without per-app adapters) | `PRD-OBJ-07`, `PRD-FR-09.1..09.2`, `PRD-UX-03`, `PRD-UX-05` | `TRD-CAP-01..02`, `TRD-CAP-04`, `TRD-PROT-06` |
| `STK-03` | **Automatic Software Detection & Sync** (background service automatically detects active audio playback software, starts/pauses streaming, and keeps synced) | `PRD-OBJ-07`, `PRD-FR-06.2`, `PRD-FR-09.2..09.3` | `TRD-CAP-02..03`, `TRD-SYNC-05`, `TRD-PROT-06` |
| `STK-04` | **Fixed-Anchor `DJ_TOKEN` Broadcaster Handoff** (full audio source swap with Host Tap-to-Approve default; Anchor exit stops session cleanly; Auto-Anchor Failover parked as `PARKED-01`) | `PRD-FR-11.1..11.5`, `PRD-UX-03`, `PRD-UX-05` | `TRD-DJ-01..05`, `TRD-PROT-07`, `TRD-MESH-06` |
| `STK-05` | **Wavey 9-Screen Coral & Cream Pastel Android UI** (exact palette `#EB5A47`/`#FAF5EC`/pastel cards, `<vector>` mascot `<= 15 KB`, clean strings) | `PRD-UX-01..09` | `TRD-THEME-01`, `TRD-UI-01..08` |

---

## 2. Ambiguity, Defect & OS Boundary Resolution Register (`AMB-*`)

| ID | Baseline / Platform Source | Ambiguity, Defect, or OS Constraint | Authoritative Resolution Across PRD & TRD |
| :--- | :--- | :--- | :--- |
| `AMB-01` | `SRS §2.2, §4.1 (UI-3/4), §5 (FR-2.1), §7.2` | Team ID described inconsistently as `"4-digit/alphanumeric"`, `"TEAM-4092"`, `"4-character"`, and `"4092"` in SQLite. | **Canonical Format:** 4-digit numeric string `^[0-9]{4}$` (`1000–9999`), displayed as `ROOM-XXXX` (legacy `TEAM-XXXX`), stored in SQLite as `"4092"`, advertised via `NsdManager` `_syncwave._tcp.` (`SyncWave-4092`, `sw_team=4092`), QR `SW2|4092|...`, and UDP `45456` beacon `SW_ROOM|4092|...`. (`PRD §3.2`, `TRD-MESH-01`) |
| `AMB-02` | `SRS §1.1, §2.5, §5 (FR-6.3), §6.1 (NFR-1.1)` | Latency threshold alternates between `sub-20ms`, `<= 20ms`, and `<= 25ms`. | **Harmonized SLA:** Target operational execution skew `<= 20 ms`; maximum acceptance SLA ceiling `<= 25 ms`. (`PRD-NFR-01`, `TRD-NFR-01`) |
| `AMB-03` | `SRS §2.5, §4.1 (UI-5), §5 (FR-6.4)` | `UI-5` defines range `(-10ms to +10ms)`, whereas `FR-6.4` says `±10ms increments`. | **Slider Contract:** `[-10 ms, +10 ms]` in `1 ms` steps (`21` discrete steps) plus optional `"Extended Offset (±200 ms)"` toggle for BT A2DP/video delay. (`PRD-FR-06.4`, `TRD-AUDIO-06`) |
| `AMB-04` | `SRS §3.3 vs §5 (FR-5.2)` | **Critical Sign Conflict:** `§3.3` defines $\theta = T_{\text{peer}} - T_{\text{host}}$ and $T_{\text{peer\_target}} = T_{\text{host\_target}} + \theta$, whereas `FR-5.2` states $T_{\text{virtual}} = \text{elapsedRealtime}() + \theta$ (wrong sign). | **Mathematical Fix:** Host-aligned peer virtual time is **$T_{\text{virtual}} = \text{elapsedRealtime}() - \theta$** (`T_peer_target = T_host_target + theta + userOffsetMs`). Verified in `TC-SYNC-01`. (`TRD-SYNC-01..02`) |
| `AMB-05` | `SRS §2.4, §5 (FR-1.2)` | Targeting API `34` with `minSdk=26` omits `BLUETOOTH_ADVERTISE` (`31+`), `POST_NOTIFICATIONS` (`33+`), `FOREGROUND_SERVICE_MEDIA_PLAYBACK` / `MEDIA_PROJECTION` (`34+`), and `READ_EXTERNAL_STORAGE` (`<= 32`). | **API-Level Matrix:** Full manifest `maxSdkVersion` and runtime checks in `TRD-PERM-01..02`. (`TC-FUNC-01`) |
| `AMB-06` | `SRS §3.2 vs §5 (FR-7.1)` | `FR-7.1` cites only `ACTION_HEADSET_PLUG` (wired), omitting Bluetooth A2DP/HFP sink sensing. | **Dual Sensing:** `HeadsetStateReceiver` + `AudioManager.getDevices(GET_DEVICES_OUTPUTS)` handles wired, USB, and Bluetooth headsets. (`TRD-AUDIO-09`, `TC-FUNC-06`) |
| `AMB-07` | `SRS §4.1 (UI-5), §6.4 (NFR-4.2)` | Android `Visualizer` requires `RECORD_AUDIO` mic permission absent from `FR-1.2`. | **Zero-Mic Visualizer:** Local Mode uses `WaveformExtractor` (`MediaExtractor`); Live Mode uses C++ `rms_meta` from captured frames. (`TRD-AUDIO-08`, `TC-UI-03`) |
| `AMB-08` | `SRS §5 (FR-8.3), §7.2` | `FR-8.3` deletes logs, yet `§7.2` DDL lacks `ON DELETE CASCADE` and strict 4-digit check. | **Hardened DDL:** Enabled `PRAGMA foreign_keys = ON`, `ON DELETE CASCADE`, and `GLOB '[0-9][0-9][0-9][0-9]'`. (`TRD-DB-01`, `TC-DB-02`) |
| `AMB-09` | `STK-02`, `STK-03` (Live Capture Physics) | Android cannot delay third-party video/audio playback inside YouTube/Instagram/WhatsApp on the Host device. | **Explicit Sync Scopes:** In Live Mode, **all Members** sync within `<= 25 ms` (`<= 20 ms` target) via `T_capture + L_jitter` (`35/50/80 ms`); Host listens silently/headphone-monitored for single-room speaker sync, or Local File Mode gives `<= 20 ms` Host+Member sync. (`PRD §3.2`, `TRD-SYNC-02`, `TC-LIVE-02`) |
| `AMB-10` | `STK-02` (Android `AudioPlaybackCapture` Security) | Android OS blocks `AudioPlaybackCapture` for Widevine L1 hardware DRM, `allowAudioPlaybackCapture="false"` apps, and `USAGE_VOICE_COMMUNICATION` live calls. | **Honest OS Boundary + Detector:** Documented explicitly (`PRD §3.1`, `PRD-FR-09.6`); `AudioSourceMonitor` detects `>= 2000 ms` all-zero PCM during active playback and alerts `ERR_CAPTURE_BLOCKED_OS`. (`TRD-CAP-04`, `TC-LIVE-04`) |
| `AMB-11` | `SRS §2.4 (minSdk=26)` vs `AudioPlaybackCapture` (`API 29+`) | `AudioPlaybackCaptureConfiguration` was introduced in Android 10 (`API 29`). | **Capability Gating:** App `minSdk=26` supports Members & Local Mode on Android 8.0+; Live Capture Host Mode checks `Build.VERSION.SDK_INT >= 29` at runtime. (`PRD-NFR-08`, `TRD §2`) |
| `AMB-12` | `STK-04` (Wi-Fi Direct / Router AP Client-to-Client Isolation) | Direct Client `B → C` UDP packets can be blocked on AP-isolated routers; `192.168.49.1` also fails on hotspots (`192.168.43.x`, `10.x`). | **Zero-Decode C++ Anchor Relay (Dynamic Anchor IP):** Active Member DJ sends one `48.4 KiB/s` UDP stream to Anchor's resolved TCP socket IP (`getAnchorAddress():45454`); `UdpStreamSocket.cpp` forwards raw `992 B` datagrams to all listeners (`< 0.1 ms`, `0` decode/re-encode). Host Mobile Hotspot or `LocalOnlyHotspot` eliminates router AP isolation completely. (`TRD-DJ-02..03`, `TC-DJ-02`) |

---

## 3. Baseline SRS Functional Requirements Traceability (`SRS-FR-*`)

| SRS ID | SRS Summary | PRD ID(s) | TRD ID(s) | Kotlin / C++ Module | Test Case(s) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `SRS-FR-1.1` | Detect missing permissions on launch | `PRD-FR-01.1`, `PRD-UX-01` | `TRD-PERM-01`, `TRD-UI-01` | `SplashActivity`, `PermissionHelper` | `TC-FUNC-01`, `TC-UI-01` |
| `SRS-FR-1.2` | Prompt runtime permissions (API-aware) | `PRD-FR-01.2`, `PRD-UX-01` | `TRD-PERM-01`, `TRD-PERM-02` | `SplashActivity`, `PermissionHelper`, `AndroidManifest.xml` | `TC-FUNC-01` |
| `SRS-FR-1.3` | Verify Wi-Fi & BT/Location radios active | `PRD-FR-01.3` | `TRD-PERM-03` | `RadioCheckHelper`, `ModeSelectionActivity` | `TC-FUNC-02` |
| `SRS-FR-2.1` | Host generates 4-digit Team ID | `PRD-FR-02.1`, `PRD-UX-03` | `TRD-MESH-01`, `TRD-DB-01` | `HostDashboardActivity`, `Constants`, `SessionDao` | `TC-FUNC-03`, `TC-DB-01` |
| `SRS-FR-2.2` | Host advertises service ID (`ROOM-XXXX`) | `PRD-FR-02.2` | `TRD-ARCH-03`, `TRD-MESH-01..02` | `LanMeshTransport`, `LocalNetworkHelper`, `RoomQrCodec` | `TC-FUNC-03`, `TC-NET-01` |
| `SRS-FR-2.3` | Host accepts connections & updates peer list | `PRD-FR-02.3`, `PRD-UX-03` | `TRD-MESH-03`, `TRD-UI-03` | `SyncWaveMeshManager`, `PeerListAdapter` | `TC-FUNC-03`, `TC-NET-01` |
| `SRS-FR-3.1` | Member discovers Room ID | `PRD-FR-03.1`, `PRD-FR-03.4` | `TRD-MESH-01`, `TRD-MESH-04`, `TRD-UI-04` | `MemberJoinActivity`, `LanMeshTransport` | `TC-NET-01`, `TC-UI-02` |
| `SRS-FR-3.2` | Auto-authenticate via handshake token | `PRD-FR-03.2` | `TRD-PROT-02`, `TRD-MESH-04`, `TRD-SEC-01` | `SyncWaveMeshManager`, `HashUtils`, `ControlPacket` | `TC-PROT-01`, `TC-SEC-01` |
| `SRS-FR-3.3` | Member joins local mesh | `PRD-FR-03.3`, `PRD-FR-02.4` | `TRD-MESH-02`, `TRD-MESH-05`, `TRD-DB-02` | `LanMeshTransport`, `SessionDao` | `TC-NET-01`, `TC-DB-03` |
| `SRS-FR-4.1` | Host selects local `.mp3`/`.wav` track | `PRD-FR-04.1`, `PRD-UX-03` | `TRD-AUDIO-01` | `HostDashboardActivity`, `TrackMetadata` | `TC-FUNC-04` |
| `SRS-FR-4.2` | Host pre-buffers audio to peers | `PRD-FR-04.2`, `PRD-FR-04.4`, `PRD-FR-04.5` | `TRD-PROT-03`, `TRD-AUDIO-02`, `TRD-MESH-06` | `SyncWaveMeshManager`, `MeshTransport` | `TC-FUNC-04`, `TC-NET-02` |
| `SRS-FR-4.3` | Peer caches, verifies & sends `BUFFERED_READY` | `PRD-FR-04.3` | `TRD-PROT-03`, `TRD-AUDIO-03`, `TRD-SEC-02` | `TrackCacheManager`, `HashUtils`, `LocalPlayerController` | `TC-FUNC-04`, `TC-SEC-02`, `TC-SEC-03` |
| `SRS-FR-5.1` | 5-sample Ping/Pong RTT & offset $\theta$ | `PRD-FR-05.1` | `TRD-SYNC-01`, `TRD-SYNC-03`, `TRD-PROT-05` | `ClockSyncProtocol`, `ClockSample` | `TC-SYNC-01` |
| `SRS-FR-5.2` | Peer maintains aligned virtual time | `PRD-FR-05.2` | `TRD-SYNC-01`, `TRD-SYNC-02` | `ClockSyncProtocol`, `SyncState` | `TC-SYNC-01`, `TC-SYNC-02` |
| `SRS-FR-5.3` | Periodic clock re-calibration (`<= 60 s`) | `PRD-FR-05.3` | `TRD-SYNC-04` | `ClockSyncProtocol`, `SyncWaveCoreService` | `TC-SYNC-03`, `TC-AUDIO-01` |
| `SRS-FR-6.1` | Host broadcasts `PLAY` with `target_time` | `PRD-FR-06.1` | `TRD-PROT-04`, `TRD-AUDIO-04` | `SyncedPlayerActivity`, `LocalPlayerController`, `PlaybackScheduler` | `TC-FUNC-05`, `TC-SYNC-02` |
| `SRS-FR-6.2` | Peers start playback at aligned target time | `PRD-FR-06.2`, `PRD-FR-06.5` | `TRD-AUDIO-04`, `TRD-BG-01` | `PlaybackScheduler`, `OboePlaybackEngine` | `TC-SYNC-02`, `TC-AUDIO-01`, `TC-LIVE-02` |
| `SRS-FR-6.3` | Pause, Seek, Stop propagate `<= 20 ms` target | `PRD-FR-06.3` | `TRD-PROT-04`, `TRD-AUDIO-05` | `LocalPlayerController`, `PlaybackScheduler` | `TC-FUNC-05` |
| `SRS-FR-6.4` | Manual sync tuning slider (`[-10, +10 ms]` + ext) | `PRD-FR-06.4`, `PRD-UX-05` | `TRD-AUDIO-06`, `TRD-UI-05` | `SyncedPlayerActivity`, `NativeAudioBridge` | `TC-AUDIO-02` |
| `SRS-FR-7.1` | Register `BroadcastReceiver` for headset plug | `PRD-FR-07.1` | `TRD-AUDIO-09` | `HeadsetStateReceiver` | `TC-FUNC-06` |
| `SRS-FR-7.2` | Peer sends audio output updates to Host | `PRD-FR-07.2` | `TRD-PROT-05`, `TRD-AUDIO-09` | `HeadsetStateReceiver`, `SyncWaveMeshManager` | `TC-FUNC-06` |
| `SRS-FR-7.3` | Host updates Speaker/Headphones badges | `PRD-FR-07.3`, `PRD-UX-03` | `TRD-UI-03`, `TRD-UI-05` | `PeerListAdapter`, `HostDashboardActivity` | `TC-FUNC-06`, `TC-UI-03` |
| `SRS-FR-8.1` | Log session in SQLite on connect | `PRD-FR-08.1` | `TRD-DB-01`, `TRD-DB-02` | `TeamDbHelper`, `SessionDao` | `TC-DB-01` |
| `SRS-FR-8.2` | Store & display Team ID, role, tracks/sources | `PRD-FR-08.1`, `PRD-FR-08.2`, `PRD-UX-02` | `TRD-DB-01`, `TRD-DB-02`, `TRD-UI-02` | `TeamDbHelper`, `SessionDao`, `SessionHistoryAdapter` | `TC-DB-01`, `TC-DB-03` |
| `SRS-FR-8.3` | View & delete connection logs | `PRD-FR-08.3`, `PRD-UX-02` | `TRD-DB-03`, `TRD-UI-02` | `SessionDao`, `ModeSelectionActivity` | `TC-DB-02` |

---

## 4. Universal Audio, Footprint & Background Traceability (`STK-01..03` / `CR-2026-002`)

| Source ID | Requirement | PRD ID | TRD ID(s) | Kotlin / C++ Module | Test Case(s) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `STK-01` | Minimal APK/storage (`<= 5 MB`, `0 B` live cache) | `PRD-OBJ-06`, `PRD-FR-09.4`, `PRD-NFR-09` | `TRD §2`, `TRD-AUDIO-10`, `TRD-NFR-06` | R8 split build, `ImaAdpcmCodec.cpp`, `LockFreeRingBuffer.hpp` | `TC-RES-01`, `TC-ADPCM-01` |
| `STK-01` | Minimal RAM & CPU (`<= 40 MB`, `<= 6%` CPU) | `PRD-OBJ-06`, `PRD-NFR-09` | `TRD-ARCH-01`, `TRD-ARCH-04`, `TRD-ARCH-05`, `TRD-NFR-07` | C++17 NDK + `OboePlaybackEngine.cpp` (`44.1/48 kHz` SRC) + `MainShellActivity` | `TC-RES-02`, `TC-ADPCM-01`, `TC-AUDIO-03` |
| `STK-01` | Background-first Android survival (`>= 60 min`) | `PRD-FR-10.1..10.3`, `PRD-NFR-10` | `TRD-BG-01..04`, `TRD-NFR-08` | `SyncWaveCoreService` (`mediaProjection\|mediaPlayback`, locks) | `TC-BG-01`, `TC-LIVE-03` |
| `STK-02` | Universal core audio tap (YouTube/Insta/WhatsApp) | `PRD-OBJ-07`, `PRD-FR-09.1`, `PRD-FR-09.6` | `TRD-CAP-01`, `TRD-CAP-04` | `UniversalCaptureEngine` (`AudioPlaybackCapture`) | `TC-LIVE-01`, `TC-LIVE-04` |
| `STK-03` | Auto-detect active software & silence standby | `PRD-OBJ-07`, `PRD-FR-09.2..09.3` | `TRD-CAP-02..03`, `TRD-PROT-06` | `AudioSourceMonitor`, `MediaSessionTrackerService`, `UdpStreamSocket.cpp` | `TC-LIVE-01`, `TC-LIVE-02` |
| `STK-03` | Adaptive live jitter resampler (`<= 25 ms` skew) | `PRD-FR-06.2`, `PRD-FR-09.5`, `PRD-NFR-01` | `TRD-SYNC-02`, `TRD-SYNC-05`, `TRD-AUDIO-04` | `JitterClockResampler.cpp`, `OboePlaybackEngine.cpp` | `TC-LIVE-02`, `TC-SYNC-03` |
| `STK-04` | Fixed-Anchor `DJ_TOKEN` handoff & Tap-to-Approve | `PRD-FR-11.1..11.4`, `PRD-UX-03`, `PRD-UX-05` | `TRD-DJ-01..04`, `TRD-PROT-07`, `TRD-UI-03`, `TRD-UI-05` | `DjTokenManager`, `UdpStreamSocket.cpp`, `SyncWaveCoreService` | `TC-DJ-01`, `TC-DJ-02`, `TC-DJ-03`, `TC-ARCH-01` |
| `STK-04` | Anchor exit clean stop & parked failover (`PARKED-01`) | `PRD-FR-11.5`, `PRD §8` | `TRD-DJ-05`, `TRD-MESH-05` | `SyncWaveMeshManager`, `SyncWaveCoreService` | `TC-DJ-04`, `TC-SEC-02` |
| `STK-05` | Wavey theme tokens, custom components & avatars, zero fake state | `PRD-UX-01..09` | `TRD-THEME-01`, `TRD-ARCH-05`, `TRD-UI-01..08` | `AnimatedCoralWaveView`, `WaveyDialogs`, `ProfileAvatarHelper`, `MainShellActivity`, `HomeFragment`, `TeamFragment`, `StudioFragment`, `ProfileFragment`, `SetupActivity` | `TC-UI-01..04`, `TC-ARCH-01`, `MainShellNavigationTest` |
| `STK-06` (`CR-2026-007`) | **Implemented:** Multi-path P2P/LAN (`UDP 45456`/`TCP 45455`), Offline Room QR Join & `"Room"` rename | `PRD §3.2`, `PRD-UX-03..04` | `TRD-PERM-01` (`CAMERA`), `TRD-MESH-01`, `TRD-UI-03..04` | `RoomQrCodec`, `QrScannerActivity`, `WifiDirectSocketTransport`, `TeamFragment`, `MemberJoinActivity` | `MainShellNavigationTest` (QR Codec & Scanner) |
| `STK-07` (`CR-2026-008`) | **Implemented:** First-Install App Tour, User Manual, Privacy Policy & Contact Us | `PRD-UX-08`, `PRD-UX-10..11` | `TRD-UI-08..11` | `AppTourActivity`, `UserManualActivity`, `InfoPageActivity`, `SplashActivity`, `ProfileFragment` | `MainShellNavigationTest` (Tour, Manual, Privacy & Contact) |
| `STK-08` (`CR-2026-009`) | **Implemented:** Calm Studio Waveform (`72` bars / `140 ms`), Paginated Home/History (`10/page`) & Saved Room Tap-to-Open | `PRD-UX-02..03`, `PRD-UX-05` | `TRD-DB-02`, `TRD-UI-02`, `TRD-UI-05` | `WaveformView`, `HomeFragment`, `SavedLogsActivity`, `SessionHistoryAdapter`, `SessionDao`, `MainShellActivity.openSavedRoom` | `TeamDbAndCacheTest`, `MainShellNavigationTest` (Pagination & Room Reopen) |
| `STK-09` (`CR-2026-010`) | **Superseded by `STK-10`:** Regenerate QR, Clean Notifs & Universal 16KB APK | `PRD-UX-03..04`, `PRD §8` | `TRD-BG-01`, `TRD §2` | `SyncWaveCoreService`, `TeamFragment`, `CMakeLists.txt` | `MainShellNavigationTest` (QR Regenerate & Clean Room Switch) |
| `STK-10` (`CR-2026-011`) | **Implemented:** Unified Local IP Mesh (`INTERNET` + `CHANGE_WIFI_MULTICAST_STATE` + `CHANGE_NETWORK_STATE`, `NsdManager` `_syncwave._tcp.`, Instant Hotspot `LocalOnlyHotspot` + `WifiNetworkSpecifier`, Wi-Fi `bindProcessToNetwork`, non-cellular IPv4 filter, late-joiner catch-up) | `PRD §3.1..3.2`, `PRD-FR-01.4`, `PRD-NFR-06`, `PRD-UX-03..04`, `PRD-UX-10..11` | `TRD-PERM-01`, `TRD-PERM-03`, `TRD-MESH-01`, `TRD-SEC-03`, `TRD-UI-02..04` | `AndroidManifest.xml`, `LanMeshTransport`, `LocalNetworkHelper`, `RoomQrCodec`, `SyncWaveMeshManager`, `TeamFragment`, `MemberJoinActivity`, `HomeFragment`, `MainShellActivity`, `RadioCheckHelper` | `MainShellNavigationTest` (Manifest Permissions, IPv4 Filter & Instant Hotspot UI) |
| `STK-11` (`CR-2026-012`) | **Implemented:** Connection Diagnostics & Host Peer Inspector / Remove Peer | `PRD-UX-03..04` | `TRD-MESH-06`, `TRD-UI-03..04` | `LanMeshTransport`, `SyncWaveMeshManager`, `WaveyDialogs`, `TeamFragment`, `MemberJoinActivity` | `MainShellNavigationTest` (Diagnostics & Member Join UI) |
| `STK-12` (`CR-2026-013`) | **Implemented:** ECDH/HKDF/ChaCha20-Poly1305 AEAD + Host Admission Control (`Ask Host` / `Open` / `Key Locked`) | `PRD-NFR-06`, `PRD-UX-03` | `TRD-SEC-01`, `TRD-PROT-02`, `TRD-PROT-06` | `RoomCrypto`, `ChaCha20Poly1305` (Kotlin & C++), `LanMeshTransport`, `UdpStreamSocket.cpp`, `SyncWaveMeshManager`, `TeamFragment` | `SecurityCryptoTest`, `MainShellNavigationTest`, `test_adpcm_ringbuffer.cpp` |
| `STK-13` (`CR-2026-014`) | **Implemented:** Closed-Loop Local Drift (`PlaybackParams`), Native Resampler Telemetry & Sync Lab Benchmarks | `PRD-FR-06.2`, `PRD-NFR-01` | `TRD-SYNC-04..05`, `TRD-AUDIO-04`, `TRD-UI-12` | `JitterClockResampler.cpp`, `UdpStreamSocket.cpp`, `NativeAudioBridge`, `LocalPlayerController`, `SyncWaveCoreService`, `SyncBenchmarkRecorder`, `SyncBenchmarkActivity` | `Phase3TelemetryAndBenchmarkTest`, `test_adpcm_ringbuffer.cpp` |
| `STK-14` (`CR-2026-015`) | **Implemented:** Opt-In HTTP Browser Audio Sidecar (`:45457`), Quick Settings Tile & Home Screen Widget | `PRD-FR-09`, `PRD-UX-03` | `TRD-UI-13`, `TRD-SEC-03` | `HttpAudioSidecarServer`, `UniversalCaptureEngine`, `SyncWaveCoreService`, `TeamFragment`, `SyncWaveTileService`, `SyncWaveWidgetProvider` | `Phase4SidecarAndSystemUiTest` |
| `STK-15` (`CR-2026-016`) | **Implemented:** Root README, License/Attribution, F-Droid `dependenciesInfo` Removal & Fastlane Storefront Metadata | `PRD-NFR-06` | `TRD §2` | `README.md`, `LICENSE`, `THIRD_PARTY_LICENSES.md`, `CONTRIBUTING.md`, `app/build.gradle.kts`, `fastlane/metadata/android/en-US/*` | `ci-verify` (`CMake` + `testDebugUnitTest` + `lintDebug`) |
| `STK-16` (`CR-2026-017`) | **Implemented:** QA Audit Remediation (`DEF-01`–`DEF-18`: 16 KB ELF alignment via NDK r28c + Oboe `1.9.3`, pre-auth allowlist, monotonic `streamId`, cellular-only readiness fix, `BottomNav` & rotation state, `ListAdapter` `DiffUtil`, accessibility) | `PRD-NFR-06`, `PRD-NFR-08`, `PRD-UX-02` | `TRD-SEC-01`, `TRD-ARCH-05`, `TRD-PERM-03` | `app/build.gradle.kts`, `LanMeshTransport`, `SyncWaveMeshManager`, `DjTokenManager`, `RadioCheckHelper`, `LocalNetworkHelper`, `MainShellActivity`, `SplashActivity`, `AppTourActivity`, adapters & layouts | `SecurityCryptoTest`, `MainShellNavigationTest`, `Phase3TelemetryAndBenchmarkTest`, `ci-verify` ELF check |
| `STK-17` (`CR-2026-018`) | **Implemented:** KISS Plain-Language UX, Receiver Connected Room Card + `TYPE_ROOM_ROSTER`, Full Member-DJ Capture/Song Relay + C++ SPSC Ring Flush, and Auto-Gain Wave Rendering | `PRD-FR-11.1..11.4`, `PRD-UX-02..11`, `PRD-NFR-07` | `TRD-DJ-01..04`, `TRD-AUDIO-08`, `TRD-UI-02..08` | `SyncWaveMeshManager`, `SyncWaveCoreService`, `LockFreeRingBuffer.hpp`, `JitterClockResampler.cpp`, `UdpStreamSocket.cpp`, `WaveformExtractor`, `WaveformView`, `TeamFragment`, `StudioFragment`, `MainShellActivity`, `strings.xml` | `MainShellNavigationTest`, `ci-verify` |
| `STK-18` (`CR-2026-019` Phase 9) | **Implemented:** OEM Battery Shield, Silent-Capture Alert, 3-Attempt Walk-Out Rejoin & `35–120 ms` Adaptive Jitter | `PRD-FR-09.6`, `PRD-FR-10.3` | `TRD-BG-04`, `TRD-CAP-04`, `TRD-SYNC-05` | `OemBatteryHelper`, `ReliabilityBannerManager`, `AudioSourceMonitor`, `AdaptiveJitterController`, `LanMeshTransport`, `RadioCheckHelper` | `Phase9ReliabilityTest`, `ci-verify` |
| `STK-19` (`CR-2026-019` Phase 10) | **Implemented:** Bundled `libopus v1.5.2` (`0x33` AEAD + PLC), Stereo Zone Roles & On-Demand Pass-the-Mic (`RECORD_AUDIO`) | `PRD-FR-09.4`, `PRD-NFR-09` | `TRD-AUDIO-10`, `TRD-DJ-01..04` | `OpusCodec.hpp/.cpp`, `OboePlaybackEngine.cpp`, `MicCaptureEngine`, `VoiceDspProcessor`, `SpatialZoneRole`, `ProfileFragment`, `StudioFragment` | `Phase10AudioQualityTest`, `SyncWaveCoreTests` |
| `STK-20` (`CR-2026-019` Phase 11) | **Implemented:** `1–4 kHz` LFM Acoustic Chirp Calibration, SQLite `v2` Per-Output Profiles & Silent-Disco Speaker Mute | `PRD-FR-06.4`, `PRD-FR-09.5` | `TRD-DB-01`, `TRD-AUDIO-06`, `TRD-AUDIO-09` | `CalibrationChirp.hpp/.cpp`, `AcousticCalibrationEngine`, `TeamDbHelper` (`v2`), `CalibrationScopeView`, `HeadsetStateReceiver`, `ProfileFragment` | `Phase11AcousticAndSilentDiscoTest`, `SyncWaveCoreTests` |
| `STK-21` (`CR-2026-019` Phase 12) | **Implemented:** Offline `:45457/get` APK Portal (`206 Range` + ABI Match + SHA-256), Coral Invite QR & `syncwave://join` Deep Link | `PRD-FR-01.4`, `PRD-UX-03` | `TRD-UI-13`, `TRD-MESH-01` | `HttpAudioSidecarServer`, `ApkShareManager`, `RoomQrCodec`, `SplashActivity`, `MemberJoinActivity`, `WaveyDialogs`, `TeamFragment` | `Phase12OfflineViralityTest`, `ci-verify` |
| `STK-22` (`CR-2026-020` `v4.2.1`) | **Implemented:** Room Avatar/Name Identity, Non-Repeating Xiaomi Battery Prompt, Immediate DJ Banner/QR Restore, Single Pause/Stop + Host Pause-All Approval, Unified `Recent Rooms` & Atomic Teardown | `PRD-UX-02..08`, `PRD-NFR-05` | `TRD-UI-02..11`, `TRD-DB-03` | `MainShellActivity`, `HomeFragment`, `ProfileFragment`, `TeamFragment`, `StudioFragment`, `SavedLogsActivity`, `SessionDao`, `OemBatteryHelper`, `LocalPlayerController`, `ControlPacket`, `SyncWaveMeshManager`, `SyncWaveCoreService` | `IssueFixesRegressionTest`, `Phase13ReleaseReadinessTest` |

---

## 5. Non-Functional & MSBTE Syllabus Traceability (`SRS-NFR-*`, `SRS §8`)

| SRS ID | Requirement | PRD ID | TRD ID | Control / Implementation | Test Case(s) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `SRS-NFR-1.1` | Skew `<= 25 ms` SLA (`<= 20 ms` target) | `PRD-NFR-01` | `TRD-NFR-01`, `TRD-SYNC-03..05` | Min-RTT filter + `SEEK_CLOSEST` + C++ `JitterClockResampler` | `TC-SYNC-01..02`, `TC-LIVE-02` |
| `SRS-NFR-1.2` | Connection handshake `<= 8 s` | `PRD-NFR-02` | `TRD-NFR-02`, `TRD-MESH-04` | Wi-Fi P2P DNS-SD + TCP handshake | `TC-NET-01`, `TC-UI-02` |
| `SRS-NFR-1.3` | `4 MB` MP3 local transfer `<= 5 s` | `PRD-NFR-03` | `TRD-NFR-03`, `TRD-PROT-03` | Direct Wi-Fi Direct TCP socket stream | `TC-NET-02` |
| `SRS-NFR-2.1` | Uninterrupted playback on peer dropout | `PRD-NFR-04` | `TRD-NFR-04`, `TRD-MESH-06` | Non-blocking peer eviction | `TC-NET-03` |
| `SRS-NFR-2.2` | Clean shutdown on session exit (`<= 2 s`) | `PRD-NFR-05` | `TRD-NFR-05`, `TRD-MESH-05` | Socket/projection stop + lock release + cache purge | `TC-SEC-02` |
| `SRS-NFR-3.1` | Room & handshake token verification | `PRD-NFR-06` | `TRD-SEC-01`, `TRD-PROT-02` | `sw_team=XXXX` + SHA-256 `HANDSHAKE` | `TC-SEC-01`, `TC-PROT-01` |
| `SRS-NFR-3.2` | Private cache file isolation (`getCacheDir()`) | `PRD-NFR-06` | `TRD-SEC-02`, `TRD-AUDIO-03` | `getCacheDir()/syncwave_tracks/` + sanitized extension | `TC-SEC-02`, `TC-SEC-03` |
| `SRS-NFR-4.1` | 1-tap mode select; 1-input + 1-tap join | `PRD-NFR-07`, `PRD-UX-02`, `PRD-UX-04` | `TRD-UI-02`, `TRD-UI-04` | Direct Activity cards & numeric `EditText` | `TC-UI-01`, `TC-UI-02` |
| `SRS-NFR-4.2` | Dynamic real-time visualizer & peer icons | `PRD-NFR-07`, `PRD-FR-06.6`, `PRD-FR-07.3` | `TRD-AUDIO-08`, `TRD-UI-03`, `TRD-UI-05` | `WaveformView` (`30 FPS`) + `PeerListAdapter` | `TC-UI-03`, `TC-FUNC-06` |
| `SRS-2.6` | Non-GMS standalone local mesh | `PRD-FR-01.4` | `TRD-ARCH-03`, `TRD-MESH-01` | `LanMeshTransport` (`NsdManager` + QR IP + `LocalOnlyHotspot`) — zero GMS dependency | `TC-NET-01` |
| `SRS-1.4` | Zero-cloud local-network operation | `PRD-OBJ-01`, `PRD-NFR-06` | `TRD-SEC-03`, `TRD-PERM-01` | `INTERNET` + `CHANGE_WIFI_MULTICAST_STATE` declared solely for local sockets/mDNS; zero external endpoints | `TC-NET-01`, `MainShellNavigationTest` |

### MSBTE K-Scheme (`316006`) Unit Alignment
- **Units I & II:** Gradle 8.x, NDK CMake, `AndroidManifest.xml`, `SyncWaveApplication` (`TC-FUNC-01`, `TC-RES-01`).
- **Unit III:** XML `ConstraintLayout`, `RecyclerView`, `SeekBar`, `EditText`, `WaveformView` (`TC-UI-01..03`).
- **Unit IV:** Foreground `Service` (`SyncWaveCoreService`), `BroadcastReceiver` (`HeadsetStateReceiver`), SQLite (`TeamDbHelper` / `SessionDao`) (`TC-BG-01`, `TC-FUNC-06`, `TC-DB-01..03`).
- **Unit V:** Unified Local IP Mesh (`LanMeshTransport` + `NsdManager` + `LocalOnlyHotspot`), `AudioPlaybackCapture` + `MediaPlayer` / `Oboe` + `libopus 1.5.2`, API-aware Runtime Permissions, `ChaCha20-Poly1305` AEAD, R8 Signed Release APK (`TC-NET-01..02`, `TC-LIVE-01..02`, `TC-SYNC-02`).

---

## 6. Future Development Change Impact Matrix (Modifiability Guide)

| Future Enhancement | Impacted PRD | Impacted TRD | Impacted Modules | Migration / Versioning |
| :--- | :--- | :--- | :--- | :--- |
| **Auto-Anchor Failover (`PARKED-01`)** | `PRD-FR-11.5`, `PRD §8` | `TRD-DJ-05`, `TRD-MESH-01..02` | `LanMeshTransport`, `ClockSyncProtocol`, `DjTokenManager` | Deterministic lowest-ID election, hotspot/group promotion & clock re-sync |
| **Multi-Track Local Playlist Queue** | `PRD-FR-04` | `TRD-PROT-03`, `TRD-AUDIO-02..03` | `TrackMetadata`, `LocalPlayerController`, `StudioFragment` | Increment `Constants.PROTOCOL_VERSION` if queue manifest added |
| **Multi-Language String Localization (`values-*/strings.xml`)** | `PRD-UX-09` | `TRD-UI-*`, `TRD-THEME-01` | `res/values-*/strings.xml`, `UserManualActivity` | Extract remaining string resources cleanly; zero wire/DB changes |
