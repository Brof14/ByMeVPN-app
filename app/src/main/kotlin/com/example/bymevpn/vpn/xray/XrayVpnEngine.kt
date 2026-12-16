package com.example.bymevpn.vpn.xray

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.example.bymevpn.data.api.VpnSessionConfig
import com.example.bymevpn.vpn.ConnectivityProbePolicy
import com.example.bymevpn.vpn.VpnConnectionState
import com.example.bymevpn.vpn.VpnEngine
import com.example.bymevpn.vpn.VpnStatistics
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real Xray-core VpnEngine implementation for Android.
 * Integrates libv2ray (native Xray-core Go library) to manage VLESS + Reality tunnels
 * over the system TUN file descriptor.
 */
class XrayVpnEngine private constructor(private val context: Context) : VpnEngine {

    companion object {
        private const val TAG = "XrayVpnEngine"
        private val connectivityProbeExecutor = Executors.newFixedThreadPool(
            ConnectivityProbePolicy.targets.size
        ) { runnable ->
            Thread(runnable, "ByMeVPN-connectivity-probe").apply { isDaemon = true }
        }

        @Volatile
        private var INSTANCE: XrayVpnEngine? = null

        fun getInstance(context: Context): XrayVpnEngine {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: XrayVpnEngine(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val _state = MutableStateFlow(VpnConnectionState.DISCONNECTED)
    override val state: StateFlow<VpnConnectionState> = _state.asStateFlow()

    private val _statistics = MutableStateFlow(VpnStatistics())
    override val statistics: StateFlow<VpnStatistics> = _statistics.asStateFlow()

    private val envInitialized = AtomicBoolean(false)
    private var coreController: CoreController? = null
    private var activeConfig: VpnSessionConfig? = null
    private var statsJob: Job? = null
    private val statsTracker = XrayStatsTracker()
    private val engineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override val isRunning: Boolean
        get() = (coreController?.isRunning == true) && (_state.value == VpnConnectionState.CONNECTED)

    /**
     * Initializes libv2ray native environment and routing assets once.
     */
    @Synchronized
    fun initCoreEnv() {
        if (envInitialized.compareAndSet(false, true)) {
            try {
                Seq.setContext(context.applicationContext)
                val assetDir = context.getDir("assets", Context.MODE_PRIVATE)
                copyAssetsToStorage(context, assetDir)
                Libv2ray.initCoreEnv(assetDir.absolutePath, "")
                val version = Libv2ray.checkVersionX()
                Log.i(TAG, "Xray core environment initialized. Version: $version")
            } catch (e: Throwable) {
                Log.e(TAG, "Xray core initialization failed: ${e.javaClass.simpleName}")
                envInitialized.set(false)
                // A failed native/core setup must never look like a successful prewarm.
                // Do not expose native exception messages: they may contain configuration.
                throw IllegalStateException("VPN engine initialization failed", e)
            }
        }
    }

    private fun copyAssetsToStorage(context: Context, destDir: File) {
        val assetManager = context.assets
        listOf("geoip.dat", "geosite.dat").forEach { assetName ->
            try {
                val outFile = File(destDir, assetName)
                if (!outFile.exists() || outFile.length() == 0L) {
                    assetManager.open(assetName).use { input ->
                        FileOutputStream(outFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                    Log.d(TAG, "Extracted asset: $assetName to ${outFile.absolutePath}")
                }
            } catch (e: Exception) {
                Log.d(TAG, "Asset $assetName was not extracted: ${e.javaClass.simpleName}")
            }
        }
    }

    /**
     * Starts the Xray-core processing loop with the provided VLESS + Reality session config and TUN fd.
     * Only returns success if the coreController confirms isRunning == true.
     */
    suspend fun startTunnel(
        config: VpnSessionConfig,
        tunFd: Int,
        bypassRussianTraffic: Boolean = true,
        dnsMode: String = "cloudflare",
        adBlockingEnabled: Boolean = true,
        blockQuic: Boolean = false,
        mobileMode: Boolean = false,
        candidateConfigs: List<VpnSessionConfig> = listOf(config),
        useLeastPingBalancer: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var startupStage = "config"
        try {
            _state.value = VpnConnectionState.CONNECTING
            _statistics.value = VpnStatistics()
            activeConfig = config

            if (config.server.isBlank() || config.uuid.isBlank()) {
                throw IllegalArgumentException("Invalid VLESS configuration: server or uuid missing")
            }
            if (config.security.equals("reality", ignoreCase = true) && config.publicKey.isBlank()) {
                throw IllegalArgumentException("Invalid VLESS configuration: publicKey missing for Reality security")
            }

            initCoreEnv()

            val xrayConfigJson = XrayConfigGenerator.generateString(
                config = config,
                bypassRussianTraffic = bypassRussianTraffic,
                dnsMode = dnsMode,
                adBlockingEnabled = adBlockingEnabled,
                blockQuic = blockQuic,
                mobileMode = mobileMode,
                candidateConfigs = candidateConfigs,
                useLeastPingBalancer = useLeastPingBalancer
            )
            Log.d(TAG, "Starting Xray-core with TUN")

            // Stop any currently running instance first
            startupStage = "core"
            stopCoreInternal()

            val callback = object : CoreCallbackHandler {
                override fun startup(): Long {
                    Log.i(TAG, "CoreCallback: startup")
                    return 0
                }

                override fun shutdown(): Long {
                    Log.i(TAG, "CoreCallback: shutdown")
                    return 0
                }

                override fun onEmitStatus(status: Long, msg: String?): Long {
                    Log.d(TAG, "CoreCallback status: $status")
                    return 0
                }
            }

            val controller = Libv2ray.newCoreController(callback)
            coreController = controller

            // Start loop in Xray core passing config JSON and TUN fd
            controller.startLoop(xrayConfigJson, tunFd)

            // Verify the core actually started and is running (poll up to 1500ms for Go initialization)
            var isRunning = false
            for (i in 0 until 15) {
                if (controller.isRunning) {
                    isRunning = true
                    break
                }
                delay(100)
            }

            if (!isRunning) {
                _state.value = VpnConnectionState.ERROR
                throw IllegalStateException("Xray core loop failed to start (isRunning=false)")
            }

            startupStage = "probe"
            // A running core only means that the local listeners started. Verify a real
            // HTTPS request through its SOCKS inbound before reporting a VPN connection.
            if (!probeAnyProxyTarget()) {
                val message = if (com.example.bymevpn.data.LocaleManager.isRussian(context))
                    "Не удалось проверить соединение через VPN. Попробуйте другой сервер."
                else "Could not verify the VPN connection. Try another server."
                throw IllegalStateException(message)
            }

            Log.i(TAG, "Xray-core started successfully. isRunning: ${controller.isRunning}")
            _state.value = VpnConnectionState.CONNECTED
            startStatsCollector()
            Result.success(Unit)
        } catch (e: CancellationException) {
            stopCoreInternal()
            _state.value = VpnConnectionState.DISCONNECTED
            throw e
        } catch (e: Throwable) {
            // Native exception text may contain the generated configuration, including credentials.
            Log.e(TAG, "Failed to start Xray tunnel (${e.javaClass.simpleName})")
            _state.value = VpnConnectionState.ERROR
            stopCoreInternal()
            val isRu = com.example.bymevpn.data.LocaleManager.isRussian(context)
            val message = when (startupStage) {
                "config" -> if (isRu)
                    "Ошибка конфигурации VPN из подписки/API. Проверьте параметры узла."
                else "Invalid VPN configuration from subscription/API. Check the node parameters."
                "core" -> if (isRu)
                    "Не удалось запустить движок Xray или открыть TUN FD."
                else "Could not start Xray core or open the TUN file descriptor."
                else -> if (isRu)
                    "Xray запущен, но проверка соединения через прокси не прошла. Возможны недоступность узла или ошибка TLS/Reality."
                else "Xray started, but the proxy connectivity check failed. The node or TLS/Reality may be unavailable."
            }
            Result.failure(IllegalStateException(message))
        }
    }

    /**
     * Test independent destinations concurrently. The first successful HTTPS probe
     * is enough to confirm the tunnel; a slow or filtered first destination must not
     * serialize the checks for every other destination.
     */
    private fun probeAnyProxyTarget(): Boolean {
        val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
        val completion = ExecutorCompletionService<Boolean>(connectivityProbeExecutor)
        val probes = ConnectivityProbePolicy.targets.map { host ->
            completion.submit(Callable {
                val socket = Socket()
                activeSockets.add(socket)
                try {
                    probeProxy(host, socket)
                } finally {
                    activeSockets.remove(socket)
                    runCatching { socket.close() }
                }
            })
        }

        return try {
            repeat(probes.size) {
                if (completion.take().get()) return true
            }
            false
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        } catch (e: ExecutionException) {
            Log.w(TAG, "Proxy connectivity probe failed: ${e.cause?.javaClass?.simpleName ?: e.javaClass.simpleName}")
            false
        } finally {
            // Close outstanding sockets as well as cancelling their futures: blocking
            // socket I/O does not react to coroutine/future cancellation by itself.
            probes.forEach { probe -> if (!probe.isDone) probe.cancel(true) }
            activeSockets.forEach { socket -> runCatching { socket.close() } }
        }
    }

    private fun probeProxy(host: String, socket: Socket): Boolean {
        return try {
            socket.connect(InetSocketAddress("127.0.0.1", XrayConfigGenerator.SOCKS_LOCAL_PORT), 4000)
            socket.soTimeout = 6000
            val input = socket.getInputStream()
            val output = socket.getOutputStream()
            output.write(byteArrayOf(5, 1, 0))
            output.flush()
            check(input.read() == 5 && input.read() == 0)
            val hostBytes = host.toByteArray(Charsets.US_ASCII)
            output.write(byteArrayOf(5, 1, 0, 3, hostBytes.size.toByte()))
            output.write(hostBytes)
            output.write(byteArrayOf(1, 0xbb.toByte()))
            output.flush()
            val reply = ByteArray(4)
            java.io.DataInputStream(input).readFully(reply)
            check(reply[0] == 5.toByte() && reply[1] == 0.toByte())
            val addressLength = when (reply[3].toInt()) {
                1 -> 4
                3 -> input.read().also { check(it >= 0) }
                4 -> 16
                else -> error("Invalid SOCKS response")
            }
            java.io.DataInputStream(input).readFully(ByteArray(addressLength + 2))
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            (factory.createSocket(socket, host, 443, true) as SSLSocket).use { tls ->
                tls.soTimeout = 6000
                tls.sslParameters = tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                tls.startHandshake()
                tls.outputStream.write("HEAD / HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                tls.outputStream.flush()
                tls.inputStream.bufferedReader(Charsets.US_ASCII).readLine()?.startsWith("HTTP/") == true
            }
        } catch (e: Exception) {
            // Class only: exceptions can include addresses, tokens or raw config.
            if (!socket.isClosed && !Thread.currentThread().isInterrupted) {
                Log.w(TAG, "Proxy connectivity probe failed: ${e.javaClass.simpleName}")
            }
            false
        }
    }

    suspend fun checkConnectivity(): Boolean = withContext(Dispatchers.IO) {
        isRunning && probeAnyProxyTarget()
    }

    override suspend fun disconnect(): Unit = withContext(Dispatchers.IO) {
        _state.value = VpnConnectionState.DISCONNECTING
        stopStatsCollector()
        stopCoreInternal()
        activeConfig = null
        _statistics.value = VpnStatistics()
        _state.value = VpnConnectionState.DISCONNECTED
        Log.i(TAG, "Xray tunnel stopped")
        Unit
    }

    override suspend fun reconnect(): Unit = withContext(Dispatchers.IO) {
        // Reconnect handled via VpnManager
        Unit
    }

    private fun stopCoreInternal() {
        try {
            coreController?.let { controller ->
                if (controller.isRunning) {
                    controller.stopLoop()
                }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Stopping Xray core loop failed: ${e.javaClass.simpleName}")
        } finally {
            coreController = null
        }
    }

    private fun startStatsCollector() {
        stopStatsCollector()
        val uid = Process.myUid()
        val initialRawStats = runCatching { coreController?.queryAllOutboundTrafficStats().orEmpty() }.getOrDefault("")
        val initialRx = TrafficStats.getUidRxBytes(uid)
        val initialTx = TrafficStats.getUidTxBytes(uid)
        statsTracker.reset(
            initialRawStats = initialRawStats,
            initialUidRxBytes = initialRx,
            initialUidTxBytes = initialTx,
            nowElapsedMs = SystemClock.elapsedRealtime()
        )
        statsJob = engineScope.launch {
            while (isActive && isRunning) {
                delay(15_000)
                if (!isActive || !isRunning) break
                try {
                    val rawStats = coreController?.queryAllOutboundTrafficStats() ?: ""
                    val snapshot = statsTracker.recordSample(
                        rawStats = rawStats,
                        nowElapsedMs = SystemClock.elapsedRealtime(),
                        uidRxBytes = TrafficStats.getUidRxBytes(uid),
                        uidTxBytes = TrafficStats.getUidTxBytes(uid)
                    )
                    _statistics.value = VpnStatistics(
                        bytesIn = snapshot.totalBytesIn,
                        bytesOut = snapshot.totalBytesOut,
                        downloadSpeedBps = snapshot.downloadSpeedBps,
                        uploadSpeedBps = snapshot.uploadSpeedBps
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Never print native exception messages; they can include endpoint credentials.
                    Log.v(TAG, "Stats collection error: ${e.javaClass.simpleName}")
                }
            }
        }
    }

    private fun stopStatsCollector() {
        statsJob?.cancel()
        statsJob = null
    }
}
