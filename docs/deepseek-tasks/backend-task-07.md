# DeepSeek 编码任务单 — 后端 Task 7：自定义 AI 消费顾问（含导出文件强脱敏读取、SSRF 防护与离线兜底）

你现在继续负责 **轻账校园（CampusLedger）** 的 Python 后端 **Task 7**。Task 1–6 已 43/43 零警告通过验收。请严格复用既有模块与依赖，不要破坏既有接口与测试。

> **【网络与国内镜像源硬性要求】**：
> 本任务所需的 `httpx`、`pandas`、`scikit-learn`、`openpyxl` 均已在本地 `.venv` 装好。若遇到任何需要安装 Python 依赖或拉取镜像的情况，**必须优先使用国内镜像源**（`uv pip install -i https://pypi.tuna.tsinghua.edu.cn/simple <包名>` 或阿里源 `https://mirrors.aliyun.com/pypi/simple/`）。

## 1. 需要创建 / 修改的文件（根目录 `D:\python`）
1. Create: `backend/app/schemas/ai.py`
2. Create: `backend/app/services/bill_desensitizer.py`（账单导出文件强脱敏引擎：剥离头部实名、正则掩码 PII、统计计数、上限 80 条关键抽样）
3. Create: `backend/app/services/ai_service.py`（SSRF 校验、OpenAI 兼容异步调用、月度与文件分析 Prompt 编排、离线规则简报、密钥零泄漏清洗）
4. Create: `backend/app/api/ai.py`（`/api/v1/ai/*` 全部 5 条路由）
5. Modify: `backend/app/main.py`（挂载 `ai.router`）
6. Create: `backend/tests/test_ai.py`

## 2. 精确接口与安全契约

### 2.1 Pydantic 模型（`backend/app/schemas/ai.py`）
- `AiTestRequest`:
  - `base_url: str = Field(min_length=1, max_length=512)`
  - `api_key: str = Field(min_length=1, max_length=512)`
  - `model_name: str = Field(min_length=1, max_length=128)`
- `AiTestResponse`:
  - `ok: bool`, `latency_ms: int`, `message: str`
- `AiAnalyzeRequest`:
  - `year_month: str | None = Field(default=None, pattern=r"^\d{4}-(0[1-9]|1[0-2])$")`（为空取当前 UTC 月份）
  - `persona: Literal["gentle", "rational", "roast"] = "rational"`
  - `desensitized: bool = True`
  - `use_offline_fallback: bool = False`
  - `base_url: str | None = Field(default=None, max_length=512)`
  - `api_key: str | None = Field(default=None, max_length=512)`
  - `model_name: str | None = Field(default=None, max_length=128)`
- `RedactionStatsOut`:
  - `header_stripped: bool`
  - `header_lines_removed: int`
  - `phone_count: int`
  - `id_card_count: int`
  - `long_number_count: int`
  - `email_count: int`
  - `address_count: int`
  - `personal_transfer_count: int`
  - `total_redacted: int`（上述 6 项敏感命中总数 + 若 `header_stripped` 可另单独体现，**要求 `total_redacted` 为具体敏感项脱敏命中总次数，或含剥离头部行；请在注释写清并确保测试断言合理一致，建议 `total_redacted = phone_count + id_card_count + long_number_count + email_count + address_count + personal_transfer_count + (1 if header_stripped else 0)`**）
- `DesensitizedBillRowOut`:
  - `date: str`（日级 `"YYYY-MM-DD"`，不暴露精确秒级时间戳）
  - `direction: Literal["expense", "income"]`
  - `category: str`
  - `redacted_desc: str`
  - `amount_cents: int`
- `FileDesensitizePreviewOut`:
  - `detected_source: str`
  - `date_range: str`（如 `"2026-11-01 ~ 2026-12-05"`，无记录为 `"空"`）
  - `total_rows: int`
  - `skipped_count: int`
  - `summary_stats: dict[str, Any]`
  - `redaction_stats: RedactionStatsOut`
  - `preview_rows: list[DesensitizedBillRowOut]`（最多前 15 行供前端预览确认）
- `AIReportOut`:
  - `id: int`
  - `year_month: str`
  - `source_type: Literal["monthly_db", "exported_file"]`
  - `model_name: str`
  - `persona: str`
  - `desensitized: bool`
  - `redaction_stats: RedactionStatsOut | None`
  - `summary: dict[str, Any]`
  - `report_markdown: str`
  - `created_at: datetime`

### 2.2 账单导出文件强脱敏引擎（`backend/app/services/bill_desensitizer.py`）
- 数据类 `@dataclass(slots=True) class DesensitizedBillBundle`:
  - `detected_source: str`
  - `date_range: str`
  - `total_rows: int`
  - `skipped_count: int`
  - `summary_stats: dict[str, Any]`
  - `redaction_stats: RedactionStatsOut`
  - `preview_rows: list[DesensitizedBillRowOut]`（前 15 条）
  - `sample_rows: list[DesensitizedBillRowOut]`（上限 `max_sample_rows=80` 条：优先保留大额/异常记录 + 按时间均匀抽样覆盖全区间，防超大账单撑爆 LLM 上下文）
- 主函数：
  ```python
  def desensitize_bill_file(
      filename: str,
      content: bytes,
      max_sample_rows: int = 80,
      user_rules: dict[str, str] | None = None,
  ) -> DesensitizedBillBundle:
  ```
- **强脱敏管线要求**：
  1. 复用 `app.services.bill_parser.parse_bill_file` 与 `app.services.categorizer.HybridCategorizer` 解析和智能分类。
  2. **彻底剥离头部元数据**：不把 `parsed.header_lines` 传给下游，记录 `header_stripped = len(parsed.header_lines) > 0`、`header_lines_removed = len(parsed.header_lines)`；同时从头部说明行提取出明确标注的实名/昵称/账号值（匹配 `(?:微信昵称|昵称|姓名|真实姓名|账号)\s*[:：]\s*\[?([^\]\s,;，；]+)\]?`），对后续行内文本也顺手兜底替换成 `[已脱敏姓名]`！
  3. **绝不携带 `external_id`（交易单号/商户单号）**进入脱敏行或发往 LLM 的载荷。
  4. 按顺序对每条记录的 `merchant`、`item_desc`、`note` 执行 PII 正则替换并精确累计 `RedactionStatsOut`：
     - **身份证号**：`(?<!\d)[1-9]\d{5}(?:19|20)\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}[\dXx](?!\d)` → `[已脱敏证件]`（`id_card_count`）
     - **银行卡/长订单号**：`(?<!\d)\d{12,}(?!\d)` → `[已脱敏单号/卡号]`（`long_number_count`）
     - **手机号**：`(?<!\d)1[3-9]\d{9}(?!\d)` → `[已脱敏手机]`（`phone_count`）
     - **邮箱**：`[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}` → `[已脱敏邮箱]`（`email_count`）
     - **宿舍楼栋/门牌地址**：`(?:[东西南北中]区)?[A-Za-z0-9一二三四五六七八九十]+(?:栋|号楼|幢|座|宿舍楼)\s*\d{2,4}(?:室|房|寝)?` → `[已脱敏地址]`（`address_count`）
     - **个人转账对象**：当 `merchant` / `item_desc` / `note` 命中转账或红包模式（如 `微信转账-李四`、`转账给张三`、`红包-王五`，或 `item_desc` 含 `转账`/`红包`/`群收款`/`收款` 且 `merchant` 为非机构个人姓名）时，将对手方人名替换为 `[个人转账对象]`（`personal_transfer_count`）。
  5. 用 `pandas` / 整数分精确计算全量 `summary_stats`（`total_rows`, `total_expense_cents`, `total_income_cents`, `net_balance_cents`, `category_breakdown`, `latte_factor`, `anomalies` 且异常描述仅含脱敏文本），确保 AI 绝不自己做加减法。

### 2.3 AI 编排与安全防护服务（`backend/app/services/ai_service.py`）
1. **SSRF 严格拦截**：
   ```python
   def validate_ai_base_url(base_url: str, allow_private: bool) -> str:
   ```
   - 仅允许 `http` 与 `https` 协议，要求非空 `hostname`；去除末尾 `/`、禁止带凭据 `user:pass@` 或非法端口。
   - 若 `hostname` 本身是 IP 字面量直接解析，否则通过 `socket.getaddrinfo(hostname, port, type=socket.SOCK_STREAM)` 解析全部候选 IP。
   - 当 `allow_private is False` 时，对每个解析出的 `ipaddress.ip_address` 校验：**只要命中 `is_loopback`、`is_private`、`is_link_local`（覆盖 `169.254.169.254`）、`is_reserved`、`is_multicast`、`is_unspecified` 任意一项，立即抛 `ValueError("安全策略禁止访问本机、内网或云元数据地址")`**！
   - 拼接目标路径函数：若规范化后不以 `/chat/completions` 结尾，自动拼上 `/chat/completions`。
2. **密钥零泄漏硬要求（Review Focus #5）**：
   - `httpx.AsyncClient(timeout=45.0, follow_redirects=False)`（**必须 `follow_redirects=False`**，防止通过 302 重定向绕过 SSRF 校验！）。
   - 提供 `_sanitize_secret(text: str, api_key: str | None) -> str`：所有向上游发请求捕获的异常消息、状态文案和日志在对外输出前必须将 `api_key` 全部替换为 `***`，**严禁在任何 HTTP 响应、日志输出或 `ai_reports` 表任何字段中出现 `api_key` 原文**！
   - 若上游返回 401/403 → 明确提示“API Key 无效或无权限”；404 → “模型名称或接口路径不存在”；429 → “请求过于频繁或余额不足”；超时/网络错误 → 清晰中文提示。
3. **月度脱敏上下文构建**：
   ```python
   def build_ai_context(
       analytics: MonthlyAnalyticsOut,
       top_merchants: list[dict[str, Any]],
       desensitized: bool,
   ) -> dict[str, Any]:
   ```
   - 当 `desensitized=True` 时：**绝对不包含 `top_merchants`**，且 `anomalies` 中仅保留 `date`、`category`、`amount_yuan`、`reason`，**剥离 `merchant` 与 `item_desc`**！
   - 当 `desensitized=False` 时：额外包含 `top_merchants` 及异常条目的商户/商品描述。
4. **结构化 Prompt 与离线规则简报兜底**：
   - 无论走自定义 AI 还是离线兜底，输出统一遵循三段固定 Markdown 标题：
     - `## 消费画像一句话总结`
     - `## 本月亮点与消费隐患`
     - `## 下周可执行省钱行动清单`
   - 支持 3 种人设风格（`gentle` 温和鼓励 / `rational` 客观理性 / `roast` 毒舌省钱教练），并在 System Prompt 中严格要求“只能引用输入 JSON 中的真实金额和统计数字，严禁自行编造数字”。
   - `build_offline_fallback_report(summary: dict[str, Any], persona: str, source_type: str = "monthly_db") -> str`：无需任何 API Key，直接基于精确统计数据生成三段式中文可读简报。

### 2.4 路由设计（`backend/app/api/ai.py`）
前缀 `/api/v1/ai`，tags=`["ai"]`，全部依赖 `get_current_user`（未登录返 401）：
1. `POST /api/v1/ai/test`：SSRF 校验失败返 HTTP 400；否则向用户配置的 OpenAI 兼容模型发一次最小测试请求（`max_tokens=16`），返回 `AiTestResponse{ok, latency_ms, message}`。
2. `POST /api/v1/ai/analyze`：调用 Task 4 `compute_monthly_analytics` 获取精确统计；若 `use_offline_fallback=True` 直接生成离线简报（`model_name="offline-rule-engine"`）；否则校验 `base_url`/`api_key`/`model_name` 非空（缺失返 400）+ SSRF 校验（违规返 400）+ 调用上游模型；落库 `AIReport(source_type="monthly_db", ...)` 返回 `AIReportOut`。
3. `POST /api/v1/ai/desensitize-file`：接收 Multipart `file`（≤ 10MB，`.csv`/`.xlsx`，解析错误返 400），调用 `desensitize_bill_file` 返回 `FileDesensitizePreviewOut`（供前端在发往 AI 前展示脱敏计数和前 15 行脱敏样本）。
4. `POST /api/v1/ai/analyze-file`：接收 Multipart `file` + Form 字段 `persona` (`"gentle"|"rational"|"roast"`, default `"rational"`)、`use_offline_fallback: bool = Form(default=False)`、`base_url: str | None = Form(default=None)`、`api_key: str | None = Form(default=None)`、`model_name: str | None = Form(default=None)`；强制运行 `desensitize_bill_file`（始终 `desensitized=True`），把精确 `summary_stats` + 上限 80 条 `sample_rows` 发给用户自定义 AI（或离线简报），落库 `AIReport(year_month=bundle.date_range[:32], source_type="exported_file", desensitized=True, redaction_stats_json=...)` 并返回 `AIReportOut`。
5. `GET /api/v1/ai/reports`：查询参数 `limit: int = Query(default=20, ge=1, le=100)`，返回当前用户按 `created_at DESC, id DESC` 排序的 `list[AIReportOut]`（严格用户隔离）。

## 3. 验收测试要求（`backend/tests/test_ai.py`）
复用 `conftest.py`，必须覆盖（含 Review Focus #5）：
1. 未登录访问 5 条 `/api/v1/ai/*` 接口均返 401。
2. **SSRF 拦截测试（Review Focus #5）**：默认 `ALLOW_PRIVATE_AI_ENDPOINTS=False` 时，向 `/api/v1/ai/test` 与 `/api/v1/ai/analyze` 传入 `http://127.0.0.1:8888/v1`、`http://169.254.169.254/latest/meta-data/`、`http://192.168.1.10:11434/v1` 均返 HTTP 400；通过 `monkeypatch.setenv("ALLOW_PRIVATE_AI_ENDPOINTS", "true")` 后允许 `validate_ai_base_url` 放行本地 Ollama 地址。
3. **密钥零泄漏测试（Review Focus #5）**：mock `httpx.AsyncClient.post` 分别模拟上游 401（含故意在报错里带 key）与连接异常，搭配 `caplog` 检查，验证 `/api/v1/ai/test`、`/api/v1/ai/analyze`、`/api/v1/ai/analyze-file` 的响应体、日志以及 `ai_reports` 表所有列均**绝不包含** `sk-secret-test-key-999`。
4. **月度分析脱敏开关测试**：插入商户为 `"张亮麻辣烫(大学城店)"` 的大额账单，mock `httpx.AsyncClient.post` 捕获发往 LLM 的 JSON 请求体，验证 `desensitized=True` 时 payload 中**完全不出现** `"张亮麻辣烫"`，而 `desensitized=False` 时包含该高频商户摘要。
5. **导出账单文件强脱敏预览与 AI 文件分析测试（Review Focus #5）**：构造含顶部 `"微信昵称：张三真名"`、交易单号 `"420000219820261201998877"`、手机号 `"13812345678"`、身份证号 `"440106200401011234"`、邮箱 `"stu@campus.edu.cn"`、宿舍门牌 `"南区3栋308室"` 及 `"微信转账-李四"` 的微信导出 CSV：
   - 调用 `POST /api/v1/ai/desensitize-file` 验证返回 200、`redaction_stats.header_stripped is True`、`redaction_stats.total_redacted >= 6`、前 15 行 `preview_rows` 不含任何敏感原文；
   - mock 上游 LLM 调用 `POST /api/v1/ai/analyze-file`，捕获完整发往 LLM 的 payload，断言上述 **7 项敏感原文出现次数严格为 0**，同时 payload 中包含准确的汇总统计；验证落库报告 `source_type == "exported_file"` 且 `redaction_stats` 非空。
6. **离线规则版兜底 + 历史查询与跨用户隔离**：不传 `api_key` 且 `use_offline_fallback=True`，验证 `/analyze` 与 `/analyze-file` 均返回 200 且报告包含固定三段标题；`GET /api/v1/ai/reports` 按倒序查回两条记录（分别区分 `monthly_db` 与 `exported_file`）；`bob` 查不到 `alice` 的报告。

## 4. 验收命令
完成后我将运行：
`pytest backend/tests/ -v`
要求全部用例 PASS 且零警告。
