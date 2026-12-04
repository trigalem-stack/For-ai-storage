"""Migrate the exact arranged 1.21.4 save to a command-block-free world."""
import gzip,io,json,struct,sys,zlib,re
from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
from nbtlib import File,Compound,List,LongArray,String,Int
from add_neighbor import ROOT,decode_records,encoded,state,cheap_idle_physics
from neighbor_commands import build_commands,CLOSETS,route

DIR={'north':(0,0,-1),'south':(0,0,1),'east':(1,0,0),'west':(-1,0,0),'up':(0,1,0),'down':(0,-1,0)}
BLOCKS={f'minecraft:{x}command_block' for x in ('','chain_','repeating_')}

def migrate_region(data,chain,glass=None):
    head=bytearray(data[:8192]);head[:4096]=bytes(4096);out=bytearray()
    for slot,blob in decode_records(data):
        raw=zlib.decompress(blob)
        if glass is not None and b'glass' in raw:
            scan_glass(File.parse(io.BytesIO(raw)),glass)
        if b'command_block' in raw or b'_sign' in raw:
            f=File.parse(io.BytesIO(raw)); changed=False
            x=int(f['xPos'])*16;z=int(f['zPos'])*16
            tiles={tuple(int(t[a]) for a in 'xyz'):t for t in f.get('block_entities',[]) if str(t.get('id'))=='minecraft:command_block'}
            for sec in f['sections']:
                bs=sec.get('block_states',{}); pal=list(bs.get('palette',[]))
                remove={j for j,b in enumerate(pal) if str(b['Name']) in BLOCKS or str(b['Name']).endswith('_sign')}
                if not remove:continue
                changed=True; y=int(sec['Y'])*16;words=bs.get('data',[])
                bits=max(4,(len(pal)-1).bit_length());per=64//bits
                vals=[(int(words[j//per])>>(bits*(j%per)))&((1<<bits)-1) if len(words) else 0 for j in range(4096)]
                kept=[v for j,v in enumerate(pal) if j not in remove];air=state('air')
                if air not in kept:kept.append(air)
                remap={j:kept.index(air if j in remove else v) for j,v in enumerate(pal)}
                for j,v in enumerate(vals):
                    if v not in remove:continue
                    p=(x+j%16,y+j//256,z+j//16%16);t=tiles.get(p)
                    if t is not None:
                        chain[p]=(str(pal[v]['Name']),str(pal[v]['Properties']['facing']),str(t['Command']),str(pal[v]['Properties']['conditional']))
                bs['palette']=List[Compound](kept)
                if len(kept)==1:bs.pop('data',None)
                else:
                    bits=max(4,(len(kept)-1).bit_length());per=64//bits
                    packed=[sum(remap[v]<<(j*bits) for j,v in enumerate(vals[k:k+per])) for k in range(0,4096,per)]
                    bs['data']=LongArray([v if v<2**63 else v-2**64 for v in packed])
            if changed:
                f['block_entities']=List[Compound]([t for t in f.get('block_entities',[]) if str(t.get('id'))!='minecraft:command_block'])
                f['block_ticks']=List[Compound]([t for t in f.get('block_ticks',[]) if str(t.get('i')) not in BLOCKS])
                blob=zlib.compress(encoded(f))
        packet=struct.pack('>IB',len(blob)+1,2)+blob;n=(len(packet)+4095)//4096
        head[slot*4:slot*4+4]=(2+len(out)//4096).to_bytes(3,'big')+bytes([n]);out.extend(packet.ljust(n*4096,b'\0'))
    return head+out

def scan_glass(chunk,out):
    if 'xPos' not in chunk:return
    cx,cz=int(chunk['xPos']),int(chunk['zPos'])
    if cx not in range(-27,-24) or cz not in range(5,8):return
    for sec in chunk['sections']:
        y=int(sec['Y'])*16
        if not 0<=y<=16:continue
        b=sec.get('block_states',{});pal=b.get('palette',[])
        glass={i:str(p['Name']) for i,p in enumerate(pal) if str(p['Name']).endswith(('glass','glass_pane'))}
        if not glass:continue
        nums=b.get('data',[]);bits=max(4,(len(pal)-1).bit_length());per=64//bits
        for j in range(4096):
            i=(int(nums[j//per])>>(j%per*bits))&((1<<bits)-1) if len(nums) else 0
            x,z=cx*16+(j%16),cz*16+((j//16)%16)
            if i in glass and -432<=x<=-399 and 84<=z<=112:
                st=pal[i]; props=st.get('Properties',{});out[(x,y+j//256,z)]=glass[i]+('['+','.join(f'{k}={v}' for k,v in sorted(props.items()))+']' if props else '')


def order(chain):
    starts=[p for p,v in chain.items() if v[0]=='minecraft:repeating_command_block']; assert len(starts)==1,starts
    start=p=starts[0]; cmds=[]; seen=set()
    while p in chain and p not in seen:
        seen.add(p); _,f,cmd,conditional=chain[p];assert conditional=='false',p
        if cmd and 'forceload add' not in cmd:
            if 'run summon minecraft:marker ~ ~ ~ {Tags:["hh_anchor"]}' in cmd:
                cmd='execute positioned '+' '.join(str(a+.5) for a in p)+' '+cmd[8:]
            cmds.append(cmd)
        p=tuple(a+b for a,b in zip(p,DIR[f]))
    assert len(seen)==len(chain),(len(seen),len(chain))
    return start,cmds

def cabinet_cmds():
    # Closed wooden furniture facade with a back, two side walls, a top,
    # and handles. Display geometry leaves the original collision map alone.
    for n,((x,y,z),(_,dz)) in enumerate(CLOSETS,1):
        front=.82 if dz==1 else .08
        parts=[(.02,0,.04,.10,1.98,.92,'dark_oak_planks'),(.88,0,.04,.10,1.98,.92,'dark_oak_planks'),
          (.11,0,.04 if dz==1 else .86,.78,1.98,.10,'dark_oak_planks'),(.01,1.96,.02,.98,.12,.96,'dark_oak_planks'),
          (.12,.04,front,.37,1.90,.10,'spruce_planks'),(.51,.04,front,.37,1.90,.10,'spruce_planks'),
          (.41,.89,front+(.11 if dz==1 else -.05),.055,.19,.045,'polished_blackstone'),(.535,.89,front+(.11 if dz==1 else -.05),.055,.19,.045,'polished_blackstone')]
        for a,b,c,sx,sy,sz,mat in parts:
            yield f'summon block_display {x} {y} {z} {{Tags:["hh_seen","hn_cabinet","hn_cabinet{n}"],block_state:{{Name:"minecraft:{mat}"}},transformation:{{translation:[{a}f,{b}f,{c}f],scale:[{sx}f,{sy}f,{sz}f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}}}'

def functions(pack,start,crates,glass,*,basement=False):
    def write(name,lines):pack.writestr(f'data/hh/function/{name}.mcfunction','\n'.join(lines)+'\n')
    def groups(name,cmds):
        # A whole inactive group is skipped, not hundreds of separate checks.
        out=[];guard=None;group=[];count=0
        def flush():
            nonlocal count
            if not group:return
            if guard:
                key=f'{name}/batch_{count}';count+=1;write(key,group);out.append(f'execute {guard} run function hh:{key}')
            else:out.extend(group)
            group.clear()
        for cmd in cmds:
            m=re.match(r'execute (if score #(?:mag|flight) hh_tmp matches 1\.\.|if score #ray hn_phase matches 1|if score #moving hn_phase matches 1) (.*)',cmd)
            g=m[1] if m else None
            if g!=guard:flush();guard=g
            group.append((m[2][4:] if m[2].startswith('run ') else 'execute '+m[2]) if m else cmd)
        flush();write(name,out)
    def split(name,cmds,size=24):
        parts=[]
        for i in range(0,len(cmds),size):
            key=f'{name}/part_{i//size}'
            write(key,cmds[i:i+size]);parts.append(f'function hh:{key}')
        return parts
    write('crates/launch',[
      'summon minecraft:block_display ~ ~ ~ {Tags:["hh_aim_new"]}',
      'execute if score @s hh_charge matches 7..12 store result score @s hh_noise_roll run random value 1..100',
      'execute if score @s hh_charge matches 7..9 if score @s hh_noise_roll matches 1..35 run summon minecraft:marker ~ ~-1 ~ {Tags:["hn_noise","hn_weak_noise"]}',
      'execute if score @s hh_charge matches 10..12 if score @s hh_noise_roll matches 1..65 run summon minecraft:marker ~ ~-1 ~ {Tags:["hn_noise","hn_weak_noise"]}',
      'execute if score @s hh_charge matches 13.. run summon minecraft:marker ~ ~-1 ~ {Tags:["hn_noise"]}',
      'execute rotated as @s run tp @e[type=minecraft:block_display,tag=hh_aim_new,distance=..0.1,limit=1,sort=nearest] ~ ~ ~ ~ ~',
      'tag @e[type=minecraft:block_display,tag=hh_aim_new,distance=..0.1,limit=1,sort=nearest] remove hh_aim_new',
    ])
    # Match complete single-plane panels around the actual impact cell.
    panel=[]
    for dx,dz in ((1,0),(0,1)):
      for col in range(2):
       for row in range(3):
        offsets=[((u-col)*dx,v-row,(u-col)*dz) for u in range(2) for v in range(3)]
        rel=lambda pt:' '.join(f'~{n}' if n else '~' for n in pt)
        check=' '.join(f'if block {rel(pt)} minecraft:glass' for pt in offsets)
        panel.append(f'execute {check} run function hh:windows/break_{len(panel)}')
        write(f'windows/break_{len(panel)-1}',[
          'particle minecraft:crit ~ ~ ~ 0.35 0.45 0.35 0.08 24 normal',
          'playsound minecraft:block.glass.break block @a[distance=..20] ~ ~ ~ 0.9 1',
          'summon minecraft:marker ~ ~-1 ~ {Tags:["hn_noise"]}',
          f'fill {rel(offsets[0])} {rel(offsets[-1])} minecraft:air replace minecraft:glass',
        ])
    write('windows/panel',panel)
    for face in ('north','south','east','west'):
      for hinge in ('left','right'):
        palette=[state('dark_oak_door',half=half,facing=face,hinge=hinge,open='true',powered='false') for half in ('lower','upper')]
        template=File({'DataVersion':Int(4189),'size':List[Int]([1,2,1]),'palette':List[Compound](palette),
                       'blocks':List[Compound]([Compound(pos=List[Int]([0,j,0]),state=Int(j)) for j in range(2)]),
                       'entities':List[Compound]([])})
        pack.writestr(f'data/hh/structure/door/{face}_{hinge}.nbt',gzip.compress(encoded(template)))
    original=[]
    for cmd in crates:
        if 'hh_fall' in cmd and ('FallDistance' in cmd or cmd.startswith('kill ')):continue
        if ' run setblock ' in cmd and 'minecraft:iron_door' in cmd and 'open=true,powered=true]' in cmd:
            pre,post=cmd.split(' run setblock ',1)
            if 'half=upper' in post:continue
            face,hinge=re.search(r'facing=(\w+),hinge=(\w+)',post).groups()
            cmd=pre+f' run place template hh:door/{face}_{hinge} ~ ~ ~'
        cmd=cmd.replace("glass.break blocks ","glass.break block ")
        if "hh_speed=2..4" in cmd and "x_rotation=-4..4" in cmd and cmd.endswith("~ -6"):continue
        cmd=cmd.replace('hh_gap=5..','hh_gap=8..').replace('hh_placed] hh_gap 5','hh_placed] hh_gap 8')
        cmd=cmd.replace('anchored eyes positioned ^ ^ ^ anchored feet summon minecraft:block_display run tp @s ~ ~ ~ ~ ~', 'anchored eyes positioned ^ ^ ^0.10 anchored feet run function hh:crates/launch') if 'hh_charge=' in cmd else cmd
        cmd=cmd.replace("hh_charge=1..26,hh_gap=0..3", "hh_charge=1..26,hh_gap=0..1")
        if cmd=='scoreboard players set @a[tag=hh_mag_user] hh_tmp 0':
            original+=['scoreboard players set #mag hh_tmp 0','execute if entity @a[tag=hh_mag_user] run scoreboard players set #mag hh_tmp 1',cmd];continue
        if ('summon minecraft:marker' in cmd and 'hh_window' in cmd) or 'tag=hh_glass]' in cmd or 'tag=hh_light_blue_stained_glass]' in cmd:continue
        if cmd.endswith('run tag @s add hh_blocked') and 'unless block ~ ~ ~ minecraft:air' in cmd:
            original.append(cmd)
            original.append('execute as @e[type=minecraft:block_display,tag=hh_fly,tag=!hh_wait,tag=!hh_vanish,tag=hh_blocked,scores={hh_speed=5..15}] at @s if block ~ ~ ~ minecraft:glass align xyz run function hh:windows/panel')
            continue
        if basement:
            # @a without a position predicate includes other dimensions.
            # Run the engine once per loaded dimension without double input.
            cmd=re.sub(r'@a(?:\[([^\]]*)\])?',lambda m:m[0] if 'distance=' in (m[1] or '') else '@a[distance=..1000000'+(','+m[1] if m[1] else '')+']',cmd)
            if 'run summon minecraft:marker' in cmd and 'hh_anchor' in cmd:
                cmd=cmd.replace('execute ', 'execute if dimension minecraft:overworld ',1)
        original.append(cheap_idle_physics(cmd) if 'hh_mag_user' in cmd else cmd)
    hn=[c for c in build_commands() if 'forceload add' not in c and 'store result score #flight' not in c]
    ordinary=[];close=[]
    for wood in ('oak','spruce','birch','jungle','acacia','dark_oak','mangrove','cherry','bamboo','crimson','warped','pale_oak'):
      for face in ('north','south','east','west'):
       for hinge in ('left','right'):
        block=f'minecraft:{wood}_door[half=lower,facing={face},hinge={hinge}'
        ordinary.append(f'execute if block ~ ~ ~ {block},open=false] run setblock ~ ~ ~ {block},open=true,powered=false]')
        close.append(f'execute if block ~ ~ ~ {block},open=true,powered=false] run setblock ~ ~ ~ {block},open=false,powered=false]')
    write('neighbor/open_wood',ordinary+[
        'execute if block ~ ~ ~ #minecraft:wooden_doors[half=lower,open=true,powered=false] align xyz positioned ~0.5 ~ ~0.5 unless entity @e[type=minecraft:marker,tag=hn_door_close,distance=..0.2] run summon minecraft:marker ~ ~ ~ {Tags:["hn_door_close"]}'])
    write('neighbor/close_wood',close+['kill @s'])
    write('neighbor/doors',[
        'execute as @e[type=minecraft:marker,tag=hn_door_close] at @s unless entity @e[type=minecraft:husk,tag=hn_neighbor,distance=..1.8] unless entity @a[distance=..1.2] run function hh:neighbor/close_wood'])

    i=next(i for i,c in enumerate(hn) if '#stage hn_stage = ' in c)
    hn.insert(i,'function hh:neighbor/doors')
    hn.insert(i,'execute as @e[type=minecraft:husk,tag=hn_neighbor,tag=!hn_asleep] at @s rotated ~ 0 positioned ^ ^ ^0.8 if block ~ ~ ~ #minecraft:wooden_doors[half=lower,open=false] run function hh:neighbor/open_wood')
    hn=[re.sub(r'run setblock -414 5 94 minecraft:dark_oak_door.*$', 'positioned -414 5 94 run function hh:neighbor/open_wood',c)
        if 'run setblock -414 5 94 minecraft:dark_oak_door' in c else c for c in hn]
    # No navigation marker or cached coordinates: dispatch the single
    # active waypoint and keep absolute destination in its own function.
    marker='@e[type=minecraft:marker,tag=hn_waypoint,limit=1]'
    motion=[c for c in hn if f'facing entity {marker} feet' in c]
    assert motion
    dispatch=[]
    for idx,(x,y,z) in enumerate(route):
        dst=f'{x+.5} {y} {z+.5}'
        steps=[f'execute positioned {dst} run tag @e[type=minecraft:husk,tag=hn_neighbor,distance=..0.30] add hn_advance']
        steps += [c.replace('execute if score #moving hn_phase matches 1 as ', 'execute as ',1).replace(f'facing entity {marker} feet',f'facing {dst}') for c in motion]
        write(f'neighbor/waypoint_{idx}',steps)
        dispatch.append(f'execute if score #stage hn_stage matches {idx} run function hh:neighbor/waypoint_{idx}')
    write('neighbor/patrol',dispatch)
    dispatch_i=next(i for i,c in enumerate(hn) if '#stage hn_stage = ' in c)
    hn.insert(dispatch_i+1,'execute if score #moving hn_phase matches 1 run function hh:neighbor/patrol')
    hn=[c for c in hn if marker not in c and 'hn_waypoint' not in c and '#dest hn_stage' not in c]
    # Repair the cabinet fixtures on first arrival, not while their chunks sleep.
    hn=[c for c in hn if 'run summon minecraft:interaction' not in c or 'hn_closet' not in c]
    clock_i=hn.index('scoreboard players add #clock hn_clock 1')
    bootstrap,hn=hn[:clock_i],hn[clock_i:]
    write('neighbor/bootstrap',bootstrap)
    cabinet_ticks=[]
    fixtures=list(cabinet_cmds())
    for n,((x,y,z),(dx,dz)) in enumerate(CLOSETS,1):
        fx,fz=x+.5+.63*dx,z+.5+.63*dz
        fixtures.append(f'summon interaction {fx:.2f} {y+.08} {fz:.2f} {{Tags:["hn_closet{n}"],width:0.7f,height:1.76f,response:1b}}')
    for n,((x,y,z),_) in enumerate(CLOSETS,1):
        kw=f'positioned {x} {y} {z} if loaded ~ ~ ~ unless entity @e[type=minecraft:interaction,tag=hn_closet{n},distance=..3]'
        selected=fixtures[(n-1)*8:n*8]+[fixtures[24+n-1]]
        write(f'closet/{n}',[f'kill @e[type=minecraft:block_display,tag=hn_cabinet{n},distance=..3]',*selected])
        cabinet_ticks.append(f'execute {kw} run function hh:closet/{n}')
    # Each subsystem loads independently: an invalid optional command cannot
    # prevent throws, cabinet setup, or the Neighbor from initializing.
    # Launch and housekeeping run unconditionally. Run the full simulation
    # directly if there is a live display, independent of fake-player scores.
    begin=next(i for i,c in enumerate(original) if c.startswith('scoreboard players add @e[type=minecraft:block_display,tag=hh_fly,tag=!hh_wait,tag=hh_vanish] hh_lock'))
    end=next(i for i,c in enumerate(original) if c=='kill @e[type=minecraft:marker,tag=hh_window]')+1
    assert begin<end
    write('crates/flight',split('crates/flight',original[begin:end],28))
    write('crates',split('crates/input',original[:begin],32)+[
        'execute if entity @e[type=minecraft:block_display,tag=hh_fly,tag=!hh_wait] run function hh:crates/flight'
        ]+split('crates/finish',original[end:],32))
    write('neighbor',split('neighbor',hn,24))
    write('closet/tick',cabinet_ticks)
    assert glass
    write('windows/restore',[f'execute if loaded {x} {y} {z} if block {x} {y} {z} minecraft:air run setblock {x} {y} {z} {block}' for (x,y,z),block in sorted(glass.items())])
    write('windows/death',['scoreboard players set @a[scores={hh_deaths=1..}] hh_deaths 0',
        'scoreboard players set #repair hh_deaths 120','function hh:windows/restore'])
    write('windows/tick',['execute if entity @a[scores={hh_deaths=1..}] run function hh:windows/death',
        'scoreboard players remove #repair hh_deaths 1','execute if score #repair hh_deaths matches 60 run function hh:windows/restore',
        'execute if score #repair hh_deaths matches 0 run function hh:windows/restore',
        'execute if score #repair hh_deaths matches ..-1 run scoreboard players set #repair hh_deaths -1'])
    write('utility/noise',[
       'scoreboard players add @e[type=minecraft:marker,tag=hn_noise] hh_noise_age 1',
       'kill @e[type=minecraft:marker,tag=hn_noise,scores={hh_noise_age=27..}]'])
    write('utility/fall',[
       'execute as @a[gamemode=adventure] store result score @s hh_height run data get entity @s Pos[1] 100',
       'execute as @a[gamemode=adventure,tag=!hh_airborne] run scoreboard players operation @s hh_peak = @s hh_height',
       'tag @a[gamemode=adventure,nbt={OnGround:0b}] add hh_airborne',
       'execute as @a[tag=hh_airborne] run scoreboard players operation @s hh_peak > @s hh_height',
       'execute as @a[tag=hh_airborne] run scoreboard players operation @s hh_drop = @s hh_peak',
       'execute as @a[tag=hh_airborne] run scoreboard players operation @s hh_drop -= @s hh_height',
       'kill @a[gamemode=adventure,tag=hh_airborne,nbt={OnGround:1b},scores={hh_drop=1000..}]',
       'tag @a[nbt={OnGround:1b}] remove hh_airborne'])
    climb=[]; neighbor_climb=[]
    for (x,y,z),block in sorted(glass.items()):
        if block!='minecraft:glass':continue
        for tx,tz,nx,nz in ((1,0,0,1),(0,1,1,0)):
            if not all(glass.get((x+i*tx,y+j,z+i*tz))=='minecraft:glass' for i in (0,1) for j in (0,1,2)):continue
            if glass.get((x,y-1,z))=='minecraft:glass':continue
            checks=' '.join(f'if block {x+i*tx} {y+j} {z+i*tz} minecraft:air' for i in (0,1) for j in (0,1,2))
            for i in (0,1):
              sx,sz=x+i*tx,z+i*tz
              for sign in (-1,1):
                ax,az=sx+sign*nx,sz+sign*nz
                # Player must jump beside the original panel and point toward it.
                yaw = ('90..140' if sign==1 else '-140..-40') if nx else ('135..180' if sign==1 else '-45..45')
                if nx and sign==1:yaw='40..140'
                directions=[yaw,'-180..-135'] if not nx and sign==1 else [yaw]
                src=f'x={ax},y={y-2},z={az},dx=0,dy=2,dz=0'
                bx,bz=sx-sign*nx,sz-sign*nz
                px,pz=min(bx,bx-sign*nx*2),min(bz,bz-sign*nz*2)
                target=f'@a[tag=hn_target,tag=hn_visible,x={px},y={y-2},z={pz},dx={2 if nx else 0},dy=3,dz={2 if nz else 0}]'
                neighbor_climb.append(f'execute as @e[type=minecraft:husk,tag=hn_neighbor,tag=hn_chase,scores={{hn_break=..0,hn_alert=..0,hn_stun=..0}},{src}] if entity {target} {checks} if block {bx} {y} {bz} minecraft:air if block {bx} {y+1} {bz} minecraft:air run tp @s {sx+.5} {y} {sz+.5}')
                for yaw in directions:climb.append(f'execute as @a[gamemode=adventure,tag=!hn_hidden,scores={{hh_jump=1..}},{src},y_rotation={yaw}] positioned {sx+.5} {y} {sz+.5} {checks} run tp @s ~ ~ ~')
    write('neighbor/climb',neighbor_climb)
    write('utility/climb',climb+['scoreboard players reset @a[scores={hh_jump=1..}] hh_jump'])
    if basement:
        from basement import write_basement
        print('Basement blocks and templates:',write_basement(pack,write))
    write('tick',[f'execute in minecraft:overworld positioned {start[0]+.5} {start[1]+.5} {start[2]+.5} run function hh:crates',
       'execute in minecraft:overworld run function hh:windows/tick',
       'execute in minecraft:overworld run function hh:utility/fall',
       'execute in minecraft:overworld positioned -421 0 99 as @a[gamemode=adventure,distance=..65,scores={hh_height=..-25}] run tp @s -448.5 4 93.5',
       'execute in minecraft:overworld run function hh:utility/noise',
       'execute in minecraft:overworld if entity @a[scores={hh_jump=1..}] run function hh:utility/climb',
       'execute in minecraft:overworld positioned -417 5 99 if entity @a[distance=..64] run function hh:closet/tick',
       'execute in minecraft:overworld positioned -417 5 99 if loaded -420 4 94 if entity @a[distance=..64] run function hh:neighbor/bootstrap',
       'execute in minecraft:overworld positioned -417 5 99 if loaded -420 4 94 if entity @a[distance=..64] run function hh:neighbor',
       'execute in minecraft:overworld if entity @a[tag=hn_visible,tag=hn_target] run function hh:neighbor/climb']+(['execute in hh:basement positioned 50 48 35 if entity @a[distance=..130] run function hh:crates','function hh:basement/tick'] if basement else []))
    write('load',['scoreboard objectives add hh_deaths deathCount','scoreboard objectives add hh_jump minecraft.custom:minecraft.jump',*[f'scoreboard objectives add {n} dummy' for n in ('hh_noise_age','hh_noise_roll','hh_height','hh_peak','hh_drop','hh_loading')],'execute in minecraft:overworld unless data storage hh:migration done run function hh:migrate'])
    write('migrate',['forceload remove -464 80 -369 127','data merge storage hh:migration {done:1b}'])
    for tag in ('load','tick'):pack.writestr(f'data/minecraft/tags/function/{tag}.json',json.dumps({'values':['hh:'+tag]}))
    pack.writestr('pack.mcmeta',json.dumps({'pack':{'pack_format':61,'description':'Act 1 | throwing, puzzles and Neighbor'}}))

def main(src,donor=None):
    name='Hello Neighbor Act 1 - Basement Edition' if donor else 'Hello Neighbor Act 1 - Datapack Edition';chain={};glass={}
    with ZipFile(src) as old,ZipFile(ROOT/('HH-Act-1-Basement-World.zip' if donor else 'HH-Act-1-Datapack-World.zip'),'w',ZIP_DEFLATED) as new:
        for n in old.namelist():
            if n.endswith('/'):continue
            rel=n.split('/',1)[1]
            if rel in ('session.lock','level.dat_old','resources.zip') or rel.startswith('datapacks/'):continue
            b=old.read(n)
            if '/region/' in n and rel.endswith('.mca'):b=migrate_region(b,chain,glass if rel=='region/r.-1.0.mca' else None)
            elif rel=='level.dat':
                f=File.parse(io.BytesIO(gzip.decompress(b)));d=f['Data'];assert int(d['DataVersion'])==4189
                d['LevelName']=String(name);p=d['DataPacks'];p['Enabled']=List[String](['vanilla','file/hh-act1.zip']);p['Disabled']=List[String]([])
                b=gzip.compress(encoded(f))
            new.writestr(f'{name}/{rel}',b)
        start,cmd=order(chain); print('Migrated',len(chain),'command blocks from',start)
        pack=io.BytesIO()
        with ZipFile(pack,'w',ZIP_DEFLATED) as p:functions(p,start,cmd,glass,basement=bool(donor))
        new.writestr(f'{name}/datapacks/hh-act1.zip',pack.getvalue())

    if donor:
        from basement import merge_resources
        merge_resources(donor)

if __name__=='__main__':main(Path(sys.argv[1]),Path(sys.argv[2]) if len(sys.argv)>2 else None)
