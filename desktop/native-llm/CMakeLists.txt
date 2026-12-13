# Notula Mac 0.2.15: notula-llm, program kecil di atas llama.cpp (Metal) untuk menyusun catatan rapat secara offline
# dengan model GGUF kecil (Qwen3 4B / Gemma 3 4B). Dijalankan app sebagai proses terpisah, jadi Batal = hentikan
# proses, dan galat model tidak menjatuhkan app. Sumber llama.cpp diambil CI dari tag resmi (lihat build-mac.yml).
cmake_minimum_required(VERSION 3.22)
project(notula_llm C CXX)

if(APPLE)
    set(CMAKE_OSX_ARCHITECTURES arm64)
    set(CMAKE_OSX_DEPLOYMENT_TARGET 12.0)
    set(GGML_METAL ON CACHE BOOL "" FORCE)
    set(GGML_METAL_EMBED_LIBRARY ON CACHE BOOL "" FORCE)
endif()
if(WIN32)
    # Notula 0.2.19 (Windows): CPU x64 (AVX2), runtime C++ statis.
    set(CMAKE_POLICY_DEFAULT_CMP0091 NEW)
    set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded")
endif()
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)

if(NOT LLAMA_SRC)
    message(FATAL_ERROR "LLAMA_SRC (folder sumber llama.cpp) wajib diisi")
endif()
add_subdirectory(${LLAMA_SRC} llama_build)

add_executable(notula-llm notula_llm.cpp)
target_link_libraries(notula-llm PRIVATE llama)
set_target_properties(notula-llm PROPERTIES CXX_STANDARD 17)
if(UNIX AND NOT APPLE)
    # Notula 0.3.0 (Linux x64): libstdc++ statis agar jalan di distro lain.
    target_link_options(notula-llm PRIVATE -static-libstdc++ -static-libgcc)
endif()
