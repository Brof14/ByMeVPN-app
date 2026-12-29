package com.example.bymevpn.vpn.xray

import com.example.bymevpn.data.api.VpnSessionConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * Generates standard production-grade Xray-core client JSON configurations
 * for VLESS + XTLS-Vision + Reality and Hysteria 2.
 */
object XrayConfigGenerator {

    const val SOCKS_LOCAL_PORT = 10808
    const val HTTP_LOCAL_PORT = 10809

    // Country-code domains are direct even when a service is missing from GeoSite.
    // Financial hosts on global TLDs cover common Russian banking/API endpoints.
    private val russianDirectDomainMatchers = listOf(
        "geosite:category-ru",
        "domain:ru",
        "domain:xn--p1ai",
        "domain:su",
        "domain:moscow",
        "domain:xn--80adxhks",
        "domain:xn--p1acf",
        "domain:sberbank.com",
        "domain:tinkoff.com",
        "domain:tbank.tech",
        "domain:vtb.com",
        "domain:alfabank.com",
        "domain:moex.com",
        "domain:spbexchange.com"
    )

    /**
     * Checks a session with the production generator before it is added to an automatic
     * outbound pool. One incomplete secondary node must not invalidate the primary node.
     */
    fun isSessionConfigValid(config: VpnSessionConfig): Boolean = runCatching {
        generateJson(
            config = config,
            candidateConfigs = listOf(config),
            useLeastPingBalancer = false
        )
    }.isSuccess

    /**
     * Generates a complete, valid Xray JSON client config object from VpnSessionConfig.
     */
    fun generateJson(
        config: VpnSessionConfig,
        bypassRussianTraffic: Boolean = true,
        dnsMode: String = "cloudflare",
        adBlockingEnabled: Boolean = true,
        blockQuic: Boolean = false,
        mobileMode: Boolean = false,
        candidateConfigs: List<VpnSessionConfig> = listOf(config),
        useLeastPingBalancer: Boolean = false
    ): JSONObject {
        val poolConfigs = (candidateConfigs.ifEmpty { listOf(config) })
            .let { candidates -> if (candidates.firstOrNull() == config) candidates else listOf(config) + candidates }
            .distinctBy { candidate ->
                listOf(
                    candidate.protocol, candidate.server, candidate.port, candidate.uuid,
                    candidate.security, candidate.network, candidate.serverName, candidate.publicKey, candidate.shortId
                ).joinToString("\u0000")
            }
            .take(8)
        val balancingActive = useLeastPingBalancer && poolConfigs.size > 1
        val root = JSONObject()

        // 1. Log configuration
        root.put("log", JSONObject().apply {
            put("loglevel", "warning")
            put("access", "none")
        })

        // 2. Split DNS. DNS server tags are inbound tags for their internal
        // resolver connections: RU DNS is routed directly, remote DoH strictly
        // through the proxy outbound.
        val remoteDoh = when (dnsMode.trim().lowercase(java.util.Locale.ROOT)) {
            "google" -> "https://8.8.8.8/dns-query"
            "adguard" -> "https://dns.adguard-dns.com/dns-query"
            else -> "https://1.1.1.1/dns-query"
        }
        root.put("dns", JSONObject().apply {
            put("servers", JSONArray().apply {
                if (bypassRussianTraffic) {
                    listOf("77.88.8.8", "77.88.8.1").forEach { resolver ->
                        put(JSONObject().apply {
                            put("address", resolver)
                            put("domains", JSONArray().apply {
                                russianDirectDomainMatchers.forEach { put(it) }
                            })
                            // Xray's JSON field is named expectedIPs (not expectIPs).
                            put("expectedIPs", JSONArray().put("geoip:ru"))
                            put("tag", "ru-dns")
                        })
                    }
                }
                put(JSONObject().apply {
                    put("address", remoteDoh)
                    put("tag", "remote-doh")
                })
            })
            put("queryStrategy", "UseIP")
        })

        // 3. Stats & Policy
        root.put("stats", JSONObject())
        root.put("policy", JSONObject().apply {
            put("levels", JSONObject().apply {
                put("8", JSONObject().apply {
                    put("handshake", 4)
                    put("connIdle", 300)
                    put("uplinkOnly", 1)
                    put("downlinkOnly", 1)
                    put("statsUserUplink", true)
                    put("statsUserDownlink", true)
                })
            })
            put("system", JSONObject().apply {
                put("statsInboundUplink", true)
                put("statsInboundDownlink", true)
                put("statsOutboundUplink", true)
                put("statsOutboundDownlink", true)
            })
        })

        // 4. Inbounds: Layer 3 Native TUN + Local SOCKS5 & HTTP
        val inboundsArray = JSONArray().apply {
            // TUN inbound - captures Android VPN traffic routed through the TUN fd
            put(JSONObject().apply {
                put("tag", "tun")
                put("port", 0)
                put("protocol", "tun")
                put("settings", JSONObject().apply {
                    put("name", "xray0")
                    put("mtu", 1500)
                    put("MTU", 1500)
                    put("userLevel", 8)
                    put("gateway", JSONArray().apply {
                        put("26.26.26.2/24")
                        // VpnService routes ::/0 and assigns fd00:26:26::1/126;
                        // the Xray TUN stack needs its paired IPv6 address too.
                        put("fd00:26:26::2/126")
                    })
                })
                put("sniffing", JSONObject().apply {
                    put("enabled", true)
                    put("destOverride", JSONArray().apply {
                        put("http")
                        put("tls")
                        if (!blockQuic) put("quic")
                    })
                    put("routeOnly", true)
                })
            })

            // SOCKS5 inbound
            put(JSONObject().apply {
                put("tag", "socks-in")
                put("port", SOCKS_LOCAL_PORT)
                put("listen", "127.0.0.1")
                put("protocol", "socks")
                put("settings", JSONObject().apply {
                    put("auth", "noauth")
                    put("udp", true)
                    put("userLevel", 8)
                })

            })

            // HTTP inbound
            put(JSONObject().apply {
                put("tag", "http")
                put("port", HTTP_LOCAL_PORT)
                put("listen", "127.0.0.1")
                put("protocol", "http")
                put("settings", JSONObject().apply {
                    put("userLevel", 8)
                })

            })
        }
        root.put("inbounds", inboundsArray)

        // 5. Outbounds (Primary VLESS+Reality / Hysteria 2 proxy outbound, direct, dns-out, block)
        val outboundsArray = JSONArray()
        // Never silently fall back to a baked-in server IP: VPN endpoints are
        // owned by the subscription/backend and may change independently.
        val serverAddress = config.server.trim()
        require(serverAddress.isNotEmpty()) { "VPN server address is missing from the subscription" }
        require(config.port in 1..65535) { "VPN port is missing or invalid" }
        require(config.uuid.isNotBlank()) { "VPN credentials are missing" }
        val protocol = config.protocol.lowercase()
        require(protocol in setOf("vless", "hysteria2", "hy2")) {
            "Unsupported VPN protocol"
        }

        // Main proxy outbound
        val proxyOutbound = JSONObject().apply {
            put("tag", "proxy")
            val proto = protocol

            if (proto == "hysteria2" || proto == "hy2") {
                put("protocol", "hysteria")
                put("settings", JSONObject().apply {
                    put("version", 2)
                    put("address", serverAddress)
                    put("port", config.port)
                })

                val streamSettings = JSONObject().apply {
                    put("network", "hysteria")
                    put("security", "tls")
                    put("hysteriaSettings", JSONObject().apply {
                        put("version", 2)
                        put("auth", config.uuid)
                    })
                    val tlsSettings = JSONObject().apply {
                        if (config.serverName.isNotBlank()) put("serverName", config.serverName)
                        put("fingerprint", config.fingerprint.ifEmpty { "firefox" })
                        put("alpn", JSONArray().apply {
                            (config.alpn.ifBlank { "h3" }).split(",").map { it.trim() }
                                .filter { it.isNotEmpty() }.forEach { put(it) }
                        })
                    }
                    put("tlsSettings", tlsSettings)

                    if (config.encryption.isNotBlank() && !config.encryption.equals("none", ignoreCase = true)) {
                        require(config.encryption.equals("salamander", ignoreCase = true)) { "Unsupported Hysteria obfuscation" }
                        put("finalmask", JSONObject().apply {
                            put("udp", JSONArray().put(JSONObject().apply {
                                put("type", config.encryption)
                                put("settings", JSONObject().put("password", config.flow))
                            }))
                        })
                    }
                }
                put("streamSettings", streamSettings)

            } else {
                // VLESS is selected only for a supported protocol, never as a fallback.
                val security = config.security.lowercase()
                require(security in setOf("none", "tls", "reality")) { "Unsupported VLESS security" }
                val rawNetwork = config.network.ifBlank { "tcp" }.trim().lowercase()
                val network = when (rawNetwork) {
                    "splithttp" -> "xhttp"
                    "websocket" -> "ws"
                    else -> rawNetwork
                }
                require(network in setOf("tcp", "raw", "grpc", "xhttp", "ws", "httpupgrade")) {
                    "Unsupported VLESS transport"
                }
                require(security != "reality" || network in setOf("tcp", "raw", "grpc", "xhttp")) {
                    "Unsupported Reality transport"
                }
                if (security == "reality") {
                    require(config.serverName.isNotBlank()) { "Reality SNI is missing" }
                    require(config.publicKey.isNotBlank()) { "Reality public key is missing" }
                }
                put("protocol", "vless")

                val usersArray = JSONArray().apply {
                    put(JSONObject().apply {
                        put("id", config.uuid)
                        put("encryption", config.encryption.ifEmpty { "none" })
                        // XTLS Vision flow is only valid on TCP/RAW transports; setting it on
                        // XHTTP/gRPC/WS causes Xray-core startup failure.
                        if (config.flow.isNotBlank() && network in setOf("tcp", "raw")) {
                            put("flow", config.flow)
                        }
                    })
                }

                val vnextArray = JSONArray().apply {
                    put(JSONObject().apply {
                        put("address", serverAddress)
                        put("port", config.port)
                        put("users", usersArray)
                    })
                }

                put("settings", JSONObject().apply {
                    put("vnext", vnextArray)
                })

                val streamSettings = JSONObject().apply {
                    put("network", network)
                    if (network == "grpc") {
                        put("grpcSettings", JSONObject().apply {
                            put("serviceName", config.transportPath)
                            if (config.transportMode.equals("multi", ignoreCase = true)) put("multiMode", true)
                        })
                    }
                    if (network == "xhttp") {
                        put("xhttpSettings", buildXhttpSettings(config, mobileMode))
                    }
                    if (network == "ws") {
                        put("wsSettings", JSONObject().apply {
                            if (config.transportPath.isNotBlank()) put("path", config.transportPath)
                            if (config.transportHost.isNotBlank()) {
                                put("headers", JSONObject().put("Host", config.transportHost))
                            }
                        })
                    }
                    if (network == "httpupgrade") {
                        put("httpupgradeSettings", JSONObject().apply {
                            if (config.transportPath.isNotBlank()) put("path", config.transportPath)
                            if (config.transportHost.isNotBlank()) put("host", config.transportHost)
                        })
                    }
                    val sec = security
                    put("security", sec)

                    if (sec == "reality") {
                        val sni = config.serverName
                        val realitySettings = JSONObject().apply {
                            put("show", false)
                            put("fingerprint", config.fingerprint.ifEmpty { "chrome" })
                            put("serverName", sni)
                            put("publicKey", config.publicKey)
                            put("shortId", config.shortId)
                            put("spiderX", "")
                        }
                        put("realitySettings", realitySettings)
                    } else if (sec == "tls") {
                        val tlsSni = config.serverName
                        val tlsSettings = JSONObject().apply {
                            if (tlsSni.isNotBlank()) put("serverName", tlsSni)
                            put("fingerprint", config.fingerprint.ifEmpty { "chrome" })
                            if (config.alpn.isNotBlank()) {
                                put("alpn", JSONArray().apply {
                                    config.alpn.split(",").map { it.trim() }
                                        .filter { it.isNotEmpty() }.forEach { put(it) }
                                })
                            }
                        }
                        put("tlsSettings", tlsSettings)
                    }

                }

                put("streamSettings", streamSettings)
            }
        }
        outboundsArray.put(proxyOutbound)

        // Direct outbound
        outboundsArray.put(JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
        })

        // Dedicated DNS Outbound - internal Xray DNS handler
        outboundsArray.put(JSONObject().apply {
            put("tag", "dns-out")
            put("protocol", "dns")
        })

        // Block outbound
        outboundsArray.put(JSONObject().apply {
            put("tag", "block")
            put("protocol", "blackhole")
        })

        if (balancingActive) {
            val pooledOutbounds = JSONArray()
            poolConfigs.forEachIndexed { index, candidate ->
                val candidateOutbound = if (index == 0) {
                    proxyOutbound
                } else {
                    generateJson(
                        config = candidate,
                        bypassRussianTraffic = bypassRussianTraffic,
                        dnsMode = dnsMode,
                        adBlockingEnabled = adBlockingEnabled,
                        blockQuic = blockQuic,
                        mobileMode = mobileMode,
                        candidateConfigs = listOf(candidate),
                        useLeastPingBalancer = false
                    ).getJSONArray("outbounds").getJSONObject(0)
                }
                candidateOutbound.put("tag", "proxy-node-$index")
                pooledOutbounds.put(candidateOutbound)
            }
            for (index in 1 until outboundsArray.length()) {
                pooledOutbounds.put(outboundsArray.getJSONObject(index))
            }
            root.put("outbounds", pooledOutbounds)
            root.put("burstObservatory", JSONObject().apply {
                put("subjectSelector", JSONArray().put("proxy-node-"))
                put("pingConfig", JSONObject().apply {
                    put("destination", "https://www.gstatic.com/generate_204")
                    put("interval", "5m")
                    put("sampling", 1)
                    put("timeout", "3s")
                })
            })
        } else {
            root.put("outbounds", outboundsArray)
        }

        fun routeViaProxy(rule: JSONObject) {
            if (balancingActive) {
                rule.put("balancerTag", "proxy-balancer")
            } else {
                rule.put("outboundTag", "proxy")
            }
        }

        // 6. Routing Rules
        val rulesArray = JSONArray().apply {
            // Rule 1: Intercept DNS traffic (port 53) from TUN inbound exclusively to dns-out (prevents internal DNS loop)
            put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().apply { put("tun") })
                put("port", "53")
                put("network", "udp,tcp")
                put("outboundTag", "dns-out")
            })

            // Explicitly route resolver traffic: the RU DNS upstream is direct,
            // while every remote DoH request is forced through the proxy.
            put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().put("ru-dns"))
                put("outboundTag", "direct")
            })
            put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().put("remote-doh"))
                routeViaProxy(this)
            })

            // Meta traffic must be handled before the Russian domain/IP bypass.
            // Meta CDN ranges can overlap geoip:ru and must never be sent direct.
            put(JSONObject().apply {
                put("type", "field")
                put("domain", JSONArray().apply {
                    put("geosite:instagram")
                    put("geosite:facebook")
                    put("domain:instagram.com")
                    put("domain:cdninstagram.com")
                    put("domain:fbcdn.net")
                })
                routeViaProxy(this)
            })

            // Russian country domains, GeoSite entries and financial API hosts are
            // direct. This also covers .ru, .рф, .su and regional Russian TLDs.
            // Keep these exceptions ahead of ad blocking and QUIC filtering.
            if (bypassRussianTraffic) {
                put(JSONObject().apply {
                    put("type", "field")
                    put("domain", JSONArray().apply {
                        russianDirectDomainMatchers.forEach { put(it) }
                    })
                    put("outboundTag", "direct")
                })
                put(JSONObject().apply {
                    put("type", "field")
                    put("ip", JSONArray().put("geoip:ru"))
                    put("outboundTag", "direct")
                })
            }

            // Apply ad and optional QUIC blocking only after explicit routing exceptions.
            if (adBlockingEnabled) {
                put(JSONObject().apply {
                    put("type", "field")
                    put("domain", JSONArray().put("geosite:category-ads-all"))
                    put("outboundTag", "block")
                })
            }

            if (blockQuic) {
                put(JSONObject().apply {
                    put("type", "field")
                    put("network", "udp")
                    put("port", "443")
                    put("outboundTag", "block")
                })
            }

            // Rule 3: Route private LAN IPs direct
            put(JSONObject().apply {
                put("type", "field")
                put("ip", JSONArray().apply {
                    put("10.0.0.0/8")
                    put("172.16.0.0/12")
                    put("192.168.0.0/16")
                    put("127.0.0.0/8")
                    put("fc00::/7")
                    put("fe80::/10")
                })
                put("outboundTag", "direct")
            })

            // Rule 4: All remaining internet traffic unconditionally routes to proxy
            put(JSONObject().apply {
                put("type", "field")
                put("network", "tcp,udp")
                routeViaProxy(this)
            })
        }

        root.put("routing", JSONObject().apply {
            // Resolve otherwise-unmatched domains when the GeoIP rule is reached;
            // this applies the Russian IP bypass before the final proxy catch-all.
            put("domainStrategy", "IPOnDemand")
            put("rules", rulesArray)
            if (balancingActive) {
                put("balancers", JSONArray().put(JSONObject().apply {
                    put("tag", "proxy-balancer")
                    put("selector", JSONArray().put("proxy-node-"))
                    put("fallbackTag", "proxy-node-0")
                    put("strategy", JSONObject().put("type", "leastPing"))
                }))
            }
        })

        return root
    }

    private fun buildXhttpSettings(config: VpnSessionConfig, mobileMode: Boolean): JSONObject {
        val result = JSONObject()
        val rawExtra = config.transportExtra.trim()
        if (rawExtra.isNotEmpty()) {
            val parsed = runCatching { JSONObject(rawExtra) }.getOrNull()
            if (parsed != null) {
                val isFullXhttpSettings = parsed.has("extra") ||
                    parsed.has("xmux") ||
                    parsed.has("path") ||
                    parsed.has("host") ||
                    parsed.has("mode")
                if (isFullXhttpSettings) {
                    val keys = parsed.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        if (key != "xhttpSettings" && key != "xhttp_settings") {
                            result.put(key, parsed.get(key))
                        }
                    }
                } else if (parsed.length() > 0) {
                    result.put("extra", parsed)
                }
            }
        }
        if (config.transportPath.isNotBlank()) result.put("path", config.transportPath)
        if (config.transportHost.isNotBlank()) result.put("host", config.transportHost)
        if (config.transportMode.isNotBlank()) result.put("mode", config.transportMode)
        if (mobileMode) {
            // XmuxConfig is a first-class field of the XHTTP transport schema;
            // it must be a sibling of path/host/mode, not nested in "extra".
            // Idle H2/H3 keep-alive frames periodically wake the mobile radio.
            // Disable idle-only keep-alives in the battery-oriented mobile profile;
            // active traffic is unaffected, while an expired idle session is reopened on demand.
            val xmux = result.optJSONObject("xmux") ?: JSONObject()
            xmux.put("hKeepAlivePeriod", -1)
            result.put("xmux", xmux)
        }
        return result
    }

    /**
     * Converts to formatted JSON string.
     */
    fun generateString(
        config: VpnSessionConfig,
        bypassRussianTraffic: Boolean = true,
        indentSpaces: Int = 2,
        dnsMode: String = "cloudflare",
        adBlockingEnabled: Boolean = true,
        blockQuic: Boolean = false,
        mobileMode: Boolean = false,
        candidateConfigs: List<VpnSessionConfig> = listOf(config),
        useLeastPingBalancer: Boolean = false
    ): String {
        return generateJson(
            config = config,
            bypassRussianTraffic = bypassRussianTraffic,
            dnsMode = dnsMode,
            adBlockingEnabled = adBlockingEnabled,
            blockQuic = blockQuic,
            mobileMode = mobileMode,
            candidateConfigs = candidateConfigs,
            useLeastPingBalancer = useLeastPingBalancer
        ).toString(indentSpaces)
    }
}
