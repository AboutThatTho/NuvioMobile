V() { adb shell am start -n $A -a android.intent.action.VIEW -d "$1" >/dev/null 2>&1; }
look() { adb shell "echo '$*' > $R/look.new; chown \$(stat -c %u:%g $R) $R/look.new; chmod 660 $R/look.new; mv $R/look.new $R/look.txt"; }
pads() { python3 .github/launcher-quest/pads.py "$@" > hands.txt; adb push hands.txt $R/hands.new >/dev/null 2>&1; adb shell "chown \$(stat -c %u:%g $R) $R/hands.new; chmod 660 $R/hands.new; mv $R/hands.new $R/hands.txt"; sleep "${WAIT:-1.5}"; }
nopads() { adb shell rm -f $R/hands.txt; sleep 1; }
adb shell am force-stop com.nuvio.vr; sleep 2; go --ez preview true --es party "Maya,Leo:buffering"; sleep 35
tap 10 0.72 0.69; sleep 20
tap 10 0.3 0.6; sleep 10
tap 0 0.08 0.06; shot 10-places 4
tap 0 0.307 0.204; sleep 7; look 0 0.05; shot 11-laser 6
tap 0 0.19 0.06; look 0 -0.55; shot 12-seats 3
look -0.5 -0.35; do_ move 11 128 0; shot 13-point 3
do_ tap 11 128 0; sleep 3; look 0 -0.1; shot 14-moved 4
look 0 -0.55; tap 0 0.39 0.06; shot 15-comfort 3
tap 0 0.178 0.341; tap 0 0.178 0.341; tap 0 0.178 0.188; look 0.25 -0.2; shot 16-crowd 6
look 0 -0.55; tap 0 0.32 0.06; tap 0 0.82 0.168; tap 0 0.75 0.539; shot 17-picture 4
tap 0 0.863 0.777; tap 0 0.08 0.06; tap 0 0.5 0.204; sleep 9; look 0 0.05; shot 18-film70 6
look -1.25 -0.1; shot 19-friend 5
look 0 -0.45; tap 0 0.887 0.204; sleep 9; look 0 0; shot 19b-pano 4
tap 0 0.307 0.384; sleep 9; shot 19c-hall 4
tap 0 0.5 0.384; sleep 9; shot 19d-class 4
tap 0 0.5 0.564; sleep 9; shot 19e-anime 4
tap 0 0.693 0.384; sleep 9; shot 19f-kid 4
tap 0 0.5 0.204; sleep 9
look 0 0.05; V stremio://raw.githubusercontent.com/AboutThatTho/NuvioMobile/vr-preview-addon/manifest.json; sleep 9
V nuvio://movie/tt0099785; sleep 14
tap 10 0.11 0.62; shot 20-film 25
look -1.25 -0.1; shot 21-friend-film 4
look 0 0; do_ press 1 0; shot 22-paused 4
do_ press 1 3; sleep 3; look 0 -0.35; shot 23a-small 2; tap 0 0.902 0.733; sleep 1; look 0 -0.45; tap 0 0.08 0.06; shot 23-tablets 3
tap 0 0.396 0.971; sleep 6; shot 24-wound 2
tap 0 0.693 0.384; sleep 9; look 0 0; shot 24b-kid-film 4
tap 0 0.5 0.744; sleep 9; look 0 0; shot 25-void 5
# The controllers themselves: pointing, pressing, grabbing and the page that explains them
look 0 -0.5; tap 0 0.08 0.06; pads "0 -1,0,-3 0 0 0 0 0" "1 0.113,0.384 0 0 0 0 0"; shot 30-pointing 3
pads "1 0.113,0.384 1 0 0 0 0"; pads "1 0.113,0.384 0 0 0 0 0"; sleep 9; look 0 0; shot 31-picked-palace 3
look 0 -0.5; tap 0 0.62 0.06; pads "0 -1,0,-3 1 0 0 0 0" "1 0.5,0.62 0 1 0.9 0 1"; WAIT=1; shot 32-controls 3
pads "0 -1,0,-3 0 0 0 0 0" "1 0.5,0.62 0 0 0 0 0"; tap 0 0.08 0.06
pads "0 -1,0,-3 0 0 0 0 0" "1 0.5,0.2 0 1 0 0 0"; pads "0 -1,0,-3 0 0 0 0 0" "1 0.55,-0.1,-0.9 0 1 0 0 0"; look 0 -0.2; shot 33-moved 3
pads "0 -1,0,-3 0 0 0 0 0" "1 0.55,-0.1,-0.9 0 0 0 0 0"
WAIT=0.6; pads "1 0,2,-9 0 0 0 0 0"; pads "1 0,2,-9 0 0 0 1 0"; pads "1 0,2,-9 0 0 0 0 0"; look 0 0; WAIT=1; shot 34-stick-up 1
pads "1 0,2,-9 0 0 0 0 4"; pads "1 0,2,-9 0 0 0 0 0"; look 0 -0.2; shot 35-centered 1
nopads
look -0.55 -0.15; tap 0 0.39 0.06; shot 36-comfort 2; tap 0 0.83 0.765; sleep 20; shot 37-headset-test 2; tap 0 0.25 0.765; sleep 2; shot 38-steady-on 2
look 0 -0.1; do_ press 1 3; sleep 1; do_ place 0; shot 39-dark 1; sleep 3; do_ place 1; shot 40-moved 1
# Pins, a saved setup, undo and the film's small tablet. Cards: column (28+col*232+c)/1200, row (108+row*162+c)/900; the star is 184 and 32 into a card
do_ press 1 3; sleep 2; tap 0 0.902 0.733; look -0.55 -0.15
tap 0 0.08 0.06; do_ move 0 0.177 0.156; shot 41-star 1; tap 0 0.177 0.156; tap 0 0.564 0.156; tap 0 0.757 0.336; shot 42-pinned 2
tap 0 0.95 0.516; shot 43-fourth 2; tap 0 0.5 0.782; tap 0 0.113 0.2; sleep 9; tap 0 0.18 0.06; sleep 1; shot 44-seats 2
do_ stick 0 1 0; sleep 1; do_ stick 0 1 0; shot 45-undo 0; tap 4 0.5 0.5; sleep 1; shot 46-undone 1
tap 0 0.79 0.789; sleep 1; shot 47-saved 2; tap 0 0.88 0.789; sleep 1; shot 48-reset 2; tap 0 0.5 0.653
tap 0 0.39 0.06; tap 0 0.17 0.765; shot 49-movie-options 2; tap 0 0.83 0.263; shot 49b-locked-on 1
tap 0 0.5 0.765; tap 0 0.83 0.765; sleep 2; tap 0 0.37 0.765; sleep 2; shot 50-check 1
# A whole 60-second check, from the start of the film, with a pause of ten seconds and a try at the locked seat
tap 0 0.14 0.971; sleep 2; tap 0 0.5 0.893; sleep 14; do_ stick 0 1 0; shot 51-seat-locked 1
do_ press 1 0; sleep 10; do_ press 1 0; sleep 58; do_ press 1 3; sleep 2; tap 0 0.902 0.733; shot 52-check-done 2; tap 0 0.5 0.893; sleep 1
# Two profiles: pins and setups apart, also after a restart
do_ profile 2; tap 0 0.08 0.06; shot 53-second-profile 2; tap 0 0.18 0.06; tap 0 0.596 0.789; sleep 1; tap 0 0.79 0.789; shot 54-second-saved 2
do_ profile 1; tap 0 0.08 0.06; shot 55-first-again 2; tap 0 0.307 0.2; sleep 9; tap 0 0.113 0.2; sleep 9; tap 0 0.18 0.06; shot 56-first-back 2; tap 0 0.5 0.789; sleep 1; shot 56b-elsewhere 2
adb shell am force-stop com.nuvio.vr; sleep 2; go --ez preview true; sleep 45; look 0 -0.45; tap 0 0.08 0.06; shot 57-restarted 2; tap 0 0.18 0.06; shot 58-restarted-seat 2
do_ profile 2; shot 59-restarted-second 2; tap 0 0.88 0.789; sleep 1; tap 0 0.5 0.542; shot 60-second-reset 2; do_ profile 1; shot 61-first-unchanged 2
# A longer film with subtitles, and five friends. Movie options are cells of 3 across: rows at .263 .417 .57; questions with many choices: rows at .455 .58 .704 .83
adb shell am force-stop com.nuvio.vr; sleep 2; go --ez preview true --es party "Maya,Leo,Ana,Christopher,Sam:buffering"; sleep 45; look 0 -0.45
V stremio://raw.githubusercontent.com/AboutThatTho/NuvioMobile/vr-preview-addon/manifest.json; sleep 9
V nuvio://movie/tt0088763; sleep 14; tap 10 0.11 0.555; sleep 55; tap 10 0.77 0.885; look 0 0; shot 70-subs-film 2
do_ press 1 3; sleep 2; look 0 -0.3; shot 71-small 0; tap 0 0.58 0.727; shot 72-captions 2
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
