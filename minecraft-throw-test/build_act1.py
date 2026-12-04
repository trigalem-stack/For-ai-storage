"""Build an original Act 1-inspired neighborhood using the crate system."""
import gzip
import io
import json
import runpy
import struct
import zipfile
import zlib
from collections import defaultdict
from pathlib import Path

from nbtlib import Byte, Compound, File, Int, List, Long, LongArray, String

root = Path(__file__).parent
base = runpy.run_path(str(root / 'build.py'))
nbt, state, V = (base[key] for key in ('nbt', 'state', 'V'))
item = base['item']
world = 'HH Act 1 - Neighborhood'
spawn = (15, -55, 15)
blocks, entities = {}, []

def put(x, y, z, name, **props):
    blocks[x,y,z] = state(name, **props)

def box(x0,y0,z0,x1,y1,z1,name,**props):
    for x in range(x0,x1+1):
        for y in range(y0,y1+1):
            for z in range(z0,z1+1):
                put(x,y,z,name,**props)

def shell(x0,z0,x1,z1,y,h,wall,floor,roof):
    box(x0,y-1,z0,x1,y-1,z1,floor)
    for a,b,c,d in [(x0,z0,x1,z0),(x0,z1,x1,z1),(x0,z0,x0,z1),(x1,z0,x1,z1)]:
        box(a,y,b,c,y+h-1,d,wall)
    box(x0-1,y+h,z0-1,x1+1,y+h,z1+1,roof)

def window(x,y,z,axis='x'):
    box(x,y,z,x+(axis=='x'),y+2,z+(axis=='z'),'glass')

for x in range(64):
    for z in range(64):
        for y,name in [(-64,'bedrock'),(-63,'dirt'),(-62,'dirt'),(-61,'dirt'),(-56,'grass_block')]:
            put(x,y,z,name)
# Road, curb, driveway and front walks.
box(22,-56,1,38,-56,62,'gray_concrete')
for x in (21,39): box(x,-56,1,x,-56,62,'smooth_stone')
for z in range(3,61,7): box(30,-56,z,30,-56,z+2,'yellow_concrete')
box(13,-56,14,21,-56,16,'smooth_stone')
box(39,-56,22,46,-56,28,'smooth_stone')
# Player house and neighbor house across the road. Leave clear doorways, no beds.
shell(4,7,13,20,-55,4,'white_terracotta','birch_planks','spruce_planks')
box(13,-55,14,13,-53,16,'air')
window(13,-55,9,'z'); window(6,-55,7)
box(4,-55,12,9,-53,12,'birch_planks'); box(8,-55,12,9,-53,12,'air')
box(5,-55,8,7,-55,8,'barrel',facing='south',open='false')
for x,z in [(5,8),(6,19),(11,8),(11,19)]: put(x,-52,z,'sea_lantern')
shell(43,12,59,39,-55,6,'blue_terracotta','oak_planks','dark_oak_planks')
box(43,-55,24,43,-52,26,'air')
for y in (-55,-52):
    for z in (16,20,30,34): window(43,y,z,'z')
for x in (46,52,56): window(x,-55,12); window(x,-52,39)
# Usable upper ledge, attic, basement and stepped roof.
box(46,-52,14,58,-52,37,'spruce_planks')
for k in range(3): box(45+k,-55,33,45+k,-55+k,35,'oak_planks')
box(47,-52,33,49,-52,35,'air')
shell(49,16,56,32,-48,4,'yellow_terracotta','spruce_planks','red_terracotta')
window(49,-48,22,'z'); window(52,-48,16)
for k in range(3): box(49+k,-44+k,16,56-k,-44+k,32,'red_terracotta')
box(51,-60,24,58,-57,33,'air'); box(51,-61,24,58,-61,33,'stone_bricks')
box(54,-56,31,57,-56,32,'air')
for k in range(5): box(53+k,-60+k,31,53+k,-60+k,32,'stone_bricks')
for x,z in [(45,14),(57,14),(45,37),(57,37)]: put(x,-50,z,'sea_lantern')
# Fences, hedges and trees as sight breaks. No natural entities are placed.
for z in range(8,44):
    if not 22<=z<=28: put(41,-55,z,'oak_leaves',distance='1',persistent='true',waterlogged='false')
for x,z in [(4,24),(12,28),(7,43),(52,48),(59,7),(44,48)]:
    box(x,-55,z,x,-51,z,'oak_log',axis='y')
    box(x-2,-51,z-2,x+2,-49,z+2,'oak_leaves',distance='1',persistent='true',waterlogged='false')
# A shaft for testing lethal drops, separate from the ordinary house routes.
for y in range(-55,-43): put(61,y,35,'scaffolding',bottom='false',distance='0',waterlogged='false')
box(60,-43,35,62,-43,37,'stone_bricks')
put(61,-43,35,'air')
for y in range(-55,-48): put(42,y,38,'ladder',facing='west',waterlogged='false')
# Crates use the same block + interaction pair as a thrown crate.
crates=[(6,-55,17),(7,-55,17),(8,-55,18),(45,-55,28),(47,-55,34),(56,-51,36)]
for x,y,z in crates: put(x,y,z,'crimson_hyphae',axis='y')

rules={
    'spawnRadius':'0','commandBlockOutput':'false','doMobSpawning':'false',
    'doInsomnia':'false','doPatrolSpawning':'false','doTraderSpawning':'false','doWardenSpawning':'false',
    'fallDamage':'false','naturalRegeneration':'false','doImmediateRespawn':'true',
    'keepInventory':'true','doDaylightCycle':'false','doWeatherCycle':'false',
}
setup=[f'gamerule {k} {v}' for k,v in rules.items()]
setup += [f'scoreboard objectives add hh_{n} dummy' for n in ('fall','fy','prev_y','prev_fall','impact','free')]
setup += ['forceload add 0 0 63 63']
setup += [f'summon minecraft:interaction {x+.5} {y-.06:.2f} {z+.5} {base["pick_nbt"]}' for x,y,z in crates]
play='@a[gamemode=adventure]'
protected='minecraft:barrier[minecraft:custom_data={hh_locked:1b},minecraft:item_name=\'{"text":"Закрытый слот"}\']'
slots=[f'hotbar.{i}' for i in range(4,9)]+[f'inventory.{i}' for i in range(27)]+['weapon.offhand']
extra=[f'execute unless data storage hh:act1 ready run {c}' for c in setup]
extra+=['execute unless data storage hh:act1 ready run data merge storage hh:act1 {ready:1b}',
        f'spawnpoint {play} {" ".join(map(str,spawn))} -90',
        f'effect give {play} minecraft:saturation 2 2 true',
        f'effect give {play} minecraft:resistance 2 4 true',
        f'effect give {play} minecraft:instant_health 1 4 true',
        f'execute as {play} store result score @s hh_fall run data get entity @s FallDistance 100',
        f'execute as {play} store result score @s hh_fy run data get entity @s Pos[1] 100',
        f'scoreboard players set {play} hh_impact 0',
        'execute as @a[gamemode=adventure,nbt={OnGround:1b},scores={hh_prev_fall=1..}] run scoreboard players operation @s hh_impact = @s hh_prev_y',
        'execute as @a[gamemode=adventure,nbt={OnGround:1b},scores={hh_prev_fall=1..}] run scoreboard players operation @s hh_impact -= @s hh_fy',
        'execute as @a[gamemode=adventure,nbt={OnGround:1b},scores={hh_prev_fall=1..}] run scoreboard players operation @s hh_impact += @s hh_prev_fall',
        f'execute as {play} run scoreboard players operation @s hh_prev_y = @s hh_fy',
        f'execute as {play} run scoreboard players operation @s hh_prev_fall = @s hh_fall',
        'kill @a[gamemode=adventure,scores={hh_fall=1000..}]',
        'kill @a[gamemode=adventure,scores={hh_impact=1000..}]',
        'scoreboard players set @a[gamemode=adventure,scores={hh_fall=1000..}] hh_prev_fall 0']
# F swaps the real item with the blocked offhand. Move it back before refilling.
blocker='minecraft:barrier[minecraft:custom_data~{hh_locked:1b}]'
extra += [f'scoreboard players set {play} hh_tmp 0',f'execute as {play} if items entity @s weapon.offhand * unless items entity @s weapon.offhand {blocker} if items entity @s weapon.mainhand {blocker} store success score @s hh_tmp run item replace entity @s weapon.mainhand from entity @s weapon.offhand',
          f'execute as {play} if score @s hh_tmp matches 1 if items entity @s weapon.offhand * unless items entity @s weapon.offhand {blocker} run item replace entity @s weapon.offhand with {protected}',f'scoreboard players set {play} hh_tmp 0']
for n in range(4):
    extra.append(f'execute as {play} if items entity @s hotbar.{n} {blocker} run item replace entity @s hotbar.{n} with minecraft:air')
for slot in slots:
    # Never overwrite a real stack even if it was moved into a blocked slot.
    extra.extend([f'execute as {play} unless items entity @s {slot} * run item replace entity @s {slot} with {protected}',
                  f'execute as {play} if items entity @s {slot} * unless items entity @s {slot} {blocker} unless items entity @s weapon.mainhand * store success score @s hh_tmp run item replace entity @s weapon.mainhand from entity @s {slot}',
                  f'execute as {play} if score @s hh_tmp matches 1 if items entity @s {slot} * unless items entity @s {slot} {blocker} run item replace entity @s {slot} with {protected}',
                  f'scoreboard players set {play} hh_tmp 0'])
extra += ['kill @e[type=minecraft:item,nbt={Item:{components:{"minecraft:custom_data":{hh_locked:1b}}}}]']
# Q still makes a dropped-item packet; reclaim exactly that stack for its thrower.
# Serial selection avoids assigning one player's stack to another overlapping player.
for flag in ('hh_throw','hh_keep'):
    extra.append(f'tag @e[type=minecraft:item,nbt={{Item:{{components:{{"minecraft:custom_data":{{{flag}:1b}}}}}}}}] add hh_managed')
dropped='@e[type=minecraft:item,tag=hh_managed]'
current='@e[type=minecraft:item,tag=hh_returning,limit=1]'
extra += [f'execute as {dropped} run data merge entity @s {{PickupDelay:32767s,Motion:[0d,0d,0d],NoGravity:1b,Age:-32768s}}',
          f'tag {dropped} remove hh_returning',
          f'execute as {dropped} store success score @s hh_tmp run execute on origin if entity @s[gamemode=adventure] run scoreboard players add @s hh_fall 0',
          f'tag @e[type=minecraft:item,tag=hh_managed,scores={{hh_tmp=1}},limit=1,sort=arbitrary] add hh_returning']
for n in range(4):
    extra += [f'scoreboard players set {current} hh_tmp 0',
              f'execute as {current} store success score @s hh_tmp run execute on origin if entity @s[gamemode=adventure] unless items entity @s hotbar.{n} * run item replace entity @s hotbar.{n} from entity {current} contents',
              'kill @e[type=minecraft:item,tag=hh_returning,scores={hh_tmp=1}]']
extra.append(f'scoreboard players set {play} hh_free 0')
for n in range(4):
    extra.append(f'execute as {play} unless items entity @s hotbar.{n} * run scoreboard players add @s hh_free 1')
# Furniture/route helpers stay out of the baseline fixture.
commands=base['cmd']+extra
route=[(x,z) for z in range(1,16) for x in (range(1,15) if z%2 else range(14,0,-1))]
path=[(x,y,z) for k,y in enumerate(range(-64,-56)) for x,z in (route if k%2==0 else reversed(route))]
assert len(commands)<len(path)
for k,(command,(x,y,z)) in enumerate(zip(commands,path)):
    nx,ny,nz=path[k+1]
    facing='up' if ny!=y else ('south' if nz>z else 'north') if nz!=z else ('east' if nx>x else 'west')
    put(x,y,z,'chain_command_block' if k else 'repeating_command_block',facing=facing,conditional='false')
    entities.append(Compound(id=String('minecraft:command_block'),x=Int(x),y=Int(y),z=Int(z),Command=String(command),auto=Byte(1),TrackOutput=Byte(0),powered=Byte(0),conditionMet=Byte(1),UpdateLastExecution=Byte(1)))

chunks=defaultdict(dict)
for (x,y,z),st in blocks.items(): chunks[x//16,z//16][x%16,y,z%16]=st
header=bytearray(8192); payload=bytearray()
for (cx,cz), local in sorted(chunks.items()):
    sections=[]
    for sy in range(-4,20):
        palette=[state('air')]; indices=[]
        for y in range(sy*16,sy*16+16):
            for z in range(16):
                for x in range(16):
                    st=local.get((x,y,z),palette[0])
                    if st not in palette: palette.append(st)
                    indices.append(palette.index(st))
        bs=Compound(palette=List[Compound](palette))
        if len(palette)>1:
            bits=max(4,(len(palette)-1).bit_length()); per=64//bits
            words=[sum(n<<(j*bits) for j,n in enumerate(indices[k:k+per])) for k in range(0,4096,per)]
            bs['data']=LongArray([n if n<2**63 else n-2**64 for n in words])
        sections.append(Compound(Y=Byte(sy),block_states=bs,biomes=Compound(palette=List[String](['minecraft:plains']))))
    ticks=[] if (cx,cz)!=(0,0) else [Compound(i=String('minecraft:repeating_command_block'),x=Int(1),y=Int(-64),z=Int(1),t=Int(1),p=Int(0))]
    be=[e for e in entities if (e['x']//16,e['z']//16)==(cx,cz)]
    raw=nbt(dict(DataVersion=Int(V),xPos=Int(cx),zPos=Int(cz),yPos=Int(-4),Status=String('minecraft:full'),sections=List[Compound](sections),block_entities=List[Compound](be),block_ticks=List[Compound](ticks),fluid_ticks=List[Compound](),structures=Compound(starts=Compound(),References=Compound()),LastUpdate=Long(0),InhabitedTime=Long(0),isLightOn=Byte(0)))
    compressed=zlib.compress(raw); record=struct.pack('>IB',len(compressed)+1,2)+compressed
    count=(len(record)+4095)//4096; sector=2+len(payload)//4096
    index=4*(cx+32*cz); header[index:index+4]=sector.to_bytes(3,'big')+bytes([count])
    payload.extend(record.ljust(count*4096,b'\0'))
level=File.parse(io.BytesIO(base['level'])); data=level['Data']
data['LevelName']=String(world); data['Difficulty']=Byte(2)
for axis,value in zip('XYZ',spawn): data['Spawn'+axis]=Int(value)
for key,value in rules.items(): data['GameRules'][key]=String(value)
with zipfile.ZipFile(root/'HH-Act-1.zip','w',zipfile.ZIP_DEFLATED) as z:
    z.writestr(world+'/level.dat',gzip.compress(nbt(dict(level))))
    z.writestr(world+'/region/r.0.0.mca',header+payload)
# Optional cosmetic HUD layer is distributed separately, never embedded in the map.
def png_chunk(kind,data): return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data))
transparent=b'\x89PNG\r\n\x1a\n'+png_chunk(b'IHDR',struct.pack('>IIBBBBB',9,9,8,6,0,0,0))+png_chunk(b'IDAT',zlib.compress(bytes(9*(1+9*4))))+png_chunk(b'IEND',b'')
# The imported bedroom's existing 2x2 painting uses the void slot.
# Give that surface a floral design instead of changing its collision or size.
def floral_pixel(x,y):
    if x in (0,1,30,31) or y in (0,1,30,31): return (95,61,36,255)
    if y>=15 and 14<=x<=17: return (83,124,42,255)
    if 18<=y<=21 and 17<=x<=23 or 20<=y<=24 and 8<=x<=14: return (105,143,49,255)
    for cx,cy in ((16,7),(22,11),(20,16),(12,16),(10,11)):
        if (x-cx)**2+(y-cy)**2<=15: return (237,173,61,255)
    if (x-16)**2+(y-11)**2<=10: return (135,75,32,255)
    return (43+((x+y)%4),52+((x*3+y)%5),77+((x+y*3)%6),255)
flowers=b'\x89PNG\r\n\x1a\n'+png_chunk(b'IHDR',struct.pack('>IIBBBBB',32,32,8,6,0,0,0))+png_chunk(b'IDAT',zlib.compress(b''.join(bytes([0])+b''.join(bytes(floral_pixel(x,y)) for x in range(32)) for y in range(32))))+png_chunk(b'IEND',b'')
with zipfile.ZipFile(root/'HH-Box-Resource-Pack.zip') as src, zipfile.ZipFile(root/'HH-Act-1-Resource-Pack.zip','w',zipfile.ZIP_DEFLATED) as out:
    for name in src.namelist(): out.writestr(name,src.read(name))
    out.writestr("assets/minecraft/textures/painting/void.png",flowers)
    for name in ['food_empty','food_half','food_full','food_empty_hunger','food_half_hunger','food_full_hunger','armor_empty','armor_half','armor_full','air','air_burst']:
        out.writestr(f'assets/minecraft/textures/gui/sprites/hud/{name}.png',transparent)
    for name in ('container','container_blinking','full','full_blinking','half','half_blinking','hardcore_full','hardcore_half','hardcore_full_blinking','hardcore_half_blinking'):
        out.writestr(f'assets/minecraft/textures/gui/sprites/hud/heart/{name}.png',transparent)
print(f'{world}: {len(chunks)} chunks, {len(commands)} command blocks')
