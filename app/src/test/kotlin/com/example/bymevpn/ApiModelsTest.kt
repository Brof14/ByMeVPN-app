package com.example.bymevpn

import com.example.bymevpn.data.api.ApiConfig
import com.example.bymevpn.data.api.ApiError
import com.example.bymevpn.data.api.ApiJsonParsers
import com.example.bymevpn.data.api.TelegramAuthStatus
import com.example.bymevpn.data.CountryFlags
import com.example.bymevpn.data.subscription.SubscriptionFetchPolicy
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiModelsTest {
    @Test
    fun allIsoCountryCodesProduceRecognizableFlags() {
        for (country in java.util.Locale.getISOCountries()) {
            val flag = CountryFlags.emoji(country)
            assertNotNull(country, flag)
            assertEquals(country, CountryFlags.regionIn(flag!!))
        }
        assertEquals("🇬🇧", CountryFlags.emoji("UK"))
    }
    @Test
    fun serverFlagsCoverCountryCodesAndFlagsInRemarks() {
        val servers = ApiJsonParsers.parseServers(JSONArray("""[{"node_code":"fi","country_code":"fi"},{"node_code":"au","remark":"🇦🇺 Sydney"},{"node_code":"jp","remark":"Japan 1"},{"node_code":"unknown","country_code":"ZZ"}]"""))
        assertEquals("🇫🇮", servers[0].flag)
        assertEquals("au", servers[1].countryCode)
        assertEquals("🇦🇺", servers[1].flag)
        assertEquals("jp", servers[2].countryCode)
        assertEquals("🇯🇵", servers[2].flag)
        assertEquals("🌐", servers[3].flag)
    }
    @Test
    fun serverResponseSupportsSubscriptionUrlAndNodeAliases() {
        val response = ApiJsonParsers.parseServerListResponse(
            JSONObject(
                """
                {
                  "sub_url": "https://panel.example/sub/token",
                  "nodes": [
                    {"node_code": "nl-1"},
                    {"node_code": "de-1"}
                  ]
                }
                """.trimIndent()
            )
        )
        assertEquals("https://panel.example/sub/token", response.subscriptionUrl)
        assertEquals(2, ApiJsonParsers.parseServers(response.servers).size)
    }

    @Test
    fun serverResponseSupportsNestedDataAndRawArray() {
        val nested = ApiJsonParsers.parseServerListResponse(
            JSONObject(
                """
                {
                  "data": {
                    "subscription": {"url": "https://panel.example/sub/nested"},
                    "servers": [{"code": "node-a"}]
                  }
                }
                """.trimIndent()
            )
        )
        assertEquals("https://panel.example/sub/nested", nested.subscriptionUrl)
        assertEquals("node-a", ApiJsonParsers.parseServers(nested.servers).single().nodeCode)

        val raw = ApiJsonParsers.parseServerListResponse(
            JSONObject("""{"raw_array":[{"node_code":"node-b"}]}""")
        )
        assertEquals("node-b", ApiJsonParsers.parseServers(raw.servers).single().nodeCode)
    }

    @Test
    fun serverParserRetainsXhttpTransportMetadataAcrossApiShapes() {
        val servers = ApiJsonParsers.parseServers(
            JSONArray(
                """
                [
                  {"node_code":"top","network":"xhttp"},
                  {"node_code":"nested","config":{"network":"splithttp"}},
                  {"node_code":"transport","transport":"xhttp"},
                  {"node_code":"network-type","network_type":"xhttp"}
                ]
                """.trimIndent()
            )
        )
        assertEquals(listOf("xhttp", "splithttp", "xhttp", "xhttp"), servers.map { it.network })
    }

    @Test
    fun vpnSessionParserPreservesSnakeCaseAndCamelCaseTransportExtra() {
        val base = """
            {
              "server":"edge.example.org",
              "port":443,
              "uuid":"11111111-2222-4333-8444-555555555555",
              "security":"reality",
              "server_name":"edge.example.org",
              "public_key":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
              "network":"xhttp"
            }
        """.trimIndent()
        val snake = ApiJsonParsers.parseVpnSessionConfig(
            JSONObject(base).put(
                "transport_extra",
                JSONObject().put("scMaxEachPostBytes", 1000000)
                    .put("xmux", JSONObject().put("hKeepAlivePeriod", 45))
            )
        )
        val camel = ApiJsonParsers.parseVpnSessionConfig(
            JSONObject(base).put(
                "transportExtra",
                JSONObject().put("path", "/custom").put("xmux", JSONObject().put("hKeepAlivePeriod", 60))
            )
        )

        val snakeSettings = com.example.bymevpn.vpn.xray.XrayConfigGenerator.generateJson(snake)
            .getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("xhttpSettings")
        assertEquals(1000000, snakeSettings.getInt("scMaxEachPostBytes"))
        assertEquals(45, snakeSettings.getJSONObject("xmux").getInt("hKeepAlivePeriod"))

        val camelSettings = com.example.bymevpn.vpn.xray.XrayConfigGenerator.generateJson(camel)
            .getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("xhttpSettings")
        assertEquals("/custom", camelSettings.getString("path"))
        assertEquals(60, camelSettings.getJSONObject("xmux").getInt("hKeepAlivePeriod"))
    }

    @Test
    fun serverParserUsesNonBlankNodeCodeAndSkipsMissingOrDuplicateIds() {
        val servers = ApiJsonParsers.parseServers(
            JSONArray(
                """
                [
                  {"code": "", "node_code": "node-a"},
                  {"code": "node-b"},
                  {"code": "node-b"},
                  {"remark": "missing id"}
                ]
                """.trimIndent()
            )
        )
        assertEquals(listOf("node-a", "node-b"), servers.map { it.nodeCode })
    }

    @Test
    fun subscriptionFetchPolicyWaitsForFirstStaleOrForcedRefreshOnly() {
        val now = 1_800_000_000_000L
        assertTrue(SubscriptionFetchPolicy.shouldAwaitRefresh(false, false, 0, now, now))
        assertTrue(SubscriptionFetchPolicy.shouldAwaitRefresh(false, true, 5, now, now))
        assertTrue(SubscriptionFetchPolicy.shouldAwaitRefresh(true, false, 5, now, now))
        assertFalse(SubscriptionFetchPolicy.shouldAwaitRefresh(false, false, 5, now - 60_000L, now))
        assertTrue(
            SubscriptionFetchPolicy.shouldAwaitRefresh(
                false, false, 5,
                now - SubscriptionFetchPolicy.REFRESH_INTERVAL_MS,
                now
            )
        )
    }

    @Test
    fun earlyServerSummaryNeverBypassesFirstDeviceOrForcedVerification() {
        assertTrue(
            SubscriptionFetchPolicy.canRenderEarlyApiSummary(
                shouldAwaitRefresh = true,
                registeringDevice = false,
                forcedRefresh = false,
                apiNodeCount = 8
            )
        )
        assertFalse(
            SubscriptionFetchPolicy.canRenderEarlyApiSummary(
                shouldAwaitRefresh = true,
                registeringDevice = true,
                forcedRefresh = false,
                apiNodeCount = 8
            )
        )
        assertFalse(
            SubscriptionFetchPolicy.canRenderEarlyApiSummary(
                shouldAwaitRefresh = true,
                registeringDevice = false,
                forcedRefresh = true,
                apiNodeCount = 8
            )
        )
        assertFalse(
            SubscriptionFetchPolicy.canRenderEarlyApiSummary(
                shouldAwaitRefresh = true,
                registeringDevice = false,
                forcedRefresh = false,
                apiNodeCount = 0
            )
        )
        assertFalse(
            SubscriptionFetchPolicy.canRenderEarlyApiSummary(
                shouldAwaitRefresh = false,
                registeringDevice = false,
                forcedRefresh = false,
                apiNodeCount = 8
            )
        )
    }

    @Test
    fun preservesTrialUnavailabilityReason() {
        val status = ApiJsonParsers.parseSubscriptionStatus(JSONObject("""{"status":"none","trial_available":false,"trial_unavailable_reason":"trial_already_used"}"""))
        assertEquals("trial_already_used", status.trialUnavailableReason)
    }

    @Test
    fun telegramSessionStatusRejectsMissingOrUnexpectedServerResponses() {
        assertEquals(TelegramAuthStatus.PENDING, TelegramAuthStatus.parse("pending"))
        assertEquals(TelegramAuthStatus.AUTHENTICATED, TelegramAuthStatus.parse("authenticated"))
        assertEquals(TelegramAuthStatus.EXPIRED, TelegramAuthStatus.parse("expired"))
        assertEquals("INVALID_AUTH_RESPONSE", org.junit.Assert.assertThrows(ApiError::class.java) {
            TelegramAuthStatus.parse(null)
        }.code)
        assertEquals("INVALID_AUTH_RESPONSE", org.junit.Assert.assertThrows(ApiError::class.java) {
            TelegramAuthStatus.parse("waiting-but-not-a-contract")
        }.code)
    }

    @Test
    fun missingServerMetadataDoesNotInventCountryOrLatency() {
        val server = ApiJsonParsers.parseServers(JSONArray("[{\"node_code\":\"node\"}]")).single()
        assertEquals("", server.countryCode)
        assertEquals("", server.city)
        assertEquals(-1, server.pingMs)
        assertEquals(-1, server.loadPercent)
        assertEquals("VPN", server.protocol)
    }

    @Test
    fun unknownRenewalIsNotReportedAsEnabledOrDisabled() {
        assertNull(ApiJsonParsers.parseSubscriptionStatus(JSONObject("{\"status\":\"active\"}")).autoRenew)
        assertEquals(false, ApiJsonParsers.parseSubscriptionStatus(JSONObject("{\"status\":\"active\",\"auto_renew\":false}")).autoRenew)
        assertEquals(true, ApiJsonParsers.parseSubscriptionStatus(JSONObject("{\"status\":\"active\",\"auto_renew\":true}")).autoRenew)
    }

    @Test
    fun subscriptionStatusIsNormalizedBeforeAccessAndTrialDecisions() {
        assertEquals(
            "active",
            ApiJsonParsers.parseSubscriptionStatus(JSONObject("{\"status\":\" ACTIVE \"}")).status
        )
    }

    @Test
    fun trialBootstrapMetadataIsParsedAndMissingFieldsStayDisabled() {
        val bootstrap = ApiJsonParsers.parseSubscriptionStatus(
            JSONObject("""{"status":"trial","max_devices":2,"seconds_remaining":600,"entitlement_bootstrap":true,"entitlement_expires_at":1793670000}""")
        )
        assertEquals(true, bootstrap.entitlementBootstrap)
        assertEquals(1793670000L, bootstrap.entitlementExpiresAt)

        val ordinary = ApiJsonParsers.parseSubscriptionStatus(JSONObject("""{"status":"trial","max_devices":2}"""))
        assertEquals(false, ordinary.entitlementBootstrap)
        assertNull(ordinary.entitlementExpiresAt)
    }

    @Test
    fun serverBootstrapProofUsesItsShortLifetimeInsteadOfTheFullSubscriptionTerm() {
        val nowMillis = 1_793_670_000_000L
        val current = ApiJsonParsers.parseSubscriptionStatus(
            JSONObject("""{"status":"active","plan_code":"1m_d2","max_devices":2,"seconds_remaining":2500000}""")
        )
        val updated = ApiJsonParsers.mergeServerAccessProof(
            current,
            JSONObject("""{"entitlement":"signed-proof","entitlement_bootstrap":true,"entitlement_expires_at":1793670600}"""),
            nowMillis
        )

        assertEquals("signed-proof", updated?.entitlement)
        assertEquals(true, updated?.entitlementBootstrap)
        assertEquals(600L, updated?.secondsRemaining)
        assertEquals(1793670600L, updated?.entitlementExpiresAt)
    }

    @Test
    fun serverBootstrapProofWithoutExpiryIsRejected() {
        val current = ApiJsonParsers.parseSubscriptionStatus(JSONObject("""{"status":"active","max_devices":2}"""))
        assertNull(
            ApiJsonParsers.mergeServerAccessProof(
                current,
                JSONObject("""{"entitlement":"signed-proof","entitlement_bootstrap":true}""")
            )
        )
    }

    @Test
    fun deviceParserNeverInventsDeleteIdsAndKeepsDistinctDevicesWithSameModel() {
        val devices = ApiJsonParsers.parseDevices(
            JSONArray(
                """
                [
                  {"device_model":"Xiaomi 2312","platform":"Android","is_current":true},
                  {"id":41,"device_model":"Xiaomi 2312","platform":"Android"},
                  {"id":42,"device_model":"Xiaomi 2312","platform":"Android"}
                ]
                """.trimIndent()
            )
        )

        assertEquals(listOf("41", "42"), devices.map { it.id })
        assertEquals(2, devices.size)
        assertEquals(devices[0].deviceModel, devices[1].deviceModel)
    }

    @Test
    fun missingDeviceListIsNotTreatedAsEmpty() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ApiJsonParsers.parseDeviceResponse(JSONObject("{}"))
        }
        assertTrue(ApiJsonParsers.parseDeviceResponse(JSONObject("{\"devices\":[]}")).isEmpty())
        val fromRawArray = ApiJsonParsers.parseDeviceResponse(
            JSONObject("""{"raw_array":[{"id":7,"device_model":"Pixel 9","platform":"Android"}]}""")
        )
        assertEquals(1, fromRawArray.size)
        assertEquals("Pixel 9", fromRawArray.single().deviceModel)
    }

    @Test
    fun duplicateServerRowsMergeOnlyWhenTheirStableIdsMatch() {
        val devices = ApiJsonParsers.parseDevices(
            JSONArray(
                """
                [
                  {"id":41,"device_model":"Xiaomi","last_active":"Yesterday"},
                  {"id":41,"device_model":"Xiaomi","is_current":true,"last_active":"Now"}
                ]
                """.trimIndent()
            )
        )

        assertEquals(1, devices.size)
        assertEquals(true, devices.single().isCurrent)
        assertEquals("Now", devices.single().lastActive)
    }

    @Test
    fun activePanelClientIsNotMistakenForThisPhone() {
        val device = ApiJsonParsers.parseDevices(
            JSONArray("[{\"id\":41,\"device_model\":\"Xiaomi\",\"is_active\":true}]")
        ).single()

        assertEquals(false, device.isCurrent)
    }

    @Test
    fun testParseVpnSessionConfig_vlessReality() {
        val jsonString = """
            {
              "protocol": "vless",
              "server": "185.123.45.67",
              "port": 443,
              "uuid": "b7f12345-6789-abcd-ef01-23456789abcd",
              "encryption": "none",
              "flow": "xtls-rprx-vision",
              "security": "reality",
              "server_name": "example.com",
              "public_key": "xrayRealityPublicKeyPlaceholder123456789=",
              "short_id": "abcd1234",
              "fingerprint": "chrome",
              "network": "tcp",
              "expires_at": "2026-09-18T12:00:00Z"
            }
        """.trimIndent()

        val json = JSONObject(jsonString)
        val config = ApiJsonParsers.parseVpnSessionConfig(json)

        assertEquals("vless", config.protocol)
        assertEquals("185.123.45.67", config.server)
        assertEquals(443, config.port)
        assertEquals("b7f12345-6789-abcd-ef01-23456789abcd", config.uuid)
        assertEquals("none", config.encryption)
        assertEquals("xtls-rprx-vision", config.flow)
        assertEquals("reality", config.security)
        assertEquals("example.com", config.serverName)
        assertEquals("xrayRealityPublicKeyPlaceholder123456789=", config.publicKey)
        assertEquals("abcd1234", config.shortId)
        assertEquals("chrome", config.fingerprint)
        assertEquals("tcp", config.network)
        assertEquals("2026-09-18T12:00:00Z", config.expiresAt)
    }

    @Test
    fun testApiError_structuredError() {
        val jsonString = """
            {
              "error": {
                "code": "SUBSCRIPTION_REQUIRED",
                "message": "Active subscription required"
              }
            }
        """.trimIndent()

        val error = ApiError.fromJson(jsonString)
        assertEquals("SUBSCRIPTION_REQUIRED", error.code)
        assertEquals("Active subscription required", error.message)
    }

    @Test
    fun testApiError_stringError() {
        val jsonString = """{"error": "Invalid credentials"}"""
        val error = ApiError.fromJson(jsonString)
        assertEquals("API_ERROR", error.code)
        assertEquals("Invalid credentials", error.message)
    }
}
