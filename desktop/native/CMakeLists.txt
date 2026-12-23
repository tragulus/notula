# Notula Mac 0.2.14: whisper.cpp dengan Metal (GPU Apple Silicon) sebagai pustaka JNI untuk aplikasi desktop.
# Notula 0.2.19: juga Windows x64 (CPU), notula_whisper.dll. Notula 0.3.0: juga Linux x64, libnotula_whisper.so.
# Sumber whisper.cpp lengkap (termasuk backend Metal) diambil CI dari rilis resmi v1.9.5, versi yang sama dengan
# salinan di third_party/ yang dipakai Android (salinan itu hanya memuat backend CPU).
cmake_minimum_required(VERSION 3.22)
project(notula_whisper_mac C CXX)

if(APPLE)
    set(CMAKE_OSX_ARCHITECTURES arm64)
    set(CMAKE_OSX_DEPLOYMENT_TARGET 12.0)
    # Dasar M1, supaya jalan di semua Mac Apple Silicon (runner CI bisa saja M2/M3).
    set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -mcpu=apple-m1")
    set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -mcpu=apple-m1")
    set(GGML_METAL ON CACHE BOOL "" FORCE)
    set(GGML_METAL_EMBED_LIBRARY ON CACHE BOOL "" FORCE)
endif()
if(WIN32)
    # Notula 0.2.19 (Windows): CPU x64 dengan AVX2 (bawaan ggml tanpa GGML_NATIVE), runtime C++ statis agar tidak
    # perlu Visual C++ Redistributable. Kebijakan diteruskan ke whisper.cpp yang memakai cmake_minimum_required lama.
    set(CMAKE_POLICY_DEFAULT_CMP0091 NEW)
    set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded")
endif()

if(UNIX AND NOT APPLE)
    # Notula 0.3.0 (Linux x64): pustaka statis whisper/ggml ditautkan ke .so, jadi perlu PIC; libstdc++ statis agar
    # jalan di distro lain tanpa bergantung pada versi libstdc++ mesin build.
    set(CMAKE_POSITION_INDEPENDENT_CODE ON)
endif()

# Notula 0.2.20 (Windows): varian GPU Vulkan (notula_whisper_vk.dll, perlu Vulkan SDK saat build). App memuatnya bila
# PC punya pemuat Vulkan (vulkan-1.dll dari driver kartu grafis); bila tidak, notula_whisper.dll (CPU) yang dimuat.
option(NOTULA_VULKAN "Bangun whisper.cpp dengan backend Vulkan" OFF)
if(NOTULA_VULKAN)
    set(GGML_VULKAN ON CACHE BOOL "" FORCE)
endif()

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)

if(NOT WHISPER_SRC)
    message(FATAL_ERROR "WHISPER_SRC (folder sumber whisper.cpp) wajib diisi")
endif()
add_subdirectory(${WHISPER_SRC} whisper_build)

# Hanya kepala JNI yang dibutuhkan (libjvm tidak ditautkan; JVM sudah berjalan saat pustaka dimuat).
if(NOT JNI_INCLUDE)
    set(JNI_INCLUDE "$ENV{JAVA_HOME}/include")
endif()
if(NOT EXISTS "${JNI_INCLUDE}/jni.h")
    message(FATAL_ERROR "jni.h tidak ditemukan di ${JNI_INCLUDE}; isi JAVA_HOME atau -DJNI_INCLUDE")
endif()
add_library(notula_whisper SHARED whisper_mac_jni.cpp)
if(WIN32)
    set(JNI_MD ${JNI_INCLUDE}/win32)
elseif(UNIX AND NOT APPLE)
    set(JNI_MD ${JNI_INCLUDE}/linux)
else()
    set(JNI_MD ${JNI_INCLUDE}/darwin)
endif()
# Notula 0.3.4: pengaturan whisper_full dan saringan pengulangan (whisper_run.h) dipakai bersama dengan HP.
target_include_directories(notula_whisper PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/../../app/src/main/cpp)
target_include_directories(notula_whisper PRIVATE ${JNI_INCLUDE} ${JNI_MD} ${WHISPER_SRC}/include ${WHISPER_SRC}/ggml/include)
target_link_libraries(notula_whisper PRIVATE whisper ggml)
set_target_properties(notula_whisper PROPERTIES CXX_STANDARD 17)
if(UNIX AND NOT APPLE)
    target_link_options(notula_whisper PRIVATE -static-libstdc++ -static-libgcc)
endif()
if(NOTULA_VULKAN)
    set_target_properties(notula_whisper PROPERTIES OUTPUT_NAME notula_whisper_vk)
endif()
