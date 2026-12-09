package com.mediwise.notification

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build

/** 播放 / 停止系统默认闹钟铃声。 */
object AlarmTonePlayer {
    private var ringtone: Ringtone? = null

    fun start(context: Context) {
        stop()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: return
        val tone = RingtoneManager.getRingtone(context.applicationContext, uri) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            tone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .build()
            tone.isLooping = true
        }
        tone.play()
        ringtone = tone
    }

    fun stop() {
        runCatching { ringtone?.stop() }
        ringtone = null
    }
}
