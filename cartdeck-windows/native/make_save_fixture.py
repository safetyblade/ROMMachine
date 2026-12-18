"""Original ARM homebrew fixture: A writes marker to GBA SRAM; backdrop reads marker."""
import struct
from pathlib import Path
import sys
rom=bytearray(1024*1024)
struct.pack_into("<I",rom,0,0xEA00002E)
rom[0xA0:0xAC]=b"CARTDECKSAVE"
rom[0xAC:0xB0]=b"CD02"
rom[0xB2]=0x96
rom[0xBD]=(-sum(rom[0xA0:0xBD])-0x19)&255
# Setup display, read active-low A, conditionally store 0x42 to SRAM,
# read SRAM and render green iff marker is present (red otherwise).
struct.pack_into("<20I",rom,0xC0,
    0xE59F0038,0xE3A01000,0xE1C010B0,0xE59F0030,
    0xE59F2030,0xE59F3030,0xE1D010B0,0xE3110001,
    0x03A01042,0x05C31000,0xE5D31000,0xE3510042,
    0x13A0101F,0x03A01E3E,0xE1C210B0,0xEAFFFFF5,
    0x04000000,0x04000130,0x05000000,0x0E000000)
rom[0x200:0x20A]=b"SRAM_V113\0"
Path(sys.argv[1]).write_bytes(rom)
