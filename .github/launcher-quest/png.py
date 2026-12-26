import sys, zlib, struct
d = open(sys.argv[1] + '.rgba', 'rb').read(); w, h = 1280, 800
rows = b''.join(b'\0' + bytes(b for i in range(y * w * 4, (y + 1) * w * 4, 4) for b in d[i:i + 3]) for y in range(h - 1, -1, -1))
c = lambda t, b: struct.pack('>I', len(b)) + t + b + struct.pack('>I', zlib.crc32(t + b))
open(sys.argv[1] + '.png', 'wb').write(b'\x89PNG\r\n\x1a\n' + c(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)) + c(b'IDAT', zlib.compress(rows, 6)) + c(b'IEND', b''))
