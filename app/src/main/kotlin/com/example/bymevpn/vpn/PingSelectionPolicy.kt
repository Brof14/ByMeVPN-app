package com.example.bymevpn.vpn

import com.example.bymevpn.data.api.ServerNode

internal object PingSelectionPolicy {
    const val SUCCESS_CACHE_TTL_MS = 90 * 1000L
    const val FAILURE_CACHE_TTL_MS = 10 * 1000L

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

    /**
     * Spreads installations across the fastest practical cluster instead of sending
     * every new client to the first node in the API response.
     *
     * A node may be selected only when it is close to the best measured latency.
     * With no successful probes yet, the lowest-load healthy nodes form the fallback
     * pool. The install-specific seed keeps one device stable while distributing
     * different installations across that pool.
     */
    fun pickBalancedServer(
        servers: List<ServerNode>,
        measuredPings: Map<String, Int> = emptyMap(),
        installSeed: String
    ): ServerNode? {
        if (servers.isEmpty()) return null

        fun ping(node: ServerNode): Int =
            measuredPings[node.nodeCode] ?: node.pingMs

        val healthy = servers.filter { it.connectionCheck >= 0 }.ifEmpty { servers }
        val measured = healthy
            .filter { ping(it) > 0 }
            .sortedWith(
                compareBy<ServerNode>(
                    { ping(it) },
                    { it.loadPercent.coerceAtLeast(0) },
                    { it.nodeCode }
                )
            )

        val pool = if (measured.isNotEmpty()) {
            val bestPing = ping(measured.first())
            val toleranceMs = maxOf(25, bestPing / 4)
            val close = measured.filter { ping(it) <= bestPing + toleranceMs }
            val uniqueCountries = close.distinctBy {
                it.countryCode.ifBlank { it.nodeCode }
            }
            (uniqueCountries + close.filterNot { node ->
                uniqueCountries.any { it.nodeCode == node.nodeCode }
            }).take(3)
        } else {
            run {
                val loadRanked = healthy.sortedWith(
                    compareBy<ServerNode>(
                        { it.loadPercent.takeIf { value -> value in 0..100 } ?: Int.MAX_VALUE },
                        { it.countryCode },
                        { it.nodeCode }
                    )
                )
                // Prefer one node per country before filling the remaining slots.
                val uniqueCountries = loadRanked.distinctBy {
                    it.countryCode.ifBlank { it.nodeCode }
                }
                (uniqueCountries + loadRanked.filterNot { node ->
                    uniqueCountries.any { it.nodeCode == node.nodeCode }
                }).take(3)
            }
        }

        if (pool.size == 1) return pool.first()
        val seed = installSeed.ifBlank { "bymevpn-auto" }
        val index = Math.floorMod(seed.hashCode(), pool.size)
        return pool[index]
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
