import io, json, math, struct, zlib, zipfile
from pathlib import Path
from nbtlib import Byte, Compound, File, Float, Int, List, Long, LongArray, String

V=4189
world='HH Throw Test'
item='''minecraft:carrot_on_a_stick[minecraft:custom_data={hh_throw:1b},minecraft:unbreakable={},minecraft:item_model="hh:box",minecraft:item_name='{"text":"Коробка"}']'''
held='minecraft:carrot_on_a_stick[minecraft:custom_data~{hh_throw:1b}]'
crate_held='minecraft:carrot_on_a_stick[minecraft:custom_data~{hh_crate:1b}]'
item=item.replace('hh_throw:1b','hh_throw:1b,hh_crate:1b')
def puzzle_item(kind,n=1):
 names={'key':['Жёлтый ключ','Красный ключ','Ключ автомобиля'], 'lock':['Жёлтый замок','Красный замок','Серебристый замок'], 'car_lock':['Замок багажника'],'wrench_lock':['Замок под гаечный ключ'], 'pick':['Отмычка'], 'magnet':['Магнит'], 'wrench':['Гаечный ключ']}
 model={'key':['key_yellow','key_red','key_car'], 'lock':['lock_yellow','lock_red','lock_workshop'], 'car_lock':['car_lock'],'wrench_lock':['wrench_lock'], 'pick':['pick'], 'magnet':['magnet'], 'wrench':['wrench']}[kind][n-1]
 name=names[kind][n-1]
 flags=f'hh_{kind}:{n}b'+(',hh_keep:1b' if kind!='magnet' else '')+(',hh_throw:1b' if kind in ('key','pick','wrench') else '')
 return f"""minecraft:carrot_on_a_stick[minecraft:custom_data={{{flags}}},minecraft:unbreakable={{}},minecraft:item_model="hh:{model}",minecraft:item_name='{{"text":"{name}"}}']"""
def puzzle_held(kind,n=1): return f'minecraft:carrot_on_a_stick[minecraft:custom_data~{{hh_{kind}:{n}b}}]'
def carrier(name,axis): return f'{{Name:"minecraft:stripped_{name}_hyphae",Properties:{{axis:"{axis}"}}}}'
key_models={1:carrier('warped','x'),2:carrier('crimson','x'),3:carrier('crimson','z')}
lock_models={1:carrier('warped','y'),2:carrier('crimson','y'),3:carrier('warped','z'),4:'{Name:"minecraft:stripped_mangrove_wood",Properties:{axis:"z"}}',5:'{Name:"minecraft:stripped_cherry_wood",Properties:{axis:"x"}}'}
loose={1:('key',1),2:('key',2),3:('key',3),4:('pick',1),5:('wrench',1)}
key_models.update({4:'{Name:"minecraft:stripped_mangrove_wood",Properties:{axis:"x"}}',5:'{Name:"minecraft:stripped_mangrove_wood",Properties:{axis:"y"}}'})
not_loose=''.join(f',tag=!hh_key{n}' for n in loose)
p='@e[type=minecraft:block_display,tag=hh_fly,tag=!hh_wait'
i='@e[type=minecraft:interaction,tag=hh_pick'
cmd=[]
def add(*lines): cmd.extend(lines)
init=[f'scoreboard objectives add hh_{key} {criterion}' for key,criterion in [('use','minecraft.used:minecraft.carrot_on_a_stick'),('charge','dummy'),('gap','dummy'),('tmp','dummy'),('speed','dummy'),('steps','dummy'),('rest','dummy'),('spin','dummy'),('x','dummy'),('y','dummy'),('z','dummy'),('vx','dummy'),('vy','dummy'),('vz','dummy'),('old','dummy'),('slot','dummy'),('active_slot','dummy'),('reel','dummy')]]+['scoreboard objectives add hh_lock dummy','scoreboard players set #neg hh_tmp -1','scoreboard players set #half hh_tmp 2','scoreboard players set #three hh_tmp 3','scoreboard players set #four hh_tmp 4']
add(*(f'execute unless data storage hh:setup ready run {c}' for c in init),'execute unless data storage hh:setup ready run data merge storage hh:setup {ready:1b}',
 'execute unless entity @e[type=minecraft:marker,tag=hh_anchor,distance=..0.1] run forceload add ~-1 ~-1 ~14 ~14',
 'execute unless entity @e[type=minecraft:marker,tag=hh_anchor,distance=..0.1] run summon minecraft:marker ~ ~ ~ {Tags:["hh_anchor"]}',
 f'execute as {i},tag=hh_restore] at @s positioned ~ ~0.08 ~ unless block ~ ~ ~ minecraft:crimson_hyphae run clone ~ ~128 ~ ~ ~128 ~ ~ ~ ~ replace move',
 f'execute as {i}] at @s unless block ~ ~0.08 ~ minecraft:crimson_hyphae run kill @s',
 f'execute as {i},nbt={{interaction:{{}}}}] on target if items entity @s weapon.mainhand {held} run scoreboard players set @s hh_use 1',
 f'execute as {i},nbt={{interaction:{{}}}}] at @s store success score @s hh_tmp run execute on target unless score @s hh_lock matches 1.. unless items entity @s weapon.mainhand * run item replace entity @s weapon.mainhand with {item}',
 f'execute as {i},scores={{hh_tmp=1}}] on target run scoreboard players set @s hh_lock 6',
 f'execute as {i},scores={{hh_tmp=1}},tag=hh_restore] at @s positioned ~ ~0.08 ~ run clone ~ ~128 ~ ~ ~128 ~ ~ ~ ~ replace move',
 f'execute as {i},scores={{hh_tmp=1}},tag=!hh_restore] at @s run setblock ~ ~0.08 ~ minecraft:air',f'kill {i},scores={{hh_tmp=1}}]',f'execute as {i},nbt={{interaction:{{}}}}] run data remove entity @s interaction',
 )
# Settled keys have their own small hitbox, independent of the crate block.
for n in loose:
 pick=f'@e[type=minecraft:interaction,tag=hh_key_pick{n}'
 add(f'execute as {pick},nbt={{interaction:{{}}}}] on target if items entity @s weapon.mainhand {held} run scoreboard players set @s hh_use 1',
     f'execute as {pick},nbt={{interaction:{{}}}}] on target if items entity @s weapon.mainhand {puzzle_held("magnet")} run scoreboard players set @s hh_use 1',
     f'scoreboard players set {pick}] hh_tmp 0',
     f'execute as {pick},nbt={{interaction:{{}}}}] store success score @s hh_tmp run execute on target unless score @s hh_lock matches 1.. unless items entity @s weapon.mainhand * run item replace entity @s weapon.mainhand with {puzzle_item(*loose[n])}',
     f'execute as {pick},scores={{hh_tmp=1}}] on target run scoreboard players set @s hh_lock 6',
     f'execute as {pick},scores={{hh_tmp=1}}] at @s positioned ~ ~0.16 ~ run kill @e[type=minecraft:block_display,tag=hh_key{n},tag=hh_key_rest,distance=..0.05,limit=1]',
     f'kill {pick},scores={{hh_tmp=1}}]',
     f'execute as {pick},nbt={{interaction:{{}}}}] run data remove entity @s interaction')

# A lock attaches only to an iron door in the right-click ray. Different pairs
# use different tags; slot 3 is the fixed workshop lock and accepts only the pick.
for n in lock_models:
 lock=f'@e[type=minecraft:interaction,tag=hh_door{n}'
 tool=puzzle_held('wrench') if n==5 else puzzle_held('pick') if n==3 else puzzle_held('key',3 if n==4 else n)
 attach=puzzle_held('wrench_lock') if n==5 else puzzle_held('car_lock') if n==4 else puzzle_held('lock',n)
 add(f'execute as {lock},nbt={{interaction:{{}}}}] on target if items entity @s weapon.mainhand {tool} run scoreboard players set @s hh_use 0',
     f'scoreboard players set {lock}] hh_tmp 0',
     f'execute as {lock},nbt={{interaction:{{}}}}] store success score @s hh_tmp run execute on target if items entity @s weapon.mainhand {tool} run scoreboard players set @s hh_use 0',
     f'execute as {lock},nbt={{interaction:{{}}}}] run data remove entity @s interaction',
     f'execute as {lock},scores={{hh_tmp=1}}] at @s if block ~ ~ ~ minecraft:iron_door[half=lower] run summon minecraft:block_display ~ ~0.75 ~ {{Tags:["hh_fly","hh_vanish","hh_drop_lock{n}"],Rotation:[0f,90f]}}',
     f'execute as {lock},scores={{hh_tmp=1}}] at @s run playsound minecraft:block.iron_door.open block @a[distance=..18] ~ ~ ~ 0.8 1.2')
 for facing in ('north','south','east','west'):
  for hinge in ('left','right'):
   original=f'minecraft:iron_door[half=lower,facing={facing},hinge={hinge}]'
   pre=f'execute as {lock},scores={{hh_tmp=1}}] at @s if block ~ ~ ~ {original} run '
   for y,half in [('~1','upper'),('~','lower')]:
    add(pre+f'setblock ~ {y} ~ minecraft:iron_door[half={half},facing={facing},hinge={hinge},open=true,powered=true]')
 if n==2:
  add(f'execute as {lock},scores={{hh_tmp=1}}] positioned -399.5 4.12 107.5 if entity @s[distance=..0.2] run data merge storage hh:act1 {{basement_open:1b}}')
 add(f'execute as {lock},scores={{hh_tmp=1}}] at @s run kill @e[type=minecraft:block_display,tag=hh_latch{n},distance=..2]',
     f'kill {lock},scores={{hh_tmp=1}}]',
     f'execute as {lock}] at @s unless block ~ ~ ~ minecraft:iron_door[half=lower] run kill @e[type=minecraft:block_display,tag=hh_latch{n},distance=..2]',
     f'execute as {lock}] at @s unless block ~ ~ ~ minecraft:iron_door[half=lower] run kill @s')
 add('tag @a remove hh_ray_stop',f'execute as @a[scores={{hh_use=1..}}] if items entity @s weapon.mainhand {attach} run scoreboard players set @s hh_tmp 0')
 candidate=f'@a[tag=!hh_ray_stop,scores={{hh_use=1..}}]'
 for step in range(1,17):
  ray=f'execute as {candidate} at @s if items entity @s weapon.mainhand {attach} anchored eyes positioned ^ ^ ^{step/4:.2f}'
  for half,off in [('lower',''),('upper',' positioned ~ ~-1 ~')]:
   add(f'{ray} if block ~ ~ ~ minecraft:iron_door[half={half},open=false]{off} align xyz positioned ~0.5 ~0.12 ~0.5 unless entity @e[type=minecraft:interaction,tag=hh_door,distance=..0.1] unless entity {lock}] store success score @s hh_tmp run summon minecraft:interaction ~ ~ ~ {{Tags:["hh_door","hh_door{n}","hh_new_latch"],width:1.18f,height:1.76f,response:1b}}')
  add(f'{ray} unless block ~ ~ ~ minecraft:air run tag @s add hh_ray_stop')
 add(f'execute as @a[scores={{hh_use=1..,hh_tmp=1}}] if items entity @s weapon.mainhand {attach} run item replace entity @s weapon.mainhand with minecraft:air')
 # A closed door is a thin slab; match its facing and use both sides of that slab.
 for direction,axis,side,yaw in [('north','z',1,0),('south','z',-1,180),('east','x',-1,90),('west','x',1,-90)]:
  for bias in (0.23,0.56):
   d=side*bias; x=d if axis=='x' else 0; z=d if axis=='z' else 0
   add(f'execute as {lock},tag=hh_new_latch] at @s if block ~ ~ ~ minecraft:iron_door[half=lower,facing={direction}] run summon minecraft:block_display ~{x:.2f} ~0.75 ~{z:.2f} {{Tags:["hh_latch{n}"],Rotation:[{yaw}f,0f],block_state:{lock_models[n]},transformation:{{translation:[-0.28f,-0.28f,-0.28f],scale:[0.56f,0.56f,0.56f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}}}')
 add(f'tag {lock},tag=hh_new_latch] remove hh_new_latch')
# Mount the movable car lock by clicking the copper block beside the original trunk.
# A backup preserves the exact chest and all items placed in it by the map maker.
mount=puzzle_held('car_lock')
trunk='@e[type=minecraft:interaction,tag=hh_trunk'
add(f'scoreboard players set {trunk}] hh_tmp 0',
    f'execute as {trunk},nbt={{interaction:{{}}}}] store success score @s hh_tmp run execute on target if items entity @s weapon.mainhand {puzzle_held("key",3)} run scoreboard players set @s hh_use 0',
    f'execute as {trunk},nbt={{interaction:{{}}}}] run data remove entity @s interaction',
    f'execute as {trunk},scores={{hh_tmp=1}}] if block -430 132 86 minecraft:chest run clone -430 132 86 -430 132 86 -430 4 86 replace move',
    f'execute as {trunk},scores={{hh_tmp=1}}] at @s run playsound minecraft:block.iron_door.open block @a[distance=..16] ~ ~ ~ 1 1',
    f'execute as {trunk},scores={{hh_tmp=1}}] at @s run kill @e[type=minecraft:block_display,tag=hh_car_latch,distance=..1.2]',
    f'kill {trunk},scores={{hh_tmp=1}}]',
    'tag @a remove hh_ray_stop','tag @a remove hh_car_install')
for step in range(1,17):
 ray=f'execute as @a[tag=!hh_ray_stop,scores={{hh_use=1..}}] at @s if items entity @s weapon.mainhand {mount} anchored eyes positioned ^ ^ ^{step/4:.2f}'
 add(f'{ray} align xyz positioned ~0.5 ~0.5 ~0.5 if entity @e[type=minecraft:marker,tag=hh_trunk_mount,distance=..0.1] run tag @s add hh_car_install',
     f'{ray} unless block ~ ~ ~ minecraft:air run tag @s add hh_ray_stop')
presser='@a[tag=hh_car_install]'
add(f'scoreboard players set {presser} hh_tmp 0',
    'execute positioned -430 4 86 as @p[tag=hh_car_install] if block -430 4 86 minecraft:chest if block -430 132 86 minecraft:air store success score @s hh_tmp run clone -430 4 86 -430 4 86 -430 132 86 replace move')
installed='@a[tag=hh_car_install,scores={hh_tmp=1}]'
add(f'execute if entity {installed} run setblock -430 4 86 minecraft:red_concrete',
    f'execute if entity {installed} run summon minecraft:interaction -430.05 4.08 86.5 {{Tags:["hh_trunk"],width:0.75f,height:0.92f,response:1b}}',
    f'execute if entity {installed} run summon minecraft:block_display -430.06 4.52 86.5 {{Tags:["hh_car_latch"],Rotation:[90f,0f],block_state:{{Name:"minecraft:stripped_mangrove_wood",Properties:{{axis:"z"}}}},transformation:{{translation:[-0.3f,-0.3f,-0.3f],scale:[0.6f,0.6f,0.6f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}}}',
    f'item replace entity {installed} weapon.mainhand with minecraft:air',
    'tag @a remove hh_car_install','tag @a remove hh_ray_stop')
# Magnet ray stops at the first non-air cell; only a frozen key in the ray is eligible.
add('tag @a remove hh_ray_stop','tag @a remove hh_mag_user','tag @a remove hh_pick_user')
mag=puzzle_held('magnet')
add(f'execute as @a[scores={{hh_use=1..}}] if items entity @s weapon.mainhand {mag} run tag @s add hh_mag_user',
    'scoreboard players set @a[tag=hh_mag_user] hh_tmp 0')
for step in range(1,41):
 ray=f'execute as @a[tag=hh_mag_user,tag=!hh_ray_stop] at @s anchored eyes positioned ^ ^ ^{step*0.4:.2f}'
 add(f'{ray} unless block ~ ~ ~ minecraft:air run tag @s add hh_ray_stop',
     f'{ray} store success score @s hh_tmp run tag @e[type=minecraft:block_display,tag=hh_key_rest,tag=!hh_key5,tag=!hh_magnet_target,distance=..0.42,sort=nearest,limit=1] add hh_magnet_target',
     f'{ray} if score @s hh_tmp matches 1 if entity @e[type=minecraft:block_display,tag=hh_key4,tag=hh_magnet_target,distance=..0.42] run tag @s add hh_pick_user',
     'tag @a[tag=hh_mag_user,scores={hh_tmp=1}] add hh_ray_stop')
# A successful magnetic grab of the lockpick goes to an empty hotbar slot,
# while keeping the magnet in hand. No free slot means no removal from the map.
magpick='@e[type=minecraft:block_display,tag=hh_key4,tag=hh_key_rest,tag=hh_magnet_target'
for slot in range(4):
 add(f'scoreboard players set {magpick}] hh_tmp 0',
     f'execute as {magpick}] at @s store success score @s hh_tmp run execute as @p[tag=hh_pick_user] unless items entity @s hotbar.{slot} * run item replace entity @s hotbar.{slot} with {puzzle_item("pick")}',
     f'execute as {magpick},scores={{hh_tmp=1}}] at @s positioned ~ ~-0.16 ~ run kill @e[type=minecraft:interaction,tag=hh_key_pick4,distance=..0.05,limit=1]',
     f'kill {magpick},scores={{hh_tmp=1}}]')
add(f'tag {magpick}] remove hh_magnet_target')
add('tag @a remove hh_ray_stop')
add(f'execute as @a store result score @s hh_slot run data get entity @s SelectedItemSlot',
    'execute as @a[scores={hh_charge=1..}] unless score @s hh_slot = @s hh_active_slot run scoreboard players set @s hh_use 0',
    'execute as @a[scores={hh_charge=1..}] unless score @s hh_slot = @s hh_active_slot run title @s actionbar {"text":""}',
    'execute as @a[scores={hh_charge=1..}] unless score @s hh_slot = @s hh_active_slot run scoreboard players set @s hh_charge 0',
    'execute as @a[scores={hh_use=1..}] unless score @s hh_charge matches 1.. run scoreboard players operation @s hh_active_slot = @s hh_slot',
 f'execute as @a[scores={{hh_charge=1..}}] unless items entity @s weapon.mainhand {held} run title @s actionbar {{"text":""}}',
 f'execute as @a[scores={{hh_charge=1..}}] unless items entity @s weapon.mainhand {held} run scoreboard players set @s hh_charge 0',
 'scoreboard players set @a[scores={hh_lock=1..,hh_use=1..}] hh_use 0',
 'scoreboard players remove @a[scores={hh_lock=1..}] hh_lock 1',
 'scoreboard players add @a[scores={hh_charge=1..}] hh_gap 1',
 f'execute as @a[scores={{hh_use=1..}}] if items entity @s weapon.mainhand {held} run scoreboard players set @s hh_gap 0',
 f'execute as @a[scores={{hh_use=1..}}] if items entity @s weapon.mainhand {held} unless score @s hh_charge matches 1.. run scoreboard players set @s hh_charge 1',
 'scoreboard players add @a[scores={hh_charge=1..26,hh_gap=0..3}] hh_charge 1')
tiers=[(n,f'{3*n-2}..{3*n}') for n in range(1,10)]
for n,rng in tiers:
 add(f'title @a[scores={{hh_charge={rng},hh_gap=0..4}}] actionbar '+json.dumps(dict(text=f'{n}/9  '+('■'*n)+('□'*(9-n)),color='yellow' if n<4 else 'gold' if n<8 else 'green'),ensure_ascii=False))
pick_nbt='{Tags:["hh_pick"],width:1.12f,height:1.12f,response:1b}'
# A recent click plus a steep downward aim buffers placement until the jump clears the block.
add('tag @a[scores={hh_charge=2,hh_gap=0},x_rotation=82..90] add hh_aimed_down',
    'tag @a[tag=hh_aimed_down,x_rotation=-90..81] remove hh_aimed_down',
    'tag @a[tag=hh_aimed_down,scores={hh_charge=0}] remove hh_aimed_down')
quick='@a[tag=hh_aimed_down,scores={hh_charge=1..,hh_gap=0..5},x_rotation=82..90]'
add(f'scoreboard players set {quick} hh_tmp 0',
 f'execute as {quick} at @s if items entity @s weapon.mainhand {crate_held} positioned ~ ~-1 ~ if block ~ ~ ~ minecraft:air unless block ~ ~-1 ~ minecraft:air store success score @s hh_tmp run setblock ~ ~ ~ minecraft:crimson_hyphae',
 f'execute as {quick} if score @s hh_tmp matches 1 at @s positioned ~ ~-1 ~ align xyz run summon minecraft:interaction ~0.5 ~-0.06 ~0.5 {pick_nbt}',
 f'execute as {quick} if score @s hh_tmp matches 1 run tag @s add hh_placed',
 'scoreboard players set @a[tag=hh_placed] hh_gap 5',
 'tag @e[type=minecraft:block_display] add hh_seen')
for n,rng in tiers:
 for k,kind_held in [(0,crate_held)]+[(k,puzzle_held(*kind)) for k,kind in loose.items()]:
  add(f'execute as @a[tag=!hh_placed,scores={{hh_charge={rng},hh_gap=5..}}] at @s if items entity @s weapon.mainhand {kind_held} anchored eyes positioned ^ ^ ^ anchored feet summon minecraft:block_display run tp @s ~ ~ ~ ~ ~',
      f'scoreboard players set @e[type=minecraft:block_display,tag=!hh_seen] hh_speed {[2,3,4,5,7,9,11,13,15][n-1]}')
  if k: add(f'tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_key{k}')
  add('tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_fly','tag @e[type=minecraft:block_display,tag=!hh_seen] add hh_seen')
add('tag @e[type=minecraft:block_display,tag=hh_seen] remove hh_seen',
 f'execute as {p},tag=!hh_model] run data merge entity @s {{block_state:{{Name:"minecraft:crimson_hyphae"}},transformation:{{translation:[-0.25f,-0.25f,-0.25f],left_rotation:[0f,0f,0f,1f],scale:[0.5f,0.5f,0.5f],right_rotation:[0f,0f,0f,1f]}},teleport_duration:1}}',
 f'execute as {p},tag=!hh_model,scores={{hh_speed=2..4}},x_rotation=-4..4] at @s run tp @s ~ ~ ~ ~ -6',
 *(f'execute as {p},tag=!hh_model,tag=hh_key{n}] run data merge entity @s {{block_state:{key_models[n]}}}' for n in loose),
 *(f'execute as {p},tag=!hh_model,tag=hh_drop_lock{n}] run data merge entity @s {{block_state:{lock_models[n]}}}' for n in lock_models),
 f'scoreboard players set {p},tag=!hh_model,tag=hh_vanish] hh_speed 2',
 f'tag {p},tag=!hh_model] add hh_model',
 'item replace entity @a[scores={hh_charge=1..,hh_gap=5..}] weapon.mainhand with minecraft:air',
 'title @a[scores={hh_charge=1..,hh_gap=5..}] actionbar {"text":""}',
 'scoreboard players set @a[scores={hh_charge=1..,hh_gap=5..}] hh_charge 0','scoreboard players set @a[scores={hh_use=1..}] hh_use 0',
 'scoreboard players set @a[tag=hh_placed] hh_lock 6',
 'tag @a[tag=hh_placed] remove hh_placed',
 'tag @a[tag=hh_aimed_down,scores={hh_charge=0}] remove hh_aimed_down')
# Fixed-point velocity, in thousandths of a block per quarter tick.
# Probe the player's original direction once; display rotation is no longer a physics input.
new=p+',tag=!hh_velocity'
add(f'scoreboard players add {p},tag=hh_vanish] hh_lock 1',f'kill {p},tag=hh_vanish,scores={{hh_lock=100..}}]')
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
    f'execute as {p},scores={{hh_reel=1..}}] at @s if entity @a[distance=..1.2] run scoreboard players set @s hh_reel 0',
    f'execute as {p},scores={{hh_vy=-400..}}] unless score @s hh_reel matches 1.. run scoreboard players remove @s hh_vy 25',
    f'scoreboard players remove {p},scores={{hh_reel=1..}}] hh_reel 1')
# Recover if another simultaneous landing placed a block around this display.
add(f'tag {p}] remove hh_rescued')
for dx,dy,dz in [(0,1,0),(1,0,0),(-1,0,0),(0,0,1),(0,0,-1),(0,-1,0)]:
 x,y,z=(f'~{n}' if n else '~' for n in (dx,dy,dz))
 pre=f'execute as {p}] at @s unless block ~ ~ ~ minecraft:air if block {x} {y} {z} minecraft:air run '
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
  add(f'execute as {p}] at @s unless block ~ ~ ~ minecraft:air run tag @s add hh_blocked')
  if axis=='y':
   add(f'execute as {p},scores={{hh_vy=..-1}}] at @s unless block ~ ~-0.23 ~ minecraft:air run tag @s add hh_blocked',
       f'tag {p},tag=hh_blocked,scores={{hh_vy=..-1}}] add hh_ground')
  blocked=p+',tag=hh_blocked'
  add(f'tag {blocked}] add hh_contact')
  for k,bands in enumerate((('-329..-120','120..329'),('-549..-330','330..549'),('..-550','550..')),1):
   for band in bands: add(f'execute as {blocked},scores={{{vel}={band}}}] at @s if block ~ ~ ~ minecraft:crimson_hyphae align xyz positioned ~0.5 ~-0.06 ~0.5 run tag {i},tag=!hh_restore,distance=..0.04] add hh_k{k}')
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
add(f'scoreboard players set {p},tag=hh_contact,scores={{hh_reel=1..}}] hh_reel 0')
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
# Park the display at the landing cell until that exact cell is free and supported.
# Excluding parked displays from physics prevents jitter and overwrite of map blocks.
for n in loose:
 landed=settle+f',tag=hh_key{n}]'
 add(f'execute as {landed} at @s run tp @s ~ ~ ~ ~ 0',
     f'execute as {landed} run data merge entity @s {{interpolation_duration:1,start_interpolation:0,transformation:{{translation:[-0.25f,-0.43f,-0.25f],scale:[0.5f,0.5f,0.5f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}}}',
     f'execute as {landed} at @s run summon minecraft:interaction ~ ~-0.16 ~ {{Tags:["hh_key_pick{n}"],width:0.65f,height:0.42f,response:1b}}',
     f'tag {landed} add hh_key_rest',f'tag {landed} remove hh_fly')
add(f'kill {settle},tag=hh_vanish]',f'tag {settle}{not_loose},tag=!hh_vanish] add hh_wait')
# A nearby moving crate transfers a small impulse to a key on the ground.
for n in loose:
 frozen=f'@e[type=minecraft:block_display,tag=hh_key{n},tag=hh_key_rest'
 for vel in ('hh_vx','hh_vz'):
  for band in ('..-105','105..'):
   add(f'execute as {p}{not_loose},tag=!hh_vanish,scores={{{vel}={band}}}] at @s run tag {frozen},distance=..0.62] add hh_nudge')
 add(f'tag {frozen},tag=hh_magnet_target] add hh_nudge')
 moved=f'{frozen},tag=hh_nudge]'
 add(f'execute as {moved} at @s positioned ~ ~-0.16 ~ run kill @e[type=minecraft:interaction,tag=hh_key_pick{n},distance=..0.05,limit=1]',
     f'execute as {frozen},tag=hh_nudge,tag=!hh_magnet_target] at @s facing entity @e[type=minecraft:block_display,tag=hh_fly{not_loose},tag=!hh_vanish,sort=nearest,limit=1] feet rotated ~180 -12 run tp @s ~ ~ ~ ~ ~',
     f'execute as {frozen},tag=hh_magnet_target] at @s facing entity @p[tag=hh_mag_user] eyes run tp @s ~ ~ ~ ~ ~',
     f'scoreboard players set {moved} hh_speed 2',
     f'scoreboard players set {frozen},tag=hh_magnet_target] hh_speed 8',
     f'scoreboard players set {frozen},tag=hh_magnet_target] hh_reel 12',
     *(f'tag {moved} remove {tag}' for tag in ('hh_velocity','hh_model')),
     f'tag {moved} add hh_fly',f'tag {moved} remove hh_key_rest',f'tag @e[type=minecraft:block_display,tag=hh_key{n},tag=hh_nudge] remove hh_nudge',
     f'tag @e[type=minecraft:block_display,tag=hh_key{n},tag=hh_magnet_target] remove hh_magnet_target')
waiting='@e[type=minecraft:block_display,tag=hh_fly,tag=hh_wait]'
add(f'scoreboard players set {waiting} hh_tmp 0',
    f'execute as {waiting} at @s if block ~ ~ ~ minecraft:air unless block ~ ~-1 ~ minecraft:air store success score @s hh_tmp run setblock ~ ~ ~ minecraft:crimson_hyphae',
    f'execute as {waiting} if score @s hh_tmp matches 1 at @s align xyz run summon minecraft:interaction ~0.5 ~-0.06 ~0.5 {pick_nbt}',
    f'execute as {waiting} if score @s hh_tmp matches 1 run kill @s')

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
path=[(x,y,z) for k,y in enumerate(range(-64,-56)) for x,z in (route if k%2==0 else reversed(route))]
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
chunk=nbt(dict(DataVersion=Int(V),xPos=Int(0),zPos=Int(0),yPos=Int(-4),Status=String('minecraft:full'),sections=List[Compound](sections),block_entities=List[Compound](entities),block_ticks=List[Compound]([Compound(i=String('minecraft:repeating_command_block'),x=Int(1),y=Int(-64),z=Int(1),t=Int(1),p=Int(0))]),fluid_ticks=List[Compound](),structures=Compound(starts=Compound(),References=Compound()),LastUpdate=Long(0),InhabitedTime=Long(0),isLightOn=Byte(0)))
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
def puzzle_model(parts):
 return {'textures':{'gold':'hh:block/brass','dark':'hh:block/brass_dark','particle':'hh:block/brass'},
         'elements':[cuboid(lo,hi,t) for lo,hi,t in parts],'display':box['display']}
key=puzzle_model([([1,7,4],[6,9,5.5],'gold'),([1,7,10.5],[6,9,12],'gold'),([1,7,5.5],[2.5,9,10.5],'gold'),([4.5,7,5.5],[6,9,10.5],'gold'),([6,7,7],[15,9,9],'gold'),([11,7,9],[12.5,9,11],'dark'),([13.5,7,9],[15,9,12],'gold')])
lock=puzzle_model([([3,2,5],[13,10,11],'gold'),([5,10,6],[7,14,10],'dark'),([9,10,6],[11,14,10],'dark'),([6,13,6],[10,15,10],'dark'),([7.25,4.5,4.95],[8.75,7.5,5.05],'dark'),([7.25,4.5,10.95],[8.75,7.5,11.05],'dark')])
def recolor(model,main,detail):
 return {**model,'textures':{'gold':'hh:block/'+main,'dark':'hh:block/'+detail,'particle':'hh:block/'+main}}
red_key=recolor(key,'red_metal','red_dark')
red_lock=recolor(lock,'red_metal','red_dark')
car_key=recolor(puzzle_model([([1,6.5,4],[7,9.5,12],'dark'),([2,9.4,5],[6,9.7,11],'gold'),([7,7,7],[15,9,9],'gold'),([11,7,9],[13,9,10.5],'gold'),([14,7,9],[15,9,11],'gold')]),'red_metal','steel_dark')
pick=recolor(puzzle_model([([1,6.5,6],[6,9.5,10],'dark'),([5,7.4,7.25],[13.5,8.6,8.75],'gold'),([12.5,7.4,6],[14.8,8.6,8.75],'gold'),([14,7.4,5.1],[15.6,8.6,6.4],'gold')]),'steel','steel_dark')
magnet=recolor(puzzle_model([([2,6,4],[5.5,10,13],'gold'),([10.5,6,4],[14,10,13],'gold'),([4,6,10],[12,10,14],'gold'),([2,6,2],[5.5,10,5],'dark'),([10.5,6,2],[14,10,5],'dark')]),'red_metal','steel')
wrench=recolor(puzzle_model([([2,6.5,6],[12,9.5,10],'gold'),([11,6.5,4],[14,9.5,7],'gold'),([11,6.5,9],[14,9.5,12],'gold'),([13,6.5,4],[16,9.5,6.5],'dark'),([13,6.5,9.5],[16,9.5,12],'dark')]),'steel','steel_dark')
models={'box':box,'key_yellow':key,'lock_yellow':lock,'key_red':red_key,'lock_red':red_lock,'lock_workshop':recolor(lock,'steel','steel_dark'),'car_lock':recolor(lock,'red_metal','steel_dark'),'wrench_lock':recolor(lock,'steel_dark','brass'),'key_car':car_key,'pick':pick,'magnet':magnet,'wrench':wrench}
def metal_png(color):
 def section(kind,data): return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data))
 rows=[]
 for y in range(16):
  row=bytearray([0])
  for x in range(16):
   v=((x*13+y*7+x*y)%17)-8 + (10 if x==1 or y==1 else 0)
   row.extend((max(0, min(255,c+v)) for c in color))
  rows.append(row)
 return bytes.fromhex('89504e470d0a1a0a')+section(b'IHDR',struct.pack('>IIBBBBB',16,16,8,2,0,0,0))+section(b'IDAT',zlib.compress(b''.join(rows)))+section(b'IEND',b'')
with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED) as z:
 for name,data in {
  'pack.mcmeta':{'pack':{'pack_format':46,'description':'HH - 3D crates, brass keys and padlocks'}},
  **{f'assets/hh/models/block/{k}.json':v for k,v in models.items()},
  **{f'assets/hh/items/{k}.json':{'model':{'type':'minecraft:model','model':f'hh:block/{k}'}} for k in models},
  'assets/minecraft/blockstates/crimson_hyphae.json':{'variants':{f'axis={axis}':{'model':'hh:block/box'} for axis in 'xyz'}},
  'assets/minecraft/blockstates/stripped_warped_hyphae.json':{'variants':{'axis=x':{'model':'hh:block/key_yellow'},'axis=y':{'model':'hh:block/lock_yellow'},'axis=z':{'model':'hh:block/lock_workshop'}}},
  'assets/minecraft/blockstates/stripped_mangrove_wood.json':{'variants':{'axis=x':{'model':'hh:block/pick'},'axis=y':{'model':'hh:block/wrench'},'axis=z':{'model':'hh:block/car_lock'}}},
  'assets/minecraft/blockstates/stripped_cherry_wood.json':{'variants':{'axis=x':{'model':'hh:block/wrench_lock'},'axis=y':{'model':'minecraft:block/stripped_cherry_wood'},'axis=z':{'model':'minecraft:block/stripped_cherry_wood','x':90}}},
  'assets/minecraft/blockstates/stripped_crimson_hyphae.json':{'variants':{'axis=x':{'model':'hh:block/key_red'},'axis=y':{'model':'hh:block/lock_red'},'axis=z':{'model':'hh:block/key_car'}}},
 }.items(): z.writestr(name,json.dumps(data))
 for name,color in {'brass':(228,177,73),'brass_dark':(119,78,32),'red_metal':(186,45,44),'red_dark':(98,23,22),'steel':(173,187,195),'steel_dark':(45,51,59)}.items():
  z.writestr(f'assets/hh/textures/block/{name}.png',metal_png(color))
out=Path(__file__).with_name('HH-Throw-Test.zip')
out.with_name('HH-Box-Resource-Pack.zip').write_bytes(pack.getvalue())
out.with_name('arena.nbt').write_bytes(structure)
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
 z.writestr(world+'/level.dat',gzip.compress(level)); z.writestr(world+'/region/r.0.0.mca',region); z.writestr(world+'/resources.zip',pack.getvalue()); z.writestr(world+'/generated/hh/structures/arena.nbt',structure)
assert len(entities)==len(cmd)+5 and len(region)==(2+count)*4096
print(f'{out}: {len(cmd)} chain commands and 2 dispensers')
