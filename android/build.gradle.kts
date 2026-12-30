import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val keys = Properties().apply { rootProject.file("keystore/keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
val version = providers.gradleProperty("app.version").get()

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
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = providers.gradleProperty("app.code").get().toInt()
        versionName = version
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
            if (keys.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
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
    androidTestImplementation(libs.junit)
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    testImplementation(libs.robolectric)
    testImplementation("androidx.test:core:1.7.0")
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    robolectricAndroidAll("org.robolectric:android-all-instrumented:16-robolectric-13921718-2-i7")
}
