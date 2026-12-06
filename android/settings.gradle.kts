// 轻账校园 CampusLedger — Gradle 设置
// 海外 Runner（GitHub Actions）优先走官方 google() / mavenCentral()，避免镜像反而超时。
// 国内本地开发如需加速，可临时在下方仓库列表最前面加入：
//   maven("https://maven.aliyun.com/repository/google")
//   maven("https://maven.aliyun.com/repository/public")
pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "CampusLedger"
include(":app")
