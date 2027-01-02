# Third-party notices

## ColPvP Colosseum arena data

`arena-colosseum.mcfunction` is a vanilla-Java block-data conversion of the circular arena in the Bedrock world `ColPvP-Christmas-Update-Bug-Fixes.mcworld`, supplied from this project's `main` branch. The arena crop is based on the source behavior pack's declared bounds (X 202..262, Z 0..60), centered at (232, 30), with a radius-33 circular footprint. This retains the complete outer colonnade, which reaches radius 32.45 blocks. Source Y -53..-34 is translated to Java Y 100..119. A bedrock-hard invisible safety floor is placed at Y=99 across the full 72-block world border, so no fall from the arena can reach the void. The source command block is intentionally omitted; no `coldecor` custom blocks occur in the selected arena region.

## Golden Head skin profile value

`src/main/resources/config.yml` contains the built-in `modern` head texture profile value from the rGoldenHeads project. Source: [ZeroArsen/rGoldenHeads — HeadSkins.java](https://github.com/ZeroArsen/rGoldenHeads/blob/main/src/main/java/dev/zerorsen/rgoldenheads/HeadSkins.java). The upstream repository identifies its license as GPL-3.0-only; a copy is included as `LICENSE`.

The Golden Head implementation in this plugin was written separately against Paper's item data-component API. No rGoldenHeads Java source or the ARR-licensed MCPvP Golden Heads plugin binary/source has been copied. The profile value is embedded in the item and renders without a resource pack.

## MCPvP behavior reference

The default effects follow the public MCPvP Golden Heads Modrinth description (Regeneration II, Absorption I; optional Speed). Its public description does not state default cooldown/effect durations, eating duration, or publish the head texture. Therefore this plugin labels the missing timing and skin defaults as implementation references in `config.yml`, not as confirmed MCPvP defaults.
