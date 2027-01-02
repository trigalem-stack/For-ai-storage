# Third-party notices

## Colosseum UHC Arena map data

The bundled `arena-colosseum.mcfunction` block layout is the `colosseum` arena generated from `tools/generate_maps.py` and the published `defaults/world/datapacks/practice/data/practice/function/maps/colosseum/blocks.mcfunction` in [aubergine-ux/Practice-Server-Template](https://github.com/aubergine-ux/Practice-Server-Template). The upstream coordinates and block instructions are retained as map data; this plugin applies them through Paper block APIs and adds two UHC spawn pads. The upstream project is MIT licensed.

MIT License

Copyright (c) 2026 Aubergine-UX

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## Golden Head skin profile value

`src/main/resources/config.yml` contains the built-in `modern` head texture profile value from the rGoldenHeads project. Source: [ZeroArsen/rGoldenHeads — HeadSkins.java](https://github.com/ZeroArsen/rGoldenHeads/blob/main/src/main/java/dev/zerorsen/rgoldenheads/HeadSkins.java). The upstream repository identifies its license as GPL-3.0-only; a copy is included as `LICENSE`.

The Golden Head implementation in this plugin was written separately against Paper's item data-component API. No rGoldenHeads Java source or the ARR-licensed MCPvP Golden Heads plugin binary/source has been copied. The profile value is embedded in the item and renders without a resource pack.

## MCPvP behavior reference

The default effects follow the public MCPvP Golden Heads Modrinth description (Regeneration II, Absorption I; optional Speed). Its public description does not state default cooldown/effect durations, eating duration, or publish the head texture. Therefore this plugin labels the missing timing and skin defaults as implementation references in `config.yml`, not as confirmed MCPvP defaults.
