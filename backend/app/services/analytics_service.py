"""月度消费洞察服务：收支汇总、分类占比、拿铁因子、IQR 异常与月底预测。"""

from __future__ import annotations

import calendar
from datetime import date, datetime, timezone

import numpy as np
import pandas as pd
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.db.models import Budget, CategoryBudget, Transaction
from app.schemas.analytics import (
    AnomalyItemOut,
    CategoryShareOut,
    CategoryBudgetProgressOut,
    DailySpendPoint,
    ForecastOut,
    LatteFactorOut,
    MonthlyAnalyticsOut,
    MonthlySeriesPoint,
    PeriodAnalyticsOut,
    PeriodHighlightBillOut,
    PeriodMerchantOut,
)

DEFAULT_BUDGET_LIMIT_CENTS = 150_000
ANOMALY_MIN_SAMPLE_COUNT = 5
ANOMALY_MIN_THRESHOLD_CENTS = 10_000

FRAME_COLUMNS = (
    "id",
    "occurred_at",
    "direction",
    "amount_cents",
    "merchant",
    "item_desc",
    "category",
)


def _parse_year_month(year_month: str) -> tuple[int, int]:
    year, month = (int(part) for part in year_month.split("-"))
    return year, month


def _month_bounds(year_month: str) -> tuple[datetime, datetime]:
    year, month = _parse_year_month(year_month)
    start = datetime(year, month, 1, tzinfo=timezone.utc)
    if month == 12:
        end = datetime(year + 1, 1, 1, tzinfo=timezone.utc)
    else:
        end = datetime(year, month + 1, 1, tzinfo=timezone.utc)
    return start, end


def _previous_year_month(year_month: str) -> str:
    year, month = _parse_year_month(year_month)
    if month == 1:
        return f"{year - 1:04d}-12"
    return f"{year:04d}-{month - 1:02d}"


def _days_in_month(year_month: str) -> int:
    year, month = _parse_year_month(year_month)
    return calendar.monthrange(year, month)[1]


def _empty_frame() -> pd.DataFrame:
    """构建列与 dtype 固定的空 DataFrame，避免空表聚合时 KeyError。"""
    return pd.DataFrame(
        {
            "id": pd.Series(dtype="int64"),
            "occurred_at": pd.Series(dtype="datetime64[ns]"),
            "direction": pd.Series(dtype="object"),
            "amount_cents": pd.Series(dtype="int64"),
            "merchant": pd.Series(dtype="object"),
            "item_desc": pd.Series(dtype="object"),
            "category": pd.Series(dtype="object"),
        }
    )


def _fetch_month_frame(
    db: Session, user_id: int, start: datetime, end: datetime
) -> pd.DataFrame:
    rows = db.execute(
        select(
            Transaction.id,
            Transaction.occurred_at,
            Transaction.direction,
            Transaction.amount_cents,
            Transaction.merchant,
            Transaction.item_desc,
            Transaction.category,
        )
        .where(
            Transaction.user_id == user_id,
            Transaction.occurred_at >= start,
            Transaction.occurred_at < end,
        )
        .order_by(Transaction.occurred_at.asc(), Transaction.id.asc())
    ).all()
    if not rows:
        return _empty_frame()

    frame = pd.DataFrame.from_records([dict(row._mapping) for row in rows])
    frame = frame.loc[:, list(FRAME_COLUMNS)]
    frame["id"] = frame["id"].astype("int64")
    frame["amount_cents"] = frame["amount_cents"].astype("int64")
    frame["occurred_at"] = pd.to_datetime(frame["occurred_at"])
    return frame


def _resolve_budget_limit(db: Session, user_id: int, year_month: str) -> int:
    limit_cents = db.scalar(
        select(Budget.limit_cents).where(
            Budget.user_id == user_id,
            Budget.year_month == year_month,
        )
    )
    return int(limit_cents) if limit_cents is not None else DEFAULT_BUDGET_LIMIT_CENTS


def _build_category_budgets(
    db: Session,
    user_id: int,
    year_month: str,
    expenses: pd.DataFrame,
) -> list[CategoryBudgetProgressOut]:
    budgets = list(
        db.scalars(
            select(CategoryBudget)
            .where(
                CategoryBudget.user_id == user_id,
                CategoryBudget.year_month == year_month,
            )
            .order_by(CategoryBudget.category.asc(), CategoryBudget.id.asc())
        ).all()
    )
    if not budgets:
        return []
    spent_by_category: dict[str, int] = {}
    if not expenses.empty:
        grouped = expenses.groupby("category", sort=False)["amount_cents"].sum()
        spent_by_category = {
            str(category): int(amount)
            for category, amount in grouped.items()
        }
    results: list[CategoryBudgetProgressOut] = []
    for budget in budgets:
        spent_cents = spent_by_category.get(budget.category, 0)
        raw_ratio = (
            spent_cents / budget.limit_cents
            if budget.limit_cents > 0
            else 0.0
        )
        if raw_ratio < 0.8:
            status_value = "ok"
        elif raw_ratio <= 1.0:
            status_value = "warning"
        else:
            status_value = "exceeded"
        results.append(
            CategoryBudgetProgressOut(
                id=budget.id,
                category=budget.category,
                limit_cents=int(budget.limit_cents),
                spent_cents=spent_cents,
                used_ratio=round(raw_ratio, 4),
                status=status_value,
            )
        )
    return results


def _build_category_breakdown(
    expenses: pd.DataFrame, total_expense_cents: int
) -> list[CategoryShareOut]:
    if expenses.empty or total_expense_cents <= 0:
        return []

    grouped = (
        expenses.groupby("category", sort=False)["amount_cents"]
        .agg(["sum", "count"])
        .reset_index()
    )
    grouped = grouped.rename(columns={"sum": "amount_cents", "count": "tx_count"})
    grouped = grouped.sort_values("amount_cents", ascending=False, kind="stable")

    return [
        CategoryShareOut(
            category=str(row.category),
            amount_cents=int(row.amount_cents),
            ratio=round(int(row.amount_cents) / total_expense_cents, 4),
            count=int(row.tx_count),
        )
        for row in grouped.itertuples(index=False)
    ]


def _daily_expense_sums(expenses: pd.DataFrame) -> dict[int, int]:
    if expenses.empty:
        return {}
    grouped = (
        expenses.assign(_day=expenses["occurred_at"].dt.day)
        .groupby("_day", sort=True)["amount_cents"]
        .sum()
    )
    return {int(day): int(amount) for day, amount in grouped.items()}


def _build_daily_trend(
    year: int,
    month: int,
    days: int,
    year_month: str,
    today_ym: str,
    today: date,
    daily_sums: dict[int, int],
) -> list[DailySpendPoint]:
    if year_month > today_ym:
        return []
    if year_month < today_ym:
        limit_day = days
    else:
        limit_day = min(today.day, days)

    return [
        DailySpendPoint(
            date=date(year, month, day).isoformat(),
            amount_cents=daily_sums.get(day, 0),
        )
        for day in range(1, limit_day + 1)
    ]


def _detect_anomalies(expenses: pd.DataFrame) -> list[AnomalyItemOut]:
    if len(expenses) < ANOMALY_MIN_SAMPLE_COUNT:
        return []

    amounts = expenses["amount_cents"].to_numpy(dtype=float)
    q1 = float(np.percentile(amounts, 25))
    q3 = float(np.percentile(amounts, 75))
    iqr = q3 - q1
    threshold = max(ANOMALY_MIN_THRESHOLD_CENTS, int(round(q3 + 1.5 * iqr)))

    flagged = (
        expenses[expenses["amount_cents"] > threshold]
        .sort_values("amount_cents", ascending=False, kind="stable")
    )
    reason = f"单笔高于本月常规消费上限（IQR 阈值 ¥{threshold / 100:.2f}）"

    return [
        AnomalyItemOut(
            bill_id=int(row.id),
            occurred_at=row.occurred_at.to_pydatetime(),
            merchant=str(row.merchant),
            item_desc=str(row.item_desc),
            category=str(row.category),
            amount_cents=int(row.amount_cents),
            reason=reason,
        )
        for row in flagged.itertuples(index=False)
    ]


def _build_latte_factor(
    expenses: pd.DataFrame, total_expense_cents: int
) -> LatteFactorOut:
    takeout = expenses[expenses["category"] == "外卖聚餐"]
    drink_snack = expenses[expenses["category"] == "奶茶零食"]

    takeout_cents = int(takeout["amount_cents"].sum())
    drink_snack_cents = int(drink_snack["amount_cents"].sum())
    combined_cents = takeout_cents + drink_snack_cents
    combined_ratio = (
        round(combined_cents / total_expense_cents, 4)
        if total_expense_cents > 0
        else 0.0
    )

    return LatteFactorOut(
        takeout_count=int(len(takeout)),
        takeout_cents=takeout_cents,
        drink_snack_count=int(len(drink_snack)),
        drink_snack_cents=drink_snack_cents,
        combined_cents=combined_cents,
        combined_ratio=combined_ratio,
    )


def _build_forecast(
    *,
    year_month: str,
    today_ym: str,
    today: date,
    days_in_month: int,
    prev_expense_cents: int,
    prev_month_days: int,
    total_expense_cents: int,
    budget_limit_cents: int,
    expense_day_count: int,
    daily_sums: dict[int, int],
) -> ForecastOut:
    if year_month < today_ym:
        projected = total_expense_cents
        confidence = "high" if total_expense_cents > 0 else "low"
        note = "该月已结束，按实际总支出统计"
    elif year_month > today_ym:
        projected = (
            prev_expense_cents if prev_expense_cents > 0 else budget_limit_cents
        )
        confidence = "low"
        note = "未来月份，基于历史/预算保守估算"
    elif total_expense_cents == 0:
        projected = 0
        confidence = "low"
        note = "本月暂无支出记录，导入或记账后将自动预测月底结余"
    elif today.day <= 3 or expense_day_count < 3:
        if prev_expense_cents > 0:
            ref_daily = prev_expense_cents / prev_month_days
        else:
            ref_daily = budget_limit_cents / days_in_month
        remaining_days = max(0, days_in_month - today.day)
        projected = max(
            total_expense_cents,
            int(round(total_expense_cents + ref_daily * remaining_days)),
        )
        confidence = "low"
        note = "月初样本较少，结合参考日均保守估算"
    else:
        cumulative: list[int] = []
        running = 0
        for day in range(1, today.day + 1):
            running += daily_sums.get(day, 0)
            cumulative.append(running)

        from sklearn.linear_model import Ridge

        x_values = np.arange(1, today.day + 1, dtype=float).reshape(-1, 1)
        y_values = np.asarray(cumulative, dtype=float)
        model = Ridge(alpha=1.0)
        model.fit(x_values, y_values)
        ridge_pred = float(model.predict(np.array([[float(days_in_month)]]))[0])
        linear_pred = (total_expense_cents / today.day) * days_in_month
        blended = int(round(0.6 * ridge_pred + 0.4 * linear_pred))

        projected = max(total_expense_cents, blended)
        upper_bound = max(
            total_expense_cents * 4, budget_limit_cents * 5
        )
        projected = min(projected, upper_bound)
        confidence = "high" if today.day >= 15 else "medium"
        note = "基于本月消费曲线 Ridge 回归与日均趋势融合预测"

    return ForecastOut(
        projected_expense_cents=projected,
        projected_remaining_cents=budget_limit_cents - projected,
        confidence=confidence,
        note=note,
    )


def compute_monthly_analytics(
    db: Session,
    user_id: int,
    year_month: str,
    today: date | None = None,
) -> MonthlyAnalyticsOut:
    """计算指定月份（默认按注入日期判定进行中/已结束/未来）的完整消费洞察。"""
    if today is None:
        today = datetime.now(timezone.utc).date()

    today_ym = f"{today.year:04d}-{today.month:02d}"
    year, month = _parse_year_month(year_month)
    days_in_month = calendar.monthrange(year, month)[1]
    start, end = _month_bounds(year_month)

    previous_year_month = _previous_year_month(year_month)
    previous_start, previous_end = _month_bounds(previous_year_month)
    previous_month_days = _days_in_month(previous_year_month)

    current = _fetch_month_frame(db, user_id, start, end)
    previous = _fetch_month_frame(db, user_id, previous_start, previous_end)

    expenses = current.loc[current["direction"] == "expense"]
    incomes = current.loc[current["direction"] == "income"]
    total_expense_cents = int(expenses["amount_cents"].sum())
    total_income_cents = int(incomes["amount_cents"].sum())
    prev_expense_cents = int(previous.loc[previous["direction"] == "expense", "amount_cents"].sum())

    budget_limit_cents = _resolve_budget_limit(db, user_id, year_month)
    raw_ratio = (
        total_expense_cents / budget_limit_cents
        if budget_limit_cents > 0
        else 0.0
    )
    budget_used_ratio = round(raw_ratio, 4)
    if raw_ratio < 0.8:
        budget_status = "ok"
    elif raw_ratio <= 1.0:
        budget_status = "warning"
    else:
        budget_status = "exceeded"

    mom_expense_delta_ratio = (
        round((total_expense_cents - prev_expense_cents) / prev_expense_cents, 4)
        if prev_expense_cents > 0
        else None
    )

    daily_sums = _daily_expense_sums(expenses)
    category_breakdown = _build_category_breakdown(expenses, total_expense_cents)
    latte_factor = _build_latte_factor(expenses, total_expense_cents)
    anomalies = _detect_anomalies(expenses)
    daily_trend = _build_daily_trend(
        year,
        month,
        days_in_month,
        year_month,
        today_ym,
        today,
        daily_sums,
    )
    expense_day_count = (
        int(expenses["occurred_at"].dt.date.nunique()) if not expenses.empty else 0
    )
    forecast = _build_forecast(
        year_month=year_month,
        today_ym=today_ym,
        today=today,
        days_in_month=days_in_month,
        prev_expense_cents=prev_expense_cents,
        prev_month_days=previous_month_days,
        total_expense_cents=total_expense_cents,
        budget_limit_cents=budget_limit_cents,
        expense_day_count=expense_day_count,
        daily_sums=daily_sums,
    )
    category_budgets = _build_category_budgets(
        db, user_id, year_month, expenses
    )

    return MonthlyAnalyticsOut(
        year_month=year_month,
        total_expense_cents=total_expense_cents,
        total_income_cents=total_income_cents,
        net_balance_cents=total_income_cents - total_expense_cents,
        budget_limit_cents=budget_limit_cents,
        budget_used_ratio=budget_used_ratio,
        budget_status=budget_status,
        mom_expense_delta_ratio=mom_expense_delta_ratio,
        category_breakdown=category_breakdown,
        daily_trend=daily_trend,
        latte_factor=latte_factor,
        anomalies=anomalies,
        forecast=forecast,
        category_budgets=category_budgets,
    )


def resolve_period_months(
    period_type: str,
    year: int,
    semester: str | None = None,
    today: date | None = None,
) -> tuple[str, str, str, list[str]]:
    """解析年度/学期期间标签与月份范围。"""
    if period_type == "year":
        months = [f"{year:04d}-{month:02d}" for month in range(1, 13)]
        return f"{year}年度", months[0], months[-1], months

    if semester is None:
        reference = today or datetime.now(timezone.utc).date()
        semester = "spring" if 2 <= reference.month <= 7 else "fall"
    if semester == "spring":
        months = [f"{year:04d}-{month:02d}" for month in range(2, 8)]
        return f"{year}年春季学期", months[0], months[-1], months
    months = [f"{year:04d}-{month:02d}" for month in range(8, 13)] + [
        f"{year + 1:04d}-01"
    ]
    return f"{year}年秋季学期", months[0], months[-1], months


def compute_period_analytics(
    db: Session,
    user_id: int,
    period_type: str,
    year: int,
    semester: str | None = None,
    today: date | None = None,
) -> PeriodAnalyticsOut:
    """计算年度或学期账单总结。"""
    period_label, start_month, end_month, months = resolve_period_months(
        period_type, year, semester, today
    )
    start, _ = _month_bounds(start_month)
    _, end = _month_bounds(end_month)
    frame = _fetch_month_frame(db, user_id, start, end)

    expenses = frame.loc[frame["direction"] == "expense"]
    incomes = frame.loc[frame["direction"] == "income"]
    total_expense_cents = int(expenses["amount_cents"].sum())
    total_income_cents = int(incomes["amount_cents"].sum())
    transaction_count = int(len(frame))

    month_expense: dict[str, int] = {}
    month_income: dict[str, int] = {}
    if not frame.empty:
        work = frame.assign(
            _ym=frame["occurred_at"].dt.strftime("%Y-%m")
        )
        for ym, group in work.groupby("_ym", sort=False):
            month_expense[str(ym)] = int(
                group.loc[group["direction"] == "expense", "amount_cents"].sum()
            )
            month_income[str(ym)] = int(
                group.loc[group["direction"] == "income", "amount_cents"].sum()
            )
    monthly_series = [
        MonthlySeriesPoint(
            year_month=year_month,
            expense_cents=month_expense.get(year_month, 0),
            income_cents=month_income.get(year_month, 0),
        )
        for year_month in months
    ]

    category_breakdown = _build_category_breakdown(
        expenses, total_expense_cents
    )
    latte_factor = _build_latte_factor(expenses, total_expense_cents)

    top_merchants: list[PeriodMerchantOut] = []
    if not expenses.empty:
        merchant_grouped = (
            expenses.groupby("merchant", sort=False)["amount_cents"]
            .agg(["sum", "count"])
            .reset_index()
            .rename(columns={"sum": "amount_cents", "count": "tx_count"})
        )
        merchant_grouped = merchant_grouped.sort_values(
            ["amount_cents", "merchant"],
            ascending=[False, True],
            kind="stable",
        )
        top_merchants = [
            PeriodMerchantOut(
                merchant=str(row.merchant),
                amount_cents=int(row.amount_cents),
                count=int(row.tx_count),
            )
            for row in merchant_grouped.head(10).itertuples(index=False)
        ]

    max_expense_bill: PeriodHighlightBillOut | None = None
    if not expenses.empty:
        ranked = expenses.sort_values(
            ["amount_cents", "occurred_at", "id"],
            ascending=[False, True, True],
            kind="stable",
        )
        top_row = ranked.iloc[0]
        max_expense_bill = PeriodHighlightBillOut(
            bill_id=int(top_row["id"]),
            occurred_at=top_row["occurred_at"].to_pydatetime(),
            merchant=str(top_row["merchant"]),
            item_desc=str(top_row["item_desc"]),
            category=str(top_row["category"]),
            amount_cents=int(top_row["amount_cents"]),
        )

    most_expensive_day: DailySpendPoint | None = None
    if not expenses.empty:
        daily = (
            expenses.assign(_date=expenses["occurred_at"].dt.date)
            .groupby("_date", sort=True)["amount_cents"]
            .sum()
        )
        if not daily.empty:
            best_day, best_amount = max(
                ((day, int(amount)) for day, amount in daily.items()),
                key=lambda item: (item[1], -item[0].toordinal()),
            )
            if best_amount > 0:
                most_expensive_day = DailySpendPoint(
                    date=best_day.isoformat(),
                    amount_cents=best_amount,
                )

    return PeriodAnalyticsOut(
        period_type=period_type,  # type: ignore[arg-type]
        period_label=period_label,
        start_month=start_month,
        end_month=end_month,
        total_expense_cents=total_expense_cents,
        total_income_cents=total_income_cents,
        net_balance_cents=total_income_cents - total_expense_cents,
        transaction_count=transaction_count,
        monthly_series=monthly_series,
        category_breakdown=category_breakdown,
        latte_factor=latte_factor,
        top_merchants=top_merchants,
        max_expense_bill=max_expense_bill,
        most_expensive_day=most_expensive_day,
    )
