# main tablet: 0, side menu: 1, keyboard: 2, screen: 10; x and y from 0 to 1
tap 0 0.88 0.71; shot 10-reef 6
do_ move 10 0.72 0.58; shot 11-pointing 2
tap 10 0.72 0.58; shot 12-sign-in 3
tap 10 0.72 0.38; shot 13-keyboard 3
tap 2 0.10 0.31; tap 2 0.30 0.31; tap 2 0.50 0.31; shot 14-typed 2
do_ press 1 1; shot 15-keyboard-closed 2
do_ press 1 1; shot 16-back 2
tap 10 0.72 0.73; shot 17-home 25
tap 1 0.5 0.26; shot 18-menu-2 6
tap 1 0.5 0.36; shot 19-menu-3 6
tap 1 0.5 0.92; shot 20-menu-last 6
do_ press 1 1; shot 21-back 4
tap 1 0.5 0.17; shot 22-home 6
do_ stick 1 0 -1; do_ stick 1 0 -1; do_ stick 1 0 -1; shot 23-scrolled 2
