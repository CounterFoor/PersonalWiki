rootProject.name = "personalwiki-harmony"

// HarmonyOS 侧是独立的 Gradle 构建：CPF-KMP-CMP 的 Kotlin/Compose fork 基于
// Kotlin 2.2.21 / CMP 1.9.2-1.3.0，与主工程的 Kotlin 2.4.21 / CMP 1.12.2 不兼容，
// 同一个构建里无法并存两个 Kotlin 插件版本，因此单独成 build，共享 commonMain 源码。
pluginManagement {
    repositories {
        maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/")
        maven("https://maven.aliyun.com/repository/public")
        maven("https://maven.aliyun.com/repository/google")
        mavenCentral()
    }
}

include(":shared")
