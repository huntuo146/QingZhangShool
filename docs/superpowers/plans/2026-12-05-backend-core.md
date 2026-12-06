# 轻账校园（CampusLedger）Python 后端与部署实施计划

> **协作模式说明（方式 A）**：由架构与审查官按本计划逐 Task 向编码方（DeepSeek）下发任务单，代码落地到 `D:\python` 后由审查官执行代码审查、`pytest` 自动化测试与验收。每一步使用勾选框（`- [ ]`）追踪进度。

**Goal:** 在 `D:\python\backend` 构建完整、经过 `pytest` 验证的 Python 3.12 FastAPI 核心服务，覆盖轻量认证、模拟大学生演示数据、微信/支付宝账单清洗与智能分类、月度消费洞察与结余预测、低内存双模式（纸质小票 + 美团/饿了么外卖截图）OCR、精确 AA 分账与最少转账清账、可自定义 AI 消费顾问（含 SSRF 防护与脱敏），并配套面向阿里云 2C2G 宝塔面板的 Docker 部署与 GitHub Actions CI。

**Architecture:** 采用 `FastAPI + SQLAlchemy 2.0 (SQLite) + Pydantic v2` 分层架构，所有业务数据通过 `user_id` 严格隔离，所有金额统一以整数分（`int`）计算存储。重内存的 RapidOCR + OpenCV 推理通过 `asyncio.Semaphore(1)` 串行化并在独立短生命周期子进程中执行，用完立即释放内存以保护同机 2C2G 宝塔网站；版面解析与分账/统计算法均为纯 Python 可单测模块。

**Tech Stack:** Python 3.12, FastAPI, Uvicorn, SQLAlchemy 2.0, SQLite, Pydantic v2, PyJWT, pandas, openpyxl, scikit-learn, numpy, opencv-python-headless, rapidocr-onnxruntime, httpx, pytest, Docker Compose, GitHub Actions.

**Spec:** `D:\python\docs\superpowers\specs\2026-12-05-campus-ledger-design.md`

---

## Global Constraints

- 所有代码与配置文件置于 `D:\python`，后端位于 `D:\python\backend`。
- 运行环境为 Python 3.12（本地 Windows 开发测试，线上部署目标为阿里云广州 2C2G x86_64 Linux + 宝塔面板 + Docker）。
- 密码哈希使用 Python 标准库 `hashlib.pbkdf2_hmac("sha256", ...)`（200,000 次迭代 + 16 字节随机盐 + `hmac.compare_digest`），禁止使用在 Python 3.12 上存在兼容问题的 `passlib`。
- 所有金额存储、入参、计算与返回字段统一采用整数分（`*_cents: int`），严禁浮点金额计算。
- 预设 8 个支出分类固定为：`食堂正餐`、`外卖聚餐`、`奶茶零食`、`学习资料`、`日用百货`、`交通出行`、`休闲娱乐`、`其他支出`，预设 4 个收入分类固定为：`生活费`、`奖学金`、`兼职收入`、`其他收入`；同时允许用户通过 `custom_categories` 表自由增删自定义支出/收入分类。
- 用户自定义 AI 模型的 `api_key` 严禁写入 SQLite 数据库，严禁出现在任何日志、异常堆栈或 HTTP 响应体中。
- 生产环境默认开启 SSRF 防护（`ALLOW_PRIVATE_AI_ENDPOINTS=false`），拒绝访问回环、私网及云元数据地址（含 `169.254.169.254`）。
- 2C2G 宝塔服务器保护：Docker 仅监听 `127.0.0.1:8000`、单 Uvicorn Worker、容器硬性内存上限 `800m`、OCR 串行执行且按需子进程释放内存。

## Review Focus

1. **真实中文账单脏格式**：GB18030/GBK 编码、顶部含十余行统计说明、带 `¥1,234.50` 逗号货币符、含“不计收支/中性交易”及重复导入同一文件 → 必须无乱码解析、跳过中性记录且二次导入新增数为 0（由 Task 3 测试锁定）。
2. **月初极少数据或空月分析**：当月仅过去 1～3 天或全月 0 笔消费时调用月度分析接口 → 不得出现除零错误或 `scikit-learn` 回归样本不足异常，必须退化为安全估算并返回 `forecast.confidence == "low"`（由 Task 4 测试锁定）。
3. **低内存 OCR 异常与并发边界**：并发上传两张图片、或上传损坏/非图片字节流 → 信号量保证串行执行、损坏文件返回 HTTP 400 且不残留临时文件、子进程超时安全中止（由 Task 5 测试锁定）。
4. **分账余数守恒与部分还款重算**：除不尽金额（如 1000 分 3 人分）叠加负满减优惠，且组内已有部分单笔 `split_settlements` 还款后再新增分账单 → `sum(per_person) == total_cents`、`sum(net_balance) == 0`，优化转账总额严格匹配剩余欠款（由 Task 6 测试锁定）。
5. **SSRF 注入、密钥不泄漏与导出文件强脱敏零泄密**：向 AI 接口传入 `http://127.0.0.1:8888/v1`、`http://169.254.169.254/latest/meta-data/` 或非法 `api_key` → 生产模式立即拦截返回 400，且响应体与日志均不包含 `api_key` 明文；上传含微信实名、手机号、身份证号、18 位交易单号、银行卡号及“转账-张三”的导出账单调用文件 AI 分析 → 发给 LLM 的载荷中上述敏感原文出现次数必须严格为 0（由 Task 7 测试锁定）。

---

## File Structure Map

```
D:\python\
├── backend/
│   ├── requirements.txt
│   ├── Dockerfile
│   ├── app/
│   │   ├── __init__.py
│   │   ├── main.py                      # FastAPI 实例、/health、路由挂载
│   │   ├── core/
│   │   │   ├── config.py                # 环境变量配置与持久化 JWT 密钥
│   │   │   └── security.py              # pbkdf2 哈希、JWT 签发校验、get_current_user
│   │   ├── db/
│   │   │   ├── database.py              # SQLite Engine、Session、init_db、get_db
│   │   │   └── models.py                # 10 张 ORM 数据表（含 custom_categories）
│   │   ├── schemas/
│   │   │   ├── auth.py                  # 注册/登录/用户信息 DTO
│   │   │   ├── bills.py                 # 账单导入/列表/编辑/预算 DTO
│   │   │   ├── analytics.py             # 月度洞察/预测/拿铁因子 DTO
│   │   │   ├── splits.py                # OCR/分账组/分账单/清账与还款 DTO
│   │   │   └── ai.py                    # AI 测试/分析请求/报告 DTO
│   │   ├── services/
│   │   │   ├── demo_service.py          # 幂等模拟大学生账单与宿舍分账生成器
│   │   │   ├── bill_parser.py           # 微信/支付宝/标准 CSV & XLSX 解析清洗去重
│   │   │   ├── categorizer.py           # 个人规则 + 校园词典 + sklearn TF-IDF 混合分类
│   │   │   ├── analytics_service.py     # pandas 统计 + 拿铁因子 + Ridge 结余预测 + IQR 异常
│   │   │   ├── ocr_worker.py            # 低内存独立子进程：OpenCV + RapidOCR 输出文本框 JSON
│   │   │   ├── ocr_parser.py            # 纯 Python 双模式版面解析（纸质小票 + 外卖截图）
│   │   │   ├── ocr_service.py           # Semaphore(1) 并发控制 + 图片校验压缩 + 子进程调度
│   │   │   ├── split_service.py         # 整数分精准分摊 + 实时净额 + 最少转账清账算法
│   │   │   ├── bill_desensitizer.py     # 账单导出文件强脱敏引擎（实名/单号/手机/证件/转账名）
│   │   │   └── ai_service.py            # SSRF 防护 + 脱敏摘要/文件分析 + OpenAI 兼容调用 + 离线简报
│   │   └── api/
│   │       ├── auth.py                  # /api/v1/auth/*
│   │       ├── demo.py                  # /api/v1/demo/*
│   │       ├── bills.py                 # /api/v1/bills/* & /api/v1/budget
│   │       ├── analytics.py             # /api/v1/analytics/monthly
│   │       ├── splits.py                # /api/v1/splits/*
│   │       └── ai.py                    # /api/v1/ai/*
│   └── tests/
│       ├── conftest.py                  # 临时 SQLite TestClient 与已登录用户 fixture
│       ├── test_auth.py
│       ├── test_demo.py
│       ├── test_bills.py
│       ├── test_analytics.py
│       ├── test_ocr.py
│       ├── test_splits.py
│       └── test_ai.py
├── docker-compose.yml                   # 阿里云 2C2G 宝塔生产部署编排
├── docs/deploy-baota.md                 # 宝塔 Nginx HTTPS 反代 + 2GB Swap 配置指南
└── .github/workflows/backend-ci.yml     # Python 3.12 自动跑 pytest
```

---

### Task 1: 后端工程骨架、SQLite 10 表模型与轻量 JWT 认证

**Files:**
- Create: `backend/requirements.txt`
- Create: `backend/app/__init__.py`, `backend/app/main.py`
- Create: `backend/app/core/config.py`, `backend/app/core/security.py`
- Create: `backend/app/db/database.py`, `backend/app/db/models.py`
- Create: `backend/app/schemas/auth.py`, `backend/app/api/auth.py`
- Test: `backend/tests/conftest.py`, `backend/tests/test_auth.py`

**Interfaces:**
- Consumes: 无（首任务）
- Produces:
  - `get_settings() -> Settings`（字段：`db_path`, `jwt_secret_key`, `jwt_expire_days=7`, `allow_private_ai_endpoints=False`, `ocr_max_image_edge=1280`, `ocr_subprocess_timeout_sec=25`）
  - `Base`, `init_db(engine=None)`, `get_db()` 及 10 个 ORM 类：`User`, `Transaction`（含 `note` 字段）, `CustomCategory`, `MerchantCategoryRule`, `Budget`, `SplitGroup`, `SplitBill`, `SplitItem`, `SplitSettlement`, `AIReport`（含 `source_type`, `redaction_stats_json`）
  - `get_current_user(token, db) -> User`（无效/缺失 token 统一抛 HTTP 401）
  - 路由：`GET /health` → `{"status": "ok", "version": "1.0.0"}`；`POST /api/v1/auth/register`（入参 `username` 3-32 字符、`password` ≥6 字符，重名返 409，成功返 201 `TokenResponse`）；`POST /api/v1/auth/login`（返 `TokenResponse{access_token, token_type, user}`）；`GET /api/v1/auth/me`（返 `UserOut{id, username, created_at}`）
  - `tests/conftest.py` 提供 `client`、`db_session`、`auth_headers`、`second_user_headers` 供后续全部任务复用

- [x] **Step 1: 编写认证与健康检查测试 `backend/tests/conftest.py` 与 `backend/tests/test_auth.py`**

测试须覆盖：
```python
def test_health_returns_ok(client):
    res = client.get("/health")
    assert res.status_code == 200
    assert res.json()["status"] == "ok"

def test_register_login_and_me_flow(client):
    r1 = client.post("/api/v1/auth/register", json={"username": "alice", "password": "secret123"})
    assert r1.status_code == 201
    token = r1.json()["access_token"]
    assert r1.json()["user"]["username"] == "alice"
    # 重名注册返回 409
    r_dup = client.post("/api/v1/auth/register", json={"username": "alice", "password": "secret123"})
    assert r_dup.status_code == 409
    # 错密码登录返回 401
    r_bad = client.post("/api/v1/auth/login", json={"username": "alice", "password": "wrong"})
    assert r_bad.status_code == 401
    # 携带 Bearer token 访问 /me 成功，无 token 返回 401
    assert client.get("/api/v1/auth/me", headers={"Authorization": f"Bearer {token}"}).status_code == 200
    assert client.get("/api/v1/auth/me").status_code == 401
```

- [x] **Step 2: 运行测试确认初始失败**

Run: `pytest backend/tests/test_auth.py -v`
Expected: FAIL（模块或路由尚未实现）

- [x] **Step 3: 创建 `requirements.txt`、核心配置、安全模块、10 张 SQLite ORM 表、认证路由与 `main.py`**

关键要求：
- `config.py`：若未设置 `JWT_SECRET_KEY` 环境变量，自动生成 32 字节随机十六进制密钥并持久化至 `<db_dir>/.jwt_secret`，避免重启后历史 Token 失效。
- `database.py`：启用 SQLite `PRAGMA foreign_keys=ON`（通过 SQLAlchemy `connect` 事件），并允许测试通过环境变量或 `dependency_overrides` 指向临时 SQLite 文件。
- `models.py`：严格按设计文档 §7 定义 10 张表及唯一约束（含 `Transaction.note`、`CustomCategory` 与 `AIReport.source_type` / `redaction_stats_json`），金额列均为 `Integer`（`*_cents`），外键设置级联删除（`SplitGroup` → `SplitBill`/`SplitSettlement`，`SplitBill` → `SplitItem`）。
- `security.py`：用 `hashlib.pbkdf2_hmac("sha256", ...)` 实现密码加盐哈希与校验，PyJWT（`HS256`）签发/校验 Token。

- [x] **Step 4: 运行测试验证通过**

Run: `pytest backend/tests/test_auth.py -v`
Expected: PASS（全部通过）

- [x] **Step 5: 提交代码**

```bash
git add backend/
git commit -m "feat(backend): scaffold FastAPI app, SQLite schema, and JWT auth"
```

---

### Task 2: 一键模拟大学生演示数据生成器（幂等且用户隔离）

**Files:**
- Create: `backend/app/services/demo_service.py`, `backend/app/api/demo.py`
- Modify: `backend/app/main.py`（挂载 `demo` 路由）
- Test: `backend/tests/test_demo.py`

**Interfaces:**
- Consumes: Task 1 的 `get_db`, `get_current_user`, ORM 模型 `Transaction`, `Budget`, `SplitGroup`, `SplitBill`, `SplitItem`, `SplitSettlement`
- Produces:
  - `load_demo_data(db: Session, user_id: int) -> dict`（返回 `{"transactions_created": int, "budgets_created": int, "split_groups_created": int, "split_bills_created": int}`）
  - `clear_demo_data(db: Session, user_id: int) -> dict`（仅清理当前用户 `is_demo=True` 数据，绝不删除该用户真实导入数据）
  - 路由：`POST /api/v1/demo/load`、`DELETE /api/v1/demo/clear`（均需登录）

- [x] **Step 1: 编写演示数据幂等性与隔离测试 `backend/tests/test_demo.py`**

测试须覆盖：
```python
def test_demo_load_is_idempotent_and_preserves_real_data(client, auth_headers, second_user_headers, db_session):
    # 加载一次，应生成近 3 个月 90-120 笔账单、至少 1 个预算、1 个“308 宿舍”分账组含 3 笔不同垫付人分账单
    r1 = client.post("/api/v1/demo/load", headers=auth_headers)
    assert r1.status_code == 200
    assert 90 <= r1.json()["transactions_created"] <= 120
    assert r1.json()["split_groups_created"] == 1
    assert r1.json()["split_bills_created"] == 3
    # 重复加载不会翻倍；清除演示数据不影响另一用户的数据或当前用户的 is_demo=False 数据
    r2 = client.post("/api/v1/demo/load", headers=auth_headers)
    assert r2.status_code == 200
    assert r2.json()["transactions_created"] == r1.json()["transactions_created"]
    r_clear = client.delete("/api/v1/demo/clear", headers=auth_headers)
    assert r_clear.status_code == 200
```

- [x] **Step 2: 运行测试确认失败**

Run: `pytest backend/tests/test_demo.py -v`
Expected: FAIL（路由 404）

- [x] **Step 3: 实现 `demo_service.py` 与 `api/demo.py` 并挂载到 `main.py`**

关键要求：
- 固定随机种子（基于 `user_id`）生成近 3 个月（含当前自然月）贴近大学生的模拟数据：覆盖 8 个预设分类 + 每月月初生活费入账 `150000` 分，含外卖/奶茶高频记录和 1～2 笔显著大额消费（供后续异常检测与拿铁因子模块直接呈现效果）。
- 生成“308 宿舍合买”分账组（成员 `["我", "张三", "李四", "王五"]`），含 3 笔不同垫付人（`我`、`张三`、`李四`）的聚餐与日用品分账单，确保未优化前存在多向互欠、清账后明显减少转账笔数。
- `load_demo_data` 开头先调用 `clear_demo_data` 保证严格幂等。

- [x] **Step 4: 运行测试验证通过**

Run: `pytest backend/tests/test_demo.py -v`
Expected: PASS

- [x] **Step 5: 提交代码**

```bash
git add backend/app/services/demo_service.py backend/app/api/demo.py backend/app/main.py backend/tests/test_demo.py
git commit -m "feat(backend): add idempotent college demo data loader"
```

---

### Task 3: 微信/支付宝账单导入清洗、混合智能分类、手写自定义收支与自定义分类 CRUD

**Files:**
- Create: `backend/app/schemas/bills.py`
- Create: `backend/app/services/bill_parser.py`
- Create: `backend/app/services/categorizer.py`
- Create: `backend/app/api/bills.py`
- Modify: `backend/app/main.py`
- Test: `backend/tests/test_bills.py`

**Interfaces:**
- Consumes: Task 1 的 `get_db`, `get_current_user`, `Transaction`, `CustomCategory`, `MerchantCategoryRule`, `Budget`
- Produces:
  - `EXPENSE_CATEGORIES: tuple[str, ...]`（固定 8 个预设支出分类）与 `INCOME_CATEGORIES: tuple[str, ...]`（`("生活费", "奖学金", "兼职收入", "其他收入")`，自动解析收入默认 `"生活费"`）
  - `parse_bill_file(filename: str, content: bytes) -> BillParseResult`（含 `records: list[ParsedBillRow]`, `skipped_count: int`, `skipped_reasons: dict[str, int]`, `detected_source: str`, `header_lines: list[str]`）
  - `HybridCategorizer.predict(merchant: str, item_desc: str, direction: str, user_rules: dict[str, str], user_history: list[tuple[str, str]]) -> str`
  - 路由：
    - `POST /api/v1/bills/import`（Multipart `file`，返回 `ImportResult{detected_source, imported_count, duplicate_count, skipped_count, skipped_reasons}`）
    - `GET /api/v1/bills`（查询参数 `month=YYYY-MM`, `category`, `direction`, `limit=50`, `offset=0`，返回 `BillListResponse{total, items}`）
    - `POST /api/v1/bills`（手写自定义记账：支持 `occurred_at`, `direction` (`expense`/`income`), `amount_cents > 0`, `item_desc` 自定义物品/收支名, 可选 `merchant`, `category` 支持预设或自定义分类, 可选 `note` 备注，返 201 `BillOut`）
    - `PATCH /api/v1/bills/{bill_id}`（支持改 `occurred_at`/`direction`/`amount_cents`/`merchant`/`item_desc`/`category`/`note` 及布尔参数 `remember_rule: bool = False`、`apply_to_history: bool = False`，返回 `BillPatchResponse{bill: BillOut, retroactively_updated_count: int}`）
    - `DELETE /api/v1/bills/{bill_id}`（返 204，跨用户返 404）
    - `GET /api/v1/categories`（返回 `{expense_presets, income_presets, custom_categories: [{id, direction, name}]}`）、`POST /api/v1/categories`（新建自定义收支分类，重名返 409，成功返 201）、`DELETE /api/v1/categories/{category_id}`（返 204）
    - `GET /api/v1/budget?month=YYYY-MM`（无记录返回默认 `limit_cents=150000, is_default=True`）、`PUT /api/v1/budget`（入参 `year_month`, `limit_cents > 0`）

- [x] **Step 1: 编写账单解析、手写自定义收支/分类与规则学习测试 `backend/tests/test_bills.py`**

测试须覆盖（含 Review Focus #1）：
- **WeChat CSV 测试**：构造带 16 行顶部说明、含 `¥1,234.50` 与 `¥18.50`、含一条“中性交易/不计收支”与一条“已全额退款”的 UTF-8-SIG 微信账单 CSV，验证仅导入有效收支记录、金额准确转为整数分（`123450`、`1850`），且**再次导入同一文件时 `imported_count == 0`、`duplicate_count > 0`**。
- **Alipay GB18030 CSV 测试**：将真实结构的支付宝账单以 `gb18030` 编码字节上传，验证无乱码解析商户名与分类。
- **手写自定义收支与自定义分类测试**：通过 `POST /api/v1/categories` 新建支出分类 `"手办模型"` 和收入分类 `"家教兼职"`（重复创建返 409），用 `POST /api/v1/bills` 手写自定义支出物品 `"高达拼装模型"` + 备注 `"宿舍拼单"` 与自定义收入 `"周末数学家教"`，再通过 `PATCH` 修改金额与备注、通过 `DELETE` 删除自定义分类后验证历史账单仍可正常读取。
- **规则记忆与历史回刷测试**：两笔同商户“校门口小卖部”账单先自动分类，对第一笔调用 `PATCH` 改为 `奶茶零食` 并传 `remember_rule=True, apply_to_history=True`，验证第二笔历史账单同步更新，且随后新导入同商户账单直接命中个人规则 `奶茶零食`。
- **用户隔离与预算测试**：用户 B 无法读取/修改/删除用户 A 的账单与自定义分类（返 404）；`PUT /api/v1/budget` 持久化后 `GET` 返回新限额。

- [x] **Step 2: 运行测试确认失败**

Run: `pytest backend/tests/test_bills.py -v`
Expected: FAIL

- [x] **Step 3: 实现 `bill_parser.py`、`categorizer.py`、`schemas/bills.py` 与 `api/bills.py`**

关键要求：
- `bill_parser.py`：支持 `.csv` 与 `.xlsx`（`openpyxl` 读取）。CSV 按 `utf-8-sig` → `gb18030` → `gbk` 顺序解码；逐行扫描定位同时包含时间列（如 `交易时间`）和金额列（如 `金额`）的真实表头行；识别微信/支付宝/标准模板；忽略“不计收支/中性交易/已全额退款”；生成 `dedup_hash`（有平台单号用单号哈希，否则用 `occurred_at|direction|amount_cents|merchant|item_desc` 做 SHA-256）。
- `categorizer.py`：严格按三级优先级执行：① `merchant_category_rules` 精确/子串匹配 → ② 校园场景关键词词典 → ③ `scikit-learn` `TfidfVectorizer(analyzer="char_wb", ngram_range=(1, 2))` + `LogisticRegression`（使用内置约 80 条中文校园标注样本 + 用户历史标注实时/缓存训练）。

- [x] **Step 4: 运行测试验证通过**

Run: `pytest backend/tests/test_bills.py -v`
Expected: PASS

- [x] **Step 5: 提交代码**

```bash
git add backend/app/schemas/bills.py backend/app/services/bill_parser.py backend/app/services/categorizer.py backend/app/api/bills.py backend/app/main.py backend/tests/test_bills.py
git commit -m "feat(backend): add WeChat/Alipay bill import, hybrid categorizer, and budget CRUD"
```

---

### Task 4: 月度消费洞察、拿铁因子、异常检测与月底结余预测

**Files:**
- Create: `backend/app/schemas/analytics.py`
- Create: `backend/app/services/analytics_service.py`
- Create: `backend/app/api/analytics.py`
- Modify: `backend/app/main.py`
- Test: `backend/tests/test_analytics.py`

**Interfaces:**
- Consumes: Task 1 的 `Transaction`, `Budget`，Task 3 的 `EXPENSE_CATEGORIES`
- Produces:
  - `compute_monthly_analytics(db: Session, user_id: int, year_month: str, today: date | None = None) -> MonthlyAnalyticsOut`（纯服务函数，Task 7 的 AI 顾问直接复用其输出作为结构化数据底座）
  - `MonthlyAnalyticsOut` 字段：`year_month`, `total_expense_cents`, `total_income_cents`, `net_balance_cents`, `budget_limit_cents`, `budget_used_ratio`, `budget_status` (`"ok" | "warning" | "exceeded"`), `mom_expense_delta_ratio` (`float | None`), `category_breakdown: list[{category, amount_cents, ratio, count}]`, `daily_trend: list[{date, amount_cents}]`, `latte_factor: {takeout_count, takeout_cents, drink_snack_count, drink_snack_cents, combined_ratio}`, `anomalies: list[{bill_id, occurred_at, merchant, category, amount_cents, reason}]`, `forecast: {projected_expense_cents, projected_remaining_cents, confidence: "high" | "medium" | "low", note: str}`
  - 路由：`GET /api/v1/analytics/monthly?month=YYYY-MM`（默认当前自然月）

- [x] **Step 1: 编写月度统计、预测与边界测试 `backend/tests/test_analytics.py`**

测试须覆盖（含 Review Focus #2）：
- **空月边界测试**：新用户无任何账单请求 `GET /api/v1/analytics/monthly?month=2026-12`，必须返回 200、`total_expense_cents == 0`、`budget_status == "ok"`、`forecast.confidence == "low"`，绝不报错。
- **月初 1～3 天退化测试**：仅在 12 月 1～2 日各有 1 笔消费且 `today=date(2026, 12, 2)` 调用 `compute_monthly_analytics`，验证不会触发除零或极端爆炸预测值，且 `forecast.confidence == "low"`。
- **完整月度分析测试**：加载模拟数据或插入 15 天消费 + 1 笔 ¥899 大额耳机消费 + 预算 ¥1000，验证 `category_breakdown` 之和等于 `total_expense_cents`、`latte_factor` 准确统计外卖与奶茶频次金额、大额耳机出现在 `anomalies` 中、预算超 80%/100% 时 `budget_status` 分别准确为 `"warning"` / `"exceeded"`，以及 `projected_expense_cents >= total_expense_cents`。

- [x] **Step 2: 运行测试确认失败**

Run: `pytest backend/tests/test_analytics.py -v`
Expected: FAIL

- [x] **Step 3: 实现 `analytics_service.py`、`schemas/analytics.py` 与 `api/analytics.py`**

关键要求：
- 用 `pandas.DataFrame` 完成月度聚合、分类占比、按日补齐 0 值序列与环比计算。
- 结余预测：若查询历史整月，`projected_expense_cents = total_expense_cents`（`confidence="high"`）；若查询当前进行中月份且已过天数 ≥ 4 且消费天数 ≥ 3，使用 `scikit-learn` `Ridge(alpha=1.0)` 对累计每日支出曲线拟合月底值并与加权日均消费做平滑混合（且下界不低于已花费金额）；否则退化为基于上月日均或月预算日均的保守估算（`confidence="low"`）。
- 异常检测：支出笔数 ≥ 5 时使用 `Q3 + 1.5 * IQR`（且金额不低于 10000 分即 ¥100）标记单笔大额异常。

- [x] **Step 4: 运行测试验证通过**

Run: `pytest backend/tests/test_analytics.py -v`
Expected: PASS

- [x] **Step 5: 提交代码**

```bash
git add backend/app/schemas/analytics.py backend/app/services/analytics_service.py backend/app/api/analytics.py backend/app/main.py backend/tests/test_analytics.py
git commit -m "feat(backend): add monthly analytics, anomaly detection, and Ridge forecast"
```

---

### Task 5: 低内存双模式 OCR 引擎（纸质热敏小票 + 美团/饿了么外卖截图）

**Files:**
- Create: `backend/app/schemas/splits.py`（先含 OCR 响应模型，Task 6 补充其余分账模型）
- Create: `backend/app/services/ocr_parser.py`
- Create: `backend/app/services/ocr_worker.py`
- Create: `backend/app/services/ocr_service.py`
- Create: `backend/app/api/splits.py`（先实现 `POST /api/v1/splits/ocr`）
- Modify: `backend/app/main.py`
- Test: `backend/tests/test_ocr.py`

**Interfaces:**
- Consumes: Task 1 的 `get_settings`, `get_current_user`
- Produces:
  - `OcrTextBox(text: str, box: list[list[float]], score: float)`
  - `parse_ocr_boxes(boxes: list[OcrTextBox], img_w: int, img_h: int, mode: Literal["auto", "receipt", "takeout"] = "auto") -> OcrParseResult`
  - `OcrResponse` 字段：`detected_mode` (`"receipt" | "takeout"`), `items: list[{name, quantity, price_cents, confidence}]`, `detected_fees: list[{name, amount_cents}]`, `detected_discounts: list[{name, amount_cents}]`（正数表示优惠额）, `detected_extra_fee_cents: int`（`= sum(fees) - sum(discounts)`）, `detected_total_cents: int | None`, `diff_cents: int | None`, `raw_lines: list[str]`
  - 路由：`POST /api/v1/splits/ocr`（Multipart `file` + Form/Query `mode=auto|receipt|takeout`）

- [x] **Step 1: 编写双模式版面解析单测与低内存服务边界测试 `backend/tests/test_ocr.py`**

测试须覆盖（含 Review Focus #3）：
- **纸质热敏小票版面解析单测**：构造模拟超市热敏小票 `OcrTextBox`（含店名/地址页眉、3 行商品与行尾价格、`合计 ¥56.50`、欢迎光临页脚），调用 `parse_ocr_boxes(..., mode="auto")`，验证 `detected_mode == "receipt"`、准确提取 3 个商品、`detected_total_cents == 5650`、`diff_cents == 0`。
- **美团/饿了么外卖截图版面解析单测**：构造典型外卖截图 `OcrTextBox`（左侧缩略图留白、2 行折叠商品名 + 下方 `x2` 数量 + 右侧 `¥38.00`、另一道单行菜 `¥22.00`、`包装费 ¥3.00`、`配送费 ¥4.50`、`美团神券 -¥12.00`、`实付 ¥55.50`），调用 `parse_ocr_boxes(..., mode="auto")`，验证 `detected_mode == "takeout"`、多行商品名合并正确、`quantity == 2`、`detected_fees` 含包装费+配送费、`detected_discounts` 含神券 `1200`、`detected_extra_fee_cents == -450`、`detected_total_cents == 5550`、`diff_cents == 0`。
- **异常文件与串行信号量测试**：上传损坏的非图片字节流调用 `POST /api/v1/splits/ocr`，验证返回 HTTP 400 且临时文件被清理；通过 mock `ocr_worker` 子进程验证两个并发请求被 `asyncio.Semaphore(1)` 严格串行化，不会重叠执行。

- [x] **Step 2: 运行测试确认失败**

Run: `pytest backend/tests/test_ocr.py -v`
Expected: FAIL

- [x] **Step 3: 实现 `ocr_parser.py`、`ocr_worker.py`、`ocr_service.py` 与 `POST /api/v1/splits/ocr`**

关键要求：
- `ocr_worker.py`：作为独立脚本运行（`python -m app.services.ocr_worker <tmp_img_path> <mode>`），导入 `RapidOCR` 前通过环境变量设置 `OMP_NUM_THREADS=1`、`OPENBLAS_NUM_THREADS=1`，并在 `RapidOCR` 初始化参数禁用冗余内存池/限单线程；仅在 `receipt` 模式做轻量 CLAHE + 高置信度四边形透视矫正（未找到清晰轮廓安全回退原图），`takeout` 模式直接保持原截图几何不做透视变形；输出标准 JSON 到 stdout 后立刻退出进程归还系统内存。
- `ocr_service.py`：校验文件大小 ≤ 10MB 与有效图像头，OpenCV 读取并等比压缩至长边 ≤ `ocr_max_image_edge`（1280px）写入临时文件，在 `async with _ocr_semaphore:` 保护下 `asyncio.create_subprocess_exec` 启动 `ocr_worker.py`（带 `ocr_subprocess_timeout_sec` 超时强杀与 `finally` 删除临时文件）。

- [x] **Step 4: 运行测试验证通过**

Run: `pytest backend/tests/test_ocr.py -v`
Expected: PASS

- [x] **Step 5: 提交代码**

```bash
git add backend/app/schemas/splits.py backend/app/services/ocr_parser.py backend/app/services/ocr_worker.py backend/app/services/ocr_service.py backend/app/api/splits.py backend/app/main.py backend/tests/test_ocr.py
git commit -m "feat(backend): add low-memory dual-mode receipt and takeout OCR engine"
```

---

### Task 6: 整数分精准 AA 分账与宿舍最少转账次数清账（双粒度核销）

**Files:**
- Modify: `backend/app/schemas/splits.py`（补充分账组、分账单、还款与清账 DTO）
- Create: `backend/app/services/split_service.py`
- Modify: `backend/app/api/splits.py`（补充 groups / bills / settlement / settlements / settle-all 路由）
- Test: `backend/tests/test_splits.py`

**Interfaces:**
- Consumes: Task 1 的 `SplitGroup`, `SplitBill`, `SplitItem`, `SplitSettlement`, `get_db`, `get_current_user`
- Produces:
  - `calculate_bill_shares(items: list[SplitItemInput], extra_fee_cents: int, member_order: list[str]) -> tuple[int, dict[str, int]]`（返回 `(total_cents, {member: owed_cents})`，严格守恒）
  - `compute_min_transfers(net_balances: dict[str, int]) -> list[TransferItem]`（两阶段算法：① 精确互为相反数直消 → ② 贪心最大欠款人与最大收款人配对）
  - 路由：
    - `GET /api/v1/splits/groups`、`POST /api/v1/splits/groups`、`DELETE /api/v1/splits/groups/{group_id}`
    - `GET /api/v1/splits/groups/{group_id}/bills`、`POST /api/v1/splits/groups/{group_id}/bills`（服务端重算并返回 `per_person_cents`）、`DELETE /api/v1/splits/bills/{bill_id}`
    - `GET /api/v1/splits/groups/{group_id}/settlement`（返回 `net_balances`, `transfers: list[{from_member, to_member, amount_cents}]`, `naive_transfer_count`, `optimized_transfer_count`, `recorded_settlements`, `share_text`）
    - `POST /api/v1/splits/groups/{group_id}/settlements`（记录单笔已还转账）、`DELETE /api/v1/splits/settlements/{settlement_id}`（撤销）
    - `POST /api/v1/splits/groups/{group_id}/settle-all`（标记当前未结清 `split_bills.is_settled=True` 并归档 `split_settlements.is_archived=True`）

- [x] **Step 1: 编写精准分账、余数守恒与清账核销测试 `backend/tests/test_splits.py`**

测试须覆盖（含 Review Focus #4）：
- **余数守恒 + 负满减按比例分摊测试**：商品 ¥10.00（1000 分）由 `["我", "张三", "李四"]` 三人平摊，再叠加 `extra_fee_cents = -200`（满减 2 元），验证 `total_cents == 800`、`sum(per_person.values()) == 800` 且单人分摊差额不超过 1 分；再测试 `extra_fee_cents` 使整单总计 ≤ 0 时返回 HTTP 400 校验拦截。
- **最少转账算法与部分还款重算测试**：在同一分账组记录 3 笔不同垫付人的账单（`我`、`张三`、`李四`），调用 `GET /settlement` 验证 `optimized_transfer_count < naive_transfer_count` 且 `sum(net_balances.values()) == 0`；随后对第一条优化转账调用 `POST /settlements` 标记已还，再新增第 4 笔账单，验证再次调用 `GET /settlement` 时净额正确扣除已还金额且新转账方案完全守恒；调用 `DELETE /settlements/{id}` 撤销后净额还原；最后调用 `POST /settle-all` 后剩余转账为空列表。

- [x] **Step 2: 运行测试确认失败**

Run: `pytest backend/tests/test_splits.py -v`
Expected: FAIL

- [x] **Step 3: 实现 `split_service.py`、补全 `schemas/splits.py` 与 `api/splits.py`**

关键要求：
- 比例分摊 `extra_fee_cents` 使用最大余额法（Largest Remainder Method）按整数分分配，保证每一分钱都严格落账不丢不增。
- `share_text` 自动拼装可直接粘贴进微信/QQ 群的清晰清单（含组名、本期未结清总额、每条转账 `A 请转给 B：¥xx.xx` 及优化说明）。
- 严格校验 `payer_name` 与商品 `participants` 均属于该分账组成员，越权访问其他用户的 group/bill/settlement 均返 404。

- [x] **Step 4: 运行测试验证通过**

Run: `pytest backend/tests/test_splits.py -v`
Expected: PASS

- [x] **Step 5: 提交代码**

```bash
git add backend/app/schemas/splits.py backend/app/services/split_service.py backend/app/api/splits.py backend/tests/test_splits.py
git commit -m "feat(backend): add exact-cent AA split calculator and min-transfer settlement"
```

---

### Task 7: 自定义 AI 消费顾问（含导出文件强脱敏读取、SSRF 防护与离线兜底）

**Files:**
- Create: `backend/app/schemas/ai.py`
- Create: `backend/app/services/bill_desensitizer.py`
- Create: `backend/app/services/ai_service.py`
- Create: `backend/app/api/ai.py`
- Modify: `backend/app/main.py`
- Test: `backend/tests/test_ai.py`

**Interfaces:**
- Consumes: Task 1 的 `get_settings`, `AIReport`, `Transaction`, `get_db`, `get_current_user`，Task 3 的 `parse_bill_file`, `HybridCategorizer`，Task 4 的 `compute_monthly_analytics`
- Produces:
  - `validate_ai_base_url(base_url: str, allow_private: bool) -> str`（校验 `http`/`https` 协议并用 `socket.getaddrinfo` 解析全部 IP，当 `allow_private=False` 时拦截 loopback/private/link_local/reserved/multicast，不合规则抛 `ValueError`）
  - `desensitize_bill_file(filename: str, content: bytes, max_sample_rows: int = 80) -> DesensitizedBillBundle`（剥离文件头部实名/微信昵称/支付宝账号，正则替换手机号、18 位身份证号、≥12 位连续订单/银行卡号、邮箱、宿舍门牌号与个人转账姓名，输出全量 `pandas` 精确汇总、`redaction_stats` 脱敏计数、以及上限 80 条关键脱敏流水）
  - `build_ai_context(analytics: MonthlyAnalyticsOut, top_merchants: list[dict], desensitized: bool) -> dict`（`desensitized=True` 时严禁包含商户名称字段）
  - `build_offline_fallback_report(analytics_or_summary: dict, persona: str) -> str`（无 API Key 时按确定性规则生成结构化三段式消费简报）
  - 路由：
    - `POST /api/v1/ai/test`（入参 `base_url, api_key, model_name`，发 `max_tokens=16` 测试请求，返 `{ok: bool, latency_ms: int, message: str}`）
    - `POST /api/v1/ai/analyze`（入参 `year_month`, `persona: "gentle" | "rational" | "roast"`, `desensitized: bool = True`, `use_offline_fallback: bool = False`, 可选 `base_url`, `api_key`, `model_name`，返回并持久化 `AIReportOut`）
    - `POST /api/v1/ai/desensitize-file`（Multipart `file`，返回 `FileDesensitizePreviewOut{detected_source, date_range, total_rows, skipped_count, summary_stats, redaction_stats, preview_rows}`，前 15 行脱敏样本供用户确认）
    - `POST /api/v1/ai/analyze-file`（Multipart `file` + Form `persona`, `use_offline_fallback`, 可选 `base_url`, `api_key`, `model_name`，强脱敏后调用自定义 AI 或离线简报，持久化 `source_type="exported_file"` 并返回 `AIReportOut`）
    - `GET /api/v1/ai/reports?limit=20`（返回当前用户历史报告列表，按时间倒序，含 `source_type` 与 `redaction_stats`）

- [x] **Step 1: 编写 SSRF 防护、导出文件强脱敏、密钥零泄漏与离线兜底测试 `backend/tests/test_ai.py`**

测试须覆盖（含 Review Focus #5）：
- **SSRF 拦截测试**：默认 `ALLOW_PRIVATE_AI_ENDPOINTS=False` 时，向 `/api/v1/ai/test` 传入 `http://127.0.0.1:8888/v1`、`http://169.254.169.254/latest/meta-data/`、`http://192.168.1.10:11434/v1` 均返回 HTTP 400；显式开启 `ALLOW_PRIVATE_AI_ENDPOINTS=True` 时允许通过 URL 校验。
- **密钥零泄漏测试**：mock `httpx.AsyncClient.post` 模拟上游返回 401 错误或连接异常，验证 `/api/v1/ai/test`、`/api/v1/ai/analyze` 与 `/api/v1/ai/analyze-file` 的响应 JSON、捕获的日志输出以及数据库 `ai_reports` 表所有列均**绝不包含**请求传入的 `sk-secret-test-key-999`。
- **月度数据库脱敏开关测试**：传入带真实商户名 `"张亮麻辣烫(大学城店)"` 的账单，分别以 `desensitized=True` 和 `desensitized=False` 调用 `/api/v1/ai/analyze`（mock 上游请求捕获发送给 LLM 的 payload），验证 `desensitized=True` 时 payload 中**完全不出现** `"张亮麻辣烫"`，而 `desensitized=False` 时出现高频商户摘要。
- **导出账单文件强脱敏与 AI 读取测试**：构造含顶部微信昵称 `"张三真名"`、交易单号 `"420000219820261201998877"`、手机号 `"13812345678"`、身份证号 `"440106200401011234"`、宿舍门牌 `"南区3栋308室"` 及 `"微信转账-李四"` 的微信导出 CSV，先后调用 `POST /api/v1/ai/desensitize-file` 与 `POST /api/v1/ai/analyze-file`（mock 上游 LLM 捕获 payload），验证 `redaction_stats.total_redacted >= 4`、`preview_rows` 与发往 LLM 的完整 payload 中**上述全部敏感原文出现次数严格为 0**，同时保留了准确的汇总金额与分类统计，且报告持久化 `source_type == "exported_file"`。
- **离线规则版兜底测试**：不传 `api_key` 且传 `use_offline_fallback=True`，验证 `/analyze` 与 `/analyze-file` 均返回 200 并写入 `ai_reports`，随后 `GET /api/v1/ai/reports` 可查回。

- [x] **Step 2: 运行测试确认失败**

Run: `pytest backend/tests/test_ai.py -v`
Expected: FAIL

- [x] **Step 3: 实现 `bill_desensitizer.py`、`ai_service.py`、`schemas/ai.py` 与 `api/ai.py`**

关键要求：
- `bill_desensitizer.py`：剥离全部原始表头元数据行；仅保留日期（日级 `YYYY-MM-DD`）、方向、智能分类、脱敏摘要与整数分金额；对文本按顺序做身份证号 → 银行卡/长订单号（≥12 位连续数字）→ 手机号 → 邮箱 → 宿舍楼栋门牌 → 个人转账对手名脱敏，返回精确计数 `redaction_stats`；明细抽样严格上限 80 条（优先保留大额异常与按日期均匀采样）防超大账单撑爆 LLM 上下文。
- `ai_service.py`：规范化 `base_url`（去末尾斜杠，自动拼接 `/chat/completions` 若用户未写全路径），使用 `httpx.AsyncClient(timeout=45.0, follow_redirects=False)`（禁止重定向防止通过 302 绕过 SSRF 校验！）。
- 系统 Prompt 明确要求输出三段固定 Markdown 标题：`## 消费画像一句话总结`、`## 本月亮点与消费隐患`、`## 下周可执行省钱行动清单`，并严禁编造输入 JSON 中不存在的金额数字。

- [x] **Step 4: 运行测试验证通过**

Run: `pytest backend/tests/test_ai.py -v`
Expected: PASS

- [x] **Step 5: 提交代码**

```bash
git add backend/app/schemas/ai.py backend/app/services/bill_desensitizer.py backend/app/services/ai_service.py backend/app/api/ai.py backend/app/main.py backend/tests/test_ai.py
git commit -m "feat(backend): add customizable AI advisor with bill-file PII redaction and SSRF guard"
```

---

### Task 8: 阿里云 2C2G 宝塔 Docker 部署编排、后端 CI 与全量回归验收

**Files:**
- Create: `backend/Dockerfile`
- Create: `docker-compose.yml`
- Create: `.github/workflows/backend-ci.yml`
- Create: `docs/deploy-baota.md`

**Interfaces:**
- Consumes: Task 1–7 的完整 `backend/` 目录
- Produces:
  - 面向阿里云广州 `linux/amd64` 2C2G 服务器的生产级 Docker 镜像（清华大学 PyPI 源 + 构建期预热 RapidOCR 模型 + 单 Uvicorn Worker + `127.0.0.1:8000` 端口绑定 + `mem_limit: 800m` + `/app/data` SQLite 持久化挂载）
  - `.github/workflows/backend-ci.yml`（Python 3.12 自动安装依赖并运行 `pytest`）
  - 宝塔面板一键反向代理 HTTPS、配置 `client_max_body_size 10m` 与开启 2GB Swap 的操作文档

- [x] **Step 1: 编写 `backend/Dockerfile`、`docker-compose.yml`、`.github/workflows/backend-ci.yml` 与 `docs/deploy-baota.md`**

关键要求：
- `backend/Dockerfile`：基于 `python:3.12-slim`，安装 `libglib2.0-0`、`libgl1`（或 `libgl1-mesa-glx`/`libgomp1` 兼容 Debian Bookworm/Trixie），`pip install -i https://pypi.tuna.tsinghua.edu.cn/simple -r requirements.txt`，在 `RUN` 阶段执行一行 `python -c "from rapidocr_onnxruntime import RapidOCR; RapidOCR()"` 预置模型至镜像层，启动命令 `uvicorn app.main:app --host 0.0.0.0 --port 8000 --workers 1`。
- `docker-compose.yml`：端口映射 `"127.0.0.1:8000:8000"`，挂载 `./data:/app/data`，环境变量 `DB_PATH=/app/data/campus_ledger.db`、`ALLOW_PRIVATE_AI_ENDPOINTS=false`，设置 `mem_limit: 800m`、`restart: unless-stopped` 与 `/health` 健康检查。
- `.github/workflows/backend-ci.yml`：在 `push` / `pull_request`（`backend/**`）及 `workflow_dispatch` 触发，运行全套 `pytest`。

- [x] **Step 2: 本地全量运行后端测试与冒烟检查**

Run: `pytest backend/tests -v`
Expected: 全部测试 100% PASS，无 warning 级别的致命弃用报错或未关闭文件句柄泄漏。

- [x] **Step 3: 校验 `docker-compose.yml` 与 GitHub Actions YAML 语法合法**

Run: `python -c "import yaml; [yaml.safe_load(open(p, encoding='utf-8')) for p in ['docker-compose.yml', '.github/workflows/backend-ci.yml']]; print('YAML_OK')"`
Expected: 输出 `YAML_OK`

- [x] **Step 4: 提交代码**

```bash
git add backend/Dockerfile docker-compose.yml .github/workflows/backend-ci.yml docs/deploy-baota.md
git commit -m "chore(deploy): add 2C2G Baota Docker Compose config and backend CI"
```
