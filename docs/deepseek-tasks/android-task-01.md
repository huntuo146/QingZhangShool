# DeepSeek 编码任务单 — 安卓 Task 1：Kotlin Compose 骨架、动态服务器网络层、本地加密存储与 GitHub 云编 APK

你现在开始负责 **轻账校园（CampusLedger）** 的原生安卓客户端 **Task 1**（Python 后端 8 个 Task 已全部完工并通过 50/50 测试）。

> **【重要环境说明】**：
> 1. 本地 Windows 环境**没有安装 JDK / Android Studio**，本项目安卓端全部依赖 **GitHub Actions (`ubuntu-latest`, JDK 17 + Gradle 8.9)** 在云端编译 APK 和跑 JVM 单元测试——**不要提交二进制 `gradle-wrapper.jar`**，工作流使用 `gradle/actions/setup-gradle@v4` 指定 `gradle-version: '8.9'` 直接执行 `gradle`。
> 2. GitHub Actions 运行在海外机房，因此在 `settings.gradle.kts` 中保持官方 `google()` 与 `mavenCentral()` 即可（不要把阿里 Maven 放第一位以免海外 Runner 反而超时，可在注释里留国内本地开发镜像说明）；若你在本地需要运行任何 Python 工具校验 YAML，安装依赖仍优先走清华 PyPI 源 `https://pypi.tuna.tsinghua.edu.cn/simple`。
> 3. 请务必一次性写对全部 Gradle 插件版本、资源 XML 与包名，确保**首次推上 GitHub Actions 即可编译出 `campus-ledger-debug.apk` 并跑绿全部单测**！

## 1. 锁定版本矩阵（严禁随意更换导致编译报错）
- 包名：`com.campusledger.app`
- `Gradle`：`8.9`
- `Android Gradle Plugin (AGP)`：`8.7.2`
- `Kotlin`：`2.0.21`（使用 `org.jetbrains.kotlin.plugin.compose` 插件，**严禁写旧版 `composeOptions { kotlinCompilerExtensionVersion = ... }`**）
- `compileSdk = 35`、`targetSdk = 35`、`minSdk = 26`、`JavaVersion.VERSION_17`、`jvmTarget = "17"`
- 依赖：
  - `androidx.compose:compose-bom:2024.10.01`（`ui`, `ui-graphics`, `ui-tooling-preview`, `material3`, `material-icons-extended`）
  - `androidx.core:core-ktx:1.15.0`
  - `androidx.activity:activity-compose:1.9.3`
  - `androidx.lifecycle:lifecycle-runtime-ktx:2.8.7`、`lifecycle-runtime-compose:2.8.7`、`lifecycle-viewmodel-compose:2.8.7`
  - `androidx.navigation:navigation-compose:2.8.3`
  - `com.squareup.retrofit2:retrofit:2.11.0`、`com.squareup.retrofit2:converter-gson:2.11.0`
  - `com.squareup.okhttp3:okhttp:4.12.0`、`com.squareup.okhttp3:logging-interceptor:4.12.0`
  - `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0`
  - `androidx.security:security-crypto:1.1.0-alpha06`
  - `androidx.exifinterface:exifinterface:1.3.7`
  - 单测：`junit:junit:4.13.2`、`com.squareup.okhttp3:mockwebserver:4.12.0`、`org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0`

## 2. 需要创建的文件列表（根目录 `D:\python`）
1. `.github/workflows/android-apk.yml`
2. `android/settings.gradle.kts`
3. `android/build.gradle.kts`
4. `android/gradle.properties`
5. `android/gradle/wrapper/gradle-wrapper.properties`
6. `android/app/build.gradle.kts`
7. `android/app/src/main/AndroidManifest.xml`
8. `android/app/src/main/res/values/strings.xml`
9. `android/app/src/main/res/values/themes.xml`
10. `android/app/src/main/res/drawable/ic_app_icon.xml`
11. `android/app/src/main/res/xml/network_security_config.xml`
12. `android/app/src/debug/res/xml/network_security_config.xml`
13. `android/app/src/main/res/xml/file_paths.xml`
14. `android/app/src/main/java/com/campusledger/app/core/UrlNormalizer.kt`
15. `android/app/src/main/java/com/campusledger/app/core/MoneyFormat.kt`
16. `android/app/src/main/java/com/campusledger/app/core/SecurePrefs.kt`
17. `android/app/src/main/java/com/campusledger/app/data/remote/ApiService.kt`
18. `android/app/src/main/java/com/campusledger/app/data/remote/NetworkClient.kt`
19. `android/app/src/main/java/com/campusledger/app/ui/theme/Theme.kt`
20. `android/app/src/main/java/com/campusledger/app/CampusLedgerApp.kt`
21. `android/app/src/main/java/com/campusledger/app/MainActivity.kt`
22. `android/app/src/test/java/com/campusledger/app/core/UrlNormalizerTest.kt`
23. `android/app/src/test/java/com/campusledger/app/core/MoneyFormatTest.kt`

## 3. 各文件精确规范

### 3.1 Gradle 配置与资源防踩坑
- `android/gradle.properties`：启用 `org.gradle.jvmargs=-Xmx2048m`、`android.useAndroidX=true`、`kotlin.code.style=official`、`android.nonTransitiveRClass=true`。
- `android/gradle/wrapper/gradle-wrapper.properties`：指向 `distributionUrl=https\://services.gradle.org/distributions/gradle-8.9-bin.zip`。
- `android/app/build.gradle.kts`：
  - `buildFeatures { compose = true; buildConfig = true }`
  - 读取 Gradle 属性 `defaultApiBaseUrl` 或环境变量 `DEFAULT_API_BASE_URL`（为空时默认 `"http://10.0.2.2:8000/"`），去除空白并保证以 `/` 结尾后通过 `buildConfigField("String", "DEFAULT_API_BASE_URL", "\"$escapedUrl\"")` 注入！
- **资源零缺失保证**：
  - `res/values/themes.xml`：`Theme.CampusLedger` 继承自框架内置 `android:Theme.Material.Light.NoActionBar`（无需引入 XML Material Components 库，杜绝 `aapt2` 找不到父主题错误）。
  - `res/drawable/ic_app_icon.xml`：提供一个简洁的 108dp VectorDrawable（绿色/青色校园钱包图标），`AndroidManifest.xml` 中 `android:icon="@drawable/ic_app_icon"`、`android:roundIcon="@drawable/ic_app_icon"`，避免缺少二进制 PNG mipmap 导致构建失败。
  - `AndroidManifest.xml`：声明 `android:name=".CampusLedgerApp"`、`INTERNET` 权限、`android:networkSecurityConfig="@xml/network_security_config"`，并预先配置 `androidx.core.content.FileProvider`（`authorities="${applicationId}.fileprovider"`、`resource="@xml/file_paths"`）供 Task 4 拍照复用。
  - `src/main/res/xml/network_security_config.xml`：`<base-config cleartextTrafficPermitted="false" />`（Release 强制 HTTPS）。
  - `src/debug/res/xml/network_security_config.xml`：`<base-config cleartextTrafficPermitted="true" />`（Debug 允许局域网 HTTP 联调）。

### 3.2 `core/UrlNormalizer.kt`（Review Focus #1）
- `object UrlNormalizer`:
  - `fun normalizeBaseUrl(raw: String): Result<String>`：
    - `trim()` 去前后空格，空串返回 `Result.failure`。
    - 使用 `java.net.URI` 校验：仅允许 `http` / `https` 协议、必须有非空 `host`、禁止 `userInfo`（防凭据注入）、端口合法（若存在须在 `1..65535`）。
    - 保留协议、主机、可选端口与路径（去除多余尾斜杠后强制补一个 `/` 供 Retrofit 要求，移除 query/fragment），返回 `Result.success(normalized)`。任何非法输入绝不抛出未捕获异常。

### 3.3 `core/MoneyFormat.kt`（Review Focus #3）
- `object MoneyFormat`:
  - `fun parseYuanToCents(raw: String): Int?`：
    - 去除首尾空白、前导 `¥`/`￥`、逗号 `,`/`，`，空串或带负号返回 `null`。
    - 严格正则匹配 `^\d+(?:\.\d{1,2})?$`，使用 `BigDecimal` 精确 `movePointRight(2)` 转 `Int`（必须 `> 0` 且不溢出 `Int.MAX_VALUE`，否则返回 `null`）。严禁使用 `Double * 100`！
  - `fun formatCents(cents: Int, withSymbol: Boolean = true): String`：
    - 纯整数 `Long` 运算格式化（处理 `Int.MIN_VALUE` 也不溢出），例如 `1999` → `"¥19.99"`、`-50` → `"-¥0.50"`、`withSymbol = false` 时返回 `"19.99"` / `"-0.50"`。

### 3.4 `core/SecurePrefs.kt`（抽象接口便于纯 JVM 单测！）
- 接口 `interface AppPreferences`：
  - `var token: String?`
  - `var username: String?`
  - `var serverBaseUrl: String`（未配置时返回 `BuildConfig.DEFAULT_API_BASE_URL`）
  - `var aiProviderPreset: String`（默认 `"deepseek"`）
  - `var aiBaseUrl: String`（默认 `"https://api.deepseek.com/v1"`）
  - `var aiApiKey: String`（默认 `""`）
  - `var aiModelName: String`（默认 `"deepseek-chat"`）
  - `var aiPersona: String`（默认 `"rational"`）
  - `var aiDesensitized: Boolean`（默认 `true`）
  - `fun clearSession()`（清空 `token` 与 `username`，保留服务器地址与 AI 配置）
- 实现类 `class SecurePrefs(context: Context, defaultBaseUrl: String = BuildConfig.DEFAULT_API_BASE_URL) : AppPreferences`：
  - 使用 `EncryptedSharedPreferences` + `MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()`（若个别模拟器 Keystore 不可用安全回退私有 `MODE_PRIVATE` SharedPreferences 防闪退）。

### 3.5 `data/remote/ApiService.kt` 与 `data/remote/NetworkClient.kt`
- `ApiService.kt`：先定义 `HealthResponse(val status: String, val version: String)` 与 `@GET("health") suspend fun health(): HealthResponse`（后续 Task 2–5 持续往此接口追加端点，所有相对路径不加前导 `/` 以便配合动态 Base URL 的子路径）。
- `NetworkClient.kt`：
  - `class DynamicBaseUrlInterceptor(private val prefs: AppPreferences) : Interceptor`：每次请求读取 `prefs.serverBaseUrl`，用 `toHttpUrlOrNull()` 重写请求 `scheme`、`host`、`port`（以及前缀路径段），支持运行时免重启切换后端服务器！
  - `class AuthInterceptor(private val prefs: AppPreferences, private val onUnauthorized: () -> Unit) : Interceptor`：若 `prefs.token` 非空且请求头尚无 `Authorization`，附加 `Authorization: Bearer <token>`；收到 HTTP `401` 且路径不是 `api/v1/auth/login` / `api/v1/auth/register` 时调用 `prefs.clearSession()` 并触发 `onUnauthorized()`。
  - **密钥与 Token 零日志泄漏**：`HttpLoggingInterceptor` 仅使用 `Level.BASIC`（只记方法/URL/状态码，绝不打印请求体中的 `api_key`），并显式 `redactHeader("Authorization")`！
  - `class NetworkClient(private val prefs: AppPreferences)` 暴露 `val unauthorizedEvents: SharedFlow<Unit>`、`val okHttpClient: OkHttpClient`（connectTimeout 15s, readTimeout 60s, writeTimeout 60s）与 `val apiService: ApiService`。

### 3.6 `Theme.kt`、`CampusLedgerApp.kt` 与 `MainActivity.kt`
- `Theme.kt`：清爽现代的校园 Material 3 浅色主题（青绿/翡翠主色，干净卡片背景）。
- `CampusLedgerApp.kt`：轻量手动依赖容器 `AppContainer(context)`，持有 `prefs: AppPreferences` 与 `networkClient: NetworkClient`，在 `Application.onCreate()` 初始化。
- `MainActivity.kt`：最小可启动 Compose 页面，展示应用标题“轻账校园 CampusLedger”、当前默认服务器地址与一个调用 `GET /health` 的连通测试按钮（Task 2 将无缝替换为完整导航与登录/四栏页面）。

### 3.7 `.github/workflows/android-apk.yml`
- 名称：`Android APK Build`
- 触发：`push`（`main` 分支，路径 `android/**`、`.github/workflows/android-apk.yml`）、`pull_request`（同路径）以及 `workflow_dispatch`（支持可选输入 `default_api_base_url`）。
- Job `build-apk`（`runs-on: ubuntu-latest`）：
  1. `actions/checkout@v4`
  2. `actions/setup-java@v4`（`distribution: 'temurin'`, `java-version: '17'`）
  3. `gradle/actions/setup-gradle@v4`（`gradle-version: '8.9'`）
  4. 计算 `API_URL`（优先手动输入 `inputs.default_api_base_url`，其次仓库变量 `vars.DEFAULT_API_BASE_URL`，最后默认 `"http://10.0.2.2:8000/"`）
  5. 运行单测与编包：`gradle -p android -PdefaultApiBaseUrl="$API_URL" testDebugUnitTest assembleDebug --stacktrace`
  6. 使用 `actions/upload-artifact@v4` 上传 `android/app/build/outputs/apk/debug/app-debug.apk`（命名 `campus-ledger-debug-apk`，保留 30 天）与测试报告。

### 3.8 JVM 单元测试（`UrlNormalizerTest.kt`、`MoneyFormatTest.kt`）
- `UrlNormalizerTest.kt`：覆盖前后空格、自动补尾斜杠、带端口与子路径、拒绝空串/`ftp://`/缺少主机/含凭据 `user:pass@host`/非法端口。
- `MoneyFormatTest.kt`：覆盖 `"19.99" -> 1999`、`"0.01" -> 1`、`"¥1,234.50" -> 123450`、拒绝负数/0/三位小数 `"1.234"`/非法字符 `"12.3.4"`；覆盖 `formatCents` 正数、零、负数与 `withSymbol=false`。

## 4. 验收标准
完成后我将：
1. 逐文件审查 Gradle 版本矩阵、资源 XML、`UrlNormalizer`/`MoneyFormat`/`SecurePrefs`/`NetworkClient` 安全实现与工作流 YAML 语法；
2. 协助推送到你的 GitHub 仓库触发 **Backend CI** 与 **Android APK Build**，确认两条云流水线全部绿灯并生成可下载的 `campus-ledger-debug-apk`！
