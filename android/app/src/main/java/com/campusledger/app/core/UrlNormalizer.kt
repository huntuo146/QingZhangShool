package com.campusledger.app.core

import com.campusledger.app.R
import java.net.URI
import java.net.URISyntaxException

/**
 * 服务器地址规范化工具。
 *
 * 统一规则（Retrofit 强制要求 baseUrl 以 "/" 结尾）：
 * - 只接受 `http` / `https`
 * - 必须有非空 host，禁止 userInfo（防 `user:pass@host` 凭据注入）
 * - 端口若存在必须在 1..65535
 * - 保留有效路径段（解析 `..`/`.`、合并重复斜杠），去掉多余尾斜杠后恰好补一个 `/`
 * - 丢弃 query 与 fragment
 * - 任何非法输入（空串、空白、中文、非法字符、异常结构）都返回 [Result.failure]，
 *   绝不抛出未捕获异常
 */
object UrlNormalizer {

    private val ALLOWED_SCHEMES = setOf("http", "https")

    /** 只允许可打印 ASCII，天然拦掉空格、中文、控制字符 */
    private val PRINTABLE_ASCII_ONLY = Regex("^[\\x21-\\x7E]+$")

    /** 必须以 scheme:// 开头，且 `://` 右侧至少有一个字符 */
    private val HAS_SCHEME_PREFIX = Regex("^[A-Za-z][A-Za-z0-9+.\\-]*://\\S+$")

    private val REPEATED_SLASHES = Regex("/{2,}")

    fun normalizeBaseUrl(raw: String): Result<String> {
        val trimmed = raw.trim()

        if (trimmed.isEmpty()) {
            return failure(AppStrings.get(R.string.url_err_empty, "服务器地址不能为空"))
        }
        if (!PRINTABLE_ASCII_ONLY.matches(trimmed)) {
            return failure(AppStrings.get(R.string.url_err_chars, "服务器地址包含非法字符（空格、中文或控制字符）"))
        }
        if (!HAS_SCHEME_PREFIX.matches(trimmed)) {
            return failure(AppStrings.get(R.string.url_err_prefix, "服务器地址格式非法，需以 http:// 或 https:// 开头"))
        }

        return try {
            val uri = URI(trimmed).normalize()

            val scheme = uri.scheme?.lowercase()
                ?: return failure(AppStrings.get(R.string.url_err_no_scheme, "服务器地址缺少协议"))
            if (scheme !in ALLOWED_SCHEMES) {
                return failure(AppStrings.get(R.string.url_err_scheme, "仅支持 http 或 https 协议"))
            }

            if (uri.rawUserInfo != null) {
                return failure(AppStrings.get(R.string.url_err_userinfo, "服务器地址不允许包含用户名或密码"))
            }

            val host = uri.host?.takeIf { it.isNotBlank() }
                ?: return failure(AppStrings.get(R.string.url_err_host, "服务器地址缺少合法主机名"))

            val port = uri.port
            if (port != -1 && port !in 1..65535) {
                return failure(AppStrings.get(R.string.url_err_port, "服务器端口非法，必须在 1..65535 之间"))
            }

            val path = normalizePath(uri.rawPath)

            val builder = StringBuilder()
                .append(scheme)
                .append("://")
                .append(host.lowercase())
            if (port != -1) {
                builder.append(':').append(port)
            }
            builder.append(path)

            Result.success(builder.toString())
        } catch (e: URISyntaxException) {
            val reason = e.reason ?: AppStrings.get(R.string.url_err_parse, "无法解析")
            failure(AppStrings.get(R.string.url_err_syntax_fmt, "服务器地址语法非法：%1\$s", reason))
        } catch (e: Exception) {
            failure(AppStrings.get(R.string.url_err_parse, "服务器地址无法解析"))
        }
    }

    /** 去掉首尾多余斜杠、合并重复斜杠，最终保证恰好以一个 "/" 结尾 */
    private fun normalizePath(rawPath: String?): String {
        val path = rawPath?.trim().orEmpty()
        if (path.isEmpty()) return "/"

        val collapsed = path.replace(REPEATED_SLASHES, "/")
        val trimmed = collapsed.trimEnd('/')
        return if (trimmed.isEmpty()) "/" else "$trimmed/"
    }

    private fun failure(message: String): Result<String> =
        Result.failure(IllegalArgumentException(message))
}
