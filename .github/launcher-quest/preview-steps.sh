V() { adb shell am start -n $A -a android.intent.action.VIEW -d "$1" >/dev/null 2>&1; }
look() { adb shell "echo '$*' > $R/look.new; chown \$(stat -c %u:%g $R) $R/look.new; chmod 660 $R/look.new; mv $R/look.new $R/look.txt"; }
adb shell am force-stop com.nuvio.vr; sleep 2; go --ez preview true --es party "Maya,Leo:buffering"; sleep 35
tap 10 0.72 0.69; sleep 20
tap 10 0.3 0.6; sleep 10
tap 0 0.08 0.06; shot 10-places 4
tap 0 0.38 0.234; sleep 7; look 0 0.05; shot 11-laser 6
tap 0 0.19 0.06; look 0 -0.55; shot 12-seats 3
look -0.5 -0.35; do_ move 11 128 0; shot 13-point 3
do_ tap 11 128 0; sleep 3; look 0 -0.1; shot 14-moved 4
look 0 -0.55; tap 0 0.47 0.06; shot 15-comfort 3
tap 0 0.178 0.341; tap 0 0.178 0.341; tap 0 0.178 0.188; look 0.25 -0.2; shot 16-crowd 6
look 0 -0.55; tap 0 0.32 0.06; tap 0 0.82 0.168; tap 0 0.75 0.539; shot 17-picture 4
tap 0 0.5 0.777; tap 0 0.08 0.06; tap 0 0.62 0.234; sleep 9; look 0 0.05; shot 18-film70 6
look -1.25 -0.1; shot 19-friend 5
look 0 0.05; V stremio://raw.githubusercontent.com/AboutThatTho/NuvioMobile/vr-preview-addon/manifest.json; sleep 9
V nuvio://movie/tt0099785; sleep 14
tap 10 0.11 0.62; shot 20-film 25
look -1.25 -0.1; shot 21-friend-film 4
look 0 0; do_ press 1 0; shot 22-paused 4
do_ press 1 3; sleep 3; look 0 -0.45; tap 0 0.08 0.06; shot 23-tablets 3
do_ stick 1 0 -1; shot 24-more-places 3
tap 0 0.62 0.719; sleep 9; look 0 0; shot 25-void 5
