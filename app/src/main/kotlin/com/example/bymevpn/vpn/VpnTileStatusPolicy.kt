package com.example.bymevpn.vpn

/** Localized Quick Settings copy; a proxy health probe is not proof of full-device protection. */
internal object VpnTileStatusPolicy {
    fun subtitle(state: VpnConnectionState, isRussian: Boolean): String = when (state) {
        VpnConnectionState.CONNECTED ->
            if (isRussian) "Подключено" else "Connected"
        VpnConnectionState.CONNECTING ->
            if (isRussian) "Подключение…" else "Connecting…"
        VpnConnectionState.DISCONNECTING ->
            if (isRussian) "Отключение…" else "Disconnecting…"
        VpnConnectionState.ERROR ->
            if (isRussian) "Ошибка" else "Error"
        VpnConnectionState.DISCONNECTED ->
            if (isRussian) "Отключено" else "Disconnected"
    }
}
