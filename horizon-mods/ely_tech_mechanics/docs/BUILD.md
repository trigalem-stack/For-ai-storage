# Building `ely_tech_mechanics` into a runnable mod

**Already built:** `horizon-mods/bin/` holds a Linux x86-64 and a Windows x64
executable with this mod linked in, and `docs/INSTALL.md` is how to install one.
This page is for rebuilding it — after changing the source, or for another machine.

There are two ways, and they produce the same game. **A** is the launcher's own
build, which is what almost everybody should do. **B** is the manual/CI route, for a
machine that has Rust (this repository's `GitHub Actions` workflow does exactly B).

---

## A. The launcher builds it (recommended)

The launcher ships its own Rust and its own pinned copy of Horizon, so nothing else
is needed but a C toolchain.

### A.1 System packages

Linux (Debian/Ubuntu):

```bash
sudo apt update
sudo apt install build-essential pkg-config libasound2-dev libudev-dev
```

Fedora:

```bash
sudo dnf install @development-tools pkgconf-pkg-config alsa-lib-devel systemd-devel
```

Windows: install the MinGW-w64 toolchain the launcher prompts for.
macOS: `xcode-select --install`.

Also needed: several GB of free disk (Horizon plus a full dependency tree) and a
64-bit machine; the build is single-threaded enough that 4 GB of RAM is plenty,
8 GB is comfortable.

### A.2 Put the bundle in the native mods folder

```bash
# anywhere you cloned this repository
BUNDLE=/path/to/For-ai-storage/horizon-mods/ely_tech_mechanics

# the folder the launcher uses (Options ▸ Mods ▸ Open mods folder shows it)
mkdir -p "$HOME/.local/share/horizon/horizon-native-mods"
cp -r "$BUNDLE" "$HOME/.local/share/horizon/horizon-native-mods/"
```

The copy must keep this shape:

```
ely_tech_mechanics/
├── horizon-mixin.toml
├── engine/
│   ├── Cargo.toml
│   └── src/{lib,support,carpets,tnt,coral,headless}.rs
└── docs/
```

`engine/target/` is ignored if it exists, so a stray `cargo build` in the package
does no harm.

### A.3 Build

```bash
horizon-launcher native-build \
  "$HOME/.local/share/horizon/horizon-native-mods/ely_tech_mechanics" \
  --trust-native-code
```

Useful flags:

| flag | effect |
|---|---|
| `--instance NAME` | build the version for that instance |
| `--update` | rebuild on the newest installed Horizon instead of the pinned one |
| `--profile dev` | `performance` (default), `dev` (debug info, slower game) or `release` |

What the launcher does, in order (from `launcher/src/native_mods.rs` and
`launcher/src/native_mods/api.rs`):

1. reads `horizon-mixin.toml`: `[mod] id/version`, `[compatibility] horizon_revision`,
   `[api] path = "engine"`;
2. downloads Horizon at the pinned revision — GitHub's archive of it. That
   revision is not published by `codeload.github.com/horizon-rust/horizon`; the
   mirror it does come from is `codeload.github.com/kkerneldev/Elyhorizon`, which is
   what `.github/workflows/build-native-mod.yml` uses;
3. copies `engine/` to `crates/../native-api/ely_tech_mechanics` in the stage and
   rewrites its `horizon-client` dependency to the staged path;
4. generates `crates/native-game`, whose `main` is
   `horizon_client::entry::main_with(vec![mod_0::hooks()])`;
5. builds that package — the whole of Horizon compiles on the first run;
6. installs the result as version `native-<7 hex>-<12 hex>`, installs the bundle as
   that version and leaves the game to be started as usual.

The first build takes 20–60 minutes. Later builds of this bundle reuse the compiled
dependencies (the launcher keys its cache on the mods and the revision).

### A.4 Enable it

Options ▸ Mods ▸ **Ely Tech Mechanics**. Native mods start off. The first launch
shows the trust notice; the launcher warns before every build because native code
runs unsandboxed.

---

## B. Build it yourself (CI, or a machine with Rust)

The launcher does exactly this, so the steps mirror it. Rust **1.99.1** is what the
launcher pins; the package uses `edition = "2024"`, so anything ≥ 1.85 works.

### B.1 Stage Horizon

```bash
REV=faf034f0b769d1967316fb52a381799413618c6a      # the pin in horizon-mixin.toml
mkdir -p /tmp/horizon
curl -fsSL "https://codeload.github.com/kkerneldev/Elyhorizon/tar.gz/$REV" \
  | tar -xz -C /tmp/horizon --strip-components=1
cd /tmp/horizon && cargo fetch --locked
```

`cargo fetch --locked` before anything is added or rewritten: the lock file is
Horizon's own at this point. On Windows use `cygpath -u "$TEMP"` for the folder, or
plain Windows paths for every tool that accepts them.

### B.2 Put the package in the workspace

```bash
cp -r /path/to/horizon-mods/ely_tech_mechanics/engine /tmp/horizon/crates/native-api/ely_tech_mechanics
```

Rewrite the dependency (the launcher does this automatically):

```toml
# /tmp/horizon/crates/native-api/ely_tech_mechanics/Cargo.toml
[dependencies]
horizon-client = { path = "../../horizon-client", default-features = false }
```

### B.3 Generate the entry point

`horizon-client`'s own `main` is `crates/horizon-client/src/main.rs`. The launcher
generates the equivalent with a mod list instead of an empty one. The shortest
version, as `crates/native-game/src/main.rs`:

```rust
#![forbid(unsafe_code)]

#[global_allocator]
static ALLOCATOR: horizon_threads::Allocator = horizon_threads::Allocator;

static MOD_API_LEVEL: [u8; horizon_mods::api_level::MARK.len()] = horizon_mods::api_level::MARK;

fn main() {
    std::hint::black_box(&MOD_API_LEVEL);
    let mods: horizon_client::mod_api::Mods = vec![ely_tech_mechanics::hooks()].into();
    horizon_client::mod_api::name_mods(&["ely_tech_mechanics"]);
    horizon_client::entry::main_with(mods);
}
```

with `crates/native-game/Cargo.toml`:

```toml
[package]
name = "horizon-native-game"
version = "0.1.0"
edition = "2024"

[dependencies]
horizon-client = { path = "../horizon-client" }
horizon-threads = { path = "../horizon-threads" }
horizon-mods = { path = "../horizon-mods" }
mod_0 = { path = "../native-api/ely_tech_mechanics", package = "ely-tech-mechanics" }

# It is built by horizon-client's build.rs, which is another package here, so that
# script's build dependencies have to be this package's. Windows only; without this
# the Windows build stops at `cannot find crate winresource`.
[target.'cfg(windows)'.build-dependencies]
winresource = "0.1"
```

and add both crates to the workspace members in `/tmp/horizon/Cargo.toml`:

```toml
members = [
    "crates/horizon-client",
    "crates/native-game",
    # … the rest
]
```

### B.4 Build

```bash
cd /tmp/horizon
cargo metadata --format-version 1 > /dev/null    # folds the two new path packages into Cargo.lock
cargo build --locked --release -p horizon-native-game
```

`--locked` matters: a native mod may only use crates already in Horizon's
`Cargo.lock`, which is the rule the launcher enforces too. The metadata call is how
the two new packages get into that lock file; skip it and `--locked` fails.

The program is `target/release/horizon-client` (`horizon-client.exe` on Windows).
On Windows, build with `RUSTFLAGS=-C target-feature=+crt-static` so it runs without
the Visual C++ redistributable, as Horizon's own builds do.

### B.5 Run

```bash
horizon-launcher import-build /tmp/horizon/target/release/horizon-client --trust-unsigned
```

That binary is Horizon with this mod linked in: the mod cannot be turned off by
deleting files, only by Options ▸ Mods or `/elytech off`. It needs a version folder's
game files, which `import-build` supplies from an installed release or Nightly.

### B.6 The same thing on CI

`.github/workflows/build-native-mod.yml` is this recipe, for `ubuntu-22.04` and
`windows-latest`, publishing `horizon-client-linux-x64.gz` and
`horizon-client-windows-x64.exe.gz` to the `ci-bin/…` branches (and as Actions
artifacts). Change the source, push, wait ~20 minutes.

---

## C. Packing a `.hnmod`

A `.hnmod` is a zip of the bundle folder (see `docs/api/mod-files.md` in Horizon):

```
horizon-mixin.toml       the [mod], [compatibility] and [api] tables
engine/**                only .rs/.toml; no target/
docs/**                  README/LICENSE/NOTICE allowed
```

```bash
cd /path/to/horizon-mods/ely_tech_mechanics
rm -rf engine/target
zip -r ../ely_tech_mechanics-1.0.0.hnmod horizon-mixin.toml engine docs \
  -x 'engine/target/*'
```

Install it with the launcher's mods page (or `horizon-launcher mods add-github
<repo-url> --trust-native-code`, which builds it from source on the spot).

Limits a `.hnmod` must respect: at most 512 entries and 64 MiB, no symlinks, and
only `.rs`/`.toml`/`data/` under the trait package.

---

## D. Checking the build without the game

The package is ordinary Rust, so its pure logic is testable:

```bash
cd engine
cargo test --no-run          # or: cargo check
```

`engine/` names its dependency as `../../../crates/horizon-client`, i.e. the path it
has once the launcher has staged it. To compile it standalone, point that path at a
Horizon checkout:

```bash
cd engine
cargo check --config \
  'patch.crates-io.horizon-client.path="/tmp/horizon/crates/horizon-client"'
```

---

## E. Troubleshooting

| symptom | cause | fix |
|---|---|---|
| `[api] path must be a folder in the bundle with Cargo.toml` | the folder was copied without `engine/` | copy the whole bundle |
| `missing horizon-client dependency` | `engine/Cargo.toml` was edited | it needs a `horizon-client` dependency; the launcher rewrites it |
| `error: failed to run custom build command` for `alsa-sys`/`libudev-sys` | Linux build deps missing | `sudo apt install libasound2-dev libudev-dev pkg-config` |
| `horizon_revision` mismatch | the bundle pins a revision the launcher no longer has | `--update`, or change `[compatibility] horizon_revision` in `horizon-mixin.toml` |
| the mod does not appear in Options ▸ Mods | it is in `horizon-mods/` (content mods) instead of `horizon-native-mods/` | move the folder |
| nothing happens in world | the mod is off in Options ▸ Mods, or `/elytech status` says off | `/elytech on` |
