# libreadio_tts.so: Qwen3-TTS (qwentts.cpp) on its own ggml fork, CPU + Vulkan.
#
# The fork is the ggml qwentts.cpp ships with: it is the one measured on the phone
# (talker on CPU, codec on Vulkan) and found numerically correct with the Q4_K_M codec.
# Translation lives in a separate library (:native-mt) on upstream llama.cpp; the two
# ggml copies never meet because every symbol here except the JNI entry points is
# hidden (see the link options at the bottom).
cmake_minimum_required(VERSION 3.22)
project(readio_tts LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_VISIBILITY_PRESET hidden)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)

set(THIRD_PARTY "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party")
set(QWENTTS "${THIRD_PARTY}/qwentts.cpp")

# The codec's tensor names are longer than ggml's default 64. This changes the layout of
# ggml_tensor, so it must hold for every translation unit that sees ggml.h.
add_compile_definitions(GGML_MAX_NAME=128)

# ── ggml ──────────────────────────────────────────────────────────────────────
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
# Every phone this app targets (Snapdragon 8 Gen 1 and later, Dimensity 9000 and later)
# has dotprod and i8mm. The app checks HWCAP2_I8MM before loading this library, so an
# older phone is told it is unsupported instead of dying of SIGILL.
set(GGML_CPU_ARM_ARCH "armv8.6-a+dotprod+i8mm+fp16" CACHE STRING "" FORCE)
set(GGML_VULKAN ON CACHE BOOL "" FORCE)

# Vulkan: the loader comes from the NDK sysroot, the C++ headers (vulkan.hpp, which the
# NDK does not ship) from the pinned Vulkan-Headers submodule, and glslc from the NDK.
find_library(READIO_VULKAN_LIB vulkan REQUIRED)
set(Vulkan_LIBRARY "${READIO_VULKAN_LIB}" CACHE FILEPATH "" FORCE)
set(Vulkan_INCLUDE_DIR "${THIRD_PARTY}/Vulkan-Headers/include" CACHE PATH "" FORCE)
if(CMAKE_HOST_SYSTEM_NAME STREQUAL "Windows")
    set(READIO_HOST_TAG windows-x86_64)
    set(READIO_EXE .exe)
elseif(CMAKE_HOST_SYSTEM_NAME STREQUAL "Darwin")
    set(READIO_HOST_TAG darwin-x86_64)
    set(READIO_EXE "")
else()
    set(READIO_HOST_TAG linux-x86_64)
    set(READIO_EXE "")
endif()
set(Vulkan_GLSLC_EXECUTABLE "${ANDROID_NDK}/shader-tools/${READIO_HOST_TAG}/glslc${READIO_EXE}" CACHE FILEPATH "" FORCE)
# find_package(Vulkan) runs under the NDK toolchain, which confines package searches to
# the sysroot; the headers above live outside it.
set(CMAKE_FIND_ROOT_PATH_MODE_PACKAGE BOTH)

# ggml-vulkan asks for the SPIRV-Headers package, for a handful of opcode constants. The
# NDK carries those headers inside its shaderc sources; a two-line package config points
# at them, so neither this machine nor CI needs a Vulkan SDK installed.
set(READIO_SPIRV_DIR "${CMAKE_BINARY_DIR}/spirv-headers")
file(WRITE "${READIO_SPIRV_DIR}/SPIRV-HeadersConfig.cmake"
"if(NOT TARGET SPIRV-Headers::SPIRV-Headers)
  add_library(SPIRV-Headers::SPIRV-Headers INTERFACE IMPORTED)
  set_target_properties(SPIRV-Headers::SPIRV-Headers PROPERTIES INTERFACE_INCLUDE_DIRECTORIES
    \"${ANDROID_NDK}/sources/third_party/shaderc/third_party/spirv-tools/external/spirv-headers/include\")
endif()
")
set(SPIRV-Headers_DIR "${READIO_SPIRV_DIR}" CACHE PATH "" FORCE)

# The shader generator is a small program ggml builds for this computer, not the phone,
# in a nested CMake run. Its own toolchain template breaks here — it pastes AGP's
# backslashed output path into CMake code and does not pass on which Ninja to use — so
# it gets one written here: the computer's compiler and the Ninja building everything else.
find_program(READIO_HOST_CC NAMES gcc clang cc NO_CMAKE_FIND_ROOT_PATH REQUIRED)
find_program(READIO_HOST_CXX NAMES g++ clang++ c++ NO_CMAKE_FIND_ROOT_PATH REQUIRED)
# AGP hands paths over with backslashes, which CMake code reads as escapes.
file(TO_CMAKE_PATH "${CMAKE_MAKE_PROGRAM}" READIO_NINJA)
set(READIO_HOST_TOOLCHAIN "${CMAKE_BINARY_DIR}/readio-host-toolchain.cmake")
file(WRITE "${READIO_HOST_TOOLCHAIN}"
"set(CMAKE_BUILD_TYPE Release)
set(CMAKE_C_COMPILER \"${READIO_HOST_CC}\")
set(CMAKE_CXX_COMPILER \"${READIO_HOST_CXX}\")
set(CMAKE_MAKE_PROGRAM \"${READIO_NINJA}\" CACHE FILEPATH \"\")
")
set(GGML_VULKAN_SHADERS_GEN_TOOLCHAIN "${READIO_HOST_TOOLCHAIN}" CACHE FILEPATH "" FORCE)

add_subdirectory("${QWENTTS}/ggml" ggml EXCLUDE_FROM_ALL)

# ── qwentts ───────────────────────────────────────────────────────────────────
# Its sources are copied into the build tree and adjusted there, so the submodule stays
# pristine and updating it is a plain checkout. Each adjustment names the exact text it
# replaces and fails the configure if that text has moved: an upstream change must be
# looked at, not silently skipped.
set(QT_SRC "${CMAKE_CURRENT_BINARY_DIR}/qwentts-src")
file(GLOB QT_FILES "${QWENTTS}/src/*.h" "${QWENTTS}/src/*.cpp")
file(MAKE_DIRECTORY "${QT_SRC}")

function(readio_patch name content_var)
    set(out "${QT_SRC}/${name}")
    if(EXISTS "${out}")
        file(READ "${out}" old)
        if(old STREQUAL "${${content_var}}")
            return()
        endif()
    endif()
    file(WRITE "${out}" "${${content_var}}")
endfunction()

function(readio_replace content_var file anchor replacement)
    string(FIND "${${content_var}}" "${anchor}" at)
    if(at EQUAL -1)
        message(FATAL_ERROR "qwentts ${file}: patch anchor not found, upstream changed:\n${anchor}")
    endif()
    string(REPLACE "${anchor}" "${replacement}" patched "${${content_var}}")
    set(${content_var} "${patched}" PARENT_SCOPE)
endfunction()

foreach(src IN LISTS QT_FILES)
    get_filename_component(name "${src}" NAME)
    file(READ "${src}" content)
    if(name STREQUAL "backend.h")
        # Thread count from the app: it knows how many big cores the phone has, and more
        # threads than that are slower, not faster (measured: 8 threads lose to 6).
        readio_replace(content "${name}"
            "static int backend_cpu_n_threads(void) {\n"
            "static int backend_cpu_n_threads(void) {\n    if (const char * e = std::getenv(\"QT_THREADS\")) { int t = std::atoi(e); if (t > 0) return t; }\n")
    elseif(name STREQUAL "pipeline-tts.cpp")
        # The codec on its own device. The talker's per-frame graphs are small and run
        # faster on the CPU; the codec is half the work and much faster on the GPU.
        readio_replace(content "${name}"
            "    if (!pipeline_codec_load(&pt->codec, codec_gguf_path, bp)) {\n"
            "    BackendPair codec_bp = bp;\n    if (const char * cd = std::getenv(\"QT_CODEC_DEVICE\")) codec_bp = backend_init(\"Codec\", cd);\n    if (!pipeline_codec_load(&pt->codec, codec_gguf_path, codec_bp)) {\n")
    endif()
    readio_patch("${name}" content)
endforeach()

execute_process(
    COMMAND git rev-parse --short HEAD
    WORKING_DIRECTORY "${QWENTTS}"
    OUTPUT_VARIABLE QT_HASH OUTPUT_STRIP_TRAILING_WHITESPACE ERROR_QUIET)
if(NOT QT_HASH)
    set(QT_HASH unknown)
endif()
set(QT_VERSION_H "#pragma once\n#define QWEN_VERSION \"${QT_HASH}\"\n")
readio_patch("version.h" QT_VERSION_H)

add_library(qwen-core STATIC
    "${QT_SRC}/qwen.cpp"
    "${QT_SRC}/pipeline-tts.cpp"
    "${QT_SRC}/pipeline-codec.cpp")
target_compile_definitions(qwen-core PUBLIC QWEN_STATIC)
target_include_directories(qwen-core PUBLIC "${QT_SRC}")
target_link_libraries(qwen-core PUBLIC ggml ggml-base ggml-cpu ggml-vulkan)
target_compile_options(qwen-core PRIVATE -w)

# ── JNI ───────────────────────────────────────────────────────────────────────
add_library(readio_tts SHARED tts_jni.cpp)
target_link_libraries(readio_tts PRIVATE qwen-core log)
# Only the JNI entry points leave this library; ggml's own symbols stay inside, so the
# translation library's (different) ggml can never be bound to them by accident.
target_link_options(readio_tts PRIVATE -Wl,--exclude-libs,ALL -Wl,--gc-sections)

# ── libreadio_mt.so: Hy-MT on upstream llama.cpp, CPU only ────────────────────
# A separate CMake build (its ggml targets would collide with the fork's above), run as
# an external project with the same Android toolchain. No Vulkan: the GPU belongs to
# the voice, and the translator's few seconds of CPU need nothing more.
include(ExternalProject)
set(LLAMA_BUILD "${CMAKE_CURRENT_BINARY_DIR}/llama-build")
set(LLAMA_LIBS
    "${LLAMA_BUILD}/src/libllama.a"
    "${LLAMA_BUILD}/ggml/src/libggml.a"
    "${LLAMA_BUILD}/ggml/src/libggml-cpu.a"
    "${LLAMA_BUILD}/ggml/src/libggml-base.a")
ExternalProject_Add(llama-ext
    SOURCE_DIR "${THIRD_PARTY}/llama.cpp"
    BINARY_DIR "${LLAMA_BUILD}"
    CMAKE_GENERATOR "${CMAKE_GENERATOR}"
    CMAKE_ARGS
        "-DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE}"
        "-DCMAKE_MAKE_PROGRAM=${READIO_NINJA}"
        "-DANDROID_ABI=${ANDROID_ABI}"
        "-DANDROID_PLATFORM=${ANDROID_PLATFORM}"
        "-DANDROID_STL=${ANDROID_STL}"
        "-DCMAKE_BUILD_TYPE=${CMAKE_BUILD_TYPE}"
        -DBUILD_SHARED_LIBS=OFF
        -DGGML_NATIVE=OFF
        -DGGML_OPENMP=OFF
        "-DGGML_CPU_ARM_ARCH=armv8.6-a+dotprod+i8mm+fp16"
        -DCMAKE_C_VISIBILITY_PRESET=hidden
        -DCMAKE_CXX_VISIBILITY_PRESET=hidden
        -DLLAMA_BUILD_COMMON=OFF
        -DLLAMA_BUILD_TESTS=OFF
        -DLLAMA_BUILD_TOOLS=OFF
        -DLLAMA_BUILD_EXAMPLES=OFF
        -DLLAMA_BUILD_SERVER=OFF
        -DLLAMA_BUILD_APP=OFF
        -DLLAMA_OPENSSL=OFF
    BUILD_COMMAND "${CMAKE_COMMAND}" --build "${LLAMA_BUILD}" --target llama
    BUILD_BYPRODUCTS ${LLAMA_LIBS}
    INSTALL_COMMAND "")

add_library(readio_mt SHARED mt_jni.cpp)
add_dependencies(readio_mt llama-ext)
target_include_directories(readio_mt PRIVATE
    "${THIRD_PARTY}/llama.cpp/include"
    "${THIRD_PARTY}/llama.cpp/ggml/include")
target_link_libraries(readio_mt PRIVATE ${LLAMA_LIBS} log m)
target_link_options(readio_mt PRIVATE -Wl,--exclude-libs,ALL -Wl,--gc-sections)
