package com.example.bymevpn.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.bymevpn.MainActivity
import com.example.bymevpn.R
import com.example.bymevpn.data.api.SubscriptionStatus
import com.example.bymevpn.data.settings.SettingsRepository
import com.example.bymevpn.data.subscription.SubscriptionManager
import java.util.Locale
import kotlin.math.abs
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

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

    fun sync(context: Context, status: SubscriptionStatus?, enabled: Boolean) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        val expiryAt = status?.let { SubscriptionReminderPolicy.expiryAtMillis(it) }
        val hasAutoRenewal = status?.let { it.autoRenew == true && it.status != "grace" } == true

        if (!enabled || expiryAt == null || hasAutoRenewal) {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            return
        }

        val delay = SubscriptionReminderPolicy.delayUntilReminder(
            expiryAtMillis = expiryAt,
            nowMillis = System.currentTimeMillis()
        )
        val request = OneTimeWorkRequestBuilder<SubscriptionReminderWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setInputData(workDataOf(SubscriptionReminderWorker.KEY_EXPECTED_EXPIRY to expiryAt))
            .addTag(UNIQUE_WORK_NAME)
            .build()

        workManager.enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    internal fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}

class SubscriptionReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val appSettings = runCatching {
            SettingsRepository.getInstance(applicationContext).settingsFlow.first()
        }.getOrElse {
            return Result.retry()
        }
        if (!appSettings.subscriptionReminders) return Result.success()

        val status = runCatching {
            SubscriptionManager.getInstance(applicationContext)
                .refreshStatus(forceBackend = true)
                .getOrThrow()
        }.getOrElse {
            return Result.retry()
        }

        val expiryAt = SubscriptionReminderPolicy.expiryAtMillis(status) ?: return Result.success()
        val expectedExpiry = inputData.getLong(KEY_EXPECTED_EXPIRY, 0L)
        if (expectedExpiry > 0L && abs(expectedExpiry - expiryAt) > EXPIRY_MATCH_TOLERANCE_MILLIS) {
            SubscriptionReminderScheduler.sync(applicationContext, status, enabled = true)
            return Result.success()
        }
        val now = System.currentTimeMillis()
        val remaining = expiryAt - now

        if (remaining > SubscriptionReminderPolicy.LEAD_TIME_MILLIS) {
            SubscriptionReminderScheduler.sync(applicationContext, status, enabled = true)
            return Result.success()
        }
        if (!SubscriptionReminderPolicy.shouldNotify(status, remaining)) return Result.success()

        val preferences = applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val lastNotifiedExpiry = preferences.getLong(KEY_LAST_NOTIFIED_EXPIRY, 0L)
        if (lastNotifiedExpiry > 0L &&
            abs(lastNotifiedExpiry - expiryAt) <= EXPIRY_MATCH_TOLERANCE_MILLIS
        ) return Result.success()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        val isRussian = when (appSettings.language) {
            "ru" -> true
            "en" -> false
            else -> Locale.getDefault().language.equals("ru", ignoreCase = true)
        }
        showReminder(status.status == "trial", isRussian)
        preferences.edit().putLong(KEY_LAST_NOTIFIED_EXPIRY, expiryAt).apply()
        return Result.success()
    }

    private fun showReminder(isTrial: Boolean, ru: Boolean) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                if (ru) "Напоминания о подписке" else "Subscription reminders",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = if (ru)
                    "Одно тихое напоминание перед окончанием доступа"
                else
                    "One quiet reminder before access expires"
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = when {
            ru && isTrial -> "Пробный доступ заканчивается"
            ru -> "Подписка скоро закончится"
            isTrial -> "Trial access is ending"
            else -> "Subscription is ending"
        }
        val message = if (ru) {
            "Осталось меньше суток. Откройте ByMeVPN, чтобы продлить доступ."
        } else {
            "Less than a day remains. Open ByMeVPN to renew your access."
        }

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_quick_settings)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val KEY_EXPECTED_EXPIRY = "expected_expiry_at"
        private const val CHANNEL_ID = "subscription_reminders"
        private const val NOTIFICATION_ID = 8102
        private const val PREFERENCES_NAME = "subscription_reminder_state"
        private const val KEY_LAST_NOTIFIED_EXPIRY = "last_notified_expiry"
        private const val EXPIRY_MATCH_TOLERANCE_MILLIS = 5L * 60L * 1000L
    }
}
