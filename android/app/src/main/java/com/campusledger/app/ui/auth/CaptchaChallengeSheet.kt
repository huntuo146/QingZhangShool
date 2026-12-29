package com.campusledger.app.ui.auth

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.campusledger.app.core.AppStrings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.campusledger.app.R
import com.campusledger.app.data.remote.dto.CaptchaPublicConfigOut
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerTheme

/**
 * WebView JS 桥接对象：供阿里云 ESA / 验证码 2.0 网页回调无感结果与二次交互通知。
 *
 * 已在 `proguard-rules.pro` 显式保留 `@JavascriptInterface` 方法，防 R8 混淆裁剪。
 */
class CaptchaJsBridge(
    private val onToken: (String) -> Unit,
    private val onInteractiveRequired: () -> Unit,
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
                onFail(com.campusledger.app.core.AppStrings.get(com.campusledger.app.R.string.captcha_empty_token, "验证凭证为空，请重试"))
            }
        }
    }

    /** 无感验证检测到异常、阿里云主动弹出滑块/拼图二次验证时触发 */
    @JavascriptInterface
    fun onInteractiveRequired() {
        mainHandler.post { onInteractiveRequired() }
    }

    @JavascriptInterface
    fun onFail(reason: String?) {
        val message = reason?.trim().orEmpty().ifEmpty {
            com.campusledger.app.core.AppStrings.get(com.campusledger.app.R.string.captcha_failed_default, "安全验证未通过，请重试")
        }
        mainHandler.post { onFail(message) }
    }

    @JavascriptInterface
    fun onCancel() {
        mainHandler.post { onCancel() }
    }
}

/**
 * 专为无感 + 二次滑块验证定制的 WebView：
 * - 静默模式（`isSilentHidden = true`）：绝不拦截触摸或抢占焦点，后台零打扰运行无感验证；
 * - 交互模式（`isSilentHidden = false`）：触摸期间强制禁止父容器拦截，滑动滑块流畅不跑偏。
 */
private class NonInterceptedCaptchaWebView(context: Context) : WebView(context) {
    @Volatile
    private var silentHidden: Boolean = true

    init {
        overScrollMode = View.OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        setBackgroundColor(Color.WHITE)
        setSilentMode(true)
    }

    fun setSilentMode(hidden: Boolean) {
        silentHidden = hidden
        isFocusable = !hidden
        isFocusableInTouchMode = !hidden
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (silentHidden) return false
        return super.dispatchTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?): Boolean {
        if (silentHidden) return false
        when (event?.actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_MOVE -> parent?.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return super.onTouchEvent(event)
    }
}

private fun detachFromParent(webView: NonInterceptedCaptchaWebView): NonInterceptedCaptchaWebView {
    (webView.parent as? ViewGroup)?.removeView(webView)
    return webView
}

/**
 * 无感优先、异常再弹窗的阿里云 ESA 人机安全验证组件：
 * 1. 默认不弹出任何弹窗：用单个 WebView 在后台保持真实视口尺寸静默跑完无感校验，
 *    正常用户完全无打扰，直接拿到票据继续登录 / 注册 / 发码；
 * 2. 仅当无感验证检测异常、阿里云自动唤起二次滑块/拼图时，才把同一个活体 WebView
 *    无缝提升到居中不可拖拽的 Dialog 中供用户完成滑动；
 * 3. 若静默阶段网络异常或超时，自动释放并通过 [onError] 给出明确提示，绝不卡死按钮。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CaptchaChallengeSheet(
    config: CaptchaPublicConfigOut,
    scene: String,
    onSuccess: (String) -> Unit,
    onDismiss: () -> Unit,
    onError: (String) -> Unit = { onDismiss() }
) {
    val colors = LedgerTheme.colors
    val languageTag = LedgerTheme.languageTag
    val context = LocalContext.current
    val density = LocalDensity.current
    val currentOnSuccess by rememberUpdatedState(onSuccess)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnError by rememberUpdatedState(onError)

    val challengeUrl = remember(config, scene, languageTag) {
        AuthValidators.buildCaptchaChallengeUrl(config, scene, languageTag)
    }

    if (challengeUrl == null) {
        val missingMsg = stringResource(R.string.captcha_missing_url)
        LaunchedEffect(missingMsg) {
            currentOnError(missingMsg)
        }
        return
    }

    var showInteractiveDialog by remember(challengeUrl) { mutableStateOf(false) }
    var interactiveError by remember(challengeUrl) { mutableStateOf<String?>(null) }

    val webView = remember(challengeUrl) {
        NonInterceptedCaptchaWebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            addJavascriptInterface(
                CaptchaJsBridge(
                    onToken = { token -> currentOnSuccess(token) },
                    onInteractiveRequired = {
                        interactiveError = null
                        showInteractiveDialog = true
                    },
                    onFail = { msg ->
                        if (showInteractiveDialog) {
                            interactiveError = msg
                        } else {
                            currentOnError(msg)
                        }
                    },
                    onCancel = { currentOnDismiss() }
                ),
                "CampusLedgerCaptcha"
            )
            webViewClient = object : WebViewClient() {
                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        val msg = context.getString(R.string.captcha_load_failed)
                        if (showInteractiveDialog) {
                            interactiveError = msg
                        } else {
                            currentOnError(msg)
                        }
                    }
                }
            }
            loadUrl(challengeUrl)
        }
    }

    DisposableEffect(webView) {
        onDispose {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
    }

    if (!showInteractiveDialog) {
        // 后台无感静默舞台：保持真实尺寸供阿里云行为采集与二次弹窗测量，
        // 但布局零占位（0x0）、全透明且不拦截触摸，用户零打扰。
        val hiddenWidthPx = remember(density) { with(density) { 340.dp.roundToPx() } }
        val hiddenHeightPx = remember(density) { with(density) { 420.dp.roundToPx() } }
        Box(
            modifier = Modifier
                .layout { measurable, _ ->
                    val placeable = measurable.measure(
                        Constraints.fixed(hiddenWidthPx, hiddenHeightPx)
                    )
                    layout(0, 0) {
                        placeable.place(0, 0)
                    }
                }
                .alpha(0f)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    webView.setSilentMode(true)
                    detachFromParent(webView)
                },
                update = { it.setSilentMode(true) }
            )
        }
    } else {
        // 无感检测到异常 -> 无缝弹出居中卡片，承载同一个正在显示滑块/拼图的活体 WebView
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_brand_logo),
                            contentDescription = stringResource(R.string.app_name),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .border(0.5.dp, colors.hairline, RoundedCornerShape(7.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.captcha_title),
                                style = LedgerTheme.typography.barTitle,
                                color = colors.textPrimary
                            )
                            Text(
                                text = stringResource(R.string.captcha_subtitle),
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
                                contentDescription = stringResource(R.string.common_close),
                                tint = colors.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    LedgerHairlineDivider()

                    interactiveError?.let { err ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            LedgerBanner(title = err, tone = BannerTone.Danger)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(380.dp)
                            .background(androidx.compose.ui.graphics.Color.White),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = {
                                webView.setSilentMode(false)
                                detachFromParent(webView)
                            },
                            update = { it.setSilentMode(false) }
                        )
                    }
                }
            }
        }
    }
}
