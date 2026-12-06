# DeepSeek 编码任务单 — 安卓 Task 4：双模式小票/外卖截图 OCR 上传、人工微调、智能 AA 分账与宿舍清账

本任务在 Task 1–3 之上完成 **轻账校园（CampusLedger）** 最具亮点的 **分账（Splits）** Tab：支持拍纸质小票 / 选美团饿了么外卖截图（EXIF 校正 + ≤1280px JPEG85 压缩 + 临时文件自动清理）→ 后端双模式 OCR 识别 → 人工微调核对（含 `diff_cents != 0` 预警与提交守卫）→ 智能 AA 分账保存 → 两阶段最少转账宿舍清账（单笔“标记已还”/撤销 + 复制微信群结算文案 + 整组一键结清）。

> **【协作与防超时说明】**：
> 1. 继续采用小批次接力策略（每批 2–3 个文件，单轮控制在 60–110 秒内，绝不触发 3 分钟 MCP 超时）。
> 2. 所有 Retrofit 相对路径**不加前导 `/`**；所有 `DELETE` 204 端点返回 `retrofit2.Response<Unit>`；图片压缩后上传完无论成功失败务必在 `finally` 删除缓存压缩文件。
> 3. 拍照用 `ActivityResultContracts.TakePicture()` + `FileProvider`（authority = `"${context.packageName}.fileprovider"`，Task 1 已在 Manifest 配好），选图用 `ActivityResultContracts.PickVisualMedia()`（免敏感相册权限）。

## 1. 需要创建/修改的文件列表（根目录 `D:\python`）

### 第 1 批（图片压缩工具 + 分账表单校验器 + 校验单测）
1. Create: `android/app/src/main/java/com/campusledger/app/core/ImageCompressor.kt`
2. Create: `android/app/src/main/java/com/campusledger/app/ui/splits/SplitFormValidator.kt`
3. Create: `android/app/src/test/java/com/campusledger/app/ui/splits/OcrValidationTest.kt`

### 第 2 批（DTO + ApiService + SplitRepository）
4. Create: `android/app/src/main/java/com/campusledger/app/data/remote/dto/SplitDtos.kt`
5. Modify: `android/app/src/main/java/com/campusledger/app/data/remote/ApiService.kt`
6. Create: `android/app/src/main/java/com/campusledger/app/data/repository/SplitRepository.kt`

### 第 3 批（SplitsViewModel + OcrReviewScreen）
7. Create: `android/app/src/main/java/com/campusledger/app/ui/splits/SplitsViewModel.kt`
8. Create: `android/app/src/main/java/com/campusledger/app/ui/splits/OcrReviewScreen.kt`

### 第 4 批（SplitsScreen + 接入 AppContainer 与 AppNavHost）
9. Create: `android/app/src/main/java/com/campusledger/app/ui/splits/SplitsScreen.kt`
10. Modify: `android/app/src/main/java/com/campusledger/app/CampusLedgerApp.kt`
11. Modify: `android/app/src/main/java/com/campusledger/app/ui/navigation/AppNavHost.kt`

---

## 2. 精确接口与规范

### 2.1 `core/ImageCompressor.kt`
- `object ImageCompressor`：
  - `fun compressForOcr(context: Context, sourceUri: Uri, maxEdge: Int = 1280, quality: Int = 85): File`
  - 步骤：
    1. 使用 `context.contentResolver.openInputStream(sourceUri)` 读取 `ExifInterface` 方向（`ORIENTATION_ROTATE_90/180/270` 等，兼容部分图无 EXIF 不报错）；
    2. 两步解码：`inJustDecodeBounds = true` 先读原图宽高 → 计算 `inSampleSize`（2 的幂，让解码后仍 ≥ `maxEdge` 保证清晰度同时防大图 OOM）→ 解码 `Bitmap`；
    3. 按 EXIF 旋转校正并等比缩放至长边 `<= maxEdge`（原图小于 `maxEdge` 不放大）；
    4. 写入 `File(context.cacheDir, "ocr_upload_${System.currentTimeMillis()}.jpg")`（`Bitmap.CompressFormat.JPEG`, `quality = 85`），回收中间 `Bitmap`；
    5. 提供辅助 `fun createCameraTempFile(context: Context): File` 在 `context.cacheDir` 创建拍照临时文件，调用方通过 `FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)` 交给 `TakePicture`。

### 2.2 `ui/splits/SplitFormValidator.kt` & `OcrValidationTest.kt`（Review Focus #4）
- 纯 Kotlin 数据模型与校验器（零 Android SDK 依赖，便于纯 JVM 单测）：
  - `data class EditableSplitItem(val localId: Long, val name: String, val quantity: Int = 1, val priceYuan: String, val participants: Set<String>)`
  - `sealed class SplitValidationResult { data class Valid(val request: SplitBillCreate, val totalCents: Int, val previewPerPersonCents: Map<String, Int>) : SplitValidationResult(); data class Invalid(val message: String, val itemIndex: Int? = null) : SplitValidationResult() }`
  - `object SplitFormValidator`：
    - `fun validate(title: String, payerName: String, groupMembers: List<String>, items: List<EditableSplitItem>, extraFeeCents: Int, billDate: String? = null): SplitValidationResult`
    - 严格校验：
      1. `title.trim()` 非空；
      2. `payerName` 非空且在 `groupMembers` 中；
      3. `items` 非空；
      4. 每行商品：`name.trim()` 非空、`quantity >= 1`、`MoneyFormat.parseYuanToCents(priceYuan)` 非空（`> 0`）、`participants` 非空且全部属于 `groupMembers`（非法时 `Invalid(msg, itemIndex = idx)`）；
      5. `itemsSum + extraFeeCents > 0`（若负优惠绝对值大于等于商品总额导致实付 ≤ 0，返回 `Invalid("实付总金额必须大于 ¥0.00，请检查优惠金额")`）；
      6. 校验通过时同时按与后端一致的最大余数法整数分试算 `previewPerPersonCents`（便于在微调页实时展示“每人预计应付”！）。
- `OcrValidationTest.kt`：覆盖空商品列表、单行价格 0/负数/非法字符串、某行未勾选任何参与人、负优惠导致实付 ≤ 0、合法带配送费+满减（如 `extraFeeCents = -600`）校验通过且每人试算总和严格等于 `totalCents`！

### 2.3 `SplitDtos.kt` & `ApiService.kt`（严格对齐 `backend/app/schemas/splits.py` & `api/splits.py`）
- `OcrItemOut(name, quantity=1, @SerializedName("price_cents") priceCents=0, confidence=0.0)`
- `OcrFeeOut(name, @SerializedName("amount_cents") amountCents=0)`
- `OcrResponse(detected_mode, items, detected_fees, detected_discounts, detected_extra_fee_cents, detected_total_cents: Int?, diff_cents: Int?, raw_lines)`
- `SplitGroupCreate(name, members: List<String>)`
- `SplitGroupOut(id, name, members, is_demo, unsettled_bill_count, unsettled_total_cents, created_at)`
- `SplitItemInput(name, quantity=1, price_cents, participants)`、`SplitItemOut(id, name, quantity, price_cents, participants)`
- `SplitBillCreate(title, bill_date: String? = null, payer_name, extra_fee_cents = 0, items)`
- `SplitBillOut(id, group_id, title, bill_date, payer_name, extra_fee_cents, total_cents, is_settled, is_demo, items, per_person_cents: Map<String, Int>, created_at)`
- `TransferItemOut(from_member, to_member, amount_cents)`
- `SplitSettlementCreate(from_member, to_member, amount_cents)`、`SplitSettlementOut(id, group_id, from_member, to_member, amount_cents, is_archived, settled_at)`
- `GroupSettlementOut(group_id, group_name, unsettled_bill_count, unsettled_total_cents, net_balances, transfers, naive_transfer_count, optimized_transfer_count, recorded_settlements, share_text)`
- `SettleAllResponse(bills_settled, settlements_archived)`
- `ApiService.kt` 新增 11 个端点（全部相对路径无前导 `/`）：
  - `@Multipart @POST("api/v1/splits/ocr") suspend fun ocrSplitImage(@Part file: MultipartBody.Part, @Query("mode") mode: String = "auto"): OcrResponse`
  - `@GET("api/v1/splits/groups") suspend fun listSplitGroups(): List<SplitGroupOut>`
  - `@POST("api/v1/splits/groups") suspend fun createSplitGroup(@Body body: SplitGroupCreate): SplitGroupOut`
  - `@DELETE("api/v1/splits/groups/{id}") suspend fun deleteSplitGroup(@Path("id") groupId: Int): Response<Unit>`
  - `@GET("api/v1/splits/groups/{id}/bills") suspend fun listSplitBills(@Path("id") groupId: Int): List<SplitBillOut>`
  - `@POST("api/v1/splits/groups/{id}/bills") suspend fun createSplitBill(@Path("id") groupId: Int, @Body body: SplitBillCreate): SplitBillOut`
  - `@DELETE("api/v1/splits/bills/{id}") suspend fun deleteSplitBill(@Path("id") billId: Int): Response<Unit>`
  - `@GET("api/v1/splits/groups/{id}/settlement") suspend fun getGroupSettlement(@Path("id") groupId: Int): GroupSettlementOut`
  - `@POST("api/v1/splits/groups/{id}/settlements") suspend fun createSplitSettlement(@Path("id") groupId: Int, @Body body: SplitSettlementCreate): SplitSettlementOut`
  - `@DELETE("api/v1/splits/settlements/{id}") suspend fun deleteSplitSettlement(@Path("id") settlementId: Int): Response<Unit>`
  - `@POST("api/v1/splits/groups/{id}/settle-all") suspend fun settleAllGroup(@Path("id") groupId: Int): SettleAllResponse`

### 2.4 `SplitRepository.kt` & `SplitsViewModel.kt`
- `SplitRepository(api: ApiService)`：封装上述 11 个方法；`ocrImageFile(file: File, mode: String)` 在 `finally { runCatching { file.delete() } }` **强制清理临时压缩图**；所有 `DELETE` 检查 `response.isSuccessful`。
- `SplitsViewModel(splitRepository: SplitRepository, billRepository: BillRepository)`：
  - 监听 `billRepository.dataVersion.drop(1)`（以便在首页一键加载演示数据后，分账页自动刷出“402宿舍”示例分账组！）；
  - 维护选中分账组 `selectedGroupId`、组列表 `groups`、组内分账单 `bills`、清账方案 `settlement`、OCR 识别态 `isRunningOcr`、以及微调表单状态 `reviewDraft: OcrReviewDraft?`（支持从拍小票/选外卖截图 OCR 结果打开，也支持“手动记分账”打开空白微调页！）；
  - 若用户在微调页切换识别模式（`auto`/`receipt`/`takeout`）且缓存了最近选择的图片 `Uri`，可一键重新触发 OCR！

### 2.5 `OcrReviewScreen.kt` & `SplitsScreen.kt`
- `OcrReviewScreen.kt`（当 `reviewDraft != null` 时以完整编辑视图覆盖展示，顶部带返回关闭按钮）：
  - 模式切换 Chip（`自动` / `纸质小票` / `外卖截图`，如果来自图片可重新识别）；
  - `diff_cents != null && diff_cents != 0` 时展示醒目橙/红色核对提醒条（明确显示“OCR 明细汇总与实付总额差 ¥xx.xx，请检查商品/配送费/满减后保存”）；
  - 账单标题、垫付人 `FlowRow` 选择芯片；
  - 商品明细可增删改卡片列表：每行含商品名输入框、金额输入框、参与室友多选 `FilterChip` + “全选”按钮 + 删除行按钮；下方提供“+ 添加商品”；
  - 附加费与优惠区：可编辑“配送/打包等附加费（元）”与“满减/红包优惠（元）”（正数输入，自动合成 `extraFeeCents = feeCents - discountCents`！用户绝不用手动敲负号，体验极佳！）；
  - 实时试算卡片（调用 `SplitFormValidator.validate`，合法时实时显示总金额与每人应付明细，不合法时高亮错误定位并阻止提交）；
  - 底部“保存分账单”按钮。
- `SplitsScreen.kt`：
  - 顶部横滑分账组选择条（`FilterChip` + **“+ 新建分账组”** 弹窗，支持输入组名与逗号/换行分隔的 2–20 位室友名；长按或设置按钮可删除当前组并带二次确认）；
  - 三大快捷入口按钮：**“拍小票”**（`TakePicture` + `FileProvider`）、**“选外卖截图”**（`PickVisualMedia(ImageOnly)`）、**“手动分账”**；
  - **最少转账清账卡片**：
    - 展示未结清笔数与总额、以及 **“算法优化：原需 N 笔 → 现仅需 M 笔转账”** 亮眼标签；
    - 每条建议转账行展示 `A → B  ¥xx.xx` + **“标记已还”** 按钮（调 `createSplitSettlement`）；
    - 若存在已记录未归档还款 `recordedSettlements`，展示列表及每条旁的 **“撤销”** 按钮（调 `deleteSplitSettlement`）；
    - 底部双操作：**“复制微信群结算文案”**（使用 `LocalClipboardManager.current.setText(AnnotatedString(settlement.shareText))` + Snackbar 提示）与 **“整组一键结清”**（二次确认弹窗后调 `settleAll`）；
  - 组内分账单列表（每张卡片展示标题、日期、垫付人、总金额、已结清/未结清状态、每人应付摘要与删除按钮）。

## 3. 验收标准
1. 逐文件审查 EXIF/压缩临时文件清理、`SplitFormValidator` 校验与最大余数试算、全部 11 个 API 契约与 `Response<Unit>`；
2. 推送 GitHub Actions 验证 `OcrValidationTest` + 已有全部单测 PASS 且产出新版 `campus-ledger-debug.apk`！
