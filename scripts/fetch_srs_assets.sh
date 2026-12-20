#!/usr/bin/env bash
set -euo pipefail

# Downloads official fallback .srs rule sets into app/src/main/assets/rules/
# so RULE mode works immediately offline on first launch.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="${SCRIPT_DIR}/../app/src/main/assets/rules"
mkdir -p "${OUT_DIR}"

fetch_one() {
    local name="$1"
    shift
    local tmp="${OUT_DIR}/${name}.tmp"
    for url in "$@"; do
        echo "Fetching ${name} from ${url}..."
        if curl -fsSL --retry 2 --connect-timeout 15 --max-time 240 "${url}" -o "${tmp}" && [ -s "${tmp}" ]; then
            mv -f "${tmp}" "${OUT_DIR}/${name}"
            echo "OK: ${OUT_DIR}/${name} ($(wc -c < "${OUT_DIR}/${name}" | tr -d ' ') bytes)"
            return 0
        fi
        rm -f "${tmp}"
        echo "WARN: failed from ${url}, trying next mirror..." >&2
    done
    echo "ERROR: failed to download ${name} from all mirrors" >&2
    return 1
}

fetch_one "antizapret.srs" \
    "https://github.com/savely-krasovsky/antizapret-sing-box/releases/latest/download/antizapret.srs"
fetch_one "russia-blocked-geoip.srs" \
    "https://cdn.jsdelivr.net/gh/runetfreedom/russia-v2ray-rules-dat@release/sing-box/rule-set-geoip/geoip-ru-blocked.srs" \
    "https://raw.githubusercontent.com/runetfreedom/russia-v2ray-rules-dat/release/sing-box/rule-set-geoip/geoip-ru-blocked.srs"
fetch_one "russia-domains.srs" \
    "https://cdn.jsdelivr.net/gh/runetfreedom/russia-v2ray-rules-dat@release/sing-box/rule-set-geosite/geosite-category-ru.srs" \
    "https://raw.githubusercontent.com/runetfreedom/russia-v2ray-rules-dat/release/sing-box/rule-set-geosite/geosite-category-ru.srs"

echo "Done. All fallback .srs files saved to ${OUT_DIR}."
