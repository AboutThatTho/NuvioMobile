adb shell dumpsys activity com.nuvio.vr > shots/act1.txt
fr() { echo "--- $1 $(adb shell dumpsys gfxinfo com.nuvio.vr | grep -E 'Total frames')"; }
D=$(adb shell dumpsys display | grep -oE "mDisplayId=[0-9]+" | sort -u | tail -1 | cut -d= -f2); echo "--- display $D"
fr before
do_ move 10 0.72 0.56; fr hover; shot 11-pointing 2
do_ tap 10 0.72 0.56; sleep 2; fr tap; shot 12-sign-in 2
adb shell input -d $D tap 1382 605; sleep 3; fr input-tap; shot 13-input-tap 2
adb shell dumpsys activity com.nuvio.vr > shots/act2.txt
P=$(adb shell pidof com.nuvio.vr); adb shell kill -3 $P; sleep 4; adb shell "ls -t /data/anr | head -1"; adb shell 'cat /data/anr/$(ls -t /data/anr | head -1)' > shots/anr.txt
adb shell dumpsys activity activities | grep -iE "nuvio|resumed" > shots/acts.txt
