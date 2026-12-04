import io, json, math, struct, zlib, zipfile
from pathlib import Path
from nbtlib import Byte, Compound, File, Float, Int, List, Long, LongArray, String

V=4189
world='HH Throw Test'
item='minecraft:carrot_on_a_stick[minecraft:custom_data={hh_throw:1b},minecraft:unbreakable={}]'
held='minecraft:carrot_on_a_stick[minecraft:custom_data~{hh_throw:1b}]'
p='@e[type=minecraft:block_display,tag=hh_fly'
i='@e[type=minecraft:interaction,tag=hh_pick'
cmd=[]
def add(*lines): cmd.extend(lines)
init=[f'scoreboard objectives add hh_{key} {criterion}' for key,criterion in [('use','minecraft.used:minecraft.carrot_on_a_stick'),('charge','dummy'),('gap','dummy'),('tmp','dummy'),('speed','dummy'),('steps','dummy'),('rest','dummy'),('spin','dummy'),('jam','dummy')]]+['forceload add 0 0','scoreboard objectives add hh_lock dummy']
add(*(f'execute unless data storage hh:setup ready run {c}' for c in init),'data merge storage hh:setup {ready:1b}',f'give @a[tag=!hh_join] {item} 3','tag @a[tag=!hh_join] add hh_join',
 f'execute as {i},tag=hh_restore] at @s positioned ~ ~0.08 ~ unless block ~ ~ ~ minecraft:oak_planks run clone ~ ~128 ~ ~ ~128 ~ ~ ~ ~ replace move',
 f'execute as {i}] at @s unless block ~ ~0.08 ~ minecraft:oak_planks run kill @s',
 f'execute as {i},nbt={{interaction:{{}}}}] on target if items entity @s weapon.mainhand {held} run scoreboard players set @s hh_use 1',
 f'execute as {i},nbt={{interaction:{{}}}}] at @s store success score @s hh_tmp run execute on target unless score @s hh_lock matches 1.. unless items entity @s weapon.mainhand * run item replace entity @s weapon.mainhand with {item}',
 f'execute as {i},scores={{hh_tmp=1}}] on target run scoreboard players set @s hh_lock 9',
 f'execute as {i},scores={{hh_tmp=1}},tag=hh_restore] at @s positioned ~ ~0.08 ~ run clone ~ ~128 ~ ~ ~128 ~ ~ ~ ~ replace move',
 f'execute as {i},scores={{hh_tmp=1}},tag=!hh_restore] at @s run setblock ~ ~0.08 ~ minecraft:air',f'kill {i},scores={{hh_tmp=1}}]',f'execute as {i},nbt={{interaction:{{}}}}] run data remove entity @s interaction',
 f'execute as @a[scores={{hh_charge=1..}}] unless items entity @s weapon.mainhand {held} run title @s actionbar {{"text":""}}',
 f'execute as @a[scores={{hh_charge=1..}}] unless items entity @s weapon.mainhand {held} run scoreboard players set @s hh_charge 0',
 'scoreboard players set @a[scores={hh_lock=1..,hh_use=1..}] hh_lock 9',
 'scoreboard players set @a[scores={hh_lock=1..,hh_use=1..}] hh_use 0',
 'scoreboard players remove @a[scores={hh_lock=1..}] hh_lock 1',
 'scoreboard players add @a[scores={hh_charge=1..}] hh_gap 1',
 f'execute as @a[scores={{hh_use=1..}}] if items entity @s weapon.mainhand {held} run scoreboard players set @s hh_gap 0',
 f'execute as @a[scores={{hh_use=1..}}] if items entity @s weapon.mainhand {held} unless score @s hh_charge matches 1.. run scoreboard players set @s hh_charge 1',
 'scoreboard players add @a[scores={hh_charge=1..17,hh_gap=0..3}] hh_charge 1')
tiers=[(n,f'{2*n-1}..{2*n}') for n in range(1,10)]
for n,rng in tiers:
 add(f'title @a[scores={{hh_charge={rng},hh_gap=0..3}}] actionbar '+json.dumps(dict(text=f'{n}/9  '+('■'*n)+('□'*(9-n)),color='yellow' if n<4 else 'gold' if n<8 else 'green'),ensure_ascii=False))
add('title @a[scores={hh_charge=1..,hh_gap=4}] actionbar {"text":""}')
pick_nbt='{Tags:["hh_pick"],width:1.12f,height:1.12f,response:1b}'
# A recent click plus a steep downward aim buffers placement until the jump clears the block.
quick='@a[scores={hh_charge=1..,hh_gap=0..5},x_rotation=65..]'
add(f'scoreboard players set {quick} hh_tmp 0',
 f'execute as {quick} at @s positioned ~ ~-1 ~ if block ~ ~ ~ minecraft:air unless block ~ ~-1 ~ minecraft:air store success score @s hh_tmp run setblock ~ ~ ~ minecraft:oak_planks',
 f'execute as {quick} if score @s hh_tmp matches 1 at @s positioned ~ ~-1 ~ align xyz run summon minecraft:interaction ~0.5 ~-0.06 ~0.5 {pick_nbt}',
 f'execute as {quick} if score @s hh_tmp matches 1 run scoreboard players set @s hh_gap 5',
 f'execute as {quick} if score @s hh_tmp matches 1 run tag @s add hh_placed',
 'tag @e[type=minecraft:block_display] add hh_seen')
for n,rng in tiers:
 add(f'execute as @a[tag=!hh_placed,scores={{hh_charge={rng},hh_gap=5..}}] at @s anchored eyes positioned ^ ^ ^ anchored feet summon minecraft:block_display run tp @s ~ ~ ~ ~ ~',
     f'scoreboard players set @e[type=minecraft:block_display,tag=!hh_seen] hh_speed {[5,6,7,8,9,10,12,14,16][n-1]}',
     'tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_fly','tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_seen')
add('tag @e[type=minecraft:block_display,tag=hh_seen] remove hh_seen',
 f'execute as {p},tag=!hh_model] run data merge entity @s {{block_state:{{Name:"minecraft:oak_planks"}},transformation:{{translation:[-0.25f,-0.25f,-0.25f],left_rotation:[0f,0f,0f,1f],scale:[0.5f,0.5f,0.5f],right_rotation:[0f,0f,0f,1f]}},teleport_duration:1}}',
 f'execute as {p},tag=!hh_model,scores={{hh_speed=5..7}},x_rotation=-8..12] at @s run tp @s ~ ~ ~ ~ -9',
 f'tag {p},tag=!hh_model] add hh_model',
 'item replace entity @a[scores={hh_charge=1..,hh_gap=5..}] weapon.mainhand with minecraft:air',
 'title @a[scores={hh_charge=1..,hh_gap=5..}] actionbar {"text":""}',
 'scoreboard players set @a[scores={hh_charge=1..,hh_gap=5..}] hh_charge 0','scoreboard players set @a[scores={hh_use=1..}] hh_use 0',
 'scoreboard players set @a[tag=hh_placed] hh_lock 9',
 'tag @a[tag=hh_placed] remove hh_placed')
moving=p+',tag=!hh_roll'
free=moving+',tag=!hh_contact'
contact=moving+',tag=hh_contact'
add(f'tag {p}] remove hh_moved',f'tag {p}] remove hh_contact',
    f'execute as {moving}] run scoreboard players operation @s hh_steps = @s hh_speed',
    f'scoreboard players set {moving},tag=hh_down] hh_steps 7')
for step in range(16):
 active=free+',scores={hh_steps=1..}'
 for glass,x0,x1 in [('glass',5,6),('light_blue_stained_glass',9,10)]:
  pre=f'execute as {free},scores={{hh_steps=1..,hh_speed=9..}}] at @s if block ~ ~ ~ minecraft:air positioned ^ ^ ^0.20 if block ~ ~ ~ minecraft:{glass} run '
  add(pre+f'particle minecraft:block{{block_state:"minecraft:{glass}"}} {x0+1} -53.5 10.5 0.7 1.1 0.15 0.15 55 normal',
      pre+'playsound minecraft:block.glass.break blocks @a[distance=..24] ~ ~ ~ 1 1',
      pre+f'fill {x0} -55 10 {x1} -53 10 minecraft:air replace minecraft:{glass}',
      pre+'setblock ~ ~ ~ minecraft:air')
 add(f'execute as {active}] at @s unless block ^ ^ ^0.20 minecraft:air run tag @s add hh_contact',
     f'tag {active}] add hh_moved',f'execute as {active}] at @s run tp @s ^ ^ ^0.20',
     f'scoreboard players remove {active}] hh_steps 1')
# Use the exact struck block cell, not the nearest box in the room.
for k,band in enumerate(('4..6','7..10','11..'),1):
 add(f'execute as {contact},scores={{hh_speed={band}}}] at @s positioned ^ ^ ^0.20 if block ~ ~ ~ minecraft:oak_planks align xyz positioned ~0.5 ~-0.06 ~0.5 run tag {i},tag=!hh_restore,distance=..0.04] add hh_k{k}')
add(f'scoreboard players set {p},tag=hh_moved] hh_jam 0',
    f'scoreboard players add {contact},tag=!hh_moved] hh_jam 1',
    f'tag {p}] remove hh_floor',
    f'tag {contact},tag=hh_down] add hh_floor',
    f'execute as {contact},x_rotation=10..] at @s unless block ~ ~-0.20 ~ minecraft:air run tag @s add hh_floor',
    f'execute as {contact},tag=hh_floor] run scoreboard players set @s hh_rest 9',
    f'tag {contact},tag=hh_floor] add hh_roll',
    # Walls reflect the heading and damp speed; a ceiling reverses the vertical trajectory.
    f'execute as {contact},tag=!hh_floor,x_rotation=-1..] at @s run tp @s ~ ~ ~ ~180 30',
    f'execute as {contact},tag=!hh_floor,x_rotation=-62..-1] at @s run tp @s ~ ~ ~ ~180 -12',
    f'execute as {contact},tag=!hh_floor,x_rotation=..-62] at @s run tp @s ~ ~ ~ ~ 48',
    f'scoreboard players remove {contact},tag=!hh_floor,scores={{hh_speed=4..}}] hh_speed 2',
    f'execute as {free},tag=!hh_down,scores={{hh_speed=..7}},x_rotation=..86] at @s run tp @s ~ ~ ~ ~ ~2',
    f'execute as {free},tag=!hh_down,scores={{hh_speed=8..}},x_rotation=..86] at @s run tp @s ~ ~ ~ ~ ~4',
    f'execute as {free},tag=!hh_down,x_rotation=86..] at @s run tp @s ~ ~ ~ ~ 90')
# Repeated zero-distance wall contacts fall vertically from the last safe cell.
jam=contact+',scores={hh_jam=3..}'
add(f'execute as {jam}] at @s if block ~ ~ ~ minecraft:air run tp @s ~ ~ ~ ~ 90',
    f'execute as {jam}] at @s if block ~ ~ ~ minecraft:air run tag @s add hh_down')
# A different box can occupy the display's cell before it settles. Find a free adjacent cell.
for dx,dy,dz in [(0,-1,0),(0,1,0),(1,0,0),(-1,0,0),(0,0,1),(0,0,-1)]:
 x,y,z=(f'~{n}' if n else '~' for n in (dx,dy,dz))
 add(f'execute as {p}] at @s unless block ~ ~ ~ minecraft:air if block {x} {y} {z} minecraft:air run tp @s {x} {y} {z} ~ 90')
roll=p+',tag=hh_roll'
# Drift on the floor, and resume falling if the box rolls off an edge.
for lo,hi,step in [(7,9,0.23),(4,6,0.15),(1,3,0.07)]:
 sel=roll+f',scores={{hh_rest={lo}..{hi}}}]'
 pos=f'execute as {sel} at @s rotated ~ 0 positioned ^ ^ ^{step} if block ~ ~ ~ minecraft:air run '
 add(pos+'tag @s add hh_moved',pos+'tp @s ~ ~ ~')
add(f'execute as {roll}] at @s if block ~ ~-1 ~ minecraft:air run tag @s add hh_down',
    f'execute as {roll},tag=hh_down] at @s if block ~ ~-1 ~ minecraft:air run tp @s ~ ~ ~ ~ 90',
    f'execute as {roll},tag=hh_down] at @s if block ~ ~-1 ~ minecraft:air run tag @s remove hh_roll',
    f'scoreboard players remove {roll},scores={{hh_rest=1..}}] hh_rest 1',
    f'scoreboard players add {p},tag=hh_moved,tag=!hh_roll] hh_spin 2',
    f'scoreboard players add {roll},tag=hh_moved] hh_spin 1',
    f'scoreboard players remove {p},scores={{hh_spin=12..}}] hh_spin 12')
# Rotate the visual independently of the heading, keeping its center fixed.
for k in range(12):
 angle=k*math.tau/12
 c,d=math.cos(angle),math.sin(angle)
 tx,ty=-0.25*(c-d),-0.25*(d+c)
 add(f'execute as {p},scores={{hh_spin={k}}}] run data merge entity @s {{start_interpolation:0,interpolation_duration:1,transformation:{{translation:[{tx:.6f}f,{ty:.6f}f,-0.25f],left_rotation:[0f,0f,{math.sin(angle/2):.6f}f,{math.cos(angle/2):.6f}f],scale:[0.5f,0.5f,0.5f],right_rotation:[0f,0f,0f,1f]}}}}')
settle=roll+',scores={hh_rest=0}'
add(f'scoreboard players set {settle}] hh_tmp 0',
    f'execute as {settle}] at @s unless block ~ ~ ~ minecraft:air if block ~ ~1 ~ minecraft:air run tp @s ~ ~1 ~',
    f'execute as {settle}] at @s if block ~ ~ ~ minecraft:air unless block ~ ~-1 ~ minecraft:air store success score @s hh_tmp run setblock ~ ~ ~ minecraft:oak_planks',
    f'execute as {settle}] if score @s hh_tmp matches 1 at @s align xyz run summon minecraft:interaction ~0.5 ~-0.06 ~0.5 {pick_nbt}',
    # Keep the exact original state/block entity in an altitude-separated cell of the same chunk.
    f'execute as {settle}] unless score @s hh_tmp matches 1 positioned 1 -55 1 if entity @s[dx=13,dy=6,dz=12] at @s unless block ~ ~ ~ minecraft:air unless block ~ ~ ~ minecraft:oak_planks if block ~ ~128 ~ minecraft:air store success score @s hh_tmp run clone ~ ~ ~ ~ ~ ~ ~ ~128 ~ replace move',
    f'execute as {settle}] if score @s hh_tmp matches 1 at @s if block ~ ~ ~ minecraft:air run tag @s add hh_backed',
    f'execute as {settle},tag=hh_backed] at @s run setblock ~ ~ ~ minecraft:oak_planks',
    f'execute as {settle},tag=hh_backed] at @s align xyz run summon minecraft:interaction ~0.5 ~-0.06 ~0.5 {{Tags:["hh_pick","hh_restore"],width:1.12f,height:1.12f,response:1b}}',
    f'execute as {settle}] if score @s hh_tmp matches 1 run kill @s')

add('tag @e[type=minecraft:block_display] add hh_seen')
for k,speed,pitch in [(3,8,35),(2,6,27),(1,4,20)]:
 target=i+f',tag=hh_k{k},tag=!hh_launched]'
 add(f'scoreboard players set {target} hh_tmp 0', f'execute as {target} at @s if block ~ ~1.08 ~ minecraft:air facing entity @e[type=minecraft:block_display,tag=hh_contact,limit=1,sort=nearest] feet rotated ~180 -{pitch} positioned ~ ~0.56 ~ store success score @s hh_tmp run execute summon minecraft:block_display run tp @s ~ ~ ~ ~ ~',
     f'tag {i},tag=hh_k{k},tag=!hh_launched,scores={{hh_tmp=1}}] add hh_launched',
     f'scoreboard players set @e[type=minecraft:block_display,tag=!hh_seen] hh_speed {speed}',
     'tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_fly',
     'tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_seen')
add('tag @e[type=minecraft:block_display,tag=hh_seen] remove hh_seen',
    f'execute as {i},tag=hh_launched] at @s run setblock ~ ~0.08 ~ minecraft:air',
    f'kill {i},tag=hh_launched]')
for k in (1,2,3): add(f'tag {i}] remove hh_k{k}')

# Single prebuilt full chunk, surrounded by vanilla flat terrain.
def nbt(data):
 b=io.BytesIO(); File(Compound(data)).write(b); return b.getvalue()
def state(name, **props):
 d=Compound(Name=String('minecraft:'+name))
 if props: d['Properties']=Compound({k:String(v) for k,v in props.items()})
 return d
blocks={}; entities=[]
for x in range(16):
 for z in range(16):
  for y,name in [(-64,'bedrock'),(-63,'dirt'),(-62,'dirt'),(-61,'grass_block'),(-56,'smooth_stone')]: blocks[x,y,z]=state(name)
  if x in (0,15) or z in (0,15): blocks[x,-55,z]=state('stone_bricks')
for x in range(1,15):
 for y in range(-55,-49): blocks[x,y,14]=state('stone_bricks')
for x in (5,6,9,10):
 for y in range(-55,-52):
  blocks[x,y,10]=state('glass' if x<8 else 'light_blue_stained_glass')
for x in (4,7,8,11):
 for y in range(-55,-52): blocks[x,y,10]=state('polished_andesite')
for x in range(2,5):
 blocks[x,-55,5]=state('stone_bricks'); blocks[x,-54,5]=state('stone_bricks')
route=[(x,z) for z in range(1,16) for x in (range(1,15) if z%2 else range(14,0,-1))]
path=[(x,y,z) for k,y in enumerate(range(-59,-56)) for x,z in (route if k%2==0 else reversed(route))]
assert len(cmd)<len(path)
for k,c in enumerate(cmd):
 x,y,z=path[k]; nx,ny,nz=path[k+1]
 facing='up' if ny!=y else ('south' if nz>z else 'north') if nz!=z else ('east' if nx>x else 'west')
 blocks[x,y,z]=state('repeating_command_block' if not k else 'chain_command_block',conditional='false',facing=facing)
 entities.append(Compound(id=String('minecraft:command_block'),x=Int(x),y=Int(y),z=Int(z),Command=String(c),auto=Byte(1),TrackOutput=Byte(0),powered=Byte(0),conditionMet=Byte(1),UpdateLastExecution=Byte(1)))
sections=[]
for sy in range(-4,20):
 palette=[state('air')]; indices=[]
 for y in range(sy*16,sy*16+16):
  for z in range(16):
   for x in range(16):
    st=blocks.get((x,y,z),palette[0]);
    if st not in palette: palette.append(st)
    indices.append(palette.index(st))
 bs=Compound(palette=List[Compound](palette))
 if len(palette)>1:
  bits=max(4,(len(palette)-1).bit_length()); per=64//bits
  words=[sum(n<<(j*bits) for j,n in enumerate(indices[k:k+per])) for k in range(0,4096,per)]
  bs['data']=LongArray([n if n<2**63 else n-2**64 for n in words])
 sections.append(Compound(Y=Byte(sy),block_states=bs,biomes=Compound(palette=List[String](['minecraft:plains']))))
chunk=nbt(dict(DataVersion=Int(V),xPos=Int(0),zPos=Int(0),yPos=Int(-4),Status=String('minecraft:full'),sections=List[Compound](sections),block_entities=List[Compound](entities),block_ticks=List[Compound]([Compound(i=String('minecraft:repeating_command_block'),x=Int(1),y=Int(-59),z=Int(1),t=Int(1),p=Int(0))]),fluid_ticks=List[Compound](),structures=Compound(starts=Compound(),References=Compound()),LastUpdate=Long(0),InhabitedTime=Long(0),isLightOn=Byte(0)))
compressed=zlib.compress(chunk); record=struct.pack('>IB',len(compressed)+1,2)+compressed
count=(len(record)+4095)//4096
region=bytes([0,0,2,count])+bytes(8188)+record.ljust(count*4096,b'\0')
flat=Compound(type=String('minecraft:flat'),settings=Compound(biome=String('minecraft:plains'),lakes=Byte(0),features=Byte(0),structure_overrides=List[String](),layers=List[Compound]([Compound(block=String('minecraft:'+name),height=Int(height)) for name,height in [('bedrock',1),('dirt',2),('grass_block',1)]])))
level=nbt(dict(Data=Compound(DataVersion=Int(V),version=Int(19133),Version=Compound(Id=Int(V),Name=String('1.21.4'),Series=String('main'),Snapshot=Byte(0)),LevelName=String(world),initialized=Byte(1),allowCommands=Byte(1),GameType=Int(2),Difficulty=Byte(0),SpawnX=Int(7),SpawnY=Int(-55),SpawnZ=Int(2),SpawnAngle=Float(0),GameRules=Compound(spawnRadius=String('0'),commandBlockOutput=String('false'),doMobSpawning=String('false')),WorldGenSettings=Compound(seed=Long(5),generate_features=Byte(0),bonus_chest=Byte(0),dimensions=Compound({'minecraft:overworld':Compound(type=String('minecraft:overworld'),generator=flat),'minecraft:the_nether':Compound(type=String('minecraft:the_nether'),generator=Compound(type=String('minecraft:noise'),settings=String('minecraft:nether'),biome_source=Compound(type=String('minecraft:multi_noise'),preset=String('minecraft:nether')))),'minecraft:the_end':Compound(type=String('minecraft:the_end'),generator=Compound(type=String('minecraft:noise'),settings=String('minecraft:end'),biome_source=Compound(type=String('minecraft:the_end'))))})),DataPacks=Compound(Enabled=List[String](['vanilla']),Disabled=List[String]()))))
import gzip
out=Path(__file__).with_name('HH-Throw-Test.zip')
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
 z.writestr(world+'/level.dat',gzip.compress(level)); z.writestr(world+'/region/r.0.0.mca',region)
assert len(entities)==len(cmd) and len(region)==(2+count)*4096
print(f'{out}: {len(cmd)} command blocks')
