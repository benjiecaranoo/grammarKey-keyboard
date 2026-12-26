import java.time.ZoneOffset
import java.util.Base64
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

// Signing key. Override with -PkeystorePath=... if you want your own.
val keystorePath: String = (project.findProperty("keystorePath") as String?)
    ?: "../keystore/grammarkey-debug.keystore"
val keystorePassword: String = (project.findProperty("keystorePassword") as String?) ?: "android"
val keystoreAlias: String = (project.findProperty("keystoreAlias") as String?) ?: "grammarkey"

// The signing key travels as base64 so it can live in the repository. The build
// unpacks it on first use, which keeps every clone on the same certificate.
val keystoreFile = file(keystorePath)
if (!keystoreFile.exists()) {
    val packed = File(keystoreFile.parentFile, keystoreFile.name + ".b64")
    if (packed.exists()) {
        keystoreFile.parentFile?.mkdirs()
        keystoreFile.writeBytes(Base64.getDecoder().decode(packed.readText().trim()))
    }
}

android {
    namespace = "com.mcode.grammarkey"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mcode.grammarkey"
        minSdk = 24
        targetSdk = 34
        // -Pabis=arm64-v8a builds a smaller APK for one device family.
        ndk {
            val requested = (project.findProperty("abis") as String?)
            if (!requested.isNullOrBlank()) abiFilters.addAll(requested.split(",").map { it.trim() })
        }
        versionCode = buildEpoch.toInt()
        versionName = "1.0.0-build-$buildStamp"
        buildConfigField("String", "BUILD_STAMP", "\"$buildStamp\"")
        buildConfigField("long", "BUILD_EPOCH", "${buildEpoch}L")
    }

    // A fixed signing key, so every build can upgrade the previous one.
    // Android refuses to replace an app signed with a different key, and the
    // auto-generated debug key disappears whenever the machine is reset.
    signingConfigs {
        create("stable") {
            storeFile = keystoreFile
            storePassword = keystorePassword
            keyAlias = keystoreAlias
            keyPassword = keystorePassword
        }
    }

    buildTypes {
        debug {
            if (keystoreFile.exists()) signingConfig = signingConfigs.getByName("stable")
        }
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
