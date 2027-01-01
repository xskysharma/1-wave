#!/bin/bash
# Makes the app's folder with its own Java and FFmpeg.
# Usage: app.sh <linux-x64|windows-x64|windows-arm64|macos-arm64> <ffmpeg program> <out folder>
# On a Mac the folder is 1-wave.app, and packaging/mac.sh signs it and makes the disk image.
set -euo pipefail
top="$(cd "$(dirname "$0")/.." && pwd)"; system="$1"; ffmpeg="$2"; out="$3"
version="$(sed -n 's/\r$//;s/^app\.version=//p' "$top/gradle.properties")"
work="$(mktemp -d)"; python="$(command -v python3 || command -v python)"
native() { if command -v cygpath >/dev/null; then cygpath -w "$1"; else echo "$1"; fi; }
"$python" "$top/packaging/prune.py" "$top/desktop/build/classpath.txt" "$(native "$work/input")" "$system"
mkdir "$work/input/parts"; cp "$ffmpeg" "$work/input/parts/"; cp "$top/licences/LICENCES.txt" "$work/input/parts/"
case "$system" in windows*) icon="$top/desktop/icons/1-wave.ico";; macos*) icon="$top/desktop/icons/1-wave.icns"; chmod 755 "$work/input/parts/ffmpeg";; *) icon="$top/desktop/icons/512.png"; chmod 755 "$work/input/parts/ffmpeg";; esac
mkdir -p "$out"
# Keep Windows startup independent of ZGC address space reservations.
if [[ "$system" == windows-* ]]; then
  heap=(--java-options -Xms96m --java-options -Xmx900m --java-options -XX:+UseG1GC --java-options -XX:G1PeriodicGCInterval=15000)
  # No notes about the start as on Linux (learn.sh): Java can only take them on the listener's own computer, and the start it does that in lasted 7.5 seconds instead of 3.6.
else
  heap=(--java-options -Xms192m --java-options -Xmx900m --java-options -XX:SoftMaxHeapSize=600m --java-options -XX:+UseZGC --java-options -XX:+ZGenerational --java-options -XX:ZCollectionInterval=10)
fi
made="$out/1-wave"; own=(--java-options '-XX:ErrorFile=$APPDIR/../crash-%p.txt' --java-options --add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED)
# Nothing is written into the app itself on a Mac, or its signature would be broken; and its native libraries are read from where they were signed.
if [[ "$system" == macos-* ]]; then
  made="$out/1-wave.app"; rm -rf "$made"
  own=(--mac-package-identifier io.github.xskysharma.onewave --mac-app-category music --java-options '-XX:ErrorFile=/tmp/1-wave-crash-%p.txt'
    --java-options '-Dbbmplay.native=$APPDIR/native' --java-options '-Dskiko.library.path=$APPDIR/native' --java-options '-Djna.boot.library.path=$APPDIR/native' --java-options -Djna.nounpack=true)
fi
"$JAVA_HOME/bin/jpackage" --type app-image --name 1-wave --app-version "$version" --vendor xskysharma --description 1-wave --copyright "GPL-3.0" \
  --icon "$(native "$icon")" --input "$(native "$work/input")" --main-jar 1-wave.jar --main-class app.bbmplay.MainKt --dest "$(native "$out")" \
  --add-modules java.base,java.desktop,java.logging,java.management,java.naming,java.xml,java.scripting,java.sql,jdk.unsupported,jdk.crypto.ec,jdk.security.auth,jdk.accessibility,jdk.localedata,jdk.zipfs,jdk.httpserver,jdk.dynalink,java.datatransfer \
  --jlink-options "--generate-cds-archive --strip-debug --no-man-pages --no-header-files --compress zip-0 --include-locales=en,hi,de,fr,es,pt,it,ru,ja,ko,zh,ar,tr,id,pl,nl" \
  --java-options '-Dbbmplay.parts=$APPDIR/parts' --java-options "-Dbbmplay.version=$version" "${heap[@]}" \
  --java-options --enable-native-access=ALL-UNNAMED "${own[@]}"
# Keep the CDS archive matching the selected collector.
if [[ "$system" == windows-* ]]; then
  find "$made" -name classes_nocoops.jsa -delete
  test -n "$(find "$made" -name classes.jsa)"
else
  find "$made" -name classes.jsa -delete; [ -n "$(find "$made" -name classes_nocoops.jsa)" ] || { echo "the archive for the start is missing"; exit 1; }
fi
rm -rf "$work"; du -sh "$made"
