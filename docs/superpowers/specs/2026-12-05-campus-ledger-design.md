# 轻账校园（CampusLedger）项目设计文档

- **日期**：2026-12-05
- **项目定位**：Python 课程期末结课作业（1.5 个月周期）
- **目标用户**：在校大学生（个人生活费管理 + 宿舍/社团聚餐分账）
- **项目目录建议**：`D:\python`

---

## 1. 项目意图与背景（Intent & Why）

本项目旨在打造一款面向大学生的多语言架构安卓 App——**轻账校园（CampusLedger）**（暂定名，开发者可随时修改）。

大学生的日常财务存在两个高频痛点：
1. **生活费糊涂账**：每月生活费不知不觉见底，手动逐笔记账坚持不下去；微信/支付宝虽可导出账单，但原始表格杂乱，缺乏针对大学生活（外卖、奶茶、食堂、教材等）的习惯总结、超支预警和可执行建议。
2. **宿舍/聚餐 AA 算账繁琐**：超市合买日用品、社团或宿舍聚餐时，小票明细长且每人参与项目不同，手动对照分账极易算错；多笔不同人垫付后，互相转账来回折腾。

作为 **Python 课程的期末大作业**，本项目的核心原则是：**让 Python 真正承担整个系统的“大脑”**（账单数据清洗、机器学习分类与消费预测、小票图像矫正与 OCR 明细解析、最少转账次数清账算法、AI 消费顾问编排），而原生安卓端（Kotlin + Jetpack Compose）专注于流畅的移动交互、拍照/文件选择、图表可视化与本地配置管理，形成边界清晰、工程感强的多语言协作架构。

---

## 2. 目标、非目标与反目标

### 目标（Goals）
1. **完整可演示的三条核心闭环**：
   - 微信/支付宝账单导入 → Python 清洗归类与预测 → 图表洞察与预算预警。
   - 手机拍小票 → Python 图像矫正与 OCR 明细解析（支持人工微调）→ 按商品勾选室友智能 AA 分账 → 宿舍多笔垫付最少转账清账。
   - Python 聚合脱敏后的消费统计摘要 → 用户自定义的 AI 模型（OpenAI 兼容协议）→ 输出消费习惯总结与针对性省钱建议。
2. **高分课程演示体验**：
   - 轻量用户名 + 密码注册登录，支持多用户数据隔离（答辩时师生互不串数据）。
   - 内置“一键载入模拟大学生数据”入口，老师无需导出自己的真实微信账单即可完整体验所有图表、分账与 AI 报告。
3. **适配 Windows 无本地 JDK 环境与国内服务器部署**：
   - Python 后端可在 Windows 本机（Python 3.12）直接开发、测试与运行，也可通过 Docker 一键部署到国内云服务器。
   - 安卓 APK 通过 **GitHub Actions** 在云端自动编译并输出可下载安装产物。

### 非目标（Non-Goals，MVP 不做）
- 不直接对接银行卡、微信/支付宝实时开放 API 自动同步账单（个人开发者无官方权限且合规成本高，统一通过标准导出账单文件导入）。
- 不做社交动态、好友实时聊天、在线支付或真实资金划转（分账仅做记账计算与结算清单生成/复制）。
- 不做自训练大模型或微调大语言模型（AI 分析通过调用用户自定义的 OpenAI 兼容模型接口完成；Python 本地机器学习聚焦轻量的账单分类与消费预测）。
- 不做 iOS 端与 Web 管理后台（仅交付 Android APK + FastAPI 后端服务及自动生成的 Swagger API 文档）。
- 不做复杂多轮自由对话式 AI 聊天室（MVP 聚焦“按月/按周期生成结构化消费报告 + 风格切换”，后续可扩展）。

### 反目标（Anti-Goals，哪怕技术跑通也算失败的情况）
- **Python 沦为简单 CRUD 胶水**：如果 Python 只做数据库增删改查而没有实质的数据清洗、统计/ML 预测、CV/OCR 与图结算算法，则违背 Python 课程结课目标。
- **答辩演示因小票识别不准而卡死**：小票折皱或反光时若没有“识别后人工微调 + 手动补录”兜底，现场演示一旦识别错一位数字就会导致分账不可用。
- **让 AI 直接读原始长账单或自己做加减法**：把几百行原始 CSV 丢给大模型不仅浪费 Token、暴露隐私，还极易出现金额加总幻觉；所有精确数值必须先由 Python 计算得出。
- **用户 API Key 泄露风险**：用户的第三方 AI API Key 不应明文落盘在公共教学服务器的数据库里，也不应打印在后端日志中。

---

## 3. 约束条件（Constraints）

|约束维度 | 具体条件 | 对设计的影响 |
|---|---|---|
| 开发周期 | 约 1.5 个月 | 聚焦 3 条核心闭环，避免过度工程化；优先保证端到端可跑通与高稳定演示 |
| 本地开发环境 | Windows，已装 Python 3.12 与 Git，**未装 JDK/Android Studio/Docker** | Python 后端在本地完成开发与 `pytest` 验证；安卓端采用标准 Gradle Kotlin DSL 工程并通过 GitHub Actions 云端编 APK |
| 部署环境 | **阿里云广州 2C2G（x86_64）服务器，已有备案网站与宝塔面板** | 后端通过宝塔 Docker Compose（或宝塔 Python 项目管理器）部署并配合宝塔 Nginx 反代；必须采用严格低内存架构（单 Worker、OCR 串行信号量、按需独立短生命周期子进程执行 RapidOCR 用完即释放内存、容器硬性内存上限 800MB，并建议通过宝塔 Linux 工具箱开启 2GB Swap），**确保绝不拖垮同机已有网站** |
| 网络与域名 | 已有备案域名 + 宝塔面板；国内机房直连海外 AI API 可能不通 | 生产环境通过宝塔给独立子域名（如 `https://ledger.<你的域名>`）配置免费 Let's Encrypt HTTPS 反向代理，全程 TLS 加密保护 JWT 与 API Key；Android 仅在 Debug 构建/局域网私网调试时放行明文 HTTP；AI 预设优先列出国内直连稳定的 OpenAI 兼容模型（DeepSeek、通义千问、Kimi、智谱、硅基流动），同时允许自定义中转 Base URL |
| 资金计算精度 | 涉及个人账单与多人分账 | 后端所有金额存储与计算统一采用**整数分（`amount_cents: int`）**，杜绝浮点数精度漂移 |

---

## 4. 架构方案对比与选型（Approaches）

在确定当前方案前，我们评估并筛选了以下路线：

1. **已排除：纯 Python 打包安卓（Kivy / BeeWare / Buildozer）**
   - 排除原因：在 Windows 上打包 Android APK 严重依赖 Linux/WSL 环境，构建链脆弱；移动端 UI 与原生相机/文件选择体验差，也无法体现“多语言协作”。
2. **备选 A：Flutter (Dart) + Python (FastAPI) + SQLite**
   - 优点：热重载快、图表和动画表现力强、支持顺带预览桌面端。
   - 取舍：需要在本机或云端额外维护 Flutter SDK 及插件生态版本，拍照与文件选择依赖第三方插件。
3. **备选 B：原生 Kotlin + Chaquopy 端侧内嵌 Python + SQLite（纯离线单机）**
   - 优点：单 APK 离线独立运行，不依赖任何服务器。
   - 取舍：APK 体积膨胀至 100MB+，本地编译慢，且重型 OCR 原生库难以在手机端 Python 稳定打包。
4. **最终选定（用户确认）：方案一 — 原生 Kotlin (Jetpack Compose) + Python (FastAPI) + SQLite**
   - **选定理由**：用户已有国内服务器且选择 GitHub Actions 云构建，前后端分离可让 Python 生态（`pandas`、`scikit-learn`、`OpenCV`、`RapidOCR`、`httpx`）100% 满血运行；Kotlin + Jetpack Compose 负责原生 Android 交互与图表，职责清晰；SQLite 零运维，单文件挂载即可备份，最契合 1.5 个月周期。

---

## 5. 系统架构与多语言分工

```
┌──────────────────────────────────────────────────────────┐
│           Android 客户端 (Kotlin + Jetpack Compose)       │
│  • Material 3 界面 & 底部四栏导航（洞察/账单/分账/AI）       │
│  • 系统文件选择器导入 CSV/XLSX、系统拍照/相册选小票并压缩上传   │
│  • 消费图表可视化、小票明细人工微调、室友勾选分账交互          │
│  • 本地加密存储 Token、服务器地址 & 自定义 AI 配置（含 Key）   │
└──────────────────────────┬───────────────────────────────┘
                           │ REST API (JSON / Multipart, JWT Auth)
                           ▼
┌──────────────────────────────────────────────────────────┐
│       Python 核心服务后端 (FastAPI + Python 3.12)          │
│  • 认证与演示数据模块：JWT 登录 + 模拟大学生账单/小票生成器   │
│  • 账单解析引擎：微信/支付宝 CSV/XLSX 清洗、去重与混合分类器   │
│  • 数据分析与预测：pandas 统计 + scikit-learn 结余预测/异常检测│
│  • 小票 OCR 引擎：OpenCV 预处理 + RapidOCR + 商品行解析算法   │
│  • 分账与清账引擎：精确分摊(整数分) + 最少转账次数图结算算法    │
│  • AI 顾问编排器：聚合摘要脱敏 + OpenAI 兼容协议统一调用      │
└──────────────────────────┬───────────────────────────────┘
                           │ SQLAlchemy / SQL
                           ▼
┌──────────────────────────────────────────────────────────┐
│            SQLite 持久化存储 (Docker Volume 挂载)          │
└──────────────────────────────────────────────────────────┘
```

### 多语言职责划分
- **Python 3.12**：全部核心算法、数据处理、OCR、机器学习与 AI 编排逻辑（项目技术核心）。
- **Kotlin**：Android 原生 UI（Jetpack Compose）、网络通信（Retrofit/OkHttp）、相机与文件 URI 读写、本地加密偏好存储。
- **SQL (SQLite)**：结构化数据存储与聚合查询。
- **YAML / Dockerfile**：GitHub Actions 自动构建 Android APK、后端 CI 测试、国内服务器 Docker 一键部署。

---

## 6. 核心模块详细设计

### 模块 0：轻量账号认证、动态服务器配置与一键演示模式

1. **认证方式（用户已定）**：
   - 轻量**用户名 + 密码**注册与登录，不需要手机号/邮箱验证码。
   - 密码使用 `pbkdf2_sha256`（或 `bcrypt`）加盐哈希存储；登录签发 **JWT Access Token**（有效期 7 天，客户端存在 `EncryptedSharedPreferences` 中，401 自动跳回登录页）。
   - 所有业务数据表均通过 `user_id` 严格隔离，确保答辩时多个账号互不干扰。
2. **运行时服务器地址配置（我的工程决策）**：
   - 登录页与设置页均提供**服务器地址输入框**（默认指向用户在 GitHub Actions 构建时通过 Variables 注入的 HTTPS 子域名，如 `https://ledger.<你的域名>`），并带“连通性检测（`/health`）”按钮。这样本地局域网联调与线上正式环境可随时切换，无需重编 APK。
3. **一键载入模拟大学生数据（用户已确认建议）**：
   - 登录后的首页空状态卡片及设置页均提供 **“载入模拟大学生演示数据”** 按钮（以及“清空演示数据”按钮）。
   - 点击后 Python 为当前用户写入：
     - 近 3 个月共约 90～120 笔贴近大学生的真实感模拟账单（含食堂、美团外卖、蜜雪冰城/霸王茶姬、校园打印、教材网购、聚餐、偶发大额消费如耳机/球鞋等），并设置默认月度预算（如 ¥1500）。
     - 1 个预置“308 宿舍 12 月合买”分账组，内含 3 笔不同室友垫付的聚餐/日用品分账记录（可直接展示最少转账清账结果）。
   - 该接口幂等，重复点击不会制造脏重复数据（先清理此前标记 `is_demo=True` 的数据再重建，不影响用户自己导入的真实数据）。

---

### 模块 1：生活费账单洞察（导入、分类、分析与预测）

1. **账单导入与清洗（Python `pandas`）**：
   - 支持 **微信支付账单**（`.csv` / `.xlsx`）与 **支付宝账单**（`.csv`）真实导出文件，同时提供标准简化 CSV 模板。
   - 自动处理中文账单常见坑点：
     - 编码自动探测（`utf-8-sig` → `gb18030` → `gbk`）。
     - 自动定位真实表头行（跳过微信/支付宝文件顶部十几行的统计说明文字）。
     - 清洗金额格式（去除 `¥`、逗号、空格并转为 `amount_cents` 整数分）。
     - 仅统计有效支出/收入，自动识别并过滤“不计收支/转账给本人/退款已冲抵”类记录（可在导入结果页查看跳过条数与原因）。
     - **防重复导入**：以 `(user_id, source, dedup_hash)` 唯一约束去重（优先用平台交易单号，缺失时用“时间+金额+商户+商品”做 SHA-256 哈希）。
   - **常规手动自定义记账（用户新增需求）**：和日常记账软件一样，提供醒目的“+ 记一笔”入口，支持快速切换 **支出 / 收入**，手写自定义消费物品/收入名称、金额、时间、可选商家与备注，并支持在预设分类之外**自由新建/管理个人自定义收支分类**（如奖学金、兼职收入、二手出物、社团经费等），随时编辑或删除单笔记录。

2. **混合智能分类与个人习惯学习（Python + `scikit-learn`）**：
   - 预设 8 个大学生高频支出分类（`食堂正餐`、`外卖聚餐`、`奶茶零食`、`学习资料`、`日用百货`、`交通出行`、`休闲娱乐`、`其他支出`）和 4 个常见收入分类（`生活费`、`奖学金`、`兼职收入`、`其他收入`），并支持与用户自定义的收支分类合并使用。
   - 三级分类策略（按优先级命中）：
     1. **用户个人规则库（最高优先级）**：用户在 App 中修改某笔账单分类后，可勾选“记住该商户的分类”，写入 `merchant_category_rules`，下次同商户自动归类，并可选择同步修正历史同商户账单。
     2. **校园场景关键词词典**：精准覆盖常见高频词（如“食堂/餐厅/一食堂”、“美团/饿了么”、“蜜雪/瑞幸/霸王茶姬”、“文具/打印/当当”、“滴滴/地铁/哈啰”等）。
     3. **轻量机器学习兜底（`scikit-learn` TF-IDF + LogisticRegression）**：基于内置中文校园消费标注语料 + 当前用户历史人工确认样本训练轻量文本分类器，对未命中关键词的商户/商品描述给出最可能分类。

3. **多维度统计、预算预警与月底结余预测（Python `pandas` + `scikit-learn`）**：
   - **消费总览与图表数据**：按月统计总支出、总收入、结余、各分类占比、每日支出折线、较上月环比增减。
   - **高频“拿铁因子”洞察**：自动聚合外卖、奶茶零食等高频小额消费的月度频次与累计开销（例如“本月点了 14 次外卖、9 杯奶茶，合计占生活费 31%”）。
   - **月度预算预警**：用户可设置月度生活费预算（默认 ¥1500）；达到 80% 提示“即将超支”，超过 100% 红色高亮预警。
   - **月底结余预测（`scikit-learn`）**：
     - 结合当月已过天数的累计支出曲线（线性/岭回归 + 加权日均消费速度），预测本月底总支出与预计结余（或预计超支额）；当月前 3 天数据过少时自动退化为“结合上月日均与当月预算的保守估算”，并明确标注置信说明，避免极端预测值。
   - **异常消费检测**：使用 IQR（四分位距）或修正 Z-score 检测单笔显著偏高的消费并在账单流中标注“大额异常”标签。

---

### 模块 2：拍小票/外卖截图智能 AA 分账 & 宿舍清账

1. **双模式图像识别与 OCR 解析（用户已定：纸质小票 + 美团/饿了么外卖截图）**：
   - **Android 端采集（我的工程决策）**：调用系统拍照（`ActivityResultContracts.TakePicture`）或系统相册（`PickVisualMedia`），上传前在客户端等比压缩至**长边 ≤ 1280px**、JPEG 质量 85（在保证清晰度的同时显著压低 2C2G 服务器推理内存峰值）；前端支持在上传时选择识别模式（`自动判断 / 纸质小票 / 外卖截图`，默认 `自动判断`）。
   - **Python 低内存 OCR 执行架构（针对 2C2G 宝塔服务器的关键工程决策）**：
     - 使用 `asyncio.Semaphore(1)` 对 OCR 请求串行化，避免多张图片并发推理撑爆内存。
     - **按需独立子进程（或空闲自动卸载 Worker）执行 RapidOCR（`rapidocr-onnxruntime`）**，并设置 ONNX `intra_op_num_threads=1`、关闭冗余内存池；请求结束后进程退出/释放内存，使后端平时常驻内存控制在 100MB 以内，绝不影响同机已有网站运行。
   - **双模式版面解析算法（Python 核心算法亮点）**：
     - **模式自动判别（`mode=auto`）**：结合图像宽高比、边缘背景纯度及 OCR 文本关键词（如 `配送费`、`打包费`、`满减`、`美团`、`饿了么`、`实付`）自动判别为 `takeout` 或 `receipt`。
     - **纸质热敏小票模式（`receipt`）**：OpenCV EXIF 方向校正 + 灰度/CLAHE 对比度增强（仅高置信度四边形纸张轮廓才做透视矫正，否则回退原图防误裁）→ RapidOCR 提取文本块 → 按 Y 坐标聚类逻辑行 + 过滤店名/地址/税号/欢迎光临等噪音 → 行尾金额正则拆出 `items: [{name, quantity, price_cents, confidence}]` 与 `detected_total_cents`。
     - **美团/饿了么外卖订单截图模式（`takeout`）**：**跳过纸张透视矫正**（电子截图本身无透视畸变）；自动剔除左侧商品缩略图区域与顶部/底部状态栏；基于 X/Y 空间位置做**区块级多行聚类**——将纵向相邻的多行商品名、下方/右侧的 `xN` 数量标记和右侧金额归并为同一商品项；同时通过规则关键词单独提取**正向附加费**（`配送费`、`打包费`/`餐盒费`）与**负向优惠**（`满减`、`神券`/`红包`、`店铺优惠`），输出结构化的 `detected_fees`、`detected_discounts` 以及净附加费 `detected_extra_fee_cents = sum(fees) - sum(discounts)` 与 `detected_total_cents`。
     - **一致性校验**：返回 `diff_cents = (sum(items) + detected_extra_fee_cents) - detected_total_cents`，供前端高亮提示核对。
   - **人工微调兜底（必做）**：
     - App 端展示小票/截图缩略图 + 可编辑明细清单（含识别出的商品列表、配送/打包费、满减优惠汇总），若 `diff_cents != 0` 或存在低置信度条目则高亮提醒。
     - 用户可直接修改商品名/金额/附加费与优惠、删除误识别行、新增漏识别行，也可完全跳过 OCR 直接手工录入分账项。

2. **按商品勾选精准 AA 分账（整数分算法）**：
   - 用户选择或新建一个**分账组**（例如“308 宿舍 12 月合买”），维护该组成员列表（默认包含“我”及自定义室友昵称，如“张三、李四、王五”）。
   - 每笔分账记录包含：标题、日期、**垫付人（`payer`）**、商品明细列表、可选**整单净附加费/优惠**（`extra_fee_cents`：正数表示净增配送/打包费，负数表示净满减优惠；自动按各人商品金额占比分摊，若商品金额全为 0 则均摊）。
   - 每件商品支持勾选参与成员（含一键“全员平摊”开关）。
   - **精确分摊规则**：所有金额用 `int` 分计算，遇到除不尽的余数（如 1000 分 3 人分得 333 分余 1 分），按成员确定性顺序分配 1 分，确保 `sum(每人应付) == 实付总额`，并在结果页标注清楚。

3. **宿舍多笔垫付“最少转账次数”清账与逐笔核销（我的工程决策：引入还款记录表）**：
   - 对同一分账组内所有**未整组归档**的分账记录汇总每个成员的原始净额，再**扣除 `split_settlements` 表中已确认的还款记录**，得到实时净余额 `net_balance[member]`（正数为应收，负数为应付，所有成员之和恒为 0）。
   - Python 实现**最小现金流清账算法**：
     - 第一阶段：优先精确匹配“净额互为相反数”的二人直接抵消（减少拆单）。
     - 第二阶段：使用最大堆/排序贪心法，每次将最大欠款人与最大收款人配对转账 `min(|debt|, credit)`，保证 $N$ 人最多不超过 $N-1$ 笔转账（且通常远少于两两逐笔转账次数）。
   - **双粒度结清支持（消除原稿歧义）**：
     - **单笔优化转账确认**：针对算法算出的每一条建议转账（如“张三 → 李四 ¥42.50”），支持点击“标记已转”写入 `split_settlements`，实时扣减剩余应收/应付，解决“张三先转了、王五还没转”的真实场景（也支持撤销误点）。
     - **整组一键结清**：当组内全员结清完毕时，一键将当前未结清的 `split_bills` 标记 `is_settled=True` 并归档对应 `split_settlements`，开始新一周期合买。
   - 展示**优化前后笔数对比**（例如“原始共需 6 笔转账 → 优化后仅需 2 笔”），支持**一键复制微信/QQ 群结算文本**。

---

### 模块 3：自定义 AI 消费分析顾问

1. **先算后说 + 隐私脱敏机制**：
   - 用户在“AI 顾问”页选择分析月份和报告风格（如 `温和鼓励` / `客观理性` / `毒舌省钱教练`），点击“生成 AI 消费分析”。
   - Python 先从数据库计算完整的结构化消费摘要 JSON（总支出、预算达成率、分类金额与占比、环比变化、外卖/奶茶频次、异常大额消费、月底预测结余）。
   - **隐私脱敏开关（默认开启）**：
     - 开启时：发送给 AI 的上下文**仅包含聚合统计数值、分类名称与脱敏标签**（如“某餐饮单笔大额 ¥186”），绝不发送具体商户名、交易对方姓名或个人备注。
     - 关闭时：额外附带 Top 10 高频商户名以便 AI 给出更具体的门店级建议（界面明确提示风险）。
   - **直接读取账单导出文件并强脱敏分析（用户新增需求）**：
     - 允许用户在 AI 顾问页直接选择微信/支付宝导出的 CSV/XLSX 账单文件交给 AI 深度分析（无需先全部入库也能分析，或分析任意历史区间导出文件）。
     - **Python 强脱敏引擎**：复用账单解析器后，自动剔除文件头部实名/微信昵称/支付宝账号/导出者信息；用正则与规则将所有文本里的**手机号、身份证号、银行卡号/长订单号、邮箱、精确宿舍门牌号、个人转账姓名**全部替换为标准脱敏占位符（如 `[已脱敏手机]`、`[已脱敏单号]`、`[个人转账对象]`）。
     - **两步透明确认体验**：支持先调用脱敏预览接口，在 App 上向用户展示**脱敏统计**（例如“已自动剥离头部实名、脱敏 2 处手机号、96 处订单号、5 处个人转账姓名”）及前 15 行脱敏后样本；用户确认安全后再由 Python 把精确汇总统计 + 上限 80 条关键脱敏流水发给自定义 AI 模型生成报告（同样支持无 Key 时离线规则简报兜底）。
2. **用户自定义 AI 模型（OpenAI 兼容协议）**：
   - 设置页提供快捷预设下拉（用户点选自动填入 Base URL 与推荐模型名，也支持全部手改）：
     - **DeepSeek**：`https://api.deepseek.com/v1`（如 `deepseek-chat`）
     - **通义千问（DashScope）**：`https://dashscope.aliyuncs.com/compatible-mode/v1`（如 `qwen-plus`）
     - **Kimi（Moonshot）**：`https://api.moonshot.cn/v1`（如 `moonshot-v1-8k`）
     - **智谱 GLM**：`https://open.bigmodel.cn/api/paas/v4`（如 `glm-4-flash`）
     - **硅基流动 / 本地 Ollama / 自定义 OpenAI 兼容端点**
   - 用户填写 `Base URL`、`API Key`、`Model Name`，点击 **“测试连接”** 调用后端 `/api/v1/ai/test` 做一次极短请求（`max_tokens=16`），返回清晰状态或排错提示（401 密钥错误 / 404 模型名错误 / 超时 / 域名不可达）。
   - **调用架构、SSRF 防护与密钥安全（我的工程决策）**：
     - **保持 Python 后端统一编排与转发**：由 Python 后端完成脱敏摘要构建、Prompt 组装、OpenAI 兼容接口调用与结构化解析（保证 Python 课程核心代码完整性）。
     - **传输与存储安全**：`Base URL`、`API Key`、`Model Name` **只保存在用户手机本地加密存储（`EncryptedSharedPreferences`）中**，通过宝塔 Nginx 提供的 **HTTPS** 加密信道随请求发给后端；**后端绝不落盘 `API Key`，也不在任何异常或访问日志中打印 `API Key`**。
     - **SSRF 安全边界与 Ollama 支持**：由于后端运行在装有宝塔面板的阿里云公网服务器上，后端在请求用户提供的 `Base URL` 前**强制解析目标主机 IP 并默认拦截回环（`127.0.0.0/8`、`::1`）、私有网段（`10/8`、`172.16/12`、`192.168/16`）和云元数据地址（`169.254.169.254`）**，防止被利用探测宝塔端口或阿里云内网；仅当本地开发或同机部署 Ollama 且在服务端环境变量显式设置 `ALLOW_PRIVATE_AI_ENDPOINTS=true` 时放行私网地址（生产默认关闭，且前端设置页对本地 Ollama 给出“仅限本地开发或同机部署后端使用”的清晰提示）。
     - 若用户未配置 AI Key，界面给出清晰引导，同时提供一个“离线规则版消费简报（Fallback）”按钮，保证无 API Key 时页面依然完整可用。
3. **结构化报告输出与历史留存**：
   - Python 通过明确的系统 Prompt 约束 AI 返回固定结构（JSON 或规范分段 Markdown，含容错解析）：
     1. **消费画像一句话总结**
     2. **本月亮点与消费隐患（3 条，均锚定 Python 算出的真实数字）**
     3. **下周可执行省钱行动清单（3～5 条具体动作 + 预计可省金额）**
   - 生成成功后，Python 将报告内容、所用的模型名、月份与风格保存在 `ai_reports` 表中（不存 Key），方便用户随时回看历史月度报告。

---

## 7. 数据模型设计（SQLite）

后端采用 SQLite 单文件数据库（位于 `/app/data/campus_ledger.db`），核心表设计如下：

1. **`users`**：`id`, `username` (UNIQUE), `password_hash`, `created_at`
2. **`transactions`**：`id`, `user_id`, `occurred_at`, `direction` (`expense` / `income`), `amount_cents`, `merchant`, `item_desc`, `category`, `note`（手写备注，默认空串）, `source` (`wechat` / `alipay` / `manual` / `demo`), `dedup_hash`, `is_demo`, `created_at`；唯一索引 `(user_id, source, dedup_hash)`
3. **`custom_categories`**（新增，支持手写自定义收支分类）：`id`, `user_id`, `direction` (`expense` / `income`), `name`, `created_at`；唯一索引 `(user_id, direction, name)`
4. **`merchant_category_rules`**：`id`, `user_id`, `merchant_pattern`, `category`, `updated_at`；唯一索引 `(user_id, merchant_pattern)`
5. **`budgets`**：`id`, `user_id`, `year_month` (如 `2026-12`), `limit_cents`, `updated_at`；唯一索引 `(user_id, year_month)`
6. **`split_groups`**：`id`, `user_id`, `name`, `members_json`（成员昵称列表，含默认本人）, `is_demo`, `created_at`
7. **`split_bills`**：`id`, `user_id`, `group_id`, `title`, `bill_date`, `payer_name`, `extra_fee_cents`（正为净附加费，负为净优惠）, `total_cents`, `is_settled`, `is_demo`, `created_at`
8. **`split_items`**：`id`, `bill_id`, `name`, `quantity`, `price_cents`, `participants_json`（参与该商品的成员列表）
9. **`split_settlements`**（新增，我的工程决策）：`id`, `user_id`, `group_id`, `from_member`, `to_member`, `amount_cents`, `is_archived`（整组归档时置 True）, `settled_at`
10. **`ai_reports`**：`id`, `user_id`, `year_month`（文件分析时记录文件起止区间或月份）, `source_type` (`monthly_db` / `exported_file`), `model_name`, `persona`, `desensitized` (bool), `redaction_stats_json`（可选，文件分析脱敏计数）, `summary_json`（触发时的统计快照）, `report_markdown`, `created_at`

---

## 8. 后端 API 接口规划（FastAPI `/api/v1`）

| 分组 | 端点 | 用途 |
|---|---|---|
| 健康检查 | `GET /health` | 返回服务状态与版本，供安卓端连通性检测及 Docker 健康检查 |
| 认证 | `POST /api/v1/auth/register`、`POST /api/v1/auth/login`、`GET /api/v1/auth/me` | 轻量注册、登录获取 JWT、校验当前登录态 |
| 演示数据 | `POST /api/v1/demo/load`、`DELETE /api/v1/demo/clear` | 一键导入/清除模拟大学生账单与宿舍分账数据 |
| 账单与规则 | `POST /api/v1/bills/import`（Multipart 文件） | 解析导入微信/支付宝/标准 CSV/XLSX 账单并返回新增/跳过统计 |
| | `GET /api/v1/bills`、`POST /api/v1/bills`、`PATCH /api/v1/bills/{id}`、`DELETE /api/v1/bills/{id}` | 账单筛选分页列表、完整手写自定义收支记账（含物品/金额/时间/备注/自定义分类）、编辑改分类（可选记规则回刷历史）、删除 |
| | `GET /api/v1/categories`、`POST /api/v1/categories`、`DELETE /api/v1/categories/{id}` | 获取预设+自定义收支分类、新建/删除用户自定义支出或收入分类 |
| | `GET /api/v1/budget`、`PUT /api/v1/budget` | 查询/设置月度预算 |
| 洞察分析 | `GET /api/v1/analytics/monthly?month=YYYY-MM` | 返回月度总览、分类占比、每日趋势、拿铁因子统计、异常消费与月底结余预测 |
| 小票与分账 | `POST /api/v1/splits/ocr`（Multipart 图片 + 可选 `mode=auto\|receipt\|takeout`） | 低内存子进程执行 OpenCV + RapidOCR 双模式解析（纸质小票/外卖截图），返回 `detected_mode`、`items`、`detected_fees`、`detected_discounts`、`detected_extra_fee_cents`、`detected_total_cents` 与 `diff_cents` |
| | `GET /api/v1/splits/groups`、`POST /api/v1/splits/groups`、`DELETE /api/v1/splits/groups/{id}` | 管理分账组与室友列表 |
| | `GET /api/v1/splits/groups/{id}/bills`、`POST /api/v1/splits/groups/{id}/bills`、`DELETE /api/v1/splits/bills/{bill_id}` | 查看/新建/删除分账单（服务端以整数分校验并计算每人应付） |
| | `GET /api/v1/splits/groups/{id}/settlement` | 计算实时净余额与最少转账次数清账方案（已扣除 `split_settlements` 还款记录，含优化前后笔数对比与群发文本） |
| | `POST /api/v1/splits/groups/{id}/settlements`、`DELETE /api/v1/splits/settlements/{settlement_id}` | 记录/撤销单笔已确认优化转账（支持部分结清） |
| | `POST /api/v1/splits/groups/{id}/settle-all` | 整组一键结清并归档当前周期分账单与还款记录 |
| AI 顾问 | `POST /api/v1/ai/test` | 测试用户自定义 AI 模型连通性（不落盘 Key） |
| | `POST /api/v1/ai/analyze`、`GET /api/v1/ai/reports` | 生成并保存指定月份的 AI 消费总结与建议（支持脱敏开关与风格）、查询历史报告 |
| | `POST /api/v1/ai/desensitize-file`、`POST /api/v1/ai/analyze-file` | 直接读取微信/支付宝导出账单文件并强脱敏预览（返回脱敏计数与前 15 行样本）、将强脱敏摘要与抽样发给自定义 AI 生成深度报告并留存 |

---

## 9. Android 客户端信息架构（Kotlin + Jetpack Compose）

采用现代 Material 3 风格，结构简洁直观：

- **登录/注册页**：用户名 + 密码、切换注册/登录、底部折叠项“配置后端服务器地址 & 测试连接”。
- **主界面（底部 4 个 Tab + 顶部右上角设置图标）**：
  1. **洞察 Tab（首页）**：月份切换器、预算进度条与预警横幅、月底结余预测卡片、分类占比环图 + 每日支出趋势图、“拿铁因子”高频提醒卡片；无数据时展示醒目的“导入账单 / 一键载入演示数据”引导卡片。
  2. **账单 Tab**：顶部“导入微信/支付宝账单”和“手动记一笔”按钮、分类筛选条、账单时间轴列表（带“异常大额”徽章），点击单笔可修改分类并一键记住商户规则。
  3. **分账 Tab**：分账组切换（如“308 宿舍 12 月合买”）、组内未结清总览与“查看最少转账清账方案”入口（含一键复制微信催款文案）、以及“拍小票/选图智能分账”大按钮 → OCR 识别结果可编辑确认页 → 勾选每项参与室友与垫付人 → 保存并即时看本单每人应付。
  4. **AI 顾问 Tab**：月份与点评风格选择器、脱敏状态提示条、“生成 AI 消费分析”按钮（未配 Key 时提示去配置并提供规则版简报）、结构化报告展示卡片与历史报告切换。
- **设置页**：
  - 自定义 AI 模型配置（预设模板、Base URL、API Key 密文输入、Model Name、默认脱敏开关、“测试连接”按钮）。
  - 服务器地址配置与连通性测试。
  - 演示数据一键载入 / 清空。
  - 退出登录。

---

## 10. 云构建与国内服务器部署设计

### GitHub 仓库结构（Monorepo）
```
campus-ledger/
├── backend/                     # Python FastAPI 后端
│   ├── app/
│   │   ├── api/                 # 路由层
│   │   ├── core/                # 配置、JWT、安全工具
│   │   ├── db/                  # SQLite ORM 模型与会话
│   │   ├── services/            # 核心业务（账单解析、ML预测、OCR、清账算法、AI编排）
│   │   └── main.py
│   ├── tests/                   # pytest 单元测试与接口集成测试
│   ├── requirements.txt
│   └── Dockerfile
├── android/                     # 原生 Kotlin Jetpack Compose 工程
│   ├── app/src/main/...
│   ├── gradle/wrapper/
│   ├── build.gradle.kts
│   └── settings.gradle.kts
├── .github/workflows/
│   ├── backend-ci.yml           # Python 3.12 自动跑 pytest
│   └── android-apk.yml          # Ubuntu 云端自动编译 Debug APK 并上传 Artifact
├── docker-compose.yml           # 国内服务器一键部署脚本
└── docs/superpowers/specs/      # 设计文档与开发计划
```

### 云端自动构建与部署流程
1. **GitHub Actions 安卓云构建（`android-apk.yml`）**：
   - 触发条件：推送到 `main` 分支（当 `android/**` 变更时）或手动点击 `workflow_dispatch`。
   - 环境：`ubuntu-latest` + `actions/setup-java@v4`（JDK 17）+ Gradle 缓存。
   - 支持通过 GitHub Repository Variables/Secrets 注入默认 `DEFAULT_API_BASE_URL`（如用户的国内服务器 `http://x.x.x.x:8000`）写入 `BuildConfig`，避免每次装包都手输地址。
   - 执行 `./gradlew assembleDebug`（并跑 `./gradlew testDebugUnitTest`），将编译生成的 `campus-ledger-debug.apk` 上传为 Actions Artifact，用户直接在 GitHub 网页下载装到手机。
2. **阿里云广州 2C2G（宝塔面板）后端部署（`docker-compose.yml`）**：
   - `Dockerfile` 基于 `python:3.12-slim`（`linux/amd64`），安装 OpenCV/RapidOCR 所需最小系统依赖（`libglib2.0-0`、`libgl1` 等），pip 配置清华源加速，构建时预热 RapidOCR ONNX 模型文件写入镜像层。
   - **资源隔离与防 OOM 配置（关键）**：
     - 仅监听 `127.0.0.1:8000`（不直接裸露公网端口），通过宝塔面板为独立二级域名配置 **Nginx 反向代理 + Let's Encrypt 免费 HTTPS 证书**（并将 `client_max_body_size` 设为 `10m` 以支持小票图片与大账单上传）。
     - `docker-compose.yml` 配置单 Uvicorn Worker、容器硬性内存限制 `mem_limit: 800m`、重启策略 `restart: unless-stopped`；部署文档明确提示通过宝塔“Linux 工具箱”检查/开启 **2GB Swap**，确保即使高峰推理也绝不波及同机已有备案网站。
   - 宿主机通过 `./data:/app/data` 持久化 SQLite 文件；首次运行若未配置 `JWT_SECRET_KEY` 则自动生成并持久化到 `/app/data/.jwt_secret`，避免重启容器导致 Token 全部失效。
   - 支持在宝塔 Docker 管理器或 SSH 中一条 `docker compose up -d --build` 拉起；同时提供可选 GitHub Actions SSH 自动部署工作流模板（按需填入 Secrets 启用）。

---

## 11. 留给实施阶段（Builder）决定的细节

以下细节不影响整体产品与架构边界，交由实施阶段按最佳实践直接确定：
- Android 端具体的 Compose 配色板、图标样式、图表实现方式（自定义 Jetpack Compose Canvas 绘制或成熟开源 Compose 图表库 Vico）。
- Android 端 Gradle、Compose BOM、Retrofit、Kotlin 具体稳定小版本号（需与 JDK 17 + AGP 8.x 兼容并通过 GitHub Actions 实际编译验证）。
- Python 端 ORM 选用 SQLAlchemy 2.0 还是 SQLModel，以及具体内部模块拆分与单元测试组织方式。
- AI Prompt 的具体措辞优化与 JSON/Markdown 容错解析实现细节。
- 模拟大学生演示数据的具体商户名、日期分布与金额随机种子。

