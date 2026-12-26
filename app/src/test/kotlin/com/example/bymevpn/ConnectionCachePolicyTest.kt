package com.example.bymevpn

import com.example.bymevpn.vpn.ConnectionCachePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionCachePolicyTest {
    @Test
    fun freshEndpointAndUsableEntitlementAllowFastStartup() {
        assertTrue(
            ConnectionCachePolicy.canUseCachedEndpoint(
                hasFreshEndpoint = true,
                hasUsableSubscription = true,
                requiresDeviceBootstrap = false
            )
        )
    }

    @Test
    fun missingOrUnusableCacheForcesServerRefresh() {
        assertFalse(ConnectionCachePolicy.canUseCachedEndpoint(false, true, false))
        assertFalse(ConnectionCachePolicy.canUseCachedEndpoint(true, false, false))
    }

    @Test
    fun firstDeviceBootstrapAlwaysRequiresServerRefresh() {
        assertFalse(ConnectionCachePolicy.canUseCachedEndpoint(true, true, true))
    }
}
