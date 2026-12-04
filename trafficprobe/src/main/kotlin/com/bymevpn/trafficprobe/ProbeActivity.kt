package com.bymevpn.trafficprobe

import android.app.Activity
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Bundle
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
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val replyPackage = intent.getStringExtra(EXTRA_REPLY_PACKAGE)
        val nonce = intent.getStringExtra(EXTRA_NONCE).orEmpty().ifBlank { "tun-test" }

        thread(name = "ByMeVPN-direct-traffic-probe") {
            val result = runProbe(nonce)
            val connectivity = getSystemService(ConnectivityManager::class.java)
            val activeNetwork = connectivity.activeNetwork
            val activeCapabilities = activeNetwork?.let(connectivity::getNetworkCapabilities)
            val activeLink = activeNetwork?.let(connectivity::getLinkProperties)
            val activeNetworkIsVpn = activeCapabilities?.hasTransport(
                android.net.NetworkCapabilities.TRANSPORT_VPN
            ) == true
            val activeNetworkInterface = activeLink?.interfaceName.orEmpty()
            if (!replyPackage.isNullOrBlank()) {
                sendBroadcast(
                    Intent(ACTION_RESULT)
                        .setPackage(replyPackage)
                        .putExtra(EXTRA_NONCE, nonce)
                        .putExtra("ipv4_tcp_connected", result.ipv4TcpConnected)
                        .putExtra("ipv4_udp_dns_sent", result.ipv4UdpDnsSent)
                        .putExtra("ipv4_tcp_dns_connected", result.ipv4TcpDnsConnected)
                        .putExtra("ipv6_tcp_connected", result.ipv6TcpConnected)
                        .putExtra("ipv6_udp_dns_sent", result.ipv6UdpDnsSent)
                        .putExtra("active_network_is_vpn", activeNetworkIsVpn)
                        .putExtra("active_network_interface", activeNetworkInterface)
                )
            }
            runOnUiThread { finish() }
        }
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

    private data class ProbeResult(
        val ipv4TcpConnected: Boolean,
        val ipv4UdpDnsSent: Boolean,
        val ipv4TcpDnsConnected: Boolean,
        val ipv6TcpConnected: Boolean,
        val ipv6UdpDnsSent: Boolean
    )
}
