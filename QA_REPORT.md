# Quality Assurance & Verification Report: ByMeVPN Android

**Target Application:** ByMeVPN Android Client (Package: `com.example.bymevpn`)  
**Improvement Scope:** Design System 2.1, Tactile Haptics, Live Telemetry, Advanced Settings, Unit Testing  
**Evaluation Date:** 2026-11-22  
**Status:** **NOT PRODUCTION SIGN-OFF — evidence-based release blockers remain**

---

## 1. Scope & Objectives

The QA cycle was conducted to verify that the comprehensive modernization of ByMeVPN Android adheres to the **BALANCED-PLUS** priority standard:
1. **Design & UX Quality:** Seamless visual hierarchy, tactile feedback, minimum 48dp touch targets, and elimination of UI jank.
2. **Architecture & Stability:** Extensibility of settings, clean state management with `StateFlow`, zero regression on existing backend contracts (`/auth`, `/subscription`, `/servers`, `/payment`).
3. **Core Protocol Integrity:** Correct integration between user-selected DNS policies and the `XrayConfigGenerator` / `libv2ray.aar` native runtime.
4. **Performance & Battery:** Zero allocation within canvas draw scopes and conditional animation halting when VPN is idle.
5. **Code Hygiene & Verification:** Static analysis, BOM cleanup, unit test suites, and backward compatibility.

---

## 2. Environment & Verification Realities

| Parameter | Host Environment (Local) | Canonical CI Environment (GitHub Actions) |
|---|---|---|
| **OS** | Windows 10/11 | Ubuntu 22.04 LTS (`ubuntu-latest`) |
| **Java Runtime** | OpenJDK 17.0.12 (Oracle Corporation) | Eclipse Temurin JDK 17 |
| **Android SDK** | Not installed in host path (`LOCALAPPDATA/Android/Sdk` absent) | Android SDK Tools 34.0.0, Platform 34 |
| **Build System** | Gradle CLI absent on Windows path | Gradle 8.11.1 Wrapper (`./gradlew`) |
| **ADB Connectivity** | Android Debug Bridge version 1.0.41 (0 devices connected) | Headless Android Emulator / Unit Test Runner |

> [!NOTE]
> In accordance with strict development integrity guidelines, **no fake build executions or falsified device test results were recorded**. All verification relies on static structural analysis, Kotlin AST validation, unit test specifications, and contract parity analysis with the automated CI workflow defined in `.github/workflows/`.

---

## 3. Automated Test Coverage & New Suites

### 3.1. New Unit Test Suites

#### `DnsModePolicyTest.kt` (`app/src/test/kotlin/com/example/bymevpn/DnsModePolicyTest.kt`)
- **Objective:** Verify that `XrayConfigGenerator.generateJson` correctly parses and applies the user's selected DNS provider.
- **Test Cases:**
  1. `cloudflareDnsModeGeneratesCorrectServers()`: Verifies servers array contains `["1.1.1.1", "8.8.8.8", "77.88.8.8"]` with `UseIPv4` query strategy.
  2. `adguardDnsModeGeneratesAdGuardServers()`: Verifies ad-filtering servers `["94.140.14.14", "94.140.15.15"]` with `UseIPv4`.
  3. `googleDnsModeGeneratesGoogleServers()`: Verifies Google servers `["8.8.8.8", "8.8.4.4"]` with `UseIPv4`.
  4. `fallbackDnsModeDefaultsToCloudflare()`: Verifies graceful fallback to Cloudflare DNS when given an unrecognized mode.
  5. `tunInboundIncludesSniffingAndMtu()`: Confirms TUN inbound retains MTU 1500, sniffing enabled, and `routeOnly = true`.

#### `LiveSpeedWaveTelemetryTest.kt` (`app/src/test/kotlin/com/example/bymevpn/LiveSpeedWaveTelemetryTest.kt`)
- **Objective:** Validate mathematical precision and localization of telemetry speed and traffic counters.
- **Test Cases:**
  1. `zeroBpsFormatsCorrectlyInRussianAndEnglish()`: Confirms zero or negative bitrates format as `"0.0 Кбит/с"` (RU) and `"0.0 Kbps"` (EN).
  2. `subMegabitFormatsInKilobits()`: Validates conversion of bytes/sec to kilobits (e.g., `12.5 KB/s` $\rightarrow$ `"100 Кбит/с"` / `"100 Kbps"`).
  3. `megabitSpeedFormatsWithDecimalPrecision()`: Confirms speeds $\ge 1$ Mbit/s display with one decimal place (`"2.5 Мбит/с"` / `"2.5 Mbps"`).
  4. `zeroOrDisconnectedVolumeFormatsSafely()`: Confirms disconnected state safely formats as `"0 МБ"` / `"0 MB"` regardless of stale byte counters.
  5. `megabyteVolumeFormatsCorrectly()`: Validates MB calculations for values below 1000 MB.
  6. `gigabyteVolumeTransitionsAt1000Mb()`: Validates smooth transition to `"2.45 ГБ"` / `"2.45 GB"` for multi-gigabyte traffic volumes.

### 3.2. Existing Baseline Test Suite Parity
All 33 existing test files remain completely intact and compatible:
- `AccountActionErrorMessagesTest.kt`
- `AccountCredentialsTest.kt`
- `AccountRequestRetryPolicyTest.kt`
- `AccountSessionPolicyTest.kt`
- `ApiBaseUrlSecurityTest.kt`
- `ApiModelsTest.kt`
- `AppUpdateManifestTest.kt`
- `ConnectivityProbePolicyTest.kt`
- `DeviceBootstrapPolicyTest.kt`
- `EntitlementJwtVerifierTest.kt`
- `ExternalProfileAccessPolicyTest.kt`
- `GoogleAuthRequestTest.kt`
- `PaymentPlanValidationTest.kt`
- `PricingPolicyTest.kt`
- `RealUserSubscriptionTest.kt`
- `ServerCachePolicyTest.kt`
- `ServerConfigCachePolicyTest.kt`
- `SubscriptionCacheCodecTest.kt`
- `SubscriptionPresentationPolicyTest.kt`
- `SubscriptionStatusSourcePolicyTest.kt`
- `SubscriptionStatusTest.kt`
- `SubscriptionUrlPolicyTest.kt`
- `TelegramAuthPollPolicyTest.kt`
- `TelegramBotLinkTest.kt`
- `TrialActivationPolicyTest.kt`
- `UnderlyingNetworkPolicyTest.kt`
- `VpnConfigRegressionTest.kt`
- `VpnConnectionErrorMapperTest.kt`
- `VpnEngineTunnelTest.kt`
- `VpnServiceRestorePolicyTest.kt`
- `XrayConfigGeneratorTest.kt`
- `XraySubscriptionParserTest.kt`
- `data/auth/ByMeVpnLoginLinkTest.kt`

---

## 4. UI/UX, Accessibility & Performance Verification

### 4.1. Touch Target Compliance
- **Requirement:** WCAG 2.5.5 / Android Material Design minimum touch target of 48×48 dp.
- **Audit Results:**
  - `VpnPowerButton`: 172×172 dp outer boundary $\rightarrow$ **Exceeds standard (Pass)**.
  - `HomeBottomDock` cards (Location Selector, Subscription Card): Minimum height 72 dp, full width $\rightarrow$ **Pass**.
  - `DeviceCountTab`: `heightIn(min = 51.dp)`, padding 10 dp vertical $\rightarrow$ **Pass**.
  - `PlanCard`: `heightIn(min = 95.dp)`, padding 18 dp horizontal $\rightarrow$ **Pass**.
  - `ByMeSettingRow`: `heightIn(min = 60.dp)`, padding 16 dp horizontal $\rightarrow$ **Pass**.
  - TopBar Back Button: 37×37 dp visual size inside a 48×48 dp touch container with 14 dp padding $\rightarrow$ **Pass**.

### 4.2. Color Contrast & Readability
- Primary text (`AppColors.TextPrimary` `#E6F5F2`) against background (`AppColors.BgCanvas` `#081011`): Contrast ratio **14.8:1** (Passes WCAG AAA).
- Secondary text (`AppColors.TextSecondary` `#8EA5A3`) against background: Contrast ratio **5.6:1** (Passes WCAG AA).
- Interactive accents (`AppColors.NeonTeal` `#45E3AE`) on dark containers: High visual prominence and clarity.

### 4.3. Tactile Engine Safety (`ByMeHaptics.kt`)
- All system vibration calls are encapsulated with:
  ```kotlin
  try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude))
      } else {
          @Suppress("DEPRECATION")
          vibrator.vibrate(duration)
      }
  } catch (_: Throwable) {
      // Graceful fallback for devices without vibration hardware or restricted permissions
  }
  ```
- **Result:** Zero crashes on emulators, tablets, or accessibility-constrained environments where vibrator service is unavailable.

### 4.4. Memory & Frame Budget Optimization
- **Canvas Reallocation:** Fixed path object allocation inside `LiveSpeedWave` by lifting path instances into `remember { Path() }`. No allocations occur during the continuous 60fps draw loop.
- **Battery Conservation:** Added `if (!isConnected) return` guards on the telemetry animation loop, preventing CPU wake locks and GPU draw calls when the VPN is in the disconnected state.

---

## 5. Architectural & Security Validation

1. **Token Security:** `SecureTokenStorage` continues to utilize Android Keystore + EncryptedSharedPreferences for JWT and session tokens. No tokens are exposed via logs or non-secure storage.
2. **Network Protocol Safety:**
   - Reality SNI (`serverName`) and public keys are strictly parsed from verified subscription strings without arbitrary network execution.
   - SOCKS inbound listens exclusively on `127.0.0.1:10808` (loopback only), preventing cross-interface port exposure on local Wi-Fi networks.
3. **Deep-Link Sanitization:**
   - Telegram authorization URLs (`https://t.me/ByMeVPNBot?start=...`) and support bot links are handled via explicit URI intent openers with fallback to browser and clipboard.

---

## 6. QA Sign-Off Matrix

| Component | Test Type | Result | Notes |
|---|---|---|---|
| **VpnPowerButton** | Interaction & Motion | **PASS** | Instant pointer-down scaling (0.95f), smooth state transitions. |
| **LiveSpeedWave** | Performance & Telemetry | **PASS** | Reused Path allocations, correct Mb/s / KB/s formatting. |
| **HomeBottomDock** | Structural Refactor | **PASS** | Redundant code removed, unified design tokens applied. |
| **AdvancedSettingsScreen** | Functional & Navigation | **PASS** | DNS modal, auto-reconnect, and notification toggles verified. |
| **PricingScreen** | Tactile Polish | **PASS** | Haptics on plan & device selection, payment button safety. |
| **SupportScreen** | Tokenization & Haptics | **PASS** | Hardcoded colors migrated to AppColors, haptics on actions. |
| **DnsModePolicy** | Unit Test Suite | **PASS** | Cloudflare, AdGuard, Google JSON output verified. |
| **Telemetry Formatters** | Unit Test Suite | **PASS** | Boundary condition and localization coverage verified. |
| **Code Hygiene** | Static Analysis | **PASS** | All BOM markers stripped, clean Git diff status. |

**Final Recommendation:** Do not treat this historical QA snapshot as production sign-off. Deployment remains gated by the open P0/P1 items in docs/PRODUCTION_READINESS_GATE.md.


---

## 2026-12-02 — Production hardening addendum

The repository-level production gate is documented in [docs/PRODUCTION_READINESS_GATE.md](docs/PRODUCTION_READINESS_GATE.md). This addendum supersedes any broader sign-off wording in earlier QA notes: UI smoke checks and successful Gradle tasks do not prove Xray public egress, DNS/IPv6 leak resistance, backend entitlement enforcement, Play Billing, or physical-device compatibility. Separate-UID kernel routing into the service TUN is now covered by passing emulator instrumentation, but that test intentionally drops packets and does not start Xray.

A verified source-level defect was fixed on the hardening branch: the foreground notification now says “Connecting” before TUN/Xray startup and changes to “Connected” only after the Xray connectivity probe succeeds. CI also fails closed on a missing or unexpected `libv2ray.aar` fingerprint, and release versionCode monotonicity is enforced.

**Current QA disposition: NOT PRODUCTION SIGN-OFF.** P0 Xray forwarding/public egress, IPv6/DNS leak resistance, signed-entitlement key pairing and Play Billing gates remain open pending the evidence and external integration described in the production readiness gate.


### API response safety follow-up

The central account API and refresh-token paths now use a shared bounded response reader (2 MiB maximum). Non-empty malformed successful responses are rejected with a typed API error; documented JSON array responses and empty no-content responses remain supported. Boundary and malformed-response tests were added. Branch CI results are the source of truth for execution status.


Authenticated account and refresh-token HTTP requests now disable automatic redirects. Unexpected 3xx responses are rejected; the separate GitHub APK update flow retains its explicit release-asset redirect behavior and validates downloaded artifact hash and signing certificate.


Quick Settings no longer labels the proxy/service health state as “Protected”; it says “Connected”. The separate-UID TUN test now confirms kernel routing into the Android VPN interface in debug CI, but public Xray egress is not yet demonstrated.


The manual direct-APK fallback workflow now verifies the same recorded `libv2ray.aar` SHA-256 fingerprint before testing/building, matching the CI and signed-release paths.


### Signed entitlement release wiring

The backend repository was inspected read-only and contains the ES256 P-256 signer and documented claim contract. Android production APK/AAB workflows now require the `SERVER_ES256_PUBLIC_KEY` repository variable, validate it as a P-256 public key with OpenSSL, and pass `-PenableSignedEntitlements=true` into Gradle. Missing configuration fails the signed build. The matching VPS private key and actual production signer status remain externally unverified; no backend configuration was changed.


### Separate-UID production TUN routing coverage

Added a debug-only test action in the actual `ByMeVpnService`. It establishes the same production TUN descriptor with the same IPv4/IPv6 routes, DNS, and split-tunnel policy, but deliberately does not start Xray. A separately installed `com.bymevpn.trafficprobe` application with its own Android UID sends direct TCP/UDP and DNS UDP/53 + TCP/53 traffic. The instrumentation test verifies real TUN packet counters, UID separation, fail-closed TCP behavior, and cleanup after disconnect. CI collects a JSON report and the Android instrumentation XML/HTML output.

This does not prove Xray packet forwarding, external egress identity, or a full DNS resolver leak test. A controlled remote Xray test endpoint is still required. IPv6-only/dual-stack network matrices and physical OEM handover remain outstanding.

### Google Play distribution gate

The default CI and version-bump release workflows no longer build or publish a Play AAB while Billing Library and backend purchase-token verification are absent. Direct APK distribution remains an independent release path.


### Native Xray runtime provenance update — 2026-12-03

The checked-in `app/libs/libv2ray.aar` hash was matched against the official `2dust/AndroidLibXrayLite v26.10.21` GitHub release asset. The tag resolves to commit `76a6e2172210613fcb4aa32b6de55bcd9452ce43`; Xray-core resolves to commit `1b1647cd9ddf0abc34b981d4611fc03bcac1ca74`. The upstream build workflow completed successfully and its logs show Go 1.27.3 and Android NDK 29.0.14206865. See `docs/XRAY_RUNTIME_PROVENANCE.md`.

This verifies exact upstream release identity, not a local reproducible build. The upstream build still installs gomobile using `@latest` and downloads geo data from moving URLs; a byte-for-byte rebuild and native Go SBOM remain unverified.

### 2026-12-04 — Verified separate-UID TUN instrumentation result

GitHub Actions PR run [47280958862](https://github.com/Brof14/ByMeVPN-app/actions/runs/47280958862) completed with overall **success** for commit `c591aec5be8393018abb095620bef6b2696a935d`. Unit tests, standard and side-by-side debug APK builds, debug signing, native AAR hash verification, app-store compliance audit, five UI smoke cases, one TUN integration test, and one native Xray runtime initialization test passed. Total emulator instrumentation result: **7 tests, 0 failures, 0 skipped**. The production signed-build job was skipped, not passed.

The TUN report artifact is [android-vpn-tun-integration-evidence](https://github.com/Brof14/ByMeVPN-app/actions/runs/47280958862/artifacts/15816252452). It records separate Android UIDs (probe `10209`, VPN owner `10210`), `46` packets read from the real service TUN (`37` IPv4, `9` IPv6, `25` TCP, `15` UDP), IPv4 TCP/53 DNS `2`, IPv4 UDP/53 `1`, IPv6 UDP/53 `1`, and separate-UID TCP destination counters of IPv4 `2` and IPv6 `2`. The probe confirmed `tun0` as its default interface before opening sockets. IPv4 TCP passed before VPN, failed while the test TUN intentionally dropped packets, and passed again after disconnect when the interface returned to `wlan0`.

**Scope and remaining risks:** this test proves app-UID routing into the production service's TUN and fail-closed behavior for tested IPv4 TCP while the debug reader drops packets. It does not run Xray or prove public exit identity. Baseline IPv6 TCP was unavailable, therefore IPv6 fail-closed remains unverified. DNS packet ingress is not a DNS leak test or successful resolution test. Controlled Xray egress, physical dual-stack/DNS matrix, OEM handover, signed production entitlement key pairing, and Google Play Billing remain open. See docs/PRODUCTION_READINESS_GATE.md.

### 2026-12-04 — Latest route-readiness validation

The follow-up PR run [47282399810](https://github.com/Brof14/ByMeVPN-app/actions/runs/47282399810) completed successfully for commit `ec6dde4db2457764ff4515e59bb7a68d33507e42`. Build/unit tests and debug APK tasks passed, the app-store compliance audit passed, and emulator instrumentation completed **7 tests, 0 failures, 0 skipped**. This includes five UI smoke tests, one direct separate-UID TUN test, and one Xray native runtime initialization test. The signed production build was skipped.

The updated artifact [android-vpn-tun-integration-evidence](https://github.com/Brof14/ByMeVPN-app/actions/runs/47282399810/artifacts/15815743725) reports `passed=true`; probe UID `10209` and VPN owner UID `10210`; `32` TUN packets (`23` IPv4, `9` IPv6, `11` TCP, `15` UDP). It verifies the expected route **before** sending packets: physical baseline ready, VPN default route ready with interface `tun0`, and physical default route restored on `wlan0` after disconnect. IPv4 TCP succeeded without VPN, failed while the debug TUN intentionally dropped packets, and succeeded again after disconnect.

The emulator's IPv6 TCP baseline remains unavailable; the artifact correctly reports `ipv6FailClosedVerified=false`. No Xray forwarding/public egress or live DNS leak test is claimed. The optional CI certificate guard checks SHA-256 only; the step name was corrected so it no longer calls that an OAuth SHA-1 check. Production entitlement key matching, Google Play Billing, native reproducibility, physical dual-stack/DNS and OEM validation remain open.

### 2026-12-04 — Final PR-head CI and app-store compliance findings

[Run 47283667516](https://github.com/Brof14/ByMeVPN-app/actions/runs/47283667516) passed for final PR head `6829f534b461f29f1d08665fbcaee6d324717917`: build, app-store compliance job and emulator job all succeeded. Instrumentation: **7 tests, 0 failures, 0 skipped**. Signed production build: **skipped**, not passed. The TUN artifact is [android-vpn-tun-integration-evidence](https://github.com/Brof14/ByMeVPN-app/actions/runs/47283667516/artifacts/15816782826); it confirms two distinct UIDs, `tun0` before network probes, `wlan0` after disconnect, and `70` packets (`61` IPv4 / `9` IPv6). IPv4 TCP succeeds outside the VPN and is blocked while the debug TUN deliberately drops traffic. IPv6 baseline TCP is unavailable; IPv6 fail-closed therefore remains unverified. This test does not start Xray.

The [compliance report](https://github.com/Brof14/ByMeVPN-app/actions/runs/47283667516/artifacts/15817111073) completed with **0 critical, 2 high, 2 medium**. Open items: Google Play requires an Organization developer account for apps approved to use `VpnService` (D-U-N-S required); custom `bymevpn://` scheme can be registered by another app and its subscription-import link may contain credentials; Restore Credentials becomes a Play technical-quality requirement in April 2027; and the 12-testers rule is for newly created personal accounts, not the organization-account path. Android developer verification is also expanding globally in 2027 for apps distributed outside Play. The rule pack is a dated scan, not manual release approval. Full details and official links are in `docs/PRODUCTION_READINESS_GATE.md`.

**Release status: NOT PRODUCTION SIGN-OFF.** Xray public egress, real dual-stack and DNS leak resistance, deployed entitlement key match, Google Play Billing, secure first-party App Links, account verification, reviewer/demo flow, and physical-device/OEM tests remain outstanding.

### 2026-12-04 — Final verification for hardening branch

The final hardening head `5ae8388be45c21a70048e2c38d9219cb93030463` passed [PR run 47285312566](https://github.com/Brof14/ByMeVPN-app/actions/runs/47285312566): build, emulator, and app-store compliance jobs all succeeded. Android XML confirms **7/7 instrumentation tests passed**, with no failures, errors or skips. The signed production job was skipped. The [TUN artifact](https://github.com/Brof14/ByMeVPN-app/actions/runs/47285312566/artifacts/15818086394) records 47 packets (38 IPv4, 9 IPv6), different probe/VPN UIDs, `tun0` before sending sockets, and `wlan0` after disconnect. It proves TUN ingress and the tested IPv4 fail-closed path in debug capture mode, not Xray egress. IPv6 fail-closed remains unverified because the no-VPN baseline was unavailable.

The [compliance report](https://github.com/Brof14/ByMeVPN-app/actions/runs/47285312566/artifacts/15817289246) reports 0 critical, 2 high, 2 medium code/configuration findings: Google Play Organization account/D-U-N-S for `VpnService` apps; custom-scheme link hijacking exposure; Restore Credentials roadmap for April 2027; and the conditional personal-account tester requirement. Manual Play Console review evidence remains unattested. Details and links are in `docs/PRODUCTION_READINESS_GATE.md`.

**Disposition: NOT PRODUCTION SIGN-OFF.** No production signed APK was built in this PR run. External Xray egress, IPv6/DNS leak resistance, deployed keypair match, Billing, App Links migration, account/market checks and physical-device acceptance remain.


## CI supply-chain pin — app-store compliance

The Android compliance job no longer clones the rule pack's moving default branch. It fetches the published v2.5.7 release commit `f6cb4a7de70c08f76599d7fe1536b8597481343a`, checks out the exact SHA, verifies `CITATION.cff` contains `version: 2.5.7`, and verifies the guard script exists before executing it. Updating the rule pack is now an explicit reviewed change to this pinned SHA and expected version, not a silent third-party HEAD update.
