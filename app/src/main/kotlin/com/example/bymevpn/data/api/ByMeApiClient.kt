package com.example.bymevpn.data.api

import android.content.Context
import android.util.Log
import com.example.bymevpn.data.storage.SecureTokenStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.UUID

/**
 * Production-ready HTTP client communicating directly with the ByMeVPN backend.
 * Implements:
 * - Automatic Authorization: Bearer <access_token>
 * - Automatic 401 handling with Refresh Token rotation and retry
 * - Error decoding according to backend contract: {"error": {"code": "...", "message": "..."}}
 */
class ByMeApiClient(private val context: Context) {

    companion object {
        // One app-process scope rather than an uncancelled SupervisorJob per API instance.
        // Account-specific writes still require SecureTokenStorage.withCurrentAccount.
        private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private const val TAG = "ByMeApiClient"
        private const val TIMEOUT_MS = 15000
        private const val PLAN_CATALOG_PREFS = "bymevpn_plan_catalog"
        private const val PLAN_CATALOG_DISPLAY_MAX_AGE_MS = 14L * 24 * 60 * 60 * 1000
        private const val PLAN_CATALOG_REFRESH_INTERVAL_MS = 24L * 60 * 60 * 1000

        private fun planCatalogKey(devices: Int) = "plans_$devices"
        private fun planCatalogTimestampKey(devices: Int) = "plans_${devices}_saved_at"
        // Shared across instances to serialize refresh-token rotation.
        private val refreshMutex = Mutex()
    }

    private val storage = SecureTokenStorage.getInstance(context)

    // -------------------------------------------------------------
    // AUTHENTICATION ENDPOINTS
    // -------------------------------------------------------------

    private suspend fun processAuthPayload(json: JSONObject, auth: AuthResponse) {
        // New logins must not reuse another account's servers or pending payments.
        storage.clearTokens()
        storage.saveTokens(auth.access, auth.refresh)
        storage.saveCachedUser(auth.user)
        // Keep Compose observers in sync with the newly authenticated account.
        // Persisting only to SharedPreferences leaves an already-created
        // SubscriptionManager StateFlow showing the previous/empty snapshot.
        com.example.bymevpn.data.subscription.SubscriptionManager
            .getInstance(context)
            .setAuthenticatedSnapshot(auth.subscription)

        // Save immediately; AccountRepository refreshes nodes in the background.
        val subUrl = auth.subscription?.subscriptionUrl
            ?: json.optString("subscription_url").ifBlank {
                json.optJSONObject("subscription")?.optString("subscription_url") ?: ""
            }
        if (subUrl.isNotBlank()) {
            storage.saveSubscriptionUrl(subUrl, backendIssued = true)
        }

        // Extract and persist real server configurations if present
        val serversArray = json.optJSONArray("servers")
        if (serversArray != null && serversArray.length() > 0) {
            val serverList = mutableListOf<ServerNode>()
            for (i in 0 until serversArray.length()) {
                val sObj = serversArray.getJSONObject(i)
                val node = ApiJsonParsers.parseServers(JSONArray().apply { put(sObj) }).firstOrNull()
                val cfgObj = sObj.optJSONObject("config")
                if (node != null && cfgObj != null) {
                    val cfg = ApiJsonParsers.parseVpnSessionConfig(cfgObj)
                    storage.saveServerConfig(node.nodeCode, cfg)
                    serverList.add(node)
                }
            }
            if (serverList.isNotEmpty()) {
                com.example.bymevpn.vpn.VpnManager.getInstance(context).setServers(serverList)
            }
        }
    }

    suspend fun register(email: String, password: String, name: String): EmailRegistrationResult {
        val body = JSONObject().apply {
            put("email", email.trim())
            put("password", password)
            put("name", name.trim())
            put("install_id", storage.getInstallId(context))
            put("supports_email_code", true)
        }
        val json = request("POST", "/auth/register", body, requiresAuth = false)
        if (json.optBoolean("verification_required")) {
            return EmailRegistrationResult(
                verificationRequired = true,
                email = json.optString("email").ifBlank { email.trim() }
            )
        }
        val auth = ApiJsonParsers.parseAuthResponse(json)
        processAuthPayload(json, auth)
        return EmailRegistrationResult(
            verificationRequired = false,
            email = auth.user.email,
            auth = auth
        )
    }

    suspend fun verifyEmailRegistrationCode(email: String, code: String): AuthResponse {
        val body = JSONObject().apply {
            put("email", email.trim())
            put("code", code)
            put("install_id", storage.getInstallId(context))
        }
        val json = request("POST", "/auth/email/verify-code", body, requiresAuth = false)
        val auth = ApiJsonParsers.parseAuthResponse(json)
        processAuthPayload(json, auth)
        return auth
    }

    suspend fun resendEmailVerificationCode(email: String) {
        val json = request(
            "POST",
            "/auth/email/resend-code",
            JSONObject().put("email", email.trim()),
            requiresAuth = false
        )
        if (json.optString("status") != "accepted") {
            throw ApiError("INVALID_RESPONSE", "Email verification code was not accepted")
        }
    }

    suspend fun login(email: String, password: String): AuthResponse {
        val body = JSONObject().apply {
            put("email", email.trim())
            put("password", password)
            put("install_id", storage.getInstallId(context))
        }
        val json = request("POST", "/auth/login", body, requiresAuth = false)
        val auth = ApiJsonParsers.parseAuthResponse(json)
        processAuthPayload(json, auth)
        return auth
    }

    suspend fun requestPasswordReset(email: String) {
        val response = request(
            "POST", "/auth/password-reset/request",
            JSONObject().put("email", email.trim()), requiresAuth = false
        )
        if (response.optString("status") != "accepted") {
            throw ApiError("INVALID_RESPONSE", "Password reset request was not confirmed")
        }
    }

    suspend fun createGoogleAuthNonce(): String {
        val json = request(
            "POST",
            GoogleAuthRequest.CHALLENGE_PATH,
            GoogleAuthRequest.challengeBody(),
            requiresAuth = false
        )
        return json.optString("nonce").takeIf { it.isNotBlank() }
            ?: throw ApiError("INVALID_AUTH_RESPONSE", "Google sign-in challenge is missing")
    }

    suspend fun loginGoogle(idToken: String, nonce: String): AuthResponse {
        if (idToken.isBlank() || nonce.isBlank()) {
            throw ApiError("INVALID_AUTH_REQUEST", "Google sign-in credentials are incomplete")
        }
        val body = GoogleAuthRequest.tokenBody(idToken, nonce).apply {
            put("install_id", storage.getInstallId(context))
        }
        val json = request("POST", "/auth/google", body, requiresAuth = false)
        val auth = ApiJsonParsers.parseAuthResponse(json)
        processAuthPayload(json, auth)
        return auth
    }

    suspend fun createTelegramSession(): TelegramSessionResponse {
        val json = request("POST", "/auth/telegram/create-session", JSONObject(), requiresAuth = false)
        return TelegramSessionResponse(
            sessionToken = json.optString("session_token"),
            botUrl = json.optString("bot_url")
        )
    }

    suspend fun cancelTelegramSession(token: String) {
        request(
            "POST",
            TelegramAuthRequest.CANCEL_SESSION_PATH,
            TelegramAuthRequest.sessionBody(token),
            requiresAuth = false
        )
    }

    suspend fun checkTelegramSession(token: String): TelegramCheckResult {
        // Keep the one-time state out of URLs and intermediary access logs.
        val json = request(
            "POST",
            TelegramAuthRequest.CHECK_SESSION_PATH,
            TelegramAuthRequest.sessionBody(token),
            requiresAuth = false
        )
        val status = TelegramAuthStatus.parse(json.optString("status").takeIf { it.isNotBlank() })
        if (status == TelegramAuthStatus.AUTHENTICATED) {
            val accessToken = json.optString("access_token").ifBlank { json.optString("access") }
            val refreshToken = json.optString("refresh_token").ifBlank { json.optString("refresh") }
            if (accessToken.isBlank()) {
                throw ApiError("INVALID_AUTH_RESPONSE", "Telegram authentication did not return an access token")
            }
            val user = ApiJsonParsers.parseUserProfile(json.optJSONObject("user") ?: JSONObject())
            val sub = json.optJSONObject("subscription")?.let { ApiJsonParsers.parseSubscriptionStatus(it) }
            val auth = AuthResponse(
                access = accessToken,
                // Legacy backend contract: /auth/refresh accepts ref_<signed access JWT>.
                // Prefer a server-provided refresh token when present.
                refresh = refreshToken.ifBlank { "ref_$accessToken" },
                user = user,
                subscription = sub
            )
            processAuthPayload(json, auth)
            return TelegramCheckResult(status = status.wireValue, auth = auth)
        }
        return TelegramCheckResult(status = status.wireValue, auth = null)
    }

    /** Revokes a previous session without changing the current local account. */
    suspend fun revokeSession(accessToken: String) {
        if (accessToken.isBlank()) return
        request("POST", "/auth/logout", JSONObject(), requiresAuth = false, authTokenOverride = accessToken)
    }

    suspend fun logout() {
        try {
            request("POST", "/auth/logout", JSONObject(), requiresAuth = true)
        } catch (e: Exception) {
                Log.w(TAG, "Logout request failed: ${e.javaClass.simpleName}")
        } finally {
            storage.clearTokens()
        }
    }

    suspend fun getMe(): UserProfile {
        val requestedSessionId = storage.getAccountSessionId()
        val json = request("GET", "/me", null, requiresAuth = true)
        val user = ApiJsonParsers.parseUserProfile(json)
        if (user.id.isBlank()) {
            throw ApiError("INVALID_PROFILE", "The account profile did not include a user ID")
        }
        val saved = storage.withCurrentAccountSession(requestedSessionId) {
            storage.saveCachedUser(user)
            true
        }
        if (saved != true) throw ApiError("ACCOUNT_CHANGED", "Account changed while loading profile")
        return user
    }

    suspend fun deleteMe() {
        request("DELETE", "/me", null, requiresAuth = true, confirmAccountDeletion = true)
        storage.clearTokens()
    }

    // -------------------------------------------------------------
    // SUBSCRIPTION & TRIAL ENDPOINTS
    // -------------------------------------------------------------

    suspend fun getSubscriptionStatus(): SubscriptionStatus {
        val requestedSessionId = storage.getAccountSessionId()
        val json = request("GET", "/subscription/status", null, requiresAuth = true)
        val sub = ApiJsonParsers.parseSubscriptionStatus(json)
        val saved = storage.withCurrentAccountSession(requestedSessionId) {
            storage.saveCachedSubscription(sub)
            true
        }
        if (saved != true) throw ApiError("ACCOUNT_CHANGED", "Account changed while loading subscription")
        return sub
    }

    suspend fun activateTrial(): SubscriptionStatus {
        val requestedSessionId = storage.getAccountSessionId()
        val body = JSONObject().apply {
            put("install_id", storage.getInstallId(context))
            put("device_model", storage.getDeviceModel())
        }
        val json = request("POST", "/subscription/trial", body, requiresAuth = true)
        val sub = ApiJsonParsers.parseSubscriptionStatus(json)
        val saved = storage.withCurrentAccountSession(requestedSessionId) {
            storage.saveCachedSubscription(sub)
            true
        }
        if (saved != true) throw ApiError("ACCOUNT_CHANGED", "Account changed while activating trial")
        return sub
    }

    suspend fun getPlans(devices: Int = 2): List<PlanItem> {
        require(devices in setOf(2, 5, 10)) { "Unsupported device limit" }
        val json = request("GET", "/mobile/v2/plans?devices=$devices", null, requiresAuth = true)
        val plans = ApiJsonParsers.parsePlans(json)
        if (plans.isNotEmpty() && plans.all { it.devices == devices && it.priceRub > 0 }) {
            context.applicationContext
                .getSharedPreferences(PLAN_CATALOG_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(planCatalogKey(devices), json.toString())
                .putLong(planCatalogTimestampKey(devices), System.currentTimeMillis())
                .apply()
        }
        return plans
    }

    suspend fun isPaidTrialCheckoutEnabled(): Boolean {
        val json = request("GET", "/mobile/v2/plans?devices=2", null, requiresAuth = true)
        return json.optBoolean("purchase_enabled", false) &&
            json.optJSONObject("trial")?.optBoolean("available", false) == true
    }

    /** Last server-confirmed catalog, shown immediately while a fresh quote is fetched. */
    fun getCachedPlans(devices: Int): List<PlanItem> {
        if (devices !in setOf(2, 5, 10)) return emptyList()
        val prefs = context.applicationContext.getSharedPreferences(PLAN_CATALOG_PREFS, Context.MODE_PRIVATE)
        val savedAt = prefs.getLong(planCatalogTimestampKey(devices), 0L)
        val now = System.currentTimeMillis()
        if (savedAt <= 0L || savedAt > now || now - savedAt > PLAN_CATALOG_DISPLAY_MAX_AGE_MS) {
            return emptyList()
        }
        val raw = prefs.getString(planCatalogKey(devices), null) ?: return emptyList()
        return runCatching { ApiJsonParsers.parsePlans(JSONObject(raw)) }
            .getOrDefault(emptyList())
            .filter { it.devices == devices && it.priceRub > 0 }
    }

    /** Warm all device tiers after login so the pricing screen opens with cached prices. */
    suspend fun warmPlanCatalog() {
        val prefs = context.applicationContext.getSharedPreferences(PLAN_CATALOG_PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val staleTiers = listOf(2, 5, 10).filter { devices ->
            val savedAt = prefs.getLong(planCatalogTimestampKey(devices), 0L)
            savedAt <= 0L || savedAt > now || now - savedAt >= PLAN_CATALOG_REFRESH_INTERVAL_MS
        }
        coroutineScope {
            staleTiers.map { devices -> async { runCatching { getPlans(devices) } } }.awaitAll()
        }
    }

    // -------------------------------------------------------------
    // SERVERS & VPN SESSION
    // -------------------------------------------------------------

    suspend fun getServers(awaitSubscriptionRefresh: Boolean = false): List<ServerNode> {
        val requestedSessionId = storage.getAccountSessionId()
        val json = request("GET", "/servers", null, requiresAuth = true)
        val payload = ApiJsonParsers.parseServerListResponse(json)
        val subUrl = payload.subscriptionUrl.orEmpty()
        val array = payload.servers
        val parsed = ApiJsonParsers.parseServers(array)
        val cachedNodesBeforeFetch = storage.getServerNodes()

        // Never log a subscription URL, access token, or device identifier.
        Log.d(
            TAG,
            "GET /servers: nodes=${parsed.size}, subscriptionUrl=${if (subUrl.isBlank()) "absent" else "present"}"
        )

        val saved = storage.withCurrentAccountSession(requestedSessionId) {
            com.example.bymevpn.data.subscription.SubscriptionManager.getInstance(context)
                .acceptServerAccessProof(json)
            if (subUrl.isNotBlank()) storage.saveSubscriptionUrl(subUrl, backendIssued = true)
            for (i in 0 until array.length()) {
                val serverObject = array.optJSONObject(i) ?: continue
                val code = ApiJsonParsers.serverNodeCode(serverObject) ?: continue
                val configObject = serverObject.optJSONObject("config")
                    ?: serverObject.optJSONObject("vpn_config")
                if (configObject != null) {
                    val config = ApiJsonParsers.parseVpnSessionConfig(configObject)
                    storage.saveServerConfig(code, config)
                } else if (awaitSubscriptionRefresh) {
                    storage.removeServerConfig(code)
                }
            }
            true
        }
        if (saved != true) throw ApiError("ACCOUNT_CHANGED", "Account changed while loading servers")

        if (subUrl.isNotBlank()) {
            val subManager = com.example.bymevpn.data.subscription.SubscriptionManager.getInstance(context)
            val registeringDevice = subManager.subscriptionStatus.value?.entitlementBootstrap == true
            val shouldAwaitRefresh = com.example.bymevpn.data.subscription.SubscriptionFetchPolicy.shouldAwaitRefresh(
                force = awaitSubscriptionRefresh,
                registeringDevice = registeringDevice,
                cachedNodeCount = cachedNodesBeforeFetch.size,
                lastRefreshAt = storage.getServerRefreshAttempt(),
                nowMillis = System.currentTimeMillis()
            )

            // An already-confirmed account can render the authenticated /servers summary
            // immediately while the full panel subscription feed is imported. Keep the
            // first-device entitlement bootstrap and explicit refresh paths fail-closed.
            if (com.example.bymevpn.data.subscription.SubscriptionFetchPolicy.canRenderEarlyApiSummary(
                    shouldAwaitRefresh = shouldAwaitRefresh,
                    registeringDevice = registeringDevice,
                    forcedRefresh = awaitSubscriptionRefresh,
                    apiNodeCount = parsed.size
                )
            ) {
                val earlyServers = com.example.bymevpn.vpn.ServerListMergePolicy.chooseServers(
                    apiNodes = parsed,
                    subscriptionNodes = emptyList(),
                    hasSubscriptionUrl = true
                )
                com.example.bymevpn.vpn.VpnManager.getInstance(context)
                    .onSubscriptionServersUpdated(earlyServers)
                Log.d(TAG, "Rendering authenticated server summary while refreshing the panel feed")
            }

            if (shouldAwaitRefresh) {
                try {
                    // For a new installation or stale/rotated feed, wait for the full
                    // multi-node list before returning a partial /servers summary.
                    val imported = subManager.applySubscriptionUrl(
                        subUrl,
                        includeDeviceHeaders = true,
                        expectedAccountSessionId = requestedSessionId
                    ).getOrThrow()

                    if (registeringDevice) {
                        subManager.refreshStatus(forceBackend = true).getOrThrow()
                    }

                    if (imported.servers.isEmpty() || imported.configs.isEmpty()) {
                        throw IllegalStateException("Subscription feed returned no usable server configurations")
                    }

                    val merged = com.example.bymevpn.vpn.ServerListMergePolicy.chooseServers(
                        apiNodes = parsed,
                        subscriptionNodes = imported.servers,
                        hasSubscriptionUrl = true
                    )
                    com.example.bymevpn.vpn.VpnManager.getInstance(context).onSubscriptionServersUpdated(merged)
                    return merged
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Synchronous subscription refresh failed: ${safeError(e)}")
                    if (!com.example.bymevpn.data.subscription.SubscriptionServerFallbackPolicy
                            .canUseApiNodesAfterFeedFailure(
                                registeringDevice = registeringDevice,
                                awaitSubscriptionRefresh = awaitSubscriptionRefresh,
                                apiNodeCount = parsed.size
                            )
                    ) {
                        if (registeringDevice || awaitSubscriptionRefresh) {
                            // A first-device HWID registration is a security boundary. Do not
                            // bypass it with a partial server summary from /servers.
                            val isRu = com.example.bymevpn.data.LocaleManager.isRussian(context)
                            throw ApiError(
                                "SUBSCRIPTION_REFRESH_FAILED",
                                if (isRu) {
                                    "Не удалось подтвердить устройство и загрузить подписку. Проверьте интернет и повторите попытку."
                                } else {
                                    "Could not verify this device and load its subscription. Check the connection and retry."
                                }
                            )
                        }
                        if (cachedNodesBeforeFetch.isEmpty()) {
                            val isRu = com.example.bymevpn.data.LocaleManager.isRussian(context)
                            throw ApiError(
                                "SUBSCRIPTION_REFRESH_FAILED",
                                if (isRu) {
                                    "Не удалось загрузить серверы подписки. Проверьте интернет и попробуйте ещё раз."
                                } else {
                                    "Could not load subscription servers. Check the connection and try again."
                                }
                            )
                        }
                    }

                    if (cachedNodesBeforeFetch.isEmpty() && parsed.isNotEmpty()) {
                        // If the multi-node panel feed is temporarily unreachable, keep
                        // valid nodes already returned by the authenticated /servers API.
                        // Session creation still goes through /vpn/session; no endpoint or
                        // entitlement is manufactured locally.
                        val fallbackNodes = com.example.bymevpn.vpn.ServerListMergePolicy.chooseServers(
                            apiNodes = parsed,
                            subscriptionNodes = emptyList(),
                            hasSubscriptionUrl = true
                        )
                        val persisted = storage.withCurrentAccountSession(requestedSessionId) {
                            storage.saveServerNodes(fallbackNodes)
                            true
                        }
                        if (persisted != true) {
                            throw ApiError("ACCOUNT_CHANGED", "Account changed while loading servers")
                        }
                        com.example.bymevpn.vpn.VpnManager.getInstance(context)
                            .onSubscriptionServersUpdated(fallbackNodes)
                        Log.w(TAG, "Using authenticated /servers nodes after panel-feed refresh failed")
                        return fallbackNodes
                    }

                    if (cachedNodesBeforeFetch.isEmpty()) {
                        val isRu = com.example.bymevpn.data.LocaleManager.isRussian(context)
                        throw ApiError(
                            "SUBSCRIPTION_REFRESH_FAILED",
                            if (isRu) {
                                "Не удалось загрузить серверы подписки. Проверьте интернет и попробуйте ещё раз."
                            } else {
                                "Could not load subscription servers. Check the connection and try again."
                            }
                        )
                    }
                }
            } else {
                backgroundScope.launch {
                    try {
                        val imported = subManager.applySubscriptionUrl(
                            subUrl,
                            includeDeviceHeaders = true,
                            expectedAccountSessionId = requestedSessionId
                        ).getOrNull()
                        if (imported != null && imported.servers.isNotEmpty() &&
                            storage.getAccountSessionId() == requestedSessionId
                        ) {
                            val merged = com.example.bymevpn.vpn.ServerListMergePolicy.chooseServers(
                                apiNodes = parsed,
                                subscriptionNodes = imported.servers,
                                hasSubscriptionUrl = true
                            )
                            com.example.bymevpn.vpn.VpnManager.getInstance(context)
                                .onSubscriptionServersUpdated(merged)
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Background subscription refresh failed: ${safeError(e)}")
                    }
                }
            }
        }

        return com.example.bymevpn.vpn.ServerListMergePolicy.chooseServers(
            apiNodes = parsed,
            subscriptionNodes = if (subUrl.isNotBlank()) storage.getServerNodes() else emptyList(),
            hasSubscriptionUrl = subUrl.isNotBlank()
        )
    }

    suspend fun createVpnSession(nodeCode: String): VpnSessionConfig {
        val body = JSONObject().apply {
            put("node_code", nodeCode)
            put("install_id", storage.getInstallId(context))
        }
        val json = request("POST", "/vpn/session", body, requiresAuth = true)
        val config = ApiJsonParsers.parseVpnSessionConfig(json)
        if (config.server.isBlank() || config.uuid.isBlank()) {
            throw ApiError("INVALID_CONFIG", "Server returned incomplete VPN session configuration: server or uuid missing")
        }
        if (config.security.equals("reality", ignoreCase = true) && config.publicKey.isBlank()) {
            throw ApiError("INVALID_CONFIG", "Server returned incomplete VPN session configuration: missing public key for Reality")
        }
        if (config.network.equals("grpc", ignoreCase = true) && config.transportPath.isBlank()) {
            throw ApiError("INVALID_CONFIG", "Server returned incomplete VPN session configuration: missing gRPC service name")
        }
        return config
    }

    suspend fun deleteVpnSession() {
        try {
            request("DELETE", "/vpn/session", null, requiresAuth = true)
        } catch (e: Exception) {
            Log.w(TAG, "deleteVpnSession failed: ${e.javaClass.simpleName}")
        }
    }

    // -------------------------------------------------------------
    // DEVICES
    // -------------------------------------------------------------

    suspend fun getDevices(): List<DeviceItem> {
        val json = request("GET", "/devices", null, requiresAuth = true)
        return ApiJsonParsers.parseDeviceResponse(json, storage.getInstallId(context))
    }

    suspend fun deleteDevice(deviceId: String) {
        request("DELETE", "/devices/$deviceId", null, requiresAuth = true)
    }

    suspend fun getAutoRenewal(): AutoRenewalStatus {
        val json = request("GET", "/mobile/v2/renewal", null, requiresAuth = true)
        if (json.opt("auto_renew") !is Boolean) {
            throw ApiError("INVALID_RESPONSE", "Auto-renewal status was not confirmed")
        }
        return AutoRenewalStatus(
            enabled = json.getBoolean("auto_renew"),
            canEnable = json.optBoolean("can_enable", false)
        )
    }

    suspend fun enableAutoRenewal() {
        val json = request("POST", "/mobile/v2/renewal/enable", JSONObject().put("confirm", true), requiresAuth = true)
        if (json.opt("enabled") != true || json.opt("auto_renew") != true) {
            throw ApiError("INVALID_RESPONSE", "Auto-renewal activation was not confirmed")
        }
    }

    suspend fun cancelAutoRenewal() {
        val json = request("POST", "/mobile/v2/renewal/cancel", JSONObject().put("confirm", true), requiresAuth = true)
        if (json.opt("cancelled") != true || json.opt("auto_renew") != false || json.opt("paid_access_preserved") != true) {
            throw ApiError("INVALID_RESPONSE", "Auto-renewal cancellation was not confirmed")
        }
    }

    // -------------------------------------------------------------
    // IN-APP PAYMENTS (direct YooKassa checkout)
    // -------------------------------------------------------------

    suspend fun createPayment(
        planCode: String,
        provider: String = "yookassa",
        requestId: String = UUID.randomUUID().toString()
    ): PaymentCreateResponse {
        val body = JSONObject().apply {
            put("plan_code", planCode)
            put("request_id", requestId)
            put("provider", provider)
        }
        val json = request("POST", "/mobile/v2/payment/create", body, requiresAuth = true)
        return PaymentCreateResponse(
            paymentUrl = json.optString("payment_url"),
            provider = json.optString("provider", provider),
            invoiceId = json.optString("invoice_id").ifEmpty { null }
        )
    }

    suspend fun getWhitelistPackages(): WhitelistCatalog {
        val json = request("GET", "/mobile/v2/whitelist/packages", null, requiresAuth = true)
        val packagesJson = json.optJSONArray("packages")
        val packages = buildList {
            if (packagesJson != null) {
                for (index in 0 until packagesJson.length()) {
                    val item = packagesJson.optJSONObject(index) ?: continue
                    val gb = item.optInt("package_gb")
                    val price = item.optInt("price_rub")
                    if (gb in setOf(10, 20, 50, 100) && price > 0) {
                        add(WhitelistPackageItem(gb, price))
                    }
                }
            }
        }
        return WhitelistCatalog(
            purchaseEnabled = json.optBoolean("purchase_enabled", false),
            packages = packages
        )
    }

    suspend fun createWhitelistPayment(
        packageGb: Int,
        provider: String = "yookassa",
        requestId: String = UUID.randomUUID().toString()
    ): WhitelistPaymentCreateResponse {
        require(packageGb in setOf(10, 20, 50, 100))
        val body = JSONObject().apply {
            put("package_gb", packageGb)
            put("request_id", requestId)
            put("provider", provider)
        }
        val json = request("POST", "/mobile/v2/whitelist/payment/create", body, requiresAuth = true)
        val paymentUrl = json.optString("payment_url")
        if (!paymentUrl.startsWith("https://")) {
            throw ApiError("INVALID_PAYMENT_RESPONSE", "Payment provider returned an invalid URL")
        }
        return WhitelistPaymentCreateResponse(
            orderId = json.optString("order_id"),
            invoiceId = json.optString("invoice_id"),
            paymentUrl = paymentUrl,
            provider = json.optString("provider", provider),
            packageGb = json.optInt("package_gb", packageGb),
            priceRub = json.optInt("price_rub"),
            status = json.optString("status", "pending")
        )
    }

    suspend fun checkWhitelistPayment(orderId: String): WhitelistPaymentCheckResult {
        require(orderId.matches(Regex("[A-Za-z0-9_-]{16,64}")))
        val encoded = java.net.URLEncoder.encode(orderId, "UTF-8")
        val json = request(
            "GET",
            "/mobile/v2/whitelist/payment/check?order_id=$encoded",
            null,
            requiresAuth = true
        )
        return WhitelistPaymentCheckResult(
            status = json.optString("status", "pending"),
            packageGb = json.optInt("package_gb"),
            priceRub = json.optInt("price_rub"),
            subscriptionUrl = json.optString("subscription_url").ifEmpty { null }
        )
    }

    suspend fun createPaidTrialPayment(
        provider: String = "yookassa",
        autoRenewConsent: Boolean = false,
        requestId: String = UUID.randomUUID().toString()
    ): TrialPaymentCreateResponse {
        val body = JSONObject().apply {
            put("request_id", requestId)
            put("provider", provider)
            put("auto_renew_consent", autoRenewConsent)
        }
        val json = request("POST", "/mobile/v2/trial/payment/create", body, requiresAuth = true)
        val paymentUrl = json.optString("payment_url")
        if (!paymentUrl.startsWith("https://")) {
            throw ApiError("INVALID_PAYMENT_RESPONSE", "Payment provider returned an invalid URL")
        }
        return TrialPaymentCreateResponse(
            paymentUrl = paymentUrl,
            invoiceId = json.optString("invoice_id").ifEmpty { null },
            provider = json.optString("provider", provider),
            claimId = json.optString("claim_id"),
            status = json.optString("status", "pending"),
            autoRenew = json.optBoolean("auto_renew", false)
        )
    }

    suspend fun checkPayment(invoiceId: String, provider: String): PaymentCheckResult {
        val encodedInvoiceId = java.net.URLEncoder.encode(invoiceId, "UTF-8")
        val encodedProvider = java.net.URLEncoder.encode(provider, "UTF-8")
        val json = request("GET", "/mobile/v2/payment/check?invoice_id=$encodedInvoiceId&provider=$encodedProvider", null, requiresAuth = true)
        val status = json.optString("status", "none")
        val isActive = json.optBoolean("is_active", false)
        val subObj = json.optJSONObject("subscription")
        val sub = subObj?.let { ApiJsonParsers.parseSubscriptionStatus(it) }
        return PaymentCheckResult(
            status = status,
            isActive = isActive,
            subscription = sub
        )
    }

    // -------------------------------------------------------------
    // INTERNAL HTTP ENGINE WITH 401 TOKEN REFRESH
    // -------------------------------------------------------------

    private suspend fun request(
        method: String,
        endpoint: String,
        body: JSONObject?,
        requiresAuth: Boolean,
        isRetry: Boolean = false,
        authTokenOverride: String? = null,
        confirmAccountDeletion: Boolean = false,
        expectedSessionId: String? = null
    ): JSONObject = withContext(Dispatchers.IO) {
        val fullUrl = "${ApiConfig.BASE_URL}$endpoint"
        if (!URL(fullUrl).protocol.equals("https", ignoreCase = true)) {
            throw ApiError("INSECURE_BACKEND", "Backend HTTPS is required before account requests can be sent")
        }

        val authSnapshot = if (requiresAuth) storage.readAuthSession() else null
        val tokenAtRequest = authSnapshot?.first
        val sessionAtRequest = authSnapshot?.second
        if (expectedSessionId != null &&
            !AccountRequestRetryPolicy.sameSession(expectedSessionId, sessionAtRequest)
        ) {
            throw ApiError("ACCOUNT_CHANGED", "Account changed before retrying a protected request.")
        }
        val connection = try {
            (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                doInput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                if (confirmAccountDeletion) {
                    setRequestProperty("X-Confirm-Account-Deletion", "DELETE")
                }
                if (ApiConfig.SERVER_ES256_PUBLIC_KEY.isNotBlank()) {
                    setRequestProperty("X-Entitlement-Version", "es256-v1")
                }
                val signedEntitlementsEnabled = ApiConfig.SERVER_ES256_PUBLIC_KEY.isNotBlank()
                val includeHwid = ApiDeviceHeaderPolicy.includeHwid(
                    method = method,
                    endpoint = endpoint,
                    signedEntitlementsEnabled = signedEntitlementsEnabled
                )
                val includeDeviceMetadata = ApiDeviceHeaderPolicy.includeDeviceMetadata(
                    method = method,
                    endpoint = endpoint,
                    signedEntitlementsEnabled = signedEntitlementsEnabled
                )
                if (includeHwid) {
                    val installId = storage.getInstallId(context)
                    if (installId.isNotBlank()) {
                        setRequestProperty("X-HWID", installId)
                    }
                }
                if (includeDeviceMetadata) {
                    setRequestProperty("X-Device-OS", "Android")
                    setRequestProperty(
                        "X-Ver-OS",
                        android.os.Build.VERSION.RELEASE?.ifBlank { "unknown" } ?: "unknown"
                    )
                    setRequestProperty(
                        "X-Device-Model",
                        storage.getDeviceModel().ifBlank { "Android device" }
                    )
                }

                if (requiresAuth || authTokenOverride != null) {
                    val token = authTokenOverride ?: tokenAtRequest
                    if (!token.isNullOrBlank()) {
                        setRequestProperty("Authorization", "Bearer $token")
                    }
                }
            }
        } catch (e: Exception) {
            throw ApiError("NETWORK_ERROR", e.localizedMessage ?: "Failed to open connection")
        }

        try {
        if (body != null && (method == "POST" || method == "PUT" || method == "PATCH")) {
            connection.doOutput = true
            try {
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(body.toString())
                    writer.flush()
                }
            } catch (e: Exception) {
                throw ApiError("NETWORK_ERROR", e.localizedMessage ?: "Failed to send request")
            }
        }

        val responseCode = try {
            connection.responseCode
        } catch (e: Exception) {
            throw ApiError("NETWORK_ERROR", e.localizedMessage ?: "Network error connecting to backend")
        }

        // Handle 401 Unauthorized -> try refresh token once
        if (responseCode == HttpURLConnection.HTTP_UNAUTHORIZED && requiresAuth && !isRetry) {
            // Rotating an access token is normal; switching accounts is not. In
            // particular, never replay DELETE /me or a payment against a new user.
            if (!AccountRequestRetryPolicy.sameSession(sessionAtRequest, storage.getAccountSessionId())) {
                throw ApiError("ACCOUNT_CHANGED", "Account changed while the request was in flight.")
            }
            val newerTokenAvailable = tokenAtRequest != storage.getAccessToken() && !storage.getAccessToken().isNullOrBlank()
            val refreshSuccess = newerTokenAvailable || refreshAccessToken(sessionAtRequest!!)
            if (!AccountRequestRetryPolicy.sameSession(sessionAtRequest, storage.getAccountSessionId())) {
                throw ApiError("ACCOUNT_CHANGED", "Account changed while refreshing credentials.")
            }
            if (refreshSuccess) {
                return@withContext request(method, endpoint, body, requiresAuth, isRetry = true,
                    confirmAccountDeletion = confirmAccountDeletion, expectedSessionId = sessionAtRequest)
            } else {
                if (storage.getAccessToken() == tokenAtRequest) storage.clearExpiredAccountSession()
                throw ApiError("UNAUTHORIZED", "Session expired. Please log in again.")
            }
        }

        val responseString = try {
            val inputStream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
            inputStream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
        } catch (e: Exception) {
            if (responseCode in 200..299) throw ApiError("NETWORK_ERROR", "Failed to read backend response")
            else ""
        }

        if (responseCode !in 200..299) {
            val apiError = if (responseString.isBlank()) {
                ApiError("HTTP_$responseCode", "Backend returned HTTP $responseCode")
            } else {
                ApiError.fromJson(responseString)
            }
            val correlationId = connection.getHeaderField("X-Correlation-ID")
                ?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{4,64}")) }
                ?: apiError.correlationId
            throw apiError.copy(httpStatusCode = responseCode, correlationId = correlationId)
        }

        if (responseString.isBlank()) {
            JSONObject()
        } else {
            val trimmed = responseString.trim()
            if (trimmed.startsWith("[")) {
                JSONObject().apply {
                    put("raw_array", JSONArray(trimmed))
                    put("raw", trimmed)
                }
            } else {
                try {
                    JSONObject(trimmed)
                } catch (e: Exception) {
                    JSONObject().apply { put("raw", trimmed) }
                }
            }
        }
        } finally {
            connection.disconnect()
        }
    }

    /** Keeps diagnostics useful without ever logging a subscription URL or a token. */
    private fun safeError(e: Exception): String {
        val message = e.message.orEmpty()
        return if (message.isBlank() || message.contains("://")) e.javaClass.simpleName
        else "${e.javaClass.simpleName}: ${message.take(160)}"
    }

    private suspend fun refreshAccessToken(expectedSessionId: String): Boolean = refreshMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!AccountRequestRetryPolicy.sameSession(expectedSessionId, storage.getAccountSessionId())) {
                return@withContext false
            }
            val refreshToken = storage.getRefreshToken() ?: return@withContext false
            val fullUrl = "${ApiConfig.BASE_URL}/auth/refresh"
            if (!URL(fullUrl).protocol.equals("https", ignoreCase = true)) return@withContext false
            try {
                val connection = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8000
                    readTimeout = 8000
                    doInput = true
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                }

                try {
                val body = JSONObject().apply { put("refresh", refreshToken) }
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use {
                    it.write(body.toString())
                    it.flush()
                }

                if (connection.responseCode in 200..299) {
                    val resp = connection.inputStream.bufferedReader().use(BufferedReader::readText)
                    val json = JSONObject(resp)
                    val newAccess = json.optString("access", json.optString("access_token", ""))
                    val newRefresh = json.optString("refresh", json.optString("refresh_token", refreshToken))
                    if (newAccess.isNotBlank()) {
                        synchronized(storage) {
                            if (!AccountRequestRetryPolicy.sameSession(expectedSessionId, storage.getAccountSessionId()) ||
                                storage.getRefreshToken() != refreshToken) false
                            else {
                                storage.saveTokens(newAccess, newRefresh)
                                true
                            }
                        }
                    } else {
                        false
                    }
                } else {
                    false
                }
                } finally {
                    connection.disconnect()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Refresh token error: ${e.javaClass.simpleName}")
                false
            }
        }
    }
}
