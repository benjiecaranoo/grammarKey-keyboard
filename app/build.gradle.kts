import java.time.ZoneOffset
import java.util.Base64
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Every build gets its own stamp and an increasing version code. Both can be
// pinned with -PbuildStamp=... -PversionCode=..., which is how the single-ABI
// variant is made to carry the same version as the full build.
val buildStamp: String = (project.findProperty("buildStamp") as String?)
    ?: ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss\'Z\'"))
val buildEpoch: Long = System.currentTimeMillis() / 1000L
val versionCodeOverride: Int? = (project.findProperty("versionCode") as String?)?.toInt()
val variantName: String = (project.findProperty("variant") as String?)?.takeIf { it.isNotBlank() } ?: ""
val variantSuffix: String = if (variantName.isEmpty()) "" else "-$variantName"

// The version that goes into the file names: gkey-v1.0.zip
val appVersion: String = (project.findProperty("appVersion") as String?) ?: "1.0"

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
        // Never fall behind an already shipped build. Hand-pinned codes can
        // sit ahead of the clock (e.g. 1.2 was 1799100000), and Android
        // rejects a lower versionCode as a downgrade.
        versionCode = versionCodeOverride ?: maxOf(buildEpoch.toInt(), 1799200000)
        versionName = appVersion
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

    // Native libraries are extracted at install time instead of being mapped
    // from the APK. That keeps the app installable on devices with 16 KB memory
    // pages, where a library stored at a 4 KB zip offset cannot be loaded.
    packaging {
        jniLibs {
            useLegacyPackaging = true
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
    rename { "gkey$variantSuffix-v$appVersion.apk" }
}

// Every build ships a zip that carries the same version as the APK inside it,
// so a download folder never mixes up two builds.
tasks.register<Zip>("zipVersionedApk") {
    group = "distribution"
    description = "Packs the versioned APK into a zip named after the same build."
    dependsOn("copyVersionedApk")
    from(layout.buildDirectory.dir("outputs/apk/versioned")) {
        include("gkey$variantSuffix-v$appVersion.apk")
    }
    archiveFileName.set("gkey$variantSuffix-v$appVersion.zip")
    destinationDirectory.set(layout.buildDirectory.dir("outputs/apk/zip"))
}

// The sources for the same build, packaged the same way.
tasks.register<Zip>("zipSource") {
    group = "distribution"
    description = "Packs the project sources into a zip named after the build."
    from(rootDir) {
        exclude(
            "**/build/**", "**/build-*/**", "**/.gradle/**", "**/.idea/**",
            "**/local.properties", "**/jniLibs/**", "**/*.iml", "**/.DS_Store",
            "**/*.o", "**/*.temp-stream-*"
        )
    }
    archiveFileName.set("gkey-src-v$appVersion.zip")
    destinationDirectory.set(layout.buildDirectory.dir("outputs/apk/zip"))
}
