# Getting `ely_tech_mechanics` running

**The build is done.** Both executables are in `horizon-mods/bin/`:

| file | for |
|---|---|
| `horizon-client-linux-x64.gz` | Linux x86-64 (glibc 2.35+, i.e. Ubuntu 22.04 and newer) |
| `horizon-client-windows-x64.exe.gz` | Windows 10/11 x64 (the C runtime is linked in) |

Each is Horizon (the game) at the pinned revision `faf034f0…` with this mod compiled
into it. They are gzip archives because they are 67 MB and 76 MB uncompressed;
`SHA256SUMS.txt` holds their checksums. Built and verified by
`.github/workflows/build-native-mod.yml` (run `48217978500`), which also keeps a copy
on the branches `ci-bin/ely_tech_mechanics-linux-x64` and
`ci-bin/ely_tech_mechanics-windows-x64`.

## Install it (2 minutes, needs the launcher)

1. Get the file for your machine and unzip it:

   ```bash
   # Linux
   gunzip -k horizon-client-linux-x64.gz && chmod +x horizon-client-linux-x64
   # Windows (PowerShell)
   #   .\horizon-client-windows-x64.exe.gz  →  Expand-Archive / 7-Zip
   ```

   Optionally check it: `sha256sum -c SHA256SUMS.txt` (`certutil -hashfile <file> SHA256`
   on Windows).

2. Install it as its own Horizon version. It needs an installed release or Nightly to
   take the game files from:

   ```bash
   horizon-launcher import-build ./horizon-client-linux-x64 --trust-unsigned
   # Windows: horizon-launcher.exe import-build .\horizon-client-windows-x64.exe --trust-unsigned
   horizon-launcher prepare --version imported-…      # only if it says "prepare it next"
   horizon-launcher play
   ```

   Or from the window: **Versions ▸ Import build…**, pick the file, then **Play**.

   `import-build` copies the program into the version folder of the installed
   release/Nightly you picked (a program alone cannot start: it needs a version's
   `research-lock.json`, preparer and prepared resources), so the result behaves like
   any other version: it starts from the launcher, keeps its own options and playing
   in it is unchanged. Nothing signed it — the Versions page says so, and updates
   never replace or remove it.

3. In game: **Options ▸ Mods ▸ Ely Tech Mechanics**. It ships turned on; native code
   runs unsandboxed, so the first launch shows a trust notice.

## Check that the mod is in

```
/elytech status      # each mechanic, its counts, the config
/elytech hud         # live counts over the hotbar
```

The command tree is `elytech carpets|tnt|headless|verbose <on:boolean>`, `status`,
`hud`, `reload`. Everything is on by default; `carpets`, `tnt` and `headless` switch
each mechanic.

## If you would rather build it yourself

`docs/BUILD.md` has both routes: **A**, the launcher builds the bundle for your own
machine (`horizon-launcher native-build`) — the one to use if you change the source;
and **B**, the CI route this repository uses.

## What this build is not

* It is not a `.hnmod` to drop into the launcher's native mods folder: that folder is
  a *source* bundle the launcher compiles. `ely_tech_mechanics-1.0.0.hnmod` is that
  source bundle, not a compiled mod; the compiled thing is a whole game executable,
  because Horizon's native mods are linked in at build time.
* It is not every platform: Linux x86-64 and Windows x64. An Apple Silicon or ARM
  machine is not covered (the launcher's own `native-build` is the route there).
