# PRODUCT REQUIREMENTS DOCUMENT (PRD)

## SyncWave — Offline Mesh Multi-Device Synchronized Audio System

| Metadata Field | Value |
| :--- | :--- |
| **Document ID** | `SW-PRD-001` |
| **Version** | `4.2.1` |
| **Effective Date** | `2026-12-26` |
| **Status** | `Released & Verified (v4.2.1 Build 24)` |
| **Baseline Sources** | [SRS.md](./SRS.md) (IEEE Std 830-1998) + Stakeholder Mandates (`CR-2026-002`–`CR-2026-011`) + [image.png](./image.png) |
| **Companion Documents** | [TRD.md](./TRD.md), [TRACEABILITY_MATRIX.md](./TRACEABILITY_MATRIX.md), [README.md](./README.md) |
| **Course / Framework** | Mobile Application Development (`316006`) — MSBTE K-Scheme, Semester VI |
| **Target Platform** | Android-First Native (`minSdk=26` Member/Local Mode; `API 29+` Universal Capture Host; `targetSdk=34`) |

---

## Revision & Modification History

| Version | Date | Change ID | Summary of Modification | Author |
| :--- | :--- | :--- | :--- | :--- |
| `1.0.0` | `2026-12-15` | `CR-2026-001` | Initial PRD derived from [SRS.md](./SRS.md) with harmonized metrics, acceptance criteria, edge-case specifications, and bidirectional traceability IDs. | SyncWave Product & Systems Engineering |
| `2.0.0` | `2026-12-15` | `CR-2026-002` | Expanded to dual-mode architecture: added Universal Live System Audio Capture (`PRD-FR-09`), Background-First OS Survival (`PRD-FR-10`), and minimal-footprint compute/storage SLAs (`PRD-OBJ-06..07`, `PRD-NFR-09..10`) via Kotlin + C++17 NDK + Wi-Fi Direct UDP/TCP transport. | SyncWave Product & Systems Engineering |
| `2.1.0` | `2026-12-15` | `CR-2026-003` | Added Fixed-Anchor Star P2P + Dynamic `DJ_TOKEN` Broadcaster Handoff (`PRD-FR-11`) with Host Tap-to-Approve default, Anchor-exit clean stop, and parked Auto-Anchor Failover (`PARKED-01`). | SyncWave Product & Systems Engineering |
| `2.2.0` | `2026-12-15` | `CR-2026-004` | Locked 9-screen Wavey coral (`#EB5A47`) & warm cream (`#FAF5EC`) pastel Android UI system from [image.png](./image.png) (`PRD-UX-01..09`, `TRD-THEME-01`), adding Setup, Audio Buffer, and Profile & Mesh Settings views. | SyncWave Product & Systems Engineering |
| `2.3.0` | `2026-12-15` | `CR-2026-005` | PM & Systems Audit upgrades: Single-Shell Fragment navigation (`MainShellActivity`), bounded 200-session SQLite retention (`PRD-FR-08.1`), HAL-safe headphone Silent Relay guidance (`PRD-FR-09.5`), and Android 14 single-use `MediaProjection` privacy lifecycle (`PRD-FR-11.3`). | SyncWave Product & Systems Engineering |
| `2.4.2` | `2026-12-16` | `CR-2026-006` | Production & UX Polish Release: Play Protect Enhanced Fraud Protection compliance (replaced `NotificationListenerService` with `AudioManager.activePlaybackConfigurations`), eliminated all fake/implicit states (`WaveformView`, Studio banner, Profile sync `--`, real readiness), added own-developed `WaveyDialogs`, 6 Wavey avatars + Gallery picker, infinite `AnimatedCoralWaveView`, custom sliders, and active-session sync on log delete. | SyncWave Product & Systems Engineering |
| `2.5.0` | `2026-12-16` | `CR-2026-007` | Multi-Path Offline Connection Upgrade & QR Code Room Join: Added `RoomQrCodec` (`SW2\|...`) & offline Camera2 QR scanner (`QrScannerActivity`), added simultaneous LAN UDP `45456` beacon + direct TCP + API 29+ direct Wi-Fi P2P group credential connect (`WifiP2pConfig.Builder`), eliminated Hotspot-P2P split-brain, and renamed all user-facing `"Team"` / `"TEAM-XXXX"` labels to `"Room"` / `"ROOM-XXXX"`. | SyncWave Product & Systems Engineering |
| `2.6.0` | `2026-12-16` | `CR-2026-008` | First-Install Interactive App Tour (`AppTourActivity` + `PREF_TOUR_COMPLETED`), dedicated **User Manual** (`UserManualActivity`), **Privacy Policy** & **Contact Us** (`InfoPageActivity`), and reorganized **Profile** sections (`PREFERENCES & AUDIO` and `HELP, GUIDE & LEGAL`). | SyncWave Product & Systems Engineering |
| `2.7.0` | `2026-12-17` | `CR-2026-009` | Paced longer-window Studio Waveform (`72` bars @ `140 ms` step, `196dp` height), fixed Home `NestedScrollView` full list rendering (resolving 2-row `ScrollView` clipping), `10`-row/page pagination + dedicated `SavedLogsActivity` History Page for `10+` entries, live source SQLite logging, and tap-to-open Saved Log directly connected inside **Room** tab. | SyncWave Product & Systems Engineering |
| `2.8.0` | `2026-12-17` | `CR-2026-010` | In-depth networking, QR, notification & ABI root fixes: **Regenerate QR Code** (`btnRegenerateQr` + P2P group refresh & freshness timer), stale room notification cleanup (`syncRoomNotification` + `NotificationManager.cancel`), hybrid dual-transport mesh (`MulticastLock`, active Gateway + `/24` LAN TCP sweep, `isGroupOwner` Stage 2, concurrent Nearby backup discovery), `16 KB` ARM64 page alignment, and **Universal APK (`arm64-v8a` + `armeabi-v7a`)**. | SyncWave Product & Systems Engineering |
| `3.0.0` | `2026-12-17` | `CR-2026-011` | **Unified Local IP Mesh & Socket Root-Cause Fix:** Restored kernel-required `INTERNET`, `CHANGE_WIFI_MULTICAST_STATE`, and `CHANGE_NETWORK_STATE` manifest permissions (previously blocked sockets with `EACCES`), removed conflicting `WifiP2pManager` + `Nearby` main path and fixed `192.168.49.1` assumption, and introduced `LanMeshTransport` (`NsdManager` `_syncwave._tcp.` mDNS + direct QR IP + **1-Tap Instant Hotspot** via `LocalOnlyHotspot` & `WifiNetworkSpecifier` + `bindProcessToNetwork` Wi-Fi routing). Updated User Manual, App Tour, Privacy Policy, and project specs. | SyncWave Product & Systems Engineering |
| `3.0.1` | `2026-12-17` | `CR-2026-012` | **Phase 1 Diagnostics & Peer Management:** Added live Connection Diagnostics modal (`WaveyDialogs.showDiagnostics`, `SyncWaveMeshManager.getDiagnosticsReport`, `LanMeshTransport.getDiagnosticsSnapshot`) on Room & Join screens plus Host peer card inspector & `"Remove Peer"` (`kickPeer`). | SyncWave Product & Systems Engineering |
| `3.1.0` | `2026-12-17` | `CR-2026-013` | **Phase 2 Room Cryptography & Admission Control:** Added ephemeral ECDH P-256 + `HMAC-SHA256` challenge-response + `HKDF-SHA256` directional keys, pure C++17 & Kotlin RFC 8439 `ChaCha20-Poly1305` encryption on TCP (`FRAME_ENC`) and UDP (`v3` `1,010 B` with 64-frame replay window), `SW3\|` 128-bit QR secret, Host Admission Control (`Ask Host` / `Open` / `Key Locked`), root `LICENSE` (`Apache-2.0`), `SECURITY.md`, and `docs/WIRE_PROTOCOL.md`. | SyncWave Product & Systems Engineering |
| `4.2.0` | `2026-12-26` | `CR-2026-014..019` | **Sync Lab, Audio Quality, Acoustic Sync, Offline Invites & Category Release:** Added closed-loop `PlaybackParams` drift control & Sync Speed Check CSV/Markdown export, opt-in HTTP `:45457` WAV sidecar + Tile/Widget, `NDK 28.2.13676358` + `16 KB` ELF alignment + QA remediation (`DEF-01`–`DEF-18`), KISS plain-language UX + `TYPE_ROOM_ROSTER` + auto-gain waveforms, OEM battery survival shield + 3-attempt walk-out rejoin + adaptive jitter (`35–120 ms`), statically bundled `libopus v1.5.2` (`64–160 kbps` + PLC) + Stereo Zone Roles + Pass the Mic (`RECORD_AUDIO` on-demand), `1–4 kHz` Acoustic Chirp Calibration + SQLite `v2` `device_audio_profiles` + Silent Disco, and offline `:45457/get` APK sharing + Coral Invite QR (`syncwave://join`). | SyncWave Product & Systems Engineering |
| `4.2.1` | `2026-12-26` | `CR-2026-020` | **Field UX & Session Lifecycle Stabilization (`Build 24`):** Room header user avatar/name badge & `"avatar_id"` peer roster sync; persistent non-repeating Xiaomi OEM battery acknowledgment & dialog de-overlapping; non-sticky DJ banner + preserved QR bitmap across tabs; focused Player controls (Play/Pause + Stop; one-sided Pause vs Host-approved Pause Everyone); Activity-hosted `roomHistoryLauncher` / `profilePhotoLauncher`; and atomic `Recent Rooms` / Profile / `Clear All` room teardown. | SyncWave Product & Systems Engineering |

> **Modification Rule:** All future edits to product scope, user flows, or acceptance criteria MUST increment the version, log a `CR-YYYY-NNN` entry above, and propagate updates to [TRD.md](./TRD.md) and [TRACEABILITY_MATRIX.md](./TRACEABILITY_MATRIX.md) per [README.md §4](./README.md#4-modification--change-management-workflow-future-development).

---

## 1. Executive Summary & Product Vision

### 1.1 Problem Statement
Students, travelers, and small groups frequently want shared synchronized audio across nearby phones—whether playing local tracks offline or watching videos and listening to media from **YouTube, Instagram, WhatsApp, browsers, or streaming apps**—without internet access, cloud accounts, or bulky speakers. Implementing separate integrations for each third-party media app is brittle, impossible for closed platforms, and bloats app size. Meanwhile, heavy cross-platform frameworks (Flutter, React Native, JVM-only streaming buffers) consume excessive RAM, battery, and storage and struggle to survive Android background restrictions.

### 1.2 Product Vision
**SyncWave** is a minimal-footprint, background-first native Android system (`Kotlin + C++17 NDK`) that turns nearby smartphones into a synchronized wireless audio cluster over a **Unified Local IP Mesh** (**Shared Wi-Fi router, Mobile Hotspot, or 1-Tap Instant Local Hotspot** using `NsdManager` mDNS, QR Direct IP, and raw TCP/UDP sockets — with zero cloud servers). It operates through a single **universal core audio entry point** alongside local file playback:

1. **Universal Live System Audio Mode (New in v2.0):** Running reliably in the background, SyncWave taps Android's universal system audio mix (`AudioPlaybackCapture`, API 29+), automatically detects when any supported app (YouTube, Instagram, WhatsApp media/voice notes, browsers, games) starts or pauses audio, compresses frames via ultra-lightweight 4:1 C++ ADPCM (`48 KB/s`), and broadcasts timestamped packets for `<= 25 ms` Member-to-Member synchronization with **zero disk caching**.
2. **Local File Pre-Buffer Mode (SRS Baseline):** Pre-buffers local `.mp3`/`.wav` files across peers and schedules exact `MediaPlayer.start()` triggers achieving `<= 20 ms` target (`<= 25 ms` SLA) skew across **both Host and Members**.

### 1.3 Product Objectives & Success Metrics (KPIs)

| ID | Objective | Measurable KPI / Target | Verifiable Method | Traces To |
| :--- | :--- | :--- | :--- | :--- |
| `PRD-OBJ-01` | **Zero-Infrastructure Mesh Audio** | 100% of discovery, streaming/file transfer, clock sync, and playback runs with no internet router or cellular data | Test with SIM removed / cellular off & no internet AP | `SRS-1.4`, `SRS-2.5` |
| `PRD-OBJ-02` | **Echo-Free Synchronization** | Target skew `<= 20 ms` (SLA `<= 25 ms`) across Host + Members in Local Mode, and across all Members in Live Mode | Dual-device acoustic / timestamp telemetry (`TC-SYNC-02`, `TC-LIVE-02`) | `SRS-1.1`, `SRS-NFR-1.1`, `SRS-FR-6.3` |
| `PRD-OBJ-03` | **Frictionless Onboarding** | Mode choice in `1 tap`; Team join in `1 input + 1 tap`; peer connection handshake `<= 8 s` | Timed UI & connection telemetry test (`TC-UI-02`, `TC-NET-01`) | `SRS-NFR-1.2`, `SRS-NFR-4.1` |
| `PRD-OBJ-04` | **Fast Pre-Buffering** | Pre-buffer transfer of a `4 MB` `.mp3` track over Wi-Fi Direct completes in `<= 5 s` per session baseline | Transfer duration benchmark (`TC-NET-02`) | `SRS-NFR-1.3` |
| `PRD-OBJ-05` | **MSBTE K-Scheme Excellence** | 100% alignment with Course `316006` Units I–V (`Service`, `BroadcastReceiver`, `SQLite`, `MediaPlayer`, Runtime Permissions) | Syllabus compliance audit (`TRACEABILITY_MATRIX.md`) | `SRS-3.2`, `SRS-8` |
| `PRD-OBJ-06` | **Lowest Compute & Storage Footprint** | Release arm64 APK `<= 5.0 MB`; active background RSS/PSS `<= 40 MB`; background CPU `<= 6%`; `0 bytes` live stream disk cache | APK Analyzer + Android Studio Profiler (`TC-RES-01`, `TC-RES-02`) | `STK-01`, `TRD-NFR-06..07` |
| `PRD-OBJ-07` | **Universal App Audio & Background Survival** | Captures YouTube, Instagram, WhatsApp media & any `USAGE_MEDIA`/`GAME` app via 1 universal OS core; runs continuously `>= 60 min` screen-off | Multi-app capture & screen-off endurance test (`TC-LIVE-01`, `TC-BG-01`) | `STK-02`, `STK-03`, `TRD-CAP-01` |

---

## 2. Target Users, Personas & Stakeholders

### 2.1 Primary User Personas

| ID | Persona | Role | Goals & Needs | Pain Points Addressed | Technical Profile |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `PRD-USR-01` | **Host ("Session DJ / Broadcaster")** | Creates team, shares Team ID, switches seamlessly between **Live Any-App Share** (opens YouTube/Instagram/WhatsApp while SyncWave runs in background) or **Local Track Sync**, monitors peer outputs | Background app must keep running reliably when switching to YouTube/Instagram or locking screen; minimal battery/RAM drain | Switching apps kills fragile background services; copying media links or building per-app downloaders fails constantly | Android `10+` (for Universal Capture Host) or `8.0+` (Local File Host) |
| `PRD-USR-02` | **Member ("Listener")** | Enters 4-digit Team ID, auto-syncs clock, receives live ADPCM audio or local track offline, listens via speaker or headphones, fine-tunes sync if needed | Instant audio with zero clutter, uninterrupted playback with screen locked, low battery & storage impact | Re-buffering pauses, bloated apps filling phone storage, audio stopping on screen off | Android `8.0+` (`API 26+`); `<= 40 MB` RAM impact |

### 2.2 Secondary Stakeholders (`PRD-USR-03`)
- **MSBTE Evaluators & Examiners:** Assess Course `316006` Android architecture (`Service`, `BroadcastReceiver`, `SQLite`, `MediaPlayer`) plus systems-level NDK audio optimization.
- **Android / NDK Development Team:** Require exact JNI, binary UDP packet, `AudioPlaybackCapture`, and Foreground Service specifications.

---

## 3. Product Scope, Boundaries & Operating Environment

### 3.1 Scope Definition

| Category | Features Included in v2.0 | Explicitly Out-of-Scope / OS-Restricted |
| :--- | :--- | :--- |
| **Stack & Footprint** | Native **Kotlin + C++17 NDK** (`AAudio`/`Oboe` + lock-free ring buffer + 4:1 IMA-ADPCM), XML `ViewBinding` (no Compose/Flutter/RN), R8 shrink (`<= 5.0 MB` arm64 APK) | Heavy cross-platform runtimes (Flutter, React Native, Electron); cloud analytics SDKs |
| **Networking** | **Unified Local IP Mesh:** Shared Wi-Fi / Mobile Hotspot (`NsdManager` `_syncwave._tcp.` mDNS + `UDP 45456` beacon + `TCP 45455`), **Authenticated Room QR (`SW3\|...`)**, **Quick Hotspot** (`LocalOnlyHotspot` + API 29+ `WifiNetworkSpecifier`), and `ConnectivityManager` Wi-Fi socket/process binding (`TRD-MESH-01`) | Cloud servers, WAN Internet relay, Cellular audio streaming, Google Nearby / legacy Wi-Fi Direct auto-collision |
| **Universal Audio Capture** | Single OS core point via `MediaProjection` + `AudioPlaybackCapture` (`API 29+`) for YouTube, Instagram, WhatsApp voice notes/videos, browsers, games (`USAGE_MEDIA`, `USAGE_GAME`, `USAGE_UNKNOWN`); auto-detect active playback via `AudioPlaybackCallback` + `AudioManager.activePlaybackConfigurations`; plus on-demand `RECORD_AUDIO` Pass-the-Mic & Acoustic Chirp Calibration | **OS-Prohibited Audio (`AMB-10`):** Widevine L1 hardware DRM (Netflix/Prime/DRM movies), apps with `allowAudioPlaybackCapture="false"`, live bidirectional VoIP/cellular calls (`USAGE_VOICE_COMMUNICATION`), and iOS/Windows clients |
| **Local File Sync** | Local `.mp3` and `.wav` selection & encrypted TCP file transfer with `<= 20 ms` (`<= 25 ms` SLA) Host + Member synchronization (`SRS-FR-4..6`) | Cloud streaming accounts or multi-track deck DJ mixing |
| **Background Execution** | Dual-type `SyncWaveCoreService` (`mediaProjection\|mediaPlayback`), `WifiLock` (`WIFI_MODE_FULL_LOW_LATENCY`), `PARTIAL_WAKE_LOCK`, battery exemption onboarding | Root-only `/dev/snd` HAL hooking or Xposed/Magisk system audio mods |
| **Persistence** | Local SQLite (`sessions`, `track_history` logging local files & detected live source apps) | Cloud account sync |

### 3.2 Canonical Terminology & Harmonized Rules
1. **Room ID Format (`AMB-01`):** 4-digit numeric code `^[0-9]{4}$` (`1000`–`9999` generated), displayed in UI as **`ROOM-XXXX`** (e.g., `ROOM-4092`, renamed from `TEAM-XXXX` in `v2.5.0`), stored in SQLite column `team_code` as `"4092"`, advertised via `NsdManager` `_syncwave._tcp.` (`SyncWave-4092`, TXT `sw_team=4092`), LAN UDP beacon `SW_ROOM|4092|...`, and authenticated QR payload `SW3|4092|...`.
2. **Latency Targets (`AMB-02` & `AMB-09`):**
   - **Local File Mode (`Host ↔ Member` & `Member ↔ Member`):** Target skew `<= 20 ms`, hard SLA `<= 25 ms`.
   - **Universal Live Capture Mode (`Member ↔ Member`):** Target skew `<= 20 ms`, hard SLA `<= 25 ms` between all Members.
   - **Universal Live Capture Mode (`Host Screen Video ↔ Member Speakers`):** Bounded wireless jitter buffer `L_jitter` (`35 ms` Ultra-Low / `50 ms` Balanced / `80 ms` Stable) since Android cannot delay third-party app rendering on Host (`AMB-09`); Host monitors silently or via headphones for echo-free room playback, or co-listens in Silent Disco / multi-room setups.
3. **Sync Fine-Tuning Slider (`AMB-03`):** Primary slider spans `[-10 ms, +10 ms]` in `1 ms` steps (`SRS-UI-5`), with an optional `"Extended Offset (±200 ms)"` toggle for Bluetooth A2DP sink delay compensation.
4. **Virtual Time Equation (`AMB-04`):** With $\theta = \frac{(T_2 - T_1) + (T_3 - T_4)}{2} = T_{\text{peer}} - T_{\text{host}}$, Host-aligned virtual time on a Member is $T_{\text{virtual}} = \text{elapsedRealtime}() - \theta$, and target playout timestamp is $T_{\text{peer\_target}} = T_{\text{host\_target}} + \theta + \Delta_{\text{user}}$.
5. **Fixed Anchor vs. Dynamic DJ (`STK-04`, `AMB-12`):** The original team creator (`Host`) remains the **Network Anchor** (resolved dynamically via its real local Wi-Fi/Hotspot IPv4 — never hardcoded `192.168.49.1`) and **Master Reference Clock** for the entire session, whereas audio playback/broadcast ownership moves via a lightweight **`DJ_TOKEN`** (`< 150 ms` handoff) without tearing down the room. Anchor exit ends the session cleanly; auto-promotion failover is parked (`PARKED-01`).

---

## 4. End-to-End User Journeys

```mermaid
flowchart LR
    A[SplashActivity: Permissions Check] --> B[ModeSelectionActivity]
    B -->|1-Tap Create Team| C[HostDashboardActivity]
    B -->|1-Tap Join Team| D[MemberJoinActivity]
    B -->|History List| B

    C --> E{Choose Sharing Mode}
    E -->|Live Any-App Audio API 29+| F[Grant MediaProjection Consent -> Background Service Active]
    F --> G[User Opens YouTube / Instagram / WhatsApp]
    G --> H[Auto-Detect Active Audio -> Stream Timestamped ADPCM UDP Frames]
    H --> I[Members Sync & Play Live in Background]

    E -->|Local Audio File .mp3/.wav| J[Pick Local File -> Pre-Buffer to Peers]
    J --> K[All Peers BUFFERED_READY -> Tap READY TO SYNC PLAYBACK]
    K --> L[SyncedPlayerActivity: Zero-Echo Local Sync]

    D -->|Enter 4-Digit ID + Tap Join| M[Discover Host -> Handshake -> Clock Sync]
    M --> I
    M --> L
```

### 4.1 Critical Edge & Recovery Journeys
- **App Switching in Live Mode:** Host switches to YouTube, pauses YouTube, opens Instagram Reels, then plays a WhatsApp voice note. SyncWave stays alive in the background, detects silence between switches (pausing UDP packet flood after `1.5 s`), and instantly resumes synchronized streaming when the next app plays audio (`PRD-FR-09.3`).
- **DRM / Protected Audio Encountered:** Host plays a Widevine L1 protected movie or takes a live VoIP call; SyncWave detects `2,000 ms` of OS-enforced digital silence while `AudioPlaybackCallback` is active and shows a clear notification `"Protected or call audio blocked by Android policy"` (`PRD-FR-09.6`).
- **Screen Locked Mid-Session:** Foreground `SyncWaveCoreService` + `WifiLock` + `PARTIAL_WAKE_LOCK` keep audio capture/playback and UDP sync stable with screens off (`PRD-FR-10`).
- **Member Requests to Change Song (`DJ_TOKEN`):** Member B taps `"Request DJ"`; Anchor Host taps `"Approve"` (default policy), Member B starts streaming its own YouTube/Instagram/WhatsApp or local track through Anchor's zero-decode UDP relay while all clocks stay synced (`PRD-FR-11`).
- **Anchor Host Exits:** Active playback stops immediately for all devices and `SESSION_ENDED` returns Members cleanly to `ModeSelectionActivity` (`PRD-FR-11.5`; auto-failover parked in `PARKED-01`).

---

## 5. Functional Product Requirements

**Priority Legend:** `P0` = Mandatory (`MUST`/`SHALL`); `P1` = High-value (`SHOULD`); `P2` = Optional (`MAY`).

### 5.1 Epic 1: Device Initialization, Permissions & Radio Readiness (`PRD-FR-01`)

| Req ID | Priority | Requirement Specification | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-FR-01.1` | `P0` (`MUST`) | Upon launch on `SplashActivity`, the app **MUST** evaluate all runtime permissions required for the active Android API level (`26–34+`). | `SRS-FR-1.1`, `TRD-PERM-01` |
| `PRD-FR-01.2` | `P0` (`MUST`) | If mandatory runtime permissions are missing, UI **MUST** show a `"Allow Permissions"` CTA for Nearby Wi-Fi, Bluetooth Scan/Connect/Advertise, Location (`<= API 32`), Audio Media, and Notifications (`API 33+`), with an `"Open App Settings"` fallback on permanent denial. On-demand permissions (`MediaProjection`, `CAMERA` for QR scan, and `RECORD_AUDIO` for Pass the Mic / Acoustic Chirp) **MUST NOT** block onboarding (`SplashActivity`), being requested only when the user invokes those features. | `SRS-FR-1.2`, `TRD-PERM-02` |
| `PRD-FR-01.3` | `P0` (`MUST`) | Before Host advertising or Member discovery starts, the app **MUST** verify Wi-Fi or an active Hotspot/LAN IPv4 interface (`isLocalMeshReady`) is active, prompting Wi-Fi/Hotspot activation if absent (allowing Mobile Hotspot Hosts even when Wi-Fi client mode is off). | `SRS-FR-1.3`, `TRD-PERM-03` |
| `PRD-FR-01.4` | `P0` (`MUST`) | Discovery/transport **MUST** operate standalone over standard local IP networking (`LanMeshTransport`: QR direct IP, `NsdManager` `_syncwave._tcp.` mDNS, UDP `45456` beacon, and 1-tap `LocalOnlyHotspot` + `WifiNetworkSpecifier`) with zero Google Play Services (`play-services-nearby`) dependency. | `SRS-2.6`, `STK-10`, `TRD-ARCH-03` |

**Acceptance Criteria (`AC-01`):** Fresh install passes permission gating on API `28/30/33/34` (`TC-FUNC-01`); radio-off gate blocks startup cleanly (`TC-FUNC-02`); works on non-GMS AOSP/Wi-Fi Direct devices (`TC-NET-01`).

---

### 5.2 Epic 2: Host Team Creation & Advertising (`PRD-FR-02`)

| Req ID | Priority | Requirement Specification | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-FR-02.1` | `P0` (`MUST`) | Tapping `"Create Team (Host)"` **MUST** generate a 4-digit code (`1000`–`9999`), insert a `HOST` session in SQLite, and display `TEAM-XXXX` in `HostDashboardActivity`. | `SRS-FR-2.1`, `TRD-MESH-01`, `TRD-DB-01` |
| `PRD-FR-02.2` | `P0` (`MUST`) | Host **MUST** bind TCP control port `45455` + UDP audio/sync port `45454`, register `NsdManager` `_syncwave._tcp.` (`SyncWave-XXXX`), emit non-cellular IPv4 QR payloads, and optionally launch 1-tap `LocalOnlyHotspot` when no router/hotspot is available. | `SRS-FR-2.2`, `TRD-MESH-01..02` |
| `PRD-FR-02.3` | `P0` (`MUST`) | Host **MUST** accept up to `8` concurrent verified Members (`MAX_PEERS = 8`), rejecting excess peers with `ROOM_FULL` and updating the live Member roster. | `SRS-FR-2.3`, `TRD-MESH-03` |
| `PRD-FR-02.4` | `P0` (`MUST`) | Host **MUST** provide an `"End Session"` action (both in UI and persistent notification) that terminates capture/playback, stops Wi-Fi Direct group/advertising, releases `WakeLock`/`WifiLock`, and clears temp files within `2 s`. | `SRS-NFR-2.2`, `TRD-MESH-05`, `TRD-BG-03` |

**Acceptance Criteria (`AC-02`):** Hosting starts in `<= 2 s`, creates `HOST` DB record, and enforces `MAX_PEERS = 8` (`TC-FUNC-03`, `TC-DB-01`).

---

### 5.3 Epic 3: Member Discovery, Verification & Mesh Join (`PRD-FR-03`)

| Req ID | Priority | Requirement Specification | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-FR-03.1` | `P0` (`MUST`) | `MemberJoinActivity` **MUST** accept a 4-digit numeric Team ID (`inputType="number"`) and initiate discovery in `1 input + 1 tap`. | `SRS-FR-3.1`, `SRS-NFR-4.1`, `TRD-UI-04` |
| `PRD-FR-03.2` | `P0` (`MUST`) | Upon resolving matching Host IP via QR payload, `NsdManager`, or LAN beacon, Member **MUST** bind to the active Wi-Fi `Network`, connect to Host TCP `45455`, and auto-complete `HANDSHAKE` token verification within `3,000 ms` without user dialogs. | `SRS-FR-3.2`, `SRS-NFR-3.1`, `TRD-PROT-02` |
| `PRD-FR-03.3` | `P0` (`MUST`) | Verified Member **MUST** log a `MEMBER` SQLite row, emit its initial `OUTPUT_UPDATE`, enter background-capable listening state, and transition automatically into `SyncedPlayerActivity` when Live Stream or Local Studio starts. | `SRS-FR-3.3`, `TRD-MESH-02` |
| `PRD-FR-03.4` | `P1` (`SHOULD`) | Discovery timeout at `15 s` **SHOULD** show an inline `"Team not found / Retry"` option retaining the entered code. | `SRS-NFR-1.2`, `TRD-MESH-04` |

**Acceptance Criteria (`AC-03`):** Wrong Team ID is rejected (`TC-SEC-01`); valid Team ID connects offline in `<= 8 s` (`TC-NET-01`).

---

### 5.4 Epic 4: Local Audio Selection, Pre-Buffering & File Verification (`PRD-FR-04` — Mode B)

| Req ID | Priority | Requirement Specification | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-FR-04.1` | `P0` (`MUST`) | In Local File Mode, Host **MUST** allow selecting local `.mp3` / `.wav` files (`<= 100 MB`, advisory badge `> 25 MB`) via system audio picker. | `SRS-FR-4.1`, `TRD-AUDIO-01` |
| `PRD-FR-04.2` | `P0` (`MUST`) | Host **MUST** compute SHA-256, send `TRACK_METADATA`, and stream the binary track over TCP (`Payload.Type.FILE` in fallback transport) with real-time per-peer progress (`0–100%`). | `SRS-FR-4.2`, `TRD-PROT-03`, `TRD-AUDIO-02` |
| `PRD-FR-04.3` | `P0` (`MUST`) | Member **MUST** store the file in `Context.getCacheDir()/syncwave_tracks/`, verify byte length & SHA-256, pre-prepare `MediaPlayer`, and return `BUFFERED_READY`. | `SRS-FR-4.3`, `SRS-NFR-3.2`, `TRD-AUDIO-03` |
| `PRD-FR-04.4` | `P0` (`MUST`) | `"READY TO SYNC PLAYBACK"` **MUST** stay disabled until `>= 1` connected Member reports `BUFFERED_READY`; tapping it broadcasts `ENTER_STUDIO`. | `SRS-UI-3`, `TRD-UI-03` |
| `PRD-FR-04.5` | `P1` (`SHOULD`) | Late joiners in Local File Mode **SHOULD** automatically receive the active track, clock calibration, and catch-up playback command. | `SRS-FR-4.2`, `TRD-MESH-06` |

**Acceptance Criteria (`AC-04`):** `4 MB` `.mp3` transfers in `<= 5 s` (`TC-NET-02`), stays inside `getCacheDir()` (`TC-SEC-02`), and gates Studio CTA on `BUFFERED_READY` (`TC-FUNC-04`).

---

### 5.5 Epic 5: P2P Network Clock Synchronization (`PRD-FR-05`)

| Req ID | Priority | Requirement Specification | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-FR-05.1` | `P0` (`MUST`) | Immediately upon handshake, Host and Member **MUST** run a 5-sample UDP `PING`/`PONG` burst using `SystemClock.elapsedRealtime()`, filtering by minimum RTT to publish $\theta = T_{\text{peer}} - T_{\text{host}}$ via `SYNC_RESULT`. | `SRS-FR-5.1`, `TRD-SYNC-01..03` |
| `PRD-FR-05.2` | `P0` (`MUST`) | Members **MUST** maintain $T_{\text{virtual}} = \text{elapsedRealtime}() - \theta$ (`AMB-04` correction) inside the C++ native sync engine. | `SRS-FR-5.2`, `AMB-04`, `TRD-SYNC-02` |
| `PRD-FR-05.3` | `P0` (`MUST`) | Clock sync **MUST** re-calibrate periodically (`30 s` in Live Stream Mode; `60 s` in Local File Mode) and apply deadband-filtered drift correction (`<= 5 ms` ignore, `6–15 ms` smooth speed/resampling nudge, `> 15 ms` snap/seek). | `SRS-FR-5.3`, `TRD-SYNC-04` |

**Acceptance Criteria (`AC-05`):** Unit tests pass `TC-SYNC-01` & `TC-SYNC-03` with `0 ms` sign-convention error.

---

### 5.6 Epic 6: Synchronized Playback & Fine-Tuning (`PRD-FR-06`)

| Req ID | Priority | Requirement Specification | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-FR-06.1` | `P0` (`MUST`) | In Local Mode, Host **Play** broadcasts `PLAYBACK_CMD(PLAY)` with `target_time = T_now + 1200`; all devices execute `MediaPlayer.start()` at that exact aligned millisecond. | `SRS-FR-6.1`, `SRS-FR-6.2`, `TRD-AUDIO-04` |
| `PRD-FR-06.2` | `P0` (`MUST`) | In Live Mode, Members render incoming `20 ms` ADPCM frames via C++ `AAudio`/`Oboe` at $T_{\text{play}} = T_{\text{capture\_host}} + L_{\text{jitter}} + \theta + \Delta_{\text{user}}$, locking all Members within `<= 25 ms` (`<= 20 ms` target). | `STK-03`, `TRD-AUDIO-04`, `TRD-SYNC-05` |
| `PRD-FR-06.3` | `P0` (`MUST`) | In Local Mode, **Pause**, **Seek** (`SEEK_CLOSEST`), and **Stop** propagate within `<= 20 ms` target (`<= 25 ms` SLA). | `SRS-FR-6.3`, `TRD-AUDIO-05` |
| `PRD-FR-06.4` | `P0` (`MUST`) | `SyncedPlayerActivity` **MUST** provide the `[-10 ms, +10 ms]` (`1 ms` step) fine-tuning slider (`SRS-UI-5`) plus an optional `"Extended Offset (±200 ms)"` toggle for Bluetooth A2DP or live-video alignment. | `SRS-FR-6.4`, `AMB-03`, `TRD-AUDIO-06` |
| `PRD-FR-06.5` | `P0` (`MUST`) | Both Local Playback and Live Capture/Stream **MUST** execute inside Foreground Service `SyncWaveCoreService`. | `SRS-3.2`, `TRD-BG-01` |
| `PRD-FR-06.6` | `P0` (`MUST`) | `SyncedPlayerActivity` **MUST** animate a real-time waveform visualizer (pre-computed `WaveformExtractor` for local tracks; C++ RMS energy envelope for live streams) with **zero `RECORD_AUDIO` permission**. | `SRS-UI-5`, `AMB-07`, `TRD-AUDIO-08` |

**Acceptance Criteria (`AC-06`):** Local skew `<= 25 ms` across Host & Members (`TC-SYNC-02`); Live Member-to-Member skew `<= 25 ms` (`TC-LIVE-02`); slider works cleanly without crashes (`TC-AUDIO-02`).

---

### 5.7 Epic 7: Real-Time Audio Output Monitoring (`PRD-FR-07`)

| Req ID | Priority | Requirement Specification | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-FR-07.1` | `P0` (`MUST`) | Every device **MUST** run `HeadsetStateReceiver` (`BroadcastReceiver` for `ACTION_HEADSET_PLUG` + Bluetooth A2DP/HFP + `AudioDeviceCallback`) classifying `HEADSET` vs `SPEAKER`. | `SRS-FR-7.1`, `AMB-06`, `TRD-AUDIO-09` |
| `PRD-FR-07.2` | `P0` (`MUST`) | Output changes **MUST** emit `OUTPUT_UPDATE` to Host within `500 ms`. | `SRS-FR-7.2`, `TRD-PROT-05` |
| `PRD-FR-07.3` | `P0` (`MUST`) | Host peer lists **MUST** dynamically display `"Speaker"` vs `"Headphones"` badges. | `SRS-FR-7.3`, `TRD-UI-03` |

**Acceptance Criteria (`AC-07`):** Wired/BT headset plug/unplug updates Host badge within `1 s` (`TC-FUNC-06`).

---

### 5.8 Epic 8: Local Session History Persistence (`PRD-FR-08`)

| Req ID | Priority | Requirement Specification | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-FR-08.1` | `P0` (`MUST`) | SQLite `sessions` and `track_history` **MUST** persist each hosted/joined session (updating `peer_count` immediately on each verified peer join for crash safety, auto-pruning beyond `200` oldest sessions) and played local track or detected live source app (e.g., `"Live: YouTube"`). | `SRS-FR-8.1`, `SRS-FR-8.2`, `TRD-DB-01`, `TRD-DB-02` |
| `PRD-FR-08.2` | `P0` (`MUST`) | `ModeSelectionActivity` **MUST** list sessions newest-first with Team ID, Role, Date/Time, Peak Peer Count, and Track/Source names. | `SRS-FR-8.2`, `TRD-DB-02` |
| `PRD-FR-08.3` | `P0` (`MUST`) | Users **MUST** be able to delete individual logs (cascading to `track_history`) or clear all history after confirmation. | `SRS-FR-8.3`, `TRD-DB-03` |

**Acceptance Criteria (`AC-08`):** Survives process kill (`TC-DB-03`); cascade delete removes child rows (`TC-DB-02`).

---

### 5.9 Epic 9: Universal Live System Audio Capture & Auto-Detection (`PRD-FR-09` — Mode A)

| Req ID | Priority | Requirement Specification | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-FR-09.1` | `P0` (`MUST`) | On Android `10+` (`API 29+`), tapping `"Share Any App Audio (Live)"` on Host **MUST** request single `MediaProjection` authorization and initialize one universal `AudioPlaybackCapture` pipeline capturing `USAGE_MEDIA`, `USAGE_GAME`, and `USAGE_UNKNOWN` while excluding SyncWave's own UID (`excludeUid`). | `STK-02`, `TRD-CAP-01` |
| `PRD-FR-09.2` | `P0` (`MUST`) | SyncWave **MUST** detect active playback from any media software universally (YouTube, Instagram, WhatsApp media/voice notes, Chrome, Spotify, local players) via `AudioManager.AudioPlaybackCallback` and `AudioManager.activePlaybackConfigurations` without Play Protect restricted `NotificationListenerService` or per-app SDK adapters. | `STK-02`, `STK-03`, `TRD-CAP-02` |
| `PRD-FR-09.3` | `P0` (`MUST`) | Host **MUST** automatically begin UDP `20 ms` IMA-ADPCM frame streaming when audio becomes active (`RMS > silence_threshold` or `AudioPlaybackCallback` active) and enter low-power silence standby (`STREAM_SILENCE`) after `1,500 ms` of continuous silence, instantly re-syncing when the user plays the next video/app. | `STK-01`, `STK-03`, `TRD-CAP-03`, `TRD-PROT-06` |
| `PRD-FR-09.4` | `P0` (`MUST`) | Live audio streaming **MUST** use RAM-only circular buffers (`0 bytes` written to storage) and compress stereo `48 kHz` audio in C++ using 4:1 IMA-ADPCM (`48 KB/s` per stream). | `STK-01`, `TRD-AUDIO-10` |
| `PRD-FR-09.5` | `P1` (`SHOULD`) | Host **SHOULD** allow selecting a jitter preset (`Ultra-Low 35 ms`, `Balanced 50 ms` default, `Stable 80 ms`) and display a clear advisory recommending **Wired/BT Headphone Monitoring** for echo-free Single-Room Silent Relay (`AMB-09`, since setting Host media volume to `0` mutes `AudioPlaybackCapture` on certain OEM HALs). | `AMB-09`, `TRD-UI-03` |
| `PRD-FR-09.6` | `P0` (`MUST`) | If Android OS blocks capture (Widevine L1 DRM, app `allowAudioPlaybackCapture="false"`, or `USAGE_VOICE_COMMUNICATION` phone/VoIP call) resulting in `>= 2,000 ms` of all-zero PCM during active playback, SyncWave **MUST** alert the user via notification/status `"Protected or call audio blocked by Android policy"` instead of streaming silent garbage. | `AMB-10`, `TRD-CAP-04` |

**Acceptance Criteria (`AC-09`):** Playing YouTube, Instagram Reel, and WhatsApp voice note in sequence triggers automatic detection, live Member playback within `<= 25 ms` Member-to-Member skew, silence standby when paused, and zero audio files written to disk (`TC-LIVE-01..04`).

---

### 5.10 Epic 10: Background-First OS Survival & Low-Compute Operation (`PRD-FR-10`)

| Req ID | Priority | Requirement Specification | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-FR-10.1` | `P0` (`MUST`) | `SyncWaveCoreService` **MUST** remain active in the background when the Host switches to YouTube/Instagram/WhatsApp or locks the screen, exposing live status (`"Syncing: <Source> • N Peers"`) and a 1-tap `"Stop Sync"` button in the persistent notification. | `STK-01`, `STK-02`, `TRD-BG-01` |
| `PRD-FR-10.2` | `P0` (`MUST`) | Active sessions **MUST** hold `PowerManager.PARTIAL_WAKE_LOCK` and `WifiManager.WifiLock` (`WIFI_MODE_FULL_LOW_LATENCY` on API 29+) and **MUST NOT** request Host `AUDIOFOCUS_GAIN` during Live Capture (preventing third-party media apps from pausing). | `STK-01`, `TRD-BG-02`, `TRD-BG-03` |
| `PRD-FR-10.3` | `P1` (`SHOULD`) | On first Live Host start, SyncWave **SHOULD** check `PowerManager.isIgnoringBatteryOptimizations()` and offer a one-tap opt-in prompt to prevent aggressive OEM background killing (MIUI/OneUI/ColorOS). | `STK-01`, `TRD-BG-04` |

**Acceptance Criteria (`AC-10`):** Host streams YouTube for `60 min` with screen off or app minimized with zero OS service termination (`TC-BG-01`).

---

### 5.11 Epic 11: Dynamic Broadcaster Handoff (`DJ_TOKEN`, `PRD-FR-11`)

| Req ID | Priority | Requirement Specification | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-FR-11.1` | `P0` (`MUST`) | SyncWave **MUST** keep the Anchor Host fixed at its connected local Wi-Fi/Hotspot IPv4 and Master Clock while allowing audio source ownership (`DJ_TOKEN`) to transfer to any connected Member in `<= 150 ms` without dropping sockets or resetting clock offsets. | `STK-04`, `TRD-DJ-01`, `TRD-DJ-03` |
| `PRD-FR-11.2` | `P0` (`MUST`) | **Host Tap-to-Approve Default Policy:** By default (`requireDjApproval = true`), when a Member taps `"Request DJ"`, the Anchor Host **MUST** receive a real-time prompt/notification (`"Accept"` / `"Decline"`, expiring after `10 s`). Host **MAY** toggle `"Require DJ Approval"` OFF in `HostDashboardActivity` for open takeover. | `STK-04`, `TRD-DJ-01`, `TRD-PROT-07` |
| `PRD-FR-11.3` | `P0` (`MUST`) | Once granted `DJ_TOKEN`, the active Member DJ **MUST** stream its own Universal Live Audio (`API 29+`, requesting fresh Android 14 single-use `MediaProjection` consent per Live DJ acquisition and releasing it immediately upon `DJ_REVOKE`) or Local File playback via the Anchor's zero-decode C++ UDP relay to all other Members + Anchor speaker. | `STK-04`, `AMB-12`, `TRD-DJ-02`, `TRD-DJ-04` |
| `PRD-FR-11.4` | `P0` (`MUST`) | The Anchor Host **MUST** retain a 1-tap `"Reclaim DJ"` override in `SyncedPlayerActivity` and the persistent notification to revoke `DJ_TOKEN` and resume control at any time. | `STK-04`, `TRD-DJ-01`, `TRD-PROT-07` |
| `PRD-FR-11.5` | `P0` (`MUST`) | **Anchor Exit Policy & Parked Failover (`PARKED-01`):** When the original Anchor Host exits or disconnects, active playback **MUST** stop immediately and `SESSION_ENDED` **MUST** close the session cleanly for all Members. Automatic promotion of a Member to new Network Anchor is explicitly **parked (`PARKED-01`)** for future development. | `STK-04`, `SRS-NFR-2.2`, `TRD-DJ-05` |

**Acceptance Criteria (`AC-11`):** Default `Request DJ` blocks until Host taps Accept (`TC-DJ-01`); accepted Member streams YouTube seamlessly through Anchor relay (`TC-DJ-02`) with `<= 25 ms` listener skew (`TC-DJ-03`); Anchor exit stops all playback cleanly (`TC-DJ-04`).

---

## 6. User Experience & Screen Requirements (`PRD-UX`, Wavey 9-Screen System)

All screens follow the visual layout, Wavey mascot identity, coral `#EB5A47` + warm cream `#FAF5EC` palette, and pastel card tokens defined in [image.png](./image.png) and `TRD-THEME-01` (rendered as lightweight XML `VectorDrawable`s with Android Edge-to-Edge bars—never iOS notches or leftover template labels).

| Screen ID | Mockup Ref & Activity / View | Core UI Elements & User Rules | Traces To |
| :--- | :--- | :--- | :--- |
| `PRD-UX-01` | `01 • Splash Screen` (`SplashActivity`) | Full coral `#EB5A47` canvas; centered Wavey mascot; bold white `"SyncWave"` + waveform accent; API-aware permission check; bottom `"Grant Permissions"` pill CTA when missing. | `SRS-UI-1`, `TRD-THEME-01` |
| `PRD-UX-02` | `05 • Home` (`MainShellActivity` / `HomeFragment`) | Top Wavey/Gallery avatar + `"Hello <User>"` + Bell (`SetupActivity`); real hardware/permission readiness bar; 2×2 eye-styled pastel cards (`"Create Room"`, `"Join Room"`, `"Play Song"`, `"Recent Rooms"` opening `SavedLogsActivity`); coral `"Play Any App Sound"` card; paginated Recent Rooms list (`Clear All` stops any active room & clears DB/notif cleanly); non-repeating OEM background banner (`v4.2.1`); shared 4-tab bottom nav (`Home \| Room \| Player \| Profile`, `TRD-ARCH-05`). | `SRS-UI-2`, `SRS-NFR-4.1`, `STK-05`, `TRD-ARCH-05` |
| `PRD-UX-03` | `06 • Room` (`TeamFragment`) | Self avatar + name chip; `"No Active Room"` / `"Room: ROOM-XXXX"` + **End Room**; live Host **Room QR Card** (`SW3\|`, `"New QR Code"`, `"Quick Hotspot"`, `"Invite Friend (No App Needed)"` `:45457/get`); Admission & `"Allow New Friends to Play"` switch; non-sticky DJ Turn & `"<Name> wants to pause everyone"` approval banners; `Phones in Room` pastel grid displaying peer avatars, output icons, DJ badge & `[L]/[R]/[M]` zone tags; Receiver Connected Room status card. | `SRS-UI-3`, `STK-02`, `STK-04` |
| `PRD-UX-04` | `03 • Join Room` (`MemberJoinActivity` + `QrScannerActivity`) | Warm cream `#FAF5EC`; centered Wavey mascot; `"Join a Room"`; 4-digit numeric pill input (`ROOM-XXXX` display / `^[0-9]{4}$`); coral `"Join Room"` button (`1 input + 1 tap`) + outlined **`"Scan Room QR Code"`** launching offline Camera2 + ZXing `QrScannerActivity` + inline retry & `syncwave://join` deep-link support. | `SRS-UI-4`, `SRS-NFR-4.1` |
| `PRD-UX-05` | `08 • Player` (`StudioFragment`) | Top coral delay pill (`"No Active Room"` / real `"N Phones in Sync • Xms Delay"`); real `"Control: <Name> • <Source>"`; `WaveformView` (quiet baseline when idle; auto-scaled track peaks or live audio RMS); seek bar + Play/Pause & Stop controls (listeners pause only their own phone with live catch-up or ask Host to pause everyone); **Pass the Mic** (PTT / Hands-Free) & Timing/BT adjust drawer; `"Check Sync Speed ›"`. | `SRS-UI-5`, `STK-02`, `STK-04` |
| `PRD-UX-06` | `02 • Welcome` & `04 • Pick Your Setup` (`SplashActivity` / `SetupActivity`) | Screen `02` `AnimatedCoralWaveView` (`"Hi I'm Wavey! What's your Room ID?"`); Screen `04` `"Pick your setup"` 2×3 pastel grid + `"Start Syncing"` CTA. | `STK-05`, `TRD-UI-06` |
| `PRD-UX-07` | `07 • Audio Buffer` (`TeamFragment` Buffer Panel) | `"Audio Buffer"` inside Room tab during Local Track transfer; sky-blue track progress card; peer readiness rows (`Ready ✓`); `"READY TO SYNC PLAYBACK"` gated until connected peers report ready. | `SRS-UI-3`, `PRD-FR-04.4`, `TRD-UI-07` |
| `PRD-UX-08` | `09 • Profile` (`ProfileFragment`) | `"Profile"`; circular Wavey/Gallery avatar (`6` themes or Gallery photo via `MainShellActivity`); real display `<Name>` + live room status; 3 real stat pills (**Rooms** -> opens `SavedLogsActivity`, **Peers**, **Sync ms** or `--`); `SOUND & DEVICE` (`Your Info`, `Audio Smoothness`, `Sound Quality (Codec)`, `My Speaker Role`, `Silent Disco Mode`, `Sound Profiles & Calibration`, `Sync Speed Check`, `Keep Playing in Background`, `Notifications`) and `HELP & INFO` (`How to Use`, `Privacy Policy`, `Contact & Project Info`) + `SyncWave v4.2.1` footer. | `STK-05`, `PRD-FR-10.3`, `TRD-UI-08` |
| `PRD-UX-09` | **Wavey Visual Design System & Clean Strings** | **MUST** render custom Wavey controls/modals (`WaveyDialogs`, custom sliders, pill cards), unify `"Room"` labels across UI (`Connected Peers`, `Home \| Room \| Studio \| Profile`), and render all art via XML `<vector>` (`<= 15 KB`). | `STK-01`, `STK-05`, `TRD-THEME-01` |
| `PRD-UX-10` | **First-Install Interactive App Tour** (`AppTourActivity`) | Automatically launched once on first install after permission grant (`PREF_TOUR_COMPLETED`); 4 swipeable pastel walkthrough slides (`Overview`, `3 Ways to Connect`, `Live vs Local Audio`, `DJ Handoff & Studio`) with animated indicator pills, `Skip Tour` / `Back` / `Next Step` / `Start SyncWave`, plus replay action in User Manual. | `STK-05`, `TRD-UI-09` |
| `PRD-UX-11` | **User Manual, Privacy Policy & Contact Us** (`UserManualActivity`, `InfoPageActivity`) | Expandable step-by-step manual covering every connection method (QR, Hotspot/Wi-Fi LAN, Wi-Fi Direct), live & local audio sharing modes, DJ handoff, fine sync slider, offline permission privacy statement, and developer academic attribution (`Mst. Ajinkya Nitesh Furange`, `Computer Engineering Department`, `Vidyavardhini's Bhausaheb Vartak Polytechnic`, `+91 8108171769`, `furange.ajinkya@gmail.com`). | `STK-05`, `TRD-UI-10`, `TRD-UI-11` |

---

## 7. Product-Level Non-Functional Requirements (`PRD-NFR`)

| ID | Category | Requirement | Target / Threshold | Traces To |
| :--- | :--- | :--- | :--- | :--- |
| `PRD-NFR-01` | **Performance (Sync)** | Inter-device skew (Local Host↔Member; Live Member↔Member) | Target `<= 20 ms`; Hard SLA `<= 25 ms` | `SRS-NFR-1.1`, `AMB-02` |
| `PRD-NFR-02` | **Performance (Connect)** | Discovery + handshake completion | `<= 8 s` (p95) | `SRS-NFR-1.2` |
| `PRD-NFR-03` | **Performance (Transfer)** | Pre-buffer delivery for `4 MB` `.mp3` over Wi-Fi Direct | `<= 5 s` per single peer link | `SRS-NFR-1.3` |
| `PRD-NFR-04` | **Fault Tolerance** | Member dropout during playback/streaming | `0 ms` interruption on Host & surviving peers | `SRS-NFR-2.1` |
| `PRD-NFR-05` | **Resource Cleanup** | Shutdown of radios, `MediaProjection`, locks, and temp cache | `100%` cleanup `<= 2 s` after session exit | `SRS-NFR-2.2` |
| `PRD-NFR-06` | **Security & Privacy** | Room/token isolation + private cache + local-only socket confinement | `INTERNET`, `CHANGE_WIFI_MULTICAST_STATE`, `CHANGE_NETWORK_STATE` declared solely for local OS TCP/UDP/mDNS sockets; zero cloud endpoints; `getCacheDir()` (`0700`) | `SRS-NFR-3.1`, `SRS-NFR-3.2` |
| `PRD-NFR-07` | **Usability** | Tap counts and real-time UI feedback | `1` tap mode select; `1` input + `1` tap join; `< 1 s` badge updates | `SRS-NFR-4.1`, `SRS-NFR-4.2` |
| `PRD-NFR-08` | **Compatibility** | Android OS coverage | Member/Local Mode: `API 26+`; Universal Live Capture Host: `API 29+` | `SRS-2.4`, `AMB-11` |
| `PRD-NFR-09` | **Compute & Storage** | Minimal APK size, RAM, CPU, and storage usage | `<= 5.0 MB` arm64 release APK; `<= 40 MB` active RSS; `<= 6%` CPU; `0 B` live stream disk cache | `STK-01`, `TRD-NFR-06..08` |
| `PRD-NFR-10` | **Background Survival** | Continuous background & screen-off reliability | `>= 60 min` continuous streaming without OS eviction | `STK-01`, `TRD-BG-01..04` |

---

## 8. Release Roadmap & Prioritization

| Release | Scope | Key Deliverables | Status |
| :--- | :--- | :--- | :--- |
| **v1.0.0 (SRS Baseline)** | Local File Sync MVP | 5 Activities, `TeamDbHelper`, `HeadsetStateReceiver`, local `.mp3`/`.wav` sync | Integrated |
| **v2.0.0** | **Low-Footprint Universal Audio + Background** | Kotlin + C++17 NDK (`AAudio`/Oboe + ADPCM), Wi-Fi Direct UDP/TCP (`Nearby` fallback), `AudioPlaybackCapture` universal capture, `AudioPlaybackCallback` app detection, `SyncWaveCoreService` | Integrated |
| **v2.1.0** | **Fixed-Anchor `DJ_TOKEN` Broadcaster Handoff** | `DJ_TOKEN` audio source swap (`<= 150 ms`), Host Tap-to-Approve default policy, Anchor C++ zero-decode UDP relay, clean Anchor-exit stop (`PARKED-01` documented) | Integrated |
| **v2.2.0** | **Wavey 9-Screen Android UI Design System** | Exact coral (`#EB5A47`), warm cream (`#FAF5EC`), 7-pastel card theme, `<vector>` Wavey mascot (`<= 15 KB`), Setup, Audio Buffer, and Profile & Mesh Settings screens ([image.png](./image.png)) | Integrated |
| **v2.3.0** | **Production Hardening & Audit Fixes** | Single-Shell `MainShellActivity` (`TRD-ARCH-05`), Android 14 `RECEIVER_EXPORTED` & single-use `MediaProjection`, 3-stage Wi-Fi Direct discovery, `Oboe` `44.1/48 kHz` SRC, C++ `ci-verify` tests, 200-row DB auto-prune | Integrated |
| **v2.4.2** | **Play Protect Clean, Zero-Fake-State & Custom Wavey UI** | Removed `NotificationListenerService` for Google Play Protect clearance; replaced all fake defaults with real live telemetry; added own-developed `WaveyDialogs`, 6 Wavey avatars + Gallery photo picker, infinite `AnimatedCoralWaveView`, custom sliders, and real-time live audio waveform & Standby sync | Integrated |
| **v2.5.0** | **Multi-Path P2P/LAN Discovery, QR Room Join & `"Room"` Rename** | Added `RoomQrCodec` (`SW2\|...`) & offline Camera2/ZXing `QrScannerActivity`, `UDP 45456` LAN beacon + `TCP 45455`, API 29+ direct Wi-Fi P2P group credential join, Hotspot-P2P split-brain fix, and unified `"Room"` (`ROOM-XXXX`) branding | Integrated |
| **v2.6.0** | **First-Install App Tour, User Manual, Privacy & Contact Us** | Added swipeable 4-step `AppTourActivity` (`PREF_TOUR_COMPLETED`), expandable `UserManualActivity`, custom `InfoPageActivity` (`Privacy Policy` & `Contact Us` with MAD project / developer details), and reorganized Profile sections | Integrated |
| **v2.7.0** | **Calm Studio Waveform, Full Paginated History & Saved Room Reconnect** | Paced `140 ms` `72`-bar `WaveformView`, fixed Home `NestedScrollView` log rendering, `10`-log pagination + dedicated `SavedLogsActivity` (`10+` overflow page), live source history logging, and direct tap-to-connect Saved Log -> **Room** tab (`openSavedRoom`) | Integrated |
| **v2.8.0** | **Hybrid Multi-Path Mesh, QR Regenerate, Clean Notifs & Universal APK** | QR Regenerate button, notification reset, `16 KB` ARM64 ELF alignment, Universal APK (`arm64-v8a` + `armeabi-v7a`) | Integrated |
| **v3.0.0** | **Unified Local IP Mesh & Socket Root-Cause Fix** | Restored kernel `INTERNET` + `CHANGE_WIFI_MULTICAST_STATE` + `CHANGE_NETWORK_STATE` permissions; replaced colliding Wi-Fi Direct/Nearby with `LanMeshTransport` (`NsdManager` `_syncwave._tcp.` + Direct QR IP + 1-tap `LocalOnlyHotspot` + `WifiNetworkSpecifier` + `bindProcessToNetwork`); removed `192.168.49.1` assumption; fixed Host Hotspot gate & late-joiner catch-up; updated User Manual, Tour, Privacy Policy & docs | Integrated |
| **v3.0.1** | **Diagnostics & Host Peer Inspector** | Real-time Connection Diagnostics (`TCP 45455`, `mDNS`, `UDP 45454`, interface/gateway view) & Host Peer Tap -> Remove Peer (`kickPeer`) | Integrated |
| **v3.1.0** | **Room Cryptography & Admission Control** | `SW3\|` QR secrets, `ECDH P-256` + `HMAC-SHA256` + `HKDF-SHA256` handshake, `FRAME_ENC` + C++17 `ChaCha20-Poly1305` `1,010 B` UDP encryption + replay protection, Host Admission (`Ask Host`/`Open`/`Key Locked`), `Apache-2.0` `LICENSE`, `SECURITY.md`, `WIRE_PROTOCOL.md` | Integrated |
| **v3.2.0 (`CR-2026-014`)** | **Precision Drift Loop, Telemetry & Sync Lab** | C++ `JitterClockResampler` / `UdpStreamSocket` atomic telemetry (`nativeGetSyncTelemetry`), closed-loop `POSITION_HEARTBEAT` (`<= 5 ms` deadband / `0.98x–1.02x` `PlaybackParams` nudge), `SyncBenchmarkActivity` (`15s`/`60s` runner + Markdown & CSV export), `docs/BENCHMARKS.md` | Integrated |
| **v3.3.0 (`CR-2026-015`)** | **HTTP Browser Sidecar, Quick Tile & Home Widget** | Opt-in unencrypted HTTP LAN WAV/HTML5 streamer (`HttpAudioSidecarServer` `:45457`), Android Quick Settings tile (`SyncWaveTileService`), and Home Screen AppWidget (`SyncWaveWidgetProvider`) | Integrated |
| **v3.4.0 (`CR-2026-016`)** | **Repo Hygiene, F-Droid Metadata & Final Release Prep** | Root `README.md`, `THIRD_PARTY_LICENSES.md`, `CONTRIBUTING.md`, `.github/ISSUE_TEMPLATE/`, `fastlane/metadata/android/en-US/`, `dependenciesInfo` stripped (`includeInApk = false`), final release checklist & empirical capture workflow | Integrated |
| **v3.5.0 (`CR-2026-017`)** | **QA Hardening: 16 KB ELF, Security, Lifecycle & UI Polish** | NDK r28c + Oboe `1.9.3` 16 KB ELF alignment (`DEF-01`), `x86_64` ABI split (`DEF-11`), pre-auth packet allowlist (`DEF-02`), monotonic UDP `streamId` (`DEF-03`), Wi-Fi-Off readiness guard (`DEF-04`), rotation state/executor cleanup (`DEF-07`), synchronous `SESSION_ENDED` flush (`DEF-08`), single-highlight BottomNav (`DEF-05`), distinct Home card icons (`DEF-15`), `DiffUtil` adapters & accessibility fixes (`DEF-10`/`DEF-18`) | Integrated |
| **v3.6.0 (`CR-2026-018`)** | **KISS Plain-Language UX & Receiver Room** | Receiver `cardMemberRoomStatus` + `TYPE_ROOM_ROSTER` multi-peer sync, full Member-DJ Local Track relay + C++ SPSC ring flush, PCM `WaveformExtractor`, and plain-language labels across all tabs | Integrated |
| **v3.7.0 – v4.2.0 (`CR-2026-019`)** | **Proof, Reliability, Opus, Chirp Sync & Offline Invites** | OEM battery shield, walk-out auto-rejoin & `35–120 ms` adaptive jitter (`3.8`); static `libopus v1.5.2` + Stereo Zone Roles + Pass the Mic (`3.9`); `1–4 kHz` LFM Acoustic Chirp Calibration + SQLite `v2` profiles + Silent Disco (`4.0`); `:45457/get` offline APK portal + Coral Invite QR + `syncwave://join` (`4.1`); F-Droid reproducible metadata, Launch Docs & signed `v4.2.0` (`4.2.0`) | Integrated |
| **v4.2.1 (`CR-2026-020`)** | **Real-Device UX & Lifecycle Fixes (`Build 24`)** | Room header user avatar/name badge + peer `"avatar_id"` sync; non-repeating Xiaomi OEM battery acknowledgment; immediate DJ banner clear + QR restore; Play/Pause + Stop + Host-approved Pause Everyone; Activity-hosted launchers & atomic `Recent Rooms` teardown | **Current Release** |
| **Backlog (Parked)** | **Post-Launch Enhancements** | **`PARKED-01` Auto-Anchor Failover Election**, multi-track local playlist queue | Backlog (Parked) |

---

## 9. Risks, Assumptions & Mitigations

| Risk ID | Risk / Constraint | Impact | Mitigation |
| :--- | :--- | :--- | :--- |
| `RSK-01` | Android 13/14 security exceptions on `MediaProjection` or FGS permissions | High | Strict Android 14 order: user consent -> `startForeground(..., MEDIA_PROJECTION)` -> `getMediaProjection()` (`TRD-BG-01`) |
| `RSK-02` | Bluetooth A2DP sink adds `100–250 ms` intrinsic delay | Medium | Standard `[-10, +10 ms]` slider + optional `±200 ms` Extended Offset toggle (`PRD-FR-06.4`) |
| `RSK-03` | DRM apps (Netflix/Prime/Widevine L1) or VoIP calls output silence under `AudioPlaybackCapture` | Medium | Detect sustained zero-PCM with active `AudioPlaybackCallback` and notify user clearly (`PRD-FR-09.6`, `AMB-10`) |
| `RSK-04` | OEM battery savers (MIUI/OneUI/ColorOS) throttle background UDP sockets | High | `WIFI_MODE_FULL_LOW_LATENCY`, `PARTIAL_WAKE_LOCK`, persistent notification, battery optimization opt-in (`PRD-FR-10`) |
| `RSK-05` | Host speaker plays ahead of Member speakers in Live Capture Mode by `L_jitter` (`35–80 ms`) | Medium | Document explicitly (`AMB-09`); recommend Host Headphone/Silent Relay for single-room use, or Local File Mode for `<= 20 ms` Host+Member sync |
| `RSK-06` | Public/college Wi-Fi routers enable AP Client Isolation blocking peer-to-peer LAN packets | High | Documented in User Manual & App Tour; switch to **Host Mobile Hotspot** or **1-Tap Instant Hotspot** (`LocalOnlyHotspot`), where the Host phone is the AP with zero client isolation |
