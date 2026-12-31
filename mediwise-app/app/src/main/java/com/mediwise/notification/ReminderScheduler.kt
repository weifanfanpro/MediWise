package com.mediwise.notification

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mediwise.MainActivity
import com.mediwise.R
import com.mediwise.data.local.TokenStore
import com.mediwise.data.repository.ReminderRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 用药提醒：用系统 [AlarmManager.setAlarmClock] 挂闹钟，
 * 到点播放系统闹钟铃声 + 弹出通知。
 */
object ReminderScheduler {

    /** 旧渠道改不了声音，换新 ID */
    const val CHANNEL_ID = "mediwise_med_alarm_v1"
    private const val LEGACY_CHANNEL_ID = "mediwise_reminder"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_ID) }
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "用药闹钟", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "到点用系统闹钟铃声提醒服药"
                enableVibration(true)
                setSound(alarmUri, attrs)
            }
        )
    }

    fun schedule(
        context: Context,
        reminderId: Long,
        medicineName: String,
        time: String,
        doseText: String?,
        repeatMode: String?,
        customWeekdays: String?,
        startDate: String? = null
    ) {
        val (hour, minute) = parseTime(time) ?: return
        val skipToday = ReminderTakenStore.isTaken(context, reminderId)
        val triggerAt = nextTriggerMillis(hour, minute, repeatMode, customWeekdays, skipToday, startDate) ?: return

        val pi = pendingIntent(
            context, reminderId, medicineName, time, doseText, repeatMode, customWeekdays, startDate
        )
        // 点状态栏闹钟图标时打开 App
        val showPi = PendingIntent.getActivity(
            context,
            requestCode(reminderId) + 50_000,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        try {
            // 系统闹钟：状态栏有闹钟图标，到点更可靠
            alarmManager.setAlarmClock(
                AlarmManager.AlarmClockInfo(triggerAt, showPi),
                pi
            )
        } catch (_: SecurityException) {
            runCatching { alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pi) }
        }
        addRegisteredId(context, reminderId)
    }

    fun cancel(context: Context, reminderId: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode(reminderId),
            Intent(context, ReminderAlarmReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
        removeRegisteredId(context, reminderId)
    }

    fun cancelAll(context: Context, reminderIds: Collection<Long>) {
        reminderIds.forEach { cancel(context, it) }
    }

    /**
     * 与服务器启用中的提醒列表做全量对账：取消本地已注册但服务端已删除/停用的旧闹钟，再按最新参数重排有效闹钟。
     * 网络拉取失败时保持本地现状，不误清离线闹钟。
     */
    fun syncFromServer(context: Context, repository: ReminderRepository) {
        val tokenStore = TokenStore(context)
        if (!tokenStore.isLoggedIn) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val list = runCatching { repository.list() }.getOrNull() ?: return@launch
            val serverIds = list.mapNotNull { it.id.takeIf { id -> id > 0L }?.toString() }.toSet()
            val staleIds = getRegisteredIds(context) - serverIds
            staleIds.forEach { staleId -> cancel(context, staleId.toLongOrNull() ?: return@forEach) }
            list.forEach { reminder ->
                schedule(
                    context = context,
                    reminderId = reminder.id,
                    medicineName = reminder.medicineName ?: "用药提醒",
                    time = reminder.time ?: return@forEach,
                    doseText = reminder.doseText,
                    repeatMode = reminder.repeatMode,
                    customWeekdays = reminder.customWeekdays,
                    startDate = reminder.startDate
                )
            }
        }
    }

    private const val PREFS_ALARM_INDEX = "mediwise_alarm_index"
    private const val KEY_REGISTERED_IDS = "registered_ids"

    private fun getRegisteredIds(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_ALARM_INDEX, Context.MODE_PRIVATE)
            .getStringSet(KEY_REGISTERED_IDS, emptySet())?.toSet().orEmpty()

    private fun addRegisteredId(context: Context, reminderId: Long) {
        val next = getRegisteredIds(context) + reminderId.toString()
        context.getSharedPreferences(PREFS_ALARM_INDEX, Context.MODE_PRIVATE)
            .edit().putStringSet(KEY_REGISTERED_IDS, next).apply()
    }

    private fun removeRegisteredId(context: Context, reminderId: Long) {
        val next = getRegisteredIds(context) - reminderId.toString()
        context.getSharedPreferences(PREFS_ALARM_INDEX, Context.MODE_PRIVATE)
            .edit().putStringSet(KEY_REGISTERED_IDS, next).apply()
    }

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        return alarmManager.canScheduleExactAlarms()
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun pendingIntent(
        context: Context,
        reminderId: Long,
        medicineName: String,
        time: String,
        doseText: String?,
        repeatMode: String?,
        customWeekdays: String?,
        startDate: String?
    ): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            putExtra(ReminderAlarmReceiver.EXTRA_ID, reminderId)
            putExtra(ReminderAlarmReceiver.EXTRA_NAME, medicineName)
            putExtra(ReminderAlarmReceiver.EXTRA_TIME, time)
            putExtra(ReminderAlarmReceiver.EXTRA_DOSE, doseText ?: "")
            putExtra(ReminderAlarmReceiver.EXTRA_MODE, repeatMode ?: "everyday")
            putExtra(ReminderAlarmReceiver.EXTRA_WEEKDAYS, customWeekdays ?: "")
            putExtra(ReminderAlarmReceiver.EXTRA_START_DATE, startDate ?: "")
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(reminderId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun requestCode(reminderId: Long): Int = (reminderId % Int.MAX_VALUE).toInt()

    private fun parseTime(time: String): Pair<Int, Int>? = runCatching {
        val parts = time.trim().split(":")
        parts[0].toInt() to parts[1].toInt()
    }.getOrNull()

    private fun nextTriggerMillis(
        hour: Int,
        minute: Int,
        repeatMode: String?,
        customWeekdays: String?,
        skipToday: Boolean = false,
        startDate: String? = null
    ): Long? {
        val now = Calendar.getInstance()
        val candidate = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        val cleanStart = startDate?.trim()?.takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }
        repeat(16) {
            val sameDay = candidate.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                candidate.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
            val afterNow = candidate.timeInMillis > now.timeInMillis
            val notTakenToday = !(skipToday && sameDay)
            val reachedStart = cleanStart == null || fmt.format(candidate.time) >= cleanStart
            if (afterNow && notTakenToday && reachedStart && matchesDay(candidate, repeatMode, customWeekdays)) {
                return candidate.timeInMillis
            }
            candidate.add(Calendar.DAY_OF_YEAR, 1)
        }
        return null
    }

    private fun matchesDay(
        cal: Calendar,
        repeatMode: String?,
        customWeekdays: String?
    ): Boolean = when (repeatMode) {
        "weekday", "weekdays" -> {
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            dow != Calendar.SUNDAY && dow != Calendar.SATURDAY
        }
        "custom" -> {
            val isoDow = cal.get(Calendar.DAY_OF_WEEK).let {
                if (it == Calendar.SUNDAY) 7 else it - 1
            }
            val days = customWeekdays.orEmpty().filter { it.isDigit() }.map { it.digitToInt() }.distinct()
            days.isNotEmpty() && days.contains(isoDow)
        }
        "everyday", null, "" -> true
        else -> false
    }

    fun todayString(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
}

/** 系统闹钟到点：响铃 + 通知，并排下次。 */
class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_ID, -1L)
        if (reminderId <= 0) return

        val name = intent.getStringExtra(EXTRA_NAME) ?: "用药提醒"
        val time = intent.getStringExtra(EXTRA_TIME) ?: ""
        val dose = intent.getStringExtra(EXTRA_DOSE) ?: ""
        val mode = intent.getStringExtra(EXTRA_MODE) ?: "everyday"
        val weekdays = intent.getStringExtra(EXTRA_WEEKDAYS) ?: ""
        val startDate = intent.getStringExtra(EXTRA_START_DATE)?.takeIf { it.isNotBlank() }

        // 无通知权限时不单独播放循环铃声（否则用户屏幕无提示又无法关闭铃声）；有权限时通知与提醒音一起出
        if (!ReminderTakenStore.isTaken(context, reminderId) && ReminderScheduler.hasNotificationPermission(context)) {
            AlarmTonePlayer.start(context)
            showNotification(context, reminderId, name, time, dose)
        }

        ReminderScheduler.schedule(
            context = context,
            reminderId = reminderId,
            medicineName = name,
            time = time,
            doseText = dose,
            repeatMode = mode,
            customWeekdays = weekdays,
            startDate = startDate
        )
    }

    private fun showNotification(
        context: Context,
        reminderId: Long,
        medicineName: String,
        time: String,
        doseText: String
    ) {
        ReminderScheduler.ensureChannel(context)
        if (!ReminderScheduler.hasNotificationPermission(context)) return

        val openApp = PendingIntent.getActivity(
            context,
            reminderId.toInt(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // 点通知或划掉时停铃
        val stopPi = PendingIntent.getBroadcast(
            context,
            reminderId.toInt() + 20_000,
            Intent(context, ReminderAlarmStopReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = buildString {
            append(if (time.isNotEmpty()) "$time " else "")
            append(if (doseText.isNotEmpty()) doseText else "请按时服药")
        }
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("该吃药了：$medicineName")
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openApp)
            .setDeleteIntent(stopPi)
            .addAction(0, "关掉铃声", stopPi)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(reminderId.toInt(), notification)
        }
    }

    companion object {
        const val EXTRA_ID = "extra_reminder_id"
        const val EXTRA_NAME = "extra_medicine_name"
        const val EXTRA_TIME = "extra_time"
        const val EXTRA_DOSE = "extra_dose"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_WEEKDAYS = "extra_weekdays"
        const val EXTRA_START_DATE = "extra_start_date"
    }
}

/** 通知操作：停止铃声。 */
class ReminderAlarmStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmTonePlayer.stop()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val app = context.applicationContext as? com.mediwise.MediWiseApplication ?: return
        ReminderScheduler.ensureChannel(context)
        ReminderScheduler.syncFromServer(context, app.container.medicineHub.reminders)
    }
}
