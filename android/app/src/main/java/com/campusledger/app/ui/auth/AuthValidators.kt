package com.campusledger.app.ui.auth

import com.campusledger.app.data.remote.dto.CaptchaPublicConfigOut
import java.net.URLEncoder

/**
 * 认证与邮箱验证的纯 Kotlin 校验与格式化工具（零 Android Runtime 依赖，便于纯 JVM 单测）。
 */
object AuthValidators {

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private val SIX_DIGIT_CODE_REGEX = Regex("^\\d{6}$")

    fun isValidEmail(raw: String): Boolean {
        val cleaned = raw.trim()
        return cleaned.length <= 254 && EMAIL_REGEX.matches(cleaned)
    }

    fun isValidSixDigitCode(raw: String): Boolean = SIX_DIGIT_CODE_REGEX.matches(raw.trim())

    /** 仅保留数字且限制为 6 位 */
    fun sanitizeCodeInput(raw: String): String = raw.filter { it.isDigit() }.take(6)

    /** 脱敏邮箱，例如 `alice@example.com` -> `al***@example.com` */
    fun maskEmail(email: String?): String {
        val cleaned = email?.trim()?.lowercase().orEmpty()
        if (cleaned.isEmpty() || !cleaned.contains('@')) return ""
        val parts = cleaned.split('@', limit = 2)
        val local = parts[0]
        val domain = parts[1]
        val maskedLocal = when {
            local.length <= 1 -> "*"
            local.length == 2 -> "${local.first()}*"
            else -> "${local.take(2)}***"
        }
        return "$maskedLocal@$domain"
    }

    /**
     * 拼装内置 WebView 打开的 ESA / 阿里云人机验证页地址，附带当前界面语言 `lang` 参数。
     * 若未配置合法 http/https verifyUrl 则返回 null。
     */
    fun buildCaptchaChallengeUrl(
        config: CaptchaPublicConfigOut,
        scene: String,
        languageTag: String? = null
    ): String? {
        val base = config.verifyUrl.trim()
        if (!base.startsWith("https://", ignoreCase = true) &&
            !base.startsWith("http://", ignoreCase = true)
        ) {
            return null
        }
        val resolvedSceneId = config.resolveSceneId(scene)
        val params = buildList {
            add("scene" to scene.trim())
            if (config.provider.isNotBlank()) add("provider" to config.provider.trim())
            if (resolvedSceneId.isNotBlank()) add("sceneId" to resolvedSceneId)
            if (config.prefix.isNotBlank()) add("prefix" to config.prefix.trim())
            if (!languageTag.isNullOrBlank()) add("lang" to languageTag.trim())
        }
        val query = params.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }
        val separator = if ('?' in base) "&" else "?"
        return "$base$separator$query"
    }
}
