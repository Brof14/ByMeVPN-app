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

The latest inspected baseline is `main` / `be68398dc428afdf3075b19b64da9481248abb6c` (v1.0.60, versionCode 62). The hardening branch addresses the premature “Connected” notification, adds a mandatory native AAR fingerprint check to CI/release paths, and rejects non-monotonic versionCode changes. Separate-UID kernel routing into the actual Android TUN is now covered by passing API 35 emulator instrumentation. Production Xray forwarding/public egress, DNS/IPv6 leak resistance, signed entitlement key pairing, Play Billing, fully reproducible native source provenance and real-device OEM verification remain explicit release gates.

**Disposition: NOT APPROVED for a 100/100 or unconditional production sign-off.**


### 2026-12-02 — API request safety follow-up

The central account API and refresh-token paths use a shared 2 MiB bounded response reader and reject malformed non-empty success payloads. Authenticated API and refresh-token requests also disable automatic HTTP redirects so bearer and refresh credentials are not replayed through an unexpected 3xx chain. Dedicated response-reader unit tests cover the response size boundary, malformed payloads, array compatibility and empty no-content behavior.

 
## 2026-12-04 — Separate-UID TUN verification

The hardening branch adds a separately installed `com.bymevpn.trafficprobe` APK with its own Android UID. The probe waits until Android exposes the expected UID-scoped default route before sending ordinary TCP, UDP and DNS traffic. In [PR run 47282399810](https://github.com/Brof14/ByMeVPN-app/actions/runs/47282399810), the test passed with UID `10209` distinct from VPN service UID `10210`, confirmed `tun0` before probe traffic, observed IPv4/IPv6 and TCP/UDP/DNS packets on the real service TUN, and verified IPv4 fail-closed behavior while the debug reader drops packets. After disconnect, the probe confirmed `wlan0` and restored IPv4 connectivity. The emulator report is attached as [android-vpn-tun-integration-evidence](https://github.com/Brof14/ByMeVPN-app/actions/runs/47282399810/artifacts/15815743725).

This test does not start Xray and does not prove a public egress address or DNS leak resistance. IPv6 TCP was unavailable in the no-VPN baseline, so IPv6 fail-closed remains unverified. The overall disposition remains **NOT APPROVED** for unconditional production sign-off until the external gates in `docs/PRODUCTION_READINESS_GATE.md` close.

 
## 2026-12-04 — Final CI and distribution readiness

Final branch head `6829f534b461f29f1d08665fbcaee6d324717917` passed [GitHub Actions run 47283667516](https://github.com/Brof14/ByMeVPN-app/actions/runs/47283667516): build, app-store compliance job and emulator instrumentation all succeeded. The emulator ran **7 tests with 0 failures and 0 skips**. The TUN artifact recorded distinct probe/VPN UIDs, route `tun0` before requests, route `wlan0` after disconnect, and `70` captured packets. It proves direct separate-UID routing into the real service TUN and IPv4 fail-closed behavior while the debug reader drops packets. It does not start Xray or prove public egress; baseline IPv6 TCP was unavailable, so IPv6 fail-closed is still open. The signed production build was skipped in this PR context.

The app-store compliance scanner reported 0 critical, 2 high and 2 medium findings. Most important external items: Google Play requires an organization account with D-U-N-S for apps approved to use `VpnService`; current custom `bymevpn://` links are not verified Android App Links and subscription URLs may contain credentials; Restore Credentials is a Play technical-quality requirement from April 2027; and Android developer verification expands globally in 2027 for non-Play distribution. See the final section of `docs/PRODUCTION_READINESS_GATE.md` for source links, manual risk assessment and release checklist.

**Disposition remains NOT APPROVED for unconditional production sign-off.** Direct APK release is the current supported commercial path; Play AAB/Billing is not implemented. Xray public egress, DNS/IPv6 leaks, production keypair, external account verification and physical OEM acceptance remain open.

 
## 2026-12-04 — Final hardening branch CI result

[PR workflow run 47285312566](https://github.com/Brof14/ByMeVPN-app/actions/runs/47285312566) passed for code/documentation head `5ae8388be45c21a70048e2c38d9219cb93030463`: build, Android emulator and app-store compliance jobs all succeeded. The emulator XML confirms **7 tests, 0 failures, 0 errors, 0 skipped**. The production signed-build job was skipped (normal PR context). The final TUN artifact [15818086394](https://github.com/Brof14/ByMeVPN-app/actions/runs/47285312566/artifacts/15818086394) reports 47 packets from the real service TUN, two distinct Android UIDs, `tun0` before requests and `wlan0` after disconnect. IPv4 TCP is blocked while the debug TUN intentionally drops packets; the test does not start Xray. Baseline IPv6 TCP was unavailable, so IPv6 fail-closed remains unverified.

The [compliance report](https://github.com/Brof14/ByMeVPN-app/actions/runs/47285312566/artifacts/15817289246) records 0 critical, 2 high and 2 medium code/configuration findings. Organization account/D-U-N-S, custom scheme/App Links exposure, Restore Credentials roadmap, and conditional personal-account tester requirement are documented in the production gate. Manual review, actual Play account, backend keypair, direct APK developer verification and region-specific obligations are not validated by the scanner.

**Final status: NOT APPROVED for unconditional production sign-off.** Remaining external release gates are in `docs/PRODUCTION_READINESS_GATE.md`.


## CI supply-chain pin — app-store compliance

The Android compliance job no longer clones the rule pack's moving default branch. It fetches the published v2.5.7 release commit `f6cb4a7de70c08f76599d7fe1536b8597481343a`, checks out the exact SHA, verifies `CITATION.cff` contains `version: 2.5.7`, and verifies the guard script exists before executing it. Updating the rule pack is now an explicit reviewed change to this pinned SHA and expected version, not a silent third-party HEAD update.
