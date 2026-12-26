V() { adb shell am start -n $A -a android.intent.action.VIEW -d "$1" >/dev/null 2>&1; }
tap 0 0.12 0.35; tap 10 0.72 0.69; sleep 25
tap 10 0.3 0.6; sleep 12
V nuvio://movie/tt0099785; shot 12-title 14
do_ press 1 1; shot 13-title-back 5
V stremio://raw.githubusercontent.com/AboutThatTho/NuvioMobile/vr-preview-addon/manifest.json; shot 14-addon 10
tap 10 0.6 0.7; shot 15-addon-2 6
do_ press 1 1; sleep 3
V nuvio://movie/tt0099785; shot 16-title 14
tap 10 0.12 0.53; shot 17-play 12
shot 18-play-later 8
tap 10 0.6 0.4; shot 19-stream 14
shot 20-later 14
do_ press 1 1; shot 21-back 5
