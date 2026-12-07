import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("com.android.application")
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.animation)
        }
        androidMain.dependencies {
            implementation("androidx.activity:activity-compose:1.9.3")
            implementation("androidx.core:core-ktx:1.13.1")
            implementation("androidx.core:core-splashscreen:1.0.1")
            // 核心破解：Xposed 模块能力（api 只在编译期用，运行时由 LSPosed 注入）
            compileOnly("io.github.libxposed:api:101.0.0")
            implementation("io.github.libxposed:service:101.0.0")
            implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
            // 一镜到底无缝动画（金标联盟 SharedViewKit）：设备不支持时 API 返回 0，代码自动退回普通跳转
            implementation("gsai.sdk:sharedview-kit:1.0.0.5")
            // 未签名包重签：APK v2/v3 签名直接用 Google 的 apksig（AGP 内部同款，离线可用）
            implementation("com.android.tools.build:apksig:8.1.2")
        }
    }
}

android {
    namespace = "com.panl.installer"
    compileSdk = 37

    defaultConfig {
        // 必须与系统安装器一致：这是替换 /system_ext/priv-app/PackageInstaller 的前提
        applicationId = "com.android.packageinstaller"
        minSdk = 34
        targetSdk = 37
        // 高于系统自带 17.7.4 (17700004)，模块覆盖 / 覆盖安装时才能生效
        // 版本规则：从 3.7.0 起，**每次改动 versionName 只加 patch（3.7.0 → 3.7.1 → …）**；
        // versionCode 每次迭代 **+10**（3.7.72 起：109000001 → 109000011 → …；更早是 +1000000），
        // 且必须 ≥ 系统预装的 17700004，否则 PMS 会拒绝覆盖安装
        // （System app cannot be downgraded to older than its preloaded version）。
        versionCode = 109001011
        versionName = "3.8.73"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        getByName("release") {
            // R8 tree-shaking：dex 占了 APK 的 90%+，只保留真正用到的库代码。
            // 规则见 proguard-rules.pro —— 关键是不混淆、不优化，只做裁剪。
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // 构建产物随后用 AOSP testkey 重新签名（见 tools/sign.sh）
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}
