package com.mediwise.notification

import android.content.Context
import com.mediwise.data.model.Reminder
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
        previousReminderIds.forEach { ReminderScheduler.cancel(appContext, it) }

        newReminders.forEach { reminder ->
            ReminderScheduler.schedule(
                context = appContext,
                reminderId = reminder.id,
                medicineName = reminder.medicineName ?: "用药提醒",
                time = reminder.time ?: return@forEach,
                doseText = reminder.doseText,
                repeatMode = reminder.repeatMode,
                customWeekdays = reminder.customWeekdays
            )
        }
    }

    /** 删除单条提醒时取消对应闹钟。 */
    fun onReminderDeleted(reminderId: Long) {
        ReminderScheduler.cancel(appContext, reminderId)
    }

    /** 登录后全量同步服务端提醒到本地。 */
    fun syncAll(repository: ReminderRepository) {
        ReminderScheduler.syncFromServer(appContext, repository)
    }
}
