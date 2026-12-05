# DeepSeek 编码任务单 — 后端 Task 3：微信/支付宝账单导入、混合智能分类、手写自定义收支与自定义分类/预算 CRUD

你现在继续负责 **轻账校园（CampusLedger）** 的 Python 后端 **Task 3**。Task 1（10 表模型与 JWT 认证）和 Task 2（演示数据）已 21/21 零警告通过验收。请严格复用既有模型和依赖，不要破坏既有接口与测试。

> **本地依赖提示**：本任务将用到 `pandas`、`openpyxl`、`scikit-learn`、`numpy`、`python-multipart`（均已在 `backend/requirements.txt` 列出，如 `.venv` 尚未安装请先安装）。

## 1. 需要创建 / 修改的文件（根目录 `D:\python`）
1. Create: `backend/app/schemas/bills.py`
2. Create: `backend/app/services/bill_parser.py`
3. Create: `backend/app/services/categorizer.py`
4. Create: `backend/app/api/bills.py`
5. Modify: `backend/app/main.py`（挂载账单、自定义分类、预算路由）
6. Create: `backend/tests/test_bills.py`

## 2. 精确接口与数据契约

### 2.1 分类常量与混合智能分类器（`backend/app/services/categorizer.py`）
以下常量与类将在 Task 4（月度洞察）和 Task 7（账单文件脱敏 AI 分析）中直接复用，请保持准确命名：
- `EXPENSE_CATEGORIES: tuple[str, ...] = ("食堂正餐", "外卖聚餐", "奶茶零食", "学习资料", "日用百货", "交通出行", "休闲娱乐", "其他支出")`
- `INCOME_CATEGORIES: tuple[str, ...] = ("生活费", "奖学金", "兼职收入", "其他收入")`
- `DEFAULT_EXPENSE_CATEGORY = "其他支出"`
- `DEFAULT_INCOME_CATEGORY = "生活费"`
- 类 `HybridCategorizer`：
  - 方法 `predict(self, merchant: str, item_desc: str, direction: str, user_rules: dict[str, str] | None = None, user_history: list[tuple[str, str]] | None = None) -> str`
  - **严格三级优先级**：
    1. **个人商户规则库（最高优先级）**：若 `user_rules` 非空，先对 `merchant.strip()` 做精确匹配（不区分大小写），未命中再对 `f"{merchant} {item_desc}"` 做不区分大小写子串匹配（长模式优先）。
    2. **校园高频关键词词典**：
       - 支出覆盖 8 类：食堂/教工餐厅/一食堂/二食堂 → `食堂正餐`；美团/饿了么/外卖/火锅/烧烤/麻辣烫/螺蛳粉/聚餐 → `外卖聚餐`；蜜雪/瑞幸/茶百道/霸王茶姬/喜茶/奶茶/咖啡/零食/冰淇淋/薯片 → `奶茶零食`；打印/复印/书店/当当/文具/教材/考研/四六级/知网 → `学习资料`；超市/屈臣氏/沃尔玛/名创/洗衣液/抽纸/牙膏/日用 → `日用百货`；地铁/公交/滴滴/哈啰/单车/高铁/12306/打车/出行 → `交通出行`；电影/Steam/KTV/羽毛球/体育馆/游戏/演出/耳机/演唱会 → `休闲娱乐`。
       - 收入覆盖 4 类：奖学金/助学金 → `奖学金`；兼职/家教/实习/稿费/工资 → `兼职收入`；生活费/父母/零花钱 → `生活费`；其余收入返回 `其他收入`（若描述为空默认 `生活费`）。
    3. **轻量机器学习兜底（支出，使用 `scikit-learn`）**：
       - 基于内置约 80 条中文校园消费标注语料构建 `Pipeline([("tfidf", TfidfVectorizer(analyzer="char_wb", ngram_range=(1, 2))), ("clf", LogisticRegression(max_iter=500))])`。
       - 无 `user_history` 时缓存基础模型（避免导入几百条账单时重复 fit）；传入 `user_history`（非空 `(text, category)` 列表）时将用户历史样本与内置语料合并拟合后再预测。若 `merchant` 与 `item_desc` 均为空直接返回 `DEFAULT_EXPENSE_CATEGORY`。

### 2.2 微信 / 支付宝 / 标准账单解析器（`backend/app/services/bill_parser.py`）
本模块将在 Task 7（AI 读取账单导出文件强脱敏）中直接复用，请保持清晰纯函数与数据类：
- `@dataclass(slots=True) class ParsedBillRow`:
  - `occurred_at: datetime`（UTC aware）
  - `direction: Literal["expense", "income"]`
  - `amount_cents: int`（严格 `> 0`，使用 `Decimal` 精确转换，禁止浮点乘 100）
  - `merchant: str`
  - `item_desc: str`
  - `note: str`
  - `external_id: str`（平台交易单号，无则 `""`）
  - `dedup_hash: str`（有 `external_id` 时为 `sha256(f"id:{external_id}")`，否则为 `sha256(f"{occurred_at.isoformat()}|{direction}|{amount_cents}|{merchant}|{item_desc}")`）
  - `raw_category_hint: str = ""`
- `@dataclass(slots=True) class BillParseResult`:
  - `detected_source: Literal["wechat", "alipay", "standard"]`
  - `header_lines: list[str]`（真实表头行之前的全部原始说明行，供 Task 7 脱敏引擎核验头部实名已剥离）
  - `records: list[ParsedBillRow]`
  - `skipped_count: int`
  - `skipped_reasons: dict[str, int]`
- 函数 `parse_bill_file(filename: str, content: bytes) -> BillParseResult`：
  - 仅允许 `.csv` 与 `.xlsx`（不区分大小写），不支持扩展名或内容损坏/找不到有效表头均抛出 `ValueError`（路由层转为 HTTP 400）。
  - CSV 按 `utf-8-sig` → `gb18030` → `gbk` 顺序探测解码；XLSX 使用 `openpyxl.load_workbook(BytesIO(content), read_only=True, data_only=True)` 读取首个工作表。
  - **动态表头定位**：逐行扫描，找到同时包含时间列（如 `交易时间`/`时间`/`occurred_at`/`date`）和金额列（如 `金额(元)`/`金额`/`amount`/`amount_cents`）的真实表头行，将表头行之前的内容存入 `header_lines`。
  - **来源自动识别**：依据 `header_lines` 及表头列名识别 `wechat`（如含 `微信支付` 或 `交易对方`+`金额(元)`+`当前状态`）、`alipay`（如含 `支付宝` 或 `交易对方`+`收/支`+`交易状态`/`交易号`）、否则 `standard`。
  - **数据清洗与跳过规则**：
    - 金额去除 `¥`、`￥`、`,`、空白符与正负号后用 `Decimal` 精确转 `int` 分（`<= 0` 或无法解析记入 `skipped_reasons["invalid_amount"]`）。
    - `收/支` 列若为 `"不计收支"`、`"中性交易"`、`"/"`、`"其他"` 或空且无法判别方向，跳过并记入 `skipped_reasons["neutral_or_non_cashflow"]`。
    - 交易状态列若包含 `"已全额退款"`、`"退款成功"`、`"交易关闭"`、`"已撤销"`，跳过并记入 `skipped_reasons["refunded_or_closed"]`。
    - 交易单号 / 商户单号 / 商户名 / 商品名需 `.strip()` 去除微信/支付宝导出常见的 `\t` 制表符与前后空格。
    - 兼容常见时间格式（`YYYY-MM-DD HH:MM:SS`、`YYYY/MM/DD HH:MM:SS`、`YYYY-MM-DD HH:MM`、`YYYY-MM-DD`、ISO8601），统一转为 `timezone.utc` aware `datetime`。

### 2.3 Pydantic DTO（`backend/app/schemas/bills.py`）
- `BillOut`：`id`, `occurred_at`, `direction`, `amount_cents`, `merchant`, `item_desc`, `category`, `note`, `source`, `is_demo`, `created_at`（`ConfigDict(from_attributes=True)`）
- `BillListResponse`：`total: int`, `items: list[BillOut]`
- `ImportResult`：`detected_source: str`, `imported_count: int`, `duplicate_count: int`, `skipped_count: int`, `skipped_reasons: dict[str, int]`
- `BillCreateRequest`（完整手写自定义收支）：
  - `occurred_at: datetime | None = None`（为空时取 `datetime.now(timezone.utc)`）
  - `direction: Literal["expense", "income"]`
  - `amount_cents: int = Field(gt=0)`
  - `item_desc: str = Field(min_length=1, max_length=256)`（去前后空格后非空，手写自定义物品/消费或收入名）
  - `merchant: str = Field(default="", max_length=128)`
  - `category: str = Field(min_length=1, max_length=64)`（支持预设或任意自定义分类名）
  - `note: str = Field(default="", max_length=512)`
- `BillPatchRequest`（所有业务字段均可选）：
  - `occurred_at: datetime | None = None`
  - `direction: Literal["expense", "income"] | None = None`
  - `amount_cents: int | None = Field(default=None, gt=0)`
  - `merchant: str | None = Field(default=None, max_length=128)`
  - `item_desc: str | None = Field(default=None, min_length=1, max_length=256)`
  - `category: str | None = Field(default=None, min_length=1, max_length=64)`
  - `note: str | None = Field(default=None, max_length=512)`
  - `remember_rule: bool = False`
  - `apply_to_history: bool = False`
- `BillPatchResponse`：`bill: BillOut`, `retroactively_updated_count: int`
- `CustomCategoryCreate`：`direction: Literal["expense", "income"]`, `name: str`（去前后空格后 1–20 字符）
- `CustomCategoryOut`：`id: int`, `direction: str`, `name: str`, `created_at: datetime`
- `CategoriesResponse`：`expense_presets: list[str]`, `income_presets: list[str]`, `custom_categories: list[CustomCategoryOut]`
- `BudgetUpsertRequest`：`year_month: str`（严格校验 `^\d{4}-(0[1-9]|1[0-2])$`）, `limit_cents: int = Field(gt=0)`
- `BudgetOut`：`year_month: str`, `limit_cents: int`, `is_default: bool`

### 2.4 路由设计（`backend/app/api/bills.py`）
全部接口依赖 `get_current_user`（未登录返 401），所有按 ID 操作严格校验 `user_id == current_user.id`（跨用户或不存在一律返 404）：
1. **`POST /api/v1/bills/import`**：接收 Multipart `file`（大小上限 10MB，超限或解析 `ValueError` 返回 HTTP 400）。用 `HybridCategorizer`（载入当前用户的 `MerchantCategoryRule` 与最近确认历史）自动分类；按 `(user_id, detected_source, dedup_hash)` 去重（既去重文件内部重复，也去重库内已存在记录，重复条数计入 `duplicate_count`）；批量落库并返回 `ImportResult`。
2. **`GET /api/v1/bills`**：查询参数 `month: str | None`（格式 `YYYY-MM`，非法返 400/422）、`category: str | None`、`direction: Literal["expense", "income"] | None`、`limit: int = Query(50, ge=1, le=200)`、`offset: int = Query(0, ge=0)`。按 `occurred_at DESC, id DESC` 排序，返回 `BillListResponse`。
3. **`POST /api/v1/bills`**：手写自定义收支，保存时 `source="manual"`、`is_demo=False`、`dedup_hash=uuid4().hex`，返回 HTTP 201 `BillOut`。
4. **`PATCH /api/v1/bills/{bill_id}`**：更新传入的非 None 字段。若 `remember_rule=True` 且最终 `merchant.strip()` 非空且 `category` 非空，则 upsert `MerchantCategoryRule(user_id, merchant_pattern=merchant.strip(), category=bill.category)`；若 `apply_to_history=True` 且最终 `merchant.strip()` 非空，则把该用户同一 `merchant` 且同 `direction` 的其他账单同步更新为 `bill.category`，统计实际受影响笔数为 `retroactively_updated_count`。返回 `BillPatchResponse`。
5. **`DELETE /api/v1/bills/{bill_id}`**：删除账单并返回 HTTP 204（无响应体）。
6. **`GET /api/v1/categories`**：返回预设 8 个支出分类、4 个收入分类及当前用户按 `id ASC` 排序的 `custom_categories`。
7. **`POST /api/v1/categories`**：若 `name` 与同方向预设分类或当前用户已有自定义分类重名，返回 HTTP 409；成功创建返回 HTTP 201 `CustomCategoryOut`。
8. **`DELETE /api/v1/categories/{category_id}`**：删除该自定义分类返 HTTP 204（**不得删除或清空已使用该分类名的历史账单**）。
9. **`GET /api/v1/budget`**：查询参数 `month: str | None = None`（为空取当前 UTC 年月 `YYYY-MM`，非法返 422）；存在记录返回 `is_default=False`，不存在返回默认 `limit_cents=150000, is_default=True`。
10. **`PUT /api/v1/budget`**：upsert `(user_id, year_month)` 的 `Budget`，返回 `BudgetOut(..., is_default=False)`。

## 3. 验收测试要求（`backend/tests/test_bills.py`）
复用 `conftest.py`，必须覆盖：
1. **真实微信 CSV 脏格式 + 二次导入防重（Review Focus #1）**：构造 UTF-8-SIG 编码、含 16 行顶部说明（含“微信昵称：测试同学”等）、带 `¥1,234.50` 逗号千分位、1 条 `"中性交易"`（不计收支）、1 条 `"已全额退款"` 的微信账单 CSV；验证只导入有效记录、`amount_cents == 123450`、`skipped_count == 2`，且**再次导入完全同一文件时 `imported_count == 0`、`duplicate_count >= 2`**。
2. **支付宝 GB18030 CSV + XLSX 导入**：验证 GB18030 编码的支付宝 CSV 无乱码正确解析商户与金额；用 `openpyxl` 内存构造一份 `.xlsx` 账单上传验证成功导入；上传 `.txt` 损坏文件返回 HTTP 400。
3. **手写自定义收支与自定义分类 CRUD**：`POST /api/v1/categories` 新建支出分类 `"手办模型"` 和收入分类 `"家教兼职"`（重名及与预设 `"食堂正餐"` 重名均返 409）；`POST /api/v1/bills` 手写自定义物品 `"高达拼装模型"` + 备注 `"宿舍拼单"` 与收入 `"周末数学家教"`；`PATCH` 修改金额与备注；`DELETE /api/v1/categories/{id}` 删除自定义分类后，历史账单依然完整可读。
4. **个人规则学习 + 历史回刷 + 后续导入自动命中**：插入两笔同商户 `"校门口神秘小店"` 账单，对第一笔 `PATCH` 改为 `"奶茶零食"` 并传 `remember_rule=True, apply_to_history=True`，验证 `retroactively_updated_count == 1` 且第二笔同步变为 `"奶茶零食"`，随后再导入一笔同商户 CSV 直接命中 `"奶茶零食"`。
5. **跨用户隔离与预算管理**：`bob` 无法修改/删除 `alice` 的账单与自定义分类（均返 404）；`GET /api/v1/budget` 默认返 `150000, is_default=True`，`PUT` 后 `GET` 返新限额且 `is_default=False`。

## 4. 验收命令
完成后我将运行：
`pytest backend/tests/test_auth.py backend/tests/test_demo.py backend/tests/test_bills.py -v`
要求全部用例 PASS 且零警告。
