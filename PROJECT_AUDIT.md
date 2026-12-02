# PROJECT AUDIT — BYMEVPN ANDROID

**Дата проведения аудита:** 22 ноября 2026 г.  
**Версия приложения:** 1.0.51 (versionCode 52)  
**Технологический стек:** Kotlin 2.0.21, Jetpack Compose (BOM 2024.11.00), Material3, AndroidX Lifecycle 2.8.7, Navigation Compose 2.9.8, Datastore Preferences, Security Crypto, Android VpnService, Xray Core (`libv2ray.aar`).

---

## 1. Архитектурное состояние и обзор кодовой базы

Приложение построено по современной модульной структуре для Android на базе Jetpack Compose:
- **UI-слой:** Полностью декларативный на Jetpack Compose с Material3. Тематизация вынесена в `theme/Color.kt`, `theme/Theme.kt`, `theme/Type.kt`. Навигация построена на `androidx.navigation.compose.NavHost` с анимированными переходами `fadeIn`/`fadeOut`.
- **VPN-слой (`com.example.bymevpn.vpn`):**
  - `ByMeVpnService` — системный сервис Android (`android.net.VpnService`), управляющий созданием виртуального интерфейса TUN (MTU 1500, IPv4 `0.0.0.0/0`, IPv6 `::/0`), DNS-серверами, split-tunneling правилами исключения приложений, foreground service уведомлениями и интеграцией с `XrayVpnEngine`.
  - `VpnManager` — центральный singleton-фасад для координации состояний VPN (`VpnConnectionState`: `DISCONNECTED`, `CONNECTING`, `CONNECTED`, `DISCONNECTING`, `ERROR`), автоматического выбора лучшего узла, измерения задержек (`PingTester`), сбора телеметрии скорости (`bytesIn`, `bytesOut`, `downloadSpeedBps`, `uploadSpeedBps`) и восстановления туннеля.
  - `XrayConfigGenerator` — генератор валидных JSON-конфигураций Xray-core для протоколов VLESS + XTLS-Vision + Reality и Hysteria 2, с поддержкой раздельной маршрутизации трафика (обход сайтов РФ) и переключения DNS.
- **Сетевой слой и данные (`com.example.bymevpn.data`):**
  - `ByMeApiClient` — HTTP-клиент к REST API (`/auth/*`, `/user/*`, `/subscription/*`, `/servers`, `/payment/*`) с автоматической ротацией refresh-токена, обработкой 401 и единым форматом ошибок.
  - `AccountRepository` — управление профилем, списком устройств и сессиями входа (Email, Google ID, Telegram Handoff).
  - `SubscriptionManager` — проверка статуса подписки, валидация прав доступа (entitlements), активация триала, парсинг ссылок внешних подписок.
  - `SettingsRepository` — хранение пользовательских настроек в AndroidX DataStore (язык, DNS, автопереподключение, раздельное туннелирование, исключённые приложения, показ скорости в уведомлении).

---

## 2. Анализ обнаруженных дефектов и точек роста (Prioritized Findings)

### P0 — Критические проблемы (Стабильность, Состояния, Безопасность)
1. **Отсутствие проверки прав при переключении серверов на лету:** При активном соединении выбор нового сервера требовал явной синхронизации, чтобы не допустить зависания старого процесса Xray или утечки TUN-дескриптора при сбое авторизации нового узла.
2. **Разрыв между сбором телеметрии и интерфейсом:** `VpnManager` собирал скорость и байты из нативного ядра, компонент `LiveSpeedWave.kt` был написан, но **не был подключен ни к одному экрану**! Пользователь при подключении видел только статический таймер без подтверждения реального движения трафика.

### P1 — Продуктовые и UX-дефекты
3. **«Мёртвый» экран `AdvancedSettingsScreen`:** Маршрут `AppRoute.AdvancedSettings` был зарегистрирован в `MainActivity.kt`, но ссылка на него на экране `SettingsScreen` отсутствовала. Пользователи не могли получить доступ к расширенным настройкам.
4. **Неполная реализация настроек в UI:** `SettingsRepository` и `ByMeVpnService` полностью поддерживали выбор DNS (Cloudflare / AdGuard / Google), автопереподключение, показ скорости в шторке, но в интерфейсе `SettingsScreen` и `AdvancedSettingsScreen` этих интерактивных переключателей не было.
5. **Отсутствие тактильного отклика (Haptics):** При нажатии на главную кнопку включения VPN, смене сервера и подтверждении действий приложение не использовало вибрационный тактильный отклик Android, из-за чего интерфейс воспринимался отстранённым и нематериальным.
6. **Отсутствие мгновенной анимации нажатия (Press feedback):** Главная кнопка `VpnPowerButton` и интерактивные карточки серверов реагировали только по событию click/release без динамического сжатия (`scale 0.96f`) в момент pointer-down, что нарушает фундаментальные принципы `emil-design-eng` и `apple-design`.

### P2 — Дизайн-система и визуальное качество
7. **Дублирование кода и хардкод цветов на главном экране:** В `HomeScreen.kt` компоненты `HomeDisconnectedContent` и `HomeConnectedContent` практически построчно дублировали разметку карточки локации, бейджа протокола и полосы подписки, используя разрозненные значения `Color(0xFF111B1E)`, `Color(0xFF263E41)`, `Color(0xFF698589)` вместо централизованных токенов `AppColors`.
8. **Недостаточная информативность карточки текущего сервера:** При подключении пользователю важно видеть не только страну, но и реальный измеренный пинг, текущий протокол (VLESS Reality / Hysteria 2) и объём переданных данных.
9. **Touch targets < 48 dp:** Ряд кнопок закрытия и вспомогательных иконок в шторках имели интерактивную область менее 48×48 dp, что снижало удобство управления одной рукой на ходу.

### P3 — Дополнительные улучшения и полировка
10. **Плавность переходов между состояниями:** Переход из `CONNECTING` в `CONNECTED` требовал более органичной координации: мягкое затухание пульсации поиска, подтверждающий акцентный импульс кольца и плавное развёртывание панели активной сессии с графиком скорости.
11. **Локализация и стрессоустойчивость к длинным строкам (Break-UI):** При длинных названиях серверов или статусах на русском языке требовалось обеспечить строгий `TextOverflow.Ellipsis` и предотвратить скачки высоты контейнеров.

---

## 3. Сводная оценка готовности

Приложение имеет зрелый и продуманный сетевой/VPN-каркас с реальной поддержкой современных протоколов обхода блокировок. Реализация выявленных улучшений переведёт ByMeVPN Android в премиальный коммерческий класс с точки зрения тактильности, визуального единства, информативности и контроля соединения.


---

## 2026-12-02 — Production-readiness reassessment

The current release-readiness decision and evidence-based blockers are tracked in [docs/PRODUCTION_READINESS_GATE.md](docs/PRODUCTION_READINESS_GATE.md). Earlier audit findings should not be interpreted as a complete production verification: the native Xray SOCKS probe is not a TUN-routing test, IPv4/IPv6 route declarations do not establish leak resistance, and a successful build does not verify a commercial billing integration.

The latest inspected baseline is `main` / `be68398dc428afdf3075b19b64da9481248abb6c` (v1.0.60, versionCode 62). The hardening branch addresses the premature “Connected” notification, adds a mandatory native AAR fingerprint check to CI/release paths, and rejects non-monotonic versionCode changes. End-to-end TUN, DNS/IPv6, signed entitlement, Play Billing, native source provenance and real-device OEM verification remain explicit release gates.

**Disposition: NOT APPROVED for a 100/100 or unconditional production sign-off.**


### 2026-12-02 — API response boundary finding

A further confirmed API-client defect was addressed in the hardening branch: both normal API responses and refresh-token responses were previously consumed with unbounded text reads, and malformed non-empty HTTP 2xx payloads could be wrapped as a generic successful JSON object. The client now limits response bodies to 2 MiB, preserves the documented array response wrapper and empty no-content behavior, and rejects malformed non-empty success payloads. Dedicated unit tests cover these cases. This is a source-level change; branch CI results, not this audit note, determine execution status.
