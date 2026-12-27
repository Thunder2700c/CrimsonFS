cmake_minimum_required(VERSION 3.22.1)
project(crimson_jni C)

# Verify prebuilt Blood core library and minimal FOSS libarchive are staged for arm64-v8a
# by .github/workflows/build-apk.yml prior to Gradle assemble.
set(PREBUILT_DIR "${CMAKE_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}")
set(BLOOD_HEADER_DIR "${CMAKE_SOURCE_DIR}/../../../../../crimson-core/include")

add_library(crimson_core SHARED IMPORTED)
set_target_properties(crimson_core PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_DIR}/libcrimson_core.so"
)

add_library(archive SHARED IMPORTED)
set_target_properties(archive PROPERTIES
    IMPORTED_LOCATION "${PREBUILT_DIR}/libarchive.so"
)

add_library(crimson_jni SHARED crimson_jni.c)

target_include_directories(crimson_jni PRIVATE
    "${BLOOD_HEADER_DIR}"
    "${CMAKE_SOURCE_DIR}/../../../../../crimson-core/c_src"
)

# Force 16 KiB ELF LOAD segment alignment on Android 15/16 devices.
target_link_options(crimson_jni PRIVATE "-Wl,-z,max-page-size=16384")

target_link_libraries(crimson_jni
    crimson_core
    archive
    log
)
