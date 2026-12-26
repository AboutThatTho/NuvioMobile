tap 0 0.12 0.35; tap 10 0.72 0.69; sleep 25
tap 10 0.3 0.6; shot 12-essential 12
tap 1 0.5 0.26; sleep 5
tap 10 0.6 0.11; shot 13-keyboard 4
tap 2 0.10 0.31; tap 2 0.30 0.31; tap 2 0.50 0.31; shot 14-typed 12
do_ press 1 1; shot 15-kb-closed 3
tap 1 0.5 0.17; sleep 6
do_ hold 10 0.17 0.97; shot 16-hold 4
do_ press 1 1; sleep 2
tap 10 0.17 0.97; shot 17-title 14
tap 10 0.10 0.60; shot 18-play 14
do_ press 1 1; shot 19-back 4
adb shell am force-stop com.nuvio.vr; sleep 2; go --ez preview true; shot 20-restarted 30
