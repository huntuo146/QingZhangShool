# DeepSeek 编码任务单 — 后端 Task 4：月度消费洞察、拿铁因子、异常检测与月底结余预测

你现在继续负责 **轻账校园（CampusLedger）** 的 Python 后端 **Task 4**。Task 1–3 已 27/27 零警告通过验收。请严格复用既有模型与依赖，不要破坏既有契约与测试。

> **【网络与国内镜像源硬性要求】**：
> 任何需要安装 Python 依赖或拉取镜像的操作，**必须优先使用国内镜像源**（禁止直连海外官方源拖慢进度），例如：
> - `uv pip install -i https://pypi.tuna.tsinghua.edu.cn/simple <包名>`
> - 或备选阿里源 `https://mirrors.aliyun.com/pypi/simple/`
> （本任务所需 `pandas`、`numpy`、`scikit-learn` 大概率已在本地 `.venv` 装好，如需补装请务必带清华源参数。）

## 1. 需要创建 / 修改的文件（根目录 `D:\python`）
1. Create: `backend/app/schemas/analytics.py`
2. Create: `backend/app/services/analytics_service.py`
3. Create: `backend/app/api/analytics.py`
4. Modify: `backend/app/main.py`（挂载 `analytics.router`）
5. Create: `backend/tests/test_analytics.py`

## 2. 精确接口与算法契约

### 2.1 Pydantic 响应模型（`backend/app/schemas/analytics.py`）
以下输出模型将在 Task 7（AI 消费顾问）和安卓端 `DashboardScreen` 中直接消费，请严格保持字段名与类型一致：

- `CategoryShareOut`:
  - `category: str`
  - `amount_cents: int`
  - `ratio: float`（0.0 ~ 1.0，保留 4 位小数）
  - `count: int`
- `DailySpendPoint`:
  - `date: str`（`"YYYY-MM-DD"`）
  - `amount_cents: int`
- `LatteFactorOut`:
  - `takeout_count: int`（支出中 `category == "外卖聚餐"` 的笔数）
  - `takeout_cents: int`
  - `drink_snack_count: int`（支出中 `category == "奶茶零食"` 的笔数）
  - `drink_snack_cents: int`
  - `combined_cents: int`（`takeout_cents + drink_snack_cents`）
  - `combined_ratio: float`（`combined_cents / total_expense_cents`，总支出为 0 时为 `0.0`，保留 4 位小数）
- `AnomalyItemOut`:
  - `bill_id: int`
  - `occurred_at: datetime`
  - `merchant: str`
  - `item_desc: str`
  - `category: str`
  - `amount_cents: int`
  - `reason: str`
- `ForecastOut`:
  - `projected_expense_cents: int`
  - `projected_remaining_cents: int`（`budget_limit_cents - projected_expense_cents`，可为负数表示预计超支）
  - `confidence: Literal["high", "medium", "low"]`
  - `note: str`
- `MonthlyAnalyticsOut`:
  - `year_month: str`（`"YYYY-MM"`）
  - `total_expense_cents: int`
  - `total_income_cents: int`
  - `net_balance_cents: int`（`total_income_cents - total_expense_cents`）
  - `budget_limit_cents: int`（查 `budgets` 表无记录时默认 `150000`）
  - `budget_used_ratio: float`（`round(total_expense_cents / budget_limit_cents, 4)`）
  - `budget_status: Literal["ok", "warning", "exceeded"]`（`< 0.8` → `"ok"`，`0.8 <= ratio <= 1.0` → `"warning"`，`> 1.0` → `"exceeded"`）
  - `mom_expense_delta_ratio: float | None`（环比上月总支出：上月总支出 > 0 时 `round((cur - prev) / prev, 4)`，否则 `None`）
  - `category_breakdown: list[CategoryShareOut]`（按 `amount_cents DESC` 排序；所有支出分类含自定义分类的 `amount_cents` 之和必须严格等于 `total_expense_cents`）
  - `daily_trend: list[DailySpendPoint]`
  - `latte_factor: LatteFactorOut`
  - `anomalies: list[AnomalyItemOut]`
  - `forecast: ForecastOut`

### 2.2 核心分析服务（`backend/app/services/analytics_service.py`）
提供纯服务函数（供路由及后续 Task 7 AI 服务直接复用）：
```python
def compute_monthly_analytics(
    db: Session,
    user_id: int,
    year_month: str,
    today: date | None = None,
) -> MonthlyAnalyticsOut:
```
（支持显式注入 `today` 参数，确保单元测试可确定性覆盖月初第 1～3 天、月中第 15 天与已结束历史月，不依赖运行当日的系统日历。）

算法与边界要求：
1. **数据查询与 `pandas` 聚合**：
   - 查询 `user_id` 在 `year_month` 整月及上月（`prev_year_month`）的 `Transaction` 记录，使用 `pandas.DataFrame` 做收支汇总、分类占比、`latte_factor` 与按日聚合（空表安全处理，避免 pandas 空 DataFrame `KeyError` 或 `FutureWarning`）。
   - **每日趋势补齐规则**：
     - 若 `year_month < today_ym`（历史已结束月）：补齐该月 `1 .. days_in_month` 全部日期，无支出日填 `0`；
     - 若 `year_month == today_ym`（当前进行中月）：补齐 `1 .. today.day`，无支出日填 `0`；
     - 若 `year_month > today_ym`（未来月）：返回空列表 `[]`。
2. **IQR 大额异常消费检测**：
   - 仅针对本月 `direction == "expense"` 的记录，当支出笔数 `>= 5` 时用 `numpy.percentile` 计算 `Q1 (25%)`、`Q3 (75%)`、`IQR = Q3 - Q1`，阈值 `threshold = max(10_000, int(round(Q3 + 1.5 * IQR)))`（不低于 ¥100，防止全月都是几块钱食堂餐导致 30 元也被误报为大额异常）。
   - 筛选 `amount_cents > threshold` 的账单，按 `amount_cents DESC` 排序输出，生成清晰中文 `reason`（例如 `"单笔高于本月常规消费上限（IQR 阈值 ¥185.00）"`）。支出笔数 `< 5` 返回 `[]`。
3. **月底结余预测（`scikit-learn` `Ridge` + 安全退化）**：
   - **历史已结束月**（`year_month < today_ym`）：`projected_expense_cents = total_expense_cents`，`confidence = "high" if total_expense_cents > 0 else "low"`，`note = "该月已结束，按实际总支出统计"`。
   - **未来月**（`year_month > today_ym`）：若上月有支出则 `projected = prev_expense_cents`，否则 `budget_limit_cents`，`confidence = "low"`，`note = "未来月份，基于历史/预算保守估算"`。
   - **当前进行中月**（`year_month == today_ym`）：
     - 若 `total_expense_cents == 0`：`projected_expense_cents = 0`，`projected_remaining_cents = budget_limit_cents`，`confidence = "low"`，`note = "本月暂无支出记录，导入或记账后将自动预测月底结余"`。
     - **月初/极少样本保护（Review Focus #2）**：若 `today.day <= 3` 或当月发生支出的不同天数 `< 3`：**绝不直接按 `total / day * days_in_month` 暴力放大**，也不调用 `Ridge`；改为结合参考日均做保守估算：`ref_daily = (prev_expense_cents / prev_month_days) if prev_expense_cents > 0 else (budget_limit_cents / days_in_month)`，`remaining_days = max(0, days_in_month - today.day)`，`projected = max(total_expense_cents, int(round(total_expense_cents + ref_daily * remaining_days)))`，`confidence = "low"`，`note = "月初样本较少，结合参考日均保守估算"`。
     - **正常拟合分支**（`today.day >= 4` 且消费天数 `>= 3`）：对 `1 .. today.day` 的累计每日支出曲线用 `sklearn.linear_model.Ridge(alpha=1.0)` 拟合 `X = [[1], [2], ..., [today.day]]` → `y = cumulative_cents`，预测 `X = [[days_in_month]]` 得到 `ridge_pred`；并与当前日均线性外推 `linear_pred = (total_expense_cents / today.day) * days_in_month` 做平滑融合：`blended = int(round(0.6 * ridge_pred + 0.4 * linear_pred))`；强制下界 `>= total_expense_cents`、上界防发散夹紧至 `<= max(total_expense_cents * 4, budget_limit_cents * 5)`；`confidence = "high" if today.day >= 15 else "medium"`，`note = "基于本月消费曲线 Ridge 回归与日均趋势融合预测"`。
   - 统一计算 `projected_remaining_cents = budget_limit_cents - projected_expense_cents`。

### 2.3 路由（`backend/app/api/analytics.py`）
前缀 `/api/v1/analytics`，tags=`["analytics"]`，依赖 `get_current_user`（未登录返 401）：
- `GET /api/v1/analytics/monthly`：可选查询参数 `month: str | None = Query(default=None, pattern=r"^\d{4}-(0[1-9]|1[0-2])$")`（为空时取当前 UTC 月份 `YYYY-MM`），调用 `compute_monthly_analytics` 返回 `MonthlyAnalyticsOut`。

## 3. 验收测试要求（`backend/tests/test_analytics.py`）
复用 `conftest.py`，必须覆盖：
1. 未登录访问 `/api/v1/analytics/monthly` 返 401；非法月份（如 `month=2026-13`）返 422。
2. **空月边界测试（Review Focus #2）**：新用户无任何账单请求当月分析，返回 200、`total_expense_cents == 0`、`budget_limit_cents == 150000`、`budget_status == "ok"`、`latte_factor.combined_ratio == 0.0`、`anomalies == []`、`forecast.confidence == "low"`。
3. **月初第 1～2 天退化保护测试（Review Focus #2）**：插入 2026-12-01 和 2026-12-02 两笔小额消费，显式传 `today=date(2026, 12, 2)` 调用 `compute_monthly_analytics`，验证不报错、不爆炸（`projected_expense_cents >= total_expense_cents` 且处于合理预算量级）、`forecast.confidence == "low"` 且 `len(daily_trend) == 2`。
4. **完整月度分析 + 异常检测 + Ridge 预测 + 预算预警 + 环比测试**：
   - 在上月（`2026-11`）插入稳定支出，在当月（`2026-12`，`today=date(2026, 12, 16)`）插入 15 天多分类消费（含多次 `外卖聚餐`、`奶茶零食` 与 1 笔 ¥899 `索尼耳机` 大额消费）；
   - 验证 `sum(c.amount_cents for c in category_breakdown) == total_expense_cents`、`mom_expense_delta_ratio` 计算准确、`latte_factor` 准确统计频次和金额、¥899 耳机出现在 `anomalies` 中、`forecast.projected_expense_cents >= total_expense_cents` 且 `forecast.confidence == "high"`；
   - 分别设置不同预算验证 `budget_status` 准确覆盖 `"ok"`（<80%）、`"warning"`（80%~100%）、`"exceeded"`（>100%）。
5. **与 Task 2 演示数据联动 + 跨用户隔离**：`alice` 调用 `/api/v1/demo/load` 后再调 `GET /api/v1/analytics/monthly`，验证返回非空图表与异常项；`bob` 调用同接口仍为 `total_expense_cents == 0`。

## 4. 验收命令
完成后我将运行：
`pytest backend/tests/test_auth.py backend/tests/test_demo.py backend/tests/test_bills.py backend/tests/test_analytics.py -v`
要求全部用例 PASS 且零警告。
