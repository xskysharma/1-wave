#!/bin/bash
# Uses one version of the phone app with a finger and says how its pictures kept time. Usage: phone.sh name apk
A="$ANDROID_HOME/platform-tools/adb"; export P=app.bbmplay.player; name=$1; here=$(dirname "$0"); sh() { $A shell "$@"; }
sh pm uninstall $P >/dev/null 2>&1; $A install --no-incremental -g "$2" | tail -1
sh am start -W -n $P/app.bbmplay.MainActivity >/dev/null; sleep 6; sh am force-stop $P; D=/data/data/$P/files; own=$(sh stat -c %U /data/data/$P | tr -d '\r')
rm -rf /tmp/lib; mkdir -p /tmp/lib/library; python3 "$here/data.py" /tmp/lib/library
$A push /tmp/lib/library/. $D/library/ >/dev/null; sh mkdir -p $D/covers; $A push /tmp/covers/. $D/covers/ >/dev/null; sh "chown -R $own:$own $D; restorecon -R $D"
sh cmd package compile --reset $P >/dev/null; t=""
for k in 1 2 3 4 5; do sh input keyevent KEYCODE_HOME; sleep 1; t="$t $(sh am start -W -n $P/app.bbmplay.MainActivity | tr -d '\r' | awk '/TotalTime/{print $2}')"; sleep 5; sh am force-stop $P; sleep 1; done; echo "START $name$t"
pic() { $A exec-out screencap -p > /tmp/s.png; convert /tmp/s.png -resize 270x -quality 50 /tmp/s.jpg; echo "PIC $name-$1 $(base64 -w0 /tmp/s.jpg)"; }
part() { what=$1; shift; sh dumpsys gfxinfo $P reset >/dev/null; "$@"; sleep 0.6; sh dumpsys gfxinfo $P framestats > /tmp/g.txt; python3 -I "$here/read.py" "$name" "$what" /tmp/g.txt; }
up() { for i in $(seq $1); do sh input swipe 540 1500 540 700 160; sleep 0.5; done; }; down() { for i in $(seq $1); do sh input swipe 540 700 540 1500 160; sleep 0.5; done; }
sh am start -W -n $P/app.bbmplay.MainActivity >/dev/null; sleep 12; pic home; part rest sleep 5; part home up 6; part home-up down 6; part home-again up 6; down 8
player() { for i in 1 2 3 4; do sh input keyevent KEYCODE_BACK; sleep 1; sh input tap 400 $1; sleep 1.5; done; }
sh am start -n $P/app.bbmplay.MainActivity --es go liked >/dev/null; sleep 4; pic liked; part liked up 8; part liked-up down 8
sh am force-stop $P; sleep 1; part to-liked sh "am start -W -n $P/app.bbmplay.MainActivity >/dev/null; sleep 6; am start -n $P/app.bbmplay.MainActivity --es go liked >/dev/null; sleep 3"
$A logcat -d | grep -A12 "FATAL EXCEPTION\|ANR in" | head -30; $A logcat -c
