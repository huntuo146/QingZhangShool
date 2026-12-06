# DeepSeek 编码任务单 — 后端 Task 6：整数分精准 AA 分账与宿舍最少转账次数清账（双粒度核销）

你现在继续负责 **轻账校园（CampusLedger）** 的 Python 后端 **Task 6**。Task 1–5 已 39/39 零警告通过验收。请严格在既有文件基础上扩展，不要破坏 Task 5 的 OCR 接口及任何既有测试。

> **【网络与国内镜像源硬性要求】**：
> 本任务纯 Python + SQLAlchemy，**不需要安装任何新依赖**。若遇到任何需要拉取依赖或镜像的情况，必须优先使用国内镜像源（`https://pypi.tuna.tsinghua.edu.cn/simple` 或 `https://mirrors.aliyun.com/pypi/simple/`）。

## 1. 需要创建 / 修改的文件（根目录 `D:\python`）
1. Modify: `backend/app/schemas/splits.py`（保留既有 `OcrItemOut`、`OcrFeeOut`、`OcrResponse`，追加分账组、分账单、还款与清账 DTO）
2. Create: `backend/app/services/split_service.py`（整数分精准分摊算法 + 实时净额聚合 + 两阶段最小现金流清账算法 + 微信群结算文案生成）
3. Modify: `backend/app/api/splits.py`（保留既有 `POST /api/v1/splits/ocr`，追加分账组/分账单/清账/还款/一键结清全部路由）
4. Create: `backend/tests/test_splits.py`

## 2. 精确接口与算法契约

### 2.1 Pydantic DTO（追加至 `backend/app/schemas/splits.py`）
- `SplitGroupCreate`:
  - `name: str = Field(min_length=1, max_length=64)`（去前后空格）
  - `members: list[str]`（去前后空格、去空串、保序去重后长度必须 `2 <= len(members) <= 20`，每名成员 1–32 字符）
- `SplitGroupOut`:
  - `id: int`, `name: str`, `members: list[str]`, `is_demo: bool`, `unsettled_bill_count: int`, `unsettled_total_cents: int`, `created_at: datetime`
- `SplitItemInput`:
  - `name: str = Field(min_length=1, max_length=128)`（去前后空格）
  - `quantity: int = Field(default=1, ge=1)`
  - `price_cents: int = Field(gt=0)`（注意：代表该商品行总价，与 Task 2 演示数据及 Task 5 OCR 保持一致）
  - `participants: list[str]`（保序去重后至少 1 人）
- `SplitItemOut`:
  - `id: int`, `name: str`, `quantity: int`, `price_cents: int`, `participants: list[str]`
- `SplitBillCreate`:
  - `title: str = Field(min_length=1, max_length=128)`（去前后空格）
  - `bill_date: date | None = None`（为空取当前 UTC 日期）
  - `payer_name: str = Field(min_length=1, max_length=64)`
  - `extra_fee_cents: int = 0`（正数为净配送/打包费，负数为净满减优惠）
  - `items: list[SplitItemInput] = Field(min_length=1)`
- `SplitBillOut`:
  - `id: int`, `group_id: int`, `title: str`, `bill_date: date`, `payer_name: str`, `extra_fee_cents: int`, `total_cents: int`, `is_settled: bool`, `is_demo: bool`, `items: list[SplitItemOut]`, `per_person_cents: dict[str, int]`, `created_at: datetime`
- `TransferItemOut`:
  - `from_member: str`, `to_member: str`, `amount_cents: int`
- `SplitSettlementCreate`:
  - `from_member: str = Field(min_length=1, max_length=64)`
  - `to_member: str = Field(min_length=1, max_length=64)`
  - `amount_cents: int = Field(gt=0)`
- `SplitSettlementOut`:
  - `id: int`, `group_id: int`, `from_member: str`, `to_member: str`, `amount_cents: int`, `is_archived: bool`, `settled_at: datetime`
- `GroupSettlementOut`:
  - `group_id: int`, `group_name: str`, `unsettled_bill_count: int`, `unsettled_total_cents: int`
  - `net_balances: dict[str, int]`（正数应收，负数应付，所有成员之和恒为 0）
  - `transfers: list[TransferItemOut]`
  - `naive_transfer_count: int`
  - `optimized_transfer_count: int`
  - `recorded_settlements: list[SplitSettlementOut]`（仅未归档还款记录，按 `settled_at ASC, id ASC`）
  - `share_text: str`（可直接粘贴进微信/QQ 群的结算文本）
- `SettleAllResponse`:
  - `bills_settled: int`, `settlements_archived: int`

### 2.2 核心精确分摊与清账算法（`backend/app/services/split_service.py`）
全部使用纯整数分运算，严禁出现浮点金额误差：

1. **`calculate_bill_shares(items: list[SplitItemInput], extra_fee_cents: int, member_order: list[str]) -> tuple[int, dict[str, int]]`**
   - 校验：所有商品的 `participants` 均须非空且属于 `member_order`（否则抛 `ValueError`）。
   - **单品整数分平摊**：按 `member_order` 的确定性顺序对每个商品的去重 `participants` 排序；`base, rem = divmod(item.price_cents, len(ps))`，前 `rem` 人多得 1 分，累计得到每人商品小计 `subtotal[m]`。
   - **总额校验**：`items_sum = sum(subtotal.values())`，`total_cents = items_sum + extra_fee_cents`；若 `total_cents <= 0`，抛出 `ValueError("扣除优惠后的实付总金额必须大于 0")`。
   - **附加费/满减优惠按比例精确分摊（最大余额法 Largest Remainder Method）**：
     - 当 `extra_fee_cents != 0` 时，仅在 `subtotal[m] > 0` 的活跃参与成员间按 `subtotal[m] / items_sum` 比例分配；
     - 令 `sign = 1 if extra_fee_cents > 0 else -1`、`abs_extra = abs(extra_fee_cents)`：
       - 对每位活跃成员 `m` 计算 `q, r = divmod(abs_extra * subtotal[m], items_sum)`；
       - 剩余 `rem = abs_extra - sum(q)` 按 `(-r, member_order.index(m))` 确定性排序各加 1 分；
       - 最终 `per_person[m] = subtotal[m] + sign * allocated[m]`。
   - 返回 `(total_cents, {m: per_person.get(m, 0) for m in member_order})`，必须满足 `sum(per_person.values()) == total_cents` 且每人分摊均 `>= 0`。

2. **`compute_min_transfers(net_balances: dict[str, int], member_order: list[str] | None = None) -> list[TransferItemOut]`**
   - 校验 `sum(net_balances.values()) == 0`（不满足抛 `ValueError`）。
   - 忽略余额为 0 的成员；构造确定性顺位映射 `order_index`。
   - **第一阶段（精确互为相反数直消）**：在欠款人（`< 0`）与收款人（`> 0`）中，若存在金额完全相等的配对（`debt == credit`），按确定性顺序优先两两直接抵消并输出 `TransferItemOut`，减少无谓拆单。
   - **第二阶段（贪心最大欠款与最大收款配对）**：循环选取当前最大欠款人（金额降序，同额按顺位）与最大收款人（金额降序，同额按顺位），转账 `amount = min(debt, credit)` 并更新余额，直至全部清零。
   - 保证总笔数 `<= max(0, active_members - 1)`，且所有转账执行后可将 `net_balances` 精确归零。

3. **`compute_group_settlement(db: Session, user_id: int, group: SplitGroup) -> GroupSettlementOut`**
   - 读取该组全部 `is_settled == False` 的 `SplitBill` 及对应 `SplitItem`，初始化 `net_balances = {m: 0 for m in members}`：
     - 每笔未结清账单调用 `calculate_bill_shares`：`net_balances[bill.payer_name] += total_cents`，每人 `net_balances[m] -= share`；
     - 统计原始逐笔转账次数 `naive_transfer_count`：每笔账单中 `m != bill.payer_name and share > 0` 计 1 笔。
   - 扣除该组全部 `is_archived == False` 的 `SplitSettlement` 还款记录：
     - `net_balances[s.from_member] += s.amount_cents`
     - `net_balances[s.to_member] -= s.amount_cents`
   - 调用 `compute_min_transfers(net_balances, member_order=members)` 得到 `transfers` 与 `optimized_transfer_count = len(transfers)`。
   - 生成清晰的微信/QQ 群 `share_text`（含组名、未结清笔数与总额、优化前后笔数对比、每条 `• A → B：¥xx.xx`；若 `transfers` 为空则提示“本期已全部结清”）。

### 2.3 路由设计（追加至 `backend/app/api/splits.py`）
全部依赖 `get_current_user`（未登录返 401），跨用户或资源不存在一律返 404：
1. `GET /api/v1/splits/groups` → `list[SplitGroupOut]`（按 `id DESC` 排序，附带实时未结清账单笔数与金额汇总）
2. `POST /api/v1/splits/groups` → 201 `SplitGroupOut`
3. `DELETE /api/v1/splits/groups/{group_id}` → 204（依赖外键级联清理账单、明细与还款记录）
4. `GET /api/v1/splits/groups/{group_id}/bills` → `list[SplitBillOut]`（按 `bill_date DESC, id DESC`，每笔带 `items` 与服务端计算的 `per_person_cents`）
5. `POST /api/v1/splits/groups/{group_id}/bills` → 校验 `payer_name` 和每个 item 的 `participants` 均属于该组成员、且扣除优惠后 `total_cents > 0`（非法返 400）；写入 `SplitBill` 与 `SplitItem`，返 201 `SplitBillOut`
6. `DELETE /api/v1/splits/bills/{bill_id}` → 204
7. `GET /api/v1/splits/groups/{group_id}/settlement` → 200 `GroupSettlementOut`
8. `POST /api/v1/splits/groups/{group_id}/settlements` → 校验 `from_member`、`to_member` 均为组成员且 `from_member != to_member`（非法返 400），写入 `SplitSettlement(is_archived=False)`，返 201 `SplitSettlementOut`
9. `DELETE /api/v1/splits/settlements/{settlement_id}` → 删除未归档还款记录（撤销误点，归档记录不可撤销返 400，跨用户/不存在返 404），返 204
10. `POST /api/v1/splits/groups/{group_id}/settle-all` → 将该组未结清 `SplitBill` 置 `is_settled=True`、未归档 `SplitSettlement` 置 `is_archived=True`，返 200 `SettleAllResponse`

## 3. 验收测试要求（`backend/tests/test_splits.py`）
复用 `conftest.py`，必须覆盖（含 Review Focus #4）：
1. 未登录访问分账接口均返 401；跨用户（`bob` 访问 `alice` 的 group/bill/settlement）均返 404。
2. **整数分余数守恒 + 负满减优惠按比例分摊（Review Focus #4）**：
   - 商品 ¥10.00（1000 分）由 `["我", "张三", "李四"]` 三人平摊并叠加 `extra_fee_cents = -200`（满减 2 元），验证 `total_cents == 800`、`sum(per_person_cents.values()) == 800` 且单人分摊彼此差额 ≤ 1 分；
   - 测试非等额商品 + 外卖配送费/满减优惠按比例分配严格守恒；
   - 测试 `extra_fee_cents` 导致实付 `<= 0` 或垫付人/参与人不在组成员内时返回 HTTP 400。
3. **两阶段最少转账算法 + 单笔还款核销 + 后续再录新账单重算 + 撤销与整组结清（Review Focus #4）**：
   - 同一分账组录 3 笔不同垫付人账单，验证 `optimized_transfer_count < naive_transfer_count`、`sum(net_balances.values()) == 0`、`share_text` 包含清晰转账指引；
   - 针对第一条优化转账调用 `POST /settlements` 标记已还，再新增第 4 笔账单，验证再次调用 `GET /settlement` 时净额正确扣除已还金额、`sum(net_balances.values()) == 0` 且剩余转账精确清零所有欠款；
   - 调用 `DELETE /settlements/{id}` 撤销还款后净额准确还原；
   - 调用 `POST /settle-all` 后，再次调用 `GET /settlement` 返回 `transfers == []`、`unsettled_bill_count == 0`。
4. **与 Task 2 演示数据联动验证**：调用 `POST /api/v1/demo/load` 后查询 `/api/v1/splits/groups` 和该组 `/settlement`，验证自动识别 `"308 宿舍合买"`（3 笔未结清账单）、`naive_transfer_count == 9`、`optimized_transfer_count <= 3`。

## 4. 验收命令
完成后我将运行：
`pytest backend/tests/ -v`
要求全部用例 PASS 且零警告。
