package com.example.bymevpn

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.bymevpn.data.api.VpnSessionConfig
import com.example.bymevpn.vpn.xray.XrayConfigGenerator
import com.example.bymevpn.vpn.xray.XrayVpnEngine
import libv2ray.CoreCallbackHandler
import libv2ray.Libv2ray
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest

/** Real Android/JNI initialization smoke test; does not prove remote VPN connectivity. */
@RunWith(AndroidJUnit4::class)
class XrayNativeCoreSmokeTest {
    @Test
    fun nativeXrayRuntimeAndAssetsInitializeOnEmulator() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        XrayVpnEngine.getInstance(context).initCoreEnv()
        assertNotNull(Libv2ray.checkVersionX())
    }
    
    @Test
    fun bundledNativeCoreStartsAllVirtualProfileConfigurations() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        XrayVpnEngine.getInstance(context).initCoreEnv()

        val version = Libv2ray.checkVersionX()
        assertTrue("Unexpected native runtime version: $version", version.contains("Xray-core"))
        android.util.Log.i("XrayNativeCoreSmokeTest", "Native runtime: $version")

        val embeddedAssetsDir = context.getDir("assets", android.content.Context.MODE_PRIVATE)
        listOf("geoip.dat", "geosite.dat").forEach { assetName ->
            val assetFile = File(embeddedAssetsDir, assetName)
            assertTrue(
                "Missing embedded Xray asset $assetName after AAR extraction",
                assetFile.isFile && assetFile.length() > 0L
            )
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(assetFile.readBytes())
                .joinToString("") { byte -> "%02x".format(byte) }
            android.util.Log.i(
                "XrayNativeCoreSmokeTest",
                "Embedded $assetName: bytes=${assetFile.length()}, sha256=$digest"
            )
        }

        val session = VpnSessionConfig(
            protocol = "vless",
            server = "127.0.0.1",
            port = 443,
            uuid = "11111111-2222-4333-8444-555555555555",
            flow = "",
            security = "reality",
            serverName = "edge.example.org",
            publicKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
            network = "xhttp",
            transportPath = "/",
            transportMode = "auto"
        )

        val fastestTcp = session.copy(network = "tcp", flow = "xtls-rprx-vision")
        val fastestTcpSecondary = fastestTcp.copy(server = "127.0.0.2", serverName = "edge2.example.org")
        val mobileXhttp = session.copy(network = "xhttp", flow = "", transportMode = "auto")
        val mobileXhttpSecondary = mobileXhttp.copy(server = "127.0.0.3", serverName = "edge3.example.org")
        val scenarios = listOf(
            Triple("fastest-pool", listOf(fastestTcp, fastestTcpSecondary), false),
            Triple("mobile-xhttp-pool", listOf(mobileXhttp, mobileXhttpSecondary), true),
            Triple("single-country", listOf(fastestTcp), false)
        )

        scenarios.forEach { (name, candidates, mobileMode) ->
            val generated = XrayConfigGenerator.generateJson(
                config = candidates.first(),
                bypassRussianTraffic = true,
                dnsMode = "cloudflare",
                adBlockingEnabled = true,
                blockQuic = mobileMode,
                mobileMode = mobileMode,
                candidateConfigs = candidates,
                useLeastPingBalancer = candidates.size > 1
            )
            // Keep the real loopback SOCKS/HTTP listeners, but remove the Android TUN
            // inbound so the smoke test does not claim to validate a system VPN route.
            val originalInbounds = generated.getJSONArray("inbounds")
            val localInbounds = JSONArray()
            for (index in 0 until originalInbounds.length()) {
                val inbound = originalInbounds.getJSONObject(index)
                if (inbound.optString("tag") != "tun") localInbounds.put(inbound)
            }
            generated.put("inbounds", localInbounds)
            JSONObject(generated.toString())

            val callback = object : CoreCallbackHandler {
                override fun startup(): Long = 0L
                override fun shutdown(): Long = 0L
                override fun onEmitStatus(status: Long, msg: String?): Long = 0L
            }
            val controller = Libv2ray.newCoreController(callback)
            try {
                controller.startLoop(generated.toString(), 0)
                assertTrue("Xray core did not start for $name", controller.isRunning)

                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", XrayConfigGenerator.SOCKS_LOCAL_PORT), 1_000)
                    socket.soTimeout = 2_500
                    socket.getOutputStream().write(byteArrayOf(5, 1, 0))
                    socket.getOutputStream().flush()
                    assertEquals("SOCKS5 version for $name", 5, socket.getInputStream().read())
                    assertEquals("SOCKS5 no-auth method for $name", 0, socket.getInputStream().read())
                }
            } finally {
                if (controller.isRunning) controller.stopLoop()
                Thread.sleep(100)
            }
        }
    }

}
