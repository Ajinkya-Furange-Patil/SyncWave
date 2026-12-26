# TECHNICAL REQUIREMENTS DOCUMENT (TRD)

## SyncWave — Offline Mesh Multi-Device Synchronized Audio System

| Metadata Field | Value |
| :--- | :--- |
| **Document ID** | `SW-TRD-001` |
| **Version** | `4.2.1` |
| **Effective Date** | `2026-12-26` |
| **Status** | `Released & Verified (v4.2.1 Build 24)` |
| **Baseline Sources** | [SRS.md](./SRS.md), [PRD.md](./PRD.md) (`CR-2026-002`–`CR-2026-020`), [image.png](./image.png) |
| **Companion Documents** | [TRACEABILITY_MATRIX.md](./TRACEABILITY_MATRIX.md), [WIRE_PROTOCOL.md](./WIRE_PROTOCOL.md), [README.md](./README.md) |
| **Target Stack** | Native Android (`Kotlin / JVM 17` + `C++17 NDK 28.2.13676358` + `Oboe 1.9.3` + `libopus 1.5.2`), `minSdk=26` (`API 29+` Live Host), `targetSdk=34`, AGP `8.x` |

---

## Revision & Modification History

| Version | Date | Change ID | Summary of Modification | Author |
| :--- | :--- | :--- | :--- | :--- |
| `1.0.0` | `2026-12-15` | `CR-2026-001` | Initial TRD derived from [SRS.md](./SRS.md) for local audio sync via Nearby Connections, Java 17, `MediaPlayer`, and SQLite. | SyncWave Systems Architecture |
| `2.0.0` | `2026-12-15` | `CR-2026-002` | Evolved stack to lowest-footprint Kotlin + C++17 NDK (`Oboe`/`AAudio` + Lock-Free Ring Buffer + 4:1 IMA-ADPCM), Wi-Fi Direct UDP/TCP primary transport, `AudioPlaybackCapture` universal OS audio tap, `AudioPlaybackCallback` software detection, and `SyncWaveCoreService` background survival architecture. | SyncWave Systems Architecture |
| `2.1.0` | `2026-12-15` | `CR-2026-003` | Added Fixed-Anchor Star P2P + Dynamic `DJ_TOKEN` Broadcaster Handoff (`TRD-DJ-01..05`), C++ zero-decode UDP relay, Host Tap-to-Approve default (`TRD-PROT-07`), Anchor-exit stop (`PARKED-01` failover parked), and `TC-DJ-01..04`. | SyncWave Systems Architecture |
| `2.2.0` | `2026-12-15` | `CR-2026-004` | Added Wavey Coral & Cream Pastel Design System (`TRD-THEME-01`), exact hex color/radius/VectorDrawable tokens from [image.png](./image.png), `TRD-UI-01..08` contracts, and `TC-UI-04`. | SyncWave Systems Architecture |
| `2.3.0` | `2026-12-15` | `CR-2026-005` | PM & Systems Audit upgrades: Single-Shell Fragment navigation (`TRD-ARCH-05`), Android 14 `RECEIVER_EXPORTED` (`TRD-PERM-04`) & single-use `MediaProjection` fix (`TRD-DJ-04`), 3-stage Wi-Fi Direct discovery (`TRD-MESH-01`), `Oboe` 44.1/48 kHz SRC (`TRD-AUDIO-10`), UDP `stream_id` stale-DJ guard (`TRD-DJ-02`), crash-safe DB & 200-row prune (`TRD-DB-02..03`), and `TC-ARCH-01` / `TC-AUDIO-03`. | SyncWave Systems Architecture |
| `2.4.2` | `2026-12-16` | `CR-2026-006` | Play Protect compliance (`BIND_NOTIFICATION_LISTENER_SERVICE` removed; standard `AudioManager.activePlaybackConfigurations`), `BottomNavigationView` recursion fix & symmetric `SyncWave.NavIndicator`, infinite `AnimatedCoralWaveView`, zero-fake-state UI, `WaveyDialogs` custom modals/sliders, 6 Wavey avatars + Gallery photo picker, and real-time `latestLivePeakRms()` / `STREAM_SILENCE` sync. | SyncWave Systems Architecture |
| `2.5.0` | `2026-12-16` | `CR-2026-007` | Multi-path Room connection (`WifiDirectSocketTransport`: LAN UDP `45456` broadcast beacon + parallel direct TCP + DNS-SD/peers + API 29+ `WifiP2pConfig.Builder` direct group credentials), offline QR generator/Camera2 scanner (`RoomQrCodec`, `QrScannerActivity`, optional `CAMERA`), and `"Room"` UI naming. | SyncWave Systems Architecture |
| `2.6.0` | `2026-12-16` | `CR-2026-008` | First-install 4-step App Tour (`AppTourActivity` + `PREF_TOUR_COMPLETED`), expandable **User Manual** (`UserManualActivity`), **Privacy Policy** & **Contact Us** (`InfoPageActivity`), and Profile `PREFERENCES & AUDIO` + `HELP, GUIDE & LEGAL` sections. | SyncWave Systems Architecture |
| `2.7.0` | `2026-12-17` | `CR-2026-009` | Paced Studio `WaveformView` (`72` bars @ `140 ms`, `196dp` height, perceptual `sqrt` curve), `NestedScrollView` Home history container, `10`-item/page pagination + `SavedLogsActivity`, `SessionDao.openOrTouchSession` / `insertLiveSourceIfMissing`, and direct tap-to-open Saved Room in `TeamFragment` (`MainShellActivity.openSavedRoom`). | SyncWave Systems Architecture |
| `2.8.0` | `2026-12-17` | `CR-2026-010` | Deep root fixes: Host **Regenerate QR** (`refreshHostAdvertisement`, `btnRegenerateQr`), notification state reset (`syncRoomNotification` + `cancel`), `MulticastLock` + Gateway + `/24` LAN TCP sweep, `isGroupOwner` Stage 2, concurrent `Nearby` dual-transport (`SyncWaveMeshManager`), `shutdown(SHUT_RDWR)` native UDP stop, `16 KB` ARM64 ELF alignment (`-Wl,-z,max-page-size=16384`), and Universal APK (`isUniversalApk = true`). | SyncWave Systems Architecture |
| `3.0.0` | `2026-12-17` | `CR-2026-011` | **Unified Local IP Mesh & Root-Cause Socket Fix:** Restored kernel-required `INTERNET`, `CHANGE_WIFI_MULTICAST_STATE`, and `CHANGE_NETWORK_STATE` manifest permissions; removed `play-services-nearby` / `NearbyConnectionsTransport` and flaky `WifiDirectSocketTransport` main loop + `192.168.49.1` assumption; introduced `LanMeshTransport` (`NsdManager` `_syncwave._tcp.`, QR direct IP, UDP `45456` beacon, delayed Wi-Fi `/24` sweep) + `LocalNetworkHelper` (`LocalOnlyHotspot`, `WifiNetworkSpecifier`, `bindProcessToNetwork`); filtered cellular/CGNAT IPs in `RoomQrCodec`; fixed Host Hotspot readiness gate, late-joiner catch-up, and `SYNC_RESULT` sync-param retention. | SyncWave Systems Architecture |
| `3.0.1` | `2026-12-17` | `CR-2026-012` | **Phase 1 Connection Diagnostics & Peer Kick:** Added `LanMeshTransport.getDiagnosticsSnapshot()`, `SyncWaveMeshManager.getDiagnosticsReport()` / `kickPeer()`, `PeerListAdapter` tap handler, and `WaveyDialogs.showDiagnostics()` in `TeamFragment` & `MemberJoinActivity`. | SyncWave Systems Architecture |
| `3.1.0` | `2026-12-17` | `CR-2026-013` | **Phase 2 Authenticated Encryption & Admission Control:** Added C++17 & Kotlin `ChaCha20Poly1305`, `RoomCrypto` (ECDH P-256 + HMAC-SHA256 + HKDF-SHA256), `SW3\|` QR secret, `FRAME_ENC` encrypted TCP/chunked files, `v3` `1,010 B` encrypted UDP audio (`UdpStreamSocket.cpp`), replay window, Host `Ask Host`/`Open`/`Key Locked` admission UI, `LICENSE` (`Apache-2.0`), `SECURITY.md`, and `docs/WIRE_PROTOCOL.md`. | SyncWave Systems Architecture |
| `4.2.0` | `2026-12-26` | `CR-2026-014..019` | **Full Category Feature Architecture:** Added Sync Speed Check telemetry (`nativeGetSyncTelemetry`) & closed-loop `PlaybackParams` drift math (`v3.2.0`), opt-in `:45457` HTTP sidecar + Tile/Widget (`v3.3.0`), F-Droid/Fastlane metadata (`v3.4.0`), `NDK 28.2.13676358` + `16 KB` ELF alignment (`Oboe 1.9.3`, `c++_shared`, `x86_64`) & QA fixes (`v3.5.0`), KISS plain-language UI + `TYPE_ROOM_ROSTER` (`v3.6.0`), OEM battery survival + walk-out auto-rejoin + `AdaptiveJitterController` (`v3.8.0`), static `libopus v1.5.2` (`0x33` AEAD + PLC) + Stereo Zone Roles + `MicCaptureEngine` Pass the Mic (`v3.9.0`), `CalibrationChirp` LFM acoustic sync + SQLite `v2` `device_audio_profiles` + Silent Disco (`v4.0.0`), `:45457/get` `ApkShareManager` offline invite portal + `syncwave://join` (`v4.1.0`), and reproducible launch docs (`v4.2.0`). | SyncWave Systems Architecture |
| `4.2.1` | `2026-12-26` | `CR-2026-020` | **Field UX & Session Lifecycle Stabilization (`Build 24`):** Room user avatar chip & `"avatar_id"` roster sync, persistent `PREF_OEM_BATTERY_ACKNOWLEDGED`, immediate DJ banner clear (`onDjApprovalCleared`), QR cache reset on `onDestroyView()`, `TYPE_PAUSE_ALL_REQUEST`/`DECISION` Pause-All flow with Prev/Next removal, Activity-hosted launchers on `MainShellActivity`, atomic `SessionDao` child/parent cascade delete, and `IssueFixesRegressionTest`. | SyncWave Systems Architecture |

---

## 1. System Architecture & Minimal-Footprint Blueprint (`TRD-ARCH`)

### 1.1 Rationale for Language & Runtime Selection (`STK-01`)
To achieve minimum compute (CPU/RAM), minimum storage (`<= 5.0 MB` arm64 APK), and strict Android background persistence:
- **UI & Android OS Shell (`Kotlin` + XML `ViewBinding`):** Compiles directly to ART bytecode (`< 150 KB` stdlib post-R8), avoids cross-platform runtime engines (Flutter/React Native add `15–40 MB` binary + `60–120 MB` RAM) and avoids Jetpack Compose/Hilt/Room code-gen bloat.
- **Audio DSP, Ring Buffer & UDP Streaming Core (`C++17` via Android NDK + `Oboe`/`AAudio`):** Eliminates JVM garbage-collection jitter on real-time `20 ms` audio callbacks, fixes audio memory to a pre-allocated `256 KB` lock-free circular RAM buffer (`0 bytes` disk cache in Live Mode), and runs 4:1 IMA-ADPCM compression at `< 1%` CPU.
- **Primary Transport (`LanMeshTransport` + Native POSIX UDP/TCP Sockets):** Operates standalone over local Wi-Fi, Mobile Hotspot, or 1-tap `LocalOnlyHotspot` with `NsdManager` mDNS (`_syncwave._tcp.`) and `ConnectivityManager` Wi-Fi network binding—completely removing `play-services-nearby` and flaky `WifiP2pManager` P2P negotiation overhead.

### 1.2 Four-Layer Architecture (`TRD-ARCH-01`)

```
+---------------------------------------------------------------------------------------+
|                            PRESENTATION LAYER (Kotlin ui.*)                           |
|  SplashActivity | AppTourActivity | SetupActivity | MainShellActivity                 |
|  (HomeFragment | TeamFragment | StudioFragment | ProfileFragment)                     |
|  MemberJoinActivity | QrScannerActivity | SavedLogsActivity | SyncBenchmarkActivity   |
+-------------------------------------------+-------------------------------------------+
                                            | LocalBinder / Listener
+-------------------------------------------v-------------------------------------------+
|               BACKGROUND SERVICE & CONTROL LAYER (Kotlin service/mesh/cap)            |
|  SyncWaveCoreService (mediaProjection | mediaPlayback | microphone, WifiLock, Wake) |
|  AudioSourceMonitor (AudioPlaybackCallback + AudioManager.activePlaybackConfigs)      |
|  UniversalCaptureEngine (API 29+) | MicCaptureEngine + VoiceDspProcessor (VAD/AGC)    |
|  SyncWaveMeshManager <-> LanMeshTransport + HttpAudioSidecarServer + ApkShareManager   |
|  ClockSyncProtocol | AdaptiveJitterController | AcousticCalibrationEngine | ChaCha20  |
+-------------------------------------------+-------------------------------------------+
                                            | JNI Boundary (Zero-Copy DirectByteBuffer)
+-------------------------------------------v-------------------------------------------+
|                 NATIVE REAL-TIME AUDIO & SOCKET ENGINE (C++17 cpp/)                   |
|  ImaAdpcmCodec (0x31) | libopus v1.5.2 OpusCodec (0x33 + PLC) | CalibrationChirp      |
|  LockFreeRingBuffer (256 KB RAM) | JitterClockResampler | ChaCha20Poly1305 AEAD      |
|  UdpStreamSocket (45454 + Relay) | OboePlaybackEngine (AAudio / OpenSL ES + Spatial)  |
+-------------------------------------------+-------------------------------------------+
                                            | SQLite / App-Private Cache
+-------------------------------------------v-------------------------------------------+
|                             DATA & HARDWARE LAYER (data.*)                            |
|  TeamDbHelper (SQLite v2: sessions, track_history, device_audio_profiles) | SessionDao|
|  TrackCacheManager (Local Mode only: getCacheDir()/syncwave_tracks/)                  |
+---------------------------------------------------------------------------------------+
```

### 1.3 Target Package & Native Module Layout (`TRD-ARCH-02`)
Source tree under `app/src/main/`:

| Path / Package | Module / Class | Responsibility | Traces To |
| :--- | :--- | :--- | :--- |
| `kotlin/com/syncwave/app/` | `SyncWaveApplication` | Notification channel setup & singleton service locator (no DI framework bloat) | `TRD-BG-01` |
| `kotlin/.../ui/` | `SplashActivity`, `AppTourActivity`, `SetupActivity`, `MemberJoinActivity`, `QrScannerActivity`, `SavedLogsActivity`, `SyncBenchmarkActivity`, `UserManualActivity`, `InfoPageActivity`, `MainShellActivity`, `HomeFragment`, `TeamFragment`, `StudioFragment`, `ProfileFragment` | Pre-session/guide/scanner/benchmark screens + Single-Shell 4-tab container (`Home \| Room \| Player \| Profile`, `TRD-ARCH-05`, `TRD-UI-01..12`) | `SRS-4.1`, `PRD-UX-01..11` |
| `res/values/` & `res/drawable/` | `colors.xml`, `themes.xml`, `dimens.xml`, `ic_wavey_mascot.xml`, `ic_avatar_wavey_*.xml`, `ic_dj_crown.xml`, `ic_stop.xml` | Wavey coral `#EB5A47` + cream `#FAF5EC` + 7 pastel cards (`<= 25 KB` XML vectors, 0 raster mascot PNGs) | `TRD-THEME-01`, `TRD-NFR-06` |
| `kotlin/.../ui/widget/` | `WaveformView`, `PeerListAdapter`, `SessionHistoryAdapter` | Canvas waveform & RecyclerView adapters | `TRD-AUDIO-08`, `TRD-UI-02..05` |
| `kotlin/.../service/` | `SyncWaveCoreService`, `SyncWaveTileService`, `MediaSessionTrackerService` | Triple-type Foreground Service (`mediaProjection\|mediaPlayback\|microphone`), locks, Tile & Widget sync | `TRD-BG-01..04`, `TRD-UI-13` |
| `kotlin/.../cap/` | `UniversalCaptureEngine`, `MicCaptureEngine`, `VoiceDspProcessor`, `AudioSourceMonitor` | `MediaProjection` + `AudioPlaybackCapture`, on-demand Pass-the-Mic VAD/AGC capture, silence/DRM detector | `TRD-CAP-01..04` |
| `kotlin/.../mesh/` | `MeshTransport`, `LanMeshTransport`, `LocalNetworkHelper`, `RoomQrCodec`, `HttpAudioSidecarServer`, `ApkShareManager`, `SyncWaveMeshManager`, `DjTokenManager` | Unified local IP mesh (`NsdManager` `_syncwave._tcp.`, `TCP 45455`, `UDP 45456` beacon), `LocalOnlyHotspot` / `WifiNetworkSpecifier`, `:45457` WAV & `/get` offline APK portal, QR codec (`SW3\|` / `Invite`), `DJ_TOKEN` state machine | `TRD-ARCH-03`, `TRD-MESH-*`, `TRD-DJ-*` |
| `kotlin/.../sync/` | `ClockSyncProtocol`, `AdaptiveJitterController`, `AcousticCalibrationEngine`, `SyncBenchmarkRecorder`, `ClockSample`, `SyncState` | 5-sample Ping/Pong, min-RTT $\theta$, adaptive jitter (`35–120 ms`), LFM chirp calibration, CSV/MD telemetry | `TRD-SYNC-01..05` |
| `kotlin/.../audio/` | `NativeAudioBridge`, `LocalPlayerController`, `PlaybackScheduler`, `HeadsetStateReceiver`, `WaveformExtractor` | JNI bridge to C++ engine; `MediaPlayer` local-file scheduler; headset BroadcastReceiver | `TRD-AUDIO-01..10` |
| `kotlin/.../data/` | `TeamDbHelper`, `SessionDao`, `TrackCacheManager` | SQLite CRUD & Local-Mode private cache cleanup | `TRD-DB-01..03`, `TRD-SEC-02` |
| `kotlin/.../model/` | `PeerDevice`, `TrackMetadata`, `ControlPacket`, `SessionRecord`, `ShareMode` | Immutable models & `org.json` serializers | `TRD-PROT-*` |
| `kotlin/.../util/` | `PermissionHelper`, `RadioCheckHelper`, `HashUtils`, `Constants` | API-level permissions, radio gates, SHA-256, tuning constants | `TRD-PERM-*` |
| `cpp/` | `native_bridge.cpp`, `ImaAdpcmCodec.hpp/.cpp`, `OpusCodec.hpp/.cpp`, `CalibrationChirp.hpp/.cpp`, `ChaCha20Poly1305.hpp/.cpp`, `LockFreeRingBuffer.hpp`, `JitterClockResampler.cpp`, `OboePlaybackEngine.cpp`, `UdpStreamSocket.cpp` | Zero-GC C++17 audio compression (`ADPCM` + static `libopus 1.5.2`), RFC 8439 UDP AEAD, LFM chirp DSP, UDP receive/send & zero-decode Anchor relay, adaptive clock resampler, `AAudio` spatial zone mix | `TRD-NFR-06..08`, `TRD-AUDIO-10`, `TRD-DJ-02` |

### 1.4 Transport Abstraction Contract (`TRD-ARCH-03`)
`SyncWaveMeshManager` interacts solely with `MeshTransport`:
- `fun startHosting(teamCode: String, deviceName: String, callback: MeshCallback)`
- `fun startJoining(teamCode: String, deviceName: String, callback: MeshCallback)`
- `fun sendControlPacket(endpointId: String, jsonBytes: ByteArray)`
- `fun broadcastControlPacket(endpointIds: List<String>, jsonBytes: ByteArray)`
- `fun sendFile(endpointIds: List<String>, audioFileUri: Uri, meta: TrackMetadata): Long` (Local Mode)
- `fun getPeerAddresses(): Map<String, InetAddress>` (consumed by C++ `UdpStreamSocket` for direct live audio broadcast/unicast)
- `fun disconnectEndpoint(endpointId: String)` / `fun stopAll()`

### 1.5 Threading & Concurrency Model (`TRD-ARCH-04`)

| Thread / Executor | Role | Constraint |
| :--- | :--- | :--- |
| **Main (UI) Thread** | `Activity` views, `WaveformView` | Zero disk, SQLite, SHA-256, or network IO |
| **C++ `Oboe` High-Priority Audio Callback** | Pulls decoded PCM from `LockFreeRingBuffer` at real-time audio priority (`SCHED_FIFO` via AAudio) | Lock-free & allocation-free (`noexcept`, zero JNI calls inside callback) |
| **C++ UDP Receiver / Capture Loop** | Reads `AudioRecord` (`20 ms` frames) -> ADPCM encode -> `sendto()`; or `recvfrom()` -> ring buffer | `Process.THREAD_PRIORITY_URGENT_AUDIO`; avoids JVM GC pauses |
| **Control I/O Single Executor** | TCP JSON control, Wi-Fi P2P DNS-SD events, handshake timers | Serializes mesh state transitions |
| **Storage / Compute Pool (2 threads)** | `SessionDao`, `TrackCacheManager`, `WaveformExtractor` | Isolated from UI & audio threads |

### 1.6 Single-Shell Navigation Architecture (`TRD-ARCH-05`)
To eliminate bottom-navigation screen flicker and duplicate `SyncWaveCoreService` bindings across [image.png](./image.png) Screens `05`–`09`:
- **Pre-Session & Auxiliary Activities (No Bottom Bar):** `SplashActivity` (`01`/`02`), `AppTourActivity` (first-install 4-step walkthrough), `MemberJoinActivity` (`03`), `QrScannerActivity` (Camera2 + ZXing offline scan), `SetupActivity` (`04`), `UserManualActivity`, and `InfoPageActivity` (Privacy Policy / Contact Us).
- **Persistent 4-Tab Shell (`MainShellActivity`):** Hosts `HomeFragment` (`05`, SRS `ModeSelection` role), `TeamFragment` (`06`/`07`, SRS `HostDashboard` + Buffer Panel role), `StudioFragment` (`08`, SRS `SyncedPlayer` role), and `ProfileFragment` (`09`) via a single `BottomNavigationView` (`Home \| Room \| Studio \| Profile`) and shared bound `SyncWaveCoreService` lifecycle.

---

## 2. Build Configuration & Minimal Footprint Controls (`TRD-BUILD`)

| Setting / Dependency | Specification | Footprint Reason |
| :--- | :--- | :--- |
| `compileSdk` / `targetSdk` | `34` | Android 14 FGS (`mediaProjection\|mediaPlayback\|microphone`) & `MediaProjection` compliance |
| `minSdk` | `26` (`API 29+` runtime-gated for Live Universal Host) | Full Member/Local support on Android 8+; Live Capture Host on Android 10+ |
| NDK / CMake | NDK `28.2.13676358`, CMake `3.22.1`, `c++_shared` STL (`-Os`, `FLEXIBLE_PAGE_SIZES=ON`) | Small stripped `16 KB`-ELF aligned native library compatible with `Oboe` Prefab & `libopus v1.5.2` |
| `minifyEnabled` / `shrinkResources` | `true` (R8 full mode) + ABI splits (`arm64-v8a`, `armeabi-v7a`, `x86_64`) + `isUniversalApk = true` | Keeps release `arm64-v8a` APK `<= 5.0 MB` (`4,153,529 B` / `~4.0 MB` in `v4.2.1`) |
| Core Libraries | `androidx.appcompat`, `androidx.constraintlayout`, `androidx.recyclerview`, `androidx.fragment`, `com.google.oboe:oboe:1.9.3`, static `xiph/opus v1.5.2`, `com.google.zxing:core:3.5.3`, `org.json` | Zero Compose/RxJava/Dagger/Room/ML Kit/GMS Nearby bloat; `dependenciesInfo` disabled |

---

## 3. Permissions Matrix & Hardware Pre-Flight (`TRD-PERM`)

### 3.1 API-Level Manifest & Runtime Permission Matrix (`TRD-PERM-01`)

| Permission | Manifest `maxSdkVersion` | Runtime / Special Grant | Purpose |
| :--- | :--- | :--- | :--- |
| `INTERNET` | None | Install-time | **Required by Android kernel (`AID_INET`)** to open local `TCP 45455`, `UDP 45454/45456`, and `NsdManager` sockets even for zero-cloud LAN/Hotspot traffic |
| `CHANGE_WIFI_MULTICAST_STATE` | None | Install-time | Required by `WifiManager.MulticastLock` for `NsdManager` mDNS (`224.0.0.251`) and UDP discovery beacons |
| `CHANGE_NETWORK_STATE` | None | Install-time | Required by `ConnectivityManager.requestNetwork()` (`WifiNetworkSpecifier`) for 1-tap Instant Hotspot auto-join |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `ACCESS_NETWORK_STATE` | None | Install-time | Wi-Fi / Hotspot state, `LocalOnlyHotspot`, & `LinkProperties` gateway discovery |
| `BLUETOOTH`, `BLUETOOTH_ADMIN` | `maxSdkVersion="30"` | Install-time | Legacy BT state & Nearby fallback (`API 26–30`) |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | `maxSdkVersion="32"` | Runtime (`API 26–32`) | Required by OS for Wi-Fi P2P / BLE peer discovery (`API <= 32`) |
| `NEARBY_WIFI_DEVICES` | None (`neverForLocation` on `33+`) | Runtime (`API 33+`) | Required for `WifiP2pManager` & Wi-Fi Direct DNS-SD on Android `13+` |
| `BLUETOOTH_SCAN`, `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT` | None | Runtime (`API 31+`) | Nearby fallback & Bluetooth headset state detection |
| `READ_EXTERNAL_STORAGE` | `maxSdkVersion="32"` | Runtime (`API 26–32`) | Local `.mp3`/`.wav` access (`Mode B`) |
| `READ_MEDIA_AUDIO` | None | Runtime (`API 33+`) | Local `.mp3`/`.wav` access (`Mode B`, Android `13+`) |
| `POST_NOTIFICATIONS` | None | Runtime (`API 33+`) | Foreground Service persistent notification |
| `CAMERA` (`android.hardware.camera`, `required="false"`) | None | Runtime (on QR Scan tap) | Offline Room QR scanning (`QrScannerActivity` Camera2 + ZXing) |
| `FOREGROUND_SERVICE` | None | Install-time (`API 28+`) | Background execution (`SyncWaveCoreService`) |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | None | Install-time (`API 34+`) | Member playback & Local Host playback FGS type |
| `FOREGROUND_SERVICE_MEDIA_PROJECTION` | None | Install-time (`API 34+`) | Host `AudioPlaybackCapture` FGS type |
| `WAKE_LOCK` | None | Install-time | `PARTIAL_WAKE_LOCK` + `WifiLock` during screen-off streaming |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | None | User Settings Intent (Optional P1) | Prevents OEM Doze/App-Standby killing background UDP sockets |

> **Google Play Protect Compliance (`v2.3.1+`):** `AndroidManifest.xml` deliberately omits `BIND_NOTIFICATION_LISTENER_SERVICE`, `RECEIVE_SMS`, `READ_SMS`, and `BIND_ACCESSIBILITY_SERVICE` so sideloaded release APKs clear Google Play Protect Enhanced Fraud Protection (`answer/2812853`).

### 3.2 Runtime Permission Flow (`TRD-PERM-02`)
1. `PermissionHelper.getMissingMandatoryPermissions(Context, sdkInt)` returns only missing runtime permissions from `TRD-PERM-01` (excluding optional `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`).
2. `SplashActivity` requests missing permissions via `RequestMultiplePermissions`; permanent denial routes to `"Open App Settings"`.
3. `MediaProjection` system consent (`MediaProjectionManager.createScreenCaptureIntent()`) is requested **only** when Host activates `"Live Any-App Audio"` on `HostDashboardActivity`.

### 3.3 Hardware Radio Readiness Gate (`TRD-PERM-03`)
Before `startHosting()` / `startJoining()`:
1. Verify `LocalNetworkHelper.isLocalNetworkReady()` (`WifiManager.isWifiEnabled == true` **OR** `RoomQrCodec.getLocalIpv4Addresses().isNotEmpty()`), ensuring Mobile Hotspot Hosts can host even when Wi-Fi client mode is off.
2. OS Location (`LocationManager.isLocationEnabled()`) is **not** required to host/join over shared Wi-Fi, Mobile Hotspot, QR IP, or `NsdManager` mDNS — only checked on `API <= 32` when the user explicitly starts **Instant Hotspot (`LocalOnlyHotspot`)**.
3. Prompt actionable OS Wi-Fi/Hotspot Settings shortcuts if neither Wi-Fi nor a local IP interface is active.

### 3.4 Android 13/14+ BroadcastReceiver Registration Rule (`TRD-PERM-04`)
On `targetSdk = 34`, all dynamic receivers listening to OS system broadcasts (`WifiP2pManager` intents, `AudioManager.ACTION_HEADSET_PLUG`, `BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED`, `BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED`) **MUST** be registered via `ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)` to prevent `SecurityException` crashes on Android 13/14+. Internal app-only broadcasts **MUST** use `RECEIVER_NOT_EXPORTED`.

---

## 4. Background-First Survival Architecture (`TRD-BG`)

### 4.1 Dual-Type Foreground Service Lifecycle (`TRD-BG-01`)
`SyncWaveCoreService` declares `android:foregroundServiceType="mediaProjection|mediaPlayback"` and `android:exported="false"`.
- **Android 14+ Mandatory Start Order:** When Host activates Live Capture:
  1. Receive `RESULT_OK` + `Intent` from `MediaProjectionManager.createScreenCaptureIntent()`.
  2. Immediately invoke `startForeground(NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION | ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)` (or `MEDIA_PLAYBACK` alone for Member/Local Mode).
  3. Only *after* `startForeground()` completes, call `mediaProjectionManager.getMediaProjection(resultCode, data)`.
- **Persistent Notification Controls:** Displays `"SyncWave Live: <DetectedAppOrMode> • <N> Peers"` with `"Mute/Pause Stream"` and `"Stop Sync"` `PendingIntent` actions so the user controls background sync from any app (YouTube/Instagram/WhatsApp) or lock screen.

### 4.2 Locks & Network Sleep Prevention (`TRD-BG-02`)
- **CPU Wake Lock:** Acquire `PowerManager.PARTIAL_WAKE_LOCK` (`"SyncWave::CoreWakeLock"`) while session active.
- **Low-Latency Wi-Fi Lock:** Acquire `WifiManager.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "SyncWave::WifiLock")` on `API 29+` (fallback `WIFI_MODE_FULL_HIGH_PERF` on `API 26–28`). Prevents Wi-Fi chipsets from entering 100–300 ms beacon sleep intervals during screen-off streaming.

### 4.3 Non-Intrusive Host Audio Focus (`TRD-BG-03`)
- **Host in Live Capture Mode:** **MUST NOT** call `AudioManager.requestAudioFocus()` (requesting focus would immediately pause YouTube, Instagram, or WhatsApp on the Host device!).
- **Member & Local Host Playback:** Requests `AUDIOFOCUS_GAIN` (`USAGE_MEDIA`, `CONTENT_TYPE_MUSIC`); on `AUDIOFOCUS_LOSS_TRANSIENT`, ducks volume to `0.2f` locally while preserving sync clock continuity.

### 4.4 OEM Battery Optimization Onboarding (`TRD-BG-04`)
- `PowerManager.isIgnoringBatteryOptimizations(packageName)` is checked upon starting Host Live Mode; if `false`, displays a single dismissible dialog explaining why background audio streaming benefits from `"Allow Unrestricted Background Battery"` (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`).

---

## 5. Universal OS Audio Capture & Software Detection (`TRD-CAP`)

### 5.1 Single Core Audio Tap (`TRD-CAP-01`, `API 29+`)
`UniversalCaptureEngine` captures directly from Android's system audio mixer (`AudioFlinger`) via one unified pipeline:
```kotlin
val config = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
    .addMatchingUsage(AudioAttributes.USAGE_GAME)
    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
    .excludeUid(android.os.Process.myUid()) // Prevents local echo loop
    .build()

val format = AudioFormat.Builder()
    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
    .setSampleRate(48_000)
    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
    .build()

val audioRecord = AudioRecord.Builder()
    .setAudioFormat(format)
    .setBufferSizeInBytes(maxOf(minBuf, 3840 * 4)) // 3840 B = 20ms stereo 16-bit @ 48kHz
    .setAudioPlaybackCaptureConfig(config)
    .build()
```
`AudioRecord` reads exact `3,840-byte` (`960` stereo sample) chunks every `20 ms` directly into a reusable `ByteBuffer` shared via JNI to C++ (`ImaAdpcmCodec` -> `UdpStreamSocket`).

### 5.2 Universal Active Software Detection (`TRD-CAP-02`)
1. **Primary Stream Detector (Zero Special Permission):** `AudioManager.registerAudioPlaybackCallback(AudioPlaybackCallback, handler)` (`API 26+`) notifies `AudioSourceMonitor` whenever **any** app begins or pauses audio playback with `USAGE_MEDIA`, `USAGE_GAME`, or `USAGE_UNKNOWN`.
2. **Play-Protect-Clean Content Classifier (`MediaSessionTrackerService` Helper):** Inspects standard `AudioManager.activePlaybackConfigurations` (requires zero special or fraud-flagged permissions) to classify active playback (`Live: Music Stream`, `Live: Video / Movie Audio`, `Live: Game Audio`, `Live: Speech / Podcast`, or `System Audio (Live)`), updating notifications, `StudioFragment` UI via `LiveCaptureUiListener`, and peer `STREAM_START`/`STREAM_SILENCE` broadcasts.

### 5.3 Silence Gating & Power Conservation (`TRD-CAP-03`)
- C++ capture loop calculates block peak/RMS energy per `20 ms` frame (`int32 absMax`).
- If `AudioPlaybackCallback` reports active stream OR `absMax > SILENCE_THRESHOLD (16)`: stream active `20 ms` ADPCM UDP frames normally.
- If `absMax <= SILENCE_THRESHOLD` continuously for `1,500 ms` (`75` frames): transmit 1 `STREAM_SILENCE` marker packet and suspend UDP transmission until audio resumes (`< 0.5%` idle CPU, zero Wi-Fi airtime waste).

### 5.4 OS-Enforced DRM / Call Audio Boundary Detection (`TRD-CAP-04`, Resolves `AMB-10`)
- Android enforces all-zero PCM output on `AudioPlaybackCapture` for: (a) apps declaring `android:allowAudioPlaybackCapture="false"`, (b) hardware-backed DRM (`Widevine L1`), and (c) `USAGE_VOICE_COMMUNICATION` calls (live WhatsApp/carrier calls).
- If `AudioPlaybackCallback` reports an active `USAGE_MEDIA`/`GAME` playback session while `AudioRecord` delivers `>= 100` consecutive all-zero `20 ms` frames (`2,000 ms`), `AudioSourceMonitor` surfaces warning `ERR_CAPTURE_BLOCKED_OS` (`"Protected or call audio blocked by Android policy"`) on notification & Host UI.

---

## 6. Local IP Mesh Networking & State Machines (`TRD-MESH`)

### 6.1 Discovery, Addressing & Topology (`TRD-MESH-01`)
- **Primary Transport (`LanMeshTransport` + `LocalNetworkHelper` — Unified Local IP Mesh):**
  - **Interface Filtering & Binding (`RoomQrCodec` & `LocalNetworkHelper`):** Enumerates non-cellular, non-VPN RFC1918 IPv4 interfaces (prioritizing `ap*`/`swlan*`/`softap*` Hotspot interfaces, then `wlan*`, excluding `rmnet*`/`ccmni*`/`tun*` and `100.64.0.0/10` CGNAT). Binds client sockets and `ConnectivityManager.bindProcessToNetwork(wifiNetwork)` so cellular mobile data never hijacks local "no-internet" Wi-Fi/Hotspot sockets (including native C++ `UdpStreamSocket`), while preserving Dual-STA/AP SoftAP routing on Host.
  - **Path 1 (Direct QR IPv4 Payload, `RoomQrCodec`):** Host generates `SW2|<roomCode>|<lanIpsCsv>|<hotspotSsid>|<hotspotPassphrase>` QR rendered in `TeamFragment` and opens IPv4 `ServerSocket(45455)` (`0.0.0.0`) + C++ `UdpStreamSocket(45454)`. Member scans via Camera2 + ZXing `QrScannerActivity` and immediately connects TCP `45455` to all `lanIps` + `LinkProperties`/`dhcpInfo` gateways in parallel (`< 500 ms`).
  - **Path 2 (mDNS `NsdManager` `_syncwave._tcp.` + UDP `45456` Beacon):** Host registers `_syncwave._tcp.` (`SyncWave-XXXX`, TXT `sw_team=XXXX`, `sw_ip=<primaryIp>`) via `NsdManager` and sends non-cellular local broadcast UDP `45456` beacons. Member runs serialized `NsdManager` resolution + `MulticastLock`-protected UDP beacon listener for typed 4-digit Room IDs.
  - **Path 3 (1-Tap Instant Hotspot — `LocalOnlyHotspot` + `WifiNetworkSpecifier`):** When no router/Hotspot is present, Host taps **"Instant Hotspot"** in `TeamFragment` (`WifiManager.startLocalOnlyHotspot()`), embedding SoftAP SSID/WPA2 passphrase into the QR and displaying them on screen. On `API 29+`, if direct LAN TCP hasn't connected within `1,200 ms`, Member invokes `WifiNetworkSpecifier` + `ConnectivityManager.requestNetwork()`, binds to that `Network`, and connects TCP `45455`.
  - **Path 4 (Last-Resort Delayed `/24` Local Wi-Fi Sweep):** Triggered only after `3,500 ms` if QR/mDNS/gateway/Hotspot haven't connected, using a cancellable per-session executor strictly on non-cellular local subnets (shut down immediately upon `markHandshakeVerified()` or `stopAll()`).
- **Room Code (`AMB-01`):** Random 4 digits `[1000, 9999]`, regex `^[0-9]{4}$`, UI label `ROOM-XXXX` (persisted in SQLite `team_code` for schema continuity).

### 6.2 Host & Member Lifecycle State Machines (`TRD-MESH-02`)

```mermaid
stateDiagram-v2
    [*] --> HOST_IDLE
    HOST_IDLE --> ADVERTISING : startHosting(teamCode)
    ADVERTISING --> LIVE_CAPTURING : enableLiveCapture(MediaProjection)
    LIVE_CAPTURING --> LIVE_STREAMING : AudioPlaybackCallback / RMS active
    LIVE_STREAMING --> LIVE_SILENCE_STANDBY : 1500ms silence
    LIVE_SILENCE_STANDBY --> LIVE_STREAMING : audio resumes
    ADVERTISING --> PRE_BUFFERING : selectLocalTrack(uri)
    PRE_BUFFERING --> STUDIO_READY : allPeersBufferedReady
    STUDIO_READY --> LOCAL_PLAYING : PLAYBACK_CMD(PLAY)
    LOCAL_PLAYING --> HOST_IDLE : endSession()
    LIVE_STREAMING --> HOST_IDLE : endSession()
```

```mermaid
stateDiagram-v2
    [*] --> MEMBER_IDLE
    MEMBER_IDLE --> DISCOVERING : startJoining(teamCode)
    DISCOVERING --> TIMED_OUT : 15s timeout -> Retry
    TIMED_OUT --> DISCOVERING : userRetry()
    DISCOVERING --> AUTHENTICATING : connect TCP 45455
    AUTHENTICATING --> CLOCK_SYNCING : HANDSHAKE valid (<=3000ms)
    CLOCK_SYNCING --> LIVE_PLAYING : STREAM_START + UDP 45454 frames
    CLOCK_SYNCING --> BUFFERING_TRACK : TRACK_METADATA (Local Mode)
    BUFFERING_TRACK --> READY_FOR_STUDIO : file verified + BUFFERED_READY
    READY_FOR_STUDIO --> LOCAL_PLAYING : PLAYBACK_CMD(PLAY)
    LIVE_PLAYING --> MEMBER_IDLE : SESSION_ENDED / leave()
    LOCAL_PLAYING --> MEMBER_IDLE : SESSION_ENDED / leave()
```

### 6.3 Capacity, Timeouts, Teardown & Dropout Rules (`TRD-MESH-03..06`)
- **`TRD-MESH-03` (Cluster Capacity):** `MAX_PEERS = 8` verified Members. Excess connections receive `ERROR_REJECT(ROOM_FULL)` and immediate socket closure.
- **`TRD-MESH-04` (Timeouts):** Discovery timeout `15,000 ms` (with 1-tap Retry); Handshake timeout `3,000 ms` after TCP connect.
- **`TRD-MESH-05` (Graceful Teardown):** `"End Session"` broadcasts `SESSION_ENDED`, closes C++ UDP/TCP sockets, calls `MediaProjection.stop()`, releases `LocalOnlyHotspotReservation` / `WifiNetworkSpecifier` `NetworkCallback`, calls `bindProcessToNetwork(null)`, stops `SyncWaveCoreService`, releases `WakeLock`/`WifiLock`/`MulticastLock`, and deletes `getCacheDir()/syncwave_tracks/` within `<= 2,000 ms`.
- **`TRD-MESH-06` (Dropout & Late Joiner):** Disconnected Member is evicted from `activePeers` without pausing Host or surviving Members (`SRS-NFR-2.1`). If the disconnected Member held `DJ_TOKEN`, Anchor automatically reclaims `DJ_TOKEN` (`DJ_REVOKE`) so the room stays unblocked. Late joiners in Live Mode immediately receive `STREAM_START` (plus `active_dj_id`) after `SYNC_RESULT` and begin rendering from the next incoming `20 ms` UDP frame; in Local Mode they receive `TRACK_METADATA` + file transfer + catch-up `PLAY`.

### 6.4 Fixed-Anchor Dynamic Broadcaster Handoff (`TRD-DJ`)

- **`TRD-DJ-01` (`DJ_TOKEN` State Machine & Default Approval Policy):**
  - Anchor (Host's dynamic local Wi-Fi/Hotspot IPv4) is sole arbiter of `activeDjEndpointId` (initially `ANCHOR`) and `djPolicy` (`REQUIRE_APPROVAL = true` default; toggleable to `OPEN_TAKEOVER` by Anchor Host).
  - Under `REQUIRE_APPROVAL`, incoming `DJ_REQUEST` opens an Anchor notification/banner (`"Accept"` / `"Decline"`, auto-expires after `10,000 ms` with `DJ_DECISION(DECLINED_TIMEOUT)`). Anchor may also send `DJ_REVOKE` at any time (`"Reclaim DJ"`).
- **`TRD-DJ-02` (C++ Zero-Decode UDP Relay & Stale-Packet Guard):**
  - When `activeDjEndpointId != ANCHOR`, the active Member DJ sends **one single** `992 B` UDP stream (`48.4 KiB/s`) to Anchor's resolved TCP socket IP (`getAnchorAddress():45454`).
  - Anchor's `UdpStreamSocket.cpp` validates **both** `source_ip == activeDjIp` AND `packet.stream_id == activeStreamId` (dropping spoofed or stale packets from an immediately preceding DJ during `< 150 ms` swaps), copies the raw datagram via `sendto()` to all other connected Member IPs (`< 0.1 ms` hop, `< 0.2%` CPU, **zero ADPCM decode/re-encode**), and pushes one copy into Anchor's own `LockFreeRingBuffer` for local `Oboe` playback. Avoids router `ap_isolate` client-to-client drops (`AMB-12`).
- **`TRD-DJ-03` (Master Anchor Clock Normalization — Live & Local Modes):**
  - **Live Mode:** When Member B acts as DJ, Member B tags each UDP frame's `capture_ts_host_ms` in **Anchor Clock Time**:
    $$T_{\text{capture\_anchor}} = \text{elapsedRealtime}_{\text{DJ}}() - \theta_{\text{DJ}}$$
  - **Local Mode:** Member B either plays its local track through Live Capture (zero file wait) OR uploads `.mp3`/`.wav` to Anchor over TCP `45455` for Anchor redistribution (`TRACK_METADATA` -> `BUFFERED_READY`) and issues `PLAYBACK_CMD` with Anchor-normalized `target_time`. Listeners (`A, C, D`) apply their already-calibrated Anchor offset $\theta$ unchanged ($0\text{ ms}$ clock re-sync delay).
- **`TRD-DJ-04` (Member Dynamic FGS & Android 14 Single-Use `MediaProjection`):**
  - On acquiring `DJ_TOKEN` for Live Any-App Capture (`API 29+`), Member invokes `MediaProjectionManager.createScreenCaptureIntent()` (Android 14 `API 34+` enforces strictly single-use `resultData` tokens—**never** cache or reuse a previously stopped token!), calls `startForeground(..., FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION | FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)`, stops its local `OboePlaybackEngine` output, and starts `UniversalCaptureEngine`.
  - Upon `DJ_REVOKE` / yielding `DJ_TOKEN`, Member immediately stops `AudioRecord` and calls `mediaProjection.stop()` (clearing the Android OS screen-sharing indicator for privacy), then restarts `OboePlaybackEngine` listening mode.
- **`TRD-DJ-05` (Anchor Exit Teardown & Parked Failover `PARKED-01`):**
  - Current release behavior (`STOP_SESSION_ON_ANCHOR_EXIT`): when Anchor exits or loses connection, Anchor broadcasts `SESSION_ENDED(ANCHOR_CLOSED)` (and Members detect TCP `EOF`/Wi-Fi P2P group disconnect), immediately halting audio playback and returning all devices to `ModeSelectionActivity`.
  - **Parked Backlog (`PARKED-01`):** Automatic promotion of the lowest-endpoint-ID Member to new Wi-Fi Direct Group Owner (`AnchorFailoverStrategy`) is explicitly deferred/parked out of v2.1.0 scope.

---

## 7. Wire Protocol: TCP Control & Binary UDP Audio (`TRD-PROT`)

> **Authoritative `v3` Encrypted Spec:** See [`docs/WIRE_PROTOCOL.md`](./WIRE_PROTOCOL.md) for the exact `v3` wire structures (`FRAME_ENC = 3` ChaCha20-Poly1305 TCP frames, ECDH `P-256` + `HKDF-SHA256` key derivation, `SW3|` QR secrets, `1,010 B` AEAD ADPCM `0x31`, variable-length AEAD `libopus` `0x33`, `PAUSE_ALL_REQUEST` / `DECISION`, and HTTP `:45457/get`). Below summarizes the logical control messages inside encrypted `INNER_JSON` frames:

### 7.1 JSON Control Channel & Envelope (`TRD-PROT-01`..`07`, TCP Port `45455`)
Post-handshake messages wrap UTF-8 JSON inside `FRAME_ENC = 3` (`ChaCha20-Poly1305`) using `Constants.PROTOCOL_VERSION = 3` (`protocol_version = 3` backward-compatible with v1/v2 control decoders):

```json
{
  "type": "<MESSAGE_TYPE>",
  "protocol_version": 3,
  "seq": 104,
  "sender_ts_ms": 98421055,
  "payload": {}
}
```

| ID | `type` | Direction | `payload` Contract | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `TRD-PROT-02` | `HANDSHAKE` / `ERROR_REJECT` / `SESSION_ENDED` | Both / H→M | `{"team_code":"4092","device_name":"...","role":"MEMBER","udp_port":45454,"output_type":"SPEAKER","token":"<sha256>"}` | Mutual room auth (`sha256("SYNCWAVE_V1_" + teamCode)`), error codes `ROOM_FULL`/`INVALID_TOKEN`, clean exit |
| `TRD-PROT-03` | `TRACK_METADATA` / `BUFFERED_READY` / `ENTER_STUDIO` | H→M / M→H | Local Mode track metadata (`sha256`, `file_size`, `duration_ms`), binary TCP transfer length-prefixed stream (`magic + payload_size + bytes`), readiness ack | Pre-buffering & gating (`Mode B`) |
| `TRD-PROT-04` | `PLAYBACK_CMD` | H→M | `{"command":"PLAY"\|"PAUSE"\|"SEEK"\|"STOP","target_time":1025205,"position_ms":45000}` | Synchronized Local Mode transport |
| `TRD-PROT-05` | `SYNC_RESULT` / `OUTPUT_UPDATE` | H→M / M→H | `SYNC_RESULT`: `{"burst_id":1,"theta_ms":4000105,"rtt_ms":4,"quality":"GOOD"}`; `OUTPUT_UPDATE`: `{"output_type":"SPEAKER"\|"HEADSET","device_label":"..."}` | Clock offset publication & headset badge updates |
| `TRD-PROT-06` | `STREAM_START` / `STREAM_SILENCE` / `SOURCE_APP_UPDATE` | Active DJ → All (via Anchor) | `STREAM_START`: `{"stream_id":7,"dj_id":"ep_2","sample_rate":48000,"channels":2,"codec":"IMA_ADPCM","frame_ms":20,"jitter_ms":50,"source_app":"YouTube"}` | Live capture metadata & silence standby control |
| `TRD-PROT-07` | `DJ_REQUEST` / `DJ_DECISION` / `DJ_CHANGED` / `DJ_REVOKE` | M→A / A→M / A→All | `DJ_REQUEST`: `{"requester_id":"ep_2","device_name":"...","mode":"LIVE"\|"LOCAL"}`; `DJ_DECISION`: `{"approved":true,"reason":"APPROVED"\|"DECLINED"\|"TIMEOUT"}`; `DJ_CHANGED`: `{"active_dj_id":"ep_2","dj_name":"..."}` | Fixed-Anchor `DJ_TOKEN` negotiation, Tap-to-Approve flow, & instant Host reclaim |

### 7.2 Real-Time Binary UDP Wire Format (Port `45454`, `TRD-PROT-06`)
To achieve minimum CPU/network overhead (`0` JSON parsing per audio frame), live audio frames and clock calibration `PING`/`PONG` probes run natively in C++ over UDP `45454`:

1. **Binary `PING` / `PONG` Datagram (`24 bytes`, `magic=0x5357`, `codec_id=0`):**
   - `PING` (`flags=0x10`): `burst_id (u16)`, `sample_idx (u16)`, `t1_ms (i64)`.
   - `PONG` (`flags=0x11`): `burst_id (u16)`, `sample_idx (u16)`, `t1_ms (i64)`, `t2_ms (i64)`, `t3_ms (i64)` (total `32 bytes`).
2. **Self-Contained Audio Frame Datagram (`992 bytes` total, well below `1472 B` MTU):**

| Byte Offset | Size | Field | Type | Description |
| :--- | :--- | :--- | :--- | :--- |
| `0..1` | `2 B` | `magic` | `uint16` | Constant `0x5357` (`"SW"`) |
| `2` | `1 B` | `ver_codec` | `uint8` | High nibble `ver=2`, low nibble `codec_id=1` (`IMA_ADPCM`) or `2` (`PCM16`) |
| `3` | `1 B` | `flags` | `uint8` | Bit `0`: `STREAM_START`, Bit `1`: `SILENCE` |
| `4..7` | `4 B` | `stream_id` | `uint32` | Current live capture stream epoch |
| `8..11` | `4 B` | `frame_seq` | `uint32` | Monotonic 20 ms frame counter |
| `12..19` | `8 B` | `capture_ts_host_ms` | `int64` | Host `SystemClock.elapsedRealtime()` at frame capture start |
| `20..21` | `2 B` | `sample_count` | `uint16` | Stereo samples in frame (`960` = `20 ms @ 48 kHz`) |
| `22..23` | `2 B` | `adpcm_pred_l` | `int16` | Initial Left PCM sample (makes every UDP packet independently decodable!) |
| `24` | `1 B` | `adpcm_idx_l` | `uint8` | Initial Left IMA step table index (`0..88`) |
| `25..26` | `2 B` | `adpcm_pred_r` | `int16` | Initial Right PCM sample |
| `27` | `1 B` | `adpcm_idx_r` | `uint8` | Initial Right IMA step table index (`0..88`) |
| `28..31` | `4 B` | `rms_meta` | `uint16 + uint16` | Peak RMS energy (`0..32767` for live UI waveform) + reserved |
| `32..991` | `960 B` | `payload` | `uint8[960]` | `959` stereo sample pairs (`1,918` 4-bit nibbles + 1 pad nibble) packed interleaved (`L_nibble`, `R_nibble`) |

- **Bandwidth:** `992 bytes × 50 pkt/s = 49,600 B/s (~48.4 KiB/s = 396.8 kbps)` per Member stream (`4×` reduction vs raw PCM).
- **Packet Loss Handling:** Because `adpcm_pred_l/r` and `adpcm_idx_l/r` live inside each datagram, any single lost UDP packet affects only that `20 ms` slot (concealed cleanly via fade-to-last-sample PLC inside `JitterClockResampler`) without corrupting subsequent packets!

---

## 8. P2P Clock Synchronization Engine (`TRD-SYNC`)

### 8.1 Clock Source & Sign Convention (`TRD-SYNC-01`, `AMB-04`)
- All timestamps use monotonic `SystemClock.elapsedRealtime()` (`CLOCK_BOOTTIME` in C++ native code via `clock_gettime(CLOCK_BOOTTIME)` — verified identical monotonic boot-time origin as `SystemClock.elapsedRealtime()` on Android!).
- $\text{RTT}_i = (T_4 - T_1) - (T_3 - T_2)$
- $\theta_i = \frac{(T_2 - T_1) + (T_3 - T_4)}{2} = T_{\text{peer}} - T_{\text{host}}$

### 8.2 Target Execution & Virtual Time (`TRD-SYNC-02`)
- **Host-aligned Virtual Time on Member:** $T_{\text{virtual}} = \text{elapsedRealtime}() - \theta$
- **Local Mode Scheduled Execution:** $T_{\text{peer\_target}} = T_{\text{host\_target}} + \theta + \Delta_{\text{user}}$
- **Live Mode Frame Playout Time:**
  $$T_{\text{play\_member}}(k) = \text{capture\_ts\_host\_ms}(k) + L_{\text{jitter}} + \theta + \Delta_{\text{user}}$$
  where $L_{\text{jitter}} \in \{35, 50, 80\}\text{ ms}$ (default `50 ms`) and $\Delta_{\text{user}} \in [-10, +10]\text{ ms}$ (or `[-200, +200] ms` when Extended Offset is enabled).

### 8.3 5-Sample Min-RTT Filter (`TRD-SYNC-03`)
- Host dispatches `5` UDP `PING` probes spaced `40 ms` apart (`< 200 ms` total burst).
- Reject samples with $\text{RTT}_i \le 0$ or $\text{RTT}_i > 500\text{ ms}$; if `< 3` valid samples remain, retry once after `250 ms`.
- Select $k = \arg\min_i \text{RTT}_i$ and publish $\theta = \theta_k$, $\text{rtt} = \text{RTT}_k$ via `SYNC_RESULT`.

### 8.4 Periodic Recalibration & Dual-Mode Drift Correction (`TRD-SYNC-04`)
- Recalibrate every `30,000 ms` in Live Stream Mode and `60,000 ms` in Local File Mode (`SRS-FR-5.3`).
- Local Mode drift $\delta = \theta_{\text{new}} - \theta_{\text{old}}$: `|δ| <= 5 ms` silent update; `5 < |δ| <= 15 ms` brief `PlaybackParams.setSpeed()` nudge (`0.98f`/`1.02f`); `|δ| > 15 ms` `seekTo(..., SEEK_CLOSEST)`.

### 8.5 C++ Adaptive Jitter Buffer & Micro-Resampler (`TRD-SYNC-05`)
- On Member `Oboe` audio output callback (`192` or `240` frames per hardware burst):
  - Compute expected Host capture timestamp currently rendering at speaker output: $T_{\text{expected}} = T_{\text{now\_local}} - \theta - L_{\text{jitter}} - \Delta_{\text{user}}$.
  - Compare against head sample timestamp in `LockFreeRingBuffer`: $\text{err} = T_{\text{ring\_head}} - T_{\text{expected}}$.
  - If $|\text{err}| \le 3\text{ ms}$: normal 1:1 read (zero distortion).
  - If $3\text{ ms} < |\text{err}| \le 20\text{ ms}$: `JitterClockResampler` inserts or drops `1` interpolated stereo sample every `200` samples (`0.5%` pitch-imperceptible rate adjustment) until $|\text{err}| \le 2\text{ ms}$.
  - If $|\text{err}| > 25\text{ ms}$ (e.g., initial start or Wi-Fi stall recovery): fast-forward skip or insert short comfort fade to re-align within `<= 2 ms`.

---

## 9. Audio Engine, Playback Scheduling & Output Sensing (`TRD-AUDIO`)

| ID | Component / Spec | Technical Requirement |
| :--- | :--- | :--- |
| `TRD-AUDIO-01` | **Local Track Validation** | Accepts `audio/mpeg` (`.mp3`), `audio/wav`, `audio/x-wav` (`.wav`), `1 KB – 100 MB` (`> 25 MB` advisory), metadata via `MediaMetadataRetriever` (`Mode B`). |
| `TRD-AUDIO-02` | **Local Track Dispatch** | Host computes SHA-256 on Storage Pool, broadcasts `TRACK_METADATA`, streams binary track via TCP `45455` (or Nearby `Payload.Type.FILE`) with aggregate `0–100%` progress. |
| `TRD-AUDIO-03` | **Member Cache & Pre-Warm** | Local Mode writes strictly to `getCacheDir()/syncwave_tracks/<uuid>.<ext>`, validates SHA-256, invokes `MediaPlayer.prepareAsync()`, then replies `BUFFERED_READY`. (`Live Mode` performs **0 disk writes**). |
| `TRD-AUDIO-04` | **Precision Execution** | **Local Mode:** `PLAY_LEAD_TIME_MS = 1200L`; pre-seeks via `SEEK_CLOSEST` before wait; `Handler` + sub-3ms spin check executes `MediaPlayer.start()` at $T_{\text{peer\_target}}$. **Live Mode:** `OboePlaybackEngine` renders `LockFreeRingBuffer` continuously locked to `TRD-SYNC-05`. |
| `TRD-AUDIO-05` | **Pause / Seek / Stop** | **Local Mode:** `PAUSE`/`STOP` use `CONTROL_LEAD_MS = 150L`; `SEEK` uses `300 ms` + `SEEK_CLOSEST` (`<= 20 ms` target skew). **Live Mode:** Pause/Resume controlled by `STREAM_SILENCE`/`STREAM_START` or Host notification toggle. |
| `TRD-AUDIO-06` | **Manual Sync Slider** | `[-10, +10 ms]` (`1 ms` steps, `Constants.MAX_USER_OFFSET_MS = 10`) + optional `"Extended Offset (±200 ms)"` toggle for BT A2DP/video compensation. Adjusts `userOffsetMs` cleanly in C++ ring buffer or Local `PlaybackParams`. |
| `TRD-AUDIO-07` | **Service & Focus** | Hosted inside `SyncWaveCoreService` (`TRD-BG-01..03`). |
| `TRD-AUDIO-08` | **Zero-Mic Waveform** | **Local Mode:** `WaveformExtractor` (`MediaExtractor`) extracts `float[128]` peak array. **Live Mode:** `WaveformView` renders `rms_meta` from live C++ ADPCM frames at `30 FPS`. Zero `RECORD_AUDIO` permission needed (`AMB-07`). |
| `TRD-AUDIO-09` | **Output Sensing** | `HeadsetStateReceiver` (`BroadcastReceiver` for `ACTION_HEADSET_PLUG`, `BluetoothA2dp`/`BluetoothHeadset` connection broadcasts) + `AudioManager.getDevices(GET_DEVICES_OUTPUTS)` sends `OUTPUT_UPDATE` within `500 ms`. |
| `TRD-AUDIO-10` | **C++ IMA-ADPCM & Oboe HAL Rate SRC** | Stereo 4-bit IMA-ADPCM (`48 kHz`, `960`-frame blocks, `48.4 KiB/s` wire rate, `256 KB` SPSC ring buffer, `< 1%` CPU). `OboePlaybackEngine` **MUST** set `setSampleRate(48000)` + `SampleRateConversionQuality::Medium` so `44.1 kHz` budget Android HALs resample seamlessly without pitch shift or underruns. |

---

## 10. Database Schema & Data Access Contract (`TRD-DB`)

### 10.1 SQLite Schema DDL (`TRD-DB-01`)
`TeamDbHelper extends SQLiteOpenHelper` (`DATABASE_NAME = "syncwave.db"`, `DATABASE_VERSION = 2`), preserving `SRS.md §7.2` tables with `GLOB`, `ON DELETE CASCADE`, and adding `device_audio_profiles` (`v2`, `v4.0.0`):

```sql
PRAGMA foreign_keys = ON;

CREATE TABLE sessions (
    session_id INTEGER PRIMARY KEY AUTOINCREMENT,
    team_id    TEXT NOT NULL CHECK (length(team_id) = 4 AND team_id GLOB '[0-9][0-9][0-9][0-9]'),
    role       TEXT NOT NULL CHECK (role IN ('HOST', 'MEMBER')),
    timestamp  TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    peer_count INTEGER NOT NULL DEFAULT 0 CHECK (peer_count >= 0)
);

CREATE TABLE track_history (
    track_id     INTEGER PRIMARY KEY AUTOINCREMENT,
    session_id   INTEGER NOT NULL,
    track_name   TEXT NOT NULL,
    file_size    INTEGER NOT NULL CHECK (file_size >= 0),
    duration_sec INTEGER NOT NULL CHECK (duration_sec >= 0),
    FOREIGN KEY (session_id) REFERENCES sessions(session_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS device_audio_profiles (
    profile_key   TEXT PRIMARY KEY,
    device_model  TEXT NOT NULL,
    output_type   TEXT NOT NULL,
    offset_ms     INTEGER NOT NULL DEFAULT 0,
    fine_tune_ms  INTEGER NOT NULL DEFAULT 0,
    confidence    REAL NOT NULL DEFAULT 0,
    updated_at_ms INTEGER NOT NULL
);

CREATE INDEX idx_sessions_timestamp ON sessions(timestamp DESC);
CREATE INDEX idx_track_history_session ON track_history(session_id);
```
*(In Live Universal Mode, detected media changes log `track_name = "Live: " + sourceAppLabel` with `file_size = 0` and session duration seconds upon stream stop.)*

### 10.2 DAO Read/Write, Crash Safety & Bounded Retention (`TRD-DB-02`, `TRD-DB-03`)
- `TRD-DB-02`: `SessionDao` executes `openOrTouchSession()`, `updatePeakPeerCount()` (invoked **immediately** upon each `onPeerVerified()` so counts survive `SIGKILL` crashes), `insertTrackHistory()`, `device_audio_profiles` CRUD / JSON export-import, and `getAllSessionsNewestFirst()` asynchronously on the Storage Executor. `TeamDbHelper.onUpgrade(1 -> 2)` applies non-destructive table creation preserving saved rooms.
- `TRD-DB-03`: `deleteSession(sessionId)` and `clearAllHistory()` delete child `track_history` rows and `sessions` rows atomically inside SQLite transactions (while `SavedLogsActivity` / `HomeFragment` immediately end any active session & cancel foreground notifications). `openOrTouchSession()` deduplicates open room rows and auto-prunes beyond `MAX_HISTORY_ROWS = 200` oldest-first so SQLite stays `< 1 MB` (`STK-01`).

---

## 11. UI Theme Tokens, Screen Contracts, Security & Error Matrix (`TRD-THEME`, `TRD-UI`, `TRD-SEC`, `TRD-ERR`)

### 11.1 Wavey Visual Design System & Theme Tokens (`TRD-THEME-01`, Baseline: [image.png](./image.png))
All screens **MUST** implement the visual design from [image.png](./image.png) using native Material 3 Light XML themes (`Theme.Material3.Light.NoActionBar`) with Android Edge-to-Edge insets (`WindowCompat.setDecorFitsSystemWindows(window, false)`) and **zero** iOS status-bar/notch styling:

- **Color Palette (`res/values/colors.xml`):**
  - `sw_coral_primary`: `#EB5A47` (Splash canvas, Wavey body, primary pill CTAs, Studio delay bar, active nav pill)
  - `sw_coral_dark`: `#D94836` (Pressed states & wave shadow)
  - `sw_cream_bg`: `#FAF5EC` (Primary surface across Screens `02`–`09`)
  - `sw_surface_white`: `#FFFFFF` (Input pills, search bars, settings cards, floating bottom nav container)
  - `sw_text_primary`: `#1F1F1F` | `sw_text_secondary`: `#6B6660` | `sw_border_subtle`: `#E6DFD3` (`1dp` card stroke)
  - **Pastel Card Tokens:** `sw_pastel_lavender` `#D9D2F5`, `sw_pastel_sky` `#B8D9FA`, `sw_pastel_mint` `#BBE5C8`, `sw_pastel_pink` `#F7C6DB`, `sw_pastel_amber` `#FBE29D`, `sw_pastel_peach` `#F9C9A3`, `sw_pastel_teal` `#B2E4DF`
  - **Semantic Status:** `sw_status_ready` `#2E9E5B` (checkmarks, `100% Sync Ready` bar, switch active track), `sw_status_warning` `#F5A623`
- **Geometry & Typography (`res/values/dimens.xml`, `themes.xml`):**
  - Card corner radius: `20dp` (`1dp` `#E6DFD3` stroke, `0dp` heavy shadow); Pill buttons & inputs: `28dp`; Stat pills: `14dp`; Bottom nav shell: `24dp`.
  - System `sans-serif-medium` / `sans-serif` (`0 KB` font overhead; optional `< 80 KB` subsetted rounded display font if APK stays `<= 5.0 MB`).
- **Mascot & Custom Component Assets:** Wavey mascot (`ic_wavey_mascot.xml`), 6 built-in Wavey profile avatars (`ic_avatar_wavey_*.xml`), eye headers, output badges, custom SeekBar/ProgressBar drawables (`seekbar_wavey_*.xml`, `progressbar_wavey.xml`), and infinite left-to-right `AnimatedCoralWaveView` custom canvas are lightweight Android XML/Canvas assets (`~23 KB` total drawables), complemented by minimal raster `mipmap-mdpi..xxxhdpi/ic_launcher.png` fallbacks (`~22 KB` total) for PackageInstaller/launcher rendering. All modal popups use custom `WaveyDialogs` (`dialog_wavey_action.xml`, `dialog_wavey_choice.xml`, `dialog_profile_editor.xml`).

### 11.2 Presentation Contracts (`TRD-UI-01..11`)
| ID | Activity / Fragment | State & Gating Behavior |
| :--- | :--- | :--- |
| `TRD-UI-01` | `SplashActivity` (`01`) | Full `#EB5A47` coral canvas; Wavey vector mascot; runs `PermissionHelper`; shows `"Grant Permissions"` pill when missing; routes first-time users through `AppTourActivity` (`PREF_TOUR_COMPLETED`) before `02` Welcome / Home |
| `TRD-UI-02` | `MainShellActivity` / `HomeFragment` (`05`) | `#FAF5EC` canvas; `"Hello <Name>"` + circular Wavey/Gallery avatar, live readiness bar computed from `PermissionHelper` + `RadioCheckHelper`, non-repeating OEM background notice (`PREF_OEM_BATTERY_ACKNOWLEDGED`), 2×2 eye-styled pastel cards (`Create Room`, `Join Room`, `Play Song`, `Recent Rooms` launching `SavedLogsActivity` via Activity-hosted `roomHistoryLauncher` and ending active room cleanly on delete/clear), coral `"Play Any App Sound"` card, shared 4-tab bottom nav (`Home \| Room \| Player \| Profile`, `TRD-ARCH-05`) |
| `TRD-UI-03` | `TeamFragment` (`06`) | User identity header (`ivRoomUserAvatar`, `tvRoomUserName`), `"No Active Room"` / `"Room: ROOM-XXXX"` + **End Room**, Host `cardHostRoomQr` (`RoomQrCodec` `SW3\|` + `"New QR Code"` + `"Quick Hotspot"` + `"Invite Friend (No App Needed)"` `:45457/get`), `"Allow New Friends to Play"` switch, non-sticky DJ Turn & `"<Peer> wants to pause everyone"` banners, 2×3 pastel peer cards (`ivPeerAvatar` avatar + output icon + `DJ` badge + `[L]/[R]/[M]` zone pill) or Receiver room status card |
| `TRD-UI-04` | `MemberJoinActivity` (`03`) + `QrScannerActivity` | `#FAF5EC` canvas; Wavey vector; 4-digit numeric `EditText` (`ROOM-XXXX`), `"Join Room"` CTA + `"Scan Room QR Code"` launching offline Camera2 + ZXing `QrScannerActivity`; adaptive Wi-Fi/Location gating & `syncwave://join` auto-join handling |
| `TRD-UI-05` | `StudioFragment` (`08`) | Top `#EB5A47` delay bar (`"No Active Room"` / `"N Phones in Sync • Xms Delay"`), `"Control: <Name> • <Source>"`, auto-scaled `WaveformView`, dynamic Play/Pause & Stop controls (`fabPlayPause`, `btnStopPlayback` — no Prev/Next; listener Pause offers one-sided local pause w/ catch-up or `TYPE_PAUSE_ALL_REQUEST` Host prompt), BT/Timing slider + Silent Disco chip + Pass-the-Mic PTT/VAD, `"Check Sync Speed ›"` |
| `TRD-UI-06` | `SplashActivity` / `SetupActivity` (`02`, `04`) | Screen `02` `AnimatedCoralWaveView` (`"Hi I'm Wavey! What's your Room ID?"`); Screen `04` `"Pick your setup"` 2×3 pastel grid + `"Start Syncing"` CTA |
| `TRD-UI-07` | `TeamFragment` Buffer Section (`07`) | Revealed inside Room tab when Local Track is buffered; sky-blue track progress card (`"<Track> • X% Buffered"`), peer readiness rows (`Ready ✓`) with custom `progressbar_wavey`, gates `"READY TO SYNC PLAYBACK"` until all peers report `BUFFERED_READY` |
| `TRD-UI-08` | `ProfileFragment` (`09`) | Circular customizable avatar (via `MainShellActivity.launchProfilePhotoPicker` or 6 Wavey avatars), clean `"<Name>"` header + live room status, 3 real stat pills (**Rooms** tapping through to `SavedLogsActivity`, **Peers**, **Sync ms**), grouped cards **`SOUND & DEVICE`** (`Your Info`, `Audio Smoothness`, `Sound Quality (Codec)`, `My Speaker Role`, `Silent Disco Mode`, `Sound Profiles & Calibration`, `Sync Speed Check`, `Keep Playing in Background`, `Notifications`) and **`HELP & INFO`** (`How to Use`, `Privacy Policy`, `Contact & Project Info`) + `SyncWave v4.2.1` footer |
| `TRD-UI-09` | `AppTourActivity` | Cream pastel canvas; `Tour X of 4` pill + `Skip Tour`; horizontal swipe + `Back`/`Next Step`/`Start SyncWave`; 4 pastel cards explaining Overview, Connect Methods, Audio Sources, and DJ Turns; persists `PREF_TOUR_COMPLETED` |
| `TRD-UI-10` | `UserManualActivity` | Scrollable collapsible Wavey cards (`+`/`−` toggle) + top `Replay Interactive App Tour` banner; 9 sections covering QR Join, Quick Hotspot, 4-Digit Code, Saved Songs, Any-App Live + Browser Listening, DJ Turns / Local Pause vs Pause All / BT Timing / Background, Brand Battery Guides, Sound Quality + Stereo Roles + Pass the Mic, and Acoustic Calibration / Silent Disco / Offline Friend Invites |
| `TRD-UI-11` | `InfoPageActivity` (`PRIVACY` / `CONTACT`) | Privacy Policy (100% offline zero-server statement, socket/camera/storage/on-demand `RECORD_AUDIO` permission purposes, `allowBackup="false"`, `Recent Rooms -> Clear All` deletion) or Contact Us (Developer `Mst. Ajinkya Nitesh Furange`, `Computer Engineering Department`, `Vidyavardhini's Bhausaheb Vartak Polytechnic`, tap-to-dial/copy `+91 8108171769`, tap-to-email/copy `furange.ajinkya@gmail.com`) |
| `TRD-UI-12` | `SyncBenchmarkActivity` | Cream pastel live telemetry dashboard (`NativeAudioBridge.getSyncTelemetry()`, Opus/ADPCM bitrate & SNR, `AcousticGrade` A–F, `Debug.getPss()`), `15s`/`60s` empirical sampler (`SyncBenchmarkRecorder`), Clipboard Markdown export & `FileProvider` CSV sharing (`Profile -> Sync Speed Check`, `Player -> Check Sync Speed`) |
| `TRD-UI-13` | `SyncWaveTileService`, `SyncWaveWidgetProvider` & `:45457` HTTP Server | Quick Settings `TileService` (`API 34+` `PendingIntent` safe) + Home Screen `AppWidgetProvider` (`Open`/`Stop`), plus `HttpAudioSidecarServer` serving both opt-in HTML5 `/stream.wav` audio AND `:45457/get` offline friend APK portal (`ApkShareManager`, `206 Range`, `/get/sha256`, `/get/status.json`) |

### 11.3 Security & Isolation (`TRD-SEC-01..03`)
- **`TRD-SEC-01` (Room & Token Auth):** Discovery scoped to `SyncWave-XXXX` / `sw_team=XXXX`; `HANDSHAKE` verifies SHA-256 token before opening UDP stream or accepting control frames.
- **`TRD-SEC-02` (Cache & Path Safety):** Local Mode caches strictly inside `getCacheDir()/syncwave_tracks/<uuid>.<ext>` (extension whitelist `.mp3`/`.wav`; incoming `file_name` never used in paths). Live Mode writes **0 bytes** to disk.
- **`TRD-SEC-03` (Local-Network-Only Socket Confinement):** Manifest declares `android.permission.INTERNET`, `CHANGE_WIFI_MULTICAST_STATE`, and `CHANGE_NETWORK_STATE` solely because Android's Linux kernel (`AID_INET`) requires `INTERNET` for any TCP/UDP/mDNS socket (even LAN-only traffic). SyncWave opens **zero** cloud/WAN endpoints and binds client sockets to the local Wi-Fi/Hotspot `Network` (`SRS-1.4`).

### 11.4 Error Handling Catalog (`TRD-ERR-01`)
| Error Code | Condition | System Response |
| :--- | :--- | :--- |
| `ERR_PERM_DENIED` | Mandatory runtime permission refused | Stay on `SplashActivity`; offer `"Open Settings"` on permanent denial |
| `ERR_RADIO_OFF` | Wi-Fi or legacy Location disabled | Block mesh start; show OS settings dialog |
| `ERR_PROJECTION_DENIED` | Host cancelled `MediaProjection` consent | Remain in `HostDashboardActivity` idle; allow retry or Local Mode |
| `ERR_CAPTURE_BLOCKED_OS` | `>= 2000 ms` zero-PCM during active `AudioPlaybackCallback` | Show `"Protected or call audio blocked by Android policy"` (`AMB-10`) |
| `ERR_DISCOVERY_TIMEOUT` | No Host found within `20,000 ms` | Stop discovery; show `"Room not found"` + QR / retry tip |
| `ERR_ROOM_FULL` | `activePeers.size() >= 8` | Emit `ERROR_REJECT(ROOM_FULL)` and disconnect |
| `ERR_FILE_CORRUPT` | SHA-256 mismatch or `MediaPlayer` prepare failure | Purge partial cache; emit `BUFFERED_READY(FAILED)` |
| `ERR_SYNC_DEGRADED` | `< 3` valid Ping/Pong probes or `RTT > 80 ms` | Retry burst once; show amber `"High Wi-Fi Interference"` indicator |
| `ERR_DJ_REJECTED` | Anchor Host declines `DJ_REQUEST` or `10 s` approval expires | Emit `DJ_DECISION(approved=false)`; listener stays in playback state with brief toast |

---

## 12. Technical Non-Functional SLAs (`TRD-NFR`)

| ID | Metric | Target SLA | Verification |
| :--- | :--- | :--- | :--- |
| `TRD-NFR-01` | Audio synchronization skew | `<= 20 ms` target / `<= 25 ms` SLA (Local Host↔Member & Live Member↔Member) | `TC-SYNC-02`, `TC-LIVE-02` |
| `TRD-NFR-02` | Discovery + handshake latency | `<= 8,000 ms` (p95) | `TC-NET-01` |
| `TRD-NFR-03` | `4 MB` `.mp3` local pre-buffer | `<= 5,000 ms` over Wi-Fi Direct | `TC-NET-02` |
| `TRD-NFR-04` | Peer dropout isolation | `0 ms` halt on Host & remaining peers | `TC-NET-03` |
| `TRD-NFR-05` | Resource teardown latency | `<= 2,000 ms` full release of sockets, projection, locks, cache | `TC-SEC-02` |
| `TRD-NFR-06` | Storage / APK footprint | `<= 5.0 MB` release `arm64-v8a` APK; `0 B` live stream disk cache | `TC-RES-01` |
| `TRD-NFR-07` | Compute & RAM budget | `<= 40 MB` active RSS/PSS; `<= 6%` mid-range CPU (`256 KB` native ring buffer) | `TC-RES-02` |
| `TRD-NFR-08` | Background endurance | `>= 60 min` continuous screen-off / multi-app capture without OS eviction | `TC-BG-01` |

---

## 13. Verification & Test Suite (`TC-*`)

### 13.1 Native C++ & Automated Robolectric Unit Tests (`70` JVM Tests + C++ `SyncWaveCoreTests`)
- **C++ Host Suite (`app/src/main/cpp/tests/test_adpcm_ringbuffer.cpp`):** Covers `TC-ADPCM-01`, `TRD-SYNC-05`, RFC 8439 §2.8.2 ChaCha20-Poly1305 AEAD, `libopus v1.5.2` VBR encode/decode/PLC (`0x33`), `CalibrationChirp` matched-filter LFM detection, and Stereo Zone mixdown.
- **JVM / Robolectric Suites (`app/src/test/kotlin/com/syncwave/app/` — `70` tests across `14` files):** `ClockSyncProtocolTest` (`3`), `ControlPacketTest` (`1`), `PermissionAndTokenTest` (`3`), `SecurityCryptoTest` (`4`), `TeamDbAndCacheTest` (`4`), `Phase3TelemetryAndBenchmarkTest` (`6`), `Phase4SidecarAndSystemUiTest` (`3`), `Phase9ReliabilityTest` (`5`), `Phase10AudioQualityTest` (`5`), `Phase11AcousticAndSilentDiscoTest` (`5`), `Phase12OfflineViralityTest` (`4`), `Phase13ReleaseReadinessTest` (`2`), `IssueFixesRegressionTest` (`5`), and `MainShellNavigationTest` (`20`).

| Test ID | Scope | Procedure & Pass Criteria | Traces To |
| :--- | :--- | :--- | :--- |
| `TC-SYNC-01` | `ClockSyncProtocol` & `AMB-04` | Feed synthetic `(T1..T4)` bursts with `+32.4M ms` & `-5M ms` boot offsets + 1 `350 ms` spike; assert min-RTT sample chosen, `0 ms` $\theta$ error, and $T_{\text{virtual}} == T_{\text{host}}$. | `TRD-SYNC-01..03`, `AMB-04` |
| `TC-SYNC-03` | Drift deadband logic | Feed $\delta = 3, 10, 22\text{ ms}$; assert `3 ms` ignored, `10 ms` triggers speed nudge, `22 ms` triggers `SEEK_CLOSEST` / ring snap. | `TRD-SYNC-04..05` |
| `TC-ADPCM-01` | C++ `ImaAdpcmCodec` & RingBuffer | Encode/decode 1000 stereo `960`-frame blocks (`48 kHz` sine + music) in GoogleTest; assert `992 B` packet size, SNR `> 36 dB`, zero heap alloc inside audio path, and clean recovery after dropping 5% packets. | `TRD-AUDIO-10`, `TRD-PROT-06` |
| `TC-PROT-01` | JSON control parsing | Validate all packet schemas (`TRD-PROT-02..06`); assert malformed JSON or unknown version safely ignored. | `TRD-PROT-01..06` |
| `TC-DB-01` | SQLite schema & constraints | Insert `"4092"` / `"HOST"` & track; assert `"12"`, `"ABCD"`, and `"ADMIN"` fail `CHECK` constraints. | `TRD-DB-01..02` |
| `TC-DB-02` | Foreign-key cascade delete | Insert session + 2 tracks; run `deleteSession(id)`; assert `0` rows remain in both tables. | `PRD-FR-08.3`, `TRD-DB-03` |
| `TC-SEC-03` | Path traversal defense | Inject `file_name = "../../etc/passwd.mp3"`; assert path resolves inside `getCacheDir()/syncwave_tracks/<uuid>.mp3`. | `TRD-SEC-02` |

### 13.2 Physical Multi-Device & Profiling Tests
| Test ID | Scope | Procedure & Pass Criteria | Traces To |
| :--- | :--- | :--- | :--- |
| `TC-FUNC-01` | API-level permissions | Fresh install on API `28/30` and `33/34`; grant onboarding permissions; assert Home opens without requesting optional `MediaProjection`, `CAMERA`, or `RECORD_AUDIO` prematurely. | `PRD-FR-01.1..02`, `TRD-PERM-01..02` |
| `TC-FUNC-02` | Radio off gate | Disable Wi-Fi or legacy Location; tap Host/Join; assert startup blocked with settings dialog. | `PRD-FR-01.3`, `TRD-PERM-03` |
| `TC-FUNC-03` | Host room & `MAX_PEERS` | Create team; verify `TEAM-XXXX` in `<= 2 s`, DB row logged, and 9th concurrent Member rejected with `ROOM_FULL`. | `PRD-FR-02.1..03`, `TRD-MESH-03` |
| `TC-FUNC-04` | Local track pre-buffer gate | Select `4 MB` `.mp3`; assert `"READY TO SYNC PLAYBACK"` unlocks only after `BUFFERED_READY`. | `PRD-FR-04.1..04` |
| `TC-FUNC-05` | Local Play/Pause/Seek/Stop | Execute Play -> Pause -> Seek (`01:15`) -> Stop from Host; verify synchronized execution `<= 25 ms`. | `PRD-FR-06.1`, `PRD-FR-06.3` |
| `TC-FUNC-06` | Headset / Speaker sensing | Plug/unplug wired & BT headset on Member; assert Host peer badge updates within `1 s`. | `PRD-FR-07.1..03`, `TRD-AUDIO-09` |
| `TC-NET-01` | Local Hotspot/Wi-Fi connect | Shared Wi-Fi or Host Hotspot (no internet needed); join `ROOM-XXXX` via QR or `NsdManager`; assert `<= 8 s` connect with zero GMS dependency. | `PRD-NFR-02`, `TRD-MESH-01` |
| `TC-NET-02` | `4 MB` transfer benchmark | Transfer `4.0 MB` `.mp3` over Wi-Fi Direct TCP socket; assert `<= 5.0 s`. | `PRD-NFR-03`, `TRD-NFR-03` |
| `TC-NET-03` | Peer dropout isolation | Force-kill Member B mid-stream/playback; assert `0 ms` glitch on Host and Member A. | `PRD-NFR-04`, `TRD-MESH-06` |
| `TC-SYNC-02` | Local Mode acoustic skew | Dual-mic recording of click `.wav` across Host & Member speakers; assert peak onset delta `<= 25 ms` (`<= 20 ms` target). | `PRD-NFR-01`, `TRD-NFR-01` |
| `TC-LIVE-01` | Multi-app universal capture | Start Host Live Mode (`API 29+`), switch sequentially to **YouTube**, **Instagram Reels**, and **WhatsApp voice note**. Assert `AudioPlaybackCallback` detects each app automatically without per-app code, streams audio cleanly, and enters silence standby after `1.5 s` pause. | `PRD-FR-09.1..03`, `TRD-CAP-01..03` |
| `TC-LIVE-02` | Live Member-to-Member sync | Record Member 1 & Member 2 speakers simultaneously during live YouTube metronome video; assert inter-Member skew `<= 25 ms` (`<= 20 ms` target). | `PRD-FR-06.2`, `PRD-NFR-01`, `AMB-09` |
| `TC-LIVE-03` | Host focus preservation | Start Host Live Mode, then play YouTube & WhatsApp voice note; assert SyncWave does **not** steal AudioFocus or auto-pause YouTube/WhatsApp. | `TRD-BG-03` |
| `TC-LIVE-04` | DRM / Call block detection | Play Widevine L1 DRM content (or start VoIP call) while Host Live Mode active; assert zero-PCM detector triggers `ERR_CAPTURE_BLOCKED_OS` notice within `2.5 s`. | `PRD-FR-09.6`, `TRD-CAP-04`, `AMB-10` |
| `TC-BG-01` | `60-min` screen-off endurance | Stream live audio for `60 min` with Host & Member screens locked and Host in background; assert zero OS process eviction and stable sync. | `PRD-FR-10.1..03`, `PRD-NFR-10` |
| `TC-RES-01` | APK & Disk Storage Audit | Inspect release `arm64-v8a` APK size (`<= 5.0 MB`) and verify `0 bytes` written to disk during 10-minute Live Mode session. | `PRD-OBJ-06`, `PRD-NFR-09`, `TRD-NFR-06` |
| `TC-RES-02` | CPU & Memory Profiler | Profile `SyncWaveCoreService` during 48 kHz live streaming via Android Studio Profiler / `dumpsys meminfo`; assert RSS/PSS `<= 40 MB` and CPU `<= 6%`. | `PRD-OBJ-06`, `PRD-NFR-09`, `TRD-NFR-07` |
| `TC-AUDIO-01` | Local Mode lock-screen FGS | Lock phones during Local playback for `65 s`; assert uninterrupted playback and `60 s` recalibration execution. | `PRD-FR-05.3`, `PRD-FR-06.5` |
| `TC-AUDIO-02` | Sync offset slider & extended | Slide `[-10, +10 ms]` and toggle `±200 ms` extended mode during playback; assert smooth resync without clicks or crashes. | `PRD-FR-06.4`, `TRD-AUDIO-06` |
| `TC-SEC-01` | Wrong Team ID rejection | Member enters `9999` while Host advertises `4092`; assert timeout at `15 s` with zero audio leakage. | `PRD-NFR-06`, `TRD-SEC-01` |
| `TC-SEC-02` | Cache isolation & teardown | Verify Local Mode files reside strictly in `getCacheDir()/syncwave_tracks/` and purge `<= 2 s` after `SESSION_ENDED`. | `PRD-NFR-05`, `TRD-SEC-02` |
| `TC-UI-01` | Espresso UI flow & gating | Verify `1` tap mode select, `1` input + `1` tap join, and Host-only transport lock on Member. | `PRD-NFR-07`, `TRD-UI-01..05` |
| `TC-UI-02` | Onboarding speed SLA | Measure end-to-end join flow (`1` input + `1` tap + `<= 8 s` connect). | `PRD-OBJ-03`, `PRD-NFR-02` |
| `TC-UI-03` | Zero-mic waveform & badges | Verify `WaveformView` animates at ~30 FPS in both Local and Live modes without `RECORD_AUDIO`, and peer badges update dynamically. | `PRD-FR-06.6`, `TRD-AUDIO-08` |
| `TC-UI-04` | Wavey theme, strings & vector budget | Inspect `res/drawable/ic_wavey_*.xml` total size (`<= 15 KB`, zero mascot PNGs), verify Edge-to-Edge `#EB5A47`/`#FAF5EC` color tokens in `colors.xml`, and lint `strings.xml` for zero mockup typos (`Speaker`, `100% Buffered`, `Synced`, `-10ms`, `Mesh settings`, `Sessions`). | `PRD-UX-09`, `TRD-THEME-01`, `TRD-NFR-06` |
| `TC-ARCH-01` | Android 14 `RECEIVER_EXPORTED` & Shell Nav | Run on API `34` device: verify zero `SecurityException` registering `WifiP2pManager` & `HeadsetStateReceiver`, verify single-shell tab switching (`Home \| Team \| Studio \| Profile`) preserves bound service, and verify repeated `DJ_TOKEN` live re-acquisition requests fresh single-use `MediaProjection` cleanly. | `TRD-ARCH-05`, `TRD-PERM-04`, `TRD-DJ-04` |
| `TC-AUDIO-03` | `Oboe` `44.1 kHz` HAL resampling | Test Member playback on a device whose native HAL rate is `44,100 Hz` receiving `48,000 Hz` ADPCM packets for `10 min`; assert zero pitch drift and `<= 25 ms` sync. | `TRD-AUDIO-10` |
| `TC-DB-03` | Persistence after force-stop | Complete Local & Live sessions, force-stop app, relaunch `ModeSelectionActivity`; assert both sessions appear in history. | `PRD-FR-08.2`, `TRD-DB-02` |
| `TC-DJ-01` | `DJ_TOKEN` Tap-to-Approve & Reclaim | With default `REQUIRE_APPROVAL = true`, Member B taps `"Request DJ"`. Assert B cannot stream until Anchor A taps `"Accept"`; test `"Decline"` + `10 s` timeout, then test `"Reclaim DJ"` immediately revoking B's stream. | `PRD-FR-11.2`, `PRD-FR-11.4`, `TRD-DJ-01`, `TRD-PROT-07` |
| `TC-DJ-02` | `< 150 ms` handoff & C++ UDP relay | Anchor A grants `DJ_TOKEN` to Member B; B plays YouTube. Assert zero Wi-Fi/Hotspot reconnect, Anchor `UdpStreamSocket.cpp` relays `1,010 B` ADPCM / `0x33` Opus encrypted frames to Member C + local `Oboe` with `< 0.5%` relay CPU delta, and handoff finishes `<= 150 ms`. | `PRD-FR-11.1`, `PRD-FR-11.3`, `TRD-DJ-02`, `AMB-12` |
| `TC-DJ-03` | Anchor-clock continuity across DJ swap | While Member B broadcasts via `DJ_TOKEN`, measure acoustic skew between Anchor A & Member C speakers. Assert `<= 25 ms` (`<= 20 ms` target) with zero clock re-sync burst required. | `PRD-FR-11.1`, `TRD-DJ-03` |
| `TC-DJ-04` | Anchor exit clean stop (`PARKED-01`) | While Member B is actively broadcasting (`DJ_TOKEN`), terminate/exit session on Anchor A. Assert all devices stop playback cleanly within `2 s` and return to `ModeSelectionActivity`. | `PRD-FR-11.5`, `TRD-DJ-05` |
