package com.bymevpn.trafficprobe

import android.app.Activity
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

/**
 * Separately installed package/UID. Uses ordinary OS sockets only: no SOCKS,
 * no HTTP proxy, and no VpnService.protect().
 */
open class ProbeActivity : Activity() {
    companion object {
        private const val VPN_EGRESS_TEST_PORT = 443
        const val ACTION_RESULT = "com.bymevpn.trafficprobe.RESULT"
        const val EXTRA_REPLY_PACKAGE = "reply_package"
        const val EXTRA_NONCE = "nonce"
        const val EXTRA_EXPECT_VPN_NETWORK = "expect_vpn_network"
        private const val NETWORK_READY_TIMEOUT_MS = 8_000L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val replyPackage = intent.getStringExtra(EXTRA_REPLY_PACKAGE)
        val nonce = intent.getStringExtra(EXTRA_NONCE).orEmpty().ifBlank { "tun-test" }

        val expectVpnNetwork = intent.getBooleanExtra(EXTRA_EXPECT_VPN_NETWORK, false)
        thread(name = "ByMeVPN-direct-traffic-probe") {
            // A new app process can start just before Android propagates a VPN
            // default-network update to its UID. Do not send packets until the
            // expected route is observable in this process.
            val routeBeforeProbe = awaitExpectedDefaultNetwork(expectVpnNetwork)
            val result = if (routeBeforeProbe.ready) runProbe(nonce) else ProbeResult.blocked()
            val routeAfterProbe = currentNetworkSnapshot()
            if (!replyPackage.isNullOrBlank()) {
                sendBroadcast(
                    Intent(ACTION_RESULT)
                        .setPackage(replyPackage)
                        .putExtra(EXTRA_NONCE, nonce)
                        .putExtra("network_ready_before_probe", routeBeforeProbe.ready)
                        .putExtra("active_network_is_vpn_before_probe", routeBeforeProbe.isVpn)
                        .putExtra("active_network_interface_before_probe", routeBeforeProbe.interfaceName)
                        .putExtra("active_network_is_vpn", routeAfterProbe.isVpn)
                        .putExtra("active_network_interface", routeAfterProbe.interfaceName)
                        .putExtra("ipv4_tcp_connected", result.ipv4TcpConnected)
                        .putExtra("ipv4_udp_dns_sent", result.ipv4UdpDnsSent)
                        .putExtra("ipv4_tcp_dns_connected", result.ipv4TcpDnsConnected)
                        .putExtra("ipv6_tcp_connected", result.ipv6TcpConnected)
                        .putExtra("ipv6_udp_dns_sent", result.ipv6UdpDnsSent)
                )
            }
            runOnUiThread { finish() }
        }
    }

    private fun currentNetworkSnapshot(): NetworkSnapshot {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val activeNetwork = connectivity.activeNetwork
        val capabilities = activeNetwork?.let(connectivity::getNetworkCapabilities)
        val interfaceName = activeNetwork
            ?.let(connectivity::getLinkProperties)
            ?.interfaceName
            .orEmpty()
        return NetworkSnapshot(
            available = activeNetwork != null && capabilities != null,
            isVpn = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true,
            interfaceName = interfaceName
        )
    }

    private fun awaitExpectedDefaultNetwork(expectVpnNetwork: Boolean): NetworkSnapshot {
        val deadline = SystemClock.elapsedRealtime() + NETWORK_READY_TIMEOUT_MS
        var snapshot = currentNetworkSnapshot()
        while (SystemClock.elapsedRealtime() < deadline) {
            val routeMatches = snapshot.available &&
                snapshot.isVpn == expectVpnNetwork &&
                (!expectVpnNetwork || snapshot.interfaceName == "tun0")
            if (routeMatches) return snapshot
            Thread.sleep(100)
            snapshot = currentNetworkSnapshot()
        }
        return snapshot.copy(ready = false)
    }

    private fun runProbe(nonce: String): ProbeResult {
        val dnsQuery = buildDnsQuery("$nonce.invalid")
        return ProbeResult(
            ipv4TcpConnected = connect("1.1.1.1", VPN_EGRESS_TEST_PORT),
            ipv4UdpDnsSent = sendUdp("1.1.1.1", 53, dnsQuery),
            ipv4TcpDnsConnected = connect("1.1.1.1", 53),
            ipv6TcpConnected = connect("2606:4700:4700::1111", VPN_EGRESS_TEST_PORT),
            ipv6UdpDnsSent = sendUdp("2606:4700:4700::1111", 53, dnsQuery)
        )
    }

    private fun connect(address: String, port: Int): Boolean = try {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(InetAddress.getByName(address), port), 1_500)
            true
        }
    } catch (_: Exception) {
        false
    }

    private fun sendUdp(address: String, port: Int, payload: ByteArray): Boolean = try {
        DatagramSocket().use { socket ->
            socket.send(
                DatagramPacket(payload, payload.size, InetAddress.getByName(address), port)
            )
            true
        }
    } catch (_: Exception) {
        false
    }

    private fun buildDnsQuery(domain: String): ByteArray {
        val output = ByteArrayOutputStream()
        output.write(byteArrayOf(0x42, 0x19, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        domain.split('.').forEach { label ->
            val bytes = label.toByteArray(Charsets.US_ASCII)
            require(bytes.isNotEmpty() && bytes.size <= 63)
            output.write(bytes.size)
            output.write(bytes)
        }
        output.write(0)
        output.write(byteArrayOf(0x00, 0x01, 0x00, 0x01))
        return output.toByteArray()
    }

    private data class NetworkSnapshot(
        val available: Boolean,
        val isVpn: Boolean,
        val interfaceName: String,
        val ready: Boolean = true
    )

    private data class ProbeResult(
        val ipv4TcpConnected: Boolean,
        val ipv4UdpDnsSent: Boolean,
        val ipv4TcpDnsConnected: Boolean,
        val ipv6TcpConnected: Boolean,
        val ipv6UdpDnsSent: Boolean
    ) {
        companion object {
            fun blocked() = ProbeResult(false, false, false, false, false)
        }
    }
}
