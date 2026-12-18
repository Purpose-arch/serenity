# Serenity

Минималистичный Android VPN/прокси-клиент на ядре **`sing-box 1.14+`** в фирменном стиле **Serene Design Code**. Распространяется только через **GitHub Releases** (`arm64-v8a`).

## Основные возможности

- **Строго 4 вкладки:** `главная`, `сервера`, `подписки`, `настройки` — без графиков скорости и мини-логов.
- **Пользовательские подгруппы поверх любой подписки:**
  - Исключение или включение стран по флагам (`🇷🇺`), ISO-кодам со строгой границей слова (`\bRU\b`) и RU/EN алиасам (`россия`, `moscow`, `spb`) — слово `forum` никогда не попадает под `RU`.
  - Фильтрация по ключевым словам, `regex` и протоколам (`vless`, `hysteria2`, `trojan`, `tuic`, `ss`, `wg`).
  - Автопривязка к типу сети (`wi-fi` / `lte`) с анти-дребезгом `2500 ms` и безопасным fallback при пустом совпадении.
- **Универсальный парсер и мигратор подписок:** base64 (вкл. URL-safe без padding), raw URI, `vmess://`, `vless://` Reality, `hysteria2://`, `trojan://`, `tuic://`, `ss://`, `wg://`; карантин битых нод, стабильный `SHA-256` `nodeId`, миграция legacy `sing-box 1.8–1.11` → `1.14+`.
- **Прозрачность `HWID` и `routing`:** при импорте сразу виден бейдж `hwid`; отправка идентификатора устройства и применение провайдерских правил выключены по умолчанию.
- **Современная сеть `sing-box 1.14+`:** `mixed` TUN (`MTU 1400`), `FakeIP` с `store_fakeip` + `store_rdrc`, `sniff` (`300ms`), `prefer_ipv4`, переключатель `анти-quic`, `urltest` (`interval 5m`, `idle_timeout 30m`, `tolerance 150ms`), локальные РФ `.srs` (`runetfreedom/russia-blocked-geoip`, `antizapret-sing-box`, `russia-domains`).
- **Плитка шторки (`TileService`)** с дебаунсом `600 ms`.

## Честная матрица скрытия VPN без root

| Вектор | Статус без root | Как реализовано / почему |
|---|---|---|
| Трафик банков, Госуслуг, маркетплейсов | **Скрыт (прямой доступ)** | `VpnService.Builder.addDisallowedApplication()` + правила `package_name` в `route.rules` |
| Локальные прокси-порты (`127.0.0.1` / `::1`) | **Закрыто** | Локальные SOCKS/HTTP/Clash API порты не открываются по умолчанию |
| `NetworkCapabilities.TRANSPORT_VPN` | Виден ОС | Системный флаг Android, скрывается только на уровне `system_server` (root + LSPosed) |
| Интерфейс `tun0` / таблицы маршрутов | Виден ОС | Скрывается только модулями ядра (`kmod` / `KPM` / `Zygisk`) |
| Список установленных приложений (`PackageManager`) | Виден ОС | Скрывается только системными модулями уровня `HideMyApplist` |

## Сборка

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease
```
