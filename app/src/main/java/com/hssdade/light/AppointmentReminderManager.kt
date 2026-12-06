package com.hssdade.light

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.hssdade.light.data.AppDatabase
import com.hssdade.light.data.AppointmentEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class BootReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (AppointmentReminderManager.isEnabled(context)) {
                    val appts = AppDatabase.get(context).appointmentDao().getAllOnce()
                    val lang = EstimateSettings.load(context).languageCode
                    AppointmentReminderManager.scheduleTodayAppointments(
                        context = context,
                        appointments = appts,
                        enabled = true,
                        minutesBefore = AppointmentReminderManager.getMinutesBefore(context),
                        lang = lang
                    )
                }
            } catch (_: Exception) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class AppointmentReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Cita programada hoy"
        val client = intent.getStringExtra(EXTRA_CLIENT) ?: ""
        val address = intent.getStringExtra(EXTRA_ADDRESS) ?: ""
        val timeStr = intent.getStringExtra(EXTRA_TIME_STR) ?: ""
        val mins = intent.getIntExtra(EXTRA_MINUTES, 10)
        val lang = intent.getStringExtra(EXTRA_LANG) ?: "es"

        AppointmentReminderManager.ensureChannel(context, lang)

        val contentTitle = if (lang == "es") {
            "Recordatorio de cita · En $mins min"
        } else {
            "Appointment Reminder · In $mins min"
        }

        val bodyText = buildString {
            if (lang == "es") {
                append("Cita en $mins min")
                if (timeStr.isNotBlank()) append(" ($timeStr)")
                append(": $client")
                if (title.isNotBlank()) append(" — $title")
                if (address.isNotBlank()) append(" · $address")
            } else {
                append("Appointment in $mins min")
                if (timeStr.isNotBlank()) append(" ($timeStr)")
                append(": $client")
                if (title.isNotBlank()) append(" — $title")
                if (address.isNotBlank()) append(" · $address")
            }
        }

        val smallIconRes = context.resources.getIdentifier("apexbid_icon", "drawable", context.packageName)
            .takeIf { it != 0 } ?: android.R.drawable.ic_dialog_info

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, AppointmentReminderManager.CHANNEL_ID)
            .setSmallIcon(smallIconRes)
            .setContentTitle(contentTitle)
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setContentIntent(contentPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .build()

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, bodyText.hashCode())
            NotificationManagerCompat.from(context).notify(notifId, notif)
        }
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_CLIENT = "extra_client"
        const val EXTRA_ADDRESS = "extra_address"
        const val EXTRA_TIME_STR = "extra_time_str"
        const val EXTRA_MINUTES = "extra_minutes"
        const val EXTRA_LANG = "extra_lang"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
    }
}

object AppointmentReminderManager {
    const val CHANNEL_ID = "apexbid_today_appointment_reminders"
    private const val PREFS_NAME = "apexbid_reminder_prefs"
    private const val KEY_ENABLED = "reminders_enabled"
    private const val KEY_MINUTES_BEFORE = "reminder_minutes_before"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)

    fun getMinutesBefore(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_MINUTES_BEFORE, 10)
            .coerceIn(1, 240)

    fun saveConfig(context: Context, enabled: Boolean, minutesBefore: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putInt(KEY_MINUTES_BEFORE, minutesBefore.coerceIn(1, 240))
            .apply()
    }

    fun ensureChannel(context: Context, lang: String = "es") {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = if (lang == "es") "Recordatorios de citas del día" else "Today's Appointment Reminders"
            val desc = if (lang == "es") {
                "Notificaciones de citas programadas hoy con antelación configurable (por defecto 10 minutos)"
            } else {
                "Notifications for today's scheduled appointments with configurable advance notice (10 min default)"
            }
            val channel = NotificationChannel(CHANNEL_ID, name, NotificationManager.IMPORTANCE_HIGH).apply {
                description = desc
                enableVibration(true)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun isSameDayAsToday(millis: Long): Boolean {
        val target = Calendar.getInstance().apply { timeInMillis = millis }
        val today = Calendar.getInstance()
        return target.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
    }

    fun scheduleTodayAppointments(
        context: Context,
        appointments: List<AppointmentEntity>,
        enabled: Boolean = isEnabled(context),
        minutesBefore: Int = getMinutesBefore(context),
        lang: String = "es"
    ) {
        ensureChannel(context, lang)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val nowMillis = System.currentTimeMillis()
        val leadMillis = minutesBefore.coerceIn(1, 240) * 60_000L
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.US)

        appointments.filter { isSameDayAsToday(it.scheduledAt) }.forEach { appt ->
            val requestCode = (appt.id.toString() + "_today_reminder").hashCode()
            val intent = Intent(context, AppointmentReminderReceiver::class.java).apply {
                putExtra(AppointmentReminderReceiver.EXTRA_TITLE, appt.workSummary)
                putExtra(AppointmentReminderReceiver.EXTRA_CLIENT, appt.clientName)
                putExtra(AppointmentReminderReceiver.EXTRA_ADDRESS, appt.clientAddress)
                putExtra(AppointmentReminderReceiver.EXTRA_TIME_STR, timeFmt.format(Date(appt.scheduledAt)))
                putExtra(AppointmentReminderReceiver.EXTRA_MINUTES, minutesBefore)
                putExtra(AppointmentReminderReceiver.EXTRA_LANG, lang)
                putExtra(AppointmentReminderReceiver.EXTRA_NOTIF_ID, requestCode)
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val triggerAtMillis = appt.scheduledAt - leadMillis
            val isCompleted = appt.status == "Completada"

            if (!enabled || isCompleted || triggerAtMillis <= nowMillis) {
                alarmManager.cancel(pendingIntent)
            } else {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarmManager.canScheduleExactAlarms()) {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
                    } else {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
                    }
                } catch (_: SecurityException) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
                }
            }
        }
    }
}
