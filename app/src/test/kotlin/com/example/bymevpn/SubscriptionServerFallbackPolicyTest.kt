package com.example.bymevpn

import com.example.bymevpn.data.subscription.SubscriptionServerFallbackPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionServerFallbackPolicyTest {
    @Test
    fun allowsAuthenticatedApiNodesWhenPanelFeedFails() {
        assertTrue(
            SubscriptionServerFallbackPolicy.canUseApiNodesAfterFeedFailure(
                registeringDevice = false,
                awaitSubscriptionRefresh = false,
                apiNodeCount = 1
            )
        )
    }

    @Test
    fun doesNotSkipFirstDeviceRegistration() {
        assertFalse(
            SubscriptionServerFallbackPolicy.canUseApiNodesAfterFeedFailure(
                registeringDevice = true,
                awaitSubscriptionRefresh = false,
                apiNodeCount = 1
            )
        )
    }

    @Test
    fun respectsExplicitSynchronousSubscriptionRefresh() {
        assertFalse(
            SubscriptionServerFallbackPolicy.canUseApiNodesAfterFeedFailure(
                registeringDevice = false,
                awaitSubscriptionRefresh = true,
                apiNodeCount = 1
            )
        )
    }

    @Test
    fun doesNotReturnAnEmptyApiFallback() {
        assertFalse(
            SubscriptionServerFallbackPolicy.canUseApiNodesAfterFeedFailure(
                registeringDevice = false,
                awaitSubscriptionRefresh = false,
                apiNodeCount = 0
            )
        )
    }
}
