#!/usr/bin/env bash
# Check built store-managed APKs, and optionally compare independent unsigned builds.
set -euo pipefail
apk="$1"
package="$2"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK path}"
tools="$ANDROID_HOME/build-tools/37.0.0"
aapt="$tools/aapt2"
test -x "$aapt"
"$aapt" dump badging "$apk" | grep -F "package: name='$package'"
manifest="$("$aapt" dump xmltree "$apk" --file AndroidManifest.xml)"
if grep -Eq 'REQUEST_INSTALL_PACKAGES|UPDATE_PACKAGES_WITHOUT_USER_ACTION|RECEIVE_BOOT_COMPLETED|\.(Lookout|Installed)|androidx\.core\.content\.FileProvider' <<< "$manifest"; then
    echo "Store-managed APK still exposes a self-updater" >&2
    exit 1
fi
for abi in arm64-v8a armeabi-v7a; do
    unzip -Z1 "$apk" | grep -Fx "lib/$abi/libffmpeg.so"
done
if "$tools/apksigner" verify "$apk" >/dev/null 2>&1; then
    echo "Expected an unsigned APK for F-Droid's signing pipeline" >&2
    exit 1
fi
sha256sum "$apk"
if [ "$#" -ge 3 ]; then
    sha256sum "$3"
    if ! cmp -s -- "$apk" "$3"; then
        echo "Unsigned APKs differ; reproducibility not established" >&2
        exit 1
    fi
    echo "Independent unsigned APKs are byte-identical"
fi
