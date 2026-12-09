# Ely Tech Mechanics — `ely_tech_mechanics` 1.0.0

Three vanilla Java Edition technical mechanics for **Horizon 26.3**, written as a
Horizon **trait mod**: a native package the launcher links into the game it builds.

| Mechanic | Where you know it from | What it does here |
|---|---|---|
| **Carpet dupe** | a carpet on a slime/honey block pushed by a piston | the carpet is carried *and* dropped: one carpet becomes two |
| **TNT duper** | piston → dead coral fan → TNT | a primed TNT entity per push while the TNT **block** stays in the grid; the coral fan is the marker and the BUD |
| **Headless piston** | a blast that takes a piston head in the tick the piston retracts | the piston deletes whatever is in its head slot — **bedrock included** |

Single player and worlds opened to LAN/LAN host only; there is nothing
server-software-specific here. Everything runs where the world is simulated.

---

## 1. How it works (short version)

Horizon 26.3 ports vanilla's piston resolver faithfully, including the ordering
that makes these three bugs possible. So the mod does not *re-implement* the bugs:
it **recognises the moment** each one happens and supplies the part the engine does
not always produce.

### Carpet dupe

`PistonBaseBlock.moveBlocks` writes a `moving_piston` for every pushed block
(copying its state first) and *then* deletes the pushed blocks' old positions. A
carpet riding a slime block is in the push list, but the slime it stood on leaves
its old position in the same instant — so the carpet's own `updateShape` sees air
under it and pops. Vanilla therefore ends up with a moving-piston carrying carpet
**and** a popped carpet.

* `Hooks::piston_move` sees the resolved push list; every carpet on a slime/honey
  block is queued.
* `Hooks::level_tick_post` reads each queued position back: carpet still there →
  nothing to do; gone → **one `minecraft:item` entity of that carpet** is summoned
  (`PickupDelay: 10`, `Age: 0`, a small upward motion — vanilla's
  `Block.popResource` shape).

### TNT duper

A dead coral fan has `PushReaction.DESTROY`, so `PistonStructureResolver` puts it
in `toDestroy`. `moveBlocks` destroys it with a `Level.setBlock` *inside* the push,
which is a neighbour update the TNT behind it never asked for — a BUD. `TntBlock`
primes (an entity), and the TNT *block* still goes through steps 2–3 and is moved,
not consumed.

* `Hooks::piston_move`: a pushed `minecraft:tnt` with a dead fan on its back face
  is recorded as a duper, and the fan is put on file (colour and `facing`).
* `Hooks::entity_join_level`: the primed `minecraft:tnt` entity the engine makes
  marks the duper as paid.
* `Hooks::level_tick_post`: if the block travelled and the entity exists, nothing is
  written. If the engine stopped halfway, the mod **completes** it: it puts the TNT
  block back one step along the push and/or summons the entity with vanilla's
  default 80-tick fuse.
* The same pass **re-arms** the marker: once the piston is retracted and the fan's
  slot is air, the fan is placed again — so a duper armed once keeps cycling
  without a hopper feeding the popped fan back.

### Headless piston

`PistonBaseBlock.triggerEvent(a = 1|2)` retracts: it ends with
`level.removeBlock(pos.relative(direction), false)`, which removes **whatever** is in
the head's slot. If a blast destroyed the head in the same tick, the base is still
`extended = true` with no head — a *headless piston* — and the retraction eats the
block a player placed in front of it.

* `Hooks::explosion_detonate`: every `minecraft:piston_head` in a blast's break list
  is remembered with the base behind it (`head - facing`) and the blast's tick.
* `Hooks::block_changed`: when that head goes away within one tick, the base is
  queued.
* `Hooks::level_tick_post`: the mod runs vanilla's own final step — deletes the
  block in the head's slot (no drops, exactly like `removeBlock(false)`) and leaves
  the base `extended = false` — so the race does not need frame-perfect timing.

---

## 2. Install

Horizon builds native mods with **its own Rust toolchain and its own copy of the
sources**, so you do not install Rust yourself.

### 2.1 Prerequisites (Linux)

```bash
sudo apt install build-essential pkg-config libasound2-dev libudev-dev
```

(Windows: install the MinGW toolchain the launcher asks for. macOS: the Xcode
command line tools.)

### 2.2 Put the bundle where the launcher looks

The launcher reads `horizon-native-mods/` beside its own instance folder:

```bash
git clone <this repository> /tmp/ely-tech
mkdir -p ~/.local/share/horizon/horizon-native-mods      # Linux path; use the
                                                          # folder the launcher shows
cp -r /tmp/ely-tech/horizon-mods/ely_tech_mechanics \
      ~/.local/share/horizon/horizon-native-mods/
```

The folder must contain `horizon-mixin.toml` and the `engine/` package.

### 2.3 Build it

```bash
horizon-launcher native-build ~/.local/share/horizon/horizon-native-mods/ely_tech_mechanics \
  --trust-native-code
```

Add `--update` to rebuild on the newest installed Horizon, and `--instance NAME` to
build for another instance. The launcher:

1. reads `horizon-mixin.toml` (`[mod]`, `[compatibility]`, `[api] path = "engine"`),
2. stages Horizon at the pinned revision,
3. copies `engine/` into the staged workspace as `native-api/ely_tech_mechanics`,
4. rewrites the package's `horizon-client` dependency to the staged crate,
5. generates and builds a game executable that calls `hooks()`,
6. installs it as a new version (`native-<revision>-<hash>`).

The first build compiles all of Horizon: expect 20–60 minutes on a fast machine and
several GB of disk.

### 2.4 Turn it on

Options ▸ Mods ▸ **Ely Tech Mechanics**. A native mod is off by default; the first
install also shows the launcher's trust notice, and every build waits behind a red
warning because native mods run with full code access.

---

## 3. In game

```
/elytech status            carpets on, tnt on, headless on
/elytech off               behave exactly like vanilla
/elytech on
/elytech carpets off       one mechanic at a time
/elytech tnt on
/elytech headless on
/elytech hud               a small line at the top left
```

Settings persist through the launcher's settings file (`Host::set_setting`).

### Building the machines

**Carpet dupe.** A slime block with a carpet on top, a sticky piston pulling the
slime sideways, and the carpet pops into an item while the moving piston carries it
away. Without the mod you get the carpet once (and the pop is timing-dependent);
with it you get the moving carpet and the item, every push.

**TNT duper.** `piston → dead coral fan → tnt`, piston powered by an observer clock
or a lever. Every push primes one TNT and leaves the TNT block in place.

**Headless piston.** A piston aimed at bedrock, a piston head in front of it, and a
blast (TNT, a crystal, a creeper) that destroys the head in the tick the piston
retracts. The mod finishes the retraction, and the bedrock in the head's slot goes.
Sticky pistons work too — vanilla's `a == 1` path is the same for both.

### What it will not do

* It does not touch blocks in unloaded chunks (`Host::summon`/`edit_blocks` refuse
  them, and a duper whose chunk is gone has nothing to dupe).
* It does not change any block's shape, hardness or loot table.
* It does not run on a client of a remote server: only the authoritative server
  ticks a world, and every hook here is a server hook.

---

## 4. What is in the box

```
horizon-mixin.toml          the bundle manifest ([mod], [compatibility], [api])
engine/Cargo.toml           the trait package
engine/src/lib.rs           hooks(), the Hooks impl, /elytech, the HUD line
engine/src/support.rs       settings, dimensions, block reads/writes, the learnt
                            BlockStateId table, the tick budget
engine/src/carpets.rs       mechanic 1
engine/src/tnt.rs           mechanic 2
engine/src/coral.rs         mechanic 2's marker bookkeeping
engine/src/headless.rs      mechanic 3
docs/                       this file and BUILD.md
```

### A note on the API surface this is written against

A trait mod gets `horizon_client::mod_api::Host`, which works in **block names**,
plus the level hosts, which work in **`BlockStateId`s**. There is no conversion
between the two in the trait API (`BlockRegistry` is not re-exported), so the mod
*learns* the ids it needs: a level hook queues the id it saw at a position, and the
next `Host`-bearing hook reads the name back and binds it. Ids are process-wide, so
one table serves every world. Hints (`support::Hint`) cover the handful of cases
where the block is already gone by the time it can be read — a fan a push destroyed,
air a carpet became.

---

## 5. Licence

MIT. Vanilla mechanics described here are Mojang's; the code is original.
