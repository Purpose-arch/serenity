# SereneVPN (`Serenity`) — Мастер-план архитектуры и реализации (актуализировано 20 декабря 2026)

> Актуализировано по реальному состоянию репозитория `Serenity`.

## Архитектурный обзор

- **Ядро:** реальный `app/libs/libbox.aar` (`sing-box-lx 1.14.9-lx.56`), работающий в изолированном процессе `:bg` (`SereneVpnService`).
- **Ленивая загрузка в UI:** `LibboxBridgeLoader.isLibboxPresent()` использует `Class.forName(..., initialize = false)`, поэтому `libbox.so` не загружается в UI-процесс на холодном старте.
- **Память Go:** задаётся `GOMEMLIMIT=96MiB` перед `Libbox.setup()`.
- **Платформа:** `compileSdk`/`targetSdk = 35`, `minSdk = 26`, JVM `17`, `arm64-v8a`, `R8` + `shrinkResources`, `useLegacyPackaging = false`, `allowBackup="false"`, `data_extraction_rules.xml` + `full_backup_rules.xml`.
- **Объём кодовой базы:** ~18 000 строк Kotlin (`app/src/main/java`), модульное разделение по пакетам `core/`, `data/`, `theme/`, `ui/`, `vpn/`.

## Статус по подсистемам

| Подсистема | Статус | Ключевые компоненты |
|---|---|---|
| **Ядро `:bg` и сеть** | Выполнено | `LibboxVpnCoreBridge`, `SereneVpnService`, `DefaultNetworkMonitor` (2500ms debounce, API 28+ guard), `CrashLoopBreaker` (monotonic time), `VpnLifecycleLog` (ANSI strip), `VpnPermissionActivity`, `SereneTileService` (API 34+ `PendingIntent`) |
| **Парсеры и конфиги** | Выполнено | `SubscriptionParser` (URI/Base64/HWID/Unicode cleanup), `StructuredConfigParser` (`Xray JSON` + `Clash/Mihomo YAML`), `SingBoxConfigGenerator`, `SingBoxMigrator` (`1.14+`) |
| **Правила `.srs`** | Выполнено | `RuleSetUpdater` (HTTPS + host allowlist + atomic replace), `RuleSetValidator`, `RuleSetUpdateJobService` (`JobScheduler` 12ч, battery-not-low), hot-reload туннеля после обновления |
| **Хранилище и данные** | Выполнено | `SerenityStore` (атомарный JSON + Keystore AEAD + экспорт/импорт резервной копии), `NodeOwnershipHelper` (общее владение нодами между подписками), `NodeLatencyTester` (TCP/TLS/HTTP origin + UDP QUIC reachability check) |
| **UI / UX и анимации** | Выполнено | 4 экрана (`Home`, `Servers`, `Subscriptions`, `Settings`), 5 тем, `SereneTactileCapsule` (`Modifier.Node` с отменой при скролле), `SereneFadingText` (без двойного layout pass), `SereneMorphDialog` (без мёртвого blur), `NodeDisplayRulesDialog` (без хардкода, `FlowRow`), `SereneLocale` (реальный `LocalLayoutDirection`) |
| **CI и качество** | Выполнено | `.github/workflows/android-ci.yml` (`testDebugUnitTest`, `lintDebug`, `assembleRelease`, SHA-256, фильтр `beta` для очистки релизов), `ship.sh` (rollback trap + explicit `git add`), `proguard-rules.pro` |

## Архитектурное решение по хранилищу

- **Целевой формат — усиленный атомарный JSON (`SerenityStore`):** от миграции на `Room (WAL) + DataStore` осознанно отказались. Для небольшого снимка конфигурации (подписки, группы, настройки) атомарный JSON с `SecretBox` (AES-256-GCM), записью `.tmp` + `fsync` + `renameTo`, экспортом/импортом резервных копий и явной обработкой потери ключа Keystore даёт меньше накладных расходов по памяти и размеру APK.

## Что остаётся внешними/долгосрочными улучшениями

- Загрузка бинарных фоллбэк-файлов `app/src/main/assets/rules/*.srs` скриптом `scripts/fetch_srs_assets.sh` (установщик `RuleSetAssetsInstaller.kt` уже подключён).
- Дальнейшая декомпозиция оставшихся файлов >500 строк (`SettingsScreen.kt`, `LibboxVpnCoreBridge.kt`, `ServersScreen.kt`, `SereneVpnService.kt`, `SingBoxConfigGenerator.kt`); лимит CI `< 800` строк соблюдён.
- QR-сканер (`CAMERA`) — импорт подписки из файла (`OpenDocument`) уже реализован в `AddSubscriptionDialog.kt`.
- `Baseline Profile` (`app/src/main/baseline-prof.txt`) и виджеты `RemoteViews` (`SerenityWidgetSmall`, `SerenityWidgetWide`) уже добавлены.
- Повторный живой прогон на эмуляторе с реальной тестовой подпиской и локальный запуск `./gradlew :app:testDebugUnitTest :app:lintDebug`.
