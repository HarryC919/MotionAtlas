import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.androidx.room)
}

val amapArchive = rootProject.file(
    providers.gradleProperty("amapSdkZip").getOrElse("local-sdk/AMap_Android_SDK_All.zip"),
)
val amapKeyLine = Regex("""\s*(?:export\s+)?AMAP_API_KEY\s*=\s*(?:"([A-Za-z0-9]+)"|'([A-Za-z0-9]+)'|([A-Za-z0-9]+))(?:\s+#.*)?\s*""")
val amapKey = providers.fileContents(rootProject.layout.projectDirectory.file(".env"))
    .asText.orElse("").get().removePrefix("\uFEFF").lineSequence()
    .mapNotNull(amapKeyLine::matchEntire)
    .lastOrNull()?.groupValues?.drop(1)?.firstOrNull(String::isNotEmpty).orEmpty()
val unpackAmap = if (amapArchive.isFile) tasks.register<UnpackAmapSdk>("unpackAmapSdk") {
    archive.set(amapArchive)
    jar.set(layout.buildDirectory.file("generated/amap/amap.jar"))
    nativeLibraries.set(layout.buildDirectory.dir("generated/amap/jniLibs"))
} else null

android {
    namespace = "com.android.motionatlas"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.android.motionatlas"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["amapApiKey"] = if (unpackAmap != null) amapKey else ""
        buildConfigField("boolean", "AMAP_CONFIGURED", (unpackAmap != null && amapKey.isNotEmpty()).toString())
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    if (unpackAmap != null) implementation(files(unpackAmap.flatMap { it.jar }))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

room {
    schemaDirectory(layout.projectDirectory.dir("schemas").asFile.path)
}

val replayBaseline = rootProject.layout.projectDirectory.file("fixtures/replay_baseline.json")
tasks.withType<Test>().configureEach {
    inputs.file(replayBaseline).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("motionatlas.replayBaseline", replayBaseline.asFile.absolutePath)
}

abstract class GenerateReplayFixtureAsset : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val sourceFile: RegularFileProperty

    @get:OutputDirectory
    abstract val destination: DirectoryProperty

    @TaskAction
    fun copyFixture() {
        sourceFile.get().asFile.copyTo(destination.file("replay_baseline.json").get().asFile, overwrite = true)
    }
}

val generateDebugReplayFixture = tasks.register<GenerateReplayFixtureAsset>("generateDebugReplayFixture") {
    sourceFile.set(replayBaseline)
    destination.set(layout.buildDirectory.dir("generated/replay-fixture/debug"))
}

abstract class UnpackAmapSdk : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val archive: RegularFileProperty

    @get:OutputFile
    abstract val jar: RegularFileProperty

    @get:OutputDirectory
    abstract val nativeLibraries: DirectoryProperty

    @TaskAction
    fun unpack() {
        val jarName = "AMap3DMap_11.3.300_11.3.300.173_AMapSearch_9.8.1_AMapLocation_11.3.300_20261120.jar"
        val expected = mutableMapOf(jarName to jar.get().asFile)
        for (abi in listOf("arm64-v8a", "armeabi-v7a")) {
            for (lib in listOf("libAMapSDK_MAP_v11_3_300.so", "libapssdk.so")) {
                expected["$abi/$lib"] = nativeLibraries.file("$abi/$lib").get().asFile
            }
        }
        ZipFile(archive.get().asFile).use { download ->
            val sdk = requireNotNull(download.getEntry("AMap3DMap_AMapSearch_AMapLocation.zip")) {
                "Expected the official AMap Android SDK all-in-one download."
            }
            ZipInputStream(download.getInputStream(sdk)).use { entries ->
                while (true) {
                    val entry = entries.nextEntry ?: break
                    val file = expected.remove(entry.name) ?: continue
                    file.parentFile.mkdirs()
                    file.outputStream().use { entries.copyTo(it) }
                }
            }
        }
        check(expected.isEmpty()) { "Expected full AMap 3D Map SDK 11.3.300. Missing entries: ${expected.keys}." }
    }
}

androidComponents {
    onVariants { variant ->
        val renderer = if (unpackAmap == null) "routeOnly" else "amap"
        variant.sources.kotlin?.addStaticSourceDirectory("src/$renderer/kotlin")
        if (unpackAmap != null) {
            variant.sources.jniLibs?.addGeneratedSourceDirectory(
                unpackAmap,
                UnpackAmapSdk::nativeLibraries,
            )
        }
    }
    onVariants(selector().withBuildType("debug")) { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            generateDebugReplayFixture,
            GenerateReplayFixtureAsset::destination,
        )
    }
}
