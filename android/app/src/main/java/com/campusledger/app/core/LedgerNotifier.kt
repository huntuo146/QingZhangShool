package com.campusledger.app.core

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.campusledger.app.MainActivity
import com.campusledger.app.R
import kotlin.math.roundToInt

/**
 * 本地通知器：预算预警（`budget_alerts`）与每日记账提醒（`daily_reminder`）。
 *
 * - 所有通知渠道在发送前按需创建（Android 8.0+，本应用 minSdk 26）；
 * - Android 13+ 发送前检查 `POST_NOTIFICATIONS`，未授权时静默跳过并返回 false；
 * - 点击通知统一打开 [MainActivity]（singleTop，不重复建栈）。
 */
class LedgerNotifier(context: Context) {

    private val appContext: Context = context.applicationContext ?: context

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val budgetChannel = NotificationChannel(
            CHANNEL_BUDGET,
            "预算预警",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "本月消费接近或超出预算时的提醒"
        }
        val dailyChannel = NotificationChannel(
            CHANNEL_DAILY,
            "每日记账提醒",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "每天固定时间提醒记下当天开销"
        }
        manager.createNotificationChannel(budgetChannel)
        manager.createNotificationChannel(dailyChannel)
    }

    private fun buildOpenAppPendingIntent(requestCode: Int): PendingIntent {
        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(appContext, requestCode, intent, flags)
    }

    /**
     * 发送预算预警通知。
     *
     * @param level `warning` 表示接近预警阈值，`exceeded` 表示已超支
     * @return true 表示通知已实际发出（调用方据此更新去重键）
     */
    fun showBudgetAlert(
        level: String,
        yearMonth: String,
        usedRatio: Double,
        limitCents: Long,
        expenseCents: Long
    ): Boolean {
        if (!hasNotificationPermission(appContext)) return false
        val localizedCtx = LocaleContextHelper.wrapWithPrefs(appContext)
        val currency = runCatching {
            CurrencyCatalog.resolve(SecurePrefs(appContext).defaultCurrencyCode)
        }.getOrDefault(CurrencyCatalog.CNY)
        val percent = (usedRatio * 100.0).roundToInt().coerceAtLeast(0)
        val spentText = AmountFormatter.formatAbsolute(expenseCents, currency = currency)
        val limitText = AmountFormatter.formatAbsolute(limitCents, currency = currency)
        val title = localizedCtx.getString(
            if (level == "exceeded") R.string.dashboard_budget_overspent
            else R.string.settings_budget_notify
        )
        val text = "$yearMonth · ${percent}% ($spentText / $limitText)"

        return runCatching {
            ensureChannels()
            val notification = NotificationCompat.Builder(localizedCtx, CHANNEL_BUDGET)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setAutoCancel(true)
                .setContentIntent(buildOpenAppPendingIntent(REQUEST_CODE_BUDGET))
                .build()
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID_BUDGET, notification)
        }.isSuccess
    }

    /** 发送每日记账提醒通知 */
    fun showDailyReminder(context: Context? = null): Boolean {
        val resolved = context ?: appContext
        val target = resolved.applicationContext ?: resolved
        if (!hasNotificationPermission(target)) return false
        val localizedCtx = LocaleContextHelper.wrapWithPrefs(target)
        val title = localizedCtx.getString(R.string.notif_daily_title)
        val text = localizedCtx.getString(R.string.notif_daily_body)
        return runCatching {
            ensureChannels()
            val notification = NotificationCompat.Builder(localizedCtx, CHANNEL_DAILY)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(buildOpenAppPendingIntent(REQUEST_CODE_DAILY))
                .build()
            val manager = target.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID_DAILY, notification)
        }.isSuccess
    }

    private fun monthLabel(yearMonth: String): String {
        val parts = yearMonth.trim().split("-")
        if (parts.size == 2) {
            val year = parts[0].toIntOrNull() ?: return yearMonth
            val month = parts[1].toIntOrNull() ?: return yearMonth
            return "${year}年${month}月"
        }
        return yearMonth
    }

    private fun formatYuan(cents: Long): String {
        val abs = kotlin.math.abs(cents)
        val yuan = abs / 100
        val fen = abs % 100
        val sign = if (cents < 0) "-" else ""
        return "$sign¥$yuan.${fen.toString().padStart(2, '0')}"
    }

    companion object {
        const val CHANNEL_BUDGET = "budget_alerts"
        const val CHANNEL_DAILY = "daily_reminder"
        const val NOTIFICATION_ID_BUDGET = 1001
        const val NOTIFICATION_ID_DAILY = 1002
        private const val REQUEST_CODE_BUDGET = 2001
        private const val REQUEST_CODE_DAILY = 2002

        /** Android 13+ 是否已授予通知运行时权限（低版本默认允许） */
        fun hasNotificationPermission(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
            return runCatching {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        }

        /**
         * 纯 Kotlin 预算预警去重决策（零 Android 依赖，可直接 JVM 单测）。
         *
         * @param yearMonth 账单月份 `yyyy-MM`
         * @param usedRatio 预算已用占比（1.0 表示刚好用满）
         * @param warningPercent 提前预警阈值百分比（如 80 表示 80%）
         * @param lastAlertKey 上次已弹窗的去重键，格式 `yyyy-MM:warning` / `yyyy-MM:exceeded`
         * @return 需要弹窗时返回 `Pair(新去重键, 级别)`；无需弹窗返回 null。
         *   相同月份下，相同或更低级别不会重复提示；跨月自动重置。
         */
        fun evaluateBudgetAlertKey(
            yearMonth: String,
            usedRatio: Double,
            warningPercent: Int,
            lastAlertKey: String
        ): Pair<String, String>? {
            val month = yearMonth.trim()
            if (month.isEmpty()) return null
            if (usedRatio.isNaN() || usedRatio <= 0.0) return null

            val threshold = warningPercent.coerceIn(1, 100) / 100.0
            val level = when {
                usedRatio >= 1.0 -> LEVEL_EXCEEDED
                usedRatio >= threshold -> LEVEL_WARNING
                else -> return null
            }

            val alertKey = "$month:$level"
            val last = lastAlertKey.trim()
            if (last == alertKey) return null
            if (last.startsWith("$month:")) {
                val lastLevel = last.substringAfter("$month:")
                if (lastLevel == LEVEL_EXCEEDED) return null
                if (lastLevel == LEVEL_WARNING && level == LEVEL_WARNING) return null
            }
            return alertKey to level
        }

        const val LEVEL_WARNING = "warning"
        const val LEVEL_EXCEEDED = "exceeded"
    }
}
