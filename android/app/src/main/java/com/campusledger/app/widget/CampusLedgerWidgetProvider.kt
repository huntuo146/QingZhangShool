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
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.core.LocaleContextHelper
import com.campusledger.app.core.SecurePrefs

/**
 * 轻账校园桌面小组件：
 * 完全基于原生 [AppWidgetProvider] + [RemoteViews]，不依赖 Glance。
 * - 实时读取用户选择的语言（通过 [LocaleContextHelper.wrapWithPrefs]）与默认显示货币
 * - 严格尊重 `prefs.hideAmounts`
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
            val localized = LocaleContextHelper.wrapWithPrefs(context, prefs)
            val currency = CurrencyCatalog.resolve(prefs.defaultCurrencyCode)
            val labels = WidgetLabels(
                defaultMonthTitle = localized.getString(R.string.widget_title_default),
                monthTitlePattern = localized.getString(R.string.widget_month_title_fmt),
                noBudget = localized.getString(R.string.widget_no_budget),
                remainingLabel = localized.getString(R.string.widget_remaining_label),
                overspentLabel = localized.getString(R.string.widget_overspent_label),
                budgetPrefix = localized.getString(R.string.widget_budget_prefix)
            )
            val model = WidgetSnapshotFormatter.buildSummary(
                monthLabel = prefs.widgetMonthLabel,
                expenseCents = prefs.widgetExpenseCents,
                remainingCents = prefs.widgetRemainingCents,
                dailyAvailableCents = prefs.widgetDailyAvailableCents,
                budgetLimitCents = prefs.widgetBudgetLimitCents,
                hideAmounts = prefs.hideAmounts,
                currency = currency,
                labels = labels
            )

            val views = RemoteViews(context.packageName, R.layout.widget_campus_ledger)
            views.setTextViewText(R.id.widget_title, model.monthTitle)
            views.setTextViewText(R.id.widget_expense_label, localized.getString(R.string.widget_expense_label))
            views.setTextViewText(R.id.widget_expense_value, model.expenseText)
            views.setTextViewText(R.id.widget_remaining_label, model.remainingLabel)
            views.setTextViewText(R.id.widget_remaining_value, model.remainingText)
            views.setTextViewText(R.id.widget_daily_label, localized.getString(R.string.widget_daily_label))
            views.setTextViewText(R.id.widget_daily_value, model.dailyAvailableText)
            views.setTextViewText(R.id.widget_budget, model.budgetText)
            views.setTextViewText(R.id.widget_btn_add, localized.getString(R.string.widget_add_bill))
            views.setTextViewText(R.id.widget_btn_ocr, localized.getString(R.string.widget_ocr_split))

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
