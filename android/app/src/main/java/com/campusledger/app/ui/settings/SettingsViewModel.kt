package com.campusledger.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.core.AppPreferences
import com.campusledger.app.core.UrlNormalizer
import com.campusledger.app.data.repository.AiRepository
import com.campusledger.app.data.repository.AuthRepository
import com.campusledger.app.data.repository.BillRepository
import com.campusledger.app.ui.ai.AiPresets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 设置页状态 */
data class SettingsUiState(
    // 账号与服务器
    val username: String = "",
    val serverUrlInput: String = "",
    val isTestingServer: Boolean = false,
    val serverMessage: String? = null,
    val serverIsError: Boolean = false,
    // AI 配置
    val presetId: String = AiPresets.ID_DEEPSEEK,
    val aiBaseUrl: String = "",
    val aiModelName: String = "",
    val aiApiKey: String = "",
    val apiKeyVisible: Boolean = false,
    val aiDesensitized: Boolean = true,
    val isTestingAi: Boolean = false,
    val aiTestMessage: String? = null,
    val aiTestIsError: Boolean = false,
    // 演示数据
    val isWorkingDemo: Boolean = false,
    val snackbarMessage: String? = null
)

/**
 * 设置页 ViewModel：账号信息、服务器地址、AI 多厂商配置（Key 只进加密存储）、演示数据。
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
            serverUrlInput = authRepository.getServerBaseUrl(),
            presetId = prefs.aiProviderPreset,
            aiBaseUrl = prefs.aiBaseUrl,
            aiModelName = prefs.aiModelName,
            aiApiKey = prefs.aiApiKey,
            aiDesensitized = prefs.aiDesensitized
        )
    )

    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    // ---------------- AI 预设与输入 ----------------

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
        _uiState.update { it.copy(aiDesensitized = !it.aiDesensitized) }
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
                aiTestMessage = "AI 配置已加密保存到本机",
                aiTestIsError = false,
                snackbarMessage = "AI 配置已保存"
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
                it.copy(aiTestMessage = "请先填写 API Key", aiTestIsError = true)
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
                                "连接成功（${result.latencyMs} ms）：${result.message}"
                            } else {
                                "连接失败：${result.message}"
                            }
                        )
                    }
                }
                .onFailure { failure ->
                    _uiState.update {
                        it.copy(
                            isTestingAi = false,
                            aiTestIsError = true,
                            aiTestMessage = failure.message ?: "连接测试失败"
                        )
                    }
                }
        }
    }

    // ---------------- 服务器地址 ----------------

    fun updateServerUrlInput(value: String) {
        _uiState.update {
            it.copy(
                serverUrlInput = value,
                serverMessage = null,
                serverIsError = false
            )
        }
    }

    /** 恢复安装包内置默认服务器地址 */
    fun resetServerToDefault() {
        if (_uiState.value.isTestingServer) return
        val defaultUrl = authRepository.resetServerBaseUrlToDefault()
        _uiState.update {
            it.copy(
                serverUrlInput = defaultUrl,
                serverIsError = false,
                serverMessage = "已恢复内置默认地址：$defaultUrl",
                snackbarMessage = "已恢复默认服务器地址"
            )
        }
    }

    fun saveAndTestServer() {
        if (_uiState.value.isTestingServer) return

        val saved = authRepository.saveServerBaseUrl(_uiState.value.serverUrlInput)
        val failure = saved.exceptionOrNull()
        if (failure != null) {
            _uiState.update {
                it.copy(
                    isTestingServer = false,
                    serverIsError = true,
                    serverMessage = "服务器地址格式有误：${failure.message ?: "请检查后重试"}"
                )
            }
            return
        }

        val normalizedUrl = saved.getOrThrow()
        _uiState.update {
            it.copy(
                serverUrlInput = normalizedUrl,
                isTestingServer = true,
                serverMessage = null,
                serverIsError = false
            )
        }

        viewModelScope.launch {
            authRepository.checkHealth()
                .onSuccess { health ->
                    _uiState.update {
                        it.copy(
                            isTestingServer = false,
                            serverIsError = false,
                            serverMessage = "连接成功！status=${health.status}，version=${health.version}"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isTestingServer = false,
                            serverIsError = true,
                            serverMessage = error.message ?: "连接失败，请检查后端地址与网络"
                        )
                    }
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
                            snackbarMessage = "已载入演示数据：${result.transactionsCreated} 笔账单、" +
                                "${result.budgetsCreated} 条预算、" +
                                "${result.splitGroupsCreated} 个分账组、" +
                                "${result.splitBillsCreated} 笔分账明细"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isWorkingDemo = false,
                            snackbarMessage = error.message ?: "载入演示数据失败"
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
                            snackbarMessage = "已清除演示数据：${result.transactionsDeleted} 笔账单、" +
                                "${result.splitGroupsDeleted} 个分账组、" +
                                "${result.splitBillsDeleted} 笔分账明细"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isWorkingDemo = false,
                            snackbarMessage = error.message ?: "清除演示数据失败"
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

    /** 校验并持久化 AI 配置；返回错误文案，null 表示成功 */
    private fun persistAiConfig(): String? {
        val state = _uiState.value

        val normalized = UrlNormalizer.normalizeBaseUrl(state.aiBaseUrl).getOrNull()
            ?: return "AI Base URL 无效，请填写合法的 http/https 地址（以 / 结尾亦可）"

        val modelName = state.aiModelName.trim()
        if (modelName.isEmpty()) {
            return "请填写模型名称，例如 deepseek-chat"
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
