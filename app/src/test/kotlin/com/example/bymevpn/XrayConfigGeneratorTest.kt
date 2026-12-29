package com.example.bymevpn

import com.example.bymevpn.data.api.VpnSessionConfig
import com.example.bymevpn.vpn.xray.XrayConfigGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class XrayConfigGeneratorTest {

    @Test
    fun hysteriaUsesXrayOutboundAndTransportFormat() {
        val config = VpnSessionConfig(protocol = "hysteria2", server = "example.org", port = 443, uuid = "secret", encryption = "salamander", flow = "mask", serverName = "example.org", publicKey = "")
        val proxy = XrayConfigGenerator.generateJson(config).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("hysteria", proxy.getString("protocol"))
        assertEquals(2, proxy.getJSONObject("settings").getInt("version"))
        val stream = proxy.getJSONObject("streamSettings")
        assertEquals("hysteria", stream.getString("network"))
        assertEquals("secret", stream.getJSONObject("hysteriaSettings").getString("auth"))
        assertEquals("mask", stream.getJSONObject("finalmask").getJSONArray("udp").getJSONObject(0).getJSONObject("settings").getString("password"))
    }

    @Test
    fun preservesRealitySniFromSubscription() {
        val config = VpnSessionConfig(server = "example.org", port = 443, uuid = "test", security = "reality", serverName = "bymevpn.duckdns.org", publicKey = "test")
        val reality = XrayConfigGenerator.generateJson(config).getJSONArray("outbounds")
            .getJSONObject(0).getJSONObject("streamSettings").getJSONObject("realitySettings")
        assertEquals("bymevpn.duckdns.org", reality.getString("serverName"))
    }

    @Test
    fun rejectsMissingEndpointInsteadOfFallingBackToAnEmbeddedIp() {
        val config = VpnSessionConfig(
            server = " ",
            port = 443,
            uuid = "test",
            serverName = "bymevpn.duckdns.org",
            publicKey = "test"
        )

        val error = assertThrows(IllegalArgumentException::class.java) {
            XrayConfigGenerator.generateJson(config)
        }
        assertEquals("VPN server address is missing from the subscription", error.message)
    }

    @Test
    fun udp443IsNotGloballyBlocked() {
        val config = VpnSessionConfig(server = "example.org", port = 443, uuid = "test", serverName = "example.org", publicKey = "test")
        val rules = XrayConfigGenerator.generateJson(config).getJSONObject("routing").getJSONArray("rules")
        for (i in 0 until rules.length()) {
            val rule = rules.getJSONObject(i)
            org.junit.Assert.assertFalse(
                rule.optString("port") == "443" && rule.optString("network") == "udp" && rule.optString("outboundTag") == "block"
            )
        }
    }

    @Test
    fun russianBypassRulesAreEnabledByDefaultAndRespectTheUserOverride() {
        val config = VpnSessionConfig(server = "example.org", port = 443, uuid = "test", serverName = "example.org", publicKey = "test")
        val defaultRules = XrayConfigGenerator.generateJson(config)
            .getJSONObject("routing").getJSONArray("rules").toString()
        val enabled = XrayConfigGenerator.generateJson(config, bypassRussianTraffic = true)
            .getJSONObject("routing").getJSONArray("rules").toString()
        val disabled = XrayConfigGenerator.generateJson(config, bypassRussianTraffic = false)
            .getJSONObject("routing").getJSONArray("rules").toString()

        assertTrue("Russian bypass must be enabled by default", defaultRules.contains("geosite:category-ru"))
        assertTrue(defaultRules.contains("domain:ru") && defaultRules.contains("geoip:ru"))
        assertTrue(enabled.contains("geosite:category-ru") && enabled.contains("geoip:ru"))
        assertFalse(disabled.contains("geosite:category-ru") || disabled.contains("geoip:ru"))
        assertFalse(disabled.contains("domain:ru"))
    }

    @Test
    fun geoIpFallbackResolvesDomainsBeforeTheFinalProxyRule() {
        val config = VpnSessionConfig(server = "example.org", port = 443, uuid = "test", serverName = "example.org", publicKey = "test")
        val json = XrayConfigGenerator.generateJson(config)
        val routing = json.getJSONObject("routing")
        val rules = routing.getJSONArray("rules")

        assertEquals("IPOnDemand", routing.getString("domainStrategy"))
        val geoIpRule = (0 until rules.length()).first {
            rules.getJSONObject(it).optJSONArray("ip")?.toString()?.contains("geoip:ru") == true
        }
        val proxyFallbackRule = (0 until rules.length()).first {
            rules.getJSONObject(it).optString("network") == "tcp,udp"
        }
        assertTrue(geoIpRule < proxyFallbackRule)
        assertEquals("direct", rules.getJSONObject(geoIpRule).optString("outboundTag"))
    }

    @Test
    fun russianDestinationsAreDirectBeforeAdBlockingWhileMetaStaysProxied() {
        val config = VpnSessionConfig(
            server = "example.org",
            port = 443,
            uuid = "test",
            serverName = "example.org",
            publicKey = "test"
        )
        val json = XrayConfigGenerator.generateJson(
            config,
            bypassRussianTraffic = true,
            adBlockingEnabled = true
        )
        val rules = json.getJSONObject("routing").getJSONArray("rules")

        fun indexOfRule(predicate: (org.json.JSONObject) -> Boolean): Int =
            (0 until rules.length()).first { predicate(rules.getJSONObject(it)) }

        val metaIndex = indexOfRule {
            it.optJSONArray("domain")?.toString()?.contains("geosite:instagram") == true
        }
        val russianDomainIndex = indexOfRule {
            it.optJSONArray("domain")?.toString()?.contains("geosite:category-ru") == true
        }
        val russianIpIndex = indexOfRule {
            it.optJSONArray("ip")?.toString()?.contains("geoip:ru") == true
        }
        val adBlockIndex = indexOfRule {
            it.optJSONArray("domain")?.toString()?.contains("geosite:category-ads-all") == true
        }

        assertTrue(metaIndex < russianDomainIndex)
        assertTrue(russianDomainIndex < adBlockIndex)
        assertTrue(russianIpIndex < adBlockIndex)
        assertEquals("proxy", rules.getJSONObject(metaIndex).optString("outboundTag"))
        assertEquals("direct", rules.getJSONObject(russianDomainIndex).optString("outboundTag"))
        assertEquals("direct", rules.getJSONObject(russianIpIndex).optString("outboundTag"))
        val russianDomains = rules.getJSONObject(russianDomainIndex).getJSONArray("domain").toString()
        assertTrue(russianDomains.contains("domain:ru"))
        assertTrue(russianDomains.contains("domain:xn--p1ai"))
        assertTrue(russianDomains.contains("domain:sberbank.com"))
        assertTrue(russianDomains.contains("domain:tbank.tech"))
    }

    @Test
    fun russianDnsUsesDirectResolversAndRemoteDnsUsesProxy() {
        val config = VpnSessionConfig(
            server = "example.org",
            port = 443,
            uuid = "test",
            serverName = "example.org",
            publicKey = "test"
        )
        val json = XrayConfigGenerator.generateJson(config, bypassRussianTraffic = true)
        val dnsServers = json.getJSONObject("dns").getJSONArray("servers")
        val ruDns = (0 until dnsServers.length())
            .map { dnsServers.getJSONObject(it) }
            .first { it.optString("tag") == "ru-dns" }
        assertEquals("77.88.8.8", ruDns.getString("address"))
        assertEquals("geoip:ru", ruDns.getJSONArray("expectedIPs").getString(0))
        val ruDnsDomains = ruDns.getJSONArray("domains").toString()
        assertTrue(ruDnsDomains.contains("domain:ru"))
        assertTrue(ruDnsDomains.contains("domain:xn--p1ai"))

        val rules = json.getJSONObject("routing").getJSONArray("rules")
        fun routeForInbound(tag: String) = (0 until rules.length())
            .map { rules.getJSONObject(it) }
            .first { it.optJSONArray("inboundTag")?.toString()?.contains(tag) == true }

        assertEquals("direct", routeForInbound("ru-dns").optString("outboundTag"))
        assertEquals("proxy", routeForInbound("remote-doh").optString("outboundTag"))
    }

    @Test
    fun testGenerateJson_structure() {
        val config = VpnSessionConfig(
            protocol = "vless",
            server = "194.87.12.34",
            port = 443,
            uuid = "11111111-2222-3333-4444-555555555555",
            encryption = "none",
            flow = "xtls-rprx-vision",
            security = "reality",
            serverName = "gateway.cloudflare.com",
            publicKey = "0123456789abcdef0123456789abcdef0123456789a=",
            shortId = "123456",
            fingerprint = "chrome",
            network = "tcp"
        )

        val json = XrayConfigGenerator.generateJson(config)

        // Check inbounds: TUN + SOCKS + HTTP
        val inbounds = json.getJSONArray("inbounds")
        assertEquals(3, inbounds.length())

        val tunInbound = inbounds.getJSONObject(0)
        assertEquals("tun", tunInbound.getString("tag"))
        assertEquals("tun", tunInbound.getString("protocol"))
        assertEquals(1500, tunInbound.getJSONObject("settings").getInt("MTU"))
        val gateway = tunInbound.getJSONObject("settings").getJSONArray("gateway")
        assertEquals(2, gateway.length())
        assertEquals("26.26.26.2/24", gateway.getString(0))
        assertEquals("fd00:26:26::2/126", gateway.getString(1))

        val socksInbound = inbounds.getJSONObject(1)
        assertEquals("socks-in", socksInbound.getString("tag"))
        assertEquals(10808, socksInbound.getInt("port"))

        // Check outbounds (proxy, direct, dns-out, block)
        val outbounds = json.getJSONArray("outbounds")
        assertEquals(4, outbounds.length())

        val proxy = outbounds.getJSONObject(0)
        assertEquals("vless", proxy.getString("protocol"))
        assertEquals("proxy", proxy.getString("tag"))

        val vnext = proxy.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0)
        assertEquals("194.87.12.34", vnext.getString("address"))
        assertEquals(443, vnext.getInt("port"))

        val user = vnext.getJSONArray("users").getJSONObject(0)
        assertEquals("11111111-2222-3333-4444-555555555555", user.getString("id"))
        assertEquals("xtls-rprx-vision", user.getString("flow"))

        val stream = proxy.getJSONObject("streamSettings")
        assertEquals("tcp", stream.getString("network"))
        assertEquals("reality", stream.getString("security"))

        val reality = stream.getJSONObject("realitySettings")
        assertEquals("gateway.cloudflare.com", reality.getString("serverName"))
        assertEquals("0123456789abcdef0123456789abcdef0123456789a=", reality.getString("publicKey"))
        assertEquals("123456", reality.getString("shortId"))
        assertEquals("chrome", reality.getString("fingerprint"))

        // Check stats, policy, and dns
        assertNotNull(json.optJSONObject("stats"))
        assertNotNull(json.optJSONObject("policy"))
        assertNotNull(json.optJSONObject("dns"))
    }

    @Test
    fun hysteriaAcceptsDefaultEncryptionNoneWithoutThrowing() {
        val config = VpnSessionConfig(
            protocol = "hysteria2",
            server = "hy2.example.org",
            port = 443,
            uuid = "secret-pass",
            encryption = "none",
            serverName = "hy2.example.org",
            publicKey = ""
        )
        val proxy = XrayConfigGenerator.generateJson(config).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("hysteria", proxy.getString("protocol"))
        val stream = proxy.getJSONObject("streamSettings")
        assertEquals("hysteria", stream.getString("network"))
        org.junit.Assert.assertFalse(stream.has("finalmask"))
    }

    @Test
    fun splithttpAndXhttpNormalizeToXhttpAndOmitVisionFlow() {
        for (net in listOf("xhttp", "splithttp")) {
            val config = VpnSessionConfig(
                protocol = "vless",
                server = "cdn.example.org",
                port = 443,
                uuid = "11111111-2222-3333-4444-555555555555",
                flow = "xtls-rprx-vision",
                security = "reality",
                serverName = "cdn.example.org",
                publicKey = "pubkey",
                network = net,
                transportPath = "/xhttp-path",
                transportHost = "edge.example.org",
                transportMode = "auto",
                transportExtra = """{"scMaxEachPostBytes":1000000}"""
            )
            val proxy = XrayConfigGenerator.generateJson(config).getJSONArray("outbounds").getJSONObject(0)
            val user = proxy.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0)
                .getJSONArray("users").getJSONObject(0)
            org.junit.Assert.assertFalse("Vision flow must not be emitted for $net", user.has("flow"))

            val stream = proxy.getJSONObject("streamSettings")
            assertEquals("xhttp", stream.getString("network"))
            val xhttpSettings = stream.getJSONObject("xhttpSettings")
            assertEquals("/xhttp-path", xhttpSettings.getString("path"))
            assertEquals("edge.example.org", xhttpSettings.getString("host"))
            assertEquals("auto", xhttpSettings.getString("mode"))
            assertEquals(1000000, xhttpSettings.getJSONObject("extra").getInt("scMaxEachPostBytes"))
        }
    }
}
