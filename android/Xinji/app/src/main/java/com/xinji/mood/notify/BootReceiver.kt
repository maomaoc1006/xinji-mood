package com.xinji.mood.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.markBoot(context)
        Reminders.rescheduleFromPrefs(context)
    }
}
