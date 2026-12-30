#!/bin/bash
# How long each version takes to open, as on a television: a remote was used before, so the first button is chosen at once. Usage: start.sh name...
A="$ANDROID_HOME/platform-tools/adb"; P=app.bbmplay.tv; here=$(dirname "$0"); sh() { $A shell "$@"; }
rm -rf /tmp/lib; mkdir -p /tmp/lib/library; python3 "$here/data.py" /tmp/lib/library
for touch in no yes; do for round in 1 2 3; do [ $touch = yes ] && [ $round -gt 1 ] && continue; for name in "$@"; do
  sh pm uninstall $P >/dev/null 2>&1; $A install --no-incremental -g $name-signed.apk >/dev/null
  sh am start -W -n $P/app.bbmplay.MainActivity >/dev/null; sleep 6; sh am force-stop $P; D=/data/data/$P/files; own=$(sh stat -c %U /data/data/$P | tr -d '\r')
  $A push /tmp/lib/library/. $D/library/ >/dev/null; sh mkdir -p $D/covers; $A push /tmp/covers/. $D/covers/ >/dev/null; sh "chown -R $own:$own $D; restorecon -R $D"
  sh cmd package compile --reset $P >/dev/null; t=""; full=""
  for k in 1 2 3 4; do
    sh input keyevent KEYCODE_HOME; sleep 1; if [ $touch = no ]; then sh input keyevent KEYCODE_DPAD_DOWN; else sh input tap 960 1000; fi; sleep 1; mode=$(sh dumpsys input | grep -ao "InTouchMode[^,]*\|TouchMode: *[a-z]*" | head -1 | tr -d '\r')
    began=$(sh cat /proc/uptime | cut -d' ' -f1); x=$(sh am start -W -n $P/app.bbmplay.MainActivity | tr -d '\r' | awk '/TotalTime/{print $2}'); t="$t $x"
    [ $k = 3 ] && [ $round = 1 ] && { $A exec-out screencap -p > /tmp/s.png; convert /tmp/s.png -resize 480x -quality 55 /tmp/s.jpg; echo "PIC $name-$touch $(base64 -w0 /tmp/s.jpg)"; }
    sleep 7; sh dumpsys gfxinfo $P framestats > /tmp/g.txt; full="$full $(python3 -I "$here/slow.py" $began /tmp/g.txt)"
    sh am force-stop $P; sleep 1; done
  echo "FIRST touch=$touch ($mode) $name first$t | heavy pictures done$full"
done; done; done
