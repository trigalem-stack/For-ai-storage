# AstrumMC resource pack for Minecraft 1.21.11

Generated from `Astrummc.zip` with the plugin JARs included in this repository. The original assets and textures are preserved; the item-model selectors are aligned to the identifiers and legacy CustomModelData values read from the plugin classes.

## Plugin-to-resource mappings

| Plugin | Runtime item model / CustomModelData | Pack asset used |
| --- | --- | --- |
| DragonKatana | `astrum:battle_royale/dragon_katana` | `assets/astrum/items/battle_royale/dragon_katana.json` |
| EnderBow | `astrum:battle_royale/ender_bow` | `assets/astrum/items/battle_royale/ender_bow.json` |
| EmeraldSword | `NETHERITE_SWORD`, CustomModelData `5` by default | `civilization:item/tools/emerald_sword` (netherite sword selector threshold 5) |
| ExcaliburPlugin | `astrum:battle_royale/excalibur_sword` | `assets/astrum/items/battle_royale/excalibur_sword.json` |
| FossilSword | `astrum:battle_royale/fossil_sword` | `assets/astrum/items/battle_royale/fossil_sword.json` |
| KosaPlugin | `astrum:battle_royale/scythe_of_disaster` | `assets/astrum/items/battle_royale/scythe_of_disaster.json` |
| PoisonDagger | `astrum:battle_royale/poisoned_dagger` | `assets/astrum/items/battle_royale/poisoned_dagger.json` |
| PoseidonPlugin | `TRIDENT`, CustomModelData `9` by default | `civilization:item/tools/poseidon_trident/normal/default` (trident selector threshold 3; range dispatch covers 9) |
| PufferCannon | `astrum:battle_royale/pufferfish_cannon` | `assets/astrum/items/battle_royale/pufferfish_cannon.json` |
| SculkCrossbow | `CROSSBOW`, CustomModelData `5` by default | `civilization:item/cosmetics/models/sculk_blaster` (crossbow selector threshold 5) |
| ShadowBlade | `astrum:battle_royale/shadow_blade` | `assets/astrum/items/battle_royale/shadow_blade.json` |
| SkySwordPlugin | `astrum:battle_royale/cloud_sword` | `assets/astrum/items/battle_royale/cloud_sword.json` |
| UndeadStaff | `astrum:battle_royale/undead_staff` | `assets/astrum/items/battle_royale/undead_staff.json` |
| VillagerWand | `astrum:battle_royale/villager_wand` | `assets/astrum/items/battle_royale/villager_wand.json` |
| ArtemisBow | `astrum:battle_royale/artemis_bow` | `assets/astrum/items/battle_royale/artemis_bow.json` |
| MidasSword | `astrum:battle_royale/midas_sword` | `assets/astrum/items/battle_royale/midas_sword.json` |
| MjolnirPlugin | `astrum:battle_royale/mjolnir` | `assets/astrum/items/battle_royale/mjolnir.json` |
| StormBlade | `astrum:battle_royale/storm_blade` | `assets/astrum/items/battle_royale/storm_blade.json` |

`CustomCrafter` does not set an item-model key or CustomModelData in its JAR, so it has no weapon texture selector to add here. The pack already includes a separate non-plugin custom-model-data catalog; this update changes only EmeraldSword's CMD 5 mapping and SculkCrossbow's CMD 5 mapping, and leaves PoseidonPlugin's existing range mapping intact.

## Validation

- Pack metadata targets resource-pack format 75 and declares support for that exact format.
- All 2,726 JSON files parse.
- Every direct `astrum:battle_royale/...` item-model key listed above resolves to an item definition in the pack.
- EmeraldSword CMD 5 resolves to the emerald sword model; SculkCrossbow CMD 5 resolves to the sculk blaster model and texture; Poseidon CMD 9 resolves through the existing trident threshold 3.
- The resulting archive passes `unzip -t`.
