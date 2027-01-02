#!/usr/bin/env python3
"""Convert the owner's Bedrock .mcworld into the plugin's cropped Java block layout.

Requires amulet-core 1.9.54 (with its LevelDB support). The selected arena bounds
and center come from behavior_packs/Colosseum/scripts/main.js in the source world.
"""

from __future__ import annotations

import argparse
import collections
import shutil
import tempfile
import zipfile
from pathlib import Path

import amulet

SOURCE_X_MIN, SOURCE_X_MAX = 202, 262
SOURCE_Z_MIN, SOURCE_Z_MAX = 0, 60
CENTER_X, CENTER_Z = 232, 30
RADIUS = 30
GATE_SOURCE_Z = {SOURCE_Z_MIN, SOURCE_Z_MAX}
GATE_X_OFFSETS = range(-6, 3)  # keep the source gate-endcaps at both sides of the circle
SOURCE_Y_MIN, SOURCE_Y_MAX = -53, -34
JAVA_Y_OFFSET = 153
SAFETY_FLOOR_Y = 99
SAFETY_BORDER_RADIUS = 32
JAVA_TRANSLATION_VERSION = (1, 21, 9)  # closest available translator; blockstates are 1.21.11-compatible
DIMENSION = "minecraft:overworld"


def unpack_world(archive: Path, destination: Path) -> None:
    """Extract the .mcworld safely; reject archive paths that escape the temp dir."""
    root = destination.resolve()
    with zipfile.ZipFile(archive) as source:
        for entry in source.infolist():
            target = (root / entry.filename).resolve()
            if target != root and root not in target.parents:
                raise ValueError(f"Unsafe path in Bedrock archive: {entry.filename!r}")
            if entry.is_dir():
                target.mkdir(parents=True, exist_ok=True)
            else:
                target.parent.mkdir(parents=True, exist_ok=True)
                with source.open(entry) as src, target.open("wb") as dst:
                    shutil.copyfileobj(src, dst)


def java_block_data(block) -> str:
    translated = block
    if translated.namespace != "minecraft":
        raise ValueError(f"Unexpected non-vanilla Java block: {translated!r}")
    properties = []
    for key, tag in sorted(translated.properties.items()):
        value = tag.py_data
        if isinstance(value, bool):
            value = str(value).lower()
        properties.append(f"{key}={value}")
    state = f"[{','.join(properties)}]" if properties else ""
    return f"{translated.base_name}{state}"


def convert(world_path: Path, output_path: Path) -> collections.Counter:
    level = amulet.load_level(str(world_path))
    counts: collections.Counter = collections.Counter()
    lines = [
        "# ColPvP Christmas Update: converted from the Bedrock Colosseum in the supplied world.",
        "# Source arena bounds from behavior_packs/Colosseum/scripts/main.js: x=202..262, z=0..60.",
        "# Cropped to the circular arena footprint centered at (232, 30), radius 30 blocks.",
        "# Both source gate endcaps are preserved at the north/south edge so the passage thresholds are closed symmetrically.",
        "# Source Y=-53..-34 is shifted to Java Y=100..119; source command blocks are omitted.",
        "# An invisible barrier safety floor spans the 64-block WorldBorder below the arena.",
        "# All blocks are translated to vanilla Java block IDs/states; custom coldecor blocks were not present in this arena region.",
    ]
    version = level.translation_manager.get_version("java", JAVA_TRANSLATION_VERSION)
    try:
        for source_z in range(SOURCE_Z_MIN, SOURCE_Z_MAX + 1):
            for source_x in range(SOURCE_X_MIN, SOURCE_X_MAX + 1):
                dx, dz = source_x - CENTER_X, source_z - CENTER_Z
                in_circle = dx * dx + dz * dz <= RADIUS * RADIUS
                is_gate_endcap = source_z in GATE_SOURCE_Z and dx in GATE_X_OFFSETS
                if not in_circle and not is_gate_endcap:
                    continue
                chunk = level.get_chunk(source_x // 16, source_z // 16, DIMENSION)
                for source_y in range(SOURCE_Y_MIN, SOURCE_Y_MAX + 1):
                    block = chunk.get_block(source_x % 16, source_y, source_z % 16)
                    if block.base_name == "air":
                        continue
                    if block.namespace != "universal_minecraft":
                        raise ValueError(f"Unexpected source block at {(source_x, source_y, source_z)}: {block!r}")
                    translated = version.block.from_universal(
                        block, block_location=(source_x, source_y, source_z)
                    )[0]
                    if translated.base_name == "command_block":
                        counts["omitted command block"] += 1
                        continue
                    data = java_block_data(translated)
                    lines.append(f"setblock {dx} {source_y + JAVA_Y_OFFSET} {dz} {data}")
                    counts[translated.base_name] += 1
    finally:
        level.close()

    lines.append(
        f"fill {-SAFETY_BORDER_RADIUS} {SAFETY_FLOOR_Y} {-SAFETY_BORDER_RADIUS} "
        f"{SAFETY_BORDER_RADIUS} {SAFETY_FLOOR_Y} {SAFETY_BORDER_RADIUS} barrier"
    )
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text("\n".join(lines) + "\n", encoding="utf-8")
    return counts


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mcworld", type=Path, help="source Bedrock .mcworld archive")
    parser.add_argument(
        "--output",
        type=Path,
        default=Path(__file__).parents[1] / "src/main/resources/arena-colosseum.mcfunction",
    )
    args = parser.parse_args()
    if not args.mcworld.is_file():
        parser.error(f"source archive not found: {args.mcworld}")

    with tempfile.TemporaryDirectory(prefix="colpvp-bedrock-") as temporary:
        world_path = Path(temporary) / "world"
        world_path.mkdir()
        unpack_world(args.mcworld, world_path)
        counts = convert(world_path, args.output)
    print(f"Wrote {args.output}: {sum(counts.values()) - counts['omitted command block']} blocks")
    print(f"Omitted command blocks: {counts['omitted command block']}")
    print(f"Java block types: {len(counts) - ('omitted command block' in counts)}")


if __name__ == "__main__":
    main()
