# Build, testing and releases

## Local development

Requirements: JDK 17, Android SDK 36 and Gradle 8.11.1.

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
```

The app module uses `app/build.gradle.kts`. Its application ID is `com.bymevpn.app`, minimum SDK is 24 and target SDK is 36.

## CI

The Android checks workflow runs the repository's unit tests, debug build, emulator UI smoke tests and static compliance checks. Passing CI means those checks completed; it does not prove a live backend, SMTP delivery, real VPN egress, DNS/IPv6 behavior or payment fulfilment.

## Production release

The workflow `.github/workflows/publish-signed-android-on-version.yml` runs on pushes to `main` that change the Android version configuration.

For every release:

1. Increase `versionCode` and set the intended `versionName` in `app/build.gradle.kts`.
2. Run the Android test suite.
3. Build the production-signed ARM64-v8a APK using the native Xray library.
4. Verify the APK signature against the pinned release-certificate fingerprint.
5. Generate SHA-256 checksums, a Gradle dependency SBOM, native-runtime provenance and `update.json`.
6. Publish the verified `ByMeVPN.apk` and metadata to a GitHub Release.

Release signing values are read from GitHub Actions secrets. Never add a keystore, signing password or private key to the repository.

## Distribution constraints

- The direct installer is ARM64-v8a only.
- The published installer is named `ByMeVPN.apk`.
- The release workflow does not publish an AAB.
- Google Play Billing and server-side purchase-token validation are not implemented. Direct APK distribution is the supported commercial Android distribution path.
- Android's package installer still requires the user to confirm an APK update.

## Manual acceptance

Before treating a release as production-accepted, test on a physical Android device:

- Fresh email-code request, receipt, verification and resend.
- Telegram login for a Telegram-linked account.
- VPN permission, connect/disconnect and app background/foreground transitions.
- Wi-Fi/mobile network handover and reconnect.
- IPv4, IPv6 and DNS behavior while connected and after disconnect.
- Subscription refresh, device registration and upgrade from the previous signed APK.

Do not describe a check as passed unless its result has been observed.
