package com.xinji.mood.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra("kind") ?: "mood"
        val time = intent.getStringExtra("time") ?: "21:00"
        val repeat = intent.getStringExtra("repeat") ?: "daily"
        val label = intent.getStringExtra("label") ?: kind
        Reminders.notifyNow(context, kind, label, time)
        Reminders.afterFire(context, Reminders.Spec(kind, time, repeat, label))
    }
}
