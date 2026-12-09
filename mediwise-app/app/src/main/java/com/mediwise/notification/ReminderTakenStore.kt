package com.mediwise.notification

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 本地记录「某提醒在某日已打卡」，用于：
 * 1) 窗口内提前打卡后取消当日准点闹钟；
 * 2) 同步/开机重建闹钟时跳过今日已打卡的触发点。
 */
object ReminderTakenStore {

    private const val PREFS = "mediwise_reminder_taken"
    private const val KEY_PREFIX = "taken_"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun today(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())

    private fun key(reminderId: Long, date: String) = "$KEY_PREFIX${reminderId}_$date"

    fun markTaken(context: Context, reminderId: Long, date: String = today()) {
        if (reminderId <= 0L) return
        prefs(context).edit().putBoolean(key(reminderId, date), true).apply()
        pruneOld(context, date)
    }

    fun isTaken(context: Context, reminderId: Long, date: String = today()): Boolean {
        if (reminderId <= 0L) return false
        return prefs(context).getBoolean(key(reminderId, date), false)
    }

    /** 清掉非今日的打卡标记，避免 prefs 无限增长。 */
    private fun pruneOld(context: Context, keepDate: String) {
        val p = prefs(context)
        val editor = p.edit()
        var changed = false
        for (entry in p.all.keys) {
            if (entry.startsWith(KEY_PREFIX) && !entry.endsWith("_$keepDate")) {
                editor.remove(entry)
                changed = true
            }
        }
        if (changed) editor.apply()
    }
}
