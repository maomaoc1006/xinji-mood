package com.xinji.mood.notify

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.xinji.mood.MainActivity
import com.xinji.mood.Notifications
import com.xinji.mood.data.PlanEntity
import com.xinji.mood.domain.parseList
import com.xinji.mood.domain.startOfDay
import java.util.Calendar

object Reminders {
    private const val PREFS = "reminder_prefs"
    private const val KEY_SPECS = "specs"
    private const val KEY_SHOW_MED = "show_med_name"
    private const val KEY_LAST_FIRED = "last_fired_at"
    private const val KEY_LAST_FIRED_KIND = "last_fired_kind"
    private const val KEY_LAST_DELAY = "last_fired_delay"
    private const val KEY_LAST_SCHEDULED = "last_scheduled_at"
    private const val KEY_LAST_BOOT = "last_boot_at"

    data class Spec(val kind: String, val time: String, val repeat: String, val label: String)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun showMedName(context: Context): Boolean = prefs(context).getBoolean(KEY_SHOW_MED, false)
    fun setShowMedName(context: Context, v: Boolean) = prefs(context).edit().putBoolean(KEY_SHOW_MED, v).apply()

    private fun serialize(specs: List<Spec>): String =
        specs.joinToString("\n") { listOf(it.kind, it.time, it.repeat, it.label.replace("|", " ").replace("\n", " ")).joinToString("|") }

    private fun deserialize(s: String): List<Spec> = s.split("\n").filter { it.isNotBlank() }.mapNotNull { line ->
        val p = line.split("|")
        if (p.size < 4) null else Spec(p[0], p[1], p[2], p[3])
    }

    private fun intentOf(context: Context, spec: Spec): Intent =
        Intent(context, ReminderReceiver::class.java).apply {
            action = "com.xinji.mood.REMINDER"
            putExtra("kind", spec.kind)
            putExtra("time", spec.time)
            putExtra("repeat", spec.repeat)
            putExtra("label", spec.label)
            data = Uri.parse("xinji://reminder/${spec.kind}/${spec.time}/${spec.repeat}/${spec.label.hashCode()}")
        }

    private fun pending(context: Context, spec: Spec, triggerAt: Long = 0): PendingIntent =
        PendingIntent.getBroadcast(
            context, intentOf(context, spec).data.hashCode(), intentOf(context, spec)
                .putExtra("scheduledAt", triggerAt)
                .putExtra("planId", spec.label.removePrefix("p").substringBefore(":").toLongOrNull() ?: 0L),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun nextTrigger(spec: Spec, from: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = from
        val parts = spec.time.split(":")
        cal.set(Calendar.HOUR_OF_DAY, parts.getOrNull(0)?.toIntOrNull() ?: 21)
        cal.set(Calendar.MINUTE, parts.getOrNull(1)?.toIntOrNull() ?: 0)
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        if (spec.repeat.startsWith("weekly")) {
            val dow = spec.repeat.substringAfter(":", "").toIntOrNull() ?: cal.get(Calendar.DAY_OF_WEEK)
            cal.set(Calendar.DAY_OF_WEEK, dow)
            if (cal.timeInMillis <= from) cal.add(Calendar.DAY_OF_YEAR, 7)
        } else if (spec.repeat == "every2") {
            if (cal.timeInMillis <= from) cal.add(Calendar.DAY_OF_YEAR, 2)
        } else {
            if (cal.timeInMillis <= from) cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    private fun scheduleAt(context: Context, spec: Spec, triggerAt: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pending(context, spec, triggerAt)
        val canExact = if (Build.VERSION.SDK_INT >= 31) am.canScheduleExactAlarms() else true
        if (canExact) {
            try {
                // 以系统“闹钟”方式排定：息屏/省电模式也会准时唤醒并亮屏，状态栏显示闹钟图标
                val show = PendingIntent.getActivity(
                    context, 2000, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, show), pi)
                return
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }
        try {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        } catch (_: SecurityException) {
        }
    }

    /** 当前已排定的闹钟数量与最近一次触发时间（给提醒自检页展示）。 */
    fun scheduledSummary(context: Context): Pair<Int, Long?> {
        val specs = deserialize(prefs(context).getString(KEY_SPECS, "") ?: "")
        val now = System.currentTimeMillis()
        val next = specs.map { nextTrigger(it, now) }.minOrNull()
        return specs.size to next
    }

    fun lastFired(context: Context): Pair<Long, String>? {
        val t = prefs(context).getLong(KEY_LAST_FIRED, 0L)
        if (t <= 0) return null
        return t to (prefs(context).getString(KEY_LAST_FIRED_KIND, "") ?: "")
    }

    /** 最近一次提醒实际触发时，比原计划晚了多少毫秒（被系统冻结/延迟时会有明显值）。 */
    fun lastDelayMs(context: Context): Long = prefs(context).getLong(KEY_LAST_DELAY, 0L)

    fun lastScheduledAt(context: Context): Long = prefs(context).getLong(KEY_LAST_SCHEDULED, 0L)
    fun lastBootAt(context: Context): Long = prefs(context).getLong(KEY_LAST_BOOT, 0L)

    fun markBoot(context: Context) {
        prefs(context).edit().putLong(KEY_LAST_BOOT, System.currentTimeMillis()).apply()
    }

    private fun cancel(context: Context, spec: Spec) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(context, spec))
    }

    /** Rebuild all local alarms from current settings. */
    fun sync(
        context: Context,
        recordEnabled: Boolean,
        recordTimes: List<String>,
        plans: List<PlanEntity>,
        recordRepeat: String = "daily",
        drugNames: Map<Long, String> = emptyMap(),
    ) {
        val old = deserialize(prefs(context).getString(KEY_SPECS, "") ?: "")
        old.forEach { cancel(context, it) }

        val specs = mutableListOf<Spec>()
        if (recordEnabled) recordTimes.forEach { specs += Spec("mood", it, recordRepeat, "mood") }
        plans.filter { it.endDate == null && it.freqType != "prn" && it.changeType != "stop" }.forEach { p ->
            val slots = when (p.freqType) {
                "daily_n" -> parseList(p.times).ifEmpty { listOf("08:00") }
                else -> listOf(parseList(p.times).firstOrNull() ?: "09:00")
            }
            val dow = Calendar.getInstance().apply { timeInMillis = startOfDay(p.startDate) }.get(Calendar.DAY_OF_WEEK)
            val repeat = if (p.freqType == "weekly") "weekly:$dow" else "daily"
            val drugName = (drugNames[p.drugId] ?: "药物").replace("|", " ").replace(":", " ").replace("\n", " ")
            slots.forEach { t -> specs += Spec("med", t, repeat, "p${p.id}:$t:$drugName") }
        }
        prefs(context).edit()
            .putString(KEY_SPECS, serialize(specs))
            .putLong(KEY_LAST_SCHEDULED, System.currentTimeMillis())
            .apply()
        val now = System.currentTimeMillis()
        specs.forEach { scheduleAt(context, it, nextTrigger(it, now)) }
    }

    fun rescheduleFromPrefs(context: Context) {
        val specs = deserialize(prefs(context).getString(KEY_SPECS, "") ?: "")
        prefs(context).edit().putLong(KEY_LAST_SCHEDULED, System.currentTimeMillis()).apply()
        val now = System.currentTimeMillis()
        specs.forEach { scheduleAt(context, it, nextTrigger(it, now)) }
    }

    fun afterFire(context: Context, spec: Spec) {
        scheduleAt(context, spec, nextTrigger(spec, System.currentTimeMillis() + 1000))
    }

    fun notifyNow(context: Context, kind: String, label: String, time: String?, planId: Long, scheduledAt: Long) {
        val now = System.currentTimeMillis()
        // 计算实际触发比计划时间晚了多少：系统冻结应用/延迟广播时会很明显，用于自检页诊断
        var delay = 0L
        if (!time.isNullOrBlank()) {
            val cal = Calendar.getInstance()
            cal.timeInMillis = now
            val parts = time.split(":")
            cal.set(Calendar.HOUR_OF_DAY, parts.getOrNull(0)?.toIntOrNull() ?: 21)
            cal.set(Calendar.MINUTE, parts.getOrNull(1)?.toIntOrNull() ?: 0)
            cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            if (cal.timeInMillis > now + 60_000L) cal.add(Calendar.DAY_OF_YEAR, -1)
            val d = now - cal.timeInMillis
            // 超过 6 小时一般不像是“当天提醒被延迟”，不当作延迟展示
            if (d in 60_000L..(6 * 3600_000L)) delay = d
        }
        // 记录触发时间，便于在提醒自检页确认“闹钟是否真的响过”
        prefs(context).edit()
            .putLong(KEY_LAST_FIRED, now)
            .putString(KEY_LAST_FIRED_KIND, kind)
            .putLong(KEY_LAST_DELAY, delay)
            .apply()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val showName = showMedName(context)
        val late = delay >= 5 * 60_000L
        val title: String
        val text: String
        val channel: String
        if (kind == "med") {
            channel = Notifications.CH_MED
            val name = label.substringAfterLast(":")
            title = if (showName && name.isNotEmpty() && name != label) "该服药啦：$name" else "该服药啦"
            text = if (late && !time.isNullOrBlank()) "原定 $time 的提醒被系统延迟了，点开应用确认或记录" else "点开应用确认或记录"
        } else {
            channel = Notifications.CH_RECORD
            title = "记一下此刻的心情"
            text = if (late && !time.isNullOrBlank()) "原定 $time 的提醒被系统延迟了，花一分钟记录一下吧" else "花一分钟记录，帮你看清最近的变化"
        }
        val tap = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // 闹钟样式：锁屏/息屏时直接亮屏并全屏弹出提醒页
        val fullScreen = PendingIntent.getActivity(
            context, planId.hashCode(),
            Intent(context, ReminderAlarmActivity::class.java)
                .putExtra("kind", kind)
                .putExtra("label", label)
                .putExtra("planId", planId)
                .putExtra("scheduledAt", scheduledAt)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setPriority(Notification.PRIORITY_MAX)
            .setContentIntent(tap)
            .setFullScreenIntent(fullScreen, true)
            .setAutoCancel(true)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .build()
        try {
            nm.notify(planId.hashCode(), notif)
        } catch (_: SecurityException) {
        }
    }
}
