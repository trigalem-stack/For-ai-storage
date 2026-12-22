#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Рисует иконки приложения (шахматная доска + стрелка) в PNG без сторонних библиотек."""
import math
import os
import struct
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
RES = os.path.join(ROOT, "android", "res")

BG = (20, 22, 28)
LIGHT = (232, 215, 185)
DARK = (166, 124, 82)
GOLD = (255, 209, 102)
SS = 4  # supersampling


def png_write(path, w, h, pixels):
    raw = bytearray()
    for y in range(h):
        raw.append(0)
        raw.extend(pixels[y * w * 3:(y + 1) * w * 3])

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    out = b"\x89PNG\r\n\x1a\n"
    out += chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    out += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    out += chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as fh:
        fh.write(out)


def seg_dist(px, py, ax, ay, bx, by):
    vx, vy = bx - ax, by - ay
    wx, wy = px - ax, py - ay
    l2 = vx * vx + vy * vy
    t = 0.0 if l2 == 0 else max(0.0, min(1.0, (wx * vx + wy * vy) / l2))
    dx, dy = px - (ax + t * vx), py - (ay + t * vy)
    return math.hypot(dx, dy)


def in_tri(px, py, a, b, c):
    def sign(p1, p2, p3):
        return (p1[0] - p3[0]) * (p2[1] - p3[1]) - (p2[0] - p3[0]) * (p1[1] - p3[1])
    d1, d2, d3 = sign((px, py), a, b), sign((px, py), b, c), sign((px, py), c, a)
    neg = d1 < 0 or d2 < 0 or d3 < 0
    pos = d1 > 0 or d2 > 0 or d3 > 0
    return not (neg and pos)


def render(size):
    s = size * SS
    px = bytearray(s * s * 3)
    # фон: тёмный скруглённый квадрат
    r = s * 0.22
    for y in range(s):
        for x in range(s):
            # скругление
            cx = min(max(x, r), s - r)
            cy = min(max(y, r), s - r)
            if math.hypot(x - cx, y - cy) > r:
                col = (0, 0, 0)
            else:
                col = BG
            o = (y * s + x) * 3
            px[o:o + 3] = bytes(col)
    # шахматная доска 2x2
    pad = s * 0.17
    cs = (s - 2 * pad) / 2
    for i in range(2):
        for j in range(2):
            col = LIGHT if (i + j) % 2 == 0 else DARK
            x0, y0 = int(pad + i * cs), int(pad + j * cs)
            x1, y1 = int(pad + (i + 1) * cs), int(pad + (j + 1) * cs)
            for y in range(y0, y1):
                o = (y * s + x0) * 3
                px[o:o + (x1 - x0) * 3] = bytes(col) * (x1 - x0)
    # стрелка (линия + наконечник)
    ax, ay = s * 0.28, s * 0.72
    bx, by = s * 0.72, s * 0.28
    thick = s * 0.075
    ux, uy = bx - ax, by - ay
    ln = math.hypot(ux, uy)
    ux, uy = ux / ln, uy / ln
    tip = (bx, by)
    back = (bx - ux * s * 0.17, by - uy * s * 0.17)
    perp = (-uy, ux)
    hw = s * 0.10
    p1 = (back[0] + perp[0] * hw, back[1] + perp[1] * hw)
    p2 = (back[0] - perp[0] * hw, back[1] - perp[1] * hw)
    for y in range(int(s * 0.1), int(s * 0.9)):
        for x in range(int(s * 0.1), int(s * 0.9)):
            hit = seg_dist(x, y, ax, ay, back[0], back[1]) <= thick
            if not hit and in_tri(x, y, tip, p1, p2):
                hit = True
            if hit:
                o = (y * s + x) * 3
                px[o:o + 3] = bytes(GOLD)
    # даунсэмплинг
    out = bytearray(size * size * 3)
    n = SS * SS
    for y in range(size):
        for x in range(size):
            tr = tg = tb = 0
            for dy in range(SS):
                for dx in range(SS):
                    o = ((y * SS + dy) * s + (x * SS + dx)) * 3
                    tr += px[o]
                    tg += px[o + 1]
                    tb += px[o + 2]
            o = (y * size + x) * 3
            out[o] = tr // n
            out[o + 1] = tg // n
            out[o + 2] = tb // n
    return out


def main():
    sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for dpi, size in sizes.items():
        pixels = render(size)
        png_write(os.path.join(RES, "mipmap-" + dpi, "ic_launcher.png"), size, size, pixels)
        png_write(os.path.join(RES, "mipmap-" + dpi, "ic_launcher_round.png"), size, size, pixels)
    print("иконки готовы")


if __name__ == "__main__":
    main()
