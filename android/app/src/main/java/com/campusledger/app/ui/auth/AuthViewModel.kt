package com.campusledger.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 登录 / 注册模式 */
enum class AuthMode { LOGIN, REGISTER }

/**
 * 认证页 UI 状态（不可变，统一由 [AuthViewModel] 通过 copy 更新）。
 *
 * [authSucceeded] 是一次性信号：界面消费后需调用 [AuthViewModel.consumeAuthSuccess] 复位，
 * 避免旋转屏幕或重组时重复跳转。
 */
data class AuthUiState(
    val mode: AuthMode = AuthMode.LOGIN,
    val username: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val serverSectionExpanded: Boolean = false,
    val serverUrlInput: String = "",
    val isTestingHealth: Boolean = false,
    val healthMessage: String? = null,
    val healthIsError: Boolean = false,
    val authSucceeded: Boolean = false
) {
    val canSubmit: Boolean
        get() = !isSubmitting
}

/**
 * 认证页 ViewModel：表单状态、表单校验、服务器地址保存与 /health 连通测试。
 *
 * 不引入 Hilt，用 [Factory] 手动注入 [AuthRepository]，与 AppContainer 保持一致。
 */
class AuthViewModel(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AuthUiState(
            serverUrlInput = authRepository.getServerBaseUrl(),
            username = authRepository.currentUsername().orEmpty()
        )
    )

    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        // 登录页曝光后在后台静默预热 TCP/TLS 连接与 ESA 会话 Cookie，用户输完密码点登录直接复用长连接
        viewModelScope.launch {
            runCatching { authRepository.checkHealth() }
        }
    }

    // ---------------- 表单输入 ----------------

    fun updateUsername(value: String) {
        _uiState.update { it.copy(username = value, errorMessage = null) }
    }

    fun updatePassword(value: String) {
        _uiState.update { it.copy(password = value, errorMessage = null) }
    }

    fun togglePasswordVisible() {
        _uiState.update { it.copy(passwordVisible = !it.passwordVisible) }
    }

    fun switchMode(mode: AuthMode) {
        _uiState.update {
            it.copy(
                mode = mode,
                password = "",
                errorMessage = null,
                authSucceeded = false
            )
        }
    }

    /** 消费一次性登录成功信号，防止重复跳转 */
    fun consumeAuthSuccess() {
        _uiState.update { it.copy(authSucceeded = false) }
    }

    // ---------------- 服务器配置面板 ----------------

    fun toggleServerSection() {
        _uiState.update { it.copy(serverSectionExpanded = !it.serverSectionExpanded) }
    }

    fun updateServerUrlInput(value: String) {
        _uiState.update {
            it.copy(
                serverUrlInput = value,
                healthMessage = null,
                healthIsError = false
            )
        }
    }

    /** 恢复安装包内置默认服务器地址 */
    fun resetServerToDefault() {
        if (_uiState.value.isTestingHealth) return
        val defaultUrl = authRepository.resetServerBaseUrlToDefault()
        _uiState.update {
            it.copy(
                serverUrlInput = defaultUrl,
                healthIsError = false,
                healthMessage = "已恢复内置默认地址：$defaultUrl"
            )
        }
    }

    /** 先规范化保存地址，再调用 `GET /health` 并回填结果 */
    fun saveAndTestServer() {
        val state = _uiState.value
        if (state.isTestingHealth) return

        val saved = authRepository.saveServerBaseUrl(state.serverUrlInput)
        val failure = saved.exceptionOrNull()
        if (failure != null) {
            _uiState.update {
                it.copy(
                    isTestingHealth = false,
                    healthIsError = true,
                    healthMessage = "服务器地址格式有误：${failure.message ?: "请检查后重试"}"
                )
            }
            return
        }

        val normalizedUrl = saved.getOrThrow()
        _uiState.update {
            it.copy(
                serverUrlInput = normalizedUrl,
                isTestingHealth = true,
                healthMessage = null,
                healthIsError = false
            )
        }

        viewModelScope.launch {
            authRepository.checkHealth()
                .onSuccess { health ->
                    _uiState.update {
                        it.copy(
                            isTestingHealth = false,
                            healthIsError = false,
                            healthMessage = "连接成功！status=${health.status}，version=${health.version}"
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isTestingHealth = false,
                            healthIsError = true,
                            healthMessage = error.message ?: "连接失败，请检查后端地址与网络"
                        )
                    }
                }
        }
    }

    // ---------------- 登录 / 注册 ----------------

    fun submit() {
        val state = _uiState.value
        if (state.isSubmitting) return

        val username = state.username.trim()
        val password = state.password

        val validationError = validate(username, password)
        if (validationError != null) {
            _uiState.update { it.copy(errorMessage = validationError) }
            return
        }

        _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }

        viewModelScope.launch {
            val result = when (state.mode) {
                AuthMode.LOGIN -> authRepository.login(username, password)
                AuthMode.REGISTER -> authRepository.register(username, password)
            }

            result
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            errorMessage = null,
                            password = "",
                            authSucceeded = true
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            authSucceeded = false,
                            errorMessage = error.message ?: "操作失败，请稍后重试"
                        )
                    }
                }
        }
    }

    // ---------------- 内部 ----------------

    private fun validate(username: String, password: String): String? = when {
        username.length !in USERNAME_LENGTH -> "用户名需为 ${USERNAME_LENGTH.first}–${USERNAME_LENGTH.last} 个字符（去空格后）"
        password.length !in PASSWORD_LENGTH -> "密码需为 ${PASSWORD_LENGTH.first}–${PASSWORD_LENGTH.last} 个字符"
        else -> null
    }

    companion object {
        private val USERNAME_LENGTH = 3..32
        private val PASSWORD_LENGTH = 6..128

        /** 轻量工厂：`viewModel(factory = AuthViewModel.Factory(container.authRepository))` */
        fun Factory(authRepository: AuthRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(AuthViewModel::class.java)) {
                        return AuthViewModel(authRepository) as T
                    }
                    throw IllegalArgumentException("未知的 ViewModel 类型: ${modelClass.name}")
                }
            }
    }
}
