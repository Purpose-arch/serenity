#!/usr/bin/env bash
set -euo pipefail

# Downloads lightweight fallback .srs rule sets into app/src/main/assets/rules/.
# Heavy antizapret.srs (~6.6 MB) is omitted by default and downloaded at runtime
# by RuleSetUpdater; pass --include-antizapret to bundle it offline.

INCLUDE_ANTIZAPRET=false
if [[ "${1:-}" == "--include-antizapret" ]]; then
    INCLUDE_ANTIZAPRET=true
fi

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

if [[ "${INCLUDE_ANTIZAPRET}" == true ]]; then
    fetch_one "antizapret.srs" \
        "https://github.com/savely-krasovsky/antizapret-sing-box/releases/latest/download/antizapret.srs"
else
    echo "Skipping antizapret.srs (~6.6 MB); downloaded on demand by RuleSetUpdater. Pass --include-antizapret to bundle."
fi

fetch_one "russia-blocked-geoip.srs" \
    "https://cdn.jsdelivr.net/gh/runetfreedom/russia-v2ray-rules-dat@release/sing-box/rule-set-geoip/geoip-ru-blocked.srs" \
    "https://raw.githubusercontent.com/runetfreedom/russia-v2ray-rules-dat/release/sing-box/rule-set-geoip/geoip-ru-blocked.srs"
fetch_one "russia-domains.srs" \
    "https://cdn.jsdelivr.net/gh/runetfreedom/russia-v2ray-rules-dat@release/sing-box/rule-set-geosite/geosite-category-ru.srs" \
    "https://raw.githubusercontent.com/runetfreedom/russia-v2ray-rules-dat/release/sing-box/rule-set-geosite/geosite-category-ru.srs"

echo "Done. Fallback .srs files saved to ${OUT_DIR}."
