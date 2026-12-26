R=/data/media/0/Android/data/com.nuvio.vr/files
adb shell "id; ls -laZ $F; ls -laZ $R; mount | grep -E 'emulated|media' | head"
printf 'tap 0 0.32 0.06\n' > do.txt; adb push do.txt $F/do.txt; adb shell "ls -laZ $F $R"; sleep 2; adb shell "ls -laZ $R"
U=$(adb shell stat -c %u:%g $R | tr -d '\r'); echo "owner $U"
adb shell "rm -f $F/do.txt $R/do.txt; printf 'tap 0 0.46 0.06\n' > $R/do.new; chown $U $R/do.new; chmod 660 $R/do.new; mv $R/do.new $R/do.txt; ls -laZ $R"; sleep 2; adb shell "ls -laZ $R"
shot 10-comfort 2
