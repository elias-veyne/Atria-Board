import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ndkVersionName = "26.3.11579264"

android {
    namespace = "com.atria.board"
    compileSdk = 35
    ndkVersion = ndkVersionName

    defaultConfig {
        applicationId = "com.atria.board"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
    }

    // Stable signing identity: GitHub Actions injects env vars, local builds may
    // use a gitignored keystore.properties. The keystore itself is never committed.
    val localSigning = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.isFile) f.inputStream().use { load(it) }
    }
    fun signingValue(prop: String, env: String): String? =
        localSigning.getProperty(prop) ?: System.getenv(env)

    val ksPath = signingValue("storeFile", "ATRIA_STORE_FILE")
    val ksStorePass = signingValue("storePassword", "ATRIA_KEYSTORE_PASSWORD")
    val ksAlias = signingValue("keyAlias", "ATRIA_KEY_ALIAS")
    val ksKeyPass = signingValue("keyPassword", "ATRIA_KEY_PASSWORD")
    val signingReady = !ksPath.isNullOrBlank() && File(ksPath).isFile &&
        !ksStorePass.isNullOrBlank() && !ksAlias.isNullOrBlank() && !ksKeyPass.isNullOrBlank()

    if (signingReady) {
        val storeFile = File(ksPath!!)
        val storePass = ksStorePass!!
        val alias = ksAlias!!
        val keyPass = ksKeyPass!!
        signingConfigs {
            create("stable") {
                this.storeFile = storeFile
                this.storePassword = storePass
                this.keyAlias = alias
                this.keyPassword = keyPass
            }
        }
    }

    buildTypes {
        debug {
            if (signingReady) signingConfig = signingConfigs.getByName("stable")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (signingReady) signingConfig = signingConfigs.getByName("stable")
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
        viewBinding = true
        compose = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

val buildRust by tasks.registering(Exec::class) {
    workingDir = rootProject.file("engine")
    commandLine(
        "cargo", "ndk",
        "-P", android.defaultConfig.minSdk!!.toString(),
        "-t", "arm64-v8a",
        "-t", "armeabi-v7a",
        "-t", "x86_64",
        "-o", layout.projectDirectory.dir("src/main/jniLibs").asFile.absolutePath,
        "build", "--release"
    )
    environment("ANDROID_NDK_HOME", android.sdkDirectory.resolve("ndk/$ndkVersionName").absolutePath)
    environment("ANDROID_NDK_ROOT", android.sdkDirectory.resolve("ndk/$ndkVersionName").absolutePath)
}

tasks.named("preBuild") {
    dependsOn(buildRust)
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Compose (settings/onboarding only)
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("androidx.test:core:1.6.1")
}
