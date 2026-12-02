package com.example.bymevpn.vpn

/** Notification copy for the service lifecycle; CONNECTED is reserved for verified tunnels. */
internal enum class VpnNotificationPhase {
    CONNECTING,
    CONNECTED
}

internal object VpnNotificationPolicy {
    fun text(
        phase: VpnNotificationPhase,
        serverName: String,
        isRussian: Boolean
    ): String {
        val safeServerName = serverName.trim().ifBlank {
            if (isRussian) "серверу" else "server"
        }
        return when (phase) {
            VpnNotificationPhase.CONNECTING ->
                if (isRussian) "Подключение к $safeServerName…" else "Connecting to $safeServerName…"
            VpnNotificationPhase.CONNECTED ->
                if (isRussian) "Подключено: $safeServerName" else "Connected: $safeServerName"
        }
    }
}
