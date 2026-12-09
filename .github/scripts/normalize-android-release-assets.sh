#!/usr/bin/env bash
set -euo pipefail

REPO="Brof14/ByMeVPN-app"
MIGRATIONS=(
  "v1.0.64|1.0.64|a33dcc3b923c88a422e383ade0f57cac95f55b8c61ad14fcc56514241eb40989"
  "v1.0.65|1.0.65|f18190d3a4a5e0bb1bb11c1f7c577c26f196ceaf0f0b8b1cdffbd924e774045d"
)

command -v gh >/dev/null
command -v curl >/dev/null
command -v jq >/dev/null
command -v sha256sum >/dev/null
gh auth status

for spec in "${MIGRATIONS[@]}"; do
  IFS='|' read -r tag version expected_sha <<< "$spec"
  echo "::group::Normalize $tag to one ByMeVPN.apk"

  workdir="$(mktemp -d "${RUNNER_TEMP:-/tmp}/bymevpn-normalize.XXXXXX")"
  cleanup() { rm -rf "$workdir"; }
  trap cleanup EXIT

  assets_json="$(gh api "repos/$REPO/releases/tags/$tag")"
  source_name="$(printf '%s' "$assets_json" | jq -r --arg legacy_name "ByMeVPN-$version-arm64-v8a.apk" '
    if any(.assets[]; .name == "ByMeVPN.apk")
    then "ByMeVPN.apk"
    else $legacy_name
    end
  ')"
  source_url="$(printf '%s' "$assets_json" | jq -r --arg name "$source_name" '.assets[] | select(.name == $name) | .browser_download_url')"

  test -n "$source_url" && test "$source_url" != "null"
  echo "Downloading source installer: $source_name"
  curl --fail --location --retry 3 --retry-all-errors --silent --show-error \
    "$source_url" -o "$workdir/$source_name"

  actual_sha="$(sha256sum "$workdir/$source_name" | cut -d ' ' -f 1)"
  echo "Source SHA-256: $actual_sha"
  test "$actual_sha" = "$expected_sha"

  if [ "$source_name" != "ByMeVPN.apk" ]; then
    cp "$workdir/$source_name" "$workdir/ByMeVPN.apk"
  fi

  echo "Downloading non-APK release assets"
  while IFS=$'\t' read -r asset_name asset_url; do
    [ -n "$asset_name" ] || continue
    case "$asset_name" in
      "$source_name"|ByMeVPN.apk|SHA256SUMS.txt|*.apk) continue ;;
    esac
    case "$asset_name" in
      */*|"") echo "Unsafe release asset name: $asset_name" >&2; exit 1 ;;
    esac
    curl --fail --location --retry 3 --retry-all-errors --silent --show-error \
      "$asset_url" -o "$workdir/$asset_name"
  done < <(printf '%s' "$assets_json" | jq -r '.assets[] | [.name, .browser_download_url] | @tsv')

  test -s "$workdir/update.json"
  export APK_SHA="$actual_sha"
  export APK_URL="https://github.com/$REPO/releases/download/$tag/ByMeVPN.apk"
  export MANIFEST_PATH="$workdir/update.json"

  python3 - <<'PY'
import json
import os
from pathlib import Path

path = Path(os.environ["MANIFEST_PATH"])
manifest = json.loads(path.read_text(encoding="utf-8"))
asset = {
    "download_url": os.environ["APK_URL"],
    "sha256": os.environ["APK_SHA"],
}
manifest["download_url"] = asset["download_url"]
manifest["sha256"] = asset["sha256"]
manifest["abi_downloads"] = {"arm64-v8a": asset}
path.write_text(
    json.dumps(manifest, ensure_ascii=False, separators=(",", ":")) + "\n",
    encoding="utf-8",
)
PY

  (
    cd "$workdir"
    find . -maxdepth 1 -type f ! -name 'SHA256SUMS.txt' -printf '%f\n' |
      LC_ALL=C sort |
      while IFS= read -r file; do
        sha256sum -- "$file"
      done
  ) > "$workdir/SHA256SUMS.txt"
  (cd "$workdir" && sha256sum -c SHA256SUMS.txt)

  echo "Uploading verified replacement installer"
  gh release upload "$tag" "$workdir/ByMeVPN.apk" --clobber

  # Verify the uploaded replacement before touching any existing installer assets.
  uploaded_json="$(gh api "repos/$REPO/releases/tags/$tag")"
  uploaded_digest="$(printf '%s' "$uploaded_json" | jq -r '.assets[] | select(.name == "ByMeVPN.apk") | .digest')"
  test "$uploaded_digest" = "sha256:$expected_sha"

  # Publish the matching update manifest and portable checksums before deleting old APKs.
  gh release upload "$tag" "$workdir/update.json" "$workdir/SHA256SUMS.txt" --clobber

  mapfile -t old_apks < <(
    gh release view "$tag" --json assets --jq \
      '.assets[].name | select(endswith(".apk")) | select(. != "ByMeVPN.apk")'
  )
  for old_apk in "${old_apks[@]}"; do
    echo "Removing obsolete installer asset: $old_apk"
    gh release delete-asset "$tag" "$old_apk" --yes
  done

  final_json="$(gh api "repos/$REPO/releases/tags/$tag")"
  apk_names="$(printf '%s' "$final_json" | jq -r '[.assets[].name | select(endswith(".apk"))] | join(",")')"
  final_digest="$(printf '%s' "$final_json" | jq -r '.assets[] | select(.name == "ByMeVPN.apk") | .digest')"

  test "$apk_names" = "ByMeVPN.apk"
  test "$final_digest" = "sha256:$expected_sha"

  remote_manifest="$workdir/update.remote.json"
  curl --fail --location --retry 3 --retry-all-errors --silent --show-error \
    "https://github.com/$REPO/releases/download/$tag/update.json" -o "$remote_manifest"
  export REMOTE_MANIFEST="$remote_manifest"
  python3 - <<'PY'
import json
import os
from pathlib import Path

manifest = json.loads(Path(os.environ["REMOTE_MANIFEST"]).read_text(encoding="utf-8"))
assert manifest["download_url"] == os.environ["APK_URL"]
assert manifest["sha256"] == os.environ["APK_SHA"]
assert list(manifest["abi_downloads"]) == ["arm64-v8a"]
PY
  echo "Verified $tag: exactly one APK, SHA-256 unchanged, update manifest ARM64-only"
  echo "::endgroup::"

  cleanup
  trap - EXIT
done
