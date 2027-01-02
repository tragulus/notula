cmake_minimum_required(VERSION 3.22.1)
project(kerani_whisper LANGUAGES C CXX)

# Build debug AGP memakai -O0, yang membuat inferensi puluhan kali lebih lambat. Paksa optimasi di semua varian.
set(CMAKE_C_FLAGS_DEBUG "-O3 -DNDEBUG")
set(CMAKE_CXX_FLAGS_DEBUG "-O3 -DNDEBUG")

# whisper.cpp (MIT) dibangun statis, hanya backend CPU.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
# Kernel int8 KleidiAI (Arm, Apache-2.0): encoder q8_0 ±25% lebih cepat lagi (docs/benchmark.md §9). Sumbernya
# diunduh CMake saat build dari rilis resmi, versi dan MD5 dikunci di whisper.cpp.
set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)

add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/whisper.cpp whisper_build)

add_library(kerani_whisper SHARED whisper_jni.cpp requant.cpp)
target_include_directories(kerani_whisper PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/whisper.cpp/include
    ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/whisper.cpp/ggml/include)
target_link_libraries(kerani_whisper PRIVATE whisper ggml log android)

# TinyASR (Apache-2.0): pustaka statis Rust libtinyasr.a untuk arm64 dibangun di CI
# (cargo build --release --features c-api --target aarch64-linux-android, lihat
# docs/tinyasr-integrasi.md) dan diletakkan di jniLibs/arm64-v8a sebelum Gradle jalan.
# Tanpa berkas itu target ini dilewati supaya build lama tetap jalan.
if(EXISTS ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/arm64-v8a/libtinyasr.a)
    add_library(tinyasr STATIC IMPORTED)
    set_target_properties(tinyasr PROPERTIES
        IMPORTED_LOCATION ${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/arm64-v8a/libtinyasr.a)
    add_library(kerani_tinyasr SHARED tinyasr_jni.cpp)
    target_include_directories(kerani_tinyasr PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/tinyasr/include)
    target_link_libraries(kerani_tinyasr PRIVATE tinyasr log android dl m)
endif()
