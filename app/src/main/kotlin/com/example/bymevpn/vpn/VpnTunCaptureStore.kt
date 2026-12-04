package com.example.bymevpn.vpn

import android.content.Context

/**
 * Debug integration evidence: packet header counters only. No payload, destination
 * address, UUID, subscription URL, or user credential is retained.
 */
internal object VpnTunCaptureStore {
    const val PREFS = "bymevpn_tun_capture_test"
    private const val PACKETS = "packets"
    private const val IPV4 = "ipv4"
    private const val IPV6 = "ipv6"
    private const val TCP = "tcp"
    private const val UDP = "udp"
    private const val DNS_TCP = "dns_tcp"
    private const val DNS_UDP = "dns_udp"
    private const val PROBE_PORT = 443
    private const val PROBE_TCP_IPV4 = "probe_tcp_ipv4"
    private const val PROBE_TCP_IPV6 = "probe_tcp_ipv6"
    private const val DNS_UDP_IPV6 = "dns_udp_ipv6"

    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
            .putBoolean("started", false)
            .putBoolean("stopped", false)
            .apply()
    }

    fun markStarted(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("started", true)
            .putBoolean("stopped", false)
            .apply()
    }

    fun markStopped(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("stopped", true)
            .apply()
    }

    fun markError(context: Context, error: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("error", error.take(80))
            .apply()
    }

    fun recordPacket(context: Context, packet: ByteArray, length: Int) {
        if (length < 1) return
        val version = (packet[0].toInt() ushr 4) and 0x0f
        var protocol = -1
        var transportOffset = -1
        var destinationAddress = ByteArray(0)

        when (version) {
            4 -> {
                if (length < 20) return
                val headerLength = (packet[0].toInt() and 0x0f) * 4
                if (headerLength < 20 || length < headerLength) return
                protocol = packet[9].toInt() and 0xff
                transportOffset = headerLength
                destinationAddress = packet.copyOfRange(16, 20)
            }
            6 -> {
                if (length < 40) return
                protocol = packet[6].toInt() and 0xff
                transportOffset = 40
                destinationAddress = packet.copyOfRange(24, 40)
                var extensions = 0
                while (protocol == 0 || protocol == 43 || protocol == 60 || protocol == 44) {
                    if (extensions >= 8 || length < transportOffset + 2) return
                    val nextHeader = packet[transportOffset].toInt() and 0xff
                    val extensionLength = if (protocol == 44) 8 else
                        ((packet[transportOffset + 1].toInt() and 0xff) + 1) * 8
                    if (length < transportOffset + extensionLength) return
                    protocol = nextHeader
                    transportOffset += extensionLength
                    extensions++
                }
            }
            else -> return
        }

        var destinationPort = -1
        if ((protocol == 6 || protocol == 17) && length >= transportOffset + 4) {
            destinationPort =
                ((packet[transportOffset + 2].toInt() and 0xff) shl 8) or
                (packet[transportOffset + 3].toInt() and 0xff)
        }

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        editor.putInt(PACKETS, prefs.getInt(PACKETS, 0) + 1)
        if (version == 4) editor.putInt(IPV4, prefs.getInt(IPV4, 0) + 1)
        if (version == 6) editor.putInt(IPV6, prefs.getInt(IPV6, 0) + 1)
        val isCloudflareIpv4 = version == 4 &&
            destinationAddress.contentEquals(byteArrayOf(1, 1, 1, 1))
        val isCloudflareIpv6 = version == 6 &&
            destinationAddress.contentEquals(
                byteArrayOf(
                    0x26, 0x06, 0x47, 0x00, 0x47, 0x00, 0x00, 0x00,
                    0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x11, 0x11
                )
            )
        if (protocol == 6) {
            editor.putInt(TCP, prefs.getInt(TCP, 0) + 1)
            if (destinationPort == 53 && isCloudflareIpv4) {
                editor.putInt(DNS_TCP, prefs.getInt(DNS_TCP, 0) + 1)
            }
            if (destinationPort == PROBE_PORT && isCloudflareIpv4) {
                editor.putInt(PROBE_TCP_IPV4, prefs.getInt(PROBE_TCP_IPV4, 0) + 1)
            }
            if (destinationPort == PROBE_PORT && isCloudflareIpv6) {
                editor.putInt(PROBE_TCP_IPV6, prefs.getInt(PROBE_TCP_IPV6, 0) + 1)
            }
        }
        if (protocol == 17) {
            editor.putInt(UDP, prefs.getInt(UDP, 0) + 1)
            if (destinationPort == 53 && isCloudflareIpv4) {
                editor.putInt(DNS_UDP, prefs.getInt(DNS_UDP, 0) + 1)
            }
            if (destinationPort == 53 && isCloudflareIpv6) {
                editor.putInt(DNS_UDP_IPV6, prefs.getInt(DNS_UDP_IPV6, 0) + 1)
            }
        }
        editor.apply()
    }
}
