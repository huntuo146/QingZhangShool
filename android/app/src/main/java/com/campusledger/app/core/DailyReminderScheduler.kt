package com.campusledger.app.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.util.Calendar

/**
 * 每日定时记账提醒调度器。
 *
 * 使用 [AlarmManager.setInexactRepeating] 触发 [DailyReminderReceiver]（无需精确闹钟权限，
 * 系统会在大致时间窗口内唤醒），关闭时取消同一个 PendingIntent。
 */
object DailyReminderScheduler {

    const val ACTION_DAILY_REMINDER = "com.campusledger.app.action.DAILY_REMINDER"
    private const val REQUEST_CODE_DAILY_REMINDER = 2101

    fun sync(context: Context, enabled: Boolean, hour: Int, minute: Int) {
        val appContext = context.applicationContext ?: context
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(appContext, DailyReminderReceiver::class.java).apply {
            action = ACTION_DAILY_REMINDER
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_DAILY_REMINDER,
            intent,
            flags
        )

        if (!enabled) {
            runCatching { alarmManager.cancel(pendingIntent) }
            runCatching { pendingIntent.cancel() }
            return
        }

        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val triggerAtMillis = nextTriggerMillis(safeHour, safeMinute)
        runCatching {
            alarmManager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                AlarmManager.INTERVAL_DAY,
                pendingIntent
            )
        }
    }

    /** 计算今天或明天最近一次到达 hour:minute 的时间戳（纯 JVM，便于测试） */
    fun nextTriggerMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (calendar.timeInMillis <= nowMillis) {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
        return calendar.timeInMillis
    }
}
