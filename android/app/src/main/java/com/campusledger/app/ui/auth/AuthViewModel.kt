package com.campusledger.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.campusledger.app.R
import com.campusledger.app.core.AppStrings
import com.campusledger.app.data.remote.dto.AuthSecurityConfigOut
import com.campusledger.app.data.repository.AuthRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 认证页模式：登录 / 注册 / 忘记密码重置 */
enum class AuthMode { LOGIN, REGISTER, RESET_PASSWORD }

/** 等待人机验证通过后自动续跑的操作 */
enum class PendingAuthAction {
    LOGIN,
    REGISTER,
    RESET_PASSWORD,
    SEND_REGISTER_CODE,
    SEND_RESET_CODE
}

/**
 * 认证页 UI 状态（不可变，统一由 [AuthViewModel] 通过 copy 更新）。
 */
data class AuthUiState(
    val mode: AuthMode = AuthMode.LOGIN,
    val username: String = "",
    val email: String = "",
    val emailCode: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val isSubmitting: Boolean = false,
    val isSendingCode: Boolean = false,
    val codeCooldownSeconds: Int = 0,
    val infoMessage: String? = null,
    val errorMessage: String? = null,
    val securityConfig: AuthSecurityConfigOut = AuthSecurityConfigOut(),
    val activeCaptchaScene: String? = null,
    val pendingAction: PendingAuthAction? = null,
    val serverSectionExpanded: Boolean = false,
    val serverUrlInput: String = "",
    val isTestingHealth: Boolean = false,
    val healthMessage: String? = null,
    val healthIsError: Boolean = false,
    val authSucceeded: Boolean = false
) {
    val isVerifyingSubmitCaptcha: Boolean
        get() = activeCaptchaScene != null && (
            pendingAction == PendingAuthAction.LOGIN ||
                pendingAction == PendingAuthAction.REGISTER ||
                pendingAction == PendingAuthAction.RESET_PASSWORD
            )

    val isVerifyingSendCodeCaptcha: Boolean
        get() = activeCaptchaScene != null && (
            pendingAction == PendingAuthAction.SEND_REGISTER_CODE ||
                pendingAction == PendingAuthAction.SEND_RESET_CODE
            )

    val canSubmit: Boolean
        get() = !isSubmitting && activeCaptchaScene == null

    val canSendCode: Boolean
        get() = !isSendingCode && codeCooldownSeconds <= 0 && !isSubmitting && activeCaptchaScene == null
}

/**
 * 认证页 ViewModel：
 * - 登录（用户名或已验证邮箱）
 * - 强制邮箱验证注册（Resend 6 位验证码 + 60 秒冷却倒计时）
 * - 忘记密码（邮箱验证码重置密码）
 * - 预留阿里云 ESA / 验证码 2.0 / Webhook 人机验证自动拉起与令牌透传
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

    private var cooldownJob: Job? = null

    init {
        // 登录页曝光后在后台静默预热连接并拉取安全配置（邮箱验证与 ESA 人机验证策略）
        viewModelScope.launch {
            runCatching { authRepository.checkHealth() }
            authRepository.fetchSecurityConfig().onSuccess { config ->
                _uiState.update { it.copy(securityConfig = config) }
            }
        }
    }

    // ---------------- 表单输入 ----------------

    fun updateUsername(value: String) {
        _uiState.update { it.copy(username = value, errorMessage = null) }
    }

    fun updateEmail(value: String) {
        _uiState.update { it.copy(email = value, errorMessage = null) }
    }

    fun updateEmailCode(value: String) {
        val sanitized = AuthValidators.sanitizeCodeInput(value)
        _uiState.update { it.copy(emailCode = sanitized, errorMessage = null) }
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
                emailCode = "",
                errorMessage = null,
                infoMessage = null,
                authSucceeded = false
            )
        }
    }

    /** 消费一次性登录成功信号，防止重复跳转 */
    fun consumeAuthSuccess() {
        _uiState.update { it.copy(authSucceeded = false) }
    }

    // ---------------- 人机验证回调 ----------------

    fun onCaptchaVerified(token: String) {
        val state = _uiState.value
        val scene = state.activeCaptchaScene
        val action = state.pendingAction
        _uiState.update { it.copy(activeCaptchaScene = null, pendingAction = null) }
        when (action) {
            PendingAuthAction.LOGIN -> executeLogin(captchaToken = token, captchaScene = scene)
            PendingAuthAction.REGISTER -> executeRegister(captchaToken = token, captchaScene = scene)
            PendingAuthAction.RESET_PASSWORD -> executeResetPassword(captchaToken = token, captchaScene = scene)
            PendingAuthAction.SEND_REGISTER_CODE -> executeSendCode(
                purpose = "register",
                captchaToken = token,
                captchaScene = scene
            )
            PendingAuthAction.SEND_RESET_CODE -> executeSendCode(
                purpose = "reset_password",
                captchaToken = token,
                captchaScene = scene
            )
            null -> Unit
        }
    }

    fun dismissCaptchaChallenge() {
        _uiState.update { it.copy(activeCaptchaScene = null, pendingAction = null) }
    }

    fun onCaptchaFailed(message: String) {
        _uiState.update {
            it.copy(
                activeCaptchaScene = null,
                pendingAction = null,
                errorMessage = message.ifBlank {
                    AppStrings.get(R.string.vm_auth_err_captcha_failed, "安全验证未通过，请重试")
                }
            )
        }
    }

    // ---------------- 发送邮箱验证码 ----------------

    fun requestEmailCode() {
        val state = _uiState.value
        if (!state.canSendCode) return

        val email = state.email.trim()
        if (!AuthValidators.isValidEmail(email)) {
            _uiState.update {
                it.copy(
                    errorMessage = AppStrings.get(
                        R.string.vm_auth_err_email_invalid,
                        "请输入有效的电子邮箱地址"
                    )
                )
            }
            return
        }

        val action = if (state.mode == AuthMode.RESET_PASSWORD) {
            PendingAuthAction.SEND_RESET_CODE
        } else {
            PendingAuthAction.SEND_REGISTER_CODE
        }
        val purpose = if (state.mode == AuthMode.RESET_PASSWORD) "reset_password" else "register"

        if (state.securityConfig.captcha.requiresInteractiveChallenge("send_code")) {
            _uiState.update {
                it.copy(
                    activeCaptchaScene = "send_code",
                    pendingAction = action,
                    errorMessage = null
                )
            }
            return
        }

        executeSendCode(purpose = purpose, captchaToken = null, captchaScene = null)
    }

    private fun executeSendCode(
        purpose: String,
        captchaToken: String?,
        captchaScene: String?
    ) {
        val email = _uiState.value.email.trim()
        _uiState.update { it.copy(isSendingCode = true, errorMessage = null) }

        viewModelScope.launch {
            authRepository.sendEmailCode(
                purpose = purpose,
                email = email,
                captchaToken = captchaToken,
                captchaScene = captchaScene
            ).onSuccess { resp ->
                val cooldown = resp.cooldownSeconds.coerceAtLeast(10)
                startCooldown(cooldown)
                val target = resp.maskedEmail.ifBlank { AuthValidators.maskEmail(email) }
                _uiState.update {
                    it.copy(
                        isSendingCode = false,
                        errorMessage = null,
                        infoMessage = AppStrings.get(
                            R.string.vm_auth_msg_code_sent_10m_fmt,
                            "验证码已发送至 %1\$s，请在 10 分钟内查收邮件（如长时间未收到验证码，请检查垃圾箱）",
                            target
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSendingCode = false,
                        errorMessage = err.message
                            ?: AppStrings.get(R.string.vm_auth_err_send_code, "验证码发送失败，请稍后重试")
                    )
                }
            }
        }
    }

    private fun startCooldown(seconds: Int) {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            for (remaining in seconds downTo 1) {
                _uiState.update { it.copy(codeCooldownSeconds = remaining) }
                delay(1000L)
            }
            _uiState.update { it.copy(codeCooldownSeconds = 0) }
        }
    }

    // ---------------- 登录 / 注册 / 忘记密码提交 ----------------

    fun submit() {
        val state = _uiState.value
        if (state.isSubmitting) return

        when (state.mode) {
            AuthMode.LOGIN -> {
                val err = validateLogin(state.username.trim(), state.password)
                if (err != null) {
                    _uiState.update { it.copy(errorMessage = err) }
                    return
                }
                if (state.securityConfig.captcha.requiresInteractiveChallenge("login")) {
                    _uiState.update {
                        it.copy(
                            activeCaptchaScene = "login",
                            pendingAction = PendingAuthAction.LOGIN,
                            errorMessage = null
                        )
                    }
                    return
                }
                executeLogin(captchaToken = null, captchaScene = null)
            }

            AuthMode.REGISTER -> {
                val err = validateRegister(
                    username = state.username.trim(),
                    email = state.email.trim(),
                    emailCode = state.emailCode.trim(),
                    password = state.password
                )
                if (err != null) {
                    _uiState.update { it.copy(errorMessage = err) }
                    return
                }
                if (state.securityConfig.captcha.requiresInteractiveChallenge("register")) {
                    _uiState.update {
                        it.copy(
                            activeCaptchaScene = "register",
                            pendingAction = PendingAuthAction.REGISTER,
                            errorMessage = null
                        )
                    }
                    return
                }
                executeRegister(captchaToken = null, captchaScene = null)
            }

            AuthMode.RESET_PASSWORD -> {
                val err = validateResetPassword(
                    email = state.email.trim(),
                    emailCode = state.emailCode.trim(),
                    newPassword = state.password
                )
                if (err != null) {
                    _uiState.update { it.copy(errorMessage = err) }
                    return
                }
                if (state.securityConfig.captcha.requiresInteractiveChallenge("reset_password")) {
                    _uiState.update {
                        it.copy(
                            activeCaptchaScene = "reset_password",
                            pendingAction = PendingAuthAction.RESET_PASSWORD,
                            errorMessage = null
                        )
                    }
                    return
                }
                executeResetPassword(captchaToken = null, captchaScene = null)
            }
        }
    }

    private fun executeLogin(captchaToken: String?, captchaScene: String?) {
        val state = _uiState.value
        _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            authRepository.login(
                username = state.username.trim(),
                password = state.password,
                captchaToken = captchaToken,
                captchaScene = captchaScene
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = null,
                        authSucceeded = true
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = error.message
                            ?: AppStrings.get(R.string.vm_auth_err_login, "登录失败，请稍后重试")
                    )
                }
            }
        }
    }

    private fun executeRegister(captchaToken: String?, captchaScene: String?) {
        val state = _uiState.value
        _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            authRepository.register(
                username = state.username.trim(),
                password = state.password,
                email = state.email.trim(),
                emailCode = state.emailCode.trim(),
                captchaToken = captchaToken,
                captchaScene = captchaScene
            ).onSuccess {
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = null,
                        authSucceeded = true
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = error.message
                            ?: AppStrings.get(R.string.vm_auth_err_register, "注册失败，请稍后重试")
                    )
                }
            }
        }
    }

    private fun executeResetPassword(captchaToken: String?, captchaScene: String?) {
        val state = _uiState.value
        val resetEmail = state.email.trim()
        _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            authRepository.resetPassword(
                email = resetEmail,
                emailCode = state.emailCode.trim(),
                newPassword = state.password,
                captchaToken = captchaToken,
                captchaScene = captchaScene
            ).onSuccess { resp ->
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        mode = AuthMode.LOGIN,
                        username = resetEmail,
                        password = "",
                        emailCode = "",
                        errorMessage = null,
                        infoMessage = resp.message.ifBlank {
                            AppStrings.get(R.string.vm_auth_msg_password_reset, "密码已重置，请使用新密码登录")
                        }
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        errorMessage = error.message
                            ?: AppStrings.get(R.string.vm_auth_err_reset_password, "重置密码失败，请稍后重试")
                    )
                }
            }
        }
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
                healthMessage = AppStrings.get(
                    R.string.vm_auth_msg_server_default_fmt,
                    "已恢复内置默认地址：%1\$s",
                    defaultUrl
                )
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
                    healthMessage = AppStrings.get(
                        R.string.vm_auth_err_server_format_fmt,
                        "服务器地址格式有误：%1\$s",
                        failure.message
                            ?: AppStrings.get(R.string.vm_auth_err_check_retry, "请检查后重试")
                    )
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
                            healthMessage = AppStrings.get(
                                R.string.vm_auth_msg_health_ok_fmt,
                                "连接成功！status=%1\$s，version=%2\$s",
                                health.status,
                                health.version
                            )
                        )
                    }
                    authRepository.fetchSecurityConfig().onSuccess { config ->
                        _uiState.update { it.copy(securityConfig = config) }
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isTestingHealth = false,
                            healthIsError = true,
                            healthMessage = error.message
                                ?: AppStrings.get(R.string.vm_auth_err_health_fail, "连接失败，请检查后端地址与网络")
                        )
                    }
                }
        }
    }

    // ---------------- 本地表单校验 ----------------

    private fun validateLogin(identifier: String, password: String): String? = when {
        identifier.length < 3 ->
            AppStrings.get(R.string.vm_auth_val_identifier_short, "请输入用户名或已验证邮箱")
        identifier.length > 254 ->
            AppStrings.get(R.string.vm_auth_val_identifier_long, "账号长度过长")
        password.length < 6 ->
            AppStrings.get(R.string.vm_auth_val_pwd_short, "密码长度至少为 6 位")
        password.length > 128 ->
            AppStrings.get(R.string.vm_auth_val_pwd_long, "密码长度不能超过 128 位")
        else -> null
    }

    private fun validateRegister(
        username: String,
        email: String,
        emailCode: String,
        password: String
    ): String? = when {
        username.length < 3 ->
            AppStrings.get(R.string.vm_auth_val_username_short, "用户名至少 3 个字符")
        username.length > 32 ->
            AppStrings.get(R.string.vm_auth_val_username_long, "用户名不能超过 32 个字符")
        '@' in username ->
            AppStrings.get(R.string.vm_auth_val_username_at, "用户名不能包含 @ 符号")
        !AuthValidators.isValidEmail(email) ->
            AppStrings.get(R.string.vm_auth_err_email_invalid, "请输入有效的电子邮箱地址")
        !AuthValidators.isValidSixDigitCode(emailCode) ->
            AppStrings.get(R.string.vm_auth_val_code_six, "请输入 6 位数字邮箱验证码")
        password.length < 6 ->
            AppStrings.get(R.string.vm_auth_val_pwd_short, "密码长度至少为 6 位")
        password.length > 128 ->
            AppStrings.get(R.string.vm_auth_val_pwd_long, "密码长度不能超过 128 位")
        else -> null
    }

    private fun validateResetPassword(
        email: String,
        emailCode: String,
        newPassword: String
    ): String? = when {
        !AuthValidators.isValidEmail(email) ->
            AppStrings.get(R.string.vm_auth_val_reset_email, "请输入账号绑定的电子邮箱")
        !AuthValidators.isValidSixDigitCode(emailCode) ->
            AppStrings.get(R.string.vm_auth_val_code_six, "请输入 6 位数字邮箱验证码")
        newPassword.length < 6 ->
            AppStrings.get(R.string.vm_auth_val_new_pwd_short, "新密码长度至少为 6 位")
        newPassword.length > 128 ->
            AppStrings.get(R.string.vm_auth_val_new_pwd_long, "新密码长度不能超过 128 位")
        else -> null
    }

    companion object {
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
