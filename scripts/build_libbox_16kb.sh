#!/usr/bin/env bash
set -euo pipefail

# Rebuilds slim arm64-v8a libbox.aar from Leadaxe/sing-box-lx with 16 KB ELF page alignment
# required by Android 15/16+ (Google hard deadline: Feb 1, 2027).
#
# Usage:
#   ./scripts/build_libbox_16kb.sh [SING_BOX_LX_TAG] [BUILD_TAGS]
#
# Example:
#   ./scripts/build_libbox_16kb.sh v1.14.9-lx.56
#   ./scripts/build_libbox_16kb.sh v1.15.0-lx.1-rc.9   # requires Go >= 1.26.11

TAG="${1:-v1.14.9-lx.56}"
TAGS="${2:-with_gvisor,with_quic,with_dhcp,with_wireguard,with_utls,with_reality_server,with_acme,with_clash_api,with_tailscale,with_ccm,with_ocm,with_naive_outbound,with_purego,badlinkname,tfogo_checklinkname0}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
WORK_DIR="${WORK_DIR:-$(mktemp -d -t sing-box-lx-16kb.XXXXXX)}"
OUT_AAR="${REPO_ROOT}/app/libs/libbox.aar"

echo "==> Checking prerequisites (go, android NDK r28+, python3)"
command -v go >/dev/null || { echo "ERROR: go not found"; exit 1; }
command -v python3 >/dev/null || { echo "ERROR: python3 not found"; exit 1; }

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  if [[ -n "${ANDROID_HOME:-}" && -d "${ANDROID_HOME}/ndk" ]]; then
    ANDROID_NDK_HOME="$(find "${ANDROID_HOME}/ndk" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -n 1)"
  elif [[ -d "${HOME}/Library/Android/sdk/ndk" ]]; then
    ANDROID_NDK_HOME="$(find "${HOME}/Library/Android/sdk/ndk" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -n 1)"
  fi
fi

if [[ -z "${ANDROID_NDK_HOME:-}" || ! -d "${ANDROID_NDK_HOME}" ]]; then
  echo "ERROR: ANDROID_NDK_HOME is not set and no NDK found. Install NDK r28+ via Android Studio SDK Manager."
  exit 1
fi

echo "==> Using go: $(go version)"
echo "==> Using NDK: ${ANDROID_NDK_HOME}"
echo "==> Target tag: ${TAG}"
echo "==> Working dir: ${WORK_DIR}"

export ANDROID_NDK_HOME
export CGO_ENABLED=1
export CGO_LDFLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384"

git clone --depth 1 --branch "${TAG}" https://github.com/Leadaxe/sing-box-lx.git "${WORK_DIR}/sing-box-lx"
cd "${WORK_DIR}/sing-box-lx"

go run ./cmd/internal/build_libbox -target android -platform android/arm64 -tags "${TAGS}"

BUILT_AAR="$(find . -maxdepth 3 -name 'libbox.aar' | head -n 1)"
if [[ -z "${BUILT_AAR}" || ! -f "${BUILT_AAR}" ]]; then
  echo "ERROR: libbox.aar was not produced. Check upstream build_libbox flags."
  exit 1
fi

echo "==> Verifying 16 KB ELF alignment..."
python3 "${REPO_ROOT}/scripts/check_16kb_alignment.py" "${BUILT_AAR}"

cp "${BUILT_AAR}" "${OUT_AAR}"
NEW_SHA="$(shasum -a 256 "${OUT_AAR}" | awk '{print $1}')"

echo ""
echo "==> SUCCESS! Updated ${OUT_AAR}"
echo "==> New SHA-256: ${NEW_SHA}"
echo "==> Next steps:"
echo "    1. Update expectedSha256 in app/build.gradle.kts"
echo "    2. Upload libbox.aar to GitHub Release and update SHA-256 in .github/workflows/android-ci.yml"
echo "    3. Remove 'continue-on-error: true' from the 16 KB check step in android-ci.yml"
echo "    4. Run: ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --no-daemon"
