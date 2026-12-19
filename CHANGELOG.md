# Changelog

All notable changes to **Serenity** are documented in this file.

## [0.1.0] - 2026-12-19

First public release of Serenity, built on `sing-box 1.14+` (`libbox`) for Android (`arm64-v8a`, API 26+).

### Added
- **Dynamic `auto top` node groups (`DYNAMIC_TOP`)** in the group editor with configurable share (`5%`, `10%`, `15%`, `20%`, `30%`) and automatic rebuild schedule (`morning & evening`, `once a day`, `every 3 days`, `weekly`).
- **Strict real-speed & anti-throttling validation (`DynamicTopValidator`)**: probes `512 KB` over HTTPS through the active tunnel, requiring `≥ 1500 KB/s` sustained throughput and rejecting nodes that drop below `45%` of their opening window.
- **3-sample jitter & packet-loss shootout** in `NodeLatencyTester` for top tied contenders (including all nodes within `35 ms` of the fastest node, capped at `16`), scoring nodes by `median + jitter penalty + loss penalty`.
- **Side-by-side `qa` build type** (`com.serenity.vpn.qa`) with R8 minification and debug signing for safe on-device QA alongside the release app.
- **Comprehensive unit test coverage** for strict dynamic top selection, anti-throttle filtering, rebuild scheduling, and `sing-box 1.14+` config generation.
- **Custom icons, adaptive & monochrome launcher assets**, five Liquid Glass theme presets (`iOS Classic`, `iOS 26 Glass`, `Graphite`, `Material You`, `OLED Black`), and full EN/RU localization.
- **Subscription management polish:** inline editing, parallel `refresh all`, custom variable/regex server name cleanup rules, reactive lifecycle logs, and automatic hiding of the battery optimization card once granted.

### Changed
- **Latency probing (`NodeLatencyTester`)** now deduplicates both DNS lookups and Phase 1 TLS endpoint probes, skips false-negative TCP checks on UDP/QUIC protocols (`hysteria2`, `tuic`), and rejects Cloudflare origin errors (`520–526`) alongside `502–504`.
- **`urltest` pool ordering (`SingBoxConfigGenerator`)** excludes known-dead nodes when healthy/unprobed nodes exist, orders outbounds fastest-first, and sets `interrupt_exist_connections: false` so background retests do not interrupt active traffic.
- **`AUTO` mode switching** triggers an immediate in-tunnel `libbox` `urlTest` right after switching the `proxy` selector.
- **Code modularization:** extracted `SerenityVpnLauncher`, `DynamicGroupRefresher`, and `DynamicGroupSection` to keep every Kotlin file strictly under `800` lines.

### Fixed
- **Wi-Fi ↔ LTE handoff stall (`dial wlan0 ... i/o timeout`):** `AndroidNetworkHelper.findUnderlyingNetwork()` now prefers `NET_CAPABILITY_VALIDATED` networks, and `LibboxVpnCoreBridge` resolves the best validated interface on `onAvailable`/`onCapabilitiesChanged` and immediately resets sockets/rebinds stale endpoints on interface switches.
- **DNS `IN HTTPS` / `SVCB` timeouts under FakeIP:** returns `predefined NOERROR` for `HTTPS`/`SVCB` queries when FakeIP is enabled.
- **Servers list scroll-to-top bug:** re-anchors `LazyColumn` to index `0` after latency checks finish and apply the new sort order.
- **Stale dynamic group node IDs:** prunes deleted subscription nodes from `DYNAMIC_TOP` groups inside `deleteSubscription()`.
- **Cancellation safety:** rethrows `CancellationException` cleanly in `DynamicTopValidator.probeActiveTunnelSpeed()`.

### Earlier Beta Highlights (`v0.1.0-beta.17` – `v0.1.0-beta.37`)
- R8 keep rules, 252 country flags, button-to-card morph dialogs, odometer latency animations, and Liquid Glass bottom dock physics.
- `sing-box 1.14+` config hardening (`store_dns`, `store_fakeip`, REALITY `firefox` uTLS default and TLS fragmentation, Hysteria2 `mport` and bandwidth options, IPv6 modes, local `.srs` rule sets).
- Store mutex, reduced `fsync` churn, safe `nodeId`-to-outbound-tag collision handling, HWID redirect protection, and keep-alive watchdog fixes.
