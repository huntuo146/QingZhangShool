plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/**
 * 动态后端地址注入：
 * 1) 优先 Gradle 属性 -PdefaultApiBaseUrl=... 或 android/gradle.properties 中的 defaultApiBaseUrl
 * 2) 其次环境变量 DEFAULT_API_BASE_URL
 * 3) 最后回退模拟器回环地址 http://10.0.2.2:8000/
 * 统一 trim()、补齐尾部 "/"（Retrofit 强制要求），再转义为 Java 字符串字面量，
 * 最终写入 BuildConfig.DEFAULT_API_BASE_URL 与 BuildConfig.HAS_PRESET_SERVER_URL。
 */
val resolvedApiBaseUrl: String = run {
    val fromProperty = (project.findProperty("defaultApiBaseUrl") as? String)?.trim()
    val fromEnvironment = System.getenv("DEFAULT_API_BASE_URL")?.trim()

    val raw = when {
        !fromProperty.isNullOrEmpty() -> fromProperty
        !fromEnvironment.isNullOrEmpty() -> fromEnvironment
        else -> "http://10.0.2.2:8000/"
    }

    if (raw.endsWith("/")) raw else "${raw}/"
}

val hasPresetServerUrl: Boolean = run {
    val lower = resolvedApiBaseUrl.lowercase()
    !lower.contains("://10.0.2.2") &&
        !lower.contains("://localhost") &&
        !lower.contains("://127.0.0.1")
}

val defaultApiBaseUrl: String = resolvedApiBaseUrl
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

logger.lifecycle("[CampusLedger] DEFAULT_API_BASE_URL=$resolvedApiBaseUrl (preset=$hasPresetServerUrl)")

android {
    namespace = "com.campusledger.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.campusledger.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "2.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 服务端地址在这里注入，运行时可被 SecurePrefs 覆盖（免重启切换）
        buildConfigField("String", "DEFAULT_API_BASE_URL", "\"$defaultApiBaseUrl\"")
        buildConfigField("boolean", "HAS_PRESET_SERVER_URL", hasPresetServerUrl.toString())
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isDebuggable = true
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-Xjvm-default=all")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/LICENSE*"
            excludes += "/META-INF/NOTICE*"
        }
    }
}

dependencies {
    // Compose BOM 统一版本
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.navigation:navigation-compose:2.8.3")

    // 网络层
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // 本地加密存储与图片 EXIF
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    // 预览与调试工具
    debugImplementation("androidx.compose.ui:ui-tooling")

    // JVM 单元测试
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}
