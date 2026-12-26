# Changelog

All notable changes to **Serenity** are documented in this file.

## [0.3.0] - 2026-12-26

> **Note:** `compileSdk`/`targetSdk` raised to **36**, Kotlin bumped to **2.2.0**, and `libbox` updated to **`v1.14.11-lx.61`** (slim `arm64-v8a`, 16 KB aligned).

### Added
- Additional protocol and TLS parsing: AnyTLS, ShadowTLS, AWG/Naive/Mieru, ECH, certificate pinning (`base64`), and XMUX
- Custom rules engine, Clash YAML rules, DAG detour chains, Wi-Fi/Cellular group presets, and per-app routing modes
- `AutoMTU`, Anti-DPI failover, active connections UDS view, and pipeline diagnostics
- Encrypted AES-GCM backups with WebDAV sync, deep links, shortcuts/automation, and Leanback TV / D-pad focus support
- `hev-socks5-tunnel` JNI bridge/toggle, plugin core catalog, and ZXing QR share/scan
- Root `tproxy` / Shizuku controller
- AGSL ambient mesh shader behind status bar, pull-to-ping, swipe-dismiss physics, expanding ping `%` capsule, unified morph dialog animations, and Customize Interface screen (13 toggleable UI improvements)
- Smart Keep Top selector and OEM background VPN kill detection banner
- Basic `androidTest` instrumentation suite (`SerenityInstrumentationTest`)

### Changed
- Upgraded `sing-box-lx` / `libbox` to `v1.14.11-lx.61` with auto-gating from `libbox.lock.json`
- Switched CI/local builds to Kotlin `2.2.0`, SDK `36`, NDK `28.0.13004108` for `sing-ffi`, and Google Maven Central mirror
- Unified Liquid Glass styling, reduced-motion handling, locale propagation into dialogs, and full EN/RU string coverage
- Replaced locale-sensitive `.lowercase()` / `.uppercase()` calls with `Locale.ROOT` across 48 source files (359 occurrences)
- Tightened `.gitignore` and `ship.sh` checks to block leaked secrets, `.cxx/` caches, `dist/`, and APKs

### Removed
- Removed internal `serene_vpn_master_plan.md` from git tracking (kept locally)

### Fixed
- `libbox` stop deadlock, background network reset, latency cache sync, UDP RTT handling, and dynamic group pruning
- Chunked Clash API parsing, `su`/Shizuku timeouts, and WebDAV/fetch cancellation handling
- `StateFlow.value` in composition lint error, deep-link confirmation dialog, and fatal `Error` propagation in `SafeCoroutines`, `SereneVpnService`, `LibboxVpnCoreBridge`, and `SerenityStore`
- Duplicate latency label in the home screen active node pill
- QR share button launching from wrapped dialog context and `backup saved` status never auto-dismissing
- SSRF/TLS hardening, `16 KB` ELF alignment checks, and CI release API auth headers

## [0.2.0] - 2026-12-20

Major release spanning `107` changed source/config/test files (`+7779 / -3406`) plus `252` flag asset conversions since `v0.1.0`.

### Added
- **Structured subscription parsing (`StructuredConfigParser`)**: added support for Xray / sing-box JSON (`outbounds`) and Clash / Mihomo YAML (`proxies:`) payloads alongside URI/Base64 lists.
- **Bundled `.srs` rule sets & scheduled updates**: added fallback `antizapret.srs`, `russia-blocked-geoip.srs`, and `russia-domains.srs` under `app/src/main/assets/rules/` (with `scripts/fetch_srs_assets.sh`), `RuleSetAssetsInstaller`, and `RuleSetUpdateJobService`.
- **Home screen widgets (`SerenityWidgets`)**: added small and wide `RemoteViews` widgets (`widget_serenity_small`, `widget_serenity_wide`).
- **Redesigned UI & controls**: added `SereneMacOsVpnToggle` on `HomeScreen`, `ServersFilterControls` (instant search & sorting), `ServersComponents`, empty-state cards, `SereneGlassTokens`, `TunnelHealthChecker`, and split Settings pages (`SettingsAppearancePage`, `SettingsConnectionPage`, `SettingsSections`).
- **Store backups & node ownership**: added snapshot export/import in `SerenityStore`, shared multi-subscription node ownership (`NodeOwnershipHelper`), `VpnPermissionActivity`, and `VpnConfigHelper`.
- **Baseline Profile & licensing**: added `app/src/main/baseline-prof.txt` and MIT `LICENSE`.
- **Unit test expansion**: added 11 new test files (`StructuredConfigParserTest`, `CountryDictionaryTest`, `NodeDisplayFormatterTest`, `DynamicTopValidatorTest`, `RuleSetUpdaterTest`, `SerenityStoreBackupTest`, `SubscriptionFetcherSsrfTest`, `SereneDockPhysicsTest`, `NodeOwnershipHelperTest`, `CrashLoopBreakerEdgeCaseTest`, `VpnConfigHelperTest`).

### Changed
- **Slim `arm64-v8a` `libbox.aar` (`21 MB`)**: switched CI to `libbox-v1.14.9-lx.56-slim` with updated SHA-256 verification, ignored `.aar.bak`, and set `useLegacyPackaging = true` in `app/build.gradle.kts`.
- **Assets & packaging**: converted all `252` country flags from PNG to lossless WebP (`CountryFlagIcon` updated), disabled language splitting in app bundles (`enableSplit = false`), simplified `proguard-rules.pro` to annotation-driven `@kotlinx.serialization.Serializable` rules, and added a warning when `KEYSTORE_PATH` is unset.
- **CI & release automation (`android-ci.yml`, `ship.sh`)**: added Android Lint (`lintDebug`) and Compose stability reports (`-PcomposeReports=true`), scoped old pre-release deletion to `beta` tags, and updated `ship.sh` with clean-tree check, rollback trap, explicit `git add`, and `CHANGELOG.md` staging.
- **VPN service & bridge (`SereneVpnService`, `LibboxVpnCoreBridge`, `LibboxAdapters`)**: extracted `LibboxAdapters`, merged duplicate config JSON parsing (`hasProxyOutbounds` + `extractTunMtu`) into a single `inspectConfig()` pass, debounced `onNetworkChanged()` (`600 ms` cooldown), and added `destroy()` to shut down `controlExecutor` and `logExecutor` cleanly.
- **Battery & UI performance**: throttled disk persistence of `libbox` outbound delay updates (`30 s` cooldown, missing latencies save immediately), replaced sorting/string-concatenation `nodeIdSignature` in `ServersScreen` with an O(n) hash, lifted `nowSec` out of the `items(subscriptions)` loop in `SubscriptionsScreen`, and snapped `stableCountryCode` immediately on `HomeScreen` when disconnected.
- **Architecture & icons**: migrated `SereneTactileCapsule` to `Modifier.Node`, introduced `@Immutable` `UiActions` containers, extracted `SubscriptionController`, `SubgroupFilterSections`, and `SafeCoroutines`, and updated the `SereneIcons` icon set.

### Fixed
- **Concurrency & lifecycle races**: switched `lastNetworkHandle` in `SereneVpnService` to `AtomicLong` (`getAndSet` / `compareAndSet`), guarded `stopSelfResult(startId)` with `startGeneration` in `ACTION_STOP` / `CONFIG_EMPTY` / `CONFIG_INVALID`, fixed bypass-packages fallback to read `bypass_packages.txt` when `active_tunnel_meta.json` is missing, added `logGeneration` guard in `LibboxVpnCoreBridge`, and re-verified `CONNECTED` state (with `rules_hot_reload_err` logging) during rule-triggered reloads in `SerenityStateHolder`.
- **SSRF & network resilience**: blocked private IPv6 ULA addresses (`fc00::/7`) in `SubscriptionFetcher.isBlockedSsrfHost()`, sent `Connection: close` on retries in `fetchWithRetry()`, capped `DynamicTopValidator` speed-probe reads at `2 MiB`, and enforced SSRF checks on redirects.
- **UI & lint**: removed the Servers hero card, fixed `AnimatedVisibility` collapse jumps in filters and settings, fixed `CompositionLocal` lint errors in `SereneTactileCapsule`, and fixed `Modifier.clickable` extension usage in `sereneClickable`.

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
