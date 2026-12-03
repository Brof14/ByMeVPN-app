#!/usr/bin/env bash
set +e

mkdir -p vpn-integration-artifacts

gradle :trafficprobe:installDebug --no-daemon
install_status=$?

test_status=0
if [[ "$install_status" -eq 0 ]]; then
  gradle :app:connectedDebugAndroidTest --no-daemon
  test_status=$?
fi

if adb shell run-as com.bymevpn.app cat files/vpn-tun-integration.json > vpn-integration-artifacts/vpn-tun-integration.json 2>/dev/null; then
  echo "Collected separate-UID TUN packet report before emulator shutdown."
else
  printf '%s\n' '{"status":"report-not-produced","note":"See connectedDebugAndroidTest result."}' > vpn-integration-artifacts/vpn-tun-integration.json
  if [[ "$test_status" -eq 0 ]]; then
    echo "::error::Instrumentation passed but the TUN packet JSON report could not be collected."
    test_status=1
  fi
fi

cp -R app/build/outputs/androidTest-results vpn-integration-artifacts/androidTest-results 2>/dev/null || true
cp -R app/build/reports/androidTests vpn-integration-artifacts/androidTests-report 2>/dev/null || true

if [[ "$install_status" -ne 0 ]]; then
  exit "$install_status"
fi
exit "$test_status"
