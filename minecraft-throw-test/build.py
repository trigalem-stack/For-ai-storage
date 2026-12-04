import io, json, struct, zlib, zipfile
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
init=[f'scoreboard objectives add hh_{key} {criterion}' for key,criterion in [('use','minecraft.used:minecraft.carrot_on_a_stick'),('charge','dummy'),('gap','dummy'),('tmp','dummy')]]+['forceload add 0 0','scoreboard objectives add hh_lock dummy']
add(*(f'execute unless data storage hh:setup ready run {c}' for c in init),'data merge storage hh:setup {ready:1b}',f'give @a[tag=!hh_join] {item} 3','tag @a[tag=!hh_join] add hh_join',
 f'execute as {i}] at @s unless block ~ ~-1 ~ minecraft:oak_planks run kill @s',
 f'execute as {i},nbt={{interaction:{{}}}}] at @s store success score @s hh_tmp run execute on target unless score @s hh_lock matches 1.. unless items entity @s weapon.mainhand * run item replace entity @s weapon.mainhand with {item}',
 f'execute as {i},scores={{hh_tmp=1}}] on target run scoreboard players set @s hh_lock 9',
 f'execute as {i},scores={{hh_tmp=1}}] at @s run setblock ~ ~-1 ~ minecraft:air',f'kill {i},scores={{hh_tmp=1}}]',f'execute as {i},nbt={{interaction:{{}}}}] run data remove entity @s interaction',
 f'execute as @a[scores={{hh_charge=1..}}] unless items entity @s weapon.mainhand {held} run title @s actionbar {{"text":""}}',
 f'execute as @a[scores={{hh_charge=1..}}] unless items entity @s weapon.mainhand {held} run scoreboard players set @s hh_charge 0',
 'scoreboard players set @a[scores={hh_lock=1..,hh_use=1..}] hh_lock 9',
 'scoreboard players set @a[scores={hh_lock=1..,hh_use=1..}] hh_use 0',
 'scoreboard players remove @a[scores={hh_lock=1..}] hh_lock 1',
 'scoreboard players add @a[scores={hh_charge=1..}] hh_gap 1',
 f'execute as @a[scores={{hh_use=1..}}] if items entity @s weapon.mainhand {held} run scoreboard players set @s hh_gap 0',
 f'execute as @a[scores={{hh_use=1..}}] if items entity @s weapon.mainhand {held} unless score @s hh_charge matches 1.. run scoreboard players set @s hh_charge 1',
 'scoreboard players add @a[scores={hh_charge=1..29,hh_gap=0..3}] hh_charge 1')
for rng,bar,color in [('1..8','■□□','yellow'),('9..18','■■□','gold'),('19..30','■■■','green')]:
 add(f'title @a[scores={{hh_charge={rng},hh_gap=0..4}}] actionbar '+json.dumps(dict(text='Charge '+bar,color=color),ensure_ascii=False))
pick_nbt='{Tags:["hh_pick"],width:1.14f,height:0.18f,response:1b}'
# A recent click plus a steep downward aim buffers placement until the jump clears the block.
quick='@a[scores={hh_charge=1..,hh_gap=0..5},x_rotation=65..]'
add(f'scoreboard players set {quick} hh_tmp 0',
 f'execute as {quick} at @s positioned ~ ~-1 ~ if block ~ ~ ~ minecraft:air unless block ~ ~-1 ~ minecraft:air store success score @s hh_tmp run setblock ~ ~ ~ minecraft:oak_planks',
 f'execute as {quick} if score @s hh_tmp matches 1 at @s positioned ~ ~-1 ~ align xyz run summon minecraft:interaction ~0.5 ~1 ~0.5 {pick_nbt}',
 f'execute as {quick} if score @s hh_tmp matches 1 run scoreboard players set @s hh_gap 5',
 f'execute as {quick} if score @s hh_tmp matches 1 run tag @s add hh_placed',
 'tag @e[type=minecraft:block_display] add hh_seen')
for rng,tier in [('1..8','weak'),('9..18','mid'),('19..30','fast')]:
 add(f'execute as @a[tag=!hh_placed,scores={{hh_charge={rng},hh_gap=5..}}] at @s anchored eyes positioned ^ ^ ^ anchored feet summon minecraft:block_display run tp @s ~ ~ ~ ~ ~',
     f'tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_{tier}',
     'tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_fly','tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_seen')
add('tag @e[type=minecraft:block_display,tag=hh_seen] remove hh_seen',
 f'execute as {p},tag=!hh_model] run data merge entity @s {{block_state:{{Name:"minecraft:oak_planks"}},transformation:{{translation:[-0.25f,-0.25f,-0.25f],left_rotation:[0f,0f,0f,1f],scale:[0.5f,0.5f,0.5f],right_rotation:[0f,0f,0f,1f]}},teleport_duration:1}}',
 f'tag {p},tag=!hh_model] add hh_model',
 'item replace entity @a[scores={hh_charge=1..,hh_gap=5..}] weapon.mainhand with minecraft:air',
 'title @a[scores={hh_charge=1..,hh_gap=5..}] actionbar {"text":""}',
 'scoreboard players set @a[scores={hh_charge=1..,hh_gap=5..}] hh_charge 0','scoreboard players set @a[scores={hh_use=1..}] hh_use 0',
 'scoreboard players set @a[tag=hh_placed] hh_lock 9',
 'tag @a[tag=hh_placed] remove hh_placed')
s=p+',tag=hh_step'
h=p+',tag=hh_hit'
for step in range(6):
 add(f'tag {p}] remove hh_step',f'tag {p}] remove hh_hit')
 for tier,limit in [('weak',2),('mid',4),('fast',6)]:
  if step<limit: add(f'tag {p},tag=hh_{tier}] add hh_step')
 add(f'tag {p},tag=hh_down] add hh_step')
 for glass in ('glass','glass_pane'):
  pre=f'execute as {s},tag=!hh_weak] at @s positioned ^ ^ ^0.45 if block ~ ~ ~ minecraft:{glass} run '
  add(pre+f'particle minecraft:block{{block_state:"minecraft:{glass}"}} ~ ~ ~ 0.2 0.2 0.2 0.1 24 normal',pre+'playsound minecraft:block.glass.break blocks @a[distance=..24] ~ ~ ~ 1 1',pre+'setblock ~ ~ ~ minecraft:air')
 add(f'execute as {s}] at @s unless block ^ ^ ^0.45 minecraft:air run tag @s add hh_hit',
     f'scoreboard players set {h}] hh_tmp 0',
     f'execute as {h},tag=hh_down] at @s if block ~ ~ ~ minecraft:air store success score @s hh_tmp run setblock ~ ~ ~ minecraft:oak_planks',
     f'execute as {h},scores={{hh_tmp=1}}] at @s align xyz run summon minecraft:interaction ~0.5 ~1 ~0.5 {pick_nbt}',
     f'kill {h},scores={{hh_tmp=1}}]',
     # Two throws can claim the same cell. Raise the second one if there is room to stack.
     f'execute as {h},tag=hh_down] at @s if block ~ ~ ~ minecraft:oak_planks if block ~ ~1 ~ minecraft:air run tp @s ~ ~1 ~',
     f'execute as {h},tag=!hh_down] at @s run tp @s ~ ~ ~ ~ 90',
     f'tag {h}] add hh_down',
     f'execute as {s},tag=!hh_hit] at @s run tp @s ^ ^ ^0.45')
for tier,pitch in [('weak',6),('mid',4),('fast',3)]:
 add(f'execute as {p},tag=hh_{tier},tag=!hh_down,x_rotation=..{90-pitch}] at @s run tp @s ~ ~ ~ ~ ~{pitch}',
     f'execute as {p},tag=hh_{tier},tag=!hh_down,x_rotation={90-pitch}..] at @s run tp @s ~ ~ ~ ~ 90')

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
for x in range(3,13):
 for y in range(-55,-51):
  blocks[x,y,10]=state('glass' if x<8 else 'glass_pane',**({} if x<8 else dict(east=str(x<12).lower(),west=str(x>8).lower(),north='false',south='false',waterlogged='false')))
for x in (2,13):
 for y in range(-55,-51): blocks[x,y,10]=state('polished_andesite')
for x in range(2,5):
 blocks[x,-55,5]=state('stone_bricks'); blocks[x,-54,5]=state('stone_bricks')
path=[(x,-59,z) for z in range(1,16) for x in (range(1,15) if z%2 else range(14,0,-1))]
for k,c in enumerate(cmd):
 x,y,z=path[k]; nx,_,nz=path[k+1]
 facing='south' if nz!=z else ('east' if nx>x else 'west')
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
