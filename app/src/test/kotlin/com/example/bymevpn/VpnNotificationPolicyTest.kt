package com.example.bymevpn

import com.example.bymevpn.vpn.VpnNotificationPhase
import com.example.bymevpn.vpn.VpnNotificationPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class VpnNotificationPolicyTest {
    @Test
    fun connectingNotificationDoesNotClaimTunnelIsConnected() {
        val russian = VpnNotificationPolicy.text(
            VpnNotificationPhase.CONNECTING,
            "Frankfurt",
            isRussian = true
        )
        val english = VpnNotificationPolicy.text(
            VpnNotificationPhase.CONNECTING,
            "Frankfurt",
            isRussian = false
        )

        assertEquals("Подключение к Frankfurt…", russian)
        assertEquals("Connecting to Frankfurt…", english)
        assertFalse(russian.contains("Подключено"))
        assertFalse(english.contains("Connected"))
    }

    @Test
    fun connectedNotificationIsAvailableAsSeparateVerifiedPhase() {
        val connecting = VpnNotificationPolicy.text(
            VpnNotificationPhase.CONNECTING,
            "Frankfurt",
            isRussian = true
        )
        val connected = VpnNotificationPolicy.text(
            VpnNotificationPhase.CONNECTED,
            "Frankfurt",
            isRussian = true
        )

        assertEquals("Подключено: Frankfurt", connected)
        assertNotEquals(connecting, connected)
    }

    @Test
    fun blankServerNameUsesSafeLocalizedFallback() {
        assertEquals(
            "Подключение к серверу…",
            VpnNotificationPolicy.text(VpnNotificationPhase.CONNECTING, "  ", isRussian = true)
        )
        assertEquals(
            "Connecting to server…",
            VpnNotificationPolicy.text(VpnNotificationPhase.CONNECTING, "  ", isRussian = false)
        )
    }
}
