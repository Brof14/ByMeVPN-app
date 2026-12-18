# ByMeVPN 0.0.19 — Android 81

## Winter artwork

- Removed unused AI Studio media files from the repository.
- Rebuilt the Santa, sleigh and three-reindeer convoy as original Compose Canvas vector artwork.
- Reindeer lead and pull the sleigh; Santa sits behind them and holds the reins.
- The greeting is a trailing banner attached to the sleigh and moves with the convoy.
- The flyby starts about once every 30 seconds while the app is resumed and stops in the background.

## Home screen

- The home screen uses a fixed viewport and does not vertically scroll.
- Reduced the reserved height for the winter flyby to give the connection controls more room.

## Purchases

- Retained direct YooKassa checkout inside the app for all main subscription periods (1, 3, 6 and 12 months) and device limits (2, 5 and 10).
- Retained in-app allowlist package checkout: 10 GB / 39 ₽, 20 GB / 69 ₽, 50 GB / 139 ₽ and 100 GB / 249 ₽.
- No purchase flow opens Telegram. Purchase availability is controlled by the companion API and requires `MOBILE_V2_WEBHOOK_GUARD_ENABLED=1`.
- Google Play build remains checkout-disabled; external checkout is limited to direct distribution.

## Compatibility

- VPN protocol, routing, DNS, MTU and server selection behavior are unchanged.
