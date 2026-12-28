"""Pretend controllers for the preview: python3 pads.py "hand where trigger grip stickX stickY buttons" ...
where: u,v on the main tablet, or x,y,z from the eyes. Buttons: 1 A or X, 2 B or Y, 4 thumbstick, 8 menu."""
import math, sys
for a in sys.argv[1:]:
    hand, where, *rest = a.split()
    p = [float(v) for v in where.split(',')]
    if len(p) == 2:
        x, y = (p[0] - .5) * .92, (.5 - p[1]) * .69
        p = [x, -.46 + y * math.cos(.62), -.98 - y * math.sin(.62)]
    o = (.17 if hand == '1' else -.17, -.27, -.32)
    d = [p[i] - o[i] for i in range(3)]
    print(hand, *o, round(math.atan2(-d[0], -d[2]), 4), round(math.asin(d[1] / math.hypot(*d)), 4), *rest)
