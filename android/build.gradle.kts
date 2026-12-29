import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val keys = Properties().apply { rootProject.file("keystore/keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
val version = providers.gradleProperty("app.version").get()
// The repository-managed variant keeps both existing application IDs, but
// cannot install executable updates outside its package repository.
val fdroid = providers.gradleProperty("fdroid").map { it.toBooleanStrict() }.getOrElse(false)

/** The Android that tests run on, fetched like every other part. */
val robolectricAndroidAll = configurations.create("robolectricAndroidAll") { isTransitive = false }
val robolectricDir = layout.buildDirectory.dir("robolectric-deps")
val robolectricDeps = tasks.register<Sync>("robolectricDeps") { from(robolectricAndroidAll); into(robolectricDir) }

android {
    namespace = "app.bbmplay"
    compileSdk { this.version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "app.bbmplay.player"
        minSdk = 26
        targetSdk = 36
        versionCode = providers.gradleProperty("app.code").get().toInt()
        versionName = version
        buildConfigField("boolean", "FDROID", fdroid.toString())
        ndk { abiFilters += providers.gradleProperty("abi").getOrElse("arm64-v8a,armeabi-v7a").split(',') }
    }
    // Phones and tablets, and Android TV: two packages from one source.
    flavorDimensions += "device"
    productFlavors {
        create("phone") { dimension = "device"; buildConfigField("boolean", "TV", "false") }
        create("tv") { dimension = "device"; applicationId = "app.bbmplay.tv"; buildConfigField("boolean", "TV", "true") }
    }
    sourceSets["main"].kotlin.directories.add("../shared/src")
    sourceSets["main"].res.directories.add("../shared/res")
    sourceSets["main"].assets.directories.add("../licences")
    signingConfigs {
        create("release") {
            if (keys.isNotEmpty()) {
                storeFile = rootProject.file(keys.getProperty("storeFile")); storePassword = keys.getProperty("storePassword")
                keyAlias = keys.getProperty("keyAlias"); keyPassword = keys.getProperty("keyPassword")
            }
            enableV1Signing = true; enableV2Signing = true; enableV3Signing = true
        }
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (!fdroid && keys.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }
    if (fdroid) {
        // Both phone and TV build types get the permission/component removal overlay.
        sourceSets["debug"].manifest.srcFile("src/fdroid/AndroidManifest.xml")
        sourceSets["release"].manifest.srcFile("src/fdroid/AndroidManifest.xml")
        ndkVersion = "28.2.13676358"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging {
        jniLibs { useLegacyPackaging = true }
        resources { excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/*.kotlin_module") }
    }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.dependsOn(robolectricDeps); it.systemProperty("robolectric.graphicsMode", "NATIVE"); it.systemProperty("robolectric.dependency.dir", robolectricDir.get().asFile.absolutePath); it.maxHeapSize = "3g"; it.setForkEvery(1); it.testLogging { showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL } } } }
}

kotlin { compilerOptions { freeCompilerArgs.addAll("-opt-in=androidx.compose.material3.ExperimentalMaterial3Api", "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi") } }

dependencies {
    coreLibraryDesugaring(libs.desugar)
    implementation(libs.androidx.core)
    implementation(libs.androidx.window)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.animation)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.hls)
    implementation(libs.media3.session)
    implementation(libs.media3.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.okhttp)
    implementation(libs.okhttp.doh)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    implementation(libs.newpipe.extractor)
    implementation(libs.ytdlp.library)
    implementation(libs.haze)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation("androidx.test:core:1.7.0")
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    robolectricAndroidAll("org.robolectric:android-all-instrumented:16-robolectric-13921718-2-i7")
}
