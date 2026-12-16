package com.campusledger.app.ui.auth

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.campusledger.app.R
import com.campusledger.app.data.remote.dto.CaptchaPublicConfigOut
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerOutlineButton
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme

/**
 * WebView JS 桥接对象：供阿里云 ESA / 验证码 2.0 网页回调验证结果。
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
 * 专为拼图/滑块验证定制的 WebView：
 * 在任意触摸手势期间强制禁止父容器拦截，并关闭过度滚动与滚动条，
 * 彻底避免拖动拼图滑块时带动外层弹窗或页面滑动。
 */
private class NonInterceptedCaptchaWebView(context: Context) : WebView(context) {
    init {
        overScrollMode = View.OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        setBackgroundColor(Color.WHITE)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?): Boolean {
        when (event?.actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_MOVE -> parent?.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return super.onTouchEvent(event)
    }
}

/**
 * 原生内嵌质感的人机安全验证居中弹窗：
 * - 不使用可下拉拖拽关闭的 ModalBottomSheet，彻底消除手势冲突
 * - 拼图场景配合后端 `captcha.html` 的 `mode: "embed"` 无缝内嵌，无双层灰遮罩套娃
 * - 无痕场景配合 `mode: "popup"` 自动静默校验
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CaptchaChallengeSheet(
    config: CaptchaPublicConfigOut,
    scene: String,
    onSuccess: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    val challengeUrl = remember(config, scene) {
        AuthValidators.buildCaptchaChallengeUrl(config, scene)
    }
    var isPageLoading by remember(challengeUrl) { mutableStateOf(challengeUrl != null) }
    var loadError by remember(challengeUrl) { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            dismissOnBackPress = true
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = LedgerShapes.lg,
            color = colors.sheet,
            tonalElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // 极简顶栏：真实 App Logo + 标题 + 关闭按钮
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_brand_logo),
                        contentDescription = "轻账校园",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .border(0.5.dp, colors.hairline, RoundedCornerShape(7.dp))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "安全验证",
                            style = LedgerTheme.typography.barTitle,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "完成人机验证后自动继续操作",
                            style = LedgerTheme.typography.caption,
                            color = colors.textTertiary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                LedgerHairlineDivider()

                if (challengeUrl == null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                    ) {
                        LedgerBanner(
                            title = "服务端已开启人机验证，但尚未配置验证页地址（CAPTCHA_VERIFY_PAGE_URL）",
                            tone = BannerTone.Warning
                        )
                        LedgerOutlineButton(
                            text = "知道了",
                            onClick = onDismiss,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    loadError?.let { err ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            LedgerBanner(title = err, tone = BannerTone.Danger)
                        }
                    }

                    // 固定高度的内嵌验证舞台：留足拼图 + 滑轨 + 错误提示空间，手势完全由 WebView 独占
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(356.dp)
                            .background(androidx.compose.ui.graphics.Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                NonInterceptedCaptchaWebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.setSupportZoom(false)
                                    settings.builtInZoomControls = false
                                    settings.displayZoomControls = false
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
}
