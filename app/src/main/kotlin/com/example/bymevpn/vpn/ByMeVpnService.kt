package com.example.bymevpn.vpn

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.bymevpn.BuildConfig
import com.example.bymevpn.MainActivity
import com.example.bymevpn.R
import com.example.bymevpn.data.LocaleManager
import com.example.bymevpn.data.api.ServerNode
import com.example.bymevpn.data.api.VpnSessionConfig
import com.example.bymevpn.data.settings.AppSettings
import com.example.bymevpn.data.settings.SettingsRepository
import com.example.bymevpn.vpn.ConnectivityProbePolicy
import com.example.bymevpn.vpn.xray.XrayVpnEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import java.io.FileInputStream
import java.util.Locale

/**
 * Standard Android VpnService for ByMeVPN.
 * Configures system TUN interface, routes, DNS, split-tunneling,
 * and launches native Xray-core (libv2ray) with the active TUN file descriptor.
 */
class ByMeVpnService : VpnService() {

    companion object {
        private const val TAG = "ByMeVpnService"
        const val ACTION_CONNECT = "com.example.bymevpn.ACTION_CONNECT"
        const val ACTION_DISCONNECT = "com.example.bymevpn.ACTION_DISCONNECT"
        internal const val ACTION_TEST_TUN_CAPTURE = "com.example.bymevpn.DEBUG_TUN_CAPTURE"
        internal const val ACTION_TEST_TUN_CAPTURE_STOP = "com.example.bymevpn.DEBUG_TUN_CAPTURE_STOP"

        const val EXTRA_SERVER_NAME = "extra_server_name"
        const val EXTRA_SERVER_COUNTRY = "extra_server_country"
        private const val EXTRA_CONNECT_EPOCH = "extra_connect_epoch"
        private const val RUNTIME_PREFS = "vpn_runtime_state"
        private const val KEY_RESTORE_AFTER_RESTART = "restore_after_restart"
        @Volatile private var requestEpoch = 0L

        const val NOTIFICATION_ID = 2024
        const val CHANNEL_ID = "bymevpn_active_tunnel"
        private val lifecycleMutex = Mutex()

        @Volatile
        var isServiceRunning = false
            private set

        @Volatile
        var tunnelConnectedElapsedRealtimeMs: Long = 0L
            private set

        @Volatile
        var activeServer: ServerNode? = null
            private set

        @Volatile
        var pendingSessionConfig: VpnSessionConfig? = null

        fun start(context: Context, server: ServerNode, sessionConfig: VpnSessionConfig) {
            val epoch = synchronized(this) {
                requestEpoch += 1
                activeServer = server
                pendingSessionConfig = sessionConfig
                requestEpoch
            }
            val intent = Intent(context, ByMeVpnService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_CONNECT_EPOCH, epoch)
                putExtra(EXTRA_SERVER_NAME, server.city.ifEmpty { server.country })
                putExtra(EXTRA_SERVER_COUNTRY, server.country)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.e(TAG, "VPN service start failed: ${e.javaClass.simpleName}")
                VpnManager.getInstance(context).onTunnelFailed("Failed to start VPN service: ${e.message}")
            }
        }

        fun stop(context: Context) {
            // Persist the user's disconnect before scheduling service teardown, so
            // a process death cannot resurrect a tunnel they explicitly stopped.
            context.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_RESTORE_AFTER_RESTART, false)
                .apply()
            synchronized(this) { requestEpoch += 1 }
            val intent = Intent(context, ByMeVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            try {
                context.startService(intent)
            } catch (e: Exception) {
                Log.e(TAG, "VPN service stop failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var tunInterface: ParcelFileDescriptor? = null
    private var debugTunCaptureJob: Job? = null
    @Volatile private var debugTunCaptureActive = false
    private var healthJob: Job? = null
    private var notificationStatsJob: Job? = null
    private var networkRecoveryJob: Job? = null
    private var networkCallbackRegistered = false
    @Volatile private var lastPhysicalSnapshot: PhysicalNetworkSnapshot? = null
    private val physicalNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = notifyPhysicalNetworkStateChanged()
        override fun onLost(network: Network) = notifyPhysicalNetworkStateChanged()
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) =
            notifyPhysicalNetworkStateChanged()
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        registerPhysicalNetworkCallback()
    }

    private fun registerPhysicalNetworkCallback() {
        val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        try {
            connectivity.registerNetworkCallback(request, physicalNetworkCallback)
            networkCallbackRegistered = true
            notifyPhysicalNetworkStateChanged()
        } catch (e: Exception) {
            Log.w(TAG, "Physical network monitoring unavailable: ${e.javaClass.simpleName}")
        }
    }

    private fun capturePhysicalSnapshot(connectivity: ConnectivityManager): PhysicalNetworkSnapshot {
        val activeNetwork = connectivity.activeNetwork
        val candidates = buildList {
            if (activeNetwork != null) add(activeNetwork)
            connectivity.allNetworks.forEach { if (it != activeNetwork) add(it) }
        }
        for (network in candidates) {
            val capabilities = connectivity.getNetworkCapabilities(network) ?: continue
            val transport = when {
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransport.WIFI
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransport.CELLULAR
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransport.ETHERNET
                else -> NetworkTransport.OTHER
            }
            val hasPhysicalTransport = transport != NetworkTransport.OTHER && transport != NetworkTransport.NONE
            if (UnderlyingNetworkPolicy.isUsable(
                    hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                    isVpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                    hasPhysicalTransport = hasPhysicalTransport
                )
            ) {
                return PhysicalNetworkSnapshot(
                    hasUsableInternet = true,
                    activeNetworkId = network.networkHandle,
                    primaryTransport = transport
                )
            }
        }
        return PhysicalNetworkSnapshot(
            hasUsableInternet = false,
            activeNetworkId = null,
            primaryTransport = NetworkTransport.NONE
        )
    }

    private fun notifyPhysicalNetworkStateChanged() {
        val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val current = capturePhysicalSnapshot(connectivity)
        val previous = lastPhysicalSnapshot
        lastPhysicalSnapshot = current

        if (ReconnectPolicy.shouldTriggerImmediateRouteProbe(previous, current)) {
            networkRecoveryJob?.cancel()
            networkRecoveryJob = serviceScope.launch {
                // Let Android finish switching the default physical route before probing.
                delay(1_200)
                val engine = XrayVpnEngine.getInstance(applicationContext)
                if (!isServiceRunning) return@launch
                if (!engine.checkConnectivity()) {
                    delay(1_000)
                    if (!isServiceRunning) return@launch
                    if (!engine.checkConnectivity()) {
                        Log.i(TAG, "Tunnel stalled after network handover; triggering immediate reconnect")
                        stopFailedTunnel(engine)
                    }
                }
            }
        } else if (!current.hasUsableInternet) {
            networkRecoveryJob?.cancel()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        // Debug-only entry point: use the real production service/TUN builder,
        // but deliberately do not start Xray so tests can prove fail-closed routing.
        if (BuildConfig.DEBUG && action == ACTION_TEST_TUN_CAPTURE) {
            startDebugTunCapture(startId)
            return START_NOT_STICKY
        }
        if (BuildConfig.DEBUG && action == ACTION_TEST_TUN_CAPTURE_STOP) {
            stopDebugTunCapture(startId)
            return START_NOT_STICKY
        }
        if (action == null) {
            val isSystemAlwaysOn = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isAlwaysOn
            val shouldRestore = VpnServiceRestorePolicy.shouldRestore(
                previouslyActive = getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
                    .getBoolean(KEY_RESTORE_AFTER_RESTART, false),
                systemAlwaysOn = isSystemAlwaysOn
            )
            if (!shouldRestore) {
                stopSelf(startId)
                return START_NOT_STICKY
            }

            // Android restarts sticky VpnService instances with a null intent. Use
            // a neutral foreground notification while the manager fetches fresh,
            // account-bound subscription data and configuration.
            val isRuRestore = LocaleManager.isRussian(applicationContext)
            startForegroundCompat(
                buildNotification(
                    title = "ByMeVPN",
                    text = if (isRuRestore) "Восстановление VPN-подключения…" else "Restoring VPN connection…"
                )
            )
            val vpnManager = VpnManager.getInstance(applicationContext)
            vpnManager.prepareForServiceRestore()
            vpnManager.connect()
            serviceScope.launch {
                val outcome = withTimeoutOrNull(VpnServiceRestorePolicy.RESTORE_TIMEOUT_MS) {
                    vpnManager.state.first { VpnServiceRestorePolicy.outcomeFor(it) != null }
                        .let { VpnServiceRestorePolicy.outcomeFor(it) }
                }
                if (outcome != VpnServiceRestorePolicy.Outcome.RESTORED) {
                    // Serialize the timeout decision with onTunnelConnected on Main.
                    // Never stop a tunnel that became CONNECTED at the timeout boundary.
                    if (outcome == null && !withContext(Dispatchers.Main) { vpnManager.abortServiceRestore() }) {
                        return@launch
                    }
                    setRestoreAfterRestart(false)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
            return START_STICKY
        }

        when (action) {
            ACTION_CONNECT -> {
                val connectEpoch = intent.getLongExtra(EXTRA_CONNECT_EPOCH, -1L)
                if (connectEpoch != requestEpoch) return START_NOT_STICKY
                val serverName = intent.getStringExtra(EXTRA_SERVER_NAME) ?: "Global"
                val serverCountry = intent.getStringExtra(EXTRA_SERVER_COUNTRY) ?: ""
                val isRu = LocaleManager.isRussian(applicationContext)
                val notifTitle = if (serverCountry.isNotEmpty()) "ByMeVPN • $serverCountry" else "ByMeVPN"
                val notifConnectingText = VpnNotificationPolicy.text(
                    phase = VpnNotificationPhase.CONNECTING,
                    serverName = serverName,
                    isRussian = isRu
                )
                val notifConnectedText = VpnNotificationPolicy.text(
                    phase = VpnNotificationPhase.CONNECTED,
                    serverName = serverName,
                    isRussian = isRu
                )

                // A foreground-service notification is required immediately, but the
                // tunnel is not protected until TUN + Xray + the connectivity probe pass.
                val notif = buildNotification(
                    title = notifTitle,
                    text = notifConnectingText
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        NOTIFICATION_ID,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notif)
                }

                serviceScope.launch {
                  lifecycleMutex.withLock {
                    // A disconnect or newer connect supersedes queued, obsolete start requests.
                    if (connectEpoch != requestEpoch) return@withLock
                    val config = pendingSessionConfig
                    if (config == null) {
                        setRestoreAfterRestart(false)
                        Log.e(TAG, "No pending session configuration provided")
                        stopSelf()
                        VpnManager.getInstance(applicationContext).onTunnelFailed("No session configuration provided")
                        return@launch
                    }

                    val settingsRepo = SettingsRepository.getInstance(applicationContext)
                    val settings = settingsRepo.settingsFlow.first()

                    val tun = establishTunInterface(settings)
                    if (tun == null) {
                        setRestoreAfterRestart(false)
                        Log.e(TAG, "Failed to establish Android TUN interface")
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        VpnManager.getInstance(applicationContext).onTunnelFailed("Failed to establish TUN interface")
                        return@launch
                    }

                    tunInterface = tun
                    val tunFd = tun.fd
                    Log.i(TAG, "TUN interface established (fd=$tunFd). Starting native Xray-core...")

                    val engine = XrayVpnEngine.getInstance(applicationContext)
                    val result = engine.startTunnel(config, tunFd, bypassRussianTraffic = settings.bypassRussianTraffic, dnsMode = settings.dnsMode)

                    if (connectEpoch != requestEpoch) {
                        // A stop was requested while the core was starting; never expose a stale tunnel.
                        try { engine.disconnect() } catch (_: Exception) {}
                        tearDownTunInterface()
                        isServiceRunning = false
                        return@withLock
                    }

                    if (result.isSuccess) {
                        isServiceRunning = true
                        tunnelConnectedElapsedRealtimeMs = SystemClock.elapsedRealtime()
                        setRestoreAfterRestart(true)
                        Log.i(TAG, "Xray core started and proxy connectivity check passed")
                        VpnManager.getInstance(applicationContext).onTunnelConnected(activeServer)
                        // Replace startup copy only after startTunnel verifies the Xray path.
                        if (canPostNotifications()) {
                            runCatching {
                                getSystemService(NotificationManager::class.java)?.notify(
                                    NOTIFICATION_ID,
                                    buildNotification(notifTitle, notifConnectedText)
                                )
                            }
                        }
                        startHealthMonitor(engine)
                        startNotificationStatsMonitor(engine, settingsRepo, notifTitle, notifConnectedText)
                    } else {
                        setRestoreAfterRestart(false)
                        tunnelConnectedElapsedRealtimeMs = 0L
                        val error = result.exceptionOrNull()?.message ?: "Xray core failed to start"
                        Log.e(TAG, "Failed to start Xray tunnel: $error")
                        tearDownTunInterface()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        isServiceRunning = false
                        VpnManager.getInstance(applicationContext).onTunnelFailed(error)
                    }
                  }
                }
            }
            ACTION_DISCONNECT -> {
                serviceScope.launch {
                  lifecycleMutex.withLock {
                    setRestoreAfterRestart(false)
                    healthJob?.cancel()
                    healthJob = null
                    notificationStatsJob?.cancel()
                    notificationStatsJob = null
                    try {
                        XrayVpnEngine.getInstance(applicationContext).disconnect()
                    } catch (e: Exception) {
                        Log.w(TAG, "Xray disconnect failed: ${e.javaClass.simpleName}")
                    }
                    tearDownTunInterface()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    isServiceRunning = false
                    tunnelConnectedElapsedRealtimeMs = 0L
                    activeServer = null
                    pendingSessionConfig = null
                    VpnManager.getInstance(applicationContext).onTunnelDisconnected()
                  }
                }
            }
        }

        return START_STICKY
    }

    private fun startDebugTunCapture(startId: Int) {
        setRestoreAfterRestart(false)
        startForegroundCompat(
            buildNotification(
                title = "ByMeVPN TUN integration test",
                text = "Debug-only capture. Packets are intentionally dropped."
            )
        )
        serviceScope.launch {
            lifecycleMutex.withLock {
                VpnTunCaptureStore.reset(applicationContext)
                val settings = SettingsRepository.getInstance(applicationContext).settingsFlow.first()
                val tun = establishTunInterface(settings, blocking = true)
                if (tun == null) {
                    VpnTunCaptureStore.markError(applicationContext, "TUN establish failed")
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                    return@withLock
                }
                tunInterface = tun
                debugTunCaptureActive = true
                VpnTunCaptureStore.markStarted(applicationContext)
                debugTunCaptureJob = serviceScope.launch(Dispatchers.IO) {
                    val buffer = ByteArray(32 * 1024)
                    try {
                        FileInputStream(tun.fileDescriptor).use { input ->
                            while (isActive && debugTunCaptureActive) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (count > 0) {
                                    VpnTunCaptureStore.recordPacket(applicationContext, buffer, count)
                                }
                            }
                        }
                    } catch (error: Exception) {
                        if (debugTunCaptureActive) {
                            VpnTunCaptureStore.markError(
                                applicationContext,
                                error.javaClass.simpleName
                            )
                        }
                    }
                }
            }
        }
    }

    private fun stopDebugTunCapture(startId: Int) {
        serviceScope.launch {
            lifecycleMutex.withLock {
                debugTunCaptureActive = false
                // Closing the descriptor unblocks the TUN reader before the job is joined.
                tearDownTunInterface()
                debugTunCaptureJob?.cancelAndJoin()
                debugTunCaptureJob = null
                VpnTunCaptureStore.markStopped(applicationContext)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
    }

    private fun setRestoreAfterRestart(enabled: Boolean) {
        getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_RESTORE_AFTER_RESTART, enabled)
            .apply()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_NONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startHealthMonitor(engine: XrayVpnEngine) {
        healthJob?.cancel()
        healthJob = serviceScope.launch {
            var failures = 0
            while (isActive) {
                delay(30_000)
                failures = if (engine.checkConnectivity()) 0 else failures + 1
                if (ConnectivityProbePolicy.shouldDisconnect(failures)) {
                    stopFailedTunnel(engine)
                    return@launch
                }
            }
        }
    }

    private fun startNotificationStatsMonitor(
        engine: XrayVpnEngine,
        settingsRepo: SettingsRepository,
        title: String,
        baseText: String
    ) {
        notificationStatsJob?.cancel()
        notificationStatsJob = serviceScope.launch {
            val manager = getSystemService(NotificationManager::class.java) ?: return@launch
            var lastPublishedText = baseText
            while (isActive && isServiceRunning) {
                delay(1_000)
                if (!isServiceRunning) break
                val settings = runCatching { settingsRepo.settingsFlow.first() }.getOrNull() ?: continue
                val isRu = LocaleManager.isRussian(applicationContext)
                val targetText = if (settings.connectionNotifications && settings.showSpeedInNotification) {
                    val stats = engine.statistics.value
                    val down = formatNotificationSpeed(stats.downloadSpeedBps, isRu)
                    val up = formatNotificationSpeed(stats.uploadSpeedBps, isRu)
                    "$baseText • ↓ $down  ↑ $up"
                } else {
                    baseText
                }
                if (targetText != lastPublishedText && canPostNotifications()) {
                    lastPublishedText = targetText
                    runCatching {
                        manager.notify(NOTIFICATION_ID, buildNotification(title, targetText))
                    }
                }
            }
        }
    }

    private fun canPostNotifications(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun formatNotificationSpeed(bytesPerSec: Long, isRu: Boolean): String {
        val bps = bytesPerSec.coerceAtLeast(0L)
        return when {
            bps < 1024L -> if (isRu) "$bps Б/с" else "$bps B/s"
            bps < 1024L * 1024L -> String.format(
                Locale.US,
                if (isRu) "%.0f КБ/с" else "%.0f KB/s",
                bps / 1024.0
            )
            else -> String.format(
                Locale.US,
                if (isRu) "%.1f МБ/с" else "%.1f MB/s",
                bps / (1024.0 * 1024.0)
            )
        }
    }

    private suspend fun stopFailedTunnel(engine: XrayVpnEngine) {
        lifecycleMutex.withLock {
            if (!isServiceRunning) return@withLock
            setRestoreAfterRestart(false)
            notificationStatsJob?.cancel()
            notificationStatsJob = null
            engine.disconnect()
            tearDownTunInterface()
            isServiceRunning = false
            tunnelConnectedElapsedRealtimeMs = 0L
            stopForeground(STOP_FOREGROUND_REMOVE)
            VpnManager.getInstance(applicationContext).onTunnelConnectivityLost(activeServer)
            stopSelf()
        }
    }

    /**
     * Builds and configures system TUN interface for VLESS / Hysteria2,
     * applying MTU, routes, DNS, Kill Switch, and Split-tunneling rules.
     */
    private fun establishTunInterface(
        settings: com.example.bymevpn.data.settings.AppSettings,
        blocking: Boolean = false
    ): ParcelFileDescriptor? {
        return try {
            val proto = pendingSessionConfig?.protocol?.uppercase() ?: "VLESS"
            val builder = VpnTunRoutePolicy.applyDefaultRoutes(
                Builder()
                    .setSession("ByMeVPN ($proto)")
                    .setMtu(1500)
            ).setBlocking(blocking)

            // DNS: Direct queries to real public DNS servers; TUN captures UDP:53 and Xray intercepts via dns-out
            when (settings.dnsMode) {
                "adguard" -> {
                    builder.addDnsServer("94.140.14.14")
                    builder.addDnsServer("94.140.15.15")
                }
                "google" -> {
                    builder.addDnsServer("8.8.8.8")
                    builder.addDnsServer("8.8.4.4")
                }
                else -> {
                    builder.addDnsServer("1.1.1.1")
                    builder.addDnsServer("8.8.8.8")
                    builder.addDnsServer("77.88.8.8")
                }
            }

            // Apply Split-tunneling if enabled in AppSettings
            if (settings.splitTunnelingEnabled && settings.excludedApps.isNotEmpty()) {
                val pm = packageManager
                for (pkg in settings.excludedApps) {
                    if (pkg == packageName) continue
                    try {
                        pm.getPackageInfo(pkg, 0)
                        builder.addDisallowedApplication(pkg)
                    } catch (e: PackageManager.NameNotFoundException) {
                        Log.w(TAG, "Split tunneling: excluded app not installed: $pkg")
                    }
                }
            }

            // The core opens sockets from this package. Without this exclusion they
            // would enter their own TUN, so failure must abort tunnel creation.
            builder.addDisallowedApplication(packageName)

            tunInterface?.close()
            val fd = builder.establish()
            // The core does not bind its sockets to a particular Network. Leave
            // the underlying network unset so Android can follow its default route.
            fd
        } catch (e: Exception) {
            Log.e(TAG, "Establishing TUN interface failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun tearDownTunInterface() {
        try {
            tunInterface?.close()
            tunInterface = null
            Log.i(TAG, "TUN interface closed")
        } catch (e: Exception) {
            Log.w(TAG, "Closing TUN interface failed: ${e.javaClass.simpleName}")
        }
    }

    private fun buildNotification(title: String, text: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )

        val disconnectIntent = Intent(this, ByMeVpnService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPendingIntent = PendingIntent.getService(
            this, 1, disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )

        val isRu = com.example.bymevpn.data.LocaleManager.isRussian(this)
        val disconnectText = if (isRu) "Отключить" else "Disconnect"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_quick_settings)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(pendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                disconnectText,
                disconnectPendingIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val isRu = LocaleManager.isRussian(this)
            val channel = NotificationChannel(
                CHANNEL_ID,
                if (isRu) "Статус ByMeVPN" else "ByMeVPN Tunnel Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = if (isRu) {
                    "Уведомление об активном VPN-подключении и скорости"
                } else {
                    "Active VPN tunnel and speed notification"
                }
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    override fun onRevoke() {
        setRestoreAfterRestart(false)
        Log.w(TAG, "VPN permission revoked by system")
        serviceScope.launch {
          lifecycleMutex.withLock {
            healthJob?.cancel()
            healthJob = null
            notificationStatsJob?.cancel()
            notificationStatsJob = null
            try {
                XrayVpnEngine.getInstance(applicationContext).disconnect()
            } catch (_: Exception) {}
            tearDownTunInterface()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            isServiceRunning = false
            tunnelConnectedElapsedRealtimeMs = 0L
            activeServer = null
            pendingSessionConfig = null
            VpnManager.getInstance(applicationContext).onTunnelPermissionRevoked()
          }
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        isServiceRunning = false
        tunnelConnectedElapsedRealtimeMs = 0L
        debugTunCaptureActive = false
        debugTunCaptureJob?.cancel()
        healthJob?.cancel()
        notificationStatsJob?.cancel()
        networkRecoveryJob?.cancel()
        if (networkCallbackRegistered) {
            val connectivity = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            try {
                connectivity?.unregisterNetworkCallback(physicalNetworkCallback)
            } catch (e: Exception) {
                Log.w(TAG, "Physical network callback cleanup failed: ${e.javaClass.simpleName}")
            }
            networkCallbackRegistered = false
        }
        serviceScope.launch {
            try {
                lifecycleMutex.withLock {
                    try {
                        XrayVpnEngine.getInstance(applicationContext).disconnect()
                    } finally {
                        tearDownTunInterface()
                    }
                }
            } finally {
                serviceScope.cancel()
            }
        }
        super.onDestroy()
    }
}
