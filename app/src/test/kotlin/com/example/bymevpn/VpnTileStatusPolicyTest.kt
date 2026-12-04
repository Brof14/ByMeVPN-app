package com.example.bymevpn

import com.example.bymevpn.vpn.VpnConnectionState
import com.example.bymevpn.vpn.VpnTileStatusPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class VpnTileStatusPolicyTest {
    @Test
    fun connectedStateDoesNotClaimFullDeviceProtection() {
        val russian = VpnTileStatusPolicy.subtitle(VpnConnectionState.CONNECTED, isRussian = true)
        val english = VpnTileStatusPolicy.subtitle(VpnConnectionState.CONNECTED, isRussian = false)

        assertEquals("Подключено", russian)
        assertEquals("Connected", english)
        assertFalse(russian.contains("Защищено"))
        assertFalse(english.contains("Protected"))
    }

    @Test
    fun transientAndTerminalStatesHaveExplicitLocalizedLabels() {
        assertEquals("Подключение…", VpnTileStatusPolicy.subtitle(VpnConnectionState.CONNECTING, true))
        assertEquals("Disconnecting…", VpnTileStatusPolicy.subtitle(VpnConnectionState.DISCONNECTING, false))
        assertEquals("Ошибка", VpnTileStatusPolicy.subtitle(VpnConnectionState.ERROR, true))
        assertEquals("Disconnected", VpnTileStatusPolicy.subtitle(VpnConnectionState.DISCONNECTED, false))
    }
}
