package com.tss.bizwork

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.TimeZone

/** Notification channel with high importance and the default notification sound. */
object Notifier {
    const val CHANNEL = "work_reminders"

    fun createChannel(ctx: Context) {
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val channel = NotificationChannel(CHANNEL, "Work reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Job and complaint reminders with sound"
            enableVibration(true)
            enableLights(true)
            lightColor = 0xFF1F7BC4.toInt()
            setSound(sound, attrs)
        }
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    @SuppressLint("MissingPermission")
    fun show(ctx: Context, id: Int, title: String, text: String) {
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setColor(0xFF1F7BC4.toInt())
            .setColorized(false)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(id, n)
    }
}

/** Schedules a local alarm that fires the reminder notification at the due time. */
object ReminderScheduler {

    private fun pendingFor(ctx: Context, w: WorkItem): PendingIntent {
        val intent = Intent(ctx, ReminderReceiver::class.java)
            .putExtra("id", w.id)
            .putExtra("title", "${if (w.type == TYPE_JOB) "Job" else "Complaint"} ${w.number}")
            .putExtra("text", "${w.customer}: ${w.title}")
        return PendingIntent.getBroadcast(
            ctx, w.id.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    @SuppressLint("NewApi")
    fun schedule(ctx: Context, w: WorkItem) {
        val due = w.dueAt ?: return
        if (due <= System.currentTimeMillis() || w.status == ST_DONE) return
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pendingFor(ctx, w)
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exactAllowed) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pi)
        }
    }

    private fun amcCode(id: Long): Int = (500_000_000L + id).toInt()

    @SuppressLint("NewApi")
    fun scheduleAmc(ctx: Context, a: AmcContract, customerName: String) {
        if (!a.active || a.nextDueAt <= System.currentTimeMillis()) return
        val intent = Intent(ctx, ReminderReceiver::class.java)
            .putExtra("id", amcCode(a.id).toLong())
            .putExtra("title", "Service due: $customerName")
            .putExtra("text", "${a.title} is due on ${fmtDateTime(a.nextDueAt)}")
        val pi = PendingIntent.getBroadcast(
            ctx, amcCode(a.id), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = ctx.getSystemService(AlarmManager::class.java)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.nextDueAt, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, a.nextDueAt, pi)
    }

    fun cancelAmc(ctx: Context, id: Long) {
        val pi = PendingIntent.getBroadcast(
            ctx, amcCode(id), Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        ctx.getSystemService(AlarmManager::class.java).cancel(pi)
        pi.cancel()
    }

    fun cancel(ctx: Context, id: Long) {
        val intent = Intent(ctx, ReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx, id.toInt(), intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        ctx.getSystemService(AlarmManager::class.java).cancel(pi)
        pi.cancel()
    }
}

/** Writes events into the device calendar. If a Google account is set up, they sync to Google Calendar. */
object CalendarSync {

    fun add(ctx: Context, w: WorkItem): Long? {
        val start = w.dueAt ?: return null
        val calendarId = writableCalendarId(ctx) ?: return null
        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, "${w.number} - ${w.customer}")
            put(CalendarContract.Events.DESCRIPTION, w.title)
            put(CalendarContract.Events.DTSTART, start)
            put(CalendarContract.Events.DTEND, start + 60 * 60 * 1000L)
            put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            put(CalendarContract.Events.HAS_ALARM, 1)
        }
        val uri = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values) ?: return null
        val eventId = ContentUris.parseId(uri)
        val reminder = ContentValues().apply {
            put(CalendarContract.Reminders.EVENT_ID, eventId)
            put(CalendarContract.Reminders.MINUTES, 10)
            put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
        }
        ctx.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, reminder)
        return eventId
    }

    fun remove(ctx: Context, eventId: Long) {
        ctx.contentResolver.delete(
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId), null, null
        )
    }

    private fun writableCalendarId(ctx: Context): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        val cursor = ctx.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
            arrayOf("500"),
            null
        ) ?: return null
        cursor.use { c ->
            var fallback: Long? = null
            while (c.moveToNext()) {
                val id = c.getLong(0)
                if (c.getString(1) == "com.google") return id   // prefer the Google account calendar
                if (fallback == null) fallback = id
            }
            return fallback
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifier.show(
            context,
            intent.getLongExtra("id", 0L).toInt(),
            intent.getStringExtra("title") ?: "Reminder",
            intent.getStringExtra("text") ?: ""
        )
    }
}

/** After a phone restart, alarms are gone; re-register all upcoming reminders. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                AppDb.get(context).dao().allWork().forEach { ReminderScheduler.schedule(context, it) }
                AppDb.get(context).dao().allAmc().forEach { ReminderScheduler.scheduleAmc(context, it, "Service") }
                AppDb.get(context).dao().allLeads().forEach { FollowUps.schedule(context, it) }
            } finally {
                pending.finish()
            }
        }
    }
}
