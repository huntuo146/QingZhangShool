package com.campusledger.app.ui.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.R
import com.campusledger.app.core.AppPreferences
import com.campusledger.app.core.AppStrings
import com.campusledger.app.data.remote.dto.AIReportOut
import com.campusledger.app.data.remote.dto.FileDesensitizePreviewOut
import com.campusledger.app.data.repository.AiRepository
import com.campusledger.app.ui.components.clampSelectableMonth
import com.campusledger.app.ui.components.formatLocalizedYearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.YearMonth

/** 已脱敏、等待用户确认后才上传分析的账单文件 */
data class PendingBillFile(
    val fileName: String,
    val bytes: ByteArray = ByteArray(0),
    val preview: FileDesensitizePreviewOut,
    val tempFile: File? = null
)

/** AI 消费顾问页状态 */
data class AiUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val persona: String = AiPresets.PERSONA_RATIONAL,
    val customPersonaPrompt: String = "",
    val hasApiKey: Boolean = false,
    val desensitized: Boolean = true,
    val currentModelLabel: String = "",
    val generationSummary: String = "",
    val isAnalyzing: Boolean = false,
    val isDesensitizingFile: Boolean = false,
    val isLoadingReports: Boolean = false,
    val isMutatingReport: Boolean = false,
    val reports: List<AIReportOut> = emptyList(),
    val selectedReport: AIReportOut? = null,
    val pendingFilePreview: PendingBillFile? = null,
    val missingKeyBannerMessage: String? = null,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null
) {
    val monthLabel: String
        get() = formatLocalizedYearMonth(selectedMonth, AppStrings.currentLanguageTag())

    val monthParam: String
        get() = "${selectedMonth.year}-${selectedMonth.monthValue.toString().padStart(2, '0')}"
}

/**
 * AI 消费顾问 ViewModel：月度分析、账单文件强脱敏预览 → 确认分析、历史报告。
 *
 * 未配置 API Key 时由 [AiPresets] 拦截并给出离线简报引导（Review Focus #5）。
 */
class AiViewModel(
    private val aiRepository: AiRepository,
    private val prefs: AppPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(AiUiState())
    val uiState: StateFlow<AiUiState> = _uiState.asStateFlow()

    init {
        refreshConfigSnapshot()
        loadReports()
        viewModelScope.launch {
            prefs.preferencesVersion.collect {
                refreshConfigSnapshot()
            }
        }
    }

    /** 从设置页返回 / 页面进入时刷新配置快照 */
    fun refreshConfigSnapshot() {
        _uiState.update { state ->
            val keyConfigured = prefs.aiApiKey.trim().isNotEmpty()
            state.copy(
                hasApiKey = keyConfigured,
                desensitized = prefs.aiDesensitized,
                persona = prefs.aiPersona.takeIf { id -> AiPresets.personas.any { it.id == id } }
                    ?: state.persona,
                customPersonaPrompt = prefs.aiCustomPersonaPrompt,
                currentModelLabel = prefs.aiModelName.ifBlank {
                    AppStrings.get(R.string.vm_ai_model_unconfigured, "未配置模型")
                },
                generationSummary = AiPresets.generationSummary(
                    enableThinking = prefs.aiEnableThinking,
                    reasoningEffort = prefs.aiReasoningEffort,
                    maxTokens = prefs.aiMaxTokens,
                    temperature = prefs.aiTemperature
                ),
                missingKeyBannerMessage = if (keyConfigured) null else state.missingKeyBannerMessage
            )
        }
    }

    // ---------------- 月份 / 人设 ----------------

    fun prevMonth() {
        val target = clampSelectableMonth(_uiState.value.selectedMonth.minusMonths(1))
        if (_uiState.value.selectedMonth == target) return
        _uiState.update { it.copy(selectedMonth = target) }
    }

    fun nextMonth() {
        val target = clampSelectableMonth(_uiState.value.selectedMonth.plusMonths(1))
        if (_uiState.value.selectedMonth == target) return
        _uiState.update { it.copy(selectedMonth = target) }
    }

    fun selectMonth(month: YearMonth) {
        val target = clampSelectableMonth(month)
        if (_uiState.value.selectedMonth == target) return
        _uiState.update { it.copy(selectedMonth = target) }
    }

    fun selectPersona(persona: String) {
        val id = AiPresets.personas.firstOrNull { it.id == persona }?.id ?: AiPresets.PERSONA_RATIONAL
        prefs.aiPersona = id
        _uiState.update { it.copy(persona = id, missingKeyBannerMessage = null) }
    }

    fun updateCustomPersonaPrompt(prompt: String) {
        val clipped = prompt.take(500)
        prefs.aiCustomPersonaPrompt = clipped
        _uiState.update { it.copy(customPersonaPrompt = clipped) }
    }

    // ---------------- 历史报告 ----------------

    fun loadReports() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingReports = true) }
            aiRepository.listReports()
                .onSuccess { reports ->
                    _uiState.update { state ->
                        val selected = state.selectedReport
                            ?.let { current -> reports.firstOrNull { it.id == current.id } }
                            ?: reports.firstOrNull()
                        state.copy(
                            isLoadingReports = false,
                            reports = reports,
                            selectedReport = selected
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isLoadingReports = false,
                            errorMessage = error.message
                                ?: AppStrings.get(R.string.vm_ai_err_load_reports, "加载历史报告失败")
                        )
                    }
                }
        }
    }

    fun selectReport(report: AIReportOut) {
        _uiState.update { it.copy(selectedReport = report) }
    }

    /** 重命名历史报告：标题 1–64 字符，成功后同步列表与当前选中项 */
    fun renameReport(reportId: Int, newTitle: String, onSuccess: () -> Unit = {}) {
        if (_uiState.value.isMutatingReport) return

        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(
                    snackbarMessage = AppStrings.get(
                        R.string.vm_ai_err_title_empty,
                        "报告标题不能为空"
                    )
                )
            }
            return
        }
        if (trimmed.length > 64) {
            _uiState.update {
                it.copy(
                    snackbarMessage = AppStrings.get(
                        R.string.vm_ai_err_title_too_long,
                        "报告标题不能超过 64 个字符"
                    )
                )
            }
            return
        }

        _uiState.update { it.copy(isMutatingReport = true, errorMessage = null) }
        viewModelScope.launch {
            aiRepository.renameReport(reportId, trimmed)
                .onSuccess { updated ->
                    _uiState.update { state ->
                        state.copy(
                            isMutatingReport = false,
                            reports = state.reports.map { report ->
                                if (report.id == updated.id) updated else report
                            },
                            selectedReport = if (state.selectedReport?.id == updated.id) {
                                updated
                            } else {
                                state.selectedReport
                            },
                            snackbarMessage = AppStrings.get(R.string.vm_ai_msg_renamed, "报告已重命名")
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isMutatingReport = false,
                            errorMessage = error.message
                                ?: AppStrings.get(R.string.vm_ai_err_rename, "重命名报告失败")
                        )
                    }
                }
        }
    }

    /** 删除历史报告：删除后自动切换选中项到剩余第一条 */
    fun deleteReport(reportId: Int, onSuccess: () -> Unit = {}) {
        if (_uiState.value.isMutatingReport) return

        _uiState.update { it.copy(isMutatingReport = true, errorMessage = null) }
        viewModelScope.launch {
            aiRepository.deleteReport(reportId)
                .onSuccess {
                    _uiState.update { state ->
                        val remaining = state.reports.filterNot { it.id == reportId }
                        val nextSelected = if (state.selectedReport?.id == reportId) {
                            remaining.firstOrNull()
                        } else {
                            state.selectedReport
                        }
                        state.copy(
                            isMutatingReport = false,
                            reports = remaining,
                            selectedReport = nextSelected,
                            snackbarMessage = AppStrings.get(R.string.vm_ai_msg_deleted, "历史报告已删除")
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isMutatingReport = false,
                            errorMessage = error.message
                                ?: AppStrings.get(R.string.vm_ai_err_delete, "删除报告失败")
                        )
                    }
                }
        }
    }

    // ---------------- 月度分析 ----------------

    fun analyzeMonthly(forceOfflineFallback: Boolean = false) {
        val state = _uiState.value
        if (state.isAnalyzing) return

        when (
            val plan = AiPresets.buildMonthlyAnalyzePlan(
                prefs = prefs,
                yearMonth = state.monthParam,
                persona = state.persona,
                forceOfflineFallback = forceOfflineFallback
            )
        ) {
            is AiAnalyzePlan.MissingApiKey -> {
                _uiState.update {
                    it.copy(
                        missingKeyBannerMessage = plan.message,
                        snackbarMessage = plan.message
                    )
                }
            }

            is AiAnalyzePlan.InvalidConfig -> {
                _uiState.update {
                    it.copy(snackbarMessage = plan.message, missingKeyBannerMessage = null)
                }
            }

            is AiAnalyzePlan.Ready -> {
                _uiState.update {
                    it.copy(
                        isAnalyzing = true,
                        errorMessage = null,
                        missingKeyBannerMessage = null
                    )
                }
                viewModelScope.launch {
                    aiRepository.analyzeMonthly(plan.request)
                        .onSuccess { report ->
                            if (report.reportMarkdown.isBlank()) {
                                val emptyMsg = AppStrings.get(
                                    R.string.vm_ai_err_empty_body,
                                    "上游模型本次未返回有效正文，请点击重试或切换标准对话模型"
                                )
                                _uiState.update { current ->
                                    current.copy(
                                        isAnalyzing = false,
                                        errorMessage = emptyMsg,
                                        snackbarMessage = emptyMsg
                                    )
                                }
                            } else {
                                _uiState.update { current ->
                                    current.copy(
                                        isAnalyzing = false,
                                        errorMessage = null,
                                        reports = listOf(report) +
                                            current.reports.filterNot { it.id == report.id },
                                        selectedReport = report,
                                        snackbarMessage = AppStrings.get(
                                            R.string.vm_ai_msg_generated,
                                            "AI 消费分析已生成"
                                        )
                                    )
                                }
                            }
                        }
                        .onFailure { error ->
                            val message = error.message
                                ?: AppStrings.get(R.string.vm_ai_err_analyze, "AI 分析失败，请稍后重试")
                            _uiState.update {
                                it.copy(
                                    isAnalyzing = false,
                                    errorMessage = message,
                                    snackbarMessage = message
                                )
                            }
                        }
                }
            }
        }
    }

    // ---------------- 账单文件：脱敏预览 → 确认分析 ----------------

    fun previewBillFile(fileName: String?, bytes: ByteArray) {
        if (_uiState.value.isDesensitizingFile) return

        val safeName = fileName.orEmpty()
        _uiState.update { it.copy(isDesensitizingFile = true, errorMessage = null) }

        viewModelScope.launch {
            aiRepository.desensitizeBillFile(safeName, bytes)
                .onSuccess { preview ->
                    cleanupPendingTempFile(_uiState.value.pendingFilePreview)
                    _uiState.update {
                        it.copy(
                            isDesensitizingFile = false,
                            pendingFilePreview = PendingBillFile(
                                fileName = safeName,
                                bytes = bytes,
                                preview = preview
                            )
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isDesensitizingFile = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_ai_err_desensitize, "账单文件脱敏预览失败")
                        )
                    }
                }
        }
    }

    /** 流式上传本地暂存账单文件做强脱敏预览（支持最大 50MB，失败或取消时自动清理本地临时文件）。 */
    fun previewBillTempFile(fileName: String?, tempFile: File) {
        if (_uiState.value.isDesensitizingFile) {
            runCatching { tempFile.delete() }
            return
        }

        val safeName = fileName.orEmpty()
        _uiState.update { it.copy(isDesensitizingFile = true, errorMessage = null) }

        viewModelScope.launch {
            aiRepository.desensitizeBillFile(safeName, tempFile)
                .onSuccess { preview ->
                    cleanupPendingTempFile(_uiState.value.pendingFilePreview)
                    _uiState.update {
                        it.copy(
                            isDesensitizingFile = false,
                            pendingFilePreview = PendingBillFile(
                                fileName = safeName,
                                preview = preview,
                                tempFile = tempFile
                            )
                        )
                    }
                }
                .onFailure { error ->
                    runCatching { tempFile.delete() }
                    _uiState.update {
                        it.copy(
                            isDesensitizingFile = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_ai_err_desensitize, "账单文件脱敏预览失败")
                        )
                    }
                }
        }
    }

    fun confirmAnalyzePendingFile(forceOfflineFallback: Boolean = false) {
        val state = _uiState.value
        val pending = state.pendingFilePreview ?: return
        if (state.isAnalyzing) return

        when (val config = AiPresets.buildFileAnalyzeConfig(prefs, forceOfflineFallback)) {
            is AiFileAnalyzeConfig.MissingApiKey -> {
                cleanupPendingTempFile(pending)
                _uiState.update {
                    it.copy(
                        pendingFilePreview = null,
                        missingKeyBannerMessage = config.message,
                        snackbarMessage = config.message
                    )
                }
            }

            is AiFileAnalyzeConfig.InvalidConfig -> {
                cleanupPendingTempFile(pending)
                _uiState.update {
                    it.copy(pendingFilePreview = null, snackbarMessage = config.message)
                }
            }

            is AiFileAnalyzeConfig.Ready -> {
                _uiState.update {
                    it.copy(
                        isAnalyzing = true,
                        errorMessage = null,
                        missingKeyBannerMessage = null
                    )
                }
                viewModelScope.launch {
                    val customPrompt = if (state.persona == AiPresets.PERSONA_CUSTOM) {
                        state.customPersonaPrompt.trim().takeIf { it.isNotEmpty() }
                    } else {
                        null
                    }
                    val tempFile = pending.tempFile
                    val result = if (tempFile != null && tempFile.exists()) {
                        aiRepository.analyzeBillFile(
                            fileName = pending.fileName,
                            file = tempFile,
                            persona = state.persona,
                            customPersonaPrompt = customPrompt,
                            useOfflineFallback = config.useOfflineFallback,
                            baseUrl = config.baseUrl,
                            apiKey = config.apiKey,
                            modelName = config.modelName,
                            enableThinking = config.enableThinking,
                            reasoningEffort = config.reasoningEffort,
                            maxTokens = config.maxTokens,
                            temperature = config.temperature
                        )
                    } else {
                        aiRepository.analyzeBillFile(
                            fileName = pending.fileName,
                            bytes = pending.bytes,
                            persona = state.persona,
                            customPersonaPrompt = customPrompt,
                            useOfflineFallback = config.useOfflineFallback,
                            baseUrl = config.baseUrl,
                            apiKey = config.apiKey,
                            modelName = config.modelName,
                            enableThinking = config.enableThinking,
                            reasoningEffort = config.reasoningEffort,
                            maxTokens = config.maxTokens,
                            temperature = config.temperature
                        )
                    }
                    result
                        .onSuccess { report ->
                            cleanupPendingTempFile(pending)
                            if (report.reportMarkdown.isBlank()) {
                                val emptyMsg = AppStrings.get(
                                    R.string.vm_ai_err_empty_body,
                                    "上游模型本次未返回有效正文，请点击重试或切换标准对话模型"
                                )
                                _uiState.update { current ->
                                    current.copy(
                                        isAnalyzing = false,
                                        pendingFilePreview = null,
                                        errorMessage = emptyMsg,
                                        snackbarMessage = emptyMsg
                                    )
                                }
                            } else {
                                _uiState.update { current ->
                                    current.copy(
                                        isAnalyzing = false,
                                        pendingFilePreview = null,
                                        errorMessage = null,
                                        reports = listOf(report) +
                                            current.reports.filterNot { it.id == report.id },
                                        selectedReport = report,
                                        snackbarMessage = AppStrings.get(
                                            R.string.vm_ai_msg_file_generated,
                                            "文件分析报告已生成"
                                        )
                                    )
                                }
                            }
                        }
                        .onFailure { error ->
                            _uiState.update {
                                it.copy(
                                    isAnalyzing = false,
                                    snackbarMessage = error.message
                                        ?: AppStrings.get(R.string.vm_ai_err_file_analyze, "文件分析失败")
                                )
                            }
                        }
                }
            }
        }
    }

    fun dismissFilePreview() {
        cleanupPendingTempFile(_uiState.value.pendingFilePreview)
        _uiState.update { it.copy(pendingFilePreview = null) }
    }

    override fun onCleared() {
        cleanupPendingTempFile(_uiState.value.pendingFilePreview)
        super.onCleared()
    }

    private fun cleanupPendingTempFile(pending: PendingBillFile?) {
        val file = pending?.tempFile ?: return
        runCatching { file.delete() }
    }

    fun dismissMissingKeyBanner() {
        _uiState.update { it.copy(missingKeyBannerMessage = null) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    companion object {
        fun Factory(aiRepository: AiRepository, prefs: AppPreferences): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(AiViewModel::class.java)) {
                        return AiViewModel(aiRepository, prefs) as T
                    }
                    throw IllegalArgumentException("未知的 ViewModel 类型: ${modelClass.name}")
                }
            }
    }
}
