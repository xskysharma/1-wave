#!/bin/bash
# Android's own random hand on the real app. Usage: android.sh phone|tv seed events
A="$ANDROID_HOME/platform-tools/adb"; on=$1; here=$(dirname "$0"); sh() { $A shell "$@"; }; export P=app.bbmplay.player; [ $on = tv ] && P=app.bbmplay.tv
sh setenforce 0; rm -rf /tmp/lib; mkdir -p /tmp/lib/library; python3 "$here/data.py" /tmp/lib/library; $A install --no-incremental -g new-$on.apk; sh am start -W -n $P/app.bbmplay.MainActivity; sleep 6; sh am force-stop $P
D=/data/data/$P/files; own=$(sh stat -c %U /data/data/$P | tr -d '\r'); $A push /tmp/lib/library/. $D/library/ >/dev/null; sh mkdir -p $D/covers; $A push /tmp/covers/. $D/covers/ >/dev/null; sh "chown -R $own:$own $D; restorecon -R $D"
sh settings put global policy_control immersive.full=*; $A logcat -G 16M; $A logcat -c
pic() { $A exec-out screencap -p > /tmp/s.png; convert /tmp/s.png -resize 300x -quality 50 /tmp/s.jpg; echo "PIC $1 $(base64 -w0 /tmp/s.jpg)"; }
if [ $on = tv ]; then mix="--pct-touch 0 --pct-motion 0 --pct-trackball 0 --pct-nav 55 --pct-majornav 35 --pct-syskeys 2 --pct-anyevent 3 --pct-appswitch 5"; else mix="--pct-touch 62 --pct-motion 18 --pct-nav 2 --pct-majornav 6 --pct-syskeys 3 --pct-rotation 2 --pct-appswitch 5 --pct-anyevent 2"; fi
for part in 1 2 3; do sh am start -n $P/app.bbmplay.MainActivity >/dev/null; sleep 6; echo "== part $part"
  sh monkey -p $P -s $(( $2 * 10 + part )) --throttle 90 $mix --ignore-crashes --ignore-timeouts --ignore-security-exceptions --ignore-native-crashes --monitor-native-crashes -v $3 2>&1 | grep -vE "^:|^ *//|Allowing|Rejecting|^ *- " | tail -25
  pic part$part; sh dumpsys meminfo $P | grep -E "TOTAL PSS|TOTAL:|Java Heap|Native Heap|Activities" | head -5; sh dumpsys gfxinfo $P | grep -E "Total frames|Janky|percentile" | head -7; done
$A logcat -d > /tmp/log.txt; echo "== faults"; grep -nE "FATAL EXCEPTION|ANR in|Fatal signal|>>> $P|StrictMode.*death|OutOfMemory" /tmp/log.txt | head -40
grep -A40 "FATAL EXCEPTION" /tmp/log.txt | head -250; grep -A30 "ANR in $P" /tmp/log.txt | head -120; grep -A60 "pid.*>>> $P" /tmp/log.txt | head -150
if grep -q "ANR in $P" /tmp/log.txt; then sh 'f=$(ls -t /data/anr | head -1); cat /data/anr/$f' | awk '/"main"/{p=1} p{print} /^$/{if(p)exit}' | head -80; fi
! grep -qE "ANR in $P|>>> $P|Process: $P" /tmp/log.txt
