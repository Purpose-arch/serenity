# Serenity

A minimal Android VPN/proxy client powered by **`sing-box 1.14+` (`libbox`)** and designed with Liquid Glass motion, concentric geometry, and clean Material 3 surfaces. Distributed exclusively via **GitHub Releases** (`arm64-v8a`, Android 8.0+ / API 26+).

## Features

- **Focused 4-tab layout:** `home`, `servers`, `subs`, and `settings` — fast, calm, and clutter-free with full Russian and English localization.
- **Static & dynamic node groups:**
  - Create **static filter groups** over any subscription using country flags, word-boundary ISO codes (`\bRU\b`), RU/EN aliases, keywords, regex, protocols (`vless`, `vmess`, `trojan`, `shadowsocks`, `hysteria2`, `tuic`), and subscription filters — `exclude` always overrides `include`.
  - Create **dynamic `auto top` groups** (`5%`–`30%`) that continuously curate only the fastest, most stable nodes matching your filters on a configurable schedule (`morning & evening`, `once a day`, `every 3 days`, or `weekly`).
  - Strict anti-throttling validation (`DynamicTopValidator`) downloads a `512 KB` HTTPS sample through the active tunnel, enforcing a sustained speed floor (`≥ 1500 KB/s`) and rejecting nodes whose throughput drops below `45%` of the opening window.
- **Fast, reliable latency & stability probing:**
  - Two-stage probe bound directly to the validated physical (non-VPN) network, preferring IPv4 and deduplicating DNS and TLS endpoint probes.
  - Real TCP + TLS ClientHello with actual SNI (plus HTTP/1.1 origin verification rejecting `502–504` and Cloudflare `520–526` dead origins).
  - Skips false-negative TCP probes on UDP/QUIC protocols (`hysteria2`, `tuic`).
  - **3-sample jitter & loss shootout** among top tied contenders (`median + jitter penalty + packet-loss penalty`).
- **Universal subscription parser & migrator:** supports base64 (including URL-safe unpadded), raw URIs, `vmess://`, `vless://` (REALITY + XHTTP/WS/gRPC/HTTPUpgrade), `trojan://`, `hysteria2://` (`mport`, bandwidth, Salamander/Gecko obfs), `tuic://`, and `shadowsocks://` with stable `SHA-256` `nodeId` hashing and legacy `sing-box 1.8–1.11` → `1.14+` migration.
- **Modern `sing-box 1.14+` networking:**
  - Userspace `gvisor` TUN (`MTU 1400`, configurable `1280–1500`), `sniff` (`150ms`), `FakeIP` with `experimental.cache_file` (`store_fakeip` + `store_dns`), `HTTPS`/`SVCB` DNS pre-handling under FakeIP, IPv6 modes (`off`, `prefer_ipv4`, `auto`, `on`), optional `anti-quic` and `TLS fragment`.
  - Smart `urltest` pool ordering (excludes known-dead nodes, sorts fastest-first, keeps active connections alive on background retests with `interrupt_exist_connections: false`, and triggers live `urlTest` when switching to `auto`).
  - Local `.srs` rule sets (`russia-blocked-geoip`, `antizapret`, `russia-domains`) refreshed automatically in the background.
  - Validated-network-first `NetworkCallback` handling that resets sockets and rebinds stale endpoints immediately on Wi-Fi ↔ LTE transitions.
- **Transparency & privacy:**
  - `HWID` sending and provider routing are disabled by default and clearly badged per subscription.
  - No local SOCKS/HTTP/Clash API ports opened by default.
  - Quick Settings tile (`TileService`), foreground `:bg` service with crash-loop breaker, keep-alive watchdog, and reactive lifecycle logs.

## VPN Visibility Matrix (Non-Root)

| Vector | Status (Non-Root) | Details |
|---|---|---|
| Bypassed apps (banks, local services) | **Direct (bypassed)** | `VpnService.Builder.addDisallowedApplication()` + `package_name` rules in `route.rules` |
| Local proxy ports (`127.0.0.1` / `::1`) | **Closed** | No local SOCKS/HTTP/Clash API listeners opened |
| `NetworkCapabilities.TRANSPORT_VPN` | Visible to OS | Android system capability; requires root/LSPosed to hide |
| `tun0` interface / routing tables | Visible to OS | Kernel-level visibility |
| Installed package list | Visible to OS | Android system visibility |

## Build & Test

Requirements: JDK 17, Android SDK 35 (`arm64-v8a`), and `app/libs/libbox.aar` (gitignored).

```bash
# Run unit tests
./gradlew :app:testDebugUnitTest

# Build release APK (R8 enabled)
./gradlew :app:assembleRelease
```

A side-by-side `qa` build type (`com.serenity.vpn.qa`, R8 enabled, signed with the debug keystore) is also available:

```bash
./gradlew :app:assembleQa
```

## Release Workflow

Releases are automated via `ship.sh` (version bump, `< 800`-line Kotlin file check, unit tests, git commit, annotated tag, and push to GitHub Actions):

```bash
./ship.sh release "release: v0.1.0"
```

## License

MIT — see repository history for details.
