# SPDX-License-Identifier: LicenseRef-MITNC-1.0
cmake_minimum_required(VERSION 3.25)
project(qycheck LANGUAGES C CXX)
add_compile_options("-ffile-prefix-map=${CMAKE_CURRENT_BINARY_DIR}/..=qy")
get_filename_component(qy "${CMAKE_CURRENT_BINARY_DIR}/.." ABSOLUTE)
add_compile_options("-ffile-prefix-map=${qy}=qy")
# ggml otherwise embeds whatever Git checkout contains build/qwen/src.
# The input revisions are recorded in Qwen.txt for both archive and Git builds.
set(GIT_EXE OFF)
add_subdirectory("${CMAKE_CURRENT_BINARY_DIR}/../src" src)

# Opt-in only. Keep the regression executable outside the Android library.
add_executable(qy-convolution-check EXCLUDE_FROM_ALL native/convolution_test.cpp)
target_compile_features(qy-convolution-check PRIVATE cxx_std_17)
target_include_directories(qy-convolution-check PRIVATE "${qy}/src/include" "${qy}/src/src/families")
target_link_libraries(qy-convolution-check PRIVATE qwen3asr speechcommon)
