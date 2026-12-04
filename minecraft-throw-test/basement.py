"""Port only WasArtX's Bedrock basement geometry and switch textures to Java."""
from collections import defaultdict
import gzip,io,json
from zipfile import ZipFile,ZIP_DEFLATED
from nbtlib import Int,List,Compound,File
from add_neighbor import ROOT,state,encoded

def xyz(x,y,z):return x+383,y+40,z+33

def convert(n,p):
    if n.endswith('_sign') or 'command_block' in n or n in ('frame','bed','light_block','redstone_wire','unpowered_repeater','unpowered_comparator','scaffolding'):return None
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
    gates=[((-361,6,-8),(-365,5,-6),(-363,7,-6),'breaker'),((-299,6,-18),(-303,5,-20),(-301,7,-20),'gate')]
    controls=[];decor=[]
    for source,lo,hi,name in gates:
        s=' '.join(map(str,xyz(*source)));a=' '.join(map(str,xyz(*lo)));b=' '.join(map(str,xyz(*hi)))
        controls.extend([f'execute if block {s} minecraft:lever[powered=true] unless data storage hh:basement {name}_on run fill {a} {b} minecraft:air replace minecraft:iron_bars',f'execute if block {s} minecraft:lever[powered=true] run data merge storage hh:basement {{{name}_on:1b}}',f'execute if block {s} minecraft:lever[powered=false] if data storage hh:basement {name}_on run fill {a} {b} minecraft:iron_bars[north=false,east=true,south=false,west=true] replace minecraft:air',f'execute if block {s} minecraft:lever[powered=false] run data remove storage hh:basement {name}_on'])
        x,y,z=xyz(*source);facing=0 if name=='breaker' else 180
        decor.append(f'summon minecraft:item_display {x+.5} {y+.5} {z+(.99 if name=="breaker" else .01)} {{Tags:["hh_basement_decor"],Rotation:[{facing}f,0f],item:{{id:"minecraft:paper",count:1,components:{{"minecraft:item_model":"hh:basement_{name}"}}}}}}')
    write('basement/control',controls)
    write('basement/start',['data merge storage hh:basement {started:1b}','forceload add 0 0 111 79','schedule function hh:basement/build 3s replace'])
    write('basement/build',['execute in hh:basement run function hh:basement/place'])
    write('basement/place',[*places,*decor,'data merge storage hh:basement {ready:1b}','forceload remove 0 0 111 79'])
    write('basement/tick',[
        'execute in minecraft:overworld positioned -405.5 5 100.5 if entity @a[gamemode=adventure,distance=..12] unless data storage hh:basement started in hh:basement run function hh:basement/start',
        'execute in minecraft:overworld if data storage hh:basement ready if block -406 5 100 minecraft:dark_oak_door as @a[gamemode=adventure,x=-405,y=4,z=100,dx=0,dy=1,dz=0,tag=!hh_basement_exit] in hh:basement run tp @s 104.5 52 38.5 0 0',
        'execute in hh:basement positioned 50 48 35 if entity @a[distance=..100] run function hh:basement/control',
        'execute in hh:basement positioned 104.5 52 38.5 as @a[distance=..1.2,scores={hn_sneak=1..}] run tag @s add hh_basement_exit',
        'execute in hh:basement positioned 104.5 52 38.5 as @a[distance=..1.2,tag=hh_basement_exit] in minecraft:overworld run tp @s -407.5 5 100.5 90 0',
        'execute in hh:basement positioned 50 48 35 run scoreboard players reset @a[distance=..160,scores={hn_sneak=1..}] hn_sneak',
        'execute in minecraft:overworld positioned -405.5 5 100.5 as @a[tag=hh_basement_exit] unless entity @s[distance=..3] run tag @s remove hh_basement_exit'])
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
