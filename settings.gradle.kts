rootProject.name = "Plume"

pluginManagement {
    repositories {
        // GitHub Actions runners (CI=true) reach Google/Maven Central directly and
        // the Aliyun mirrors intermittently answer 502 there, which makes Gradle
        // disable the repository and fail resolution. Keep the mirrors locally.
        if (System.getenv("CI") != "true") {
            maven("https://maven.aliyun.com/repository/gradle-plugin")
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/central")
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        if (System.getenv("CI") != "true") {
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/central")
        }
        google()
        mavenCentral()
    }
}

include(":composeApp")
include(":androidApp")
