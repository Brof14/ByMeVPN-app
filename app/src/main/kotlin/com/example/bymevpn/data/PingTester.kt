package com.example.bymevpn.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import com.example.bymevpn.data.api.VpnSessionConfig
import com.example.bymevpn.vpn.VpnProfileMode
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Fast server reachability measurement.
 *
 * Measure the TCP handshake to each configured VPN endpoint over the underlying
 * physical network. This avoids starting a complete temporary Xray core for each
 * node, which was incorrectly being killed by a sub-second Future timeout.
 */
object PingTester {
    internal const val MAX_CONCURRENT_PROBES = 8
    internal const val CONNECT_TIMEOUT_MS = 850
    private const val MAX_ADDRESSES_PER_HOST = 2

    private fun findUnderlyingNetwork(context: Context): Network? {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val active = manager.activeNetwork
        val candidates = buildList {
            if (active != null) add(active)
            addAll(manager.allNetworks)
        }
        return candidates.distinct().firstOrNull { network ->
            val capabilities = manager.getNetworkCapabilities(network) ?: return@firstOrNull false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }
    }

    private suspend fun measureTcpConnectLatency(
        config: VpnSessionConfig,
        network: Network?
    ): Int = withContext(Dispatchers.IO) {
        if (config.server.isBlank() || config.port !in 1..65535) return@withContext -1

        val addresses = try {
            (network?.getAllByName(config.server) ?: InetAddress.getAllByName(config.server))
                .take(MAX_ADDRESSES_PER_HOST)
        } catch (_: Exception) {
            return@withContext -1
        }
        if (addresses.isEmpty()) return@withContext -1

        coroutineScope {
            addresses.map { address ->
                async(Dispatchers.IO) {
                    currentCoroutineContext().ensureActive()
                    val socket = try {
                        network?.socketFactory?.createSocket() ?: Socket()
                    } catch (_: Exception) {
                        return@async -1
                    }

                    try {
                        val startedAt = SystemClock.elapsedRealtimeNanos()
                        socket.connect(
                            InetSocketAddress(address, config.port),
                            CONNECT_TIMEOUT_MS
                        )
                        ((SystemClock.elapsedRealtimeNanos() - startedAt) / 1_000_000L)
                            .coerceAtLeast(1L)
                            .coerceAtMost(Int.MAX_VALUE.toLong())
                            .toInt()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        -1
                    } finally {
                        runCatching { socket.close() }
                    }
                }
            }.awaitAll().filter { it > 0 }.minOrNull() ?: -1
        }
    }

    internal suspend fun probeTargetUrlsConcurrently(
        urls: List<String>,
        probeBlock: suspend (String) -> Int
    ): List<Int> = coroutineScope {
        urls.map { url ->
            async {
                currentCoroutineContext().ensureActive()
                probeBlock(url)
            }
        }.awaitAll()
    }

    @Suppress("UNUSED_PARAMETER")
    suspend fun measureTunnelDelays(
        context: Context,
        targets: List<Pair<String, VpnSessionConfig>>,
        onChecking: suspend (String) -> Unit = {},
        onMeasured: suspend (String, Int) -> Unit = { _, _ -> },
        profileMode: VpnProfileMode = VpnProfileMode.FASTEST
    ): Map<String, Int> = withContext(Dispatchers.IO) {
        if (targets.isEmpty()) return@withContext emptyMap()
        val network = findUnderlyingNetwork(context.applicationContext)
        val semaphore = Semaphore(MAX_CONCURRENT_PROBES)

        coroutineScope {
            targets.map { (nodeCode, config) ->
                async {
                    semaphore.withPermit {
                        currentCoroutineContext().ensureActive()
                        onChecking(nodeCode)
                        val latency = try {
                            measureTcpConnectLatency(config, network)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            -1
                        }
                        onMeasured(nodeCode, latency)
                        nodeCode to latency
                    }
                }
            }.awaitAll().toMap()
        }
    }
}
