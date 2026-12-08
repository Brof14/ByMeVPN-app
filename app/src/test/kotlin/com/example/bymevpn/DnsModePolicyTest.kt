package com.example.bymevpn

import com.example.bymevpn.data.api.VpnSessionConfig
import com.example.bymevpn.vpn.xray.XrayConfigGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsModePolicyTest {

    private val baseConfig = VpnSessionConfig(
        server = "194.87.12.34",
        port = 443,
        uuid = "test-uuid-1234",
        security = "reality",
        serverName = "cloudflare.com",
        publicKey = "dGVzdC1wdWJsaWMta2V5LXRlc3QtcHVibGljLWtleS0x="
    )

    @Test
    fun cloudflareDnsModeGeneratesCorrectServers() {
        val json = XrayConfigGenerator.generateJson(baseConfig, dnsMode = "cloudflare")
        val dns = json.getJSONObject("dns")
        val servers = dns.getJSONArray("servers")

        assertEquals(3, servers.length())
        assertEquals("77.88.8.8", servers.getJSONObject(0).getString("address"))
        assertEquals("77.88.8.1", servers.getJSONObject(1).getString("address"))
        assertEquals("https://1.1.1.1/dns-query", servers.getJSONObject(2).getString("address"))
        assertEquals("ru-dns", servers.getJSONObject(0).getString("tag"))
        assertEquals("remote-doh", servers.getJSONObject(2).getString("tag"))
        assertEquals("UseIP", dns.getString("queryStrategy"))
    }

    @Test
    fun adguardDnsModeGeneratesAdGuardServers() {
        val json = XrayConfigGenerator.generateJson(baseConfig, dnsMode = "adguard")
        val dns = json.getJSONObject("dns")
        val servers = dns.getJSONArray("servers")

        assertEquals(3, servers.length())
        assertEquals("77.88.8.8", servers.getJSONObject(0).getString("address"))
        assertEquals("77.88.8.1", servers.getJSONObject(1).getString("address"))
        assertEquals("https://dns.adguard-dns.com/dns-query", servers.getJSONObject(2).getString("address"))
        assertEquals("remote-doh", servers.getJSONObject(2).getString("tag"))
        assertEquals("UseIP", dns.getString("queryStrategy"))
    }

    @Test
    fun googleDnsModeGeneratesGoogleServers() {
        val json = XrayConfigGenerator.generateJson(baseConfig, dnsMode = "google")
        val dns = json.getJSONObject("dns")
        val servers = dns.getJSONArray("servers")

        assertEquals(3, servers.length())
        assertEquals("77.88.8.8", servers.getJSONObject(0).getString("address"))
        assertEquals("77.88.8.1", servers.getJSONObject(1).getString("address"))
        assertEquals("https://8.8.8.8/dns-query", servers.getJSONObject(2).getString("address"))
        assertEquals("UseIP", dns.getString("queryStrategy"))
    }

    @Test
    fun fallbackDnsModeDefaultsToCloudflare() {
        val json = XrayConfigGenerator.generateJson(baseConfig, dnsMode = "custom_unknown")
        val dns = json.getJSONObject("dns")
        val servers = dns.getJSONArray("servers")

        assertEquals(3, servers.length())
        assertEquals("https://1.1.1.1/dns-query", servers.getJSONObject(2).getString("address"))
    }

    @Test
    fun tunInboundIncludesSniffingAndMtu() {
        val json = XrayConfigGenerator.generateJson(baseConfig, dnsMode = "cloudflare")
        val inbounds = json.getJSONArray("inbounds")
        val tun = inbounds.getJSONObject(0)

        assertEquals("tun", tun.getString("tag"))
        val settings = tun.getJSONObject("settings")
        assertEquals(1500, settings.getInt("mtu"))
        assertEquals(1500, settings.getInt("MTU"))

        val sniffing = tun.getJSONObject("sniffing")
        assertTrue(sniffing.getBoolean("enabled"))
        assertTrue(sniffing.getBoolean("routeOnly"))
        assertEquals("quic", sniffing.getJSONArray("destOverride").getString(2))
        assertFalse(inbounds.getJSONObject(1).has("sniffing"))
        assertFalse(inbounds.getJSONObject(2).has("sniffing"))
    }
}
