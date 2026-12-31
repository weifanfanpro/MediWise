package com.mediwise.notification

import android.content.Context
import com.mediwise.data.model.Reminder
import com.mediwise.data.model.ReminderItem
import com.mediwise.data.repository.ReminderRepository

/**
 * 通知调度门面。
 * ViewModel 通过它安排/取消本地闹钟，不直接持有 Context。
 */
class ReminderNotifier(private val appContext: Context) {

    /**
     * 保存提醒计划后调用：先取消该药品的旧闹钟，再按新提醒重建。
     *
     * @param previousReminderIds 保存前该药品已有的提醒 id（需清理）
     * @param newReminders 保存后服务端返回的最新提醒
     */
    fun onPlanSaved(previousReminderIds: Collection<Long>, newReminders: List<Reminder>) {
        ReminderScheduler.ensureChannel(appContext)
        previousReminderIds.forEach { ReminderScheduler.cancel(appContext, it) }

        newReminders.forEach { reminder ->
            val time = reminder.time?.trim().orEmpty()
            if (time.isEmpty() || reminder.id <= 0L) return@forEach
            ReminderScheduler.schedule(
                context = appContext,
                reminderId = reminder.id,
                medicineName = reminder.medicineName?.takeIf { it.isNotBlank() } ?: "用药提醒",
                time = time,
                doseText = reminder.doseText,
                repeatMode = reminder.repeatMode,
                customWeekdays = reminder.customWeekdays,
                startDate = reminder.startDate
            )
        }
    }

    /** 删除单条提醒时取消对应闹钟。 */
    fun onReminderDeleted(reminderId: Long) {
        ReminderScheduler.cancel(appContext, reminderId)
    }

    /**
     * 窗口内打卡成功：标记今日已服、取消当日准点闹钟，并排下次（跳过今日）。
     * 例：12:00 提醒在 11:45 打卡后，12:00 不再响。
     */
    fun onCheckedIn(item: ReminderItem) {
        ReminderTakenStore.markTaken(appContext, item.id)
        ReminderScheduler.cancel(appContext, item.id)
        AlarmTonePlayer.stop()
        val time = item.time?.trim().orEmpty()
        if (time.isEmpty()) return
        ReminderScheduler.schedule(
            context = appContext,
            reminderId = item.id,
            medicineName = item.medicineName?.takeIf { it.isNotBlank() } ?: "用药提醒",
            time = time,
            doseText = item.doseText,
            repeatMode = item.repeatMode,
            customWeekdays = item.customWeekdays
        )
    }

    /** 登录后全量同步服务端提醒到本地。 */
    fun syncAll(repository: ReminderRepository) {
        ReminderScheduler.syncFromServer(appContext, repository)
    }
}
