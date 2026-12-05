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
    fun allLocalInboundsUseTheSameRouteOnlySniffingOverrides() {
        val inbounds = XrayConfigGenerator.generateJson(config("tcp")).getJSONArray("inbounds")
        assertEquals(3, inbounds.length())
        for (index in 0 until inbounds.length()) {
            val sniffing = inbounds.getJSONObject(index).getJSONObject("sniffing")
            assertTrue(sniffing.getBoolean("enabled"))
            assertTrue(sniffing.getBoolean("routeOnly"))
            assertEquals(
                listOf("http", "tls", "quic"),
                (0 until sniffing.getJSONArray("destOverride").length())
                    .map { sniffing.getJSONArray("destOverride").getString(it) }
            )
        }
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
    fun metaRoutingPrecedesRussianBypassAndAdAndQuicRulesAreOptIn() {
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
        assertTrue(adIndex < metaIndex)
        assertTrue(quicIndex < metaIndex)
        assertTrue(metaIndex < ruDomainIndex)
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
    fun mobileProfileAddsDefaultXmuxKeepAliveWithoutDroppingServerTransportExtra() {
        val generated = XrayConfigGenerator.generateJson(
            config(extra = """{"extra":{"scMaxEachPostBytes":1000000}}"""),
            mobileMode = true
        )
        val xhttp = generated.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("xhttpSettings")
        assertEquals(1000000, xhttp.getJSONObject("extra").getInt("scMaxEachPostBytes"))
        assertEquals(30, xhttp.getJSONObject("xmux").getInt("hKeepAlivePeriod"))
        assertFalse(xhttp.getJSONObject("extra").has("xmux"))
        JSONObject(generated.toString())
    }

    @Test
    fun xhttpServerXmuxSettingsArePreservedAndMobileDefaultOnlyFillsMissingKeepAlive() {
        val generated = XrayConfigGenerator.generateJson(
            config(extra = """{"xmux":{"hKeepAlivePeriod":45},"path":"/custom"}"""),
            mobileMode = true
        )
        val xhttp = generated.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("xhttpSettings")
        assertEquals("/custom", xhttp.getString("path"))
        assertEquals(45, xhttp.getJSONObject("xmux").getInt("hKeepAlivePeriod"))
    }

    @Test
    fun fastestAndAdFreeProfilesProduceValidJsonWithoutQuicBlocking() {
        val fastest = XrayConfigGenerator.generateJson(config("tcp"))
        val adFree = XrayConfigGenerator.generateJson(config("tcp"), adBlockingEnabled = true)
        JSONObject(fastest.toString())
        JSONObject(adFree.toString())
        val rules = adFree.getJSONObject("routing").getJSONArray("rules")
        assertTrue((0 until rules.length()).any {
            rules.getJSONObject(it).optJSONArray("domain")?.toString()?.contains("category-ads-all") == true
        })
        assertFalse((0 until rules.length()).any {
            rules.getJSONObject(it).optString("network") == "udp" &&
                rules.getJSONObject(it).optString("port") == "443"
        })
    }
}
