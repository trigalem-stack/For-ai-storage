"""Patch the provided 1.17.1 world without rebuilding its houses or terrain.
Run with the original map archive as the only argument. Minecraft upgrades old
chunks itself the first time the patched copy is opened in 1.21.4.
"""
import gzip
import io
import json
import re
import runpy
import struct
import sys
import zipfile
import zlib
from pathlib import Path

from nbtlib import Byte, Compound, File, Float, Int, List, LongArray, String

root=Path(__file__).parent
act=runpy.run_path(str(root/'build_act1.py'))
base=act['base']; state=base['state']; nbt=base['nbt']
source=Path(sys.argv[1]); world='Hello Neighbor Act 1 - Crate Edition'
spawn=(-448,4,93)
stations=[(-450,4,92),(-449,4,98),(-447,4,95),(-420,4,98),(-414,5,100)]
changes={p:state('crimson_hyphae',axis='y') for p in stations}
windows=[]
# Existing main-facade panels naturally form three-high runs. Tint alternating
# adjacent pairs to prevent the generic detector spanning a window boundary.
for x,y,z,last in [(-412,6,86,89),(-412,6,98,99),(-412,6,101,102),(-412,6,107,110),(-412,11,100,101),(-412,11,103,104)]:
 for j,start in enumerate(range(z,last+1,2)):
  glass='glass' if j==0 else 'light_blue_stained_glass'
  cells=[(x,yy,zz) for yy in range(y,y+3) for zz in range(start,start+2)]
  windows.append(cells)
  changes.update({p:state(glass) for p in cells})
# Standalone supply button near the spawn, above ground.
changes[(-451,4,96)]=state('command_block',conditional='false',facing='south')
changes[(-451,4,95)]=state('oak_button',face='wall',facing='north',powered='false')
changes[(-451,5,96)]=state('oak_sign',rotation='8',waterlogged='false')
coords=(int(spawn[0]),int(spawn[1]),int(spawn[2]))
extra=[]
for c in act['extra']:
 if 'run summon minecraft:interaction' in c: continue
 c=c.replace('15 -55 15 -90','-448 4 93 -90').replace('forceload add 0 0 63 63','forceload add -464 80 -385 127')
 if 'data merge storage hh:act1' in c:
  extra.extend(f'execute unless data storage hh:act1 ready run summon minecraft:interaction {x+.5} {y-.06:.2f} {z+.5} {base["pick_nbt"]}' for x,y,z in stations)
  extra.append('execute unless data storage hh:act1 ready if block -406 5 100 minecraft:iron_door[half=lower] run summon minecraft:interaction -405.5 5.12 100.5 {Tags:["hh_door","hh_door3","hh_new_latch"],width:1.18f,height:1.76f,response:1b}')
 extra.append(c)
# Supplies are discoverable stations, never an automatic starter kit.
supplies=[((-450,4,95),'key',1,'Жёлтый ключ'),((-446,4,97),'lock',1,'Жёлтый замок'),
          ((-444,4,97),'pick',1,'Отмычка'),((-408,5,99),'magnet',1,'Магнит'),
          ((-408,5,104),'lock',2,'Красный замок'),((-410,11,102),'key',2,'Красный ключ'),
          ((-408,11,100),'key',3,'Ключ автомобиля')]
for (x,y,z),kind,n,label in supplies:
 changes[x,y,z]=state('command_block',conditional='false',facing='south')
 changes[x,y,z-1]=state('oak_button',face='wall',facing='north',powered='false')
 changes[x,y+1,z]=state('oak_sign',rotation='8',waterlogged='false')
for pos in [(-449,4,99),(-409,5,103)]: changes[pos]=state('barrel',facing='up',open='false')
commands=base['cmd']+extra
# Hidden in the original spawn chunk, below the grass layer at Y=3.
route=[(x,z) for z in range(16) for x in (range(32) if z%2==0 else range(31,-1,-1))]
path=[(-448+x,y,80+z) for y in range(3) for x,z in (route if y%2==0 else reversed(route))]
assert len(commands)<len(path)
new_tiles={}
def tile(id,pos,**data): return Compound(id=String('minecraft:'+id),**dict(zip('xyz',map(Int,pos))),**data)
def command_tile(pos,c,auto):
 return tile('command_block',pos,Command=String(c),auto=Byte(auto),TrackOutput=Byte(0),powered=Byte(0),conditionMet=Byte(1),UpdateLastExecution=Byte(1))
for k,(c,p) in enumerate(zip(commands,path)):
 x,y,z=p; nx,ny,nz=path[k+1]
 facing='up' if ny!=y else ('south' if nz>z else 'north') if nz!=z else ('east' if nx>x else 'west')
 changes[p]=state('chain_command_block' if k else 'repeating_command_block',facing=facing,conditional='false')
 new_tiles[p]=command_tile(p,c,1)
new_tiles[(-451,4,96)]=command_tile((-451,4,96),f'give @p[distance=..4] {base["item"]} 1',0)
new_tiles[(-451,5,96)]=tile('sign',(-451,5,96),**{f'Text{i}':String(json.dumps({'text':v},ensure_ascii=False)) for i,v in enumerate(('','Запасная коробка','',''),1)},Color=String('black'),GlowingText=Byte(0))
for (x,y,z),kind,n,label in supplies:
 score=f'#supply_{kind}{n}'
 new_tiles[x,y,z]=command_tile((x,y,z),f'execute unless score {score} hh_tmp matches 1 store success score {score} hh_tmp run give @p[distance=..4,scores={{hh_free=1..}}] {base["puzzle_item"](kind,n)} 1',0)
 new_tiles[x,y+1,z]=tile('sign',(x,y+1,z),**{f'Text{i}':String(json.dumps({'text':v},ensure_ascii=False)) for i,v in enumerate(('',label,'Нажми кнопку',''),1)},Color=String('black'),GlowingText=Byte(0))
for pos in [(-449,4,99),(-409,5,103)]: new_tiles[pos]=tile('barrel',pos,Items=List[Compound]())
by_chunk={}
for p,s in changes.items(): by_chunk.setdefault((p[0]//16,p[2]//16),{})[p]=s

removed_beds=0; removed_frames=0; disabled=0; modified=set()
def palette_name(s): return str(s['Name']).split(':')[-1]
flowers={'dandelion','poppy','blue_orchid','allium','azure_bluet','red_tulip','orange_tulip','white_tulip','pink_tulip','oxeye_daisy','cornflower','lily_of_the_valley','wither_rose','sunflower','lilac','rose_bush','peony','torchflower','pitcher_plant','pink_petals','closed_eyeblossom','open_eyeblossom','wildflowers'}
def hidden(s): return palette_name(s).removeprefix('potted_') in flowers or palette_name(s).endswith('_bed') or palette_name(s).endswith('command_block') or palette_name(s) in ('spawner','grass','short_grass','tall_grass','chest','trapped_chest','ender_chest')
def patch_terrain(raw):
 global removed_beds,disabled
 file=File.parse(io.BytesIO(raw)); c=file['Level']; cx,cz=int(c['xPos']),int(c['zPos']); edits=by_chunk.get((cx,cz),{})
 sections={int(s['Y']):s for s in c.get('Sections',[])}
 dirty=False
 for sy in sorted(set(sections)|{p[1]//16 for p in edits}):
  sec=sections.get(sy)
  local={((y%16)*256+(z%16)*16+x%16):s for (x,y,z),s in edits.items() if y//16==sy}
  pal=list(sec.get('Palette',[])) if sec is not None else []
  if not local and not any(hidden(b) for b in pal): continue
  dirty=True
  if not pal: pal=[state('air')]
  bits=max(4,(len(pal)-1).bit_length()); per=64//bits; words=sec.get('BlockStates',[]) if sec is not None else []
  before=[(int(words[i//per])>>(i%per*bits))&((1<<bits)-1) if len(words) else 0 for i in range(4096)]
  newpal=[]; indices=[]
  for j,a in enumerate(before):
   orig=pal[a]; name=palette_name(orig)
   if name.endswith('_bed'): removed_beds+=1
   if name.endswith('command_block'): disabled+=1
   b=local.get(j,state('air') if hidden(orig) else orig)
   if b not in newpal: newpal.append(b)
   indices.append(newpal.index(b))
  bits=max(4,(len(newpal)-1).bit_length()); per=64//bits
  ns=[sum(n<<(j*bits) for j,n in enumerate(indices[i:i+per])) for i in range(0,4096,per)]
  if sec is None: sec=Compound(Y=Byte(sy)); sections[sy]=sec
  sec['Palette']=List[Compound](newpal); sec['BlockStates']=LongArray([w if w<2**63 else w-2**64 for w in ns])
  for k in ('BlockLight','SkyLight'): sec.pop(k,None)
 if not dirty: return raw
 modified.add((cx,cz))
 c['Sections']=List[Compound](sections[k] for k in sorted(sections)); c['isLightOn']=Byte(0)
 olds=[be for be in c.get('TileEntities',[]) if str(be['id']) not in ('minecraft:bed','minecraft:command_block','minecraft:mob_spawner','minecraft:chest','minecraft:trapped_chest','minecraft:ender_chest') and tuple(int(be[k]) for k in 'xyz') not in edits]
 c['TileEntities']=List[Compound](olds+[new_tiles[p] for p in edits if p in new_tiles])
 if path[0] in edits:
  x,y,z=path[0]
  c['TileTicks']=List[Compound]([*c.get('TileTicks',[]),Compound(i=String('minecraft:repeating_command_block'),x=Int(x),y=Int(y),z=Int(z),t=Int(1),p=Int(0))])
 return nbt(dict(file))

def patch_entities(raw):
 global removed_frames
 f=File.parse(io.BytesIO(raw)); original=f.get('Entities',[])
 updated=[e for e in original if str(e['id']) not in ('minecraft:item_frame','minecraft:glow_item_frame','minecraft:zombie','minecraft:zombie_villager','minecraft:husk','minecraft:chest_minecart')]
 if len(original)==len(updated): return raw
 removed_frames+=len(original)-len(updated)
 f['Entities']=List[Compound](updated)
 return nbt(dict(f))

def patch_region(data, patch=patch_terrain):
 if not data: return data
 header=bytearray(8192); out=bytearray()
 for idx in range(1024):
  offset=int.from_bytes(data[idx*4:idx*4+3],'big')*4096
  if not offset:continue
  size,mode=struct.unpack_from('>IB',data,offset); assert mode==2,mode
  blob=data[offset+5:offset+4+size]; raw=zlib.decompress(blob); patched=patch(raw)
  if patched is not raw: blob=zlib.compress(patched)
  record=struct.pack('>IB',len(blob)+1,2)+blob
  count=(len(record)+4095)//4096; sector=2+len(out)//4096
  header[idx*4:idx*4+4]=sector.to_bytes(3,'big')+bytes([count])
  out.extend(record.ljust(count*4096,b'\0'))
 return header+out

# Keep the source DataVersion to let Mojang's data fixer upgrade the original map.
with zipfile.ZipFile(source) as original, zipfile.ZipFile(root/'HH-Act-1-Imported.zip','w',zipfile.ZIP_DEFLATED) as out:
 for name in original.namelist():
  rel=name.split('/',1)[-1]
  if name.endswith('/'): continue
  if rel=='level.dat':
   f=File.parse(io.BytesIO(gzip.decompress(original.read(name)))); d=f['Data']
   d.pop('Player',None); d['LevelName']=String(world); d['GameType']=Int(2); d['allowCommands']=Byte(1); d['Difficulty']=Byte(2)
   d['SpawnAngle']=Float(-90)
   for axis,value in zip('XYZ',coords): d['Spawn'+axis]=Int(value)
   for k,v in act['rules'].items(): d['GameRules'][k]=String(v)
   out.writestr(world+'/'+rel,gzip.compress(nbt(dict(f))))
  elif re.fullmatch(r'region/r\.-?\d+\.-?\d+\.mca',rel):
   out.writestr(world+'/'+rel,patch_region(original.read(name)))
  elif re.fullmatch(r'entities/r\.-?\d+\.-?\d+\.mca',rel):
   out.writestr(world+'/'+rel,patch_region(original.read(name),patch_entities))
  elif rel=='icon.png':
   out.writestr(world+'/'+rel,original.read(name))
 out.writestr(world+'/CREDITS.txt','Original: Hello Neighbor ACT 1 (1.17.1) by Tamas202020.\nhttps://www.planetminecraft.com/project/hello-neighbor-act-1-1-17-1-java/\nCrate Edition: gameplay overlay for Minecraft Java 1.21.4.\n')
assert set(by_chunk)<=modified
assert len(windows)==8 and all(len(w)==6 for w in windows)
print(f'Imported {len(modified)} modified chunks, disabled {disabled} old command blocks, removed {removed_beds} bed blocks and {removed_frames} frames/zombies, normalized {len(windows)} windows; {len(commands)} new chain commands')
