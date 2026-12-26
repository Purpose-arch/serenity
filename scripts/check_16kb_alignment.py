#!/usr/bin/env python3
"""Check Android 15/16 16 KB ELF LOAD & GNU_RELRO page alignment inside .aar or .apk archives."""
import struct
import sys
import zipfile

PT_LOAD = 1
PT_GNU_RELRO = 0x6474E552
PAGE_16K = 16384


def check_elf_16k(name: str, data: bytes) -> bool:
    if len(data) < 64 or data[:4] != b"\x7fELF" or data[4] != 2:
        print(f"[SKIP] {name}: not ELF64")
        return True
    e_phoff = struct.unpack_from("<Q", data, 32)[0]
    e_phentsize = struct.unpack_from("<H", data, 54)[0]
    e_phnum = struct.unpack_from("<H", data, 56)[0]
    ok = True
    print(f"=== {name} ({len(data) / (1024 * 1024):.2f} MB) ===")
    for i in range(e_phnum):
        off = e_phoff + i * e_phentsize
        p_type, _p_flags, _p_offset, p_vaddr, _p_paddr, _p_filesz, p_memsz, p_align = struct.unpack_from(
            "<IIQQQQQQ", data, off
        )
        if p_type == PT_LOAD:
            aligned = p_align >= PAGE_16K and (p_align & (p_align - 1)) == 0
            if not aligned:
                ok = False
            status = "OK" if aligned else "FAIL"
            print(f"  [{status}] PT_LOAD      vaddr=0x{p_vaddr:08x} memsz=0x{p_memsz:08x} align={p_align}")
        elif p_type == PT_GNU_RELRO:
            relro_end = p_vaddr + p_memsz
            rem = relro_end % PAGE_16K
            status = "OK" if rem == 0 else "WARN"
            print(f"  [{status}] PT_GNU_RELRO vaddr=0x{p_vaddr:08x} end=0x{relro_end:08x} mod16K={rem}")
    return ok


def main() -> int:
    if len(sys.argv) < 2:
        print("Usage: check_16kb_alignment.py <path-to.aar|.apk|.so>", file=sys.stderr)
        return 2
    archive = sys.argv[1]
    all_ok = True
    checked = 0
    if archive.endswith(".so"):
        with open(archive, "rb") as f:
            checked = 1
            all_ok = check_elf_16k(archive, f.read())
    else:
        with zipfile.ZipFile(archive, "r") as zf:
            for info in zf.infolist():
                if info.filename.endswith(".so"):
                    checked += 1
                    if not check_elf_16k(info.filename, zf.read(info.filename)):
                        all_ok = False
    if checked == 0:
        print(f"No .so files found in {archive}")
        return 0
    if not all_ok:
        print(
            "\n::warning::16 KB alignment check FAILED. Rebuild native/Go libs with NDK r28+ and "
            'CGO_LDFLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384" before Android 15/16 Play/16KB devices.'
        )
        return 1
    print(f"\nAll {checked} shared libraries are 16 KB aligned.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
