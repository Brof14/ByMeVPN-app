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

report_path="vpn-integration-artifacts/vpn-tun-integration.json"
adb logcat -d -v raw -s ByMeVpnTun:I > vpn-integration-artifacts/tun-evidence-logcat.txt 2>&1
grep -F 'VPN_TUN_REPORT:' vpn-integration-artifacts/tun-evidence-logcat.txt | tail -n 1 | sed 's/^.*VPN_TUN_REPORT://' > "$report_path"

if [[ ! -s "$report_path" ]] || ! python3 -m json.tool "$report_path" >/dev/null 2>&1; then
  echo "JSON logcat marker missing or invalid; falling back to app-private report file."
  if ! adb shell run-as com.bymevpn.app cat files/vpn-tun-integration.json > "$report_path" 2> vpn-integration-artifacts/run-as-error.txt; then
    printf '%s\n' '{"status":"report-not-produced","note":"See connectedDebugAndroidTest result and run-as-error.txt."}' > "$report_path"
    if [[ "$test_status" -eq 0 ]]; then
      echo "::error::Instrumentation passed but the TUN packet JSON report could not be collected."
      test_status=1
    fi
  fi
fi

if ! python3 -m json.tool "$report_path" >/dev/null 2>&1; then
  echo "::error::The collected TUN evidence is not valid JSON."
  test_status=1
fi

cp -R app/build/outputs/androidTest-results vpn-integration-artifacts/androidTest-results 2>/dev/null || true
cp -R app/build/reports/androidTests vpn-integration-artifacts/androidTests-report 2>/dev/null || true

if [[ "$install_status" -ne 0 ]]; then
  exit "$install_status"
fi
exit "$test_status"
