plugins {
    alias(libs.plugins.androidApplication)
}

// 纯 Android 应用壳：不含业务代码，只负责打包 com.personalwiki 共享模块。
// AGP 9 的 built-in Kotlin 支持 .kt，但这里刻意不放任何源码，
// 让 Compose/共享逻辑全部留在 :composeApp 里。
android {
    namespace = "com.personalwiki.android"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.personalwiki"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":composeApp"))
}
