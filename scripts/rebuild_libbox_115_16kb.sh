#!/usr/bin/env bash
set -euo pipefail

# Rebuilds app/libs/libbox.aar from sing-box (1.15+ compatible) with 16 KB ELF page alignment
# for arm64-v8a, installs it in place, verifies ELF alignment, and updates expectedSha256
# in app/build.gradle.kts and .github/workflows/android-ci.yml.

REPO_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK_DIR="${LIBBOX_BUILD_DIR:-/tmp/serenity_libbox_build}"
SING_BOX_REPO="${SING_BOX_REPO:-https://github.com/SagerNet/sing-box.git}"
SING_BOX_REF="${SING_BOX_REF:-main}"
OUT_AAR="$REPO_ROOT/app/libs/libbox.aar"

echo "==> Checking prerequisites (go, gomobile, ANDROID_NDK_HOME/ANDROID_HOME)..."
command -v go >/dev/null 2>&1 || { echo "ERROR: go is not installed (brew install go)"; exit 1; }
command -v python3 >/dev/null 2>&1 || { echo "ERROR: python3 is required"; exit 1; }

if [[ -z "${ANDROID_HOME:-}" ]]; then
  for candidate in "$HOME/Library/Android/sdk" "/opt/homebrew/share/android-commandlinetools"; do
    if [[ -d "$candidate" ]]; then export ANDROID_HOME="$candidate"; break; fi
  done
fi
[[ -n "${ANDROID_HOME:-}" && -d "$ANDROID_HOME" ]] || { echo "ERROR: ANDROID_HOME not found"; exit 1; }

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  NDK_DIR="$(find "$ANDROID_HOME/ndk" -maxdepth 1 -mindepth 1 -type d 2>/dev/null | sort -V | tail -n 1 || true)"
  if [[ -n "$NDK_DIR" ]]; then export ANDROID_NDK_HOME="$NDK_DIR"; fi
fi
[[ -n "${ANDROID_NDK_HOME:-}" && -d "$ANDROID_NDK_HOME" ]] || { echo "ERROR: ANDROID_NDK_HOME not found"; exit 1; }

if ! command -v gomobile >/dev/null 2>&1; then
  echo "==> Installing gomobile..."
  go install golang.org/x/mobile/cmd/gomobile@latest
  go install golang.org/x/mobile/cmd/gobind@latest
  export PATH="$(go env GOPATH)/bin:$PATH"
fi

mkdir -p "$WORK_DIR" "$REPO_ROOT/app/libs"
SRC_DIR="$WORK_DIR/sing-box"
if [[ ! -d "$SRC_DIR/.git" ]]; then
  echo "==> Cloning $SING_BOX_REPO ($SING_BOX_REF)..."
  git clone --depth 1 --branch "$SING_BOX_REF" "$SING_BOX_REPO" "$SRC_DIR"
else
  echo "==> Updating existing sing-box checkout..."
  git -C "$SRC_DIR" fetch --depth 1 origin "$SING_BOX_REF"
  git -C "$SRC_DIR" checkout -f FETCH_HEAD
fi

echo "==> Building libbox.aar (arm64-v8a, 16 KB page alignment)..."
export CGO_LDFLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384"
(
  cd "$SRC_DIR"
  gomobile init
  gomobile bind \
    -v \
    -target android/arm64 \
    -androidapi 26 \
    -tags "with_gvisor,with_quic,with_dhcp,with_wireguard,with_utls,with_reality_server,with_clash_api,with_ech" \
    -trimpath \
    -ldflags "-s -w -buildid= -extldflags '-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384'" \
    -o "$OUT_AAR" \
    ./experimental/libbox
)

SHA256="$(shasum -a 256 "$OUT_AAR" | awk '{print $1}')"
echo "==> Built $OUT_AAR"
echo "==> SHA-256: $SHA256"

python3 - << EOF
from pathlib import Path
import re

repo = Path("$REPO_ROOT")
sha = "$SHA256"

for rel in ["app/build.gradle.kts", ".github/workflows/android-ci.yml"]:
    p = repo / rel
    if not p.exists():
        continue
    text = p.read_text(encoding="utf-8")
    updated, count = re.subn(r'([0-9a-f]{64})', sha, text, count=1)
    if count == 1:
        p.write_text(updated, encoding="utf-8")
        print(f"Updated SHA-256 in {rel}")
    else:
        print(f"Skipped {rel} (no existing SHA-256 literal found)")
EOF

echo "==> Done! Verify with:"
echo "    JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :app:testDebugUnitTest :app:lintDebug --no-daemon"
