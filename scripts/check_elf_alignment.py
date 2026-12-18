#!/usr/bin/env python3
"""Check 16 KB (0x4000) ELF page alignment of native libraries inside an APK.

Exits 0 with a skip message when the APK contains no .so files.
"""

from __future__ import annotations

import struct
import sys
import zipfile
from pathlib import Path

PAGE_ALIGN = 0x4000
PT_LOAD = 1


def pt_load_alignments(blob: bytes) -> list[int]:
    if len(blob) < 64 or blob[:4] != b"\x7fELF":
        raise ValueError("not an ELF file")
    elf_class = blob[4]
    if blob[5] == 1:
        endian = "<"
    elif blob[5] == 2:
        endian = ">"
    else:
        raise ValueError(f"unknown ELF data encoding {blob[5]}")

    if elf_class == 2:
        e_phoff, = struct.unpack_from(endian + "Q", blob, 32)
        e_phentsize, e_phnum = struct.unpack_from(endian + "HH", blob, 54)
        header_fmt = endian + "IIQQQQQQ"
    elif elf_class == 1:
        e_phoff, = struct.unpack_from(endian + "I", blob, 28)
        e_phentsize, e_phnum = struct.unpack_from(endian + "HH", blob, 42)
        header_fmt = endian + "IIIIIIII"
    else:
        raise ValueError(f"unknown ELF class {elf_class}")

    alignments: list[int] = []
    for index in range(e_phnum):
        offset = e_phoff + index * e_phentsize
        fields = struct.unpack_from(header_fmt, blob, offset)
        p_type = fields[0]
        p_align = fields[-1]
        if p_type == PT_LOAD:
            alignments.append(p_align)
    if not alignments:
        raise ValueError("ELF has no PT_LOAD segments")
    return alignments


def zip_data_offset(apk: zipfile.ZipFile, info: zipfile.ZipInfo) -> int:
    source = apk.fp
    if source is None:
        raise RuntimeError(f"zip file handle is closed while reading {info.filename}")
    source.seek(info.header_offset)
    local = source.read(30)
    if local[:4] != b"PK\x03\x04":
        raise ValueError(f"missing local file header for {info.filename}")
    name_len, extra_len = struct.unpack_from("<HH", local, 26)
    return info.header_offset + 30 + name_len + extra_len


def check_apk(apk_path: Path) -> int:
    with zipfile.ZipFile(apk_path) as apk:
        libraries = [info for info in apk.infolist() if info.filename.endswith(".so")]
        if not libraries:
            print(f"No native .so libraries in {apk_path}; 16 KB alignment check skipped.")
            return 0

        failures: list[str] = []
        for info in libraries:
            blob = apk.read(info)
            try:
                alignments = pt_load_alignments(blob)
            except (ValueError, struct.error) as error:
                failures.append(f"{info.filename}: {error}")
                continue
            for alignment in alignments:
                if alignment < PAGE_ALIGN:
                    failures.append(
                        f"{info.filename}: PT_LOAD alignment {alignment:#x} is below {PAGE_ALIGN:#x}"
                    )
            if info.compress_type != zipfile.ZIP_STORED:
                failures.append(
                    f"{info.filename}: compressed in the APK; JNI libraries must be stored uncompressed"
                )
                continue
            data_offset = zip_data_offset(apk, info)
            if data_offset % PAGE_ALIGN != 0:
                failures.append(
                    f"{info.filename}: zip data offset {data_offset:#x} is not {PAGE_ALIGN:#x}-aligned"
                )
            else:
                print(f"OK {info.filename} PT_LOAD={alignments[0]:#x} zip_offset={data_offset:#x}")

    if failures:
        print("16 KB ELF alignment check failed:", file=sys.stderr)
        for failure in failures:
            print(f"  {failure}", file=sys.stderr)
        return 1
    print(f"16 KB alignment passed for {len(libraries)} native libraries in {apk_path}.")
    return 0


def main(argv: list[str]) -> int:
    if len(argv) != 2:
        print(f"usage: {argv[0]} <app-debug.apk>", file=sys.stderr)
        return 2
    apk_path = Path(argv[1])
    if not apk_path.is_file():
        print(f"APK not found: {apk_path}", file=sys.stderr)
        return 2
    return check_apk(apk_path)


if __name__ == "__main__":
    sys.exit(main(sys.argv))
