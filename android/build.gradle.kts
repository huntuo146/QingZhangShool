// 根构建脚本：只声明插件版本，不在根工程应用。
// 版本矩阵锁定：Gradle 8.9 / AGP 8.7.2 / Kotlin 2.0.21（Compose Compiler 插件随 Kotlin 版本）
plugins {
    id("com.android.application") version "8.7.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}
