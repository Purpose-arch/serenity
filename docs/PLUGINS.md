# Serenity VPN — Companion Plugin APKs

Основной APK `Serenity` остаётся лёгким: внутри него лежат только `libbox.aar` (`sing-box-lx`) и встроенный `libhev-socks5-tunnel.so` (C + lwIP, 16 KB aligned).

Дополнительные ядра поставляются **отдельными файлами рядом в GitHub Releases** для тех, кому они нужны:

| Плагин | Пакет companion APK | Нативная библиотека | Статус в CI |
|---|---|---|---|
| `amneziawg 3.1` | `com.serenity.vpn.plugin.amneziawg` | `libamneziawg.so` | `.github/workflows/build-plugins.yml` |
| `mieru` | `com.serenity.vpn.plugin.mieru` / `moe.matsuri.plugin.mieru` | `libmieru.so` | `.github/workflows/build-plugins.yml` |
| `naiveproxy` | `com.serenity.vpn.plugin.naive` / `moe.matsuri.plugin.naive` | `libnaive.so` | Внешний APK (стек Chromium, ~25–40 МБ) |
| `hev-socks5-tunnel` | встроен в основной APK | `libhev-socks5-tunnel.so` | Уже в `app/src/main/jniLibs/arm64-v8a/` |

## Требования к сборке плагинов
- Архитектура: `arm64-v8a`.
- Обязательное выравнивание **16 KB ELF** (`-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384`), проверка через `python3 scripts/check_16kb_alignment.py <file>`.
- Обнаружение в приложении выполняется автоматически через `ExternalPluginCatalog.isInstalled(context, descriptor)` (проверка `nativeLibraryDir` и установленных пакетов из `packageCandidates`).

## Запуск сборки в GitHub Actions
```bash
# Собрать все Go-плагины (amneziawg, mieru) и опубликовать в Releases
gh workflow run build-plugins.yml --ref main -f plugin=all -f publish_release=true

# Пересобрать libbox.aar с включённым with_clash_api
gh workflow run sync-libbox-lx.yml --ref main -f force_rebuild=true
```
