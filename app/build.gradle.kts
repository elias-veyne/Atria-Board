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
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
