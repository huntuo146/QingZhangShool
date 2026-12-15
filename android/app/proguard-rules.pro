# =========================================================================
# 轻账校园 CampusLedger — Release R8 混淆与安全加固规则
# =========================================================================

# 压缩包名结构，降低反编译可读性
-repackageclasses 'o'

# 保留 Retrofit / Kotlin 协程 / 泛型签名与注解（接口反序列化必需）
-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, AnnotationDefault

# Retrofit 接口与协程返回类型
-keep interface com.campusledger.app.data.remote.ApiService { *; }

# 保留人机验证 WebView JavascriptInterface 桥接方法，避免 R8 裁剪
-keepclassmembers class com.campusledger.app.ui.auth.CaptchaJsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation

# Gson DTO 模型：保留类名、字段名与 @SerializedName 注解，防止字段被混淆导致序列化失败
-keep class com.campusledger.app.data.remote.dto.** { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# AndroidX Security Crypto / Tink 加密偏好内部反射类保护
-keep class androidx.security.crypto.** { *; }
-keep class com.google.crypto.tink.** { *; }

# 屏蔽第三方库 JVM 可选注解引发的 R8 告警
-dontwarn com.google.crypto.tink.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn okio.**

# Release 包剥离调试级 Log 输出，避免 logcat 泄露运行细节
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
