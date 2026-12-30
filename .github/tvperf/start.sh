#!/bin/bash
# How long each version takes to its first picture: three rounds, four launches each. Usage: start.sh name...
A="$ANDROID_HOME/platform-tools/adb"; P=app.bbmplay.tv; here=$(dirname "$0"); sh() { $A shell "$@"; }
rm -rf /tmp/lib; mkdir -p /tmp/lib/library; python3 "$here/data.py" /tmp/lib/library
for round in 1 2 3; do for name in "$@"; do
  sh pm uninstall $P >/dev/null 2>&1; $A install --no-incremental -g $name-signed.apk >/dev/null
  sh am start -W -n $P/app.bbmplay.MainActivity >/dev/null; sleep 5; sh am force-stop $P; D=/data/data/$P/files; own=$(sh stat -c %U /data/data/$P | tr -d '\r')
  $A push /tmp/lib/library/. $D/library/ >/dev/null; sh mkdir -p $D/covers; $A push /tmp/covers/. $D/covers/ >/dev/null; sh "chown -R $own:$own $D; restorecon -R $D"
  sh cmd package compile --reset $P >/dev/null; t=""
  for k in 1 2 3 4; do $A logcat -c; x=$(sh am start -W -n $P/app.bbmplay.MainActivity | tr -d '\r' | awk '/TotalTime/{print $2}'); t="$t $x"; sleep 6
    [ $k = 2 ] && { sh dumpsys gfxinfo $P framestats > /tmp/g.txt; python3 -I "$here/read.py" $name start$round /tmp/g.txt; $A logcat -d | grep -aE "Displayed|Skipped|Choreographer|GC freed|OpenGLRenderer: Davey" | head -6 | cut -c1-200; }
    sh am force-stop $P; sleep 1; done
  echo "FIRST $name$t"
done; done
