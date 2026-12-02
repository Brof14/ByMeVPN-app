package com.example.bymevpn.vpn

import android.net.VpnService

/**
 * Default IPv4 and IPv6 routes shared by production and the integration test.
 * IPv6 stays inside TUN even when upstream IPv6 is unavailable: packet loss is
 * preferable to a silent physical-network bypass.
 */
internal object VpnTunRoutePolicy {
    fun applyDefaultRoutes(builder: VpnService.Builder): VpnService.Builder =
        builder
            .addAddress("26.26.26.1", 24)
            .addRoute("0.0.0.0", 0)
            .addAddress("fd00:26:26::1", 126)
            .addRoute("::", 0)
}
