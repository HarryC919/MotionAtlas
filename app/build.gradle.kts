plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.ksp)
    alias(libs.plugins.androidx.room)
}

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
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
        compose = true
    }
}

dependencies {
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

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            generateDebugReplayFixture,
            GenerateReplayFixtureAsset::destination,
        )
    }
}
