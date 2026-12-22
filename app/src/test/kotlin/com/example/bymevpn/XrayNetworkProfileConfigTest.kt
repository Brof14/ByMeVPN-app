package com.example.bymevpn

import com.example.bymevpn.data.api.VpnSessionConfig
import com.example.bymevpn.vpn.xray.XrayConfigGenerator
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XrayNetworkProfileConfigTest {
    private fun config(network: String = "xhttp", extra: String = "") = VpnSessionConfig(
        protocol = "vless",
        server = "edge.example.org",
        port = 443,
        uuid = "11111111-2222-3333-4444-555555555555",
        security = "reality",
        serverName = "edge.example.org",
        publicKey = "test-public-key",
        network = network,
        transportExtra = extra
    )

    @Test
    fun vlessSessionsEnableTcpFastOpenAndInvalidSecondarySessionsAreRejected() {
        val valid = config("tcp")
        assertTrue(XrayConfigGenerator.isSessionConfigValid(valid))
        assertFalse(XrayConfigGenerator.isSessionConfigValid(valid.copy(server = " ")))
        assertFalse(XrayConfigGenerator.isSessionConfigValid(valid.copy(port = 0)))
        assertFalse(XrayConfigGenerator.isSessionConfigValid(valid.copy(uuid = "")))
        assertFalse(XrayConfigGenerator.isSessionConfigValid(valid.copy(publicKey = "")))

        val streamSettings = XrayConfigGenerator.generateJson(valid)
            .getJSONArray("outbounds")
            .getJSONObject(0)
            .getJSONObject("streamSettings")
        assertTrue(streamSettings.getJSONObject("sockopt").getBoolean("tcpFastOpen"))
    }

    @Test
    fun onlyTunInboundUsesRouteOnlySniffing() {
        val inbounds = XrayConfigGenerator.generateJson(config("tcp")).getJSONArray("inbounds")
        assertEquals(3, inbounds.length())

        val tunSniffing = inbounds.getJSONObject(0).getJSONObject("sniffing")
        assertTrue(tunSniffing.getBoolean("enabled"))
        assertTrue(tunSniffing.getBoolean("routeOnly"))
        assertEquals(
            listOf("http", "tls", "quic"),
            (0 until tunSniffing.getJSONArray("destOverride").length())
                .map { tunSniffing.getJSONArray("destOverride").getString(it) }
        )

        // SOCKS/HTTP are loopback-only utility inbounds. Their destination is already
        // supplied by the proxy request; sniffing them duplicates work without helping TUN routing.
        assertFalse(inbounds.getJSONObject(1).has("sniffing"))
        assertFalse(inbounds.getJSONObject(2).has("sniffing"))
    }

    @Test
    fun mobileProfileDoesNotSniffQuicWhenUdp443IsBlocked() {
        val json = XrayConfigGenerator.generateJson(config("tcp"), blockQuic = true)
        val tunSniffing = json.getJSONArray("inbounds").getJSONObject(0).getJSONObject("sniffing")
        assertEquals(
            listOf("http", "tls"),
            (0 until tunSniffing.getJSONArray("destOverride").length())
                .map { tunSniffing.getJSONArray("destOverride").getString(it) }
        )
        val rules = json.getJSONObject("routing").getJSONArray("rules")
        assertTrue((0 until rules.length()).any {
            val rule = rules.getJSONObject(it)
            rule.optString("network") == "udp" &&
                rule.optString("port") == "443" &&
                rule.optString("outboundTag") == "block"
        })
    }

    @Test
    fun splitDnsUsesRussianResolversAndSelectedRemoteDoh() {
        val dns = XrayConfigGenerator.generateJson(config(), dnsMode = "google").getJSONObject("dns")
        val servers = dns.getJSONArray("servers")
        assertEquals("77.88.8.8", servers.getJSONObject(0).getString("address"))
        assertEquals("77.88.8.1", servers.getJSONObject(1).getString("address"))
        assertEquals("geosite:category-ru", servers.getJSONObject(0).getJSONArray("domains").getString(0))
        assertEquals("geoip:ru", servers.getJSONObject(0).getJSONArray("expectedIPs").getString(0))
        assertEquals("ru-dns", servers.getJSONObject(0).getString("tag"))
        assertEquals("https://8.8.8.8/dns-query", servers.getJSONObject(2).getString("address"))
        assertEquals("remote-doh", servers.getJSONObject(2).getString("tag"))
    }

    @Test
    fun metaRoutingPrecedesRussianBypassAndAdBlockingWhileQuicRemainsOptIn() {
        val enabled = XrayConfigGenerator.generateJson(
            config("tcp"),
            bypassRussianTraffic = true,
            adBlockingEnabled = true,
            blockQuic = true
        )
        val rules = enabled.getJSONObject("routing").getJSONArray("rules")
        val metaIndex = (0 until rules.length()).first {
            rules.getJSONObject(it).optJSONArray("domain")?.toString()?.contains("geosite:instagram") == true
        }
        val ruDomainIndex = (0 until rules.length()).first {
            rules.getJSONObject(it).optJSONArray("domain")?.toString()?.contains("geosite:category-ru") == true
        }
        val adIndex = (0 until rules.length()).first {
            rules.getJSONObject(it).optJSONArray("domain")?.toString()?.contains("category-ads-all") == true
        }
        val quicIndex = (0 until rules.length()).first {
            val rule = rules.getJSONObject(it)
            rule.optString("network") == "udp" && rule.optString("port") == "443"
        }
        assertTrue(metaIndex < ruDomainIndex)
        assertTrue(ruDomainIndex < adIndex)
        assertTrue(adIndex < quicIndex)
        assertEquals("proxy", rules.getJSONObject(metaIndex).optString("outboundTag"))
        assertEquals("direct", rules.getJSONObject(ruDomainIndex).optString("outboundTag"))
        assertTrue((0 until rules.length()).any {
            rules.getJSONObject(it).optJSONArray("domain")?.toString()?.contains("category-ads-all") == true &&
                rules.getJSONObject(it).optString("outboundTag") == "block"
        })
        assertTrue((0 until rules.length()).any {
            val rule = rules.getJSONObject(it)
            rule.optString("network") == "udp" && rule.optString("port") == "443" &&
                rule.optString("outboundTag") == "block"
        })

        val disabledRules = XrayConfigGenerator.generateJson(config("tcp")).getJSONObject("routing").getJSONArray("rules")
        assertFalse((0 until disabledRules.length()).any {
            val rule = disabledRules.getJSONObject(it)
            rule.optString("network") == "udp" && rule.optString("port") == "443"
        })
    }

    @Test
    fun mobileProfileDisablesIdleXmuxKeepAliveWithoutDroppingTransportExtra() {
        val generated = XrayConfigGenerator.generateJson(
            config(extra = """{"extra":{"scMaxEachPostBytes":1000000}}"""),
            mobileMode = true
        )
        val xhttp = generated.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("xhttpSettings")
        assertEquals(1000000, xhttp.getJSONObject("extra").getInt("scMaxEachPostBytes"))
        assertEquals(-1, xhttp.getJSONObject("xmux").getInt("hKeepAlivePeriod"))
        assertFalse(xhttp.getJSONObject("extra").has("xmux"))
        JSONObject(generated.toString())
    }

    @Test
    fun xhttpServerXmuxSettingsArePreservedOutsideMobileBatteryProfile() {
        val generated = XrayConfigGenerator.generateJson(
            config(extra = """{"xmux":{"hKeepAlivePeriod":45},"path":"/custom"}""")
        )
        val xhttp = generated.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("xhttpSettings")
        assertEquals("/custom", xhttp.getString("path"))
        assertEquals(45, xhttp.getJSONObject("xmux").getInt("hKeepAlivePeriod"))
    }

    @Test
    fun adBlockingIsEnabledByDefaultAndCanBeDisabledForPartnerLinks() {
        val defaultConfig = XrayConfigGenerator.generateJson(config("tcp"))
        val disabledConfig = XrayConfigGenerator.generateJson(config("tcp"), adBlockingEnabled = false)
        JSONObject(defaultConfig.toString())
        JSONObject(disabledConfig.toString())

        fun hasAdRule(json: JSONObject): Boolean {
            val rules = json.getJSONObject("routing").getJSONArray("rules")
            return (0 until rules.length()).any {
                rules.getJSONObject(it).optJSONArray("domain")?.toString()?.contains("category-ads-all") == true &&
                    rules.getJSONObject(it).optString("outboundTag") == "block"
            }
        }

        assertTrue(hasAdRule(defaultConfig))
        assertFalse(hasAdRule(disabledConfig))
        val rules = defaultConfig.getJSONObject("routing").getJSONArray("rules")
        assertFalse((0 until rules.length()).any {
            rules.getJSONObject(it).optString("network") == "udp" &&
                rules.getJSONObject(it).optString("port") == "443"
        })
    }

    @Test
    fun mobileProfileDisablesExplicitIdleKeepAliveButPreservesOtherXmuxSettings() {
        val generated = XrayConfigGenerator.generateJson(
            config(extra = """{"xmux":{"hKeepAlivePeriod":45,"maxConnections":2},"path":"/custom"}"""),
            mobileMode = true
        )
        val xhttp = generated.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("xhttpSettings")
        assertEquals(-1, xhttp.getJSONObject("xmux").getInt("hKeepAlivePeriod"))
        assertEquals(2, xhttp.getJSONObject("xmux").getInt("maxConnections"))
        assertEquals("/custom", xhttp.getString("path"))
    }

    @Test
    fun fastestAndMobilePoolsEmitLeastPingBalancerAndBurstObservatory() {
        val tcpPrimary = config("tcp")
        val tcpSecondary = tcpPrimary.copy(server = "edge2.example.org", serverName = "edge2.example.org")
        val fastest = XrayConfigGenerator.generateJson(
            config = tcpPrimary,
            candidateConfigs = listOf(tcpPrimary, tcpSecondary),
            useLeastPingBalancer = true
        )
        JSONObject(fastest.toString())
        assertPoolConfig(fastest, listOf("proxy-node-0", "proxy-node-1"))

        val mobilePrimary = config("xhttp")
        val mobileSecondary = mobilePrimary.copy(server = "mobile2.example.org", serverName = "mobile2.example.org")
        val mobile = XrayConfigGenerator.generateJson(
            config = mobilePrimary,
            candidateConfigs = listOf(mobilePrimary, mobileSecondary),
            useLeastPingBalancer = true,
            mobileMode = true
        )
        JSONObject(mobile.toString())
        assertPoolConfig(mobile, listOf("proxy-node-0", "proxy-node-1"))
        val outbounds = mobile.getJSONArray("outbounds")
        for (index in 0 until 2) {
            val xhttp = outbounds.getJSONObject(index).getJSONObject("streamSettings").getJSONObject("xhttpSettings")
            assertEquals(-1, xhttp.getJSONObject("xmux").getInt("hKeepAlivePeriod"))
        }
    }

    @Test
    fun aSingleCountryConfigDoesNotCreateAnUnnecessaryBalancer() {
        val single = XrayConfigGenerator.generateJson(config("tcp"), useLeastPingBalancer = true)
        JSONObject(single.toString())
        assertFalse(single.has("burstObservatory"))
        assertFalse(single.getJSONObject("routing").has("balancers"))
        assertEquals("proxy", single.getJSONArray("outbounds").getJSONObject(0).getString("tag"))
    }

    private fun assertPoolConfig(json: JSONObject, expectedTags: List<String>) {
        val outbounds = json.getJSONArray("outbounds")
        assertEquals(expectedTags.size + 3, outbounds.length())
        assertEquals(expectedTags, (0 until expectedTags.size).map { outbounds.getJSONObject(it).getString("tag") })

        val observatory = json.getJSONObject("burstObservatory")
        assertEquals("proxy-node-", observatory.getJSONArray("subjectSelector").getString(0))
        val pingConfig = observatory.getJSONObject("pingConfig")
        assertEquals("https://www.gstatic.com/generate_204", pingConfig.getString("destination"))
        assertEquals("5m", pingConfig.getString("interval"))
        assertEquals("3s", pingConfig.getString("timeout"))

        val routing = json.getJSONObject("routing")
        val balancers = routing.getJSONArray("balancers")
        val balancer = balancers.getJSONObject(0)
        assertEquals("proxy-balancer", balancer.getString("tag"))
        assertEquals("proxy-node-", balancer.getJSONArray("selector").getString(0))
        assertEquals("proxy-node-0", balancer.getString("fallbackTag"))
        assertEquals("leastPing", balancer.getJSONObject("strategy").getString("type"))
        val rules = routing.getJSONArray("rules")
        assertTrue((0 until rules.length()).any { rules.getJSONObject(it).optString("balancerTag") == "proxy-balancer" })
    }
}
