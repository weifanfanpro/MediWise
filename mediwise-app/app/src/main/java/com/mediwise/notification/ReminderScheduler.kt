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
 * 用药提醒的本地通知调度。
 *
 * 微信小程序的订阅消息在 Android 没有对应物，这里改用 AlarmManager + 通知栏：
 * 每条提醒每天在指定时间弹一次通知，点击进入 App。
 *
 * 使用 setExactAndAllowWhileIdle 保证在 Doze 模式下仍能准时触发；
 * Android 12+ 需用户授予 SCHEDULE_EXACT_ALARM。
 */
object ReminderScheduler {

    const val CHANNEL_ID = "mediwise_reminder"
    private const val CHANNEL_NAME = "用药提醒"
    private const val CHANNEL_DESC = "按时提醒服药"

    /** 通知渠道需在应用启动时创建一次（Android 8+）。 */
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = CHANNEL_DESC
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * 安排某条提醒下一次触发。
     *
     * @param repeatMode everyday / weekday / custom
     * @param customWeekdays 自定义星期，JSON 数组字符串如 ["1","3","5"]，1=周一
     */
    fun schedule(
        context: Context,
        reminderId: Long,
        medicineName: String,
        time: String,
        doseText: String?,
        repeatMode: String?,
        customWeekdays: String?
    ) {
        val (hour, minute) = parseTime(time) ?: return
        val triggerAt = nextTriggerMillis(hour, minute, repeatMode, customWeekdays) ?: return

        val pi = pendingIntent(
            context,
            reminderId,
            medicineName,
            time,
            doseText,
            repeatMode,
            customWeekdays
        )

        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        try {
            if (canScheduleExact(context)) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                // 未授予精确闹钟权限时退化为非精确，仍会提醒但时间可能有偏差
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        } catch (e: SecurityException) {
            runCatching { alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pi) }
        }
    }

    /** 取消某条提醒的通知。 */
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
    }

    /** 清空本 App 的全部提醒。 */
    fun cancelAll(context: Context, reminderIds: Collection<Long>) {
        reminderIds.forEach { cancel(context, it) }
    }

    /**
     * 从服务端同步全部提醒到本地闹钟。
     * 登录后、修改提醒后、开机后调用。
     */
    fun syncFromServer(context: Context, repository: ReminderRepository) {
        val tokenStore = TokenStore(context)
        if (!tokenStore.isLoggedIn) return

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            runCatching { repository.list() }.getOrNull()?.forEach { reminder ->
                schedule(
                    context = context,
                    reminderId = reminder.id,
                    medicineName = reminder.medicineName ?: "用药提醒",
                    time = reminder.time ?: return@forEach,
                    doseText = reminder.doseText,
                    repeatMode = reminder.repeatMode,
                    customWeekdays = reminder.customWeekdays
                )
            }
        }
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

    // ==================== 内部实现 ====================

    private fun pendingIntent(
        context: Context,
        reminderId: Long,
        medicineName: String,
        time: String,
        doseText: String?,
        repeatMode: String?,
        customWeekdays: String?
    ): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            putExtra(ReminderAlarmReceiver.EXTRA_ID, reminderId)
            putExtra(ReminderAlarmReceiver.EXTRA_NAME, medicineName)
            putExtra(ReminderAlarmReceiver.EXTRA_TIME, time)
            putExtra(ReminderAlarmReceiver.EXTRA_DOSE, doseText ?: "")
            putExtra(ReminderAlarmReceiver.EXTRA_MODE, repeatMode ?: "everyday")
            putExtra(ReminderAlarmReceiver.EXTRA_WEEKDAYS, customWeekdays ?: "")
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(reminderId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** 每条提醒用固定 requestCode，保证可重复覆盖与取消。 */
    private fun requestCode(reminderId: Long): Int = (reminderId % Int.MAX_VALUE).toInt()

    private fun parseTime(time: String): Pair<Int, Int>? {
        return runCatching {
            val parts = time.trim().split(":")
            parts[0].toInt() to parts[1].toInt()
        }.getOrNull()
    }

    /** 计算下一次触发时间（毫秒）。 */
    private fun nextTriggerMillis(
        hour: Int,
        minute: Int,
        repeatMode: String?,
        customWeekdays: String?
    ): Long? {
        val now = Calendar.getInstance()
        val candidate = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (candidate.timeInMillis <= now.timeInMillis) {
            candidate.add(Calendar.DAY_OF_YEAR, 1)
        }

        // 最多向后找 8 天，确认存在符合重复规则的日子
        repeat(8) {
            if (matchesDay(candidate, repeatMode, customWeekdays)) {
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
        "weekday" -> {
            // Calendar: 1=周日 ... 7=周六
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            dow != Calendar.SUNDAY && dow != Calendar.SATURDAY
        }
        "custom" -> {
            val isoDow = cal.get(Calendar.DAY_OF_WEEK).let {
                if (it == Calendar.SUNDAY) 7 else it - 1
            }
            val days = customWeekdays.orEmpty().filter { it.isDigit() }.map { it.digitToInt() }
            days.isEmpty() || days.contains(isoDow)
        }
        else -> true
    }

    /** 供接收器计算“下一次”时使用。 */
    fun nextTriggerFor(
        time: String,
        repeatMode: String?,
        customWeekdays: String?
    ): Long? {
        val (h, m) = parseTime(time) ?: return null
        return nextTriggerMillis(h, m, repeatMode, customWeekdays)
    }

    fun todayString(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
}

/**
 * 闹钟触发后：弹出通知，并安排下一次。
 */
class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val reminderId = intent.getLongExtra(EXTRA_ID, -1L)
        if (reminderId <= 0) return

        val name = intent.getStringExtra(EXTRA_NAME) ?: "用药提醒"
        val time = intent.getStringExtra(EXTRA_TIME) ?: ""
        val dose = intent.getStringExtra(EXTRA_DOSE) ?: ""
        val mode = intent.getStringExtra(EXTRA_MODE) ?: "everyday"
        val weekdays = intent.getStringExtra(EXTRA_WEEKDAYS) ?: ""

        showNotification(context, reminderId, name, time, dose)

        // 立刻安排下一天（按重复规则跳过不适用的日子）
        ReminderScheduler.schedule(
            context = context,
            reminderId = reminderId,
            medicineName = name,
            time = time,
            doseText = dose,
            repeatMode = mode,
            customWeekdays = weekdays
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

        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            context,
            reminderId.toInt(),
            contentIntent,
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
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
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
    }
}

/**
 * 开机广播：系统重启后所有闹钟会丢失，需要重建。
 */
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
