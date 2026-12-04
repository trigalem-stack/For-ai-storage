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
stations=[(-450,4,92),(-449,4,98),(-447,4,95),(-451,4,96),(-420,4,98),(-414,5,100),(-410,11,103),(-391,41,94),(-389,41,99)]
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
coords=(int(spawn[0]),int(spawn[1]),int(spawn[2]))
extra=[]
for c in act['extra']:
 if 'run summon minecraft:interaction' in c: continue
 c=c.replace('15 -55 15 -90','-448 4 93 -90').replace('forceload add 0 0 63 63','forceload add -464 80 -369 127')
 if 'data merge storage hh:act1' in c:
  extra.extend(f'execute unless data storage hh:act1 ready run summon minecraft:interaction {x+.5} {y-.06:.2f} {z+.5} {base["pick_nbt"]}' for x,y,z in stations)
  extra.append('execute unless data storage hh:act1 ready if block -406 5 100 minecraft:iron_door[half=lower] run summon minecraft:interaction -405.5 5.12 100.5 {Tags:["hh_door","hh_door3","hh_new_latch"],width:1.18f,height:1.76f,response:1b}')
 extra.append(c)
# The original car already has a trunk at -430 4 86. Replace its legacy inventory
# with a locked panel; the car key turns it into a normal chest.
changes[-430,4,86]=state('red_concrete')
# Insulated ladder starts two rungs higher until the wrench removes its gate.
for y in (5,6): changes[-401,y,107]=state('iron_bars',north='false',south='false',east='false',west='false',waterlogged='false')
# A narrow opening to the shelf, with a solid sill so it isn't a walk-in door.
changes[-412,7,101]=state('air')
changes[-411,6,101]=state('spruce_planks')
# Shelves outside the front windows and a short roof boardwalk after the wrench gate.
for x,y,z in [(-418,4,102),(-417,5,102),(-416,6,102),(-415,7,102),(-414,8,102),(-414,9,101)]:
 changes[x,y,z]=state('spruce_planks')
for x,z in [(-402,106),(-403,106),(-404,106),(-404,105),(-404,104),(-404,103),(-404,102),(-404,101),(-404,100)]:
 changes[x,16,z]=state('spruce_planks')
# The red-key room is sealed from the hallway until the player retrieves its key.
for y in range(11,15):
 for z in range(97,102): changes[-406,y,z]=state('warped_planks')
 for x in range(-405,-402):
  for z in (97,101): changes[x,y,z]=state('warped_planks')
for y in range(15,21): changes[-404,y,99]=state('air')
changes[-404,10,99]=state('lime_terracotta')

# Extend the author's existing basement spawn with the washer, fake-window room,
# and a projectile-operated gate. All three use concealed interactions, not buttons.
for x in range(-392,-384):
 for z in range(91,108):
  changes[x,40,z]=state('stone_bricks')
  changes[x,44,z]=state('deepslate_tiles')
  for y in (41,42,43):
   changes[x,y,z]=state('deepslate_bricks' if x in (-392,-385) or z in (91,107) else 'air')
for x in range(-391,-385):
 for y in (41,42,43): changes[x,y,96]=state('white_concrete')
for x in (-389,-388):
 for y in (41,42): changes[x,y,96]=state('light_blue_stained_glass')
for x in range(-391,-385):
 for y in (41,42,43): changes[x,y,102]=state('iron_bars',north='false',east='true',south='false',west='true',waterlogged='false')
changes[-386,42,101]=state('target',power='0')
changes[-393,41,93]=state('iron_block')
changes[-393,42,93]=state('smooth_quartz')
changes[-386,41,107]=state('iron_block')
changes[-386,42,107]=state('iron_block')
for x,y,z in [(-390,43,93),(-388,43,99),(-389,43,105)]: changes[x,y,z]=state('sea_lantern')
for pos in [(-449,4,99),(-409,5,103),(-391,41,95)]: changes[pos]=state('barrel',facing='up',open='false')

# Basement shell construction also writes empty cells; put its crates back last.
for pos in stations: changes[pos]=state('crimson_hyphae',axis='y')

# Physical puzzle items, not command-dispenser buttons. Positions are display centers.
props=[(1,-408.5,11.30,95.5),(3,-405.5,11.30,91.5),
       (4,-410.5,7.24,101.5),(5,-409.5,5.30,100.5),(2,-403.5,11.30,99.5),(6,-387.5,41.30,105.5)]
fixed_locks=[(1,-406,11,96),(2,-400,4,107)]
seed='execute unless data storage hh:act1 ready'
for n,x,y,z in props:
 display=f'{{Tags:["hh_key{n}","hh_key_rest","hh_model"],block_state:{base["key_models"][n]},transformation:{{translation:[-0.25f,-0.43f,-0.25f],scale:[0.5f,0.5f,0.5f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}}}'
 extra.append(f'{seed} run summon minecraft:block_display {x} {y} {z} {display}')
 extra.append(f'{seed} run summon minecraft:interaction {x} {y-.16:.2f} {z} {{Tags:["hh_key_pick{n}"],width:0.65f,height:0.42f,response:1b}}')
for n,x,y,z in fixed_locks:
 extra.append(f'{seed} if block {x} {y} {z} minecraft:iron_door[half=lower] run summon minecraft:interaction {x+.5} {y+.12:.2f} {z+.5} {{Tags:["hh_door","hh_door{n}","hh_new_latch"],width:1.18f,height:1.76f,response:1b}}')
extra.extend([f'{seed} run summon minecraft:interaction -430.04 4.08 86.5 {{Tags:["hh_trunk"],width:0.9f,height:0.92f,response:1b}}',
              f'{seed} run summon minecraft:interaction -400.42 5.1 107.5 {{Tags:["hh_ladder_gate"],width:0.95f,height:1.5f,response:1b}}'])
for tag,x,y,z,width,height in [('hh_washer',-393.05,41,93.5,0.9,1.7),('hh_fake_window',-388.5,41,95.88,1.8,1.75),('hh_act_exit',-385.5,41,106.76,0.9,1.7)]:
 extra.append(f'{seed} run summon minecraft:interaction {x} {y} {z} {{Tags:["{tag}"],width:{width}f,height:{height}f,response:1b}}')
# Insert before the one-time setup flag, after the forced chunks are ready.
setup_end=next(i for i,c in enumerate(extra) if 'run data merge storage hh:act1' in c)
seed_begin=next(i for i,c in enumerate(extra) if 'run summon minecraft:block_display' in c)
extra=extra[:setup_end]+extra[seed_begin:]+extra[setup_end:seed_begin]
# Bedroom painting opens the secret passage when hit by a thrown object.
extra += ['execute unless data storage hh:act1 painting_open positioned -409 12 97 if entity @e[type=minecraft:block_display,tag=hh_fly,tag=hh_contact,distance=..1.6] run data merge storage hh:act1 {painting_open:1b}',
          'execute if data storage hh:act1 painting_open unless data storage hh:act1 painting_done run fill -410 11 96 -409 12 96 minecraft:air',
          'execute if data storage hh:act1 painting_open unless data storage hh:act1 painting_done run kill @e[type=minecraft:painting,x=-409,y=12,z=97,distance=..1.5]',
          'execute if data storage hh:act1 painting_open unless data storage hh:act1 painting_done run data merge storage hh:act1 {painting_done:1b}',
          f'execute unless data storage hh:act1 red_room_exit as @a[x=-405,y=11,z=98,dx=2,dy=2,dz=2] if items entity @s hotbar.* {base["puzzle_held"]("key",2)} run data merge storage hh:act1 {{red_room_exit:1b}}',
          'execute if data storage hh:act1 red_room_exit unless data storage hh:act1 red_room_done run fill -406 11 99 -406 12 99 minecraft:air',
          'execute if data storage hh:act1 red_room_exit unless data storage hh:act1 red_room_done run data merge storage hh:act1 {red_room_done:1b}',
          'execute if data storage hh:act1 basement_open positioned -399.5 4 107.5 as @a[gamemode=adventure,distance=..0.85] run tp @s -394.5 41 93.5 -90 0']
for tag,action in [('hh_washer','fill -393 41 93 -392 42 93 minecraft:air'),('hh_fake_window','fill -389 41 96 -388 42 96 minecraft:air'),('hh_act_exit','fill -386 41 107 -386 42 107 minecraft:air')]:
 fixture=f'@e[type=minecraft:interaction,tag={tag},nbt={{interaction:{{}}}}]'
 if tag=='hh_act_exit':
  extra.append(f'execute as {fixture} on target if items entity @s weapon.mainhand {base["puzzle_held"]("key",4)} run data merge storage hh:act1 {{finished:1b}}')
  extra.append(f'execute as {fixture} if data storage hh:act1 finished run {action}')
  extra.append(f'execute as {fixture} if data storage hh:act1 finished on target run title @s title {{"text":"Акт 1 пройден","color":"gold"}}')
  extra.append(f'execute as {fixture} if data storage hh:act1 finished run kill @s')
  extra.append(f'execute as {fixture} run data remove entity @s interaction')
 else:
  extra.extend([f'execute if entity {fixture} run {action}',f'kill {fixture}'])
extra += ['execute positioned -385.5 42.5 101.5 if block ~ ~ ~ minecraft:target if entity @e[type=minecraft:block_display,tag=hh_fly,tag=hh_contact,distance=..1.35] run fill -391 41 102 -386 43 102 minecraft:air replace minecraft:iron_bars',
          'execute positioned -385.5 42.5 101.5 if block ~ ~ ~ minecraft:target if entity @e[type=minecraft:block_display,tag=hh_fly,tag=hh_contact,distance=..1.35] run setblock ~ ~ ~ minecraft:air']
commands=base['cmd']+extra
# Hidden in the original spawn chunk, below the grass layer at Y=3.
route=[(x,z) for z in range(20) for x in (range(32) if z%2==0 else range(31,-1,-1))]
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
for pos in [(-449,4,99),(-409,5,103),(-391,41,95)]: new_tiles[pos]=tile('barrel',pos,Items=List[Compound]())
by_chunk={}
for p,s in changes.items(): by_chunk.setdefault((p[0]//16,p[2]//16),{})[p]=s

removed_beds=0; removed_frames=0; disabled=0; modified=set()
def palette_name(s): return str(s['Name']).split(':')[-1]
flowers={'dandelion','poppy','blue_orchid','allium','azure_bluet','red_tulip','orange_tulip','white_tulip','pink_tulip','oxeye_daisy','cornflower','lily_of_the_valley','wither_rose','sunflower','lilac','rose_bush','peony','torchflower','pitcher_plant','pink_petals','closed_eyeblossom','open_eyeblossom','wildflowers'}
def hidden(s): return palette_name(s).endswith('_button') or palette_name(s)=='lever' or palette_name(s).removeprefix('potted_') in flowers or palette_name(s).endswith('_bed') or palette_name(s).endswith('command_block') or palette_name(s) in ('spawner','grass','short_grass','tall_grass','chest','trapped_chest','ender_chest')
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
