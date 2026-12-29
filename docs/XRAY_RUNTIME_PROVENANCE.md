# Native VPN runtime provenance

## Identified upstream artifact

The checked-in `app/libs/libv2ray.aar` is byte-identical by SHA-256 to the official
`libv2ray.aar` asset published by `2dust/AndroidLibXrayLite` release
`v26.10.21`.

- Local SHA-256: `e56ec3b06485fe7b37af26948673951edf719c50d6bbc618b8539045952adde4`.
- Upstream release asset: https://github.com/2dust/AndroidLibXrayLite/releases/download/v26.10.21/libv2ray.aar
- Upstream release page: https://github.com/2dust/AndroidLibXrayLite/releases/tag/v26.10.21
- Release publication date: 2026-10-22.
- Release asset size: 59,954,240 bytes.
- GitHub release metadata reports the same `sha256:e56ec3b06485fe7b37af26948673951edf719c50d6bbc618b8539045952adde4` digest.
- The annotated source tag `v26.10.21` resolves to `76a6e2172210613fcb4aa32b6de55bcd9452ce43`.
- The tagged upstream `go.mod` pins `github.com/xtls/xray-core` to
  `v1.260327.1-0.20261021115930-1b1647cd9ddf`, resolving to Xray-core commit
  `1b1647cd9ddf0abc34b981d4611fc03bcac1ca74`.
- The same upstream source reports `Lib v40` from `Libv2ray.checkVersionX()`.
- JNI ABIs: `armeabi-v7a`, `arm64-v8a`, `x86`, and `x86_64`.

The artifact identity above is verified by matching the repository's recorded local
SHA-256 with the digest and size in the official GitHub release metadata. The
AAR bytes were not unpacked in this editing session; this is not a new binary
inspection or a native runtime execution.

## GeoIP and GeoSite database provenance

The upstream tag's `gen_assets.sh` downloads:

- `geoip.dat` from
  `https://github.com/Loyalsoldier/v2ray-rules-dat/releases/latest/download/geoip.dat`
- `geosite.dat` from
  `https://github.com/Loyalsoldier/v2ray-rules-dat/releases/latest/download/geosite.dat`

The download uses the mutable `latest` alias. The release tag does not pin a
Loyalsoldier commit or release tag, and the historical upstream build log/release
metadata does not record the downloaded asset hashes. Therefore the exact
GeoIP/GeoSite database release, revision, generation date, and SHA-256 values
inside this AAR are **not established**. Do not infer them from the AndroidLib
release date.

## App-owned, pinned routing databases

ByMeVPN 0.0.28 packages current routing data separately from the native AAR.
The build pins the official Loyalsoldier `v2ray-rules-dat` release
`202612290344` (2026-12-29) and verifies both files before Android asset
merging:

| Packaged APK asset | Upstream file | SHA-256 |
| --- | --- | --- |
| `bymevpn-geoip.dat` | `geoip.dat` | `ee2eef2e340ee28729eb2a81929e20fc4662a98151f893f1a04bf4b275606ffc` |
| `bymevpn-geosite.dat` | `geosite.dat` | `ec84273c9e8512618f0d0afd3b582034b35748b64d903990ba48eb7e9af694dd` |

Gradle downloads from the immutable release-tag URL, with jsDelivr as a
fallback, and rejects any asset whose SHA-256 does not match the pinned value.
The APK asset names are intentionally prefixed to avoid collisions with the
same-named files inside `libv2ray.aar`. Before native Xray initialization,
`XrayVpnEngine` copies these packaged files to the runtime names
`geoip.dat` and `geosite.dat`, replacing any old app-private copies on every
new process start. The unknown databases embedded in the AAR therefore do not
control routing when the app-owned assets are present.

## Feature compatibility

The pinned Xray-core source revision includes the XHTTP `XmuxConfig` schema.
The field `hKeepAlivePeriod` is a first-class member of `xhttpSettings.xmux`,
not a member of the arbitrary `extra` object. The Android generator now writes
the mobile default at that schema location while retaining server-supplied
`extra` values.

The pinned Xray-core revision contains the routing balancer's `leastPing`
strategy and the `burstObservatory` implementation. ByMeVPN uses prefix-tagged
candidate outbounds, a `leastPing` balancer, a deterministic fallback outbound,
and a 15-second burst-observation interval with one sample and a 3-second timeout.
The balancer selects a preferred outbound for new flows; it cannot move an
already-established TCP/TLS flow to another node.

An Android emulator instrumentation test against the exact checked-in AAR
now starts the native core with all of the following generated configurations:

- A multi-outbound TCP Reality pool using `leastPing` + `burstObservatory`.
- A multi-outbound XHTTP pool with `xmux.hKeepAlivePeriod: 30` and
  `leastPing` + `burstObservatory`.
- A single-country outbound without an unnecessary balancer.

The smoke test ran on Android Emulator API 35 in GitHub Actions run
`47555667491` for ByMeVPN commit
`f37e8484c320a385cd6e365ac0b514bc4363433f`: all 7 instrumentation tests
passed, with 0 skipped and 0 failed. This verifies native configuration startup,
not live egress, live failover or DNS leak behaviour.

The following still require independent verification:

- Live DNS and routing behaviour on physical Android devices, including
  Wi-Fi, LTE/4G, dual-stack, IPv6-only networks, captive portals and
  bank-app endpoints that may use third-party infrastructure.
- End-to-end split-DNS leak behaviour on Wi-Fi, LTE/4G, dual-stack and IPv6-only
  networks.

JSON unit tests validate generation, field placement and routing precedence.
The Android native smoke test additionally checks the exact packaged database
hashes and starts the native core with the generated routing rules; it still
does not prove live egress or DNS leak behaviour on a physical device.

## Reproducibility limits

The source release and binary identity are tied to the exact upstream tag and
Xray-core commit above. A byte-for-byte rebuild from that source has not been
performed. The upstream build downloads GeoIP/GeoSite data from mutable
`latest` URLs and installs `gomobile` using an unpinned `latest` revision.
The Go module graph is pinned by the tagged `go.mod` and `go.sum`, but the
entire build and embedded geo-data are not fully reproducible from the tag alone.

The Android Gradle SBOM does not enumerate every Go package statically linked
inside `libv2ray.aar`; an exhaustive native Go SBOM remains outside the current
evidence.

**Disposition:** upstream release identity, Xray-core dependency revision,
AAR integrity fingerprint, app-owned GeoIP/GeoSite release hashes and native
startup of generated routing configurations are independently recorded.
Real-world bank-app connectivity, live egress, live DNS/IPv6 leak behaviour and
network-specific failover still require physical-device testing.
