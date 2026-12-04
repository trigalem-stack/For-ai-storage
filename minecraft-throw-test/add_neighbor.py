"""Add the Neighbor to the player's arranged save, without rebuilding that map.

Usage: python add_neighbor.py 'Hello Neighbor Act 1 - Crate Edition.zip' ./assets
Requires nbtlib and Pillow. The original save and its command block chain are read-only.
"""
import gzip
import io
import struct
import sys
import zlib
from collections import defaultdict
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

from nbtlib import Byte, Compound, File, Int, List, LongArray, String

from neighbor_commands import CLOSETS, build_commands
from neighbor_pack import build_pack

ROOT=Path(__file__).parent
WORLD='Hello Neighbor Act 1 - Neighbor Edition'


def encoded(f):
    out=io.BytesIO(); f.write(out); return out.getvalue()


def state(name,**props):
    return Compound(Name=String('minecraft:'+name), **({'Properties':Compound({k:String(v) for k,v in props.items()})} if props else {}))


def decode_records(data):
    for j in range(1024):
        sector=int.from_bytes(data[4*j:4*j+3],'big')
        if not sector: continue
        offset=4096*sector; n,typ=struct.unpack_from('>IB',data,offset)
        assert typ==2 and offset+n+4<=len(data),(j,typ)
        yield j,data[offset+5:offset+4+n]


def cheap_idle_physics(command):
    # Physics remains full-rate once active. Avoid repeating world-wide entity
    # searches for each substep when the once-per-tick probe found nothing.
    marker='@e[type=minecraft:marker,tag=hh_'
    flight='@e[type=minecraft:block_display,tag=hh_fly,tag=!hh_wait'
    if 'as @a[tag=hh_mag_user,tag=!hh_ray_stop]' in command or command.startswith('tag @a[tag=hh_mag_user,scores={hh_tmp=1}]'):
        gate='if score #mag hh_tmp matches 1..'
    elif command.startswith('execute as '+marker) and ('tag=hh_glass]' in command or 'tag=hh_light_blue_stained_glass]' in command):
        gate='if score #flight hh_tmp matches 1..'
    elif flight in command and not any(text in command for text in ('hh_model','hh_velocity','hh_vanish',' hh_speed ','hh_support_drop',' at @a','facing entity')):
        gate='if score #flight hh_tmp matches 1..'
    else:
        return command
    return 'execute '+gate+' '+(command[8:] if command.startswith('execute ') else 'run '+command)


def patch_region(data, changes, tiles, first):
    need=defaultdict(dict)
    for (x,y,z),b in changes.items(): need[x//16,z//16][x,y,z]=b
    table=bytearray(data[:8192]);table[:4096]=bytes(4096);records=bytearray();done=set()
    for slot,blob in decode_records(data):
        coord=(slot%32-32,slot//32) # input region r.-1.0.mca
        raw=zlib.decompress(blob)
        if coord in need or b'hh_fly' in raw or b'hh_mag_user' in raw:
            edits=need.get(coord,{})
            if coord in need: done.add(coord)
            f=File.parse(io.BytesIO(raw))
            for tile in f.get('block_entities',[]):
                cmd=str(tile.get('Command',''))
                if cmd=='scoreboard players set @a[tag=hh_mag_user] hh_tmp 0':
                    tile['Command']=String('execute store result score #mag hh_tmp if entity @a[tag=hh_mag_user] run '+cmd)
                else:
                    opt=cheap_idle_physics(cmd)
                    if opt!=cmd:tile['Command']=String(opt)
            assert (f['xPos'],f['zPos'])==coord and int(f['DataVersion'])>=4189
            sections={int(s['Y']):s for s in f['sections']}
            for sy in sorted({y//16 for _,y,_ in edits}):
                sec=sections.get(sy)
                if sec is None:
                    sec=Compound(Y=Byte(sy),biomes=Compound(palette=List[String](['minecraft:plains'])));sections[sy]=sec
                old=sec.get('block_states',{});pal=list(old.get('palette',[state('air')]))
                words=old.get('data',[]);bits=max(4,(len(pal)-1).bit_length());per=64//bits
                idx=[(int(words[j//per])>>(bits*(j%per)))&((1<<bits)-1) if len(words) else 0 for j in range(4096)]
                for (x,y,z),b in edits.items():
                    if y//16!=sy: continue
                    j=(y%16)*256+(z%16)*16+x%16
                    assert str(pal[idx[j]]['Name']) in ('minecraft:air','minecraft:cave_air','minecraft:void_air'), ((x,y,z),pal[idx[j]])
                    if b not in pal: pal.append(b)
                    idx[j]=pal.index(b)
                bits=max(4,(len(pal)-1).bit_length());per=64//bits
                vals=[sum(k<<(j*bits) for j,k in enumerate(idx[i:i+per])) for i in range(0,4096,per)]
                sec['block_states']=Compound(palette=List[Compound](pal),data=LongArray([n if n<2**63 else n-2**64 for n in vals]))
            f['sections']=List[Compound](sections[k] for k in sorted(sections))
            f['block_entities']=List[Compound]([*f.get('block_entities',[]),*(tiles[p] for p in edits if p in tiles)])
            if first in edits:
                x,y,z=first
                f['block_ticks']=List[Compound]([*f.get('block_ticks',[]),Compound(i=String('minecraft:repeating_command_block'),x=Int(x),y=Int(y),z=Int(z),t=Int(1),p=Int(0))])
            # Invalidate saved heights/light only in chunks where cabinet blocks
            # were added; the engine recalculates them on first load.
            if any(y>=0 for _,y,_ in edits):
                f.pop('Heightmaps',None);f['isLightOn']=Byte(0)
            blob=zlib.compress(encoded(f))
        packet=struct.pack('>IB',len(blob)+1,2)+blob
        sectors=(len(packet)+4095)//4096
        assert sectors<255
        table[4*slot:4*slot+4]=(2+len(records)//4096).to_bytes(3,'big')+bytes([sectors]);records.extend(packet.ljust(sectors*4096,b'\0'))
    assert done==set(need),(done,set(need))
    return table+records


def main(source,assets,*,lite=False):
    world='Hello Neighbor Act 1 - Performance Edition' if lite else WORLD
    filename='HH-Act-1-Performance.zip' if lite else 'HH-Act-1-Neighbor.zip'
    commands=[
        'execute store result score #flight hh_tmp if entity @e[type=minecraft:block_display,tag=hh_fly,tag=!hh_wait]',
        'execute unless data storage hh:perf loaded run forceload add -448 80',
        'execute unless data storage hh:perf loaded run data merge storage hh:perf {loaded:1b}',
    ] if lite else build_commands()
    changes={};tiles={}
    route=[(x,z) for z in range(1,16) for x in (range(1,16) if z%2 else range(15,0,-1))]
    space=[(-448+x,y,80+z) for y in range(-62,-55) for x,z in (route if (y+62)%2==0 else reversed(route))]
    assert len(commands)<len(space)
    for j,(c,p) in enumerate(zip(commands,space)):
        x,y,z=p;xx,yy,zz=space[j+1]
        face='up' if yy!=y else ('south' if zz>z else 'north') if zz!=z else ('east' if xx>x else 'west')
        changes[p]=state('repeating_command_block' if j==0 else 'chain_command_block',facing=face,conditional='false')
        tiles[p]=Compound(id=String('minecraft:command_block'),x=Int(x),y=Int(y),z=Int(z),Command=String(c),auto=Byte(1),TrackOutput=Byte(0),powered=Byte(0),conditionMet=Byte(1),UpdateLastExecution=Byte(1))
    for (x,y,z),(dx,dz) in ([] if lite else CLOSETS):
        face='north' if dz==1 else 'south'
        for i,half in enumerate(('lower','upper')):
            changes[x,y+i,z]=state('dark_oak_door',facing=face,half=half,hinge='right',open='false',powered='false')
    with ZipFile(source) as src, ZipFile(ROOT/filename,'w',ZIP_DEFLATED) as out:
        for name in src.namelist():
            if name.endswith('/'):continue
            rel=name.split('/',1)[1]
            if rel in ('session.lock','level.dat_old','resources.zip'):continue
            b=src.read(name)
            if rel=='region/r.-1.0.mca':b=patch_region(b,changes,tiles,space[0])
            elif rel=='level.dat':
                f=File.parse(io.BytesIO(gzip.decompress(b)));data=f['Data'];assert int(data['DataVersion'])==4189
                data['LevelName']=String(world);data['GameRules']['showDeathMessages']=String('false');b=gzip.compress(encoded(f))
            out.writestr(f'{world}/{rel}',b)
        notes='Performance build: Neighbor AI and closets are absent. Throwing and original puzzles remain.\n' if lite else 'Right-click a closet, then sneak to exit.\n'
        out.writestr(f'{world}/NEIGHBOR.txt',notes+'Install HH-Neighbor-Resource-Pack.zip separately.\n')
    if not lite:
        build_pack(ROOT/'HH-Act-1-Resource-Pack.zip',ROOT/'HH-Neighbor-Resource-Pack.zip',ROOT/'Neighbor-Skin.png',assets)
    print(f'{filename}: {len(commands)} additional commands; original saved entities retained')

if __name__=='__main__': main(Path(sys.argv[1]),Path(sys.argv[2]),lite='--lite' in sys.argv[3:])
