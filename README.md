# Serenity

Android VPN/proxy client powered by **`sing-box` (`libbox v1.14.11-lx.61`)** with optional **`hev-socks5-tunnel`** support and Liquid Glass Material 3 UI. Distributed via **GitHub Releases** (`arm64-v8a`, Android 8.0+ / API 26–36).

## Features

- **Focused 4-tab UI**: `home`, `servers`, `subs`, and `settings` with EN/RU localization, AGSL ambient mesh shader, morph dialogs, pull-to-ping, reduced-motion support, and a **Customize Interface** screen with toggleable UI enhancements.
- **Groups & routing**:
  - Static filter groups (country flags, ISO codes, RU/EN aliases, regex, protocols, subscription filters).
  - Dynamic `auto top` groups (`5%`–`30%`) with anti-throttling validation (`DynamicTopValidator`) and scheduled rebuilds.
  - Custom rules / Clash YAML engine, DAG detour chains, Wi-Fi/Cellular group presets, per-app routing modes, and local `.srs` rule sets updated in the background.
- **Fast probing & resilience**:
  - Two-stage probe bound to the physical network (TCP + TLS ClientHello with SNI, HTTP origin checks, UDP/QUIC handling, 3-sample jitter & loss shootout).
  - `AutoMTU`, Anti-DPI failover, active connections UDS view, OEM background kill detection banner, Smart Keep Top selector, and validated-network-first `NetworkCallback` handoff.
- **Protocols & import/export**:
  - URI/Base64, Xray/sing-box JSON, and Clash/Mihomo YAML parsing: `vless` (REALITY + XHTTP/WS/gRPC/HTTPUpgrade), `vmess`, `trojan`, `shadowsocks`, `hysteria2`, `tuic`, AnyTLS, ShadowTLS, AWG/Naive/Mieru, ECH, cert pinning, and XMUX.
  - ZXing QR share/scan, deep links with confirmation dialog, and AES-GCM encrypted backups with WebDAV sync.
- **Advanced & platform support**:
  - Optional `hev-socks5-tunnel` bridge, Root `tproxy` / Shizuku controller, Leanback TV / D-pad focus navigation, Quick Settings tile, home screen widgets, and `:bg` foreground service with crash-loop breaker.
- **Privacy**: `HWID` sending and provider routing are disabled by default; no local SOCKS/HTTP/Clash API ports opened by default.

## VPN Visibility Matrix (Non-Root)

| Vector | Status (Non-Root) | Details |
| --- | --- | --- |
| Bypassed apps | **Direct** | `VpnService.Builder.addDisallowedApplication()` + `package_name` rules |
| Local proxy ports (`127.0.0.1` / `::1`) | **Closed** | No local listeners opened by default |
| `NetworkCapabilities.TRANSPORT_VPN` | Visible to OS | System capability; requires root/LSPosed to hide |
| `tun0` interface / routing tables | Visible to OS | Kernel-level visibility |
| Installed package list | Visible to OS | Android system visibility |

## Build & Test

Requirements: **JDK 17**, **Android SDK 36** (`arm64-v8a`), Kotlin `2.2.0`, and `app/libs/libbox.aar` (gitignored; SHA-256 verified against `libbox.lock.json`).

```bash
# Unit tests (37 test files)
./gradlew :app:testDebugUnitTest

# Instrumentation tests (requires device or emulator)
./gradlew :app:connectedDebugAndroidTest

# Release APK (R8 enabled) & side-by-side QA build (com.serenity.vpn.qa)
./gradlew :app:assembleRelease
./gradlew :app:assembleQa
```

## Release Workflow

`ship.sh` enforces a clean git tree, `< 800`-line Kotlin modularity limit, secret/build-cache leak checks, unit tests, version bump with rollback trap, annotated tags, and push to GitHub Actions:

```bash
./ship.sh beta "short description"
./ship.sh release "release: v0.3.0"
```

## License

[MIT](LICENSE)
