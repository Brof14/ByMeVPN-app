# ByMeVPN for Android

Native Android client for ByMeVPN, built with Kotlin and Jetpack Compose. The app provides account sign-in, subscription management and an Android VPN tunnel powered by the bundled Xray runtime.

## Product scope

- Email sign-in and registration through a six-digit, one-time email code.
- Telegram sign-in for accounts whose existing subscriptions are linked to a Telegram ID.
- Google sign-in when the production authentication endpoint and Google identity configuration are available.
- Subscription, device and server data loaded from the ByMeVPN API.
- VPN connection management through Android `VpnService` and the bundled `libv2ray.aar` runtime.

An API response or successful build is not proof of successful email delivery, payment fulfilment, public VPN egress, or DNS/IPv6 leak protection. These require checks against the live service and supported physical devices.

## Project structure

| Path | Responsibility |
| --- | --- |
| `app/src/main/kotlin/.../screens` | Compose screens and screen-level state |
| `app/src/main/kotlin/.../components` | Shared UI, icons and visual components |
| `app/src/main/kotlin/.../data` | Account state, repositories and local persistence |
| `app/src/main/kotlin/.../data/api` | HTTPS API client, models and error handling |
| `app/src/main/kotlin/.../vpn` | Android VPN service, connection lifecycle and routing |
| `app/libs/libv2ray.aar` | Native Xray runtime dependency |
| `docs` | Current architecture, authentication and release documentation |

## Requirements

- JDK 17
- Android SDK 36
- Gradle 8.11.1 (the version used by CI)
- Android device or emulator with API level 24 or later for runtime testing

## Build and test

Run the following from the repository root:

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
```

The CI workflow runs Android unit tests, debug builds and emulator UI smoke tests. Emulator tests do not replace physical-device checks for VPN routing, network handover, background restrictions, DNS, IPv6 or OEM-specific behavior.

## Routing

- Russian destination domains and IP addresses are routed directly; other internet traffic uses the VPN.
- The direct route combines the current `geosite:category-ru` list, Russian country-code domains (`.ru`, `.рф`, `.su` and regional TLDs), explicit financial API hosts, and `geoip:ru`.
- Xray uses `IPOnDemand` so the GeoIP rule can classify otherwise-unmatched domain destinations before the final proxy rule.
- GeoIP/GeoSite files are pinned to a dated upstream release and SHA-256 verified during Android builds. Existing private copies are refreshed before native Xray initialization.
- Instagram/Facebook exceptions remain proxied before the Russian direct rules. The setting can be disabled under **Russian sites directly**.

A Russian app can still call third-party infrastructure outside Russia. Those endpoints remain proxied unless they match the Russian domain list, a direct financial host, or a Russian destination IP range.

## Authentication and email delivery

The Android app does not connect to SMTP directly. It sends an HTTPS request to the ByMeVPN API; the backend generates the code and sends the email through its configured transactional SMTP provider.

The backend requires `EMAIL_SMTP_HOST`, `EMAIL_SMTP_PORT`, `EMAIL_SMTP_FROM`, `EMAIL_SMTP_USERNAME`, `EMAIL_SMTP_PASSWORD`, and an HMAC pepper (`EMAIL_CODE_PEPPER` or a `JWT_SECRET` of at least 32 bytes). The sender address must be verified with the provider and is not the same value as the SMTP username. Keep all credentials in the private server environment, never in this repository. See [Authentication and email delivery](docs/AUTHENTICATION.md).

## Releases

A version bump in `app/build.gradle.kts` on `main` starts the signed Android release workflow. The workflow builds and verifies the production-signed ARM64-v8a APK, creates checksums and SBOM/provenance metadata, then publishes a GitHub Release. Release signing credentials are read from GitHub Actions secrets and must never be added to source code.

- Android application ID: `com.bymevpn.app`
- Minimum Android version: API 24
- Current version: `0.0.28` (versionCode `90`)
- Direct distribution: signed ARM64-v8a APK named `ByMeVPN.apk`
- Google Play Billing is not implemented; do not treat a Play-format bundle as a commercial release.

See [Build, testing and releases](docs/BUILD_RELEASE.md).

## Security

Never commit SMTP keys, API tokens, signing keys, account credentials, VPN subscription URLs or private user data. Rotate any credential that has been exposed outside the private deployment environment. Do not copy production secrets into issue reports, build logs or screenshots.

## Legal resources

- [Privacy policy](docs/privacy-policy.html)
- [Account deletion information](docs/delete-account.html)
