V() { adb shell am start -n $A -a android.intent.action.VIEW -d "$1" >/dev/null 2>&1; }
look() { adb shell "echo '$*' > $R/look.new; chown \$(stat -c %u:%g $R) $R/look.new; chmod 660 $R/look.new; mv $R/look.new $R/look.txt"; }
pads() { python3 .github/launcher-quest/pads.py "$@" > hands.txt; adb push hands.txt $R/hands.new >/dev/null 2>&1; adb shell "chown \$(stat -c %u:%g $R) $R/hands.new; chmod 660 $R/hands.new; mv $R/hands.new $R/hands.txt"; sleep "${WAIT:-1.5}"; }
nopads() { adb shell rm -f $R/hands.txt; sleep 1; }
adb shell am force-stop com.nuvio.vr; sleep 2; go --ez preview true --es party "Maya,Leo:buffering"; sleep 35
tap 10 0.72 0.69; sleep 20
tap 10 0.3 0.6; sleep 10
# A longer film with subtitles, and five friends. Movie options are cells of 3 across: rows at .263 .417 .57; questions with many choices: rows at .455 .58 .704 .83
adb shell am force-stop com.nuvio.vr; sleep 2; go --ez preview true --es party "Maya,Leo,Ana,Christopher,Sam:buffering"; sleep 45; look 0 -0.45
V stremio://raw.githubusercontent.com/AboutThatTho/NuvioMobile/vr-preview-addon/manifest.json; sleep 9
V nuvio://movie/tt0088763; sleep 14; tap 10 0.11 0.555; sleep 55; tap 10 0.77 0.885; look 0 0; shot 70-subs-film 2
do_ press 1 3; sleep 1; tap 0 0.58 0.727; look 0 -0.3; shot 72-captions 2
tap 0 0.83 0.429; tap 0 0.83 0.593; tap 0 0.83 0.593; look 0 0.02; shot 73-larger 2; sleep 4; shot 74-larger-later 1; look 0 -0.35; tap 0 0.25 0.765; tap 0 0.5 0.893; shot 75-applied 2
do_ say 1; tap 0 0.08 0.06; shot 76-unread 1; tap 0 0.51 0.06; shot 77-five-friends 2
tap 0 0.39 0.06; tap 0 0.17 0.765; tap 0 0.83 0.57; shot 78-options 1; do_ say 2; look -1.25 -0.1; shot 79-quiet 3; look 0 -0.35
tap 0 0.08 0.06; tap 0 0.5 0.204; sleep 9; tap 0 0.51 0.06; shot 80-kid-party 2
tap 0 0.39 0.06; tap 0 0.25 0.49; shot 81-sleep-ask 2; tap 0 0.17 0.455; sleep 1; shot 82-sleep-set 1; do_ press 1 3
do_ minute 1; sleep 36; look 0 -0.35; shot 83-soon 1; tap 4 0.55 0.5; sleep 1; do_ press 1 3; sleep 1; tap 0 0.902 0.733; tap 0 0.39 0.06; shot 84-more-time 1
do_ press 1 3; do_ minute 1; sleep 64; look 0 0; shot 85-dark 1; do_ press 1 0; sleep 1; shot 86-awake 2
# The end of a video: nothing starts after it
do_ press 1 3; sleep 2; look 0 -0.35; tap 0 0.902 0.733; tap 0 0.39 0.06; tap 0 0.25 0.49; shot 87-ask-end 1; tap 0 0.17 0.704; sleep 1; shot 88-end-set 1
tap 0 0.62 0.971; sleep 2; tap 0 0.5 0.893; sleep 40; look 0 0; shot 89-ended 1; do_ press 1 0; sleep 2; shot 90-after-end 2
