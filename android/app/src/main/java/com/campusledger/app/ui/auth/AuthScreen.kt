package com.campusledger.app.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.R
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.InlineFieldActionButton
import com.campusledger.app.ui.components.LanguageQuickPill
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardContent
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.theme.LedgerSpacing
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
    modifier: Modifier = Modifier,
    onChangeLanguage: (() -> Unit)? = null
) {
    val colors = LedgerTheme.colors
    val layout = LedgerTheme.layout
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    LaunchedEffect(uiState.authSucceeded) {
        if (uiState.authSucceeded) {
            viewModel.consumeAuthSuccess()
            onAuthSuccess()
        }
    }

    val formContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start
        ) {
            if (!layout.useTwoPane) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    CampusLedgerLogoMark()
                    if (onChangeLanguage != null) {
                        LanguageQuickPill(
                            languageTag = LedgerTheme.languageTag,
                            onClick = onChangeLanguage
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = if (uiState.mode == AuthMode.RESET_PASSWORD) {
                        stringResource(R.string.auth_tab_reset)
                    } else {
                        stringResource(R.string.app_name)
                    },
                    style = LedgerTheme.typography.pageTitle,
                    color = colors.textPrimary
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = stringResource(R.string.app_slogan),
                    style = LedgerTheme.typography.body,
                    color = colors.textSecondary
                )

                Spacer(modifier = Modifier.height(28.dp))
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when (uiState.mode) {
                            AuthMode.RESET_PASSWORD -> stringResource(R.string.auth_tab_reset)
                            AuthMode.REGISTER -> stringResource(R.string.auth_tab_register)
                            AuthMode.LOGIN -> stringResource(R.string.auth_tab_login)
                        },
                        style = LedgerTheme.typography.sectionTitle,
                        color = colors.textPrimary
                    )
                    if (onChangeLanguage != null) {
                        LanguageQuickPill(
                            languageTag = LedgerTheme.languageTag,
                            onClick = onChangeLanguage
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.app_slogan),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(20.dp))
            }

            if (uiState.mode == AuthMode.RESET_PASSWORD) {
                Text(
                    text = "← ${stringResource(R.string.auth_back_to_login)}",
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
                    options = listOf(
                        AuthMode.LOGIN to stringResource(R.string.auth_tab_login),
                        AuthMode.REGISTER to stringResource(R.string.auth_tab_register)
                    ),
                    selected = uiState.mode,
                    onSelect = viewModel::switchMode,
                    height = 40.dp,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(22.dp))
            }

            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (uiState.mode) {
                    AuthMode.LOGIN -> {
                        LedgerTextField(
                            value = uiState.username,
                            onValueChange = viewModel::updateUsername,
                            label = stringResource(R.string.auth_username_label),
                            placeholder = stringResource(R.string.auth_username_hint),
                            enabled = !uiState.isSubmitting,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            )
                        )

                        LedgerTextField(
                            value = uiState.password,
                            onValueChange = viewModel::updatePassword,
                            label = stringResource(R.string.auth_password_label),
                            placeholder = stringResource(R.string.auth_password_hint),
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
                                text = stringResource(R.string.auth_forgot_password),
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
                            label = stringResource(R.string.auth_username_label),
                            placeholder = stringResource(R.string.auth_username_hint),
                            enabled = !uiState.isSubmitting,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            )
                        )

                        LedgerTextField(
                            value = uiState.email,
                            onValueChange = viewModel::updateEmail,
                            label = stringResource(R.string.auth_email_label),
                            placeholder = stringResource(R.string.auth_email_hint),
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
                            label = stringResource(R.string.auth_password_label),
                            placeholder = stringResource(R.string.auth_password_hint),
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
                            label = stringResource(R.string.auth_email_label),
                            placeholder = stringResource(R.string.auth_email_hint),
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
                            label = stringResource(R.string.auth_new_password_label),
                            placeholder = stringResource(R.string.auth_password_hint),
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
                    AuthMode.LOGIN -> stringResource(R.string.auth_btn_login)
                    AuthMode.REGISTER -> stringResource(R.string.auth_btn_register)
                    AuthMode.RESET_PASSWORD -> stringResource(R.string.auth_btn_reset)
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
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = if (layout.isTablet) 32.dp else 24.dp,
                vertical = if (layout.isTablet) 32.dp else 0.dp
            ),
        contentAlignment = if (layout.isTablet) Alignment.Center else Alignment.TopStart
    ) {
        when {
            layout.useTwoPane -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 920.dp),
                    horizontalArrangement = Arrangement.spacedBy(44.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AuthTabletBrandPane(modifier = Modifier.weight(0.95f))
                    LedgerCardContent(
                        modifier = Modifier.weight(1.05f),
                        contentPadding = PaddingValues(28.dp)
                    ) {
                        formContent()
                    }
                }
            }

            layout.isTablet -> {
                LedgerCardContent(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 480.dp),
                    contentPadding = PaddingValues(28.dp)
                ) {
                    formContent()
                }
            }

            else -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(52.dp))
                    formContent()
                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
        }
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
private fun AuthTabletBrandPane(modifier: Modifier = Modifier) {
    val colors = LedgerTheme.colors
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s20)
    ) {
        CampusLedgerLogoMark()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.app_name),
                style = LedgerTheme.typography.pageTitle,
                color = colors.textPrimary
            )
            Text(
                text = stringResource(R.string.app_slogan),
                style = LedgerTheme.typography.body,
                color = colors.textSecondary
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AuthFeatureHintRow(
                icon = Icons.Rounded.ReceiptLong,
                title = stringResource(R.string.auth_feat_import_title),
                subtitle = stringResource(R.string.auth_feat_import_sub)
            )
            AuthFeatureHintRow(
                icon = Icons.Rounded.Groups,
                title = stringResource(R.string.auth_feat_split_title),
                subtitle = stringResource(R.string.auth_feat_split_sub)
            )
            AuthFeatureHintRow(
                icon = Icons.Rounded.AutoAwesome,
                title = stringResource(R.string.auth_feat_ai_title),
                subtitle = stringResource(R.string.auth_feat_ai_sub)
            )
        }
    }
}

@Composable
private fun AuthFeatureHintRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    val colors = LedgerTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.brandContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.brand,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = LedgerTheme.typography.listTitle,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                style = LedgerTheme.typography.caption,
                color = colors.textSecondary
            )
        }
    }
}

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
        label = stringResource(R.string.auth_code_label),
        placeholder = stringResource(R.string.auth_code_hint),
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next
        ),
        keyboardActions = KeyboardActions(onNext = { onNext() }),
        trailing = {
            val label = when {
                isSending -> stringResource(R.string.loading)
                cooldownSeconds > 0 -> stringResource(R.string.auth_resend_cooldown_fmt, cooldownSeconds)
                else -> stringResource(R.string.auth_send_code)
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
        contentDescription = stringResource(R.string.app_name),
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(0.5.dp, colors.hairline, RoundedCornerShape(16.dp))
    )
}
