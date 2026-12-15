package com.campusledger.app.ui.auth

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.campusledger.app.data.remote.dto.CaptchaPublicConfigOut
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerOutlineButton
import com.campusledger.app.ui.components.LedgerSheetPickerHeader
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme

/**
 * WebView JS 桥接对象：供阿里云 ESA / 验证码 2.0 网页回调验证结果。
 *
 * 网页端调用方式：
 * - `window.CampusLedgerCaptcha.onSuccess(captchaVerifyParam)`
 * - `window.CampusLedgerCaptcha.onFail("失败原因")`
 * - `window.CampusLedgerCaptcha.onCancel()`
 *
 * 已在 `proguard-rules.pro` 显式保留 `@JavascriptInterface` 方法，防 R8 混淆裁剪。
 */
class CaptchaJsBridge(
    private val onToken: (String) -> Unit,
    private val onFail: (String) -> Unit,
    private val onCancel: () -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onSuccess(token: String?) {
        val cleaned = token?.trim().orEmpty()
        mainHandler.post {
            if (cleaned.isNotEmpty()) {
                onToken(cleaned)
            } else {
                onFail("验证凭证为空，请重试")
            }
        }
    }

    @JavascriptInterface
    fun onFail(reason: String?) {
        val message = reason?.trim().orEmpty().ifEmpty { "人机验证未通过，请重试" }
        mainHandler.post { onFail(message) }
    }

    @JavascriptInterface
    fun onCancel() {
        mainHandler.post { onCancel() }
    }
}

/**
 * 极简风格的人机安全验证底部弹层（预留接入阿里云 ESA / 阿里云验证码 2.0 / 自定义 Webhook 验证页）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CaptchaChallengeSheet(
    config: CaptchaPublicConfigOut,
    scene: String,
    onSuccess: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val challengeUrl = remember(config, scene) {
        AuthValidators.buildCaptchaChallengeUrl(config, scene)
    }
    var isPageLoading by remember(challengeUrl) { mutableStateOf(challengeUrl != null) }
    var loadError by remember(challengeUrl) { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.sheet,
        shape = LedgerShapes.sheetTop,
        scrimColor = colors.scrim
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = LedgerSpacing.s20)
                .padding(bottom = LedgerSpacing.s24),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
        ) {
            LedgerSheetPickerHeader(title = "安全验证", onClose = onDismiss)

            Text(
                text = "为保护账号免受批量撞库和恶意轰炸，请先完成人机安全验证。",
                style = LedgerTheme.typography.bodySmall,
                color = colors.textSecondary
            )

            if (challengeUrl == null) {
                LedgerBanner(
                    title = "服务端已开启人机验证，但尚未配置验证页地址（CAPTCHA_VERIFY_PAGE_URL）",
                    tone = BannerTone.Warning
                )
                LedgerOutlineButton(
                    text = "知道了",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                loadError?.let { err ->
                    LedgerBanner(title = err, tone = BannerTone.Danger)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(LedgerShapes.md)
                        .background(colors.canvas)
                        .border(0.5.dp, colors.hairline, LedgerShapes.md),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                addJavascriptInterface(
                                    CaptchaJsBridge(
                                        onToken = onSuccess,
                                        onFail = { msg -> loadError = msg },
                                        onCancel = onDismiss
                                    ),
                                    "CampusLedgerCaptcha"
                                )
                                webViewClient = object : WebViewClient() {
                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isPageLoading = false
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        if (request?.isForMainFrame == true) {
                                            isPageLoading = false
                                            loadError = "验证页加载失败，请检查网络连接后重试"
                                        }
                                    }
                                }
                                loadUrl(challengeUrl)
                            }
                        }
                    )

                    if (isPageLoading) {
                        CircularProgressIndicator(color = colors.brand)
                    }
                }
            }
        }
    }
}
