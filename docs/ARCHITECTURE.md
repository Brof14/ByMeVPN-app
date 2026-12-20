# Architecture

## Runtime

The app is a native Android application:

- Kotlin and Jetpack Compose for application logic and UI.
- AndroidX Navigation and lifecycle libraries for navigation and lifecycle-aware behavior.
- Android `VpnService` for the tunnel lifecycle.
- The checked-in `app/libs/libv2ray.aar` dependency provides the native Xray runtime.
- The ByMeVPN HTTPS API is the source of truth for accounts, subscriptions, devices, plans and server configuration.

## Main components

`MainActivity.kt` initializes app state and owns the top-level navigation.

`screens/` contains user-facing Compose screens. The sign-in and registration routes share `EmailOtpAuthContent`, which uses email OTP, Google identity sign-in and the Telegram session flow.

`components/` contains reusable interface elements, icons, dialogs and shared buttons. The authentication header artwork is drawn locally in Compose and does not require network access.

`data/AccountRepository.kt` coordinates authentication state and account-level data. `data/api/ByMeApiClient.kt` owns HTTPS requests and response parsing. Authentication tokens are persisted through `data/storage/SecureTokenStorage.kt`.

`vpn/` owns VPN connection state, Android service lifecycle, reconnect behavior and the Xray bridge. The Xray runtime is not interchangeable with the Android VPN service: a successful API check alone does not mean the tunnel is carrying user traffic.

## Backend boundary

The mobile app calls `https://bymevpn.duckdns.org/api/v1`. Email code generation, code storage, rate limiting and SMTP delivery are backend responsibilities. The Android app must not contain SMTP credentials or generate authentication codes locally.

## Important invariants

- The backend is authoritative for account identity, subscription status, device limits, prices and payment state.
- Telegram identity must not be silently remapped to an email or Google identity.
- A missing or unverified subscription expiry is not a confirmed active subscription.
- A connected UI state is not independent proof of public internet egress or leak-free DNS/IPv6 routing.
- Release builds require the real bundled `libv2ray.aar`; stub runtime builds are for development only.
