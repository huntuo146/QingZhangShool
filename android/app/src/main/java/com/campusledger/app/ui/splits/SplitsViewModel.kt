package com.campusledger.app.ui.splits

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.R
import com.campusledger.app.core.AppStrings
import com.campusledger.app.core.ImageCompressor
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.core.AppPreferences
import com.campusledger.app.core.SecurePrefs
import com.campusledger.app.data.remote.dto.GroupSettlementOut
import com.campusledger.app.data.remote.dto.OcrResponse
import com.campusledger.app.data.remote.dto.SplitBillOut
import com.campusledger.app.data.remote.dto.SplitGroupCreate
import com.campusledger.app.data.remote.dto.SplitGroupOut
import com.campusledger.app.data.remote.dto.SplitSettlementCreate
import com.campusledger.app.data.remote.dto.TransferItemOut
import com.campusledger.app.data.repository.BillRepository
import com.campusledger.app.data.repository.SplitRepository
import com.campusledger.app.ui.ai.AiPresets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

const val OCR_MODE_AUTO = "auto"
const val OCR_MODE_RECEIPT = "receipt"
const val OCR_MODE_TAKEOUT = "takeout"

/** 分账同步个人账本时的默认个人分类 */
const val DEFAULT_SPLIT_PERSONAL_CATEGORY = "外卖聚餐"

/** 分账同步个人账本时提供的常见校园支出分类快捷芯片 */
val SPLIT_PERSONAL_CATEGORY_PRESETS: List<String> = listOf(
    "外卖聚餐",
    "食堂正餐",
    "奶茶零食",
    "学习资料",
    "日用百货",
    "交通出行",
    "休闲娱乐",
    "其他支出"
)

/**
 * OCR 微调草稿：驱动 `OcrReviewScreen` 的全部可编辑状态。
 *
 * `sourceImageUri` 保留最近一次拍照 / 选图的 Uri，用于在微调页切换识别模式后一键重识别；
 * 手写分账（[SplitsViewModel.openManualReview]）时为 null。
 */
data class OcrReviewDraft(
    val mode: String = OCR_MODE_AUTO,
    val detectedMode: String? = null,
    val sourceImageUri: Uri? = null,
    val title: String = "",
    val payerName: String = "",
    val items: List<EditableSplitItem> = emptyList(),
    /** 配送 / 打包等正数附加费（元） */
    val feeYuan: String = "",
    /** 满减 / 红包等正数优惠（元），提交时自动取负 */
    val discountYuan: String = "",
    val detectedTotalCents: Int? = null,
    val diffCents: Int? = null,
    val rawLines: List<String> = emptyList(),
    /** 实际使用的识别引擎：ai_vision / local_ocr */
    val engineUsed: String? = null,
    /** AI 识图失败自动回退本地 OCR 时的脱敏原因 */
    val fallbackReason: String? = null,
    /** 是否同时把本人应付金额同步计入个人账单 */
    val syncToPersonalBill: Boolean = false,
    /** 同步个人账本时“我是哪位成员” */
    val selfMemberName: String = "",
    /** 同步个人账本时使用的个人支出分类 */
    val personalCategory: String = DEFAULT_SPLIT_PERSONAL_CATEGORY
) {
    /** 附加费与优惠输入格式错误提示；非空时必须阻断提交 */
    val extraFeeError: String?
        get() = when {
            feeYuan.isNotBlank() && parseNonNegativeCents(feeYuan) == null ->
                AppStrings.get(
                    R.string.vm_split_val_fee_fmt,
                    "附加费金额格式有误，请输入非负金额（最多两位小数）"
                )

            discountYuan.isNotBlank() && parseNonNegativeCents(discountYuan) == null ->
                AppStrings.get(
                    R.string.vm_split_val_discount_fmt,
                    "优惠金额格式有误，请输入非负金额（最多两位小数）"
                )

            else -> null
        }

    /** 附加费 - 优惠（分为单位，可为负），供 [SplitFormValidator] 试算 */
    val computedExtraFeeCents: Int
        get() {
            val fee = parseNonNegativeCents(feeYuan) ?: 0
            val discount = parseNonNegativeCents(discountYuan) ?: 0
            return fee - discount
        }

    private fun parseNonNegativeCents(raw: String): Int? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0
        val stripped = trimmed.trimStart('¥', '￥', '$', '€', '£', '₩').replace(",", "").replace("，", "").trim()
        if (stripped == "0" || stripped == "0.0" || stripped == "0.00") return 0
        return MoneyFormat.parseAmountToIntCents(trimmed, AppStrings.currentCurrency())
    }
}

/** 分账页状态 */
data class SplitsUiState(
    val groups: List<SplitGroupOut> = emptyList(),
    val selectedGroupId: Int? = null,
    val bills: List<SplitBillOut> = emptyList(),
    val settlement: GroupSettlementOut? = null,
    val isLoadingGroups: Boolean = false,
    val isLoadingDetail: Boolean = false,
    val isRunningOcr: Boolean = false,
    val isSubmitting: Boolean = false,
    val ocrEngine: String = SecurePrefs.DEFAULT_OCR_ENGINE,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
    val reviewDraft: OcrReviewDraft? = null
) {
    val selectedGroup: SplitGroupOut?
        get() = groups.firstOrNull { it.id == selectedGroupId }
}

/**
 * 分账页 ViewModel：分账组 / 分账单 / OCR 微调 / 清账。
 *
 * 监听 [BillRepository.dataVersion]，首页一键载入演示数据后自动刷出示例分账组。
 */
class SplitsViewModel(
    private val splitRepository: SplitRepository,
    private val billRepository: BillRepository,
    private val prefs: AppPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(SplitsUiState(ocrEngine = prefs.ocrEngine))
    val uiState: StateFlow<SplitsUiState> = _uiState.asStateFlow()

    /** 拍照产生的原始临时文件（非压缩图），关闭微调页时删除 */
    private var pendingCameraFile: File? = null

    private var localIdCounter: Long = 0L

    init {
        viewModelScope.launch {
            prefs.preferencesVersion.collect {
                _uiState.update { it.copy(ocrEngine = prefs.ocrEngine) }
            }
        }
        viewModelScope.launch {
            billRepository.dataVersion.drop(1).collect {
                refreshAll()
            }
        }
        viewModelScope.launch { refreshAll() }
    }

    // ---------------- 组与详情 ----------------

    fun refreshAll() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingGroups = true, errorMessage = null) }
            splitRepository.listSplitGroups()
                .onSuccess { groups ->
                    val previous = _uiState.value.selectedGroupId
                    val selectedId = previous?.takeIf { id -> groups.any { it.id == id } }
                        ?: groups.firstOrNull()?.id
                    _uiState.update {
                        it.copy(
                            groups = groups,
                            selectedGroupId = selectedId,
                            isLoadingGroups = false,
                            errorMessage = null
                        )
                    }
                    if (selectedId != null) {
                        loadDetail(selectedId)
                    } else {
                        _uiState.update { it.copy(bills = emptyList(), settlement = null) }
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoadingGroups = false,
                            errorMessage = error.message
                                ?: AppStrings.get(R.string.vm_split_err_load_groups, "加载分账组失败")
                        )
                    }
                }
        }
    }

    fun selectGroup(groupId: Int) {
        _uiState.update { it.copy(selectedGroupId = groupId) }
        viewModelScope.launch { loadDetail(groupId) }
    }

    private suspend fun loadDetail(groupId: Int) {
        _uiState.update { it.copy(isLoadingDetail = true) }

        splitRepository.listSplitBills(groupId)
            .onSuccess { bills -> _uiState.update { it.copy(bills = bills) } }
            .onFailure { error ->
                _uiState.update {
                    it.copy(
                        errorMessage = error.message
                            ?: AppStrings.get(R.string.vm_split_err_load_bills, "加载组内分账单失败")
                    )
                }
            }

        splitRepository.getGroupSettlement(groupId)
            .onSuccess { settlement -> _uiState.update { it.copy(settlement = settlement) } }
            .onFailure {
                // 无分账单时后端可能无方案，保持空态即可
                _uiState.update { it.copy(settlement = null) }
            }

        splitRepository.listSplitGroups()
            .onSuccess { groups -> _uiState.update { it.copy(groups = groups) } }

        _uiState.update { it.copy(isLoadingDetail = false) }
    }

    // ---------------- 分账组管理 ----------------

    fun createGroup(name: String, rawMembers: String, onSuccess: () -> Unit) {
        if (_uiState.value.isSubmitting) return

        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            snackbar(AppStrings.get(R.string.vm_split_val_group_name, "请填写分账组名称"))
            return
        }

        val members = rawMembers
            .split(MEMBER_SEPARATOR)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        if (members.size !in 2..20) {
            snackbar(
                AppStrings.get(
                    R.string.vm_split_val_members_count_fmt,
                    "分账组成员需为 2–20 人，当前 %1\$d 人",
                    members.size
                )
            )
            return
        }
        if (members.any { it.length > 32 }) {
            snackbar(AppStrings.get(R.string.vm_split_val_member_len, "成员名称需为 1–32 个字符"))
            return
        }

        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            splitRepository.createSplitGroup(SplitGroupCreate(name = trimmedName, members = members))
                .onSuccess { group ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            selectedGroupId = group.id,
                            snackbarMessage = AppStrings.get(
                                R.string.vm_split_msg_group_created_fmt,
                                "分账组「%1\$s」已创建",
                                group.name
                            )
                        )
                    }
                    onSuccess()
                    refreshAll()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_split_err_group_create, "创建分账组失败")
                        )
                    }
                }
        }
    }

    fun deleteCurrentGroup() {
        val groupId = _uiState.value.selectedGroupId ?: return
        if (_uiState.value.isSubmitting) return

        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            splitRepository.deleteSplitGroup(groupId)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            selectedGroupId = null,
                            bills = emptyList(),
                            settlement = null,
                            snackbarMessage = AppStrings.get(
                                R.string.vm_split_msg_group_deleted,
                                "分账组已删除"
                            )
                        )
                    }
                    refreshAll()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_split_err_group_delete, "删除分账组失败")
                        )
                    }
                }
        }
    }

    // ---------------- 微调草稿：打开 / 关闭 ----------------

    /** 手写分账：打开空白草稿，默认 1 行全员参与的商品行 */
    fun openManualReview() {
        val group = _uiState.value.selectedGroup
        if (group == null) {
            snackbar(AppStrings.get(R.string.vm_split_val_need_group, "请先创建或选择一个分账组"))
            return
        }

        val members = group.members
        pendingCameraFile = null
        _uiState.update {
            it.copy(
                reviewDraft = OcrReviewDraft(
                    mode = OCR_MODE_AUTO,
                    title = AppStrings.get(R.string.vm_split_default_title_dorm, "宿舍分账"),
                    payerName = members.firstOrNull().orEmpty(),
                    selfMemberName = preferredSelfMember(members),
                    items = listOf(
                        EditableSplitItem(
                            localId = nextLocalId(),
                            name = "",
                            quantity = 1,
                            priceYuan = "",
                            participants = members.toSet()
                        )
                    )
                )
            )
        }
    }

    /**
     * 拍照 / 选图后触发 OCR。
     *
     * @param cleanupOriginalFile 拍照产生的原始临时文件，关闭微调页时删除（可为 null）
     */
    fun runOcrFromUri(
        context: Context,
        uri: Uri,
        mode: String,
        cleanupOriginalFile: File? = null
    ) {
        if (_uiState.value.isRunningOcr) return
        if (_uiState.value.selectedGroupId == null) {
            snackbar(AppStrings.get(R.string.vm_split_val_need_group, "请先创建或选择一个分账组"))
            return
        }
        if (cleanupOriginalFile != null) {
            deletePendingCameraFile()
            pendingCameraFile = cleanupOriginalFile
        }

        _uiState.update { it.copy(isRunningOcr = true, snackbarMessage = null) }

        viewModelScope.launch {
            val ocrConfig = AiPresets.resolveVisionOcrConfig(prefs)
            val result: Result<OcrResponse> = withContext(Dispatchers.IO) {
                try {
                    // 压缩后的临时图由 SplitRepository 在 finally 中删除
                    val compressed = ImageCompressor.compressForOcr(context, uri)
                    splitRepository.ocrImageFile(
                        file = compressed,
                        mode = mode,
                        engine = ocrConfig.engine,
                        fallbackToLocal = ocrConfig.fallbackToLocal,
                        aiBaseUrl = ocrConfig.baseUrl,
                        aiApiKey = ocrConfig.apiKey,
                        aiModelName = ocrConfig.modelName
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(
                        IllegalStateException(
                            e.message ?: AppStrings.get(R.string.vm_split_err_img_process, "图片处理失败"),
                            e
                        )
                    )
                }
            }

            result
                .onSuccess { ocr ->
                    _uiState.update {
                        it.copy(
                            isRunningOcr = false,
                            reviewDraft = buildDraft(ocr = ocr, mode = mode, sourceUri = uri),
                            snackbarMessage = when {
                                !ocr.fallbackReason.isNullOrBlank() ->
                                    AppStrings.get(
                                        R.string.vm_ocr_msg_fallback_split_fmt,
                                        "%1\$s，请核对后保存",
                                        ocr.fallbackReason
                                    )
                                ocr.engineUsed == "ai_vision" ->
                                    AppStrings.get(
                                        R.string.vm_ocr_msg_ai_ok,
                                        "已通过 AI 视觉识别完成，请核对后保存"
                                    )
                                else ->
                                    AppStrings.get(
                                        R.string.vm_ocr_msg_local_ok,
                                        "已通过本地 OCR 识别完成，请核对后保存"
                                    )
                            }
                        )
                    }
                }
                .onFailure { error ->
                    if (_uiState.value.reviewDraft == null) {
                        deletePendingCameraFile()
                    }
                    _uiState.update {
                        it.copy(
                            isRunningOcr = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_ocr_err_split, "OCR 识别失败，请重试或手动记账")
                        )
                    }
                }
        }
    }

    fun closeReview() {
        deletePendingCameraFile()
        _uiState.update { it.copy(reviewDraft = null) }
    }

    override fun onCleared() {
        deletePendingCameraFile()
        super.onCleared()
    }

    private fun deletePendingCameraFile() {
        pendingCameraFile?.let { file ->
            runCatching { if (file.exists()) file.delete() }
        }
        pendingCameraFile = null
    }

    // ---------------- 微调草稿：编辑 ----------------

    fun updateReviewTitle(value: String) = updateDraft { it.copy(title = value) }

    fun updateReviewPayer(value: String) = updateDraft { it.copy(payerName = value) }

    fun updateReviewFeeYuan(value: String) = updateDraft { it.copy(feeYuan = value) }

    fun updateReviewDiscountYuan(value: String) = updateDraft { it.copy(discountYuan = value) }

    fun updateReviewSyncToPersonalBill(enabled: Boolean) = updateDraft { draft ->
        val members = currentMembers()
        val effectiveSelf = draft.selfMemberName.takeIf { it in members }
            ?: preferredSelfMember(members)
        draft.copy(
            syncToPersonalBill = enabled,
            selfMemberName = if (enabled) effectiveSelf else draft.selfMemberName
        )
    }

    fun updateReviewSelfMember(member: String) = updateDraft { draft ->
        draft.copy(selfMemberName = member.trim())
    }

    fun updateReviewPersonalCategory(category: String) = updateDraft { draft ->
        draft.copy(personalCategory = category.trim())
    }

    fun addReviewItem() = updateDraft { draft ->
        draft.copy(
            items = draft.items + EditableSplitItem(
                localId = nextLocalId(),
                name = "",
                quantity = 1,
                priceYuan = "",
                participants = currentMembers().toSet()
            )
        )
    }

    fun removeReviewItem(localId: Long) = updateDraft { draft ->
        draft.copy(items = draft.items.filterNot { it.localId == localId })
    }

    fun updateReviewItemName(localId: Long, value: String) = updateDraft { draft ->
        draft.copy(
            items = draft.items.map { item ->
                if (item.localId == localId) item.copy(name = value) else item
            }
        )
    }

    fun updateReviewItemPrice(localId: Long, value: String) = updateDraft { draft ->
        draft.copy(
            items = draft.items.map { item ->
                if (item.localId == localId) item.copy(priceYuan = value) else item
            }
        )
    }

    fun toggleReviewItemParticipant(localId: Long, member: String) = updateDraft { draft ->
        draft.copy(
            items = draft.items.map { item ->
                if (item.localId != localId) {
                    item
                } else {
                    val participants = if (member in item.participants) {
                        item.participants - member
                    } else {
                        item.participants + member
                    }
                    item.copy(participants = participants)
                }
            }
        )
    }

    fun selectAllParticipantsForItem(localId: Long) = updateDraft { draft ->
        val members = currentMembers().toSet()
        draft.copy(
            items = draft.items.map { item ->
                if (item.localId == localId) item.copy(participants = members) else item
            }
        )
    }

    // ---------------- 提交 / 删除 / 清账 ----------------

    fun submitReviewBill() {
        val state = _uiState.value
        val draft = state.reviewDraft ?: return
        if (state.isSubmitting) return

        val groupId = state.selectedGroupId
        if (groupId == null) {
            snackbar(AppStrings.get(R.string.vm_split_val_select_group, "请先选择分账组"))
            return
        }

        val extraFeeError = draft.extraFeeError
        if (extraFeeError != null) {
            snackbar(extraFeeError)
            return
        }

        val members = state.selectedGroup?.members.orEmpty()
        val validation = SplitFormValidator.validate(
            title = draft.title,
            payerName = draft.payerName,
            groupMembers = members,
            items = draft.items,
            extraFeeCents = draft.computedExtraFeeCents,
            billDate = LocalDate.now().toString(),
            syncToPersonalBill = draft.syncToPersonalBill,
            selfMemberName = draft.selfMemberName,
            personalCategory = draft.personalCategory
        )

        when (validation) {
            is SplitValidationResult.Invalid -> snackbar(validation.message)

            is SplitValidationResult.Valid -> {
                _uiState.update { it.copy(isSubmitting = true) }
                viewModelScope.launch {
                    splitRepository.createSplitBill(
                        groupId = groupId,
                        body = validation.request,
                        syncToPersonalBill = validation.request.syncToPersonalBill,
                        selfMemberName = validation.request.selfMemberName,
                        personalCategory = validation.request.personalCategory
                    )
                        .onSuccess { savedBill ->
                            val syncRequested = validation.request.syncToPersonalBill
                            val selfMember = validation.request.selfMemberName?.trim().orEmpty()
                            if (syncRequested && selfMember.isNotEmpty()) {
                                prefs.lastSplitSelfMember = selfMember
                            }
                            val synced = savedBill.syncedTransactionId != null
                            if (synced) {
                                billRepository.notifyDataChanged()
                            }
                            val successMessage = when {
                                synced -> AppStrings.get(
                                    R.string.vm_split_msg_saved_synced,
                                    "分账单已保存，已同步计入个人账单"
                                )
                                syncRequested -> AppStrings.get(
                                    R.string.vm_split_msg_saved_unsynced,
                                    "分账单已保存（个人账单本次未同步）"
                                )
                                else -> AppStrings.get(R.string.vm_split_msg_saved, "分账单已保存")
                            }
                            _uiState.update {
                                it.copy(isSubmitting = false, snackbarMessage = successMessage)
                            }
                            closeReview()
                            loadDetail(groupId)
                        }
                        .onFailure { error ->
                            _uiState.update {
                                it.copy(
                                    isSubmitting = false,
                                    snackbarMessage = error.message
                                        ?: AppStrings.get(R.string.vm_split_err_save_bill, "保存分账单失败")
                                )
                            }
                        }
                }
            }
        }
    }

    fun deleteBill(billId: Int) {
        val groupId = _uiState.value.selectedGroupId ?: return
        viewModelScope.launch {
            splitRepository.deleteSplitBill(billId)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            snackbarMessage = AppStrings.get(R.string.vm_split_msg_bill_deleted, "分账单已删除")
                        )
                    }
                    loadDetail(groupId)
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_split_err_del_bill, "删除分账单失败")
                        )
                    }
                }
        }
    }

    fun markTransferPaid(transfer: TransferItemOut) {
        val groupId = _uiState.value.selectedGroupId ?: return
        if (transfer.amountCents <= 0) {
            snackbar(AppStrings.get(R.string.vm_split_val_transfer_amt, "转账金额无效"))
            return
        }

        viewModelScope.launch {
            splitRepository.createSplitSettlement(
                groupId,
                SplitSettlementCreate(
                    fromMember = transfer.fromMember,
                    toMember = transfer.toMember,
                    amountCents = transfer.amountCents
                )
            )
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            snackbarMessage = AppStrings.get(
                                R.string.vm_split_msg_transfer_paid_fmt,
                                "已标记「%1\$s → %2\$s」为已还",
                                transfer.fromMember,
                                transfer.toMember
                            )
                        )
                    }
                    loadDetail(groupId)
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_split_err_transfer_paid, "标记还款失败")
                        )
                    }
                }
        }
    }

    fun undoSettlement(settlementId: Int) {
        val groupId = _uiState.value.selectedGroupId ?: return
        viewModelScope.launch {
            splitRepository.deleteSplitSettlement(settlementId)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            snackbarMessage = AppStrings.get(R.string.vm_split_msg_undo_ok, "已撤销该笔还款")
                        )
                    }
                    loadDetail(groupId)
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_split_err_undo, "撤销还款失败")
                        )
                    }
                }
        }
    }

    fun settleAllCurrentGroup() {
        val groupId = _uiState.value.selectedGroupId ?: return
        if (_uiState.value.isSubmitting) return

        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            splitRepository.settleAllGroup(groupId)
                .onSuccess { result ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            snackbarMessage = AppStrings.get(
                                R.string.vm_split_msg_settle_all_fmt,
                                "已整组结清：结算 %1\$d 笔分账单",
                                result.billsSettled
                            )
                        )
                    }
                    loadDetail(groupId)
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_split_err_settle_all, "整组结清失败")
                        )
                    }
                }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    // ---------------- 内部 ----------------

    private fun buildDraft(ocr: OcrResponse, mode: String, sourceUri: Uri?): OcrReviewDraft {
        val group = _uiState.value.selectedGroup
        val members = group?.members.orEmpty()
        val currency = AppStrings.currentCurrency()

        val items = ocr.items.map { item ->
            EditableSplitItem(
                localId = nextLocalId(),
                name = item.name,
                quantity = item.quantity.coerceAtLeast(1),
                priceYuan = MoneyFormat.formatCents(item.priceCents, currency, withSymbol = false),
                participants = members.toSet()
            )
        }.ifEmpty {
            listOf(
                EditableSplitItem(
                    localId = nextLocalId(),
                    name = "",
                    quantity = 1,
                    priceYuan = "",
                    participants = members.toSet()
                )
            )
        }

        val feeCents = ocr.detectedFees.sumOf { it.amountCents }.takeIf { it > 0 }
            ?: ocr.detectedExtraFeeCents.takeIf { it > 0 }

        val discountCents = ocr.detectedDiscounts.sumOf { it.amountCents }.takeIf { it > 0 }
            ?: ocr.detectedExtraFeeCents.takeIf { it < 0 }?.let { -it }

        val defaultTitle = ocr.merchant?.trim()?.takeIf { it.isNotBlank() }
            ?: when (ocr.detectedMode) {
                OCR_MODE_TAKEOUT -> AppStrings.get(R.string.vm_split_default_title_takeout, "外卖拼单")
                OCR_MODE_RECEIPT -> AppStrings.get(R.string.vm_split_default_title_receipt, "小票分账")
                else -> AppStrings.get(R.string.vm_split_default_title_dorm, "宿舍分账")
            }

        return OcrReviewDraft(
            mode = mode,
            detectedMode = ocr.detectedMode,
            sourceImageUri = sourceUri,
            title = defaultTitle,
            payerName = members.firstOrNull().orEmpty(),
            selfMemberName = preferredSelfMember(members),
            items = items,
            feeYuan = feeCents?.let { MoneyFormat.formatCents(it, currency, withSymbol = false) }.orEmpty(),
            discountYuan = discountCents?.let { MoneyFormat.formatCents(it, currency, withSymbol = false) }.orEmpty(),
            detectedTotalCents = ocr.detectedTotalCents,
            diffCents = ocr.diffCents,
            rawLines = ocr.rawLines,
            engineUsed = ocr.engineUsed,
            fallbackReason = ocr.fallbackReason
        )
    }

    /** 切换 OCR 引擎（ai / local），即时落盘 */
    fun selectOcrEngine(engine: String) {
        val normalized = engine.trim().lowercase()
        if (normalized != AiPresets.OCR_ENGINE_AI && normalized != AiPresets.OCR_ENGINE_LOCAL) {
            return
        }
        prefs.ocrEngine = normalized
        _uiState.update {
            it.copy(
                ocrEngine = prefs.ocrEngine,
                snackbarMessage = if (normalized == AiPresets.OCR_ENGINE_AI) {
                    AppStrings.get(R.string.vm_ocr_msg_engine_ai, "已切换为 AI 视觉识图")
                } else {
                    AppStrings.get(R.string.vm_ocr_msg_engine_local, "已切换为仅本地 OCR")
                }
            )
        }
    }

    private fun currentMembers(): List<String> = _uiState.value.selectedGroup?.members.orEmpty()

    /** 优先沿用上次选择的本人成员，不在当前分账组成员中时回退为第一位成员 */
    private fun preferredSelfMember(members: List<String>): String {
        val saved = prefs.lastSplitSelfMember.trim()
        return if (saved.isNotEmpty() && saved in members) saved else members.firstOrNull().orEmpty()
    }

    private fun nextLocalId(): Long {
        localIdCounter += 1
        return localIdCounter
    }

    private fun snackbar(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    private inline fun updateDraft(transform: (OcrReviewDraft) -> OcrReviewDraft) {
        _uiState.update { state ->
            val draft = state.reviewDraft ?: return@update state
            state.copy(reviewDraft = transform(draft))
        }
    }

    companion object {
        private val MEMBER_SEPARATOR = Regex("[,，、;；\\n\\r\\t]+")

        fun Factory(
            splitRepository: SplitRepository,
            billRepository: BillRepository,
            prefs: AppPreferences
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(SplitsViewModel::class.java)) {
                        return SplitsViewModel(splitRepository, billRepository, prefs) as T
                    }
                    throw IllegalArgumentException("未知的 ViewModel 类型: ${modelClass.name}")
                }
            }
    }
}
