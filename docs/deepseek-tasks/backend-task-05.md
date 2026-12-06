# DeepSeek 编码任务单 — 后端 Task 5：低内存双模式 OCR 引擎（纸质热敏小票 + 美团/饿了么外卖截图）

你现在继续负责 **轻账校园（CampusLedger）** 的 Python 后端 **Task 5**。Task 1–4 已 32/32 零警告通过验收。请严格遵循面向 **阿里云 2C2G 宝塔服务器** 的低内存子进程架构，不要破坏既有接口与测试。

> **【网络与国内镜像源硬性要求】**：
> 本任务需要安装 `opencv-python-headless` 和 `rapidocr-onnxruntime`（及其依赖 `onnxruntime`）。**严禁走海外官方 PyPI 源**，拉取任何依赖或镜像**必须优先使用国内镜像源**：
> - 首选清华源：`uv pip install -i https://pypi.tuna.tsinghua.edu.cn/simple opencv-python-headless rapidocr-onnxruntime`
> - 备选阿里源：`uv pip install -i https://mirrors.aliyun.com/pypi/simple/ opencv-python-headless rapidocr-onnxruntime`

## 1. 需要创建 / 修改的文件（根目录 `D:\python`）
1. Create: `backend/app/schemas/splits.py`（先实现 OCR 相关模型，Task 6 再往此文件补充分账组/分账单/清账模型）
2. Create: `backend/app/services/ocr_parser.py`（纯 Python 双模式版面解析算法，不依赖 OpenCV/RapidOCR，便于 100% 确定性单测）
3. Create: `backend/app/services/ocr_worker.py`（独立短生命周期子进程 CLI：`python -m app.services.ocr_worker <image_path> <mode>`）
4. Create: `backend/app/services/ocr_service.py`（`asyncio.Semaphore(1)` 并发串行控制 + 图像校验与 ≤1280px 压缩 + 子进程调度与超时强杀 + 临时文件零泄漏清理）
5. Create: `backend/app/api/splits.py`（先实现 `POST /api/v1/splits/ocr`）
6. Modify: `backend/app/main.py`（挂载 `splits.router`）
7. Create: `backend/tests/test_ocr.py`

## 2. 精确接口与算法契约

### 2.1 Pydantic 响应模型（`backend/app/schemas/splits.py`）
- `OcrItemOut`:
  - `name: str`
  - `quantity: int = 1`
  - `price_cents: int`（严格整数分 `> 0`）
  - `confidence: float`（0.0 ~ 1.0，保留 4 位小数）
- `OcrFeeOut`:
  - `name: str`
  - `amount_cents: int`（正数整数分 `> 0`，优惠也在 `detected_discounts` 里以正数金额表示）
- `OcrResponse`:
  - `detected_mode: Literal["receipt", "takeout"]`
  - `items: list[OcrItemOut]`
  - `detected_fees: list[OcrFeeOut]`
  - `detected_discounts: list[OcrFeeOut]`
  - `detected_extra_fee_cents: int`（`= sum(f.amount_cents for f in detected_fees) - sum(d.amount_cents for d in detected_discounts)`，可为负数表示净优惠）
  - `detected_total_cents: int | None`
  - `diff_cents: int | None`（若 `detected_total_cents is not None`，等于 `(sum(i.price_cents for i in items) + detected_extra_fee_cents) - detected_total_cents`；否则为 `None`）
  - `raw_lines: list[str]`

### 2.2 纯 Python 双模式版面解析器（`backend/app/services/ocr_parser.py`）
- 数据类 `@dataclass(slots=True) class OcrTextBox`:
  - `text: str`
  - `box: list[list[float]]`（四点坐标 `[[x1, y1], [x2, y2], [x3, y3], [x4, y4]]`）
  - `score: float`
- 核心入口函数：
  ```python
  def parse_ocr_boxes(
      boxes: list[OcrTextBox],
      img_w: int,
      img_h: int,
      mode: Literal["auto", "receipt", "takeout"] = "auto",
  ) -> OcrResponse:
  ```
- **金额解析规范**：所有文本金额统一用 `Decimal` 精确转 `int` 分（禁止浮点乘 100），支持 `¥`、`￥`、`-¥`、千分位逗号。
- **自动模式判别（`mode == "auto"`）**：
  - 统计外卖特征词命中（`美团`、`饿了么`、`配送费`、`打包费`、`餐盒费`、`包装费`、`神券`、`红包`、`满减`、`店铺优惠`、`实付`、`订单详情`、`骑手`、`再来一单`）；命中 ≥ 2 个特征词，或命中 ≥ 1 个强特征词（`美团`/`饿了么`/`配送费`/`打包费`/`包装费`/`餐盒费`/`神券`/`满减`）时判为 `"takeout"`，否则判为 `"receipt"`。
- **纸质热敏小票模式（`"receipt"`）**：
  - 按文本框中心 Y 坐标聚类逻辑行（容差 `max(12.0, median_height * 0.6)`），同行内按 X 最小值从左到右排序拼接，生成 `raw_lines`。
  - 识别总价行（优先命中 `合计` / `总计` / `实付` / `应付` / `应收`，若无再退回 `小计`），提取行内最后一个有效金额作为 `detected_total_cents`。
  - 过滤噪音行（店名页眉无价格行、地址、电话/TEL、税号、收银员、找零/找赎、支付方式、微信支付/支付宝、单号/流水号、交易时间/打印时间、欢迎光临、谢谢惠顾、会员积分、实收/现金以及已识别的合计总价行）。
  - 对剩余带价格行：匹配行尾价格（`(?:¥|￥)?\s*(\d+(?:,\d{3})*(?:\.\d{1,2})?)\s*$`），从左侧文本提取可选数量标记（如 `x2`、`×2`、`*2` 或独立数量列）与干净商品名，过滤掉商品名空或纯数字/符号的噪音，生成 `OcrItemOut`。
- **美团/饿了么外卖订单截图模式（`"takeout"`）**：
  - 按空间位置与关键词分区处理：
    1. 忽略常见 App UI 噪音行（状态栏时间/电量、`订单详情`、`已完成`、`已送达`、`再来一单`、`申请售后`、`联系商家`、`拨打电话`、`订单号`、`下单时间`、`配送信息`、`收货地址`、`支付方式`、`在线支付`、`美团外卖`、`饿了么`、`商品小计`、`小计`、`共X件`、`已优惠`汇总行防重复扣减）。
    2. **提取正向附加费**（命中 `配送费`、`打包费`、`餐盒费`、`包装费`、`加急费`）→ 写入 `detected_fees`。
    3. **提取负向优惠**（命中 `满减`、`神券`、`红包`、`店铺优惠`、`平台优惠`、`减免`、`津贴`、`立减`、`满\d+减\d+` 等，但跳过 `"已优惠"` / `"共优惠"` 汇总行避免重复计算）→ 提取金额绝对值（正数分）写入 `detected_discounts`。
    4. **提取实付总额**（命中 `实付`、`实际支付`、`实付款`、`合计`、`总计`）→ `detected_total_cents`。
    5. **区块级多行商品归并**：
       - 将位于商品区域且不属于费用/优惠/总价/噪音行的右侧价格框（`x_center >= img_w * 0.55` 且为有效正金额）作为商品价格锚点，按 Y 坐标升序排列；
       - 对每个价格锚点，归并其左侧（`x_center < price_x_min`）且纵向归属该商品块的文本框（位于上一个锚点下方到本锚点下方合理范围内，如 `anchor_y - median_h * 1.5 <= box_y < next_anchor_y - median_h * 0.6` 且与锚点纵向距离不超过 `max(120.0, median_h * 4.5)`）；
       - 从归并文本中识别独立数量标记（如 `x2`、`×2`、`*2`、`2份`）提取 `quantity` 并从商品名中剥离，将多行商品名按阅读顺序拼成完整商品名，计算平均 `confidence`，生成 `OcrItemOut`！
  - 统一计算 `detected_extra_fee_cents` 与 `diff_cents`。

### 2.3 低内存独立子进程 Worker（`backend/app/services/ocr_worker.py`）
- 支持作为独立模块执行：`python -m app.services.ocr_worker <image_path> <mode>`
- **2C2G 低内存保护**：
  - 在导入 `rapidocr_onnxruntime` 之前设置环境变量：`OMP_NUM_THREADS=1`、`OPENBLAS_NUM_THREADS=1`、`MKL_NUM_THREADS=1`。
  - 读取图片**必须使用 `cv2.imdecode(np.fromfile(image_path, dtype=np.uint8), cv2.IMREAD_COLOR)`**（防止 Windows 中文路径下 `cv2.imread` 返回 `None`）。
  - 预处理策略：
    - 当 `mode == "receipt"` 时：做轻量 CLAHE 局部对比度增强；仅当检测到高置信度最大四边形轮廓（面积 ≥ 图像总面积 25%）时做四点透视矫正，否则安全回退原图防止误裁。
    - 当 `mode == "takeout"` 或（`mode == "auto"` 且 `height / max(width, 1) >= 1.65`）时：**跳过纸张透视矫正**，保持原始截图几何，直接送入 OCR。
  - 实例化 `RapidOCR` 时尝试传单线程参数（如 `RapidOCR(intra_op_num_threads=1, inter_op_num_threads=1)`，兼容不同版本若抛 `TypeError` 则优雅降级为 `RapidOCR()`）。
  - 解析 RapidOCR 返回结果（兼容 `rapidocr-onnxruntime` 1.x 返回 `(result, elapse)` 列表项 `[box, text, score]`），将 UTF-8 JSON `{"width": w, "height": h, "boxes": [...]}` 打印到 `stdout` 并退出进程 0（释放全部 ONNX 内存）。

### 2.4 OCR 服务编排层（`backend/app/services/ocr_service.py`）
- 模块级并发锁：`_ocr_semaphore = asyncio.Semaphore(1)`（保证 2C2G 服务器永远串行执行 OCR，防止双图并发 OOM）。
- 可被测试直接 mock 的子进程调用函数：
  ```python
  async def _invoke_ocr_worker(image_path: str, mode: str, timeout_sec: int) -> dict[str, Any]:
  ```
  使用 `asyncio.create_subprocess_exec(sys.executable, "-m", "app.services.ocr_worker", image_path, mode, ...)`，继承当前 `os.environ` 并确保 `backend` 目录位于 `PYTHONPATH` 中（兼容 Windows 与 Docker Linux）；配合 `asyncio.wait_for(..., timeout=timeout_sec)`，超时时立即 `proc.kill()` 并 `await proc.wait()` 后抛出 `TimeoutError`。
- 主服务函数：
  ```python
  async def run_ocr_on_image(
      content: bytes,
      filename: str,
      mode: Literal["auto", "receipt", "takeout"] = "auto",
  ) -> OcrResponse:
  ```
  - 校验大小 `0 < len(content) <= 10 * 1024 * 1024`（超限或空文件抛 `ValueError`）。
  - 使用 OpenCV `cv2.imdecode(np.frombuffer(content, dtype=np.uint8), cv2.IMREAD_COLOR)` 校验合法图片（损坏/非图片直接抛 `ValueError("无效或损坏的图片文件")`）。
  - 若 `max(h, w) > settings.ocr_max_image_edge`（1280），等比缩放到长边 ≤ 1280px，编码 JPEG（质量 85）写入临时文件。
  - 在 `try ... finally` 中（确保无论成功、报错或超时都 100% 删除临时文件！）：获取 `_ocr_semaphore` 调用 `_invoke_ocr_worker`，再将 `boxes` 传入 `parse_ocr_boxes(..., mode=mode)` 返回 `OcrResponse`。

### 2.5 路由（`backend/app/api/splits.py`）
前缀 `/api/v1/splits`，tags=`["splits"]`，依赖 `get_current_user`（未登录返 401）：
- `POST /api/v1/splits/ocr`：
  - `file: UploadFile = File(...)`
  - `mode: Literal["auto", "receipt", "takeout"] = Query(default="auto")`（统一走 Query 参数，方便后续 Android Retrofit `@Multipart` 对接）
  - 读取字节（限制最多读取 `10MB + 1`），调用 `await run_ocr_on_image(...)`；`ValueError` 转为 HTTP 400，`TimeoutError` 转为 HTTP 504，worker 运行错误转为 HTTP 502。

## 3. 验收测试要求（`backend/tests/test_ocr.py`）
复用 `conftest.py`，必须覆盖（含 Review Focus #3）：
1. 未登录访问 `POST /api/v1/splits/ocr` 返 401；非法 `mode=invalid` 返 422。
2. **纸质热敏小票版面解析单测**：构造模拟超市热敏小票 `OcrTextBox`（含店名/地址页眉、3 行商品与行尾价格、`合计 ¥56.50`、欢迎光临页脚），调用 `parse_ocr_boxes(..., mode="auto")`，验证 `detected_mode == "receipt"`、提取出 3 个准确商品、`detected_total_cents == 5650`、`diff_cents == 0`。
3. **美团/饿了么外卖截图版面解析单测**：构造典型外卖截图 `OcrTextBox`（含 `美团外卖` / `订单详情` 噪音、2 行折叠商品名 `"老坛酸菜鱼"` + `"（微辣加金针菇）"` + 下方 `"x2"` + 右侧 `"¥38.00"`、单行商品 `"米饭"` + `"¥4.00"`、`"包装费"` `"¥3.00"`、`"配送费"` `"¥4.50"`、`"美团神券"` `"-¥12.00"`、`"已优惠 ¥12.00"` 汇总行、`"实付"` `"¥37.50"`），调用 `parse_ocr_boxes(..., mode="auto")`，验证 `detected_mode == "takeout"`、多行商品名合并正确、`quantity == 2`、`detected_fees` 含包装费(300) + 配送费(450)、`detected_discounts` 仅含神券(1200)未被“已优惠”重复扣减、`detected_extra_fee_cents == -450`、`detected_total_cents == 3750`、`diff_cents == 0`。
4. **损坏文件与临时文件零泄漏测试（Review Focus #3）**：上传损坏的非图片字节流调用 `POST /api/v1/splits/ocr`，验证返回 HTTP 400；mock `_invoke_ocr_worker` 抛异常时验证传入的临时图片文件在请求结束后已被彻底删除。
5. **并发串行信号量测试（Review Focus #3）**：mock `_invoke_ocr_worker` 加入短暂 `await asyncio.sleep(0.05)` 并记录最大并发数 `max_in_flight`，并发执行 2 次 `run_ocr_on_image`（传内存生成的合法 PNG/JPEG 字节），验证 `max_in_flight == 1`（严格串行执行，不并发撑爆 2C2G 内存）且均返回有效 `OcrResponse`。
6. **子进程 Worker 真实烟雾测试**：用 OpenCV 内存生成一张白底黑字简单图片并真实调用一次 `ocr_worker`（或 `_invoke_ocr_worker`），验证子进程正常退出 0 且输出结构包含 `width`、`height`、`boxes`（确保 Windows 本地 RapidOCR + OpenCV 链路真正可跑通）。

## 4. 验收命令
完成后我将运行：
`pytest backend/tests/test_auth.py backend/tests/test_demo.py backend/tests/test_bills.py backend/tests/test_analytics.py backend/tests/test_ocr.py -v`
要求全部用例 PASS 且零警告。
