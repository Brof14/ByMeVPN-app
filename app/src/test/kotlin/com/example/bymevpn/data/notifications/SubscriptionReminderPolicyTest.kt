package com.example.bymevpn.data.notifications

import com.example.bymevpn.data.api.SubscriptionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionReminderPolicyTest {

    @Test
    fun schedulesReminderOneDayBeforeExpiry() {
        val now = 1_000_000L
        val status = SubscriptionStatus(
            status = "active",
            secondsRemaining = 3L * 24L * 60L * 60L,
            autoRenew = false,
            lastFetchedAt = now
        )

        val expiry = SubscriptionReminderPolicy.expiryAtMillis(status)

        assertEquals(now + 3L * 24L * 60L * 60L * 1000L, expiry!!)
        assertEquals(
            2L * 24L * 60L * 60L * 1000L,
            SubscriptionReminderPolicy.delayUntilReminder(expiry!!, now)
        )
    }

    @Test
    fun reminderRunsImmediatelyWhenLessThanOneDayRemains() {
        val now = 1_000_000L
        val expiry = now + 6L * 60L * 60L * 1000L

        assertEquals(0L, SubscriptionReminderPolicy.delayUntilReminder(expiry, now))
    }

    @Test
    fun onlySendsForUsableSubscriptionsWithoutAutoRenewal() {
        val remaining = 6L * 60L * 60L * 1000L

        assertTrue(
            SubscriptionReminderPolicy.shouldNotify(
                SubscriptionStatus(status = "active", secondsRemaining = 21_600, autoRenew = false),
                remaining
            )
        )
        assertFalse(
            SubscriptionReminderPolicy.shouldNotify(
                SubscriptionStatus(status = "active", secondsRemaining = 21_600, autoRenew = true),
                remaining
            )
        )
        assertFalse(
            SubscriptionReminderPolicy.shouldNotify(
                SubscriptionStatus(status = "expired", secondsRemaining = 21_600, autoRenew = false),
                remaining
            )
        )
        assertTrue(
            SubscriptionReminderPolicy.shouldNotify(
                SubscriptionStatus(status = "grace", secondsRemaining = 21_600, autoRenew = true),
                remaining
            )
        )
    }

    @Test
    fun noExpiryMeansNoReminder() {
        assertNull(
            SubscriptionReminderPolicy.expiryAtMillis(
                SubscriptionStatus(status = "active", secondsRemaining = 0)
            )
        )
    }
}
