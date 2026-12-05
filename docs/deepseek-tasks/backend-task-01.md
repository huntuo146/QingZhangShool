# DeepSeek 编码任务单 — 后端 Task 1：工程骨架、SQLite 10 表模型与轻量 JWT 认证

你现在负责编写开源/课程项目 **轻账校园（CampusLedger）** 的 Python 后端 **Task 1** 代码。请严格按照以下文件路径、接口契约与技术约束编写完整、可直接运行的代码，不要省略实现、不要使用占位注释（`TODO` / `...`）。

## 1. 运行环境与硬性约束
- **Python 版本**：Python 3.12（Windows 本地开发测试 + 后续 Linux Docker 部署）
- **核心框架**：FastAPI + SQLAlchemy 2.0（使用 `DeclarativeBase`、`Mapped`、`mapped_column`）+ Pydantic v2（使用 `ConfigDict(from_attributes=True)`）+ PyJWT（`HS256`）
- **密码哈希约束**：**严禁使用 `passlib` 或 `bcrypt`**（规避 Python 3.12 兼容坑），必须使用 Python 标准库 `hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, 200_000)` + `secrets.token_bytes(16)` + `hmac.compare_digest`，存储格式为 `pbkdf2_sha256$200000$<salt_hex>$<hash_hex>`。
- **时间处理**：统一使用 `datetime.now(timezone.utc)`，严禁使用已弃用的 `datetime.utcnow()`。
- **金额规范**：所有金额列均为整数分（`Integer`，列名以 `_cents` 结尾），严禁浮点金额列。
- **FastAPI 生命周期**：使用 `@asynccontextmanager async def lifespan(app: FastAPI)` 初始化数据库，不使用已弃用的 `@app.on_event("startup")`。

## 2. 需要创建的文件列表（根目录为 `D:\python`）
请输出以下每个文件的完整代码（包目录均需配空 `__init__.py`：`backend/app/__init__.py`、`backend/app/core/__init__.py`、`backend/app/db/__init__.py`、`backend/app/schemas/__init__.py`、`backend/app/services/__init__.py`、`backend/app/api/__init__.py`、`backend/tests/__init__.py`）：

1. `backend/requirements.txt`
2. `backend/app/core/config.py`
3. `backend/app/core/security.py`
4. `backend/app/db/database.py`
5. `backend/app/db/models.py`
6. `backend/app/schemas/auth.py`
7. `backend/app/api/auth.py`
8. `backend/app/main.py`
9. `backend/tests/conftest.py`
10. `backend/tests/test_auth.py`

## 3. 各文件精确规范

### 3.1 `backend/requirements.txt`
列出本项目后端全部依赖（使用兼容 Python 3.12 的版本下界）：
`fastapi>=0.115.0`, `uvicorn[standard]>=0.32.0`, `sqlalchemy>=2.0.36`, `pydantic>=2.9.0`, `python-multipart>=0.0.12`, `PyJWT>=2.9.0`, `pandas>=2.2.3`, `openpyxl>=3.1.5`, `scikit-learn>=1.5.2`, `numpy>=1.26.4,<2.3`, `opencv-python-headless>=4.10.0.84`, `rapidocr-onnxruntime>=1.3.24`, `httpx>=0.27.2`, `pytest>=8.3.3`, `PyYAML>=6.0.2`。

### 3.2 `backend/app/core/config.py`
定义 `Settings`（dataclass 或 Pydantic BaseModel）与 `get_settings() -> Settings`（支持读取环境变量，测试可覆盖）：
- `db_path: str` — 环境变量 `DB_PATH`，默认 `str(Path(__file__).resolve().parents[2] / "data" / "campus_ledger.db")`
- `jwt_secret_key: str` — 优先读取环境变量 `JWT_SECRET_KEY`；若为空则自动确保 `db_path` 所在目录存在，读取 `<db_dir>/.jwt_secret`，若文件不存在则用 `secrets.token_hex(32)` 生成并写入该文件后返回（保证重启容器后历史 Token 仍有效）
- `jwt_algorithm: str = "HS256"`
- `jwt_expire_days: int = 7`（环境变量 `JWT_EXPIRE_DAYS`）
- `allow_private_ai_endpoints: bool = False`（环境变量 `ALLOW_PRIVATE_AI_ENDPOINTS`，`"true"/"1"` 为 True）
- `ocr_max_image_edge: int = 1280`
- `ocr_subprocess_timeout_sec: int = 25`

### 3.3 `backend/app/db/database.py`
- 提供 `create_engine_for_path(db_path: str) -> Engine`：自动创建父目录，使用 `create_engine(f"sqlite:///{Path(db_path).as_posix()}", connect_args={"check_same_thread": False})`，并注册 `@event.listens_for(engine, "connect")` 执行 `PRAGMA foreign_keys=ON`。
- 提供 `Base(DeclarativeBase)`、`init_db(target_engine: Engine | None = None)`（导入 `models` 后执行 `Base.metadata.create_all(bind=...)`）、默认 `get_db()` FastAPI 依赖（yield Session 并在 `finally` 关闭）。

### 3.4 `backend/app/db/models.py`（精确 10 张表）
所有外键指向 `users.id` / `split_groups.id` / `split_bills.id` 时均配 `ondelete="CASCADE"`：
1. **`User` (`users`)**：`id: int (PK)`, `username: str(32, unique=True, index=True)`, `password_hash: str(256)`, `created_at: datetime`
2. **`Transaction` (`transactions`)**：`id: int (PK)`, `user_id: int (FK users.id, index=True)`, `occurred_at: datetime (index=True)`, `direction: str(16)` (`"expense"` | `"income"`), `amount_cents: int`, `merchant: str(128, default="")`, `item_desc: str(256, default="")`, `category: str(64, index=True)`, `note: str(512, default="")`, `source: str(32)` (`"wechat"` | `"alipay"` | `"manual"` | `"demo"`), `dedup_hash: str(64)`, `is_demo: bool (default=False)`, `created_at: datetime`；唯一约束 `UniqueConstraint("user_id", "source", "dedup_hash", name="uq_tx_user_source_dedup")`
3. **`CustomCategory` (`custom_categories`)**：`id: int (PK)`, `user_id: int (FK users.id, index=True)`, `direction: str(16)`, `name: str(32)`, `created_at: datetime`；唯一约束 `UniqueConstraint("user_id", "direction", "name", name="uq_custom_category")`
4. **`MerchantCategoryRule` (`merchant_category_rules`)**：`id: int (PK)`, `user_id: int (FK users.id, index=True)`, `merchant_pattern: str(128)`, `category: str(64)`, `updated_at: datetime`；唯一约束 `UniqueConstraint("user_id", "merchant_pattern", name="uq_merchant_rule")`
5. **`Budget` (`budgets`)**：`id: int (PK)`, `user_id: int (FK users.id, index=True)`, `year_month: str(7)` (如 `"2026-12"`), `limit_cents: int`, `updated_at: datetime`；唯一约束 `UniqueConstraint("user_id", "year_month", name="uq_budget_month")`
6. **`SplitGroup` (`split_groups`)**：`id: int (PK)`, `user_id: int (FK users.id, index=True)`, `name: str(64)`, `members_json: Text`, `is_demo: bool (default=False)`, `created_at: datetime`
7. **`SplitBill` (`split_bills`)**：`id: int (PK)`, `user_id: int (FK users.id, index=True)`, `group_id: int (FK split_groups.id, index=True)`, `title: str(128)`, `bill_date: date`, `payer_name: str(64)`, `extra_fee_cents: int (default=0)`, `total_cents: int`, `is_settled: bool (default=False)`, `is_demo: bool (default=False)`, `created_at: datetime`
8. **`SplitItem` (`split_items`)**：`id: int (PK)`, `bill_id: int (FK split_bills.id, index=True)`, `name: str(128)`, `quantity: int (default=1)`, `price_cents: int`, `participants_json: Text`
9. **`SplitSettlement` (`split_settlements`)**：`id: int (PK)`, `user_id: int (FK users.id, index=True)`, `group_id: int (FK split_groups.id, index=True)`, `from_member: str(64)`, `to_member: str(64)`, `amount_cents: int`, `is_archived: bool (default=False)`, `settled_at: datetime`
10. **`AIReport` (`ai_reports`)**：`id: int (PK)`, `user_id: int (FK users.id, index=True)`, `year_month: str(32)`, `source_type: str(32, default="monthly_db")`, `model_name: str(128)`, `persona: str(32)`, `desensitized: bool (default=True)`, `redaction_stats_json: Text | None (nullable=True)`, `summary_json: Text`, `report_markdown: Text`, `created_at: datetime`

### 3.5 `backend/app/core/security.py`
- `hash_password(password: str) -> str` & `verify_password(password: str, stored_hash: str) -> bool`
- `create_access_token(user_id: int, username: str) -> str`（JWT payload 含 `sub=str(user_id)`, `username`, `iat`, `exp`）
- `decode_access_token(token: str) -> dict`（无效/过期抛 `HTTPException(401, detail="登录已过期或无效，请重新登录")`）
- `get_current_user(credentials: HTTPAuthorizationCredentials | None = Depends(HTTPBearer(auto_error=False)), db: Session = Depends(get_db)) -> User`（缺失或无效 Token、或用户不存在一律返回 HTTP 401）

### 3.6 `backend/app/schemas/auth.py` & `backend/app/api/auth.py`
- `RegisterRequest` / `LoginRequest`：`username` 去除前后空格后长度 3–32 字符；`password` 长度 6–128 字符。
- `UserOut`：`id`, `username`, `created_at`（`ConfigDict(from_attributes=True)`）
- `TokenResponse`：`access_token: str`, `token_type: str = "bearer"`, `user: UserOut`
- 路由前缀 `/api/v1/auth`：
  - `POST /api/v1/auth/register`：重名返回 HTTP 409；成功创建用户并返回 HTTP 201 + `TokenResponse`
  - `POST /api/v1/auth/login`：用户不存在或密码错误返回 HTTP 401；成功返回 HTTP 200 + `TokenResponse`
  - `GET /api/v1/auth/me`：返回当前登录用户的 `UserOut`

### 3.7 `backend/app/main.py`
- 创建 FastAPI 应用（title=`"轻账校园 CampusLedger API"`, version=`"1.0.0"`, lifespan 初始化数据库），挂载 `auth.router`。
- 提供 `GET /health` 返回 `{"status": "ok", "version": "1.0.0"}`。

### 3.8 `backend/tests/conftest.py` & `backend/tests/test_auth.py`
- `conftest.py` 为每个测试创建独立临时 SQLite 文件（使用 `tmp_path`）、初始化全部 10 张表、覆写 `app.dependency_overrides[get_db]`，并提供以下 4 个 fixture（供后续 Task 2–7 全部复用）：
  - `db_session`
  - `client`（`TestClient(app)`）
  - `auth_headers`（自动注册用户 `alice` 并返回 `{"Authorization": f"Bearer {token}"}`）
  - `second_user_headers`（自动注册用户 `bob` 并返回其请求头）
- `test_auth.py` 必须测试：
  1. `GET /health` 返回 200 且 `status == "ok"`
  2. 注册成功返 201、重复用户名返 409、用户名过短/密码过短返 422
  3. 正确密码登录返 200、错误密码或不存在用户返 401
  4. 携带有效 Token 访问 `GET /api/v1/auth/me` 返 200 且匹配用户名；无 Token、畸形 Token、篡改签名 Token 均返 401
  5. 数据库已正确创建全部 10 张表（用 SQLAlchemy `inspect(engine).get_table_names()` 校验），且删除用户时外键级联删除生效。

## 4. 验收标准
将代码放入 `D:\python\backend` 后，我将运行：
`pytest backend/tests/test_auth.py -v`
要求全部用例 PASS、零报错、无 SQLAlchemy/Pydantic 弃用警告，且所有文件命名与接口完全匹配上述契约。
