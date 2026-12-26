# main tablet: 0, side menu: 1, keyboard: 2, screen: 10; x and y from 0 to 1
tap 0 0.88 0.71; shot 10-reef 8
go --es point 10,0,0.72,0.58; tap 10 0.72 0.58; shot 11-sign-in
tap 10 0.72 0.40; shot 12-typing 3
for k in 0.10 0.30 0.50; do tap 2 $k 0.31; done; shot 13-typed 3
go --es press 1,1; shot 14-closed 3
go --es press 1,1; shot 15-back 3
tap 10 0.72 0.73; shot 16-home 25
tap 1 0.5 0.26; shot 17-menu-2 8
tap 1 0.5 0.36; shot 18-menu-3 8
tap 1 0.5 0.92; shot 19-menu-last 8
go --es press 1,1; shot 20-back-home 6
