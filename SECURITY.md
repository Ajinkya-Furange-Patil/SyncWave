# SyncWave Security Policy & Threat Model

## 1. Security Architecture Summary (`v3.1.0` – `v4.2.1`)

SyncWave secures local multi-device audio sessions without external servers or PKI certificates using layered cryptography across both Kotlin (TCP control/file channel) and C++17 NDK (real-time UDP audio channel):

| Layer | Mechanism | Specification |
| :--- | :--- | :--- |
| **Forward-Secret Key Exchange** | Ephemeral **ECDH (`P-256` / `secp256r1`)** | Fresh keypair per connection; protects traffic even against passive LAN sniffing in `Open` / `Ask Host` modes |
| **Mutual Authentication** | **HMAC-SHA256** challenge-response | Host sends random 32-byte `nonce_h`; Member replies with 32-byte `nonce_m` and `HMAC(k_auth, ...)` verified in constant time (`MessageDigest.isEqual`) |
| **Key Derivation** | **HKDF-SHA256** | Derives distinct directional 256-bit keys `K_ctrl_h2m` (`'H'`) and `K_ctrl_m2h` (`'M'`) from `ecdh_secret \|\| k_auth` and `nonce_h \|\| nonce_m` |
| **TCP Control & File Encryption** | **RFC 8439 ChaCha20-Poly1305** (`FRAME_ENC = 3`) | Monotonic sequence numbers + directional 96-bit nonces; streaming 16 KB encrypted chunks for local `.mp3`/`.wav` transfers |
| **Live UDP Audio Encryption** | **RFC 8439 ChaCha20-Poly1305** (`v3`: `0x31` `1,010 B` ADPCM & `0x33` Opus VBR) | Pure C++17 AEAD on `UdpStreamSocket.cpp` with per-sender `senderSlot \|\| codecByte \|\| streamId \|\| frameSeq` nonce and 64-frame sliding replay bitmap |
| **Room Admission Control** | `Ask Host` / `Open` / `Key Locked` | `SW3\|` QR codes carry a 128-bit random `roomSecret`; manual 4-digit joins use `Ask Host` tap-to-approve (default) or 6-char `Key Locked` passcode |
| **Cache & File Isolation** | App-private `getCacheDir()/syncwave_tracks/` | Incoming `file_name` is never used in filesystem paths (`TrackCacheManager`); SHA-256 verified before playback; wiped on session exit |

---

## 2. Trust Boundaries & Honest Threat Model

### What SyncWave Defends Against
1. **Passive Wi-Fi / LAN Eavesdropping:** Both TCP control/files (`FRAME_ENC`) and UDP `45454` live audio (`v3`) are encrypted with ChaCha20-Poly1305 and forward-secret P-256 ECDH keys.
2. **Unauthorized Joiners on Shared Wi-Fi:**
   - In **`Ask Host`** (default), typed 4-digit Room ID requests block until the Host explicitly taps **Allow**.
   - In **`Key Locked`**, unauthenticated devices cannot derive `k_auth` without scanning the Host's QR (`128-bit` ephemeral secret) or entering the 6-character Room Key.
3. **Packet Tampering, Spoofing & Replay:**
   - All encrypted TCP frames enforce strictly monotonic sequence counters and Poly1305 authentication tags.
   - UDP `45454` packets verify `Poly1305` tag, `streamId`, `source_ip == activeDjIp` (during Member DJ relay), and a 64-frame sliding replay window (`1.28 s`).
   - Unencrypted `FRAME_JSON` / `FRAME_FILE` / `v2` UDP downgrade frames are rejected once session keys are active.
4. **Path Traversal & Corrupt Files:** Cached local tracks use UUID filenames + strict `.mp3`/`.wav` whitelist + SHA-256 verification.

### Explicit Scope Limits (What Is Out of Scope)
1. **Active MitM on `Open` Mode Without QR/Key:** Because typed `Open` / `Ask Host` joins without a QR or Room Key use public `roomCode` to seed `k_auth`, an active on-path attacker on a shared untrusted router could impersonate the Host unless the Room uses **`SW3|` QR scan** or **`Key Locked`** mode. (For untrusted networks, use QR scan or `Key Locked`.)
2. **Unencrypted Discovery Beacons:** `NsdManager` (`_syncwave._tcp.`) and `UDP 45456` broadcast only the 4-digit Room ID and device name (`SW_ROOM|4092|...`), never secrets or audio.
3. **Opt-In Compatibility & Offline Invite Sidecar (`:45457`):** `HttpAudioSidecarServer` serves plain HTTP on local Wi-Fi/Hotspot:
   - `/stream.wav` streams raw 48 kHz WAV/PCM to LAN browsers for HTML5 compatibility; it is **disabled by default** (`403 Forbidden` if only `/get` invite sharing is active), explicitly labeled as unencrypted in Host Room UI, and stops cleanly on room exit.
   - `/get` (`Invite Friend`) serves ABI-matched APK binaries with SHA-256 verification and a `syncwave://join` deep link containing only Host LAN IP/port/room code (`ref=qr_invite`) — never embedding `roomSecret` or Room Passcode so Host admission gates stay enforced. For encrypted multi-phone audio, use SyncWave's native app-to-app sockets.
4. **Key Memory Erasure:** Session keys (`roomAudioKey`, `txKey`, `rxKey`, `ecdhSecret`) are explicitly zeroed via `secureZero` / `.fill(0)` on teardown (`stopSession` / `disconnectEndpoint`).

---

## 3. Why `android.permission.INTERNET` & On-Demand `RECORD_AUDIO` Are Declared

- SyncWave runs **zero** cloud relays, user accounts, or analytics. Audio rooms and peer discovery operate 100% over your local Wi-Fi or Hotspot (`TCP 45455`, `UDP 45454`/`45456`, HTTP `:45457`, and mDNS `NsdManager`).
- `android.permission.INTERNET` is declared primarily because Android's Linux kernel (`AID_INET`) blocks all local `TCP`/`UDP` sockets without it, and also powers the optional **Profile -> App Updates** check against GitHub's public `api.github.com` `/releases/latest` endpoint (configurable ON/OFF by the user, skipped when offline).
- `RECORD_AUDIO` is **never** used at startup or in idle background — it is requested strictly on demand only when the user explicitly starts **Pass the Mic** or taps **Auto-Calibrate Sound** (`CalibrationChirp`).

---

## 4. Reporting a Vulnerability

If you discover a security or cryptographic bug in SyncWave, please contact **Mst. Ajinkya Nitesh Furange** directly at `furange.ajinkya@gmail.com` or open a private security advisory on GitHub rather than posting exploit details publicly before a fix is released.
