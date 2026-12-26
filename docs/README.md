# SyncWave Documentation Hub

**Project:** SyncWave — Offline Mesh Multi-Device Synchronized Audio System  
**Course / Framework:** Mobile Application Development (`316006`) — MSBTE K-Scheme, Semester VI  
**Baseline Sources:** [SRS.md](./SRS.md) (IEEE Std 830-1998) + Stakeholder Mandates (`CR-2026-002`–`CR-2026-011`)  
**Visual UI Baseline:** [image.png](./image.png) (9-Screen Wavey Coral & Cream Pastel Design System)  
**Document & Release Version:** `4.2.0`  
**Last Updated:** `2026-12-26`  

> **Ready-to-Use Android APK:** Download the latest signed, R8-minified APK (`app-universal-release.apk` for all 32/64-bit ARM phones, plus `arm64-v8a` / `armeabi-v7a` splits) from **[GitHub Releases](https://github.com/Ajinkya-Furange-Patil/SyncWave/releases)**.

---

## 1. Document Suite Overview

This folder contains the product, technical, and traceability specifications for **SyncWave** (`v3.0.0`, built with Kotlin + C++17 NDK 16KB-aligned + Oboe + Unified Local IP Mesh: Shared Wi-Fi / Mobile Hotspot / 1-Tap Instant Hotspot `LocalOnlyHotspot` + `NsdManager` mDNS + Direct Room QR IP):

1. **Fixed Network Anchor (Local Wi-Fi / Hotspot Host) + Dynamic `DJ_TOKEN`:** The Anchor Host remains the stable session coordinator and Master Reference Clock over a unified local IPv4 mesh (**QR Direct IP `SW2|...`**, **`NsdManager` mDNS `_syncwave._tcp.` + UDP `45456` beacon**, **Shared Wi-Fi / Mobile Hotspot**, or **1-tap Instant Local-Only Hotspot** via `LocalOnlyHotspot` + Android 10+ `WifiNetworkSpecifier`) with `ConnectivityManager` Wi-Fi network binding (`bindProcessToNetwork`) so mobile data never hijacks local "no internet" sockets. Declares `android.permission.INTERNET`, `CHANGE_WIFI_MULTICAST_STATE`, and `CHANGE_NETWORK_STATE` solely for Android kernel local TCP/UDP socket & mDNS operation (zero cloud servers). Any approved Member can acquire the `DJ_TOKEN` (Host Tap-to-Approve by default) to broadcast audio in `< 150 ms` without tearing down the room. Anchor auto-failover election is explicitly parked (`PARKED-01`); Anchor exit ends the session cleanly.
2. **Universal Live System Audio Mode (`AudioPlaybackCapture`):** Captures audio directly from Android's universal OS playback mix—supporting YouTube, Instagram, WhatsApp media/voice notes, browsers, and any media app without per-app integrations or Play Protect restricted permissions (`AudioManager.activePlaybackConfigurations`, zero `NotificationListenerService`).
3. **Local File Pre-Buffer Mode (`SRS` Baseline):** Pre-buffers local `.mp3`/`.wav` files across peers and schedules exact `MediaPlayer.start()` triggers achieving `<= 20 ms` target (`<= 25 ms` SLA) skew across **both Host and Members**.
4. **Custom Wavey UI, Guided Onboarding & Developer Info:** Features first-install 4-step **App Tour** (`AppTourActivity`), expandable **User Manual** (`UserManualActivity`), offline **Privacy Policy** & **Contact Us** (`InfoPageActivity`), infinite left-to-right `AnimatedCoralWaveView`, own-developed `WaveyDialogs`, 6 Wavey avatars + Gallery photo picker (`ProfileAvatarHelper`), real hardware readiness & signal-driven `WaveformView`, `"Room"` (`ROOM-XXXX`) UI terminology, and clean session teardown when deleting active logs.

| Document | File | Purpose | Primary Audience |
| :--- | :--- | :--- | :--- |
| **Baseline SRS** | [SRS.md](./SRS.md) | Original academic IEEE 830 specification (`v1.0` local-file baseline) | Evaluators, Product, Engineering |
| **Product Requirements Document** | [PRD.md](./PRD.md) | Dual-mode product vision, personas, universal app-audio flows, resource budgets, acceptance criteria, and roadmap | Product Owner, UI/UX, Evaluators, QA |
| **Technical Requirements Document** | [TRD.md](./TRD.md) | Kotlin + C++17 NDK (`AAudio`/Oboe) architecture, `AudioPlaybackCapture` core tap, Wi-Fi Direct UDP/TCP transport, background survival, DB DDL, and test suite | Android/NDK Developers, Systems Engineers, QA |
| **Traceability & Verification Matrix** | [TRACEABILITY_MATRIX.md](./TRACEABILITY_MATRIX.md) | End-to-end bidirectional mapping (`SRS / STK ↔ PRD ↔ TRD ↔ Kotlin/C++ Modules ↔ Test Cases`) and ambiguity resolutions | All Teams, Evaluators, Maintainers |
| **Implementation & Release Plan** | [IMPLEMENTATION_PLAN.md](./IMPLEMENTATION_PLAN.md) | Phase-by-phase build roadmap (Phases 0–8), QA gates, keystore signing, and GitHub Actions CI/CD `.apk` pipeline | Developers, DevOps, QA, Evaluators |
| **Wire Protocol & Security** | [WIRE_PROTOCOL.md](./WIRE_PROTOCOL.md) & [SECURITY.md](../SECURITY.md) | `v3` encrypted TCP/UDP/QR packet spec, ECDH/HKDF/ChaCha20-Poly1305 key schedule, versioning matrix, and threat model | Security Auditors, Systems Engineers |
| **Troubleshooting & FAQ** | [TROUBLESHOOTING.md](./TROUBLESHOOTING.md) | OEM battery setup guides, Wi-Fi/5 GHz client isolation recovery, Android DRM capture limits, acoustic calibration & FAQ | End Users, Support, QA |
| **Empirical Benchmarks** | [BENCHMARKS.md](./BENCHMARKS.md) | Sync Lab instrumentation methodology (`errMs`, RTT, local drift, PSS RAM) and two-device hardware skew table | Evaluators, QA, Performance Engineers |
| **Release & Launch Kit** | [RELEASE_NOTES_v4.2.0.md](./RELEASE_NOTES_v4.2.0.md) | `v4.2.0` release highlights, F-Droid/IzzyOnDroid checklist, and launch announcements | Maintainers, Contributors, Community |

---

## 2. Quality Standard Compliance (IEEE Std 830-1998)

All documents in `docs/` satisfy the seven requirements engineering criteria:

1. **Correct:** Every specification adheres strictly to verified Android platform rules (including `AudioPlaybackCapture` API 29+ rules, Android 14 Foreground Service type ordering, Google Play Protect Enhanced Fraud Protection compliance, and OS DRM/VoIP exclusions).
2. **Unambiguous:** Normative statements use RFC 2119 keywords (`MUST`/`SHALL`, `SHOULD`, `MAY`), explicit byte/bit packet layouts, exact mathematical equations, and deterministic state transitions.
3. **Complete:** Covers both live universal audio capture and local file sync, background OS survival (`WakeLock`, `WifiLock`, battery optimization), edge cases, and quantitative compute/storage ceilings.
4. **Consistent:** Shared glossary, unified IDs, harmonized latency tiers (Member-to-Member live sync vs Local File Host+Member sync), and aligned sign conventions across all files.
5. **Verifiable:** Every requirement maps to an objective test (`TC-*`), including APK size, RAM/CPU profiling, live YouTube/Instagram/WhatsApp capture detection, Robolectric UI/navigation regression tests, and dual-device skew checks.
6. **Modifiable:** Clean separation of Kotlin UI/Service shell, C++17 DSP/socket core, and `MeshTransport` interface; governed by `CR-YYYY-NNN` change logs.
7. **Traceable:** Bidirectional links across `SRS-*`, `STK-*`, `PRD-*`, `TRD-*`, source modules, and `TC-*`.

---

## 3. Canonical ID Naming Convention

Deprecated IDs **MUST NOT** be reused; mark them `[DEPRECATED]` and link to their replacement.

| Prefix | Document | Meaning | Example |
| :--- | :--- | :--- | :--- |
| `SRS-*` | [SRS.md](./SRS.md) | Baseline IEEE 830 requirement | `SRS-FR-5.1`, `SRS-NFR-1.1` |
| `STK-*` | [TRACEABILITY_MATRIX.md](./TRACEABILITY_MATRIX.md) | Post-SRS stakeholder requirement (`CR-2026-002`–`011`) | `STK-01`, `STK-10` |
| `PRD-OBJ-*` / `PRD-FR-*` / `PRD-UX-*` / `PRD-NFR-*` | [PRD.md](./PRD.md) | Product objectives, functional specs, UX, and SLAs | `PRD-FR-09.1`, `PRD-NFR-09` |
| `TRD-ARCH-*` / `TRD-BG-*` / `TRD-CAP-*` | [TRD.md](./TRD.md) | Architecture, background service, and universal OS capture specs | `TRD-CAP-01`, `TRD-BG-02` |
| `TRD-MESH-*` / `TRD-DJ-*` / `TRD-SYNC-*` / `TRD-AUDIO-*` / `TRD-PROT-*` | [TRD.md](./TRD.md) | Transport, `DJ_TOKEN` handoff & C++ UDP relay, clock sync, audio DSP, wire formats | `TRD-DJ-01`, `TRD-PROT-07` |
| `TRD-PERM-*` / `TRD-DB-*` / `TRD-UI-*` / `TRD-THEME-*` / `TRD-SEC-*` / `TRD-NFR-*` | [TRD.md](./TRD.md) | Permissions, SQLite DDL, UI binding, Wavey theme tokens, security, and engineering SLAs | `TRD-THEME-01`, `TRD-NFR-07` |
| `AMB-*` | [TRACEABILITY_MATRIX.md](./TRACEABILITY_MATRIX.md) | Resolved baseline ambiguity or OS boundary trade-off | `AMB-04`, `AMB-09` |
| `TC-*` | [TRD.md](./TRD.md) / [TRACEABILITY_MATRIX.md](./TRACEABILITY_MATRIX.md) | Executable verification test case | `TC-LIVE-01`, `TC-RES-01` |

---

## 4. Modification & Change Management Workflow (Future Development)

1. **Log Change Request (`CR-YYYY-NNN`):** Record rationale and impacted IDs in the Revision History table of each modified document.
2. **Impact Analysis:** Check [TRACEABILITY_MATRIX.md](./TRACEABILITY_MATRIX.md) to trace every impacted requirement, C++/JNI header, wire packet version, DB migration, and `TC-*` test.
3. **Top-Down Propagation:** Update `PRD.md` → `TRD.md` → `TRACEABILITY_MATRIX.md` → Kotlin/C++ source & tests.
4. **Protocol & Schema Rules:** Increment `protocol_version` (JSON) or `FRAME_HEADER_VERSION` (UDP binary) on wire changes; increment `DATABASE_VERSION` in `TeamDbHelper` (`TRD-DB-01`) with `onUpgrade()` migration SQL.
