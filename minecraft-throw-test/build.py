import io, json, math, struct, zlib, zipfile
from pathlib import Path
from nbtlib import Byte, Compound, File, Float, Int, List, Long, LongArray, String

V=4189
world='HH Throw Test'
item='''minecraft:carrot_on_a_stick[minecraft:custom_data={hh_throw:1b},minecraft:unbreakable={},minecraft:item_model="hh:box",minecraft:item_name='{"text":"Коробка"}']'''
held='minecraft:carrot_on_a_stick[minecraft:custom_data~{hh_throw:1b}]'
p='@e[type=minecraft:block_display,tag=hh_fly'
i='@e[type=minecraft:interaction,tag=hh_pick'
cmd=[]
def add(*lines): cmd.extend(lines)
init=[f'scoreboard objectives add hh_{key} {criterion}' for key,criterion in [('use','minecraft.used:minecraft.carrot_on_a_stick'),('charge','dummy'),('gap','dummy'),('tmp','dummy'),('speed','dummy'),('steps','dummy'),('rest','dummy'),('spin','dummy'),('x','dummy'),('y','dummy'),('z','dummy'),('vx','dummy'),('vy','dummy'),('vz','dummy'),('old','dummy')]]+['scoreboard objectives add hh_lock dummy','scoreboard players set #neg hh_tmp -1','scoreboard players set #half hh_tmp 2','scoreboard players set #three hh_tmp 3','scoreboard players set #four hh_tmp 4']
add(*(f'execute unless data storage hh:setup ready run {c}' for c in init),'execute unless data storage hh:setup ready run data merge storage hh:setup {ready:1b}',
 'execute unless entity @e[type=minecraft:marker,tag=hh_anchor,distance=..0.1] run forceload add ~-1 ~-1 ~14 ~14',
 'execute unless entity @e[type=minecraft:marker,tag=hh_anchor,distance=..0.1] run summon minecraft:marker ~ ~ ~ {Tags:["hh_anchor"]}',
 f'execute as {i},tag=hh_restore,tag=hh_tall] at @s positioned ~ ~0.08 ~ unless block ~ ~ ~ minecraft:crimson_hyphae run clone ~ ~128 ~ ~ ~129 ~ ~ ~ ~ replace move',
 f'execute as {i},tag=hh_restore,tag=!hh_tall] at @s positioned ~ ~0.08 ~ unless block ~ ~ ~ minecraft:crimson_hyphae run clone ~ ~128 ~ ~ ~128 ~ ~ ~ ~ replace move',
 f'execute as {i}] at @s unless block ~ ~0.08 ~ minecraft:crimson_hyphae run kill @s',
 f'execute as {i},nbt={{interaction:{{}}}}] on target if items entity @s weapon.mainhand {held} run scoreboard players set @s hh_use 1',
 f'execute as {i},nbt={{interaction:{{}}}}] at @s store success score @s hh_tmp run execute on target unless score @s hh_lock matches 1.. unless items entity @s weapon.mainhand * run item replace entity @s weapon.mainhand with {item}',
 f'execute as {i},scores={{hh_tmp=1}}] on target run scoreboard players set @s hh_lock 9',
 f'execute as {i},scores={{hh_tmp=1}},tag=hh_restore,tag=hh_tall] at @s positioned ~ ~0.08 ~ run clone ~ ~128 ~ ~ ~129 ~ ~ ~ ~ replace move',
 f'execute as {i},scores={{hh_tmp=1}},tag=hh_restore,tag=!hh_tall] at @s positioned ~ ~0.08 ~ run clone ~ ~128 ~ ~ ~128 ~ ~ ~ ~ replace move',
 f'execute as {i},scores={{hh_tmp=1}},tag=!hh_restore] at @s run setblock ~ ~0.08 ~ minecraft:air',f'kill {i},scores={{hh_tmp=1}}]',f'execute as {i},nbt={{interaction:{{}}}}] run data remove entity @s interaction',
 f'execute as @a[scores={{hh_charge=1..}}] unless items entity @s weapon.mainhand {held} run title @s actionbar {{"text":""}}',
 f'execute as @a[scores={{hh_charge=1..}}] unless items entity @s weapon.mainhand {held} run scoreboard players set @s hh_charge 0',
 'scoreboard players set @a[scores={hh_lock=1..,hh_use=1..}] hh_lock 9',
 'scoreboard players set @a[scores={hh_lock=1..,hh_use=1..}] hh_use 0',
 'scoreboard players remove @a[scores={hh_lock=1..}] hh_lock 1',
 'scoreboard players add @a[scores={hh_charge=1..}] hh_gap 1',
 f'execute as @a[scores={{hh_use=1..}}] if items entity @s weapon.mainhand {held} run scoreboard players set @s hh_gap 0',
 f'execute as @a[scores={{hh_use=1..}}] if items entity @s weapon.mainhand {held} unless score @s hh_charge matches 1.. run scoreboard players set @s hh_charge 1',
 'scoreboard players add @a[scores={hh_charge=1..26,hh_gap=0..3}] hh_charge 1')
tiers=[(n,f'{3*n-2}..{3*n}') for n in range(1,10)]
for n,rng in tiers:
 add(f'title @a[scores={{hh_charge={rng},hh_gap=0..9}}] actionbar '+json.dumps(dict(text=f'{n}/9  '+('■'*n)+('□'*(9-n)),color='yellow' if n<4 else 'gold' if n<8 else 'green'),ensure_ascii=False))
pick_nbt='{Tags:["hh_pick"],width:1.12f,height:1.12f,response:1b}'
# A recent click plus a steep downward aim buffers placement until the jump clears the block.
add('tag @a[scores={hh_charge=2,hh_gap=0},x_rotation=82..90] add hh_aimed_down',
    'tag @a[tag=hh_aimed_down,x_rotation=-90..81] remove hh_aimed_down',
    'tag @a[tag=hh_aimed_down,scores={hh_charge=0}] remove hh_aimed_down')
quick='@a[tag=hh_aimed_down,scores={hh_charge=1..,hh_gap=0..5},x_rotation=82..90]'
# Vanilla tags cover ordinary flowers, saplings, and replaceable vegetation.
soft=('minecraft:air','#minecraft:replaceable','#minecraft:flowers','#minecraft:saplings')
def solid(y='~'):
 return ' '.join(f'unless block ~ {y} ~ {block}' for block in soft)
tall_plants=('tall_grass','large_fern','sunflower','lilac','rose_bush','peony','pitcher_plant')

def placement(sel,offset):
 """Place once; retain any displaced plant as an exact vanilla block-state copy."""
 pos=f'execute as {sel} at @s {offset}'
 variants=(('',''),('hh_restore','"hh_restore"'),('hh_tall','"hh_restore","hh_tall"'))
 add(f'scoreboard players set {sel} hh_tmp 0')
 for tag in ('hh_saved','hh_pair'):
  add(f'tag {sel} remove {tag}')
 add(f'{pos} if block ~ ~ ~ minecraft:air {solid("~-1")} store success score @s hh_tmp run setblock ~ ~ ~ minecraft:crimson_hyphae')
 for block in tall_plants:
  add(f'{pos} if block ~ ~ ~ minecraft:{block}[half=lower] run tag @s add hh_pair')
 for block in soft[1:]:
  # Copy only the plant, not the original soil. A soil block keeps the backup alive.
  rule=f'{pos} unless score @s hh_tmp matches 1 if block ~ ~ ~ {block} unless block ~ ~ ~ minecraft:air unless block ~ ~ ~ minecraft:water unless block ~ ~ ~ minecraft:lava {solid("~-1")} if block ~ ~128 ~ minecraft:air'
  add(rule+' run setblock ~ ~127 ~ minecraft:dirt keep',
      rule+' unless entity @s[tag=hh_pair] store success score @s hh_tmp run clone ~ ~ ~ ~ ~ ~ ~ ~128 ~ replace move',
      rule+' if entity @s[tag=hh_pair] if block ~ ~129 ~ minecraft:air store success score @s hh_tmp run clone ~ ~ ~ ~ ~1 ~ ~ ~128 ~ replace move')
 add(f'{pos} if score @s hh_tmp matches 1 if block ~ ~ ~ minecraft:air run tag @s add hh_saved',
     f'{pos} if entity @s[tag=hh_saved] run setblock ~ ~ ~ minecraft:crimson_hyphae')
 for variant,extra in variants:
  filt='unless entity @s[tag=hh_saved]' if not variant else ('if entity @s[tag=hh_saved,tag=!hh_pair]' if variant=='hh_restore' else 'if entity @s[tag=hh_saved,tag=hh_pair]')
  conf=pick_nbt.replace('"hh_pick"','"hh_pick",'+extra) if extra else pick_nbt
  add(f'{pos} if score @s hh_tmp matches 1 {filt} align xyz run summon minecraft:interaction ~0.5 ~-0.06 ~0.5 {conf}')

placement(quick,'positioned ~ ~-1 ~')
add(f'execute as {quick} if score @s hh_tmp matches 1 run tag @s add hh_placed',
    'scoreboard players set @a[tag=hh_placed] hh_gap 10',
    'tag @e[type=minecraft:block_display] add hh_seen')
for n,rng in tiers:
 add(f'execute as @a[tag=!hh_placed,scores={{hh_charge={rng},hh_gap=10..}}] at @s anchored eyes positioned ^ ^ ^ anchored feet summon minecraft:block_display run tp @s ~ ~ ~ ~ ~',
     f'scoreboard players set @e[type=minecraft:block_display,tag=!hh_seen] hh_speed {[2,3,4,5,7,9,11,13,15][n-1]}',
     'tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_fly','tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_seen')
add('tag @e[type=minecraft:block_display,tag=hh_seen] remove hh_seen',
 f'execute as {p},tag=!hh_model] run data merge entity @s {{block_state:{{Name:"minecraft:crimson_hyphae"}},transformation:{{translation:[-0.25f,-0.25f,-0.25f],left_rotation:[0f,0f,0f,1f],scale:[0.5f,0.5f,0.5f],right_rotation:[0f,0f,0f,1f]}},teleport_duration:1}}',
 f'execute as {p},tag=!hh_model,scores={{hh_speed=2..4}},x_rotation=-4..4] at @s run tp @s ~ ~ ~ ~ -6',
 f'tag {p},tag=!hh_model] add hh_model',
 'item replace entity @a[scores={hh_charge=1..,hh_gap=10..}] weapon.mainhand with minecraft:air',
 'title @a[scores={hh_charge=1..,hh_gap=10..}] actionbar {"text":""}',
 'scoreboard players set @a[scores={hh_charge=1..,hh_gap=10..}] hh_charge 0','scoreboard players set @a[scores={hh_use=1..}] hh_use 0',
 'scoreboard players set @a[tag=hh_placed] hh_lock 9',
 'tag @a[tag=hh_placed] remove hh_placed',
 'tag @a[tag=hh_aimed_down,scores={hh_charge=0}] remove hh_aimed_down')
# Fixed-point velocity, in thousandths of a block per quarter tick.
# Probe the player's original direction once; display rotation is no longer a physics input.
new=p+',tag=!hh_velocity'
for j,axis in enumerate('xyz'):
 add(f'execute as {new}] store result score @s hh_{axis} run data get entity @s Pos[{j}] 1000')
for speed in range(2,16):
 add(f'execute as {new},scores={{hh_speed={speed}}}] at @s run tp @s ^ ^ ^{speed*0.05:.2f}')
for j,axis in enumerate('xyz'):
 add(f'execute as {new}] store result score @s hh_v{axis} run data get entity @s Pos[{j}] 1000',
     f'execute as {new}] run scoreboard players operation @s hh_v{axis} -= @s hh_{axis}',
     f'execute as {new}] store result entity @s Pos[{j}] double 0.001 run scoreboard players get @s hh_{axis}')
add(f'scoreboard players set {new}] hh_rest 0',f'tag {new}] add hh_velocity',
    f'tag {p}] remove hh_contact',f'tag {p}] remove hh_ground',f'tag {p}] remove hh_moved',
    f'scoreboard players remove {p},scores={{hh_vy=-400..}}] hh_vy 25')
# Recover if another simultaneous landing placed a block around this display.
add(f'tag {p}] remove hh_rescued')
for dx,dy,dz in [(0,1,0),(1,0,0),(-1,0,0),(0,0,1),(0,0,-1),(0,-1,0)]:
 x,y,z=(f'~{n}' if n else '~' for n in (dx,dy,dz))
 pre=f'execute as {p}] at @s {solid()} if block {x} {y} {z} minecraft:air run '
 add(pre+'tag @s add hh_rescued',pre+f'tp @s {x} {y} {z}')
for j,axis in enumerate('xyz'):
 add(f'execute as {p},tag=hh_rescued] store result score @s hh_{axis} run data get entity @s Pos[{j}] 1000',
     f'scoreboard players set {p},tag=hh_rescued] hh_v{axis} 0')
for step in range(4):
 for j,axis in enumerate('xyz'):
  vel=f'hh_v{axis}'; coord=f'hh_{axis}'
  add(f'tag {p}] remove hh_blocked',
      f'execute as {p}] run scoreboard players operation @s hh_old = @s {coord}',
      f'execute as {p}] run scoreboard players operation @s {coord} += @s {vel}',
      f'execute as {p}] store result entity @s Pos[{j}] double 0.001 run scoreboard players get @s {coord}')
  for glass in ('glass','light_blue_stained_glass'):
   for band in ('..-340','340..'):
    pre=f'execute as {p},scores={{{vel}={band}}}] at @s if block ~ ~ ~ minecraft:{glass} align xyz run '
    add(pre+f'summon minecraft:marker ~0.5 ~0.5 ~0.5 {{Tags:["hh_window","hh_{glass}"]}}')
  add(f'execute as {p}] at @s {solid()} run tag @s add hh_blocked')
  if axis=='y':
   add(f'execute as {p},scores={{hh_vy=..-1}}] at @s {solid("~-0.23")} run tag @s add hh_blocked',
       f'tag {p},tag=hh_blocked,scores={{hh_vy=..-1}}] add hh_ground')
  blocked=p+',tag=hh_blocked'
  add(f'tag {blocked}] add hh_contact')
  for k,bands in enumerate((('-329..-120','120..329'),('-549..-330','330..549'),('..-550','550..')),1):
   for band in bands: add(f'execute as {blocked},scores={{{vel}={band}}}] at @s if block ~ ~ ~ minecraft:crimson_hyphae align xyz positioned ~0.5 ~-0.06 ~0.5 run tag {i},distance=..0.04] add hh_k{k}')
  add(f'tag {p},tag=!hh_blocked,scores={{{vel}=..-12}}] add hh_moved',
      f'tag {p},tag=!hh_blocked,scores={{{vel}=12..}}] add hh_moved',
      f'execute as {blocked}] run scoreboard players operation @s {coord} = @s hh_old',
      f'execute as {blocked}] store result entity @s Pos[{j}] double 0.001 run scoreboard players get @s {coord}',
      f'execute as {blocked}] run scoreboard players operation @s {vel} *= #neg hh_tmp',
      f'execute as {blocked}] run scoreboard players operation @s {vel} /= {"#three" if axis=="y" else "#half"} hh_tmp')
  if axis=='y': add(f'scoreboard players set {blocked},tag=hh_ground,scores={{hh_vy=0..34}}] hh_vy 0')
# Recognize a complete 2-wide by 3-high vertical pane around the actual hit cell.
for glass in ('glass','light_blue_stained_glass'):
 for dx,dz in ((1,0),(0,1)):
  for col in range(2):
   for row in range(3):
    cells=[((u-col)*dx,v-row,(u-col)*dz) for u in range(2) for v in range(3)]
    def rel(cell): return ' '.join(f'~{n}' if n else '~' for n in cell)
    test=' '.join(f'if block {rel(cell)} minecraft:{glass}' for cell in cells)
    pre=f'execute as @e[type=minecraft:marker,tag=hh_{glass}] at @s {test} run '
    add(pre+f'particle minecraft:block{{block_state:"minecraft:{glass}"}} ~ ~ ~ 0.7 1 0.7 0.15 48 normal',
        pre+'playsound minecraft:block.glass.break blocks @a[distance=..24] ~ ~ ~ 1 1',
        pre+f'fill {rel(cells[0])} {rel(cells[-1])} minecraft:air replace minecraft:{glass}')
add('kill @e[type=minecraft:marker,tag=hh_window]')
# Once on the ground, friction bleeds off horizontal momentum. Stop only when supported.
for axis in 'xz':
 add(f'execute as {p},tag=hh_ground] run scoreboard players operation @s hh_v{axis} *= #three hh_tmp',
     f'execute as {p},tag=hh_ground] run scoreboard players operation @s hh_v{axis} /= #four hh_tmp')
slow=p+',tag=hh_ground,scores={hh_vx=-40..40,hh_vy=-35..35,hh_vz=-40..40}'
add(f'tag {p}] remove hh_slow',f'tag {slow}] add hh_slow',
    f'scoreboard players set {p},tag=!hh_slow] hh_rest 0',
    f'scoreboard players add {p},tag=hh_slow] hh_rest 1',
    f'scoreboard players add {p},tag=hh_moved] hh_spin 1',
    f'scoreboard players remove {p},scores={{hh_spin=12..}}] hh_spin 12')
# Rotate the visual independently of the heading, keeping its center fixed.
for k in range(12):
 angle=k*math.tau/12
 c,d=math.cos(angle),math.sin(angle)
 tx,ty=-0.25*(c-d),-0.25*(d+c)
 add(f'execute as {p},scores={{hh_spin={k}}}] run data merge entity @s {{start_interpolation:0,interpolation_duration:1,transformation:{{translation:[{tx:.6f}f,{ty:.6f}f,-0.25f],left_rotation:[0f,0f,{math.sin(angle/2):.6f}f,{math.cos(angle/2):.6f}f],scale:[0.5f,0.5f,0.5f],right_rotation:[0f,0f,0f,1f]}}}}')
settle=p+',tag=hh_ground,scores={hh_rest=4..}'
add(f'execute as {settle}] at @s {solid()} if block ~ ~1 ~ minecraft:air run tp @s ~ ~1 ~')
placement(settle+']','')
add(f'execute as {settle}] if score @s hh_tmp matches 1 run kill @s')

add('tag @e[type=minecraft:block_display] add hh_seen')
for k,speed,pitch in [(3,4,16),(2,3,12),(1,2,8)]:
 target=i+f',tag=hh_k{k},tag=!hh_launched]'
 add(f'scoreboard players set {target} hh_tmp 0', f'execute as {target} at @s if block ~ ~1.08 ~ minecraft:air facing entity @e[type=minecraft:block_display,tag=hh_contact,limit=1,sort=nearest] feet rotated ~180 -{pitch} positioned ~ ~0.56 ~ store success score @s hh_tmp run execute summon minecraft:block_display run tp @s ~ ~ ~ ~ ~',
     f'tag {i},tag=hh_k{k},tag=!hh_launched,scores={{hh_tmp=1}}] add hh_launched',
     f'scoreboard players set @e[type=minecraft:block_display,tag=!hh_seen] hh_speed {speed}',
     'tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_fly',
     'tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_seen')
# A normal placed box whose support disappeared resumes simulation as a vertical drop.
drop=i+',tag=!hh_restore,tag=!hh_launched'
add(f'scoreboard players set {drop}] hh_tmp 0',
    f'execute as {drop}] at @s positioned ~ ~0.08 ~ align xyz if block ~ ~ ~ minecraft:crimson_hyphae if block ~ ~-1 ~ minecraft:air store success score @s hh_tmp run summon minecraft:block_display ~0.5 ~0.5 ~0.5 {{Tags:["hh_fly","hh_support_drop"],Rotation:[0f,90f]}}',
    f'tag {drop},scores={{hh_tmp=1}}] add hh_launched',
    'scoreboard players set @e[type=minecraft:block_display,tag=hh_support_drop] hh_speed 2',
    'tag @e[type=minecraft:block_display,tag=hh_support_drop] remove hh_support_drop')
add('tag @e[type=minecraft:block_display,tag=hh_seen] remove hh_seen',
    f'execute as {i},tag=hh_launched,tag=hh_restore,tag=hh_tall] at @s positioned ~ ~0.08 ~ run clone ~ ~128 ~ ~ ~129 ~ ~ ~ ~ replace move',
    f'execute as {i},tag=hh_launched,tag=hh_restore,tag=!hh_tall] at @s positioned ~ ~0.08 ~ run clone ~ ~128 ~ ~ ~128 ~ ~ ~ ~ replace move',
    f'execute as {i},tag=hh_launched,tag=!hh_restore] at @s run setblock ~ ~0.08 ~ minecraft:air',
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
path=[(x,y,z) for k,y in enumerate(range(-60,-56)) for x,z in (route if k%2==0 else reversed(route))]
assert len(cmd)<len(path)
for k,c in enumerate(cmd):
 x,y,z=path[k]; nx,ny,nz=path[k+1]
 facing='up' if ny!=y else ('south' if nz>z else 'north') if nz!=z else ('east' if nx>x else 'west')
 blocks[x,y,z]=state('repeating_command_block' if not k else 'chain_command_block',conditional='false',facing=facing)
 entities.append(Compound(id=String('minecraft:command_block'),x=Int(x),y=Int(y),z=Int(z),Command=String(c),auto=Byte(1),TrackOutput=Byte(0),powered=Byte(0),conditionMet=Byte(1),UpdateLastExecution=Byte(1)))
# Adventure-mode dispensers. A vanilla button itself does not report who pressed it.
glass_item='minecraft:glass[minecraft:can_place_on={predicates:[{}]}]'
for x,c in [(2,f'give @p[distance=..5] {item} 3'),(4,f'give @p[distance=..5] {glass_item} 24')]:
 y,z=-55,3
 blocks[x,y,z]=state('command_block',conditional='false',facing='south')
 blocks[x,y,z-1]=state('oak_button',face='wall',facing='north',powered='false')
 entities.append(Compound(id=String('minecraft:command_block'),x=Int(x),y=Int(y),z=Int(z),Command=String(c),auto=Byte(0),TrackOutput=Byte(0),powered=Byte(0),conditionMet=Byte(1),UpdateLastExecution=Byte(1)))
 for_label = 'Коробки' if x==2 else 'Стекло 2 × 3'
 blocks[x,y+1,z]=state('oak_sign',rotation='8',waterlogged='false')
 entities.append(Compound(id=String('minecraft:sign'),x=Int(x),y=Int(y+1),z=Int(z),is_waxed=Byte(1),front_text=Compound(messages=List[String]([json.dumps({'text':line},ensure_ascii=False) for line in ('',for_label,'','')]),color=String('black'),has_glowing_text=Byte(0))))
# Export the same build as a vanilla structure, including the command block NBT.
import gzip
from copy import deepcopy
anchor_y=-64
structure_palette=[]
structure_blocks=[]
by_pos={(int(e['x']),int(e['y']),int(e['z'])):e for e in entities}
for y in range(-64,-48):
 for z in range(16):
  for x in range(16):
   st=blocks.get((x,y,z),state('air'))
   if st not in structure_palette: structure_palette.append(st)
   entry=Compound(pos=List[Int]([x,y-anchor_y,z]),state=Int(structure_palette.index(st)))
   if (x,y,z) in by_pos:
    entry['nbt']=deepcopy(by_pos[x,y,z])
    for key in 'xyz': del entry['nbt'][key]
   structure_blocks.append(entry)
structure=gzip.compress(nbt(dict(DataVersion=Int(V),size=List[Int]([16,16,16]),palette=List[Compound](structure_palette),blocks=List[Compound](structure_blocks),entities=List[Compound]())))
# Loader and sign are in the world only, not in the exported structure.
x,y,z=0,-54,2
blocks[x,y,z]=state('structure_block',mode='load')
entities.append(Compound(id=String('minecraft:structure_block'),x=Int(x),y=Int(y),z=Int(z),name=String('hh:arena'),author=String('HH Throw Test'),mode=String('LOAD'),posX=Int(0),posY=Int(-10),posZ=Int(-2),sizeX=Int(16),sizeY=Int(16),sizeZ=Int(16),rotation=String('NONE'),mirror=String('NONE'),ignoreEntities=Byte(1),showboundingbox=Byte(0),integrity=Float(1)))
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
chunk=nbt(dict(DataVersion=Int(V),xPos=Int(0),zPos=Int(0),yPos=Int(-4),Status=String('minecraft:full'),sections=List[Compound](sections),block_entities=List[Compound](entities),block_ticks=List[Compound]([Compound(i=String('minecraft:repeating_command_block'),x=Int(1),y=Int(-60),z=Int(1),t=Int(1),p=Int(0))]),fluid_ticks=List[Compound](),structures=Compound(starts=Compound(),References=Compound()),LastUpdate=Long(0),InhabitedTime=Long(0),isLightOn=Byte(0)))
compressed=zlib.compress(chunk); record=struct.pack('>IB',len(compressed)+1,2)+compressed
count=(len(record)+4095)//4096
region=bytes([0,0,2,count])+bytes(8188)+record.ljust(count*4096,b'\0')
flat=Compound(type=String('minecraft:flat'),settings=Compound(biome=String('minecraft:plains'),lakes=Byte(0),features=Byte(0),structure_overrides=List[String](),layers=List[Compound]([Compound(block=String('minecraft:'+name),height=Int(height)) for name,height in [('bedrock',1),('dirt',2),('grass_block',1)]])))
level=nbt(dict(Data=Compound(DataVersion=Int(V),version=Int(19133),Version=Compound(Id=Int(V),Name=String('1.21.4'),Series=String('main'),Snapshot=Byte(0)),LevelName=String(world),initialized=Byte(1),allowCommands=Byte(1),GameType=Int(2),Difficulty=Byte(0),SpawnX=Int(7),SpawnY=Int(-55),SpawnZ=Int(2),SpawnAngle=Float(0),GameRules=Compound(spawnRadius=String('0'),commandBlockOutput=String('false'),doMobSpawning=String('false')),WorldGenSettings=Compound(seed=Long(5),generate_features=Byte(0),bonus_chest=Byte(0),dimensions=Compound({'minecraft:overworld':Compound(type=String('minecraft:overworld'),generator=flat),'minecraft:the_nether':Compound(type=String('minecraft:the_nether'),generator=Compound(type=String('minecraft:noise'),settings=String('minecraft:nether'),biome_source=Compound(type=String('minecraft:multi_noise'),preset=String('minecraft:nether')))),'minecraft:the_end':Compound(type=String('minecraft:the_end'),generator=Compound(type=String('minecraft:noise'),settings=String('minecraft:end'),biome_source=Compound(type=String('minecraft:the_end'))))})),DataPacks=Compound(Enabled=List[String](['vanilla']),Disabled=List[String]()))))
import gzip
pack=io.BytesIO()
box={"textures":{"body":"minecraft:block/oak_planks","rim":"minecraft:block/dark_oak_planks","particle":"minecraft:block/oak_planks"},"elements":[]}
def cuboid(lo,hi,tex,cull=False):
 faces={side:{"texture":"#"+tex,**({"cullface":side} if cull else {})} for side in ('north','south','east','west','up','down')}
 return {"from":lo,"to":hi,"faces":faces}
box['elements'].append(cuboid([0,0,0],[16,16,16],'body',True))
for lo,hi in [([-.03,1,-.03],[16.03,3,16.03]),([-.03,13,-.03],[16.03,15,16.03]),([2,15.99,0],[4,16.08,16]),([12,15.99,0],[14,16.08,16])]: box['elements'].append(cuboid(lo,hi,'rim'))
box['display']={
 'gui':{'rotation':[30,225,0],'scale':[.65,.65,.65]},
 'firstperson_righthand':{'rotation':[0,45,0],'translation':[0,2,0],'scale':[.42,.42,.42]},
 'firstperson_lefthand':{'rotation':[0,225,0],'translation':[0,2,0],'scale':[.42,.42,.42]},
 'thirdperson_righthand':{'rotation':[75,45,0],'translation':[0,2.5,0],'scale':[.38,.38,.38]},
 'thirdperson_lefthand':{'rotation':[75,45,0],'translation':[0,2.5,0],'scale':[.38,.38,.38]},
 'ground':{'translation':[0,2,0],'scale':[.3,.3,.3]}, 'fixed':{'scale':[.5,.5,.5]}}
with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED) as z:
 for name,data in {
  'pack.mcmeta':{'pack':{'pack_format':46,'description':'HH Throw Test - 3D wooden crate'}},
  'assets/hh/models/block/box.json':box,
  'assets/hh/items/box.json':{'model':{'type':'minecraft:model','model':'hh:block/box'}},
  'assets/minecraft/blockstates/crimson_hyphae.json':{'variants':{f'axis={axis}':{'model':'hh:block/box'} for axis in 'xyz'}},
 }.items(): z.writestr(name,json.dumps(data))
out=Path(__file__).with_name('HH-Throw-Test.zip')
out.with_name('HH-Box-Resource-Pack.zip').write_bytes(pack.getvalue())
out.with_name('arena.nbt').write_bytes(structure)
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
 z.writestr(world+'/level.dat',gzip.compress(level)); z.writestr(world+'/region/r.0.0.mca',region); z.writestr(world+'/resources.zip',pack.getvalue()); z.writestr(world+'/generated/hh/structures/arena.nbt',structure)
assert len(entities)==len(cmd)+5 and len(region)==(2+count)*4096
print(f'{out}: {len(cmd)} chain commands and 2 dispensers')
