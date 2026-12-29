# 轻账校园（CampusLedger）技术栈与项目结构说明（课堂展示 PPT 参考手册）

> 本文档严格依据当前 **`v1.3`**（`HEAD 8bb08b2`、`versionCode = 19`）源码与实盘运维口径整理，可直接作为课程设计 / 结课答辩 PPT 的素材蓝本，文末附带 **10 页标准答辩 PPT 逐页结构与讲解要点**。  
> **口径提示**：现有本地 PPT（`docs/*.pptx`）与宣传片 `src/facts.ts` / 已渲染 `270s` 成片旁白仍保留 `v1.2` 时期的静态数据（70 Kt / 43 Py / 226 测试）；若后续重做答辩 PPT 或重录配音，请以本手册与 [AI_HANDOFF.md](AI_HANDOFF.md) 为准。

---

## 一、项目工程体量一览（适合放在 PPT 封面/概览页）

| 维度 | 统计数据 | 说明 |
| :--- | :--- | :--- |
| **Android 原生客户端** | **92** 个 Kotlin 文件 · **约 35,918 行**（`src/main` 74 / 32,425 + `src/test` 18 / 3,493） | Kotlin + Jetpack Compose + Material 3（minSdk 26 / compileSdk 35 / targetSdk 35） |
| **Python 后端服务** | **66** 个 Python 文件 · **约 18,464 行**（`backend/app` 44 / 11,437 + `backend/tests` 22 / 7,027） | Python 3.12 + FastAPI + SQLAlchemy 2.0 + ML + OCR |
| **RESTful API 接口** | **62** 个 `@router.*` 业务接口（8 大路由模块）+ `/health` | 覆盖认证、账单、洞察、分账、周期账单、存钱目标、AI、演示 |
| **数据库设计** | **14** 张 SQLite 关系表 | `user_id` 租户隔离、外键级联删除、启动期无损增量迁移 |
| **自动化测试** | **237** 个测试函数（展开参数化 **242** 条用例） | 后端 `104` 个 `def test_`（展开 `109` 条，本地忽略 `test_ocr.py` 为 `102` 条）+ 安卓 `133` 个 `@Test` |
| **安全与交付** | 固定正式签名 + R8 混淆加固 + DEX 零明文域名 | 自动发布 GitHub Releases；内置签名一致性预检、原生更新弹窗与国内三节点镜像容灾 |

---

## 二、全栈技术栈全景（适合做 PPT「技术选型」页）

### 1. Android 客户端技术栈（MVVM + 单向数据流 + 三级响应式大屏）

| 层级 | 核心技术 / 库 | 版本 | 项目中的具体职责 |
| :--- | :--- | :--- | :--- |
| **语言与编译** | Kotlin + JDK 17 + Gradle | Gradle 8.9 / CompileSdk 35 | 原生高性能客户端开发、固定正式证书签名、R8 代码/资源压缩混淆 |
| **声明式 UI** | Jetpack Compose + Material 3 | BOM `2024.10.01` | 三级响应式布局（`Compact <600dp` / `Medium 600–839dp` / `Expanded ≥840dp`，`≥1040dp` 展开品牌侧栏）、自研主题、原生 `Canvas` 消费图表与桌面小组件 |
| **架构与状态** | ViewModel + StateFlow + Navigation Compose | Lifecycle `2.8.7` / Nav `2.8.3` | 标准 MVVM 分层、生命周期安全的状态订阅与单 Activity 导航 |
| **异步与网络** | Coroutines + Retrofit + OkHttp + Gson | Coroutines `1.9.0` / Retrofit `2.11.0` / OkHttp `4.12.0` | 动态 BaseURL（`connect 10s / read 135s / write 120s`）、JWT 鉴权与 401 自动登出、64KB 分块零 OOM 流式 50MB 账单上传、流式 APK 下载 |
| **本地安全与媒体** | AndroidX Security Crypto + ExifInterface + FileProvider | `1.1.0-alpha06` / `1.3.7` | `EncryptedSharedPreferences` 加密保存 Token 与 AI Key；拍照 EXIF 矫正与 `≤1280px` 压缩；安全拉起系统安装器 |
| **人机与更新** | 定制防拦截 `WebView` + 自研 `AppUpdateManager` | 原生封装 | 后台零占位无感验证（异常才弹滑块）+ GitHub Releases / `releases.atom` 国内镜像 + 签名一致性预检与卡片化更新日志弹窗 |
| **单元测试** | JUnit 4 + MockWebServer + Coroutines Test | `4.13.2` / `4.12.0` / `1.9.0` | `133` 条 JVM 单测覆盖金额格式、账单校验、响应式断点、更新日志解析与网络逻辑 |

### 2. Python 后端技术栈（分层服务架构）

| 层级 | 核心技术 / 库 | 版本 | 项目中的具体职责 |
| :--- | :--- | :--- | :--- |
| **Web 框架** | FastAPI + Uvicorn + Pydantic v2 | `0.115+` / `0.32+` / `2.9+` | 异步高吞吐 REST API、强类型请求/响应 Schema 校验与错误语义封装 |
| **持久层** | SQLAlchemy 2.0 + SQLite | `2.0.36+` | 14 张关系表 ORM 建模、索引优化、事务控制与启动期无损 Schema 补齐 |
| **数据分析与 ML** | pandas + numpy + scikit-learn + openpyxl | pandas `2.2+` / sklearn `1.5+` | **50MB** 流式受控临时文件与解析完即焚（`ephemeral_upload.py`）、微信/支付宝 `.csv`/`.xlsx` 解析去重、TF-IDF+逻辑回归分类、IQR 异常检测、Ridge 结余预测 |
| **双引擎 OCR** | OpenCV + RapidOCR (ONNX) + OpenAI Vision | OpenCV `4.10+` / RapidOCR `1.3.24+` | 优先调用用户自定义视觉大模型（`45s` 超时）；未配置或异常时自动切换短生命周期本地 OCR 子进程（`Semaphore(1)` 串行） |
| **安全与外部集成** | PyJWT + PBKDF2-SHA256 + httpx + Resend + 阿里云 ESA | PyJWT `2.9+` / httpx `0.27+` | 20 万轮密码哈希、JWT 鉴权、AI 请求 `120s`（模型探测 `20s`）与 SSRF 防护、CID 内联 Logo 邮件、无感人机验签与三级频控 |
| **测试框架** | pytest + FastAPI TestClient | `8.3.3+` | `104` 个后端测试函数（展开参数化 `109` 条用例）覆盖全核心业务、流式即焚与算法链路 |

### 3. 基础设施与 DevOps 技术栈

| 环节 | 技术选型 | 关键工程设计 |
| :--- | :--- | :--- |
| **边缘安全加速** | 阿里云 ESA + 宝塔 Nginx | 全站 HTTPS、无感 AI 验证码边缘验签、API 绕过缓存、回源校验防 IP 穿透、屏蔽 `/docs` / `/redoc` / `/openapi.json`、生产实盘 **`client_max_body_size 60m`** 与 **`proxy_read/send/send_timeout 180s`**（`proxy_connect_timeout 15s`） |
| **容器化部署** | Docker + Docker Compose | 基于 `python:3.12-slim`，国内镜像源加速构建、构建期预热 ONNX 模型、内存限额 `800m`（`memswap_limit 1600m`）适配 2C2G 云服务器 + TCP BBR (`fq`) + 每日 04:00 SQLite 定时备份 |
| **持续集成与发布** | GitHub Actions（双 Workflow） | `backend-ci.yml` 自动跑后端全量 `pytest`；`android-apk.yml` 自动注入 `DEFAULT_API_BASE_URL` 与 4 项 `RELEASE_KEYSTORE_*` 正式签名 Secrets、跑单测、R8 打包、校验 DEX 零明文域名并自动发布 Release |

---

## 三、系统总体架构图（可直接截图放入 PPT）

```mermaid
flowchart TB
    subgraph Client["Android 原生客户端（Kotlin + Jetpack Compose）"]
        UI["UI 层（三级响应式大屏 + 桌面小组件）\n洞察 Dashboard · 账单 Bills · 分账 Splits · AI 顾问 · 设置 Settings"]
        VM["ViewModel + StateFlow 状态管理层"]
        REPO["Repository 数据仓库 + Retrofit / OkHttp 网络层\n64KB 分块流式上传（50MB）· 读 135s / 写 120s"]
        CORE["核心支撑（core · 14 文件）\nEndpointVault · SecurePrefs · BillUploadStaging · AppUpdateManager"]
        UI --> VM --> REPO
        VM --> CORE
        REPO --> CORE
    end

    subgraph Edge["边缘安全与网关层"]
        ESA["阿里云 ESA 边缘安全加速\nHTTPS · 无感 AI 验证码 · 防刷防护"]
        NGX["Nginx 反向代理\n回源校验 · 60m 上传 · 180s 长超时 · 屏蔽 /docs"]
        ESA --> NGX
    end

    subgraph Server["FastAPI 后端容器（Docker Compose · Python 3.12 · 800MB）"]
        API["API 路由层（8 模块 · 62 接口 + /health）\nauth · bills · analytics · splits · recurring · goals · ai · demo"]
        SVC["核心服务层（17 个 Service）\n50MB 即焚流式解析 · ML 洞察 · 双引擎 OCR · Min-Cash-Flow · 强脱敏 AI · 邮件与验签"]
        OCR_SUB["独立短生命周期 OCR 子进程\nSemaphore(1) 串行 · 用完即释放内存"]
        DB[("SQLite 数据库\n14 张表 · 每日 04:00 定时备份")]
        API --> SVC
        SVC --> OCR_SUB
        SVC --> DB
    end

    subgraph External["外部生态服务"]
        LLM["用户自选 OpenAI 兼容大模型\nDeepSeek / Qwen / Kimi / GLM / Ollama"]
        RESEND["Resend 邮件服务\nCID 内联 Logo 验证码邮件"]
        GH["GitHub Releases + 国内三节点镜像\n固定签名发布与签名预检热更新"]
    end

    REPO -- "HTTPS JSON / Streaming Multipart" --> ESA
    NGX --> API
    SVC -- "脱敏账单摘要 + 当次 Key（不落盘）" --> LLM
    SVC -- "HTTPS REST（重试容错）" --> RESEND
    CORE -- "检查更新 / 镜像下载 APK" --> GH
```

---

## 四、项目目录结构详解（适合做 PPT「工程架构」页）

### 1. 仓库顶层结构

```text
QingZhangShool/
├── .github/workflows/
│   ├── backend-ci.yml            # Python 3.12 后端自动化测试（含 OCR）与 YAML 校验
│   └── android-apk.yml           # Android 单测、固定正式签名、R8 打包、DEX 审计与自动发布 Release
├── android/                      # Android 原生客户端工程（Kotlin / Compose）
├── backend/                      # FastAPI 后端工程（Python 3.12）
├── docs/                         # 交接文档、部署手册、设计规格与本 PPT 参考手册
├── docker-compose.yml            # 生产环境单容器编排（campus-ledger-backend）与健康检查
├── README.md                     # 项目说明文档
└── RELEASE_NOTES.md              # 当前版本发布说明（CI 自动同步至 GitHub Release）
```

### 2. Android 客户端模块划分（`android/app/src/main/java/com/campusledger/app/`）

采用 **按职责分层（`core` / `data` / `ui` / `widget`）+ UI 内按业务域分包** 的高内聚结构：

```text
com.campusledger.app/
├── CampusLedgerApp.kt / MainActivity.kt   # 全局依赖装配与单 Activity 入口
├── core/（14 个核心基础设施组件）
│   ├── EndpointVault.kt                   # 编译期滚动掩码混淆，运行时还原后端地址
│   ├── SecurePrefs.kt                     # EncryptedSharedPreferences 加密存储 Token 与 AI Key
│   ├── BillUploadStaging.kt               # 64KB 分块暂存 + 流式 multipart 上传（支持 50MB 零 OOM）
│   ├── AppUpdateManager.kt                # GitHub Releases 更新检查、国内三节点镜像容灾与签名一致性预检
│   ├── ReleaseNotesParser.kt              # Release Markdown 结构化解析（供原生卡片更新弹窗渲染）
│   ├── ImageCompressor.kt                 # 小票/外卖截图 EXIF 方向矫正 + ≤1280px 压缩
│   ├── MoneyFormat.kt / AmountFormatter.kt# BigDecimal 整数分格式化与金额隐身脱敏
│   ├── AppPermissions.kt / LedgerNotifier.kt
│   ├── DailyReminderScheduler.kt / DailyReminderReceiver.kt
│   └── BillFileValidator.kt / UrlNormalizer.kt
├── data/
│   ├── remote/                            # ApiService、NetworkClient、ApiErrorParser、6 组 DTO
│   └── repository/                        # Auth / Bill / Split / Planning / Ai 5 大数据仓库
├── ui/
│   ├── auth/                              # 登录注册找回 + 后台无感优先 CaptchaChallengeSheet
│   ├── dashboard/                         # 消费洞察、大屏双列仪表盘、原生 Canvas 图表、分类预算
│   ├── bills/                             # 账单流、大屏双栏筛选导入台、50MB 提示、记一笔弹窗
│   ├── splits/                            # 宿舍分账组、OCR 校对页、Min-Cash-Flow 结算单
│   ├── planning/                          # 周期固定账单与存钱目标管理
│   ├── ai/                                # 自定义 AI 消费顾问、大屏沉浸阅读区与两步脱敏预览
│   ├── settings/                          # 类 iOS 分组设置、主题/隐私、更新弹窗与 GitHub 入口
│   ├── legal/                             # 隐私政策与用户协议相关页面
│   └── components/ & theme/ & navigation/ # 设计系统（含 AdaptiveLayout.kt 三级响应）与通用组件库
└── widget/                                # CampusLedgerWidgetProvider 与 WidgetSnapshotFormatter
```

### 3. 后端服务模块划分（`backend/app/`）

采用经典 **路由层（`api`）→ 校验层（`schemas`）→ 业务服务层（`services`）→ 持久层（`db`）** 四层解耦架构：

```text
backend/app/
├── main.py                       # FastAPI 应用入口、生命周期启动迁移、静态资源挂载与 /health
├── core/
│   ├── config.py                 # 环境变量统一解析（零硬编码密钥）
│   └── security.py               # PBKDF2-SHA256 哈希、JWT 签发校验与实时登录态依赖
├── db/
│   ├── database.py               # SQLite 连接池配置、PRAGMA 外键与 WAL 优化、无损迁移
│   └── models.py                 # 14 张 SQLAlchemy 2.0 ORM 数据模型
├── schemas/                      # 8 个 Pydantic v2 请求/响应模型模块
├── api/                          # 8 个路由模块，共 62 个 @router.* 接口
│   ├── auth.py                   # 邮箱发码、注册、登录、找回/改密、安全配置下发
│   ├── bills.py                  # 账单 CRUD、50MB 流式导入、CSV 导出、自定义分类、预算
│   ├── analytics.py              # 月/年洞察、分类构成、日趋势、拿铁因子、IQR 异常、结余预测
│   ├── splits.py                 # 分账组、小票/外卖 OCR、费用分摊、最少转账与核销
│   ├── recurring.py / goals.py   # 周期账单规则与自动入账、存钱目标进度
│   ├── ai.py / demo.py           # 上游模型拉取、AI 消费分析与报告管理、一键演示数据
├── services/（17 个纯业务/算法服务）
│   ├── ephemeral_upload.py                  # 50MB 分块接收校验 + 退出上下文物理销毁临时文件
│   ├── bill_parser.py & categorizer.py      # 微信/支付宝流式解析去重 + 三级混合 ML 自动分类
│   ├── analytics_service.py                 # 拿铁因子、IQR 离群检测、Ridge+线性融合预测
│   ├── vision_ocr_service.py & ocr_*.py     # 视觉大模型 OCR + 短生命周期 RapidOCR 子进程切换
│   ├── split_service.py                     # 整数分最大余数法分摊 + Min-Cash-Flow 最少转账算法
│   ├── ai_service.py & bill_desensitizer.py # OpenAI 兼容代理 + SSRF 防护 + 两步强脱敏引擎
│   ├── email_service.py & captcha_service.py & verification_service.py
│   └── quick_parse_service.py & recurring_service.py & demo_service.py
└── static/                       # 无感验证承载页 captcha.html、网页认证页与内联 Brand Logo
```

---

## 五、数据库 14 张核心表设计（适合做 PPT「数据建模」页）

| 分域 | 数据表名 | 核心职责与设计亮点 |
| :--- | :--- | :--- |
| **账号与安全（2 表）** | `users`、`email_verification_codes` | 邮箱唯一绑定、PBKDF2 密码哈希、一次性哈希验证码与防重放/尝试次数上限 |
| **日常记账（4 表）** | `transactions`、`custom_categories`、`merchant_category_rules`、`budgets` | 全整数分 `amount_cents` 防浮点误差、外部单号去重索引、用户级商户自动分类规则记忆 |
| **规划与预算（3 表）** | `category_budgets`、`recurring_rules`、`savings_goals` | 细分分类预算限额、按月/周周期账单幂等自动生成、存钱目标追踪 |
| **宿舍 AA 分账（4 表）** | `split_groups`、`split_bills`、`split_items`、`split_settlements` | 支持单品归属、多垫付人、最大余数法比例分摊与两阶段单笔核销/撤销 |
| **AI 顾问（1 表）** | `ai_reports` | 持久化历史 AI 消费分析报告、标题与脱敏摘要元数据（绝不存储用户 API Key） |

---

## 六、最值得在答辩中重点讲的 5 个技术亮点

1. **金额零误差 + 最少转账（Min-Cash-Flow）算法**
   - 前后端全链路使用整数分（`*_cents`）和 `BigDecimal` 运算，杜绝浮点数 `0.1 + 0.2 != 0.3` 问题；
   - 配送费与满减使用**最大余数法（Hamilton Method）**精确分摊到每一分钱，再通过贪心净额匹配算法把宿舍多人垫付账单压缩到最少转账次数。
2. **2C2G 低配服务器稳跑的双引擎 OCR + 50MB 流式即焚上传**
   - 优先调用用户配置的视觉大模型高精度识别外卖长图；未配置或超时失败时**自动切换本地 RapidOCR**，并通过独立短生命周期子进程 + `asyncio.Semaphore(1)` 串行执行，识别完立即销毁进程归还内存；
   - 账单上传扩容至 **50MB**：客户端 64KB 分块零 OOM 流式上传，后端逐行/只读流式解析，无论成败退出上下文立即物理销毁临时文件。
3. **“隐私优先”的 BYOK（自带密钥）AI 顾问架构**
   - API Key 仅用 Android Keystore（`EncryptedSharedPreferences`）加密存在手机端，服务端仅当次内存透传、零落盘零日志；
   - 外发给大模型前先经过两步强脱敏引擎（剥离姓名表头 + 正则抹除手机号/身份证/长单号/邮箱/宿舍号），且服务端拦截内网 IP 与重定向防范 SSRF。
4. **“无感优先、异常再弹窗”的原生人机验证与平板全适配体验**
   - 单个活体 `WebView` 后台零占位静默跑完阿里云 ESA 无痕校验，异常弹出二次滑块时无缝切入不可拖拽居中 `Dialog` 锁定触摸；
   - 窗口实时划分 `Compact / Medium / Expanded` 三级响应式布局，手机、折叠屏与横竖屏平板自然切换导航形态与双栏工作台。
5. **面向国内网络环境的工程化容错与闭环交付**
   - 邮件 Logo 采用 Resend MIME CID 内联附件，避免 Gmail 海外代理拦图裂图；
   - GitHub Actions 固化正式发布证书签名，客户端内置签名一致性预检、原生卡片化更新弹窗与国内三节点镜像容灾。

---

## 七、课堂展示 PPT 推荐大纲（10 页黄金结构）

| 页码 | 建议页面标题 | 核心展示内容与视觉建议 |
| :--- | :--- | :--- |
| **P1** | **封面页：轻账校园（CampusLedger）** | App 真实 Logo + 一句话定位 + 版本 `v1.3` + 团队/演讲人信息 |
| **P2** | **痛点与需求分析** | 大学生 3 大记账痛点（账单割裂、宿舍 AA 算不清、担心隐私不想绑死付费 AI）与产品破局思路 |
| **P3** | **核心功能演示总览** | 手机 + 平板大屏真机截图并排（洞察页 / 账单页 / 宿舍分账 OCR / AI 顾问），配核心亮点标签 |
| **P4** | **系统总体架构图** | 放本文「第三节」的四层架构图（Android 客户端 → ESA/Nginx `60m/180s` → FastAPI/SQLite → 外部生态） |
| **P5** | **全栈技术选型** | 左栏 Android（Kotlin/Compose/M3/自适应布局/流式上传），右栏 Backend（FastAPI/SQLAlchemy/sklearn/RapidOCR/Docker） |
| **P6** | **项目工程结构与数据规模** | 放 92 Kotlin / 66 Python / 62 API / 14 表 / 237 测试函数（展开 242 用例）的数据卡片 + 分层目录树 |
| **P7** | **技术亮点一：智能洞察与宿舍 AA 算法** | 讲清三级混合分类、IQR + Ridge 结余预测、最大余数法分摊与 Min-Cash-Flow 最少转账压缩示例 |
| **P8** | **技术亮点二：双引擎 OCR、50MB 即焚与强脱敏 AI** | 展示“视觉模型优先 → 自动切换本地 OCR 子进程”+“50MB 流式解析完即焚”+ 脱敏前后对比示意图 |
| **P9** | **技术亮点三：安全防刷与工程化交付** | 展示无感验证→异常弹滑块状态机、CID 邮件内联 Logo、固定签名 R8 打包、签名预检弹窗与国内镜像更新 |
| **P10** | **总结与未来展望** | 项目成果复盘、开源仓库二维码（GitHub Releases `campus-ledger-v1.3-release.apk` 可直接下载）+ Q&A |
