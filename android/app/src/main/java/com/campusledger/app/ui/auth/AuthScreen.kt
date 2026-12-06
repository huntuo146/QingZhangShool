package com.campusledger.app.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.R
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.theme.LedgerTheme

/**
 * 2.0 极简登录 / 注册页（Spec 4.1）：
 * - 画布直排单栏左对齐（左右 24dp 边距），无卡片包裹、无调试/服务器入口
 * - 56dp 圆角品牌应用图标 + 大标题 + 克制 Slogan
 * - 全宽 Segmented（登录 | 注册）+ 静态顶部标签填充式输入框 + 52dp 主按钮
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
        Spacer(modifier = Modifier.height(60.dp))

        CampusLedgerLogoMark()

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "轻账校园",
            style = LedgerTheme.typography.pageTitle,
            color = colors.textPrimary
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "每一笔都清楚，月底不慌",
            style = LedgerTheme.typography.body,
            color = colors.textSecondary
        )

        Spacer(modifier = Modifier.height(36.dp))

        SegmentedControl(
            options = listOf(AuthMode.LOGIN to "登录", AuthMode.REGISTER to "注册"),
            selected = uiState.mode,
            onSelect = viewModel::switchMode,
            height = 40.dp,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(24.dp))

        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LedgerTextField(
                value = uiState.username,
                onValueChange = viewModel::updateUsername,
                label = "用户名",
                placeholder = "请输入用户名",
                helperText = if (uiState.mode == AuthMode.REGISTER) "3–32 个字符" else null,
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
                helperText = if (uiState.mode == AuthMode.REGISTER) "至少 6 位字符" else null,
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

        uiState.errorMessage?.let { message ->
            Spacer(modifier = Modifier.height(14.dp))
            LedgerBanner(title = message, tone = BannerTone.Danger)
        }

        Spacer(modifier = Modifier.height(24.dp))

        LedgerPrimaryButton(
            text = if (uiState.mode == AuthMode.LOGIN) "登录" else "注册并登录",
            loading = uiState.isSubmitting,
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
