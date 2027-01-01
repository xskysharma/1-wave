#!/bin/bash
# Signs 1-wave.app and puts it into a disk image, from which it is dragged into the Applications folder. Runs on a Mac only.
# Usage: mac.sh <folder with 1-wave.app> <out folder>
# With MAC_IDENTITY ("Developer ID Application: …", in a keychain that is open) it is signed under that name.
# With APPLE_ID, APPLE_TEAM_ID and APPLE_APP_PASSWORD as well, Apple checks it, and it opens on every Mac like any other app.
# With neither, it is signed for nobody: it runs, but at the first start macOS asks to allow it in System Settings.
set -euo pipefail
top="$(cd "$(dirname "$0")/.." && pwd)"; version="$(sed -n 's/^app\.version=//p' "$top/gradle.properties" | tr -d '\r')"
app="$(cd "$1" && pwd)/1-wave.app"; mkdir -p "$2"; out="$(cd "$2" && pwd)"; who="${MAC_IDENTITY:-}"; work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
image="$out/1-wave-$version-macOS-arm64.dmg"; plist="$app/Contents/Info.plist"

# What the system shows about the app, and the words beside its questions.
put() { /usr/libexec/PlistBuddy -c "Delete :$1" "$plist" >/dev/null 2>&1 || true; /usr/libexec/PlistBuddy -c "Add :$1 $2 $3" "$plist"; }
put LSMinimumSystemVersion string 13.0
put NSHighResolutionCapable bool true
put NSSupportsAutomaticGraphicsSwitching bool true
# Without these words macOS ends an app that listens.
put NSMicrophoneUsageDescription string "1-wave listens while you search by voice. What you say is understood on this Mac and goes nowhere."
put NSLocalNetworkUsageDescription string "1-wave looks for speakers and televisions in your home to play music on."
files="1-wave looks here for your music and keeps downloads here if you choose so."
for k in NSDownloadsFolderUsageDescription NSDocumentsFolderUsageDescription NSDesktopFolderUsageDescription NSRemovableVolumesUsageDescription NSNetworkVolumesUsageDescription NSAppleMusicUsageDescription; do put $k string "$files"; done
plutil -lint "$plist"

# From the inside out: every program and library first, then Java, then the app around them.
if [ -n "$who" ]; then how=(--force --timestamp --options runtime --sign "$who"); else how=(--force --timestamp=none --sign -); fi
find "$app/Contents" -type f > "$work/files"; n=0
while IFS= read -r f; do
  [ "$f" = "$app/Contents/MacOS/1-wave" ] && continue
  case "$(head -c 4 "$f" | xxd -p)" in
    cffaedfe|cafebabe) chmod u+w "$f"; codesign "${how[@]}" "$f" 2>>"$work/log" || { cat "$work/log"; exit 1; }; n=$((n + 1));;
  esac
done < "$work/files"
echo "$n programs and libraries signed"
codesign "${how[@]}" "$app/Contents/runtime"
codesign "${how[@]}" --entitlements "$top/packaging/mac.entitlements" "$app"
codesign --verify --deep --strict --verbose=1 "$app"

mkdir "$work/image"; ditto "$app" "$work/image/1-wave.app"; ln -s /Applications "$work/image/Applications"
if [ -z "$who" ]; then cat > "$work/image/First start.txt" <<'T'
1. Drag 1-wave onto the Applications folder.
2. Open 1-wave there. macOS says that it can't check the app. Close that message, and don't move the app to the Bin.
3. Open System Settings > Privacy & Security, scroll down and click Open Anyway beside 1-wave.
4. Open 1-wave once more and confirm. From then on it opens like any other app.
T
fi
rm -f "$image"
# The Mac's own search sometimes holds the fresh folder for a moment.
for try in 1 2 3 4 5; do hdiutil create -quiet -volname 1-wave -srcfolder "$work/image" -fs HFS+ -format ULFO -ov "$image" && break; [ $try -lt 5 ] || exit 1; sleep $((try * 3)); done
if [ -n "$who" ]; then
  codesign --force --timestamp --sign "$who" "$image"
  if [ -n "${APPLE_ID:-}" ] && [ -n "${APPLE_TEAM_ID:-}" ] && [ -n "${APPLE_APP_PASSWORD:-}" ]; then
    xcrun notarytool submit "$image" --apple-id "$APPLE_ID" --team-id "$APPLE_TEAM_ID" --password "$APPLE_APP_PASSWORD" --wait --output-format json > "$work/answer.json" || true
    cat "$work/answer.json"; id="$(plutil -extract id raw -o - "$work/answer.json" 2>/dev/null || true)"
    if [ "$(plutil -extract status raw -o - "$work/answer.json" 2>/dev/null)" != Accepted ]; then
      [ -z "$id" ] || xcrun notarytool log "$id" --apple-id "$APPLE_ID" --team-id "$APPLE_TEAM_ID" --password "$APPLE_APP_PASSWORD" || true
      echo "Apple did not accept the app"; exit 1
    fi
    xcrun stapler staple "$image"; spctl --assess --type open --context context:primary-signature --verbose "$image"
  else echo "Signed, but not checked by Apple: APPLE_ID, APPLE_TEAM_ID and APPLE_APP_PASSWORD are not all set"; fi
fi
hdiutil verify -quiet "$image"; ls -lh "$image"; shasum -a 256 "$image"
