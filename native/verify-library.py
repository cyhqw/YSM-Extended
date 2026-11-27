#!/usr/bin/env python3
"""Check a packaged model CPU library's platform, system dependencies and JNI ABI."""
import argparse
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import tempfile


def cstring(data, offset):
    return data[offset:data.index(b"\0", offset)].decode("ascii")


def inspect_pe(data):
    pe = struct.unpack_from("<I", data, 0x3C)[0]
    if data[pe:pe + 4] != b"PE\0\0":
        raise ValueError("Missing PE header")
    machine, count = struct.unpack_from("<HH", data, pe + 4)
    size = struct.unpack_from("<H", data, pe + 20)[0]
    optional = pe + 24
    if machine != 0x8664 or struct.unpack_from("<H", data, optional)[0] != 0x20B:
        raise ValueError("Native DLL must be PE32+ x86-64")
    sections = [struct.unpack_from("<8sIIII", data, optional + size + i * 40) for i in range(count)]

    def offset(rva):
        for _, virtual_size, address, raw_size, raw_offset in sections:
            if address <= rva < address + max(virtual_size, raw_size):
                return raw_offset + rva - address
        raise ValueError(f"Invalid PE RVA {rva:x}")

    imports = []
    import_rva = struct.unpack_from("<I", data, optional + 120)[0]
    if import_rva:
        entry = offset(import_rva)
        while any(data[entry:entry + 20]):
            name = struct.unpack_from("<I", data, entry + 12)[0]
            imports.append(cstring(data, offset(name)))
            entry += 20
    allowed = {"kernel32.dll", "ntdll.dll", "advapi32.dll", "userenv.dll", "ws2_32.dll",
               "bcrypt.dll", "bcryptprimitives.dll", "ucrtbase.dll"}
    for name in imports:
        lower = name.lower()
        if lower not in allowed and not lower.startswith(("api-ms-win-", "ext-ms-win-")):
            raise ValueError(f"Non-system DLL dependency: {name}")
    return {"platform": "windows-x86_64", "dependencies": imports}


def inspect_elf(data, max_glibc):
    if data[:6] != b"\x7fELF\x02\x01" or struct.unpack_from("<H", data, 18)[0] != 62:
        raise ValueError("Native shared object must be ELF64 little-endian x86-64")
    section_table = struct.unpack_from("<Q", data, 40)[0]
    section_size, count, names_index = struct.unpack_from("<HHH", data, 58)
    sections = [struct.unpack_from("<IIQQQQIIQQ", data, section_table + i * section_size) for i in range(count)]
    names = sections[names_index]
    by_name = {cstring(data, names[4] + entry[0]): entry for entry in sections}
    strings = by_name[".dynstr"]
    dynamic = by_name[".dynamic"]
    imports = []
    for entry in range(dynamic[4], dynamic[4] + dynamic[5], dynamic[9]):
        tag, value = struct.unpack_from("<qQ", data, entry)
        if tag == 1:
            imports.append(cstring(data, strings[4] + value))
        if tag in (15, 29):
            raise ValueError("Native library must not embed a build-machine RPATH/RUNPATH")
    allowed = {"libc.so.6", "libm.so.6", "libdl.so.2", "libpthread.so.0", "librt.so.1",
               "libgcc_s.so.1", "ld-linux-x86-64.so.2"}
    for name in imports:
        if name not in allowed:
            raise ValueError(f"Non-system ELF dependency: {name}")
    versions = {tuple(map(int, match)) for match in re.findall(rb"GLIBC_(\d+)\.(\d+)", data)}
    required = max(versions, default=(0, 0))
    if max_glibc and required > tuple(map(int, max_glibc.split("."))):
        raise ValueError(f"Requires glibc {required[0]}.{required[1]}, exceeds {max_glibc}")
    return {"platform": "linux-x86_64", "dependencies": imports,
            "maxGlibc": ".".join(map(str, required))}


def probe(library, java, abi):
    source = """package com.elfmcys.yesstevemodel.client.nativecpu;
public class NativeModelBridge {
    private static native int abiVersion();
    public static void main(String[] args) {
        if (!NativeModelBridge.class.getModule().isNativeAccessEnabled())
            throw new IllegalStateException("Native access is disabled");
        System.load(args[0]);
        int actual = abiVersion();
        if (actual != Integer.parseInt(args[1]))
            throw new IllegalStateException("Unexpected ABI: " + actual);
        System.out.println("JNI load and native access verified; ABI=" + actual);
    }
}
"""
    with tempfile.TemporaryDirectory(prefix="ysm-native-abi-") as directory:
        path = Path(directory) / "com/elfmcys/yesstevemodel/client/nativecpu/NativeModelBridge.java"
        path.parent.mkdir(parents=True)
        path.write_text(source, encoding="utf-8")
        subprocess.run([java, "--enable-native-access=ALL-UNNAMED", str(path),
                        str(library), str(abi)], check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("library", type=Path)
    parser.add_argument("--platform", choices=("windows-x86_64", "linux-x86_64"), required=True)
    parser.add_argument("--max-glibc")
    parser.add_argument("--java", default="java")
    parser.add_argument("--abi", type=int, default=8)
    parser.add_argument("--skip-runtime", action="store_true", help="Cross-built artifact: inspect only")
    args = parser.parse_args()
    library = args.library.resolve(strict=True)
    data = library.read_bytes()
    result = inspect_pe(data) if args.platform == "windows-x86_64" else inspect_elf(data, args.max_glibc)
    if b"Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeModelBridge_abiVersion\0" not in data:
        raise ValueError("Missing JNI ABI export")
    if args.abi >= 6:
        for method in (("decryptAndParse",) if args.abi >= 7 else ("prepare", "parsePrepared", "clear")):
            symbol = f"Java_com_elfmcys_yesstevemodel_client_nativecpu_NativeEnvelopeBridge_{method}\0".encode()
            if symbol not in data:
                raise ValueError(f"Missing crypto envelope JNI export: {method}")
    result["runtimeLoad"] = "not-run"
    if not args.skip_runtime:
        if (os.name == "nt") != (args.platform == "windows-x86_64"):
            raise ValueError("Cannot execute foreign library; use --skip-runtime for cross-build inspection")
        probe(library, args.java, args.abi)
        result["runtimeLoad"] = "passed"
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()
