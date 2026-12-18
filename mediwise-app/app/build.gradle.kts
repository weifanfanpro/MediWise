import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

/**
 * 从项目根目录的 local.properties 读取配置项。
 * 该文件不入版本库（已在 .gitignore 中），适合存放随环境变化的地址。
 */
fun localProperties(key: String): String? {
    val file = rootProject.file("local.properties")
    if (!file.exists()) return null
    val props = Properties()
    file.inputStream().use { stream -> props.load(stream) }
    return props.getProperty(key)?.takeIf { it.isNotBlank() }
}

android {
    namespace = "com.mediwise"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.mediwise"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 后端地址从 local.properties 读取，换网络环境时只改该文件、无需改代码。
        // 未配置时回落到模拟器地址 10.0.2.2（对应宿主机 localhost）。
        // 真机调试须填写电脑的局域网 IP，例如 http://192.168.1.10:8080
        val apiBaseUrl = localProperties("api.base.url") ?: "http://10.0.2.2:8080"
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        buildConfigField("String", "FILE_BASE_URL", "\"http://47.98.99.93:9000\"")
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
            buildConfigField("String", "API_BASE_URL", "\"http://47.98.99.93:8080\"")
            buildConfigField("String", "FILE_BASE_URL", "\"http://47.98.99.93:9000\"")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // 导航
    implementation(libs.androidx.navigation.compose)

    // 网络
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.gson)

    // 本地存储（Token / 设备号，使用同步的 SharedPreferences，避免 DataStore 异步初始化时序问题）

    // 图片加载
    implementation(libs.coil.compose)

    // 读取照片 EXIF 方向
    implementation(libs.androidx.exifinterface)

    // 相机拍照（药品识别）
    implementation(libs.androidx.camerax.core)
    implementation(libs.androidx.camerax.camera2)
    implementation(libs.androidx.camerax.lifecycle)
    implementation(libs.androidx.camerax.view)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
