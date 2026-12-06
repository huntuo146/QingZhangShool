# DeepSeek 编码任务单 — 安卓 Task 3：洞察首页（Canvas 图表 + 预算预警 + 预测）与完整日常记账页（导入/手写收支/自定义分类/规则学习）

本任务在 Task 1–2 之上交付 **轻账校园（CampusLedger）** 最核心的两个主 Tab：**洞察（Dashboard）** 与 **账单（Bills）**，完整对接后端账单导入、手写自定义收支、自定义分类 CRUD、商户规则回刷、预算设置与月度分析接口。

> **【协作与防超时说明】**：
> 1. 为保证每轮桥接调用控制在 60–110 秒内、绝不触碰 3 分钟 MCP 超时，本任务分 **4 个紧凑批次**在同一会话推进。
> 2. 所有 Retrofit 相对路径**不加前导 `/`**；所有 `DELETE` 204 端点返回 `retrofit2.Response<Unit>`（避免 Gson 解析空响应体报错）；所有金额输入框严格用 `MoneyFormat.parseYuanToCents` / `formatCents`，严禁 `Double * 100`。
> 3. `java.time.YearMonth` / `LocalDate` / `OffsetDateTime` 在 `minSdk = 26` 原生可用，无需额外脱糖库。

## 1. 需要创建/修改的文件列表（根目录 `D:\python`）

### 第 1 批（DTO + ApiService + 文件校验器 + BillRepository）
1. Create: `android/app/src/main/java/com/campusledger/app/data/remote/dto/BillDtos.kt`
2. Create: `android/app/src/main/java/com/campusledger/app/data/remote/dto/AnalyticsDtos.kt`
3. Modify: `android/app/src/main/java/com/campusledger/app/data/remote/ApiService.kt`
4. Create: `android/app/src/main/java/com/campusledger/app/core/BillFileValidator.kt`
5. Create: `android/app/src/main/java/com/campusledger/app/data/repository/BillRepository.kt`

### 第 2 批（Canvas 图表 + DashboardViewModel + BillsViewModel + 单测）
6. Create: `android/app/src/main/java/com/campusledger/app/ui/dashboard/AnalyticsCharts.kt`
7. Create: `android/app/src/main/java/com/campusledger/app/ui/dashboard/DashboardViewModel.kt`
8. Create: `android/app/src/main/java/com/campusledger/app/ui/bills/BillsViewModel.kt`
9. Create: `android/app/src/test/java/com/campusledger/app/core/BillFileValidatorTest.kt`

### 第 3 批（通用手写收支/自定义分类弹窗 + DashboardScreen）
10. Create: `android/app/src/main/java/com/campusledger/app/ui/bills/AddEditBillSheet.kt`
11. Create: `android/app/src/main/java/com/campusledger/app/ui/dashboard/DashboardScreen.kt`

### 第 4 批（BillsScreen + 接入 AppContainer 与 AppNavHost）
12. Create: `android/app/src/main/java/com/campusledger/app/ui/bills/BillsScreen.kt`
13. Modify: `android/app/src/main/java/com/campusledger/app/CampusLedgerApp.kt`
14. Modify: `android/app/src/main/java/com/campusledger/app/ui/navigation/AppNavHost.kt`

---

## 2. 精确接口与规范

### 2.1 `BillDtos.kt` & `AnalyticsDtos.kt`（严格对齐 `backend/app/schemas/bills.py` & `analytics.py`）
- `BillOut`：`id`, `occurred_at`, `direction`, `amount_cents`, `merchant`, `item_desc`, `category`, `note`, `source`, `is_demo`, `created_at`
- `BillListResponse`：`total`, `items: List<BillOut>`
- `ImportResult`：`detected_source`, `imported_count`, `duplicate_count`, `skipped_count`, `skipped_reasons: Map<String, Int>`
- `BillCreateRequest`：`occurred_at: String? = null`, `direction`, `amount_cents`, `item_desc`, `merchant = ""`, `category`, `note = ""`
- `BillPatchRequest`：`occurred_at: String? = null`, `direction: String? = null`, `amount_cents: Int? = null`, `merchant: String? = null`, `item_desc: String? = null`, `category: String? = null`, `note: String? = null`, `remember_rule: Boolean = false`, `apply_to_history: Boolean = false`
- `BillPatchResponse`：`bill: BillOut`, `retroactively_updated_count: Int`
- `CustomCategoryCreate(direction, name)`、`CustomCategoryOut(id, direction, name, created_at)`、`CategoriesResponse(expense_presets, income_presets, custom_categories)`
- `BudgetUpsertRequest(year_month, limit_cents)`、`BudgetOut(year_month, limit_cents, is_default)`
- `MonthlyAnalyticsOut` 及其嵌套：`CategoryShareOut(category, amount_cents, ratio, count)`、`DailySpendPoint(date, amount_cents)`、`LatteFactorOut(takeout_count, takeout_cents, drink_snack_count, drink_snack_cents, combined_cents, combined_ratio)`、`AnomalyItemOut(bill_id, occurred_at, merchant, item_desc, category, amount_cents, reason)`、`ForecastOut(projected_expense_cents, projected_remaining_cents, confidence, note)`；顶层含 `year_month`, `total_expense_cents`, `total_income_cents`, `net_balance_cents`, `budget_limit_cents`, `budget_used_ratio`, `budget_status`, `mom_expense_delta_ratio: Double?`, `category_breakdown`, `daily_trend`, `latte_factor`, `anomalies`, `forecast`。

### 2.2 `ApiService.kt` 新增端点
- `@Multipart @POST("api/v1/bills/import") suspend fun importBills(@Part file: MultipartBody.Part): ImportResult`
- `@GET("api/v1/bills") suspend fun listBills(@Query("month") month: String? = null, @Query("category") category: String? = null, @Query("direction") direction: String? = null, @Query("limit") limit: Int = 100, @Query("offset") offset: Int = 0): BillListResponse`
- `@POST("api/v1/bills") suspend fun createBill(@Body body: BillCreateRequest): BillOut`
- `@PATCH("api/v1/bills/{id}") suspend fun patchBill(@Path("id") billId: Int, @Body body: BillPatchRequest): BillPatchResponse`
- `@DELETE("api/v1/bills/{id}") suspend fun deleteBill(@Path("id") billId: Int): Response<Unit>`
- `@GET("api/v1/categories") suspend fun listCategories(): CategoriesResponse`
- `@POST("api/v1/categories") suspend fun createCategory(@Body body: CustomCategoryCreate): CustomCategoryOut`
- `@DELETE("api/v1/categories/{id}") suspend fun deleteCategory(@Path("id") categoryId: Int): Response<Unit>`
- `@GET("api/v1/budget") suspend fun getBudget(@Query("month") month: String? = null): BudgetOut`
- `@PUT("api/v1/budget") suspend fun upsertBudget(@Body body: BudgetUpsertRequest): BudgetOut`
- `@GET("api/v1/analytics/monthly") suspend fun getMonthlyAnalytics(@Query("month") month: String? = null): MonthlyAnalyticsOut`

### 2.3 `core/BillFileValidator.kt`（Review Focus #3）
- 常量 `MAX_BILL_FILE_BYTES = 10L * 1024L * 1024L`、支持后缀 `setOf("csv", "xlsx")`。
- `fun validate(fileName: String?, sizeBytes: Long?): Result<String>`：
  - 校验文件名非空且扩展名（不区分大小写）属于 `csv`/`xlsx`；
  - 校验大小 `sizeBytes != null && sizeBytes <= 0`（空文件拒绝）或 `sizeBytes > MAX_BILL_FILE_BYTES`（超 10MB 拒绝）；返回规范文件名或具体中文错误原因。

### 2.4 `data/repository/BillRepository.kt`
- 持有 `api: ApiService`，并暴露跨页面共享数据变更信号 `val dataVersion: StateFlow<Long>`（每当导入、新增、修改、删除账单、更新预算、载入/清除演示数据成功时自增 `notifyDataChanged()`），确保在账单页改完切回洞察页自动刷新！
- 封装全部账单、分类、预算、月度洞察方法，统一 `CancellationException` 重抛 + `ApiErrorParser.extractMessage` 包装；`importBillBytes(fileName, bytes)` 先做 `BillFileValidator.validate` 再构造 `MultipartBody.Part.createFormData("file", fileName, bytes.toRequestBody(...))` 提交。

### 2.5 `ui/dashboard/AnalyticsCharts.kt` & `DashboardScreen.kt`
- `AnalyticsCharts.kt`：纯 Jetpack Compose `Canvas` 绘制：
  - `CategoryDonutChart(items: List<CategoryShareOut>)`：清爽多色甜甜圈环图 + 中心总支出文案 + 右侧/下方分类图例与百分比；空数据时优雅展示“本月暂无支出分类数据”。
  - `DailyTrendChart(points: List<DailySpendPoint>)`：每日支出柱状+折线混合趋势图，标注峰值金额与首/中/末日期刻度；全 0 或空数据时友好提示不除零崩溃。
- `DashboardScreen.kt`：
  - 顶部月份切换条（`<` 上月 / `YYYY年MM月` / `>` 下月，默认当前年月）；
  - 当本月总支出与总收入均为 0 时展示 **空数据引导卡片**：含 **“一键载入模拟大学生数据”**（调 `authRepository.loadDemoData()` + `billRepository.notifyDataChanged()`）和 **“前往导入/记账”** 回调；
  - 本月概览卡（总支出、总收入、结余、环比徽章）；
  - 预算进度卡片（80% 橙色预警 / 100% 红色超支横幅 + 点击调整预算入口）；
  - 月底结余预测卡片（`projected_expense_cents`、`projected_remaining_cents`、置信度标签 `high/medium/low` 与说明 `note`）；
  - `CategoryDonutChart`、`DailyTrendChart`、拿铁因子卡片（外卖 + 奶茶零食次数/金额/占比）、大额异常消费列表；
  - 右下角醒目 **“+ 记一笔” FAB**，点开 `AddEditBillSheet`。

### 2.6 `ui/bills/AddEditBillSheet.kt` & `BillsScreen.kt`
- `AddEditBillSheet`（通用 `ModalBottomSheet` 或全屏/大尺寸 `AlertDialog` 表单，建议用 `ModalBottomSheet` 或 `Dialog` 确保稳定性与零实验 API 冲突；若用 `ModalBottomSheet` 加 `@OptIn(ExperimentalMaterial3Api::class)`）：
  - 顶部 `支出 / 收入` 分段切换；
  - 自定义物品/消费名称输入框（必填）、金额输入框（`MoneyFormat.parseYuanToCents` 精确校验并提示）、日期选择（默认今天 `YYYY-MM-DD`，支持手动微调日期字符串并校验）、商家（可选）、备注（可选）；
  - 分类 `FlowRow` 网格（`ExperimentalLayoutApi`）：展示当前方向的预设分类 + 用户自定义分类（自定义分类芯片上提供清晰删除 `×` 图标或长按删除确认）+ **“+ 自定义分类”** 按钮（弹出简短输入对话框调 `POST api/v1/categories` 并立即选中！）；
  - 编辑已有账单模式时额外显示两个复选框：**“记住该商户分类规则 (`remember_rule`)”** 与 **“同步修正历史同商户账单 (`apply_to_history`)”**（当商家非空时启用），以及“删除此账单”按钮（带二次确认）。
- `BillsScreen.kt`：
  - 顶部月份切换 + 操作条（**“导入账单 CSV/XLSX”** 触发 `ActivityResultContracts.OpenDocument` 读取 Uri 字节并用 `BillFileValidator` 校验后上传，成功弹窗展示“检测来源/新增/重复/跳过”统计；**“设置预算”** 按钮打开预算输入弹窗）；
  - 方向筛选（全部 / 支出 / 收入）+ 分类水平滚动筛选条；
  - 账单列表（每行显示分类徽章、物品/商家、金额与日期、备注与来源标签），点击任一账单打开 `AddEditBillSheet` 编辑/改分类/删除；
  - 右下角 **“+ 记一笔” FAB**。

### 2.7 `AppContainer` & `AppNavHost` 接入
- `AppContainer` 新增 `val billRepository = BillRepository(networkClient.apiService)`；
- `AppNavHost` 将 `DEST_DASHBOARD` 和 `DEST_BILLS` 占位页替换为真实 `DashboardScreen` 和 `BillsScreen`，并把全局 `snackbarHostState` 的消息回调传给两页用于展示操作反馈（如导入结果、历史回刷笔数、演示数据载入成功）。

## 3. 验收标准
1. 逐文件审查 DTO 字段、Retrofit 204 响应处理、Canvas 除零防护、BigDecimal 金额解析与文件大小/后缀校验；
2. 推送 GitHub Actions 验证 `BillFileValidatorTest` + 已有全部单测 PASS 且成功产出新版 `campus-ledger-debug.apk`！
