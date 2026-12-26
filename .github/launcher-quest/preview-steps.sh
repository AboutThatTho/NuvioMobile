V() { adb shell am start -n $A -a android.intent.action.VIEW -d "$1" >/dev/null 2>&1; }
look() { adb shell "echo '$*' > $R/look.new; chown \$(stat -c %u:%g $R) $R/look.new; chmod 660 $R/look.new; mv $R/look.new $R/look.txt"; }
adb shell am force-stop com.nuvio.vr; sleep 2; go --ez preview true --es party "Maya,Leo:buffering"; sleep 35
tap 10 0.72 0.69; sleep 20
tap 10 0.3 0.6; sleep 10
tap 0 0.62 0.06; look 0 -0.55; shot 12-party 4
tap 0 0.25 0.54; shot 13-keyboard 3
for k in "0.32 0.31" "0.5 0.31" "0.23 0.31" "0.36 0.87" "0.4 0.5" "0.4 0.5"; do set -- $k; tap 2 $1 $2; done; shot 14-typed 2
tap 2 0.93 0.87; look -1.2 -0.02; shot 15-said 2
look 0 -0.55; shot 16-party-chat 3
tap 0 0.17 0.42; look -1.2 -0.02; shot 17-laugh 1
look 0 -0.1
V stremio://raw.githubusercontent.com/AboutThatTho/NuvioMobile/vr-preview-addon/manifest.json; sleep 9
V nuvio://movie/tt0099785; sleep 14
tap 10 0.11 0.62; shot 18-film 20
do_ press 1 0; shot 19-paused 4
