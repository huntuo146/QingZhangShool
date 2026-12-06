package com.campusledger.app.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.BuildConfig
import com.campusledger.app.R

/**
 * 登录 / 注册页：清爽校园 Material 3 视觉。
 *
 * 全部使用 Compose BOM 2024.10.01 中的稳定 API（TabRow / Tab / OutlinedTextField /
 * Card / Button），不需要 ExperimentalMaterial3Api。
 */
@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    onAuthSuccess: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    LaunchedEffect(uiState.authSucceeded) {
        if (uiState.authSucceeded) {
            viewModel.consumeAuthSuccess()
            onAuthSuccess()
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BrandHeader()

            TabRow(
                selectedTabIndex = if (uiState.mode == AuthMode.LOGIN) 0 else 1,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Tab(
                    selected = uiState.mode == AuthMode.LOGIN,
                    onClick = { viewModel.switchMode(AuthMode.LOGIN) },
                    text = { Text("登录") }
                )
                Tab(
                    selected = uiState.mode == AuthMode.REGISTER,
                    onClick = { viewModel.switchMode(AuthMode.REGISTER) },
                    text = { Text("注册") }
                )
            }

            OutlinedTextField(
                value = uiState.username,
                onValueChange = viewModel::updateUsername,
                label = { Text("用户名") },
                placeholder = { Text("3–32 个字符") },
                singleLine = true,
                enabled = !uiState.isSubmitting,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = uiState.password,
                onValueChange = viewModel::updatePassword,
                label = { Text("密码") },
                placeholder = { Text("6–128 个字符") },
                singleLine = true,
                enabled = !uiState.isSubmitting,
                visualTransformation = if (uiState.passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = viewModel::togglePasswordVisible) {
                        Icon(
                            imageVector = if (uiState.passwordVisible) {
                                Icons.Filled.VisibilityOff
                            } else {
                                Icons.Filled.Visibility
                            },
                            contentDescription = if (uiState.passwordVisible) "隐藏密码" else "显示密码"
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        focusManager.clearFocus()
                        viewModel.submit()
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            )

            uiState.errorMessage?.let { message ->
                InfoBanner(
                    message = message,
                    isError = true
                )
            }

            Button(
                onClick = {
                    focusManager.clearFocus()
                    viewModel.submit()
                },
                enabled = uiState.canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (uiState.isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
                Text(
                    text = when {
                        uiState.isSubmitting && uiState.mode == AuthMode.LOGIN -> "登录中…"
                        uiState.isSubmitting -> "注册中…"
                        uiState.mode == AuthMode.LOGIN -> "登录"
                        else -> "注册并登录"
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }

            ServerConfigSection(viewModel = viewModel, uiState = uiState)

            Text(
                text = if (BuildConfig.HAS_PRESET_SERVER_URL) {
                    "已内置服务器地址，直接注册或登录即可使用；如需切换自定义后端可展开上方设置。"
                } else {
                    "首次使用建议先展开「配置服务器地址」测试连通性：模拟器填 http://10.0.2.2:8000/，" +
                        "真机填电脑局域网 IP 或部署域名。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun BrandHeader() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_app_icon),
            contentDescription = "轻账校园图标",
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
        )
        Text(
            text = "轻账校园 CampusLedger",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "懂大学生的 AI 记账与宿舍分账助手",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ServerConfigSection(
    viewModel: AuthViewModel,
    uiState: AuthUiState
) {
    val focusManager = LocalFocusManager.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.toggleServerSection() }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (BuildConfig.HAS_PRESET_SERVER_URL) {
                        "高级：服务器地址设置（已预置）"
                    } else {
                        "配置服务器地址"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (uiState.serverSectionExpanded) {
                        Icons.Filled.KeyboardArrowUp
                    } else {
                        Icons.Filled.KeyboardArrowDown
                    },
                    contentDescription = if (uiState.serverSectionExpanded) "收起" else "展开",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (uiState.serverSectionExpanded) {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = uiState.serverUrlInput,
                        onValueChange = viewModel::updateServerUrlInput,
                        label = { Text("后端地址（以 / 结尾）") },
                        placeholder = { Text(BuildConfig.DEFAULT_API_BASE_URL) },
                        singleLine = true,
                        enabled = !uiState.isTestingHealth,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.saveAndTestServer()
                        },
                        enabled = !uiState.isTestingHealth,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (uiState.isTestingHealth) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                        Text(
                            text = if (uiState.isTestingHealth) "正在测试…" else "保存并测试连接"
                        )
                    }

                    if (uiState.serverUrlInput.trim() != BuildConfig.DEFAULT_API_BASE_URL) {
                        OutlinedButton(
                            onClick = {
                                focusManager.clearFocus()
                                viewModel.resetServerToDefault()
                            },
                            enabled = !uiState.isTestingHealth,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("恢复内置默认地址")
                        }
                    }

                    uiState.healthMessage?.let { message ->
                        InfoBanner(message = message, isError = uiState.healthIsError)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoBanner(message: String, isError: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (isError) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        contentColor = if (isError) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        }
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        )
    }
}
