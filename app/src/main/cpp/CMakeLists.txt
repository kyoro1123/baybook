# libbaybook_tts.so: ZONOS3-Mini on Zyphra's own C++/ggml runtime (servers/ggml); its codec
# may run on a Snapdragon's NPU.
#
# Only the runtime's core is built: the backbone (zonos3) and the ZAC codec (zac.cpp).
# Its own CMakeLists also builds the HTTP server, whose text normalizer is a Rust
# library, so the sources are listed here instead. A link error after updating the
# submodule means upstream moved a function into a file not listed below.
#
# Translation lives in a separate library on upstream llama.cpp; the two ggml copies
# never meet because every symbol here except the JNI entry points is hidden.
cmake_minimum_required(VERSION 3.22)
project(baybook_tts LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_C_VISIBILITY_PRESET hidden)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)
# One compiler per core ran a 16 GB laptop out of memory on large sources.
set_property(GLOBAL PROPERTY JOB_POOLS compile=6)
set(CMAKE_JOB_POOL_COMPILE compile)

set(THIRD_PARTY "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party")
set(ZONOS3 "${THIRD_PARTY}/zonos3")
set(ZONOS3_SRC "${ZONOS3}/servers/ggml/src")
# AGP hands paths over with backslashes, which CMake code reads as escapes.
file(TO_CMAKE_PATH "${CMAKE_MAKE_PROGRAM}" APP_NINJA)

# ── ggml (the runtime's pinned copy) ──────────────────────────────────────────
# The runtime carries its ggml changes as patches and applies them at configure time;
# the same loop as its own CMakeLists. Most are for GPUs, but the codec's CPU
# convolution (ggml_conv_1d_implicit) comes from one of them, so all are applied to
# keep ggml exactly as Zyphra tests it. Ours, in patches/ next to this file, go on top.
# Already-patched trees are skipped.
find_package(Git REQUIRED)
file(GLOB GGML_PATCHES "${ZONOS3}/servers/ggml/patches/*.patch")
list(SORT GGML_PATCHES)
file(GLOB OUR_PATCHES CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/patches/*.patch")
list(APPEND GGML_PATCHES ${OUR_PATCHES})
function(apply_patches tree)
  foreach(_patch ${ARGN})
    get_filename_component(_name ${_patch} NAME)
    execute_process(
        COMMAND ${GIT_EXECUTABLE} -C "${tree}" apply --reverse --check ${_patch}
        RESULT_VARIABLE _applied OUTPUT_QUIET ERROR_QUIET)
    if (NOT _applied EQUAL 0)
        execute_process(
            COMMAND ${GIT_EXECUTABLE} -C "${tree}" apply ${_patch}
            RESULT_VARIABLE _rc ERROR_VARIABLE _err)
        if (NOT _rc EQUAL 0)
            message(FATAL_ERROR "ggml patch ${_name} does not apply:\n${_err}")
        endif()
    endif()
  endforeach()
endfunction()
apply_patches("${ZONOS3}/servers/ggml/ggml" ${GGML_PATCHES})
file(GLOB LLAMA_PATCHES CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/patches/llama/*.patch")
apply_patches("${THIRD_PARTY}/llama.cpp" ${LLAMA_PATCHES})
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
# The block kernels patches/cpu-f32-block-matmul.patch brings back; off by default here.
set(GGML_LLAMAFILE ON CACHE BOOL "" FORCE)
set(GGML_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
# Every phone this app targets (Snapdragon 8 Gen 1 and later, Dimensity 9000 and later)
# has dotprod and i8mm. The app checks for i8mm before loading this library, so an
# older phone is told it is unsupported instead of dying of SIGILL. i8mm is also what
# the runtime's repacked Q4_0 experts run on: the backbone made 9.6 s of speech in 0.7 s.
set(GGML_CPU_ARM_ARCH "armv8.6-a+dotprod+i8mm+fp16" CACHE STRING "" FORCE)
# The codec on Qualcomm's NPU, when their Hexagon SDK is there to compile for it; without
# the SDK the library is the CPU-only one.
if (HEXAGON_SDK_ROOT)
    set(GGML_HEXAGON ON CACHE BOOL "" FORCE)
    set(PREBUILT_LIB_DIR android_aarch64)
endif()
add_subdirectory("${ZONOS3}/servers/ggml/ggml" ggml EXCLUDE_FROM_ALL)

# ── zonos3 core ───────────────────────────────────────────────────────────────
# The registries the runtime shares with Zyphra's Python package, compiled in as
# headers exactly as its own CMakeLists does (zonos3_embed_json there).
set(ZONOS3_GENERATED "${CMAKE_CURRENT_BINARY_DIR}/zonos3-generated")
function(zonos3_embed_json source symbol header)
    set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${source})
    file(READ ${source} hex HEX)
    string(LENGTH "${hex}" hex_len)
    math(EXPR ZONOS3_EMBED_LEN "${hex_len} / 2")
    string(REGEX REPLACE "([0-9a-f][0-9a-f])" "0x\\1," ZONOS3_EMBED_BYTES "${hex}")
    set(ZONOS3_EMBED_SOURCE ${source})
    set(ZONOS3_EMBED_SYMBOL ${symbol})
    configure_file("${ZONOS3_SRC}/embed-json.h.in" "${ZONOS3_GENERATED}/${header}" @ONLY)
endfunction()
set(ZONOS3_REGISTRIES "${ZONOS3}/model/src/zonos3/registries")
zonos3_embed_json("${ZONOS3_REGISTRIES}/languages.json" zonos3_languages_json zonos3-languages-json.h)
zonos3_embed_json("${ZONOS3_REGISTRIES}/generation.json" zonos3_generation_json zonos3-generation-json.h)
zonos3_embed_json("${ZONOS3_REGISTRIES}/short_text.json" zonos3_short_text_json zonos3-short-text-json.h)

add_library(zonos3-lmdb STATIC
    "${ZONOS3}/servers/ggml/vendor/lmdb/mdb.c"
    "${ZONOS3}/servers/ggml/vendor/lmdb/midl.c")
target_include_directories(zonos3-lmdb PUBLIC "${ZONOS3}/servers/ggml/vendor/lmdb")
target_compile_options(zonos3-lmdb PRIVATE -w)

add_library(zonos3-core STATIC
    "${ZONOS3_SRC}/zonos3-text.cpp"
    "${ZONOS3_SRC}/zonos3.cpp"
    "${ZONOS3_SRC}/zonos3-graph.cpp"
    "${ZONOS3_SRC}/zonos3-sampler.cpp"
    "${ZONOS3_SRC}/zonos3-prompt.cpp"
    "${ZONOS3_SRC}/zonos3-tokenizer.cpp"
    "${ZONOS3_SRC}/zonos3-steer.cpp"
    "${ZONOS3_SRC}/zonos3-languages.cpp"
    "${ZONOS3_SRC}/zonos3-generation.cpp"
    "${ZONOS3_SRC}/zonos3-phonemes.cpp"
    "${ZONOS3_SRC}/zonos3-laci.cpp"
    "${ZONOS3_SRC}/zonos3-span-follow.cpp"
    "${ZONOS3_SRC}/zonos3-short-text.cpp"
    "${ZONOS3_SRC}/zonos3-accent.cpp"
    "${ZONOS3_SRC}/zonos3-edit.cpp"
    "${ZONOS3_SRC}/zac.cpp")
target_include_directories(zonos3-core
    PUBLIC "${ZONOS3_SRC}" "${ZONOS3}/servers/ggml/ggml/include"
    PRIVATE "${ZONOS3}/servers/ggml/vendor" "${ZONOS3_GENERATED}")
target_link_libraries(zonos3-core PUBLIC ggml zonos3-lmdb ${CMAKE_DL_LIBS})
target_compile_options(zonos3-core PRIVATE -w)
# Lets the compiler add a sum up in a different order, which is what it takes to use the
# vector units: the codec's resampler, one long sum per sample on a single core, was a tenth
# of all the time. The sound stays within 7 of 32767.
set_source_files_properties("${ZONOS3_SRC}/zac.cpp" PROPERTIES
    COMPILE_OPTIONS "-fassociative-math;-fno-signed-zeros;-fno-trapping-math")

# ── Number reader (zyphra-textnorm) ───────────────────────────────────────────
# Zyphra's text normalizer turns digits, dates, money and symbols into words the way
# the model was trained to hear them. It is Rust, built by cargo into a static library
# for the phone; only the Chinese and English grammars and the pre-pass go in.
# rust-toolchain.toml next to this file pins the compiler.
find_program(CARGO cargo HINTS "$ENV{CARGO_HOME}/bin" "$ENV{HOME}/.cargo/bin" REQUIRED)
set(TEXTNORM_DIR "${ZONOS3}/third_party/zyphra-textnorm")
if (NOT EXISTS "${TEXTNORM_DIR}/Cargo.toml")
    message(FATAL_ERROR "The number reader needs its submodule: git -C third_party/zonos3 submodule update --init --depth 1 third_party/zyphra-textnorm")
endif()
set(TEXTNORM_TARGET_DIR "${CMAKE_CURRENT_BINARY_DIR}/textnorm")
set(TEXTNORM_LIB "${TEXTNORM_TARGET_DIR}/aarch64-linux-android/release/libzyphra_textnorm.a")
file(GLOB_RECURSE TEXTNORM_SOURCES CONFIGURE_DEPENDS "${TEXTNORM_DIR}/src/*.rs" "${TEXTNORM_DIR}/data/*")
add_custom_command(
    OUTPUT "${TEXTNORM_LIB}"
    COMMAND "${CARGO}" rustc --release --locked --lib -p zyphra-textnorm
        --no-default-features --features capi,prepass,lang-zh,lang-en --crate-type staticlib
        --target aarch64-linux-android
        --manifest-path "${TEXTNORM_DIR}/Cargo.toml" --target-dir "${TEXTNORM_TARGET_DIR}"
    WORKING_DIRECTORY "${CMAKE_CURRENT_SOURCE_DIR}"
    DEPENDS ${TEXTNORM_SOURCES} "${TEXTNORM_DIR}/Cargo.toml" "${TEXTNORM_DIR}/Cargo.lock"
    COMMENT "cargo build zyphra-textnorm"
    USES_TERMINAL
    VERBATIM)
add_custom_target(zyphra-textnorm-build DEPENDS "${TEXTNORM_LIB}")
add_library(zyphra-textnorm STATIC IMPORTED GLOBAL)
set_target_properties(zyphra-textnorm PROPERTIES
    IMPORTED_LOCATION "${TEXTNORM_LIB}"
    INTERFACE_INCLUDE_DIRECTORIES "${TEXTNORM_DIR}/include")
add_dependencies(zyphra-textnorm zyphra-textnorm-build)

# ── JNI ───────────────────────────────────────────────────────────────────────
add_library(baybook_tts SHARED tts_jni.cpp)
# LACI's alignment heads, fitted by Zyphra for ZONOS3-Mini, one set per language: which
# attention heads follow the reading position. Compiled in like the registries above.
set(ZONOS3_LACI_HEADS "${ZONOS3}/assets/laci_heads")
zonos3_embed_json("${ZONOS3_LACI_HEADS}/zonos3_mini_heads_zh.json" laci_heads_zh_json laci-heads-zh.h)
zonos3_embed_json("${ZONOS3_LACI_HEADS}/zonos3_mini_heads.json" laci_heads_en_json laci-heads-en.h)
target_include_directories(baybook_tts PRIVATE "${ZONOS3_GENERATED}")
target_link_libraries(baybook_tts PRIVATE zonos3-core zyphra-textnorm log dl)
# Only the JNI entry points leave this library; ggml's own symbols stay inside, so the
# translation library's (different) ggml can never be bound to them by accident.
target_link_options(baybook_tts PRIVATE -Wl,--exclude-libs,ALL -Wl,--gc-sections)

# What runs on the NPU itself: one small library per chip generation, from the same source.
if (HEXAGON_SDK_ROOT)
    # Targets of their own: after baybook_tts's link they would be left out whenever only the
    # NPU's half had changed, and the app would carry the old one.
    foreach(_arch v73 v75 v79 v81)
        add_custom_target(voice-${_arch} COMMAND ${CMAKE_COMMAND} -E copy_if_different
            "${CMAKE_CURRENT_BINARY_DIR}/ggml/src/ggml-hexagon/libggml-htp-${_arch}.so" "${HTP_LIB_DIR}/${ANDROID_ABI}/libggml-htp-voice-${_arch}.so")
        add_dependencies(voice-${_arch} htp-${_arch})
        add_dependencies(baybook_tts voice-${_arch})
    endforeach()
endif()

# ── libbaybook_mt.so: Hy-MT on upstream llama.cpp ─────────────────────────────
# A separate CMake build (its ggml targets would collide with the voice's above), run as
# an external project with the same Android toolchain.
include(ExternalProject)
set(LLAMA_BUILD "${CMAKE_CURRENT_BINARY_DIR}/llama-build")
set(LLAMA_LIBS
    "${LLAMA_BUILD}/src/libllama.a"
    "${LLAMA_BUILD}/ggml/src/libggml.a"
    "${LLAMA_BUILD}/ggml/src/libggml-cpu.a"
    "${LLAMA_BUILD}/ggml/src/libggml-base.a")
set(LLAMA_NPU_ARGS)
set(LLAMA_NPU_TARGETS)
if (HEXAGON_SDK_ROOT)
    list(APPEND LLAMA_LIBS "${LLAMA_BUILD}/ggml/src/ggml-hexagon/libggml-hexagon.a")
    set(LLAMA_NPU_ARGS -DGGML_HEXAGON=ON "-DHEXAGON_SDK_ROOT=${HEXAGON_SDK_ROOT}"
        "-DHEXAGON_TOOLS_ROOT=${HEXAGON_TOOLS_ROOT}" -DPREBUILT_LIB_DIR=android_aarch64)
    set(LLAMA_NPU_TARGETS htp-v73 htp-v75 htp-v79 htp-v81)
endif()
ExternalProject_Add(llama-ext
    SOURCE_DIR "${THIRD_PARTY}/llama.cpp"
    BINARY_DIR "${LLAMA_BUILD}"
    CMAKE_GENERATOR "${CMAKE_GENERATOR}"
    CMAKE_ARGS
        "-DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE}"
        "-DCMAKE_MAKE_PROGRAM=${APP_NINJA}"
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
        ${LLAMA_NPU_ARGS}
    BUILD_COMMAND "${CMAKE_COMMAND}" --build "${LLAMA_BUILD}" --target llama ${LLAMA_NPU_TARGETS}
    BUILD_BYPRODUCTS ${LLAMA_LIBS}
    INSTALL_COMMAND "")

add_library(baybook_mt SHARED mt_jni.cpp)
add_dependencies(baybook_mt llama-ext)
target_include_directories(baybook_mt PRIVATE
    "${THIRD_PARTY}/llama.cpp/include"
    "${THIRD_PARTY}/llama.cpp/ggml/include")
target_link_libraries(baybook_mt PRIVATE ${LLAMA_LIBS} log m)
target_link_options(baybook_mt PRIVATE -Wl,--exclude-libs,ALL -Wl,--gc-sections)
if (HEXAGON_SDK_ROOT)
    target_link_libraries(baybook_mt PRIVATE ${CMAKE_DL_LIBS})
    foreach(_arch v73 v75 v79 v81)
        add_custom_target(translator-${_arch} COMMAND ${CMAKE_COMMAND} -E copy_if_different
            "${LLAMA_BUILD}/ggml/src/ggml-hexagon/libggml-htp-${_arch}.so" "${HTP_LIB_DIR}/${ANDROID_ABI}/libggml-htp-${_arch}.so")
        add_dependencies(translator-${_arch} llama-ext)
        add_dependencies(baybook_mt translator-${_arch})
    endforeach()
endif()
