#!/usr/bin/env bash
# ==============================================================================
# AeroSIP Softphone — 100% Permissive (BSD-3-Clause / Apache-2.0) Native Builder
# Builds static libraries for Android (arm64-v8a, armeabi-v7a, x86_64) with
# Android 15/16 16KB ELF page-size alignment:
#   - OpenSSL 3.x   (Apache-2.0)    -> libssl.a, libcrypto.a
#   - libopus       (BSD-3-Clause)  -> libopus.a
#   - libre         (BSD-3-Clause)  -> libre.a
#   - baresip       (BSD-3-Clause)  -> libbaresip.a
#
# Zero GPL / Zero LGPL: explicitly excludes bcg729, ffmpeg/avcodec, libsndfile,
# and zrtpcpp. Call recording is handled by AeroSIP's proprietary C WAV aufilt.
# ==============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
BUILD_ROOT="${ROOT_DIR}/.baresip_build"
PREBUILT_ROOT="${ROOT_DIR}/app/src/main/cpp/prebuilt"

OPENSSL_VERSION="${OPENSSL_VERSION:-3.5.10}"
OPUS_VERSION="${OPUS_VERSION:-1.5.2}"
RE_TAG="${RE_TAG:-${RE_VERSION:-v4.14.0}}"
BARESIP_TAG="${BARESIP_TAG:-${BARESIP_VERSION:-v4.14.0}}"
ANDROID_API="${ANDROID_API:-24}"
ABIS=(${ABIS:-arm64-v8a armeabi-v7a x86_64})

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
    if [[ -n "${ANDROID_SDK_ROOT:-}" && -d "${ANDROID_SDK_ROOT}/ndk" ]]; then
        ANDROID_NDK_HOME="$(ls -d "${ANDROID_SDK_ROOT}"/ndk/* 2>/dev/null | sort -V | tail -n 1 || true)"
    fi
fi

if [[ -z "${ANDROID_NDK_HOME:-}" || ! -d "${ANDROID_NDK_HOME}" ]]; then
    echo "ERROR: ANDROID_NDK_HOME is not set and no NDK was found under ANDROID_SDK_ROOT/ndk." >&2
    echo "Install Android NDK r26+ (r27+ recommended for 16KB page alignment) and re-run." >&2
    exit 1
fi

HOST_OS="$(uname -s | tr '[:upper:]' '[:lower:]')"
HOST_TAG="${HOST_OS}-x86_64"
TOOLCHAIN="${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/${HOST_TAG}"
if [[ ! -d "${TOOLCHAIN}" && "${HOST_OS}" == "darwin" && -d "${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/darwin-arm64" ]]; then
    TOOLCHAIN="${ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/darwin-arm64"
fi

JOBS="$(nproc 2>/dev/null || sysctl -n hw.ncpu 2>/dev/null || echo 4)"
mkdir -p "${BUILD_ROOT}/src" "${PREBUILT_ROOT}"

echo "==> Using Android NDK: ${ANDROID_NDK_HOME}"
echo "==> Target ABIs: ${ABIS[*]} (API ${ANDROID_API}, 16KB page alignment enabled)"

# ------------------------------------------------------------------------------
# 1. Fetch permissive upstream sources
# ------------------------------------------------------------------------------
fetch_sources() {
    if [[ ! -d "${BUILD_ROOT}/src/openssl-${OPENSSL_VERSION}" ]]; then
        echo "==> Downloading OpenSSL ${OPENSSL_VERSION} (Apache-2.0)..."
        curl -fL "https://www.openssl.org/source/openssl-${OPENSSL_VERSION}.tar.gz" \
            -o "${BUILD_ROOT}/src/openssl-${OPENSSL_VERSION}.tar.gz"
        tar -xzf "${BUILD_ROOT}/src/openssl-${OPENSSL_VERSION}.tar.gz" -C "${BUILD_ROOT}/src"
    fi

    if [[ ! -d "${BUILD_ROOT}/src/opus-${OPUS_VERSION}" ]]; then
        echo "==> Downloading libopus ${OPUS_VERSION} (BSD-3-Clause)..."
        curl -fL "https://downloads.xiph.org/releases/opus/opus-${OPUS_VERSION}.tar.gz" \
            -o "${BUILD_ROOT}/src/opus-${OPUS_VERSION}.tar.gz"
        tar -xzf "${BUILD_ROOT}/src/opus-${OPUS_VERSION}.tar.gz" -C "${BUILD_ROOT}/src"
    fi

    if [[ ! -d "${BUILD_ROOT}/src/re" ]]; then
        echo "==> Cloning libre ${RE_TAG} (BSD-3-Clause)..."
        git clone --depth 1 --branch "${RE_TAG}" https://github.com/baresip/re.git "${BUILD_ROOT}/src/re"
    fi

    if [[ ! -d "${BUILD_ROOT}/src/baresip" ]]; then
        echo "==> Cloning baresip ${BARESIP_TAG} (BSD-3-Clause)..."
        git clone --depth 1 --branch "${BARESIP_TAG}" https://github.com/baresip/baresip.git "${BUILD_ROOT}/src/baresip"
    fi
}

# ------------------------------------------------------------------------------
# 2. Build all 4 libraries for a single Android ABI
# ------------------------------------------------------------------------------
build_for_abi() {
    local ABI="$1"
    local OPENSSL_TARGET=""
    case "${ABI}" in
        arm64-v8a)   OPENSSL_TARGET="android-arm64" ;;
        armeabi-v7a) OPENSSL_TARGET="android-arm" ;;
        x86_64)      OPENSSL_TARGET="android-x86_64" ;;
        *)           echo "Unsupported ABI: ${ABI}" >&2; exit 1 ;;
    esac

    local PREFIX="${PREBUILT_ROOT}/${ABI}"
    local WORK="${BUILD_ROOT}/work/${ABI}"
    mkdir -p "${PREFIX}/lib" "${PREFIX}/include" "${WORK}"

    local COMMON_CFLAGS="-O2 -fPIC -DANDROID"
    local PAGE_LDFLAGS="-Wl,-z,max-page-size=16384"

    echo "============================================================"
    echo "==> Building OpenSSL ${OPENSSL_VERSION} for ${ABI}"
    echo "============================================================"
    rm -rf "${WORK}/openssl"
    cp -a "${BUILD_ROOT}/src/openssl-${OPENSSL_VERSION}" "${WORK}/openssl"
    (
        cd "${WORK}/openssl"
        export ANDROID_NDK_ROOT="${ANDROID_NDK_HOME}"
        export PATH="${TOOLCHAIN}/bin:${PATH}"
        ./Configure "${OPENSSL_TARGET}" \
            "-D__ANDROID_API__=${ANDROID_API}" \
            no-shared no-tests no-ui-console no-stdio-engine \
            --prefix="${PREFIX}" --openssldir="${PREFIX}/ssl"
        make -j"${JOBS}" build_libs
        make install_dev
    )

    echo "============================================================"
    echo "==> Building libopus ${OPUS_VERSION} for ${ABI}"
    echo "============================================================"
    cmake -S "${BUILD_ROOT}/src/opus-${OPUS_VERSION}" -B "${WORK}/opus" \
        -DCMAKE_TOOLCHAIN_FILE="${ANDROID_NDK_HOME}/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="${ABI}" \
        -DANDROID_PLATFORM="android-${ANDROID_API}" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_INSTALL_PREFIX="${PREFIX}" \
        -DCMAKE_C_FLAGS="${COMMON_CFLAGS}" \
        -DCMAKE_SHARED_LINKER_FLAGS="${PAGE_LDFLAGS}" \
        -DBUILD_SHARED_LIBS=OFF \
        -DOPUS_BUILD_PROGRAMS=OFF \
        -DOPUS_BUILD_TESTING=OFF \
        -DOPUS_INSTALL_PKG_CONFIG_MODULE=ON
    cmake --build "${WORK}/opus" -j"${JOBS}"
    cmake --install "${WORK}/opus"

    echo "============================================================"
    echo "==> Building libre ${RE_TAG} for ${ABI}"
    echo "============================================================"
    cmake -S "${BUILD_ROOT}/src/re" -B "${WORK}/re" \
        -DCMAKE_TOOLCHAIN_FILE="${ANDROID_NDK_HOME}/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="${ABI}" \
        -DANDROID_PLATFORM="android-${ANDROID_API}" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_INSTALL_PREFIX="${PREFIX}" \
        -DCMAKE_PREFIX_PATH="${PREFIX}" \
        -DCMAKE_C_FLAGS="${COMMON_CFLAGS}" \
        -DCMAKE_SHARED_LINKER_FLAGS="${PAGE_LDFLAGS}" \
        -DOPENSSL_ROOT_DIR="${PREFIX}" \
        -DOPENSSL_INCLUDE_DIR="${PREFIX}/include" \
        -DOPENSSL_CRYPTO_LIBRARY="${PREFIX}/lib/libcrypto.a" \
        -DOPENSSL_SSL_LIBRARY="${PREFIX}/lib/libssl.a" \
        -DUSE_OPENSSL=ON \
        -DUSE_ZLIB=ON \
        -DRE_BUILD_SHARED=OFF \
        -DRE_BUILD_STATIC=ON
    cmake --build "${WORK}/re" -j"${JOBS}"
    cmake --install "${WORK}/re"

    echo "============================================================"
    echo "==> Building baresip ${BARESIP_TAG} (BSD-only static modules) for ${ABI}"
    echo "============================================================"
    # Strictly permissive module allow-list (NO bcg729, NO ffmpeg/avcodec, NO libsndfile, NO zrtp)
    local BSD_MODULES="aaudio;account;auconv;auresamp;contact;debug_cmd;dtls_srtp;g711;g722;ice;menu;natpmp;opus;srtp;stun;turn"
    cmake -S "${BUILD_ROOT}/src/baresip" -B "${WORK}/baresip" \
        -DCMAKE_TOOLCHAIN_FILE="${ANDROID_NDK_HOME}/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="${ABI}" \
        -DANDROID_PLATFORM="android-${ANDROID_API}" \
        -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_INSTALL_PREFIX="${PREFIX}" \
        -DCMAKE_PREFIX_PATH="${PREFIX}" \
        -DCMAKE_C_FLAGS="${COMMON_CFLAGS} -I${PREFIX}/include -I${PREFIX}/include/re -I${PREFIX}/include/opus" \
        -DCMAKE_SHARED_LINKER_FLAGS="${PAGE_LDFLAGS}" \
        -DOPENSSL_ROOT_DIR="${PREFIX}" \
        -DOPENSSL_INCLUDE_DIR="${PREFIX}/include" \
        -DOPENSSL_CRYPTO_LIBRARY="${PREFIX}/lib/libcrypto.a" \
        -DOPENSSL_SSL_LIBRARY="${PREFIX}/lib/libssl.a" \
        -DRE_INCLUDE_DIR="${PREFIX}/include/re" \
        -DRE_LIBRARY="${PREFIX}/lib/libre.a" \
        -DOPUS_INCLUDE_DIR="${PREFIX}/include/opus" \
        -DOPUS_LIBRARY="${PREFIX}/lib/libopus.a" \
        -DSTATIC=ON \
        -DBUILD_SHARED_LIBS=OFF \
        -DMODULES="${BSD_MODULES}" \
        -DAPP_MODULES="" \
        -DUSE_AVCODEC=OFF \
        -DUSE_AVFORMAT=OFF \
        -DUSE_SNDFILE=OFF \
        -DUSE_ZRTP=OFF \
        -DUSE_G729=OFF
    cmake --build "${WORK}/baresip" -j"${JOBS}"
    cmake --install "${WORK}/baresip"

    echo "==> Completed ${ABI}: ${PREFIX}/lib"
    ls -lh "${PREFIX}/lib"/*.a
}

fetch_sources
for abi in "${ABIS[@]}"; do
    build_for_abi "${abi}"
done

echo ""
echo "SUCCESS: All permissive BSD/Apache static libraries built in ${PREBUILT_ROOT}."
echo "You can now run: ./gradlew :app:assembleDebug"
