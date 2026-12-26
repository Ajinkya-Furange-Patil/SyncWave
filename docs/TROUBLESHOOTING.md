# SyncWave Troubleshooting, OEM Battery Guides & FAQ

Quick solutions for Wi-Fi isolation, OEM background killers, Android audio capture restrictions, Bluetooth latency tuning, and offline APK sharing.

---

## 1. Quick Connection & Audio Checklist

1. **Both phones on the exact same subnet:** Verify in **Room -> Tap Host Network Banner (Diagnostics)** that both devices share the same prefix (`192.168.43.x`, `192.168.1.x`, etc.) rather than mobile cellular carrier IPs (`100.64.x.x` or `rmnet*`).
2. **Router AP / Client Isolation:** Many hotel, college, and café routers enable **AP/Client Isolation**, blocking phone-to-phone UDP/TCP packets even when ping fails silently. Switch to **Host Mobile Hotspot** or SyncWave's 1-tap **Quick Hotspot**.
3. **5 GHz vs 2.4 GHz Stability:** SyncWave warns if your Wi-Fi link degrades on congested channels (`RadioCheckHelper`) and recommends **2.4 GHz** (longer wall penetration) or **Host Hotspot**.
4. **Silent Disco Check:** If speakers are silent while headphones/earbuds aren't plugged in, check **Profile -> Silent Disco Mode** — Silent Disco intentionally mutes phone speakers (`0.0f` gain) until wired or Bluetooth headphones connect.

---

## 2. OEM Background Survival Setup (Xiaomi, Samsung, Oppo, Vivo, OnePlus, Huawei)

Android OEM ROMs aggressively freeze background Foreground Services when screen-off unless battery exemptions are configured on **both Host and Member** phones:

- **Xiaomi / Redmi / POCO (MIUI / HyperOS):**
  - Open **App Info -> Battery saver -> No restrictions**.
  - Enable **Autostart** in Security -> Permissions -> Autostart, and lock SyncWave in the **Recents** task switcher (long press -> padlock).
- **Samsung (OneUI):**
  - Open **Settings -> Apps -> SyncWave -> Battery -> Unrestricted**.
  - Under **Device Care -> Battery -> Background usage limits**, verify SyncWave is NOT in *Sleeping* or *Deep sleeping apps*.
- **Oppo / Realme (ColorOS / Realme UI):**
  - **App Info -> Battery usage -> Allow background activity** + **Allow auto launch**.
- **Vivo / iQOO (FuntouchOS / OriginOS):**
  - **iManager -> App manager -> Autostart** -> enable SyncWave + **Allow high background power consumption**.
- **OnePlus (OxygenOS):**
  - **App Info -> Battery usage -> Allow background activity** & disable **Sleep standby optimization** in Battery settings.
- **Huawei / Honor (EMUI / MagicOS):**
  - **App launch -> Manage manually** -> enable **Auto-launch**, **Secondary launch**, and **Run in background**.

*(SyncWave surfaces an in-app one-tap shortcut (`PREF_OEM_BATTERY_ACKNOWLEDGED`, asked once enabled/acknowledged) via the Home/Profile **Keep Playing in Background** banner `OemBatteryHelper` and in **Profile -> How to Use -> Brand Battery Guides**.)*

---

## 3. Acoustic Calibration & Bluetooth Earbud Lag

- **Why do Bluetooth / TWS earbuds lag behind phone speakers?**
  - Hardware Bluetooth codecs (SBC/AAC/aptX) introduce **80–220 ms** of wireless DAC buffering inside the earbuds themselves.
- **How to align phones automatically (`<= 5 ms` target):**
  1. Go to **Profile -> Sound Profiles & Calibration -> Auto-Calibrate Sound** (or connect your headphones first so SyncWave switches to the `Bluetooth A2DP` or `TWS Earbuds` profile).
  2. Place the Host speaker and Member phone near each other in a quiet room and tap **Run Chirp Calibration** (`1–4 kHz` matched-filter pulse; requires on-demand `RECORD_AUDIO` permission).
  3. Fine-tune using the `±5 ms` live slider (`CalibrationScopeView`) and optionally share the saved profile across identical models in the room.

---

## 4. Protected App Capture ("Audio Protected by Android")

- Android 10+ `AudioPlaybackCapture` allows apps like Netflix, Disney+, banking apps, VoIP calls (`WhatsApp/Phone calls`), or specific DRM media players to set `ALLOW_CAPTURE_BY_NONE`.
- When Android blocks internal capture (`> 2,000 ms` sustained all-zero frames), SyncWave alerts you with the Player banner (`banner_capture_blocked`). Switch to:
  - A **Local `.mp3`/`.wav` track** via **Play Song** (best `<= 20 ms` lock), or
  - **YouTube / Podcasts / Browser / Local Music Player**, or **Pass the Mic**.

---

## 5. Offline Friend APK Invite (`:45457/get`) & Player Control Tips

1. **Friend camera scans QR but browser won't open page:** Ensure your friend disabled mobile cellular data OR is connected directly to your **Hotspot / same Wi-Fi**. Some browsers push `.local`/LAN IP traffic onto 5G when the Wi-Fi says "No internet".
2. **Android asks "For your security, your phone is not allowed to install unknown apps":** Tap **Settings -> Allow from this source** once for Chrome/browser, install `SyncWave.apk`, then tap **"Downloaded? Open SyncWave"** on the web page to jump directly back into the room (`syncwave://join`).
3. **Host uses `arm64-v8a` split while friend has an older 32-bit phone:** If the host installed `app-universal-release.apk`, SyncWave serves all ABIs automatically; otherwise tap the **GitHub Releases** button on `/get` when mobile data is available.
4. **Pause Only Me vs Pause Everyone:** Tapping **Pause** on a listener phone lets you pause **only your phone** (tapping Resume jumps straight back into sync with the Host) or ask the Host to **Pause Everyone** (`v4.2.1` Host **Allow / Keep Playing** banner).

---

## 6. Frequently Asked Questions (FAQ)

- **Q: If SyncWave works 100% offline, why does it request `INTERNET` permission?**
  - **A:** Android's Linux kernel (`AID_INET`) blocks *any* `TCP`/`UDP` socket creation without `android.permission.INTERNET`, even strictly on local hotspot subnets. SyncWave never opens WAN/internet connections; verify yourself in `SECURITY.md` or inspect packets with `tcpdump`.
- **Q: Does SyncWave support Spotify, YouTube Music, or SoundCloud?**
  - **A:** Yes — any app using standard Android media playback that does not opt out via DRM `ALLOW_CAPTURE_BY_NONE` works via **Play Any App Sound**. You can also adjust quality between **Standard (Ultra-Low CPU)** ADPCM (`~48 KB/s`) and **High Quality Opus (`64–160 kbps`)** in **Profile -> Sound Quality (Codec)**.
- **Q: How many phones can connect at once?**
  - **A:** SyncWave supports up to **8 connected phones** (`Constants.MAX_PEERS = 8`) per room, relaying audio efficiently through the Anchor Host's C++ zero-decode UDP fan-out.
- **Q: Are audio streams and room keys encrypted?**
  - **A:** Yes. App-to-app TCP `45455` control messages (`FRAME_ENC`) and UDP `45454` audio packets (`v3`) use **ECDH P-256 + HMAC-SHA256 + HKDF-SHA256 + RFC 8439 ChaCha20-Poly1305** with a 64-frame replay bitmap. Only the opt-in **Listen in Web Browser** & offline APK portal on `:45457` use plain HTTP on trusted local Wi-Fi (and `/stream.wav` stays off unless explicitly enabled).
- **Q: Why is there no iOS or Windows/Linux desktop client?**
  - **A:** SyncWave focuses strictly on Android-to-Android synchronized speaker meshes (Oboe `AAudio` + `AudioPlaybackCapture`) so the APK stays `< 5 MB` with zero accounts or external dependencies. See the **Anti-Roadmap** in [`docs/STRATEGIC_ROADMAP.md`](./STRATEGIC_ROADMAP.md).
- **Q: Can anyone hijack playback once in my room?**
  - **A:** Only if you approve them! Host **Require DJ Approval** is ON by default, and **Room Access** defaults to **Ask Host** (with **Key Locked** and **Open** modes available).
