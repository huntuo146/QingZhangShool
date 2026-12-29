# 轻账校园 CampusLedger 后端宝塔部署手册

> 适用环境：阿里云广州 **2C2G x86_64** + **宝塔面板** + 同机已有备案网站。
> 目标：约 10 分钟完成 Docker 构建、HTTPS 二级域名反代与上线前检查。
> 所有命令默认在仓库根目录执行，示例路径为 `/www/wwwroot/campus-ledger`，请按实际路径替换。

## 0. 部署前先确认

1. 域名已在阿里云完成 ICP 备案（非中国大陆服务器可忽略），并能解析到本机公网 IP。
2. 宝塔面板已安装，软件商店中的 **Docker** 已安装并启动。
3. 安全组 / 宝塔防火墙只放行 **22、80、443**；不要放行 8000。
4. 本机已安装 `git`（或可直接用宝塔文件管理器上传代码）。

```bash
docker --version
docker compose version
free -h
```

如果 `docker compose` 提示不存在，在宝塔 Docker 管理器中安装 Compose 插件，或升级宝塔 Docker 版本。

---

## 1. 第一步：开启 2GB Swap（保护 2C2G 内存）

OCR 首次加载 ONNX 模型时会有瞬时内存峰值，Swap 是防止挤垮同机已有网站的缓冲。

1. 宝塔面板 → **软件商店** → **Linux 工具箱** → **Swap / 虚拟内存**。
2. 将 Swap 大小设置为 **2048 MB**，点击设置 / 开启。
3. 回到终端确认：

```bash
free -h
```

输出中 `Swap` 一行应接近 `2.0Gi`。

> 请长期保留这 2GB Swap。`docker-compose.yml` 中容器的 `mem_limit` 为 800m、`memswap_limit` 为 1600m，正好利用这块 Swap 吸收 OCR 峰值。

---

## 2. 第二步：给宝塔 Docker 配国内镜像加速

### 2.1 使用阿里云容器镜像服务个人加速地址

1. 登录阿里云控制台 → **容器镜像服务 ACR** → **镜像工具** → **镜像加速器**。
2. 复制形如 `https://xxxxxxxx.mirror.aliyuncs.com` 的专属加速地址。
3. 宝塔面板 → **Docker** → **设置** → **镜像加速**，粘贴地址并保存，重启 Docker。

也可以直接编辑 `/etc/docker/daemon.json`：

```json
{
  "registry-mirrors": [
    "https://<你的加速器ID>.mirror.aliyuncs.com"
  ]
}
```

```bash
sudo systemctl daemon-reload
sudo systemctl restart docker
docker info | grep -A 2 "Registry Mirrors"
```

### 2.2 基础镜像仍然拉不动时：替换 BASE_IMAGE

Dockerfile 已支持构建参数：

```dockerfile
ARG BASE_IMAGE=python:3.12-slim
FROM ${BASE_IMAGE}
```

如果 Docker Hub 拉取 `python:3.12-slim` 很慢，可临时改用国内可达的镜像仓库前缀构建：

```bash
docker compose build \
  --build-arg BASE_IMAGE=docker.m.daocloud.io/library/python:3.12-slim
docker compose up -d
```

也可以直接修改 Dockerfile 第一行的 `ARG BASE_IMAGE=...` 默认值，后续照常 `docker compose up -d --build`。

### 2.3 APT 镜像备用切换

Dockerfile 默认把 Debian APT 源替换为清华源，并保留 `APT_MIRROR` 构建参数。清华源临时不可用时：

```bash
docker compose build --build-arg APT_MIRROR=mirrors.aliyun.com
docker compose up -d
```

PyPI 已在 Dockerfile 内固定使用清华源，无需在宿主机额外配置。

---

## 3. 第三步：拉取代码并一键构建启动

### 3.1 首次部署

```bash
cd /www/wwwroot
git clone <你的仓库地址> campus-ledger
cd campus-ledger
```

如果代码是用宝塔文件管理器上传的，直接进入对应目录即可。

### 3.2 构建并启动

```bash
docker compose up -d --build
```

首次构建需要下载 Python 依赖和 OCR 运行库，通常 3–8 分钟。构建日志出现 `RapidOCR` 预热完成后即接近结束。

### 3.3 验证

```bash
docker compose ps
curl http://127.0.0.1:8000/health
```

`curl` 应返回：

```json
{"status":"ok","version":"1.0.0"}
```

`docker compose ps` 的 `STATUS` 列在约 15–40 秒后应出现 `(healthy)`。

再确认端口只绑定在本机回环：

```bash
ss -lntp | grep 8000
```

应看到 `127.0.0.1:8000`，而不是 `0.0.0.0:8000`。

### 3.4 启动失败时

```bash
docker compose logs -f --tail=200 campus-ledger-backend
```

常见原因：镜像拉取超时、APT/PyPI 源不可达、`data/` 目录权限异常。按日志提示处理即可。

### 3.5 数据目录

首次启动后会自动生成：

```text
data/campus_ledger.db   # SQLite 业务数据库
data/.jwt_secret        # JWT 持久化密钥
```

这两个文件必须保留；重新部署时不要删除 `data/`。

---

## 4. 第四步：二级域名 + 免费 HTTPS + Nginx 反向代理

### 4.1 添加 DNS 解析

域名DNS 控制台 → 域名解析 → 添加记录：

- 记录类型：`A`
- 主机记录：`ledger`（最终域名为 `ledger.yourdomain.com`）
- 记录值：服务器公网 IP
- TTL：600 或默认

等待解析生效后验证：

```bash
ping -c 3 ledger.yourdomain.com
```

### 4.2 宝塔添加站点

1. 宝塔 → **网站** → **添加站点**。
2. 域名填写 `ledger.yourdomain.com`。
3. 根目录随意选择（例如 `/www/wwwroot/ledger-static`），PHP 版本选择“静态”。
4. 不创建数据库，提交。

### 4.3 申请免费 SSL 并强制 HTTPS

1. 进入该站点 → **SSL** → **Let’s Encrypt**。
2. 勾选域名，点击申请；等待签发成功。
3. 打开 **强制 HTTPS**，保存。

> 申请 Let’s Encrypt 前，DNS 必须已指向本机，且 80/443 端口可访问。

### 4.4 添加反向代理

1. 站点设置 → **反向代理** → **添加反向代理**。
2. 代理名称：`campus-ledger-api`。
3. 目标 URL：`http://127.0.0.1:8000`。
4. 发送域名：`$host`。
5. 缓存：关闭。
6. 保存后进入站点 **配置文件**，把反向代理生成的 `location /` 替换为下面完整片段：

```nginx
location / {
    proxy_pass http://127.0.0.1:8000;
    proxy_http_version 1.1;

    proxy_set_header Host $host;
    proxy_set_header X-Real-IP $remote_addr;
    proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    proxy_set_header X-Forwarded-Proto $scheme;

    proxy_connect_timeout 15s;
    proxy_read_timeout 180s;
    proxy_send_timeout 180s;
    send_timeout 180s;

    client_max_body_size 60m;
}
```

关键参数说明：

- `client_max_body_size 60m;`：账单 CSV / XLSX 上传上限为 50MB（预留 10MB multipart 边界余量），后端流式解析完成后即刻销毁临时文件；小票图片上传上限保持 10MB。
- `proxy_read_timeout 180s;`：AI 分析与大账单解析需要较长时间，180 秒为网关层留足余量，避免 504（当前代码侧超时仍低于 180s：后端 AI `120s` / 视觉 OCR `45s`、客户端读 `135s` / 写 `120s`，如需端到端接近 180s 需同步调整）。
- `proxy_send_timeout 180s;`：上传 50MB 大账单文件与发送长请求时不会提前断连。
- `X-Forwarded-For` / `X-Forwarded-Proto`：让 FastAPI 获知真实客户端 IP 与 HTTPS 协议。

> 一个 server 块中只保留一个 `location /`。如果宝塔已生成同名配置，请替换而不是追加，否则 Nginx 会报重复 location。

保存后重载 Nginx，并验证：

```bash
curl -I https://ledger.yourdomain.com/health
curl https://ledger.yourdomain.com/health
```

生产环境建议通过 `ENABLE_DOCS=false` 或在 Nginx 中屏蔽 `/docs`、`/redoc`、`/openapi.json`；仅在本地调试时开启 FastAPI 交互文档。

### 4.5 网络与安全确认

- 安全组 / 防火墙只放行 22、80、443，**不要放行 8000**。
- Docker 端口已绑定 `127.0.0.1:8000`，公网无法直连。
- 同机已有网站继续由宝塔 Nginx 服务，不受影响；本项目只占用 127.0.0.1 的 8000 端口。
- 生产环境 `ALLOW_PRIVATE_AI_ENDPOINTS=false`，AI 接口不会访问本机、内网或云元数据地址。

---

## 5. 第五步：日常更新、日志、内存与备份

### 5.1 更新代码并重建

```bash
cd /www/wwwroot/campus-ledger
git pull
docker compose up -d --build
docker image prune -f
curl http://127.0.0.1:8000/health
```

如果本次需要更换基础镜像，先执行：

```bash
docker compose build --build-arg BASE_IMAGE=<镜像前缀>/library/python:3.12-slim
docker compose up -d
```

### 5.2 查看日志与健康状态

```bash
docker compose logs -f --tail=200 campus-ledger-backend
docker compose ps
docker inspect --format="{{.State.Health.Status}}" campus-ledger-backend
```

健康状态应为 `healthy`。

### 5.3 观察内存占用

```bash
docker stats --no-stream campus-ledger-backend
```

正常情况下容器内存应低于 800MiB；OCR 处理瞬间可能接近上限，由 2GB Swap 吸收。

请保持：

- 单 Uvicorn Worker（Dockerfile 的 `--workers 1`）；
- OCR 子进程串行执行；
- 不执行 `docker compose up --scale` 多副本；
- 不把容器内存限制调大而挤占同机网站。

### 5.4 备份与恢复

需要备份的只有两个文件：

```text
data/campus_ledger.db
data/.jwt_secret
```

建议先停止容器再打包，保证 SQLite 一致性：

```bash
cd /www/wwwroot/campus-ledger
docker compose stop
mkdir -p /www/backup/campus-ledger
tar czf /www/backup/campus-ledger/data-$(date +%F-%H%M).tar.gz \
  data/campus_ledger.db data/.jwt_secret
docker compose start
```

把备份目录同步到对象存储或其他机器；宝塔计划任务可每天自动执行。

恢复时：

```bash
cd /www/wwwroot/campus-ledger
docker compose stop
tar xzf /www/backup/campus-ledger/data-<时间>.tar.gz -C /www/wwwroot/campus-ledger
docker compose start
```

> `.jwt_secret` 丢失会导致所有历史 Token 失效，需要重新登录；数据库丢失会丢失用户与账单。两个文件请一起备份。

### 5.5 常见问题速查

| 现象 | 排查 |
| --- | --- |
| 域名 502 / 504 | `docker compose ps` 是否 healthy；`curl http://127.0.0.1:8000/health`；看容器日志 |
| 上传账单 413 | 检查 Nginx `client_max_body_size 60m;`（及前置 CDN/ESA 请求体限制）是否生效 |
| 构建卡在 apt / pip | 确认 Docker 镜像加速；切换 `BASE_IMAGE` 或 `APT_MIRROR` |
| 容器启动即退出 | 看日志中的数据库路径、依赖或端口错误 |
| OCR 慢或内存高 | 确认只有一个 Worker；`docker stats`；保留 2GB Swap |
| AI 分析等待后失败 | 核对 Nginx `180s` 超时、后端 AI 上游 `120s`（模型探测 `20s`）/ 视觉 OCR `45s` 与客户端读 `135s` 超时；检查自定义 AI 地址与 Key |
| 登录突然全部失效 | 检查 `data/.jwt_secret` 是否被误删或覆盖 |

### 5.6 上线前检查清单

- [ ] `free -h` 显示 2GB Swap。
- [ ] `docker compose ps` 显示 `(healthy)`。
- [ ] `curl http://127.0.0.1:8000/health` 返回 `status=ok`。
- [ ] `ss -lntp | grep 8000` 只显示 `127.0.0.1:8000`。
- [ ] HTTPS 证书已签发并开启强制 HTTPS。
- [ ] `client_max_body_size 60m;`、`proxy_connect_timeout 15s;`、`proxy_read_timeout 180s;`、`proxy_send_timeout 180s;`、`send_timeout 180s;` 已配置。
- [ ] 安全组未放行 8000。
- [ ] `data/campus_ledger.db` 与 `data/.jwt_secret` 已纳入备份。
- [ ] `docker stats --no-stream` 内存占用在 800MiB 限制内。

---

完成以上步骤后，后端 API 即通过 `https://ledger.yourdomain.com` 对外提供服务，移动端服务器地址填写 `https://ledger.yourdomain.com/` 即可（App 会自动访问 `/health` 与 `/api/v1/*`）。
