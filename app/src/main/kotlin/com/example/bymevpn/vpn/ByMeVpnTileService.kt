package com.example.bymevpn.vpn

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.example.bymevpn.MainActivity
import com.example.bymevpn.data.LocaleManager
import com.example.bymevpn.data.storage.SecureTokenStorage
import com.example.bymevpn.data.subscription.SubscriptionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile for one-tap VPN control from the notification shade.
 */
@RequiresApi(Build.VERSION_CODES.N)
class ByMeVpnTileService : TileService() {

    companion object {
        fun requestTileSync(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val appContext = context.applicationContext
                runCatching {
                    requestListeningState(
                        appContext,
                        ComponentName(appContext, ByMeVpnTileService::class.java)
                    )
                }
            }
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var stateObserver: Job? = null
    private var startFromTileJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        VpnManager.getInstance(applicationContext).syncWithServiceState()
        updateTileState()
        stateObserver?.cancel()
        stateObserver = serviceScope.launch {
            VpnManager.getInstance(applicationContext).state.collect { updateTileState() }
        }
    }

    override fun onStopListening() {
        stateObserver?.cancel()
        stateObserver = null
        super.onStopListening()
    }

    override fun onDestroy() {
        stateObserver?.cancel()
        startFromTileJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { handleTileClick() }
        } else {
            handleTileClick()
        }
    }

    private fun handleTileClick() {
        val vpnManager = VpnManager.getInstance(applicationContext)
        // Android may keep the VPN service alive while this tile's process state is recreated.
        vpnManager.syncWithServiceState()

        when (vpnManager.state.value) {
            VpnConnectionState.CONNECTED, VpnConnectionState.CONNECTING -> {
                vpnManager.disconnect()
                updateTileState()
            }
            VpnConnectionState.DISCONNECTING -> updateTileState()
            VpnConnectionState.DISCONNECTED, VpnConnectionState.ERROR -> startVpnFromTile(vpnManager)
        }
    }

    private fun startVpnFromTile(vpnManager: VpnManager) {
        val context = applicationContext
        val storage = SecureTokenStorage.getInstance(context)

        // The first Android VPN consent and required disclosure must be completed in-app.
        // Once accepted, routine Quick Settings connections stay outside MainActivity.
        if (!VpnManager.isVpnPrepared(context) || !storage.isVpnDisclosureAccepted()) {
            openAppFromTile()
            return
        }
        if (startFromTileJob?.isActive == true) return

        startFromTileJob = serviceScope.launch {
            try {
                val subscription = SubscriptionManager.getInstance(context)
                val hasAccess = subscription.canConnect() ||
                    (subscription.refreshStatus(forceBackend = true).isSuccess && subscription.canConnect())
                if (!hasAccess) {
                    openAppFromTile()
                    return@launch
                }

                // Cold start: load account or imported-profile nodes without opening the main screen.
                if (vpnManager.availableServers.value.isEmpty()) {
                    val loaded = vpnManager.loadServers()
                    if (loaded.isFailure || vpnManager.availableServers.value.isEmpty()) {
                        openAppFromTile()
                        return@launch
                    }
                }

                VpnManager.startVpn(context)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                openAppFromTile()
            } finally {
                updateTileState()
            }
        }
    }

    private fun openAppFromTile() {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                applicationContext, 0, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            startActivityAndCollapseLegacy(intent)
        }
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun startActivityAndCollapseLegacy(intent: Intent) {
        startActivityAndCollapse(intent)
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val state = VpnManager.getInstance(applicationContext).state.value
        val isRu = LocaleManager.isRussian(applicationContext)

        tile.state = when (state) {
            VpnConnectionState.CONNECTED, VpnConnectionState.CONNECTING -> Tile.STATE_ACTIVE
            VpnConnectionState.DISCONNECTED, VpnConnectionState.DISCONNECTING, VpnConnectionState.ERROR -> Tile.STATE_INACTIVE
        }
        tile.label = "ByMeVPN"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when (state) {
                // The current health probe verifies Xray proxy reachability, not arbitrary app-UID TUN egress.
                VpnConnectionState.CONNECTED -> if (isRu) "Подключено" else "Connected"
                VpnConnectionState.CONNECTING -> if (isRu) "Подключение…" else "Connecting…"
                VpnConnectionState.DISCONNECTING -> if (isRu) "Отключение…" else "Disconnecting…"
                VpnConnectionState.ERROR -> if (isRu) "Ошибка" else "Error"
                VpnConnectionState.DISCONNECTED -> if (isRu) "Отключено" else "Disconnected"
            }
        }
        tile.updateTile()
    }
}
