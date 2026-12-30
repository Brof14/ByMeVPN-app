package com.example.bymevpn.vpn

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.util.Log
import com.example.bymevpn.data.api.ByMeApiClient
import com.example.bymevpn.data.api.ServerNode
import com.example.bymevpn.data.api.VpnSessionConfig
import com.example.bymevpn.data.settings.SettingsRepository
import com.example.bymevpn.data.storage.SecureTokenStorage
import com.example.bymevpn.data.subscription.SubscriptionManager
import com.example.bymevpn.data.subscription.ProfileApiRoutingPolicy
import com.example.bymevpn.vpn.xray.XrayConfigGenerator
import com.example.bymevpn.vpn.xray.XrayVpnEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume

/**
 * High-level VPN facade coordinating UI states, server selection, and Xray VLESS+Reality lifecycle.
 */
class VpnManager private constructor(private val context: Context) {

    companion object {
        private const val TAG = "VpnManager"
        private const val PING_CACHE_PREFS = "vpn_latency_cache"
        private const val PING_CACHE_PREFIX = "tcp_probe_"
        private const val MAX_LEAST_PING_OUTBOUNDS = 8

        @Volatile
        private var INSTANCE: VpnManager? = null

        fun getInstance(context: Context): VpnManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: VpnManager(context.applicationContext).also { INSTANCE = it }
            }
        }

        fun isVpnPrepared(context: Context): Boolean {
            return VpnService.prepare(context) == null
        }

        fun getVpnPrepareIntent(context: Context): Intent? = VpnService.prepare(context)

        fun startVpn(context: Context) {
            // Require a user-accepted prominent disclosure even from Quick Settings.
            if (!SecureTokenStorage.getInstance(context).isVpnDisclosureAccepted()) return
            val manager = getInstance(context)
            manager.connect()
        }

        fun stopVpn(context: Context) {
            getInstance(context).disconnect()
        }
    }

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val apiClient = ByMeApiClient(context)
    private val storage = SecureTokenStorage.getInstance(context)
    private val subscriptionManager = SubscriptionManager.getInstance(context)
    private val settingsRepo = SettingsRepository.getInstance(context)
    private val engine = XrayVpnEngine.getInstance(context)
    private val profileModePrefs = context.getSharedPreferences("vpn_profile_mode", Context.MODE_PRIVATE)
    private val _selectedProfileMode = MutableStateFlow(
        VpnProfileMode.fromStorageId(profileModePrefs.getString("selected_mode", null))
    )
    val selectedProfileMode: StateFlow<VpnProfileMode> = _selectedProfileMode.asStateFlow()

    private val _state = MutableStateFlow(VpnConnectionState.DISCONNECTED)
    val state: StateFlow<VpnConnectionState> = _state.asStateFlow()

    private val _currentServer = MutableStateFlow<ServerNode?>(null)
    val currentServer: StateFlow<ServerNode?> = _currentServer.asStateFlow()

    private val _availableServers = MutableStateFlow<List<ServerNode>>(emptyList())
    val availableServers: StateFlow<List<ServerNode>> = _availableServers.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    /** Human-readable reason why the server list could not be refreshed. */
    private val _serversError = MutableStateFlow<String?>(null)
    val serversError: StateFlow<String?> = _serversError.asStateFlow()

    private val _isLoadingServers = MutableStateFlow(false)
    val isLoadingServers: StateFlow<Boolean> = _isLoadingServers.asStateFlow()

    private val _isAutomaticServerSelected = MutableStateFlow(storage.isAutomaticServerSelectionEnabled())
    val isAutomaticServerSelected: StateFlow<Boolean> = _isAutomaticServerSelected.asStateFlow()

    private val _bytesIn = MutableStateFlow(0L)
    val bytesIn: StateFlow<Long> = _bytesIn.asStateFlow()

    private val _bytesOut = MutableStateFlow(0L)
    val bytesOut: StateFlow<Long> = _bytesOut.asStateFlow()

    private val _downloadSpeedBps = MutableStateFlow(0L)
    val downloadSpeedBps: StateFlow<Long> = _downloadSpeedBps.asStateFlow()

    private val _uploadSpeedBps = MutableStateFlow(0L)
    val uploadSpeedBps: StateFlow<Long> = _uploadSpeedBps.asStateFlow()

    private val _connectedSeconds = MutableStateFlow(0L)
    val connectedSeconds: StateFlow<Long> = _connectedSeconds.asStateFlow()

    private var timerJob: Job? = null
    private var bootstrapPromotionJob: Job? = null
    private var engineObserverJob: Job? = null
    private var reconnectJob: Job? = null
    private var connectionJob: Job? = null
    private var switchJob: Job? = null
    private var disconnectJob: Job? = null
    private var automaticPingJob: Job? = null
    @Volatile private var connectionRequested = false
    @Volatile private var activeReconnectLoop = false
    @Volatile private var reconnectAttemptSignal: CompletableDeferred<Boolean>? = null
    private val serverLoadMutex = Mutex()
    @Volatile private var automaticSelection = storage.isAutomaticServerSelectionEnabled()
    private val pingMutex = Mutex()

    init {
        scope.launch(Dispatchers.IO) {
            val hasAccountOrProfile = !storage.getAccessToken().isNullOrBlank() || storage.isExternalProfileMode()
            if (hasAccountOrProfile) {
                loadServers()
            }
            while (isActive) {
                delay(6L * 60 * 60 * 1000)
                if (!storage.getAccessToken().isNullOrBlank() || storage.isExternalProfileMode()) {
                    loadServers()
                }
            }
        }
        // Observe engine statistics
        scope.launch {
            engine.statistics.collect { stats ->
                _bytesIn.value = stats.bytesIn
                _bytesOut.value = stats.bytesOut
                _downloadSpeedBps.value = stats.downloadSpeedBps
                _uploadSpeedBps.value = stats.uploadSpeedBps
            }
        }
        // Keep Android Quick Settings tile synchronized with VPN state changes
        scope.launch {
            _state.collect {
                ByMeVpnTileService.requestTileSync(context)
            }
        }
    }

    internal fun onSubscriptionServersUpdated(servers: List<ServerNode>) {
        if (servers.isEmpty()) return
        scope.launch(Dispatchers.Main) {
            setServers(servers)
            _serversError.value = null
        }
    }

    suspend fun autoSelectFastestServer(): ServerNode? =
        selectProfileMode(VpnProfileMode.FASTEST)

    suspend fun selectProfileMode(mode: VpnProfileMode): ServerNode? = withContext(Dispatchers.IO) {
        val previousMode = _selectedProfileMode.value
        _selectedProfileMode.value = mode
        profileModePrefs.edit().putString("selected_mode", mode.storageId).apply()

        automaticSelection = true
        _isAutomaticServerSelected.value = true
        storage.setAutomaticServerSelectionEnabled(true)
        storage.saveSelectedServerCode(null)

        val servers = _availableServers.value
        if (servers.isEmpty()) return@withContext null
        val previousServerCode = _currentServer.value?.nodeCode
        val pings = refreshAllPings(force = true)
        val latestServers = _availableServers.value.ifEmpty { servers }
        val winner = pickAutomaticServer(profileCandidates(latestServers), pings)

        if (winner != null && (pings[winner.nodeCode] ?: winner.pingMs) <= 0) {
            Log.i(TAG, "Profile selection used fallback node because latency probes did not produce a positive result")
        }
        winner?.also { selected ->
            withContext(Dispatchers.Main) {
                if (automaticSelection) {
                    applyServerSelection(selected)
                    // Applying a profile to the already active node still requires
                    // regenerating the Xray config (DNS, ad filter, QUIC and xmux).
                    if (previousMode != mode && previousServerCode == selected.nodeCode &&
                        _state.value == VpnConnectionState.CONNECTED
                    ) {
                        switchJob?.cancel()
                        switchJob = scope.launch {
                            disconnectInternal()
                            disconnectJob?.join()
                            if (_currentServer.value?.nodeCode == selected.nodeCode) connect()
                        }
                    }
                }
            }
        }
    }

    private fun normalizedNetwork(value: String): String = when (value.trim().lowercase(java.util.Locale.ROOT)) {
        "splithttp" -> "xhttp"
        "raw" -> "raw"
        else -> value.trim().lowercase(java.util.Locale.ROOT)
    }

    private fun configSupportsProfile(
        config: VpnSessionConfig,
        mode: VpnProfileMode,
        advertisedNetwork: String = ""
    ): Boolean {
        val protocol = config.protocol.trim().lowercase(java.util.Locale.ROOT)
        val security = config.security.trim().lowercase(java.util.Locale.ROOT)
        val network = normalizedNetwork(config.network).ifBlank {
            normalizedNetwork(advertisedNetwork).ifBlank { "tcp" }
        }
        return when (mode) {
            VpnProfileMode.FASTEST ->
                protocol == "vless" && security == "reality" && network in setOf("tcp", "raw")
            VpnProfileMode.MOBILE ->
                protocol == "vless" && network == "xhttp"
        }
    }

    private fun supportsXhttp(node: ServerNode): Boolean {
        val advertised = normalizedNetwork(node.network)
        if (advertised == "xhttp") return true
        val cached = storage.getServerConfig(node.nodeCode)?.network.orEmpty()
        return normalizedNetwork(cached) == "xhttp"
    }

    private fun supportsTcpReality(node: ServerNode): Boolean {
        storage.getServerConfig(node.nodeCode)?.let {
            return configSupportsProfile(it, VpnProfileMode.FASTEST, node.network)
        }
        val network = normalizedNetwork(node.network).ifBlank { "tcp" }
        return node.protocol.contains("Reality", ignoreCase = true) && network in setOf("tcp", "raw")
    }

    private fun pickAutomaticServer(
        servers: List<ServerNode>,
        measuredPings: Map<String, Int> = emptyMap()
    ): ServerNode? = PingSelectionPolicy.pickBalancedServer(
        servers = servers,
        measuredPings = measuredPings,
        installSeed = storage.getInstallId(context)
    )

    private fun profileCandidates(servers: List<ServerNode>): List<ServerNode> =
        when (_selectedProfileMode.value) {
            VpnProfileMode.FASTEST -> servers.filter(::supportsTcpReality)
            VpnProfileMode.MOBILE -> servers.filter(::supportsXhttp)
        }

    /**
     * Resolves a bounded, compatible outbound pool for Xray's leastPing balancer.
     * The selected endpoint stays first as the deterministic fallback; other nodes
     * are added only after their complete, profile-compatible configurations exist.
     */
    private suspend fun resolveBalancerCandidates(
        primaryNode: ServerNode,
        primaryConfig: VpnSessionConfig,
        servers: List<ServerNode>,
        externalProfile: Boolean
    ): List<VpnSessionConfig> {
        val mode = _selectedProfileMode.value
        if (!automaticSelection || !configSupportsProfile(primaryConfig, mode, primaryNode.network)) {
            return listOf(primaryConfig)
        }

        // Secondary outbounds are optional. Never call /vpn/session for them while
        // the user is waiting for the primary tunnel to start: use only configurations
        // already cached by prior server loading or latency checks.
        val profileServers = profileCandidates(servers)
            .filter { it.connectionCheck >= 0 }
            .ifEmpty { profileCandidates(servers) }
        if (profileServers.isEmpty()) return listOf(primaryConfig)

        // Keep the outbound pool installation-specific as well as the primary node.
        // Otherwise Xray's leastPing balancer can make every installation converge
        // on the same lowest-latency endpoint even after primary selection was balanced.
        val hasMeasuredLatency = profileServers.any { it.pingMs > 0 }
        val ordered = if (hasMeasuredLatency) {
            profileServers.sortedWith(
                compareBy<ServerNode>(
                    { it.pingMs.takeIf { value -> value > 0 } ?: Int.MAX_VALUE },
                    { it.loadPercent.takeIf { value -> value in 0..100 } ?: Int.MAX_VALUE },
                    { it.nodeCode }
                )
            )
        } else {
            val loadRanked = profileServers.sortedWith(
                compareBy<ServerNode>(
                    { it.loadPercent.takeIf { value -> value in 0..100 } ?: Int.MAX_VALUE },
                    { it.countryCode },
                    { it.nodeCode }
                )
            )
            val uniqueCountries = loadRanked.distinctBy {
                it.countryCode.ifBlank { it.nodeCode }
            }
            uniqueCountries + loadRanked.filterNot { node ->
                uniqueCountries.any { it.nodeCode == node.nodeCode }
            }
        }

        val bestPing = ordered.first().pingMs.takeIf { it > 0 }
        val fastCluster = if (bestPing != null) {
            val tolerance = maxOf(25, bestPing / 4)
            val close = ordered.filter { it.pingMs > 0 && it.pingMs <= bestPing + tolerance }
            val uniqueCountries = close.distinctBy {
                it.countryCode.ifBlank { it.nodeCode }
            }
            uniqueCountries + close.filterNot { node ->
                uniqueCountries.any { it.nodeCode == node.nodeCode }
            }
        } else {
            ordered
        }
        if (fastCluster.isEmpty()) return listOf(primaryConfig)

        val shardCount = minOf(3, fastCluster.size)
        val shard = Math.floorMod(storage.getInstallId(context).hashCode(), shardCount)
        val selectedNodes = fastCluster.filterIndexed { index, _ ->
            index % shardCount == shard
        }
        val candidates = selectedNodes
            .filterNot { it.nodeCode == primaryNode.nodeCode }
            .take(MAX_LEAST_PING_OUTBOUNDS - 1)

        val cachedPool = withContext(Dispatchers.IO) {
            candidates.mapNotNull { node ->
                storage.getServerConfig(
                    node.nodeCode,
                    allowStaleImportedConfig = externalProfile
                )?.takeIf { candidate ->
                    configSupportsProfile(candidate, mode, node.network) &&
                        XrayConfigGenerator.isSessionConfigValid(candidate)
                }
            }
        }

        val primaryKey = configIdentity(primaryConfig)
        val secondary = cachedPool
            .distinctBy(::configIdentity)
            .filterNot { configIdentity(it) == primaryKey }
        return (listOf(primaryConfig) + secondary).take(MAX_LEAST_PING_OUTBOUNDS)
    }

    private fun configIdentity(config: VpnSessionConfig): String =
        listOf(
            config.protocol, config.server, config.port.toString(), config.uuid,
            config.security, config.network, config.serverName, config.publicKey, config.shortId
        ).joinToString("\u0000")

    suspend fun refreshAllPings(
        onlyWhenDisconnected: Boolean = false,
        force: Boolean = false,
        allowWhileConnecting: Boolean = false
    ): Map<String, Int> = withContext(Dispatchers.IO) { pingMutex.withLock {
        // Automatic refreshes can queue behind a manual measurement. Do not
        // start another set of native probes if connection began meanwhile.
        if (onlyWhenDisconnected && _state.value != VpnConnectionState.DISCONNECTED) return@withContext emptyMap()
        if (!allowWhileConnecting && (_state.value == VpnConnectionState.CONNECTING || _state.value == VpnConnectionState.DISCONNECTING)) {
            return@withContext emptyMap()
        }
        val servers = _availableServers.value
        if (servers.isEmpty()) return@withContext emptyMap()
        val queuedCodes = servers.mapTo(hashSetOf()) { it.nodeCode }

        try {
            val storage = SecureTokenStorage.getInstance(context)
            val cache = context.getSharedPreferences(PING_CACHE_PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val accountToken = storage.getAccessToken().orEmpty()
            val accountId = storage.getCachedUser()?.id
            val cachedPings = linkedMapOf<String, Int>()
            val targets = mutableListOf<Pair<String, com.example.bymevpn.data.api.VpnSessionConfig>>()
            val cacheKeys = mutableMapOf<String, String>()
            val externalProfile = storage.isExternalProfileMode()

            // The server list can arrive before endpoint configs (for example after a
            // fresh login). Refresh the authenticated server response once to populate
            // them; request individual configs only if the response still omitted one.
            // External profiles must provide their own endpoints.
            withContext(Dispatchers.Main) {
                _availableServers.value = _availableServers.value.map { node ->
                    if (node.nodeCode in queuedCodes && node.pingMs <= 0) node.copy(pingMs = -3) else node
                }
            }
            if (!externalProfile && accountToken.isNotBlank() &&
                servers.any { storage.getServerConfig(it.nodeCode) == null }
            ) {
                try {
                    apiClient.getServers()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // The per-node session request below is the fallback when /servers
                    // cannot return endpoint configs for this account/device yet.
                }
            }
            val configSemaphore = Semaphore(com.example.bymevpn.data.PingTester.MAX_CONCURRENT_PROBES)
            val resolvedConfigs = coroutineScope {
                servers.map { node ->
                    async {
                        configSemaphore.withPermit {
                            val existing = storage.getServerConfig(
                                node.nodeCode,
                                allowStaleImportedConfig = externalProfile
                            )
                            val config = existing ?: if (!externalProfile) {
                                try {
                                    if (accountToken.isBlank()) null else {
                                        val fresh = apiClient.createVpnSession(node.nodeCode)
                                        val stored = storage.withCurrentAccount(accountToken) {
                                            if (storage.getCachedUser()?.id != accountId) false
                                            else {
                                                storage.saveServerConfig(node.nodeCode, fresh)
                                                true
                                            }
                                        }
                                        fresh.takeIf { stored == true }
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                            } else null
                            node.nodeCode to config
                        }
                    }
                }.awaitAll().toMap()
            }
            for (node in servers) {
                val cfg = resolvedConfigs[node.nodeCode]
                if (cfg == null || cfg.server.isBlank() || cfg.port !in 1..65535) {
                    withContext(Dispatchers.Main) {
                        _availableServers.value = _availableServers.value.map { current ->
                            if (current.nodeCode == node.nodeCode) current.copy(pingMs = -5) else current
                        }
                    }
                    continue
                }
                val cacheKey = pingCacheKey(node.nodeCode, cfg)
                cacheKeys[node.nodeCode] = cacheKey
                val checkedAt = cache.getLong("${cacheKey}_at", 0L)
                val cachedValue = cache.getInt("${cacheKey}_ping", -1)
                val age = now - checkedAt
                if (!force && checkedAt > 0L && PingSelectionPolicy.shouldUseCachedPing(cachedValue, age)) {
                    cachedPings[node.nodeCode] = cachedValue
                } else {
                    targets += node.nodeCode to cfg
                }
            }

            if (cachedPings.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    _availableServers.value = _availableServers.value.map { node ->
                        cachedPings[node.nodeCode]?.let { node.copy(pingMs = if (it > 0) it else -2) } ?: node
                    }
                    _currentServer.value?.let { current ->
                        cachedPings[current.nodeCode]?.let { _currentServer.value = current.copy(pingMs = if (it > 0) it else -2) }
                    }
                }
            }
            if (targets.isEmpty()) return@withContext cachedPings
            if (!allowWhileConnecting && (_state.value == VpnConnectionState.CONNECTING || _state.value == VpnConnectionState.DISCONNECTING)) {
                return@withContext cachedPings
            }
            val targetCodes = targets.mapTo(hashSetOf()) { it.first }
            withContext(Dispatchers.Main) {
                _availableServers.value = _availableServers.value.map { node ->
                    if (node.nodeCode in targetCodes) node.copy(pingMs = -4) else node
                }
            }
            val pings = com.example.bymevpn.data.PingTester.measureTunnelDelays(
                context = context.applicationContext,
                targets = targets,
                onChecking = { nodeCode ->
                    withContext(Dispatchers.Main) {
                        _availableServers.value = _availableServers.value.map { node ->
                            if (node.nodeCode == nodeCode) node.copy(pingMs = -3) else node
                        }
                    }
                },
                onMeasured = { nodeCode, ping ->
                    cacheKeys[nodeCode]?.let { cacheKey ->
                        cache.edit()
                            .putLong("${cacheKey}_at", System.currentTimeMillis())
                            .putInt("${cacheKey}_ping", ping)
                            .apply()
                    }
                    withContext(Dispatchers.Main) {
                        _availableServers.value = _availableServers.value.map { node ->
                            if (node.nodeCode == nodeCode) {
                                node.copy(
                                    pingMs = if (ping > 0) ping else -2,
                                    connectionCheck = if (ping > 0 && node.connectionCheck < 0) 0 else node.connectionCheck
                                )
                            } else node
                        }
                        _currentServer.value?.takeIf { it.nodeCode == nodeCode }?.let { current ->
                            _currentServer.value = current.copy(
                                pingMs = if (ping > 0) ping else -2,
                                connectionCheck = if (ping > 0 && current.connectionCheck < 0) 0 else current.connectionCheck
                            )
                        }
                    }
                },
                profileMode = _selectedProfileMode.value
            )
            cachedPings + pings
        } finally {
            // A connection start can cancel the preflight. Never leave the sheet's
            // progress indicator stuck after cancellation or a core initialization error.
            withContext(NonCancellable + Dispatchers.Main) {
                _availableServers.value = _availableServers.value.map { node ->
                        if (node.nodeCode in queuedCodes && (node.pingMs == -3 || node.pingMs == -4)) {
                        node.copy(pingMs = -1)
                    } else node
                }
            }
        }
    } }

    private fun pingCacheKey(
        nodeCode: String,
        config: com.example.bymevpn.data.api.VpnSessionConfig
    ): String {
        val material = "$nodeCode\u0000${config.copy(expiresAt = null)}"
        val digest = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return "$PING_CACHE_PREFIX$hex"
    }

    private fun cachedPing(nodeCode: String, now: Long = System.currentTimeMillis()): Int? {
        val config = storage.getServerConfig(nodeCode) ?: return null
        if (config.server.isBlank()) return null

        val key = pingCacheKey(nodeCode, config)
        val cache = context.getSharedPreferences(PING_CACHE_PREFS, Context.MODE_PRIVATE)
        val checkedAt = cache.getLong("${key}_at", 0L)
        val cachedValue = cache.getInt("${key}_ping", -1)
        if (checkedAt <= 0L || !PingSelectionPolicy.shouldUseCachedPing(cachedValue, now - checkedAt)) return null

        // Keep a recent failed measurement distinguishable from a server that
        // has never been checked, just as refreshAllPings does.
        return cachedValue.let { if (it > 0) it else -2 }
    }

    fun setServers(servers: List<ServerNode>) {
        // Server refreshes recreate ServerNode objects. Rehydrate their recent
        // measurements locally so a refresh/connect cannot erase the ping UI.
        val cachedNodes = storage.getServerNodes()
        val sourceNodes = if (cachedNodes.size > servers.size) cachedNodes else servers
        val sorted = sourceNodes.map { node ->
            cachedPing(node.nodeCode)?.let { node.copy(pingMs = it) } ?: node
        }
        _availableServers.value = sorted
        val savedCode = storage.getSelectedServerCode()
        val manualSelection = !automaticSelection
        val preferred = if (manualSelection && !savedCode.isNullOrBlank()) {
            sorted.firstOrNull { it.nodeCode == savedCode }
        } else null
        val defaultCandidates = profileCandidates(sorted)
        val defaultServer = when {
            manualSelection && !savedCode.isNullOrBlank() -> preferred
            else -> preferred ?: pickAutomaticServer(defaultCandidates) ?: sorted.firstOrNull()
        }
        val previousServer = _currentServer.value
        val currentCode = if (manualSelection) {
            savedCode ?: previousServer?.nodeCode
        } else {
            previousServer?.nodeCode
        }
        val tunnelInTransitionOrActive = _state.value in setOf(
            VpnConnectionState.CONNECTING,
            VpnConnectionState.CONNECTED,
            VpnConnectionState.DISCONNECTING
        )
        val resolvedServer = PingSelectionPolicy.chooseCurrentServer(
            servers = sorted,
            currentCode = currentCode,
            defaultServer = defaultServer,
            automaticSelection = automaticSelection,
            tunnelActive = tunnelInTransitionOrActive
        )
        _currentServer.value = resolvedServer ?: previousServer?.takeIf {
            manualSelection && tunnelInTransitionOrActive && it.nodeCode == currentCode
        }

        // Ping scans run only while idle. Cached and already completed measurements
        // remain available to automatic selection, while a connection start is never
        // delayed or slowed by unfinished background probes.
        if (sorted.isNotEmpty() && automaticSelection &&
            _state.value == VpnConnectionState.DISCONNECTED
        ) {
            automaticPingJob?.cancel()
            automaticPingJob = scope.launch {
                val pings = refreshAllPings(allowWhileConnecting = true)
                if (automaticSelection && _state.value == VpnConnectionState.DISCONNECTED) {
                    val winner = pickAutomaticServer(profileCandidates(_availableServers.value), pings)
                    if (winner != null) applyServerSelection(winner)
                }
            }
        }
    }

    suspend fun loadServers(forceRefresh: Boolean = false): Result<List<ServerNode>> {
        // Startup requests share an in-flight load. An explicit refresh waits for
        // that load, then performs one fresh request instead of returning its cache.
        if (forceRefresh) {
            serverLoadMutex.lock()
        } else if (!serverLoadMutex.tryLock()) {
            return Result.success(_availableServers.value)
        }
        _isLoadingServers.value = true
        return try {
            loadServersLocked(forceRefresh)
        } finally {
            _isLoadingServers.value = false
            serverLoadMutex.unlock()
        }
    }

    private fun serverLoadFailure(message: String, cause: Throwable? = null): Result<List<ServerNode>> {
        _serversError.value = message
        // Keep a previously delivered list: a failed refresh must not erase known servers.
        if (_availableServers.value.isEmpty()) {
            _currentServer.value = null
        }
        return Result.failure(cause ?: IllegalStateException(message))
    }

    private suspend fun loadServersLocked(forceRefresh: Boolean): Result<List<ServerNode>> = withContext(Dispatchers.IO) {
        try {
            if (!ProfileApiRoutingPolicy.useAccountApi(storage.isExternalProfileMode())) {
                val importedNodes = storage.getServerNodes()
                if (importedNodes.isNotEmpty()) {
                    setServers(importedNodes)
                    _serversError.value = null
                    if (!storage.getSubscriptionUrl().isNullOrBlank()) {
                        scope.launch {
                            if (subscriptionManager.refreshStatus().isSuccess) {
                                val refreshed = storage.getServerNodes()
                                if (refreshed.isNotEmpty()) setServers(refreshed)
                            }
                        }
                    }
                    return@withContext Result.success(importedNodes)
                }
                return@withContext serverLoadFailure(
                    if (com.example.bymevpn.data.LocaleManager.isRussian(context))
                        "Не найдены импортированные серверы"
                    else "No imported servers were found"
                )
            }

            // 1. Show the last saved subscription list immediately, then refresh it in the background.
            val subUrl = storage.getSubscriptionUrl()
            if (!subUrl.isNullOrBlank()) {
                val saved = storage.getServerNodes()
                if (saved.isNotEmpty()) {
                    setServers(saved)
                    _serversError.value = null
                    if (!forceRefresh) {
                        scope.launch {
                            try {
                                val refreshed = apiClient.getServers()
                                if (refreshed.isNotEmpty()) {
                                    setServers(refreshed)
                                    _serversError.value = null
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w(TAG, "Background server refresh failed: ${e.javaClass.simpleName}")
                            }
                        }
                        Log.d(TAG, "Serving saved subscription list (${saved.size} nodes)")
                        return@withContext Result.success(saved)
                    }
                }
                // No local panel list exists yet. The /servers request below waits for
                // the first complete subscription feed instead of racing it in the background.
            }

            // API-only accounts also need an offline list, scoped to the signed-in account.
            val ownerId = storage.getCachedUser()?.id.orEmpty()
            val apiCache = storage.getApiServerCache(ownerId)
            if (apiCache != null) {
                setServers(apiCache.nodes)
                _serversError.value = null
                if (!forceRefresh && subUrl.isNullOrBlank() && isServerCacheFresh(apiCache.savedAt, System.currentTimeMillis())) {
                    Log.d(TAG, "Serving fresh cached API list (${apiCache.nodes.size} nodes)")
                    return@withContext Result.success(apiCache.nodes)
                }
            }

            // 2. Fetch directly from backend API
            var serverRequestError: Throwable? = null
            val servers = try {
                apiClient.getServers()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                serverRequestError = e
                val apiError = e as? com.example.bymevpn.data.api.ApiError
                if (apiError != null) {
                    Log.w(
                        TAG,
                        "Server list request failed (code=${apiError.code}, status=${apiError.httpStatusCode ?: "n/a"}, correlation=${apiError.correlationId ?: "n/a"})"
                    )
                } else {
                    Log.w(TAG, "Server list request failed: ${e.javaClass.simpleName}")
                }
                emptyList()
            }
            if (ownerId.isNotBlank() && storage.getCachedUser()?.id != ownerId) {
                return@withContext Result.failure(IllegalStateException("Account changed while loading servers"))
            }
            if (servers.isNotEmpty()) {
                if (ownerId.isNotBlank() && storage.getCachedUser()?.id == ownerId) {
                    storage.saveApiServerCache(ownerId, servers, System.currentTimeMillis())
                }
                setServers(servers)
                _serversError.value = null
                Log.d(TAG, "Loaded ${servers.size} servers from the API")
                return@withContext Result.success(servers)
            }

            if (apiCache != null && storage.getCachedUser()?.id == ownerId) {
                Log.d(TAG, "API returned no servers; keeping cached list (${apiCache.nodes.size} nodes)")
                return@withContext Result.success(apiCache.nodes)
            }

            // 3. Fallback to existing valid cached configs in local storage
            val cachedConfigs = storage.getServerConfigs()
            if (cachedConfigs.isNotEmpty()) {
                val savedNodes = storage.getServerNodes().associateBy { it.nodeCode }
                val localNodes = cachedConfigs.map { (code, cfg) ->
                    savedNodes[code] ?: run {
                    val protocol = if (cfg.protocol.equals("hysteria2", true)) "Hysteria 2"
                        else if (cfg.security.equals("reality", true)) "VLESS Reality" else "VLESS ${cfg.security.uppercase()}"
                    ServerNode(
                        nodeCode = code,
                        country = "Сервер",
                        countryCode = "",
                        city = "",
                        flag = "🌐",
                        pingMs = -1,
                        loadPercent = 0,
                        isPremium = false,
                        protocol = protocol,
                        displayName = "Сервер • $protocol"
                    )
                    }
                }
                setServers(localNodes)
                _serversError.value = null
                return@withContext Result.success(localNodes)
            }

            val isRu = com.example.bymevpn.data.LocaleManager.isRussian(context)
            val currentStatus = subscriptionManager.subscriptionStatus.value
            val message = serverRequestError?.let {
                VpnConnectionErrorMapper.subscriptionRequiredMessage(
                    error = it,
                    isRussian = isRu,
                    trialAvailable = currentStatus?.trialAvailable == true,
                    accessActive = currentStatus?.isUsable == true
                ) ?: VpnConnectionErrorMapper.deviceLimitMessage(it, isRu)
            }
                ?: if (isRu)
                    "Серверы не загрузились. Если доступа нет, проверьте лимит устройств: «Аккаунт» → «Мои устройства»."
                else "Servers could not be loaded. If access is unavailable, check your device limit: Account → My devices."
            serverLoadFailure(message)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load servers: ${e.javaClass.simpleName}")
            val isRu = com.example.bymevpn.data.LocaleManager.isRussian(context)
            serverLoadFailure(
                if (isRu) "Не удалось обновить список серверов" else "Could not refresh the server list",
                e
            )
        }
    }

    fun selectServer(server: ServerNode) {
        val previousMode = _selectedProfileMode.value
        val previousServerCode = _currentServer.value?.nodeCode
        val shouldRebuildSameNode = previousMode != VpnProfileMode.FASTEST &&
            previousServerCode == server.nodeCode &&
            _state.value in setOf(VpnConnectionState.CONNECTED, VpnConnectionState.CONNECTING)

        automaticSelection = false
        _isAutomaticServerSelected.value = false
        storage.setAutomaticServerSelectionEnabled(false)
        storage.saveSelectedServerCode(server.nodeCode)

        // Manual choices are TCP/Reality nodes. Do not retain the mobile XHTTP
        // profile, which disables QUIC and is not applicable to these nodes.
        _selectedProfileMode.value = VpnProfileMode.FASTEST
        profileModePrefs.edit().putString("selected_mode", VpnProfileMode.FASTEST.storageId).apply()

        applyServerSelection(server)
        if (shouldRebuildSameNode) {
            switchJob?.cancel()
            switchJob = scope.launch {
                disconnectInternal()
                disconnectJob?.join()
                if (_currentServer.value?.nodeCode == server.nodeCode) connect()
            }
        }
    }

    private fun applyServerSelection(server: ServerNode) {
        val prevServer = _currentServer.value
        _currentServer.value = server

        // Serialize the switch after actual teardown rather than guessing a 500 ms delay.
        if (_state.value in setOf(VpnConnectionState.CONNECTED, VpnConnectionState.CONNECTING) && prevServer?.nodeCode != server.nodeCode) {
            switchJob?.cancel()
            switchJob = scope.launch {
                disconnectInternal()
                disconnectJob?.join()
                if (_currentServer.value?.nodeCode == server.nodeCode) connect()
            }
        }
    }

    fun clearErrorMessage() {
        _errorMessage.value = null
    }

    /** A restarted Android service has lost its TUN descriptor even if the app process survived. */
    fun prepareForServiceRestore() {
        connectionJob?.cancel()
        bootstrapPromotionJob?.cancel()
        reconnectJob?.cancel()
        connectionRequested = false
        _errorMessage.value = null
        _state.value = VpnConnectionState.DISCONNECTED
    }

    /** Fail a system-triggered restore that has not reached a terminal state. */
    fun abortServiceRestore(): Boolean {
        if (_state.value == VpnConnectionState.CONNECTED) return false
        connectionRequested = false
        connectionJob?.cancel()
        connectionJob = null
        reconnectJob?.cancel()
        reconnectJob = null
        bootstrapPromotionJob?.cancel()
        bootstrapPromotionJob = null
        stopTimer()
        _state.value = VpnConnectionState.ERROR
        _errorMessage.value = if (com.example.bymevpn.data.LocaleManager.isRussian(context))
            "Не удалось восстановить VPN. Откройте приложение и попробуйте подключиться снова."
        else "Could not restore the VPN. Open the app and try connecting again."
        ByMeVpnService.stop(context)
        return true
    }

    fun connect() {
        if (_state.value == VpnConnectionState.CONNECTING || _state.value == VpnConnectionState.CONNECTED || _state.value == VpnConnectionState.DISCONNECTING) {
            return
        }
        activeReconnectLoop = false
        reconnectJob?.cancel()
        reconnectJob = null

        val pendingPingJob = automaticPingJob
        val currentPing = _currentServer.value?.pingMs ?: -1
        if (automaticSelection && currentPing <= 0 && pendingPingJob?.isActive == true) {
            // The replacement TCP probe is deliberately short. Give it a bounded
            // window to pick a measured fastest node before falling back to the
            // stable, installation-balanced pool.
            _state.value = VpnConnectionState.CONNECTING
            scope.launch {
                withTimeoutOrNull(1_100L) { pendingPingJob.join() }
                if (pendingPingJob.isActive) pendingPingJob.cancel()
                if (automaticPingJob === pendingPingJob) automaticPingJob = null
                if (_state.value == VpnConnectionState.CONNECTING && !connectionRequested) {
                    connectInternal(fromReconnect = false)
                }
            }
            return
        }

        automaticPingJob?.cancel()
        automaticPingJob = null
        connectInternal(fromReconnect = false)
    }

    private fun connectInternal(fromReconnect: Boolean) {
        // Use the latest completed/cached measurements. A pending automatic scan has
        // already been cancelled by connect() so it cannot delay native startup.
        connectionRequested = true
        _state.value = VpnConnectionState.CONNECTING
        if (!fromReconnect) _errorMessage.value = null
        connectionJob = scope.launch {

            try {
                val externalProfile = storage.isExternalProfileMode()
                if (externalProfile && !subscriptionManager.canConnect()) {
                    _state.value = VpnConnectionState.ERROR
                    _errorMessage.value = if (com.example.bymevpn.data.LocaleManager.isRussian(context))
                        "Внешняя подписка истекла или её конфигурации недоступны. Обновите ссылку подписки."
                    else "The external subscription has expired or its configuration is unavailable. Refresh the subscription link."
                    abortReconnectForAccessFailure()
                    ByMeVpnService.stop(context)
                    return@launch
                }

                // 1. Verify subscription entitlement
                if (!externalProfile && (!subscriptionManager.canConnect() ||
                    subscriptionManager.subscriptionStatus.value?.entitlementBootstrap == true
                )) {
                    // Always ask the account API for the authoritative signed snapshot.
                    // A newly installed device may not yet have a device-bound token, so
                    // the normal status refresh alone cannot authorize its first tunnel.
                    subscriptionManager.refreshStatus(forceBackend = true)
                    coroutineContext.ensureActive()
                    if (!subscriptionManager.canConnect() ||
                        subscriptionManager.subscriptionStatus.value?.entitlementBootstrap == true
                    ) {
                        val status = subscriptionManager.subscriptionStatus.value
                        if (status?.isUsable == true) {
                            // /servers is the backend's first-device bootstrap handshake:
                            // it validates the account and panel slot and may issue a
                            // short, device-bound entitlement. The client completes
                            // the HWID subscription fetch before returning these nodes.
                            val bootstrapServers = apiClient.getServers(awaitSubscriptionRefresh = true)
                            if (bootstrapServers.isNotEmpty()) setServers(bootstrapServers)
                            coroutineContext.ensureActive()
                            if (!subscriptionManager.canConnect()) {
                                subscriptionManager.refreshStatus(forceBackend = true)
                            }
                        }
                    }
                    coroutineContext.ensureActive()
                    if (!subscriptionManager.canConnect()) {
                        _state.value = VpnConnectionState.ERROR
                        val isRu = com.example.bymevpn.data.LocaleManager.isRussian(context)
                        _errorMessage.value = VpnConnectionErrorMapper.subscriptionRequiredMessage(
                            isRussian = isRu,
                            trialAvailable = subscriptionManager.subscriptionStatus.value?.trialAvailable == true,
                            accessActive = subscriptionManager.subscriptionStatus.value?.isUsable == true
                        )
                        abortReconnectForAccessFailure()
                        ByMeVpnService.stop(context)
                        return@launch
                    }
                }

                // 2. Resolve the saved manual node before considering any automatic fallback.
                var targetServer = _currentServer.value
                if (targetServer == null) {
                    val servers = loadServers().getOrThrow()
                    val savedManualCode = storage.getSelectedServerCode().takeIf { !automaticSelection }
                    if (!savedManualCode.isNullOrBlank()) {
                        targetServer = servers.firstOrNull { it.nodeCode == savedManualCode }
                            ?: storage.getServerNodes().firstOrNull { it.nodeCode == savedManualCode }

                        // A cached /servers summary may contain only one node while the
                        // panel subscription contains the full list. Force that full feed
                        // once before reporting the selected node as unavailable.
                        if (targetServer == null && !externalProfile) {
                            val refreshed = apiClient.getServers(awaitSubscriptionRefresh = true)
                            if (refreshed.isNotEmpty()) {
                                setServers(refreshed)
                                targetServer = refreshed.firstOrNull { it.nodeCode == savedManualCode }
                            }
                        }
                        targetServer ?: throw IllegalStateException(
                            if (com.example.bymevpn.data.LocaleManager.isRussian(context))
                                "Выбранный сервер временно недоступен. Выберите другой сервер или обновите список."
                            else
                                "The selected server is temporarily unavailable. Choose another server or refresh the list."
                        )
                    } else {
                        val selectableServers = if (automaticSelection) profileCandidates(servers) else servers
                        targetServer = if (automaticSelection) {
                            pickAutomaticServer(selectableServers)
                        } else {
                            selectableServers.firstOrNull()
                        }
                            ?: throw IllegalStateException(
                                if (com.example.bymevpn.data.LocaleManager.isRussian(context)) {
                                    if (_selectedProfileMode.value == VpnProfileMode.MOBILE)
                                        "Нет доступных XHTTP-узлов для мобильного режима"
                                    else "Нет доступных TCP Reality-узлов для автоматического режима"
                                } else {
                                    if (_selectedProfileMode.value == VpnProfileMode.MOBILE)
                                        "No XHTTP nodes are available for Mobile Internet mode"
                                    else "No TCP Reality nodes are available for Fastest mode"
                                }
                            )
                    }
                    _currentServer.value = targetServer
                }

                // 3. Refresh actual VPN endpoints before reading a cached session.
                // Existing devices can use configurations returned directly by
                // /servers; only a first-device bootstrap must wait for the feed
                // fetch that registers its HWID with the panel.
                val subscriptionSnapshot = subscriptionManager.subscriptionStatus.value
                val cachedEndpoint = storage.getServerConfig(
                    targetServer.nodeCode,
                    allowStaleImportedConfig = externalProfile
                )
                val canUseCachedEndpoint = !externalProfile &&
                    ConnectionCachePolicy.canUseCachedEndpoint(
                        hasFreshEndpoint = cachedEndpoint != null,
                        hasUsableSubscription = subscriptionSnapshot?.isUsable == true,
                        requiresDeviceBootstrap = subscriptionSnapshot?.entitlementBootstrap == true
                    )
                val latestServers = if (!ProfileApiRoutingPolicy.useAccountApi(externalProfile)) {
                    storage.getServerNodes()
                } else if (canUseCachedEndpoint) {
                    // The cached endpoint is signed/validated and within its six-hour
                    // cache window. Avoid a blocking /servers round-trip on every reconnect.
                    // The normal server-list refresh on app launch keeps this cache current.
                    Log.d(TAG, "Using fresh cached endpoint for fast VPN startup")
                    emptyList()
                } else try {
                    val needsPanelRegistration =
                        subscriptionManager.subscriptionStatus.value?.entitlementBootstrap == true
                    apiClient.getServers(awaitSubscriptionRefresh = needsPanelRegistration)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val apiError = e as? com.example.bymevpn.data.api.ApiError
                    val transientApiFailure = apiError?.code in setOf(
                        "NETWORK_ERROR", "HTTP_502", "HTTP_503", "HTTP_504"
                    )
                    if (!transientApiFailure && e !is java.io.IOException) throw e
                    Log.w(TAG, "Endpoint refresh unavailable; using time-limited offline configuration")
                    emptyList()
                }
                coroutineContext.ensureActive()
                if (latestServers.isNotEmpty()) {
                    val subUrlPresent = !storage.getSubscriptionUrl().isNullOrBlank()
                    val currentSnapshot = _availableServers.value
                    val cachedSubscriptionNodes = storage.getServerNodes()
                    val existingOrSaved = if (
                        cachedSubscriptionNodes.isNotEmpty() &&
                        cachedSubscriptionNodes.size > currentSnapshot.size
                    ) cachedSubscriptionNodes else currentSnapshot.ifEmpty { cachedSubscriptionNodes }
                    val mergedServers = if (externalProfile) {
                        latestServers
                    } else {
                        ServerListMergePolicy.chooseServers(
                            apiNodes = latestServers,
                            subscriptionNodes = existingOrSaved,
                            hasSubscriptionUrl = subUrlPresent
                        )
                    }
                    val preferredCode = targetServer.nodeCode
                    val selectableServers = if (automaticSelection) profileCandidates(mergedServers) else mergedServers
                    targetServer = (if (automaticSelection) {
                        pickAutomaticServer(selectableServers)
                    } else {
                        selectableServers.firstOrNull { it.nodeCode == preferredCode }
                    }) ?: throw IllegalStateException(
                            if (com.example.bymevpn.data.LocaleManager.isRussian(context)) {
                                if (_selectedProfileMode.value == VpnProfileMode.MOBILE)
                                    "Нет доступных XHTTP-узлов для мобильного режима"
                                else "Нет доступных TCP Reality-узлов для автоматического режима"
                            } else {
                                if (_selectedProfileMode.value == VpnProfileMode.MOBILE)
                                    "No XHTTP nodes are available for Mobile Internet mode"
                                else "No TCP Reality nodes are available for Fastest mode"
                            }
                        )
                    setServers(mergedServers)
                    _currentServer.value = targetServer
                }

                // A cached currentServer can predate the selected profile. Revalidate it
                // even when the API refresh failed and the cached endpoint list is used.
                if (automaticSelection && profileCandidates(_availableServers.value).none { it.nodeCode == targetServer.nodeCode }) {
                    val compatibleServers = profileCandidates(_availableServers.value)
                    targetServer = pickAutomaticServer(compatibleServers)
                        ?: throw IllegalStateException(
                            if (com.example.bymevpn.data.LocaleManager.isRussian(context)) {
                                if (_selectedProfileMode.value == VpnProfileMode.MOBILE)
                                    "Нет доступных XHTTP-узлов для мобильного режима"
                                else "Нет доступных TCP Reality-узлов для автоматического режима"
                            } else {
                                if (_selectedProfileMode.value == VpnProfileMode.MOBILE)
                                    "No XHTTP nodes are available for Mobile Internet mode"
                                else "No TCP Reality nodes are available for Fastest mode"
                            }
                        )
                    _currentServer.value = targetServer
                }

                if (automaticSelection) {
                    // Latency probes are diagnostics, not a prerequisite for connecting.
                    // Use measurements already available and never delay tunnel startup
                    // while a background probe is still running.
                    val measuredBest = pickAutomaticServer(
                        profileCandidates(_availableServers.value)
                    )
                    if (measuredBest != null && measuredBest.pingMs > 0) {
                        targetServer = measuredBest
                        _currentServer.value = measuredBest
                    }
                }

                // 4. Use the freshly imported subscription/API session (if present);
                // otherwise ask for a session. Never manufacture a VPN endpoint.
                val sessionConfig = if (externalProfile) {
                    storage.getServerConfig(targetServer.nodeCode, allowStaleImportedConfig = true)
                        ?: run {
                            subscriptionManager.refreshStatus().getOrThrow()
                            storage.getServerConfig(targetServer.nodeCode, allowStaleImportedConfig = true)
                        }
                        ?: throw IllegalStateException(
                            if (com.example.bymevpn.data.LocaleManager.isRussian(context))
                                "В конфигурации внешней подписки нет выбранного сервера"
                            else "The selected server is missing from the external profile"
                        )
                } else storage.getServerConfig(targetServer.nodeCode) ?: try {
                    // Refresh expired or legacy endpoint data before connecting. This
                    // lets DNS/backend changes take effect without keeping old IPs forever.
                    subscriptionManager.refreshStatus()
                    coroutineContext.ensureActive()
                    storage.getServerConfig(targetServer.nodeCode)
                        ?: apiClient.createVpnSession(targetServer.nodeCode)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    coroutineContext.ensureActive()
                    val isRu = com.example.bymevpn.data.LocaleManager.isRussian(context)
                    val rawMsg = e.message ?: ""
                    val deviceLimitMessage = VpnConnectionErrorMapper.deviceLimitMessage(e, isRu)
                    val subscriptionRequiredMessage = VpnConnectionErrorMapper.subscriptionRequiredMessage(
                        e,
                        isRu,
                        subscriptionManager.subscriptionStatus.value?.trialAvailable == true,
                        subscriptionManager.subscriptionStatus.value?.isUsable == true
                    )
                    val msg = when {
                        deviceLimitMessage != null -> deviceLimitMessage
                        subscriptionRequiredMessage != null -> subscriptionRequiredMessage
                        rawMsg.contains("NODE_PROVISIONING_NOT_CONFIGURED", ignoreCase = true) ||
                        rawMsg.contains("not configured", ignoreCase = true) -> {
                            if (isRu) "VPN-узлы сейчас настраиваются на сервере (VPN недоступен)"
                            else "VPN nodes are currently being configured on server (VPN unavailable)"
                        }
                        rawMsg.contains("503") -> {
                            if (isRu) "Сервис VPN временно недоступен (503 Service Unavailable)"
                            else "VPN service temporarily unavailable (503)"
                        }
                        else -> {
                            val prefix = if (isRu) "Не удалось получить конфигурацию сервера" else "Failed to get server configuration"
                            val detail = if (rawMsg.isNotBlank()) rawMsg else if (isRu) "ошибка сети" else "network error"
                            "$prefix ($detail)"
                        }
                    }
                    throw RuntimeException(msg, e)
                }

                // 5. Resolve a bounded, compatible outbound pool for automatic profiles.
                // Manual country selection intentionally remains a single-endpoint config.
                val outboundPool = resolveBalancerCandidates(
                    primaryNode = targetServer,
                    primaryConfig = sessionConfig,
                    servers = _availableServers.value.ifEmpty { storage.getServerNodes() },
                    externalProfile = externalProfile
                )

                // 6. Start foreground Android VpnService and native Xray-core.
                coroutineContext.ensureActive()
                ByMeVpnService.start(
                    context = context,
                    server = targetServer,
                    sessionConfig = sessionConfig,
                    candidateConfigs = outboundPool
                )

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                Log.e(TAG, "VPN connection failed: ${e.javaClass.simpleName}")
                ByMeVpnService.stop(context)
                val msg = e.message ?: (if (com.example.bymevpn.data.LocaleManager.isRussian(context)) "Ошибка подключения" else "Connection error")
                if (activeReconnectLoop) {
                    markServerFailed(_currentServer.value)
                    reconnectAttemptSignal?.complete(false)
                } else {
                    _state.value = VpnConnectionState.ERROR
                    _errorMessage.value = msg
                }
            }
        }
    }

    /**
     * Callback from ByMeVpnService when TUN is established and Xray core confirms isRunning == true.
     */
    fun onTunnelConnected(server: ServerNode?) {
        scope.launch(Dispatchers.Main) {
            if (!connectionRequested) {
                ByMeVpnService.stop(context)
                return@launch
            }
            activeReconnectLoop = false
            reconnectAttemptSignal?.complete(true)
            reconnectAttemptSignal = null
            reconnectJob?.cancel()
            reconnectJob = null
            if (server != null) {
                val checked = server.copy(connectionCheck = 1)
                _currentServer.value = checked
                _availableServers.value = _availableServers.value.map { if (it.nodeCode == server.nodeCode) it.copy(connectionCheck = 1) else it }
            }
            _state.value = VpnConnectionState.CONNECTED
            _errorMessage.value = null
            startTimer()
            if (subscriptionManager.subscriptionStatus.value?.entitlementBootstrap == true) {
                promoteDeviceBootstrapAfterConnection()
            }
        }
    }

    /**
     * The backend grants a short bootstrap entitlement so a new device can make
     * its first tunnel connection and register its HWID with the panel. Once the
     * panel sees that device, immediately exchange the bootstrap snapshot for the
     * ordinary subscription entitlement. Never leave the tunnel running if confirmation
     * does not arrive during the bounded promotion window.
     */
    private fun promoteDeviceBootstrapAfterConnection() {
        bootstrapPromotionJob?.cancel()
        bootstrapPromotionJob = scope.launch {
            val retryDelaysMs = longArrayOf(0L, 1_500L, 3_000L, 6_000L, 10_000L, 15_000L)
            var promoted = false
            for (delayMs in retryDelaysMs) {
                if (delayMs > 0) delay(delayMs)
                if (!connectionRequested || _state.value != VpnConnectionState.CONNECTED) return@launch

                val refreshed = subscriptionManager.refreshStatus(forceBackend = true).getOrNull()
                if (refreshed != null && !refreshed.entitlementBootstrap && subscriptionManager.canConnect()) {
                    promoted = true
                    break
                }
            }

            if (!promoted && connectionRequested && _state.value == VpnConnectionState.CONNECTED) {
                Log.w(TAG, "Device was not confirmed by the backend after bootstrap connection")
                connectionRequested = false
                bootstrapPromotionJob = null
                ByMeVpnService.stop(context)
                stopTimer()
                _state.value = VpnConnectionState.ERROR
                _errorMessage.value = if (com.example.bymevpn.data.LocaleManager.isRussian(context))
                    "Не удалось подтвердить устройство. Попробуйте подключиться ещё раз."
                else
                    "Could not confirm this device. Please try connecting again."
            } else {
                bootstrapPromotionJob = null
                if (promoted) loadServers()
            }
        }
    }

    private fun abortReconnectForAccessFailure() {
        if (!activeReconnectLoop) return
        connectionRequested = false
        reconnectAttemptSignal?.complete(false)
    }

    private fun markServerFailed(server: ServerNode?) {
        val nodeCode = server?.nodeCode ?: return
        val current = _availableServers.value.firstOrNull { it.nodeCode == nodeCode } ?: server
        val failed = current.copy(pingMs = -2, connectionCheck = -1)
        _availableServers.value = _availableServers.value.map { node ->
            if (node.nodeCode == nodeCode) failed else node
        }
        if (_currentServer.value?.nodeCode == nodeCode || _currentServer.value == null) {
            _currentServer.value = failed
        }
    }

    private suspend fun buildFailoverCandidates(failedServer: ServerNode?): List<ServerNode> {
        if (_availableServers.value.isEmpty()) {
            loadServers()
        }

        val measuredPings = try {
            refreshAllPings(force = true, allowWhileConnecting = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failover latency preflight failed: " + e.javaClass.simpleName)
            emptyMap()
        }

        val nodes = _availableServers.value
        val failedCode = failedServer?.nodeCode
        val excluded = failedCode?.let { setOf(it) } ?: emptySet()
        val ranked = PingSelectionPolicy.rankFailoverCandidates(
            servers = nodes,
            measuredPings = measuredPings,
            excludedNodeCodes = excluded
        )
        // Retry the failed node only after all other nodes have been attempted.
        val fallback = failedServer?.let { failed ->
            (nodes.firstOrNull { it.nodeCode == failed.nodeCode } ?: failed).copy(
                pingMs = measuredPings[failed.nodeCode] ?: failed.pingMs,
                connectionCheck = -1
            )
        }
        return (ranked + listOfNotNull(fallback)).distinctBy { it.nodeCode }
    }

    /**
     * Callback from ByMeVpnService when tunnel or Xray fails to start.
     */
    fun onTunnelFailed(error: String) {
        scope.launch(Dispatchers.Main) {
            bootstrapPromotionJob?.cancel()
            bootstrapPromotionJob = null
            if (!connectionRequested) return@launch
            markServerFailed(_currentServer.value)
            if (activeReconnectLoop) {
                reconnectAttemptSignal?.complete(false)
            } else {
                _state.value = VpnConnectionState.ERROR
                _errorMessage.value = error
                stopTimer()
            }
        }
    }

    /** A live tunnel failed its periodic or handover check. Retry via the lowest-latency healthy node. */
    fun onTunnelConnectivityLost(server: ServerNode?) {
        scope.launch(Dispatchers.Main) {
            if (!connectionRequested || _state.value != VpnConnectionState.CONNECTED) return@launch

            val failedServer = server ?: _currentServer.value
            markServerFailed(failedServer)
            stopTimer()
            reconnectJob?.cancel()
            activeReconnectLoop = true
            _state.value = VpnConnectionState.CONNECTING
            reconnectJob = scope.launch(Dispatchers.Main) {
                val isRu = com.example.bymevpn.data.LocaleManager.isRussian(context)
                val settings = settingsRepo.settingsFlow.first()
                if (!settings.autoReconnect) {
                    activeReconnectLoop = false
                    connectionRequested = false
                    _state.value = VpnConnectionState.ERROR
                    _errorMessage.value = if (isRu)
                        "Связь с VPN потеряна. Проверьте интернет и подключитесь снова."
                    else "VPN connection was lost. Check your internet and reconnect."
                    return@launch
                }

                try {
                    var failoverCandidates = emptyList<ServerNode>()
                    var candidatesPrepared = false
                    var attemptIndex = 0
                    var candidateAttemptIndex = 0
                    var totalAttempts = ReconnectPolicy.RETRY_BACKOFF_MS.size

                    while (attemptIndex < totalAttempts) {
                        if (!connectionRequested || _state.value == VpnConnectionState.CONNECTED) return@launch

                        val online = isNetworkAvailable()
                        if (!online) {
                            _errorMessage.value = if (isRu) "Ждём восстановления интернета…" else "Waiting for internet…"
                            val restored = awaitNetworkAvailable(timeoutMs = 30_000L)
                            if (!connectionRequested) return@launch
                            if (!restored) {
                                attemptIndex++
                                continue
                            }
                            delay(500L)
                        } else {
                            val waitMs = ReconnectPolicy.nextWaitBeforeAttemptMs(attemptIndex, hasNetwork = true)
                            _errorMessage.value = if (isRu) "Восстанавливаем VPN-соединение…" else "Reconnecting VPN…"
                            if (waitMs > 0L) delay(waitMs)
                        }

                        if (!connectionRequested || _state.value == VpnConnectionState.CONNECTED) return@launch

                        // Ensure the old service and core have fully stopped before starting a new TUN.
                        withTimeoutOrNull(5_000L) {
                            while (ByMeVpnService.isServiceRunning || engine.isRunning) {
                                delay(50L)
                            }
                        }
                        if (!connectionRequested) return@launch

                        if (!candidatesPrepared) {
                            _errorMessage.value = if (isRu)
                                "Проверяем серверы и выбираем узел с минимальным пингом…"
                            else
                                "Checking servers and selecting the lowest-latency node…"
                            failoverCandidates = buildFailoverCandidates(failedServer)
                            if (failoverCandidates.isEmpty()) {
                                failoverCandidates = listOfNotNull(failedServer ?: _currentServer.value)
                            }
                            totalAttempts = maxOf(ReconnectPolicy.RETRY_BACKOFF_MS.size, failoverCandidates.size)
                            candidatesPrepared = true
                        }

                        val target = if (failoverCandidates.isEmpty()) null else {
                            failoverCandidates[candidateAttemptIndex % failoverCandidates.size]
                        }
                        if (target != null) {
                            _currentServer.value = target
                            val latency = target.pingMs.takeIf { it > 0 }?.let { it.toString() + "ms" } ?: "unknown"
                            Log.i(TAG, "Trying failover candidate " +
                                (candidateAttemptIndex + 1) + "/" + failoverCandidates.size +
                                " (latency=" + latency + ")")
                        }

                        val attemptSignal = CompletableDeferred<Boolean>()
                        reconnectAttemptSignal = attemptSignal
                        connectInternal(fromReconnect = true)
                        val connected = withTimeoutOrNull(45_000L) { attemptSignal.await() } ?: false
                        reconnectAttemptSignal = null
                        if (connected || _state.value == VpnConnectionState.CONNECTED) {
                            return@launch
                        }
                        if (!connectionRequested || _state.value == VpnConnectionState.ERROR) {
                            return@launch
                        }

                        markServerFailed(_currentServer.value)
                        connectionJob?.cancel()
                        ByMeVpnService.stop(context)
                        candidateAttemptIndex++
                        attemptIndex++
                    }

                    if (connectionRequested && _state.value != VpnConnectionState.CONNECTED) {
                        connectionRequested = false
                        _state.value = VpnConnectionState.ERROR
                        _errorMessage.value = if (isRu)
                            "Не удалось восстановить VPN. Проверьте интернет или выберите другой сервер."
                        else "Could not restore the VPN. Check your internet or choose another server."
                    }
                } finally {
                    activeReconnectLoop = false
                    reconnectAttemptSignal = null
                }
            }
        }
    }

    private suspend fun awaitNetworkAvailable(timeoutMs: Long = 30_000L): Boolean {
        if (isNetworkAvailable()) return true
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build()
                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        if (isNetworkAvailable() && cont.isActive) cont.resume(true)
                    }

                    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                        if (isNetworkAvailable() && cont.isActive) cont.resume(true)
                    }
                }
                try {
                    connectivity.registerNetworkCallback(request, callback)
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(false)
                    return@suspendCancellableCoroutine
                }
                cont.invokeOnCancellation {
                    runCatching { connectivity.unregisterNetworkCallback(callback) }
                }
                if (isNetworkAvailable() && cont.isActive) {
                    cont.resume(true)
                }
            }
        } ?: isNetworkAvailable()
    }

    private fun isNetworkAvailable(): Boolean {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return connectivityManager.allNetworks.any { network ->
            val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return@any false
            val hasPhysicalTransport = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            UnderlyingNetworkPolicy.isUsable(
                hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
                isVpn = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                hasPhysicalTransport = hasPhysicalTransport
            )
        }
    }

    /**
     * Callback from ByMeVpnService when tunnel is disconnected.
     */
    fun onTunnelDisconnected() {
        scope.launch(Dispatchers.Main) {
            bootstrapPromotionJob?.cancel()
            bootstrapPromotionJob = null
            if (!connectionRequested && _state.value != VpnConnectionState.ERROR) {
                _state.value = VpnConnectionState.DISCONNECTED
                stopTimer()
            }
        }
    }

    fun onTunnelPermissionRevoked() {
        connectionRequested = false
        bootstrapPromotionJob?.cancel()
        bootstrapPromotionJob = null
        connectionJob?.cancel()
        reconnectJob?.cancel()
        scope.launch(Dispatchers.Main) {
            stopTimer()
            _state.value = VpnConnectionState.ERROR
            _errorMessage.value = if (com.example.bymevpn.data.LocaleManager.isRussian(context))
                "Разрешение VPN отозвано. Подключитесь снова и разрешите VPN."
            else "VPN permission was revoked. Reconnect and allow VPN access."
        }
    }

    /**
     * Re-synchronizes UI state with the background service and Xray core on app launch or screen resume.
     */
    fun syncWithServiceState() {
        val serviceActive = ByMeVpnService.isServiceRunning
        val engineActive = engine.isRunning

        if (serviceActive && engineActive) {
            if (_state.value != VpnConnectionState.CONNECTED) {
                _state.value = VpnConnectionState.CONNECTED
                ByMeVpnService.activeServer?.let { _currentServer.value = it }
                startTimer()
            }
        } else if (!serviceActive && !engineActive && _state.value == VpnConnectionState.CONNECTED) {
            _state.value = VpnConnectionState.DISCONNECTED
            stopTimer()
        }
    }

    fun disconnect() {
        switchJob?.cancel()
        switchJob = null
        disconnectInternal()
    }

    private fun disconnectInternal() {
        connectionRequested = false
        activeReconnectLoop = false
        reconnectAttemptSignal?.cancel()
        reconnectAttemptSignal = null
        bootstrapPromotionJob?.cancel()
        bootstrapPromotionJob = null
        connectionJob?.cancel()
        connectionJob = null
        reconnectJob?.cancel()
        reconnectJob = null
        if (_state.value == VpnConnectionState.DISCONNECTING) return
        if (_state.value == VpnConnectionState.DISCONNECTED && !ByMeVpnService.isServiceRunning && !engine.isRunning) return

        _state.value = VpnConnectionState.DISCONNECTING
        disconnectJob = scope.launch {
            try {
                ByMeVpnService.stop(context)
                val stopped = withTimeoutOrNull(15_000L) {
                    while (ByMeVpnService.isServiceRunning || engine.isRunning) delay(50L)
                    true
                } ?: false
                if (!stopped) Log.w(TAG, "VPN tunnel did not report teardown within timeout")
                if (ProfileApiRoutingPolicy.useAccountApi(storage.isExternalProfileMode())) {
                    apiClient.deleteVpnSession()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "VPN disconnect cleanup failed: ${e.javaClass.simpleName}")
            } finally {
                if (!connectionRequested) _state.value = VpnConnectionState.DISCONNECTED
                stopTimer()
            }
        }
    }

    fun reconnect() {
        switchJob?.cancel()
        switchJob = scope.launch {
            disconnectInternal()
            disconnectJob?.join()
            connect()
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        val startedAtMs = ByMeVpnService.tunnelConnectedElapsedRealtimeMs
            .takeIf { it > 0L }
            ?: android.os.SystemClock.elapsedRealtime()
        _connectedSeconds.value = ((android.os.SystemClock.elapsedRealtime() - startedAtMs) / 1000L).coerceAtLeast(0L)
        timerJob = scope.launch {
            while (isActive && _state.value == VpnConnectionState.CONNECTED) {
                delay(10_000)
                _connectedSeconds.value = ((android.os.SystemClock.elapsedRealtime() - startedAtMs) / 1000L).coerceAtLeast(0L)
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }
}
