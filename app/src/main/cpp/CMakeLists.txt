cmake_minimum_required(VERSION 3.22.1)
project(syncwave_core LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

option(BUILD_HOST_TESTS "Build host C++ unit tests without Android NDK" OFF)

# Static libopus build configuration (reproducible offline source dir OR FetchContent fallback)
set(OPUS_BUILD_SHARED_LIBRARY OFF CACHE BOOL "" FORCE)
set(OPUS_BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(OPUS_BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
set(OPUS_INSTALL_PKG_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
set(OPUS_INSTALL_CMAKE_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
set(OPUS_STACK_PROTECTOR OFF CACHE BOOL "" FORCE)
set(OPUS_DISABLE_INTRINSICS ON CACHE BOOL "" FORCE)
set(OPUS_CUSTOM_MODES OFF CACHE BOOL "" FORCE)
set(OPUS_DRED OFF CACHE BOOL "" FORCE)
set(OPUS_OSCE OFF CACHE BOOL "" FORCE)

if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/third_party/opus/CMakeLists.txt")
    add_subdirectory("${CMAKE_CURRENT_SOURCE_DIR}/third_party/opus" opus_build EXCLUDE_FROM_ALL)
else()
    include(FetchContent)
    FetchContent_Declare(
        opus
        URL https://github.com/xiph/opus/archive/refs/tags/v1.5.2.tar.gz
    )
    FetchContent_MakeAvailable(opus)
endif()

set_target_properties(opus PROPERTIES POSITION_INDEPENDENT_CODE ON)
target_compile_options(opus PRIVATE -Os -ffunction-sections -fdata-sections -fvisibility=hidden)

if(BUILD_HOST_TESTS)
    enable_testing()
    add_executable(test_syncwave_core
        CalibrationChirp.cpp
        ChaCha20Poly1305.cpp
        ImaAdpcmCodec.cpp
        JitterClockResampler.cpp
        OpusCodec.cpp
        tests/test_adpcm_ringbuffer.cpp
    )
    target_include_directories(test_syncwave_core PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
    target_compile_options(test_syncwave_core PRIVATE -Wall -Wextra)
    target_link_libraries(test_syncwave_core PRIVATE opus)
    add_test(NAME SyncWaveCoreTests COMMAND test_syncwave_core)
else()
    find_package(oboe REQUIRED CONFIG)
    find_library(log-lib log)

    add_library(syncwave_core SHARED
        CalibrationChirp.cpp
        ChaCha20Poly1305.cpp
        ImaAdpcmCodec.cpp
        JitterClockResampler.cpp
        OboePlaybackEngine.cpp
        UdpStreamSocket.cpp
        OpusCodec.cpp
        native_bridge.cpp
    )

    target_include_directories(syncwave_core PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
    target_compile_options(syncwave_core PRIVATE -Os -ffunction-sections -fdata-sections -fvisibility=hidden)
    target_link_options(syncwave_core PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
    target_link_libraries(syncwave_core
        opus
        oboe::oboe
        ${log-lib}
    )
endif()
