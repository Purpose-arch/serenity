#!/usr/bin/env bash
set -euo pipefail

# Builds hev-socks5-tunnel (arm64-v8a) with 16 KB ELF page alignment for Serenity VPN (TODO P1-02).
#
# Usage:
#   ./scripts/build_hev_socks5_tunnel_16kb.sh [HEV_TAG]

TAG="${1:-main}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
WORK_DIR="${WORK_DIR:-$(mktemp -d -t hev-socks5-tunnel-16kb.XXXXXX)}"
OUT_DIR="${REPO_ROOT}/app/src/main/jniLibs/arm64-v8a"

echo "==> Checking prerequisites (git, make, python3, Android NDK r27+)"
command -v git >/dev/null || { echo "ERROR: git not found"; exit 1; }
command -v make >/dev/null || { echo "ERROR: make not found"; exit 1; }
command -v python3 >/dev/null || { echo "ERROR: python3 not found"; exit 1; }

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  if [[ -n "${ANDROID_HOME:-}" && -d "${ANDROID_HOME}/ndk" ]]; then
    ANDROID_NDK_HOME="$(find "${ANDROID_HOME}/ndk" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -n 1)"
  elif [[ -d "${HOME}/Library/Android/sdk/ndk" ]]; then
    ANDROID_NDK_HOME="$(find "${HOME}/Library/Android/sdk/ndk" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -n 1)"
  elif [[ -d "/opt/homebrew/share/android-commandlinetools/ndk" ]]; then
    ANDROID_NDK_HOME="$(find "/opt/homebrew/share/android-commandlinetools/ndk" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -n 1)"
  fi
fi

if [[ -z "${ANDROID_NDK_HOME:-}" || ! -d "${ANDROID_NDK_HOME}" ]]; then
  echo "ERROR: ANDROID_NDK_HOME is not set and no NDK found. Install NDK r27/r28+."
  exit 1
fi

NDK_BUILD="${ANDROID_NDK_HOME}/ndk-build"
if [[ ! -x "${NDK_BUILD}" ]]; then
  echo "ERROR: ndk-build not found in ${ANDROID_NDK_HOME}"
  exit 1
fi

echo "==> Using NDK: ${ANDROID_NDK_HOME}"
echo "==> Cloning heiher/hev-socks5-tunnel (${TAG}) into ${WORK_DIR}"
git clone --depth 1 --recurse-submodules --shallow-submodules --branch "${TAG}" \
  https://github.com/heiher/hev-socks5-tunnel.git "${WORK_DIR}/hev-socks5-tunnel"

cd "${WORK_DIR}/hev-socks5-tunnel"

"${NDK_BUILD}" \
  NDK_PROJECT_PATH=. \
  APP_BUILD_SCRIPT=Android.mk \
  NDK_APPLICATION_MK=Application.mk \
  APP_ABI=arm64-v8a \
  APP_PLATFORM=android-26 \
  LOCAL_LDFLAGS+="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384" \
  -j"$(sysctl -n hw.ncpu 2>/dev/null || nproc 2>/dev/null || echo 4)"

BUILT_SO="$(find "${WORK_DIR}/hev-socks5-tunnel" -name 'libhev-socks5-tunnel.so' | head -n 1)"
if [[ -z "${BUILT_SO}" || ! -f "${BUILT_SO}" ]]; then
  echo "ERROR: libhev-socks5-tunnel.so was not produced."
  exit 1
fi

echo "==> Verifying 16 KB ELF alignment..."
python3 "${REPO_ROOT}/scripts/check_16kb_alignment.py" "${BUILT_SO}"

mkdir -p "${OUT_DIR}"
cp "${BUILT_SO}" "${OUT_DIR}/libhev-socks5-tunnel.so"
echo "==> SUCCESS! Installed ${OUT_DIR}/libhev-socks5-tunnel.so"
shasum -a 256 "${OUT_DIR}/libhev-socks5-tunnel.so"
