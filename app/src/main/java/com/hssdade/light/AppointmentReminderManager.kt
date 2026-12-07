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
import java.text.NumberFormat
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
                val lang = EstimateSettings.load(context).languageCode
                if (AppointmentReminderManager.isEnabled(context)) {
                    val appts = AppDatabase.get(context).appointmentDao().getAllOnce()
                    AppointmentReminderManager.scheduleTodayAppointments(
                        context = context,
                        appointments = appts,
                        enabled = true,
                        minutesBefore = AppointmentReminderManager.getMinutesBefore(context),
                        lang = lang
                    )
                }
                AppointmentReminderManager.scheduleSmartNotifications(context, lang)
            } catch (_: Exception) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class AppointmentReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val type = intent.getStringExtra(EXTRA_TYPE) ?: TYPE_APPOINTMENT
        val lang = intent.getStringExtra(EXTRA_LANG) ?: EstimateSettings.load(context).languageCode

        if (type == TYPE_APPOINTMENT) {
            handleAppointmentReminder(context, intent, lang)
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (type) {
                    TYPE_MORNING_ROUTE -> handleMorningRouteSummary(context, lang)
                    TYPE_PENDING_QUOTES -> handlePendingQuotesFollowUp(context, lang)
                    TYPE_MONTHLY_BACKUP -> handleMonthlyBackupReminder(context, lang)
                    TYPE_MONTHLY_RECAP -> handleMonthlyRecap(context, lang)
                }
            } catch (_: Exception) {
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun handleAppointmentReminder(context: Context, intent: Intent, lang: String) {
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Cita programada hoy"
        val client = intent.getStringExtra(EXTRA_CLIENT) ?: ""
        val address = intent.getStringExtra(EXTRA_ADDRESS) ?: ""
        val timeStr = intent.getStringExtra(EXTRA_TIME_STR) ?: ""
        val mins = intent.getIntExtra(EXTRA_MINUTES, 10)

        val contentTitle = if (lang == "es") {
            "Recordatorio de cita · En $mins min"
        } else {
            "Appointment Reminder · In $mins min"
        }

        val bodyText = buildString {
            if (lang == "es") {
                append("Cita en $mins min")
            } else {
                append("Appointment in $mins min")
            }
            if (timeStr.isNotBlank()) append(" ($timeStr)")
            append(": $client")
            if (title.isNotBlank()) append(" — $title")
            if (address.isNotBlank()) append(" · $address")
        }

        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, bodyText.hashCode())
        showNotification(context, lang, notifId, contentTitle, bodyText)
    }

    private suspend fun handleMorningRouteSummary(context: Context, lang: String) {
        if (!AppointmentReminderManager.isMorningRouteEnabled(context)) return
        val appts = AppDatabase.get(context).appointmentDao().getAllOnce()
        val todayAppts = appts
            .filter { AppointmentReminderManager.isSameDayAsToday(it.scheduledAt) && it.status != "Completada" }
            .sortedBy { it.scheduledAt }

        if (todayAppts.isNotEmpty()) {
            val first = todayAppts.first()
            val timeFmt = SimpleDateFormat("hh:mm a", Locale.US)
            val firstTime = timeFmt.format(Date(first.scheduledAt))
            val count = todayAppts.size

            val title = if (lang == "es") {
                if (count == 1) "Ruta de hoy · 1 visita" else "Ruta de hoy · $count visitas"
            } else {
                if (count == 1) "Today's Route · 1 visit" else "Today's Route · $count visits"
            }
            val body = if (lang == "es") {
                "Primera parada a las $firstTime: ${first.clientName}" +
                    if (first.clientAddress.isNotBlank()) " (${first.clientAddress})" else ""
            } else {
                "First stop at $firstTime: ${first.clientName}" +
                    if (first.clientAddress.isNotBlank()) " (${first.clientAddress})" else ""
            }
            showNotification(context, lang, NOTIF_ID_MORNING_ROUTE, title, body)
        }
        AppointmentReminderManager.scheduleMorningRouteAlarm(context, lang, forceTomorrow = true)
    }

    private suspend fun handlePendingQuotesFollowUp(context: Context, lang: String) {
        if (!AppointmentReminderManager.isQuoteFollowUpEnabled(context)) return
        val now = System.currentTimeMillis()
        val threeDaysMs = 3L * 24L * 60L * 60L * 1000L
        val lastNotif = AppointmentReminderManager.getLastFollowUpNotifTs(context)

        if (now - lastNotif >= threeDaysMs) {
            val quotes = AppDatabase.get(context).quoteDao().getAllOnce()
            val stalePending = quotes.filter {
                it.status == "Pendiente" && (now - it.createdAt) >= threeDaysMs
            }
            if (stalePending.isNotEmpty()) {
                val count = stalePending.size
                val title = if (lang == "es") {
                    "Seguimiento de cotizaciones"
                } else {
                    "Pending Quote Follow-Up"
                }
                val body = if (lang == "es") {
                    if (count == 1) "Tienes 1 cotización pendiente desde hace 3+ días (${stalePending.first().clientName}). Toca para dar seguimiento."
                    else "Tienes $count cotizaciones pendientes desde hace 3+ días. Toca para dar seguimiento."
                } else {
                    if (count == 1) "You have 1 pending estimate from 3+ days ago (${stalePending.first().clientName}). Tap to follow up."
                    else "You have $count pending estimates from 3+ days ago. Tap to follow up."
                }
                showNotification(context, lang, NOTIF_ID_PENDING_QUOTES, title, body)
                AppointmentReminderManager.setLastFollowUpNotifTs(context, now)
            }
        }
        AppointmentReminderManager.schedulePendingQuotesAlarm(context, lang, forceTomorrow = true)
    }

    private fun handleMonthlyBackupReminder(context: Context, lang: String) {
        if (!AppointmentReminderManager.isBackupReminderEnabled(context)) return
        val now = System.currentTimeMillis()
        val thirtyDaysMs = 30L * 24L * 60L * 60L * 1000L
        val lastBackup = AppointmentReminderManager.getLastBackupTs(context)
        val lastNotif = AppointmentReminderManager.getLastBackupNotifTs(context)

        if ((now - lastBackup) >= thirtyDaysMs && (now - lastNotif) >= thirtyDaysMs) {
            val title = if (lang == "es") {
                "Respaldo mensual recomendado"
            } else {
                "Monthly Backup Recommended"
            }
            val body = if (lang == "es") {
                "Han pasado más de 30 días sin respaldar tus datos locales. Exporta tu archivo JSON en Ajustes para proteger tus clientes y cotizaciones."
            } else {
                "It has been over 30 days since your last local backup. Export your JSON file in Settings to protect your clients and estimates."
            }
            showNotification(context, lang, NOTIF_ID_MONTHLY_BACKUP, title, body)
            AppointmentReminderManager.setLastBackupNotifTs(context, now)
        }
        AppointmentReminderManager.scheduleMonthlyBackupAlarm(context, lang, forceTomorrow = true)
    }

    private suspend fun handleMonthlyRecap(context: Context, lang: String) {
        if (!AppointmentReminderManager.isMonthlyRecapEnabled(context)) return

        val nowCal = Calendar.getInstance()
        val currentYm = "${nowCal.get(Calendar.YEAR)}-${nowCal.get(Calendar.MONTH) + 1}"
        if (AppointmentReminderManager.getLastRecapYm(context) == currentYm) {
            AppointmentReminderManager.scheduleMonthlyRecapAlarm(context, lang, forceNextMonth = true)
            return
        }

        val prevStartCal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, -1)
        }
        val prevEndCal = (prevStartCal.clone() as Calendar).apply {
            add(Calendar.MONTH, 1)
        }
        val startMs = prevStartCal.timeInMillis
        val endMs = prevEndCal.timeInMillis

        val db = AppDatabase.get(context)
        val quotes = db.quoteDao().getAllOnce()
        val appts = db.appointmentDao().getAllOnce()

        val monthQuotes = quotes.filter { it.createdAt in startMs until endMs }
        val invoicedQuotes = monthQuotes.filter { it.status == "Facturada" }
        val approvedCount = monthQuotes.count { it.status == "Aprobada" }
        val invoicedTotal = invoicedQuotes.sumOf { it.total }
        val completedJobs = appts.count { it.status == "Completada" && it.scheduledAt in startMs until endMs }

        if (invoicedQuotes.isNotEmpty() || approvedCount > 0 || completedJobs > 0) {
            val locale = if (lang == "es") Locale("es", "ES") else Locale.US
            val monthName = SimpleDateFormat("MMMM", locale).format(prevStartCal.time)
                .replaceFirstChar { it.uppercase() }
            val money = NumberFormat.getCurrencyInstance(Locale.US)

            val isNewYear = nowCal.get(Calendar.MONTH) == Calendar.JANUARY
            val annualExtra = if (isNewYear) {
                val prevYear = nowCal.get(Calendar.YEAR) - 1
                val yrStart = Calendar.getInstance().apply {
                    set(prevYear, Calendar.JANUARY, 1, 0, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                val yrEnd = Calendar.getInstance().apply {
                    set(prevYear + 1, Calendar.JANUARY, 1, 0, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                val yrTotal = quotes.filter { it.status == "Facturada" && it.createdAt in yrStart until yrEnd }.sumOf { it.total }
                val yrJobs = appts.count { it.status == "Completada" && it.scheduledAt in yrStart until yrEnd }
                if (lang == "es") {
                    "\nCierre $prevYear: ${money.format(yrTotal)} facturados · $yrJobs trabajos completados."
                } else {
                    "\n$prevYear Year Recap: ${money.format(yrTotal)} invoiced · $yrJobs completed jobs."
                }
            } else ""

            val title = if (lang == "es") {
                if (isNewYear) "Resumen de $monthName y Cierre Anual" else "Tu Resumen de $monthName"
            } else {
                if (isNewYear) "$monthName & Annual Business Recap" else "Your $monthName Business Recap"
            }

            val body = if (lang == "es") {
                "Facturado: ${money.format(invoicedTotal)} (${invoicedQuotes.size} facturas) · $completedJobs trabajos completados · $approvedCount cotizaciones aprobadas.$annualExtra"
            } else {
                "Invoiced: ${money.format(invoicedTotal)} (${invoicedQuotes.size} invoices) · $completedJobs completed jobs · $approvedCount approved estimates.$annualExtra"
            }

            showNotification(context, lang, NOTIF_ID_MONTHLY_RECAP, title, body)
            AppointmentReminderManager.setLastRecapYm(context, currentYm)
        }

        AppointmentReminderManager.scheduleMonthlyRecapAlarm(context, lang, forceNextMonth = true)
    }

    private fun showNotification(
        context: Context,
        lang: String,
        notifId: Int,
        contentTitle: String,
        bodyText: String
    ) {
        AppointmentReminderManager.ensureChannel(context, lang)

        val smallIconRes = context.resources.getIdentifier("apexbid_icon", "drawable", context.packageName)
            .takeIf { it != 0 } ?: android.R.drawable.ic_dialog_info

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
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
            NotificationManagerCompat.from(context).notify(notifId, notif)
        }
    }

    companion object {
        const val EXTRA_TYPE = "extra_type"
        const val TYPE_APPOINTMENT = "appointment"
        const val TYPE_MORNING_ROUTE = "morning_route"
        const val TYPE_PENDING_QUOTES = "pending_quotes"
        const val TYPE_MONTHLY_BACKUP = "monthly_backup"
        const val TYPE_MONTHLY_RECAP = "monthly_recap"

        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_CLIENT = "extra_client"
        const val EXTRA_ADDRESS = "extra_address"
        const val EXTRA_TIME_STR = "extra_time_str"
        const val EXTRA_MINUTES = "extra_minutes"
        const val EXTRA_LANG = "extra_lang"
        const val EXTRA_NOTIF_ID = "extra_notif_id"

        const val NOTIF_ID_MORNING_ROUTE = 9001
        const val NOTIF_ID_PENDING_QUOTES = 9002
        const val NOTIF_ID_MONTHLY_BACKUP = 9003
        const val NOTIF_ID_MONTHLY_RECAP = 9004
    }
}

object AppointmentReminderManager {
    const val CHANNEL_ID = "apexbid_today_appointment_reminders"
    private const val PREFS_NAME = "apexbid_reminder_prefs"
    private const val KEY_ENABLED = "reminders_enabled"
    private const val KEY_MINUTES_BEFORE = "reminder_minutes_before"
    private const val KEY_MORNING_ROUTE_ENABLED = "morning_route_enabled"
    private const val KEY_QUOTE_FOLLOWUP_ENABLED = "quote_followup_enabled"
    private const val KEY_BACKUP_REMINDER_ENABLED = "backup_reminder_enabled"
    private const val KEY_MONTHLY_RECAP_ENABLED = "monthly_recap_enabled"
    private const val KEY_LAST_RECAP_YM = "last_recap_ym"
    private const val KEY_LAST_FOLLOWUP_NOTIF_TS = "last_followup_notif_ts"
    private const val KEY_LAST_BACKUP_TS = "last_backup_ts"
    private const val KEY_LAST_BACKUP_NOTIF_TS = "last_backup_notif_ts"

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

    fun isMorningRouteEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_MORNING_ROUTE_ENABLED, true)

    fun setMorningRouteEnabled(context: Context, enabled: Boolean, lang: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MORNING_ROUTE_ENABLED, enabled)
            .apply()
        scheduleMorningRouteAlarm(context, lang)
    }

    fun isQuoteFollowUpEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_QUOTE_FOLLOWUP_ENABLED, true)

    fun setQuoteFollowUpEnabled(context: Context, enabled: Boolean, lang: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_QUOTE_FOLLOWUP_ENABLED, enabled)
            .apply()
        schedulePendingQuotesAlarm(context, lang)
    }

    fun isBackupReminderEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_BACKUP_REMINDER_ENABLED, true)

    fun setBackupReminderEnabled(context: Context, enabled: Boolean, lang: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_BACKUP_REMINDER_ENABLED, enabled)
            .apply()
        scheduleMonthlyBackupAlarm(context, lang)
    }

    fun isMonthlyRecapEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_MONTHLY_RECAP_ENABLED, true)

    fun setMonthlyRecapEnabled(context: Context, enabled: Boolean, lang: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MONTHLY_RECAP_ENABLED, enabled)
            .apply()
        scheduleMonthlyRecapAlarm(context, lang)
    }

    fun getLastRecapYm(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_RECAP_YM, "") ?: ""

    fun setLastRecapYm(context: Context, ym: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_RECAP_YM, ym)
            .apply()
    }

    fun getLastFollowUpNotifTs(context: Context): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_FOLLOWUP_NOTIF_TS, 0L)

    fun setLastFollowUpNotifTs(context: Context, ts: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_FOLLOWUP_NOTIF_TS, ts)
            .apply()
    }

    fun getLastBackupTs(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getLong(KEY_LAST_BACKUP_TS, 0L)
        if (saved == 0L) {
            val now = System.currentTimeMillis()
            prefs.edit().putLong(KEY_LAST_BACKUP_TS, now).apply()
            return now
        }
        return saved
    }

    fun markBackupCompleted(context: Context) {
        val now = System.currentTimeMillis()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_BACKUP_TS, now)
            .putLong(KEY_LAST_BACKUP_NOTIF_TS, now)
            .apply()
    }

    fun getLastBackupNotifTs(context: Context): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_BACKUP_NOTIF_TS, 0L)

    fun setLastBackupNotifTs(context: Context, ts: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_BACKUP_NOTIF_TS, ts)
            .apply()
    }

    fun ensureChannel(context: Context, lang: String = "es") {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = if (lang == "es") "Recordatorios y alertas ApexBid" else "ApexBid Reminders & Alerts"
            val desc = if (lang == "es") {
                "Recordatorios de citas, resumen matutino de ruta, seguimiento de cotizaciones y respaldo mensual"
            } else {
                "Appointment reminders, morning route summary, pending quote follow-ups, and monthly backup alerts"
            }
            val channel = NotificationChannel(CHANNEL_ID, name, NotificationManager.IMPORTANCE_HIGH).apply {
                description = desc
                enableVibration(true)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun isSameDayAsToday(millis: Long): Boolean {
        val target = Calendar.getInstance().apply { timeInMillis = millis }
        val today = Calendar.getInstance()
        return target.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
    }

    fun scheduleSmartNotifications(context: Context, lang: String = "es") {
        ensureChannel(context, lang)
        getLastBackupTs(context) // initialize baseline on first run
        scheduleMorningRouteAlarm(context, lang)
        schedulePendingQuotesAlarm(context, lang)
        scheduleMonthlyBackupAlarm(context, lang)
        scheduleMonthlyRecapAlarm(context, lang)
    }

    fun scheduleMonthlyRecapAlarm(context: Context, lang: String, forceNextMonth: Boolean = false) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, AppointmentReminderReceiver::class.java).apply {
            putExtra(AppointmentReminderReceiver.EXTRA_TYPE, AppointmentReminderReceiver.TYPE_MONTHLY_RECAP)
            putExtra(AppointmentReminderReceiver.EXTRA_LANG, lang)
            putExtra(AppointmentReminderReceiver.EXTRA_NOTIF_ID, AppointmentReminderReceiver.NOTIF_ID_MONTHLY_RECAP)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            AppointmentReminderReceiver.NOTIF_ID_MONTHLY_RECAP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (!isMonthlyRecapEnabled(context)) {
            alarmManager.cancel(pendingIntent)
            return
        }

        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (forceNextMonth || timeInMillis <= now) {
                add(Calendar.MONTH, 1)
            }
        }

        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
        } catch (_: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
        }
    }

    fun scheduleMorningRouteAlarm(context: Context, lang: String, forceTomorrow: Boolean = false) {
        scheduleDailySmartAlarm(
            context = context,
            type = AppointmentReminderReceiver.TYPE_MORNING_ROUTE,
            requestCode = AppointmentReminderReceiver.NOTIF_ID_MORNING_ROUTE,
            hour = 7,
            minute = 30,
            enabled = isMorningRouteEnabled(context),
            lang = lang,
            forceTomorrow = forceTomorrow
        )
    }

    fun schedulePendingQuotesAlarm(context: Context, lang: String, forceTomorrow: Boolean = false) {
        scheduleDailySmartAlarm(
            context = context,
            type = AppointmentReminderReceiver.TYPE_PENDING_QUOTES,
            requestCode = AppointmentReminderReceiver.NOTIF_ID_PENDING_QUOTES,
            hour = 9,
            minute = 0,
            enabled = isQuoteFollowUpEnabled(context),
            lang = lang,
            forceTomorrow = forceTomorrow
        )
    }

    fun scheduleMonthlyBackupAlarm(context: Context, lang: String, forceTomorrow: Boolean = false) {
        scheduleDailySmartAlarm(
            context = context,
            type = AppointmentReminderReceiver.TYPE_MONTHLY_BACKUP,
            requestCode = AppointmentReminderReceiver.NOTIF_ID_MONTHLY_BACKUP,
            hour = 10,
            minute = 0,
            enabled = isBackupReminderEnabled(context),
            lang = lang,
            forceTomorrow = forceTomorrow
        )
    }

    private fun scheduleDailySmartAlarm(
        context: Context,
        type: String,
        requestCode: Int,
        hour: Int,
        minute: Int,
        enabled: Boolean,
        lang: String,
        forceTomorrow: Boolean
    ) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, AppointmentReminderReceiver::class.java).apply {
            putExtra(AppointmentReminderReceiver.EXTRA_TYPE, type)
            putExtra(AppointmentReminderReceiver.EXTRA_LANG, lang)
            putExtra(AppointmentReminderReceiver.EXTRA_NOTIF_ID, requestCode)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (!enabled) {
            alarmManager.cancel(pendingIntent)
            return
        }

        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (forceTomorrow || timeInMillis <= now) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
        } catch (_: SecurityException) {
            alarmManager.set(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pendingIntent)
        }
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
                putExtra(AppointmentReminderReceiver.EXTRA_TYPE, AppointmentReminderReceiver.TYPE_APPOINTMENT)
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
