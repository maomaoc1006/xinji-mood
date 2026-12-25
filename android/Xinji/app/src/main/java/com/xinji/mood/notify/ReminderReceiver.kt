package com.xinji.mood.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xinji.mood.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra("kind") ?: "mood"
        val time = intent.getStringExtra("time") ?: "21:00"
        val repeat = intent.getStringExtra("repeat") ?: "daily"
        val label = intent.getStringExtra("label") ?: kind
        val planId = intent.getLongExtra("planId", 0L)
        val scheduledAt = intent.getLongExtra("scheduledAt", 0L)
        val spec = Reminders.Spec(kind, time, repeat, label)
        Reminders.afterFire(context, spec)
        if (kind != "med") {
            Reminders.notifyNow(context, kind, label, time, planId, scheduledAt)
            return
        }
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // 数据库暂不可读时仍保留提醒，确认时再由写事务校验。
                val needed = runCatching {
                    AppDatabase.get(context).dao().needsReminder(planId, scheduledAt)
                }.getOrDefault(true)
                if (needed) Reminders.notifyNow(context, kind, label, time, planId, scheduledAt)
            } finally {
                result.finish()
            }
        }
    }
}
