package com.example.bymevpn.vpn

import com.example.bymevpn.data.api.ServerNode

internal object PingSelectionPolicy {
    const val SUCCESS_CACHE_TTL_MS = 10 * 60 * 1000L
    const val FAILURE_CACHE_TTL_MS = 30 * 1000L

    fun shouldUseCachedPing(pingMs: Int, ageMs: Long): Boolean {
        if (ageMs < 0L) return false
        return if (pingMs > 0) {
            ageMs < SUCCESS_CACHE_TTL_MS
        } else {
            ageMs < FAILURE_CACHE_TTL_MS
        }
    }

    fun aggregateLatencySamples(samples: List<Int>): Int {
        val valid = samples.filter { it > 0 }.sorted()
        return when (valid.size) {
            0 -> -1
            1 -> valid[0]
            else -> {
                // Only average the second endpoint when it tracks the best probe closely;
                // a single throttled CDN endpoint should not penalize an otherwise fast node.
                if (valid[1] <= valid[0] * 2 + 40) {
                    ((valid[0].toLong() + valid[1]) / 2L).toInt()
                } else {
                    valid[0]
                }
            }
        }
    }

    /**
     * Keeps a manually selected node pinned, and keeps the live node stable while
     * a tunnel is active. When automatic selection is enabled and disconnected,
     * always re-evaluate the best available node instead of retaining a stale choice.
     */
    fun chooseCurrentServer(
        servers: List<ServerNode>,
        currentCode: String?,
        defaultServer: ServerNode?,
        automaticSelection: Boolean,
        tunnelActive: Boolean
    ): ServerNode? {
        val current = servers.firstOrNull { it.nodeCode == currentCode }
        return if (!automaticSelection) {
            current ?: defaultServer.takeIf { currentCode.isNullOrBlank() }
        } else if (current != null && tunnelActive) {
            current
        } else {
            defaultServer
        }
    }

    fun pickBestServer(
        servers: List<ServerNode>,
        measuredPings: Map<String, Int> = emptyMap()
    ): ServerNode? {
        if (servers.isEmpty()) return null

        fun effectivePing(node: ServerNode): Int =
            measuredPings[node.nodeCode] ?: node.pingMs

        fun protocolPriority(node: ServerNode): Int {
            val proto = node.protocol.lowercase()
            return when {
                proto.contains("reality") -> 0
                proto.contains("xhttp") || proto.contains("splithttp") -> 1
                proto.contains("hysteria") -> 2
                else -> 3
            }
        }

        val comparator = compareBy<ServerNode>(
            { effectivePing(it) },
            { it.loadPercent.coerceAtLeast(0) },
            { protocolPriority(it) }
        )

        val healthyMeasured = servers
            .filter { it.connectionCheck >= 0 && effectivePing(it) > 0 }
            .minWithOrNull(comparator)
        if (healthyMeasured != null) return healthyMeasured

        val anyMeasured = servers
            .filter { effectivePing(it) > 0 }
            .minWithOrNull(comparator)
        if (anyMeasured != null) return anyMeasured

        return servers.firstOrNull { it.connectionCheck >= 0 } ?: servers.firstOrNull()
    }

    /**
     * Ranks failover targets after an explicit probe. Fresh successful measurements
     * win and are ordered by latency; fresh failures are deprioritized even when
     * a node connected successfully earlier in this session.
     */
    fun rankFailoverCandidates(
        servers: List<ServerNode>,
        measuredPings: Map<String, Int> = emptyMap(),
        excludedNodeCodes: Set<String> = emptySet()
    ): List<ServerNode> {
        fun protocolPriority(node: ServerNode): Int {
            val proto = node.protocol.lowercase()
            return when {
                proto.contains("reality") -> 0
                proto.contains("xhttp") || proto.contains("splithttp") -> 1
                proto.contains("hysteria") -> 2
                else -> 3
            }
        }

        return servers
            .asSequence()
            .filterNot { it.nodeCode in excludedNodeCodes }
            .map { node ->
                measuredPings[node.nodeCode]?.let { node.copy(pingMs = it) } ?: node
            }
            .sortedWith(
                compareBy<ServerNode>(
                    {
                        val hasFreshMeasurement = measuredPings.containsKey(it.nodeCode)
                        when {
                            hasFreshMeasurement && it.pingMs > 0 -> 0
                            hasFreshMeasurement -> 3
                            it.connectionCheck >= 0 && it.pingMs > 0 -> 1
                            it.connectionCheck >= 0 -> 2
                            else -> 4
                        }
                    },
                    { it.pingMs.takeIf { value -> value > 0 } ?: Int.MAX_VALUE },
                    { it.loadPercent.coerceAtLeast(0) },
                    { protocolPriority(it) }
                )
            )
            .toList()
    }
}
