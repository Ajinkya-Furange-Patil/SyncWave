# Third-Party Open-Source Licenses

SyncWave (`Apache-2.0`) links or bundles the following open-source libraries. Exact versions are declared in [`app/build.gradle.kts`](./app/build.gradle.kts).

| Dependency / Component | Version | License | Purpose |
| :--- | :---: | :--- | :--- |
| **Google Oboe** (`com.google.oboe:oboe`) | `1.9.3` | Apache-2.0 | Low-latency native `AAudio` / OpenSL ES playback & sample-rate conversion (`44.1/48 kHz`) |
| **Xiph libopus** (`xiph/opus`) | `1.5.2` | BSD-3-Clause | High-quality `48 kHz` `64–160 kbps` VBR audio codec + native RFC 6716 PLC statically linked in `libsyncwave_core.so` |
| **ZXing Core** (`com.google.zxing:core`) | `3.5.3` | Apache-2.0 | Pure-Java offline `QR_CODE` encoding (`RoomQrCodec`) and Camera2 YUV luminance scanning (`QrScannerActivity`) |
| **AndroidX Core KTX** (`androidx.core:core-ktx`) | `1.13.1` | Apache-2.0 | `FileProvider`, `NotificationCompat`, edge-to-edge & compat APIs |
| **AndroidX AppCompat** (`androidx.appcompat:appcompat`) | `1.7.0` | Apache-2.0 | Activity lifecycle & backward-compatible UI chrome |
| **Material Components** (`com.google.android.material:material`) | `1.12.0` | Apache-2.0 | Material 3 Wavey cards, chips, switches, pills & bottom navigation |
| **AndroidX ConstraintLayout** (`androidx.constraintlayout:constraintlayout`) | `2.1.4` | Apache-2.0 | Constraint-based responsive activity layouts |
| **AndroidX RecyclerView** (`androidx.recyclerview:recyclerview`) | `1.3.2` | Apache-2.0 | Peer grid, session history, and buffer progress lists |
| **AndroidX Fragment KTX** (`androidx.fragment:fragment-ktx`) | `1.8.4` | Apache-2.0 | Single-shell fragment switching (`Home` / `Room` / `Studio` / `Profile`) |
| **AndroidX Lifecycle Runtime KTX** (`androidx.lifecycle:lifecycle-runtime-ktx`) | `2.8.6` | Apache-2.0 | Lifecycle-aware components |
| **JUnit 4** (`junit:junit`, test only) | `4.13.2` | EPL-1.0 | JVM unit test runner |
| **Robolectric** (`org.robolectric:robolectric`, test only) | `4.13` | MIT | Android UI, SQLite, Intent & Resource unit tests |
| **AndroidX Test Core / Espresso** (test only) | `1.6.1` / `3.6.1` | Apache-2.0 | Instrumentation & Robolectric context helpers |
| **org.json** (`org.json:json`, test only) | `20240303` | JSON License | JVM unit test JSON parser parity |
| **SyncWave C++ ChaCha20-Poly1305 & IMA ADPCM** | Clean-room `v3` | Apache-2.0 | First-party RFC 8439 AEAD & IMA ADPCM codec written for SyncWave (verified against RFC 8439 §2.8.2 test vectors) |

> Notice: `com.google.android.gms:play-services-nearby` was **completely removed** in `v3.0.0`, leaving zero proprietary Google Play Services SDKs inside release APKs (`dependenciesInfo` is disabled for F-Droid / IzzyOnDroid reproducible builds).
