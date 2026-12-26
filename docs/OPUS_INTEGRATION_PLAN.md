# Opus Codec Integration Plan

**Status:** 🟡 Research Phase  
**Target:** Phase 10 (v3.9.0)  
**APK Size Budget:** +250-350 KB (keep total <5.5 MB)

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

## Recommended Approach: Hybrid

**Phase 1: Prebuilt Integration (v3.9.0)**
1. Use prebuilt libopus.so for arm64-v8a only (primary target)
2. Test APK size impact (<5.5 MB total)
3. Verify quality improvement in A/B test
4. Keep ADPCM as default codec

**Phase 2: Multi-ABI Support (v4.0.0)**
1. Add armeabi-v7a prebuilt
2. Fallback to ADPCM on x86_64 (emulators)
3. Document codec availability per ABI

**Phase 3: Optional Source Build (v4.1.0+)**
1. If prebuilts cause issues, switch to FetchContent
2. Add CMake caching to minimize rebuild time

---

## APK Size Budget Analysis

**Current Size:**
- v3.6.0 arm64-v8a: ~4.8 MB
- Budget remaining: ~700 KB

**Opus Library Size:**
| ABI | libopus.so Size | Feasibility |
|-----|----------------|-------------|
| arm64-v8a | ~280 KB | ✅ Fits |
| armeabi-v7a | ~250 KB | ✅ Fits |
| x86_64 | ~320 KB | ⚠️ Tight |

**Strategy:** Ship arm64-v8a + armeabi-v7a only, skip x86_64 (emulators can use ADPCM).

---

## Implementation Checklist

### Phase 1: Research & Preparation
- [ ] Download Opus 1.4+ prebuilt or build from source
- [ ] Test libopus.so size for arm64-v8a
- [ ] Create test APK with bundled Opus
- [ ] Verify < 5.5 MB total size

### Phase 2: Code Integration
- [x] Create OpusCodec.hpp/cpp stub
- [ ] Add libopus.so to jniLibs/arm64-v8a/
- [ ] Update CMakeLists.txt to link libopus
- [ ] Implement encoder wrapper in OpusCodec.cpp
- [ ] Implement decoder with PLC in OpusCodec.cpp
- [ ] Add JNI bridge methods in native_bridge.cpp

### Phase 3: Kotlin Integration
- [ ] Create OpusAudioCodec.kt wrapper
- [ ] Add codec selection in mesh protocol
- [ ] Update UDP packet format for Opus
- [ ] Add bitrate selector UI (64/96/128/160 kbps)

### Phase 4: Testing & Validation
- [ ] A/B quality comparison (ADPCM vs Opus 128 kbps)
- [ ] Latency measurement (should be <150ms)
- [ ] CPU usage profiling
- [ ] Battery drain test
- [ ] Packet loss recovery test

### Phase 5: UI & UX
- [ ] Add "Audio Quality" setting in Profile
- [ ] Default: "Automatic" (ADPCM for compatibility)
- [ ] Options: "Ultra-Low CPU" (ADPCM), "High Quality" (Opus)
- [ ] Show codec in Sync Lab telemetry

---

## Technical Specifications

### Opus Configuration
```cpp
// Encoder Settings
Sample Rate: 48000 Hz
Channels: 2 (Stereo)
Frame Size: 960 samples (20 ms)
Application: OPUS_APPLICATION_AUDIO
VBR: Enabled
Complexity: 5 (mobile-optimized)
Bitrate: 64000 / 96000 / 128000 / 160000 bps

// Decoder Settings
PLC: Enabled (automatic on packet loss)
FEC: Disabled (too much overhead for real-time)
```

### UDP Packet Format
```
Opus Packet (variable size):
[32 B] Header:
  - uint32 stream_id
  - uint32 frame_seq
  - uint64 capture_ts_host_ms
  - uint16 codec_type (0=ADPCM, 1=OPUS)
  - uint16 opus_packet_size
  - uint32 rms_meta
  - [8 B] reserved
[N B] Opus Data (60-400 bytes for 20ms @ 64-160 kbps)

Maximum packet size: ~450 bytes (well under 1472 B MTU)
```

---

## Fallback Strategy

**If Opus integration fails or exceeds budget:**
1. Keep ADPCM as only option in v3.9.0
2. Defer Opus to v4.0.0+ with more aggressive size optimizations
3. Focus on other Phase 10 features (stereo roles, Pass the Mic)

**If Opus is unreliable on some devices:**
1. Auto-detect Opus support on startup
2. Fall back to ADPCM if Opus encode/decode fails
3. Show "Codec: ADPCM (device compatibility)" in UI

---

## Performance Targets

| Metric | ADPCM (Current) | Opus Target | Test Method |
|--------|----------------|-------------|-------------|
| Bitrate | ~48 KB/s | 128 KB/s (16 KB/s per 20ms) | Packet capture |
| Latency | <150 ms | <150 ms | Two-phone RTT |
| CPU Usage | ~3-4% | <6% | Android Profiler |
| Battery | Baseline | <120% of ADPCM | 1-hour test |
| SNR | ~36 dB | >50 dB | Audacity spectrum |

---

## References

- **Opus Codec:** https://opus-codec.org/
- **RFC 6716:** https://tools.ietf.org/html/rfc6716
- **Android NDK Audio Guide:** https://developer.android.com/ndk/guides/audio
- **Opus Git:** https://gitlab.xiph.org/xiph/opus

---

## Next Actions

1. **This Week:** Research prebuilt libopus.so availability
2. **Next Week:** Test integration with single-ABI build
3. **Week 3:** Complete OpusCodec.cpp implementation
4. **Week 4:** UI integration and A/B testing

---

**Document Owner:** Development Team  
**Last Updated:** 2026-12-21  
**Status:** Pending size test with prebuilt
