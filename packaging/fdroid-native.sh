#!/usr/bin/env bash
# Build the Android audio tool from the exact reviewed FFmpeg source checkout.
# Usage: packaging/fdroid-native.sh /path/to/FFmpeg
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
source_dir="$(cd "$1" && pwd)"
expected=76c070aa057b590b75343e848f8b98b03c496572 # n9.0.3 peeled tag
ndk=28.2.13676358
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to Android NDK r28c}"
test "$(git -C "$source_dir" rev-parse HEAD)" = "$expected"
test -z "$(git -C "$source_dir" status --porcelain)"
test "$(sed -n 's/^Pkg.Revision[[:space:]]*=[[:space:]]*//p' "$ANDROID_NDK_HOME/source.properties" | tr -d '\r')" = "$ndk"
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
ln -s -- "$source_dir" "$work/ffmpeg"
# sound.sh's Android path has no other source fetches and compiles out of tree.
export SOURCE_DATE_EPOCH="$(git -C "$source_dir" log -1 --format=%ct)"
for arch in arm64 arm; do
    abi=arm64-v8a
    if [ "$arch" = arm ]; then abi=armeabi-v7a; fi
    bash "$root/packaging/sound.sh" "android-$arch" "$root/android/src/main/jniLibs/$abi/libffmpeg.so" "$work"
done
sha256sum "$root"/android/src/main/jniLibs/{arm64-v8a,armeabi-v7a}/libffmpeg.so
