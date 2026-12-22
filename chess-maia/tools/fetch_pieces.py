#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Берёт классические шахматные фигуры «cburnett» (Colin M.L. Burnett, GPLv2+)
из репозитория lichess-org/lila через GitHub API и складывает их в src/pieces.js
как SVG-фрагменты (только содержимое <svg>, viewBox 0 0 45 45).

    python3 tools/fetch_pieces.py
"""
import base64
import json
import os
import urllib.request

API = "https://api.github.com/repos/lichess-org/lila/contents/public/piece/cburnett?ref=master"
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(os.path.dirname(HERE), "src", "pieces.js")
NAMES = ["wK", "wQ", "wR", "wB", "wN", "wP", "bK", "bQ", "bR", "bB", "bN", "bP"]


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "maia-chess-build"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.load(r)


def main():
    items = {it["name"]: it for it in fetch(API)}
    out = {}
    for name in NAMES:
        data = fetch(items[name + ".svg"]["url"])
        svg = base64.b64decode(data["content"]).decode("utf-8")
        inner = svg[svg.index(">", svg.index("<svg")) + 1: svg.rindex("</svg>")]
        inner = " ".join(inner.split())
        out[name] = inner.replace('"', "'")
        print(name, len(inner), "байт")
    with open(OUT, "w", encoding="utf-8") as fh:
        fh.write("/* Фигуры cburnett (Colin M.L. Burnett, GPLv2+), viewBox 0 0 45 45.\n")
        fh.write("   Источник: lichess-org/lila/public/piece/cburnett.\n")
        fh.write("   Сгенерировано tools/fetch_pieces.py */\n")
        fh.write("window.PIECE_SVG = ")
        json.dump(out, fh, ensure_ascii=False, separators=(",", ":"))
        fh.write(";\n")
    print("готово:", OUT, os.path.getsize(OUT), "байт")


if __name__ == "__main__":
    main()
