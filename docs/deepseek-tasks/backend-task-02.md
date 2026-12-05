# DeepSeek 编码任务单 — 后端 Task 2：一键模拟大学生演示数据生成器

你现在继续负责 **轻账校园（CampusLedger）** 的 Python 后端 **Task 2**。Task 1（配置、SQLite 10 表、JWT 认证、`conftest.py`）已通过验收。请严格复用 Task 1 的既有模型和依赖，不要修改 Task 1 的既有契约与测试。

## 1. 需要创建 / 修改的文件（根目录 `D:\python`）
1. Create: `backend/app/schemas/demo.py`
2. Create: `backend/app/services/demo_service.py`
3. Create: `backend/app/api/demo.py`
4. Modify: `backend/app/main.py`（挂载 `demo.router`）
5. Create: `backend/tests/test_demo.py`

## 2. 精确接口与数据契约

### 2.1 可复用的既有依赖与 ORM 模型
- `app.db.database.get_db`
- `app.core.security.get_current_user`（返回 `User`）
- `app.db.models` 中的 `Transaction`、`Budget`、`SplitGroup`、`SplitBill`、`SplitItem`、`SplitSettlement`
- 注意：`Transaction`、`SplitGroup`、`SplitBill` 均有 `is_demo: bool` 列；**`Budget` 表没有 `is_demo` 列**（请特别注意下方幂等与保护规则）。

### 2.2 响应 Schema（`backend/app/schemas/demo.py`）
- `DemoLoadResponse(BaseModel)`:
  - `transactions_created: int`
  - `budgets_created: int`
  - `split_groups_created: int`
  - `split_bills_created: int`
- `DemoClearResponse(BaseModel)`:
  - `transactions_deleted: int`
  - `split_groups_deleted: int`
  - `split_bills_deleted: int`

### 2.3 服务逻辑（`backend/app/services/demo_service.py`）
提供两个函数：
- `clear_demo_data(db: Session, user_id: int) -> DemoClearResponse`
  - 仅删除属于 `user_id` 且 `is_demo == True` 的数据：
    1. 统计并删除 `Transaction(user_id=user_id, is_demo=True)`；
    2. 统计将要删除的 `SplitBill` 数量（包括 `SplitBill.is_demo == True` 以及属于 `SplitGroup.is_demo == True` 下的所有 `SplitBill`）；
    3. 删除 `SplitGroup(user_id=user_id, is_demo=True)`（利用外键 CASCADE 自动清理其下 `SplitBill`/`SplitItem`/`SplitSettlement`）及任何残留的 `SplitBill(user_id=user_id, is_demo=True)`；
  - **严禁删除**当前用户 `is_demo == False` 的真实账单/真实分账组，**严禁删除** `Budget`（避免误删用户已配置的真实预算），**严禁影响其他用户**的任何数据。

- `load_demo_data(db: Session, user_id: int, reference_date: date | None = None) -> DemoLoadResponse`
  - **严格幂等**：函数开头先调用 `clear_demo_data(db, user_id)` 清理旧演示数据再重新生成，确保重复点击不会制造重复数据或触发 `uq_tx_user_source_dedup` / `uq_budget_month` 冲突。
  - **时间基准**：默认 `reference_date = datetime.now(timezone.utc).date()`，生成覆盖**近 3 个自然月（含当月，即本月、上月、上上月）**的数据；全部 `occurred_at` 使用带 UTC 时区的 `datetime(..., tzinfo=timezone.utc)`，且不超过 `reference_date` 当天 23:59。
  - **确定性模拟账单（95～115 笔，硬性要求在 90～120 笔范围内）**：
    - 使用固定种子 `random.Random(20261205 + user_id)` 保证可复现。
    - 每月月初 1 号（或当月 1 号）生成 1 笔 `direction="income"`, `category="生活费"`, `amount_cents=150000`（¥1500），并可附带 1 笔 `兼职收入` 或 `奖学金`。
    - 支出覆盖全部 8 个预设分类：`食堂正餐`、`外卖聚餐`、`奶茶零食`、`学习资料`、`日用百货`、`交通出行`、`休闲娱乐`、`其他支出`；确保 `外卖聚餐` 与 `奶茶零食` 有足够频次（方便后续拿铁因子分析展示）。
    - 在当月与上月各埋入 1 笔明显的大额异常消费（例如 `"索尼降噪蓝牙耳机"` `69900` 分、`"专业课教材与参考书套装"` 或 `"运动跑鞋"` `45900` 分），方便后续 Task 4 的 IQR 异常检测直接呈现亮点。
    - 所有演示账单设 `source="demo"`, `is_demo=True`，并生成唯一 `dedup_hash`（例如 `sha256(f"demo-{user_id}-{idx}")`）。
  - **默认月度预算**：
    - 针对这 3 个 `year_month`（格式 `"YYYY-MM"`），查询 `(user_id, year_month)` 是否已存在 `Budget`；**仅在不存在时**插入 `Budget(limit_cents=150000)`，统计实际新增条数为 `budgets_created`（这样既不会覆盖用户自定义预算，重复调用也不会报唯一约束冲突）。
  - **预置宿舍分账演示数据**：
    - 创建 1 个 `SplitGroup`：`name="308 宿舍合买"`，`members_json=json.dumps(["我", "张三", "李四", "王五"], ensure_ascii=False)`，`is_demo=True`。
    - 在该组下创建 **3 笔** `SplitBill`（`is_demo=True`, `is_settled=False`），分别由 **`"我"`、`"张三"`、`"李四"`** 垫付：
      1. 宿舍周五火锅聚餐（垫付人 `"我"`，含 3～4 个商品项，部分项非全员参与，如有人喝饮料有人不喝）
      2. 宿舍日用品超市采购（垫付人 `"张三"`，含纸巾、洗衣液、垃圾袋等全员平摊项）
      3. 周末美团外卖拼单（垫付人 `"李四"`，含正配送/打包费与负满减净优惠 `extra_fee_cents < 0`）
    - 每笔 `SplitBill` 的 `total_cents` 必须严格等于 `sum(item.price_cents for item in items) + extra_fee_cents` 且 `total_cents > 0`，并插入对应的 `SplitItem` 记录。

### 2.4 路由（`backend/app/api/demo.py`）
前缀 `/api/v1/demo`，tags=`["demo"]`，全部依赖 `get_current_user`（未登录返 401）：
- `POST /api/v1/demo/load` → 200 `DemoLoadResponse`
- `DELETE /api/v1/demo/clear` → 200 `DemoClearResponse`

## 3. 验收测试要求（`backend/tests/test_demo.py`）
复用 `conftest.py` 中的 `client`, `db_session`, `auth_headers`, `second_user_headers`，必须覆盖：
1. 未登录访问 `/api/v1/demo/load` 与 `/api/v1/demo/clear` 均返 401。
2. 首次调用 `POST /api/v1/demo/load` 返回 200：`90 <= transactions_created <= 120`、`budgets_created == 3`、`split_groups_created == 1`、`split_bills_created == 3`；查库验证覆盖全部 8 个预设支出分类、至少 1 笔收入、3 笔分账单垫付人互不相同且每笔 `total_cents == sum(items.price_cents) + extra_fee_cents`。
3. **幂等性验证**：再次调用 `POST /api/v1/demo/load`，不报 500/冲突，`transactions_created` 与首次一致、库中该用户演示账单总数未翻倍、`budgets_created == 0`（已存在预算被安全保留）。
4. **保护真实数据与跨用户隔离**：
   - 给用户 `alice` 手工插入 1 笔 `is_demo=False` 的真实 `Transaction`、1 条自定义 `Budget(limit_cents=200000)` 和 1 个 `is_demo=False` 的真实 `SplitGroup`；
   - 给用户 `bob` 加载演示数据；
   - 对 `alice` 执行 `DELETE /api/v1/demo/clear` 后，验证 `alice` 的演示数据全部归零，但 `alice` 的真实账单、自定义预算 `200000` 与真实分账组毫发无损，且 `bob` 的演示数据完全不受影响。

## 4. 验收命令
完成后我将运行：
`pytest backend/tests/test_auth.py backend/tests/test_demo.py -v`
要求全部用例 PASS 且零警告。
