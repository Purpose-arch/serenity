# Serenity VPN — Плагин-ядра

Основной APK `Serenity` хранит `libbox.aar` (`sing-box-lx`) и встроенный `libhev-socks5-tunnel.so` (C + lwIP, 16 KB aligned).

## Поддерживаемые плагины

| Плагин | Пакеты / провайдер (`ACTION_NATIVE_PLUGIN`) | Нативная библиотека | Откуда берётся |
|---|---|---|---|
| `amneziawg 3.1` | `com.serenity.vpn.plugin.amneziawg`, `org.amnezia.awg` | `libamneziawg.so` | Собирается в `.github/workflows/build-plugins.yml` и автоматически подтягивается в APK в `android-ci.yml` |
| `mieru` | `com.serenity.vpn.plugin.mieru`, `moe.matsuri.plugin.mieru`, `io.nekohasekai.sfa.plugin.mieru` | `libmieru.so` | Собирается в `.github/workflows/build-plugins.yml` и автоматически подтягивается в APK в `android-ci.yml` |
| `naiveproxy` | `com.serenity.vpn.plugin.naive`, `moe.matsuri.plugin.naive`, `io.nekohasekai.sfa.plugin.naive` | `libnaive.so` | Официальный APK `naiveproxy-plugin-*-arm64-v8a.apk` из `klzgrad/naiveproxy/releases` (стек Chromium) |
| `finalmask` | `com.serenity.vpn.plugin.finalmask`, `com.serenity.vpn.plugin.xray` | `libfinalmask.so` | Часть Xray-core (`XTLS/Xray-core/releases`) |
| `hev-socks5-tunnel` | встроен в основной APK | `libhev-socks5-tunnel.so` | Уже в `app/src/main/jniLibs/arm64-v8a/` |

## Почему нельзя просто скачать `.so` внутрь приложения
На Android 10+ политика SELinux (W^X) запрещает запускать исполняемые файлы (`execve`) из записываемой папки данных приложения (`filesDir`). Поэтому рабочие варианты — только:
1. Встраивание `.so` с 16 KB ELF выравниванием в `app/src/main/jniLibs/arm64-v8a/` на этапе сборки (автоматически делает `android-ci.yml` для `amneziawg` и `mieru`).
2. Установка отдельного APK-плагина с контрактом `io.nekohasekai.sagernet.plugin.ACTION_NATIVE_PLUGIN` (например, официальный `naiveproxy-plugin-*-arm64-v8a.apk`).

## Архитектура в коде
- `ExternalPluginResolver.kt` — ищет плагин в `nativeLibraryDir` / APK splits, через `ACTION_NATIVE_PLUGIN` `ContentProvider` и по `packageCandidates`.
- `ExternalPluginProcessRunner.kt` — запускает исполняемый файл плагина через `ProcessBuilder` с атомарной записью конфига и корректным завершением процесса.
- `ExternalPluginBackends.kt` — каталог `ExternalPluginCatalog` и фабрика `createDefaultRegistry(context, filesDir)`.
- `SereneVpnService.kt` — автоматически выбирает внешний плагин, если outbound в конфиге требует `awg`/`amneziawg`/`naive`/`naiveproxy`/`mieru`/`finalmask`, соблюдает инвариант «одно активное ядро» через `CoreBackendRegistry` и пробрасывает TUN через `hev-socks5-tunnel`.

## Запуск сборки Go-плагинов (один раз или при обновлении)
```bash
gh workflow run build-plugins.yml --ref main -f plugin=all -f publish_release=true
```
После публикации релиза `plugins-*` / `plugin-*` все следующие сборки `android-ci.yml` автоматически скачают `libamneziawg.so` и `libmieru.so`, проверят SHA-256 и 16 KB выравнивание и упакуют их внутрь APK.
