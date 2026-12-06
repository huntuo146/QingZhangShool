# DeepSeek 编码任务单 — 后端 Task 8（后端收尾）：2C2G 宝塔 Docker 部署、后端 GitHub Actions CI 与运维手册

你现在负责 **轻账校园（CampusLedger）** 的 Python 后端最后一项收尾任务 **Task 8**。Task 1–7 全部业务与测试（50/50）已零警告通过验收。请严格遵循面向 **阿里云广州 2C2G x86_64 + 宝塔面板（同机跑有已备案网站）** 的国内镜像加速与资源隔离要求，不要改动已有 Python 业务代码。

> **【网络与国内镜像源硬性要求】**：
> - `backend/Dockerfile` 面向国内阿里云广州服务器构建，**APT 系统源与 PyPI 源必须全部切换为国内镜像（清华源 / 阿里源）**，避免线上 `docker compose build` 卡死或超时；
> - 若本地运行校验需要安装任何包（如 `PyYAML`），必须使用国内镜像源：`uv pip install -i https://pypi.tuna.tsinghua.edu.cn/simple <包名>`。

## 1. 需要创建的文件（根目录 `D:\python`）
1. Create: `backend/Dockerfile`
2. Create: `backend/.dockerignore`
3. Create: `docker-compose.yml`（仓库根目录）
4. Create: `.github/workflows/backend-ci.yml`
5. Create: `docs/deploy-baota.md`

## 2. 各文件精确规范

### 2.1 `backend/.dockerignore`
忽略 `__pycache__/`, `*.pyc`, `.venv/`, `.pytest_cache/`, `data/`, `*.db`, `.jwt_secret`, `tests/`, `.git/`，保持镜像构建上下文干净且小巧。

### 2.2 `backend/Dockerfile`
面向阿里云广州 `linux/amd64` 2C2G 生产部署：
- 基础镜像：`FROM python:3.12-slim`（支持通过 `ARG BASE_IMAGE=python:3.12-slim` 方便用户在宝塔无代理时一键替换国内镜像仓库前缀）。
- 环境变量：
  ```dockerfile
  ENV PYTHONDONTWRITEBYTECODE=1 \
      PYTHONUNBUFFERED=1 \
      OMP_NUM_THREADS=1 \
      OPENBLAS_NUM_THREADS=1 \
      MKL_NUM_THREADS=1 \
      PIP_DISABLE_PIP_VERSION_CHECK=1
  ```
- **APT 切换国内镜像并安装最小系统依赖**：
  - 兼容 Debian 12/13（`/etc/apt/sources.list.d/debian.sources` 与传统 `/etc/apt/sources.list`），将 `deb.debian.org` / `security.debian.org` 替换为 `mirrors.tuna.tsinghua.edu.cn`（或 `mirrors.aliyun.com`）；
  - 仅安装 OpenCV + RapidOCR 所需最小运行库：`libglib2.0-0`、`libgl1`、`libgomp1`（装完立刻 `rm -rf /var/lib/apt/lists/*`）。
- **国内 PyPI 源安装依赖**：
  - 先 `COPY requirements.txt .`，使用清华源 `pip install --no-cache-dir -i https://pypi.tuna.tsinghua.edu.cn/simple --trusted-host pypi.tuna.tsinghua.edu.cn -r requirements.txt`（并安装 `httpx2` 或保持干净运行）。
- **构建期预热 RapidOCR ONNX 模型**：
  - 执行 `RUN python -c "from rapidocr_onnxruntime import RapidOCR; RapidOCR()"` 将 ONNX 模型预置进镜像层，避免容器首次启动或第一次拍小票时在线下载模型超时。
- `WORKDIR /app`，`COPY app ./app`，创建 `/app/data` 目录。
- `EXPOSE 8000`
- **严格单 Worker 启动（保护 2C2G 内存）**：
  `CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1", "--proxy-headers"]`

### 2.3 `docker-compose.yml`（位于 `D:\python\docker-compose.yml`）
- 定义服务 `campus-ledger-backend`：
  - `build: ./backend`
  - `container_name: campus-ledger-backend`
  - **仅绑定本机回环端口**：`ports: ["127.0.0.1:8000:8000"]`（绝不直接暴露公网 `8000`，强制走宝塔 Nginx HTTPS 反向代理）
  - `volumes: ["./data:/app/data"]`（持久化 SQLite 数据库与 `.jwt_secret`）
  - `environment`：
    - `DB_PATH=/app/data/campus_ledger.db`
    - `ALLOW_PRIVATE_AI_ENDPOINTS=false`（生产强制开启 SSRF 防护，保护同机宝塔面板与阿里云元数据）
    - `JWT_EXPIRE_DAYS=7`
    - `OMP_NUM_THREADS=1`
    - `OPENBLAS_NUM_THREADS=1`
    - `MKL_NUM_THREADS=1`
  - **2C2G 内存硬隔离**：
    - `mem_limit: 800m`
    - `memswap_limit: 1600m`（配合宿主机 2GB Swap 缓冲瞬时 OCR 峰值，绝不挤垮同机已有网站）
  - `restart: unless-stopped`
  - `healthcheck`：使用 Python 标准库（无需镜像内安装 `curl`）：
    `test: ["CMD", "python", "-c", "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8000/health', timeout=3)"]`
    `interval: 30s`, `timeout: 5s`, `retries: 3`, `start_period: 15s`

### 2.4 `.github/workflows/backend-ci.yml`
- 名称：`Backend CI`
- 触发条件：`push`（`main` 分支，路径 `backend/**`、`.github/workflows/backend-ci.yml`、`docker-compose.yml`）、`pull_request`（同路径）以及 `workflow_dispatch`。
- Job `pytest`（`runs-on: ubuntu-latest`）：
  1. `actions/checkout@v4`
  2. `actions/setup-python@v5`（`python-version: "3.12"`，`cache: "pip"`，`cache-dependency-path: "backend/requirements.txt"`）
  3. 安装 OpenCV/RapidOCR 所需 Linux 最小系统库：`sudo apt-get update && sudo apt-get install -y --no-install-recommends libgl1 libglib2.0-0 libgomp1`
  4. 安装 Python 依赖：`pip install -r backend/requirements.txt httpx2`
  5. 运行全量测试：`PYTHONPATH=backend pytest backend/tests/ -vv -W default`
  6. 校验 `docker-compose.yml` 与本工作流 YAML 语法合法。

### 2.5 `docs/deploy-baota.md`
写一份面向零 Docker 运维经验同学也能照着 10 分钟跑通的中文实操文档（专为 **阿里云广州 2C2G + 宝塔面板 + 已有备案域名** 定制）：
1. **第一步：检查并开启 2GB Swap**（宝塔“软件商店 → Linux 工具箱 → Swap/虚拟内存”设为 `2048 MB`）。
2. **第二步：给宝塔 Docker 配国内镜像加速**（阿里云容器镜像服务个人加速地址或替代源，以及 `BASE_IMAGE` 参数用法）。
3. **第三步：拉取代码并一键构建启动**（`docker compose up -d --build`、`docker compose ps`、`curl http://127.0.0.1:8000/health` 验证）。
4. **第四步：宝塔新建独立二级域名站点 + 免费 HTTPS + Nginx 反向代理**：
   - 给已备案主域名新增 DNS A 记录（如 `ledger.yourdomain.com` → 服务器公网 IP）；
   - 宝塔“网站 → 添加站点”（纯静态即可）→ 申请 Let's Encrypt 免费 SSL 并开启强制 HTTPS；
   - 配置反向代理到 `http://127.0.0.1:8000`，并给出完整可直接粘贴的关键 Nginx 配置片段（包含 `client_max_body_size 10m;`、`proxy_read_timeout 90s;`、`proxy_send_timeout 90s;` 与 `X-Forwarded-For`/`X-Forwarded-Proto` 头，确保上传大账单/小票图片与等待 AI 响应不断连）。
5. **第五步：日常代码更新、日志排查与数据备份**（只需定期备份 `data/campus_ledger.db` 与 `data/.jwt_secret`，并提醒如何观察 `docker stats` 确认内存安全）。

## 3. 验收标准
完成后我将执行：
1. 逐文件审查 `Dockerfile`、`docker-compose.yml`、`backend-ci.yml` 与 `docs/deploy-baota.md`；
2. 用 Python 校验 `docker-compose.yml` 与 `.github/workflows/backend-ci.yml` 的 YAML 语法；
3. 运行全量 `pytest backend/tests/ -vv -W default` 确认 50+ 用例 100% 绿灯零警告。
