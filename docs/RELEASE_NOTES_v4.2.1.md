# SyncWave v4.2.1 Release Notes

**Tag:** `v4.2.1` (`versionCode = 24`)  
**Release Date:** `2026-12-26`  
**License:** `Apache-2.0`  
**GitHub Release:** https://github.com/Ajinkya-Furange-Patil/SyncWave/releases/tag/v4.2.1

---

## What Changed in `v4.2.1` (Real-Device Field Fixes)

1. **User Identity Across Room Tab & Peer List:**
   - The **Room** tab displays your own chosen display name and avatar chip in the header, and syncs `"avatar_id"` / `"host_avatar_id"` inside `TYPE_ROOM_ROSTER` so every connected phone renders each friend's selected avatar instead of a generic icon.
2. **Non-Repeating OEM Battery Prompt (Xiaomi / HyperOS / MIUI):**
   - Persists acknowledgment (`PREF_OEM_BATTERY_ACKNOWLEDGED`) once background/autostart exemptions are enabled or acknowledged and avoids stacking the OEM dialog over Android's `MediaProjection` consent modal.
3. **Sticky DJ Turn-Request Banner & QR Restoration:**
   - Clears `pendingDjRequest` immediately (`onDjApprovalCleared`) when Host taps **Allow** or **No**, and resets `lastQrPayload` in `TeamFragment.onDestroyView()` so the Host QR `ImageView` always re-renders cleanly on tab switches.
4. **Focused Player Controls & Pause Scope Choice:**
   - Removed unused Previous / Next buttons, keeping dynamic **Play / Pause** (`fabPlayPause`) and **Stop** (`btnStopPlayback`).
   - Listeners tapping Pause can choose **Pause Only on My Phone** (resumes straight back to synchronized Host live position) or request Host approval (`TYPE_PAUSE_ALL_REQUEST` / `TYPE_PAUSE_ALL_DECISION`) to pause the whole room.
5. **Unified Room History Navigation & Clean Teardown:**
   - Moved `roomHistoryLauncher` and `profilePhotoLauncher` onto `MainShellActivity` so Home **Recent Rooms**, Top Bell setup, Profile **Rooms** stat card, and Gallery Photo Picker never lose registration across tab switches.
   - `Clear All`, individual row deletion, and **End Room** consistently cancel active foreground notifications, clear `currentSessionId`, purge SQLite `sessions` + `track_history`, and reset the Room tab to **No Active Room**.

---

## Verified Release Artifacts & Footprints

| Asset | Size | Notes |
|---|---:|---|
| `app-arm64-v8a-release.apk` | `4,153,529` bytes (`~4.0 MB`) | Primary modern ARM64 Android APK (`16 KB` ELF aligned) |
| `app-armeabi-v7a-release.apk` | `3,547,683` bytes | 32-bit ARM Android APK |
| `app-x86_64-release.apk` | `4,133,347` bytes | 64-bit x86 / emulator APK |
| `app-universal-release.apk` | `7,361,970` bytes | Combined multi-ABI universal APK (ideal for offline `:45457/get` sharing) |
| `SHA256SUMS.txt` | `367` bytes | Release SHA-256 verification sums |
