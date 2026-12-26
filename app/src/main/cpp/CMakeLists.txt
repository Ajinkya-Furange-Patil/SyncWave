cmake_minimum_required(VERSION 3.22.1)
project(syncwave_core LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

option(BUILD_HOST_TESTS "Build host C++ unit tests without Android NDK" OFF)

if(BUILD_HOST_TESTS)
    enable_testing()
    add_executable(test_syncwave_core
        ChaCha20Poly1305.cpp
        ImaAdpcmCodec.cpp
        JitterClockResampler.cpp
        tests/test_adpcm_ringbuffer.cpp
    )
    target_include_directories(test_syncwave_core PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
    target_compile_options(test_syncwave_core PRIVATE -Wall -Wextra)
    add_test(NAME SyncWaveCoreTests COMMAND test_syncwave_core)
else()
    find_package(oboe REQUIRED CONFIG)
    find_library(log-lib log)

    add_library(syncwave_core SHARED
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
        oboe::oboe
        ${log-lib}
    )
endif()
