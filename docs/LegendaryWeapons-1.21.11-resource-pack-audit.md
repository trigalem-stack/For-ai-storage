# LegendaryWeapons — ресурс-пак Minecraft 1.21.11

Собран отдельный архив `LegendaryWeapons-1.21.11-ResourcePack.zip` из двух указанных исходников с разным назначением:

- `LegendaryWeapons-1.21.11 new textures.zip` — исходник предметов, моделей и текстур.
- `Legendary-weapons-update-1.21.11.zip` — только исходник для сверки JAR-плагинов, их `item_model` идентификаторов и CustomModelData. JAR в ресурс-пак не включены.

## Укладка файлов

- исходные `items/` → `assets/astrum/items/`;
- исходные `models/` → `assets/astrum/models/item/`;
- исходные `textures/ item /` → `assets/astrum/textures/item/` (пробелы в имени папки архива удалены, чтобы совпали ссылки в моделях).

15 плагинов задают `item_model` и напрямую используют соответствующие definitions из `assets/astrum/items/battle_royale/`:

| Плагин | Идентификатор | Item definition |
| --- | --- | --- |
| DragonKatana | `astrum:battle_royale/dragon_katana` | `dragon_katana.json` |
| EnderBow | `astrum:battle_royale/ender_bow` | `ender_bow.json` |
| ExcaliburPlugin | `astrum:battle_royale/excalibur_sword` | `excalibur_sword.json` |
| FossilSword | `astrum:battle_royale/fossil_sword` | `fossil_sword.json` |
| KosaPlugin | `astrum:battle_royale/scythe_of_disaster` | `scythe_of_disaster.json` |
| PoisonDagger | `astrum:battle_royale/poisoned_dagger` | `poisoned_dagger.json` |
| PufferCannon | `astrum:battle_royale/pufferfish_cannon` | `pufferfish_cannon.json` |
| ShadowBlade | `astrum:battle_royale/shadow_blade` | `shadow_blade.json` |
| SkySwordPlugin | `astrum:battle_royale/cloud_sword` | `cloud_sword.json` |
| UndeadStaff | `astrum:battle_royale/undead_staff` | `undead_staff.json` |
| VillagerWand | `astrum:battle_royale/villager_wand` | `villager_wand.json` |
| ArtemisBow | `astrum:battle_royale/artemis_bow` | `artemis_bow.json` |
| MidasSword | `astrum:battle_royale/midas_sword` | `midas_sword.json` |
| MjolnirPlugin | `astrum:battle_royale/mjolnir` | `mjolnir.json` |
| StormBlade | `astrum:battle_royale/storm_blade` | `storm_blade.json` |

Ещё три плагина используют `CustomModelData`, а не `item_model`. Значения по умолчанию проверены в bytecode JAR; для них добавлены vanilla item selectors:

| Плагин | Предмет | CMD по умолчанию | Связанный ресурс |
| --- | --- | ---: | --- |
| EmeraldSword | `NETHERITE_SWORD` | 5 | `emerald_blade.json` |
| PoseidonPlugin | `TRIDENT` | 9 | `poseidon_trident.json` |
| SculkCrossbow | `CROSSBOW` | 5 | item-definition `sonic_crossbow.json` (анимация взведения передана в selector) |

В selectors вложены полные model trees из исходных item definitions, а не только базовые model-файлы: у Emerald Blade поэтому сохранены варианты `snow` и `fir`, у Sonic Crossbow — состояния взведения. JAR задают значения по умолчанию 5, 9 и 5 соответственно, но также позволяют передать альтернативный CMD. Поэтому vanilla selectors для этих трёх предметов используют threshold 1 и направляют все положительные CMD в соответствующие model trees; это покрывает и CMD по умолчанию, и положительные альтернативные значения.

## Проверки

- Архив содержит 413 файлов и не содержит JAR-плагинов.
- JSON разобраны; ZIP прошёл `unzip -t`.
- Все item definitions для 18 плагинов найдены.
- Для подключённых definitions проверены 77 достижимых моделей и 53 ссылки на текстуры: отсутствующих файлов нет.
- Все проверенные модели имеют 3D geometry или parent-модель.
- В `pack.mcmeta` указан `pack_format` 75 для Minecraft 1.21.11.
