package com.example.bymevpn

import com.example.bymevpn.data.PingTester
import com.example.bymevpn.data.api.ServerNode
import com.example.bymevpn.vpn.PingSelectionPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max

class PingSelectionPolicyTest {

    private fun node(
        code: String,
        pingMs: Int = -1,
        loadPercent: Int = 0,
        connectionCheck: Int = 0,
        protocol: String = "VLESS Reality"
    ) = ServerNode(
        nodeCode = code,
        country = code,
        countryCode = "DE",
        city = code,
        flag = "",
        pingMs = pingMs,
        loadPercent = loadPercent,
        isPremium = false,
        protocol = protocol,
        displayName = code,
        connectionCheck = connectionCheck
    )

    @Test
    fun cacheTtlDistinguishesSuccessFromFailure() {
        assertTrue(PingSelectionPolicy.shouldUseCachedPing(65, 45 * 1000L))
        assertFalse(PingSelectionPolicy.shouldUseCachedPing(65, 95 * 1000L))
        assertTrue(PingSelectionPolicy.shouldUseCachedPing(-1, 5 * 1000L))
        assertFalse(PingSelectionPolicy.shouldUseCachedPing(-2, 15 * 1000L))
        assertFalse(PingSelectionPolicy.shouldUseCachedPing(50, -1L))
    }

    @Test
    fun aggregateLatencyIgnoresOutlierSlowSample() {
        assertEquals(-1, PingSelectionPolicy.aggregateLatencySamples(listOf(-1, 0)))
        assertEquals(80, PingSelectionPolicy.aggregateLatencySamples(listOf(80, -1)))
        assertEquals(85, PingSelectionPolicy.aggregateLatencySamples(listOf(80, 90)))
        assertEquals(65, PingSelectionPolicy.aggregateLatencySamples(listOf(65, 420)))
    }

    @Test
    fun automaticSelectionReevaluatesStaleCurrentNodeWhenDisconnected() {
        val stale = node("stale", pingMs = 95)
        val fastest = node("fastest", pingMs = 24)

        val selected = PingSelectionPolicy.chooseCurrentServer(
            servers = listOf(stale, fastest),
            currentCode = "stale",
            defaultServer = PingSelectionPolicy.pickBestServer(listOf(stale, fastest)),
            automaticSelection = true,
            tunnelActive = false
        )

        assertEquals("fastest", selected?.nodeCode)
    }

    @Test
    fun manualSelectionDoesNotFallBackWhenSavedNodeIsMissingFromPartialResponse() {
        val summaryNode = node("api-summary", pingMs = 20)

        val selected = PingSelectionPolicy.chooseCurrentServer(
            servers = listOf(summaryNode),
            currentCode = "selected-from-full-subscription",
            defaultServer = summaryNode,
            automaticSelection = false,
            tunnelActive = false
        )

        assertNull(selected)
    }

    @Test
    fun automaticSelectionPreservesLiveTunnelAndManualSelectionStaysPinned() {
        val current = node("current", pingMs = 95)
        val faster = node("faster", pingMs = 24)
        val servers = listOf(current, faster)
        val best = PingSelectionPolicy.pickBestServer(servers)

        val active = PingSelectionPolicy.chooseCurrentServer(
            servers, "current", best, automaticSelection = true, tunnelActive = true
        )
        val manual = PingSelectionPolicy.chooseCurrentServer(
            servers, "current", best, automaticSelection = false, tunnelActive = false
        )

        assertEquals("current", active?.nodeCode)
        assertEquals("current", manual?.nodeCode)
    }

    @Test
    fun pickBestServerSkipsPreviouslyFailedWhenHealthyMeasuredExists() {
        val failedFast = node("de-fail", pingMs = 20, connectionCheck = -1)
        val healthy = node("fi-ok", pingMs = 75, connectionCheck = 0)
        val slower = node("us-slow", pingMs = 190, connectionCheck = 1)

        val picked = PingSelectionPolicy.pickBestServer(listOf(failedFast, slower, healthy))
        assertEquals("fi-ok", picked?.nodeCode)
    }

    @Test
    fun pickBestServerBreaksLatencyTiesByLoadAndProtocol() {
        val loaded = node("n1", pingMs = 50, loadPercent = 80, protocol = "VLESS Reality")
        val lightlyLoaded = node("n2", pingMs = 50, loadPercent = 20, protocol = "VLESS Reality")

        val picked = PingSelectionPolicy.pickBestServer(listOf(loaded, lightlyLoaded))
        assertEquals("n2", picked?.nodeCode)
    }

    @Test
    fun balancedAutoSelectionDistributesInstallationsInsideFastLatencyCluster() {
        val servers = listOf(
            node("de-fast", pingMs = 30, loadPercent = 20),
            node("nl-fast", pingMs = 34, loadPercent = 15),
            node("se-near", pingMs = 44, loadPercent = 5),
            node("us-slow", pingMs = 180, loadPercent = 1)
        )
        val choices = (0 until 40).map { index ->
            PingSelectionPolicy.pickBalancedServer(
                servers = servers,
                installSeed = "install-$index"
            )!!.nodeCode
        }

        assertTrue(choices.toSet().size >= 2)
        assertFalse("us-slow" in choices)
        assertEquals(
            PingSelectionPolicy.pickBalancedServer(servers, installSeed = "install-7")?.nodeCode,
            PingSelectionPolicy.pickBalancedServer(servers, installSeed = "install-7")?.nodeCode
        )
    }

    @Test
    fun balancedAutoFallbackDoesNotFillAllSlotsFromOneCountry() {
        val servers = listOf(
            node("de-1", pingMs = -1, loadPercent = 1).copy(countryCode = "DE"),
            node("de-2", pingMs = -1, loadPercent = 2).copy(countryCode = "DE"),
            node("fi-1", pingMs = -1, loadPercent = 3).copy(countryCode = "FI"),
            node("nl-1", pingMs = -1, loadPercent = 4).copy(countryCode = "NL")
        )

        val selected = PingSelectionPolicy.pickBalancedServer(
            servers = servers,
            installSeed = "install-diversity"
        )

        assertFalse(selected?.nodeCode == "de-2")
    }

    @Test
    fun balancedAutoSelectionIncludesDifferentCountriesAmongSimilarPingNodes() {
        val servers = listOf(
            node("de-1", pingMs = 20).copy(countryCode = "DE"),
            node("de-2", pingMs = 21).copy(countryCode = "DE"),
            node("fi-1", pingMs = 24).copy(countryCode = "FI"),
            node("nl-1", pingMs = 27).copy(countryCode = "NL"),
            node("us-1", pingMs = 180).copy(countryCode = "US")
        )

        val choices = (0 until 36).map { index ->
            PingSelectionPolicy.pickBalancedServer(
                servers = servers,
                installSeed = "country-shard-$index"
            )!!.nodeCode
        }

        assertTrue(choices.toSet().size >= 3)
        assertFalse("de-2" in choices)
        assertFalse("us-1" in choices)
    }

    @Test
    fun balancedAutoSelectionUsesFastestClusterAndStableInstallSeed() {
        val servers = listOf(
            node("first", pingMs = 50),
            node("second", pingMs = 55),
            node("third", pingMs = 250)
        )

        val picked = PingSelectionPolicy.pickBalancedServer(
            servers = servers,
            installSeed = "stable-device-id"
        )

        assertTrue(picked != null && picked.nodeCode in setOf("first", "second"))
    }

    @Test
    fun balancedAutoSelectionFallsBackToLowLoadHealthyNodesWhenPingsAreUnknown() {
        val servers = listOf(
            node("de", pingMs = -1, loadPercent = 75),
            node("nl", pingMs = -1, loadPercent = 12),
            node("se", pingMs = -1, loadPercent = 22),
            node("us", pingMs = -1, loadPercent = 4)
        )

        val selected = PingSelectionPolicy.pickBalancedServer(
            servers = servers,
            installSeed = "install-42"
        )

        assertTrue(selected != null && selected.nodeCode in setOf("us", "nl", "se"))
    }

    @Test
    fun failoverPrefersLowestFreshHealthyPingAndSkipsTheFailedNode() {
        val failed = node("de-fail", pingMs = 18, connectionCheck = 1)
        val slower = node("nl-slow", pingMs = 95, connectionCheck = 0)
        val fastest = node("fi-fast", pingMs = 60, connectionCheck = 0)

        val ranked = PingSelectionPolicy.rankFailoverCandidates(
            servers = listOf(failed, slower, fastest),
            measuredPings = mapOf("de-fail" to -1, "nl-slow" to 95, "fi-fast" to 60),
            excludedNodeCodes = setOf("de-fail")
        )

        assertEquals(listOf("fi-fast", "nl-slow"), ranked.map { it.nodeCode })
    }

    @Test
    fun failoverPrioritizesMeasuredWorkingServersOverUnprobedOrFailedServers() {
        val unprobedPreviouslyWorking = node("unprobed", pingMs = -1, connectionCheck = 1)
        val measuredFailed = node("failed-probe", pingMs = -1, connectionCheck = 0)
        val measuredWorking = node("working", pingMs = -1, connectionCheck = -1)

        val ranked = PingSelectionPolicy.rankFailoverCandidates(
            servers = listOf(unprobedPreviouslyWorking, measuredFailed, measuredWorking),
            measuredPings = mapOf("failed-probe" to -1, "working" to 72)
        )

        assertEquals("working", ranked.first().nodeCode)
        assertEquals("failed-probe", ranked.last().nodeCode)
    }

    @Test
    fun failoverKeepsOtherUnmeasuredServersAsLastResort() {
        val failed = node("failed", connectionCheck = -1)
        val fallback = node("fallback", connectionCheck = 0)

        val ranked = PingSelectionPolicy.rankFailoverCandidates(
            servers = listOf(failed, fallback),
            excludedNodeCodes = setOf("failed")
        )

        assertEquals(listOf("fallback"), ranked.map { it.nodeCode })
    }

    @Test
    fun probeTargetUrlsConcurrentlyRunsUrlsInParallel() = runBlocking {
        val active = AtomicInteger(0)
        val peak = AtomicInteger(0)

        val results = PingTester.probeTargetUrlsConcurrently(
            urls = listOf("https://alpha.test", "https://beta.test")
        ) { url ->
            val current = active.incrementAndGet()
            peak.updateAndGet { prev -> max(prev, current) }
            delay(80)
            active.decrementAndGet()
            if (url.startsWith("https://alpha")) 42 else 88
        }

        assertEquals(2, peak.get())
        assertEquals(listOf(42, 88), results)
    }
}
