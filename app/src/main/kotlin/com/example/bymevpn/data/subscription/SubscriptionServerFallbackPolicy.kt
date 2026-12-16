package com.example.bymevpn.data.subscription

/**
 * A panel feed can fail without invalidating the authenticated /servers response.
 * The exception is first-device registration: its subscription fetch is part of
 * the device-bound entitlement handshake and must remain fail-closed.
 */
internal object SubscriptionServerFallbackPolicy {
    fun canUseApiNodesAfterFeedFailure(
        registeringDevice: Boolean,
        awaitSubscriptionRefresh: Boolean,
        apiNodeCount: Int
    ): Boolean = !registeringDevice && !awaitSubscriptionRefresh && apiNodeCount > 0
}
