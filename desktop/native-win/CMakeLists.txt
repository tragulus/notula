# Notula 0.2.19 (Windows): pengubah audio notula-decode di atas Media Foundation bawaan Windows.
cmake_minimum_required(VERSION 3.22)
project(notula_decode CXX)
set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded")
add_executable(notula-decode notula_decode.cpp)
target_compile_definitions(notula-decode PRIVATE UNICODE _UNICODE)
target_link_libraries(notula-decode PRIVATE mfplat mfreadwrite mfuuid ole32)
