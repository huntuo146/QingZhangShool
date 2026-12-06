package com.campusledger.app.data

import com.campusledger.app.core.AppPreferences
import com.campusledger.app.data.remote.NetworkClient
import com.campusledger.app.data.remote.dto.CredentialsRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException

/**
 * 纯 JVM 单测：验证 [NetworkClient] 的动态 Base URL 重写、Bearer 注入与 401 登出行为。
 * 不依赖 Android SDK，可在 `testDebugUnitTest` 中直接跑。
 */
class NetworkAuthInterceptorTest {

    private lateinit var server: MockWebServer
    private lateinit var prefs: InMemoryAppPreferences
    private lateinit var networkClient: NetworkClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        prefs = InMemoryAppPreferences(serverBaseUrl = server.url("/").toString())
        networkClient = NetworkClient(prefs)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun attachesBearerTokenAndRewritesDynamicBaseUrl() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"id":1,"username":"tester","created_at":"2024-01-01T00:00:00Z"}""")
        )
        prefs.token = "test-token"
        prefs.serverBaseUrl = server.url("/").toString()

        val user = networkClient.apiService.me()

        assertEquals(1, user.id)
        assertEquals("tester", user.username)

        val recorded = server.takeRequest()
        assertEquals("/api/v1/auth/me", recorded.path)
        assertEquals("Bearer test-token", recorded.getHeader("Authorization"))

        val recordedUrl = recorded.requestUrl
        assertNotNull("请求应被重写到 MockWebServer", recordedUrl)
        val rewrittenUrl = requireNotNull(recordedUrl)
        assertEquals(server.url("/").host, rewrittenUrl.host)
        assertEquals(server.url("/").port, rewrittenUrl.port)
    }

    @Test
    fun emitsUnauthorizedEventAndClearsSessionOn401ForProtectedEndpoint() = runBlocking {
        prefs.token = "expired-token"
        prefs.username = "tester"
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"detail":"Not authenticated"}""")
        )

        // 先订阅再发请求，避免 replay=0 的 SharedFlow 丢事件
        val events = mutableListOf<Unit>()
        val collector = launch(Dispatchers.Unconfined) {
            networkClient.unauthorizedEvents.collect { events.add(it) }
        }

        val failure = runCatching { networkClient.apiService.me() }.exceptionOrNull()

        assertTrue("受保护接口 401 应抛出 HttpException", failure is HttpException)
        assertNull(prefs.token)
        assertNull(prefs.username)
        assertEquals(1, prefs.clearSessionCalls)

        withTimeout(3_000) {
            while (events.isEmpty()) {
                delay(10)
            }
        }
        collector.cancel()

        assertEquals(1, events.size)
    }

    @Test
    fun doesNotEmitUnauthorizedEventOn401ForLoginEndpoint() = runBlocking {
        prefs.token = "existing-token"
        prefs.username = "tester"
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"detail":"Incorrect username or password"}""")
        )

        val events = mutableListOf<Unit>()
        val collector = launch(Dispatchers.Unconfined) {
            networkClient.unauthorizedEvents.collect { events.add(it) }
        }

        val failure = runCatching {
            networkClient.apiService.login(CredentialsRequest("tester", "secret1"))
        }.exceptionOrNull()

        assertTrue("登录失败应抛出 HttpException", failure is HttpException)

        // 给可能的（错误）事件一个传播窗口
        delay(200)
        collector.cancel()

        // 登录接口 401 属于"账号密码错误"，不得误清会话、不得触发全局登出
        assertEquals("existing-token", prefs.token)
        assertEquals("tester", prefs.username)
        assertEquals(0, prefs.clearSessionCalls)
        assertEquals(0, events.size)
    }

    @Test
    fun dynamicBaseUrlPreservesSubpathAndQuery() = runBlocking {
        prefs.serverBaseUrl = server.url("/ledger/").toString()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"status":"ok","version":"1.0.0"}""")
        )

        val health = networkClient.apiService.health()
        assertEquals("ok", health.status)
        assertEquals("1.0.0", health.version)

        val healthRequest = server.takeRequest()
        assertEquals("/ledger/health", healthRequest.path)

        // 自定义带 query 的请求：子路径前缀要保留，query 也不能丢
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        networkClient.okHttpClient.newCall(
            Request.Builder()
                .url("http://localhost/api/v1/bills?month=2024-05&page=2")
                .build()
        ).execute().use { response ->
            assertEquals(200, response.code)
        }

        val billsRequest = server.takeRequest()
        assertEquals("/ledger/api/v1/bills?month=2024-05&page=2", billsRequest.path)
    }

    @Test
    fun retriesLoginAutomaticallyOnTransientSocketDisconnect() = runBlocking {
        // 模拟前两次冷连接被边缘节点瞬断，第 3 次成功返回登录 Token
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """{"access_token":"tok_ok","token_type":"bearer","user":{"id":1,"username":"tester","created_at":"2024-01-01T00:00:00Z"}}"""
                )
        )

        val tokenResp = networkClient.apiService.login(CredentialsRequest("tester", "secret1"))
        assertEquals("tok_ok", tokenResp.accessToken)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun doesNotRetryNonIdempotentBillWriteOnSocketError() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))

        val failure = runCatching {
            networkClient.okHttpClient.newCall(
                Request.Builder()
                    .url("http://localhost/api/v1/bills")
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .build()
            ).execute().use { }
        }.exceptionOrNull()

        assertNotNull("非幂等写接口断连应抛出异常而不盲目重试", failure)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun preservesEsaSessionCookiesAcrossRequests() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .addHeader("Set-Cookie", "acw_tc=esa_sticky_123; Path=/; HttpOnly; Max-Age=3600")
                .setBody("""{"status":"ok","version":"1.0.0"}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"id":1,"username":"tester","created_at":"2024-01-01T00:00:00Z"}""")
        )

        networkClient.apiService.health()
        networkClient.apiService.me()

        server.takeRequest()
        val second = server.takeRequest()
        val cookieHeader = second.getHeader("Cookie").orEmpty()
        assertTrue("后续请求应自动携带 ESA 会话 Cookie", cookieHeader.contains("acw_tc=esa_sticky_123"))
    }

    /** 内存版 [AppPreferences]，记录 clearSession 调用次数便于断言 */
    private class InMemoryAppPreferences(
        override var token: String? = null,
        override var username: String? = null,
        override var serverBaseUrl: String = "http://localhost/",
        override var aiProviderPreset: String = "deepseek",
        override var aiBaseUrl: String = "https://api.deepseek.com/v1",
        override var aiApiKey: String = "",
        override var aiModelName: String = "deepseek-chat",
        override var aiPersona: String = "rational",
        override var aiDesensitized: Boolean = true
    ) : AppPreferences {

        var clearSessionCalls: Int = 0
            private set

        override fun clearSession() {
            clearSessionCalls++
            token = null
            username = null
        }
    }
}
