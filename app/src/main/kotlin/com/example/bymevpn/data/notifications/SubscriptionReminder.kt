package com.example.bymevpn.data.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.bymevpn.data.api.SubscriptionStatus

/**
 * Kept for compatibility with existing unit tests and persisted WorkManager input.
 * The app no longer schedules or displays subscription-expiry reminders.
 */
object SubscriptionReminderPolicy {
    const val LEAD_TIME_MILLIS = 24L * 60L * 60L * 1000L

    fun expiryAtMillis(status: SubscriptionStatus): Long? {
        if (!status.isUsable || status.secondsRemaining <= 0L) return null
        return status.lastFetchedAt + status.secondsRemaining * 1000L
    }

    fun delayUntilReminder(expiryAtMillis: Long, nowMillis: Long): Long =
        (expiryAtMillis - LEAD_TIME_MILLIS - nowMillis).coerceAtLeast(0L)

    fun shouldNotify(status: SubscriptionStatus, remainingMillis: Long): Boolean =
        status.isUsable &&
            (status.autoRenew != true || status.status == "grace") &&
            remainingMillis in 1L..LEAD_TIME_MILLIS
}

object SubscriptionReminderScheduler {
    private const val UNIQUE_WORK_NAME = "bymevpn-subscription-expiry-reminder"

    internal fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}

/**
 * Old persisted jobs may still be restored by WorkManager after an app update.
 * Returning success without side effects prevents them from notifying or re-enqueueing.
 */
class SubscriptionReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = Result.success()
}
