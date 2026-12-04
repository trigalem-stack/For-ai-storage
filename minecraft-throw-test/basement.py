"""Port only WasArtX's Bedrock basement geometry and switch textures to Java."""
from collections import defaultdict
import gzip,io,json
from zipfile import ZipFile,ZIP_DEFLATED
from nbtlib import Int,List,Compound,File
from add_neighbor import ROOT,state,encoded

def xyz(x,y,z):return x+383,y+40,z+33

def convert(n,p):
    if n=='lever' or n.endswith('_button') or n.endswith('_sign') or 'command_block' in n or n in ('frame','bed','light_block','redstone_wire','unpowered_repeater','unpowered_comparator','scaffolding'):return None
    props={}
    if n in ('wool','concrete','carpet'):n=p['color']+'_'+n
    if n in ('planks','fence'):n=p['wood_type']+'_'+n
    if n=='dirt' and p.get('dirt_type')=='coarse':n='coarse_dirt'
    if n=='sandstone':n='smooth_sandstone'
    if n=='red_sandstone':n='cut_red_sandstone'
    if n=='prismarine' and p.get('prismarine_block_type')=='dark':n='dark_prismarine'
    n={'grass':'grass_block','brick_block':'bricks','quartz_block':'smooth_quartz','magma':'magma_block','trapdoor':'oak_trapdoor','cobblestone_wall':'andesite_wall' if p.get('wall_block_type')=='andesite' else 'cobblestone_wall'}.get(n,n)
    if n.endswith('_stairs'):props={'facing':('east','west','south','north')[p['weirdo_direction']],'half':'top' if p.get('upside_down_bit') else 'bottom','shape':'straight','waterlogged':'false'}
    if n.endswith('_trapdoor'):props={'facing':('east','west','south','north')[p['direction']],'half':'top' if p.get('upside_down_bit') else 'bottom','open':str(bool(p.get('open_bit'))).lower(),'powered':'false','waterlogged':'false'}
    if n.endswith('_door') and not n.endswith('_trapdoor'):
        if n=='iron_door':n='dark_oak_door'
        props={'facing':('east','south','west','north')[p['direction']],'half':'upper' if p.get('upper_block_bit') else 'lower','hinge':'right' if p.get('door_hinge_bit') else 'left','open':str(bool(p.get('open_bit'))).lower(),'powered':'false'}
    if n=='wooden_slab':n=p['wood_type']+'_slab'
    if n=='stone_slab2':n='dark_prismarine_slab'
    if n=='stone_slab3':n='smooth_sandstone_slab'
    if n=='stone_slab4':n='smooth_quartz_slab'
    if n=='double_stone_slab3':n='smooth_red_sandstone'
    if n=='crimson_double_slab':n='crimson_planks'
    if n.endswith('_slab'):props={'type':'top' if p.get('top_slot_bit') else 'bottom','waterlogged':'false'}
    if n.endswith('_wall'):
        props={d:{'none':'none','short':'low','tall':'tall'}.get(p.get('wall_connection_type_'+d),'none') for d in ('north','south','east','west')}
        props.update(up=str(bool(p.get('wall_post_bit',1))).lower(),waterlogged='false')
    if n=='lever':props={'face':'wall','facing':p['lever_direction'],'powered':'false'}
    if n.endswith('lantern'):props={'hanging':str(bool(p.get('hanging'))).lower(),'waterlogged':'false'}
    if n=='candle':props={'candles':str(1+p.get('candles',0)),'lit':str(bool(p.get('lit'))).lower(),'waterlogged':'false'}
    return n,props

def write_basement(pack,write):
    blocks={}
    src=json.loads(gzip.decompress((ROOT/'basement-wasartx.json.gz').read_bytes()))
    names={(x,y,z):n for x,y,z,n,p in src}
    for x,y,z,n,p in src:
        if n.endswith('_door') and p.get('upper_block_bit') and (x,y-1,z) in names:
            # Bedrock upper halves don't carry authoritative facing/open data.
            continue
        b=convert(n,p)
        if b:
            blocks[xyz(x,y,z)]=b
            if b[0].endswith('_door') and b[1].get('half')=='lower' and names.get((x,y+1,z))==n:
                blocks[xyz(x,y+1,z)]=(b[0],dict(b[1],half='upper'))
    for (x,y,z),(n,p) in list(blocks.items()):
        if n=='iron_bars' or n.endswith('_fence'):
            for d,a,b in [('north',0,-1),('south',0,1),('west',-1,0),('east',1,0)]:
                t=blocks.get((x+a,y,z+b));p[d]='true' if t and (t[0]==n or t[0] in ('smooth_sandstone','black_concrete','iron_block','blue_wool','waxed_weathered_cut_copper')) else 'false'
            p['waterlogged']='false'
    # Source shell stays; remove the abandoned second lock, spawn lip and
    # a few stand-alone props from the route, not structural walls.
    def put(pos, name, **p):blocks[pos]=(name,p)
    def box(lo,hi,name):
        for x in range(lo[0],hi[0]+1):
          for y in range(lo[1],hi[1]+1):
            for z in range(lo[2],hi[2]+1):put((x,y,z),name)
    put((104,51,37),'exposed_cut_copper')
    for q in ((104,52,40),(104,53,40),(104,52,37),(104,53,37)):blocks.pop(q,None)
    blocks.pop((25,45,36),None)
    if (25,44,36) not in blocks:put((25,44,36),'spruce_planks')
    for x in range(80,83):
        for y in range(45,48):blocks.pop((x,y,13),None)
    for x in (82,83,84):
        for z in (15,16,17):
            for y in (45,46):
                if blocks.get((x,y,z),('',{}))[0].endswith('_wall'):blocks.pop((x,y,z))
    # The two new yellow switches use native lever geometry. The raised
    # generator keeps a vanilla button plus a generous interaction hitbox.
    for button,back,face in [((22,46,25),(22,46,26),'north'),((102,47,22),(101,47,22),'east')]:
        put(back,'iron_block' if button[0]==102 else 'yellow_concrete')
        put(button,'stone_button' if button[0]==102 else 'lever',face='wall',facing=face,powered='false')
    put((15,45,43),'red_concrete')
    put((15,46,43),'stone_button',face='floor',facing='west',powered='false')
    # Main gate next to the donor's principal door; generator releases it.
    for y in range(45,48):
      for z in range(35,38):put((14,y,z),'iron_bars',north='true',south='true',east='false',west='false',waterlogged='false')
    original_door={p:blocks[p] for p in ((13,45,36),(13,46,36)) if p in blocks}
    # Rebuild the missing section behind the main door as an enclosed,
    # floor-to-ceiling corridor; no exposed edges from the source crop.
    for z in range(36,68):
      for x in range(10,24):
        floor=44 if z<62 else 44+min(z-61,4)
        if not (z>=61 or x<=14):continue
        put((x,floor,z),'black_concrete');put((x,floor+4,z),'black_concrete')
        boundary=x in (10,23) or (x==14 and z not in (36,37) and z<61) or z==67
        for y in range(floor+1,floor+4):
          if boundary:put((x,y,z),'black_concrete')
          elif not (x==14 and z in (35,36,37) and 45<=y<=47):blocks.pop((x,y,z),None)
    for z in range(62,66):
      for x in range(11,23):
        put((x,44+z-61,z),'polished_blackstone_stairs',facing='south',half='bottom',shape='straight',waterlogged='false')
    for z in (42,50,58,65):put((12,48 if z<62 else 52,z),'sea_lantern')
    blocks.update(original_door)
    # Solid, matte room used for the ending. No resource pack needed.
    box((105,49,65),(110,54,70),'black_concrete')
    for x in range(106,110):
      for y in range(50,54):
        for z in range(66,70):blocks.pop((x,y,z),None)
    tiles=defaultdict(list)
    for (x,y,z),b in sorted(blocks.items()):tiles[x//16,z//16].append(((x,y,z),b))
    places=[]
    for (cx,cz),entries in sorted(tiles.items()):
        pal=[];ids={};rows=[]
        for (x,y,z),(n,p) in entries:
            k=(n,tuple(sorted(p.items())))
            if k not in ids:ids[k]=len(pal);pal.append(state(n,**p))
            rows.append(Compound(pos=List[Int]([x%16,y-43,z%16]),state=Int(ids[k])))
        label=f'{cx}_{cz}'
        obj=File({'DataVersion':Int(4189),'size':List[Int]([16,16,16]),'palette':List[Compound](pal),'blocks':List[Compound](rows),'entities':List[Compound]([])})
        pack.writestr(f'data/hh/structure/basement/{label}.nbt',gzip.compress(encoded(obj),mtime=0))
        places.append(f'place template hh:basement/{label} {cx*16} 43 {cz*16}')
    dims={'type':'minecraft:overworld','generator':{'type':'minecraft:flat','settings':{'biome':'minecraft:the_void','lakes':False,'features':False,'layers':[],'structure_overrides':[]}}}
    pack.writestr('data/hh/dimension/basement.json',json.dumps(dims))
    gates=[((22,46,25),(18,45,27),(20,47,27),'generator_access')]
    controls=[]
    for (x,y,z),lo,hi,name in gates:
        p=f'{x} {y} {z}';a=' '.join(map(str,lo));b=' '.join(map(str,hi))
        axis='east=true,west=true,north=false,south=false'
        write(f'basement/switch/{name}',[
            f'execute if data storage hh:basement {name}_open run return run function hh:basement/close/{name}',
            f'fill {a} {b} minecraft:air replace minecraft:iron_bars',f'data merge storage hh:basement {{{name}_open:1b}}'])
        write(f'basement/close/{name}',[
            f'fill {a} {b} minecraft:iron_bars[{axis}] replace minecraft:air',f'data remove storage hh:basement {name}_open'])
        controls.extend([f'execute if block {p} minecraft:lever[powered=true] unless data storage hh:basement {name}_open run function hh:basement/switch/{name}',
           f'execute if block {p} minecraft:lever[powered=false] if data storage hh:basement {name}_open run function hh:basement/close/{name}'])
    controls.extend([
       'execute if block 102 47 22 minecraft:stone_button[powered=true] unless data storage hh:basement generator_on run function hh:basement/generator',
       'execute if entity @e[type=minecraft:interaction,tag=hh_generator_button,nbt={interaction:{}}] unless data storage hh:basement generator_on run function hh:basement/generator',
       'execute as @e[type=minecraft:interaction,tag=hh_generator_button,nbt={interaction:{}}] run data remove entity @s interaction'])
    controls.append('execute if data storage hh:basement generator_on unless data storage hh:basement exit_open if block 15 46 43 minecraft:stone_button[powered=true] run function hh:basement/exit_gate')
    write('basement/generator',[
        'data merge storage hh:basement {generator_on:1b}',
        'setblock 15 45 43 minecraft:lime_concrete',
        'data merge entity @e[type=minecraft:block_display,tag=hh_generator_light,limit=1] {block_state:{Name:"minecraft:lime_concrete"}}',
        'playsound minecraft:block.note_block.pling block @a[distance=..96] 102 47 22 1 0.8'])
    write('basement/exit_gate',['fill 14 45 35 14 47 37 minecraft:air replace minecraft:iron_bars','data merge storage hh:basement {exit_open:1b}'])
    write('basement/control',controls)
    write('basement/start',['data merge storage hh:basement {started:1b}','forceload add 0 0 111 79','schedule function hh:basement/build 3s replace'])
    write('basement/build',['execute in hh:basement run function hh:basement/place'])
    write('basement/place',[*places,
        'summon minecraft:interaction 102.16 47.12 22.5 {Tags:["hh_generator_button"],width:0.72f,height:0.70f,response:1b}',
        'summon minecraft:block_display 102.03 47.68 22.32 {Tags:["hh_generator_light","hh_seen"],block_state:{Name:"minecraft:red_concrete"},transformation:{translation:[0f,0f,0f],scale:[0.24f,0.17f,0.06f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}',
        'data merge storage hh:basement {ready:1b}','forceload remove 0 0 111 79'])
    write('basement/load_player',[
        'scoreboard players set @s hh_loading 44','title @s times 0 50 0','title @s title {"text":"Загрузка…","color":"white"}',
        'effect give @s minecraft:blindness 3 0 true','spawnpoint @s 104 52 38 0','tp @s 107.5 50 67.5 0 0',
        'execute unless entity @s[tag=hh_basement_kit] run function hh:basement/kit'])
    write('basement/kit',[
        '''give @s minecraft:carrot_on_a_stick[minecraft:custom_data={hh_throw:1b,hh_crate:1b},minecraft:item_model="hh:box",minecraft:item_name='{"text":"Коробка"}',minecraft:unbreakable={}] 3''',
        'tag @s add hh_basement_kit'])
    write('basement/arrival',[
        'summon minecraft:item_display 12.5 45 39.5 {Tags:["hh_finale_body"],teleport_duration:2,item:{id:"minecraft:paper",count:1,components:{"minecraft:item_model":"hh:neighbor_run_a"}},transformation:{translation:[0f,0.5f,0f],scale:[1f,1f,1f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}',
        'data merge storage hh:basement {finale_started:1b}'])
    write('basement/chase',[
        'execute as @e[type=minecraft:item_display,tag=hh_finale_body] at @s if entity @p[gamemode=adventure,tag=!hh_basement_finished,distance=2.5..28] facing entity @p[gamemode=adventure,tag=!hh_basement_finished] feet rotated ~ 0 positioned ^ ^ ^0.22 if block ~ ~ ~ minecraft:air if block ~ ~1 ~ minecraft:air run tp @s ~ ~ ~ ~180 0'])
    write('basement/finish',[
        'tag @s add hh_basement_finished','tag @s add hh_finale_screen','spawnpoint @s 107 50 67 0','kill @e[tag=hh_finale_body]','kill @s'])
    write('basement/ending',[
        'tag @s remove hh_finale_screen','title @s times 10 160 0','title @s title {"text":"ACT 2 — COMING SOON","color":"white","bold":true}',
        'effect give @s minecraft:blindness 9 0 true'])
    write('basement/tick',[
        'execute in minecraft:overworld positioned -405.5 5 100.5 if entity @a[gamemode=adventure,distance=..12] unless data storage hh:basement started in hh:basement run function hh:basement/start',
        'execute in minecraft:overworld if data storage hh:basement ready if block -406 5 100 minecraft:dark_oak_door if block -405 4 100 minecraft:air unless block -405 3 100 minecraft:air run setblock -405 4 100 minecraft:stone_pressure_plate',
        'execute in minecraft:overworld if data storage hh:basement ready if block -406 5 100 minecraft:dark_oak_door if block -405 4 100 minecraft:stone_pressure_plate[powered=true] as @a[gamemode=adventure,x=-405,y=4,z=100,dx=0,dy=1,dz=0,tag=!hh_basement_exit] in hh:basement run function hh:basement/load_player',
        'execute in hh:basement positioned 50 48 35 if entity @a[distance=..100] run function hh:basement/control',
        'execute in hh:basement positioned 107.5 50 67.5 as @a[distance=..200,scores={hh_loading=2..}] run tp @s ~ ~ ~ 0 0',
        'execute in hh:basement positioned 107.5 50 67.5 as @a[distance=..200,scores={hh_loading=1}] run tp @s 104.5 52 38.5 0 0',
        'execute in hh:basement positioned 104.5 52 38.5 run scoreboard players remove @a[distance=..200,scores={hh_loading=1..}] hh_loading 1',
        'execute in hh:basement positioned 104.5 52 38.5 as @a[distance=..1.2,scores={hh_loading=0,hn_sneak=1..}] run tag @s add hh_basement_exit',
        'execute in hh:basement positioned 104.5 52 38.5 as @a[distance=..1.2,tag=hh_basement_exit] in minecraft:overworld run tp @s -407.5 5 100.5 90 0',
        'execute in hh:basement positioned 12.5 45 43.5 if data storage hh:basement exit_open unless data storage hh:basement finale_started if entity @a[gamemode=adventure,x=11,y=45,z=43,dx=2,dy=2,dz=1] run function hh:basement/arrival',
        'execute in hh:basement if entity @e[tag=hh_finale_body] run function hh:basement/chase',
        'execute in hh:basement positioned 21.5 49 66.5 if data storage hh:basement exit_open as @a[gamemode=adventure,distance=..1.35,tag=!hh_basement_finished] run function hh:basement/finish',
        'execute in hh:basement positioned 107.5 50 67.5 as @a[tag=hh_finale_screen,distance=..2] run function hh:basement/ending',
        'execute in hh:basement positioned 50 48 35 run scoreboard players reset @a[distance=..160,scores={hn_sneak=1..}] hn_sneak',
        'execute in minecraft:overworld positioned -405.5 5 100.5 as @a[tag=hh_basement_exit,distance=3.1..] run tag @s remove hh_basement_exit'])
    return len(blocks),len(tiles)

def merge_resources(donor):
    base=ROOT/'HH-Neighbor-Resource-Pack.zip'
    out=ROOT/'HH-Act-1-Merged-Resource-Pack.zip'
    with ZipFile(donor) as archive:
        src=ZipFile(io.BytesIO(archive.read(next(n for n in archive.namelist() if n.startswith('resource_packs/') and n.endswith('.zip')))))
        with src,ZipFile(base) as old,ZipFile(out,'w',ZIP_DEFLATED) as pack:
            for n in old.namelist():pack.writestr(n,old.read(n))
            for n in src.namelist():
                if n.startswith('textures/blocks/') and n.endswith('.png'):
                    pack.writestr('assets/hh/textures/block/basement/'+n.rsplit('/',1)[1],src.read(n))
            for key,shell in (('breaker','iron_block'),('gate','wool_colored_yellow')):
                try:src.getinfo('textures/blocks/'+shell+'.png')
                except KeyError:shell='iron_block'
                tex=f'hh:block/basement/{shell}'
                def elem(lo,hi,texture):return {'from':lo,'to':hi,'faces':{f:{'texture':texture} for f in ('north','south','east','west','up','down')}}
                model={'textures':{'case':tex,'inner':'hh:block/basement/iron_block'},'elements':[
                   elem([0,0,7.2],[16,16,8.8],'#case'),elem([2,1,6],[14,15,7.2],'#inner'),
                   elem([0,0,5],[2,16,8.8],'#case'),elem([14,0,5],[16,16,8.8],'#case')]}
                # Yellow frame is explicit even if donor lacks a yellow-wool texture.
                if key=='gate':model['textures']['case']='minecraft:block/yellow_concrete'
                pack.writestr(f'assets/hh/models/item/basement_{key}.json',json.dumps(model))
                pack.writestr(f'assets/hh/items/basement_{key}.json',json.dumps({'model':{'type':'minecraft:model','model':f'hh:item/basement_{key}'}}))
