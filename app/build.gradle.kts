import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.yansheng.clash"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.yansheng.clash"
        minSdk = 30
        targetSdk = 34
        versionCode = (project.findProperty("versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "1.0.0"
        resourceConfigurations += listOf("zh", "en")
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = false
        }
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("WATCHMETA_KEYSTORE")
            if (!keystorePath.isNullOrBlank() && File(keystorePath).exists()) {
                storeFile = File(keystorePath)
                storeType = "PKCS12"
                storePassword = System.getenv("WATCHMETA_STORE_PASS") ?: "watchmeta"
                keyAlias = System.getenv("WATCHMETA_KEY_ALIAS") ?: "yansheng"
                keyPassword = System.getenv("WATCHMETA_KEY_PASS") ?: "watchmeta"
            }
        }
    }

    buildTypes {
        release {
            // 开启 R8 代码压缩与无用资源裁剪（大幅缩减 DEX/图标体积并加速冷启动，零功能阉割）
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val releaseSign = signingConfigs.getByName("release")
            signingConfig = if (releaseSign.storeFile != null) releaseSign else signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        dex {
            // 压缩 APK 内 classes.dex（从 ~3MB 降至 ~1.1MB），显著缩减安装包体积
            useLegacyPackaging = true
        }
        jniLibs {
            // 必须开启：确保 libmihomo.so 被解压到 nativeLibraryDir 并具备可执行权限
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/LICENSE*"
            excludes += "/META-INF/NOTICE*"
            excludes += "/META-INF/*.version"
            excludes += "/META-INF/androidx/**"
            excludes += "DebugProbesKt.bin"
            excludes += "kotlin/**/*.kotlin_builtins"
            excludes += "kotlin-tooling-metadata.json"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.05.00")
    implementation(composeBom)

    // Wear OS Compose Material 3 原生组件
    implementation("androidx.wear.compose:compose-foundation:1.5.3")
    implementation("androidx.wear.compose:compose-material3:1.5.3")
    implementation("androidx.wear.compose:compose-navigation:1.5.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    // Wear OS Ongoing Activity（表盘底部持续运行图标）
    implementation("androidx.wear:wear-ongoing:1.0.0")

    // Wear OS Tile 磁贴
    implementation("androidx.wear.tiles:tiles:1.4.1")
    implementation("androidx.wear.protolayout:protolayout:1.2.1")
    implementation("androidx.wear.protolayout:protolayout-material:1.2.1")
    implementation("androidx.wear.protolayout:protolayout-expression:1.2.1")
    implementation("com.google.guava:guava:33.3.1-android")

    // 协程与序列化
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Mihomo API 通信、订阅下载、局域网上传服务与二维码
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("com.google.zxing:core:3.5.3")
}
