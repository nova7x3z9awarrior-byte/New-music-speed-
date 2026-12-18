cmake_minimum_required(VERSION 3.22.1)
project(signalsmith_bridge LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(signalsmith_bridge SHARED
    signalsmith_jni.cpp
    dsp_effects_jni.cpp
)

target_include_directories(signalsmith_bridge PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party
)

target_compile_options(signalsmith_bridge PRIVATE
    -O3
    -fno-math-errno
    -fvisibility=hidden
    -Wall
    -Wextra
    -Wno-unused-parameter
)

# Required for 16 KB ELF page-size alignment on Android 15+ / Google Play
target_link_options(signalsmith_bridge PRIVATE
    -Wl,-z,max-page-size=16384
)

find_library(log-lib log)
target_link_libraries(signalsmith_bridge
    ${log-lib}
)
