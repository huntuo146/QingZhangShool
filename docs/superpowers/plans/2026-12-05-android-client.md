# 轻账校园（CampusLedger）Android 客户端与 GitHub 云构建实施计划

> **协作模式说明（方式 A）**：由架构与审查官按本计划逐 Task 向编码方（DeepSeek）下发任务单，代码落地到 `D:\python\android` 后由审查官执行静态代码审查，并通过 GitHub Actions 在云端跑通 `testDebugUnitTest` 与 `assembleDebug` 编译出可安装的 `.apk` 进行验收。每一步使用勾选框（`- [ ]`）追踪进度。

**Goal:** 在 `D:\python\android` 构建原生 Kotlin + Jetpack Compose (Material 3) 安卓客户端及 GitHub Actions 云端自动编 APK 流水线，完整对接后端全部 REST API（轻量认证、一键演示数据、账单导入与洞察图表、双模式小票/外卖截图上传与分账清账、自定义 AI 消费顾问与本地加密密钥配置）。

**Architecture:** 采用标准单 Activity + `MVVM` (`StateFlow` + `ViewModel` + `Repository`) + `Navigation Compose` 架构。网络层使用 `Retrofit + OkHttp` 并通过动态 Base URL 拦截器实现运行时免重编切换服务器；本地凭据与用户 AI API Key 统一存入 `EncryptedSharedPreferences`；图表采用 Jetpack Compose 原生 `Canvas` 绘制，减少第三方构建依赖风险；CI 在 GitHub Actions `ubuntu-latest`（JDK 17 + Gradle 8.9）上完成单测与 APK 构建。

**Tech Stack:** Kotlin 2.0.21, Jetpack Compose (BOM 2024.10.01, Material 3), Navigation Compose, Retrofit 2.11, OkHttp 4.12, kotlinx.serialization (或 Gson), Coroutines, EncryptedSharedPreferences (`security-crypto`), ExifInterface, JUnit 4 + MockWebServer, GitHub Actions (`gradle/actions/setup-gradle@v4`).

**Spec:** `D:\python\docs\superpowers\specs\2026-12-05-campus-ledger-design.md`
**Paired Backend Plan:** `D:\python\docs\superpowers\plans\2026-12-05-backend-core.md`

---

## Global Constraints

- 所有安卓代码置于 `D:\python\android`，包名固定为 `com.campusledger.app`，`minSdk = 26`、`targetSdk = 35`、`compileSdk = 35`。
- 用户本地 Windows 环境未安装 JDK/Android Studio，因此 **Task 1 即同步搭建 `.github/workflows/android-apk.yml`**（使用 `gradle/actions/setup-gradle@v4` 指定 `gradle-version: '8.9'`，避免提交二进制 `gradle-wrapper.jar`），后续每个 Task 推送均可直接由 GitHub Actions 自动跑单测与编 APK。
- 金额格式化与输入解析一律使用 `BigDecimal` 与整数分（`Long` / `Int`），严禁 `Double * 100` 浮点乘法导致 1 分截断误差。
- 生产环境通过宝塔 HTTPS 二级域名通信；仅在 `src/debug/res/xml/network_security_config.xml` 放行明文 HTTP（供本地局域网调试），Release 配置默认强制 HTTPS。
- `api_key` 与 `Authorization` Token 仅保存在 `EncryptedSharedPreferences` 中，OkHttp 日志拦截器必须对 `Authorization` 头脱敏且严禁打印包含 `api_key` 的 AI 请求体。
- 客户端上传小票/外卖截图前必须先旋转校正 EXIF 并等比压缩至**长边 ≤ 1280px、JPEG 质量 85**，上传完成后删除临时缓存文件。

## Review Focus

1. **服务器地址与 AI Base URL 非法输入**：用户在登录页/设置页输入带前后空格、末尾多斜杠或缺少协议头的地址 → `UrlNormalizer` 规范化并安全校验，绝不抛出 `IllegalArgumentException` 导致闪退（由 Task 1 单测锁定）。
2. **JWT 过期或后端返回 HTTP 401**：任何已登录页面遇到 401 响应 → 自动清空本地 Token 并通过统一会话事件回跳登录页，不陷入重复报错死循环（由 Task 2 单测锁定）。
3. **金额字符串解析与大文件/非账单文件校验**：输入 `"19.99"`、`"0.01"`、非法字符 `"12.3.4"` 或负数 → `MoneyFormat.parseYuanToCents` 使用 `BigDecimal` 精确返回 `1999` / `1` 或 `null`，杜绝 `1998` 截断（由 Task 3 单测锁定）。
4. **OCR 人工微调页异常态与提交守卫**：返回 `diff_cents != 0` 时展示醒目核对条；当存在商品价格 ≤ 0、某商品未勾选任何参与成员、或扣除优惠后总金额 ≤ 0 时阻止提交并标红提示（由 Task 4 单测锁定）。
5. **未配 AI Key 兜底与日志脱敏**：用户未填 `api_key` 点击分析时引导前往配置并提供一键触发 `use_offline_fallback = true` 离线简报；配置持久化到加密存储且日志过滤器屏蔽 `api_key` 与 `Authorization`（由 Task 5 单测锁定）。

---

## File Structure Map

```
D:\python\
├── .github/workflows/
│   └── android-apk.yml                              # JDK 17 + Gradle 8.9 跑单测并产 debug APK Artifact
└── android/
    ├── settings.gradle.kts
    ├── build.gradle.kts
    ├── gradle.properties
    ├── gradle/wrapper/gradle-wrapper.properties
    └── app/
        ├── build.gradle.kts                         # BuildConfig.DEFAULT_API_BASE_URL 注入
        └── src/
            ├── debug/res/xml/network_security_config.xml
            ├── main/
            │   ├── AndroidManifest.xml              # INTERNET、FileProvider 拍照配置
            │   ├── res/xml/file_paths.xml
            │   ├── res/xml/network_security_config.xml
            │   └── java/com/campusledger/app/
            │       ├── MainActivity.kt
            │       ├── CampusLedgerApp.kt           # 轻量手动依赖容器 AppContainer
            │       ├── core/
            │       │   ├── MoneyFormat.kt           # BigDecimal 元↔分精确转换与展示
            │       │   ├── UrlNormalizer.kt         # URL 规范化与合法性校验
            │       │   ├── ImageCompressor.kt       # EXIF 校正 + ≤1280px JPEG85 压缩
            │       │   └── SecurePrefs.kt           # EncryptedSharedPreferences（Token/Server/AI 配置）
            │       ├── data/
            │       │   ├── remote/
            │       │   │   ├── ApiService.kt        # Retrofit 全量接口契约（严格对齐后端 Plan）
            │       │   │   ├── NetworkClient.kt     # 动态 BaseURL 拦截器、Auth 拦截器、401 会话流
            │       │   │   └── dto/                 # AuthDtos / BillDtos / AnalyticsDtos / SplitDtos / AiDtos
            │       │   └── repository/
            │       │       ├── AuthRepository.kt
            │       │       ├── BillRepository.kt
            │       │       ├── SplitRepository.kt
            │       │       └── AiRepository.kt
            │       └── ui/
            │           ├── theme/Theme.kt           # Material 3 校园清爽配色主题
            │           ├── navigation/AppNavHost.kt # 登录态路由 + 4 Tab 底部导航 + 设置页
            │           ├── auth/AuthScreen.kt & AuthViewModel.kt
            │           ├── dashboard/DashboardScreen.kt, DashboardViewModel.kt, AnalyticsCharts.kt
            │           ├── bills/AddEditBillSheet.kt, BillsScreen.kt, BillsViewModel.kt
            │           ├── splits/SplitsScreen.kt, OcrReviewScreen.kt, SplitsViewModel.kt
            │           ├── ai/AiAdvisorScreen.kt, FileDesensitizePreviewDialog.kt, AiViewModel.kt
            │           └── settings/SettingsScreen.kt, SettingsViewModel.kt
            └── test/java/com/campusledger/app/      # 纯 JVM 单测（GitHub Actions 必跑）
                ├── core/UrlNormalizerTest.kt
                ├── core/MoneyFormatTest.kt
                ├── data/NetworkAuthInterceptorTest.kt
                ├── ui/splits/OcrValidationTest.kt
                └── ui/ai/AiConfigFallbackTest.kt
```

---

### Task 1: Android 工程骨架、动态 Base URL 网络层、本地加密存储与 GitHub 云构建

**Files:**
- Create: `android/settings.gradle.kts`, `android/build.gradle.kts`, `android/gradle.properties`, `android/gradle/wrapper/gradle-wrapper.properties`, `android/app/build.gradle.kts`
- Create: `android/app/src/main/AndroidManifest.xml`, `android/app/src/main/res/xml/network_security_config.xml`, `android/app/src/debug/res/xml/network_security_config.xml`, `android/app/src/main/res/xml/file_paths.xml`
- Create: `android/app/src/main/java/com/campusledger/app/core/UrlNormalizer.kt`, `MoneyFormat.kt`, `SecurePrefs.kt`
- Create: `android/app/src/main/java/com/campusledger/app/data/remote/NetworkClient.kt`, `ApiService.kt`
- Create: `android/app/src/main/java/com/campusledger/app/CampusLedgerApp.kt`, `MainActivity.kt`, `ui/theme/Theme.kt`
- Create: `.github/workflows/android-apk.yml`
- Test: `android/app/src/test/java/com/campusledger/app/core/UrlNormalizerTest.kt`, `MoneyFormatTest.kt`

**Interfaces:**
- Consumes: 后端 Plan 全部 API 路径约定与 `GET /health`
- Produces:
  - `UrlNormalizer.normalizeBaseUrl(raw: String): Result<String>`（自动补尾斜杠供 Retrofit 使用，拒绝对空串/非 http(s) 协议崩溃）
  - `MoneyFormat.parseYuanToCents(raw: String): Int?`、`MoneyFormat.formatCents(cents: Int, withSymbol: Boolean = true): String`
  - `AppPreferences` 接口及其加密实现 `SecurePrefs`（读写 `token`, `username`, `serverBaseUrl`, `aiBaseUrl`, `aiApiKey`, `aiModelName`, `aiProviderPreset`, `aiPersona`, `aiDesensitized`；抽接口以便纯 JVM 单元测试注入内存假实现，不依赖 Android Keystore）
  - `NetworkClient`（含 `DynamicBaseUrlInterceptor`、`AuthInterceptor`、401 过期回调流 `unauthorizedEvents: SharedFlow<Unit>`、严格脱敏日志）
  - `.github/workflows/android-apk.yml`（支持从 Repository Variables `DEFAULT_API_BASE_URL` 注入 `BuildConfig.DEFAULT_API_BASE_URL`，运行 `testDebugUnitTest` + `assembleDebug`，上传 `campus-ledger-debug.apk` Artifact）

- [ ] **Step 1: 编写 URL 规范化与金额整数分单测 `UrlNormalizerTest.kt`、`MoneyFormatTest.kt`**

测试须覆盖（含 Review Focus #1 与 #3 金额核心）：
```kotlin
@Test fun normalizeBaseUrl_handlesWhitespaceTrailingSlashAndRejectsInvalid() {
    assertEquals("https://ledger.example.com/", UrlNormalizer.normalizeBaseUrl("  https://ledger.example.com  ").getOrThrow())
    assertTrue(UrlNormalizer.normalizeBaseUrl("not-a-url").isFailure)
    assertTrue(UrlNormalizer.normalizeBaseUrl("ftp://example.com").isFailure)
}

@Test fun parseYuanToCents_avoidsFloatingPointTruncation() {
    assertEquals(1999, MoneyFormat.parseYuanToCents("19.99"))
    assertEquals(1, MoneyFormat.parseYuanToCents("0.01"))
    assertNull(MoneyFormat.parseYuanToCents("-5.00"))
    assertNull(MoneyFormat.parseYuanToCents("12.3.4"))
    assertEquals("¥19.99", MoneyFormat.formatCents(1999))
}
```

- [ ] **Step 2: 创建 Android Gradle 工程骨架、Manifest、网络层、安全存储与最小可启动 `MainActivity`**

关键要求：
- `app/build.gradle.kts` 从 `-PdefaultApiBaseUrl` 或环境变量读取 `DEFAULT_API_BASE_URL`（默认 `"http://10.0.2.2:8000/"`）生成 `BuildConfig.DEFAULT_API_BASE_URL`。
- `DynamicBaseUrlInterceptor` 在每次请求时读取 `SecurePrefs.getServerBaseUrl()`，用 `HttpUrl.toHttpUrlOrNull()` 重写请求目标的 `scheme`、`host`、`port`，确保改完服务器地址立刻生效无需重启 App。
- `.github/workflows/android-apk.yml` 在 `push`（`android/**`）和 `workflow_dispatch` 触发，使用 `actions/setup-java@v4`（Temurin 17）+ `gradle/actions/setup-gradle@v4`（`gradle-version: '8.9'`），执行 `gradle -p android testDebugUnitTest assembleDebug` 并上传 APK。

- [ ] **Step 3: 校验 YAML 语法并在推送 GitHub 后确认 Actions 首次绿灯产出 APK**

Run (local check): `python -c "import yaml; yaml.safe_load(open('.github/workflows/android-apk.yml', encoding='utf-8')); print('YAML_OK')"`
Expected: 本地输出 `YAML_OK`；推送到 GitHub 后 Actions `android-apk` 流程通过并生成可下载的 `campus-ledger-debug.apk`。

- [ ] **Step 4: 提交代码**

```bash
git add android/ .github/workflows/android-apk.yml
git commit -m "feat(android): scaffold Compose app, dynamic networking, secure prefs, and APK CI"
```

---

### Task 2: 轻量注册登录页、服务器连通性测试、401 自动登出与四栏主框架

**Files:**
- Create: `android/app/src/main/java/com/campusledger/app/data/remote/dto/AuthDtos.kt`
- Create: `android/app/src/main/java/com/campusledger/app/data/repository/AuthRepository.kt`
- Create: `android/app/src/main/java/com/campusledger/app/ui/auth/AuthViewModel.kt`, `AuthScreen.kt`
- Create: `android/app/src/main/java/com/campusledger/app/ui/navigation/AppNavHost.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/data/remote/ApiService.kt`, `MainActivity.kt`
- Test: `android/app/src/test/java/com/campusledger/app/data/NetworkAuthInterceptorTest.kt`

**Interfaces:**
- Consumes: Task 1 的 `NetworkClient`, `SecurePrefs`, `UrlNormalizer`；后端 `/health`, `/api/v1/auth/register`, `/api/v1/auth/login`, `/api/v1/auth/me`, `/api/v1/demo/load`, `/api/v1/demo/clear`
- Produces:
  - `AuthRepository`（`login`, `register`, `checkHealth`, `loadDemoData`, `clearDemoData`, `logout`）
  - `AppNavHost` 根导航：未登录显示 `AuthScreen`，已登录显示带底部 4 Tab（`洞察` / `账单` / `分账` / `AI 顾问`）及右上角设置入口的主脚手架，监听 `unauthorizedEvents` 自动清 Token 回登录页

- [ ] **Step 1: 编写 401 自动登出与认证头注入单测 `NetworkAuthInterceptorTest.kt`**

测试须覆盖（含 Review Focus #2）：
- 使用 `MockWebServer` 模拟后端返回 200 时自动附加 `Authorization: Bearer <token>` 头；模拟返回 401 时触发 `unauthorizedEvents` 并清空存储中的 Token，避免死循环。

- [ ] **Step 2: 实现 `AuthDtos.kt`、`AuthRepository.kt`、`AuthViewModel.kt`、`AuthScreen.kt` 与 `AppNavHost.kt`**

关键要求：
- `AuthScreen` 支持用户名 + 密码切换“登录 / 注册”、表单校验（用户名 3-32 位、密码 ≥6 位），底部提供折叠面板“配置服务器地址”，内含输入框、保存与“测试连接（调用 `/health`）”按钮及清晰状态提示。
- `AppNavHost` 为 4 个 Tab 预留清晰路由入口并挂载到 `MainActivity`。

- [ ] **Step 3: 审查并在 GitHub Actions 验证 `testDebugUnitTest` + `assembleDebug` 通过**

Expected: GitHub Actions 绿灯，真机安装后可测试连通后端、完成注册登录与切换 Tab。

- [ ] **Step 4: 提交代码**

```bash
git add android/
git commit -m "feat(android): implement login/register, server health check, and 4-tab navigation"
```

---

### Task 3: 洞察首页（Canvas 图表 + 预算预警 + 预测）与完整日常记账页（导入/手写自定义收支与分类/规则学习）

**Files:**
- Create: `android/app/src/main/java/com/campusledger/app/data/remote/dto/BillDtos.kt`, `AnalyticsDtos.kt`
- Create: `android/app/src/main/java/com/campusledger/app/data/repository/BillRepository.kt`
- Create: `android/app/src/main/java/com/campusledger/app/ui/dashboard/AnalyticsCharts.kt`, `DashboardViewModel.kt`, `DashboardScreen.kt`
- Create: `android/app/src/main/java/com/campusledger/app/ui/bills/AddEditBillSheet.kt`, `BillsViewModel.kt`, `BillsScreen.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/data/remote/ApiService.kt`, `ui/navigation/AppNavHost.kt`

**Interfaces:**
- Consumes: Task 1–2 的网络/认证基础设施；后端 `/api/v1/analytics/monthly`, `/api/v1/bills/*`, `/api/v1/categories`, `/api/v1/budget`, `/api/v1/demo/load`
- Produces:
  - `DashboardScreen`：月份切换器、右下角醒目 **“+ 记一笔” FAB**、空数据引导卡片（含“一键载入模拟大学生数据”和“导入账单”按钮）、月度预算进度条与 80%/100% 预警横幅、月底结余预测卡片（带置信度标签）、Compose `Canvas` 分类占比环图与每日趋势柱/折线图、“拿铁因子”高频消费卡片、大额异常列表。
  - `AddEditBillSheet`（通用手写自定义收支弹窗，首页与账单页均可唤起）：顶部 `支出 / 收入` 分段切换、自定义物品/消费名称输入框、金额输入框（`MoneyFormat.parseYuanToCents` 精确校验）、日期时间选择、可选商家与备注栏、分类 Chip 网格（合并预设分类 + 用户自定义分类 + **“+ 自定义分类”内联新建/长按删除**入口），支持新增与全字段编辑已有账单。
  - `BillsScreen`：系统文件选择器（`ActivityResultContracts.OpenDocument` 支持 `.csv`/`.xlsx`）上传导入并弹窗展示“新增/重复/跳过”统计、右下角“+ 记一笔” FAB、支出/收入与分类筛选条、点击账单可完整编辑或改分类（含“记住该商户分类”与“同步修正历史同商户账单”复选框）及删除、快捷预算设置弹窗。

- [ ] **Step 1: 实现 DTO、Repository 与两页 ViewModel 状态管理**

关键要求：
- 导入文件前先校验扩展名（`.csv` / `.xlsx`）与文件大小 ≤ 10MB，非支持格式直接提示不发无效请求（覆盖 Review Focus #3）。
- 账单导入、手动新增、删除或修改分类成功后，触发共享刷新信号或重拉当前月统计，确保切回“洞察 Tab”数据实时同步。

- [ ] **Step 2: 实现 `AnalyticsCharts.kt`、`DashboardScreen.kt` 与 `BillsScreen.kt` 并接入 `AppNavHost`**

关键要求：
- `AnalyticsCharts.kt` 使用原生 Jetpack Compose `Canvas` 绘制分类甜甜圈环图（含图例与百分比）与每日支出柱状/折线趋势图，空数据时优雅显示占位提示不崩溃。

- [ ] **Step 3: 审查并通过 GitHub Actions 编译与单测验证**

Expected: GitHub Actions 绿灯，真机一键载入演示数据后首页图表、预算预警、预测卡片及账单改分类规则全流程可用。

- [ ] **Step 4: 提交代码**

```bash
git add android/
git commit -m "feat(android): build insights dashboard charts and bill import/categorization tab"
```

---

### Task 4: 双模式小票/外卖截图上传、人工微调、智能 AA 分账与宿舍清账

**Files:**
- Create: `android/app/src/main/java/com/campusledger/app/core/ImageCompressor.kt`
- Create: `android/app/src/main/java/com/campusledger/app/data/remote/dto/SplitDtos.kt`
- Create: `android/app/src/main/java/com/campusledger/app/data/repository/SplitRepository.kt`
- Create: `android/app/src/main/java/com/campusledger/app/ui/splits/SplitFormValidator.kt`
- Create: `android/app/src/main/java/com/campusledger/app/ui/splits/SplitsViewModel.kt`, `SplitsScreen.kt`, `OcrReviewScreen.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/data/remote/ApiService.kt`, `ui/navigation/AppNavHost.kt`
- Test: `android/app/src/test/java/com/campusledger/app/ui/splits/OcrValidationTest.kt`

**Interfaces:**
- Consumes: Task 1 的 `MoneyFormat`、Task 2 的主框架；后端 `/api/v1/splits/ocr`, `/groups`, `/bills`, `/settlement`, `/settlements`, `/settle-all`
- Produces:
  - `ImageCompressor.compressForOcr(context, uri, maxEdge = 1280, quality = 85): File`（EXIF 方向校正 + 等比缩放 + JPEG 压缩）
  - `SplitFormValidator.validate(title, payer, items, extraFeeCents): SplitValidationResult`（校验商品非空、每项金额 > 0、每项至少勾选 1 位参与人、实付总计 > 0）
  - `SplitsScreen`：分账组切换/新建（含自定义室友列表）、组内未结清总览与“最少转账清账卡片”（展示优化前后笔数对比、每条转账旁的“标记已还”按钮、已还记录撤销入口、“复制微信群结算文案”到剪贴板、“整组一键结清”二次确认弹窗）、组内分账单列表与“拍小票 / 选外卖截图 / 手动分账”入口。
  - `OcrReviewScreen`：模式切换（自动/纸质小票/外卖截图）、原图缩略图预览、`diff_cents != 0` 高亮核对提醒条、可增删改商品明细列表（商品名 + 金额 + 每项参与室友多选 Chip + 一键全员平摊）、识别出的配送/打包费与满减优惠可编辑区、垫付人选择与实时每人应付试算。

- [ ] **Step 1: 编写分账微调表单校验单测 `OcrValidationTest.kt`**

测试须覆盖（含 Review Focus #4）：
- 商品列表为空、某商品金额为 0 或非法、某商品未勾选任何参与人、或负优惠大于商品总额导致实付 ≤ 0 时，`SplitFormValidator.validate` 返回具体错误定位；合法数据（含外卖配送费 + 满减净优惠）校验通过。

- [ ] **Step 2: 实现 `ImageCompressor.kt`、`SplitDtos.kt`、`SplitRepository.kt`、`SplitsViewModel.kt`、`SplitsScreen.kt` 与 `OcrReviewScreen.kt`**

关键要求：
- 拍照使用 `ActivityResultContracts.TakePicture` + `FileProvider`（避免旧版存储权限问题）；相册使用 `ActivityResultContracts.PickVisualMedia`（无需申请敏感相册全盘权限）。
- 图片上传结束后无论成功失败均在 `finally` 删除缓存压缩文件。

- [ ] **Step 3: 审查并通过 GitHub Actions 单测与 APK 编译验证**

Expected: GitHub Actions 绿灯，真机可拍纸质小票、选美团/饿了么外卖截图、微调商品与优惠、保存分账并完成单笔还款确认与微信文本复制。

- [ ] **Step 4: 提交代码**

```bash
git add android/
git commit -m "feat(android): implement dual-mode receipt/takeout OCR review, AA split, and settlement UI"
```

---

### Task 5: AI 消费顾问页（月度分析 + 导出账单文件强脱敏读取）与设置页

**Files:**
- Create: `android/app/src/main/java/com/campusledger/app/data/remote/dto/AiDtos.kt`
- Create: `android/app/src/main/java/com/campusledger/app/data/repository/AiRepository.kt`
- Create: `android/app/src/main/java/com/campusledger/app/ui/ai/AiPresets.kt`, `AiViewModel.kt`, `AiAdvisorScreen.kt`, `FileDesensitizePreviewDialog.kt`
- Create: `android/app/src/main/java/com/campusledger/app/ui/settings/SettingsViewModel.kt`, `SettingsScreen.kt`
- Modify: `android/app/src/main/java/com/campusledger/app/data/remote/ApiService.kt`, `ui/navigation/AppNavHost.kt`
- Test: `android/app/src/test/java/com/campusledger/app/ui/ai/AiConfigFallbackTest.kt`

**Interfaces:**
- Consumes: Task 1 的 `AppPreferences`, `UrlNormalizer`，Task 2 的 `AuthRepository`；后端 `/api/v1/ai/test`, `/api/v1/ai/analyze`, `/api/v1/ai/desensitize-file`, `/api/v1/ai/analyze-file`, `/api/v1/ai/reports`
- Produces:
  - `AiPresets`：内置预设模板（DeepSeek、通义千问 DashScope、Kimi Moonshot、智谱 GLM、硅基流动、本地 Ollama 提示“仅限本地开发或同机部署后端”、自定义 OpenAI 兼容）。
  - `AiAdvisorScreen`：提供两种分析入口 Tab/卡片——① **按月账单洞察**（月份选择 + 点评风格 `温和鼓励`/`客观理性`/`毒舌省钱教练` + 脱敏徽章）；② **读取账单导出文件分析（自动强脱敏）**（点击用 `OpenDocument` 选择微信/支付宝 CSV/XLSX → 先调 `/api/v1/ai/desensitize-file` 弹出 `FileDesensitizePreviewDialog` 展示脱敏计数如实名/单号/手机/转账名 + 前 15 行脱敏样本 → 用户点“确认脱敏无误，开始 AI 分析”调用 `/api/v1/ai/analyze-file`，无 Key 时同样可一键触发离线规则简报）；下方展示 Markdown 分段报告卡片与历史报告列表（区分“月度分析 / 文件分析”标签）。
  - `SettingsScreen`：自定义 AI 模型配置区（预设下拉自动回填 Base URL & Model、密码掩码 API Key 输入框、默认脱敏开关、“测试连接”按钮）、服务器地址配置与连通性测试、演示数据一键载入/清空、退出登录按钮。

- [ ] **Step 1: 编写 AI 未配 Key 兜底与配置状态单测 `AiConfigFallbackTest.kt`**

测试须覆盖（含 Review Focus #5）：
- 当 `apiKey` 为空时请求构建逻辑阻止直接发云端请求并标记需要引导配置或允许触发 `use_offline_fallback = true`；校验预设切换自动填充正确 `baseUrl` 与 `modelName` 且脱敏默认值为 `true`。

- [ ] **Step 2: 实现 `AiDtos.kt`、`AiRepository.kt`、`AiPresets.kt`、`AiAdvisorScreen.kt`、`SettingsScreen.kt` 并接入导航**

关键要求：
- 仅在调用 `/api/v1/ai/test` 与 `/api/v1/ai/analyze`（非离线模式）时从 `SecurePrefs` 读取 `apiKey` 随 HTTPS 请求体发送；UI 中 API Key 默认密码遮罩，带眼睛切换显示。

- [ ] **Step 3: 审查并通过 GitHub Actions 单测与 APK 编译验证**

Expected: GitHub Actions 绿灯，真机可配置 DeepSeek/通义千问等模型并一键测试连通、生成脱敏消费分析报告、查看历史报告，以及无 Key 时使用离线简报。

- [ ] **Step 4: 提交代码**

```bash
git add android/
git commit -m "feat(android): add customizable AI spending advisor and secure settings screen"
```

---

### Task 6: 端到端联调打磨、统一异常处理与最终验收发版

**Files:**
- Modify: `android/app/src/main/java/com/campusledger/app/ui/`（补齐全局 Snackbar 错误提示、加载骨架/进度态、网络超时重试按钮与空状态文案）
- Create: `README.md`（位于 `D:\python\README.md`，汇总项目简介、多语言架构图、本地后端启动、阿里云宝塔部署步骤、GitHub Actions APK 云构建说明与答辩演示脚本）

**Interfaces:**
- Consumes: 后端 Plan Task 1–8 + 安卓 Plan Task 1–5 全部产物
- Produces: 可直接用于课程提交与现场答辩的完整代码库、自动化 CI 与部署文档

- [ ] **Step 1: 全量联调验收检查（真机 APK 对接阿里云宝塔 HTTPS 后端）**

按答辩路线逐项验证：
1. 新建用户注册登录 → 首页点击“一键载入模拟大学生数据” → 查看分类环图、趋势图、预算预警、月底预测与异常标记。
2. 账单页导入一份真实微信或支付宝 CSV → 修改一笔分类并勾选记住规则 → 验证历史同步修正；再点击“+ 记一笔”新建一个自定义分类并手写记录一笔自定义物品支出与一笔自定义收入。
3. 分账页分别测试 1 张纸质小票 + 1 张美团/饿了么外卖截图 → 验证商品/配送费/满减识别与人工微调 → 保存后查看最少转账清账方案、单笔标记已还与复制微信文案。
4. 设置页填入 DeepSeek/通义千问 API Key 并点击“测试连接” → AI 顾问页分别验证“按月分析”与“直接选取微信/支付宝导出账单文件 → 预览脱敏计数与样本 → 确认发给 AI 分析”并查看历史记录。
5. 登录宝塔面板观察 Docker 容器内存占用，确认 OCR 后内存自动回落、同机已有备案网站响应完全正常。

- [ ] **Step 2: 确认 GitHub Actions 两条工作流全部绿灯并归档演示版 APK**

Expected: `backend-ci.yml` 与 `android-apk.yml` 均 PASS，产出最终演示用 `campus-ledger-debug.apk`。

- [ ] **Step 3: 编写根 `README.md` 并最终提交**

```bash
git add README.md android/
git commit -m "docs: add project README and complete end-to-end polish"
```
