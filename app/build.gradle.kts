import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Every build gets its own stamp and an increasing version code.
val buildStamp: String = ZonedDateTime.now(ZoneOffset.UTC)
    .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss\'Z\'"))
val buildEpoch: Long = System.currentTimeMillis() / 1000L

android {
    namespace = "com.mcode.grammarkey"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mcode.grammarkey"
        minSdk = 24
        targetSdk = 34
        versionCode = buildEpoch.toInt()
        versionName = "1.0.0-build-$buildStamp"
        buildConfigField("String", "BUILD_STAMP", "\"$buildStamp\"")
        buildConfigField("long", "BUILD_EPOCH", "${buildEpoch}L")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013")
}


tasks.register<Copy>("copyVersionedApk") {
    group = "distribution"
    description = "Copies the debug APK to a file name that carries the build version."
    dependsOn("assembleDebug")
    from(layout.buildDirectory.dir("outputs/apk/debug/app-debug.apk"))
    into(layout.buildDirectory.dir("outputs/apk/versioned"))
    rename { "GrammarKey-1.0.0-build-$buildStamp.apk" }
}
