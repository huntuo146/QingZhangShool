package com.campusledger.app.data.remote

import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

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

    const val MESSAGE_TIMEOUT = "请求超时，请检查网络或后端状态"
    const val MESSAGE_NO_CONNECTION = "无法连接到服务器，请检查后端地址与网络"

    fun extractMessage(throwable: Throwable, fallback: String = DEFAULT_FALLBACK): String {
        if (throwable is CancellationException) {
            throw throwable
        }

        return when (throwable) {
            is HttpException -> httpMessage(throwable, fallback)
            is SocketTimeoutException -> MESSAGE_TIMEOUT
            // ConnectException 是 SocketException 的子类，必须排在前面
            is ConnectException -> MESSAGE_NO_CONNECTION
            is UnknownHostException -> MESSAGE_NO_CONNECTION
            is SocketException -> MESSAGE_NO_CONNECTION
            else -> throwable.message?.takeIf { it.isNotBlank() } ?: fallback
        }
    }

    private fun httpMessage(exception: HttpException, fallback: String): String {
        val detail = readDetail(exception)
        if (!detail.isNullOrBlank()) {
            return detail
        }
        return when (val code = exception.code()) {
            400 -> "请求参数有误"
            401 -> "登录状态已失效或账号密码错误"
            403 -> "没有权限执行该操作"
            404 -> "请求资源不存在"
            409 -> "数据已存在"
            422 -> "提交的数据格式不正确"
            in 500..599 -> "服务器开小差了，请稍后重试"
            else -> if (code >= 500) "服务器开小差了，请稍后重试" else fallback
        }
    }

    /** 读取并解析 `errorBody()` 中的 `detail`，任何解析失败都返回 null */
    private fun readDetail(exception: HttpException): String? {
        val raw = runCatching {
            exception.response()?.errorBody()?.string()
        }.getOrNull()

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
