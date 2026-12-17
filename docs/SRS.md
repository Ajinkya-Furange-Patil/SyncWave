# SOFTWARE REQUIREMENTS SPECIFICATION (SRS)

### For Project: **SyncWave — Offline Mesh Multi-Device Synchronized Audio System**

**Course Name:** Mobile Application Development (Course Code: 316006)

**Academic Framework:** MSBTE K-Scheme, Semester VI

**Document Standard:** IEEE Std 830-1998 (Adapted for Mobile Systems Engineering)

> **Architectural Evolution Note (`v3.0.0`):** This document preserves the original `v1.0` academic baseline specification. For current production requirements—including Kotlin + C++17 NDK `Oboe` live capture (`API 29+`), `DJ_TOKEN` handoff, and the **v3.0.0 Unified Local IP Mesh** (replacing `play-services-nearby` / Wi-Fi Direct with `NsdManager` mDNS, Shared Wi-Fi / Mobile Hotspot, Instant Local-Only Hotspot `LocalOnlyHotspot` + `WifiNetworkSpecifier`, and kernel-required `android.permission.INTERNET` for local TCP/UDP sockets with zero cloud servers)—see [PRD.md](./PRD.md), [TRD.md](./TRD.md), and [TRACEABILITY_MATRIX.md](./TRACEABILITY_MATRIX.md).

---

## 1. INTRODUCTION

### 1.1 Purpose

This Software Requirements Specification (SRS) establishes the complete functional, non-functional, and architectural requirements for **SyncWave**, an offline peer-to-peer (P2P) mesh synchronized multi-device audio playback Android application.

SyncWave enables multiple Android smartphones to connect without an internet connection or cellular network, forming a localized "virtual speaker array" or "silent disco" audio group. By synchronizing local system clocks to sub-20ms precision, a single Host broadcasts audio that plays simultaneously across all connected Member devices.

### 1.2 Document Conventions

- **FR-x.y:** Functional Requirement identifier.
- **NFR-x.y:** Non-Functional Requirement identifier.
- **DB-x.y:** Database Requirement identifier.
- **UI-x.y:** User Interface component identifier.
- **MUST / SHALL / SHOULD:** Priority rankings following RFC 2119 standards.

### 1.3 Intended Audience

- **Internal MSBTE Evaluators & Examiners:** For micro-project assessment, viva-voce verification, and syllabus alignment.
- **Development Team:** For implementation, system component mapping, and unit testing.
- **Industry Recruiters:** As proof of concepts in systems engineering, low-latency networking, and Android SDK development.

### 1.4 Product Scope

SyncWave is a native Android application designed to eliminate the need for physical loud speakers at small social gatherings, study sessions, and outdoor activities. It allows Android devices to connect on an ad-hoc basis over Wi-Fi Direct and Bluetooth LE using a shared **Team ID**.

#### In-Scope:

- Zero-internet peer discovery and mesh clustering using Google Nearby Connections API (`Strategy.P2P_CLUSTER`).
- High-precision P2P clock synchronization protocol (latency estimation & clock offset scheduling).
- Local audio file pre-buffering and distribution across the mesh.
- Synchronized playback control (Play, Pause, Seek, Stop) triggered from the Host.
- Real-time audio output detection (Headphones vs. Speaker) via system BroadcastReceivers.
- Local session logging and historical team caching using SQLite.

#### Out-of-Scope:

- Online audio streaming services (Spotify, YouTube, SoundCloud integration) requiring cellular/Wi-Fi WAN.
- Multi-track mixing or real-time microphone live-casting.
- Multi-platform support (iOS, Windows).

### 1.5 References

1. MSBTE Sixth Semester Curriculum, Mobile Application Development (316006), K-Scheme.
2. IEEE Std 830-1998, Recommended Practice for Software Requirements Specifications.
3. Google Nearby Connections API Documentation (`com.google.android.gms:play-services-nearby`).
4. Android Developer Reference: `MediaPlayer`, `BroadcastReceiver`, `ForegroundService`, `SQLiteOpenHelper`.

---

## 2. OVERALL DESCRIPTION

### 2.1 Product Perspective

SyncWave operates as an independent, standalone Android application relying exclusively on local hardware sensors and radios (Wi-Fi Direct, Bluetooth, Audio Hardware, and Internal Storage). It bypasses any cloud server architecture, operating as a localized ad-hoc distributed system.

```
                          [ HOST DEVICE ]
               - Generates Team ID (e.g., TEAM-4092)
               - Pre-buffers Audio Track (Payload.FILE)
               - Calculates Clock Offsets & Latency
               - Broadcasts Synced Playback Command
                                |
             +------------------+------------------+
             | (Wi-Fi Direct / Bluetooth Mesh)    |
             v                                     v
     [ MEMBER DEVICE 1 ]                   [ MEMBER DEVICE 2 ]
  - Enters Team ID                      - Enters Team ID
  - Syncs Local Clock                   - Syncs Local Clock
  - Receives Audio File                 - Receives Audio File
  - Plays at exact T_target             - Plays at exact T_target
  - Output: Built-in Speaker            - Output: Wired Earphones

```

### 2.2 Product Functions

1. **Role Identification & Setup:** User designates device as "Host" or "Member" and generates or enters a 4-digit/alphanumeric **Team ID**.
2. **Offline Mesh Formation:** Host advertises a local service identifier matching the Team ID. Members discover, verify, and join the cluster.
3. **Audio Selection & Pre-Buffering:** Host selects local audio (`.mp3`, `.wav`) and sends the file payload to all connected peers in the background.
4. **Time Sync (Clock Calibration):** Host and peers exchange ping-pong timestamps (`SystemClock.elapsedRealtime()`) to calculate network round-trip time (RTT) and relative clock offsets.
5. **Synchronized Playback:** Host issues play commands scheduled for an exact future timestamp ($T_{\text{target}} = T_{\text{current}} + \Delta t_{\text{buffer}}$). All devices execute `MediaPlayer.start()` at that precise millisecond.
6. **Live State Monitoring:** Host tracks connected members, their device names, and whether they are listening via Speaker or Headset.
7. **Offline Persistence:** SQLite saves team records, recent connect codes, and played tracks.

### 2.3 User Classes and Characteristics

- **Host User:** Creates the team, selects tracks, manages the group, controls playback, and monitors participant outputs. Requires storage and nearby hardware permissions.
- **Member User:** Enters a Team ID, receives audio, participates in clock synchronization, and listens via local device speakers or earphones. Requires nearby hardware permissions.

### 2.4 Operating Environment

- **Platform:** Android OS (API Level 26 / Android 8.0 Oreo minimum, target API Level 34 / Android 14+).
- **Development Environment:** Android Studio (Java 17, Android Gradle Plugin 8.x).
- **Hardware Requirements:** Wi-Fi radio, Bluetooth 4.2+, 3.5mm audio jack or Bluetooth audio capabilities, minimum 3 GB RAM.
- **Database:** Embedded SQLite database.

### 2.5 Design and Implementation Constraints

- **Zero Internet Constraint:** Must function inside spaces with no internet access (e.g., college labs, basements, trains).
- **Latency Threshold:** Inter-device audio drift MUST remain under **25 milliseconds** to prevent noticeable audio echo.
- **Android Sandbox & Permissions:** Strict compliance with Android's runtime permissions model (`NEARBY_WIFI_DEVICES`, `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `ACCESS_FINE_LOCATION`, `READ_MEDIA_AUDIO`).
- **Hardware Variation:** Differing speaker hardware latency must be offset by a manual fine-tune interface (`±10ms` fine-tuning).

### 2.6 Assumptions and Dependencies

- Google Play Services is available on target devices (for Nearby Connections API fallback; if absent, Wi-Fi Direct NSD fallback is required).
- Users grant runtime permissions upon onboarding.
- Device hardware clocks remain stable over duration of playback.

---

## 3. SYSTEM ARCHITECTURE & ANDROID COMPONENT MAPPING

### 3.1 Architecture Overview

SyncWave is designed with a layered mobile architecture:

```
+-----------------------------------------------------------------------------+
|                           PRESENTATION LAYER (UI)                           |
|  - SplashActivity       - ModeSelectionActivity   - HostDashboardActivity   |
|  - MemberJoinActivity   - SyncedPlayerActivity    - Custom Widgets & UI     |
+-----------------------------------------------------------------------------+
|                            SERVICE / CONTROL LAYER                          |
|  - SyncWaveMeshManager (Nearby Connections, P2P Cluster)                    |
|  - ClockSyncProtocol (Offset Estimation, Time Synchronization)              |
|  - AudioPlaybackService (Foreground Service, MediaPlayer)                   |
|  - HeadsetStateReceiver (BroadcastReceiver for Audio Output)                |
+-----------------------------------------------------------------------------+
|                             DATA & STORAGE LAYER                            |
|  - SQLite Database (TeamDbHelper: Session history, Tracks, Recent Teams)     |
|  - Local File System (Buffered audio caching, app-private directory)        |
+-----------------------------------------------------------------------------+
|                            ANDROID OS / HARDWARE                            |
|  - Wi-Fi Direct / BLE   - Audio Hardware   - System Clock   - File System   |
+-----------------------------------------------------------------------------+

```

### 3.2 Syllabus Alignment & Component Mapping

| MSBTE Unit      | Android Construct  | Implementation in SyncWave                                                                                                                                                                                |
| --------------- | ------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Unit I & II** | Android OS & Tools | Android Studio project, AVD/Physical device testing, Gradle configuration.                                                                                                                                |
| **Unit III**    | GUI & Layouts      | `ConstraintLayout`, `LinearLayout`, custom `RecyclerView`/`ListView` for peers, `ProgressBar` for buffering, `EditText` for Team ID, `ToggleButton` for Speaker/Headphones, `SeekBar` for audio progress. |
| **Unit IV**     | Android Components | **Foreground `Service**`: `AudioPlaybackService` (keeps audio playing and connection alive when screen locks).<br>                                                                                        |

<br>**`BroadcastReceiver`**: `HeadsetStateReceiver` listening to `ACTION_HEADSET_PLUG` and Bluetooth state.<br>

<br>**`SQLite`**: `TeamDbHelper` to save connection history and session logs. |
| **Unit V** | Advanced & Security | **Hardware APIs**: Wi-Fi Direct & Bluetooth LE via Google Nearby Connections.<br>

<br>**Audio & Telephony**: `MediaPlayer` API, notification handling.<br>

<br>**Security & Permissions**: Runtime checks for Android 13/14 nearby device and media permissions. |

### 3.3 Clock Synchronization Protocol (Simplified Network Time Protocol)

To synchronize playback across multiple physical devices without a central clock, SyncWave implements a lightweight peer-to-peer clock synchronization protocol:

1. Host sends a Ping packet at local time $T_1$.
2. Peer receives Ping at peer time $T_2$, and immediately sends a Pong reply at $T_3$.
3. Host receives Pong at local time $T_4$.
4. **Round Trip Time (RTT):**
   $$\text{RTT} = (T_4 - T_1) - (T_3 - T_2)$$

5. **Clock Offset ($\theta$):**
   $$\theta = \frac{(T_2 - T_1) + (T_3 - T_4)}{2}$$

6. The Peer adjusts its playback schedule relative to the Host's clock:
   $$T_{\text{peer\_target}} = T_{\text{host\_target}} + \theta$$

---

## 4. EXTERNAL INTERFACE REQUIREMENTS

### 4.1 User Interfaces

#### UI-1: Splash Screen (`SplashActivity`)

- Display "SyncWave" animated logo with soundwave aesthetic.
- Auto-check required system permissions and present "Grant Permissions" button if any are missing.
- Transition to Mode Selection.

#### UI-2: Mode & Role Selection (`ModeSelectionActivity`)

- Card Option A: **"Create Team (Host)"** -> Launches Team Creation.
- Card Option B: **"Join Team (Member)"** -> Launches Team ID input field.
- History list of recent teams joined/hosted.

#### UI-3: Host Dashboard (`HostDashboardActivity`)

- Header showing the generated **Team ID** (e.g., `TEAM-4092`).
- Status card: "Discovering & Waiting for Members...".
- Peer list showing member names and device status:
- `[Icon] Sneha's Phone - Speaker`
- `[Icon] Rahul's Phone - Headset`

- File picker triggering system audio intent (`audio/*`).
- "Pre-buffer Track" progress bar.
- "READY TO SYNC PLAYBACK" button.

#### UI-4: Member Connection View (`MemberJoinActivity`)

- Text input for 4-character Team ID.
- Numeric keypad for entry.
- Status message displaying discovery state ("Searching for TEAM-4092...").
- Success transition screen once handshaking and file buffering complete.

#### UI-5: Synchronized Playback Studio (`SyncedPlayerActivity`)

- Track title, artist, and audio progress bar.
- Synced playback indicator: "Connected to TEAM-4092 • 4 Devices Synced".
- Live audio waveform visualization.
- Fine-tune slider: `Adjust Sync (-10ms to +10ms)` with manual override.
- Master Host controls: Play, Pause, Seek (propagated across mesh).

### 4.2 Hardware Interfaces

- **Wi-Fi Chipset:** MUST support Wi-Fi Direct (P2P) for high-bandwidth file transfer and local messaging.
- **Bluetooth Transceiver:** MUST support Bluetooth Low Energy (BLE) for advertising, discovery, and connection initiation.
- **Audio Hardware:** Built-in mobile loudspeaker, 3.5mm analog audio jack, and Bluetooth audio output sinks.
- **Storage:** Access to shared internal memory for reading MP3/WAV tracks and writing buffered cache.

### 4.3 Software Interfaces

- **Android OS:** API level 26 to 34+.
- **Google Play Services Nearby:** `com.google.android.gms:play-services-nearby:19.3.0`
- **Media Framework:** `android.media.MediaPlayer` & `android.media.AudioAttributes`.
- **Database Engine:** Android built-in SQLite (`android.database.sqlite`).

### 4.4 Communication Interfaces

- **Mesh Protocol:** Google Nearby Connections API using `Strategy.P2P_CLUSTER` topology.
- **Payload Serialization:**
- `Payload.Type.FILE` for offline MP3/WAV file pre-distribution.
- `Payload.Type.BYTES` for lightweight JSON control packets (Sync clock, Play, Pause, Seek, Stop, Output Update).

---

## 5. FUNCTIONAL REQUIREMENTS

### FR-1: Device Initialization & Permissions

- **FR-1.1:** The app SHALL detect missing permissions upon launch.
- **FR-1.2:** The app SHALL prompt the user to grant `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `NEARBY_WIFI_DEVICES`, `ACCESS_FINE_LOCATION`, and `READ_MEDIA_AUDIO`.
- **FR-1.3:** The app SHALL verify that Wi-Fi and Bluetooth hardware radios are enabled, prompting user activation if disabled.

### FR-2: Team ID Generation & Hosting

- **FR-2.1:** When "Create Team" is selected, the Host SHALL generate a unique 4-character Team ID (e.g., `TEAM-4092`).
- **FR-2.2:** The Host SHALL initialize Google Nearby Connections advertising using the Team ID as the `serviceId`.
- **FR-2.3:** The Host SHALL listen for connection requests and display incoming peer requests on the UI.

### FR-3: Peer Discovery & Connection

- **FR-3.1:** Members entering a valid Team ID SHALL initiate discovery looking for `serviceId == TeamID`.
- **FR-3.2:** The app SHALL automatically authenticate peer connections via a shared handshake token.
- **FR-3.3:** The Member SHALL successfully join the Host's `P2P_CLUSTER` mesh network.

### FR-4: Audio File Pre-Buffering & Transfer

- **FR-4.1:** The Host SHALL allow selection of an audio track from internal storage.
- **FR-4.2:** Prior to playback, the Host SHALL send the audio file payload to all connected peers via `Payload.Type.FILE`.
- **FR-4.3:** Peer devices SHALL save the incoming file in an app-private cache directory and verify file completion before reporting `BUFFERED_READY`.

### FR-5: P2P Network Clock Synchronization

- **FR-5.1:** Host and Peer devices SHALL execute a 5-sample exchange protocol to compute RTT and clock offset ($\theta$).
- **FR-5.2:** Peers SHALL maintain an adjusted internal virtual time baseline:
  $$T_{\text{virtual}} = \text{SystemClock.elapsedRealtime()} + \theta$$

- **FR-5.3:** Clock sync SHALL re-calibrate every 60 seconds during playback to prevent drift.

### FR-6: Synchronized Multi-Device Playback

- **FR-6.1:** When Host presses Play, Host SHALL broadcast a control payload:
  `{"command": "PLAY", "target_time": T_host_now + 1200, "position_ms": current_seek}`
- **FR-6.2:** All Peer devices SHALL schedule `MediaPlayer.start()` to execute when local $T_{\text{virtual}} == T_{\text{target\_time}}$.
- **FR-6.3:** Host pause, seek, and stop actions SHALL immediately propagate across the mesh and execute with latency $\le 20\text{ms}$.
- **FR-6.4:** The user SHALL have access to a manual sync tuning slider adjusting playback offset by $\pm 10\text{ms}$ increments.

### FR-7: Audio Output State Detection

- **FR-7.1:** The app SHALL register a `BroadcastReceiver` listening to `AudioManager.ACTION_HEADSET_PLUG`.
- **FR-7.2:** Peers SHALL detect if output is via internal phone speaker or headphones, sending status updates to Host.
- **FR-7.3:** The Host UI SHALL update live peer indicator badges ("Speaker" vs. "Headphones").

### FR-8: Local Session History (SQLite)

- **FR-8.1:** The app SHALL log each session upon connection establishment.
- **FR-8.2:** The app SHALL store session data: Team ID, Date/Time, Role (Host/Member), and Tracks Played.
- **FR-8.3:** The app SHALL allow users to view and delete previous connection logs.

---

## 6. NON-FUNCTIONAL REQUIREMENTS

### 6.1 Performance Requirements

- **NFR-1.1 (Latency):** Synchronization skew between any two devices MUST be $\le 25\text{ms}$ during normal operation.
- **NFR-1.2 (Connection Speed):** Peer discovery and connection handshake SHOULD complete within $\le 8$ seconds.
- **NFR-1.3 (File Transfer):** Pre-buffering a standard 4 MB MP3 track over Wi-Fi Direct SHOULD complete within $\le 5$ seconds.

### 6.2 Reliability & Fault Tolerance

- **NFR-2.1 (Drop-out Handling):** If a Member disconnects or drifts, the Host and remaining peers SHALL continue uninterrupted playback.
- **NFR-2.2 (Battery Efficiency):** Background mesh discovery and network advertising MUST terminate when the user exits the session.

### 6.3 Security Requirements

- **NFR-3.1 (Handshake Verification):** Connections MUST only be accepted if the entering Team ID matches the Host service identifier.
- **NFR-3.2 (File Isolation):** Transferred audio files MUST be stored in the app's secure internal cache directory (`Context.getCacheDir()`), preventing unauthorized external app access.

### 6.4 Usability Requirements

- **NFR-4.1 (UI Simplicity):** Mode selection MUST be achievable with 1 tap; Team joining MUST complete with 1 input and 1 tap.
- **NFR-4.2 (Visual Feedback):** Live audio visualizer and peer indicator icons MUST update dynamically in real time.

---

## 7. DATABASE DESIGN (SQLite SCHEMA)

### 7.1 Entity-Relationship Diagram (Text-based)

```
  +--------------------+             +-------------------+
  |      SESSIONS      |             |   TRACK_HISTORY   |
  +--------------------+             +-------------------+
  | PK: session_id     |<----------- | PK: track_id      |
  |     team_id        |             | FK: session_id    |
  |     role (Host/Mem)|             |     track_name    |
  |     timestamp      |             |     file_size     |
  |     peer_count     |             |     duration_sec  |
  +--------------------+             +-------------------+

```

### 7.2 Data Dictionary

#### Table 1: `sessions` (Stores connection sessions)

| Column Name  | Data Type | Constraints               | Description                                 |
| ------------ | --------- | ------------------------- | ------------------------------------------- |
| `session_id` | INTEGER   | PRIMARY KEY AUTOINCREMENT | Unique ID for each session.                 |
| `team_id`    | TEXT      | NOT NULL                  | 4-character Team identifier (e.g., "4092"). |
| `role`       | TEXT      | NOT NULL                  | "HOST" or "MEMBER".                         |
| `timestamp`  | TEXT      | DEFAULT CURRENT_TIMESTAMP | Date and time of the session.               |
| `peer_count` | INTEGER   | DEFAULT 0                 | Maximum connected peer devices.             |

#### Table 2: `track_history` (Stores tracks played per session)

| Column Name    | Data Type | Constraints                       | Description                 |
| -------------- | --------- | --------------------------------- | --------------------------- |
| `track_id`     | INTEGER   | PRIMARY KEY AUTOINCREMENT         | Unique track entry ID.      |
| `session_id`   | INTEGER   | FOREIGN KEY REFERENCES `sessions` | Associated session ID.      |
| `track_name`   | TEXT      | NOT NULL                          | Name of audio track played. |
| `file_size`    | INTEGER   | NOT NULL                          | Size of track in bytes.     |
| `duration_sec` | INTEGER   | NOT NULL                          | Track duration in seconds.  |

---

## 8. MSBTE SYLLABUS COMPLIANCE VERIFICATION MATRIX

| Requirement ID | Syllabus Topic / Practical Mapping                            | Verifiable Implementation in Code                                        |
| -------------- | ------------------------------------------------------------- | ------------------------------------------------------------------------ |
| **FR-1**       | Unit II: SDK Tools, Permissions, Setup; Unit V: Permissions   | `AndroidManifest.xml` permissions, runtime permission requests.          |
| **FR-2, FR-3** | Unit III: Layouts, Text View, Edit Text, Buttons              | `ConstraintLayout`, `EditText` Team ID, custom Toast notifications.      |
| **FR-4**       | Unit IV: Intents, Audio Storage Access                        | `Intent.ACTION_GET_CONTENT` to select audio files, private storage read. |
| **FR-5, FR-6** | Unit IV: Services & BroadcastReceivers; Unit V: Advanced APIs | `AudioPlaybackService` (Foreground), `SystemClock` calibration logic.    |
| **FR-7**       | Unit IV: Broadcast Receivers                                  | `HeadsetStateReceiver` listening to `ACTION_HEADSET_PLUG`.               |
| **FR-8**       | Unit IV: SQLite Connectivity                                  | `SQLiteOpenHelper`, CRUD operations for session records.                 |
| **NFR-1**      | Unit V: Application Deployment                                | Signed APK/AAB build configuration for deployment.                       |
