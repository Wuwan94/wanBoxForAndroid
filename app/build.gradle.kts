// @author 雾晚
@file:Suppress("UnstableApiUsage")

import java.time.Duration
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

plugins {
    id("com.android.application")
    id("com.google.devtools.ksp")
    id("kotlin-parcelize")
    id("org.jetbrains.kotlin.plugin.compose")
}

setupApp()

// AGP 9 的 AndroidSourceSet 不再接受 Provider，配置期固定为构建目录下的 File。
val generatedLicenseAssets = layout.buildDirectory.dir("generated/assets/rootLicense").get().asFile
// @author 雾晚 (geo 代际): 配置阶段只读一次 .geo-assets/current，整次构建固定使用这一代的目录，
// GeoIP / GeoSite / geo-provenance.json 不会跨两次指针读取而混搭。指针由
// tools/prepare_geo_assets.py 在整代校验后用一次 os.replace 切换；上一代保留到下一次切换。
// 指针缺失时不加 Geo 资产目录（与此前“未落盘”行为一致，由 check_keep_features 提示）。
val geoAssetsGeneration = rootProject.file(".geo-assets/current").takeIf { it.isFile }?.let { pointer ->
    val id = pointer.readLines().firstOrNull { it.startsWith("current ") }?.removePrefix("current ")?.trim()
    if (id == null || !Regex("[0-9a-f]{24}").matches(id)) {
        throw GradleException("Invalid .geo-assets pointer; rerun buildScript/lib/assets.sh")
    }
    rootProject.file(".geo-assets/generations/$id/assets").also {
        if (!it.isDirectory) throw GradleException("Geo generation $id is missing; rerun buildScript/lib/assets.sh")
    }
}
// @author 雾晚 (B 路线 · 体积预算): 瘦管理器构建开关。
//   ./gradlew assembleRelease -PwanboxThin=true
// 该产物不含 lib/libgojni.so：核心只随 root 模块分发，管理器改为通过 wanboxctl / 回环 HTTP 驱动它。
// 默认构建使用瘦管理器；仅诊断嵌入核心时显式传 -PwanboxThin=false。
val wanboxThin: Boolean = providers.gradleProperty("wanboxThin").map { it.toBoolean() }.getOrElse(true)
val generateRootLicenseAsset by tasks.registering(Copy::class) {
    from(rootProject.layout.projectDirectory.file("LICENSE"))
    into(generatedLicenseAssets)
}

android {
    defaultConfig {
        resourceConfigurations += listOf("en-rUS", "zh-rCN", "zh-rHK", "zh-rTW")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionName = requireMetadata().getProperty("VERSION_NAME")
        versionCode = apkVersionCode(
            requireMetadata().getProperty("VERSION_CODE").toInt(),
            requireMetadata().getProperty("VERSION_NAME")
        )
        // @author 雾晚 (B 路线): 运行时能力闸门（见 io.nekohasekai.sagernet.core.CoreRuntime）。
        buildConfigField("boolean", "WITH_CORE", (!wanboxThin).toString())
        // B5（N2）：诊断包 README 用原始版本码（未经 apkVersionCode 变换）
        // 与内核版本。PRE_VERSION_NAME / PRE_VERSION_CODE_RAW 由 buildSrc 的
        // setupApp 按 flavor 设置（稳定版为空/0，预览 flavor 为真值），这里不重复定义。
        buildConfigField("int", "VERSION_CODE_RAW", requireMetadata().getProperty("VERSION_CODE"))
        buildConfigField("String", "SINGBOX_VERSION", "\"${requireMetadata().getProperty("SINGBOX_VERSION")}\"")
    }
    // Internal x86_64 verification is never a published ABI.
    if (providers.gradleProperty("wanboxReleaseTests").isPresent) {
        testBuildType = "release"
        // @author 雾晚: external test APKs need stable shared APIs; shipping builds omit these rules.
        buildTypes.named("release") { proguardFiles("proguard-release-tests.pro") }
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
    }
    // phase2: opt-in "benchmark" build type for :benchmark (Macrobenchmark / Baseline Profile).
    // Same as release but debug-signed; only created with -PwanboxBenchmark=true, so release
    // signing, package name and the default variants are unchanged.
    if (providers.gradleProperty("wanboxBenchmark").orNull == "true") {
        buildTypes.create("benchmark") {
            initWith(buildTypes.getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            isDebuggable = false
        }
    }
    ksp {
        arg("room.incremental", "true")
        arg("room.schemaLocation", "$projectDir/schemas")
    }
    bundle {
        language {
            enableSplit = false
        }
    }
    buildFeatures {
        buildConfig = true
        viewBinding = true
        aidl = true
        compose = true
    }
    namespace = "io.nekohasekai.sagernet"
    packaging {
        jniLibs {
            // @author 雾晚: compressed APK and extracted Root PIE in nativeLibraryDir.
            useLegacyPackaging = true
            // @author 雾晚: the standalone core belongs to the module, not the manager APK.
            // Keep executableSo outputs for module packaging and all JNI/plugin libraries.
            excludes += "**/librootbox.so"
            // @author 雾晚 (B 路线): 瘦管理器剔除内嵌核心（APK 内 ~15.8MB），核心只随模块分发。
            if (wanboxThin) excludes += "**/libgojni.so"
            // Compose 最小试点: androidx.graphics:graphics-path 是 ui-graphics 的传递依赖，
            // 其 AAR 自带 libandroidx.graphics.path.so（仅 PathIterator 的 API<34 回退使用）。
            // 瘦管理器 APK 不允许携带任何 native 库，且当前试点只渲染 Text，不触发 PathIterator。
            excludes += "**/libandroidx.graphics.path.so"
        }
        // @author 雾晚 (size-budget): AGP 8.x stores classes.dex uncompressed by default;
        // forcing legacy packaging deflates it again (~4.12 MB -> ~1.92 MB in APK).
        // Pure download-size win on Android 12+ (minSdk 31): ART dexopt re-encodes
        // the dex at install time either way, runtime behaviour is unchanged.
        dex {
            useLegacyPackaging = true
        }
    }
    androidResources {
        generateLocaleConfig = true
    }
    sourceSets.named("main") {
        assets.srcDir(generatedLicenseAssets)
        geoAssetsGeneration?.let { assets.srcDir(it) }
    }
    sourceSets.named("androidTest") {
        assets.srcDir("schemas")
    }
}

// Keep a hanging unit test from blocking the whole CI job: fail the task and
// surface the stuck test class instead of waiting for the 6-hour job limit.
tasks.withType<Test>().configureEach {
    timeout.set(Duration.ofMinutes(10))
    failFast = true
}

// R1-CI layer 3: connected Android test task timeout (DeviceProviderInstrumentTestTask is not
// a Gradle Test task, so tasks.withType<Test>() above does not cover it). A watchdog started in
// doFirst (task execution thread) force-stops the instrumentation packages over adb after the
// budget so a blocked `am instrument` cannot hang forever; doLast cleans up on normal completion.
tasks.matching { it.name.startsWith("connected") && it.name.endsWith("AndroidTest") }.configureEach {
    val connectedTaskName = name
    val budgetMinutes = (findProperty("wanboxConnectedTestTimeoutMin") as String?)?.toLongOrNull() ?: 12L
    timeout.set(Duration.ofMinutes(budgetMinutes))
    doFirst {
        val finished = AtomicBoolean(false)
        val timeoutPackages = mutableListOf<String>()
        runCatching {
            val t = this as com.android.build.gradle.internal.tasks.DeviceProviderInstrumentTestTask
            timeoutPackages.add(t.testData.get().applicationId.get())
            timeoutPackages.add(t.testData.get().testedApplicationId.get())
        }
        val adbBin = System.getenv("ANDROID_HOME")?.let { File(it, "platform-tools/adb") }
            ?.takeIf { it.canExecute() }?.absolutePath ?: "adb"
        val serial = System.getenv("ANDROID_SERIAL")?.takeIf { it.isNotBlank() }
        val baseCmd = if (serial != null) listOf(adbBin, "-s", serial) else listOf(adbBin)
        val pool = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "connected-test-watchdog-$connectedTaskName").apply { isDaemon = true }
        }
        pool.schedule({
            if (!finished.get()) {
                logger.error(
                    "[CI-TEST-TIMEOUT] Gradle task {} exceeded {} min; killing instrumentation packages {} to unblock am instrument",
                    connectedTaskName, budgetMinutes, timeoutPackages
                )
                timeoutPackages.distinct().forEach { pkg ->
                    runCatching {
                        ProcessBuilder(baseCmd + listOf("shell", "am", "force-stop", pkg)).start()
                            .waitFor(20, TimeUnit.SECONDS)
                    }
                }
            }
        }, budgetMinutes, TimeUnit.MINUTES)
        extensions.extraProperties.set("watchdogFinished", finished)
        extensions.extraProperties.set("watchdogPool", pool)
    }
    doLast {
        if (extensions.extraProperties.has("watchdogFinished")) {
            (extensions.extraProperties.get("watchdogFinished") as AtomicBoolean).set(true)
            (extensions.extraProperties.get("watchdogPool") as ScheduledExecutorService).shutdownNow()
        }
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(generateRootLicenseAsset)
}

dependencies {

    // @author 雾晚: P1 骨架，core 模块先接入编译，业务逻辑仍留在原处。
    implementation(project(":core-domain"))
    testImplementation(project(":core-testing"))

    // @author 雾晚: the native build produces this single, explicit dependency.
    // 编译期仍需 libcore.aar 里的类型（SpeedTestResult / BoxInstance 等），
    // 但瘦构建（-PwanboxThin=true）会在打包阶段剔除 libgojni.so，产物不含任何 native 库。
    implementation(files("libs/libcore.aar"))

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.recyclerview:recyclerview:1.3.0")
    implementation("androidx.activity:activity-ktx:1.13.0")
    // Compose 试点：仅 layout_mtu_help 使用 ComposeView，其余页面保持 View/AppCompat。
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    // @Preview 仅供 Android Studio 预览；预览函数放在 src/debug，release/benchmark 不打包 tooling。
    debugImplementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.13.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.fragment:fragment-ktx:1.9.2")
    implementation("androidx.browser:browser:1.5.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.navigation:navigation-fragment-ktx:2.9.8")
    implementation("androidx.navigation:navigation-ui-ktx:2.9.8")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.work:work-multiprocess:2.12.0")

    implementation("com.google.android.material:material:1.12.0")
    // phase2: lets sideloaded APKs install the baseline profile (app/src/main/baseline-prof.txt)
    implementation("androidx.profileinstaller:profileinstaller:1.4.0")
    implementation("com.google.code.gson:gson:2.10.1")
    // @author 雾晚 (B 路线): 瘦管理器没有内嵌核心，.xz 资源解压改由纯 Java 实现（约 120KB dex）。
    implementation("org.tukaani:xz:1.10")

    implementation("com.github.jenly1314:zxing-lite:2.1.1")
    implementation("com.blacksquircle.ui:editorkit:2.6.0")
    implementation("com.blacksquircle.ui:language-base:2.6.0")
    implementation("com.blacksquircle.ui:language-json:2.6.0")

    implementation("com.squareup.okhttp3:okhttp:5.4.0")
    implementation("org.yaml:snakeyaml:2.7")
    implementation("com.github.daniel-stoneuk:material-about-library:3.2.0-rc01")
    implementation("com.jakewharton:process-phoenix:2.1.2")
    implementation("com.esotericsoftware:kryo:5.7.1")
    implementation("com.google.guava:guava:33.8.0-android")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
    // @author 雾晚: P2-17 在 JVM 上用真实 SQLite 跑 Room 迁移（无 Robolectric）。
    testImplementation("org.xerial:sqlite-jdbc:3.41.2.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    androidTestImplementation("androidx.test:runner:1.5.2")
    // v3.0.23-preview.2 复审 P3：弹窗插桩测试共用 core-testing 的单一截止时间轮询（JVM 单测见 core/testing）。
    androidTestImplementation(project(":core-testing"))
    androidTestImplementation("androidx.room:room-testing:2.7.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")

    implementation("androidx.room:room-runtime:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    implementation("com.github.MatrixDev.Roomigrant:RoomigrantLib:0.3.4")
    ksp("com.github.MatrixDev.Roomigrant:RoomigrantCompiler:0.3.4")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.3")
}
