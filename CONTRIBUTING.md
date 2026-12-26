# Contributing to SyncWave

Thank you for helping improve SyncWave! Every contribution should prioritize **stability, deterministic clock sync accuracy, minimal memory/APK footprint, and offline privacy**.

## 1. Repository Layout
- `app/src/main/kotlin/com/syncwave/app/`
  - `audio/`: `LocalPlayerController`, `PlaybackScheduler`, `NativeAudioBridge`, `HeadsetStateReceiver`, `WaveformExtractor`
  - `cap/`: `UniversalCaptureEngine` (`AudioPlaybackCapture` API 29+), `AudioSourceMonitor`
  - `data/`: `TeamDbHelper`, `SessionDao`, `TrackCacheManager`
  - `mesh/`: `LanMeshTransport`, `LocalNetworkHelper`, `RoomQrCodec`, `HttpAudioSidecarServer`, `DjTokenManager`, `SyncWaveMeshManager`
  - `security/`: `ChaCha20Poly1305`, `RoomCrypto`, `RoomAdmissionMode`
  - `service/`: `SyncWaveCoreService`, `SyncWaveTileService`, `MediaSessionTrackerService`
  - `sync/`: `ClockSyncProtocol`, `SyncBenchmarkRecorder`
  - `ui/`: Single-shell fragments (`Home`, `Team`, `Studio`, `Profile`), onboarding/help activities, `SyncBenchmarkActivity`
  - `widget/`: `SyncWaveWidgetProvider`
- `app/src/main/cpp/`: `ChaCha20Poly1305.cpp`, `ImaAdpcmCodec.cpp`, `LockFreeRingBuffer.hpp`, `JitterClockResampler.cpp`, `OboePlaybackEngine.cpp`, `UdpStreamSocket.cpp`, `native_bridge.cpp`, and standalone host C++ test suite (`tests/test_adpcm_ringbuffer.cpp`)
- `app/src/test/kotlin/com/syncwave/app/`: JUnit & Robolectric test suites
- `docs/`: SRS, PRD, TRD, Traceability Matrix, Wire Protocol, Empirical Benchmarks, Implementation Plan

## 2. Running Checks Locally & via CI
Because release APK budgets and native builds are strict, verify **both** C++ and JVM/Robolectric layers:

```bash
# 1. C++17 NDK host unit tests (ADPCM SNR, RingBuffer rational advance, Resampler telemetry, RFC 8439 ChaCha20-Poly1305)
cmake -S app/src/main/cpp -B build-host-tests -DBUILD_HOST_TESTS=ON
cmake --build build-host-tests --parallel
ctest --test-dir build-host-tests --output-on-failure

# 2. Android JVM + Robolectric Unit Tests & Lint (requires Android SDK + NDK 28.2.13676358 + Java 17)
gradle testDebugUnitTest lintDebug

# 3. Release APK build (F-Droid / CI parity; Gradle 8.9)
gradle assembleRelease
```

> **Note on Gradle Wrapper:** `gradlew`, `gradlew.bat`, and `gradle/wrapper/gradle-wrapper.properties` (Gradle `8.9`) are tracked in the repo while binary `gradle-wrapper.jar` is omitted intentionally for **F-Droid / IzzyOnDroid** reproducible source scanning. Use system `gradle` (`8.9`) or run `gradle wrapper` locally before `./gradlew`.

## 3. Coding & Documentation Rules
1. Follow [`SECURITY.md`](./SECURITY.md) — never open outbound WAN connections or log session keys/secrets.
2. Any change touching wire formats (`ControlPacket` or C++ structs) must update [`docs/WIRE_PROTOCOL.md`](./docs/WIRE_PROTOCOL.md) and pass `SecurityCryptoTest` + `test_adpcm_ringbuffer.cpp`.
3. Never use `__uint128_t` or GNU extensions in `app/src/main/cpp/` (32-bit `armeabi-v7a` splits must compile cleanly).
4. Never fabricate benchmark numbers — capture physical multi-device CSVs in **Sync Lab** and submit with [`Sync Benchmark Template`](./.github/ISSUE_TEMPLATE/sync_benchmark.md).
5. Contributions are submitted under the [Apache-2.0 License](./LICENSE).
