cmake_minimum_required(VERSION 3.22.1)
project(signalsmith_stretch LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(signalsmith_stretch SHARED
    signalsmith_jni.cpp
)

target_include_directories(signalsmith_stretch PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/third_party
)

target_compile_options(signalsmith_stretch PRIVATE
    -O3
    -ffast-math
    -fno-exceptions
    -fno-rtti
    -fvisibility=hidden
    -funroll-loops
)

if (ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_options(signalsmith_stretch PRIVATE -mfpu=neon)
endif()
