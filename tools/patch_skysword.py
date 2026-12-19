#!/usr/bin/env python3
"""Patch the recovered SkySwordPlugin Java 21 bytecode without changing its API surface.

The upstream repository contains only a compiled plugin JAR. This script keeps all
original classes and features, changes the prediction constants/guard in the main
class, updates the plugin version, and writes a reproducible output JAR.
"""
from __future__ import annotations

import argparse
import struct
import zipfile
from pathlib import Path

MAIN_CLASS = "ru/astrum/skysword/SkySwordPlugin.class"
EXPECTED_MAJOR = 65  # Java 21


def u2(data: bytes | bytearray, pos: int) -> int:
    return struct.unpack_from(">H", data, pos)[0]


def u4(data: bytes | bytearray, pos: int) -> int:
    return struct.unpack_from(">I", data, pos)[0]


def put_u2(data: bytearray, pos: int, value: int) -> None:
    struct.pack_into(">H", data, pos, value)


def parse_constant_pool(data: bytearray):
    """Return (entries, end_offset), with entries indexed like the classfile CP."""
    count = u2(data, 8)
    entries = [None] * count
    pos = 10
    index = 1
    while index < count:
        tag = data[pos]
        start = pos
        pos += 1
        if tag == 1:  # CONSTANT_Utf8
            size = u2(data, pos)
            raw = bytes(data[pos + 2 : pos + 2 + size])
            entries[index] = (tag, start, pos + 2, size, raw.decode("utf-8", "replace"))
            pos += 2 + size
        elif tag in (3, 4):
            entries[index] = (tag, start, pos, 4, None)
            pos += 4
        elif tag in (5, 6):
            entries[index] = (tag, start, pos, 8, None)
            pos += 8
            index += 1  # long/double reserve the following slot
        elif tag in (7, 8, 16, 19, 20):
            entries[index] = (tag, start, pos, 2, None)
            pos += 2
        elif tag in (9, 10, 11, 12, 17, 18):
            entries[index] = (tag, start, pos, 4, None)
            pos += 4
        elif tag == 15:
            entries[index] = (tag, start, pos, 3, None)
            pos += 3
        else:
            raise ValueError("Unknown constant-pool tag %d at #%d" % (tag, index))
        index += 1
    return entries, pos


def utf8(entries, index: int) -> str:
    item = entries[index]
    if item is None or item[0] != 1:
        raise ValueError("Expected Utf8 constant #%d" % index)
    return item[4]


def class_members(data: bytearray, entries, cp_end: int):
    """Yield each method's name, descriptor and Code bytecode coordinates."""
    pos = cp_end + 6  # access_flags, this_class, super_class
    interface_count = u2(data, pos)
    pos += 2 + interface_count * 2

    field_count = u2(data, pos)
    pos += 2
    for _ in range(field_count):
        attr_count = u2(data, pos + 6)
        pos += 8
        for _ in range(attr_count):
            attr_len = u4(data, pos + 2)
            pos += 6 + attr_len

    method_count = u2(data, pos)
    pos += 2
    for _ in range(method_count):
        name = utf8(entries, u2(data, pos + 2))
        desc = utf8(entries, u2(data, pos + 4))
        attr_count = u2(data, pos + 6)
        pos += 8
        for _ in range(attr_count):
            attr_name = utf8(entries, u2(data, pos))
            attr_len = u4(data, pos + 2)
            attr_body = pos + 6
            if attr_name == "Code":
                code_len = u4(data, attr_body + 4)
                yield name, desc, attr_body + 8, code_len
            pos += 6 + attr_len


def patch_class(raw: bytes) -> bytes:
    data = bytearray(raw)
    if data[:4] != b"\xca\xfe\xba\xbe":
        raise ValueError("Not a Java class file")
    major = u2(data, 6)
    if major != EXPECTED_MAJOR:
        raise ValueError("Expected Java 21 class (major %d), found %d" % (EXPECTED_MAJOR, major))

    entries, cp_end = parse_constant_pool(data)
    # These constants are unique to the lead calculation and the falling-player
    # vertical projection in the recovered bytecode.
    if entries[805][0] != 6 or entries[790][0] != 6:
        raise ValueError("Unexpected constant pool layout; refusing unsafe patch")
    struct.pack_into(">d", data, entries[805][2], 3.0)  # latency horizon: 2 -> 3
    struct.pack_into(">d", data, entries[790][2], 4.5)  # fall look-ahead: 3 -> 4.5 ticks

    methods = list(class_members(data, entries, cp_end))
    by_name = {(name, desc): (start, length) for name, desc, start, length in methods}
    lead_desc = "(Lorg/bukkit/entity/Player;)I"
    tick_desc = "(Lorg/bukkit/entity/Player;J)V"
    lead_start, lead_len = by_name[("leadTicks", lead_desc)]
    tick_start, tick_len = by_name[("handlePlayerTick", tick_desc)]

    # leadTicks(): low-latency minimum was one tick; two ticks avoids a zero-lag
    # forecast that only reacts after client position updates arrive.
    if data[lead_start + 31] != 0x04:  # ICONST_1
        raise ValueError("Unexpected minimum lead-tick instruction")
    data[lead_start + 31] = 0x05  # ICONST_2

    # Keep the projected placement on the player's current support level while
    # jumping. Using linear vy * horizon here raised the candidate Y by multiple
    # blocks during ascent and disabled horizontal prediction altogether.
    # Replace the 15-byte floor(y + vy * horizon) expression with iload currentY.
    # Local 18 is floor(current player Y), already calculated earlier in the method.
    vertical_expr = tick_start + 623
    if tick_len <= 681 or data[vertical_expr : vertical_expr + 4] != bytes((0x19, 0x0F, 0xB6, 0x02)):
        raise ValueError("Unexpected vertical prediction expression")
    data[vertical_expr : vertical_expr + 15] = bytes((0x15, 0x12)) + b"\x00" * 13  # ILOAD 18

    # The positive-vy gate used to prevent the predicted horizontal platform
    # being placed during a jump. Remove only the conditional branch, retaining
    # the comparison and popping its result; the subsequent horizontal-velocity
    # test continues to decide whether a projected block is useful.
    vy_branch = tick_start + 666
    if data[vy_branch] != 0x9D:  # IFGT
        raise ValueError("Unexpected upward-motion gate")
    data[vy_branch : vy_branch + 3] = b"\x57\x00\x00"  # POP; NOP; NOP

    return bytes(data)


def patch_jar(source: Path, destination: Path) -> None:
    with zipfile.ZipFile(source, "r") as src:
        payload = {item.filename: src.read(item.filename) for item in src.infolist()}
    if MAIN_CLASS not in payload:
        raise ValueError("Main plugin class is missing from source JAR")
    payload[MAIN_CLASS] = patch_class(payload[MAIN_CLASS])
    plugin_yml = payload["plugin.yml"].decode("utf-8")
    payload["plugin.yml"] = plugin_yml.replace("version: 1.0\n", "version: 1.1.0\n", 1).encode("utf-8")
    payload["META-INF/SkySwordPlugin-patch.txt"] = (
        "SkySwordPlugin 1.1.0 bytecode patch\n"
        "Target runtime: Paper 1.21.11 / Java 21\n"
        "Prediction horizon: ping-based (3x RTT/100ms, min 2, max 8) + 1.5 ticks\n"
        "Fall projection: 4.5 ticks\n"
        "Horizontal route projection remains enabled while jumping; its candidate Y is held at the current support level.\n"
        "Original classes, command handling, sword logic and platform lifecycle are retained.\n"
    ).encode("utf-8")

    destination.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(destination, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as out:
        for name, content in payload.items():
            out.writestr(name, content)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("source", type=Path, nargs="?", default=Path("SkySwordPlugin-1.0-1.21.11.jar"))
    parser.add_argument("destination", type=Path, nargs="?", default=Path("SkySwordPlugin-1.1.0-1.21.11.jar"))
    args = parser.parse_args()
    patch_jar(args.source, args.destination)
    print("Built", args.destination)


if __name__ == "__main__":
    main()
