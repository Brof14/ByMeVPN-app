# Testing and release acceptance

## Automated checks

Run locally:

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
```

The GitHub Actions Android checks workflow also runs Android emulator UI smoke tests. The UI suite checks accessible user actions and selected screen semantics; it is not a full end-to-end account or network test.

## Email authentication smoke test

Use a test mailbox and the deployed backend. Confirm that the API accepts a valid address, a message arrives from the configured verified sender, the code verifies once, an expired/used code is rejected and resend cooldown/rate limiting behaves as expected. Do not place one-time codes, real addresses or SMTP credentials into test logs.

## VPN physical-device checks

A real device and a controlled endpoint are required to establish:

- successful traffic through the Xray tunnel;
- DNS and IPv4/IPv6 behavior during connect/disconnect;
- fail-closed behavior if the tunnel or runtime stops;
- Wi-Fi/mobile handover, reconnect and service shutdown;
- behavior under Android battery and background restrictions.

A green build or emulator UI test does not establish these properties.

## Release verification

Verify the GitHub Release has the expected tag, signed ARM64 APK, SHA256 checksum file, SBOM, native runtime provenance and update manifest. Install the APK, confirm the Android package signature is a valid update from the previous public release, and test the app's in-app update path.
