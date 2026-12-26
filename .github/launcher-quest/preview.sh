#!/usr/bin/env bash
# Runs on the emulator that nuvio-vr-preview.yml starts.
mkdir -p shots
A=com.nuvio.vr/com.nuvio.tv.quest.QuestVrActivity
F=/sdcard/Android/data/com.nuvio.vr/files
go() { adb shell am start -n $A "$@" >/dev/null 2>&1; }
shot() { sleep "${2:-4}"; adb pull $F/eye.rgba shots/$1.rgba 2>&1 | tail -1; [ -f shots/$1.rgba ] && python3 .github/launcher-quest/png.py "shots/$1"; rm -f shots/$1.rgba; }
do_() { printf '%s\n' "$*" > do.txt; adb push do.txt $F/do.tmp >/dev/null 2>&1; adb shell "chmod 666 $F/do.tmp; mv $F/do.tmp $F/do.txt"; sleep 0.6; }
tap() { do_ tap "$1" "$2" "$3"; }
adb wait-for-device; sleep 5; adb root; sleep 5; adb wait-for-device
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
