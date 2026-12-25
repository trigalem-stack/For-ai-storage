#!/usr/bin/env python3
"""Minimal zipalign for APKs.
- Stored entries (resources.arsc, .so, ...) are aligned: 16384 for lib/*.so, 4 otherwise.
- Deflated entries keep deflate compression.
Usage: zipalign.py in.apk out.apk
"""
import struct, sys, zlib, zipfile

def local_extra(pad_needed, boundary, header_len):
    # total extra length L such that (header_len + L) % boundary == 0 and L == 0 or L >= 4
    L = (-header_len) % boundary
    if L == 0:
        return b''
    while L < 4:
        L += boundary
    return struct.pack('<HH', 0xD935, L - 4) + b'\0' * (L - 4)

def align(src, dst):
    with zipfile.ZipFile(src) as zin, open(dst, 'wb') as out:
        cd = []
        for info in zin.infolist():
            raw = zin.read(info.filename)
            name = info.filename.encode('utf-8')
            crc = zlib.crc32(raw) & 0xffffffff
            if info.compress_type == zipfile.ZIP_STORED:
                method, blob = 0, raw
            else:
                c = zlib.compressobj(9, zlib.DEFLATED, -15)
                blob = c.compress(raw) + c.flush()
                method = 8
            boundary = 16384 if (info.filename.startswith('lib/') and info.filename.endswith('.so')) else 4
            if method == 0:
                extra = local_extra(0, boundary, out.tell() + 30 + len(name))
            else:
                extra = b''
            off = out.tell()
            hdr = struct.pack('<IHHHHHIIIHH', 0x04034b50, 20, 0, method, 0, 0x21,
                              crc, len(blob), len(raw), len(name), len(extra))
            out.write(hdr + name + extra + blob)
            cd.append((name, method, crc, len(blob), len(raw), off))
        cd_start = out.tell()
        for name, method, crc, csize, usize, off in cd:
            out.write(struct.pack('<IHHHHHHIIIHHHHHII', 0x02014b50, 20, 20, 0, method, 0, 0x21,
                                  crc, csize, usize, len(name), 0, 0, 0, 0, 0, off) + name)
        cd_size = out.tell() - cd_start
        out.write(struct.pack('<IHHHHIIH', 0x06054b50, 0, 0, len(cd), len(cd), cd_size, cd_start, 0))

if __name__ == '__main__':
    align(sys.argv[1], sys.argv[2])
    print('aligned ->', sys.argv[2])
