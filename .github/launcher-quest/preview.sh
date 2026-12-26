#!/usr/bin/env bash
# Runs on the emulator that nuvio-vr-preview.yml starts.
mkdir -p shots
A=com.nuvio.vr/com.nuvio.tv.quest.QuestVrActivity
F=/sdcard/Android/data/com.nuvio.vr/files
go() { adb shell am start -n $A "$@" >/dev/null 2>&1; }
shot() { sleep "${2:-4}"; adb pull $F/eye.rgba shots/$1.rgba >/dev/null 2>&1 && python3 - "shots/$1" <<'PY'
import sys, zlib, struct
d = open(sys.argv[1] + '.rgba', 'rb').read(); w, h = 1280, 800
rows = b''.join(b'\0' + bytes(b for i in range(y * w * 4, (y + 1) * w * 4, 4) for b in d[i:i + 3]) for y in range(h - 1, -1, -1))
c = lambda t, b: struct.pack('>I', len(b)) + t + b + struct.pack('>I', zlib.crc32(t + b))
open(sys.argv[1] + '.png', 'wb').write(b'\x89PNG\r\n\x1a\n' + c(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)) + c(b'IDAT', zlib.compress(rows, 6)) + c(b'IEND', b''))
PY
rm -f shots/$1.rgba; }
tap() { go --es point "$1,1,$2,$3"; sleep 0.3; go --es point "$1,3,$2,$3"; }
adb wait-for-device; sleep 5
adb install -g NuvioVR.apk || { sleep 20; adb install -g NuvioVR.apk; }
adb logcat -c
go --ez preview true
shot 01-start 45
adb exec-out screencap -p > shots/02-real-window.png
source .github/launcher-quest/preview-steps.sh
adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
adb shell dumpsys window windows | grep -E "Window #|mDisplayId" > shots/windows.txt
adb logcat -d -v time > shots/log.txt
grep -E "NuvioVR|AndroidRuntime|FATAL|DEBUG  " shots/log.txt | tail -80
true
