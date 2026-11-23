import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.sqldelight)
}

kotlin {
    // 显式应用默认层级模板：否则 iosMain 这类中间源集要等到 kotlin {} 配置结束才创建，
    // 下面 sourceSets 里直接 getByName("iosMain") 会报 KotlinSourceSet with name 'iosMain' not found。
    applyDefaultHierarchyTemplate()

    // AGP 9 起 `com.android.application` 不能再与 KMP 插件同一个模块使用，
    // 共享 UI 以 AAR 形式产出，由 :androidApp 组装 APK。
    android {
        namespace = "com.personalwiki"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        // 让 commonTest 里的用例也能在 Android host（JVM）上跑
        withHostTest {}

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    listOf(
        // Compose Multiplatform 1.12.x 不再发布 iosX64（Intel 模拟器）产物，
        // 只保留真机 arm64 与 Apple Silicon 模拟器 arm64。
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        // 持久化实现单独成集：SQLDelight 没有 ohos 产物，而 harmony/ 构建只复用
        // composeApp/src/commonMain/kotlin，隔离后鸿蒙侧继续用内存实现、不受影响。
        val sqliteMain = create("sqliteMain") {
            dependsOn(commonMain.get())
        }
        val desktopMain = getByName("desktopMain")
        val iosMain = getByName("iosMain")
        getByName("androidMain").dependsOn(sqliteMain)
        iosMain.dependsOn(sqliteMain)
        desktopMain.dependsOn(sqliteMain)

        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.ui.backhandler)
            implementation(libs.compose.components.resources)
            implementation(libs.kotlinx.coroutines.core)
            // SQLDelight 只把 schema 生成到 commonMain（见 sqldelight { srcDirs }），
            // 生成的接口需要 runtime；实现类仍在 sqliteMain，鸿蒙构建不受影响。
            implementation(libs.sqldelight.runtime)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.sqldelight.android.driver)
        }
        iosMain.dependencies {
            implementation(libs.sqldelight.native.driver)
        }
        sqliteMain.dependencies {
            implementation(libs.sqldelight.runtime)
            implementation(libs.sqldelight.coroutines)
        }
        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
            implementation(libs.sqldelight.sqlite.driver)
        }
    }
}

// SQLDelight：.sq 放在 src/sqliteMain/sqldelight，生成代码挂到同名源集
sqldelight {
    databases {
        create("PersonalWikiDb") {
            packageName.set("com.personalwiki.db")
            // .sq 放在 sqliteMain 下：SQLDelight 没有 ohos 产物，schema 不能进 commonMain
            srcDirs.setFrom("src/sqliteMain/sqldelight")
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.personalwiki.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "PersonalWiki"
            packageVersion = "1.0.0"
        }
    }
}
