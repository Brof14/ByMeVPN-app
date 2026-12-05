# Native VPN runtime provenance

The Android build includes `app/libs/libv2ray.aar` as a checked-in binary.

- Archive SHA-256: `e56ec3b06485fe7b37af26948673951edf719c50d6bbc618b8539045952adde4`.
- The archive contains JNI libraries for `armeabi-v7a`, `arm64-v8a`, `x86`, and `x86_64`.
- The most recent commit changing the archive in the repository history is `d7715aed411add344ab9110c8da938f431a0f156`.
- The repository history identifies an earlier restore in `a419a78aa5983096ae055398cd82dc8fa27049f0`.

The available repository history does not establish the upstream source revision, build inputs, toolchain, or a complete dependency inventory for this binary. Embedded version-like strings are not proof of provenance. This record is an integrity fingerprint, not a verified SBOM or a reproducible-build attestation. Those require the original build source and dependency metadata.


## Runtime feature verification status (2026-12-05)

The checked-in archive can be identified by the SHA-256 fingerprint above, but this
repository snapshot does **not** contain a trustworthy upstream Xray-core version,
source revision, build manifest, or hashes/revision metadata for the embedded
`geoip.dat` and `geosite.dat` files. The JNI library strings and
`Libv2ray.checkVersionX()` runtime value have not been independently captured.
Consequently, the exact Xray version and geo-database revisions remain **unknown**.

The following runtime compatibility points must not be treated as verified from the
AAR fingerprint alone:

- XHTTP `xmux` settings, including `hKeepAlivePeriod`.
- `geosite:category-ads-all`, `geosite:instagram`, `geosite:facebook`, and
  `geosite:category-ru` availability in the bundled domain database.
- `geoip:ru` availability and database freshness.

The Android configuration generator and unit tests can validate JSON shape and rule
ordering, but only native initialization/connection smoke tests against this exact
AAR can prove that the embedded core accepts the configuration. Record the runtime
version returned by `Libv2ray.checkVersionX()`, extract the two data files from the
AAR, and record their SHA-256 fingerprints before marking this verification complete.
