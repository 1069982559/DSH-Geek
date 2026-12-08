"""Reject partial/wrong-architecture inputs before handing them to Gradle."""
import mmap
from pathlib import Path
import struct
import sys

with Path(sys.argv[1]).open('rb') as f, mmap.mmap(f.fileno(), 0, access=mmap.ACCESS_READ) as elf:
    if elf[:6] != b'\x7fELF\x02\x01' or struct.unpack_from('<HH', elf, 16) != (3, 183):
        sys.exit('Expected an AArch64 ELF shared object')
    section_offset, = struct.unpack_from('<Q', elf, 40)
    size, count = struct.unpack_from('<HH', elf, 58)
    if not count or section_offset + size * count > len(elf):
        sys.exit('Incomplete AOT ELF')
    if elf.find(b'6b959e9909a17b8e29b0663a6d99e646') < 0:
        sys.exit('AOT snapshot ID differs from pinned release engine')
