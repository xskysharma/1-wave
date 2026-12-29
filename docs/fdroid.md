# F-Droid candidate build

This is an **upstream build option**, not an F-Droid listing or an accepted package. The current candidate starts at the published `v2.0.15` source commit `47bb97bc3e7583e90022fbf2cfc7e045ddfd2bcb` (`versionName=2.0.15`, `versionCode=215` in `gradle.properties`). The ordinary GitHub and desktop builds are unchanged unless `-Pfdroid=true` is supplied to the Android build.

## Distribution policy

- Phones/tablets retain `app.bbmplay.player`; TV retains `app.bbmplay.tv`. The phone package is the proposed initial F-Droid application; TV is tested separately and would require its own listing/build recipe if requested.
- `-Pfdroid=true` marks the app as repository-managed. The manifest overlay removes the package-installer permissions, boot scheduling permission, updater service, install receiver, and installer-only file provider. The home update action is hidden; Settings states that F-Droid manages updates.
- The shared update engine does not start its polling coroutine, check releases, download APKs or launch installation when the platform is store-managed. Android also cancels any old update job/notification. The `YoutubeDL.updateYoutubeDL` path is disabled; the library restores its bundled reader before initialising. The pinned reader supports `--ignore-config`, `--no-plugin-dirs`, `--no-remote-components` and `--no-update`; the F-Droid request adds these to prevent external configuration, plugin discovery, remote code fetches and self-updates. The bundled local QuickJS still works. No runtime reader update or executable fetch is requested by this variant.
- The Android release is deliberately unsigned, even if a local release key is configured. F-Droid decides signing; no keys, passwords, API tokens or proprietary services are required for the build. Existing GitHub and F-Droid installations signed by different certificates cannot be installed over one another, even though the package IDs match. Export a library backup before switching channels if an uninstall is required. Do not ask users to disable Android signature verification.

## Rebuild from a clean source checkout

Required: JDK 21; Android SDK platform `android-37.2`, build tools `37.0.0`; NDK r28c `28.2.13676358`; Git, Bash, make, C toolchain support, and unzip. The Android Gradle plugin, Kotlin, Gradle and library versions are pinned in the version catalog and wrapper. The wrapper distribution's SHA-256 is pinned to the official Gradle checksum.

```sh
sdkmanager "platforms;android-37.2" "build-tools;37.0.0" "ndk;28.2.13676358"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
# Source can also be supplied by F-Droid's existing FFmpeg srclib.
git clone --filter=blob:none --no-checkout https://github.com/FFmpeg/FFmpeg.git /tmp/wave-ffmpeg
git -C /tmp/wave-ffmpeg checkout --detach 76c070aa057b590b75343e848f8b98b03c496572
bash packaging/fdroid-native.sh /tmp/wave-ffmpeg
bash gradlew --no-daemon -Pfdroid=true :android:assemblePhoneRelease :android:assembleTvRelease
bash packaging/fdroid-check-reader.sh
bash packaging/fdroid-check-apk.sh android/build/outputs/apk/phone/release/*-unsigned.apk app.bbmplay.player
bash packaging/fdroid-check-apk.sh android/build/outputs/apk/tv/release/*-unsigned.apk app.bbmplay.tv
```

The reproducible-source native build script verifies the peeled FFmpeg `n9.0.3` commit and NDK version, requires a clean FFmpeg source checkout, and builds both ARM libraries out of tree using the existing `packaging/sound.sh`. FFmpeg is built from source, rather than downloaded as a binary. The source checkout must be supplied before the build; the script makes no network fetches for the native Android path.

## Dependency provenance and release review

- FFmpeg source: [upstream n9.0.3](https://github.com/FFmpeg/FFmpeg/tree/76c070aa057b590b75343e848f8b98b03c496572), LGPL-3.0 configuration, all flags in `packaging/sound.sh`.
- Android reader: the existing free software Maven Central dependency `io.github.junkfood02.youtubedl-android:library:0.18.1` ([upstream code](https://github.com/yausername/youtubedl-android/tree/d725d5c9a18c3a99a13ee0308bf78275dc310760)). Its published AAR SHA-256 is `579b5fb480892b1abc2b218c2089699d52759cc8d7ba256bf876453f0365faef`; `fdroid-check-reader.sh` verifies the actual Gradle-cached artifact against this value. Its bundled reader is yt-dlp `2025.11.12` (source `335653be82d5ef999cfc2879d005397402eebec1`, raw `res/raw/ytdlp` SHA-256 `89a0d9058ea9018e380b7771898ff46e393a1986dcd13fef331693c87ce1fca4`), verified against the actual Maven artifact and the upstream copy. The AAR contains a bundled Python/yt-dlp/QuickJS runtime; it is not a fresh build of Python from source in this repository. Document its license/source provenance to reviewers and replace it with a source-built dependency if they require that. The F-Droid candidate cannot fetch newer reader code at runtime.
- NewPipe Extractor `com.github.TeamNewPipe:NewPipeExtractor:v0.27.2` is free software fetched through JitPack, as in the regular build. Its pinned upstream version and JitPack use need normal F-Droid dependency review (a source-built alternative may be requested). Inspect the transitive graph and corresponding source/licenses before submission; the existence of a published version is not a complete dependency audit.
- [Official F-Droid inclusion policy](https://f-droid.org/docs/Inclusion_Policy/) requires free software dependencies and source availability. Unlike this candidate, the existing GitHub build automatically downloads updated reader scripts and APKs. Existing F-Droid yt-dlp apps demonstrate that the library is not necessarily disqualifying, but do not guarantee approval of this app.
- Some features depend on third-party online services; disclose the applicable `NonFreeNet` anti-feature to F-Droid reviewers (for example YouTube Music/lyrics/catalogue services). Local playback does not require a 1-wave account. Do not promise access to copyrighted content, ad-free third-party services, or lossless playback for all online sources.
- Fastlane metadata lives under `fastlane/metadata/android/en-US/`. Existing project icon and illustrative interface screenshots are reused; replace outdated screenshots with current, rights-cleared examples for the final store listing. If the release number is bumped, add the matching versionCode changelog file.

## Reproducibility gate (not yet demonstrated)

Rebuild twice from independent clean checkouts at the same commit with the same fixed JDK/SDK/NDK, source dependencies, Gradle wrapper and both ARM ABIs. Use the same build commands above; copy the resulting unsigned APKs outside each checkout. Compare complete APK bytes, not merely package metadata:

```sh
bash packaging/fdroid-check-apk.sh /path/to/build-A/phone-unsigned.apk app.bbmplay.player /path/to/build-B/phone-unsigned.apk
bash packaging/fdroid-check-apk.sh /path/to/build-A/tv-unsigned.apk app.bbmplay.tv /path/to/build-B/tv-unsigned.apk
```

The script fails when package/manifest policy, native ABI coverage, unsigned status or byte-for-byte comparison fails. If comparison fails, isolate differences with `diffoscope` (especially FFmpeg native outputs, ZIP timestamps, DEX/resource packaging and toolchain metadata). Byte-identical independent builds have **not** been established. F-Droid's reproducible developer-signature verification, if desired, requires a separate matching signed upstream F-Droid artifact and review of F-Droid's `Binaries`/`AllowedAPKSigningKeys` configuration; the ordinary GitHub APK is a different build and must not be used as a matching artifact.

## Automated checks and submission

The manual/pull-request `F-Droid candidate checks (unsigned only)` workflow builds both unsigned release variants from pinned FFmpeg source and checks package IDs, ABIs and merged permissions/components. It runs the policy unit tests on phone and TV in both the F-Droid and regular GitHub build modes. It publishes no release, no APK, and no tag. A green run is necessary but not sufficient for inclusion.

After review, commit the changes on a separate upstream branch and make a reviewed, published version/tag. Prepare a phone build recipe in the [F-Droid data repository](https://gitlab.com/fdroid/fdroiddata) for that exact source commit, `subdir: android`, Gradle flavor `phone`, `gradleprops: [fdroid=true]`, NDK r28c, and FFmpeg srclib at the commit above. The recipe must supply the srclib and run `packaging/fdroid-native.sh` from the upstream root before Gradle, then verify the pinned reader and unsigned APK. The F-Droid maintainer will confirm builder availability for this SDK/AGP version, any source-build requirements, appropriate license/anti-feature metadata, and signing. Submit via F-Droid's official inclusion/review process; do not claim publication until a package appears in the official repository.
