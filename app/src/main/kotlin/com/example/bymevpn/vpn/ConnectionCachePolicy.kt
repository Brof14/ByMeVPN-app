package com.example.bymevpn.vpn

/** Keeps the reconnect fast path behind an already-valid local entitlement and endpoint. */
internal object ConnectionCachePolicy {
    fun canUseCachedEndpoint(
        hasFreshEndpoint: Boolean,
        hasUsableSubscription: Boolean,
        requiresDeviceBootstrap: Boolean
    ): Boolean =
        hasFreshEndpoint && hasUsableSubscription && !requiresDeviceBootstrap
}
