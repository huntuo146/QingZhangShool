# 轻账校园（CampusLedger）

> 面向中国高校大学生的**多语言原生安卓智能记账、宿舍分账与自定义 AI 消费顾问**系统。  
> **技术栈**：Android 原生 Kotlin（Jetpack Compose + Material 3） + Python 3.12（FastAPI + SQLAlchemy 2.0 + pandas + scikit-learn + OpenCV + RapidOCR）+ SQLite + Docker Compose + GitHub Actions CI/云编 APK。

---

## 一、核心功能与亮点

| 模块 | 解决的大学生痛点 | 核心技术实现 |
| :--- | :--- | :--- |
| **1. 生活费账单洞察 & 完整日常记账** | 微信/支付宝账单难合并、月初潇洒月底吃土、日常零花与自定义分类记不清 | 支持微信 `.csv`/`.xlsx`、支付宝 `.csv` 自动识别与交易单号去重；支持手写自定义收支名称/备注/自定义分类 CRUD；三级混合分类（用户商户规则 > 校园词典 > `scikit-learn` TF-IDF + LogisticRegression）；预算 80%/100% 预警、拿铁因子分析、IQR 大额异常检测与 `scikit-learn` Ridge+线性融合月底结余预测；原生 Compose `Canvas` 甜甜圈与每日趋势图 |
| **2. 双模式小票/外卖截图 OCR & 智能宿舍 AA 清账** | 宿舍聚餐小票长、美团/饿了么拼单带配送费与满减、几个人垫付后转账来回绕晕 | 支持纸质小票拍照（`TakePicture` + `FileProvider`）与外卖截图选图（`PickVisualMedia`）；客户端 EXIF 校正 + ≤1280px JPEG85 压缩；服务端低内存短生命周期子进程 OpenCV + RapidOCR（`Semaphore(1)` 串行保护，适合 2C2G 服务器）；支持**顶对齐/底对齐**外卖价格布局解析与总额差异 `diff_cents` 预警；全整数分（`*_cents`）最大余数法比例分摊配送费/满减；**最少转账（Min-Cash-Flow）** 算法（例如 9 笔原始欠款压至 ≤3 笔），支持两阶段单笔标记已还/撤销、复制微信群结算文案与整组一键结清 |
| **3. 可自定义模型 & 强脱敏 AI 消费顾问** | 担心账单隐私泄露、不想被单一收费大模型锁死、没有 API Key 也想看分析 | 支持 **DeepSeek / 通义千问 / Kimi / 智谱 GLM / 硅基流动 / 本地 Ollama / 自定义 OpenAI 兼容接口**；API Key 仅使用 Android `EncryptedSharedPreferences` 加密存于本机、服务端零落盘零日志；内置 DNS/IP/IPv4-mapped IPv6 SSRF 防护与 `follow_redirects=False`；支持**按月数据库聚合分析**与**直接上传微信/支付宝导出文件两步强脱敏预览**（剥离表头实名 + 正则抹除手机号/身份证/≥12位单号/邮箱/宿舍地址/个人转账姓名）；无 Key 时可一键生成离线规则简报 |
| **4. 轻量账号隔离 & 一键演示模式** | 多人联调与课堂答辩需要零门槛快速体验完整数据 | 用户名+密码注册登录（PBKDF2-SHA256 20 万轮哈希 + 7 天 JWT Bearer Token + 401 全局自动登出）；幂等一键载入/清除模拟大学生月度账单、预算与 402 宿舍分账组（清除时保留用户真实数据） |

---

## 二、系统架构

```mermaid
flowchart LR
    subgraph Android["Android 客户端 (Kotlin + Jetpack Compose + Material 3)"]
        UI["4 Tab 页面 + 设置页\n(洞察 / 账单 / 分账 / AI 顾问)"]
        CORE["UrlNormalizer · MoneyFormat(BigDecimal)\nImageCompressor(EXIF+1280px) · SecurePrefs"]
        NET["Retrofit + OkHttp\n动态 BaseURL · Auth 401 · 脱敏日志"]
        UI --> CORE --> NET
    end

    subgraph Cloud["阿里云 2C2G 服务器 (宝塔 Nginx HTTPS + Docker Compose)"]
        NGX["Nginx HTTPS 反向代理\n(独立二级域名, 不影响已有备案站点)"]
        API["FastAPI 单 Worker (127.0.0.1:8000)\n内存限制 800MB"]
        ML["pandas + scikit-learn\n分类 / IQR / Ridge 预测"]
        OCR["短生命周期 RapidOCR 子进程\nSemaphore(1) · 用完即释内存"]
        DB[("SQLite 10 表\n外键级联 + user_id 隔离")]
        NGX --> API
        API --> ML
        API --> OCR
        API --> DB
    end

    LLM["用户自选 OpenAI 兼容大模型\n(DeepSeek / Qwen / Kimi / GLM 等)"]

    NET -- "HTTPS JSON / Multipart" --> NGX
    API -- "脱敏摘要 + 当次请求 Key (不落盘)" --> LLM
```

---

## 三、目录结构

```text
.
├── .github/workflows/
│   ├── backend-ci.yml         # Python 3.12 后端 50 项 pytest 自动化 CI
│   └── android-apk.yml        # JDK 17 + Gradle 8.9 跑安卓单测并自动产出 Debug APK
├── backend/                   # Python 3.12 + FastAPI 后端
│   ├── Dockerfile             # 适配国内镜像源 + 构建期预热 RapidOCR ONNX 模型
│   ├── requirements.txt
│   ├── app/
│   │   ├── api/               # auth / demo / bills / analytics / splits / ai
│   │   ├── core/              # config / security (PBKDF2 + PyJWT)
│   │   ├── db/                # SQLAlchemy 2.0 + 10 张 SQLite 表
│   │   ├── schemas/           # Pydantic v2 契约
│   │   └── services/          # 账单解析 / 混合分类 / 统计预测 / OCR / AA清账 / 强脱敏AI
│   └── tests/                 # 50 项端到端 & 算法 & 安全测试（0 warnings）
├── android/                   # 原生 Kotlin + Jetpack Compose 安卓客户端
│   └── app/src/
│       ├── main/java/com/campusledger/app/
│       │   ├── core/          # UrlNormalizer / MoneyFormat / BillFileValidator / ImageCompressor / SecurePrefs
│       │   ├── data/          # ApiService / NetworkClient / DTOs / 4 Repositories
│       │   └── ui/            # auth / dashboard / bills / splits / ai / settings / navigation
│       └── test/java/com/campusledger/app/   # 6 套纯 JVM 单元测试（含 MockWebServer）
├── docker-compose.yml         # 仅监听 127.0.0.1:8000，mem_limit: 800m
└── docs/
    ├── deploy-baota.md        # 阿里云 2C2G 宝塔面板 10 分钟部署手册
    └── superpowers/           # 完整设计规范与前后端实施计划
```

---

## 四、本地运行后端与测试

```powershell
# 1. 创建虚拟环境并安装依赖（国内推荐清华 PyPI 源）
cd backend
python -m venv ..\.venv
..\.venv\Scripts\pip install -i https://pypi.tuna.tsinghua.edu.cn/simple -r requirements.txt

# 2. 启动开发服务器（http://127.0.0.1:8000，Swagger 文档：/docs）
uvicorn app.main:app --reload --host 0.0.0.0 --port 8000

# 3. 运行全量 50 项后端单元测试
cd ..
pytest backend/tests/ -vv
```

---

## 五、阿里云 2C2G（宝塔面板）部署

完整图文步骤见 **[docs/deploy-baota.md](docs/deploy-baota.md)**，核心设计确保**与已有备案网站和平共处、绝不 OOM**：

1. 在宝塔面板开启 **2GB Linux Swap**；
2. 拉取仓库并执行 `docker compose up -d --build`（容器内存上限 `800m`，仅绑定 `127.0.0.1:8000`，绝不抢占宿主 80/443）；
3. 在宝塔新增独立二级域名站点（如 `ledger.yourdomain.com`），申请免费 Let's Encrypt SSL 证书并配置反向代理至 `http://127.0.0.1:8000`（设置 `client_max_body_size 10m`、`proxy_read_timeout 90s`）；
4. 访问 `https://ledger.yourdomain.com/health` 返回 `{"status":"ok","version":"1.0.0"}` 即部署成功。

---

## 六、GitHub Actions 云端自动构建 APK（本地免装 Android Studio）

本仓库已配置 **[.github/workflows/android-apk.yml](.github/workflows/android-apk.yml)**：

- 每次推送 `android/**` 到 `main` 自动执行 `gradle -p android testDebugUnitTest assembleDebug`；
- 也可在仓库 **Settings → Secrets and variables → Actions → Variables** 添加 `DEFAULT_API_BASE_URL`（例如 `https://ledger.yourdomain.com/`），或在 **Actions → Android APK Build → Run workflow** 手动填入默认服务器地址直接编出定制 APK；
- 构建完成后在 Workflow 页面的 **Artifacts** 中下载 `campus-ledger-debug-apk` 即可安装到 Android 8.0+ 真机（App 登录页与设置页也支持运行时免重编随时切换服务器地址）。

---

## 七、5 分钟课程答辩演示脚本

1. **连通与轻量登录（30 秒）**：打开手机端 APK → 展开「配置服务器地址」点击「保存并测试连接」展示 HTTPS 后端 `/health` 绿灯 → 注册新账号登录进入 4 Tab 主框架。
2. **生活费洞察与算法预测（1 分钟）**：在「洞察」空状态点击 **「一键载入模拟大学生数据」** → 展示月度收支概览、80%/100% 预算预警条、`scikit-learn` Ridge 月底结余预测（含置信度）、原生 Canvas 分类环图与每日趋势图、拿铁因子与 IQR 大额异常标记。
3. **日常记账、导入与规则学习（1 分钟）**：切到「账单」Tab → 点右下角 **「+ 记一笔」**，新建一个自定义分类并手写记一笔自定义消费与收入；演示导入真实微信/支付宝 CSV（自动去重统计），点击一笔账单修改分类并勾选 **「记住该商户分类规则」+「同步修正历史同商户账单」**，展示历史批量回刷提示。
4. **双模式小票/外卖 OCR & 最少转账清账（1.5 分钟）**：切到「分账」Tab → 展示 402 宿舍示例组的 **「算法优化：原需 9 笔 → 现仅需 ≤3 笔」** 清账卡，演示单笔「标记已还」/「撤销」与「复制微信结算文案」；再演示 **「拍小票」/「外卖截图」** → 压缩上传 RapidOCR → 人工微调商品、配送费与满减（展示 `diff_cents` 预警与实时每人应付试算）→ 保存分账单。
5. **自定义 AI 模型 & 账单文件强脱敏（1 分钟）**：点右上角「设置」选择 DeepSeek/通义千问预设、填入 API Key（掩码 + 本地加密）点「测试连接」→ 切到「AI 顾问」Tab 演示 **「按月消费分析」**，以及核心亮点 **「选择微信/支付宝导出文件 → 弹出两步强脱敏预览（展示已剥离表头与脱敏计数/前 15 行样本）→ 确认发给 AI 分析」**（若无 Key 亦可展示一键离线规则简报）。
