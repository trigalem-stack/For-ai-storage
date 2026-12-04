"""Run game-engine smoke tests against a Java 21 vanilla Minecraft 1.21.4 jar.

Usage: python test_datapack_runtime.py /absolute/path/to/server.jar
The test starts a disposable copy of the world and never edits the release ZIP.
"""
import io
import os
from pathlib import Path
import queue
import re
import shutil
import subprocess
import sys
import tempfile
import threading
import time
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parent
WORLD = Path(os.environ.get('HH_TEST_WORLD',ROOT / 'HH-Act-1-Datapack-World.zip'))


def fixture(commands, tier):
    # A real flight display entering the center of a 2x3 glass panel from
    # two blocks away. Do not invoke the panel breaker directly.
    commands.extend([
        'kill @e[tag=hh_runtime_shot]',
        'fill -431 5 89 -431 7 90 minecraft:glass',
        'summon minecraft:block_display -433.25 6.5 89.5 {Tags:["hh_fly","hh_velocity","hh_model","hh_runtime_shot"]}',
    ])
    for name, value in {'speed': tier, 'x': -433250, 'y': 6500, 'z': 89500,
                        'vx': 250, 'vy': 0, 'vz': 0, 'rest': 0, 'spin': 0}.items():
        commands.append(f'scoreboard players set @e[tag=hh_runtime_shot] hh_{name} {value}')
    commands.extend(['function hh:crates/flight'] * 4)


def install_probe(pack):
    with ZipFile(pack) as z:basement='data/hh/dimension/basement.json' in z.namelist()
    test = ['function hh:crates', 'function hh:neighbor/bootstrap',
            'summon minecraft:marker -419.5 4 94.5 {Tags:["hn_runtime_observer"]}',
            'tp @e[type=minecraft:husk,tag=hn_neighbor,limit=1] -419.5 4 94.5',
            'scoreboard players set @e[type=minecraft:husk,tag=hn_neighbor] hn_stage 0']
    setup=test+['scoreboard players set #runtime hn_clock 0','schedule function hh:runtime_walk 1t']
    test = ['execute if entity @e[type=minecraft:husk,tag=hn_neighbor,scores={hn_stage=15,hn_pause=1..}] run say HH_PASS_PATROL_DISPLACEMENT',
             'data get entity @e[type=minecraft:husk,tag=hn_neighbor,limit=1] Pos',
             'scoreboard players get @e[type=minecraft:husk,tag=hn_neighbor,limit=1] hn_stage']
    test += ['execute at @e[type=minecraft:husk,tag=hn_neighbor,limit=1] run summon minecraft:marker ~1 ~ ~ {Tags:["hn_noise"]}',
             'function hh:neighbor',
             'execute if entity @e[type=minecraft:husk,tag=hn_neighbor,scores={hn_pause=0,hn_sleep_lock=1..}] run say HH_PASS_NOISE_WAKES']
    test += ['execute positioned -414 5 94 run function hh:neighbor/open_wood',
             'execute if block -414 5 94 minecraft:dark_oak_door[open=true] run say HH_PASS_OPEN_WOOD',
             'function hh:neighbor/doors',
             'execute if block -414 5 94 minecraft:dark_oak_door[open=false] run say HH_PASS_CLOSE_WOOD']
    fixture(test, 4)  # tier 3 has internal speed 4
    intact = ' '.join(f'if block -431 {y} {z} minecraft:glass' for y in range(5, 8) for z in (89, 90))
    test.append(f'execute {intact} run say HH_PASS_WEAK_SHOT_LEAVES_GLASS')
    fixture(test, 5)  # tier 4 has internal speed 5
    check = ' '.join(f'if block -431 {y} {z} minecraft:air' for y in range(5, 8) for z in (89, 90))
    test.append(f'execute {check} run say HH_PASS_FULL_PANEL')
    test += ['scoreboard players set @e[type=minecraft:interaction,tag=hh_door5] hh_tmp 1',
             'function hh:runtime_unlock',
             'execute if block -400 4 107 minecraft:dark_oak_door[half=lower] if block -400 5 107 minecraft:dark_oak_door[half=upper] run say HH_PASS_UNLOCK_DOOR']
    if basement:
        test += ['execute in hh:basement run summon minecraft:block_display 96.5 57 38.5 {Tags:["hh_fly","hh_velocity","hh_model","hh_btest"]}']
        for key,value in {'speed':5,'x':96500,'y':57000,'z':38500,'vx':250,'vy':0,'vz':0,'rest':0,'spin':0}.items():
            test.append(f'execute in hh:basement run scoreboard players set @e[tag=hh_btest] hh_{key} {value}')
        test += ['execute in hh:basement run function hh:crates/flight',
                 'execute in hh:basement positioned 96.5 57 38.5 if entity @e[tag=hh_btest,distance=0.8..2] run say HH_PASS_BASEMENT_THROW']
    if basement:
        test += ['execute in hh:basement if block 104 51 38 minecraft:exposed_cut_copper if block 22 46 25 minecraft:lever if block 102 47 22 minecraft:stone_button if block 14 45 36 minecraft:iron_bars if block 13 45 36 minecraft:birch_door if block 25 45 36 minecraft:air if block 13 44 57 minecraft:black_concrete if block 14 46 57 minecraft:black_concrete unless entity @e[type=minecraft:husk,distance=..300] run say HH_PASS_BASEMENT_GEOMETRY',
          'execute in hh:basement run setblock 22 46 25 minecraft:lever[face=wall,facing=north,powered=true]',
          'execute in hh:basement run function hh:basement/control',
          'execute in hh:basement if block 18 45 27 minecraft:air if block 20 47 27 minecraft:air run say HH_PASS_BASEMENT_GATE_OPEN',
          'execute in hh:basement run setblock 22 46 25 minecraft:lever[face=wall,facing=north,powered=false]',
          'execute in hh:basement run function hh:basement/control',
          'execute in hh:basement if block 18 45 27 minecraft:iron_bars if block 20 47 27 minecraft:iron_bars run say HH_PASS_BASEMENT_GATE_CLOSE',
          'execute in hh:basement run setblock 102 47 22 minecraft:stone_button[face=wall,facing=east,powered=true]',
          'execute in hh:basement run function hh:basement/control',
          'execute in hh:basement if data storage hh:basement generator_on if block 14 45 36 minecraft:iron_bars run say HH_PASS_GENERATOR_ARMS',
          'execute in hh:basement run setblock 15 46 43 minecraft:stone_button[face=floor,facing=west,powered=true]',
          'execute in hh:basement run function hh:basement/control',
          'execute in hh:basement if data storage hh:basement generator_on if block 14 45 35 minecraft:air if block 14 47 37 minecraft:air run say HH_PASS_BASEMENT_BREAKER']
    test.append('say HH_PROBE_COMPLETED')
    old = pack.read_bytes()
    with ZipFile(io.BytesIO(old)) as src, ZipFile(pack, 'w', ZIP_DEFLATED) as dst:
        for name in src.namelist():
            data = src.read(name)
            if name == 'data/minecraft/tags/function/tick.json':
                data = b'{"values":[]}'  # deterministic test ticks
            if '/neighbor/part_' in name and b'@a[gamemode=adventure,distance=..56]' in data:
                data=data.replace(b'@a[gamemode=adventure,distance=..56]',b'@e[type=minecraft:marker,tag=hn_runtime_observer,distance=..56]')
            if '/neighbor/part_' in name:
                data=data.replace(b'store result score @s hn_routine_roll run random value 1..100',b'run scoreboard players set @s hn_routine_roll 1')
            if basement and name=='data/hh/function/basement/place.mcfunction':
                data=data.replace(b'forceload remove 0 0 111 79\n',b'')
            dst.writestr(name, data)
        unlock=[line for name in src.namelist() if '/crates/input/' in name
                for line in src.read(name).decode().splitlines()
                if 'tag=hh_door5,scores={hh_tmp=1}' in line and 'run place template hh:door/' in line]
        assert len(unlock)==8
        dst.writestr('data/hh/function/runtime_unlock.mcfunction','\n'.join(unlock)+'\n')
        if basement:setup.insert(0,'execute in hh:basement run function hh:basement/start')
        dst.writestr('data/hh/function/runtime_probe.mcfunction', '\n'.join(setup) + '\n')
        dst.writestr('data/hh/function/runtime_walk.mcfunction', '\n'.join([
          'function hh:neighbor', 'scoreboard players add #runtime hn_clock 1',
          'execute if score #runtime hn_clock matches ..209 run schedule function hh:runtime_walk 1t',
          'execute if score #runtime hn_clock matches 210 run function hh:runtime_finish',
        ])+'\n')
        dst.writestr('data/hh/function/runtime_finish.mcfunction', '\n'.join(test) + '\n')


def run(jar):
    java = shutil.which('java')
    if not java:
        raise SystemExit('A Java 21 runtime is required (java not found).')
    if not jar.is_file():
        raise SystemExit('Supply an existing vanilla 1.21.4 server.jar.')
    if os.environ.get('HH_ACCEPT_MINECRAFT_EULA') != '1':
        raise SystemExit('Set HH_ACCEPT_MINECRAFT_EULA=1 only if you accept the Minecraft EULA.')
    with tempfile.TemporaryDirectory(prefix='hh-test-') as work:
        work = Path(work)
        with ZipFile(WORLD) as world:
            folder = world.namelist()[0].split('/')[0]
            world.extractall(work)
        install_probe(work / folder / 'datapacks/hh-act1.zip')
        basement='Basement Edition' in folder
        (work / 'eula.txt').write_text('eula=true\n')
        (work / 'server.properties').write_text(f'level-name={folder}\nserver-ip=127.0.0.1\nserver-port=0\nview-distance=3\nsimulation-distance=3\n')
        proc = subprocess.Popen([java, '-Xmx2G', '-jar', str(jar), 'nogui'], cwd=work, text=True,
                                stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        logs = queue.Queue()
        threading.Thread(target=lambda: [logs.put(line.rstrip()) for line in proc.stdout], daemon=True).start()
        passes = set()
        errors = []
        try:
            deadline = time.monotonic() + 180
            while time.monotonic() < deadline and proc.poll() is None:
                try:
                    line = logs.get(timeout=1)
                except queue.Empty:
                    continue
                if 'IllegalArgumentException' in line or re.search(r'failed to load function|couldn.t parse (?:data|function)|unknown function', line, re.I):
                    errors.append(line)
                if 'Done (' in line:
                    proc.stdin.write('forceload add -448 80 -400 111\nschedule function hh:runtime_probe 3s\n')
                    proc.stdin.flush()
                if 'entity data:' in line or ' has ' in line and 'hn_stage' in line: print(line)
                if 'HH_PASS_' in line:
                    passes.add(line.split('HH_PASS_', 1)[1].strip())
                if 'HH_PROBE_COMPLETED' in line:
                    break
            expected = {'PATROL_DISPLACEMENT', 'WEAK_SHOT_LEAVES_GLASS', 'FULL_PANEL', 'NOISE_WAKES', 'UNLOCK_DOOR', 'OPEN_WOOD', 'CLOSE_WOOD'}
            if basement:expected.update(('BASEMENT_GEOMETRY','BASEMENT_GATE_OPEN','BASEMENT_GATE_CLOSE','BASEMENT_BREAKER','BASEMENT_THROW','GENERATOR_ARMS'))
            if errors or passes != expected:
                raise SystemExit(f'FAIL: checks missing {sorted(expected-passes)}\n' + '\n'.join(errors))
            if basement: print('PASS: basement geometry, no Neighbor, generator and both yellow gate positions.')
            print('PASS: real engine loaded the functions; patrol reached sleep and woke on noise; weak throw preserved glass, strong throw broke all six blocks.')
        finally:
            if proc.poll() is None:
                proc.stdin.write('stop\n');proc.stdin.flush()
                try:
                    proc.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    proc.kill();proc.wait()


if __name__ == '__main__':
    run(Path(sys.argv[1]).resolve())
