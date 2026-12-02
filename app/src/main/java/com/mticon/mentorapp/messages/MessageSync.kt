package com.mticon.mentorapp.messages

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mticon.mentorapp.MentorMessagesActivity
import com.mticon.mentorapp.R
import com.mticon.mentorapp.tenant.TenantRepository
import com.mticon.mentorapp.tenant.ThemeManager
import com.mticon.mentorapp.utils.LicenseValidator
import com.mticon.mentorapp.utils.NotificationPrefs
import kotlinx.coroutines.runBlocking
import java.util.concurrent.TimeUnit

/** Posts and clears "new message from your mentor" notifications. */
object MessageNotifier {

    const val EXTRA_OPEN_MESSAGE_ID = "open_message_id"
    private const val CHANNEL = "mentor_messages"
    private const val CHANNEL_URGENT = "mentor_messages_urgent"
    private const val NOTIFICATION_ID = 4100

    fun isEnabled(context: Context): Boolean = NotificationPrefs.messagesEnabled(context)

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.msg_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.msg_channel_desc) }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_URGENT, context.getString(R.string.msg_channel_urgent_name), NotificationManager.IMPORTANCE_HIGH)
                .apply { description = context.getString(R.string.msg_channel_urgent_desc) }
        )
    }

    fun notify(context: Context, count: Int, latestId: Int, subject: String, urgent: Boolean) {
        if (!isEnabled(context)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        ensureChannels(context)

        val open = Intent(context, MentorMessagesActivity::class.java)
            .putExtra(EXTRA_OPEN_MESSAGE_ID, latestId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(context, 4101, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val title = when {
            urgent -> context.getString(R.string.msg_popup_title_urgent)
            count > 1 -> context.getString(R.string.msg_popup_title_many, count)
            else -> context.getString(R.string.msg_popup_title_one)
        }
        val n = NotificationCompat.Builder(context, if (urgent) CHANNEL_URGENT else CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(subject.ifBlank { ThemeManager.appName(context) })
            .setSubText(ThemeManager.appName(context))
            .setNumber(count)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n) }
    }

    fun clear(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}

/** One check against the server; notifies only for messages newer than the last notified one. */
object MessageSync {

    sealed class Outcome {
        data class Notified(val count: Int) : Outcome()
        object NothingNew : Outcome()
        object Skipped : Outcome()
    }

    /** Blocking; call from a background thread. */
    fun checkAndNotify(context: Context): Outcome {
        val app = context.applicationContext
        if (TenantRepository.mentorCode(app) == null) return Outcome.Skipped
        if (!MessageNotifier.isEnabled(app)) return Outcome.Skipped
        MessagesApi.init(app)
        val licence = LicenseValidator(app).getActiveLicenseKey().orEmpty()
        return runBlocking {
            try {
                val s = MessagesApi.unreadSummary(licence)
                if (!s.hasUnread || s.latestId <= MessageCache.lastNotifiedId(app)) return@runBlocking Outcome.NothingNew
                MessageNotifier.notify(app, s.count, s.latestId, s.latestSubject, s.hasUrgent)
                MessageCache.setLastNotifiedId(app, s.latestId)
                Outcome.Notified(s.count)
            } catch (e: Exception) {
                Log.w("MessageSync", "Check failed: ${e.message}")
                Outcome.Skipped
            }
        }
    }
}

/** Periodic background check (every 30 min, network required). */
class MessageCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        MessageSync.checkAndNotify(applicationContext)
        return Result.success()
    }

    companion object {
        private const val PERIODIC = "mentor_message_check"
        private const val ONE_SHOT = "mentor_message_check_now"

        private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<MessageCheckWorker>(30, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun checkNow(context: Context) {
            val req = OneTimeWorkRequestBuilder<MessageCheckWorker>().setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniqueWork(ONE_SHOT, ExistingWorkPolicy.REPLACE, req)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        }
    }
}
