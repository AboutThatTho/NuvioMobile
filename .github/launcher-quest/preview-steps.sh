V() { adb shell am start -n $A -a android.intent.action.VIEW -d "$1" >/dev/null 2>&1; }
tap 10 0.72 0.69; sleep 25
tap 10 0.3 0.6; sleep 12
tap 1 0.5 0.26; shot 11-search 6
do_ press 1 1; shot 12-B 6
V stremio://raw.githubusercontent.com/AboutThatTho/NuvioMobile/vr-preview-addon/manifest.json; sleep 9
V nuvio://movie/tt0099785; sleep 14
tap 10 0.11 0.62; shot 17-play 20
do_ press 1 0; shot 19-paused 4
