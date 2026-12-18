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
        namespace = "com.asd.plume"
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
            implementation("org.apache.pdfbox:pdfbox:3.0.3")
        }
    }
}

// SQLDelight：.sq 放在 src/sqliteMain/sqldelight，生成代码挂到同名源集
sqldelight {
    databases {
        create("PlumeDb") {
            packageName.set("com.asd.plume.db")
            // .sq 放在 sqliteMain 下：SQLDelight 没有 ohos 产物，schema 不能进 commonMain
            srcDirs.setFrom("src/sqliteMain/sqldelight")
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.asd.plume.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "Plume"
            packageVersion = "1.0.0"
            description = "羽记 · 本地优先的个人知识库"
            // SQLDelight 的 JDBC 驱动要 java.sql；jlink 默认不包含，缺了会在启动时抛
            // NoClassDefFoundError: java/sql/DriverManager（便携版表现为闪退）
            // jdk.charsets：非 UTF-8 的 .md（中文 Windows 常见 GBK/GB18030）解码全靠它；
            //   缺了 Charset.forName("GBK") 直接 UnsupportedCharsetException，表现为「双击 .md 没反应」。
            // jdk.localedata：中文/其它区域的日期与文案格式，缺了会退回英文并可能影响格式化输出。
            // java.management：JVM/Compose 运行期的运行状态探测，缺了部分版本会告警。
            modules("java.sql", "jdk.unsupported", "jdk.charsets", "jdk.localedata", "java.management")
            vendor = "ASD"
            copyright = "© 2026 ASD"
            // Windows：开始菜单分组 + 桌面快捷方式 + 可选安装目录 + 按用户安装（免管理员）
            windows {
                iconFile.set(project.file("icons/plume.ico"))
                menuGroup = "羽记"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "6f1c9d3a-5b2e-4c47-9a9d-0e5d7c3b21a4"
                console = false
                // `.md` 关联（design D15/D16）：jpackage 在 MSI 里写的是与应用内
                // `--associate` 完全相同的 HKCU\Software\Classes 键，两者同时存在是幂等的；
                // 便携版没有安装器，只能靠 scripts/associate-windows.cmd → `Plume.exe --associate`。
                // 注意：Compose 1.12 的 DSL 是方法 `fileAssociation(...)`，
                // 没有 `fileAssociations { ... }` 块（已用 javap 核实插件签名）。
                fileAssociation(
                    extension = "md",
                    mimeType = "text/markdown",
                    description = "羽记 Markdown",
                )
            }
            macOS {
                bundleID = "com.asd.plume"
            }
            linux {
                packageName = "plume"
                debMaintainer = "dev@asd.local"
                menuGroup = "Office"
            }
        }
    }
}
