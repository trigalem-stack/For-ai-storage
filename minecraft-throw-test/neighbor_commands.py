"""Vanilla command-block AI for the hand-arranged Act 1 world."""
from math import floor

HOME=(-419.5,4.,94.5)
# cell, approach offset (also the exit point). No authored furniture is replaced.
CLOSETS=[((-409,5,93),(0,1)),((-411,11,106),(0,-1)),((-409,11,97),(0,1))]
DOMAIN='x=-432,y=3,z=82,dx=40,dy=19,dz=41'

# Ground route checked against the supplied world's geometry. The optional roof
# route is entered only after the wrench-locked door has been opened.
entry=[(-419,4,94),(-418,5,94),(-417,5,94),(-415,5,94),(-414,5,94),(-413,5,94),(-411,5,94),(-411,5,95),(-411,5,96),(-411,5,97),(-410,5,97),(-409,5,97),(-408,5,97),(-408,5,99),(-408,5,100)]
yard=[(-419,4,94),(-419,4,97),(-418,4,97),(-418,4,102),(-418,4,106),(-416,4,106),(-416,4,111),(-416,4,115),(-412,4,115),(-406,4,115),(-399,4,115),(-399,4,111),(-399,4,107)]
roof=[(-400,4,107)]+[(-401,y,107) for y in (4,7,10,13,16)]+[(-402,17,107),(-403,17,107),(-403,17,106)]
# Sweep the connected east hall before returning to the front yard.
east_hall=[(x,5,94) for x in range(-410,-402)]
return_entry=entry[-2::-1]
hall_at=return_entry.index((-411,5,94))+1
return_entry=return_entry[:hall_at]+east_hall+east_hall[-2::-1]+[(-411,5,94)]+return_entry[hall_at:]
route=entry+return_entry+yard[1:]+roof+roof[-2::-1]+yard[::-1]
SLEEP=len(entry)-1
ROOF_START=len(entry)+len(return_entry)+len(yard)-1
GYM=ROOF_START+len(roof)-1
ROOF_END=GYM+len(roof)-1

def build_commands():
 c=[]
 def add(*args): c.extend(args)
 ai='@e[type=minecraft:husk,tag=hn_neighbor,limit=1]'
 players='@a[gamemode=adventure]'
 active=f'@a[gamemode=adventure,{DOMAIN},tag=!hn_hidden]'
 visual='@e[type=minecraft:item_display,tag=hn_body,limit=1]'
 sight='@a[gamemode=adventure,tag=hn_ray,tag=!hn_ray_blocked,tag=!hn_visible]'
 chase='@a[gamemode=adventure,tag=hn_target]'
 frozen=lambda tag: f'@e[type=minecraft:interaction,tag={tag}'
 init=['forceload add -448 80']
 for name in ('clock','seen','alert','stun','stage','pause','stuck','throw','break','ammo','catch','hide','hidewait','x','screen','motion','anim','music','phase','bodypose','gait','notice','engage','musicgap','sleep_lock','routine_lock','routine_roll','immunity'):
  init.append(f'scoreboard objectives add hn_{name} dummy')
 init+=['scoreboard objectives add hn_walk_input minecraft.custom:minecraft.walk_one_cm','scoreboard objectives add hn_sprint_input minecraft.custom:minecraft.sprint_one_cm','scoreboard objectives add hn_sneak minecraft.custom:minecraft.sneak_time','scoreboard players set #clock hn_clock 0','scoreboard players set #ammo hn_ammo 0','scoreboard players set #two hn_ammo 2','scoreboard players set #four hn_phase 4']
 for n,((x,y,z),(dx,dz)) in enumerate(CLOSETS,1):
  init.append(f'summon minecraft:interaction {x+.5+.63*dx:.2f} {y+.08:.2f} {z+.5+.63*dz:.2f} {{Tags:["hn_closet{n}"],width:0.68f,height:1.72f,response:1b}}')
 add(*(f'execute unless data storage hh:neighbor ready run {cmd}' for cmd in init),
     'execute unless data storage hh:neighbor ready run data merge storage hh:neighbor {ready:1b}',
     f'execute unless entity {ai} run summon minecraft:husk {" ".join(map(str,HOME))} {{Tags:["hn_neighbor","hn_new"],Invulnerable:1b,PersistenceRequired:1b,Silent:1b,NoAI:1b,NoGravity:1b,CanPickUpLoot:0b,DeathLootTable:"minecraft:empty"}}',
     'execute as @e[type=minecraft:husk,tag=hn_new] run attribute @s minecraft:movement_speed base set 0.35',
     'execute as @e[type=minecraft:husk,tag=hn_new] run attribute @s minecraft:follow_range base set 24',
     'execute as @e[type=minecraft:husk,tag=hn_new] run attribute @s minecraft:attack_damage base set 0',
     'effect give @e[type=minecraft:husk,tag=hn_new] minecraft:invisibility infinite 0 true',
     *(f'scoreboard players set @e[type=minecraft:husk,tag=hn_new] hn_{k} 0' for k in ('stage','pause','stuck','alert','stun','throw','break','gait','notice','engage','sleep_lock','routine_lock')),
     'tag @e[type=minecraft:husk,tag=hn_new] remove hn_new',
     f'execute at {ai} unless entity {visual} run summon minecraft:item_display ~ ~ ~ {{Tags:["hn_body"],item:{{id:"minecraft:paper",count:1,components:{{"minecraft:item_model":"hh:neighbor_idle"}}}},teleport_duration:3,transformation:{{translation:[0f,0.5f,0f],scale:[1f,1f,1f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}}}',
     'execute store result score #flight hh_tmp if entity @e[type=minecraft:block_display,tag=hh_fly,tag=!hh_wait]',
     'scoreboard players add #clock hn_clock 1',
     'scoreboard players operation #scan hn_phase = #clock hn_clock',
     'scoreboard players operation #scan hn_phase %= #four hn_phase',
     'execute if score #clock hn_clock matches 32.. run scoreboard players set #clock hn_clock 0')
 # Expiration and a hard boundary on the neighbor's coordinates. Target and chase
 # checks have the same boundary, so it never intentionally pursues across the road.
 add(f'execute as {ai} store result score @s hn_x run data get entity @s Pos[0] 100',
     'execute as @e[type=minecraft:husk,tag=hn_neighbor,scores={hn_x=..-43201}] at @s run tp @s -431.65 ~ ~',
     f'execute as {ai} unless entity @s[{DOMAIN}] run tp @s {" ".join(map(str,HOME))}',
     'scoreboard players remove @a[scores={hn_seen=1..}] hn_seen 1',
     'scoreboard players remove @a[scores={hn_hidewait=1..}] hn_hidewait 1',
     'scoreboard players remove @a[scores={hn_screen=1..}] hn_screen 1',
     'title @a[scores={hn_screen=0}] clear',
     'scoreboard players reset @a[scores={hn_screen=0}] hn_screen',
     'scoreboard players remove @a[scores={hn_immunity=1..}] hn_immunity 1',
     'scoreboard players remove @a[scores={hn_catch=1..}] hn_catch 1',
     'kill @a[scores={hn_catch=0}]','scoreboard players reset @a[scores={hn_catch=0}] hn_catch',
     *(f'scoreboard players remove @e[type=minecraft:husk,tag=hn_neighbor,scores={{hn_{k}=1..}}] hn_{k} 1' for k in ('alert','stun','throw','break','gait','notice','engage','sleep_lock','routine_lock')),
     'execute if score #scan hn_phase matches 0 run tag @a[tag=hn_visible] remove hn_visible','tag @a[tag=hn_target] remove hn_target')
 # A sleeping Neighbor ignores sight. A normal step nearby can wake him,
 # but a crouching player can pass unless an independent noise wakes him.
 sleeper=f'@e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_chase,scores={{hn_stage={SLEEP+1},hn_pause=1..}},limit=1]'
 add(f'tag {ai} remove hn_asleep',f'tag {sleeper} add hn_asleep',
     f'execute as @a[gamemode=adventure,tag=!hn_hidden,scores={{hn_walk_input=1..}}] at {sleeper} unless score @s hn_sneak matches 1.. if entity @s[distance=..2.3] run tag @s add hn_wake_candidate',
     f'execute as @a[gamemode=adventure,tag=!hn_hidden,scores={{hn_sprint_input=1..}}] at {sleeper} unless score @s hn_sneak matches 1.. if entity @s[distance=..2.3] run tag @s add hn_wake_candidate',
     f'execute as @a[tag=hn_wake_candidate] at {sleeper} positioned ~ ~1.05 ~ facing entity @s eyes positioned ^ ^ ^0.75 if block ~ ~ ~ minecraft:air positioned ^ ^ ^0.65 if block ~ ~ ~ minecraft:air run tag @s add hn_waker',
     f'execute if entity @a[tag=hn_waker] run scoreboard players set {sleeper} hn_sleep_lock 600',
     f'execute if entity @a[tag=hn_waker] run scoreboard players set {sleeper} hn_pause 0',
     f'execute if entity @a[tag=hn_waker] run tag {ai} remove hn_asleep',
     'scoreboard players set @a[tag=hn_waker] hn_seen 46',
     'tag @a[tag=hn_wake_candidate] remove hn_wake_candidate','tag @a[tag=hn_waker] remove hn_waker',
     'scoreboard players reset @a[scores={hn_walk_input=1..}] hn_walk_input','scoreboard players reset @a[scores={hn_sprint_input=1..}] hn_sprint_input')
 # Sight uses a ray from the head. Solid blocks stop it; glass is transparent,
 # but the projectile ray below treats glass as a collision.
 add(f'execute if score #scan hn_phase matches 0 as {active} at @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_asleep,limit=1] if entity @s[distance=..18] positioned ^ ^ ^7 if entity @s[distance=..13] run tag @s add hn_ray',
     f'execute if score #scan hn_phase matches 0 as {active} at @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_asleep,limit=1] if entity @s[distance=..4] run tag @s add hn_ray')
 add('scoreboard players set #ray hn_phase 0', 'execute if entity @a[tag=hn_ray] run scoreboard players set #ray hn_phase 1')
 for step in range(1,41):
  ray=f'execute if score #ray hn_phase matches 1 as {sight} at {ai} positioned ~ ~1.56 ~ facing entity @s eyes positioned ^ ^ ^{step*.45:.2f}'
  transparent='unless block ~ ~ ~ minecraft:air unless block ~ ~ ~ minecraft:glass unless block ~ ~ ~ minecraft:glass_pane unless block ~ ~ ~ minecraft:light_blue_stained_glass unless block ~ ~ ~ minecraft:light_blue_stained_glass_pane unless block ~ ~ ~ minecraft:iron_door[open=true] unless block ~ ~ ~ #minecraft:wooden_doors[open=true]'
  add(f'{ray} {transparent} run tag @s add hn_ray_blocked',
      f'{ray} positioned ~ ~-1.62 ~ if entity @s[distance=..0.62] run tag @s add hn_visible')
 add(f'execute if entity @e[type=minecraft:husk,tag=hn_asleep] run tag @a[tag=hn_visible] remove hn_visible',
     'scoreboard players set @a[tag=hn_visible] hn_seen 46',
     f'execute as @a[scores={{hn_seen=1..}}] unless entity @s[{DOMAIN}] run scoreboard players set @s hn_seen 0',
     f'execute as @a[tag=hn_visible] unless entity @s[{DOMAIN}] run tag @s remove hn_visible')
 # Closet witness state is sampled after sight, not copied from old chase memory.
 for n,((x,y,z),(dx,dz)) in enumerate(CLOSETS,1):
  cx,cz=x+.5,z+.5; ex,ez=cx+dx*1.35,cz+dz*1.35
  hit=f'{frozen(f"hn_closet{n}")},nbt={{interaction:{{}}}}]'
  add(f'execute as {hit} on target if entity @s[gamemode=adventure,tag=!hn_hidden,tag=hn_visible] run tag @s add hn_exposed',
      f'execute as {hit} on target if entity @s[gamemode=adventure,tag=!hn_hidden] run scoreboard players set @s hn_hide {n}',
      f'execute as {hit} on target if entity @s[gamemode=adventure,tag=!hn_hidden] run scoreboard players set @s hn_hidewait 12',
      f'execute as {hit} run data remove entity @s interaction',
      f'tag @a[gamemode=adventure,scores={{hn_hide={n}}}] add hn_hidden',
      f'execute as @a[tag=hn_hidden,scores={{hn_hide={n}}}] at @s run tp @s {cx:.2f} {y} {cz:.2f} ~ ~',
      f'execute as @a[tag=hn_hidden,scores={{hn_hide={n},hn_hidewait=0,hn_sneak=1..}}] at @s run tp @s {ex:.2f} {y} {ez:.2f} ~ ~',
      f'tag @a[tag=hn_hidden,scores={{hn_hide={n},hn_hidewait=0,hn_sneak=1..}}] add hn_exit_hide',
      f'execute positioned {ex:.2f} {y} {ez:.2f} if entity @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,distance=..1.04,limit=1] run tag @a[tag=hn_hidden,tag=hn_exposed,scores={{hn_hide={n}}}] add hn_grab_now')
 add('scoreboard players set @a[scores={hn_sneak=1..}] hn_sneak 0',
     'effect clear @a[tag=hn_exit_hide,tag=!hn_exposed] minecraft:invisibility',
     'scoreboard players set @a[tag=hn_exit_hide] hn_hide 0','tag @a[tag=hn_exit_hide] remove hn_hidden',
     'tag @a[tag=hn_exit_hide] remove hn_exposed','tag @a remove hn_exit_hide',
     'scoreboard players set @a[tag=hn_hidden,tag=!hn_exposed] hn_seen 0',
     'effect give @a[tag=hn_hidden,tag=!hn_exposed] minecraft:invisibility 1 0 true',
     'scoreboard players set @a[tag=hn_hidden,tag=hn_exposed] hn_seen 60',
     f'tag @a[gamemode=adventure,{DOMAIN},scores={{hn_seen=1..}},tag=!hn_hidden] add hn_target',
     f'tag @a[gamemode=adventure,{DOMAIN},tag=hn_exposed,tag=hn_hidden] add hn_target',
     'tag @a[tag=hn_ray] remove hn_ray','tag @a[tag=hn_ray_blocked] remove hn_ray_blocked')
 # If hiding was witnessed before native aggro was acquired, steer toward the
 # cabinet front. The fallback still probes the actual wall and never clips it.
 for n,((x,y,z),(dx,dz)) in enumerate(CLOSETS,1):
  ex,ez=x+.5+dx*1.35,z+.5+dz*1.35
  guard=f'execute if entity @a[tag=hn_hidden,tag=hn_exposed,scores={{hn_hide={n}}}] unless entity @a[tag=hn_visible,tag=!hn_hidden] as @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,scores={{hn_stun=..0,hn_alert=..0}}] at @s facing {ex:.2f} {y} {ez:.2f} positioned ^ ^ ^0.19'
  add(f'{guard} if block ~ ~ ~ minecraft:air if block ~ ~1 ~ minecraft:air unless block ~ ~-0.2 ~ minecraft:air run tp @s ~ ~ ~ ~ 0')
 # Physics objects from the existing crate chain retain their own simulated
 # velocity; reverse the actual stored horizontal components on contact.
 hitobj='@e[type=minecraft:block_display,tag=hh_fly,tag=hh_velocity,tag=!hh_wait,tag=!hh_vanish'
 add(f'execute as @e[type=minecraft:block_display,tag=hn_bounced] at {ai} positioned ~ ~0.75 ~ unless entity @s[distance=..1.55] run tag @s remove hn_bounced',
     f'execute at {ai} positioned ~ ~0.75 ~ run tag {hitobj},tag=!hn_bounced,distance=..0.86] add hn_hit',
 )
 # High-speed crates can move more than their own diameter between game ticks.
 # Sample backwards through air along the last heading as an extra collision check.
 for cells in (1,2,3):
  trail=' '.join('positioned ^ ^ ^-0.52 if block ~ ~ ~ minecraft:air' for _ in range(cells))
  add(f'execute as {hitobj},tag=!hn_bounced,tag=!hn_hit,scores={{hh_speed={3+3*cells}..}}] at @s {trail} positioned ~ ~-0.75 ~ if entity @e[type=minecraft:husk,tag=hn_neighbor,distance=..0.82,limit=1] run tag @s add hn_hit')
 add(
     f'execute if entity @e[tag=hn_hit] run scoreboard players set {ai} hn_stun 46',
     f'execute if entity @e[tag=hn_hit] at {ai} run playsound minecraft:entity.player.attack.knockback hostile @a[distance=..20] ~ ~ ~ 0.8 0.7',
     *(f'execute as @e[tag=hn_hit] run scoreboard players operation @s hh_v{k} {op} {value} hh_tmp' for k in ('x','z') for op,value in (('*=','#neg'),('/=','#half'))),
     'scoreboard players set @e[tag=hn_hit] hh_vy 175','tag @e[tag=hn_hit] add hn_bounced','tag @e[tag=hn_hit] remove hn_hit')
 # Catch is custom (the invisible husk has zero contact damage).
 add(f'execute as @a[tag=hn_visible,tag=!hn_hidden,tag=hn_target] at {ai} if entity @s[distance=..1.22] if entity @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,scores={{hn_alert=..0,hn_stun=..0}},limit=1] run tag @s add hn_grab_now',
     f'execute as @a[gamemode=adventure,{DOMAIN},tag=!hn_hidden] at {ai} if entity @s[distance=..0.82] positioned ~ ~0.8 ~ facing entity @s eyes positioned ^ ^ ^0.35 if block ~ ~ ~ minecraft:air run tag @s add hn_grab_now',
     'execute unless entity @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,scores={hn_stun=..0}] run tag @a remove hn_grab_now',
     'tag @a[tag=hn_grab_now,scores={hn_catch=1..}] remove hn_grab_now',
     'tag @a[tag=hn_grab_now,scores={hn_immunity=1..}] remove hn_grab_now',
     'scoreboard players set @a[tag=hn_grab_now] hn_immunity 100',
     'scoreboard players set @a[tag=hn_grab_now] hn_seen 0',
     'tag @a[tag=hn_grab_now] remove hn_target',
     'scoreboard players reset @a[tag=hn_grab_now] hn_screen',
     'stopsound @a[tag=hn_grab_now] music hh:chase',
     'execute as @a[tag=hn_grab_now] at @s run playsound hh:caught hostile @s ~ ~ ~ 1 1 1',
     'title @a[tag=hn_grab_now] times 1 12 3',
     'title @a[tag=hn_grab_now] title {"text":"\ue100","font":"hh:neighbor","color":"white"}',
     'effect give @a[tag=hn_grab_now] minecraft:slowness 1 8 true',
     'execute as @a[tag=hn_grab_now] at @s facing entity @e[type=minecraft:husk,tag=hn_neighbor,limit=1] eyes run tp @s ~ ~ ~ ~ ~',
     'scoreboard players set @a[tag=hn_grab_now] hn_catch 16',
     'execute as @a[scores={hn_catch=1..}] at @s facing entity @e[type=minecraft:husk,tag=hn_neighbor,limit=1] eyes run tp @s ~ ~ ~ ~ ~',
     'scoreboard players set @a[tag=hn_grab_now] hn_hide 0','tag @a[tag=hn_grab_now] remove hn_hidden','tag @a[tag=hn_grab_now] remove hn_exposed','tag @a remove hn_grab_now')
 # Music is per player, not a global event. The supplied 21.32 second
 # track is restarted after 427 ticks only while that player is pursued.
 add('tag @a[tag=hn_target,scores={hn_immunity=1..}] remove hn_target',
     'tag @a[tag=hn_target,tag=!hn_hidden,scores={hn_catch=1..}] remove hn_target',
     'scoreboard players set @a[tag=hn_target] hn_musicgap 0',
     'scoreboard players add @a[tag=hn_music,tag=!hn_target] hn_musicgap 1',
     'stopsound @a[tag=hn_music,tag=!hn_target,scores={hn_musicgap=10..}] music hh:chase',
     'tag @a[tag=hn_music,tag=!hn_target,scores={hn_musicgap=10..}] remove hn_music',
     'scoreboard players set @a[tag=hn_target,tag=!hn_music] hn_music 0',
     'tag @a[tag=hn_target] add hn_music',
     'execute as @a[tag=hn_music,tag=hn_target,scores={hn_music=0}] at @s run playsound hh:chase music @s ~ ~ ~ 0.75 1 0.75',
     'scoreboard players add @a[tag=hn_music] hn_music 1',
     'scoreboard players set @a[tag=hn_music,scores={hn_music=427..}] hn_music 0')
 # Native navigation is used for a chase, scripted checkpoints for the routines.
 add(f'execute if entity {chase} run scoreboard players set {ai} hn_engage 9',
     f'execute if entity {chase} as @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_chase,scores={{hn_notice=..0}}] run scoreboard players set @s hn_alert 5',
     f'execute if entity {chase} as @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_chase,scores={{hn_notice=..0}}] at @s run playsound minecraft:block.note_block.pling hostile @a[distance=..20] ~ ~ ~ 0.8 0.65',
     f'execute if entity {chase} run scoreboard players set {ai} hn_notice 80',
     f'execute if entity {chase} run tag {ai} add hn_chase',
     f'execute as {ai} if entity @s[tag=hn_chase] unless score @s hn_engage matches 1.. run scoreboard players set @s hn_stuck 24',
     f'execute as {ai} unless score @s hn_engage matches 1.. run tag @s remove hn_chase',
     f'execute as @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,scores={{hn_stun=..0,hn_alert=..0}},nbt={{NoAI:1b}}] unless entity @a[scores={{hn_catch=1..}}] if entity @a[tag=hn_target,tag=hn_visible] run data merge entity @s {{NoAI:0b,NoGravity:0b}}',
     'execute as @e[type=minecraft:husk,tag=hn_neighbor,nbt=!{NoAI:1b}] unless entity @s[tag=hn_chase,scores={hn_stun=..0,hn_alert=..0}] run data merge entity @s {NoAI:1b,NoGravity:1b,Motion:[0d,0d,0d]}',
     'execute as @e[type=minecraft:husk,tag=hn_neighbor,nbt=!{NoAI:1b}] if entity @a[scores={hn_catch=1..}] run data merge entity @s {NoAI:1b,NoGravity:1b,Motion:[0d,0d,0d]}',
     f'execute as @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,scores={{hn_alert=1..}}] at @s facing entity @p[tag=hn_target] eyes run tp @s ~ ~ ~ ~ 0')
 # Record the last visible position. During a search, follow that point
 # instead of letting the husk track the live player through a wall.
 last='@e[type=minecraft:marker,tag=hn_last_seen,limit=1]'
 add(f'execute at {ai} if entity @a[tag=hn_target,tag=hn_visible] unless entity {last} run summon minecraft:marker ~ ~ ~ {{Tags:["hn_last_seen"]}}',
     f'execute at {ai} if entity @p[tag=hn_target,tag=hn_visible] run tp {last} @p[tag=hn_target,tag=hn_visible]',
     f'execute as @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,nbt=!{{NoAI:1b}}] unless entity @a[tag=hn_target,tag=hn_visible] unless entity @a[tag=hn_target,tag=hn_exposed] run data merge entity @s {{NoAI:1b,NoGravity:1b,Motion:[0d,0d,0d]}}',
     f'execute as @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,scores={{hn_stun=..0,hn_alert=..0}}] at @s unless entity @a[tag=hn_target,tag=hn_visible] if entity {last[:-1]},distance=0.5..10] facing entity {last} feet rotated ~ 0 positioned ^ ^ ^0.17 if block ~ ~ ~ minecraft:air if block ~ ~1 ~ minecraft:air unless block ~ ~-0.3 ~ minecraft:air run tp @s ~ ~ ~ ~ 0')
 noise='@e[type=minecraft:marker,tag=hn_audible,sort=nearest,limit=1]'
 add('tag @e[type=minecraft:marker,tag=hn_audible] remove hn_audible',
     f'execute at {ai} run tag @e[type=minecraft:marker,tag=hn_noise,tag=hn_weak_noise,distance=..8] add hn_audible',
     f'execute at {ai} run tag @e[type=minecraft:marker,tag=hn_noise,tag=!hn_weak_noise,distance=..14] add hn_audible',
     f'execute as {ai} at @s if entity @s[tag=!hn_chase] if entity {noise[:-1]},distance=..14] if entity @s[tag=hn_asleep] run scoreboard players set @s hn_sleep_lock 600',
     f'execute as {ai} at @s if entity @s[tag=hn_asleep] if entity {noise[:-1]},distance=..14] run scoreboard players set @s hn_pause 0',
     f'tag {ai} remove hn_investigate',
     f'execute as {ai} at @s if entity @s[tag=!hn_chase,scores={{hn_stun=..0}}] if entity {noise[:-1]},distance=1..14] run tag @s add hn_investigate',
     f'execute as @e[type=minecraft:husk,tag=hn_investigate] at @s facing entity {noise} feet rotated ~ 0 positioned ^ ^ ^0.20 if block ~ ~ ~ minecraft:air if block ~ ~1 ~ minecraft:air unless block ~ ~-0.3 ~ minecraft:air run tp @s ~ ~ ~ ~ 0')
 # Direct pursuit handles open door collision shapes that can stall vanilla
 # navigation. Closed doors still block both feet and head. Use native
 # navigation when the target is around a corner or on another floor.
 runner='@e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,scores={hn_stun=..0,hn_alert=..0}]'
 add(f'scoreboard players set {ai} hn_motion 0')
 walkable=['air','brown_carpet','red_carpet','#wooden','iron_door[open=true]']
 for foot in walkable:
  for head in dict.fromkeys(('air',foot) if 'door' in foot or foot=='#wooden' else ('air',)):
   fb='#minecraft:wooden_doors[open=true]' if foot=='#wooden' else 'minecraft:'+foot
   hb='#minecraft:wooden_doors[open=true]' if head=='#wooden' else 'minecraft:'+head
   add(f'execute as {runner} at @s unless entity @a[scores={{hn_catch=1..}}] if score @s hn_motion matches 0 if entity @p[tag=hn_visible,tag=hn_target,distance=..12] positioned ~ ~-0.65 ~ if entity @a[tag=hn_visible,tag=hn_target,dx=24,dy=1,dz=24] positioned ~ ~0.65 ~ facing entity @p[tag=hn_visible,tag=hn_target] feet rotated ~ 0 positioned ^ ^ ^0.28 if block ~ ~ ~ {fb} if block ~ ~1 ~ {hb} unless block ~ ~-0.35 ~ minecraft:air store success score @s hn_motion run tp @s ~ ~ ~ ~ 0'.replace('positioned ~ ~-0.65 ~ if entity','positioned ~-12 ~-0.65 ~-12 if entity').replace('positioned ~ ~0.65 ~ facing','positioned ~12 ~0.65 ~12 facing'))
 # Retry a low step while chasing. Require a real rise plus two blocks
 # of clearance, rather than repeatedly pushing against the stair face.
 add(f'execute as {runner} at @s if score @s hn_motion matches 0 unless entity @a[scores={{hn_catch=1..}}] if entity @p[tag=hn_visible,tag=hn_target,distance=1.4..7] facing entity @p[tag=hn_visible,tag=hn_target] feet rotated ~ 0 positioned ^ ^ ^0.45 if block ~ ~ ~ #minecraft:stairs if block ~ ~1 ~ minecraft:air if block ~ ~2 ~ minecraft:air if block ~ ~3 ~ minecraft:air store success score @s hn_motion run tp @s ~ ~1 ~ ~ 0')
 # Authored two-by-three house panels only. These shortcut lanes have
 # supported approaches on both sides and at least a several-block detour
 # around the wall. Choose them only at close range, across the panel, and
 # only if ordinary forward pursuit is blocked. Never attack nearby glass
 # just because it is in the neighborhood (car, decor, unreachable windows).
 h='@e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,scores={hn_break=..0,hn_stun=..0,hn_alert=..0,hn_motion=0}]'
 for x,y,z,axis in ((-412,6,98,'x'),(-412,11,100,'x'),(-412,11,103,'x'),(-405,6,112,'z')):
  tx,tz=(0,1) if axis=='x' else (1,0)
  nx,nz=(1,0) if axis=='x' else (0,1)
  for sign in (-1,1):
   dx,dz=sign*nx,sign*nz
   ax,az=x-dx,z-dz
   bx,bz=x+dx,z+dz
   # The destination box is strictly on the opposite side, not the sill.
   px,pz=min(bx,bx+dx),min(bz,bz+dz)
   width,depth=(1,1)
   near=f'x={ax},y={y-2},z={az},dx={tx},dy=2,dz={tz}'
   across=f'@a[tag=hn_visible,tag=hn_target,x={px},y={y-2},z={pz},dx={width},dy=2,dz={depth}]'
   # dy and box intersections are inclusive of block cells. Narrow range
   # against the plane with separate source and opposite-side selectors.
   pre=f'execute if score #scan hn_phase matches 0 as {h} if entity @s[{near}] if entity {across}'
   for k in (0,1):
    sx,sz=x+tx*k,z+tz*k; lx,lz=sx+dx,sz+dz
    pre+=f' if block {sx} {y} {sz} minecraft:glass if block {sx} {y+1} {sz} minecraft:glass if block {sx} {y+2} {sz} minecraft:glass if block {lx} {y} {lz} minecraft:air if block {lx} {y+1} {lz} minecraft:air'
   # Perform visible effects before removing the glass; keep the checks
   # identical for the committed operation and cooldown.
   add(f'{pre} run playsound minecraft:block.glass.break block @a[x={x},y={y},z={z},distance=..18] {x+.5} {y+1} {z+.5} 1 0.85',
       f'{pre} run particle minecraft:block{{block_state:"minecraft:glass"}} {x+.5+tx*.5} {y+1} {z+.5+tz*.5} 0.5 0.7 0.5 0.09 28 normal',
       f'{pre} run tag @s add hn_shortcut')
   tagged=f'@e[type=minecraft:husk,tag=hn_shortcut,limit=1]'
   add(f'execute if entity {tagged} run fill {x} {y} {z} {x+tx} {y+2} {z+tz} minecraft:air replace minecraft:glass',
       f'execute as {tagged} at @s facing entity @p[tag=hn_visible,tag=hn_target] feet run tp @s {x+.5+tx*.5} {y} {z+.5+tz*.5} ~ 0',
       f'scoreboard players set {tagged} hn_break 45',f'tag {tagged} remove hn_shortcut')
 # Patrol route. Stage transitions are tagged so a tick can advance only once.
 patrol='@e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_chase,tag=!hn_investigate,scores={hn_stun=..0,hn_pause=..0}'
 add(f'execute as {ai} if score @s hn_stage matches {SLEEP+1} positioned -407.5 5 100.5 unless entity @s[distance=..1.5] run scoreboard players set @s hn_pause 0',
     f'execute as {ai} if score @s hn_stage matches {GYM+1} positioned -402.5 17 106.5 unless entity @s[distance=..1.5] run scoreboard players set @s hn_pause 0',
     f'tag {ai} remove hn_advance',f'tag {ai} remove hn_walk',f'scoreboard players set {ai} hn_motion 0',
     f'execute as @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_chase,scores={{hn_pause=1..}}] run scoreboard players remove @s hn_pause 1',
     f'execute as {patrol},scores={{hn_stage={ROOF_START}}}] unless block -400 4 107 minecraft:iron_door[open=true] unless block -400 4 107 minecraft:dark_oak_door run scoreboard players set @s hn_stage {ROOF_END+1}'.replace('scores={hn_stun=..0,hn_pause=..0},scores={','scores={hn_stun=..0,hn_pause=..0,'))
 # After losing the player, rejoin a nearby authored waypoint if the old
 # waypoint is no longer reachable. Never reset through a visible wall.
 add(f'tag {ai} remove hn_rejoined')
 for n,(x,y,z) in enumerate(route):
  add(f'execute as @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_chase,tag=!hn_rejoined,scores={{hn_stuck=24..26}}] positioned {x+.5} {y} {z+.5} if entity @s[distance=..1.45] store success score @s hn_motion run scoreboard players set @s hn_stage {n}',
      'tag @e[type=minecraft:husk,tag=hn_neighbor,scores={hn_motion=1,hn_stuck=24..26}] add hn_rejoined')
 add(f'scoreboard players set {ai} hn_motion 0')
 # Only the existing unlatched front wooden door can be opened by the patrol.
 for hinge in ('left','right'):
  for direction in ('north','south','east','west'):
   pre=f'execute as {patrol}] positioned -413.5 5 94.5 if entity @s[distance=..1.9] if block -414 5 94 minecraft:dark_oak_door[half=lower,hinge={hinge},facing={direction},open=false] run '
   add(pre+f'setblock -414 5 94 minecraft:dark_oak_door[half=lower,facing={direction},hinge={hinge},open=true,powered=false]')
 # Dispatch the destination once per stage; all stages share one movement probe.
 dest='@e[type=minecraft:marker,tag=hn_waypoint,limit=1]'
 add(f'execute unless entity {dest} run scoreboard players reset #dest hn_stage',
     f'execute at {ai} unless entity {dest} run summon minecraft:marker ~ ~ ~ {{Tags:["hn_waypoint"]}}',
     f'scoreboard players set #moving hn_phase 0',
     f'execute at {patrol}] if entity @a[gamemode=adventure,distance=..56] run scoreboard players set #moving hn_phase 1',
     f'execute if score #moving hn_phase matches 1 run scoreboard players operation #stage hn_stage = {ai} hn_stage')
 for n,(x,y,z) in enumerate(route):
  dst=f'{x+.5:.2f} {y:.2f} {z+.5:.2f}'
  add(f'execute if score #moving hn_phase matches 1 if score #stage hn_stage matches {n} run tp {dest} {dst}')
 add('execute if score #moving hn_phase matches 1 run scoreboard players operation #dest hn_stage = #stage hn_stage',
     f'execute if score #moving hn_phase matches 1 at {dest} run tag @e[type=minecraft:husk,tag=hn_neighbor,distance=..0.30] add hn_advance')
 for n,ticks,chance,cooldown in ((SLEEP,240,30,1400),(GYM,150,60,950)):
  candidate=f'@e[type=minecraft:husk,tag=hn_advance,scores={{hn_stage={n},hn_sleep_lock=..0,hn_routine_lock=..0}}]'
  add(f'execute as {candidate} store result score @s hn_routine_roll run random value 1..100',
      f'execute as {candidate} if score @s hn_routine_roll matches 1..{chance} run scoreboard players set @s hn_pause {ticks}',
      f'execute as {candidate} if score @s hn_routine_roll matches 1..{chance} run scoreboard players set @s hn_routine_lock {cooldown}')
 walker=f'@e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_advance,scores={{hn_motion=0}}]'
 for foot in ('air','brown_carpet','red_carpet','ladder','dark_oak_door[open=true]','iron_door[open=true]'):
  for head in (('air',foot) if 'door' in foot else ('air','ladder')):
   add(f'execute if score #moving hn_phase matches 1 as {walker} at @s facing entity {dest} feet positioned ^ ^ ^0.30 if block ~ ~ ~ minecraft:{foot} if block ~ ~1 ~ minecraft:{head} store success score @s hn_motion run tp @s ~ ~ ~ ~ 0')
 for n,(x,y,z) in enumerate(route):
  if n and route[n-1][1]<y and x!= -401:
   add(f'execute if score #moving hn_phase matches 1 if score #stage hn_stage matches {n} as {walker} at @s positioned {x+.5:.2f} ~ {z+.5:.2f} if entity @s[distance=..1.12] positioned ~ {y:.2f} ~ if block ~ ~ ~ minecraft:air if block ~ ~1 ~ minecraft:air run tp @s ~ ~ ~')
 add('tag @e[type=minecraft:husk,tag=hn_neighbor,scores={hn_motion=1}] add hn_walk',
     'scoreboard players add @e[type=minecraft:husk,tag=hn_advance] hn_stage 1',
     f'scoreboard players set @e[type=minecraft:husk,tag=hn_neighbor,scores={{hn_stage={len(route)}..}}] hn_stage 0',
     f'scoreboard players set @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_walk] hn_stuck 0',
     f'execute if score #moving hn_phase matches 1 run scoreboard players add @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_walk,tag=!hn_advance,tag=!hn_chase,scores={{hn_pause=..0,hn_stun=..0}}] hn_stuck 1',
     f'execute as @e[type=minecraft:husk,tag=hn_neighbor,scores={{hn_stuck=90..}}] at @s unless entity @a[distance=..17] run tp @s {" ".join(map(str,HOME))}',
     f'execute as @e[type=minecraft:husk,tag=hn_neighbor,scores={{hn_stuck=90..}}] positioned {" ".join(map(str,HOME))} if entity @s[distance=..1] run scoreboard players set @s hn_stage 0')
 # Keep the stride pose through waypoint hand-offs, not through long idle
 # periods, and face the visible target during the actual attack decision.
 add('scoreboard players remove @e[type=minecraft:husk,tag=hn_neighbor,scores={hn_gait=1..}] hn_gait 1',
     'scoreboard players set @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_walk] hn_gait 8',
     f'execute if score #scan hn_phase matches 0 as {ai} at @s if entity @s[tag=hn_chase] at {visual} unless entity @s[distance=..0.13] run scoreboard players set @s hn_gait 9')
 # Patrol animation and sleep/gym poses are rendered by the external resource pack.
 add(f'execute unless score #scan hn_phase matches 1 unless score #scan hn_phase matches 3 as {visual} at {ai} if entity @a[distance=..32] run tp @s ~ ~ ~ ~180 0',f'scoreboard players set {ai} hn_anim 0')
 poses=['idle','walk_a','walk_b','run_a','run_b','gym_a','gym_b','sleep','spot','throw','stun','grab','grab_lunge']
 def pose(kind,cond):
  add(f'execute {cond} run scoreboard players set {ai} hn_anim {poses.index(kind)}')
 for phase,(lo,hi) in enumerate(((0,7),(8,15),(16,23),(24,31))):
  suffix='a' if phase%2==0 else 'b'
  pose('walk_'+suffix,f'if score #clock hn_clock matches {lo}..{hi} if entity @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_chase,scores={{hn_gait=1..}}]')
  pose('run_'+suffix,f'if score #clock hn_clock matches {lo}..{hi} if entity @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,scores={{hn_gait=1..}},nbt=!{{NoAI:1b}}]')
  pose('gym_'+suffix,f'if score #clock hn_clock matches {lo}..{hi} if entity @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_chase,scores={{hn_stage={GYM+1},hn_pause=1..}}]')
 pose('sleep',f'if entity @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_chase,scores={{hn_stage={SLEEP+1},hn_pause=1..}},x=-408.5,y=4.8,z=99.5,dx=1,dy=1,dz=1]')
 pose('spot','if entity @e[type=minecraft:husk,tag=hn_neighbor,scores={hn_alert=1..}]')
 pose('throw','if entity @e[type=minecraft:husk,tag=hn_neighbor,scores={hn_throw=86..}]')
 pose('stun','if entity @e[type=minecraft:husk,tag=hn_neighbor,scores={hn_stun=1..}]')
 pose('grab','if entity @a[scores={hn_catch=9..}]')
 pose('grab_lunge','if entity @a[scores={hn_catch=1..8}]')
 add(f'scoreboard players operation #pose hn_anim = {ai} hn_anim')
 for idx,kind in enumerate(poses):
  holder=f'{{item:{{id:"minecraft:paper",count:1,components:{{"minecraft:item_model":"hh:neighbor_{kind}"}}}}}}'
  add(f'execute if score #pose hn_anim matches {idx} as {visual} unless score @s hn_bodypose matches {idx} run data merge entity @s {holder}')
 add(f'execute if score #clock hn_clock matches 0 at @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_chase,scores={{hn_stage={SLEEP+1},hn_pause=1..}}] run playsound minecraft:entity.fox.sleep hostile @a[distance=..9] ~ ~ ~ 0.5 0.62',
     f'execute if score #clock hn_clock matches 8 at @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_chase,scores={{hn_stage={GYM+1},hn_pause=1..}}] run playsound minecraft:entity.player.small_fall hostile @a[distance=..10] ~ ~ ~ 0.45 0.75')
 add(f'execute as {visual} run scoreboard players operation @s hn_bodypose = {ai} hn_anim')
 # Alternate glue and tomatoes; neither can hit a player through a wall.
 attack='@e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,scores={hn_stun=..0,hn_alert=..0,hn_throw=..0}]'
 start=len(c)
 add(f'execute at {attack} if entity @a[tag=hn_visible,tag=hn_target,distance=3..11] unless entity @a[scores={{hn_catch=1..}}] run scoreboard players set #shoot hn_phase 1',
     'execute if score #shoot hn_phase matches 1 run tag @e[type=minecraft:item_display] add hn_old',
     f'execute as {attack} at @s if entity @a[tag=hn_visible,tag=hn_target,distance=3..11] unless entity @a[scores={{hn_catch=1..}}] positioned ~ ~1.4 ~ facing entity @p[tag=hn_visible,tag=hn_target] eyes positioned ^ ^ ^0.54 if block ~ ~ ~ minecraft:air summon minecraft:item_display run tp @s ~ ~ ~ ~ ~',
     'tag @e[type=minecraft:item_display,tag=!hn_old] add hn_projectile',
     'execute if entity @e[type=minecraft:item_display,tag=!hn_old] if score #ammo hn_ammo matches 0 run tag @e[type=minecraft:item_display,tag=!hn_old] add hn_glue',
     'execute if entity @e[type=minecraft:item_display,tag=!hn_old] if score #ammo hn_ammo matches 1 run tag @e[type=minecraft:item_display,tag=!hn_old] add hn_tomato',
     'execute if entity @e[type=minecraft:item_display,tag=!hn_old] run scoreboard players add #ammo hn_ammo 1',
     'scoreboard players operation #ammo hn_ammo %= #two hn_ammo',
     f'execute if entity @e[type=minecraft:item_display,tag=!hn_old] run scoreboard players set {ai} hn_throw 94',
     'execute as @e[type=minecraft:item_display,tag=!hn_old,tag=hn_glue] run data merge entity @s {item:{id:"minecraft:slime_ball",count:1},teleport_duration:1}',
     'execute as @e[type=minecraft:item_display,tag=!hn_old,tag=hn_tomato] run data merge entity @s {item:{id:"minecraft:paper",count:1,components:{"minecraft:item_model":"hh:tomato"}},teleport_duration:1}',
     'execute as @e[type=minecraft:item_display,tag=!hn_old] run data merge entity @s {transformation:{translation:[0f,0f,0f],scale:[0.38f,0.38f,0.38f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}',
     'tag @e[type=minecraft:item_display,tag=hn_old] remove hn_old')
 for j in range(start+2,len(c)):
  cmd=c[j]
  c[j]='execute if score #shoot hn_phase matches 1 '+(cmd[8:] if cmd.startswith('execute ') else 'run '+cmd)
 add('scoreboard players set #shoot hn_phase 0')
 proj='@e[type=minecraft:item_display,tag=hn_projectile,tag=!hn_impact'
 for j in range(2):
  add(f'execute as {proj}] at @s unless block ^ ^ ^0.40 minecraft:air run tag @s add hn_impact',
      f'execute as {proj}] at @s run tp @s ^ ^ ^0.40',
      f'execute as {proj}] at @s positioned ~ ~-0.75 ~ if entity @a[gamemode=adventure,{DOMAIN},tag=!hn_hidden,distance=..0.72] run tag @s add hn_bodyhit',
      f'tag {proj},tag=hn_bodyhit] add hn_impact')
 add(f'execute as {proj}] at @s run tp @s ~ ~ ~ ~ ~3',
     'scoreboard players add @e[type=minecraft:item_display,tag=hn_projectile] hn_clock 1',
     'kill @e[type=minecraft:item_display,tag=hn_projectile,scores={hn_clock=40..}]',
     f'execute as @e[type=minecraft:item_display,tag=hn_glue,tag=hn_impact,tag=hn_bodyhit] at @s positioned ~ ~-0.75 ~ run effect give @a[gamemode=adventure,{DOMAIN},tag=!hn_hidden,distance=..0.72] minecraft:slowness 4 2 true',
     'execute as @e[type=minecraft:item_display,tag=hn_glue,tag=hn_impact] at @s run particle minecraft:item{item:"minecraft:slime_ball"} ~ ~ ~ 0.28 0.12 0.28 0.08 18 normal',
     f'execute as @e[type=minecraft:item_display,tag=hn_tomato,tag=hn_impact,tag=hn_bodyhit] at @s positioned ~ ~-0.75 ~ run tag @a[gamemode=adventure,{DOMAIN},tag=!hn_hidden,distance=..0.72] add hn_splashed',
     'title @a[tag=hn_splashed] times 0 16 8','title @a[tag=hn_splashed] title {"text":"\ue101","font":"hh:neighbor","color":"white"}',
     'scoreboard players set @a[tag=hn_splashed] hn_screen 24','tag @a remove hn_splashed',
     'execute as @e[type=minecraft:item_display,tag=hn_glue,tag=hn_impact,tag=!hn_bodyhit] at @s if block ~ ~ ~ minecraft:air unless block ~ ~-0.55 ~ minecraft:air run summon minecraft:marker ~ ~ ~ {Tags:["hn_glue_patch"]}',
     'scoreboard players add @e[type=minecraft:marker,tag=hn_glue_patch] hn_clock 1',
     'execute as @e[type=minecraft:marker,tag=hn_glue_patch] at @s positioned ~ ~-0.12 ~ run effect give @a[gamemode=adventure,tag=!hn_hidden,distance=..0.71] minecraft:slowness 2 2 true',
     'execute if score #clock hn_clock matches 0 at @e[type=minecraft:marker,tag=hn_glue_patch] run particle minecraft:item{item:"minecraft:slime_ball"} ~ ~ ~ 0.28 0.03 0.28 0.01 9 normal',
     'kill @e[type=minecraft:marker,tag=hn_glue_patch,scores={hn_clock=85..}]',
     'kill @e[type=minecraft:item_display,tag=hn_projectile,tag=hn_impact]')
 return c
