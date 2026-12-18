# Changelog: ByMeVPN Android — Master Project Improvement

All notable changes to the ByMeVPN Android project are documented in this file.
This release follows the **PARTIAL Redesign / HIGH Freedom / BALANCED-PLUS Priority** directive, significantly elevating UI/UX, animations, tactile feedback, settings architecture, real-time telemetry, and test coverage while strictly preserving backend contracts and core VPN protocol integrity.

---

# Changelog: ByMeVPN Android — Master Project Improvement

All notable changes to the ByMeVPN Android project are documented in this file.

---

## [0.0.19] - 2026-12-18

### Original winter artwork and fixed home layout
- Removed unused AI Studio media from the repository. The Santa, sleigh and reindeer scene is drawn directly in Compose Canvas; no generated image assets are used for the flyby.
- Redrew the reindeer with a clearer running silhouette, articulated legs, forward-leaning necks, antlers and visible pulling harnesses. The three animals lead the sleigh; Santa remains behind them and visibly holds the traces.
- Attached the greeting to the moving convoy as a trailing banner connected to the sleigh. It travels with Santa instead of remaining fixed on the screen.
- Kept the flyby to one crossing about every 30 seconds while the app is resumed. The timer and animation stop when the app is backgrounded.
- Enforced a fixed, clipped home viewport with no vertical scrolling and reduced the animation's reserved height.
- Preserved direct YooKassa checkout for every main plan (1/3/6/12 months × 2/5/10 devices) and in-app allowlist packages. The app checkout remains independent of Telegram; production availability still depends on the companion API being enabled.

## [0.0.18] - 2026-12-18

## [0.0.16] - 2026-12-17

### Bot-aligned offers and full festive home screen
- Synchronized the 1/3/6/12-month tariff periods and the 2/5/10-device price tiers with the current Telegram-bot catalogue. Removed obsolete bonus-month labels.
- Replaced the retired free-trial activation flow with the current 7-day introductory offer for 10 ₽; checkout continues in the Telegram bot, with provider-specific payment terms displayed there.
- Added the white-list traffic catalogue: 10 GB — 39 ₽, 20 GB — 69 ₽, 50 GB — 139 ₽, 100 GB — 249 ₽. Packages use a separate profile and are purchased/provisioned by the bot.
- Added blinking warm, red and green glass bulbs around tariff cards, trial status, the account subscription, profile icon and selectable server cards. Added a Santa flyby with rotating greetings on the home screen.
- Improved first-load responsiveness for existing, already-confirmed accounts by showing the authenticated API server summary while the full panel feed refreshes. First-device registration and forced verification still wait for the full check.
- Updated the FAQ, store listing guide, release manifest and tests. No VPN protocols, tunnel routing, DNS, MTU or entitlement rules were changed.

## [0.0.15] - 2026-12-17

### Balanced festive winter presentation
- Increased the background snowfall to 24 staggered particles, mixing fine six-armed flakes with soft snow points. Each has an independent fall speed, sway and rotation; the renderer remains capped near 30 updates per second and pauses when the app is in the background.
- Restored a small snow shelf and a compact Santa hat to the ByMeVPN wordmark, consistently across the top bar, sign-in header and startup screen.
- Moved the server-card garland into a separate outer frame so its cable and softly blinking warm, red and green bulbs follow all four sides without crossing the server text. The light animation pauses in the background.
- Kept the sleigh flyby, the compact countdown and the clear server card. No VPN routing, DNS, MTU, transport or background network polling settings were changed.

## [0.0.14] - 2026-12-17

### Minimal winter presentation
- Replaced large, high-contrast snow crystals with a small set of fine flakes that fall continuously at staggered speeds, drift gently and rotate independently. Rendering is capped at approximately 30 updates per second while the app is in the foreground and pauses in the background.
- Removed the snow bank from the server card and replaced the top-only decorative strand with a thin, static garland around the full card perimeter.
- Removed the countdown's extra slogan and date/time line; kept only “До Нового года” and the compact numeric countdown.
- Simplified the wordmark, enlarged the shield mark in the top bar and removed the oversized snow shelf and artificial hanging garlands.
- Retained the Santa-and-reindeer sleigh flyby, with gifts following a gravity-like fall and gentle rotation.
- Added a restrained snowflake accent to the connected-state notification. VPN routing, MTU, DNS, protocol and connectivity verification were not changed.

## [0.0.13] - 2026-12-16

### Winter presentation and update reliability
- Replaced small cross-shaped snow marks with larger six-armed crystal flakes and forked branches. Snowfall now remains consistent while connecting; the connection state no longer triggers a separate flake storm.
- Rebuilt the authentication-only sleigh flyby with a taller animation area, three individually drawn reindeer, a recognizable Santa silhouette, a sleigh runner, and gifts that fall behind the moving sleigh.
- Added a restrained garland beneath the wordmark and along the server tile, increased the depth of the wordmark snow shelf, and reduced the server snow bank so the active location and details remain readable.
- The Auto server tile now displays the actual active country flag beside the country name.
- Reduced update-manifest revalidation from six hours to five minutes, shortened failure retry, and sent no-cache headers when checking the latest GitHub release.

## [1.0.65] - 2026-12-08

### ARM64-only direct installer and safe in-app updates
- GitHub Releases publish one direct-install APK: `arm64-v8a`. The universal, 32-bit ARM and x86 APK installers are no longer distributed.
- The release update manifest advertises only the ARM64 asset. Devices without ARM64 support are not offered an incompatible update.
- The Google Play bundle remains a separate distribution artifact; it is not a manual APK installer.

## [1.0.64] - 2026-12-08

### Android battery and idle-network optimization
- Reduced Xray traffic-stat sampling to once every 15 seconds, VPN health probes to once every 10 minutes, burst-observatory checks to once every 5 minutes, and notification speed refreshes to once every 60 seconds.
- Disabled idle H2/H3 keep-alive frames in the automatic Mobile Internet XHTTP profile. Active traffic is not rate-limited; a connection that expires while idle is reopened when traffic resumes.
- Kept destination sniffing on the TUN only; removed duplicate sniffing from loopback SOCKS/HTTP utility inbounds. QUIC sniffing is skipped in the profile that blocks UDP/443.
- These changes reduce app-generated background activity. Total battery use still depends heavily on radio conditions, traffic volume, device hardware, and Android's VPN/network power attribution; no 4x saving is claimed without device measurements.

## [1.0.60] - 2026-12-02

### VPN reliability and one-tap connection
- Added automatic failover after a live tunnel loses connectivity: ByMeVPN actively measures available nodes, prefers successfully probed servers, and switches to the lowest-latency candidate before retrying the failed server.
- A failed node is marked unavailable for the current recovery cycle; alternative nodes are tried in measured-latency order, with the original node kept only as a last resort.
- Quick Settings now synchronizes with the running VPN service before toggling, refreshes stale subscription access in the background, and loads cached/server configuration without opening the main screen when prerequisites are already granted.
- Added deterministic unit tests for failover ordering, failed-probe deprioritization, and fallback candidates.

## [2.1.0-enhanced] - 2026-11-22

### 🎨 Visual Design & UI System
- **Unified Design Tokens (`AppColors`)**:
  - Replaced hardcoded hex values in `HomeScreen`, `SupportScreen`, `PricingScreen`, and `LiveSpeedWave` with standardized semantic tokens (`AppColors.BgCanvas`, `AppColors.CardSurface`, `AppColors.Teal`, `AppColors.NeonTeal`, `AppColors.TextPrimary`, `AppColors.TextSecondary`, `AppColors.TextMuted`).
  - Standardized elevation, card borders (`0.8.dp`), and corner radii across all screens (22dp on containers, 14–16dp on interactive tiles).
- **Extracted `HomeBottomDock` Component**:
  - Eliminated ~200 lines of duplicated location selector and subscription status cards from `HomeScreen.kt`.
  - Consolidated into a modular, highly readable, and maintainable bottom dock layout with verified minimum 48dp touch targets.
- **Redesigned Status Banners**:
  - Polished `HomeConnectedContent`, `HomeDisconnectedContent`, `HomeReconnectingContent`, and `HomeConnectionErrorContent`.
  - Added subtle glowing ambient indicator circles and readable typographical hierarchy matching `DESIGN.md`.

---

### ✨ Animations & Tactile Interaction (`ByMeHaptics`)
- **Physics-Based VPN Power Button (`VpnPowerButton.kt`)**:
  - Implemented `MutableInteractionSource` + `collectIsPressedAsState()` for instantaneous pointer-down feedback (scales to `0.95f` instantly without lag, following `emil-design-eng` / `apple-design` principles).
  - Tuned spring and cubic-bezier transition curves (`280ms`, `FastOutSlowInEasing`) for state changes (`DISCONNECTED`, `CONNECTING`, `CONNECTED`, `RECONNECTING`).
  - Added distinct tactile haptics on press, connection established, and disconnection.
- **Dedicated Tactile Haptic Engine (`ByMeHaptics.kt`)**:
  - Created a robust haptic helper utilizing Jetpack Compose's `LocalHapticFeedback` with graceful fallback to system `Vibrator` / `VibratorManager` on Android API 26–34+.
  - Applied tactile feedback across key touchpoints:
    - Server item selection and automatic server toggle in `ServerSelectionSheet`.
    - Manual ping refresh trigger.
    - Plan and device count selectors in `PricingScreen`.
    - Primary action and dialog buttons in `SupportScreen`.
    - Toggles and dialog selectors in `AdvancedSettingsScreen`.

---

### 📊 Real-Time Telemetry & Performance
- **Live Network Speed & Traffic Wave (`LiveSpeedWave.kt`)**:
  - Activated previously dormant telemetry stream from `VpnManager`: connected `bytesIn`, `bytesOut`, `downloadSpeedBps`, and `uploadSpeedBps` into `HomeScreen`.
  - Replaced ad-hoc path allocation in `Canvas` draw loop with `remember { Path() }` to eliminate garbage collection pressure during continuous 60fps wave rendering.
  - Implemented bilingual formatters (`formatBitrate`, `formatVolume`) supporting `Kbps`/`Mbps`/`Gbps` and `Кбит/с`/`Мбит/с`/`Гбит/с`, as well as `MB`/`GB` / `МБ`/`ГБ`.
  - Restrained animation to fire only when `isConnected = true`, pausing phase iteration when disconnected to conserve battery.

---

### ⚙️ Architecture & Advanced Settings
- **Full-Featured Advanced Settings (`AdvancedSettingsScreen.kt`)**:
  - Transformed the placeholder screen into a comprehensive settings dashboard.
  - **DNS Provider Selection**: Integrated interactive selection modal supporting Cloudflare DNS (`1.1.1.1`), AdGuard DNS (`94.140.14.14` with ad-blocking), and Google DNS (`8.8.8.8`), persisting directly via `SettingsRepository`.
  - **Auto-Reconnect Switch**: User toggle for automatic VPN tunnel restoration upon network transitions or unexpected disconnection.
  - **Status & Speed Notifications**: Granular control over foreground notification detail (live speed readout toggle and connection alert switches).
  - **System Kill Switch / Always-On Link**: Quick-launch shortcut to Android's native system VPN settings (`android.net.VpnService.SERVICE_INTERFACE` / `Settings.ACTION_VPN_SETTINGS`).
- **Settings Navigation Wiring**:
  - Added "Дополнительно / Advanced" entry in `SettingsScreen.kt` with icon and navigation callback.
  - Wired route in `MainActivity.kt` with smooth navigation transitions.

---

### 🛡️ Core Stability & Backend Compatibility
- **Zero Breaking API Changes**:
  - Preserved all existing backend contracts (`ByMeApiClient`): `/auth/telegram/*`, `/auth/google`, `/subscription/devices`, `/subscription/status`, `/servers`, `/payment/yookassa/*`.
  - Preserved Telegram deep-linking (`tg://resolve?domain=...`) and external browser fallback.
- **Xray Engine & VpnService Integrity**:
  - Tuned `XrayConfigGenerator` DNS server array generation to dynamically match user-selected DNS mode (`cloudflare`, `adguard`, `google`).
  - Ensured routing rules for Russian traffic bypass (`geosite:category-ru`, `geoip:ru`) and reality stream settings remain strictly compliant.

---

### 🧪 Automated Testing & QA
- **New Unit Test Suites**:
  - `DnsModePolicyTest.kt`: Validates Xray JSON generation for Cloudflare, AdGuard, and Google DNS configurations, checking server IP lists, IPv4 query strategy, and TUN sniffing settings.
  - `LiveSpeedWaveTelemetryTest.kt`: Unit tests for telemetry formatters covering boundary conditions (0 bps, sub-megabit, high speed, gigabyte threshold, Russian and English localization).
- **Code Hygiene**:
  - Stripped unintended UTF-8 BOM characters across all source and test files.
  - Ensured strict null-safety and exception resilience across UI event handlers.
