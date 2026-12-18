# ByMeVPN 0.0.18 — Android 80

## Purchases directly in the app

- YooKassa checkout is available in the Android app for all main subscription plans: 1, 3, 6 and 12 months, with 2, 5 or 10 devices.
- The introductory offer is 7 days for 10 ₽. YooKassa auto-renewal at 119 ₽ per following 30 days is enabled only after a separate, explicit consent.
- Allowlist traffic packages can be purchased in the app: 10 GB for 39 ₽, 20 GB for 69 ₽, 50 GB for 139 ₽ and 100 GB for 249 ₽. An active main subscription is required.
- The app uses direct YooKassa checkout. It does not send the user to Telegram or CryptoBot to complete a purchase. Existing Telegram bot payment options remain unchanged.

## Winter animation

- Replaced the old flyby with a hand-drawn vector convoy: three reindeer lead and pull the sleigh, Santa holds the reins, and the greeting travels behind the entire convoy.
- The animation appears approximately once every 30 seconds while the app is in the foreground. It stops when the app is backgrounded.
- The artwork scales to fit narrow phone screens.

## Home screen

- Removed vertical scrolling from every main-screen state.
- VPN protocols and routing behavior were not changed.

## Server requirement

The companion backend from Brof14/ByMeVPN_bot main must be deployed, with MOBILE_V2_WEBHOOK_GUARD_ENABLED=1, before the in-app paid trial and allowlist checkout endpoints are available in production.
