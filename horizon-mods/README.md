# Horizon native mods — Ely Tech Mechanics

`ely_tech_mechanics/` — a Horizon 26.3 **trait mod** (native `.hnmod` bundle) that
restores three vanilla Java Edition technical mechanics for single player and LAN:

1. **Carpet dupe** — a carpet on a slime/honey block pushed by a piston is carried
   *and* dropped.
2. **TNT duper** — piston → dead coral fan → TNT: one primed TNT per push, the TNT
   block stays in the grid; the dead fan is both the marker and the BUD trigger.
3. **Headless piston** — a blast that removes a piston head in the retraction tick
   leaves the piston deleting whatever is in its head slot, **bedrock included**.

* `ely_tech_mechanics-1.0.0.hnmod` — the packed bundle (installable, 40 KB).
* `ely_tech_mechanics/docs/BUILD.md` — step-by-step build instructions.
* `ely_tech_mechanics/docs/README.md` — how each mechanic is implemented.

## Build it

```bash
sudo apt install build-essential pkg-config libasound2-dev libudev-dev   # Linux
mkdir -p "$HOME/.local/share/horizon/horizon-native-mods"
cp -r horizon-mods/ely_tech_mechanics "$HOME/.local/share/horizon/horizon-native-mods/"
horizon-launcher native-build \
  "$HOME/.local/share/horizon/horizon-native-mods/ely_tech_mechanics" --trust-native-code
```

Then Options ▸ Mods ▸ *Ely Tech Mechanics*, and in game `/elytech status`.

## Honest status of this checkout

The source is complete and written against Horizon's real trait API (commit
`faf034f0b769d1967316fb52a381799413618c6a`: `Hooks` signatures, `Host` helpers,
`mod_api` re-exports, `BlockStateId`/`Compound`/`Tag` shapes, the piston resolver's
ordering, the vanilla command tree). **It has not been through `rustc` here**: this
sandbox has no Rust toolchain and no network path to `static.rust-lang.org` or
`crates.io`, so the compile step has to happen on a machine that can reach them —
`docs/BUILD.md` §A is the shortest route (the launcher brings its own toolchain and
its own copy of Horizon, so there is nothing else to install).
