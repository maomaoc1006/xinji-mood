package com.xinji.mood

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build

object Notifications {
    const val CH_MED = "med_alarm_v1"
    const val CH_RECORD = "record_alarm_v1"
    private const val CH_OLD_MED = "med"
    private const val CH_OLD_RECORD = "record"

    fun init(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val alarmSound = Uri.parse("android.resource://${context.packageName}/${R.raw.reminder_chime}")
        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        fun alarmChannel(id: String, name: String, desc: String): NotificationChannel =
            NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
                description = desc
                setSound(alarmSound, alarmAttrs)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 900, 600, 900)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

        nm.createNotificationChannel(
            alarmChannel(CH_MED, "服药闹钟提醒", "到点响铃、亮屏并全屏弹出，不显示药名以外的内容")
        )
        nm.createNotificationChannel(
            alarmChannel(CH_RECORD, "记录闹钟提醒", "到点响铃、亮屏并弹出提醒记录此刻心情")
        )
        // 旧版「静默通知」渠道已不再使用，避免在系统通知设置里看到两个同名渠道
        nm.deleteNotificationChannel(CH_OLD_MED)
        nm.deleteNotificationChannel(CH_OLD_RECORD)
    }
}
