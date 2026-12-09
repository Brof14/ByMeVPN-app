# Direct Android distribution

From release `v1.0.64` onward, each current direct distribution release publishes exactly one installer, named `ByMeVPN.apk`. Older historical releases before `v1.0.64` retain their original assets. The APK contains only the `arm64-v8a` native runtime; 32-bit ARM and x86 devices are intentionally unsupported by direct distribution. The Play-format AAB is separate and is not an installable APK. The direct APK checks `update.json` in the latest GitHub Release. Before handing an update to Android's installer, it checks the checksum, package ID, signing certificate, and that the installed `versionCode` is older.

## First release setup

1. Confirm that `applicationId` is `com.bymevpn.app`, and keep it unchanged for updates.
2. Create the release signing keystore on a trusted local computer. Keep an encrypted offline backup. Never commit the keystore or its passwords.
3. Add GitHub Actions repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`. `KEYSTORE_BASE64` is the base64-encoded keystore file.
   If the backend returns ES256-signed offline entitlements, also set the GitHub Actions repository variable `SERVER_ES256_PUBLIC_KEY` to the matching PEM public key. The app fails closed for a signed entitlement when this value is absent; never substitute a generated or unrelated key.
4. Keep Android `versionName` at `0.0.1` for ordinary releases; change it only for a major product-level version change. Increase `versionCode` for every release. The workflow creates the unique technical tag `android-<versionCode>` while keeping the public release title `ByMeVPN 0.0.1`, signs and verifies the ARM64 APK, and publishes it as `ByMeVPN.apk` with `SHA256SUMS.txt` and `update.json` to GitHub Releases. The Play AAB remains a separate artifact.

## What users see

Android may ask the user to allow ByMeVPN as an install source. Later updates are checked when the app returns to the foreground, downloaded from GitHub Releases, validated, and handed to Android's package installer. Android may still show a confirmation screen; ordinary third-party apps cannot promise silent installation on personal phones. The separate Play build excludes the direct APK updater and removes `REQUEST_INSTALL_PACKAGES`.

## Release safety

Never rotate the release signing key without an Android signing-key migration plan. Verify update installation from an existing signed APK before announcing a release. A successful build does not prove the upgrade path or real VPN traffic.
