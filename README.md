# For-ai-storage

Miscellaneous builds and mods. The thing that matters right now:

## Horizon native mod: Ely Tech Mechanics (compiled)

`horizon-mods/bin/` holds a ready-to-use Horizon game executable with the
`ely_tech_mechanics` mod (carpet dupe, TNT duper, headless piston that breaks
bedrock) compiled in:

| file | for |
|---|---|
| `horizon-mods/bin/horizon-client-linux-x64.gz` | Linux x86-64 (glibc 2.35+, Ubuntu 22.04+) |
| `horizon-mods/bin/horizon-client-windows-x64.exe.gz` | Windows 10/11 x64 |

```bash
gunzip -k horizon-mods/bin/horizon-client-linux-x64.gz
horizon-launcher import-build ./horizon-client-linux-x64 --trust-unsigned
```

Windows: unpack `.gz`, then
`horizon-launcher.exe import-build .\horizon-client-windows-x64.exe --trust-unsigned`.

Then Options ▸ Mods ▸ *Ely Tech Mechanics* and `/elytech status` in game.

* Full install walkthrough: [`horizon-mods/ely_tech_mechanics/docs/INSTALL.md`](horizon-mods/ely_tech_mechanics/docs/INSTALL.md)
* Source, mechanics, rebuild steps: [`horizon-mods/README.md`](horizon-mods/README.md),
  [`docs/BUILD.md`](horizon-mods/ely_tech_mechanics/docs/BUILD.md)
* Checksums: [`horizon-mods/bin/SHA256SUMS.txt`](horizon-mods/bin/SHA256SUMS.txt)
