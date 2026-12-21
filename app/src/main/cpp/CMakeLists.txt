cmake_minimum_required(VERSION 3.22.1)
project(aerosip_baresip C)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)

set(PREBUILT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/prebuilt/${ANDROID_ABI}")

if(NOT EXISTS "${PREBUILT_DIR}/lib/libbaresip.a")
    message(FATAL_ERROR
        "Missing Baresip prebuilt static libraries for ${ANDROID_ABI} at ${PREBUILT_DIR}/lib. "
        "Run ./scripts/build_baresip_android.sh first to compile OpenSSL, libopus, libre, and baresip.")
endif()

add_library(aerosip_baresip SHARED
    baresip_jni.c
)

target_include_directories(aerosip_baresip PRIVATE
    "${PREBUILT_DIR}/include"
    "${PREBUILT_DIR}/include/re"
    "${PREBUILT_DIR}/include/opus"
)

set(EXPECTED_CERT_SHA256 "" CACHE STRING "Play App Signing certificate SHA-256 (lowercase hex, no colons)")

target_compile_options(aerosip_baresip PRIVATE
    -O2
    -fvisibility=hidden
    -fno-ident
    -ffunction-sections
    -fdata-sections
)

target_compile_definitions(aerosip_baresip PRIVATE
    ANDROID=1
    HAVE_INTTYPES_H=1
    HAVE_PTHREAD=1
    STATIC=1
    "EXPECTED_CERT_SHA256=\"${EXPECTED_CERT_SHA256}\""
)

# Enforce Android 15/16 16KB ELF page-size alignment and hide imported static symbols
target_link_options(aerosip_baresip PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,--gc-sections"
    "-Wl,--exclude-libs,ALL"
)

add_library(baresip_static STATIC IMPORTED)
set_target_properties(baresip_static PROPERTIES IMPORTED_LOCATION "${PREBUILT_DIR}/lib/libbaresip.a")

add_library(re_static STATIC IMPORTED)
set_target_properties(re_static PROPERTIES IMPORTED_LOCATION "${PREBUILT_DIR}/lib/libre.a")

add_library(opus_static STATIC IMPORTED)
set_target_properties(opus_static PROPERTIES IMPORTED_LOCATION "${PREBUILT_DIR}/lib/libopus.a")

add_library(ssl_static STATIC IMPORTED)
set_target_properties(ssl_static PROPERTIES IMPORTED_LOCATION "${PREBUILT_DIR}/lib/libssl.a")

add_library(crypto_static STATIC IMPORTED)
set_target_properties(crypto_static PROPERTIES IMPORTED_LOCATION "${PREBUILT_DIR}/lib/libcrypto.a")

find_library(log-lib log)
find_library(android-lib android)
find_library(aaudio-lib aaudio)

target_link_libraries(aerosip_baresip
    -Wl,--start-group
    baresip_static
    re_static
    opus_static
    ssl_static
    crypto_static
    -Wl,--end-group
    ${log-lib}
    ${android-lib}
    ${aaudio-lib}
    m
    z
    dl
)
