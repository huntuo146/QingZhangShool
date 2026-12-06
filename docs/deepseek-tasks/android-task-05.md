# DeepSeek 编码任务单 — 安卓 Task 5：自定义 AI 消费顾问（月度分析 + 账单文件强脱敏读取）与安全设置页

本任务在 Task 1–4 之上交付 **轻账校园（CampusLedger）** 最后两个功能页：**AI 消费顾问（AI Advisor）** Tab 与完整 **设置页（Settings）**，完整覆盖自定义多厂商 OpenAI 兼容模型配置、API Key 本地加密存储、无 Key 离线规则简报兜底、以及两步式“导出账单文件强脱敏预览 → 确认发给 AI 分析”。

> **【协作与防超时说明】**：
> 1. 继续按 4 个紧凑小批次在同会话接力完成，每轮控制在 60–110 秒内。
> 2. **关键细节（Multipart Form）**：后端 `POST /api/v1/ai/analyze-file` 的 `persona`、`use_offline_fallback`、`base_url`、`api_key`、`model_name` 均为 FastAPI `Form(...)` 参数，Retrofit 中务必使用 `@Part("...") xxx: RequestBody` 配合 `"text/plain; charset=utf-8".toMediaType()` 构造，**严禁传普通 `String`**（否则 Gson 转换器会给字符串套上一层多余双引号导致后端校验失败！）。
> 3. **安全红线**：`api_key` 仅存于 `AppPreferences` (`EncryptedSharedPreferences`)，UI 输入框默认密码掩码带切换显示；绝不记录进任何日志。

## 1. 需要创建/修改的文件列表（根目录 `D:\python`）

### 第 1 批（AI 预设、配置守卫逻辑、AI DTO 与未配 Key 兜底单测）
1. Create: `android/app/src/main/java/com/campusledger/app/ui/ai/AiPresets.kt`
2. Create: `android/app/src/main/java/com/campusledger/app/data/remote/dto/AiDtos.kt`
3. Create: `android/app/src/test/java/com/campusledger/app/ui/ai/AiConfigFallbackTest.kt`

### 第 2 批（ApiService + AiRepository + SettingsViewModel + AiViewModel）
4. Modify: `android/app/src/main/java/com/campusledger/app/data/remote/ApiService.kt`
5. Create: `android/app/src/main/java/com/campusledger/app/data/repository/AiRepository.kt`
6. Create: `android/app/src/main/java/com/campusledger/app/ui/settings/SettingsViewModel.kt`
7. Create: `android/app/src/main/java/com/campusledger/app/ui/ai/AiViewModel.kt`

### 第 3 批（强脱敏预览弹窗 + AI 消费顾问页）
8. Create: `android/app/src/main/java/com/campusledger/app/ui/ai/FileDesensitizePreviewDialog.kt`
9. Create: `android/app/src/main/java/com/campusledger/app/ui/ai/AiAdvisorScreen.kt`

### 第 4 批（完整 SettingsScreen + 接入 AppContainer 与 AppNavHost）
10. Create: `android/app/src/main/java/com/campusledger/app/ui/settings/SettingsScreen.kt`
11. Modify: `android/app/src/main/java/com/campusledger/app/CampusLedgerApp.kt`
12. Modify: `android/app/src/main/java/com/campusledger/app/ui/navigation/AppNavHost.kt`

---

## 2. 精确接口与规范

### 2.1 `ui/ai/AiPresets.kt`（含未配 Key 兜底请求构建器，覆盖 Review Focus #5）
- `data class AiProviderPreset(val id: String, val displayName: String, val defaultBaseUrl: String, val defaultModel: String, val hint: String = "")`
- 内置 7 个预设（按顺序）：
  1. `deepseek` — **DeepSeek** (`https://api.deepseek.com/v1`, `deepseek-chat`)
  2. `qwen` — **通义千问 (DashScope)** (`https://dashscope.aliyuncs.com/compatible-mode/v1`, `qwen-plus`)
  3. `kimi` — **Kimi (Moonshot)** (`https://api.moonshot.cn/v1`, `moonshot-v1-8k`)
  4. `glm` — **智谱 GLM** (`https://open.bigmodel.cn/api/paas/v4`, `glm-4-flash`)
  5. `siliconflow` — **硅基流动 (SiliconFlow)** (`https://api.siliconflow.cn/v1`, `Qwen/Qwen2.5-7B-Instruct`)
  6. `ollama` — **本地 Ollama** (`http://127.0.0.1:11434/v1`, `qwen2.5:7b`, hint = `"仅限本地开发或同机部署后端使用（生产云端默认拦截内网地址）"`)
  7. `custom` — **自定义 OpenAI 兼容** (`""`, `""`, hint = `"支持任意 OpenAI /chat/completions 兼容接口"`)
- `object AiPresets`：
  - `val all: List<AiProviderPreset>`
  - `fun findById(id: String): AiProviderPreset`
  - `fun applyPreset(prefs: AppPreferences, presetId: String): AiProviderPreset`（写入 `aiProviderPreset`，若预设非 `custom` 则自动回填 `aiBaseUrl` 与 `aiModelName`，保留已有 `aiApiKey` 与 `aiDesensitized`）。
- 请求构建与未配 Key 守卫（纯 Kotlin，便于 `AiConfigFallbackTest` 单测）：
  - `sealed class AiAnalyzePlan { data class Ready(val request: AiAnalyzeRequest) : AiAnalyzePlan(); data class MissingApiKey(val message: String) : AiAnalyzePlan(); data class InvalidConfig(val message: String) : AiAnalyzePlan() }`
  - `fun buildMonthlyAnalyzePlan(prefs: AppPreferences, yearMonth: String?, persona: String, forceOfflineFallback: Boolean): AiAnalyzePlan`：
    - 若 `forceOfflineFallback == true`：直接返回 `Ready(AiAnalyzeRequest(yearMonth, persona, prefs.aiDesensitized, useOfflineFallback = true, baseUrl = null, apiKey = null, modelName = null))`（不发送任何 Key！）；
    - 若 `forceOfflineFallback == false`：先检查 `prefs.aiApiKey.trim().isEmpty()` → 返回 `MissingApiKey("尚未配置 AI API Key，可先去设置页填写，或直接生成离线规则简报")`；再校验 `UrlNormalizer.normalizeBaseUrl(prefs.aiBaseUrl)` 合法且 `prefs.aiModelName.trim().isNotEmpty()`，通过返回 `Ready(...)`（注意发送给后端的 `baseUrl` 去掉尾斜杠更清爽，后端自己也能处理尾斜杠）。

### 2.2 `AiDtos.kt` & `ApiService.kt`（严格对齐 `backend/app/schemas/ai.py` & `api/ai.py`）
- `AiTestRequest(@SerializedName("base_url") baseUrl, @SerializedName("api_key") apiKey, @SerializedName("model_name") modelName)`
- `AiTestResponse(ok, @SerializedName("latency_ms") latencyMs, message)`
- `AiAnalyzeRequest(@SerializedName("year_month") yearMonth: String? = null, persona = "rational", desensitized = true, @SerializedName("use_offline_fallback") useOfflineFallback = false, @SerializedName("base_url") baseUrl: String? = null, @SerializedName("api_key") apiKey: String? = null, @SerializedName("model_name") modelName: String? = null)`
- `RedactionStatsOut(header_stripped, header_lines_removed, phone_count, id_card_count, long_number_count, email_count, address_count, personal_transfer_count, total_redacted)`
- `DesensitizedBillRowOut(date, direction, category, redacted_desc, amount_cents)`
- `FileDesensitizePreviewOut(detected_source, date_range, total_rows, skipped_count, summary_stats: Map<String, Any?> = emptyMap(), redaction_stats: RedactionStatsOut = RedactionStatsOut(), preview_rows: List<DesensitizedBillRowOut> = emptyList())`
- `AIReportOut(id, year_month, source_type, model_name, persona, desensitized, redaction_stats: RedactionStatsOut? = null, summary: Map<String, Any?> = emptyMap(), report_markdown, created_at)`
- `ApiService.kt` 新增 5 个端点：
  - `@POST("api/v1/ai/test") suspend fun testAiConnection(@Body body: AiTestRequest): AiTestResponse`
  - `@POST("api/v1/ai/analyze") suspend fun analyzeMonthly(@Body body: AiAnalyzeRequest): AIReportOut`
  - `@Multipart @POST("api/v1/ai/desensitize-file") suspend fun desensitizeBillFile(@Part file: MultipartBody.Part): FileDesensitizePreviewOut`
  - `@Multipart @POST("api/v1/ai/analyze-file") suspend fun analyzeBillFile(@Part file: MultipartBody.Part, @Part("persona") persona: RequestBody, @Part("use_offline_fallback") useOfflineFallback: RequestBody, @Part("base_url") baseUrl: RequestBody? = null, @Part("api_key") apiKey: RequestBody? = null, @Part("model_name") modelName: RequestBody? = null): AIReportOut`
  - `@GET("api/v1/ai/reports") suspend fun listAiReports(@Query("limit") limit: Int = 20): List<AIReportOut>`

### 2.3 `AiConfigFallbackTest.kt`（纯 JVM 单测，覆盖 Review Focus #5）
- 覆盖：
  1. `missingApiKeyBlocksOnlineAnalyzeAndGuidesFallback`：`aiApiKey = ""` + `forceOfflineFallback = false` 返回 `AiAnalyzePlan.MissingApiKey`；
  2. `offlineFallbackAllowedWithoutApiKey`：`aiApiKey = ""` + `forceOfflineFallback = true` 返回 `AiAnalyzePlan.Ready` 且 `useOfflineFallback == true`、`apiKey == null`；
  3. `validOnlineConfigBuildsRequestWithUserKeyAndDesensitizedDefault`：默认 `aiDesensitized == true`，填入合法 Key/BaseUrl/Model 返回 `Ready` 且 `useOfflineFallback == false`；
  4. `invalidAiBaseUrlRejectedBeforeRequest`：非法 URL（如 `ftp://bad`）返回 `InvalidConfig`；
  5. `presetSwitchUpdatesBaseUrlAndModelWithoutClearingKeyOrDesensitized`：从 `deepseek` 切到 `qwen` / `kimi` / `glm` / `ollama`，断言 `aiBaseUrl` 与 `aiModelName` 自动填充正确且 `aiApiKey` 与 `aiDesensitized == true` 保持不变。

### 2.4 `FileDesensitizePreviewDialog.kt` & `AiAdvisorScreen.kt`
- `FileDesensitizePreviewDialog.kt`：展示两步脱敏预览结果：
  - 来源（微信/支付宝/标准）、日期范围、解析总行数与跳过行数；
  - 醒目隐私脱敏计数卡：已剥离表头（是/否，剥离 N 行）、手机号、身份证、长单号/卡号、邮箱、宿舍地址、个人转账姓名、**累计已脱敏共 N 处**；
  - 前 15 行脱敏账单预览列表（日期 / 方向 / 分类 / `redactedDesc` / 金额）；
  - 底部按钮：**“确认脱敏无误，AI 分析”**（若未配置 API Key 则提示可走离线简报或去设置）+ **“仅生成离线规则简报”** + **“取消”**。
- `AiAdvisorScreen.kt`：
  - 顶部模式切换或双入口卡片：
    - ① **按月账单洞察**：月份切换（`< YYYY年MM月 >`）+ 点评风格人设 Chip（`温和鼓励 gentle` / `客观理性 rational` / `毒舌省钱教练 roast`）+ 当前隐私脱敏状态徽章（“隐私脱敏已开启/已关闭”）+ **“生成 AI 消费分析”** 按钮 + 未配 Key 时的 **“未配置 Key？去设置 / 一键生成离线规则简报”** 引导条；
    - ② **读取账单导出文件分析（自动强脱敏）**：按钮触发 `ActivityResultContracts.OpenDocument()`（沿用 `BillFileValidator` + 10MB 限长读取）→ 先调 `/api/v1/ai/desensitize-file` → 弹出 `FileDesensitizePreviewDialog` → 用户确认后调 `/api/v1/ai/analyze-file`；
  - 当前报告展示卡：轻量 Markdown 渲染（识别 `#`/`##`/`###` 标题、`-`/`*` 列表项与 `**加粗**` 段落，干净易读），附带标签（`月度分析` vs `文件分析`、模型名、人设、脱敏徽章）；
  - 历史报告列表（点击任意历史报告切换在上方展开阅读）。

### 2.5 `SettingsViewModel.kt` & `SettingsScreen.kt`（替换 `AppNavHost.kt` 内临时占位 `SettingsScreen`）
- **自定义 AI 模型配置区**：
  - 预设芯片/下拉选择（DeepSeek / 通义千问 / Kimi / 智谱 GLM / 硅基流动 / 本地 Ollama + 生产提示 / 自定义）→ 自动回填 Base URL 与 Model；
  - Base URL 输入框、Model Name 输入框、API Key 密码掩码输入框（带眼睛显隐切换，仅存本地加密存储）、**“默认开启隐私脱敏”** `Switch`（默认 `true`）；
  - **“保存 AI 配置”** 与 **“测试连接（调 `/api/v1/ai/test`）”** 按钮（展示连通成功延迟 `latency_ms` 或错误提示）；
- **服务器地址配置区**：输入框 + “保存并测试连接（调 `/health`）”；
- **演示数据管理区**：**“一键载入模拟大学生数据”** 与 **“清空演示数据（保留真实账单）”**（带二次确认，操作成功后均调 `billRepository.notifyDataChanged()` 联动全 App 刷新！）；
- **账号区**：当前用户名 + 红底 **“退出登录”** 按钮。

## 3. 验收标准
1. 逐文件审查 Multipart Form `text/plain` 传参、API Key 零日志、脱敏预览两步流程与 `AiConfigFallbackTest`；
2. 推送 GitHub Actions 验证全部 5 个单测套件 PASS 且产出完整功能版 `campus-ledger-debug.apk`！
