/*
 * 轻账 - 本地记账应用
 *
 * 作者: StarLeaf·Roxy (星河一叶Roxy)
 * 邮箱: ck_xuv@vip.qq.com
 * 日期: 2026-10-31
 * 协议: Apache License 2.0
 *
 * 文件: build.gradle.kts
 * 说明: 应用模块构建配置
 */

import java.util.Properties
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    // 生活模块的模板字段配置与记录值是变结构 JSON，需要强类型序列化。
    // 选 kotlinx-serialization 而非 Gson：编译期生成、无反射、与 Kotlin 空安全一致。
    id("org.jetbrains.kotlin.plugin.serialization")
}

/**
 * 签名配置来源。
 *
 * 先找 signing.properties（模板里的历史名字），再找 keystore.properties
 * （仓库里实际在用的名字）。两者都放 .gitignore，不在版本库里。
 *
 * 早先只读 signing.properties，而文件实际叫 keystore.properties，
 * 结果 signingConfigs 为空、release 的 signingConfig 是 null，
 * Gradle 报 BUILD SUCCESSFUL 却**不产出 APK** —— 这是个静默失败，
 * 只看退出码永远发现不了，必须核对产物文件。
 */
val signingProperties = Properties().apply {
    listOf("signing.properties", "keystore.properties")
        .map { rootProject.file(it) }
        .firstOrNull { it.exists() }
        ?.inputStream()
        ?.use { load(it) }
}

if (signingProperties.isEmpty) {
    logger.warn("警告：未找到 signing.properties / keystore.properties，release 构建将没有签名，不会产出可安装的 APK")
}

android {
    namespace = "com.black2716.paysnap"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.black2716.paysnap"
        minSdk = 26
        targetSdk = 34
        versionCode = 20
        versionName = "1.4.0"
        resourceConfigurations += listOf("zh", "en")
    }

    signingConfigs {
        if (signingProperties.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(signingProperties.getProperty("storeFile"))
                storePassword = signingProperties.getProperty("storePassword")
                keyAlias = signingProperties.getProperty("keyAlias")
                keyPassword = signingProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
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
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        // Robolectric 需要真实的资源与清单才能启动 Android 运行时，
        // 否则 Context / Room 相关的单元测试拿不到可用的 Application。
        unitTests.isIncludeAndroidResources = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Robolectric 在测试 JVM 里会往 user.home 写下载锁与 android-all 缓存。
// 受限账户的 user.home 不可写，会导致 "Couldn't create lock file"；
// 这里把测试 JVM 的 user.home 指到工程内的可写目录，并让依赖解析走国内镜像。
val robolectricHome = rootProject.layout.projectDirectory.dir(".robolectric-home").asFile
val testTmpDir = rootProject.layout.projectDirectory.dir(".robolectric-home/tmp").asFile
tasks.withType<Test>().configureEach {
    doFirst {
        robolectricHome.mkdirs()
        testTmpDir.mkdirs()
    }
    systemProperty("user.home", robolectricHome.absolutePath)
    systemProperty("java.io.tmpdir", testTmpDir.absolutePath)
    systemProperty("robolectric.dependency.repo.url", "https://maven.aliyun.com/repository/central")
    systemProperty("robolectric.dependency.repo.id", "aliyun-central")

    // 可选：完全离线的 Robolectric 运行方式。
    // 传入 -ProbolectricOfflineDir=<含 android-all-instrumented-*.jar 的目录> 时启用，
    // 默认不启用（此时 Robolectric 按需从上面的镜像下载）。CI 或受限网络环境用它。
    providers.gradleProperty("robolectricOfflineDir").orNull?.let { dir ->
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.dependency.dir", dir)
    }
}

dependencies {
    // 生活模块：模板字段配置与记录值都是变结构 JSON。
    // 选它而非 Gson：编译期生成序列化器、无反射、与 Kotlin 空安全一致，
    // 且能配 ignoreUnknownKeys 让旧数据在新版本下仍可读。
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.navigation:navigation-compose:2.8.5")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("net.lingala.zip4j:zip4j:2.11.5")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")

    // 以下四项为「仓储层单元测试」新增，版本全部写死，理由见 docs/OPTIMIZATION.md 第三轮。
    //   robolectric            : 在 JVM 上跑 Android 运行时，让 Room/Context 可用（避免开模拟器）
    //   androidx.test:core-ktx : Robolectric 依赖的 ApplicationProvider 来源
    //   room-testing           : 官方提供的内存数据库测试辅助
    //   kotlinx-coroutines-test: runTest 驱动 suspend 仓储方法
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.room:room-testing:2.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}
