# SyncWave Wire & Discovery Protocol Specification (`v3`)

This document defines the exact on-the-wire packet formats and state transitions used by SyncWave (`PROTOCOL_VERSION = 3`).

---

## 1. Ports & Discovery Services

| Port / Service | Protocol | Purpose |
| :--- | :--- | :--- |
| **`TCP 45455`** | TCPv4 (`0.0.0.0`) | Challenge-response auth (`FRAME_JSON`), then ChaCha20-Poly1305 encrypted control & chunked file frames (`FRAME_ENC = 3`) |
| **`UDP 45454`** | UDPv4 | Real-time encrypted ADPCM audio frames (`v3`, `1,010 B`) and native binary `PING`/`PONG` (`32 B`) |
| **`UDP 45456`** | UDPv4 Broadcast | Lightweight Host presence beacon (`SW_ROOM\|<4digitCode>\|<deviceName>\|45455`) |
| **`_syncwave._tcp.`** | mDNS (`NsdManager`) | Service name `SyncWave-<roomCode>`, TXT `sw_team=<roomCode>`, `v=3`, `sw_ip=<ipv4>` |

---

## 2. Room QR Code Formats

- **`v3` (Current):**  
  `SW3|<roomCode>|<lanIpsCsv>|<hotspotSsid>|<hotspotPassphrase>|<roomSecretB64Url>`  
  Carries a 128-bit Base64-URL random `roomSecret` so QR joiners authenticate directly without typing a passcode.
- **`v2` (Legacy fallback):**  
  `SW2|<roomCode>|<lanIpsCsv>|<hotspotSsid>|<hotspotPassphrase>`

---

## 3. TCP `45455` Framing & Handshake

### 3.1 Outer Frame Types
| Byte | Name | Structure | Allowed Phase |
| :---: | :--- | :--- | :--- |
| `1` | `FRAME_JSON` | `[u8 1][i32 len][utf8[len]]` | Pre-encryption handshake & pre-auth `ERROR_REJECT` **only** (rejected once `rxKey != null`) |
| `3` | `FRAME_ENC` | `[u8 3][i64 seq][i32 cipherLen][u8[cipherLen] ciphertext][u8[16] poly1305Tag]` | All post-handshake JSON & file transfers |

- **TCP Nonce (`12 B`):** `[u8 dir ('H'=0x48 | 'M'=0x4D), 0, 0, 0, u64_le seq]`
- **TCP AAD (`9 B`):** `[u8 3, u64_be seq]`
- **Inner Encrypted Payloads:**
  - `INNER_JSON (1)`: `[u8 1][i32 len][utf8[len]]`
  - `INNER_FILE_START (2)`: `[u8 2][utf trackUuid][utf title][utf fileName][utf mime][utf sha256][i64 durationMs][i64 size]`
  - `INNER_FILE_CHUNK (3)`: `[u8 3][i32 chunkLen][u8[chunkLen]]` (`<= 16,384 B` per chunk)
  - `INNER_FILE_END (4)`: `[u8 4]`

### 3.2 Authenticated ECDH Handshake Sequence
1. **Host → Member (`HANDSHAKE_CHALLENGE`, `FRAME_JSON`):**  
   `{"room_code":"4092","nonce_h":"<64hex>","ecdh_pub_h":"<b64>","admission_mode":"ASK_HOST|OPEN|KEY_LOCKED","requires_key":false}`
2. **Member → Host (`HANDSHAKE_AUTH`, `FRAME_JSON`):**  
   `{"room_code":"4092","device_name":"Pixel","output_type":"SPEAKER","nonce_m":"<64hex>","ecdh_pub_m":"<b64>","auth_kind":"QR|KEY|CODE","mac_m":"<64hex>"}`
   - `authKey = SHA256("SW3_QR|" + code + "|" + qrSecret)` / `SHA256("SW3_KEY|" + code + "|" + KEY)` / `SHA256("SW3_CODE|" + code)`
   - `mac_m = HMAC-SHA256(authKey, "M|" + code + "|" + nonceH + "|" + nonceM + "|" + pubH + "|" + pubM)`
3. **Key Schedule (`HKDF-SHA256`):**
   - `IKM = ECDH(P-256) || authKey`, `salt = nonceH || nonceM`
   - `K_ctrl_h2m = HKDF(salt, IKM, "SW3_CTRL_H2M", 32)`
   - `K_ctrl_m2h = HKDF(salt, IKM, "SW3_CTRL_M2H", 32)`
4. **Host → Member (`HANDSHAKE_OK`, `FRAME_JSON`, then immediate switch to `FRAME_ENC`):**  
   Includes `mac_h = HMAC-SHA256(authKey, "H|...")`, `sender_slot (1..250)`, and the 32-byte session-wide `K_audio_room` sealed with `ChaCha20-Poly1305(K_ctrl_h2m, enc_audio_nonce, aad="SW3_AUDIO_KEY|" + code + "|" + slot)`.

---

## 4. UDP `45454` Encrypted Audio Packet (`v3`, `1,010 bytes`)

Packed little-endian (`sizeof(UdpEncryptedAudioPacket) == 1010 < 1472 MTU`):

| Offset | Size | Section | Field(s) |
| :---: | :---: | :--- | :--- |
| `0..15` | `16 B` | **AAD Header** | `magic (0x5357)`, `verCodec (0x31)`, `flags`, `senderSlot (0=Host, 1..250=DJ)`, `reserved0`, `reserved1`, `streamId (u32)`, `frameSeq (u32)` |
| `16..993` | `978 B` | **ChaCha20 Ciphertext** | Encrypted `captureTsHostMs (i64)`, `sampleCount (u16=960)`, `adpcmPredL (i16)`, `adpcmIdxL (u8)`, `adpcmPredR (i16)`, `adpcmIdxR (u8)`, `peakRms (u16)`, `adpcmPayload[960]` |
| `994..1009` | `16 B` | **Poly1305 Tag** | RFC 8439 authentication tag over `AAD (16 B) \|\| Ciphertext (978 B)` |

- **UDP Nonce (`12 B`):** `[u8 senderSlot, u8 0x31, u8 0, u8 0, u32_le streamId, u32_le frameSeq]`
- **Replay Protection:** Sliding 64-frame bitmap per `(streamId, senderSlot)`; stale or duplicate sequences and unencrypted `v2` packets (when `hasAudioKey_ == true`) are discarded.
- **Anchor Zero-Decode Relay:** Anchor verifies `source_ip == activeDjIp` and decrypts once (for Anchor playback + Poly1305 verification), then forwards the original verified `1,010 B` encrypted datagram via `sendto()` to all other connected peers.

### 4.1 UDP `45454` Encrypted Opus Mode (`v3`, `verCodec = 0x33`, `v3.9.0`)
- When the broadcaster selects **High Quality (Opus)** (`64/96/128/160 kbps`), the `16 B` `UdpEncryptedHeader` sets `verCodec = 0x33`, using nonce `[u8 senderSlot, u8 0x33, 0, 0, u32_le streamId, u32_le frameSeq]`.
- Ciphertext contains a `12 B` `UdpOpusPayloadHeader` (`captureTsHostMs (i64)`, `peakRms (u16)`, `opusPayloadBytes (u16)`) followed directly by `opusPayloadBytes` (`<= 512 B`) of RFC 6716 Opus VBR data, sealed with a `16 B` Poly1305 tag (`44 + opusBytes` total bytes, variable `< MTU`).
- Receiver detects single-frame sequence skips and triggers `opus_decode(nullptr, ...)` Packet Loss Concealment (PLC).

---

## 5. Closed-Loop Local Sync Heartbeat (`v3.2.0`)

- **`POSITION_HEARTBEAT` (`FRAME_ENC` -> `INNER_JSON`):** Broadcast by the Active DJ (`Host`, or relayed via `Host` from active Member DJ) every `5,000 ms` during local `.mp3`/`.wav` playback:
  `{"host_elapsed_ms":<anchorElapsed>,"position_ms":<playerPos>,"is_playing":true}`
- **`ROOM_ROSTER` (`FRAME_ENC` -> `INNER_JSON`, `v3.6.0`+):** Broadcast by Host to connected Receivers carrying `host_name`, `host_zone_role`, `active_dj_id`, `active_dj_name`, `active_stream_id`, `source_app`, and all connected room peers (`id`, `name`, `output_type`, `rtt_ms`, `is_dj`, `zone_role`).
- **`ZONE_ROLE` (`FRAME_ENC` -> `INNER_JSON`, `v3.9.0`):** Sent by Host to assign a peer's spatial playback role (`BOOST`, `LEFT`, `RIGHT`, `MONO`), updating real-time C++ Oboe channel routing and `MediaPlayer` stereo volume balance.
- **`CALIBRATION_CHIRP` / `CALIBRATION_PROFILE` (`FRAME_ENC` -> `INNER_JSON`, `v4.0.0`):** Broadcast by Host to synchronize an LFM acoustic chirp (`target_anchor_ms`) or exchange measured `DeviceAudioProfile` (`output_type`, `offset_ms`, `fine_tune_ms`) for Copy-from-Device calibration sharing.
- **`PAUSE_ALL_REQUEST` / `PAUSE_ALL_DECISION` (`FRAME_ENC` -> `INNER_JSON`, `v4.2.1`):** Allows a connected Listener to keep pause one-sided locally (catching back up seamlessly on Resume) or request Host approval (`Accept` / `Decline`) to pause playback across all devices in the room.
- **`ROOM_ROSTER` (`v3.6.0`+ / `v4.2.1`):** Includes `"host_avatar_id"` and per-member `"avatar_id"` preset identifiers alongside device names and zone roles.
- **`DJ_REVOKE` (`FRAME_ENC` -> `INNER_JSON`, `v3.6.0`):** Sent by the active Member DJ when tapping `"Give Turn Back"` (or canceling capture setup) to return control cleanly to the Host Anchor.
- Members project `expectedPosMs = hostPosMs + (nowLocalMs - toPeerTargetElapsed(hostElapsedMs))` and run `LocalSyncDriftMath`:
  - `|drift| <= 5 ms`: deadband (`1.0x`)
  - `6..18 ms`: `MediaPlayer.setPlaybackParams` smooth `1.02x` / `0.98x` micro-nudge (`150–1,100 ms`)
  - `> 18 ms`: `MediaPlayer.seekTo(expectedPosMs, SEEK_CLOSEST)`

---

## 6. Opt-In HTTP Browser Audio Sidecar (`:45457`, `v3.3.0`)

- **Default State:** OFF (Host manually enables via `Room -> Browser Audio Stream (:45457)`).
- **`GET /` or `/index.html`:** Serves self-contained HTML5 Wavey page displaying the active Room ID, source label, an unencrypted LAN warning, and `<audio controls autoplay src="/stream.wav">`.
- **`GET /stream.wav`:** Streams HTTP `200 OK` (`Content-Type: audio/wav`) with a 44-byte RIFF/WAVE header (`48,000 Hz`, 2 channels, 16-bit PCM, `0x7FFFF000` streaming payload size) fed via per-client bounded `25`-frame (`500 ms`) queues from `UniversalCaptureEngine` (zero CPU overhead when disabled or when zero browsers are connected). Returns `403 Forbidden` when Host only started the `/get` offline invite server without enabling Browser Audio Stream.

### 6.1 Offline Friend APK Invite & Integrity Endpoints (`:45457/get`, `v4.1.0`)
- **`GET /get`:** Serves a self-contained HTML5 offline invite landing page showing active `ROOM-<code>`, detected browser ABI vs served APK ABI, file size, SHA-256 checksum, one-tap download button, 3-step Android sideload guide, a `"Downloaded? Open SyncWave"` deep-link (`syncwave://join?code=<code>&host=<host-ip>&port=45455&ref=qr_invite`), and an online GitHub Releases fallback URL.
- **`GET /get/apk` & `HEAD /get/apk`:** Resolves bundled `assets/apks/` (extracted on first run) or the Host's signed installed APK (`applicationInfo.sourceDir`), matching `?abi=` or `User-Agent` (`arm64-v8a` / `armeabi-v7a` / `x86_64` / `universal`), supporting HTTP `206 Partial Content` `Range` requests, and setting `X-SyncWave-Sha256` & `ETag` headers. Plain HTTP `/get` never embeds `roomSecret` or Room Passcode so Host admission controls remain enforced.
- **`GET /get/sha256` & `GET /get/status.json`:** Serve JSON integrity checksum/ABI metadata and live transfer progress for browser polling.
- **Privacy-Safe Referral & Two-Way Rewards (`v4.2.2+`):** Clients arriving via QR (`http://<ip>:45457/get?src=qr&ref=<refId>&rtok=<tok>`) or the SyncWave website pass `"peer_ref_id"`, `"via_invite": true`, `"referrer_id"`, and `"referral_token"` inside authenticated `TYPE_HANDSHAKE_AUTH`. Upon verifying the issuer, token, and non-duplicate receiver, the Host credits `+10` points to its own ledger and sets `"host_ref_id"`, `"referral_verified": true`, and `"referral_points_awarded": 10` inside `mac_h`-authenticated `TYPE_HANDSHAKE_OK` so the invited friend also receives `+10` points with mutual verified referrer/receiver attribution.

---

## 7. API & Protocol Versioning Compatibility (`v4.2.1`)

| Layer | Current Version | Wire / Storage Identifier | Compatibility & Upgrade Guarantees |
|---|---|---|---|
| **Control Protocol (JSON/TCP `45455`)** | `v3` | `protocol_version: 3` (`Constants.PROTOCOL_VERSION`) | Strict validation `ver in 1..PROTOCOL_VERSION`; unknown/future control types fail safely without crashing receivers; `v3` enforces `FRAME_ENC` AEAD post-auth |
| **UDP Audio Stream (`45454`)** | `v3` | `0x31` (AEAD IMA ADPCM, `1,010 B`), `0x33` (AEAD `libopus v1.5.2` VBR + PLC), `0x21` (legacy v2 fallback disabled once `hasAudioKey_ == true`) | Monotonic `streamId` flush prevents stale ring-buffer bleed on `DJ_TOKEN` handoffs; 64-frame replay window blocks duplicates/replays |
| **QR & Deep Link Payloads** | `SW3\|` / `syncwave://` | `SW3\|<code>\|<ips>\|<ssid>\|<pass>\|<secret>`, legacy `SW2\|...`, `syncwave://join?code=...` | `RoomQrCodec.parse()` supports both `SW3\|` (`AuthKind.QR`) and legacy `SW2\|` / 4-digit codes (`AuthKind.CODE`/`KEY`) transparently |
| **HTTP LAN Sidecar (`45457`)** | `v4.1` | `/`, `/stream.wav`, `/get`, `/get/apk`, `/get/sha256`, `/get/status.json` | Invite endpoints support `HEAD` & HTTP `206 Partial Content`; `/stream.wav` remains `403` isolated unless Browser Audio Stream is explicitly toggled ON |
| **SQLite Schema** | `v2` | `DATABASE_VERSION = 2` (`sessions`, `track_history`, `device_audio_profiles`) | Non-destructive `onUpgrade(1 -> 2)` preserves all prior user room history & tracks while adding per-output acoustic profiles |
