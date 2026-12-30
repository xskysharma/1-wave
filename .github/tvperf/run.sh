#!/bin/bash
# Walks one version of the television app with a remote and says how its pictures kept time.
A="$ANDROID_HOME/platform-tools/adb"; P=app.bbmplay.tv; name=$1; apk=$2; here=$(dirname "$0")
sh() { $A shell "$@"; }
sh pm uninstall $P >/dev/null 2>&1; $A install --no-incremental -g "$apk" | tail -1
sh am start -W -n $P/app.bbmplay.MainActivity >/dev/null; sleep 6; sh am force-stop $P
sh id; D=/data/data/$P/files; own=$(sh stat -c %U /data/data/$P | tr -d '\r')
rm -rf /tmp/lib; mkdir -p /tmp/lib/library; python3 "$here/data.py" /tmp/lib/library; cp -r /tmp/covers /tmp/lib/covers
$A push /tmp/lib/library/. $D/library/ >/dev/null; sh mkdir -p $D/covers; $A push /tmp/covers/. $D/covers/ >/dev/null; sh "chown -R $own:$own $D; restorecon -R $D"
# As right after an update from a file: nothing is compiled yet but what the package itself asks for.
sh cmd package compile --reset $P >/dev/null
sh am start -W -n $P/app.bbmplay.MainActivity | grep TotalTime | sed "s/^/START $name /"
sleep 25
ev=$(sh getevent -pl 2>/dev/null | tr -d '\r' | awk '/^add device/{d=$4} /KEY_DOWN /||/KEY_DOWN$/{print d; exit}'); [ -z "$ev" ] && ev=$(sh getevent -p | tr -d '\r' | awk '/^add device/{d=$4} / 006c /{print d; exit}'); echo "keys on $ev"
press() { # code, how often, pause between
  sh "i=0; while [ \$i -lt $2 ]; do sendevent $ev 1 $1 1; sendevent $ev 0 0 0; sendevent $ev 1 $1 0; sendevent $ev 0 0 0; sleep $3; i=\$((i+1)); done"; }
UP=103; DOWN=108; LEFT=105; RIGHT=106; OK=28; BACK=158
pic() { [ -n "$PICS" ] && { $A exec-out screencap -p > /tmp/s.png; convert /tmp/s.png -resize 640x -quality 60 /tmp/s.jpg; echo "PIC $name-$1 $(base64 -w0 /tmp/s.jpg)"; }; }
part() { what=$1; shift; sh dumpsys gfxinfo $P reset >/dev/null; "$@"; sleep 0.6; sh dumpsys gfxinfo $P framestats > /tmp/g.txt; python3 -I "$here/read.py" "$name" "$what" /tmp/g.txt; }
pic start
part rest sleep 6
part home-down press $DOWN 9 0.35; pic home-down
part home-up press $UP 9 0.35
part home-again press $DOWN 9 0.2; press $UP 11 0.2; press $DOWN 2 0.4; pic row
part row press $RIGHT 9 0.2; part row-back press $LEFT 8 0.2
press $LEFT 3 0.3; sleep 1; pic rail
part rail bash -c "true"; rail() { for i in 1 2 3; do press $RIGHT 1 0.6; press $LEFT 2 0.4; done; }; part rail rail
part rail-list press $DOWN 5 0.2; press $UP 8 0.1; press $RIGHT 1 1
tabs() { for i in 1 2 3; do press $LEFT 6 0.12; press $DOWN 1 0.3; press $OK 1 1.6; done; }; part pages tabs; pic pages
sh am force-stop $P; sleep 1; sh "am start -W -n $P/app.bbmplay.MainActivity --es go liked" | grep TotalTime | sed "s/^/AGAIN $name /"; sleep 9; pic liked
part list press $DOWN 20 0.12; part list-up press $UP 20 0.12; pic list
press $BACK 1 1; press $OK 1 2; sleep 1
sh "am start -n $P/app.bbmplay.MainActivity --ez player true" >/dev/null; sleep 4; pic player
part player press $RIGHT 6 0.3; part player-rest sleep 5
shut() { for i in 1 2; do press $BACK 1 1.2; press $OK 1 1; done; }; part player-shut shut; pic after
sh dumpsys meminfo $P | grep -E "TOTAL PSS|TOTAL:|Graphics:" | tr '\n' ' ' | sed "s/^/MEMORY $name /"; echo
$A logcat -d | grep -A12 "FATAL EXCEPTION\|ANR in" | head -30; $A logcat -c
