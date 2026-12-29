# Changelog

## 0.0.28 — 2026-12-29

- Replaced reliance on unpinned GeoIP/GeoSite data inside the native AAR with app-owned routing databases from Loyalsoldier release `202612290344`, verified by SHA-256 during Android asset builds.
- Refresh the runtime GeoIP/GeoSite files before initializing Xray, preventing stale app-private copies from surviving updates.
- Route Russian country-code domains, GeoSite entries, explicit financial API hosts and Russian destination IP ranges directly; use Xray `IPOnDemand` so GeoIP fallback is evaluated before the proxy catch-all.
- Keep Meta domain exceptions ahead of Russian direct rules; ad and optional QUIC blocking remain after explicit routing exceptions.

## 0.0.27 — 2026-12-26

- Prewarm the native Xray runtime immediately after Android VPN permission is granted.
- Reuse a fresh cached VPN endpoint for eligible reconnects instead of waiting for a redundant server-list request; preserve first-device entitlement bootstrap.
- Keep optional secondary balancer endpoints off the connection critical path.
- Run automatic latency probes only while disconnected and cancel them when the user starts connecting.
- Separate email OTP connect and response timeouts to accommodate SMTP delivery without a long TCP connection timeout.


## 0.0.25 — 2026-12-22

- Fixed VPN startup checks: verify a successful SOCKS5 remote TCP connection instead of requiring a third-party TLS handshake and HTTP response.
- Added bounded startup retries for the native SOCKS listener and initial least-latency observations.
- Prevented incomplete or invalid secondary server configs from breaking the automatic least-latency pool.
- Added native Xray SOCKS5 listener smoke coverage.

## 0.0.24 — 2026-12-20

- Rebuilt the authentication screen to match the supplied ByMeVPN reference: holiday lights, the shield with a Santa hat, a compact wordmark, side-by-side Google and Telegram buttons, email input and cyan-to-green primary action.
- Kept the existing email-code verification, Telegram session confirmation and Google sign-in flows.
- Increased the Android HTTP timeout for email-code requests and resends to 35 seconds to accommodate the backend's SMTP delivery step.
- Replaced outdated project documentation with current architecture, authentication, build and release guides.

## 0.0.23

- Passwordless email OTP and Telegram-linked account recovery.
- Direct signed ARM64 APK release pipeline.
- See Git history for earlier changes.
