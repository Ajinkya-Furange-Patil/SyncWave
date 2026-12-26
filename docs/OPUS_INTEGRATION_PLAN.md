# Opus Codec Integration Architecture (Implemented)

**Status:** ✅ Implemented & Shipped (`v3.9.0`–`v4.2.1`, statically linked **Xiph `libopus v1.5.2`**)  
**Target:** Phase 10 (`v3.9.0+`)  
**Measured Total `arm64-v8a` APK Footprint (`v4.2.1`):** `4,153,529` bytes (`~4.0 MB`, well under `5.0 MB` budget)

---

## Overview

Integrate Opus audio codec to provide high-quality audio option alongside existing IMA ADPCM codec.

**Why Opus?**
- Superior quality: 96-160 kbps Opus > 48 kbps ADPCM
- Comparable latency: 20ms frame size (same as current)
- Built-in PLC (Packet Loss Concealment)
- Efficient: ~250-350 KB library size
- RFC 6716 standard, widely adopted

**Keep ADPCM as default:** Maintains backwards compatibility and ultra-low CPU option.

---

## Integration Options

### Option 1: Android System Opus (MediaCodec)
**Pros:**
- Zero APK size impact
- Maintained by system
- Hardware acceleration possible

**Cons:**
- Not available on all devices (Android 10+, but inconsistent OEM support)
- Higher latency (buffer management)
- Complex API (requires MediaCodec setup)
- Unreliable availability

**Verdict:** ❌ Too unreliable for core feature

---

### Option 2: Prefab Package from Maven
**Pros:**
- Clean dependency management
- Official builds
- Automatic updates

**Cons:**
- Limited Prefab packages available for Opus
- May not exist or be outdated

**Investigation Required:**
```gradle
// Check if available:
// implementation("org.opus-codec:opus:1.4.0") // Not standard
```

**Verdict:** ⚠️ Check availability first

---

### Option 3: Bundled Prebuilt libopus.so
**Pros:**
- Full control over version
- Known APK size impact
- Reliable availability

**Cons:**
- Must build for each ABI (arm64-v8a, armeabi-v7a, x86_64)
- Manual updates
- Requires hosting prebuilt binaries

**Implementation:**
1. Build libopus 1.4+ for Android ABIs
2. Place in `app/src/main/jniLibs/<abi>/libopus.so`
3. Link in CMakeLists.txt:
```cmake
add_library(opus SHARED IMPORTED)
set_target_properties(opus PROPERTIES IMPORTED_LOCATION
    ${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libopus.so)
target_link_libraries(syncwave_core opus)
```

**Verdict:** ✅ Most reliable, known size

---

### Option 4: Source Build via CMake FetchContent
**Pros:**
- Always up-to-date
- Compile-time optimizations
- Single source of truth

**Cons:**
- Increases build time significantly
- Complex CMake setup
- May exceed size budget with debug symbols

**Implementation:**
```cmake
include(FetchContent)
FetchContent_Declare(
    opus
    GIT_REPOSITORY https://gitlab.xiph.org/xiph/opus.git
    GIT_TAG v1.4
)
FetchContent_MakeAvailable(opus)
target_link_libraries(syncwave_core opus)
```

**Verdict:** ⚠️ Backup option if prebuilt fails

---

## Selected Implementation Strategy (Source Static Build via `CMakeLists.txt`)

- Built statically from upstream **Xiph `libopus v1.5.2`** with `-Os`, `-ffunction-sections`, `-fdata-sections`, and `ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON` (`16 KB` ELF aligned across `arm64-v8a`, `armeabi-v7a`, and `x86_64`).
- Uses offline F-Droid pre-staged source (`app/src/main/cpp/third_party/opus` in `metadata/com.syncwave.app.yml`) when present, with CMake `FetchContent` (`https://github.com/xiph/opus.git` `v1.5.2`) fallback for CI/local builds.
- Preserves **IMA ADPCM (`0x31`)** as the ultra-low-CPU default and adds **High Quality Opus (`0x33`)** at `64 / 96 / 128 / 160 kbps` VBR with RFC 6716 Packet Loss Concealment (`OpusCodec::decodeLost`).

---

## Implementation Status Checklist

### Build & Native C++ Integration
- [x] Integrated **Xiph `libopus v1.5.2`** statically in `app/src/main/cpp/CMakeLists.txt` (multi-ABI + `BUILD_HOST_TESTS=ON`)
- [x] Verified `arm64-v8a` release APK size = `4,153,529` bytes (`<= 5.0 MB` limit in CI)
- [x] Implemented `OpusCodec.hpp` / `OpusCodec.cpp` (`OPUS_APPLICATION_AUDIO`, `VBR`, complexity `5`, RFC 6716 PLC)
- [x] Wired encrypted AEAD UDP `0x33` packets (`UdpOpusPayloadHeader` + `ChaCha20-Poly1305` + `Poly1305` tag) in `UdpStreamSocket.cpp`
- [x] Exposed `nativeSetCodecConfig` & codec telemetry (`NativeAudioBridge`)

### Kotlin, UI & Automated Tests
- [x] Added `AudioCodecOption` (`ADPCM` / `OPUS`) & `AudioQualitySelector` (`64 / 96 / 128 / 160 kbps`) in `ProfileFragment` & `WaveyDialogs`
- [x] Displayed active codec/bitrate & SNR in **Sync Speed Check** (`SyncBenchmarkActivity`)
- [x] Verified native C++ encode/decode + PLC & `Phase10AudioQualityTest` on GitHub Actions CI

### Remaining Physical Hardware Validation
- [ ] Run subjective blind A/B listening check across 2+ physical phones (`Opus 128 kbps` vs `ADPCM`)
- [ ] Record 1-hour physical battery & CPU profiler trace comparing `ADPCM` vs `Opus 128 kbps` in `docs/BENCHMARKS.md`

---

## Actual Wire Format (`verCodec = 0x33`, Shipped)
See [`docs/WIRE_PROTOCOL.md §4.1`](./WIRE_PROTOCOL.md#41-udp-45454-encrypted-opus-mode-v3-vercodec--0x33-v390):
- **`16 B` `UdpEncryptedHeader` (AAD):** `magic (0x5357)`, `verCodec (0x33)`, `flags`, `senderSlot`, `reserved0`, `reserved1`, `streamId`, `frameSeq`
- **Encrypted Ciphertext:** `UdpOpusPayloadHeader (12 B: captureTsHostMs, peakRms, opusPayloadBytes)` + `opusData[<= 512 B]`
- **`16 B` RFC 8439 Poly1305 Tag** (replaces legacy unencrypted draft proposal)

---

**Document Owner:** Development Team  
**Last Updated:** 2026-12-26  
**Status:** ✅ Shipped in `v3.9.0`–`v4.2.1`; physical A/B & battery profiling pending
