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

## Get it running

Two compiled game executables (Horizon with this mod linked in) are in `bin/`:

| file | for |
|---|---|
| `bin/horizon-client-linux-x64.gz` (28 MB → 64 MB) | Linux x86-64, glibc 2.35+ (Ubuntu 22.04+) |
| `bin/horizon-client-windows-x64.exe.gz` (29 MB → 73 MB) | Windows 10/11 x64 |

```bash
gunzip -k bin/horizon-client-linux-x64.gz
horizon-launcher import-build ./horizon-client-linux-x64 --trust-unsigned
```

`docs/INSTALL.md` is the full walkthrough (2 minutes, including the Windows
commands and how to check the SHA-256s in `bin/SHA256SUMS.txt`). In game:
Options ▸ Mods ▸ *Ely Tech Mechanics*, and `/elytech status`.

* `ely_tech_mechanics/` — the source bundle (also packed as
  `ely_tech_mechanics-1.0.0.hnmod`).
* `ely_tech_mechanics/docs/BUILD.md` — build it yourself: the launcher's route, and CI.
* `ely_tech_mechanics/docs/README.md` — how each mechanic is implemented.

## How it was compiled

Not by hand and not on a developer's machine: `.github/workflows/build-native-mod.yml`
mirrors what `horizon-launcher native-build` does — fetch Horizon at the pinned
revision, `cargo fetch --locked`, stage `engine/` as
`crates/native-api/ely_tech_mechanics`, generate `crates/native-game` with
`main_with(vec![mod_0::hooks()])`, `cargo metadata` to fold the path packages into
`Cargo.lock`, then `cargo build --locked --release -p horizon-native-game`. It runs on
`ubuntu-22.04` (Rust 1.99.1, the launcher's version) and `windows-latest` with the
static CRT, and publishes each executable to a `ci-bin/…` branch plus a build log to
`ci-logs/…`. The source compiles clean: 5 dead-code warnings, nothing else.

Then the mod is really in: `strings horizon-client | grep elytech` shows the command
tree (`elytech carpets|tnt|headless|verbose <on:boolean>`) and the messages.

## Honest status

Compiled and present in the binaries. What has *not* happened is a play test in a
real world — this was assembled and compiled in a sandbox with no Minecraft install,
so the three mechanics were written and type-checked against Horizon's API but not
yet watched firing in game. `/elytech status` and `/elytech hud` are how to watch
them; if one does not fire, the counts say whether the mod saw the placement at all.

