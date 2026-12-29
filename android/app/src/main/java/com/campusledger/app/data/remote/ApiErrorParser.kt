package com.campusledger.app.data.remote

import com.campusledger.app.R
import com.campusledger.app.core.AppStrings
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * 后端错误 -> 用户可读文案。
 *
 * 兼容 FastAPI 两类错误体：
 * - 常规错误 `{"detail": "用户名已存在"}`
 * - 422 校验错误 `{"detail": [{"loc": [...], "msg": "String should have at least 6 characters"}]}`
 *
 * 注意：[CancellationException] 属于协程取消信号，绝不在这里吞掉，直接重新抛出。
 */
object ApiErrorParser {

    private const val DEFAULT_FALLBACK = "请求失败，请稍后重试"

    const val MESSAGE_TIMEOUT = "请求超时，请检查网络连接后重试"
    const val MESSAGE_NO_CONNECTION = "无法连接到服务器，请检查网络连接后重试"
    const val MESSAGE_SSL_ERROR = "安全连接校验失败，请检查系统时间或网络环境"

    private val SENSITIVE_ENDPOINT_REGEX = Regex(
        pattern = """(https?://|\b\d{1,3}(?:\.\d{1,3}){3}\b|unable to resolve host|failed to connect|hostname\s+\S+|cleartext)""",
        option = RegexOption.IGNORE_CASE
    )

    fun extractMessage(
        throwable: Throwable,
        fallback: String = AppStrings.get(R.string.err_request_failed, DEFAULT_FALLBACK)
    ): String {
        if (throwable is CancellationException) {
            throw throwable
        }

        return when (throwable) {
            is HttpException -> httpMessage(throwable, fallback)
            is SSLException -> AppStrings.get(R.string.err_ssl, MESSAGE_SSL_ERROR)
            is SocketTimeoutException -> AppStrings.get(R.string.err_timeout, MESSAGE_TIMEOUT)
            // ConnectException 是 SocketException 的子类，必须排在前面
            is ConnectException -> AppStrings.get(R.string.err_no_connection, MESSAGE_NO_CONNECTION)
            is UnknownHostException -> AppStrings.get(R.string.err_no_connection, MESSAGE_NO_CONNECTION)
            is SocketException -> AppStrings.get(R.string.err_no_connection, MESSAGE_NO_CONNECTION)
            is IOException -> AppStrings.get(R.string.err_no_connection, MESSAGE_NO_CONNECTION)
            else -> sanitizeFallback(throwable.message, fallback)
        }
    }

    private fun sanitizeFallback(raw: String?, fallback: String): String {
        val msg = raw?.trim().orEmpty()
        if (msg.isEmpty() || SENSITIVE_ENDPOINT_REGEX.containsMatchIn(msg)) {
            return fallback
        }
        return msg
    }

    private fun httpMessage(exception: HttpException, fallback: String): String {
        val rawBody = runCatching {
            exception.response()?.errorBody()?.string()
        }.getOrNull()
        val detail = parseDetailFromBody(rawBody)
        if (!detail.isNullOrBlank()) {
            return detail
        }
        val captchaVerifyCode = exception.response()?.headers()?.get("X-Captcha-Verify-Code")
        if (exception.code() == 403 && (
                !captchaVerifyCode.isNullOrBlank() ||
                    rawBody.orEmpty().contains("http_captcha", ignoreCase = true)
                )
        ) {
            return AppStrings.get(R.string.err_http_captcha, "人机安全验证未通过，请重新完成验证后再试")
        }
        return when (val code = exception.code()) {
            400 -> AppStrings.get(R.string.err_http_400, "请求参数有误")
            401 -> AppStrings.get(R.string.err_http_401, "登录状态已失效或账号密码错误")
            403 -> AppStrings.get(R.string.err_http_403, "没有权限执行该操作")
            404 -> AppStrings.get(R.string.err_http_404, "请求资源不存在")
            409 -> AppStrings.get(R.string.err_http_409, "数据已存在")
            422 -> AppStrings.get(R.string.err_http_422, "提交的数据格式不正确")
            in 500..599 -> AppStrings.get(R.string.err_http_5xx, "服务器开小差了，请稍后重试")
            else -> if (code >= 500) AppStrings.get(R.string.err_http_5xx, "服务器开小差了，请稍后重试") else fallback
        }
    }

    /** 读取并解析 `errorBody()` 中的 `detail`，任何解析失败都返回 null */
    private fun parseDetailFromBody(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val body: String = raw

        return runCatching {
            val root = JsonParser.parseString(body)
            if (!root.isJsonObject) return@runCatching null

            val detail = root.asJsonObject.get("detail") ?: return@runCatching null

            when {
                detail.isJsonPrimitive -> detail.asJsonPrimitive.asString.takeIf { it.isNotBlank() }

                detail.isJsonArray -> {
                    val first = detail.asJsonArray.firstOrNull()
                    when {
                        first == null -> null
                        first.isJsonPrimitive -> first.asJsonPrimitive.asString.takeIf { it.isNotBlank() }
                        first.isJsonObject -> first.asJsonObject.get("msg")
                            ?.takeIf { it.isJsonPrimitive }
                            ?.asJsonPrimitive
                            ?.asString
                            ?.takeIf { it.isNotBlank() }
                        else -> null
                    }
                }

                else -> null
            }
        }.getOrNull()
    }
}
