package com.campusledger.app.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 每日记账提醒广播接收器：由 [DailyReminderScheduler] 每天触发，
 * 仅在本地偏好仍开启每日提醒时弹出通知。
 */
class DailyReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context?.applicationContext ?: context ?: return
        val prefs = runCatching { SecurePrefs(ctx) }.getOrNull() ?: return
        if (!prefs.dailyReminderEnabled) return
        val localizedCtx = LocaleContextHelper.wrapWithPrefs(ctx, prefs)
        runCatching { LedgerNotifier(localizedCtx).showDailyReminder(localizedCtx) }
    }
}
