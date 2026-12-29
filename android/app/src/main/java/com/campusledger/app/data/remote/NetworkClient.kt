package com.campusledger.app.data.remote

import com.campusledger.app.BuildConfig
import com.campusledger.app.R
import com.campusledger.app.core.AppPreferences
import com.campusledger.app.core.AppStrings
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.core.LocaleCatalog
import com.campusledger.app.core.UrlNormalizer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.ConnectionPool
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * 运行时动态 base URL 拦截器：每次请求实时读取 `prefs.serverBaseUrl`，
 * 无需重启即可切换到另一台后端。
 *
 * 合并规则（以 `/` 结尾的 base 前缀 + Retrofit 相对路径）：
 * ```
 * base      = https://example.com/ledger/
 * 原始 URL  = http://localhost/api/v1/bills?page=2   (Retrofit 占位 base)
 * 最终 URL  = https://example.com/ledger/api/v1/bills?page=2
 * ```
 */
class DynamicBaseUrlInterceptor(
    private val prefs: AppPreferences
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val rewritten = rewriteUrl(original) ?: return chain.proceed(original)
        return chain.proceed(original.newBuilder().url(rewritten).build())
    }

    /** 重写 scheme / host / port 与路径前缀；地址非法时返回 null 表示保持原样 */
    private fun rewriteUrl(request: Request): HttpUrl? {
        val base = resolveBaseUrl() ?: return null
        val originalUrl = request.url

        val baseSegments = base.encodedPathSegments.filter { it.isNotEmpty() }
        val requestSegments = originalUrl.encodedPathSegments.filter { it.isNotEmpty() }
        val mergedSegments = baseSegments + requestSegments
        val mergedPath =
            if (mergedSegments.isEmpty()) "/" else "/" + mergedSegments.joinToString("/")

        return originalUrl.newBuilder()
            .scheme(base.scheme)
            .host(base.host)
            .port(base.port)
            .encodedPath(mergedPath)
            // query / fragment 由 originalUrl 保留，无需重新设置
            .build()
    }

    private fun resolveBaseUrl(): HttpUrl? {
        val configured = prefs.serverBaseUrl
        val normalized = UrlNormalizer.normalizeBaseUrl(configured).getOrNull() ?: configured
        return normalized.toHttpUrlOrNull()
    }
}

/**
 * 语言与默认货币请求头拦截器：每次请求实时附带 `Accept-Language` 与 `X-Default-Currency`，
 * 供后端洞察防错加、AI 消费顾问报告、分账群发结算文案及默认月预算对齐当前偏好。
 */
class LocaleAndCurrencyInterceptor(
    private val prefs: AppPreferences
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val languageTag = LocaleCatalog.normalizeTag(prefs.appLanguage)
        val currencyCode = CurrencyCatalog.resolve(prefs.defaultCurrencyCode).code
        val builder = original.newBuilder()
        if (original.header(HEADER_ACCEPT_LANGUAGE) == null) {
            builder.header(HEADER_ACCEPT_LANGUAGE, languageTag)
        }
        if (original.header(HEADER_DEFAULT_CURRENCY) == null) {
            builder.header(HEADER_DEFAULT_CURRENCY, currencyCode)
        }
        return chain.proceed(builder.build())
    }

    companion object {
        const val HEADER_ACCEPT_LANGUAGE = "Accept-Language"
        const val HEADER_DEFAULT_CURRENCY = "X-Default-Currency"
    }
}

/**
 * 鉴权拦截器：
 * - Token 非空且请求未自带 `Authorization` 时补 `Bearer <token>`
 * - 收到 401（登录/注册接口除外）时清空会话并回调 [onUnauthorized]
 */
class AuthInterceptor(
    private val prefs: AppPreferences,
    private val onUnauthorized: () -> Unit
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val token = prefs.token

        val request =
            if (!token.isNullOrBlank() && original.header(HEADER_AUTHORIZATION) == null) {
                original.newBuilder()
                    .header(HEADER_AUTHORIZATION, "Bearer $token")
                    .build()
            } else {
                original
            }

        val response = chain.proceed(request)

        if (response.code == HTTP_UNAUTHORIZED) {
            val path = response.request.url.encodedPath
            if (!isAuthEndpoint(path)) {
                // 会话已失效：清理本地凭证并通知上层跳转登录，绝不影响响应返回
                runCatching {
                    prefs.clearSession()
                    onUnauthorized()
                }
            }
        }

        return response
    }

    private fun isAuthEndpoint(path: String): Boolean =
        path.contains(AUTH_LOGIN_PATH) || path.contains(AUTH_REGISTER_PATH)

    companion object {
        private const val HEADER_AUTHORIZATION = "Authorization"
        private const val HTTP_UNAUTHORIZED = 401
        private const val AUTH_LOGIN_PATH = "api/v1/auth/login"
        private const val AUTH_REGISTER_PATH = "api/v1/auth/register"
    }
}

/**
 * 内存级 CookieJar：专门保存边缘代理/CDN（如阿里云 ESA 下发的 `acw_tc`、`cdn_sec_tc`）会话亲和 Cookie，
 * 避免每次请求被边缘节点视为全新冷连接而重复触发校验或丢包；进程退出即自动清空，不落盘。
 */
class InMemoryBackendCookieJar : CookieJar {

    private val store = ConcurrentHashMap<String, List<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val hostKey = url.host.lowercase()
        val now = System.currentTimeMillis()
        store.compute(hostKey) { _, existing ->
            val merged = (existing ?: emptyList())
                .filter { it.expiresAt > now }
                .toMutableList()
            for (incoming in cookies) {
                merged.removeAll { it.name == incoming.name && it.path == incoming.path }
                if (incoming.expiresAt > now) {
                    merged.add(incoming)
                }
            }
            merged.toList()
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val hostKey = url.host.lowercase()
        val now = System.currentTimeMillis()
        val list = store[hostKey] ?: return emptyList()
        return list.filter { it.expiresAt > now && it.matches(url) }
    }
}

/**
 * 瞬时网络/TLS 抖动自动重试拦截器：
 * - 仅对「幂等读请求（GET / HEAD）」与「登录接口（POST /api/v1/auth/login）」在遭遇底层 IO/TLS 握手超时或断连时
 *   自动静默重试，彻底解决 CDN/ESA 边缘节点冷握手偶发超时导致用户反复手动点登录的问题；
 * - 绝不重试记账/删除/分账等非幂等写接口，也绝不重试 4xx/5xx 正常业务响应，确保零重复入账风险。
 */
class TransientNetworkRetryInterceptor(
    private val maxRetries: Int = 2,
    private val baseBackoffMs: Long = 300L
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!isSafeToRetry(request)) {
            return chain.proceed(request)
        }

        var attempt = 0
        var lastError: IOException? = null
        while (attempt <= maxRetries) {
            try {
                return chain.proceed(request)
            } catch (e: IOException) {
                lastError = e
                if (chain.call().isCanceled() || attempt >= maxRetries) {
                    throw e
                }
                attempt++
                val delayMs = baseBackoffMs * attempt
                try {
                    Thread.sleep(delayMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw e
                }
            }
        }
        throw lastError ?: IOException(
            com.campusledger.app.core.AppStrings.get(
                com.campusledger.app.R.string.err_network_generic,
                "网络连接异常"
            )
        )
    }

    private fun isSafeToRetry(request: Request): Boolean {
        val method = request.method.uppercase()
        if (method == "GET" || method == "HEAD") return true
        val path = request.url.encodedPath
        return method == "POST" && path.endsWith("/api/v1/auth/login")
    }
}

/**
 * 手写轻量依赖容器持有的网络客户端。
 *
 * - [okHttpClient]：连接 10s / 读 60s / 写 60s / HTTP2 25s 心跳保活 / 内存 CookieJar / 幂等及登录瞬断重试
 * - [apiService]：Retrofit + Gson，占位 base URL 由 [DynamicBaseUrlInterceptor] 实时替换
 * - [unauthorizedEvents]：401 事件广播（`tryEmit` 非挂起，避免阻塞 OkHttp 线程）
 */
class NetworkClient(
    private val prefs: AppPreferences
) {

    private val _unauthorizedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val unauthorizedEvents: SharedFlow<Unit> = _unauthorizedEvents.asSharedFlow()

    private val shouldLogNetwork: Boolean =
        BuildConfig.DEBUG && !BuildConfig.HAS_PRESET_SERVER_URL

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
        .connectionPool(ConnectionPool(5, 3, TimeUnit.MINUTES))
        .cookieJar(InMemoryBackendCookieJar())
        .retryOnConnectionFailure(true)
        .addInterceptor(LocaleAndCurrencyInterceptor(prefs))
        .addInterceptor(AuthInterceptor(prefs) { _unauthorizedEvents.tryEmit(Unit) })
        .addInterceptor(DynamicBaseUrlInterceptor(prefs))
        .addInterceptor(TransientNetworkRetryInterceptor(maxRetries = 2, baseBackoffMs = 300L))
        .apply {
            if (shouldLogNetwork) {
                // 仅本地开发联调启用 BASIC 日志；正式预置域名与 Release 包彻底静音，避免 logcat 暴露后端地址
                addInterceptor(
                    HttpLoggingInterceptor().apply {
                        level = HttpLoggingInterceptor.Level.BASIC
                        redactHeader("Authorization")
                        redactHeader("X-Api-Key")
                    }
                )
            }
        }
        .build()

    val apiService: ApiService = Retrofit.Builder()
        .baseUrl(PLACEHOLDER_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(ApiService::class.java)

    companion object {
        /** 占位地址，真实地址由拦截器在每次请求时替换 */
        const val PLACEHOLDER_BASE_URL = "http://localhost/"

        private const val CONNECT_TIMEOUT_SECONDS = 10L
        private const val READ_TIMEOUT_SECONDS = 135L
        private const val WRITE_TIMEOUT_SECONDS = 120L
        private const val PING_INTERVAL_SECONDS = 25L
    }
}
