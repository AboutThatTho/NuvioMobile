V() { adb shell am start -n $A -a android.intent.action.VIEW -d "$1" >/dev/null 2>&1; }
do_ press 1 1; shot 11-B-at-sign-in 3
tap 10 0.72 0.69; sleep 25
tap 10 0.3 0.6; sleep 12
do_ stick 1 0 -1; do_ stick 1 0 -1; do_ stick 1 0 -1; sleep 3
do_ move 10 0.17 0.9; shot 12-point 2
tap 1 0.5 0.26; shot 13-ring-gone 6
V stremio://raw.githubusercontent.com/AboutThatTho/NuvioMobile/vr-preview-addon/manifest.json; sleep 9
V nuvio://movie/tt0099785; sleep 14
do_ move 10 0.11 0.62; sleep 1; tap 10 0.11 0.62; shot 17-play 10
shot 18-play-later 12
do_ press 1 0; shot 19-A 4
shot 20-paused 4
do_ stick 1 1 0; shot 21-skipped 4
do_ press 1 0; shot 21b-A-again 5
tap 10 0.5 0.4; shot 21c-controls 2
do_ press 1 3; shot 21d-tablets 3
do_ press 1 1; shot 23-back 5
do_ press 1 1; sleep 4; do_ press 1 1; do_ press 1 1; do_ press 1 1; shot 24-back-many 5
