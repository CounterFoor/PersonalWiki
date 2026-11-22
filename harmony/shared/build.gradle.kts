import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// 共享源码来自主工程的 composeApp/commonMain，鸿蒙侧只补 ohosMain 的 actual 实现，
// 因此三端（Android/iOS/Desktop）与鸿蒙跑的是同一份 UI 与业务代码。
private val sharedCommonMain = rootProject.file("../composeApp/src/commonMain/kotlin")

kotlin {
    // 真机 arm64 与模拟器 x86_64 两个鸿蒙目标，都产出 libkn.so 交给 harmonyApp 的 NAPI 桥
    listOf(ohosArm64(), ohosX64()).forEach { ohosTarget ->
        ohosTarget.binaries.sharedLib {
            baseName = "kn"
            // Release 链接期的 devirtualization 分析在示例工程上会 OOM，这里沿用官方示例的取舍
            if (buildType == NativeBuildType.RELEASE) {
                optimized = false
            }
            export(libs.compose.export)
            linkerOpts("-lz")
            // fusion-renderer 需要的鸿蒙系统库；正规构建时 NativeTasksConfiguration
            // 会把这些写进 DT_NEEDED，这里显式补一遍，避免旧产物缺依赖
            linkerOpts(
                "-lnative_drawing",
                "-limage_source",
                "-lpixelmap",
                "-lpixelmap_ndk.z",
                "-lnative_window",
                "-lace_napi.z",
                "-lhilog_ndk.z",
                "-lhitrace_ndk.z",
                "-luv",
                "-lunwind",
                "-licu",
            )
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(sharedCommonMain)
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(libs.compose.ui.backhandler)
                implementation(libs.kotlinx.coroutines.core)
            }
        }

        val ohosMain = create("ohosMain") {
            dependsOn(commonMain.get())
            dependencies {
                api(libs.compose.export)
            }
        }
        getByName("ohosArm64Main").dependsOn(ohosMain)
        getByName("ohosX64Main").dependsOn(ohosMain)
    }
}

// 把 libkn.so 与 libkn_api.h 投放到 harmonyApp（DevEco 工程），
// 之后在 DevEco Studio 里构建/签名/安装即可。
arrayOf("debug", "release").forEach { type ->
    val capitalized = type.replaceFirstChar { it.uppercase() }
    tasks.register<Copy>("publish${capitalized}BinariesToHarmonyApp") {
        group = "harmony"
        description = "把 ${type} 版 libkn.so / libkn_api.h 复制到 harmonyApp"
        dependsOn("link${capitalized}SharedOhosArm64", "link${capitalized}SharedOhosX64")
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
        into(rootProject.file("../harmonyApp"))
        from(layout.buildDirectory.file("bin/ohosArm64/${type}Shared/libkn_api.h")) {
            into("entry/src/main/cpp/include/arm64-v8a/")
        }
        from(layout.buildDirectory.file("bin/ohosArm64/${type}Shared/libkn.so")) {
            into("entry/libs/arm64-v8a/")
        }
        from(layout.buildDirectory.file("bin/ohosX64/${type}Shared/libkn_api.h")) {
            into("entry/src/main/cpp/include/x86_64/")
        }
        from(layout.buildDirectory.file("bin/ohosX64/${type}Shared/libkn.so")) {
            into("entry/libs/x86_64/")
        }
    }
}
