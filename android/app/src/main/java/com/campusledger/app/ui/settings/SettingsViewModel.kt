package com.campusledger.app.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.BuildConfig
import com.campusledger.app.R
import com.campusledger.app.core.AppLanguageOption
import com.campusledger.app.core.AppPreferences
import com.campusledger.app.core.AppReleaseInfo
import com.campusledger.app.core.AppStrings
import com.campusledger.app.core.AppUpdateManager
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.core.LocaleCatalog
import com.campusledger.app.core.SecurePrefs
import com.campusledger.app.core.UpdateCheckResult
import com.campusledger.app.core.UrlNormalizer
import com.campusledger.app.data.remote.dto.AuthSecurityConfigOut
import com.campusledger.app.data.repository.AiRepository
import com.campusledger.app.data.repository.AuthRepository
import com.campusledger.app.data.repository.BillRepository
import com.campusledger.app.ui.ai.AiPresets
import com.campusledger.app.ui.auth.AuthValidators
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.YearMonth
import java.util.Locale

/** 设置页等待 ESA 人机验证通过后自动续跑的发码动作 */
sealed class PendingSettingsEmailAction {
    data class BindEmail(val email: String) : PendingSettingsEmailAction()
    data object ChangePassword : PendingSettingsEmailAction()
}

/** 设置页切换语言后的货币联动结果（供 Snackbar 与撤销动作使用） */
data class LanguageChangeOutcome(
    val option: AppLanguageOption,
    val syncedCurrencyCode: String?,
    val previousCurrencyCode: String
)

/** 触发提示用户切换到国内 GitHub 镜像的阶段 */
enum class UpdateMirrorPromptTrigger {
    CHECK_UPDATE,
    DOWNLOAD_APK
}

/** 设置页状态 */
data class SettingsUiState(
    // 账号
    val username: String = "",
    val userEmail: String? = null,
    val emailVerified: Boolean = false,
    val isSendingEmailCode: Boolean = false,
    val emailCodeCooldownSeconds: Int = 0,
    val securityConfig: AuthSecurityConfigOut = AuthSecurityConfigOut(),
    val activeCaptchaScene: String? = null,
    val pendingEmailAction: PendingSettingsEmailAction? = null,
    // AI 配置与自动拉取模型
    val presetId: String = AiPresets.ID_DEEPSEEK,
    val aiBaseUrl: String = "",
    val aiModelName: String = "",
    val aiApiKey: String = "",
    val apiKeyVisible: Boolean = false,
    val aiDesensitized: Boolean = true,
    val aiEnableThinking: Boolean = SecurePrefs.DEFAULT_AI_ENABLE_THINKING,
    val aiReasoningEffort: String = SecurePrefs.DEFAULT_AI_REASONING_EFFORT,
    val aiMaxTokens: Int = SecurePrefs.DEFAULT_AI_MAX_TOKENS,
    val aiMaxTokensInput: String = SecurePrefs.DEFAULT_AI_MAX_TOKENS.toString(),
    val aiTemperature: Float = SecurePrefs.DEFAULT_AI_TEMPERATURE,
    val aiTemperatureInput: String = "0.7",
    val isTestingAi: Boolean = false,
    val aiTestMessage: String? = null,
    val aiTestIsError: Boolean = false,
    val isFetchingModels: Boolean = false,
    val availableModels: List<String> = emptyList(),
    val showModelPicker: Boolean = false,
    // OCR 引擎与 AI 视觉识图
    val ocrEngine: String = SecurePrefs.DEFAULT_OCR_ENGINE,
    val ocrFallbackToLocal: Boolean = SecurePrefs.DEFAULT_OCR_FALLBACK_TO_LOCAL,
    val ocrVisionSource: String = SecurePrefs.DEFAULT_OCR_VISION_SOURCE,
    val ocrVisionPresetId: String = SecurePrefs.DEFAULT_OCR_VISION_PRESET,
    val ocrVisionBaseUrl: String = "",
    val ocrVisionModelName: String = "",
    val ocrVisionApiKey: String = "",
    val visionApiKeyVisible: Boolean = false,
    val isTestingVisionAi: Boolean = false,
    val visionTestMessage: String? = null,
    val visionTestIsError: Boolean = false,
    val isFetchingVisionModels: Boolean = false,
    val availableVisionModels: List<String> = emptyList(),
    val showVisionModelPicker: Boolean = false,
    // 实用偏好与预算快捷设置
    val currentMonthBudgetCents: Int? = null,
    val isSavingBudget: Boolean = false,
    val budgetWarningPercent: Int = 80,
    val defaultOcrMode: String = "auto",
    val defaultExpenseCategory: String = "餐饮",
    val themeMode: String = "system",
    val hideAmounts: Boolean = false,
    // 语言与多货币
    val appLanguage: String = LocaleCatalog.DEFAULT_TAG,
    val defaultCurrencyCode: String = CurrencyCatalog.DEFAULT_CODE,
    val currencyManuallyOverridden: Boolean = false,
    // 提醒与通知
    val budgetNotifyEnabled: Boolean = true,
    val dailyReminderEnabled: Boolean = false,
    val dailyReminderHour: Int = SecurePrefs.DEFAULT_DAILY_REMINDER_HOUR,
    val dailyReminderMinute: Int = SecurePrefs.DEFAULT_DAILY_REMINDER_MINUTE,
    // 数据导出与账号安全
    val isExportingCsv: Boolean = false,
    val isAccountWorking: Boolean = false,
    val cacheSizeText: String = "",
    val isClearingCache: Boolean = false,
    // 演示数据
    val isWorkingDemo: Boolean = false,
    // 应用内自动检查更新（GitHub Releases + 国内镜像容灾）
    val isCheckingUpdate: Boolean = false,
    val availableUpdate: AppReleaseInfo? = null,
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadedBytes: Long = 0L,
    val updateTotalBytes: Long = 0L,
    val updateErrorMessage: String? = null,
    val downloadedApkFile: File? = null,
    val useChinaUpdateMirror: Boolean = false,
    val mirrorPromptTrigger: UpdateMirrorPromptTrigger? = null,
    val snackbarMessage: String? = null
) {
    /** 当前是否已配置在线 AI Key */
    val isOnlineAiConfigured: Boolean
        get() = aiApiKey.isNotBlank() && aiBaseUrl.isNotBlank() && aiModelName.isNotBlank()
}

/**
 * 设置页 ViewModel：
 * - AI 消费顾问配置（多厂商预设、加密 Key、自动拉取上游模型列表、连接测试）
 * - 实用偏好（本月总预算快捷修改、预算预警线、OCR 默认模式、默认记账分类、主题模式、金额隐私遮挡、缓存清理）
 * - 演示数据与账号退出（已按运营要求隐去后端服务器地址配置项）
 */
class SettingsViewModel(
    private val prefs: AppPreferences,
    private val authRepository: AuthRepository,
    private val aiRepository: AiRepository,
    private val billRepository: BillRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            username = authRepository.currentUsername().orEmpty(),
            userEmail = authRepository.currentEmail(),
            emailVerified = authRepository.isEmailVerified(),
            presetId = prefs.aiProviderPreset,
            aiBaseUrl = prefs.aiBaseUrl,
            aiModelName = prefs.aiModelName,
            aiApiKey = prefs.aiApiKey,
            aiDesensitized = prefs.aiDesensitized,
            aiEnableThinking = prefs.aiEnableThinking,
            aiReasoningEffort = prefs.aiReasoningEffort,
            aiMaxTokens = prefs.aiMaxTokens,
            aiMaxTokensInput = prefs.aiMaxTokens.toString(),
            aiTemperature = prefs.aiTemperature,
            aiTemperatureInput = String.format(Locale.US, "%.1f", prefs.aiTemperature),
            ocrEngine = prefs.ocrEngine,
            ocrFallbackToLocal = prefs.ocrFallbackToLocal,
            ocrVisionSource = prefs.ocrVisionSource,
            ocrVisionPresetId = prefs.ocrVisionPreset,
            ocrVisionBaseUrl = prefs.ocrVisionBaseUrl,
            ocrVisionModelName = prefs.ocrVisionModelName,
            ocrVisionApiKey = prefs.ocrVisionApiKey,
            budgetWarningPercent = prefs.budgetWarningPercent,
            defaultOcrMode = prefs.defaultOcrMode,
            defaultExpenseCategory = prefs.defaultExpenseCategory,
            themeMode = prefs.themeMode,
            hideAmounts = prefs.hideAmounts,
            appLanguage = LocaleCatalog.normalizeTag(prefs.appLanguage),
            defaultCurrencyCode = CurrencyCatalog.resolve(prefs.defaultCurrencyCode).code,
            currencyManuallyOverridden = prefs.currencyManuallyOverridden,
            budgetNotifyEnabled = prefs.budgetNotifyEnabled,
            dailyReminderEnabled = prefs.dailyReminderEnabled,
            dailyReminderHour = prefs.dailyReminderHour,
            dailyReminderMinute = prefs.dailyReminderMinute
        )
    )

    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private var emailCooldownJob: Job? = null
    private var securityConfigLoaded: Boolean = false

    init {
        viewModelScope.launch {
            prefs.preferencesVersion.collect {
                _uiState.update {
                    it.copy(
                        aiEnableThinking = prefs.aiEnableThinking,
                        aiReasoningEffort = prefs.aiReasoningEffort,
                        aiMaxTokens = prefs.aiMaxTokens,
                        aiTemperature = prefs.aiTemperature,
                        ocrEngine = prefs.ocrEngine,
                        ocrFallbackToLocal = prefs.ocrFallbackToLocal,
                        ocrVisionSource = prefs.ocrVisionSource,
                        budgetWarningPercent = prefs.budgetWarningPercent,
                        defaultOcrMode = prefs.defaultOcrMode,
                        defaultExpenseCategory = prefs.defaultExpenseCategory,
                        themeMode = prefs.themeMode,
                        hideAmounts = prefs.hideAmounts,
                        appLanguage = LocaleCatalog.normalizeTag(prefs.appLanguage),
                        defaultCurrencyCode = CurrencyCatalog.resolve(prefs.defaultCurrencyCode).code,
                        currencyManuallyOverridden = prefs.currencyManuallyOverridden,
                        budgetNotifyEnabled = prefs.budgetNotifyEnabled,
                        dailyReminderEnabled = prefs.dailyReminderEnabled,
                        dailyReminderHour = prefs.dailyReminderHour,
                        dailyReminderMinute = prefs.dailyReminderMinute
                    )
                }
            }
        }
        viewModelScope.launch {
            billRepository.dataVersion.drop(1).collect {
                loadCurrentMonthBudget()
            }
        }
        viewModelScope.launch { loadCurrentMonthBudget() }
        viewModelScope.launch { refreshAccountProfile() }
        viewModelScope.launch { refreshSecurityConfig() }
    }

    // ---------------- AI 预设、输入与自动拉取模型 ----------------

    /** 切换预设：非 custom 立即回填 Base URL / Model，保留 API Key 与脱敏开关 */
    fun selectPreset(presetId: String) {
        AiPresets.applyPreset(prefs, presetId)
        _uiState.update {
            it.copy(
                presetId = prefs.aiProviderPreset,
                aiBaseUrl = prefs.aiBaseUrl,
                aiModelName = prefs.aiModelName,
                aiApiKey = prefs.aiApiKey,
                aiDesensitized = prefs.aiDesensitized,
                availableModels = emptyList(),
                aiTestMessage = null,
                aiTestIsError = false
            )
        }
    }

    fun updateAiBaseUrl(value: String) {
        _uiState.update { it.copy(aiBaseUrl = value, aiTestMessage = null) }
    }

    fun updateAiModelName(value: String) {
        _uiState.update { it.copy(aiModelName = value, aiTestMessage = null) }
    }

    fun updateAiApiKey(value: String) {
        _uiState.update { it.copy(aiApiKey = value, aiTestMessage = null) }
    }

    fun toggleApiKeyVisible() {
        _uiState.update { it.copy(apiKeyVisible = !it.apiKeyVisible) }
    }

    fun toggleDesensitized() {
        val next = !_uiState.value.aiDesensitized
        prefs.aiDesensitized = next
        _uiState.update { it.copy(aiDesensitized = next) }
    }

    fun toggleAiEnableThinking() {
        val next = !_uiState.value.aiEnableThinking
        prefs.aiEnableThinking = next
        _uiState.update { it.copy(aiEnableThinking = next) }
    }

    fun selectAiReasoningEffort(effort: String) {
        prefs.aiReasoningEffort = effort
        _uiState.update { it.copy(aiReasoningEffort = prefs.aiReasoningEffort) }
    }

    fun selectAiMaxTokensPreset(tokens: Int) {
        prefs.aiMaxTokens = tokens
        val saved = prefs.aiMaxTokens
        _uiState.update {
            it.copy(
                aiMaxTokens = saved,
                aiMaxTokensInput = saved.toString()
            )
        }
    }

    fun updateAiMaxTokensInput(raw: String) {
        val digits = raw.filter { it.isDigit() }.take(5)
        val parsed = digits.toIntOrNull()
        if (parsed != null && parsed in SecurePrefs.MIN_AI_MAX_TOKENS..SecurePrefs.MAX_AI_MAX_TOKENS) {
            prefs.aiMaxTokens = parsed
            _uiState.update {
                it.copy(
                    aiMaxTokens = prefs.aiMaxTokens,
                    aiMaxTokensInput = digits
                )
            }
        } else {
            _uiState.update { it.copy(aiMaxTokensInput = digits) }
        }
    }

    fun selectAiTemperaturePreset(temp: Float) {
        prefs.aiTemperature = temp
        val saved = prefs.aiTemperature
        _uiState.update {
            it.copy(
                aiTemperature = saved,
                aiTemperatureInput = String.format(Locale.US, "%.1f", saved)
            )
        }
    }

    fun updateAiTemperatureInput(raw: String) {
        val cleaned = buildString {
            var dotSeen = false
            for (c in raw) {
                when {
                    c.isDigit() -> append(c)
                    c == '.' && !dotSeen -> {
                        dotSeen = true
                        append(c)
                    }
                }
            }
        }.take(4)
        val parsed = cleaned.toFloatOrNull()
        if (parsed != null && parsed in 0.0f..2.0f) {
            prefs.aiTemperature = parsed
            _uiState.update {
                it.copy(
                    aiTemperature = prefs.aiTemperature,
                    aiTemperatureInput = cleaned
                )
            }
        } else {
            _uiState.update { it.copy(aiTemperatureInput = cleaned) }
        }
    }

    fun resetAiGenerationDefaults() {
        prefs.aiEnableThinking = SecurePrefs.DEFAULT_AI_ENABLE_THINKING
        prefs.aiReasoningEffort = SecurePrefs.DEFAULT_AI_REASONING_EFFORT
        prefs.aiMaxTokens = SecurePrefs.DEFAULT_AI_MAX_TOKENS
        prefs.aiTemperature = SecurePrefs.DEFAULT_AI_TEMPERATURE
        _uiState.update {
            it.copy(
                aiEnableThinking = prefs.aiEnableThinking,
                aiReasoningEffort = prefs.aiReasoningEffort,
                aiMaxTokens = prefs.aiMaxTokens,
                aiMaxTokensInput = prefs.aiMaxTokens.toString(),
                aiTemperature = prefs.aiTemperature,
                aiTemperatureInput = String.format(Locale.US, "%.1f", prefs.aiTemperature),
                snackbarMessage = AppStrings.get(
                    R.string.vm_set_msg_ai_defaults,
                    "已恢复推荐 AI 参数（思考·中 · 8192 tokens · 温度 0.7）"
                )
            )
        }
    }

    /** 自动向当前 Base URL 的 /models 接口拉取可用模型 ID 列表 */
    fun fetchAvailableModels() {
        if (_uiState.value.isFetchingModels) return

        val normalized = UrlNormalizer.normalizeBaseUrl(_uiState.value.aiBaseUrl).getOrNull()
        if (normalized == null) {
            _uiState.update {
                it.copy(
                    aiTestMessage = AppStrings.get(
                        R.string.vm_set_err_ai_url,
                        "请先填写合法的 AI Base URL（http/https）"
                    ),
                    aiTestIsError = true
                )
            }
            return
        }

        val cleanBaseUrl = normalized.trimEnd('/')
        val apiKey = _uiState.value.aiApiKey.trim()
        _uiState.update {
            it.copy(
                aiBaseUrl = cleanBaseUrl,
                isFetchingModels = true,
                aiTestMessage = null,
                aiTestIsError = false
            )
        }

        viewModelScope.launch {
            aiRepository.fetchModels(baseUrl = cleanBaseUrl, apiKey = apiKey)
                .onSuccess { result ->
                    if (result.ok && result.models.isNotEmpty()) {
                        _uiState.update {
                            it.copy(
                                isFetchingModels = false,
                                availableModels = result.models,
                                showModelPicker = true,
                                aiTestIsError = false,
                                aiTestMessage = result.message.ifBlank {
                                    AppStrings.get(
                                        R.string.vm_set_msg_models_fetched_fmt,
                                        "已拉取 %1\$d 个模型，点击即可选用",
                                        result.models.size
                                    )
                                }
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isFetchingModels = false,
                                aiTestIsError = true,
                                aiTestMessage = result.message.ifBlank {
                                    AppStrings.get(R.string.vm_set_err_no_models, "未拉取到可用模型，请手动填写")
                                }
                            )
                        }
                    }
                }
                .onFailure { failure ->
                    val raw = failure.message.orEmpty()
                    val friendly = if (raw.contains("404")) {
                        AppStrings.get(
                            R.string.vm_set_err_models_404,
                            "拉取模型失败（404）：请确认服务端已更新最新代码，或手动填写模型 ID"
                        )
                    } else {
                        raw.ifBlank { AppStrings.get(R.string.vm_set_err_models_fail, "拉取模型列表失败") }
                    }
                    _uiState.update {
                        it.copy(
                            isFetchingModels = false,
                            aiTestIsError = true,
                            aiTestMessage = friendly
                        )
                    }
                }
        }
    }

    fun selectFetchedModel(modelId: String) {
        val trimmed = modelId.trim()
        if (trimmed.isEmpty()) return
        prefs.aiModelName = trimmed
        _uiState.update {
            it.copy(
                aiModelName = trimmed,
                showModelPicker = false,
                aiTestIsError = false,
                aiTestMessage = AppStrings.get(
                    R.string.vm_set_msg_model_selected_fmt,
                    "已选用模型：%1\$s（别忘了点「保存配置」）",
                    trimmed
                )
            )
        }
    }

    fun dismissModelPicker() {
        _uiState.update { it.copy(showModelPicker = false) }
    }

    /** 校验并保存 AI 配置（API Key 仅进本地加密存储） */
    fun saveAiConfig() {
        val error = persistAiConfig()
        if (error != null) {
            _uiState.update { it.copy(aiTestMessage = error, aiTestIsError = true) }
            return
        }
        _uiState.update {
            it.copy(
                aiTestMessage = AppStrings.get(R.string.vm_set_msg_ai_saved_local, "AI 配置已加密保存到本机"),
                aiTestIsError = false,
                snackbarMessage = AppStrings.get(R.string.vm_set_msg_ai_saved, "AI 配置已保存")
            )
        }
    }

    /** 先保存合法配置，再测试连接，返回延迟毫秒或错误信息 */
    fun testAiConnection() {
        if (_uiState.value.isTestingAi) return

        val error = persistAiConfig()
        if (error != null) {
            _uiState.update { it.copy(aiTestMessage = error, aiTestIsError = true) }
            return
        }

        val apiKey = prefs.aiApiKey.trim()
        if (apiKey.isEmpty()) {
            _uiState.update {
                it.copy(
                    aiTestMessage = AppStrings.get(R.string.vm_set_err_api_key, "请先填写 API Key"),
                    aiTestIsError = true
                )
            }
            return
        }

        _uiState.update {
            it.copy(isTestingAi = true, aiTestMessage = null, aiTestIsError = false)
        }

        viewModelScope.launch {
            aiRepository.testConnection(
                baseUrl = prefs.aiBaseUrl,
                apiKey = apiKey,
                modelName = prefs.aiModelName
            )
                .onSuccess { result ->
                    _uiState.update {
                        it.copy(
                            isTestingAi = false,
                            aiTestIsError = !result.ok,
                            aiTestMessage = if (result.ok) {
                                AppStrings.get(
                                    R.string.vm_set_msg_conn_ok_fmt,
                                    "连接成功（%1\$d ms）：%2\$s",
                                    result.latencyMs,
                                    result.message
                                )
                            } else {
                                AppStrings.get(
                                    R.string.vm_set_msg_conn_fail_fmt,
                                    "连接失败：%1\$s",
                                    result.message
                                )
                            }
                        )
                    }
                }
                .onFailure { failure ->
                    _uiState.update {
                        it.copy(
                            isTestingAi = false,
                            aiTestIsError = true,
                            aiTestMessage = failure.message
                                ?: AppStrings.get(R.string.vm_set_err_conn_test, "连接测试失败")
                        )
                    }
                }
        }
    }

    // ---------------- OCR 引擎与 AI 视觉识图 ----------------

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

    /** 切换 AI 识图失败时是否自动回退本地 OCR */
    fun toggleOcrFallbackToLocal() {
        val next = !_uiState.value.ocrFallbackToLocal
        prefs.ocrFallbackToLocal = next
        _uiState.update {
            it.copy(
                ocrFallbackToLocal = prefs.ocrFallbackToLocal,
                snackbarMessage = if (next) {
                    AppStrings.get(R.string.vm_set_msg_ocr_fallback_on, "AI 识图失败将自动切换本地 OCR")
                } else {
                    AppStrings.get(R.string.vm_set_msg_ocr_fallback_off, "已关闭自动切换，AI 失败时直接报错")
                }
            )
        }
    }

    /** 切换视觉模型来源：follow_analysis / custom */
    fun selectOcrVisionSource(source: String) {
        val normalized = source.trim()
        if (normalized != AiPresets.VISION_SOURCE_FOLLOW && normalized != AiPresets.VISION_SOURCE_CUSTOM) {
            return
        }
        prefs.ocrVisionSource = normalized
        _uiState.update {
            it.copy(
                ocrVisionSource = prefs.ocrVisionSource,
                availableVisionModels = emptyList(),
                visionTestMessage = null,
                visionTestIsError = false
            )
        }
    }

    /** 切换自定义视觉服务商预设：回填 URL / Model，保留已填 Key */
    fun selectVisionPreset(presetId: String) {
        AiPresets.applyVisionPreset(prefs, presetId)
        _uiState.update {
            it.copy(
                ocrVisionPresetId = prefs.ocrVisionPreset,
                ocrVisionBaseUrl = prefs.ocrVisionBaseUrl,
                ocrVisionModelName = prefs.ocrVisionModelName,
                ocrVisionApiKey = prefs.ocrVisionApiKey,
                availableVisionModels = emptyList(),
                visionTestMessage = null,
                visionTestIsError = false
            )
        }
    }

    fun updateVisionBaseUrl(value: String) {
        _uiState.update { it.copy(ocrVisionBaseUrl = value, visionTestMessage = null) }
    }

    fun updateVisionModelName(value: String) {
        _uiState.update { it.copy(ocrVisionModelName = value, visionTestMessage = null) }
    }

    fun updateVisionApiKey(value: String) {
        _uiState.update { it.copy(ocrVisionApiKey = value, visionTestMessage = null) }
    }

    fun toggleVisionApiKeyVisible() {
        _uiState.update { it.copy(visionApiKeyVisible = !it.visionApiKeyVisible) }
    }

    /** 自动向视觉 Base URL 的 /models 拉取可用模型 */
    fun fetchAvailableVisionModels() {
        if (_uiState.value.isFetchingVisionModels) return

        val state = _uiState.value
        val normalized = UrlNormalizer.normalizeBaseUrl(state.ocrVisionBaseUrl).getOrNull()
        if (normalized == null) {
            _uiState.update {
                it.copy(
                    visionTestMessage = AppStrings.get(
                        R.string.vm_set_err_vision_url,
                        "请先填写合法的视觉模型 Base URL（http/https）"
                    ),
                    visionTestIsError = true
                )
            }
            return
        }

        val cleanBaseUrl = normalized.trimEnd('/')
        val apiKey = state.ocrVisionApiKey.trim()
        _uiState.update {
            it.copy(
                ocrVisionBaseUrl = cleanBaseUrl,
                isFetchingVisionModels = true,
                visionTestMessage = null,
                visionTestIsError = false
            )
        }

        viewModelScope.launch {
            aiRepository.fetchModels(baseUrl = cleanBaseUrl, apiKey = apiKey)
                .onSuccess { result ->
                    if (result.ok && result.models.isNotEmpty()) {
                        _uiState.update {
                            it.copy(
                                isFetchingVisionModels = false,
                                availableVisionModels = result.models,
                                showVisionModelPicker = true,
                                visionTestIsError = false,
                                visionTestMessage = result.message.ifBlank {
                                    AppStrings.get(
                                        R.string.vm_set_msg_models_fetched_fmt,
                                        "已拉取 %1\$d 个模型，点击即可选用",
                                        result.models.size
                                    )
                                }
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isFetchingVisionModels = false,
                                visionTestIsError = true,
                                visionTestMessage = result.message.ifBlank {
                                    AppStrings.get(
                                        R.string.vm_set_err_no_vision_models,
                                        "未拉取到可用视觉模型，请手动填写"
                                    )
                                }
                            )
                        }
                    }
                }
                .onFailure { failure ->
                    val raw = failure.message.orEmpty()
                    val friendly = if (raw.contains("404")) {
                        AppStrings.get(
                            R.string.vm_set_err_models_404,
                            "拉取模型失败（404）：请确认服务端已更新最新代码，或手动填写模型 ID"
                        )
                    } else {
                        raw.ifBlank {
                            AppStrings.get(R.string.vm_set_err_vision_models_fail, "拉取视觉模型列表失败")
                        }
                    }
                    _uiState.update {
                        it.copy(
                            isFetchingVisionModels = false,
                            visionTestIsError = true,
                            visionTestMessage = friendly
                        )
                    }
                }
        }
    }

    fun selectFetchedVisionModel(modelId: String) {
        val trimmed = modelId.trim()
        if (trimmed.isEmpty()) return
        prefs.ocrVisionModelName = trimmed
        _uiState.update {
            it.copy(
                ocrVisionModelName = trimmed,
                showVisionModelPicker = false,
                visionTestIsError = false,
                visionTestMessage = AppStrings.get(
                    R.string.vm_set_msg_vision_model_selected_fmt,
                    "已选用视觉模型：%1\$s（别忘了点「保存视觉配置」）",
                    trimmed
                )
            )
        }
    }

    fun dismissVisionModelPicker() {
        _uiState.update { it.copy(showVisionModelPicker = false) }
    }

    /** 校验并保存自定义视觉配置（Key 仅进本地加密存储，绝不外发到日志） */
    fun saveVisionAiConfig() {
        val error = persistVisionConfig()
        if (error != null) {
            _uiState.update { it.copy(visionTestMessage = error, visionTestIsError = true) }
            return
        }
        _uiState.update {
            it.copy(
                visionTestMessage = AppStrings.get(
                    R.string.vm_set_msg_vision_saved_local,
                    "视觉识图配置已加密保存到本机"
                ),
                visionTestIsError = false,
                snackbarMessage = AppStrings.get(R.string.vm_set_msg_vision_saved, "视觉识图配置已保存")
            )
        }
    }

    /** 先保存合法配置，再测试视觉模型连接 */
    fun testVisionAiConnection() {
        if (_uiState.value.isTestingVisionAi) return

        val error = persistVisionConfig()
        if (error != null) {
            _uiState.update { it.copy(visionTestMessage = error, visionTestIsError = true) }
            return
        }
        if (prefs.ocrVisionApiKey.isBlank()) {
            _uiState.update {
                it.copy(
                    visionTestMessage = AppStrings.get(
                        R.string.vm_set_err_vision_key,
                        "请先填写视觉模型 API Key"
                    ),
                    visionTestIsError = true
                )
            }
            return
        }

        _uiState.update {
            it.copy(isTestingVisionAi = true, visionTestMessage = null, visionTestIsError = false)
        }

        viewModelScope.launch {
            aiRepository.testConnection(
                baseUrl = prefs.ocrVisionBaseUrl,
                apiKey = prefs.ocrVisionApiKey,
                modelName = prefs.ocrVisionModelName
            )
                .onSuccess { result ->
                    _uiState.update {
                        it.copy(
                            isTestingVisionAi = false,
                            visionTestIsError = !result.ok,
                            visionTestMessage = if (result.ok) {
                                AppStrings.get(
                                    R.string.vm_set_msg_vision_conn_ok_fmt,
                                    "视觉模型连接成功（%1\$d ms）：%2\$s",
                                    result.latencyMs,
                                    result.message
                                )
                            } else {
                                AppStrings.get(
                                    R.string.vm_set_msg_vision_conn_fail_fmt,
                                    "视觉模型连接失败：%1\$s",
                                    result.message
                                )
                            }
                        )
                    }
                }
                .onFailure { failure ->
                    _uiState.update {
                        it.copy(
                            isTestingVisionAi = false,
                            visionTestIsError = true,
                            visionTestMessage = failure.message
                                ?: AppStrings.get(R.string.vm_set_err_vision_conn_test, "视觉模型连接测试失败")
                        )
                    }
                }
        }
    }

    /** 校验并持久化自定义视觉配置，返回错误文案（null 表示成功） */
    private fun persistVisionConfig(): String? {
        val state = _uiState.value

        val normalized = UrlNormalizer.normalizeBaseUrl(state.ocrVisionBaseUrl).getOrNull()
            ?: return AppStrings.get(
                R.string.vm_set_err_vision_url_invalid,
                "视觉模型 Base URL 无效，请填写合法的 http/https 地址"
            )

        val modelName = state.ocrVisionModelName.trim()
        if (modelName.isEmpty()) {
            return AppStrings.get(
                R.string.vm_set_err_vision_model_empty,
                "请填写或自动拉取视觉模型名称，例如 qwen-vl-max"
            )
        }

        val baseUrl = normalized.trimEnd('/')
        prefs.ocrVisionPreset = state.ocrVisionPresetId
        prefs.ocrVisionBaseUrl = baseUrl
        prefs.ocrVisionModelName = modelName
        prefs.ocrVisionApiKey = state.ocrVisionApiKey.trim()

        _uiState.update { it.copy(ocrVisionBaseUrl = baseUrl) }
        return null
    }

    // ---------------- 预算与记账实用偏好 ----------------

    private suspend fun loadCurrentMonthBudget() {
        billRepository.getBudget(currentMonthParam())
            .onSuccess { budget ->
                _uiState.update {
                    it.copy(currentMonthBudgetCents = budget.limitCents.takeIf { cents -> cents > 0 })
                }
            }
    }

    fun saveCurrentMonthBudget(limitCents: Int, warningPercent: Int? = null, onSuccess: () -> Unit) {
        if (_uiState.value.isSavingBudget) return
        if (limitCents <= 0) {
            _uiState.update {
                it.copy(snackbarMessage = AppStrings.get(R.string.vm_budget_val_pos, "预算金额必须大于 0"))
            }
            return
        }
        if (warningPercent != null) {
            prefs.budgetWarningPercent = warningPercent
        }

        _uiState.update { it.copy(isSavingBudget = true) }
        viewModelScope.launch {
            billRepository.upsertBudget(currentMonthParam(), limitCents)
                .onSuccess { budget ->
                    _uiState.update {
                        it.copy(
                            isSavingBudget = false,
                            currentMonthBudgetCents = budget.limitCents,
                            snackbarMessage = AppStrings.get(
                                R.string.vm_set_msg_budget_updated_sync,
                                "本月总预算已更新，洞察页将同步提醒"
                            )
                        )
                    }
                    onSuccess()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSavingBudget = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_set_err_budget_save, "保存本月预算失败")
                        )
                    }
                }
        }
    }

    fun selectBudgetWarningPercent(percent: Int) {
        prefs.budgetWarningPercent = percent
        _uiState.update {
            it.copy(
                budgetWarningPercent = percent,
                snackbarMessage = AppStrings.get(
                    R.string.vm_set_msg_warn_pct_fmt,
                    "预算预警阈值已设为 %1\$d%%",
                    percent
                )
            )
        }
    }

    fun selectDefaultOcrMode(mode: String) {
        prefs.defaultOcrMode = mode
        _uiState.update { it.copy(defaultOcrMode = mode) }
    }

    fun selectDefaultExpenseCategory(category: String) {
        prefs.defaultExpenseCategory = category
        _uiState.update { it.copy(defaultExpenseCategory = category) }
    }

    fun selectThemeMode(mode: String) {
        prefs.themeMode = mode
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun toggleHideAmounts() {
        val next = !_uiState.value.hideAmounts
        prefs.hideAmounts = next
        _uiState.update { it.copy(hideAmounts = next) }
    }

    // ---------------- 语言与多货币 ----------------

    /**
     * 切换应用语言：
     * - 若用户尚未在设置中手动覆盖过货币，自动同步为该地区的当地默认货币，并返回原币种供 Snackbar 撤销
     * - 若用户已手动覆盖过货币，保留其自定义默认货币
     */
    fun selectLanguage(option: AppLanguageOption): LanguageChangeOutcome {
        val prevCurrency = CurrencyCatalog.resolve(prefs.defaultCurrencyCode).code
        prefs.appLanguage = option.tag
        val synced = if (!prefs.currencyManuallyOverridden && prevCurrency != option.defaultCurrencyCode) {
            prefs.defaultCurrencyCode = option.defaultCurrencyCode
            billRepository.notifyDataChanged()
            option.defaultCurrencyCode
        } else {
            null
        }
        _uiState.update {
            it.copy(
                appLanguage = LocaleCatalog.normalizeTag(prefs.appLanguage),
                defaultCurrencyCode = CurrencyCatalog.resolve(prefs.defaultCurrencyCode).code,
                currencyManuallyOverridden = prefs.currencyManuallyOverridden
            )
        }
        if (synced != null) {
            viewModelScope.launch { loadCurrentMonthBudget() }
        }
        return LanguageChangeOutcome(
            option = option,
            syncedCurrencyCode = synced,
            previousCurrencyCode = prevCurrency
        )
    }

    /** 手动更改默认货币（所有 currency=null 的账单、预算与分账同步沿用） */
    fun selectDefaultCurrency(code: String, markManuallyOverridden: Boolean = true) {
        val spec = CurrencyCatalog.resolve(code)
        prefs.defaultCurrencyCode = spec.code
        if (markManuallyOverridden) {
            prefs.currencyManuallyOverridden = true
        }
        billRepository.notifyDataChanged()
        _uiState.update {
            it.copy(
                defaultCurrencyCode = spec.code,
                currencyManuallyOverridden = prefs.currencyManuallyOverridden
            )
        }
        viewModelScope.launch { loadCurrentMonthBudget() }
    }

    // ---------------- 提醒与通知 ----------------

    fun setBudgetNotifyEnabled(enabled: Boolean) {
        prefs.budgetNotifyEnabled = enabled
        _uiState.update { it.copy(budgetNotifyEnabled = enabled) }
    }

    fun setDailyReminderEnabled(enabled: Boolean) {
        prefs.dailyReminderEnabled = enabled
        _uiState.update { it.copy(dailyReminderEnabled = enabled) }
    }

    fun selectDailyReminderTime(hour: Int, minute: Int) {
        prefs.dailyReminderHour = hour
        prefs.dailyReminderMinute = minute
        _uiState.update {
            it.copy(
                dailyReminderHour = prefs.dailyReminderHour,
                dailyReminderMinute = prefs.dailyReminderMinute
            )
        }
    }

    // ---------------- 数据导出（CSV） ----------------

    /** 导出账单 CSV 并写入 [exportsDir]，成功后回调生成的文件用于系统分享 */
    fun exportBillsCsv(
        month: String?,
        scopeLabel: String,
        exportsDir: File,
        onExported: (File) -> Unit
    ) {
        if (_uiState.value.isExportingCsv) return
        _uiState.update { it.copy(isExportingCsv = true) }

        viewModelScope.launch {
            billRepository.exportBillsCsv(month = month, includeDemo = false)
                .onSuccess { bytes ->
                    val writeResult = withContext(Dispatchers.IO) {
                        runCatching {
                            if (!exportsDir.exists()) exportsDir.mkdirs()
                            val file = File(
                                exportsDir,
                                "campus_ledger_${scopeLabel}_${System.currentTimeMillis()}.csv"
                            )
                            file.writeBytes(bytes)
                            file
                        }
                    }
                    writeResult
                        .onSuccess { file ->
                            _uiState.update {
                                it.copy(
                                    isExportingCsv = false,
                                    snackbarMessage = AppStrings.get(
                                        R.string.vm_set_msg_csv_exported_fmt,
                                        "账单 CSV 已导出（%1\$s）",
                                        file.name
                                    )
                                )
                            }
                            onExported(file)
                        }
                        .onFailure { error ->
                            _uiState.update {
                                it.copy(
                                    isExportingCsv = false,
                                    snackbarMessage = error.message
                                        ?: AppStrings.get(R.string.vm_set_err_csv_write, "写入导出文件失败")
                                )
                            }
                        }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isExportingCsv = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_set_err_csv_export, "导出账单 CSV 失败")
                        )
                    }
                }
        }
    }

    // ---------------- 账号安全 ----------------

    /** 修改密码：前端校验新密码长度与两次一致，成功后保持登录态（后端签发新 token） */
    /** 刷新当前账号信息（同步绑定邮箱与验证状态） */
    fun refreshAccountProfile() {
        viewModelScope.launch {
            authRepository.fetchMe().onSuccess { user ->
                _uiState.update {
                    it.copy(
                        username = user.username.ifBlank { it.username },
                        userEmail = user.email?.trim()?.takeIf { e -> e.isNotEmpty() },
                        emailVerified = user.emailVerified
                    )
                }
            }
        }
    }

    /** 拉取公开认证安全策略（确保设置页发码前知晓 ESA AI 验证码配置） */
    private suspend fun refreshSecurityConfig(): AuthSecurityConfigOut {
        authRepository.fetchSecurityConfig().onSuccess { config ->
            securityConfigLoaded = true
            _uiState.update { it.copy(securityConfig = config) }
            return config
        }
        return _uiState.value.securityConfig
    }

    /** 人机验证通过回调：自动续跑绑定邮箱或修改密码发码 */
    fun onCaptchaVerified(token: String) {
        val state = _uiState.value
        val scene = state.activeCaptchaScene ?: "send_code"
        val action = state.pendingEmailAction
        _uiState.update { it.copy(activeCaptchaScene = null, pendingEmailAction = null) }
        when (action) {
            is PendingSettingsEmailAction.BindEmail -> executeSendBindEmailCode(
                email = action.email,
                captchaToken = token,
                captchaScene = scene
            )
            PendingSettingsEmailAction.ChangePassword -> executeSendChangePasswordEmailCode(
                captchaToken = token,
                captchaScene = scene
            )
            null -> Unit
        }
    }

    fun dismissCaptchaChallenge() {
        _uiState.update {
            it.copy(
                activeCaptchaScene = null,
                pendingEmailAction = null,
                isSendingEmailCode = false
            )
        }
    }

    fun onCaptchaFailed(message: String) {
        _uiState.update {
            it.copy(
                activeCaptchaScene = null,
                pendingEmailAction = null,
                isSendingEmailCode = false,
                snackbarMessage = message.ifBlank {
                    AppStrings.get(R.string.vm_auth_err_captcha_failed, "安全验证未通过，请重试")
                }
            )
        }
    }

    /** 发送绑定/更换邮箱验证码（无感优先，命中风控自动拉起二次验证） */
    fun sendBindEmailCode(email: String) {
        val state = _uiState.value
        if (state.isSendingEmailCode || state.emailCodeCooldownSeconds > 0 || state.activeCaptchaScene != null) return
        val cleaned = email.trim()
        if (!AuthValidators.isValidEmail(cleaned)) {
            _uiState.update {
                it.copy(
                    snackbarMessage = AppStrings.get(
                        R.string.vm_auth_err_email_invalid,
                        "请输入有效的电子邮箱地址"
                    )
                )
            }
            return
        }
        _uiState.update { it.copy(isSendingEmailCode = true) }
        viewModelScope.launch {
            val config = if (securityConfigLoaded) state.securityConfig else refreshSecurityConfig()
            if (config.captcha.requiresInteractiveChallenge("send_code")) {
                _uiState.update {
                    it.copy(
                        activeCaptchaScene = "send_code",
                        pendingEmailAction = PendingSettingsEmailAction.BindEmail(cleaned)
                    )
                }
            } else {
                executeSendBindEmailCode(cleaned, captchaToken = null, captchaScene = null)
            }
        }
    }

    private fun executeSendBindEmailCode(
        email: String,
        captchaToken: String?,
        captchaScene: String?
    ) {
        _uiState.update { it.copy(isSendingEmailCode = true) }
        viewModelScope.launch {
            authRepository.sendEmailCode(
                purpose = "bind_email",
                email = email,
                captchaToken = captchaToken,
                captchaScene = captchaScene
            ).onSuccess { resp ->
                startEmailCooldown(resp.cooldownSeconds.coerceAtLeast(10))
                val target = resp.maskedEmail.ifBlank { AuthValidators.maskEmail(email) }
                _uiState.update {
                    it.copy(
                        isSendingEmailCode = false,
                        snackbarMessage = AppStrings.get(
                            R.string.vm_set_msg_code_sent_fmt,
                            "验证码已发送至 %1\$s，请查收邮件（如长时间未收到验证码，请检查垃圾箱）",
                            target
                        )
                    )
                }
            }.onFailure { failure ->
                _uiState.update {
                    it.copy(
                        isSendingEmailCode = false,
                        snackbarMessage = failure.message
                            ?: AppStrings.get(R.string.vm_set_err_code_send, "验证码发送失败")
                    )
                }
            }
        }
    }

    /** 老账号绑定或更换验证邮箱 */
    fun bindEmail(
        email: String,
        emailCode: String,
        password: String,
        onSuccess: () -> Unit
    ) {
        if (_uiState.value.isAccountWorking) return
        val cleanedEmail = email.trim()
        val cleanedCode = emailCode.trim()
        val error = when {
            !AuthValidators.isValidEmail(cleanedEmail) ->
                AppStrings.get(R.string.vm_auth_err_email_invalid, "请输入有效的电子邮箱地址")
            !AuthValidators.isValidSixDigitCode(cleanedCode) ->
                AppStrings.get(R.string.vm_auth_val_code_six, "请输入 6 位数字邮箱验证码")
            password.isEmpty() ->
                AppStrings.get(R.string.vm_set_val_cur_pwd, "请输入当前登录密码")
            else -> null
        }
        if (error != null) {
            _uiState.update { it.copy(snackbarMessage = error) }
            return
        }

        _uiState.update { it.copy(isAccountWorking = true) }
        viewModelScope.launch {
            authRepository.bindEmail(cleanedEmail, cleanedCode, password)
                .onSuccess { user ->
                    _uiState.update {
                        it.copy(
                            isAccountWorking = false,
                            userEmail = user.email?.trim()?.takeIf { e -> e.isNotEmpty() },
                            emailVerified = user.emailVerified,
                            snackbarMessage = AppStrings.get(R.string.vm_set_msg_email_bound, "验证邮箱已绑定")
                        )
                    }
                    onSuccess()
                }
                .onFailure { failure ->
                    _uiState.update {
                        it.copy(
                            isAccountWorking = false,
                            snackbarMessage = failure.message
                                ?: AppStrings.get(R.string.vm_set_err_bind_email, "绑定邮箱失败")
                        )
                    }
                }
        }
    }

    /** 向当前已验证邮箱发送修改密码验证码（无感优先，命中风控自动拉起二次验证） */
    fun sendChangePasswordEmailCode() {
        val state = _uiState.value
        if (state.isSendingEmailCode || state.emailCodeCooldownSeconds > 0 || state.activeCaptchaScene != null) return
        if (state.userEmail.isNullOrBlank() || !state.emailVerified) {
            _uiState.update {
                it.copy(
                    snackbarMessage = AppStrings.get(
                        R.string.vm_set_val_bind_email_first,
                        "请先绑定并验证邮箱后再修改密码"
                    )
                )
            }
            return
        }
        _uiState.update { it.copy(isSendingEmailCode = true) }
        viewModelScope.launch {
            val config = if (securityConfigLoaded) state.securityConfig else refreshSecurityConfig()
            if (config.captcha.requiresInteractiveChallenge("send_code")) {
                _uiState.update {
                    it.copy(
                        activeCaptchaScene = "send_code",
                        pendingEmailAction = PendingSettingsEmailAction.ChangePassword
                    )
                }
            } else {
                executeSendChangePasswordEmailCode(captchaToken = null, captchaScene = null)
            }
        }
    }

    private fun executeSendChangePasswordEmailCode(
        captchaToken: String?,
        captchaScene: String?
    ) {
        val currentEmail = _uiState.value.userEmail
        _uiState.update { it.copy(isSendingEmailCode = true) }
        viewModelScope.launch {
            authRepository.sendEmailCode(
                purpose = "change_password",
                captchaToken = captchaToken,
                captchaScene = captchaScene
            ).onSuccess { resp ->
                startEmailCooldown(resp.cooldownSeconds.coerceAtLeast(10))
                val target = resp.maskedEmail.ifBlank { AuthValidators.maskEmail(currentEmail) }
                _uiState.update {
                    it.copy(
                        isSendingEmailCode = false,
                        snackbarMessage = AppStrings.get(
                            R.string.vm_set_msg_code_sent_fmt,
                            "验证码已发送至 %1\$s，请查收邮件（如长时间未收到验证码，请检查垃圾箱）",
                            target
                        )
                    )
                }
            }.onFailure { failure ->
                _uiState.update {
                    it.copy(
                        isSendingEmailCode = false,
                        snackbarMessage = failure.message
                            ?: AppStrings.get(R.string.vm_set_err_code_send, "验证码发送失败")
                    )
                }
            }
        }
    }

    private fun startEmailCooldown(seconds: Int) {
        emailCooldownJob?.cancel()
        emailCooldownJob = viewModelScope.launch {
            for (remaining in seconds downTo 1) {
                _uiState.update { it.copy(emailCodeCooldownSeconds = remaining) }
                delay(1000L)
            }
            _uiState.update { it.copy(emailCodeCooldownSeconds = 0) }
        }
    }

    /** 修改密码（强制校验已绑定邮箱验证码）：成功后后端返回新令牌并保持当前登录态 */
    fun changePassword(
        oldPassword: String,
        newPassword: String,
        confirmPassword: String,
        emailCode: String,
        onSuccess: () -> Unit
    ) {
        if (_uiState.value.isAccountWorking) return
        val cleanedCode = emailCode.trim()
        val error = when {
            _uiState.value.userEmail.isNullOrBlank() || !_uiState.value.emailVerified ->
                AppStrings.get(R.string.vm_set_val_bind_email_first, "请先绑定并验证邮箱后再修改密码")
            oldPassword.isEmpty() ->
                AppStrings.get(R.string.vm_set_val_old_pwd, "请输入旧密码")
            !AuthValidators.isValidSixDigitCode(cleanedCode) ->
                AppStrings.get(R.string.vm_auth_val_code_six, "请输入 6 位数字邮箱验证码")
            newPassword.length < 6 ->
                AppStrings.get(R.string.vm_auth_val_new_pwd_short, "新密码长度至少为 6 位")
            newPassword.length > 128 ->
                AppStrings.get(R.string.vm_auth_val_new_pwd_long, "新密码长度不能超过 128 位")
            newPassword != confirmPassword ->
                AppStrings.get(R.string.vm_set_val_pwd_mismatch, "两次输入的新密码不一致")
            newPassword == oldPassword ->
                AppStrings.get(R.string.vm_set_val_pwd_same, "新密码不能与旧密码相同")
            else -> null
        }
        if (error != null) {
            _uiState.update { it.copy(snackbarMessage = error) }
            return
        }

        _uiState.update { it.copy(isAccountWorking = true) }
        viewModelScope.launch {
            authRepository.changePassword(oldPassword, newPassword, cleanedCode)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isAccountWorking = false,
                            snackbarMessage = AppStrings.get(R.string.vm_set_msg_pwd_changed, "密码已修改")
                        )
                    }
                    onSuccess()
                }
                .onFailure { failure ->
                    _uiState.update {
                        it.copy(
                            isAccountWorking = false,
                            snackbarMessage = failure.message
                                ?: AppStrings.get(R.string.vm_set_err_pwd_change, "修改密码失败")
                        )
                    }
                }
        }
    }

    /** 注销账号：要求输入当前登录密码，成功后会话被清空并回调返回登录页 */
    fun deleteAccount(password: String, onDeleted: () -> Unit) {
        if (_uiState.value.isAccountWorking) return
        if (password.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = AppStrings.get(R.string.vm_set_val_cur_pwd, "请输入当前登录密码"))
            }
            return
        }

        _uiState.update { it.copy(isAccountWorking = true) }
        viewModelScope.launch {
            authRepository.deleteAccount(password)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isAccountWorking = false,
                            username = "",
                            snackbarMessage = AppStrings.get(R.string.vm_set_msg_acct_deleted, "账号已注销")
                        )
                    }
                    onDeleted()
                }
                .onFailure { failure ->
                    _uiState.update {
                        it.copy(
                            isAccountWorking = false,
                            snackbarMessage = failure.message
                                ?: AppStrings.get(R.string.vm_set_err_acct_delete, "注销账号失败")
                        )
                    }
                }
        }
    }

    fun refreshCacheSize(cacheDir: File) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { computeImageCacheBytes(cacheDir) }
            _uiState.update { it.copy(cacheSizeText = formatBytes(bytes)) }
        }
    }

    fun clearImageCache(cacheDir: File) {
        if (_uiState.value.isClearingCache) return
        _uiState.update { it.copy(isClearingCache = true) }
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) { deleteImageCacheFiles(cacheDir) }
            val remaining = withContext(Dispatchers.IO) { computeImageCacheBytes(cacheDir) }
            _uiState.update {
                it.copy(
                    isClearingCache = false,
                    cacheSizeText = formatBytes(remaining),
                    snackbarMessage = if (freed > 0L) {
                        AppStrings.get(
                            R.string.vm_set_msg_cache_freed_fmt,
                            "已清理 %1\$s 临时图片缓存",
                            formatBytes(freed)
                        )
                    } else {
                        AppStrings.get(R.string.vm_set_msg_cache_empty, "当前没有可清理的图片缓存")
                    }
                )
            }
        }
    }

    // ---------------- 演示数据 ----------------

    fun loadDemoData() {
        if (_uiState.value.isWorkingDemo) return
        _uiState.update { it.copy(isWorkingDemo = true) }

        viewModelScope.launch {
            authRepository.loadDemoData()
                .onSuccess { result ->
                    billRepository.notifyDataChanged()
                    _uiState.update {
                        it.copy(
                            isWorkingDemo = false,
                            snackbarMessage = AppStrings.get(
                                R.string.vm_demo_loaded_fmt,
                                "已载入演示数据：%1\$d 笔账单、%2\$d 条预算、%3\$d 个分账组、%4\$d 笔分账明细",
                                result.transactionsCreated,
                                result.budgetsCreated,
                                result.splitGroupsCreated,
                                result.splitBillsCreated
                            )
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isWorkingDemo = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_demo_load_err, "载入演示数据失败")
                        )
                    }
                }
        }
    }

    fun clearDemoData() {
        if (_uiState.value.isWorkingDemo) return
        _uiState.update { it.copy(isWorkingDemo = true) }

        viewModelScope.launch {
            authRepository.clearDemoData()
                .onSuccess { result ->
                    billRepository.notifyDataChanged()
                    _uiState.update {
                        it.copy(
                            isWorkingDemo = false,
                            snackbarMessage = AppStrings.get(
                                R.string.vm_demo_cleared_fmt,
                                "已清除演示数据：%1\$d 笔账单、%2\$d 个分账组、%3\$d 笔分账明细",
                                result.transactionsDeleted,
                                result.splitGroupsDeleted,
                                result.splitBillsDeleted
                            )
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isWorkingDemo = false,
                            snackbarMessage = error.message
                                ?: AppStrings.get(R.string.vm_demo_clear_err, "清除演示数据失败")
                        )
                    }
                }
        }
    }

    // ---------------- 会话 ----------------

    fun logout() {
        authRepository.logout()
        _uiState.update { it.copy(username = "") }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    // ---------------- 内部 ----------------

    private fun currentMonthParam(): String {
        val now = YearMonth.now()
        return "${now.year}-${now.monthValue.toString().padStart(2, '0')}"
    }

    private fun persistAiConfig(): String? {
        val state = _uiState.value

        val normalized = UrlNormalizer.normalizeBaseUrl(state.aiBaseUrl).getOrNull()
            ?: return AppStrings.get(
                R.string.vm_set_err_ai_url_invalid,
                "AI Base URL 无效，请填写合法的 http/https 地址（以 / 结尾亦可）"
            )

        val modelName = state.aiModelName.trim()
        if (modelName.isEmpty()) {
            return AppStrings.get(
                R.string.vm_set_err_ai_model_empty,
                "请填写或自动拉取模型名称，例如 deepseek-chat"
            )
        }

        val baseUrl = normalized.trimEnd('/')
        prefs.aiProviderPreset = state.presetId
        prefs.aiBaseUrl = baseUrl
        prefs.aiModelName = modelName
        prefs.aiApiKey = state.aiApiKey.trim()
        prefs.aiDesensitized = state.aiDesensitized

        _uiState.update { it.copy(aiBaseUrl = baseUrl) }
        return null
    }

    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var downloadAttemptSeq: Long = 0L

    /** 检查 GitHub Releases 最新版本 APK（中国网络环境直连超时/失败时自动提示切国内镜像） */
    fun checkAppUpdate(useMirror: Boolean = _uiState.value.useChinaUpdateMirror) {
        val state = _uiState.value
        if (state.isCheckingUpdate || state.isDownloadingUpdate) return
        updateCheckJob?.cancel()
        _uiState.update {
            it.copy(
                isCheckingUpdate = true,
                updateErrorMessage = null,
                mirrorPromptTrigger = null,
                useChinaUpdateMirror = useMirror
            )
        }
        val isChinaEnv = AppUpdateManager.isChinaNetworkEnvironment()
        val job = viewModelScope.launch {
            var watchdog: Job? = null
            if (!useMirror && isChinaEnv) {
                watchdog = viewModelScope.launch {
                    delay(7_500L)
                    if (_uiState.value.isCheckingUpdate && !_uiState.value.useChinaUpdateMirror) {
                        updateCheckJob?.cancel()
                        _uiState.update {
                            it.copy(
                                isCheckingUpdate = false,
                                mirrorPromptTrigger = UpdateMirrorPromptTrigger.CHECK_UPDATE
                            )
                        }
                    }
                }
            }
            try {
                AppUpdateManager.checkLatestRelease(
                    currentVersion = BuildConfig.VERSION_NAME,
                    useChinaMirror = useMirror
                ).onSuccess { result ->
                    watchdog?.cancel()
                    when (result) {
                        is UpdateCheckResult.UpdateAvailable -> {
                            _uiState.update {
                                it.copy(
                                    isCheckingUpdate = false,
                                    availableUpdate = result.release,
                                    downloadedApkFile = null,
                                    updateDownloadedBytes = 0L,
                                    updateTotalBytes = result.release.apkSizeBytes,
                                    updateErrorMessage = null
                                )
                            }
                        }
                        is UpdateCheckResult.UpToDate -> {
                            _uiState.update {
                                it.copy(
                                    isCheckingUpdate = false,
                                    snackbarMessage = AppStrings.get(
                                        R.string.vm_set_msg_up_to_date_fmt,
                                        "当前已是最新版本（v%1\$s）",
                                        result.currentVersion
                                    )
                                )
                            }
                        }
                        UpdateCheckResult.NoReleasePublished -> {
                            _uiState.update {
                                it.copy(
                                    isCheckingUpdate = false,
                                    snackbarMessage = AppStrings.get(
                                        R.string.vm_set_msg_no_release,
                                        "仓库暂未发布 Release 安装包，可点击「仓库地址」查看"
                                    )
                                )
                            }
                        }
                    }
                }.onFailure { failure ->
                    watchdog?.cancel()
                    if (failure is CancellationException) return@onFailure
                    if (!useMirror && isChinaEnv) {
                        _uiState.update {
                            it.copy(
                                isCheckingUpdate = false,
                                mirrorPromptTrigger = UpdateMirrorPromptTrigger.CHECK_UPDATE
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isCheckingUpdate = false,
                                snackbarMessage = failure.message
                                    ?: AppStrings.get(
                                        R.string.vm_set_err_check_update,
                                        "检查更新失败，请检查网络连接后重试"
                                    )
                            )
                        }
                    }
                }
            } finally {
                watchdog?.cancel()
            }
        }
        updateCheckJob = job
    }

    /** 下载最新 Release APK，支持直连长时间无响应时自动弹窗询问切换国内镜像 */
    fun startUpdateDownload(
        context: Context,
        useMirror: Boolean = _uiState.value.useChinaUpdateMirror,
        onReadyToInstall: (File) -> Unit
    ) {
        val state = _uiState.value
        val release = state.availableUpdate ?: return
        if (state.isDownloadingUpdate) return

        val existing = state.downloadedApkFile
        if (existing != null && existing.exists() && existing.length() > 0L) {
            onReadyToInstall(existing)
            return
        }

        updateDownloadJob?.cancel()
        val attemptId = ++downloadAttemptSeq
        _uiState.update {
            it.copy(
                isDownloadingUpdate = true,
                updateDownloadedBytes = 0L,
                updateTotalBytes = release.apkSizeBytes,
                updateErrorMessage = null,
                mirrorPromptTrigger = null,
                useChinaUpdateMirror = useMirror
            )
        }
        val appContext = context.applicationContext
        val isChinaEnv = AppUpdateManager.isChinaNetworkEnvironment()
        val job = viewModelScope.launch {
            var stallWatchdog: Job? = null
            if (!useMirror && isChinaEnv) {
                stallWatchdog = viewModelScope.launch {
                    delay(8_000L)
                    if (attemptId != downloadAttemptSeq) return@launch
                    val cur = _uiState.value
                    if (cur.isDownloadingUpdate && !cur.useChinaUpdateMirror && cur.updateDownloadedBytes < 16L * 1024L) {
                        updateDownloadJob?.cancel()
                        _uiState.update {
                            it.copy(
                                isDownloadingUpdate = false,
                                mirrorPromptTrigger = UpdateMirrorPromptTrigger.DOWNLOAD_APK
                            )
                        }
                    }
                }
            }
            try {
                AppUpdateManager.downloadApk(
                    context = appContext,
                    release = release,
                    useChinaMirror = useMirror,
                    onProgress = { downloaded, total ->
                        if (attemptId != downloadAttemptSeq) return@downloadApk
                        _uiState.update {
                            it.copy(
                                updateDownloadedBytes = downloaded,
                                updateTotalBytes = total
                            )
                        }
                    }
                ).onSuccess { apkFile ->
                    stallWatchdog?.cancel()
                    if (attemptId != downloadAttemptSeq) return@onSuccess
                    _uiState.update {
                        it.copy(
                            isDownloadingUpdate = false,
                            downloadedApkFile = apkFile,
                            updateErrorMessage = null
                        )
                    }
                    onReadyToInstall(apkFile)
                }.onFailure { failure ->
                    stallWatchdog?.cancel()
                    if (failure is CancellationException || attemptId != downloadAttemptSeq) return@onFailure
                    if (!useMirror && isChinaEnv) {
                        _uiState.update {
                            it.copy(
                                isDownloadingUpdate = false,
                                mirrorPromptTrigger = UpdateMirrorPromptTrigger.DOWNLOAD_APK
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isDownloadingUpdate = false,
                                updateErrorMessage = failure.message
                                    ?: AppStrings.get(R.string.vm_set_err_download_apk, "下载安装包失败，请重试")
                            )
                        }
                    }
                }
            } finally {
                stallWatchdog?.cancel()
            }
        }
        updateDownloadJob = job
    }

    /** 关闭切换国内镜像询问弹窗 */
    fun dismissMirrorPrompt() {
        _uiState.update { it.copy(mirrorPromptTrigger = null) }
    }

    /** 确认切换到国内镜像并自动继续检查或下载 */
    fun confirmSwitchToChinaMirror(context: Context, onReadyToInstall: (File) -> Unit) {
        val trigger = _uiState.value.mirrorPromptTrigger ?: return
        _uiState.update { it.copy(mirrorPromptTrigger = null, useChinaUpdateMirror = true) }
        when (trigger) {
            UpdateMirrorPromptTrigger.CHECK_UPDATE -> checkAppUpdate(useMirror = true)
            UpdateMirrorPromptTrigger.DOWNLOAD_APK -> startUpdateDownload(
                context = context,
                useMirror = true,
                onReadyToInstall = onReadyToInstall
            )
        }
    }

    /** 取消下载并关闭更新弹窗 */
    fun dismissUpdateDialog() {
        downloadAttemptSeq++
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        _uiState.update {
            it.copy(
                availableUpdate = null,
                isDownloadingUpdate = false,
                updateDownloadedBytes = 0L,
                updateTotalBytes = 0L,
                updateErrorMessage = null,
                downloadedApkFile = null,
                mirrorPromptTrigger = null
            )
        }
    }

    fun showUpdateMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    private fun isTempImageFile(file: File): Boolean {
        if (!file.isFile) return false
        val name = file.name.lowercase()
        return name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") || name.endsWith(".webp")
    }

    private fun computeImageCacheBytes(cacheDir: File): Long =
        runCatching {
            cacheDir.listFiles().orEmpty()
                .filter(::isTempImageFile)
                .sumOf { it.length().coerceAtLeast(0L) }
        }.getOrDefault(0L)

    private fun deleteImageCacheFiles(cacheDir: File): Long =
        runCatching {
            var freed = 0L
            cacheDir.listFiles().orEmpty()
                .filter(::isTempImageFile)
                .forEach { file ->
                    val size = file.length().coerceAtLeast(0L)
                    if (file.delete()) freed += size
                }
            freed
        }.getOrDefault(0L)

    private fun formatBytes(bytes: Long): String = when {
        bytes <= 0L -> "0 KB"
        bytes < 1024L * 1024L -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    companion object {
        fun Factory(
            prefs: AppPreferences,
            authRepository: AuthRepository,
            aiRepository: AiRepository,
            billRepository: BillRepository
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
                        return SettingsViewModel(
                            prefs,
                            authRepository,
                            aiRepository,
                            billRepository
                        ) as T
                    }
                    throw IllegalArgumentException("未知的 ViewModel 类型: ${modelClass.name}")
                }
            }
    }
}
