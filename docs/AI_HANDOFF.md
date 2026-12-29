# 轻账校园（CampusLedger）AI 交接文档（AI Handoff Guide）

> **用途**：供下一位接手本项目的 AI 工程助手快速建立完整上下文，覆盖当前版本基线、全栈技术栈、仓库文档导航、核心架构契约、本地/CI/生产运维流程及避坑红线。  
> **安全声明**：本文档已严格脱敏，**不包含**任何明文 API Key、JWT 密钥、SSH 私钥、真实生产域名/服务器 IP 或个人身份信息。所有生产凭据均隔离保存在服务器 `.env`（`chmod 600`）与 GitHub Repository Secrets 中。

---

## 1. 当前项目基线（Baseline Snapshot）

- **项目名称**：轻账校园（CampusLedger）—— 面向高校学生的原生 Android 智能记账、宿舍 AA 分账与强脱敏自定义 AI 消费顾问
- **本地工作区**：`d:\ai\QingZhangShool`（主分支 `main`）
- **远程仓库**：`https://github.com/huntuo146/QingZhangShool`
- **当前已发布基线**：
  - Git `HEAD`：`8bb08b2`（`fix(update,signing): enforce persistent release signing verification, precheck APK signature, and render native update notes dialog`）
  - Android 版本：`versionName = "1.3"`，`versionCode = 19`（见 `android/app/build.gradle.kts`）
  - GitHub Release：当前正式版 `v1.3`（附件 `campus-ledger-v1.3-release.apk`，首次启用固定正式发布证书签名；历史 `v1.2` 及更早测试签名用户升级本版需先卸载旧版）
  - 生产后端：Docker 容器 `campus-ledger-backend` 运行正常（`healthy`），宿主机已持久化开启 TCP BBR（`net.core.default_qdisc=fq` + `net.ipv4.tcp_congestion_control=bbr`）；2026-12-25 已在广州宝塔 Nginx 站点反代中将 `client_max_body_size` 调至 **`60m`**，并将 `proxy_read_timeout` / `proxy_send_timeout` / `send_timeout` 由 `130s` 调至 **`180s`**（`proxy_connect_timeout` 保持 `15s`）
  - 同步状态：`README.md`、`RELEASE_NOTES.md`、`docs/deploy-baota.md` 与 `docs/tech-stack-and-structure.md` 已于 2026-12-29 同步至 `v1.3` 及 `60m / 180s` 口径；代码侧超时（见第 2.4 节）仍低于 `180s`
- **当前本地未跟踪文件提醒**：
  - `docs/tech-stack-and-structure.md`（课堂展示用技术栈与结构文档，脱敏安全，可按需决定是否提交）
  - `docs/AI_HANDOFF.md`（本交接文档，脱敏安全）
  - `docs/*.pptx`（用户本地个人课件文件，含个人姓名/学号，**切勿 `git add -A` 误提交到公开仓库！**）

---

## 2. 全栈技术栈与工程体量

### 2.1 代码与测试规模（截至 `v1.3` / `8bb08b2`，静态核查）

| 维度 | 规模 | 关键说明 |
| :--- | :--- | :--- |
| **Android 客户端** | 92 个 `.kt` 文件，约 35,918 行（`src/main` 74 文件 / 32,425 行 + `src/test` 18 文件 / 3,493 行） | `minSdk 26` / `compileSdk 35` / `targetSdk 35` / JVM 17 |
| **Python 后端** | 66 个 `.py` 文件，约 18,464 行（`backend/app` 44 文件 / 11,437 行 + `backend/tests` 22 文件 / 7,027 行） | Python 3.12，单容器部署，适配 2C2G 小内存 ECS |
| **API 路由** | 8 大模块（`backend/app/api/`），共 62 个 `@router.*` 接口 + `/health` | `/api/v1/{auth,bills,analytics,splits,recurring,goals,ai,demo}` + `/health` |
| **数据库** | SQLite 14 张关系表 | 全租户 `user_id` 隔离、外键级联、启动期无损增量迁移 |
| **自动化测试** | 静态统计 237 个测试函数（后端 `104` 个 `def test_` / 展开 `test_auth.py` 参数化后 `109` 条用例 + 安卓 `133` 个 `@Test`） | GitHub Actions 双 CI 流水线自动验证（本轮沙箱因环境 `tempfile` 异常未重跑 `pytest`） |

### 2.2 Android 客户端技术栈

- **语言与构建**：Kotlin + Gradle 8.9（不提交 `gradle-wrapper.jar`，由 CI `setup-gradle` 提供）+ R8 正式包代码/资源混淆压缩
- **UI 框架**：Jetpack Compose（BOM `2024.10.01`）+ Material 3 + Material Icons Extended + 自研 `LedgerTheme` / `AdaptiveLayout.kt` 三级响应式布局（`Compact <600dp` / `Medium 600–839dp` / `Expanded ≥840dp`，支持平板/折叠屏/分屏自适应侧栏与双栏台）+ 原生 `Canvas` 消费图表 + 原生桌面小组件（`AppWidgetProvider`）
- **架构与导航**：MVVM（`ViewModel` + `StateFlow`）+ `androidx.lifecycle` `2.8.7` + `navigation-compose` `2.8.3`
- **网络与并发**：Retrofit `2.11.0` + Gson Converter + OkHttp `4.12.0`（`NetworkClient.kt`：`connect 10s / read 135s / write 120s`）+ Kotlin Coroutines `1.9.0`
- **本地安全与媒体**：
  - `androidx.security:security-crypto:1.1.0-alpha06`（`EncryptedSharedPreferences` 加密保存 JWT 与用户 AI/视觉 API Key）
  - `EndpointVault.kt`（编译期滚动掩码混淆后端地址，运行时还原，CI 强校验 DEX 无明文生产域名）
  - `BillUploadStaging.kt`（64KB 分块暂存 + 流式 multipart 上传，支持最大 **50MB** 微信/支付宝账单零 OOM 上传）
  - `androidx.exifinterface:exifinterface:1.3.7`（小票/截图 EXIF 方向矫正 + `≤1280px` 压缩）
  - `FileProvider`（拍照缓存共享 + APK 下载后安全拉起系统安装器）
- **人机验证与自更新**：
  - 定制 `NonInterceptedCaptchaWebView` + `CaptchaJsBridge`（后台零占位跑无感验证，风控异常再无缝弹出居中不可拖拽 `Dialog`）
  - `AppUpdateManager.kt` + `ReleaseNotesParser.kt` + `UpdateAvailableDialog.kt`（GitHub Releases API + 国内三节点镜像 `gh-proxy.com` / `hk.gh-proxy.com` / `ghproxy.cfd` + `releases.atom` 镜像容灾、本地 APK 签名一致性预检与卡片化更新日志弹窗）
- **单测**：JUnit `4.13.2` + OkHttp `MockWebServer` `4.12.0` + `kotlinx-coroutines-test` `1.9.0`

### 2.3 Python 后端技术栈

- **Web 框架**：FastAPI `>=0.115.0` + Uvicorn `>=0.32.0` + Pydantic `>=2.9.0` + `python-multipart`
- **数据持久层**：SQLAlchemy `>=2.0.36` + SQLite（WAL/外键约束 + 启动期自动补列迁移）
- **数据分析与机器学习**：pandas `>=2.2.3` + openpyxl `>=3.1.5` + numpy `<2.3` + scikit-learn `>=1.5.2`
  - 微信 `.csv`/`.xlsx` 与支付宝 `.csv` 自动识别与交易单号去重；`ephemeral_upload.py` 支持 **50MB** 分块接收、CSV 增量探测编码逐行流式解析、XLSX `read_only=True` 流式读取，退出上下文立即物理销毁临时文件（分析完即焚）
  - 三级混合自动分类（用户商户规则 > 校园词典 > TF-IDF + LogisticRegression）
  - 拿铁因子分析、IQR 大额异常检测、Ridge + 线性融合月底结余预测
- **双引擎 OCR**：
  - 优先调用用户自配 OpenAI 兼容视觉大模型（`vision_ocr_service.py`）
  - 未配置或异常时自动切换本地 **OpenCV (`opencv-python-headless`) + RapidOCR (`rapidocr-onnxruntime`)** 短生命周期独立子进程（`ocr_worker.py` + `asyncio.Semaphore(1)`，防 2C2G OOM）
- **安全与外部服务**：
  - `PyJWT` + PBKDF2-SHA256（20 万轮密码哈希）
  - `httpx`（SSRF 防护：DNS/私网 IP/IPv4-mapped IPv6 拦截 + `follow_redirects=False`）
  - Resend REST API（`email_service.py`：支持国内重试/反代/代理 + **MIME CID 内联 App Logo** 彻底适配 Gmail）
  - 阿里云 ESA / 验证码 2.0 多模式验签（`captcha_service.py`：`none` / `esa_ai_captcha` / `esa_header` / `aliyun_captcha` / `webhook`）+ IP/账号/全局熔断三级防轰炸限流

### 2.4 基础设施与 CI/CD

- **边缘与网关**：阿里云 ESA（HTTPS + 无感 AI 验证码边缘验签 + API 绕过缓存）→ 宝塔 Nginx（443 反代 `127.0.0.1:8000`、**生产实盘已配置 `client_max_body_size 60m`、`proxy_read_timeout / proxy_send_timeout / send_timeout 180s`、`proxy_connect_timeout 15s`**、自定义回源头防穿透、屏蔽 `/docs`/`/redoc`/`/openapi.json`）
  - **端到端超时核对提示**：后端 `ai_service.py`（`_REQUEST_TIMEOUT_SECONDS = 120.0`，模型探测 `20.0s`）、`vision_ocr_service.py`（`VISION_TIMEOUT_SEC = 45.0`）以及客户端 `NetworkClient.kt`（`read 135s / write 120s`）目前仍低于 Nginx 的 `180s`；如需超长思考请求端到端接近 `180s`，需同步调整上述三处。
- **容器与系统**：Docker Compose（`campus-ledger-backend`，构建期阿里云 APT + 清华 PyPI + 预热 RapidOCR ONNX 模型）+ Linux 6.8 TCP BBR (`fq`) + 每日 04:00 SQLite 定时备份（`/usr/local/bin/backup-campus-ledger.sh`）
- **GitHub Actions**：
  - `.github/workflows/backend-ci.yml`：Python 3.12 跑全量 `pytest`（含 RapidOCR）与 YAML 校验
  - `.github/workflows/android-apk.yml`：JDK 17 + Gradle 8.9 跑安卓单测、从 Secret `DEFAULT_API_BASE_URL` 注入混淆域名、通过 Secrets `RELEASE_KEYSTORE_BASE64` / `RELEASE_KEYSTORE_PASSWORD` / `RELEASE_KEY_ALIAS` / `RELEASE_KEY_PASSWORD` 启用固定正式证书签名（强校验非 Debug 签名；本地与仓库零落盘）、R8 正式包编译、DEX 无明文域名审计、上传 Artifact 并自动同步 `RELEASE_NOTES.md` 发布 GitHub Release

---

## 3. 仓库文档导航（Documentation Map）

接手时建议按以下优先级查阅现有文档：

| 优先级 | 文档路径 | 定位与现状说明 |
| :--- | :--- | :--- |
| **P0（必读）** | `docs/AI_HANDOFF.md` | **本文档**：最新状态、架构契约、运维流程与避坑红线 |
| **P0（必读）** | `README.md` | `v1.3` 公开项目说明、脱敏环境变量表与构建/部署入口（已同步 `60m / 180s` 网关建议） |
| **P0（必读）** | `RELEASE_NOTES.md` | `v1.3` 正式发布说明（已同步 `180s` Nginx 建议）；**每次发新版本需同步更新**，CI 会自动用作 GitHub Release 正文 |
| **P1（常用）** | `docs/tech-stack-and-structure.md` | 已同步至 `v1.3`（`8bb08b2`）的课堂展示技术栈与结构手册 |
| **P1（运维）** | `docs/deploy-baota.md` | 阿里云 ECS + 宝塔 Nginx + Docker Compose 部署参考手册（已同步 `60m / 180s` 与屏蔽 `/docs` 生产建议） |
| **P2（历史）** | `docs/superpowers/specs/2026-12-05-campus-ledger-design.md` | 早期初版设计规格书（部分早期设计如“无邮箱注册”“10张表”已被后续迭代演进，**以当前源码与本文档为准**） |
| **P2（历史）** | `docs/superpowers/plans/2026-12-05-*.md` | 早期前后端实施计划（仅作历史参考） |
| **P2（历史）** | `docs/deepseek-tasks/*.md` | 早期分模块开发任务单（仅作历史参考） |

---

## 4. 不可破坏的核心架构契约（Invariants）

后续任何需求迭代或 Bug 修复，请务必遵守以下设计铁律：

1. **金额全整数分**：前后端数据库与接口统一使用整数分（`*_cents`）及 `BigDecimal` 格式化，**严禁**用 `Float`/`Double` 做金额累计或分摊运算；配送费/满减分摊保持最大余数法（Hamilton Method），清账保持 Min-Cash-Flow 最少转账算法。
2. **AI 隐私零落盘（BYOK）**：用户的 AI/视觉模型 API Key 只能加密存于客户端 `EncryptedSharedPreferences`，后端严禁落库、严禁打印进日志；外部大模型调用必须保留 SSRF 校验与 `follow_redirects=False`。
3. **2C2G 小内存保护**：本地 RapidOCR 必须继续走独立短生命周期子进程（`ocr_worker.py`）+ `Semaphore(1)` 串行，切勿在 FastAPI 主进程常驻加载 ONNX 模型导致 OOM。
4. **无感优先人机验证契约**：
   - 阿里云 ESA 4 个场景（`send_code` / `register` / `login` / `reset_password`）目前均为**无痕（无感）验证**，**必须**在 `backend/app/static/captcha.html` 中使用 `mode: "popup"`（阿里云官方禁止无痕模式用 `embed`）。
   - 安卓端 `CaptchaChallengeSheet.kt` 保持“单活体 `WebView` 后台零占位静默跑完 → 仅在 JS 桥回调 `onInteractiveRequired()` 时无缝切入居中不可拖拽 `Dialog` 展示滑块”的机制。
   - `android/app/proguard-rules.pro` 必须继续保留 `CaptchaJsBridge` 的 `@JavascriptInterface` 方法，否则 R8 正式包会裁剪导致回调失效。
5. **Gmail 邮件内联 Logo 与垃圾箱提示**：
   - `backend/app/services/email_service.py` 优先读取本地 `backend/app/static/brand-logo.png` 并通过 Resend `attachments` 的 `content_id: "campus-ledger-brand-logo"` 以 `cid:` 内联嵌入邮件正文，不要退回外部 HTTPS 图片直链。
   - 全链路发码成功提示统一保留「如长时间未收到验证码，请检查垃圾箱」。
6. **应用内更新与国内镜像**：
   - 设置页「检查更新」保持无副标题的干净单行入口。
   - `AppUpdateManager.kt` 保持 GitHub 直连优先 + 中国网络环境超时/失败自动弹窗询问切换国内三节点镜像（`releases.atom` 查版本 + 镜像拉 APK），且按需引导存储（Android 8~9）与「安装未知应用」（Android 8+）权限。
   - CI 发布的 Release 资产命名固定为 `campus-ledger-v<versionName>-release.apk`（`AppUpdateManager.parseReleasesAtomXml` 依赖该命名约定拼接镜像下载地址，**切勿随意修改文件名格式**）。
7. **文案规范**：面向用户的 OCR 回退提示统一使用口语化的 **「切换」**（如「自动切换本地 OCR」），不使用「兜底 / 回退」。

---

## 5. 本地开发、测试、发版与运维指南

### 5.1 本地测试环境（Windows）

- **本地有 Python 虚拟环境**：`d:\ai\QingZhangShool\.venv\Scripts\pytest.exe`
  - 运行后端测试（本机未装 RapidOCR，需跳过 `test_ocr.py`；CI 和 Docker 内会跑全量）：
    ```powershell
    .venv\Scripts\pytest.exe backend/tests -q --ignore=backend/tests/test_ocr.py
    ```
    基线预期：**97 个测试函数 / 展开参数化 102 条用例全绿**（CI 含 `test_ocr.py` 7 条共 **104 个测试函数 / 109 条用例**）。
- **本地无 JDK / Gradle**：Android 编译、133 个 JVM `@Test`、R8 正式包、固定签名校验与 DEX 审计全部交给 GitHub Actions `Android APK Build` 执行。修改 Kotlin 代码前务必仔细检查导入、类型和 Compose 签名，避免无效往返。
- **Shell 注意事项**：宿主为 Windows PowerShell 5.1，不使用 `&&`/`||` 链式语法；用 `Invoke-WebRequest` 时务必加 `-UseBasicParsing` 防止解析 HTML 卡死。

### 5.2 Git 推送与 GitHub API 技巧（Windows 环境）

- 本地全局 `.gitconfig` 可能清空了 `credential.helper`，无交互推送请显式指定 GCM：
  ```powershell
  $env:GIT_TERMINAL_PROMPT="0"
  $env:GCM_INTERACTIVE="never"
  git -c credential.helper=manager push origin main
  ```
- 调 GitHub REST API 查询 Actions / Releases 时，请从 `git -c credential.helper=manager credential fill` 提取 Token 放入 `Authorization: Bearer <token>`，避免匿名 60 次/小时限流。

### 5.3 发版流程（升级版本号并发布新 APK）

1. 修改 `android/app/build.gradle.kts`：
   - `versionCode` 必须严格递增（当前为 `19`，下次至少 `20`，保证旧手机可覆盖安装）
   - 更新 `versionName`（例如 `"1.3.1"` 或 `"1.4"`）
2. 更新 `RELEASE_NOTES.md` 为新版本发布说明（CI 会自动用作 GitHub Release 正文）。
3. 核查 `git status`（**特别确认不要把 `docs/*.pptx` 或临时文件加入暂存区**），并执行敏感信息扫描：
   ```bash
   rg -n -i "re_[A-Za-z0-9_]{10,}|BEGIN .*PRIVATE KEY" .
   ```
4. 提交并推送到 `main`：
   - GitHub Actions 会自动运行 `Backend CI` 与 `Android APK Build`；
   - `Android APK Build` 会自动读取仓库 Secret `DEFAULT_API_BASE_URL` 混淆注入、跑单测、打 R8 正式包、审计 DEX、上传 Artifact 并自动创建/更新 `v<versionName>` Release 与 `campus-ledger-v<versionName>-release.apk`。
5. 若更新涉及后端代码（`backend/`），同步登录生产服务器更新容器：
   ```bash
   cd /www/wwwroot/campus-ledger
   git fetch origin main && git pull --ff-only origin main
   docker compose build --build-arg APT_MIRROR=mirrors.aliyun.com
   docker compose up -d
   docker inspect -f '{{.Name}} {{.State.Status}} {{.State.Health.Status}}' campus-ledger-backend
   curl -fsS http://127.0.0.1:8000/health
   ```
   > **注意**：绝对不要覆盖服务器上的 `/www/wwwroot/campus-ledger/.env`、Nginx 配置或 `/app/data` 中的 SQLite 数据；容器名为 **`campus-ledger-backend`**（不是 `campus-ledger-api`）。

---

## 6. 安全红线与避坑清单

- **零凭据入库**：禁止将生产后端域名、服务器 IP、SSH 端口/私钥、Resend API Key、真实发信邮箱、真实 ESA Prefix/SceneId 或回源密钥写入 Git 仓库任何文件（含单测与文档）。`android/gradle.properties` 中 `defaultApiBaseUrl=` 必须保持留空，由 GitHub Secret `DEFAULT_API_BASE_URL` 在云端构建期注入。
- **临时 SSH 密钥清理**：若在 Windows 宿主机通过临时私钥文件连接服务器，必须在 `finally` 块中恢复权限并删除临时文件。
- **不要误推个人文件**：提交前逐个文件 `git add <files>`，不要无脑 `git add -A` 把 `docs/*.pptx` 等本地个人文件推上公开仓库。
- **切勿改动服务器外部安全配置**：宝塔 Nginx 的回源密钥校验、`default_server` 防 IP 穿透、`/docs` 屏蔽、阿里云 ESA 规则及每日 04:00 SQLite 定时备份均已稳定运行，非明确需求不要改动。

---

## 7. 下一个 AI 接手前 5 分钟检查单

1. 通读本文件 `docs/AI_HANDOFF.md` 与 `README.md`。
2. 在 `d:\ai\QingZhangShool` 运行 `git status --short && git log -n 5 --oneline` 确认工作区干净程度与当前分支基线。
3. 如涉及后端修改，先运行 `.venv\Scripts\pytest.exe backend/tests -q --ignore=backend/tests/test_ocr.py` 确认基线 102 条用例（97 个测试函数）全绿。
4. 如涉及 Android 发版，确认 GitHub Actions Secret `DEFAULT_API_BASE_URL` 与 4 项 `RELEASE_KEYSTORE_*` 签名 Secrets 仍存在，且 `versionCode` 较当前值（`19`）递增。
5. 修改完毕推送前，核对无敏感信息、无个人 `.pptx` 混入，并在推送后追踪 `Backend CI` 与 `Android APK Build` 均返回 `completed/success`。
