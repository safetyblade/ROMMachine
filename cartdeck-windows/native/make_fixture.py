"""Original ARM instructions; no Nintendo logo, BIOS or commercial ROM."""
import struct
from pathlib import Path
import sys
rom=bytearray(1024*1024)
struct.pack_into("<I",rom,0,0xEA00002E)
rom[0xA0:0xAC]=b"CARTDECKTEST"
rom[0xAC:0xB0]=b"CD01"
rom[0xB2]=0x96
rom[0xBD]=(-sum(rom[0xA0:0xBD])-0x19)&255
# Set backdrop red while A is released, green while A is pressed.
# ARM code reads active-low KEYINPUT then writes palette entry zero.
struct.pack_into("<15I",rom,0xC0,0xE59F0028,0xE3A01000,0xE1C010B0,0xE59F0020,0xE59F2020,0xE1D010B0,0xE3110001,0x13A0101F,0x03A01E3E,0xE1C210B0,0xEAFFFFF9,0,0x04000000,0x04000130,0x05000000)
Path(sys.argv[1]).write_bytes(rom)
