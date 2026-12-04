# Android production-readiness gate

**Assessment date:** 2026-12-04  
**Repository:** [Brof14/ByMeVPN-app](https://github.com/Brof14/ByMeVPN-app)  
**Reviewed baseline:** `main` at `be68398dc428afdf3075b19b64da9481248abb6c` (Android v1.0.60, versionCode 62)  
**Hardening branch:** `quality/android-production-hardening`

## Decision

**NOT APPROVED for an unconditional 100/100 production sign-off.** The repository contains a substantial VPN client implementation and unit-test suite, but source inspection cannot establish end-to-end tunnel protection, leak resistance, backend entitlement enforcement, Google Play purchase verification, or native runtime provenance. These remain explicit release gates rather than assumed capabilities.

This review distinguishes source-level evidence, CI evidence, and real-device evidence. A successful Gradle build or local SOCKS probe is not presented as proof of traffic protection.

## Confirmed finding fixed in this branch

### Foreground notification reported success too early

Before this change, the `ACTION_CONNECT` path created the foreground notification with `Connected: <server>` before it established the TUN interface, started Xray, or completed the Xray connectivity probe. The service now publishes a localized **Connecting** state first and changes it to **Connected** only after `XrayVpnEngine.startTunnel` returns success. A pure policy and unit tests cover both localized states and the blank-name fallback.

## CI / release guardrails added in this branch

- CI now requires the checked-in `app/libs/libv2ray.aar`, checks it against the existing SHA-256 fingerprint documented in `docs/XRAY_RUNTIME_PROVENANCE.md`, and passes `-PrequireNativeLibv2ray=true`. A missing or changed archive can no longer silently select the stub implementation in that workflow.
- The signed-build path and version-bump release workflow also check the pinned AAR fingerprint.
- The version-bump release workflow rejects a changed Android version whose `versionCode` is not strictly greater than the previous commit's code. Its existing duplicate-release-tag check remains in place.

The fingerprint check establishes artifact integrity against the repository's recorded value; it does **not** establish who built the AAR, whether its source is trustworthy, or whether the build is reproducible.

## Open production blockers

### P0 — Xray forwarding and public egress are not proven end to end

A dedicated instrumentation test now proves that a separately installed application UID is routed into the real Android TUN. The latest PR run [47282399810](https://github.com/Brof14/ByMeVPN-app/actions/runs/47282399810) passed after the probe was hardened to wait for the expected UID default route before opening any sockets. The report confirms distinct UIDs, observes `tun0` before TCP/UDP/DNS requests while connected, and observes `wlan0` before the post-disconnect probe. The debug test intentionally does not start Xray: TUN packets are counted and dropped so fail-closed behavior can be checked without an external endpoint.

This proves UID-scoped kernel routing into the service TUN and fail-closed behavior for the tested IPv4 TCP flow in the debug integration mode. It does **not** prove packet forwarding through the production Xray core, a public exit IP, or the absence of all bypass paths. The Quick Settings tile therefore continues to use **Connected**, not **Protected**.

**Remaining required evidence:** a controlled, reachable Xray server endpoint; direct requests from a separate non-excluded UID with Xray enabled; matching external egress/public IP checks; DNS resolution/leak tests; reconnect, network handover, process restart, and tunnel failure/disconnect cases.

### P0 — IPv6 and DNS leak resistance are not proven end to end

The service installs IPv4 and IPv6 default routes. The successful emulator TUN test counted IPv6 packets and UDP/53 packets for both address families, but the emulator's baseline IPv6 TCP connectivity was unavailable. Consequently, the report correctly records `ipv6FailClosedVerified=false`: there is no positive no-VPN IPv6 baseline against which to prove fail-closed behavior. Packet counts prove ingress into TUN, not successful DNS resolution, absence of resolver leaks, or IPv6 transit through Xray.

**Required evidence:** dual-stack-capable physical networks and exits; IPv6-only and IPv4-only networks; direct IPv6 egress verification; DNS leak tests for UDP/53 and TCP fallback; Cloudflare, AdGuard and Google resolver modes; network handover, reconnect, failure and disconnect cases. When the runtime cannot carry IPv6 end to end, IPv6 must be blocked rather than allowed to bypass.

### P0 — Backend signer source exists; production key pairing and runtime deployment remain unverified

The read-only backend repository `Brof14/ByMeVPN_bot` contains an ES256 P-256 signer, strict private-key file permission checks, account/device binding, and the documented `iss=bymevpn-api` / `aud=bymevpn-mobile` contract ([backend entitlement contract](https://github.com/Brof14/ByMeVPN_bot/blob/main/docs/MOBILE_ENTITLEMENTS.md)). The Android `EntitlementJwtVerifier` checks the signature and issuer, audience, account ID, device hash, status, plan, device limit, issuance/not-before/expiry, maximum lifetime, and bootstrap window; its unit tests cover tampering and claim mismatches.

Before this branch, the Android production Gradle workflows did not enable the verifier or supply its public key. This branch now makes all signed APK/AAB release paths require the GitHub Actions **repository variable** `SERVER_ES256_PUBLIC_KEY`, validates that it parses as a P-256 public key, and passes `-PenableSignedEntitlements=true`. The builds fail closed when that variable is missing. This variable is public verification material, not the backend private key.

**Still unverified externally:** the production API process must have the matching private key at `MOBILE_ENTITLEMENT_ES256_PRIVATE_KEY_FILE` in the required root-owned, restricted-permission path, and the repository variable must be derived from that exact deployed key. GitHub variable values and VPS runtime secrets are not visible to this audit, so the actual key match and live signer deployment cannot be claimed. Configure the repository variable only after deriving the public key from the deployed private key on the trusted host; verify staging and a real authenticated subscription response before production sign-off.

**Release secret/configuration procedure:** on the trusted backend host, derive the public key from the already-deployed private key (for example, `openssl pkey -in "$MOBILE_ENTITLEMENT_ES256_PRIVATE_KEY_FILE" -pubout`) and compare its fingerprint with the reviewed release value. Add only that PEM public key as the GitHub Actions repository variable `SERVER_ES256_PUBLIC_KEY` (Settings → Secrets and variables → Actions → Variables). The workflows validate that it is a P-256 public key and enable signed entitlement enforcement. Keep `MOBILE_ENTITLEMENT_ES256_PRIVATE_KEY_FILE` exclusively on the API host/secret store with the backend's required ownership and permissions. Do not paste either key into a PR, issue, or build log. Never place the private key in Android, GitHub variables, or this repository.

### P0 — Google Play subscription purchases are not implemented

The Play build disables external checkout, and the inspected Gradle dependencies do not include Google Play Billing. No verified purchase-token submission contract or server-side Google Play Developer API validation path was established in this repository. Building an AAB is not evidence that subscription purchases work.

**Required external integration:** backend purchase-token verification and account binding, then Billing Library purchase, acknowledgement, pending purchase, restore, refund, cancellation and expiration handling. Keep Play purchases unavailable until that complete contract exists.

All three production APK/AAB workflow paths now enforce the repository-recorded AAR SHA-256 fingerprint and pass the Gradle native-runtime-required property where they compile the application. This is artifact integrity enforcement only; it does not establish source provenance or reproducibility.

### P1 — Xray runtime source/release identity is established; reproducibility and native SBOM remain partial

The checked-in AAR now matches byte-for-byte by SHA-256 the official `2dust/AndroidLibXrayLite v26.10.21` release asset. The tag resolves to source commit `76a6e2172210613fcb4aa32b6de55bcd9452ce43`, and that source pins Xray-core commit `1b1647cd9ddf0abc34b981d4611fc03bcac1ca74`. The upstream release build run succeeded and its log records Go 1.27.3, Android SDK 37 / Build Tools 37, NDK 29.0.14206865, Android API 24 binding, and the gomobile build flags. Details and links are in `docs/XRAY_RUNTIME_PROVENANCE.md`.

The upstream workflow still installs gomobile via `@latest` and downloads GeoIP/geosite assets without fixed content hashes, so a byte-identical rebuild has not been demonstrated. The app's Gradle CycloneDX SBOM also does not enumerate every statically linked Go module inside the AAR. Source/release identity is VERIFIED; reproducibility attestation and a native Go SBOM remain PARTIAL / NOT VERIFIED.

### P1 — Physical-device and OEM coverage remains outstanding

The current workflow defines a Pixel 4 / API 35 x86_64 emulator UI smoke job for pull requests. It does not establish behavior on physical Pixel, Samsung, Xiaomi/Redmi, or a fourth OEM, nor battery-management behavior under OEM customizations.

**Required evidence:** execute the acceptance matrix on physical devices and record Android version, OEM, network type, Always-on/Lockdown status, battery restrictions, IPv4/IPv6 behavior, DNS results, handover and process-restart outcomes. Mark unavailable devices UNVERIFIED.

### P1 — API response handling is now bounded and strict

The account API client previously read both normal and refresh-token responses with unbounded `readText()`, and malformed non-empty successful responses could be converted into a generic JSON object containing raw text. This branch adds a 2 MiB response limit for success and error bodies, keeps the documented JSON-array wrapper behavior, preserves empty-body compatibility for no-content responses, and rejects malformed non-empty successful JSON rather than allowing callers to interpret it as an empty/default response. A dedicated unit-test suite covers size boundaries and parser behavior. Authenticated API and refresh-token requests also disable automatic redirects; unexpected 3xx responses are rejected instead of following a chain while credentials are present.

## Additional areas requiring dedicated evidence

- API request/response contract and account-switch isolation against the live production backend.
- Secure storage migration and Android Keystore recovery across upgrades and account changes.
- YooKassa/CryptoBot reconciliation, duplicate callback handling and idempotent activation.
- App update redirect policy, metadata authenticity, download interruption and install handoff on supported Android versions.
- Full accessibility, large-font, TalkBack and UI screenshot regression review.
- Cold-start, CPU, memory, battery and long-session profiling on representative devices.

## Evidence available at review time

- `main` latest commit: `be68398dc428afdf3075b19b64da9481248abb6c`.
- Android checks for that commit: GitHub Actions run [46898567979](https://github.com/Brof14/ByMeVPN-app/actions/runs/46898567979), reported `success`.
- Signed release workflow for that commit: run [46898567957](https://github.com/Brof14/ByMeVPN-app/actions/runs/46898567957), reported `success`.
- Latest published release observed during review: `v1.0.60`, published 2026-12-02.
- The above are baseline results, not test results for this hardening branch. Branch-specific results must be taken from its PR checks after GitHub Actions completes.

## Release sign-off rule

Do not claim 100/100 while any P0 item above remains open. Do not label Google Play subscriptions commercially ready before verified Billing support exists. Do not label the native runtime fully reproducible or fully SBOM-covered until gomobile and generated assets are pinned, the AAR is independently reproduced, and native Go dependencies are inventoried.


## 2026-12-02 — Separate-UID TUN integration coverage

A debug-only test action in the real `ByMeVpnService` uses the same production TUN builder, routing, DNS, split-tunnel settings, and IPv4/IPv6 default routes. A separately installed `com.bymevpn.trafficprobe` application runs under a different Android UID and sends ordinary TCP/UDP packets plus UDP/53 and TCP/53 DNS traffic; it never uses SOCKS and never calls `VpnService.protect()`. Instrumentation verifies the UIDs differ, counts packet headers read from the actual ByMeVpnService TUN descriptor, verifies TCP cannot complete while the test mode intentionally drops packets, and confirms TUN capture stops after disconnect. CI uploads the JSON packet report and connected Android test output.

**Scope limit:** this is a real Android `VpnService`/TUN/kernel-routing test of the production service and its fail-closed behavior. It does not forward packets through the production Xray core or prove successful VPN egress/public IP. Those require a controlled, reachable Xray server endpoint and remain a P0 acceptance requirement. Physical OEM and radio handover tests remain UNVERIFIED.

## 2026-12-02 — Google Play AAB publication gate

Because Google Play Billing and backend purchase-token verification are not implemented, CI and the version-bump release workflow now build and publish direct-install APKs only. The Play build type remains available for future development, but an AAB is not built or published as a commercial artifact until Billing Library, server verification, account binding, acknowledgement, restore and subscription lifecycle handling exist.


## 2026-12-03 — Native Xray upstream release match

The checked-in `libv2ray.aar` SHA-256 now matches the official `2dust/AndroidLibXrayLite v26.10.21` release asset exactly. The source tag and commit, Xray-core dependency commit, Go module versions, and historical upstream CI toolchain are recorded in [`docs/XRAY_RUNTIME_PROVENANCE.md`](XRAY_RUNTIME_PROVENANCE.md). The source/release identity is no longer an unknown.

A deterministic rebuild is still outstanding because upstream CI installs gomobile from `@latest` and generates GeoIP/geosite assets from moving upstream URLs. The app-level CycloneDX SBOM does not enumerate all statically linked Go modules. The current AAR is retained unchanged and its SHA-256 remains required by CI.

## 2026-12-04 — Separate-UID TUN integration pass and release workflow corrections

PR run [47280958862](https://github.com/Brof14/ByMeVPN-app/actions/runs/47280958862) completed successfully for commit `c591aec5be8393018abb095620bef6b2696a935d`. Build/unit tests, debug and side-by-side APK builds, native AAR fingerprint verification, Android emulator UI/instrumentation tests, and the app-store compliance audit passed. The signed production build was skipped because this was not a signed-release dispatch.

The instrumentation report is available as [android-vpn-tun-integration-evidence](https://github.com/Brof14/ByMeVPN-app/actions/runs/47280958862/artifacts/15816252452). Results: probe UID `10209`, VPN owner UID `10210`, distinct UIDs; `46` packets observed (`37` IPv4, `9` IPv6, `25` TCP, `15` UDP); DNS packets included IPv4 TCP/53 `2`, IPv4 UDP/53 `1`, IPv6 UDP/53 `1`; separate-UID Cloudflare TCP packets included IPv4 `2` and IPv6 `2`. Before the probe opened sockets, its default route was `tun0`; IPv4 TCP succeeded without VPN and failed while the debug TUN dropped packets. After disconnect, the route returned to `wlan0` and IPv4 TCP succeeded again.

**Explicit limitations:** baseline IPv6 TCP did not work without VPN, so IPv6 fail-closed is not established by this run. The debug test intentionally drops TUN traffic and never starts Xray; production Xray forwarding/public egress, live DNS leak resistance, dual-stack operation, and physical OEM/network-handover behavior remain open.

The Android release workflows received shell-escaping fixes: the manual direct-APK fallback checksum now prints a real newline, and the main workflow's certificate fingerprint extraction and signed-entitlement PEM writing use correct shell escapes. These changes passed the follow-up workflow run [47282399810](https://github.com/Brof14/ByMeVPN-app/actions/runs/47282399810). The optional debug signing check verifies a SHA-256 certificate fingerprint; it does not claim to verify a Google OAuth SHA-1 registration.


## 2026-12-04 — Route-readiness follow-up validated

The latest hardening commit `ec6dde4db2457764ff4515e59bb7a68d33507e42` passed [PR workflow run 47282399810](https://github.com/Brof14/ByMeVPN-app/actions/runs/47282399810): build/unit tests, debug and side-by-side APK builds, emulator UI/instrumentation, native AAR integrity, and app-store compliance succeeded. The signed production build was skipped because this was a normal PR run, not a signed-release dispatch.

The report artifact [android-vpn-tun-integration-evidence](https://github.com/Brof14/ByMeVPN-app/actions/runs/47282399810/artifacts/15815743725) records `passed=true`, probe UID `10209`, VPN owner UID `10210`, and `32` packets (`23` IPv4, `9` IPv6, `11` TCP, `15` UDP). DNS packet counters: IPv4 TCP/53 `2`, IPv4 UDP/53 `1`, IPv6 UDP/53 `1`; separate-UID TCP destination counters: IPv4 `2`, IPv6 `2`. Crucially, `baselineNetworkReadyBeforeProbe=true`, `connectedNetworkReadyBeforeProbe=true`, `connectedNetworkInterfaceBeforeProbe=tun0`, and `postDisconnectNetworkReadyBeforeProbe=true` with `postDisconnectNetworkInterface=wlan0`. IPv4 TCP passed on the physical network, failed while the debug TUN dropped packets, and passed again after disconnect.

The emulator still has no working IPv6 TCP baseline (`baselineIpv6TcpConnectedWithoutVpn=false`), so `ipv6FailClosedVerified=false`. This remains an explicit open gate, as do Xray public egress, live DNS leak validation, production key pairing, Play Billing, reproducible native build provenance, and physical-device/OEM testing.

## 2026-12-04 — Final PR-head CI and compliance review

Final documentation head `6829f534b461f29f1d08665fbcaee6d324717917` passed [PR workflow run 47283667516](https://github.com/Brof14/ByMeVPN-app/actions/runs/47283667516). The build job completed successfully, including unit tests, debug APK, instrumentation APK, traffic-probe APK, CycloneDX SBOM, native AAR SHA-256 verification, debug APK signing and side-by-side APK. The emulator job completed **7 tests, 0 failures, 0 skipped** (five UI smoke cases, one separate-UID TUN integration test and one native Xray runtime initialization test). The app-store compliance scan completed successfully. The production signed-build job was **skipped** because this was a normal pull-request run, not a signed-release dispatch.

The final [TUN evidence artifact](https://github.com/Brof14/ByMeVPN-app/actions/runs/47283667516/artifacts/15816782826) records `passed=true`, probe UID `10209`, VPN owner UID `10210`, and `70` packets from the real service TUN (`61` IPv4, `9` IPv6, `26` TCP, `38` UDP). DNS counters: IPv4 TCP/53 `2`, IPv4 UDP/53 `5`, IPv6 UDP/53 `1`. The probe confirmed `tun0` as its default interface before opening sockets and `wlan0` before post-disconnect probing. IPv4 TCP worked on the physical network, failed while the debug TUN intentionally dropped packets, and worked again after disconnect. Baseline IPv6 TCP did not work without VPN; the report therefore correctly records `ipv6FailClosedVerified=false`. TUN packet capture remains proof of kernel routing into TUN, not Xray forwarding, public exit identity, DNS resolution or DNS leak resistance.

### App-store compliance scan: findings, not a blanket clearance

The compliance artifact [app-store-compliance-report](https://github.com/Brof14/ByMeVPN-app/actions/runs/47283667516/artifacts/15817111073) reports **0 critical, 2 high and 2 medium findings**. The job's successful status means the dated rule pack ran to completion; it does not mean every warning is closed. The rule pack contains 117 dated sources, two of which were last verified more than 60 days before this run. The report is a dated code/configuration scan, not a live legal assessment or manual Play Console review.

1. **High — Google Play developer account type.** Google Play's current requirements explicitly include apps approved to use `VpnService` among apps that must use an **Organization** developer account. Organization registration requires a D-U-N-S number and consistent Dun & Bradstreet details. This is an external Google Play publishing gate; it does not prevent independent direct-APK distribution. Verify the actual Play Console account type before any Play submission. See [Play Console Requirements](https://support.google.com/googleplay/android-developer/answer/10788890) and [Choose a developer account type](https://support.google.com/googleplay/android-developer/answer/13634885).
2. **High — custom-scheme deep links.** The app registers `bymevpn://sub`, `bymevpn://login` and `bymevpn://payment` as browsable custom-scheme handlers. Manual source review found that the login handoff carries only the explicit `auth=telegram` selector and creates a fresh server-side session; the payment callback checks the locally stored invoice with the backend and refreshes authoritative subscription state instead of trusting URI plan/price fields. The external subscription path is more sensitive: `bymevpn://sub?url=...` may carry a subscription URL with embedded credentials. The app asks the user to confirm import and displays a source warning, but another installed app can register the same custom scheme and may be offered the link. Treat this as an open link-hijacking risk. For first-party login/payment links, migrate to HTTPS Android App Links on a domain controlled by ByMeVPN and publish a correctly signed `/.well-known/assetlinks.json`; for generic third-party imports, prefer an explicit Android share/chooser flow rather than pretending a foreign URL can be verified as a first-party App Link. See [About Android App Links](https://developer.android.com/training/app-links/about).
3. **Medium — Restore Credentials.** The app supports account sign-in but has no zero-tap cross-device restoration. Google Play's technical-quality requirement is scheduled from **April 2027**. A correct implementation requires client Credential Manager work and server-side restore-key/WebAuthn verification and revocation; it is not a client-only toggle. Track this as a future Play release gate. See [Play Console technical quality requirements](https://support.google.com/googleplay/android-developer/answer/17492799) and [Restore Credentials implementation](https://developer.android.com/identity/sign-in/restore-credentials-implementation).
4. **Medium — 12-testers rule.** Google's 12 opted-in testers for 14 continuous days rule applies to newly created **personal** developer accounts (created after 13 November 2023). Because a VPN app using `VpnService` is required to use an organization account for Google Play, do not treat this as the organization-account path's primary blocker. If the actual account is personal, resolve the account-type requirement first. See [App testing requirements for new personal developer accounts](https://support.google.com/googleplay/android-developer/answer/14151465).

**Direct APK distribution also has a forward-looking account requirement:** Android developer verification protections began in selected markets on 30 September 2026 and are planned to expand globally in 2027. ByMeVPN's non-Play distribution path should be prepared for app/package registration and account verification through the Android Developer Console. See [Android developer verification](https://developer.android.com/developer-verification) and [2027 expansion announcement](https://developer.android.com/blog/posts/android-developer-verification-2027).

**Manual review remains unattested:** the static scan cannot prove a working reviewer/demo account, live backend, accurate privacy/Data safety disclosures, app-review notes and screenshots, end-to-end account deletion, or reviewer-accessible payment flow. Complete the app-review checklist on the actual release candidate.

The final release disposition remains **NOT APPROVED for unconditional production sign-off**. Xray public egress, live DNS/IPv6 leak tests, production entitlement key pairing, Play billing, the custom-scheme risk, organization account identity, Restore Credentials roadmap and physical OEM validation remain separate gates.

## 2026-12-04 — Final hardening-branch rerun

The final code-and-docs PR head before this evidence addendum, `5ae8388be45c21a70048e2c38d9219cb93030463`, passed [PR workflow run 47285312566](https://github.com/Brof14/ByMeVPN-app/actions/runs/47285312566). All required jobs passed: build, Android emulator UI/instrumentation, and app-store compliance scan. Emulator XML confirms **7 tests, 0 failures, 0 errors, 0 skipped**: five UI smoke cases, `VpnTunTrafficIntegrationTest.directTcpUdpDnsAndIpv6TrafficFromSeparateUidEntersTunAndDoesNotBypass`, and `XrayNativeCoreSmokeTest.nativeXrayRuntimeAndAssetsInitializeOnEmulator`. Unit tests, standard and side-by-side APK builds, instrumentation APK, traffic-probe APK, CycloneDX SBOM, native AAR SHA-256 integrity and debug APK signing all succeeded. The signed production build was skipped because this was a normal PR run.

Final TUN artifact: [android-vpn-tun-integration-evidence](https://github.com/Brof14/ByMeVPN-app/actions/runs/47285312566/artifacts/15818086394). It records `passed=true`, probe UID `10209`, VPN owner UID `10210`, distinct UIDs, and `47` packets from the service TUN (`38` IPv4, `9` IPv6, `24` TCP, `17` UDP). DNS counters: IPv4 TCP/53 `2`, IPv4 UDP/53 `1`, IPv6 UDP/53 `1`. The probe confirmed the physical route was ready before baseline requests, `tun0` was the VPN default route before connected probes, and `wlan0` was restored before post-disconnect probing. IPv4 TCP succeeded without VPN, failed while the debug TUN deliberately dropped packets, and succeeded again after disconnect. Baseline IPv6 TCP was unavailable; `ipv6FailClosedVerified=false` remains an explicit open gate.

The compliance artifact [android-app-store-compliance-report](https://github.com/Brof14/ByMeVPN-app/actions/runs/47285312566/artifacts/15817289246) completed with `critical=0 high=2 medium=2`. The two HIGH findings are (1) the Organization developer account/D-U-N-S requirement for Google Play VPN apps and (2) custom scheme deep links without verified App Links. The two MEDIUM findings concern Restore Credentials (April 2027 Play technical-quality requirement) and the 12-tester rule for new personal accounts. The scan is a dated code/configuration review, not manual Google Play review. Distribution-specific and region-specific deadline warnings are not equivalent to code findings; assess them against the markets and stores actually served.

**Disposition remains NOT APPROVED for unconditional production sign-off.** Xray public egress, live DNS/IPv6 leak tests, deployed entitlement key pairing, Google Play Billing, secure first-party App Links, Play organization account, direct-distribution developer verification, reviewer/demo flow and physical OEM validation remain open.


## CI supply-chain pin — app-store compliance

The Android compliance job no longer clones the rule pack's moving default branch. It fetches the published v2.5.7 release commit `f6cb4a7de70c08f76599d7fe1536b8597481343a`, checks out the exact SHA, verifies `CITATION.cff` contains `version: 2.5.7`, and verifies the guard script exists before executing it. Updating the rule pack is now an explicit reviewed change to this pinned SHA and expected version, not a silent third-party HEAD update.
