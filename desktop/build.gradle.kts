plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.jbcompose)
}

sourceSets["main"].kotlin.srcDir("../shared/src")
sourceSets["main"].resources.srcDir("../shared/res")
sourceSets["main"].resources.srcDir("../shared/words")

tasks.withType<Test> { testLogging { showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }; maxHeapSize = "2g" }

kotlin {
    jvmToolchain(21)
    compilerOptions { freeCompilerArgs.addAll("-opt-in=androidx.compose.material3.ExperimentalMaterial3Api", "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi") }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(libs.jb.material3)
    // On Windows the pictures go the way Chrome takes as well: the direct one to Direct3D 12 drops parts of a rich picture on some graphics chips.
    if (System.getProperty("os.name").startsWith("Windows")) runtimeOnly("org.jetbrains.skiko:skiko-awt-runtime-angle-windows-${if (System.getProperty("os.arch") in listOf("aarch64", "arm64")) "arm64" else "x64"}:${libs.versions.skiko.get()}")
    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.okhttp)
    implementation(libs.okhttp.doh)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.swing)
    implementation(libs.newpipe.extractor)
    implementation(libs.haze)
    implementation(libs.jna.platform)
    implementation(libs.dbus)
    implementation(libs.dbus.unix)
    testImplementation(libs.junit)
    testImplementation(compose.desktop.uiTestJUnit4)
}

compose.desktop {
    application {
        mainClass = "app.bbmplay.MainKt"
    }
}

tasks.register("classpath") { val c = sourceSets["main"].runtimeClasspath; dependsOn("classes"); val out = layout.buildDirectory.file("classpath.txt"); doLast { out.get().asFile.writeText(c.asPath) } }

// No external crates. Developer machines without rustc keep the shared JVM path.
val nativeSortDir = layout.buildDirectory.dir("waveSort")
val rustAvailable = System.getenv("PATH").orEmpty().split(File.pathSeparator)
    .any { File(it, if (File.separator == "\\") "rustc.exe" else "rustc").isFile }
if (rustAvailable) {
    val sortTest = layout.buildDirectory.file("wave-sort-test" + if (File.separator == "\\") ".exe" else "")
    val compileSortTest by tasks.registering(Exec::class) {
        inputs.file("wave_sort.rs")
        outputs.file(sortTest)
        commandLine("rustc", "--edition=2021", "--test", "wave_sort.rs", "-o", sortTest.get().asFile)
    }
    val checkSort by tasks.registering(Exec::class) {
        dependsOn(compileSortTest)
        commandLine(sortTest.get().asFile.absolutePath)
    }
    val buildSort by tasks.registering(Exec::class) {
        inputs.file("wave_sort.rs")
        val binary = nativeSortDir.get().file("native/" + System.mapLibraryName("wave_sort")).asFile
        outputs.file(binary)
        doFirst { binary.parentFile.mkdirs() }
        commandLine("rustc", "--edition=2021", "--crate-type=cdylib", "-O", "wave_sort.rs", "-o", binary)
    }
    // Speech to text for the search. Its one crate is pinned in Cargo.lock.
    val nativeVoiceDir = layout.buildDirectory.dir("waveVoice")
    val voiceLibrary = nativeVoiceDir.get().file("native/" + System.mapLibraryName("wave_voice")).asFile
    val voiceTarget = layout.buildDirectory.dir("voice-target").get().asFile
    val buildVoice by tasks.registering(Exec::class) {
        inputs.files("voice/Cargo.toml", "voice/Cargo.lock", "voice/src/lib.rs"); outputs.file(voiceLibrary)
        workingDir("voice"); commandLine("cargo", "build", "--release", "--locked", "--target-dir", voiceTarget)
        doLast { File(voiceTarget, "release/" + voiceLibrary.name).copyTo(voiceLibrary, overwrite = true) }
    }
    sourceSets["main"].resources.srcDir(nativeSortDir)
    sourceSets["main"].resources.srcDir(nativeVoiceDir)
    tasks.named("processResources") { dependsOn(buildSort, buildVoice) }
    tasks.named("test") { dependsOn(checkSort) }
}
