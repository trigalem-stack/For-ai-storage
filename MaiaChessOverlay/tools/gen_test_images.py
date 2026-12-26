#!/usr/bin/env python3
"""Генератор тестовых PNG для юнит-тестов классификатора/детектора.

Тянет оригинальные SVG cburnett из lichess-org/lila (public/piece/cburnett),
рендерит через resvg-py, собирает клетки и доски в app/src/test/resources/testdata.
Запуск: PYTHONPATH=/tmp/pypkg python3 tools/gen_test_images.py  (нужны pip: pillow resvg-py)
"""
import io, json, os, sys, urllib.request, base64
sys.path.insert(0,'/tmp/pypkg')
import resvg_py
from PIL import Image, ImageDraw, ImageFont

ROOT = sys.argv[1] if len(sys.argv)>1 else os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'app/src/test/resources/testdata')
os.makedirs(OUT, exist_ok=True)
CACHE=os.path.join(ROOT, 'tools', '.pieces-cache'); os.makedirs(CACHE, exist_ok=True)
def fetch_svgs():
    for name in ["wP","wN","wB","wR","wQ","wK","bP","bN","bB","bR","bQ","bK"]:
        path=os.path.join(CACHE,name+'.svg')
        if os.path.exists(path): continue
        url=f"https://api.github.com/repos/lichess-org/lila/contents/public/piece/cburnett/{name}.svg"
        req=urllib.request.Request(url, headers={"User-Agent":"maia-overlay-tests"})
        d=json.load(urllib.request.urlopen(req, timeout=30))
        open(path,'wb').write(base64.b64decode(d['content']))
fetch_svgs()
_cache={}
def render(name,size):
    k=(name,size)
    if k not in _cache:
        svg=open(os.path.join(CACHE,name+'.svg'),encoding='utf-8').read()
        png=resvg_py.svg_to_bytes(svg_string=svg,width=size,height=size,background='transparent')
        _cache[k]=Image.open(io.BytesIO(png)).convert('RGBA')
    return _cache[k]

LIGHT=(240,217,181); DARK=(181,136,99)
def paste_piece(canvas, name, x, y, box):
    p=render(name, int(box*0.92))
    canvas.alpha_composite(p,(x+(box-p.width)//2, y+(box-p.height)//2))

def make_board_image(placement, white_bottom=True, size=800, cell=None):
    # placement: dict square internal idx (0=a8) -> piece name like 'wP'
    cell = cell or size//8
    img=Image.new('RGBA',(size,size),(30,30,30,255))
    for r in range(8):
        for c in range(8):
            file = c if white_bottom else 7-c
            rank_from_top = r if white_bottom else 7-r
            rank_num = 8-rank_from_top
            is_light = ((file + rank_num) % 2 == 0)
            col = LIGHT if is_light else DARK
            d=ImageDraw.Draw(img)
            d.rectangle([c*cell, r*cell, (c+1)*cell-1, (r+1)*cell-1], fill=col+(255,))
            sq = rank_from_top*8+file
            if sq in placement:
                paste_piece(img, placement[sq], c*cell, r*cell, cell)
    return img.convert('RGB')

def start_placement(pawn8='P', pawn2='P'):
    pl={}
    back=['R','N','B','Q','K','B','N','R']
    for f,t in enumerate(back):
        pl[f]='b'+t
        pl[56+f]='w'+t
    for f in range(8):
        pl[8+f]='bP'; pl[48+f]='wP'
    return pl

# cells
for pname in ['wP','wN','wB','wR','wQ','wK','bP','bN','bB','bR','bQ','bK']:
    for sname,rgb in (('light',LIGHT),('dark',DARK)):
        img=Image.new('RGBA',(100,100),rgb+(255,))
        paste_piece(img,pname,0,0,100)
        img.convert('RGB').save(os.path.join(OUT,f'cell_{pname}_{sname}.png'))
# unicode cells
font_path='/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'
if os.path.exists(font_path):
    font=ImageFont.truetype(font_path,76)
    glyphs={'wP':'\u2659','wN':'\u2658','wB':'\u2657','wR':'\u2656','wQ':'\u2655','wK':'\u2654','bP':'\u265f','bN':'\u265e','bB':'\u265d','bR':'\u265c','bQ':'\u265b','bK':'\u265a'}
    for pname,g in glyphs.items():
        for sname,rgb in (('light',LIGHT),('dark',DARK)):
            img=Image.new('RGB',(100,100),rgb)
            d=ImageDraw.Draw(img)
            bbox=d.textbbox((0,0),g,font=font)
            tw=bbox[2]-bbox[0]; th=bbox[3]-bbox[1]
            xy=((100-tw)/2-bbox[0],(100-th)/2-bbox[1])
            if pname[0]=='w':
                d.text(xy,g,font=font,fill=(255,255,255))  # без контура: контурные глифы и есть силуэт
            else:
                d.text(xy,g,font=font,fill=(10,10,10))
            img.save(os.path.join(OUT,f'ucell_{pname}_{sname}.png'))

# boards
make_board_image(start_placement(), True).save(os.path.join(OUT,'board_start_white_bottom.png'))
make_board_image(start_placement(), False).save(os.path.join(OUT,'board_start_black_bottom.png'))
pl=start_placement()
# after 1.e4: white pawn e2(52) -> e4(36)
del pl[52]; pl[36]='wP'
make_board_image(pl, False).save(os.path.join(OUT,'board_after_e4_black_bottom.png'))
# screenshot-like: dark UI, board at y=300 size 720
shot=Image.new('RGB',(720,1280),(22,22,22))
board=make_board_image(pl, False, size=720)
shot.paste(board,(0,300))
shot.save(os.path.join(OUT,'screenshot_after_e4.png'))
print('generated into', OUT, len(os.listdir(OUT)), 'files')
