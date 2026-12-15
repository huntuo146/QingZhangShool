package com.campusledger.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.campusledger.app.MainActivity
import com.campusledger.app.R
import com.campusledger.app.core.SecurePrefs

/**
 * 轻账校园桌面小组件（Wave 2B 功能 #10）：
 * 完全基于原生 [AppWidgetProvider] + [RemoteViews]，不依赖 Glance。
 * - 展示月份标题、本月已花、预算剩余 / 超支、日均可花与月预算
 * - 严格尊重 `prefs.hideAmounts`，隐私模式开启时金额显示为 `¥****`
 * - 两个快捷按钮：+ 记一笔 / 拍小票，点击卡片空白区域直接打开 [MainActivity]
 */
class CampusLedgerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val appContext = context.applicationContext ?: context
        appWidgetIds.forEach { widgetId ->
            appWidgetManager.updateAppWidget(widgetId, buildRemoteViews(appContext))
        }
    }

    companion object {
        const val EXTRA_QUICK_ACTION = "campus_ledger_quick_action"
        const val ACTION_ADD_BILL = "add_bill"
        const val ACTION_OCR_SPLIT = "ocr_split"

        private const val REQUEST_CODE_ROOT = 2001
        private const val REQUEST_CODE_ADD_BILL = 2002
        private const val REQUEST_CODE_OCR_SPLIT = 2003

        /**
         * 遍历所有已添加到桌面的小组件并立即刷新 RemoteViews。
         * 洞察页数据刷新或隐私遮挡开关切换后调用。
         */
        @JvmStatic
        fun updateAll(context: Context) {
            val appContext = context.applicationContext ?: context
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, CampusLedgerWidgetProvider::class.java)
            val widgetIds = runCatching { manager.getAppWidgetIds(component) }.getOrNull()
            if (widgetIds == null || widgetIds.isEmpty()) return
            widgetIds.forEach { widgetId ->
                manager.updateAppWidget(widgetId, buildRemoteViews(appContext))
            }
        }

        private fun buildRemoteViews(context: Context): RemoteViews {
            val prefs = SecurePrefs(context)
            val model = WidgetSnapshotFormatter.buildSummary(
                monthLabel = prefs.widgetMonthLabel,
                expenseCents = prefs.widgetExpenseCents,
                remainingCents = prefs.widgetRemainingCents,
                dailyAvailableCents = prefs.widgetDailyAvailableCents,
                budgetLimitCents = prefs.widgetBudgetLimitCents,
                hideAmounts = prefs.hideAmounts
            )

            val views = RemoteViews(context.packageName, R.layout.widget_campus_ledger)
            views.setTextViewText(R.id.widget_title, model.monthTitle)
            views.setTextViewText(R.id.widget_expense_value, model.expenseText)
            views.setTextViewText(R.id.widget_remaining_label, model.remainingLabel)
            views.setTextViewText(R.id.widget_remaining_value, model.remainingText)
            views.setTextViewText(R.id.widget_daily_value, model.dailyAvailableText)
            views.setTextViewText(R.id.widget_budget, model.budgetText)

            val remainingColor = when {
                !model.hasBudget -> Color.parseColor("#8A909C")
                model.overspent -> Color.parseColor("#C4362F")
                else -> Color.parseColor("#14171C")
            }
            views.setTextColor(R.id.widget_remaining_value, remainingColor)

            views.setOnClickPendingIntent(
                R.id.widget_root,
                launchPendingIntent(context, null, REQUEST_CODE_ROOT)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_add,
                launchPendingIntent(context, ACTION_ADD_BILL, REQUEST_CODE_ADD_BILL)
            )
            views.setOnClickPendingIntent(
                R.id.widget_btn_ocr,
                launchPendingIntent(context, ACTION_OCR_SPLIT, REQUEST_CODE_OCR_SPLIT)
            )
            return views
        }

        private fun launchPendingIntent(
            context: Context,
            quickAction: String?,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                if (!quickAction.isNullOrBlank()) {
                    putExtra(EXTRA_QUICK_ACTION, quickAction)
                }
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
            }
            return PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
