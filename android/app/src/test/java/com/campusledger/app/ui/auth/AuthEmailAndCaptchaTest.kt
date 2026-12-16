package com.campusledger.app.ui.auth

import com.campusledger.app.core.AppPreferences
import com.campusledger.app.data.remote.ApiService
import com.campusledger.app.data.remote.dto.CaptchaPublicConfigOut
import com.campusledger.app.data.repository.AuthRepository
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * 邮箱验证（注册/绑邮箱/改密/忘记密码）与 ESA 人机验证预留的纯 JVM 单测。
 */
class AuthEmailAndCaptchaTest {

    private lateinit var server: MockWebServer
    private lateinit var prefs: FakeAuthPrefs
    private lateinit var repository: AuthRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ApiService::class.java)
        prefs = FakeAuthPrefs()
        repository = AuthRepository(api, prefs)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun emailAndCodeValidationHelpersWorkAsExpected() {
        assertTrue(AuthValidators.isValidEmail("alice.chen@stu.edu.cn"))
        assertFalse(AuthValidators.isValidEmail("not-an-email"))
        assertFalse(AuthValidators.isValidEmail("bad@domain"))
        assertTrue(AuthValidators.isValidSixDigitCode("019283"))
        assertFalse(AuthValidators.isValidSixDigitCode("12345"))
        assertEquals("123456", AuthValidators.sanitizeCodeInput("ab12-34 5678"))
        assertEquals("al***@qq.com", AuthValidators.maskEmail("alice@qq.com"))
        assertEquals("a*@qq.com", AuthValidators.maskEmail("ab@qq.com"))
    }

    @Test
    fun captchaChallengeUrlAndInteractiveDetectionWork() {
        val disabled = CaptchaPublicConfigOut(enabled = false, provider = "none")
        assertFalse(disabled.requiresInteractiveChallenge("login"))

        val esaHeader = CaptchaPublicConfigOut(
            enabled = true,
            provider = "esa_header",
            scenes = listOf("login", "register")
        )
        assertFalse(esaHeader.requiresInteractiveChallenge("login"))

        val aliyun = CaptchaPublicConfigOut(
            enabled = true,
            provider = "esa_ai_captcha",
            sceneId = "fallback_scene",
            sceneIds = mapOf(
                "login" to "scene_login_demo",
                "send_code" to "scene_send_demo",
                "register" to "scene_reg_demo"
            ),
            prefix = "pre_02",
            verifyUrl = "https://verify.example.com/challenge",
            scenes = listOf("login", "send_code")
        )
        assertTrue(aliyun.requiresInteractiveChallenge("login"))
        assertFalse(aliyun.requiresInteractiveChallenge("register"))

        val built = AuthValidators.buildCaptchaChallengeUrl(aliyun, "login")
        assertNotNull(built)
        assertTrue(built!!.startsWith("https://verify.example.com/challenge?"))
        assertTrue(built.contains("scene=login"))
        assertTrue(built.contains("sceneId=scene_login_demo"))
        assertTrue(built.contains("prefix=pre_02"))
        assertNull(
            AuthValidators.buildCaptchaChallengeUrl(
                aliyun.copy(verifyUrl = "javascript:alert(1)"),
                "login"
            )
        )
    }

    @Test
    fun securityConfigSendCodeRegisterBindResetAndLoginWithCaptchaToken() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "email_verification_required": true,
                  "email_code_ttl_seconds": 600,
                  "email_code_cooldown_seconds": 60,
                  "captcha": {
                    "enabled": true,
                    "provider": "aliyun_captcha",
                    "scene_id": "s1",
                    "prefix": "p1",
                    "verify_url": "https://verify.example.com/captcha",
                    "scenes": ["login", "register", "send_code"]
                  }
                }
                """.trimIndent()
            )
        )
        val cfg = repository.fetchSecurityConfig().getOrThrow()
        assertTrue(cfg.emailVerificationRequired)
        assertTrue(cfg.captcha.requiresInteractiveChallenge("register"))
        assertEquals("/api/v1/auth/security-config", server.takeRequest().requestUrl?.encodedPath)

        // 发送验证码
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "message": "验证码已发送",
                  "masked_email": "al***@example.edu.cn",
                  "cooldown_seconds": 60,
                  "expires_in_seconds": 600
                }
                """.trimIndent()
            )
        )
        val sent = repository.sendEmailCode(
            purpose = "register",
            email = "alice@example.edu.cn",
            captchaToken = "cap-tok-1",
            captchaScene = "send_code"
        ).getOrThrow()
        assertEquals("al***@example.edu.cn", sent.maskedEmail)
        val sendReq = server.takeRequest()
        assertEquals("cap-tok-1", sendReq.requestUrl?.queryParameter("captcha_verify_param"))
        val sendJson = JsonParser.parseString(sendReq.body.readUtf8()).asJsonObject
        assertEquals("register", sendJson.get("purpose").asString)
        assertEquals("cap-tok-1", sendJson.get("captcha_token").asString)

        // 强制邮箱验证码注册
        server.enqueue(
            MockResponse().setResponseCode(201).setBody(
                """
                {
                  "access_token": "jwt_reg",
                  "token_type": "bearer",
                  "user": {
                    "id": 2,
                    "username": "alice",
                    "email": "alice@example.edu.cn",
                    "email_verified": true,
                    "created_at": "2026-12-15T12:00:00Z"
                  }
                }
                """.trimIndent()
            )
        )
        val reg = repository.register(
            username = "alice",
            password = "secret123",
            email = "alice@example.edu.cn",
            emailCode = "654321",
            captchaToken = "cap-tok-2",
            captchaScene = "register"
        ).getOrThrow()
        assertEquals("jwt_reg", reg.accessToken)
        assertEquals("alice@example.edu.cn", prefs.userEmail)
        assertTrue(prefs.emailVerified)
        val regJson = JsonParser.parseString(server.takeRequest().body.readUtf8()).asJsonObject
        assertEquals("654321", regJson.get("email_code").asString)
        assertEquals("cap-tok-2", regJson.get("captcha_token").asString)

        // 绑定新邮箱
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": 2,
                  "username": "alice",
                  "email": "new@example.edu.cn",
                  "email_verified": true,
                  "created_at": "2026-12-15T12:00:00Z"
                }
                """.trimIndent()
            )
        )
        val bound = repository.bindEmail("new@example.edu.cn", "112233", "secret123").getOrThrow()
        assertEquals("new@example.edu.cn", bound.email)
        assertEquals("new@example.edu.cn", prefs.userEmail)
        server.takeRequest()

        // 忘记密码重置
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"message":"密码已重置"}""")
        )
        val reset = repository.resetPassword(
            email = "new@example.edu.cn",
            emailCode = "334455",
            newPassword = "newsecret123",
            captchaToken = "cap-tok-3",
            captchaScene = "reset_password"
        ).getOrThrow()
        assertEquals("密码已重置", reset.message)
        val resetJson = JsonParser.parseString(server.takeRequest().body.readUtf8()).asJsonObject
        assertEquals("334455", resetJson.get("email_code").asString)
        assertEquals("cap-tok-3", resetJson.get("captcha_token").asString)
    }

    private class FakeAuthPrefs : AppPreferences {
        override var token: String? = null
        override var username: String? = null
        override var userEmail: String? = null
        override var emailVerified: Boolean = false
        override var serverBaseUrl: String = "http://localhost:8000/"
        override var aiProviderPreset: String = "deepseek"
        override var aiBaseUrl: String = ""
        override var aiApiKey: String = ""
        override var aiModelName: String = ""
        override var aiPersona: String = "rational"
        override var aiDesensitized: Boolean = true

        override fun clearSession() {
            token = null
            username = null
            userEmail = null
            emailVerified = false
        }
    }
}
