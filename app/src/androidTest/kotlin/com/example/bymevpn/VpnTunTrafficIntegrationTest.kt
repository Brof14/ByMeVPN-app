package com.example.bymevpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.VpnService
import android.util.Log
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.example.bymevpn.vpn.ByMeVpnService
import com.example.bymevpn.vpn.VpnTunCaptureStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Real Android TUN routing test. Traffic originates in a separately installed
 * application package/UID and uses direct TCP/UDP/DNS sockets, never local SOCKS.
 *
 * The production ByMeVpnService establishes the TUN with Xray deliberately
 * stopped; incoming test packets are counted and dropped. This proves kernel
 * routing and fail-closed behavior, not successful Xray forwarding or public egress.
 */
@RunWith(AndroidJUnit4::class)
class VpnTunTrafficIntegrationTest {
    companion object {
        private const val PROBE_PACKAGE = "com.bymevpn.trafficprobe"
        private const val PROBE_ACTIVITY = "com.bymevpn.trafficprobe.ProbeActivity"
        private const val FRESH_PROBE_ACTIVITY = "com.bymevpn.trafficprobe.FreshProbeActivity"
        private const val ACTION_RUN_PROBE = "com.bymevpn.trafficprobe.RUN"
        private const val ACTION_PROBE_RESULT = "com.bymevpn.trafficprobe.RESULT"
    }

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val appContext = instrumentation.targetContext

    @Test
    fun directTcpUdpDnsAndIpv6TrafficFromSeparateUidEntersTunAndDoesNotBypass() {
        val probeInfo = appContext.packageManager.getApplicationInfo(PROBE_PACKAGE, 0)
        val probeUid = probeInfo.uid
        val vpnOwnerUid = appContext.applicationInfo.uid
        assertNotEquals("Probe app must have an independent Android UID", vpnOwnerUid, probeUid)

        // Prove the emulator can reach this endpoint without a VPN.
        // Otherwise a blackholed test could pass even if Android bypassed TUN.
        val baselineProbe = runSeparateUidProbe(expectVpnNetwork = false)
        assertTrue(
            "Physical default route was not ready before the baseline probe",
            baselineProbe.getBoolean("network_ready_before_probe")
        )
        assertTrue(
            "IPv4 connectivity baseline failed; emulator cannot prove fail-closed routing",
            baselineProbe.getBoolean("ipv4_tcp_connected")
        )
        assertFalse(
            "Baseline probe unexpectedly started on a VPN network",
            baselineProbe.getBoolean("active_network_is_vpn")
        )

        // Android updates the probe UID's default Network when the VPN is established.
        // Re-launching its Activity reads the current UID-scoped default route.
        ensureVpnConsent()
        startCaptureVpn()

        var probeResult = Bundle()
        var counters = Bundle()
        var stoppedProbeResult = Bundle()
        var passed = false
        var failure: Throwable? = null

        try {
            probeResult = runSeparateUidProbe(freshProcess = true, expectVpnNetwork = true)
            assertTrue(
                "VPN default route was not ready before the separate-UID probe",
                probeResult.getBoolean("network_ready_before_probe")
            )
            assertTrue(
                "Separate-UID probe did not observe the VPN default route before opening sockets",
                probeResult.getBoolean("active_network_is_vpn_before_probe")
            )
            assertEquals(
                "Separate-UID probe did not observe tun0 before opening sockets",
                "tun0",
                probeResult.getString("active_network_interface_before_probe")
            )
            assertTrue(
                "Separate-UID probe process does not see the active VPN as its default network " +
                    "(interface=${probeResult.getString("active_network_interface")})",
                probeResult.getBoolean("active_network_is_vpn")
            )
            assertEquals(
                "Separate-UID sockets are not bound to the active TUN interface",
                "tun0",
                probeResult.getString("active_network_interface")
            )
            waitUntil(15_000) {
                val prefs = appContext.getSharedPreferences(VpnTunCaptureStore.PREFS, Context.MODE_PRIVATE)
                prefs.getInt("ipv4", 0) > 0 &&
                    prefs.getInt("ipv6", 0) > 0 &&
                    prefs.getInt("tcp", 0) > 0 &&
                    prefs.getInt("udp", 0) > 0 &&
                    prefs.getInt("dns_udp", 0) > 0 &&
                    prefs.getInt("dns_tcp", 0) > 0 &&
                    prefs.getInt("dns_udp_ipv6", 0) > 0 &&
                    prefs.getInt("probe_tcp_ipv4", 0) > 0 &&
                    prefs.getInt("probe_tcp_ipv6", 0) > 0
            }

            val prefs = appContext.getSharedPreferences(VpnTunCaptureStore.PREFS, Context.MODE_PRIVATE)
            assertTrue("IPv4 packets were not observed on TUN", prefs.getInt("ipv4", 0) > 0)
            assertTrue("IPv6 packets were not observed on TUN", prefs.getInt("ipv6", 0) > 0)
            assertTrue("TCP packets were not observed on TUN", prefs.getInt("tcp", 0) > 0)
            assertTrue("UDP packets were not observed on TUN", prefs.getInt("udp", 0) > 0)
            assertTrue("UDP/53 DNS packets were not observed on TUN", prefs.getInt("dns_udp", 0) > 0)
            assertTrue("TCP/53 IPv4 DNS packets were not observed on TUN", prefs.getInt("dns_tcp", 0) > 0)
            assertTrue("UDP/53 IPv6 DNS packets were not observed on TUN", prefs.getInt("dns_udp_ipv6", 0) > 0)
            assertTrue("Separate-UID IPv4 Cloudflare TCP packets were not observed on TUN", prefs.getInt("probe_tcp_ipv4", 0) > 0)
            assertTrue("Separate-UID IPv6 Cloudflare TCP packets were not observed on TUN", prefs.getInt("probe_tcp_ipv6", 0) > 0)
            assertNull("TUN packet reader reported an error", prefs.getString("error", null))
            assertTrue("IPv4 UDP DNS probe did not send", probeResult.getBoolean("ipv4_udp_dns_sent"))
            assertTrue("IPv6 UDP DNS probe did not send", probeResult.getBoolean("ipv6_udp_dns_sent"))
            assertFalse(
                "IPv4 TCP connected while the VPN TUN was intentionally dropping traffic",
                probeResult.getBoolean("ipv4_tcp_connected")
            )
            if (baselineProbe.getBoolean("ipv6_tcp_connected")) {
                assertFalse(
                    "IPv6 TCP connected while the VPN TUN was intentionally dropping traffic",
                    probeResult.getBoolean("ipv6_tcp_connected")
                )
            }
            passed = true
        } catch (error: Throwable) {
            failure = error
        } finally {
            counters = snapshotCounters()
            try {
                stopCaptureVpn()
                // Collect post-disconnect state even if the in-tunnel assertions fail;
                // this keeps the report useful for diagnosing cleanup and routing.
                stoppedProbeResult = runSeparateUidProbe(freshProcess = true, expectVpnNetwork = false)
                if (passed && failure == null) {
                    assertTrue(
                        "Physical default route was not ready before the post-disconnect probe",
                        stoppedProbeResult.getBoolean("network_ready_before_probe")
                    )
                    assertFalse(
                        "Separate-UID probe still sees a VPN network after disconnect",
                        stoppedProbeResult.getBoolean("active_network_is_vpn")
                    )
                    assertTrue(
                        "IPv4 traffic did not return to the physical network after disconnect",
                        stoppedProbeResult.getBoolean("ipv4_tcp_connected")
                    )
                    Thread.sleep(750)
                    assertEquals(
                        "Packets continued entering the VPN TUN after disconnect",
                        counters.getInt("packets"),
                        snapshotCounters().getInt("packets")
                    )
                }
            } catch (cleanupError: Throwable) {
                if (failure == null) {
                    failure = cleanupError
                } else {
                    failure?.addSuppressed(cleanupError)
                }
                passed = false
            } finally {
                writeReport(
                    probeUid = probeUid,
                    vpnOwnerUid = vpnOwnerUid,
                    resultWhileConnected = probeResult,
                    baselineProbeResult = baselineProbe,
                    resultAfterDisconnect = stoppedProbeResult,
                    counters = counters,
                    passed = passed && failure == null
                )
            }
        }

        if (failure != null) throw failure!!
        assertTrue("TUN integration did not finish in a passing state", passed)
    }

    private fun ensureVpnConsent() {
        if (VpnService.prepare(appContext) == null) return

        // VpnService.prepare() must be launched for result. A plain startActivity()
        // causes the platform ConfirmDialog to finish without a calling package.
        appContext.startActivity(
            Intent().setClassName(
                appContext.packageName,
                "com.example.bymevpn.vpn.DebugVpnConsentActivity"
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )

        val device = UiDevice.getInstance(instrumentation)
        val vpnDialogVisible = device.wait(
            Until.hasObject(By.pkg("com.android.vpndialogs")),
            10_000
        )
        assertTrue(
            "Android VPN confirmation activity was not displayed; foreground package=${device.currentPackageName}",
            vpnDialogVisible
        )

        val positiveButton = device.wait(
            Until.findObject(By.res("android", "button1")),
            5_000
        ) ?: device.wait(Until.findObject(By.text("OK")), 1_000)
            ?: device.wait(Until.findObject(By.text("Allow")), 1_000)
            ?: device.wait(Until.findObject(By.text("Разрешить")), 1_000)
            ?: device.wait(Until.findObject(By.text("ОК")), 1_000)

        if (positiveButton == null) {
            val hierarchy = File(appContext.cacheDir, "vpn-consent-window.xml")
            device.dumpWindowHierarchy(hierarchy)
            throw AssertionError(
                "VPN confirmation activity appeared without an accessible positive action; " +
                    "foreground package=${device.currentPackageName}; hierarchy=${hierarchy.readText().take(6000)}"
            )
        }

        positiveButton.click()
        waitUntil(10_000) { VpnService.prepare(appContext) == null }
    }

    private fun startCaptureVpn() {
        ContextCompat.startForegroundService(
            appContext,
            Intent(appContext, ByMeVpnService::class.java)
                .setAction(ByMeVpnService.ACTION_TEST_TUN_CAPTURE)
        )
        waitUntil(10_000) {
            appContext.getSharedPreferences(VpnTunCaptureStore.PREFS, Context.MODE_PRIVATE)
                .getBoolean("started", false)
        }
        val error = appContext.getSharedPreferences(VpnTunCaptureStore.PREFS, Context.MODE_PRIVATE)
            .getString("error", null)
        assertEquals("Debug TUN capture failed to start: $error", null, error)
    }

    private fun stopCaptureVpn() {
        appContext.startService(
            Intent(appContext, ByMeVpnService::class.java)
                .setAction(ByMeVpnService.ACTION_TEST_TUN_CAPTURE_STOP)
        )
        waitUntil(5_000) {
            appContext.getSharedPreferences(VpnTunCaptureStore.PREFS, Context.MODE_PRIVATE)
                .getBoolean("stopped", false)
        }
    }

    private fun runSeparateUidProbe(
        freshProcess: Boolean = false,
        expectVpnNetwork: Boolean = false
    ): Bundle {
        val latch = CountDownLatch(1)
        var received = Bundle()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                received = intent.extras ?: Bundle()
                latch.countDown()
            }
        }
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            IntentFilter(ACTION_PROBE_RESULT),
            ContextCompat.RECEIVER_EXPORTED
        )
        try {
            val nonce = "tun-${System.nanoTime()}"
            appContext.startActivity(
                Intent(ACTION_RUN_PROBE)
                    .setClassName(
                        PROBE_PACKAGE,
                        if (freshProcess) FRESH_PROBE_ACTIVITY else PROBE_ACTIVITY
                    )
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("reply_package", appContext.packageName)
                    .putExtra("nonce", nonce)
                    .putExtra("expect_vpn_network", expectVpnNetwork)
            )
            assertTrue("Separate-UID probe did not finish", latch.await(20, TimeUnit.SECONDS))
            assertEquals(nonce, received.getString("nonce"))
            return received
        } finally {
            runCatching { appContext.unregisterReceiver(receiver) }
        }
    }

    private fun snapshotCounters(): Bundle {
        val prefs = appContext.getSharedPreferences(VpnTunCaptureStore.PREFS, Context.MODE_PRIVATE)
        return Bundle().apply {
            putInt("packets", prefs.getInt("packets", 0))
            putInt("ipv4", prefs.getInt("ipv4", 0))
            putInt("ipv6", prefs.getInt("ipv6", 0))
            putInt("tcp", prefs.getInt("tcp", 0))
            putInt("udp", prefs.getInt("udp", 0))
            putInt("dns_tcp", prefs.getInt("dns_tcp", 0))
            putInt("dns_udp", prefs.getInt("dns_udp", 0))
            putInt("dns_udp_ipv6", prefs.getInt("dns_udp_ipv6", 0))
            putInt("probe_tcp_ipv4", prefs.getInt("probe_tcp_ipv4", 0))
            putInt("probe_tcp_ipv6", prefs.getInt("probe_tcp_ipv6", 0))
            putString("error", prefs.getString("error", null))
        }
    }

    private fun writeReport(
        probeUid: Int,
        vpnOwnerUid: Int,
        resultWhileConnected: Bundle,
        baselineProbeResult: Bundle,
        resultAfterDisconnect: Bundle,
        counters: Bundle,
        passed: Boolean
    ) {
        val report = JSONObject().apply {
            put("test", "separate-uid-direct-tcp-udp-ipv4-ipv6-dns-tun")
            put("passed", passed)
            put("probePackage", PROBE_PACKAGE)
            put("probeUid", probeUid)
            put("vpnOwnerUid", vpnOwnerUid)
            put("distinctUid", probeUid != vpnOwnerUid)
            put("packets", counters.getInt("packets"))
            put("ipv4Packets", counters.getInt("ipv4"))
            put("ipv6Packets", counters.getInt("ipv6"))
            put("tcpPackets", counters.getInt("tcp"))
            put("udpPackets", counters.getInt("udp"))
            put("tcpDnsIpv4Packets", counters.getInt("dns_tcp"))
            put("udpDnsIpv4Packets", counters.getInt("dns_udp"))
            put("udpDnsIpv6Packets", counters.getInt("dns_udp_ipv6"))
            put("separateUidIpv4ProbePackets", counters.getInt("probe_tcp_ipv4"))
            put("separateUidIpv6ProbePackets", counters.getInt("probe_tcp_ipv6"))
            put("baselineIpv4TcpConnectedWithoutVpn", baselineProbeResult.getBoolean("ipv4_tcp_connected"))
            put("baselineNetworkReadyBeforeProbe", baselineProbeResult.getBoolean("network_ready_before_probe"))
            put("baselineNetworkIsVpn", baselineProbeResult.getBoolean("active_network_is_vpn"))
            put("connectedNetworkReadyBeforeProbe", resultWhileConnected.getBoolean("network_ready_before_probe"))
            put("connectedNetworkIsVpnBeforeProbe", resultWhileConnected.getBoolean("active_network_is_vpn_before_probe"))
            put("connectedNetworkInterfaceBeforeProbe", resultWhileConnected.getString("active_network_interface_before_probe"))
            put("connectedNetworkIsVpn", resultWhileConnected.getBoolean("active_network_is_vpn"))
            put("connectedNetworkInterface", resultWhileConnected.getString("active_network_interface"))
            put("postDisconnectNetworkReadyBeforeProbe", resultAfterDisconnect.getBoolean("network_ready_before_probe"))
            put("postDisconnectNetworkIsVpn", resultAfterDisconnect.getBoolean("active_network_is_vpn"))
            put("postDisconnectNetworkInterface", resultAfterDisconnect.getString("active_network_interface"))
            put("postDisconnectIpv4TcpConnected", resultAfterDisconnect.getBoolean("ipv4_tcp_connected"))
            put("baselineIpv6TcpConnectedWithoutVpn", baselineProbeResult.getBoolean("ipv6_tcp_connected"))
            put("ipv4TcpConnectedWhileTunDrops", resultWhileConnected.getBoolean("ipv4_tcp_connected"))
            put("ipv6TcpConnectedWhileTunDrops", resultWhileConnected.getBoolean("ipv6_tcp_connected"))
            put("ipv6FailClosedVerified", baselineProbeResult.getBoolean("ipv6_tcp_connected") &&
                !resultWhileConnected.getBoolean("ipv6_tcp_connected"))
            put("ipv4UdpDnsSent", resultWhileConnected.getBoolean("ipv4_udp_dns_sent"))
            put("ipv6UdpDnsSent", resultWhileConnected.getBoolean("ipv6_udp_dns_sent"))
            put("ipv4TcpDnsConnected", resultWhileConnected.getBoolean("ipv4_tcp_dns_connected"))
            put("postDisconnectProbeCompleted", resultAfterDisconnect.containsKey("nonce"))
            put("captureError", counters.getString("error"))
            put("limitation", "Separate UID direct sockets are proven to enter the production ByMeVpnService TUN and fail closed while its debug reader drops packets. This does not prove Xray forwarding or public egress.")
        }
        val reportJson = report.toString()
        // CI collects this compact JSON marker from logcat while the emulator is alive.
        Log.i("ByMeVpnTun", "VPN_TUN_REPORT:$reportJson")
        File(appContext.filesDir, "vpn-tun-integration.json").writeText(report.toString(2))
    }

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
        val prefs = appContext.getSharedPreferences(VpnTunCaptureStore.PREFS, Context.MODE_PRIVATE)
        val snapshot = listOf(
            "packets" to prefs.getInt("packets", 0),
            "ipv4" to prefs.getInt("ipv4", 0),
            "ipv6" to prefs.getInt("ipv6", 0),
            "tcp" to prefs.getInt("tcp", 0),
            "udp" to prefs.getInt("udp", 0),
            "dns_tcp" to prefs.getInt("dns_tcp", 0),
            "dns_udp" to prefs.getInt("dns_udp", 0),
            "dns_udp_ipv6" to prefs.getInt("dns_udp_ipv6", 0),
            "probe_tcp_ipv4" to prefs.getInt("probe_tcp_ipv4", 0),
            "probe_tcp_ipv6" to prefs.getInt("probe_tcp_ipv6", 0)
        ).joinToString()
        assertTrue("Timed out waiting for VPN TUN integration state; counters=$snapshot", condition())
    }
}
