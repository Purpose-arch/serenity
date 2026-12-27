#!/usr/bin/env bash
set -euo pipefail

# Locally builds two slim arm64-v8a libbox.aar variants from Leadaxe/sing-box-lx:
#   A) without with_naive_outbound
#   B) with    with_naive_outbound
# (both with the same unused heavy tags stripped: with_tailscale, with_openvpn,
#  with_openconnect, with_trusttunnel, with_lx_impair; and with_clash_api kept)
# Then prints the exact size delta for .aar, raw libbox.so, and compressed libbox.so.
#
# Does NOT modify app/libs/libbox.aar or libbox.lock.json.
#
# Usage:
#   ./scripts/benchmark_libbox_naive.sh [SING_BOX_LX_TAG]

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
DEFAULT_TAG="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1], encoding="utf-8"))["tag"])' "${REPO_ROOT}/libbox.lock.json" 2>/dev/null || echo "v1.14.11-lx.61")"
TAG="${1:-$DEFAULT_TAG}"

WORK_DIR="${WORK_DIR:-$(mktemp -d -t libbox-naive-bench.XXXXXX)}"
SRC_DIR="${WORK_DIR}/sing-box-lx"
OUT_DIR="${WORK_DIR}/out"
mkdir -p "${OUT_DIR}"

echo "==> Checking prerequisites (git, go, python3, Android NDK r27+)"
command -v git >/dev/null || { echo "ERROR: git not found"; exit 1; }
command -v go >/dev/null || { echo "ERROR: go not found"; exit 1; }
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

export ANDROID_NDK_HOME
export ANDROID_NDK_ROOT="${ANDROID_NDK_HOME}"
export CGO_ENABLED=1
export CGO_LDFLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384"
export PATH="$(go env GOPATH)/bin:${PATH}"

echo "==> Go: $(go version)"
echo "==> NDK: ${ANDROID_NDK_HOME}"
echo "==> Tag: ${TAG}"
echo "==> Work dir: ${WORK_DIR}"

echo ""
echo "==> [1/4] Cloning Leadaxe/sing-box-lx (${TAG})..."
git clone --depth 1 --branch "${TAG}" \
  https://github.com/Leadaxe/sing-box-lx.git "${SRC_DIR}"

cd "${SRC_DIR}"
git submodule update --init --depth 1 submodules/gvisor submodules/sing-quic submodules/sing-tun submodules/utls submodules/wireguard-go
if [[ ! -f "submodules/utls/go.mod" ]]; then
  git submodule update --init --recursive --depth 1 submodules/
fi

if ! command -v gomobile >/dev/null 2>&1 || ! gomobile bind -h 2>&1 | grep -q -- '-libname'; then
  echo "==> Installing SagerNet gomobile fork (with -libname) via make lib_install"
  make lib_install
fi

MAIN_GO="cmd/internal/build_libbox/main.go"
if [[ ! -f "${MAIN_GO}" ]]; then
  echo "ERROR: ${MAIN_GO} not found in ${SRC_DIR}"
  exit 1
fi
cp "${MAIN_GO}" "${WORK_DIR}/main.go.orig"

patch_main_go() {
  local mode="$1" # "with_naive" or "without_naive"
  cp "${WORK_DIR}/main.go.orig" "${MAIN_GO}"
  python3 - "$MAIN_GO" "$mode" << 'PY'
import pathlib, re, sys

main_go = pathlib.Path(sys.argv[1])
mode = sys.argv[2]
src = main_go.read_text(encoding="utf-8")

# Inject with_clash_api to match Serenity's CI build
patched, count = re.subn(
    r'(sharedTags\s*=\s*append\(\s*sharedTags\s*,\s*)"with_gvisor"',
    r'\1"with_clash_api", "with_gvisor"',
    src,
    count=1,
)
if count == 0:
    patched, count = re.subn(
        r'(strings\.Join\(\s*config\.Tags\s*,\s*","\s*\))',
        r'strings.Join(append(config.Tags, "with_clash_api"), ",")',
        src,
        count=1,
    )
if count == 0:
    sys.exit("ERROR: Could not inject with_clash_api into main.go")

strip = [
    "with_tailscale",
    "with_openvpn",
    "with_openconnect",
    "with_trusttunnel",
    "with_lx_impair",
]
if mode == "without_naive":
    strip.append("with_naive_outbound")

for tag in strip:
    patched = re.sub(rf'"{re.escape(tag)}"\s*,\s*', "", patched)
    patched = re.sub(rf',\s*"{re.escape(tag)}"', "", patched)

omit_entries = ", ".join(f'"{t}": true' for t in strip)
filter_snippet = (
    'func(tags []string) []string { '
    f'omit := map[string]bool{{{omit_entries}}}; '
    'out := make([]string, 0, len(tags)); '
    'for _, t := range tags { if !omit[t] { out = append(out, t) } }; '
    'return out '
    '}'
)
patched, _ = re.subn(
    r'strings\.Join\(\s*(sharedTags|config\.Tags)\s*,\s*","\s*\)',
    rf'strings.Join({filter_snippet}(\1), ",")',
    patched,
)
main_go.write_text(patched, encoding="utf-8")
print(f"    Patched {main_go} for mode={mode} (stripped: {', '.join(strip)})")
PY
}

build_variant() {
  local mode="$1"
  local dest="${OUT_DIR}/libbox-${mode}.aar"
  echo ""
  echo "==> Building variant: ${mode}"
  rm -f libbox.aar
  find . -maxdepth 3 -name 'libbox*.aar' -delete 2>/dev/null || true
  patch_main_go "${mode}"
  go run ./cmd/internal/build_libbox -target android -platform android/arm64
  local built
  built="$(find . -maxdepth 4 -name 'libbox.aar' ! -name '*legacy*' | head -n 1)"
  if [[ -z "${built}" || ! -f "${built}" ]]; then
    built="$(find . -maxdepth 4 -name 'libbox*.aar' ! -name '*legacy*' | head -n 1)"
  fi
  if [[ -z "${built}" || ! -f "${built}" ]]; then
    echo "ERROR: libbox.aar was not produced for ${mode}"
    exit 1
  fi
  cp "${built}" "${dest}"
  echo "    Saved: ${dest}"
}

echo ""
echo "==> [2/4] Building WITHOUT with_naive_outbound..."
build_variant "without_naive"

echo ""
echo "==> [3/4] Building WITH with_naive_outbound..."
build_variant "with_naive"

echo ""
echo "==> [4/4] Comparing sizes & checking 16 KB alignment..."
python3 - "${OUT_DIR}/libbox-without_naive.aar" "${OUT_DIR}/libbox-with_naive.aar" << 'PY'
import sys, zipfile
from pathlib import Path

a_path = Path(sys.argv[1])
b_path = Path(sys.argv[2])

def inspect(path: Path):
    aar_bytes = path.stat().st_size
    with zipfile.ZipFile(path) as z:
        info = z.getinfo("jni/arm64-v8a/libbox.so")
        data = z.read(info.filename)
    return {
        "aar_bytes": aar_bytes,
        "so_raw": info.file_size,
        "so_zip": info.compress_size,
        "cronet_hits": data.count(b"cronet"),
        "naive_hits": data.count(b"naive"),
    }

a = inspect(a_path)
b = inspect(b_path)
mb = 1024 * 1024

print("\n================ NAIVEPROXY SIZE BENCHMARK ================")
print(f"{'Metric':<28} {'without naive':>14} {'with naive':>14} {'delta':>14}")
print("-" * 74)
for label, key in [
    ("libbox.aar (disk)", "aar_bytes"),
    ("libbox.so (raw/uncompressed)", "so_raw"),
    ("libbox.so (zip/APK deflate)", "so_zip"),
]:
    va, vb = a[key] / mb, b[key] / mb
    diff = vb - va
    pct = (diff / va * 100.0) if va else 0.0
    print(f"{label:<28} {va:>11.2f} MB {vb:>11.2f} MB {diff:>+8.2f} MB ({pct:+.1f}%)")
print("-" * 74)
print(f"{'cronet symbol hits':<28} {a['cronet_hits']:>14d} {b['cronet_hits']:>14d} {b['cronet_hits'] - a['cronet_hits']:>+14d}")
print(f"{'naive symbol hits':<28} {a['naive_hits']:>14d} {b['naive_hits']:>14d} {b['naive_hits'] - a['naive_hits']:>+14d}")
print("===========================================================")
print(f"\nConclusion: embedded naiveproxy adds {(b['so_zip']-a['so_zip'])/mb:+.2f} MB to release APK "
      f"({(b['so_raw']-a['so_raw'])/mb:+.2f} MB raw libbox.so).")
PY

echo ""
echo "==> Verifying 16 KB ELF alignment on both builds:"
python3 "${REPO_ROOT}/scripts/check_16kb_alignment.py" "${OUT_DIR}/libbox-without_naive.aar"
python3 "${REPO_ROOT}/scripts/check_16kb_alignment.py" "${OUT_DIR}/libbox-with_naive.aar"

echo ""
echo "==> Done! Artifacts kept in: ${OUT_DIR}"
echo "    (Remove when finished: rm -rf '${WORK_DIR}')"
