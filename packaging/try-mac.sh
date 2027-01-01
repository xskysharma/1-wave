#!/bin/bash
# Installs the app from its disk image, starts it, looks whether it lives and ends it. For a Mac nobody works on: it replaces 1-wave in the Applications folder.
# Usage: try-mac.sh <disk image> <out folder for the picture>
set -euo pipefail
image="$1"; mkdir -p "$2"; out="$(cd "$2" && pwd)"; app=/Applications/1-wave.app; at="$(mktemp -d)"; data="$HOME/Library/Application Support/1-wave"
hdiutil attach "$image" -nobrowse -readonly -noautoopen -mountpoint "$at" >/dev/null; rm -rf "$app"; ditto "$at/1-wave.app" "$app"; hdiutil detach "$at" >/dev/null
codesign --verify --deep --strict "$app"; "$app/Contents/app/parts/ffmpeg" -hide_banner -version | head -n 1
[[ "$("$app/Contents/app/parts/ffmpeg" -hide_banner -protocols 2>/dev/null)" == *https* ]] || { echo "FFmpeg can't open https"; exit 1; }
for lib in wave_sort wave_voice; do [ -f "$app/Contents/app/native/lib$lib.dylib" ] || { echo "$lib is missing"; exit 1; }; done
films="$("$app/Contents/app/parts/ffmpeg" -hide_banner -decoders 2>/dev/null)"; for film in h264 vp9; do [[ "$films" == *" $film "* ]] || { echo "FFmpeg can't read $film"; exit 1; }; done
rm -f "$data/panel.txt" "$data/faults.txt"
running() { pgrep -f "^$app/Contents/MacOS/1-wave" >/dev/null; }
open "$app"; for _ in $(seq 45); do sleep 1; [ -f "$data/panel.txt" ] && break; done; sleep 10
running || { echo "the app did not stay open"; "$app/Contents/MacOS/1-wave" 2>&1 | head -n 40 || true; ls -t ~/Library/Logs/DiagnosticReports 2>/dev/null | head; exit 1; }
screencapture -x "$out/mac.png" || echo "no picture of the screen here"
echo "media panel: $(head -n 5 "$data/panel.txt" 2>/dev/null || echo 'said nothing')"
[ ! -s "$data/faults.txt" ] || { cat "$data/faults.txt"; exit 1; }
[ "$(cat "$data/panel.txt" 2>/dev/null)" = on ] || { echo "the buttons on the keyboard don't reach the app"; exit 1; }
# Asked in the Mac's own way first. Where the system wants a permission for that, a plain signal does it.
osascript -e 'tell application id "io.github.xskysharma.onewave" to quit' >/dev/null 2>&1 & asked=$!
for _ in $(seq 20); do running || break; sleep 1; done
if running; then echo "asked by a signal"; pkill -f "^$app/Contents/MacOS/1-wave" || true; fi; kill $asked 2>/dev/null || true
for _ in $(seq 20); do running || break; sleep 1; done; if running; then echo "the app does not quit"; exit 1; fi
echo "works on macOS $(sw_vers -productVersion)"
