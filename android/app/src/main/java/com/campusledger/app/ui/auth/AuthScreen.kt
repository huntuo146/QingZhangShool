package com.campusledger.app.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.R
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.InlineFieldActionButton
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.theme.LedgerTheme

/**
 * 极简登录 / 邮箱验证注册 / 忘记密码页（严格对齐 Spec 4.1 与 Claude 克制单栏设计规范）：
 * - 画布直排单栏左对齐（左右 24dp 边距），留白呼吸、无冗余卡片堆叠
 * - 56dp 圆角品牌应用图标 + 大标题 + 克制 Slogan
 * - 全宽 Segmented（登录 | 注册）+ 静态顶部标签填充式输入框 + 内嵌 60s 验证码倒计时 + 52dp 主按钮
 * - 预留 ESA / 阿里云验证码 2.0 内置 WebView 弹层
 */
@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    LaunchedEffect(uiState.authSucceeded) {
        if (uiState.authSucceeded) {
            viewModel.consumeAuthSuccess()
            onAuthSuccess()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Spacer(modifier = Modifier.height(52.dp))

        CampusLedgerLogoMark()

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = if (uiState.mode == AuthMode.RESET_PASSWORD) "重置登录密码" else "轻账校园",
            style = LedgerTheme.typography.pageTitle,
            color = colors.textPrimary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = when (uiState.mode) {
                AuthMode.RESET_PASSWORD -> "通过账号绑定的验证邮箱接收验证码并设置新密码"
                AuthMode.REGISTER -> "完成邮箱验证，开启清晰克制的校园记账"
                AuthMode.LOGIN -> "每一笔都清楚，月底不慌"
            },
            style = LedgerTheme.typography.body,
            color = colors.textSecondary
        )

        Spacer(modifier = Modifier.height(32.dp))

        if (uiState.mode == AuthMode.RESET_PASSWORD) {
            Text(
                text = "← 返回登录",
                style = LedgerTheme.typography.label,
                color = colors.brand,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = !uiState.isSubmitting) {
                        viewModel.switchMode(AuthMode.LOGIN)
                    }
                    .padding(vertical = 4.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
        } else {
            SegmentedControl(
                options = listOf(AuthMode.LOGIN to "登录", AuthMode.REGISTER to "注册"),
                selected = uiState.mode,
                onSelect = viewModel::switchMode,
                height = 40.dp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(24.dp))
        }

        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (uiState.mode) {
                AuthMode.LOGIN -> {
                    LedgerTextField(
                        value = uiState.username,
                        onValueChange = viewModel::updateUsername,
                        label = "用户名或邮箱",
                        placeholder = "请输入用户名或已验证邮箱",
                        enabled = !uiState.isSubmitting,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        )
                    )

                    LedgerTextField(
                        value = uiState.password,
                        onValueChange = viewModel::updatePassword,
                        label = "密码",
                        placeholder = "请输入密码",
                        isPassword = true,
                        passwordVisible = uiState.passwordVisible,
                        onTogglePasswordVisible = viewModel::togglePasswordVisible,
                        enabled = !uiState.isSubmitting,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                viewModel.submit()
                            }
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "忘记密码？",
                            style = LedgerTheme.typography.caption,
                            color = colors.brand,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = !uiState.isSubmitting) {
                                    viewModel.switchMode(AuthMode.RESET_PASSWORD)
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }

                AuthMode.REGISTER -> {
                    LedgerTextField(
                        value = uiState.username,
                        onValueChange = viewModel::updateUsername,
                        label = "用户名",
                        placeholder = "请输入用户名",
                        helperText = "3–32 个字符，不能包含 @",
                        enabled = !uiState.isSubmitting,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        )
                    )

                    LedgerTextField(
                        value = uiState.email,
                        onValueChange = viewModel::updateEmail,
                        label = "电子邮箱",
                        placeholder = "用于接收验证码与找回密码",
                        enabled = !uiState.isSubmitting,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        )
                    )

                    EmailCodeField(
                        code = uiState.emailCode,
                        onCodeChange = viewModel::updateEmailCode,
                        canSend = uiState.canSendCode,
                        isSending = uiState.isSendingCode || uiState.isVerifyingSendCodeCaptcha,
                        cooldownSeconds = uiState.codeCooldownSeconds,
                        enabled = !uiState.isSubmitting && !uiState.isVerifyingSubmitCaptcha,
                        onSendClick = viewModel::requestEmailCode,
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    )

                    LedgerTextField(
                        value = uiState.password,
                        onValueChange = viewModel::updatePassword,
                        label = "密码",
                        placeholder = "请设置登录密码",
                        helperText = "至少 6 位字符",
                        isPassword = true,
                        passwordVisible = uiState.passwordVisible,
                        onTogglePasswordVisible = viewModel::togglePasswordVisible,
                        enabled = !uiState.isSubmitting,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                viewModel.submit()
                            }
                        )
                    )
                }

                AuthMode.RESET_PASSWORD -> {
                    LedgerTextField(
                        value = uiState.email,
                        onValueChange = viewModel::updateEmail,
                        label = "绑定邮箱",
                        placeholder = "请输入注册或绑定的电子邮箱",
                        enabled = !uiState.isSubmitting,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                        )
                    )

                    EmailCodeField(
                        code = uiState.emailCode,
                        onCodeChange = viewModel::updateEmailCode,
                        canSend = uiState.canSendCode,
                        isSending = uiState.isSendingCode || uiState.isVerifyingSendCodeCaptcha,
                        cooldownSeconds = uiState.codeCooldownSeconds,
                        enabled = !uiState.isSubmitting && !uiState.isVerifyingSubmitCaptcha,
                        onSendClick = viewModel::requestEmailCode,
                        onNext = { focusManager.moveFocus(FocusDirection.Down) }
                    )

                    LedgerTextField(
                        value = uiState.password,
                        onValueChange = viewModel::updatePassword,
                        label = "新密码",
                        placeholder = "请设置新登录密码",
                        helperText = "至少 6 位字符",
                        isPassword = true,
                        passwordVisible = uiState.passwordVisible,
                        onTogglePasswordVisible = viewModel::togglePasswordVisible,
                        enabled = !uiState.isSubmitting,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                viewModel.submit()
                            }
                        )
                    )
                }
            }
        }

        uiState.infoMessage?.let { message ->
            Spacer(modifier = Modifier.height(14.dp))
            LedgerBanner(title = message, tone = BannerTone.Info)
        }

        uiState.errorMessage?.let { message ->
            Spacer(modifier = Modifier.height(14.dp))
            LedgerBanner(title = message, tone = BannerTone.Danger)
        }

        Spacer(modifier = Modifier.height(24.dp))

        LedgerPrimaryButton(
            text = when (uiState.mode) {
                AuthMode.LOGIN -> "登录"
                AuthMode.REGISTER -> "验证并注册"
                AuthMode.RESET_PASSWORD -> "重置密码"
            },
            loading = uiState.isSubmitting || uiState.isVerifyingSubmitCaptcha,
            enabled = uiState.canSubmit,
            height = 52.dp,
            onClick = {
                focusManager.clearFocus()
                viewModel.submit()
            },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(32.dp))
    }

    // 无感优先、异常再弹窗的阿里云 ESA 人机验证
    uiState.activeCaptchaScene?.let { scene ->
        CaptchaChallengeSheet(
            config = uiState.securityConfig.captcha,
            scene = scene,
            onSuccess = viewModel::onCaptchaVerified,
            onDismiss = viewModel::dismissCaptchaChallenge,
            onError = viewModel::onCaptchaFailed
        )
    }
}

/** 极简内嵌式 6 位邮箱验证码输入框（右侧直接挂载发送/倒计时文字按钮，不破坏单栏视觉节奏） */
@Composable
private fun EmailCodeField(
    code: String,
    onCodeChange: (String) -> Unit,
    canSend: Boolean,
    isSending: Boolean,
    cooldownSeconds: Int,
    enabled: Boolean,
    onSendClick: () -> Unit,
    onNext: () -> Unit
) {
    val colors = LedgerTheme.colors
    LedgerTextField(
        value = code,
        onValueChange = onCodeChange,
        label = "邮箱验证码",
        placeholder = "请输入 6 位数字验证码",
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next
        ),
        keyboardActions = KeyboardActions(onNext = { onNext() }),
        trailing = {
            val label = when {
                isSending -> "发送中…"
                cooldownSeconds > 0 -> "${cooldownSeconds}s"
                else -> "获取验证码"
            }
            InlineFieldActionButton(
                text = label,
                enabled = canSend,
                onClick = onSendClick
            )
        }
    )
}

/** 品牌应用图标（56dp 圆角方块，与桌面自适应图标保持视觉统一） */
@Composable
private fun CampusLedgerLogoMark() {
    val colors = LedgerTheme.colors
    Image(
        painter = painterResource(id = R.drawable.ic_brand_logo),
        contentDescription = "轻账校园应用图标",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(0.5.dp, colors.hairline, RoundedCornerShape(16.dp))
    )
}
