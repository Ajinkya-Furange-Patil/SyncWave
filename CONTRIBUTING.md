# Contributing to SyncWave

Thank you for helping improve SyncWave! Every contribution should prioritize **stability, deterministic clock sync accuracy, minimal memory/APK footprint (`<= 5.0 MB` arm64 release APK), and offline privacy**.

## 1. Repository Layout
- `app/src/main/kotlin/com/syncwave/app/`
  - `audio/`: `LocalPlayerController`, `PlaybackScheduler`, `NativeAudioBridge`, `HeadsetStateReceiver`, `WaveformExtractor`
  - `cap/`: `UniversalCaptureEngine` (`AudioPlaybackCapture` API 29+), `MicCaptureEngine`, `VoiceDspProcessor`, `AudioSourceMonitor`
  - `data/`: `TeamDbHelper` (`v2`), `SessionDao`, `TrackCacheManager`
  - `mesh/`: `LanMeshTransport`, `LocalNetworkHelper`, `RoomQrCodec`, `HttpAudioSidecarServer`, `ApkShareManager`, `DjTokenManager`, `SyncWaveMeshManager`
  - `security/`: `ChaCha20Poly1305`, `RoomCrypto`, `RoomAdmissionMode`
  - `service/`: `SyncWaveCoreService`, `SyncWaveTileService`, `MediaSessionTrackerService`
  - `sync/`: `ClockSyncProtocol`, `AdaptiveJitterController`, `AcousticCalibrationEngine`, `SyncBenchmarkRecorder`
  - `ui/`: Single-shell fragments (`Home`, `Team`, `Studio`, `Profile`), onboarding/help activities, `SyncBenchmarkActivity`, `CalibrationScopeView`, `WaveyDialogs`
  - `util/`: `Constants`, `HashUtils`, `OemBatteryHelper`, `PermissionHelper`, `RadioCheckHelper`
  - `widget/`: `SyncWaveWidgetProvider`
- `app/src/main/cpp/`: `CalibrationChirp.cpp`, `ChaCha20Poly1305.cpp`, `ImaAdpcmCodec.cpp`, `OpusCodec.cpp`, `JitterClockResampler.cpp`, `LockFreeRingBuffer.hpp`, `OboePlaybackEngine.cpp`, `UdpStreamSocket.cpp`, `native_bridge.cpp`, and host C++ tests (`tests/test_adpcm_ringbuffer.cpp`)
- `app/src/test/kotlin/com/syncwave/app/`: `70` JUnit & Robolectric unit tests across `14` test suites (`ClockSyncProtocolTest`, `ControlPacketTest`, `PermissionAndTokenTest`, `SecurityCryptoTest`, `TeamDbAndCacheTest`, `Phase3`–`Phase13`, `IssueFixesRegressionTest`, `MainShellNavigationTest`)
- `docs/`: `SRS`, `PRD`, `TRD`, `TRACEABILITY_MATRIX`, `WIRE_PROTOCOL`, `BENCHMARKS`, `TROUBLESHOOTING`, `RELEASE_NOTES_v4.2.1`, `RELEASE_NOTES_v4.2.0`

## 2. Running Checks Locally & via CI
Because release APK budgets and native builds are strict, verify **both** C++ and JVM/Robolectric layers:

```bash
# 1. C++17 NDK host unit tests (ADPCM/Opus/Chirp/Resampler/AEAD)
cmake -S app/src/main/cpp -B build-host-tests -DBUILD_HOST_TESTS=ON
cmake --build build-host-tests --parallel
ctest --test-dir build-host-tests --output-on-failure

# 2. Android JVM + Robolectric Unit Tests & Lint (requires Android SDK + NDK 28.2.13676358 + Java 17)
gradle testDebugUnitTest lintDebug

# 3. Release APK build (F-Droid / CI parity; Gradle 8.9)
gradle assembleRelease
```

> **Note on Gradle Wrapper:** `gradlew`, `gradlew.bat`, and `gradle/wrapper/gradle-wrapper.properties` (Gradle `8.9`) are tracked in the repo while binary `gradle-wrapper.jar` is omitted intentionally for **F-Droid / IzzyOnDroid** reproducible source scanning. Use system `gradle` (`8.9`) or run `gradle wrapper` locally before `./gradlew`.

## 3. Coding, Documentation & Scope Rules
1. Follow [`SECURITY.md`](./SECURITY.md) — never open outbound WAN connections or log session keys/secrets.
2. Any change touching wire formats (`ControlPacket`, `:45457/get`, or C++ structs) must update [`docs/WIRE_PROTOCOL.md`](./docs/WIRE_PROTOCOL.md) and pass `SecurityCryptoTest` + `test_adpcm_ringbuffer.cpp`.
3. Never use `__uint128_t` or GNU extensions in `app/src/main/cpp/` (32-bit `armeabi-v7a` splits must compile cleanly).
4. Never fabricate benchmark numbers — capture physical multi-device CSVs in **Sync Speed Check** and submit with [`Sync Benchmark Template`](./.github/ISSUE_TEMPLATE/sync_benchmark.md).
5. Respect [`docs/STRATEGIC_ROADMAP.md`](./docs/STRATEGIC_ROADMAP.md) Anti-Roadmap boundaries (no cloud servers, accounts, ads, DLNA, or Snapcast servers).
6. Good starter areas for new contributors (`good first issue`): additional OEM battery deep-links in `OemBatteryHelper`, non-English `values-*/strings.xml` translations, and mixed-OEM field benchmark CSVs.
7. Contributions are submitted under the [Apache-2.0 License](./LICENSE).

## 4. Acknowledgments
- **Author & Maintainer:** Mst. Ajinkya Nitesh Furange (Computer Engineering Department, Vidyavardhini's Bhausaheb Vartak Polytechnic)
- **Open-Source Upstream Projects:** Google Oboe (`1.9.3`), Xiph.Org `libopus` (`1.5.2`), ZXing Core (`3.5.3`), AndroidX / Material 3, and Robolectric. See [`THIRD_PARTY_LICENSES.md`](./THIRD_PARTY_LICENSES.md).
