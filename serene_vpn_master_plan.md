# SereneVPN (`Serenity`) — Мастер-план архитектуры и реализации (v2 + актуальный статус)

> Обновлено 18 декабря 2026 года по результатам аудита репозитория `Serenity`.

## Сводка статуса по фазам

| Фаза | Статус | Что уже в репозитории | Что осталось |
|---|---|---|---|
| **1. Каркас и `Serene Design Code`** | Выполнено | `compileSdk`/`targetSdk = 35`, `minSdk = 26`, JVM `17`, `arm64-v8a`, `R8` + `shrinkResources`, `useLegacyPackaging = false`, `allowBackup="false"`, `data_extraction_rules.xml`, изоляция `:bg` в `SerenityApp`, 4 вкладки, все `.kt` `< 800` строк (макс. `334`) | `Baseline Profile` + `Startup Profile`, подключение `Compose` stability report в CI |
| **2. `:bg` и `libbox 1.14+`** | Частично | `SereneVpnService` (`specialUse`), `startForeground()` первым шагом, `CrashLoopBreaker` (`3/60s`), `VpnLifecycleLog`, `onRevoke()`, `onTrimMemory`, `ACTION_SCREEN_OFF/ON`, MTU fallback из `last_active_config.json`, `tile_state.txt` | Подключить реальный `app/libs/libbox.aar` (`sing-box 1.14+`) вместо `StubVpnCoreBridge`, `GOMEMLIMIT=96MiB`, `DefaultNetworkMonitor` → `CommandClient` |
| **3. Парсер, мигратор и `.srs`** | Частично | `SubscriptionParser` (URI/base64, карантин битых нод, `nodeId`, метаданные/`hwid`), `SingBoxMigrator` (`1.8–1.11` → `1.14+`), `RuleSetValidator` (`>= 1024B` + `SRS` magic), `SubscriptionFetcher` (`6s`/`12s`, `hwid` opt-in) | Добавить вшитые `app/src/main/assets/rules/*.srs`, `WorkManager` (обновление раз в `12ч`), retry через туннель, парсеры `Xray` JSON и `Clash/Mihomo` YAML |
| **4. Подгруппы и 4 экрана** | Выполнено (с базовым хранилищем) | `NodeGroupEngine`, `CompiledNodeGroupRule`, `CountryDictionary`, `2500ms` debounce в `DefaultNetworkMonitor`, `HomeScreen`, `ServersScreen`, `SubscriptionsScreen`, `SettingsScreen` (добавлены MTU `1500`, `private dns конфликт`, язык `авто/ru/en`, статус `.srs`) | `Room` (WAL) + `DataStore` вместо `SerenityStore` (атомарный JSON), QR-сканер (`CAMERA`), импорт из файла/буфера, живое переключение локали по `AppLanguage` |
| **5. Плитка, виджет, CI и `README.md`** | Частично | `SereneTileService` (`600ms` дебаунс, чтение `tile_state.txt` и проверка наличия подписок), `README.md` с честной таблицей ограничений без root, `.github/workflows/android-ci.yml` (`SHA-256`, релиз по `v*`) | `Glance`-виджеты `2x1` и `4x1`, отдельный прозрачный `VpnPermissionActivity` для плитки, локальная сборка/тесты с Android SDK |

## Внесённые исправления (18 декабря 2026)

- **`SettingsScreen.kt`:** добавлен дискретный вариант TUN MTU **`1500`**, однострочный статус **`private dns конфликт`**, строка состояния наборов правил **`.srs` (`3 набора, 12ч`)** и переключатель языка (**`авто` / `ru` / `en`**).
- **`SerenityStateHolder.kt` и `MainActivity.kt`:** проброшен `DefaultNetworkMonitor.privateDnsConflict` в UI (`StateFlow<Boolean>`) и передан колбэк `onSelectLanguage`.
- **`SereneVpnService.kt`:** зарегистрированы `ACTION_SCREEN_OFF` / `ACTION_SCREEN_ON` в `:bg` с учётом `10`-минутного окна устаревания кеша пинга, добавлен fallback чтения `mtu` из `last_active_config.json` при холодном Always-on старте и запись `tile_state.txt`.
- **`SereneTileService.kt`:** убраны захардкоженные `isActive = false` и `hasSubscriptions = true` — плитка теперь читает `tile_state.txt` и проверяет наличие подписок/конфига перед обновлением и запуском.

## Ограничения текущей среды сборки

- Локально найден JDK 17 (`/opt/homebrew/opt/openjdk@17`), однако **Android SDK отсутствует** (`ANDROID_HOME` не задан, нет `~/Library/Android` и `local.properties`).
- `Gradle Wrapper` не смог создать lock-файл в `/Users/only_serene/.gradle/wrapper/dists` из-за песочницы; сборку и прогон тестов рекомендуется выполнять через GitHub Actions (`.github/workflows/android-ci.yml`) или локально после установки Android SDK.
