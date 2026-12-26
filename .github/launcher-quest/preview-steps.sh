V() { adb shell am start -n $A -a android.intent.action.VIEW -d "$1" >/dev/null 2>&1; }
look() { adb shell "echo '$*' > $R/look.new; chown \$(stat -c %u:%g $R) $R/look.new; chmod 660 $R/look.new; mv $R/look.new $R/look.txt"; }
tap 0 0.62 0.06; shot 10-party-signed-out 3
adb shell am force-stop com.nuvio.vr; sleep 2; go --ez preview true --es party "Maya,Leo:buffering,Grandma:browsing"; shot 11-friends 35
tap 10 0.72 0.69; sleep 20
tap 10 0.3 0.6; sleep 10
tap 0 0.62 0.06; shot 12-party-page 3
look 1.25 -0.05; shot 13-left 4
look -1.25 -0.05; shot 14-right 4
tap 0 0.07 0.42; shot 15-wave 1
tap 0 0.25 0.54; shot 15b-say 2; tap 2 0.45 0.50; tap 2 0.27 0.31; do_ tap 2 0.95 0.88; shot 15c-said 2
look 0.06 -0.24
tap 0 0.35 0.06; shot 16-picture 3
tap 0 0.95 0.66; shot 17-bright 6
tap 0 0.05 0.66; shot 18-dark 6
tap 0 0.50 0.66; sleep 2
tap 0 0.07 0.06; sleep 1; tap 0 0.62 0.47; look -1.2 -0.15; shot 19-apartment 8
tap 0 0.12 0.47; shot 20-drive 8
V stremio://raw.githubusercontent.com/AboutThatTho/NuvioMobile/vr-preview-addon/manifest.json; sleep 9
V nuvio://movie/tt0099785; sleep 14
tap 10 0.11 0.62; look 0 -0.1; shot 21-film 22
