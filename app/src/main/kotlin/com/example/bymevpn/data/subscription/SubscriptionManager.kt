package com.example.bymevpn.data.subscription

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.bymevpn.data.api.ApiConfig
import com.example.bymevpn.data.api.ApiError
import com.example.bymevpn.data.api.ByMeApiClient
import com.example.bymevpn.data.api.SubscriptionStatus
import com.example.bymevpn.data.api.ServerNode
import com.example.bymevpn.data.storage.SecureTokenStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

data class SubscriptionRefreshError(
    val code: String,
    val httpStatusCode: Int? = null,
    val correlationId: String? = null
) {
    fun userMessage(isRu: Boolean): String = when {
        code == "NETWORK_ERROR" -> if (isRu) {
            "Нет соединения с сервером ByMeVPN. Проверьте интернет и повторите запрос."
        } else {
            "Could not reach the ByMeVPN server. Check your connection and try again."
        }
        code == "UNAUTHORIZED" || httpStatusCode == 401 -> if (isRu) {
            "Сеанс аккаунта истёк. Войдите в аккаунт заново."
        } else {
            "Your account session expired. Sign in again."
        }
        code == "ACCOUNT_CHANGED" -> if (isRu) {
            "Аккаунт обновился во время проверки. Повторите запрос."
        } else {
            "The account changed during verification. Please retry."
        }
        httpStatusCode == 503 || code == "ENTITLEMENT_SIGNING_UNAVAILABLE" -> if (isRu) {
            "Сервер временно не может подтвердить доступ. Повторите запрос немного позже."
        } else {
            "The server cannot confirm access right now. Please try again shortly."
        }
        httpStatusCode != null && httpStatusCode in 500..599 -> if (isRu) {
            "На сервере ByMeVPN временная ошибка (HTTP $httpStatusCode). Повторите запрос позже."
        } else {
            "The ByMeVPN server returned a temporary error (HTTP $httpStatusCode). Please retry later."
        }
        httpStatusCode != null -> if (isRu) {
            "Сервер не завершил проверку подписки (HTTP $httpStatusCode)."
        } else {
            "The server could not complete the subscription check (HTTP $httpStatusCode)."
        }
        else -> if (isRu) {
            "Не удалось завершить проверку подписки. Повторите запрос."
        } else {
            "The subscription check could not be completed. Please retry."
        }
    }
}

/**
 * Controls whether a server-list caller must wait for the full panel subscription feed.
 * A cached panel list is safe to show immediately only while it is fresh.
 */
internal object SubscriptionFetchPolicy {
    const val REFRESH_INTERVAL_MS = 6L * 60L * 60L * 1000L

    fun shouldAwaitRefresh(
        force: Boolean,
        registeringDevice: Boolean,
        cachedNodeCount: Int,
        lastRefreshAt: Long,
        nowMillis: Long
    ): Boolean {
        if (force || registeringDevice || cachedNodeCount <= 0) return true
        if (lastRefreshAt <= 0L || lastRefreshAt > nowMillis) return true
        return nowMillis - lastRefreshAt >= REFRESH_INTERVAL_MS
    }

    fun canRenderEarlyApiSummary(
        shouldAwaitRefresh: Boolean,
        registeringDevice: Boolean,
        forcedRefresh: Boolean,
        apiNodeCount: Int
    ): Boolean =
        shouldAwaitRefresh && !registeringDevice && !forcedRefresh && apiNodeCount > 0
}


/**
 * The public manual picker intentionally exposes one primary non-XHTTP node per
 * supported country. All subscription nodes remain stored for automatic pools.
 */
internal object ManualServerChoicesPolicy {
    private data class CountryChoice(val code: String, val nameRu: String, val nameEn: String)

    private val countries = listOf(
        CountryChoice("DE", "Германия", "Germany"),
        CountryChoice("PL", "Польша", "Poland"),
        CountryChoice("ES", "Испания", "Spain"),
        CountryChoice("SE", "Швеция", "Sweden")
    )

    fun select(
        servers: List<ServerNode>,
        isRussian: Boolean,
        isXhttp: (ServerNode) -> Boolean
    ): List<ServerNode> {
        val supportedCountries = countries.mapNotNull { country ->
            servers.asSequence()
                .filter { it.countryCode.trim().equals(country.code, ignoreCase = true) }
                .filterNot(isXhttp)
                .sortedWith(
                    compareBy<ServerNode> { if (it.protocol.contains("Reality", ignoreCase = true)) 0 else 1 }
                        .thenBy { if (it.pingMs > 0) 0 else 1 }
                        .thenBy { if (it.pingMs > 0) it.pingMs else Int.MAX_VALUE }
                        .thenBy { it.nodeCode }
                )
                .firstOrNull()
                ?.copy(displayName = if (isRussian) country.nameRu else country.nameEn)
        }
        if (supportedCountries.isNotEmpty()) return supportedCountries

        // Some panel/API responses include a valid primary node but omit country
        // metadata. Keep one usable manual choice visible instead of showing an
        // empty picker while the automatic profile still has a real endpoint.
        val fallback = servers.asSequence()
            .filterNot(isXhttp)
            .sortedWith(
                compareBy<ServerNode> { if (it.protocol.contains("Reality", ignoreCase = true)) 0 else 1 }
                    .thenBy { if (it.pingMs > 0) 0 else 1 }
                    .thenBy { if (it.pingMs > 0) it.pingMs else Int.MAX_VALUE }
                    .thenBy { it.nodeCode }
            )
            .firstOrNull()
        return listOfNotNull(fallback)
    }
}

/**
 * Manages the current subscription, offline entitlement evaluation, and trial activation.
 * Offline rule:
 * - When the release has the server ES256 key, its signed entitlement is mandatory.
 * - Usable without server connectivity for up to 72 hours since last successful sync.
 */
class SubscriptionManager private constructor(private val context: Context) {

    companion object {
        private const val TAG = "SubscriptionManager"
        private const val MAX_SUBSCRIPTION_RESPONSE_BYTES = 1_048_576L
        private const val MAX_SUBSCRIPTION_CONFIGS = 64

        @Volatile
        private var INSTANCE: SubscriptionManager? = null

        fun getInstance(context: Context): SubscriptionManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SubscriptionManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val refreshMutex = Mutex()
    private val subscriptionApplyMutex = Mutex()
    // Login auto-activation and the Trial screen can request the same grant at once.
    private val trialActivationMutex = Mutex()
    private val apiClient = ByMeApiClient(context)
    private val storage = SecureTokenStorage.getInstance(context)

    private val _subscriptionStatus = MutableStateFlow<SubscriptionStatus?>(storage.getCachedSubscription())
    val subscriptionStatus: StateFlow<SubscriptionStatus?> = _subscriptionStatus.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _lastRefreshError = MutableStateFlow<SubscriptionRefreshError?>(null)
    val lastRefreshError: StateFlow<SubscriptionRefreshError?> = _lastRefreshError.asStateFlow()

    /**
     * Returns the deliberately small public picker list. XHTTP nodes are kept in
     * storage and remain available to the mobile automatic profile only.
     */
    fun getManualServerChoices(servers: List<ServerNode>, isRussian: Boolean): List<ServerNode> =
        ManualServerChoicesPolicy.select(servers, isRussian) { node ->
            val advertised = node.network.trim().lowercase(java.util.Locale.ROOT)
            val configured = storage.getServerConfig(node.nodeCode)?.network.orEmpty()
                .trim().lowercase(java.util.Locale.ROOT)
            advertised in setOf("xhttp", "splithttp") || configured in setOf("xhttp", "splithttp")
        }

    /**
     * Checks if the user is authorized to connect to VPN tunnels right now.
     * Evaluates status + 72-hour offline expiration limit.
     */
    fun canConnect(): Boolean {
        val current = _subscriptionStatus.value ?: storage.getCachedSubscription() ?: return false
        if (!current.isUsable) return false

        val now = System.currentTimeMillis()
        if (ExternalProfileAccessPolicy.canConnect(
                externalMode = storage.isExternalProfileMode(),
                hasAccountToken = !storage.getAccessToken().isNullOrBlank(),
                profileId = storage.getCachedUser()?.id,
                installId = storage.getInstallId(context),
                hasImportedConfigs = storage.getServerConfigs().isNotEmpty(),
                status = current,
                nowMillis = now
            )
        ) return true

        if (current.entitlementBootstrap &&
            !DeviceBootstrapPolicy.isValid(current, now / 1000)
        ) {
            Log.w(TAG, "Device bootstrap is missing or outside its short validity window.")
            return false
        }
        val elapsedSinceSync = now - current.lastFetchedAt
        if (elapsedSinceSync < 0 || elapsedSinceSync > ApiConfig.MAX_OFFLINE_DURATION_MS) {
            Log.w(TAG, "Offline entitlement requires an online sync.")
            return false
        }
        if (current.knownExpiryReached(now)) return false

        // New release builds opt into signed, account/device-bound offline access.
        val token = current.entitlement
        val publicKey = ApiConfig.SERVER_ES256_PUBLIC_KEY
        if (publicKey.isNotBlank() && token.isNullOrBlank()) {
            Log.w(TAG, "Signed subscription confirmation is missing.")
            return false
        }
        if (!token.isNullOrBlank()) {
            val userId = storage.getCachedUser()?.id.orEmpty()
            val hwid = storage.getInstallId(context)
            if (!EntitlementJwtVerifier.verify(token, publicKey, userId, hwid, current)) {
                Log.w(TAG, "Entitlement token validation failed.")
                return false
            }
        }

        return true
    }

    suspend fun refreshStatus(forceBackend: Boolean = false): Result<SubscriptionStatus> = refreshMutex.withLock {
        _isSyncing.value = true
        _lastRefreshError.value = null
        try {
            val customSubUrl = storage.getSubscriptionUrl()
            if (storage.isExternalProfileMode()) {
                // External profiles are standalone. Never send their requests to
                // account endpoints, even if a stale account token is also present.
                if (!customSubUrl.isNullOrBlank()) {
                    val parsed = fetchSubscriptionFromUrl(customSubUrl, includeDeviceHeaders = false)
                    require(parsed.servers.isNotEmpty() && parsed.configs.isNotEmpty()) {
                        "External subscription contains no usable servers"
                    }
                    storage.saveServerConfigs(parsed.configs)
                    storage.saveServerNodes(parsed.servers)
                    storage.setServerRefreshAttempt(System.currentTimeMillis())
                    val now = System.currentTimeMillis()
                    val status = SubscriptionStatus(
                        status = if (parsed.expireTimestampSec > 0 && parsed.expireTimestampSec <= now / 1000) "expired" else "active",
                        planCode = "external",
                        planName = if (com.example.bymevpn.data.LocaleManager.isRussian(context)) "Внешняя подписка" else "External subscription",
                        secondsRemaining = if (parsed.expireTimestampSec > 0) (parsed.expireTimestampSec - now / 1000).coerceAtLeast(0) else 0,
                        lastFetchedAt = now
                    )
                    _subscriptionStatus.value = status
                    storage.saveCachedSubscription(status)
                    return@withLock Result.success(status)
                }
                val cached = storage.getCachedSubscription()
                if (cached != null && storage.getServerConfigs().isNotEmpty()) {
                    _subscriptionStatus.value = cached
                    return@withLock Result.success(cached)
                }
                return@withLock Result.failure(IllegalStateException("External profile is incomplete"))
            }

            // A panel subscription feed has no account/device-bound ES256 proof.
            // Once signed entitlements are enabled, only the authenticated API may
            // refresh authoritative status; fetching the feed here would replace a
            // valid signed snapshot with an unsigned `active` status. Older builds
            // may still use the feed, but a malformed/stale link must not prevent
            // falling back to the authenticated status endpoint.
            val canUseSubscriptionFeed = SubscriptionStatusSourcePolicy
                .shouldUseSubscriptionFeed(
                    forceBackend = forceBackend,
                    subscriptionUrl = customSubUrl,
                    signedEntitlementsEnabled = ApiConfig.SERVER_ES256_PUBLIC_KEY.isNotBlank()
                )
            if (canUseSubscriptionFeed) {
                val elapsed = System.currentTimeMillis() - storage.getServerRefreshAttempt()
                val cached = storage.getCachedSubscription()
                if (elapsed in 0 until 6L * 60 * 60 * 1000 && cached != null && storage.getServerConfigs().isNotEmpty()) {
                    _subscriptionStatus.value = cached
                    return@withLock Result.success(cached)
                }
                try {
                    val parsed = fetchSubscriptionFromUrl(
                        customSubUrl!!,
                        includeDeviceHeaders = storage.isSubscriptionUrlBackendIssued()
                    )
                    require(parsed.servers.isNotEmpty() && parsed.configs.isNotEmpty()) { "Subscription contains no servers" }
                    storage.saveServerConfigs(parsed.configs)
                    storage.saveServerNodes(parsed.servers)
                    storage.setServerRefreshAttempt(System.currentTimeMillis())
                    val status = SubscriptionStatus(
                        status = if (parsed.expireTimestampSec > 0 && parsed.expireTimestampSec <= System.currentTimeMillis() / 1000) "expired" else "active",
                        expiresAt = if (parsed.expireTimestampSec > 0) java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(parsed.expireTimestampSec * 1000)) else null,
                        secondsRemaining = if (parsed.expireTimestampSec > 0) (parsed.expireTimestampSec - System.currentTimeMillis() / 1000).coerceAtLeast(0) else 0,
                        lastFetchedAt = System.currentTimeMillis()
                    )
                    _subscriptionStatus.value = status
                    storage.saveCachedSubscription(status)
                    return@withLock Result.success(status)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (feedError: Exception) {
                    // The backend status route is the source of trial eligibility
                    // and ES256 entitlement. A bad legacy subscription URL should
                    // not leave the app stuck on a stale cached status.
                    Log.w(TAG, "Subscription feed refresh failed (${feedError.javaClass.simpleName}); falling back to account status API")
                }
            }

            val requestedSessionId = storage.getAccountSessionId()
            val status = apiClient.getSubscriptionStatus()
            val saved = storage.withCurrentAccountSession(requestedSessionId) {
                _subscriptionStatus.value = status
                storage.saveCachedSubscription(status)
                true
            }
            check(saved == true) { "Account changed while loading subscription" }
            _lastRefreshError.value = null
            Result.success(status)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val apiError = e as? ApiError
            val code = apiError?.code ?: "SUBSCRIPTION_CHECK_FAILED"
            val statusCode = apiError?.httpStatusCode
            val correlationId = apiError?.correlationId
            _lastRefreshError.value = SubscriptionRefreshError(
                code = code,
                httpStatusCode = statusCode,
                correlationId = correlationId
            )
            Log.w(
                TAG,
                "Subscription refresh failed (code=$code, http=$statusCode, correlation=$correlationId)"
            )
            val cached = storage.getCachedSubscription()
            if (cached != null) {
                _subscriptionStatus.value = cached
            }
            Result.failure(e)
        } finally {
            _isSyncing.value = false
        }
    }

    /** Cache a signed proof returned by the authenticated server-list endpoint. */
    internal fun acceptServerAccessProof(payload: JSONObject) {
        val current = _subscriptionStatus.value ?: storage.getCachedSubscription() ?: return
        val updated = com.example.bymevpn.data.api.ApiJsonParsers
            .mergeServerAccessProof(current, payload) ?: return
        _subscriptionStatus.value = updated
        storage.saveCachedSubscription(updated)
    }

    suspend fun applySubscriptionUrl(
        urlOrConfig: String,
        includeDeviceHeaders: Boolean = false,
        expectedAccountSessionId: String? = null
    ): Result<ParsedSubscription> = subscriptionApplyMutex.withLock {
        withContext(Dispatchers.IO) {
        _isSyncing.value = true
        try {
            val trimmed = urlOrConfig.trim()
            require(trimmed.toByteArray(Charsets.UTF_8).size <= MAX_SUBSCRIPTION_RESPONSE_BYTES) {
                "Subscription input is too large"
            }
            val parsed = if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
                fetchSubscriptionFromUrl(trimmed, includeDeviceHeaders)
            } else {
                // Direct vless:// or base64 blob
                XraySubscriptionParser.parse(trimmed)
            }

            if (parsed.servers.isEmpty()) {
                throw IllegalStateException("Подписка не содержит доступных VLESS-серверов")
            }
            require(parsed.configs.isNotEmpty()) { "Subscription contains no configurations" }
            require(parsed.configs.size <= MAX_SUBSCRIPTION_CONFIGS) { "Subscription contains too many configurations" }
            val status = SubscriptionStatus(
                status = if (parsed.expireTimestampSec > 0 && parsed.expireTimestampSec <= System.currentTimeMillis() / 1000) "expired" else "active",
                expiresAt = if (parsed.expireTimestampSec > 0) java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(parsed.expireTimestampSec * 1000)) else null,
                secondsRemaining = if (parsed.expireTimestampSec > 0) (parsed.expireTimestampSec - System.currentTimeMillis() / 1000).coerceAtLeast(0) else 0,
                lastFetchedAt = System.currentTimeMillis()
            )
            // A panel feed supplies node configurations, never an authenticated
            // account/device entitlement. Background imports from /servers must
            // not erase the signed snapshot while connect() is checking it.
            // The profile selector prefers XHTTP based on the node list. Older
            // subscription feeds may keep transport only in the per-node config.
            val serversWithTransport = parsed.servers.map { node ->
                val transport = parsed.configs[node.nodeCode]?.network.orEmpty()
                if (node.network.isBlank() && transport.isNotBlank()) node.copy(network = transport) else node
            }
            val saveResult = {
                storage.saveServerConfigs(parsed.configs)
                storage.saveServerNodes(serversWithTransport)
                if (trimmed.startsWith("https://", ignoreCase = true)) {
                    storage.saveSubscriptionUrl(trimmed, backendIssued = includeDeviceHeaders)
                    storage.setServerRefreshAttempt(System.currentTimeMillis())
                }
                if (SubscriptionStatusSourcePolicy.shouldUseSubscriptionFeed(
                        forceBackend = false,
                        subscriptionUrl = trimmed,
                        signedEntitlementsEnabled = ApiConfig.SERVER_ES256_PUBLIC_KEY.isNotBlank()
                    )
                ) {
                    _subscriptionStatus.value = status
                    storage.saveCachedSubscription(status)
                }
                true
            }
            val saved = if (expectedAccountSessionId != null) {
                storage.withCurrentAccountSession(expectedAccountSessionId, saveResult) == true
            } else saveResult()
            check(saved) { "Account changed while loading subscription" }
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to apply subscription: ${e.javaClass.simpleName}")
            Result.failure(e)
        } finally {
            _isSyncing.value = false
        }
        }
    }

    private suspend fun fetchSubscriptionFromUrl(
        subUrl: String,
        includeDeviceHeaders: Boolean = false
    ): ParsedSubscription = withContext(Dispatchers.IO) {
        val resolved = SubscriptionUrlPolicy.resolve(subUrl, ApiConfig.BASE_URL)
        val url = resolved.url
        if (resolved.rewritten) {
            Log.w(TAG, "Subscription URL was server-local or plain HTTP; retrying over HTTPS on the public backend host")
        }
        require(url.protocol.equals("https", ignoreCase = true)) { "Subscription URL must use HTTPS" }
        require(url.userInfo == null && url.ref == null) { "Subscription URL contains unsupported credentials or fragment" }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("User-Agent", "ByMeVPN/1.0 (Android; v2rayNG; Happ)")
            if (includeDeviceHeaders) {
                // Only server-issued feeds receive device identifiers. External imports
                // must not receive a stable device ID or model in request headers.
                setRequestProperty("X-HWID", storage.getInstallId(context))
                setRequestProperty("X-Device-OS", "Android")
                setRequestProperty("X-Ver-OS", Build.VERSION.RELEASE.orEmpty())
                setRequestProperty("X-Device-Model", storage.getDeviceModel())
            }
        }

        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                Log.w(TAG, "Subscription endpoint returned HTTP $code")
                throw IllegalStateException("Ошибка сервера подписки (HTTP $code)")
            }

            val userInfoHeader = conn.getHeaderField("Subscription-Userinfo")
                ?: conn.getHeaderField("subscription-userinfo")
            val declaredLength = conn.getHeaderFieldLong("Content-Length", -1L)
            require(declaredLength <= MAX_SUBSCRIPTION_RESPONSE_BYTES) { "Subscription response is too large" }
            val body = conn.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size().toLong() + count <= MAX_SUBSCRIPTION_RESPONSE_BYTES) {
                        "Subscription response is too large"
                    }
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
            val parsed = XraySubscriptionParser.parse(body, userInfoHeader)
            require(parsed.configs.size <= MAX_SUBSCRIPTION_CONFIGS) { "Subscription contains too many configurations" }
            Log.d(TAG, "Subscription fetched: servers=${parsed.servers.size}, configs=${parsed.configs.size}")
            parsed
        } finally {
            conn.disconnect()
        }
    }

    suspend fun activateTrial(): Result<SubscriptionStatus> {
        return trialActivationMutex.withLock {
            _isSyncing.value = true
            try {
                val requestedSessionId = storage.getAccountSessionId()
                val cached = _subscriptionStatus.value
                if (TrialActivationPolicy.isConfirmedActiveTrial(cached, System.currentTimeMillis())) {
                    return@withLock Result.success(cached!!)
                }

                var activeStatus = try {
                    apiClient.activateTrial()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (activationError: Exception) {
                    // A login may already have activated the trial, or the server may
                    // have completed it while the response was lost. Confirm with the
                    // authoritative status endpoint before showing a failure.
                    val refreshed = try {
                        apiClient.getSubscriptionStatus()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    if (TrialActivationPolicy.isConfirmedActiveTrial(refreshed, System.currentTimeMillis())) {
                        refreshed!!
                    } else {
                        throw activationError
                    }
                }
                if (!TrialActivationPolicy.isConfirmedActiveTrial(activeStatus, System.currentTimeMillis())) {
                    val refreshed = apiClient.getSubscriptionStatus()
                    if (!TrialActivationPolicy.isConfirmedActiveTrial(refreshed, System.currentTimeMillis())) {
                        throw IllegalStateException("The server did not confirm an active trial")
                    }
                    activeStatus = refreshed
                }
                val saved = storage.withCurrentAccountSession(requestedSessionId) {
                    _subscriptionStatus.value = activeStatus
                    storage.saveCachedSubscription(activeStatus)
                    true
                }
                check(saved == true) { "Account changed while activating trial" }
                Result.success(activeStatus)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val apiError = e as? com.example.bymevpn.data.api.ApiError
                Log.w(
                    TAG,
                    "Trial activation failed (code=${apiError?.code ?: e.javaClass.simpleName}, status=${apiError?.httpStatusCode ?: "n/a"}, correlation=${apiError?.correlationId ?: "n/a"})"
                )
                Result.failure(e)
            } finally {
                _isSyncing.value = false
            }
        }
    }

    suspend fun activatePaidSubscription(planCode: String, days: Int): Result<SubscriptionStatus> {
        return refreshStatus()
    }

    fun clear() {
        _subscriptionStatus.value = null
    }

    /** Applies the authoritative subscription snapshot returned during login. */
    fun setAuthenticatedSnapshot(snapshot: SubscriptionStatus?) {
        _subscriptionStatus.value = snapshot
        if (snapshot != null) storage.saveCachedSubscription(snapshot)
    }

    /** Applies only after the user explicitly imports a third-party subscription. */
    internal fun acceptExternalProfile(parsed: ParsedSubscription) {
        require(parsed.servers.isNotEmpty() && parsed.configs.isNotEmpty()) {
            "External subscription contains no usable servers"
        }
        val now = System.currentTimeMillis()
        val expired = parsed.expireTimestampSec > 0 && parsed.expireTimestampSec <= now / 1000
        val status = SubscriptionStatus(
            status = if (expired) "expired" else "active",
            planCode = "external",
            planName = if (com.example.bymevpn.data.LocaleManager.isRussian(context)) "Внешняя подписка" else "External subscription",
            secondsRemaining = if (parsed.expireTimestampSec > 0) (parsed.expireTimestampSec - now / 1000).coerceAtLeast(0) else 0,
            lastFetchedAt = now
        )
        _subscriptionStatus.value = status
        storage.saveCachedSubscription(status)
    }

}
