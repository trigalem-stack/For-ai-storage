"""Pack the supplied Steve skin and audio with display poses and bitmap overlays."""
import json
import math
import struct
import zlib
from zipfile import ZipFile, ZIP_DEFLATED


def png(w,h,pixels):
    def chunk(k,d): return struct.pack('>I',len(d))+k+d+struct.pack('>I',zlib.crc32(k+d))
    raw=b''.join(bytes([0])+b''.join(bytes(pixels(x,y)) for x in range(w)) for y in range(h))
    return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(raw))+chunk(b'IEND',b'')


def build_pack(base,out,skin_path,assets):
    from PIL import Image
    atlas=(assets/'Hello-Neighbor-on-planetminecraft-com.png').read_bytes()
    image=Image.open(assets/'Hello-Neighbor-on-planetminecraft-com.png').convert('RGBA')
    assert image.size==(64,64)
    pixels=[[image.getpixel((x,y)) for x in range(64)] for y in range(64)]
    skin_path.write_bytes(atlas)
    # Endpoints use Minecraft model units (16 = one block). The item display
    # origin sits at the fixed point of the character's feet, not eye level.
    parts=[('head',[4,21,4],[12,29,12],(0,0,8,8,8)),('body',[4,10,5.9],[12,22,10.1],(16,16,8,12,4)),
           ('armL',[.4,10,6],[4,22,10],(32,48,4,12,4)),('armR',[12,10,6],[15.6,22,10],(40,16,4,12,4)),
           ('legL',[4.05,0,6],[7.95,11,10],(16,48,4,12,4)),('legR',[8.05,0,6],[11.95,11,10],(0,16,4,12,4))]
    poses={
        'idle':{},'walk_a':{'armL':22.5,'armR':-22.5,'legL':-22.5,'legR':22.5},
        'walk_b':{'armL':-22.5,'armR':22.5,'legL':22.5,'legR':-22.5},
        'run_a':{'armL':45,'armR':-45,'legL':-45,'legR':45},
        'run_b':{'armL':-45,'armR':45,'legL':45,'legR':-45},
        'spot':{'head':-22.5,'armL':45,'armR':45}, 'throw':{'armR':-45,'armL':22.5,'head':-22.5},
        'stun':{'head':22.5,'armL':45,'armR':-45},'grab':{'armL':45,'armR':45,'head':22.5},'grab_lunge':{'armL':45,'armR':45,'head':-22.5},
        'gym_a':{'armL':-45,'armR':45},'gym_b':{'armL':45,'armR':-45,'legL':-22.5,'legR':22.5},'sleep':{},
    }
    def uv_faces(x,y,w,h,d):
        grid={'up':(d,0,w,d),'down':(d+w,0,w,d),'west':(0,d,d,h),'south':(d,d,w,h),'east':(d+w,d,d,h),'north':(2*d+w,d,w,h)}
        return {k:{'uv':[(x+i)/4,(y+j)/4,(x+i+a)/4,(y+j+b)/4],'texture':'#skin'} for k,(i,j,a,b) in grid.items()}
    def shape(name):
        elements=[]
        for part,lo,hi,uv in parts:
            f=uv_faces(*uv); lo=lo[:];hi=hi[:]
            if name=='grab_lunge' and part=='head':
                lo[2]+=2;hi[2]+=2
            if name=='sleep':
                lo,hi=[lo[0],max(0,14-hi[2]),lo[1]-8],[hi[0],max(0,14-lo[2]),hi[1]-8]
                f={new:f[old] for new,old in {'up':'south','down':'north','south':'up','north':'down','east':'east','west':'west'}.items()}
            el={'from':lo,'to':hi,'faces':f}
            if angle:=poses[name].get(part):
                axis='z' if name.startswith('gym') and part.startswith('arm') else 'x'
                el['rotation']={'origin':[(lo[0]+hi[0])/2,22 if part.startswith('arm') or part=='head' else 10,8],'axis':axis,'angle':angle,'rescale':False}
            elements.append(el)
        return {'ambientocclusion':False,'textures':{'skin':'hh:item/neighbor_skin','particle':'hh:item/neighbor_skin'},'elements':elements}
    def scare(x,y):
        r=((x-48)/47)**2+((y-46)/45)**2
        if r>1:return (0,0,0,0)
        if 16<=x<80 and 12<=y<76:
            rx=min(7,(x-16)//8);ry=min(7,(y-12)//8)
            return pixels[8+ry][8+rx]
        return (21,12,11,210) if r<.88 else (118,20,14,150)
    def splat(x,y):
        ang=math.atan2(y-42,x-56)
        r=math.hypot(x-56,(y-42)*1.35)
        limit=36+7*math.sin(5*ang)+10*math.sin(9*ang)
        if r<limit:return (153+(x*7+y*11)%65,28+(x+y)%33,21,192 if r<limit-3 else 128)
        if any((x-a)**2+(y-b)**2<s*s for a,b,s in [(13,55,5),(97,25,6),(87,68,4),(21,16,4),(104,49,2)]):return (182,30,23,142)
        return (0,0,0,0)
    with ZipFile(base) as src, ZipFile(out,'w',ZIP_DEFLATED) as z:
        for n in src.namelist():
            if n!='pack.mcmeta':z.writestr(n,src.read(n))
        def doc(name,value):z.writestr(name,json.dumps(value,separators=(',',':')))
        doc('pack.mcmeta',{'pack':{'pack_format':46,'description':'HH Act 1 · Props, Neighbor & HUD'}})
        z.writestr('assets/hh/textures/item/neighbor_skin.png',atlas)
        doc('assets/hh/sounds.json',{name:{'sounds':[{'name':f'hh:neighbor/{name}','stream':name=='chase','attenuation_distance':256}]} for name in ('chase','caught')})
        for name in ('chase','caught'):
            audio=(assets/f'{name}.ogg').read_bytes()
            assert audio.startswith(b'OggS')
            z.writestr(f'assets/hh/sounds/neighbor/{name}.ogg',audio)
        for name in poses:
            doc(f'assets/hh/models/item/neighbor_{name}.json',shape(name))
            doc(f'assets/hh/items/neighbor_{name}.json',{'model':{'type':'minecraft:model','model':f'hh:item/neighbor_{name}'}})
        z.writestr('assets/hh/textures/font/grab.png',png(96,96,scare));z.writestr('assets/hh/textures/font/tomato_splat.png',png(112,83,splat))
        doc('assets/hh/font/neighbor.json',{'providers':[{'type':'bitmap','file':'hh:font/grab.png','height':58,'ascent':41,'chars':['\ue100']},{'type':'bitmap','file':'hh:font/tomato_splat.png','height':52,'ascent':37,'chars':['\ue101']}]})
        z.writestr('assets/hh/textures/item/tomato.png',png(16,16,lambda x,y: (69,122,43,255) if y<5 and 6<=x<=9 and y>0 else (209-(x*3+y*7)%40,49+(x+y)%20,30,255) if (x-7.5)**2+(y-9)**2<36 else (0,0,0,0)))
        doc('assets/hh/items/tomato.json',{'model':{'type':'minecraft:model','model':'hh:item/tomato'}})
        doc('assets/hh/models/item/tomato.json',{'parent':'minecraft:item/generated','textures':{'layer0':'hh:item/tomato'}})
