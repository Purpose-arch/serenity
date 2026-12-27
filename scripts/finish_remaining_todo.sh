#!/usr/bin/env bash
set -euo pipefail

# Turnkey runner for Serenity VPN TODO items that require network, Android SDK, NDK, or GitHub Actions:
#   - P2-01: trigger GitHub Actions sync-libbox-lx.yml (or run local build_libbox_16kb.sh)
#   - P1-02: build hev-socks5-tunnel (arm64-v8a, 16 KB aligned)
#   - P5-05: install Android SDK 36, bump compileSdk/targetSdk to 36, and verify build
#   - Verify: run :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
#
# Usage:
#   ./scripts/finish_remaining_todo.sh --all
#   ./scripts/finish_remaining_todo.sh --libbox-stable      # triggers v1.14.10-lx.60 sync via gh
#   ./scripts/finish_remaining_todo.sh --libbox-prerelease  # triggers latest 1.15.x RC sync via gh
#   ./scripts/finish_remaining_todo.sh --local-libbox TAG   # rebuild libbox.aar locally with NDK+Go
#   ./scripts/finish_remaining_todo.sh --build-hev          # build hev-socks5-tunnel locally (16 KB)
#   ./scripts/finish_remaining_todo.sh --bump-sdk36         # install android-36 & bump build.gradle.kts
#   ./scripts/finish_remaining_todo.sh --verify             # run gradle unit tests, lint & release build

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
cd "${REPO_ROOT}"

DO_LIBBOX_STABLE=false
FORCE_LIBBOX_REBUILD=false
DO_LIBBOX_PRE=false
LOCAL_LIBBOX_TAG=""
DO_HEV=false
DO_SDK36=false
DO_VERIFY=false

if [[ $# -eq 0 ]]; then
  echo "No flags provided. Running --all (libbox stable via gh, hev-socks5-tunnel, sdk 36, verify)."
  DO_LIBBOX_STABLE=true
  DO_HEV=true
  DO_SDK36=true
  DO_VERIFY=true
else
  while [[ $# -gt 0 ]]; do
    case "$1" in
      --all)
        DO_LIBBOX_STABLE=true
        DO_HEV=true
        DO_SDK36=true
        DO_VERIFY=true
        shift
        ;;
      --libbox-stable)
        DO_LIBBOX_STABLE=true
        shift
        ;;
      --libbox-rebuild)
        DO_LIBBOX_STABLE=true
        FORCE_LIBBOX_REBUILD=true
        shift
        ;;
      --libbox-prerelease)
        DO_LIBBOX_PRE=true
        shift
        ;;
      --local-libbox)
        LOCAL_LIBBOX_TAG="${2:-v1.14.10-lx.60}"
        shift 2
        ;;
      --build-hev)
        DO_HEV=true
        shift
        ;;
      --bump-sdk36)
        DO_SDK36=true
        shift
        ;;
      --verify)
        DO_VERIFY=true
        shift
        ;;
      -h|--help)
        sed -n '3,16p' "$0"
        exit 0
        ;;
      *)
        echo "Unknown flag: $1"
        exit 1
        ;;
    esac
  done
fi

echo "==> Serenity VPN repo: ${REPO_ROOT}"

if [[ "${DO_LIBBOX_STABLE}" == true ]]; then
  echo ""
  if [[ "${FORCE_LIBBOX_REBUILD}" == true ]]; then
    echo "==> [P2-01] Triggering sync-libbox-lx.yml (force_rebuild=true)"
    if command -v gh >/dev/null; then
      gh workflow run sync-libbox-lx.yml --ref main -f force_rebuild=true
      echo "    Triggered! Watch status with: gh run list --workflow=sync-libbox-lx.yml --limit 3"
    else
      echo "    SKIP: gh CLI not found. Trigger manually in GitHub Actions -> Sync Slim libbox.aar -> force_rebuild=true."
    fi
  else
    echo "==> [P2-01] Triggering sync-libbox-lx.yml (latest stable)"
    if command -v gh >/dev/null; then
      gh workflow run sync-libbox-lx.yml --ref main
      echo "    Triggered! Watch status with: gh run list --workflow=sync-libbox-lx.yml --limit 3"
    else
      echo "    SKIP: gh CLI not found. Trigger manually in GitHub Actions -> Sync Slim libbox.aar -> Run workflow."
    fi
  fi
fi

if [[ "${DO_LIBBOX_PRE}" == true ]]; then
  echo ""
  echo "==> [P2-01] Triggering sync-libbox-lx.yml (include_prerelease=true for sing-box 1.15+)"
  if command -v gh >/dev/null; then
    gh workflow run sync-libbox-lx.yml --ref main -f include_prerelease=true
    echo "    Triggered! Watch status with: gh run list --workflow=sync-libbox-lx.yml --limit 3"
  else
    echo "    SKIP: gh CLI not found. In GitHub Actions -> Sync Slim libbox.aar -> check include_prerelease -> Run workflow."
  fi
fi

if [[ -n "${LOCAL_LIBBOX_TAG}" ]]; then
  echo ""
  echo "==> [P2-01] Building libbox.aar locally for tag ${LOCAL_LIBBOX_TAG}"
  chmod +x "${SCRIPT_DIR}/build_libbox_16kb.sh"
  "${SCRIPT_DIR}/build_libbox_16kb.sh" "${LOCAL_LIBBOX_TAG}"
fi

if [[ "${DO_HEV}" == true ]]; then
  echo ""
  echo "==> [P1-02] Building hev-socks5-tunnel (arm64-v8a, 16 KB aligned)"
  chmod +x "${SCRIPT_DIR}/build_hev_socks5_tunnel_16kb.sh"
  "${SCRIPT_DIR}/build_hev_socks5_tunnel_16kb.sh"
fi

if [[ "${DO_SDK36}" == true ]]; then
  echo ""
  echo "==> [P5-05] Installing Android SDK 36 (if missing) & bumping compileSdk/targetSdk"
  SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
  SDKMANAGER=""
  for candidate in \
    "${SDK_ROOT}/cmdline-tools/latest/bin/sdkmanager" \
    "/opt/homebrew/share/android-commandlinetools/cmdline-tools/latest/bin/sdkmanager" \
    "$(command -v sdkmanager 2>/dev/null || true)"; do
    if [[ -n "${candidate}" && -x "${candidate}" ]]; then
      SDKMANAGER="${candidate}"
      break
    fi
  done

  if [[ -n "${SDKMANAGER}" ]]; then
    set +o pipefail
    yes | "${SDKMANAGER}" "platforms;android-36" "build-tools;36.0.0" >/dev/null
    SDK_RC=$?
    set -o pipefail
    if [[ "${SDK_RC}" -ne 0 ]]; then
      echo "    ERROR: sdkmanager exited with ${SDK_RC}"
      exit "${SDK_RC}"
    fi
    python3 - << 'PY'
from pathlib import Path
p = Path("app/build.gradle.kts")
text = p.read_text(encoding="utf-8")
updated = text.replace("compileSdk = 35", "compileSdk = 36").replace("targetSdk = 35", "targetSdk = 36")
if updated != text:
    p.write_text(updated, encoding="utf-8")
    print("    Updated app/build.gradle.kts: compileSdk=36, targetSdk=36")
else:
    print("    app/build.gradle.kts already at SDK 36+ (no change).")
PY
  else
    echo "    SKIP: sdkmanager not found. Install Android Studio / cmdline-tools and re-run with --bump-sdk36."
  fi
fi

if [[ "${DO_VERIFY}" == true ]]; then
  echo ""
  echo "==> [Verify] Running Gradle unit tests, lintDebug & assembleRelease"
  ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --no-daemon
  APK="$(find app/build/outputs/apk/release -maxdepth 1 -name '*.apk' | head -n 1 || true)"
  if [[ -n "${APK}" && -f "${APK}" ]]; then
    echo "==> Checking 16 KB ELF alignment on release APK: ${APK}"
    python3 "${SCRIPT_DIR}/check_16kb_alignment.py" "${APK}"
  fi
fi

echo ""
echo "==> Done! Remember to check remaining device-only tests in TODO (P2-02 plugins, P5-03 QR scanner, P5-04 D-pad)."
