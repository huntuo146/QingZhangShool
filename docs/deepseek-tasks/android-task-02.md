# DeepSeek 编码任务单 — 安卓 Task 2：轻量注册登录页、服务器连通性测试、401 自动登出与四栏主框架

本任务在 Task 1 之上完成 **轻账校园（CampusLedger）** 的用户认证、服务器地址设置与连通测试、401 全局自动登出保护以及 4 Tab 主导航脚手架。

> **【协作与防超时说明】**：
> 1. 为确保单轮工具调用在 60–90 秒内完成不撞 MCP 3 分钟上限，本任务会分 **2 批**派发给同一会话执行。
> 2. 严禁更改 Task 1 锁定的 Gradle/AGP/Kotlin/Compose 版本矩阵；全部相对 Retrofit 路径均**不加前导 `/`**（如 `api/v1/auth/login`），以便配合 `DynamicBaseUrlInterceptor` 支持子路径部署。
> 3. 所有 JSON 蛇形字段务必显式使用 `@SerializedName("...")`，严格对齐 Python 后端 Pydantic v2 Schema。

## 1. 需要创建/修改的文件列表（根目录 `D:\python`）

### 第 1 批（网络契约、Repository、401 单测）
1. Create: `android/app/src/main/java/com/campusledger/app/data/remote/ApiErrorParser.kt`
2. Create: `android/app/src/main/java/com/campusledger/app/data/remote/dto/AuthDtos.kt`
3. Modify: `android/app/src/main/java/com/campusledger/app/data/remote/ApiService.kt`
4. Create: `android/app/src/main/java/com/campusledger/app/data/repository/AuthRepository.kt`
5. Create: `android/app/src/test/java/com/campusledger/app/data/NetworkAuthInterceptorTest.kt`

### 第 2 批（登录注册页、4-Tab 主导航与入口挂载）
6. Create: `android/app/src/main/java/com/campusledger/app/ui/auth/AuthViewModel.kt`
7. Create: `android/app/src/main/java/com/campusledger/app/ui/auth/AuthScreen.kt`
8. Create: `android/app/src/main/java/com/campusledger/app/ui/navigation/AppNavHost.kt`
9. Modify: `android/app/src/main/java/com/campusledger/app/CampusLedgerApp.kt`
10. Modify: `android/app/src/main/java/com/campusledger/app/MainActivity.kt`

---

## 2. 精确接口与代码规范

### 2.1 `data/remote/ApiErrorParser.kt`（供 Task 2–5 复用）
- `object ApiErrorParser`：
  - `fun extractMessage(throwable: Throwable, fallback: String = "请求失败，请稍后重试"): String`
  - 若是 `retrofit2.HttpException`：尝试读取 `errorBody()?.string()` 并用 `Gson` / `JsonParser.parseString` 提取 FastAPI 的 `detail`（支持 `detail` 为字符串直接返回，或为 422 数组时取首条 `msg`）；按状态码给出友好兜底（401→"登录状态已失效或账号密码错误"，404→"请求资源不存在"，409→"数据已存在"，500+→"服务器开小差了，请稍后重试"）。
  - 若是 `java.net.SocketTimeoutException` → `"请求超时，请检查网络或后端状态"`；`java.net.ConnectException` / `UnknownHostException` → `"无法连接到服务器，请检查后端地址与网络"`。
  - 注意：`CancellationException` 不得被吞掉（调用方需重新抛出）。

### 2.2 `data/remote/dto/AuthDtos.kt`（严格对齐 `backend/app/schemas/auth.py` & `demo.py`）
- `CredentialsRequest(val username: String, val password: String)`
- `UserOut(val id: Int = 0, val username: String = "", @SerializedName("created_at") val createdAt: String = "")`
- `TokenResponse(@SerializedName("access_token") val accessToken: String = "", @SerializedName("token_type") val tokenType: String = "bearer", val user: UserOut = UserOut())`
- `DemoLoadResponse(@SerializedName("transactions_created") val transactionsCreated: Int = 0, @SerializedName("budgets_created") val budgetsCreated: Int = 0, @SerializedName("split_groups_created") val splitGroupsCreated: Int = 0, @SerializedName("split_bills_created") val splitBillsCreated: Int = 0)`
- `DemoClearResponse(@SerializedName("transactions_deleted") val transactionsDeleted: Int = 0, @SerializedName("split_groups_deleted") val splitGroupsDeleted: Int = 0, @SerializedName("split_bills_deleted") val splitBillsDeleted: Int = 0)`

### 2.3 `data/remote/ApiService.kt`（在保留 `health()` 基础上新增）
- `@POST("api/v1/auth/register") suspend fun register(@Body body: CredentialsRequest): TokenResponse`
- `@POST("api/v1/auth/login") suspend fun login(@Body body: CredentialsRequest): TokenResponse`
- `@GET("api/v1/auth/me") suspend fun me(): UserOut`
- `@POST("api/v1/demo/load") suspend fun loadDemoData(): DemoLoadResponse`
- `@DELETE("api/v1/demo/clear") suspend fun clearDemoData(): DemoClearResponse`

### 2.4 `data/repository/AuthRepository.kt`
- 构造参数：`(private val api: ApiService, private val prefs: AppPreferences)`
- 暴露轻量会话状态或查询：
  - `fun isLoggedIn(): Boolean = !prefs.token.isNullOrBlank()`
  - `fun currentUsername(): String? = prefs.username`
  - `fun getServerBaseUrl(): String = prefs.serverBaseUrl`
  - `fun saveServerBaseUrl(raw: String): Result<String>`（用 `UrlNormalizer.normalizeBaseUrl` 校验合法后写入 `prefs.serverBaseUrl`）
  - `suspend fun checkHealth(): Result<HealthResponse>`
  - `suspend fun login(username: String, password: String): Result<TokenResponse>`（成功后写入 `prefs.token` 和 `prefs.username`）
  - `suspend fun register(username: String, password: String): Result<TokenResponse>`（成功后写入 `prefs.token` 和 `prefs.username`）
  - `suspend fun fetchMe(): Result<UserOut>`（成功后同步刷新 `prefs.username`）
  - `suspend fun loadDemoData(): Result<DemoLoadResponse>`
  - `suspend fun clearDemoData(): Result<DemoClearResponse>`
  - `fun logout()`（调用 `prefs.clearSession()`）
- 所有 `suspend` 方法在 `try/catch` 中遇到 `CancellationException` 必须 `throw`，其他异常封装 `Result.failure(IllegalStateException(ApiErrorParser.extractMessage(e), e))`。

### 2.5 `test/java/com/campusledger/app/data/NetworkAuthInterceptorTest.kt`（Review Focus #2）
- 纯 JVM 单测，使用 `MockWebServer` + 内存假实现 `InMemoryAppPreferences : AppPreferences` + 真实 `NetworkClient(prefs)`：
  1. `attachesBearerTokenAndRewritesDynamicBaseUrl`：向 `MockWebServer` 发 `apiService.me()`，断言请求自动携带 `Authorization: Bearer test-token` 且命中动态设置的 `MockWebServer` 地址。
  2. `emitsUnauthorizedEventAndClearsSessionOn401ForProtectedEndpoint`：模拟 `apiService.me()` 返回 HTTP 401，断言 `prefs.token == null`、`prefs.username == null` 且 `networkClient.unauthorizedEvents` 收到 1 次事件（且不会陷入循环）。
  3. `doesNotEmitUnauthorizedEventOn401ForLoginEndpoint`：模拟 `apiService.login(...)` 返回 HTTP 401（账号密码错误），断言**不会**触发 `unauthorizedEvents`（不误清无关状态、不误跳路由）。
  4. `dynamicBaseUrlPreservesSubpathAndQuery`：测试带子路径的 Base URL（例如 `mockServer.url("/ledger/").toString()`）发请求时正确拼接 `/ledger/health`。

### 2.6 `ui/auth/AuthViewModel.kt` & `ui/auth/AuthScreen.kt`
- `AuthMode { LOGIN, REGISTER }`
- `AuthUiState`：
  - `mode`, `username`, `password`, `confirmPassword`（注册模式下可选确认密码或单密码框，若用单密码框更清爽快捷也可以，须满足表单校验：去空格后用户名 3–32 位、密码 ≥6 位且 ≤128 位）、`passwordVisible`、`isSubmitting`、`errorMessage`
  - 折叠服务器配置面板状态：`serverSectionExpanded`（默认 `false`）、`serverUrlInput`（初始 `prefs.serverBaseUrl`）、`isTestingHealth`、`healthMessage`、`healthIsError`
- `AuthScreen`：
  - 顶部清爽品牌区（应用图标/名字“轻账校园 CampusLedger” + 副标题“懂大学生的 AI 记账与宿舍分账助手”）。
  - 登录 / 注册切换（`TabRow` 或 `SingleChoiceSegmentedButtonRow` / 两个 `FilterChip`）。
  - 用户名输入框、密码输入框（带明暗切换眼睛图标）、表单错误提示条、主操作按钮（带 loading 指示器）。
  - 底部可折叠面板 **“配置服务器地址”**：展开后显示服务器地址输入框、“保存并测试连接（调用 `/health`）”按钮以及连通结果横幅（绿/红提示）。
  - 登录或注册成功后回调 `onAuthSuccess()` 通知上层切入主界面。

### 2.7 `ui/navigation/AppNavHost.kt`、`CampusLedgerApp.kt` 与 `MainActivity.kt`
- `CampusLedgerApp.kt`：`AppContainer` 新增 `val authRepository = AuthRepository(networkClient.apiService, prefs)`。
- `AppNavHost.kt`：
  - 维护顶层登录态 `isLoggedIn`（初始取 `container.authRepository.isLoggedIn()`）；通过 `LaunchedEffect(container.networkClient)` 监听 `container.networkClient.unauthorizedEvents`，一旦收到 401 广播立即置 `isLoggedIn = false` 并弹出全局 `Snackbar` 提示“登录已过期，请重新登录”。
  - 未登录时渲染 `AuthScreen`。
  - 已登录时渲染带 Material 3 `NavigationBar` 的 4 Tab 主框架（使用 `Navigation Compose` 的 `NavHost` + `rememberNavController()`）：
    1. `dashboard` — **洞察** (`Icons.Rounded.Insights` 或 `Icons.Filled.PieChart`)
    2. `bills` — **账单** (`Icons.Filled.ReceiptLong`)
    3. `splits` — **分账** (`Icons.Filled.Groups`)
    4. `ai` — **AI 顾问** (`Icons.Filled.AutoAwesome`)
  - 顶部 `TopAppBar` 显示当前 Tab 标题、右侧提供 **设置图标按钮 (`Icons.Filled.Settings`)**（跳转到 `settings` 路由，支持返回栈与临时退出登录/查看账号和服务器地址占位，Task 5 会填充完整 AI 配置与演示数据控制）。
  - 4 个主 Tab 在 Task 2 先提供整洁的占位卡片页面（标注当前登录用户名、当前服务器地址、以及即将于 Task 3–5 接入的功能预览；并支持从洞察占位页点一次“测试连接”或到设置页退出登录），确保真机装上就能实测注册→登录→4 Tab 切换→设置页退出全链路！
- `MainActivity.kt`：替换 Task 1 的 `HealthCheckScreen`，改为直接挂载 `CampusLedgerTheme { AppNavHost(container = appContainer) }`。

## 3. 验收标准
1. 审查全部 10 个新增/修改文件的接口字段与后端 100% 对齐、无 API 兼容报错、无硬编码密钥；
2. 提交并推送至 GitHub，确认 `Android APK Build` 中 `NetworkAuthInterceptorTest`、`UrlNormalizerTest`、`MoneyFormatTest` 全部 PASS，产出最新 `campus-ledger-debug.apk`！
