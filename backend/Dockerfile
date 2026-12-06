# 轻账校园 CampusLedger 后端生产镜像
# 目标：阿里云广州 linux/amd64 2C2G 宝塔服务器；APT 与 PyPI 均使用国内镜像。
ARG BASE_IMAGE=python:3.12-slim
FROM ${BASE_IMAGE}

# 国内 Debian 镜像，可用 --build-arg APT_MIRROR=mirrors.aliyun.com 切换。
ARG APT_MIRROR=mirrors.tuna.tsinghua.edu.cn

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    OMP_NUM_THREADS=1 \
    OPENBLAS_NUM_THREADS=1 \
    MKL_NUM_THREADS=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1

# Debian 12/13 同时兼容 deb822 与传统 sources.list，并安装 OpenCV/RapidOCR 最小运行库。
# Debian 12 使用 libglib2.0-0；Debian 13 的 time64 重命名使用 libglib2.0-0t64，因此提供安全回退。
RUN set -eux; \
    if [ -f /etc/apt/sources.list.d/debian.sources ]; then \
        sed -i "s|deb.debian.org|${APT_MIRROR}|g; s|security.debian.org|${APT_MIRROR}|g" /etc/apt/sources.list.d/debian.sources; \
    fi; \
    if [ -f /etc/apt/sources.list ]; then \
        sed -i "s|deb.debian.org|${APT_MIRROR}|g; s|security.debian.org|${APT_MIRROR}|g" /etc/apt/sources.list; \
    fi; \
    apt-get update; \
    apt-get install -y --no-install-recommends \
        libglib2.0-0 \
        libgl1 \
        libgomp1 \
    || apt-get install -y --no-install-recommends \
        libglib2.0-0t64 \
        libgl1 \
        libgomp1; \
    rm -rf /var/lib/apt/lists/*

WORKDIR /app

# 先装依赖再加代码，最大化利用 Docker 层缓存。
COPY requirements.txt ./
RUN pip install --no-cache-dir \
        -i https://pypi.tuna.tsinghua.edu.cn/simple \
        --trusted-host pypi.tuna.tsinghua.edu.cn \
        -r requirements.txt \
        httpx2

# 构建期预热 RapidOCR ONNX 模型，避免容器首次 OCR 时在线下载超时。
RUN python -c "from rapidocr_onnxruntime import RapidOCR; RapidOCR()"

COPY app ./app
RUN mkdir -p /app/data

EXPOSE 8000

# 2C2G 严格单 Worker，避免多进程同时加载 ONNX 内存。
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1", "--proxy-headers"]
