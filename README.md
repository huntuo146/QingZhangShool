# 轻账校园（CampusLedger）

> 面向高校学生的**原生 Android 智能记账、宿舍 AA 分账与强脱敏自定义 AI 消费顾问**。  
> **技术栈**：Android Kotlin（Jetpack Compose + Material 3） · Python 3.12（FastAPI + SQLAlchemy 2.0 + pandas + scikit-learn + OpenCV + RapidOCR）· SQLite · Docker Compose · GitHub Actions。

---

## 核心特性

### 1. 生活费洞察与全功能日常记账
- **微信 / 支付宝大账单导入与即焚解析**：自动识别微信 `.csv` / `.xlsx` 与支付宝 `.csv`，单文件最大支持 **50MB** 流式上传与逐行解析，按交易单号自动去重；**解析/脱敏完成后服务器即刻物理销毁原始临时文件**，兼顾 2C2G 小内存安全与磁盘零残留。
- **日常记账与周期账单**：支持手写收支、自定义分类管理、周期固定账单（房租 / 话费 / 会员自动生成）、全局搜索与高级筛选、按月 / 全量 CSV 导出。
- **智能消费分析与预算预警**：三级混合自动分类（用户商户规则 > 校园词典 > `scikit-learn` TF-IDF + LogisticRegression）、预算 80% / 100% 通知预警、拿铁因子分析、IQR 大额异常检测与 Ridge + 线性融合月底结余预测。
- **手机 / 平板自适应原生体验**：完整适配 Android 手机、折叠屏与平板横竖屏/分屏模式（中屏精简侧边导航、大屏展开式品牌侧栏、双列洞察仪表盘、左右分栏账单与分账台、AI 双栏报告沉浸阅读区）；内置浅色 / 深色 / 跟随系统主题、金额一键隐身模式、原生桌面小组件（Widget）与每日记账提醒。

### 2. 双引擎小票 / 外卖截图 OCR 与宿舍 AA 清账
- **视觉大模型 + 本地 OCR 自动切换**：支持配置任意 OpenAI 兼容视觉模型（如 Deepseek / Gemini / GPT）高精度识别外卖拼单与纸质小票；未配置或网络异常时**自动切换本地 RapidOCR 子进程**（`Semaphore(1)` 串行内存隔离，适合 2C2G 小内存服务器）。
- **精准分摊与最少转账算法**：全整数分（`*_cents`）最大余数法按比例分摊配送费与满减；基于 **Min-Cash-Flow 最少转账算法**压缩宿舍多人垫付账目，支持单笔核销 / 撤销、一键复制微信群结算文案与整组结清。

### 3. 自定义大模型与强脱敏 AI 消费顾问
- **零绑定多模型接入**：内置 DeepSeek、通义千问、Kimi、智谱 GLM、硅基流动、本地 Ollama 及自定义 OpenAI 兼容接口；支持**自动拉取上游模型列表**、自定义分析人设、思考强度与最大输出长度配置；无 Key 时支持离线规则简报。
- **隐私优先设计**：用户填写的 AI / 视觉 API Key 仅通过 Android `EncryptedSharedPreferences` 加密保存于本机，服务端零收集、零日志；账单文件深度分析同样支持最大 **50MB** 上传，脱敏预览与分析完成后服务器**立即销毁原始上传文件**（剥离实名表头并正则抹除手机号、身份证、长单号、邮箱与宿舍地址）；后端内置 DNS / IP SSRF 防护与 `follow_redirects=False`。

### 4. 账号安全与自动化分发
- **邮箱验证 + 无感人机防刷**：集成 Resend 邮箱验证码（内置 CID 内联 Logo 模板，适配 Gmail 与国内主流邮箱），支持强制邮箱验证注册、老账号补绑、邮箱验证码改密与忘记密码找回；支持阿里云 ESA 无感优先验证（正常用户后台静默通过零打扰，命中风控自动无缝弹出滑块二次验证）与 IP / 账号 / 全局三级防轰炸限流。
- **应用内自动检查更新**：支持读取 GitHub Releases 最新 APK、语义版本比对、按需申请文件与「安装未知应用」权限后拉起系统安装器；中国网络环境直连超时时自动提示并切换至国内加速镜像下载。

---

## 目录结构

```text
.
├── .github/workflows/
│   ├── backend-ci.yml         # Python 3.12 后端 pytest 自动化测试
│   └── android-apk.yml        # JDK 17 + Gradle 8.9 单元测试、R8 正式包打包与自动发布 Release
├── android/                   # 原生 Android 客户端（Kotlin + Jetpack Compose + Material 3）
│   ├── app/src/main/java/com/campusledger/app/
│   │   ├── core/              # 安全存储、EndpointVault、图片压缩、更新管理、权限与通知
│   │   ├── data/              # Retrofit / OkHttp 网络层与仓库封装
│   │   ├── ui/                # 认证、洞察、账单、分账、AI 顾问、设置页与主题组件
│   │   └── widget/            # 原生桌面小组件
│   └── app/src/test/          # JVM 单元测试
├── backend/                   # Python 3.12 + FastAPI 后端服务
│   ├── Dockerfile             # 适配国内镜像源并预热 RapidOCR ONNX 模型
│   ├── app/
│   │   ├── api/               # 认证、账单、分账、周期账单、预算、AI 顾问路由
│   │   ├── core/              # 配置、数据库、JWT 安全与启动自迁移
│   │   ├── services/          # OCR、ML 洞察、强脱敏、Resend 邮件与人机验签
│   │   └── static/            # 无感人机验证页、网页认证页与内联 Brand Logo
│   ├── tests/                 # 后端自动化测试套件
│   └── .env.example           # 脱敏环境变量模板
├── docs/                      # 部署手册与设计文档
├── docker-compose.yml         # 生产容器编排（127.0.0.1:8000，含健康检查与内存限额）
└── RELEASE_NOTES.md           # 当前版本发布说明
```

---

## 快速开始

### 一、部署后端服务（Docker Compose）

1. 复制环境变量模板并按需填写自己的凭据（**切勿将真实 `.env` 提交到 Git**）：

```bash
cp backend/.env.example .env
chmod 600 .env
```

2. 在 `.env` 中配置核心变量（均为示例占位，请替换为自己的实际值）：

| 变量名 | 说明 | 示例值 |
| :--- | :--- | :--- |
| `JWT_SECRET_KEY` | JWT 签名密钥（建议 32 位以上随机字符串） | `replace-with-strong-random-secret` |
| `EMAIL_PROVIDER` | 邮件驱动：`resend`（生产）或 `console`（本地调试） | `resend` |
| `RESEND_API_KEY` | Resend 控制台颁发的 API Key | `re_your_api_key_here` |
| `RESEND_FROM_EMAIL` | 已完成 SPF/DKIM 验证的发信地址 | `轻账校园 <noreply@example.com>` |
| `CAPTCHA_PROVIDER` | 人机验证模式：`none` / `esa_ai_captcha` / `aliyun_captcha` / `webhook` | `none` |
| `ALIYUN_CAPTCHA_PREFIX` | 阿里云 ESA / 验证码 2.0 身份标（启用时填写） | `esa-xxxxxxxx` |
| `ALIYUN_CAPTCHA_SCENE_IDS` | 各场景 SceneId 映射 | `send_code:xxx,register:xxx,login:xxx,reset_password:xxx` |
| `CAPTCHA_VERIFY_PAGE_URL` | 客户端内嵌人机验证页地址 | `https://api.example.com/static/captcha.html` |

3. 启动容器并检查健康状态：

```bash
docker compose build --build-arg APT_MIRROR=mirrors.aliyun.com
docker compose up -d
curl http://127.0.0.1:8000/health
```

> 若部署在宝塔 Nginx / 阿里云 ESA 后方，可参考 [docs/deploy-baota.md](docs/deploy-baota.md) 配置 HTTPS 反代、大文件上传上限（建议 `client_max_body_size 60m`）、长请求超时（`proxy_connect_timeout 15s`，建议 `proxy_read_timeout 180s`、`proxy_send_timeout 180s`、`send_timeout 180s`）与源站防穿透策略。若需超长思考请求端到端接近 `180s`，请同步关注后端 AI / 视觉 OCR（`120s` / `45s`）与客户端（读 `135s` / 写 `120s`）超时配置。

---

### 二、构建 Android 客户端

#### 方式 1：GitHub Actions 云端自动构建（推荐）
1. Fork 或克隆本仓库，在 GitHub 仓库的 **Settings → Secrets and variables → Actions → Secrets** 中按需配置：
   - `DEFAULT_API_BASE_URL`：你的后端根地址（如 `https://api.example.com/`），编译期会经滚动掩码混淆写入 `EndpointVault`，不以明文出现在源码或 DEX 中。
   - `RELEASE_KEYSTORE_BASE64`、`RELEASE_KEYSTORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`（可选，配置后使用自有签名正式发布）。
2. 推送至 `main` 分支后，工作流会自动运行单元测试、构建 R8 正式包并发布至 GitHub Releases。

#### 方式 2：本地 Gradle 构建（需 JDK 17 + Android SDK）

```bash
gradle -p android \
  -PdefaultApiBaseUrl="https://api.example.com/" \
  testDebugUnitTest assembleRelease
```

---

### 三、本地运行后端测试

```bash
cd backend
python -m venv ../.venv
../.venv/Scripts/pytest tests -q --ignore=tests/test_ocr.py
```

---

## 安全与开源声明

- 项目采取MIT协议进行开源，仅收集必要权限用于正常APP运行，如想自行部署后端请查看docs目录文档自行部署
-  请勿在公开仓库、Issue 或 PR 中提交任何真实密钥、签名证书或个人账单数据以及apikey。
