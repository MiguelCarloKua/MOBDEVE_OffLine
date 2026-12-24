package com.kua.miguel.mobdeve.s11.argamosakuamp.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kua.miguel.mobdeve.s11.argamosakuamp.MainActivity
import com.kua.miguel.mobdeve.s11.argamosakuamp.OffLineApp
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.Session
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.PantryItem
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Settings
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ShopList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import java.util.concurrent.TimeUnit

/** Work that happens while the app is closed. */
interface Background {
    fun syncLater(wifi: Boolean = false)
    /** Sets or clears both reminders to match the settings. */
    fun setReminders(settings: Settings)
}

/** The next moment that is [day] (1 is Monday) at [minute] of the day, always after [now]. */
fun nextReminder(now: ZonedDateTime, day: Int, minute: Int): ZonedDateTime {
    val at = now.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(day))).toLocalDate().atTime(minute / 60, minute % 60).atZone(now.zone)
    return if (at.isAfter(now)) at else at.plusWeeks(1)
}

/** What goes off within [days] days, or already has, soonest first. */
fun expiringSoon(pantry: List<PantryItem>, today: LocalDate, days: Int): List<PantryItem> =
    pantry.filter { it.qty > 0 && it.expires != null && it.expires <= today.plusDays(days.toLong()).toEpochDay() }.sortedBy { it.expires }

class WorkBackground(private val context: Context) : Background {
    private val work get() = WorkManager.getInstance(context)

    override fun syncLater(wifi: Boolean) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifi) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES).build()
        work.enqueueUniqueWork(if (wifi) "photos" else "sync", ExistingWorkPolicy.KEEP, request)
    }

    override fun setReminders(settings: Settings) {
        plan(SHOPPING, settings.shoppingReminder) { nextReminder(it, settings.reminderDay, settings.reminderMinute) }
        plan(EXPIRY, settings.expiryReminder) { now -> now.toLocalDate().atTime(9, 0).atZone(now.zone).let { if (it.isAfter(now)) it else it.plusDays(1) } }
    }

    private fun plan(kind: String, on: Boolean, at: (ZonedDateTime) -> ZonedDateTime) {
        if (!on) { work.cancelUniqueWork(kind); return }
        val now = ZonedDateTime.now()
        val request = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(Duration.between(now, at(now)).toMillis(), TimeUnit.MILLISECONDS)
            .setInputData(androidx.work.workDataOf("kind" to kind)).build()
        work.enqueueUniqueWork(kind, ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        const val SHOPPING = "shopping"
        const val EXPIRY = "expiry"
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = (applicationContext as OffLineApp).graph
        withTimeoutOrNull(10_000) { graph.session.first { it != Session.Loading } }
        withTimeoutOrNull(10_000) { graph.network.online.first { it } }
        return if (graph.sync()) Result.success() else if (runAttemptCount < 5) Result.retry() else Result.failure()
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = (applicationContext as OffLineApp).graph
        val settings = graph.settings.now()
        val open = withTimeoutOrNull(10_000) { graph.session.first { it != Session.Loading } } as? Session.Open
        if (open != null) when (inputData.getString("kind")) {
            WorkBackground.SHOPPING -> if (settings.shoppingReminder) {
                val lists = open.store.lists.first().filter { !it.archived }
                val list = lists.firstOrNull { it.id == settings.currentList } ?: lists.firstOrNull()
                if (list != null) Notices.shopping(applicationContext, list, open.store.dao.itemsNow(list.id).size)
            }
            WorkBackground.EXPIRY -> if (settings.expiryReminder) {
                val soon = expiringSoon(open.store.pantry.first(), LocalDate.now(), settings.expiryDays)
                if (soon.isNotEmpty()) Notices.expiry(applicationContext, soon)
            }
        }
        // Plans the next one. This replaces the run that is ending here, which has nothing left to do.
        WorkBackground(applicationContext).setReminders(settings)
        return Result.success()
    }
}

object Notices {
    private const val CHANNEL = "reminders"

    fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    fun shopping(context: Context, list: ShopList, count: Int) = show(
        context, 1, context.getString(R.string.notice_shopping),
        if (count == 0) context.getString(R.string.notice_shopping_empty, list.name)
        else context.resources.getQuantityString(R.plurals.notice_shopping_items, count, count, list.name),
    )

    fun expiry(context: Context, soon: List<PantryItem>) = show(
        context, 2, context.resources.getQuantityString(R.plurals.notice_expiry, soon.size, soon.size), soon.take(5).joinToString { it.name },
    )

    private fun show(context: Context, id: Int, title: String, text: String) {
        if (!allowed(context)) return
        val manager = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.reminders), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // What is on the list is nobody else's business: a locked screen shows only the app's name and the title.
        val locked: Notification = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_list).setContentTitle(context.getString(R.string.reminders)).build()
        val notice = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_list).setContentTitle(title).setContentText(text)
            .setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(locked).build()
        try {
            manager.notify(id, notice)
        } catch (e: SecurityException) {
            // Permission was taken away between the check and now.
        }
    }
}
