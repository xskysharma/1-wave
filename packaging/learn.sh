#!/bin/bash
# Lets the app come up in about half the time. It is started once and walks through its own pages (Learn.kt); Java writes down what that took, and every later start has it ready.
# That only holds for the place where it was made, so the folder must already lie where the package will put it. On Windows the app does the same by itself, as it is closed for the first time (app.sh).
# Usage: learn.sh </opt/1-wave>
set -euo pipefail
app="$1"; inner="$app/lib/app"; work="$(mktemp -d)"; screen=(); [ -n "${DISPLAY:-}" ] || screen=(xvfb-run -a -s "-screen 0 1400x900x24")
for try in 1 2; do rm -f "$inner/start.jsa"; mkdir "$work/$try"
  ONEWAVE_LEARN=1 HOME="$work/$try" XDG_DATA_HOME="$work/$try/data" XDG_CACHE_HOME="$work/$try/cache" JAVA_TOOL_OPTIONS="-XX:ArchiveClassesAtExit=$inner/start.jsa" timeout 120 "${screen[@]}" "$app/bin/1-wave" > "$work/log" 2>&1 || true
  [ -s "$inner/start.jsa" ] && break; done
[ -s "$inner/start.jsa" ] || { cat "$work/log"; echo "the app did not write down its start"; exit 1; }
chmod 644 "$inner/start.jsa"; sed -i 's/^java-options=-Dbbmplay.version.*/&\njava-options=-XX:SharedArchiveFile=$APPDIR\/start.jsa/' "$inner/1-wave.cfg"; rm -rf "$work"; ls -l "$inner/start.jsa"
