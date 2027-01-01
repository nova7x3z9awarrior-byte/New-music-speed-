# Official Rubber Band Library 4.0.0 (from nivaca/slowdown-android)
# SPDX-License-Identifier: GPL-2.0-or-later
cmake_minimum_required(VERSION 3.22)
project(slowdown_rb C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(RUBBERBAND_DIR ${CMAKE_CURRENT_SOURCE_DIR}/rubberband-4.0.0)

add_library(rubberband STATIC ${RUBBERBAND_DIR}/single/RubberBandSingle.cpp)
target_include_directories(rubberband PUBLIC ${RUBBERBAND_DIR})
target_compile_definitions(rubberband PRIVATE NDEBUG)
# Always optimize Rubber Band at -O3 even in debug builds so R3 runs in real time
target_compile_options(rubberband PRIVATE -O3 -fPIC)

add_library(slowdown_rb SHARED rubberband_jni.cpp)
target_include_directories(slowdown_rb PRIVATE ${RUBBERBAND_DIR})
target_compile_options(slowdown_rb PRIVATE -Wall -Wextra -O2)
target_link_libraries(slowdown_rb rubberband log)
target_link_options(slowdown_rb PRIVATE -Wl,-z,max-page-size=16384)
