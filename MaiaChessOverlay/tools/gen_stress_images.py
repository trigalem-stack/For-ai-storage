#!/usr/bin/env python3
"""Стресс-фикстуры: НЕидеальные условия распознавания (в отличие от gen_test_images.py).

Доски: с полями и UI-барами, координатами a-h/1-8, в разных темах (коричневая,
синяя, зелёная), маленькая доска в кадре; кадры затем деградируют: JPEG-артефакты,
размытие, затемнение. Ожидаемые прямоугольники и FEN известны по построению.

Запуск: PYTHONPATH=/tmp/pypkg python3 tools/gen_stress_images.py
"""
import io, os, sys
sys.path.insert(0, '/tmp/pypkg')
import resvg_py
from PIL import Image, ImageDraw, ImageEnhance, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'app/src/test/resources/testdata')
CACHE = os.path.join(ROOT, 'tools', '.pieces-cache')
os.makedirs(OUT, exist_ok=True)

_cache = {}
def render(name, size):
    k = (name, size)
    if k not in _cache:
        svg = open(os.path.join(CACHE, name + '.svg'), encoding='utf-8').read()
        png = resvg_py.svg_to_bytes(svg_string=svg, width=size, height=size, background='transparent')
        _cache[k] = Image.open(io.BytesIO(png)).convert('RGBA')
    return _cache[k]

def board_image(placement, white_bottom, size, light, dark, labels=False):
    cell = size // 8
    img = Image.new('RGBA', (size, size), (30, 30, 30, 255))
    d = ImageDraw.Draw(img)
    font = None
    if labels:
        try:
            font = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', max(11, cell // 5))
        except Exception:
            font = ImageFont.load_default()
    for r in range(8):
        for c in range(8):
            file = c if white_bottom else 7 - c
            rank_from_top = r if white_bottom else 7 - r
            rank_num = 8 - rank_from_top
            is_light = ((file + rank_num) % 2 == 0)
            col = light if is_light else dark
            d.rectangle([c * cell, r * cell, (c + 1) * cell - 1, (r + 1) * cell - 1], fill=col + (255,))
            sq = rank_from_top * 8 + file
            if sq in placement:
                p = render(placement[sq], int(cell * 0.92))
                img.alpha_composite(p, (c * cell + (cell - p.width) // 2, r * cell + (cell - p.height) // 2))
            if labels and font is not None:
                ink = dark if is_light else light
                if c == 7:  # цифры справа, как в Lichess
                    txt = str(rank_num)
                    d.text((c * cell + cell - 12, r * cell + 2), txt, font=font, fill=ink + (255,))
                if r == 7:  # буквы снизу слева клетки
                    txt = chr(ord('a') + file)
                    d.text((c * cell + 3, r * cell + cell - 14), txt, font=font, fill=ink + (255,))
    return img.convert('RGB')

def start_placement():
    pl = {}
    back = ['R', 'N', 'B', 'Q', 'K', 'B', 'N', 'R']
    for f, t in enumerate(back):
        pl[f] = 'b' + t
        pl[56 + f] = 'w' + t
    for f in range(8):
        pl[8 + f] = 'bP'
        pl[48 + f] = 'wP'
    return pl

def degrade(img, jpeg_q, blur, bright=1.0):
    buf = io.BytesIO()
    img.save(buf, format='JPEG', quality=jpeg_q)
    buf.seek(0)
    img = Image.open(buf).convert('RGB').copy()
    if blur > 0:
        img = img.filter(ImageFilter.GaussianBlur(blur))
    if bright != 1.0:
        img = ImageEnhance.Brightness(img).enhance(bright)
    return img

BROWN = ((240, 217, 181), (181, 136, 99))
BLUE = ((222, 227, 230), (140, 162, 173))
GREEN = ((240, 240, 200), (130, 155, 100))

# 1) Поля, UI-бары, координаты, коричневая тема, старт, белые внизу. Rect=(36,260,684,908)
img = Image.new('RGB', (720, 1280), (24, 24, 24))
d = ImageDraw.Draw(img)
d.rectangle([0, 0, 720, 130], fill=(32, 32, 36))          # верхний бар
d.rectangle([24, 150, 300, 210], fill=(60, 60, 66))       # плашка соперника
d.rectangle([470, 960, 690, 1020], fill=(52, 52, 58))     # часы внизу
img.paste(board_image(start_placement(), True, 648, *BROWN, labels=True), (36, 260))
degrade(img, 70, 0.6).save(os.path.join(OUT, 'stress1_margins_labels.png'))
print('stress1 rect=(36,260,684,908) fen=startpos w')

# 2) Синяя тема, старт чёрные внизу, сильное размытие + JPEG q62 + затемнение. Rect=(0,190,720,910)
img = Image.new('RGB', (720, 1100), (18, 18, 22))
img.paste(board_image(start_placement(), False, 720, *BLUE), (0, 190))
degrade(img, 62, 1.2, bright=0.92).save(os.path.join(OUT, 'stress2_blue_blur.png'))
print('stress2 rect=(0,190,720,910) fen=startpos b')

# 3) Маленькая доска в кадре, зелёная тема, после 1.e4 чёрные внизу, blur + JPEG. Rect=(100,420,620,940)
pl = start_placement()
del pl[52]
pl[36] = 'wP'  # e4
img = Image.new('RGB', (720, 1280), (20, 22, 20))
d = ImageDraw.Draw(img)
d.rectangle([0, 0, 720, 200], fill=(28, 30, 28))
img.paste(board_image(pl, False, 520, *GREEN), (100, 420))
degrade(img, 75, 0.8).save(os.path.join(OUT, 'stress3_small_green.png'))
print('stress3 rect=(100,420,620,940) fen=after-e4 b')
print('done')
