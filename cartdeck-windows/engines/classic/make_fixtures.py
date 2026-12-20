"""Independent minimal cartridge programs; no commercial ROM, BIOS or logo art."""
from pathlib import Path
import struct
import sys

def gb(color, cgb):
    rom=bytearray(32768)
    rom[0x100:0x104]=bytes.fromhex("00 c3 50 01")
    rom[0x104:0x108]=bytes.fromhex("ce ed 66 66") # mGBA format identification bytes only
    rom[0x134:0x13d]=b"CARTDECK!"
    rom[0x143]=0x80 if cgb else 0
    rom[0x147:0x14a]=bytes([0,0,0])
    rom[0x14d]=(-sum(rom[0x134:0x14d])-25)&255
    # Wait for vblank, disable LCD, write all palette entries, enable LCD.
    code=bytearray.fromhex("f3 f0 40 e6 80 28 06 f0 44 fe 90 38 fa af e0 40")
    code+=bytes([0x3e,0xff if color else 0,0xe0,0x47])
    if cgb:
        code+=bytes.fromhex("3e 80 e0 68")
        for _ in range(4):
            code+=bytes([0x3e,0x1f if color else 0xe0,0xe0,0x69,0x3e,0 if color else 3,0xe0,0x69])
    code+=bytes.fromhex("3e 91 e0 40 18 fe")
    rom[0x150:0x150+len(code)]=code
    return rom

def nes(color):
    prg=bytearray(16384)
    # disable rendering, wait for vblank twice, set universal backdrop palette.
    code=bytes.fromhex("78 d8 a2 ff 9a a9 00 8d 00 20 8d 01 20 2c 02 20 10 fb 2c 02 20 10 fb a9 3f 8d 06 20 a9 00 8d 06 20")
    code+=bytes([0xa9,0x16 if color else 0x1a,0x8d,0x07,0x20])
    # Point PPU address at backdrop palette, rendering disabled.
    code+=bytes.fromhex("a9 3f 8d 06 20 a9 00 8d 06 20")
    end=0x8000+len(code)
    code+=bytes([0x4c,end&255,end>>8])
    prg[:len(code)]=code
    struct.pack_into("<3H",prg,0x3ffa,0x8000,0x8000,0x8000)
    return b"NES\x1a"+bytes([1,1])+bytes(10)+prg+bytes(8192)

def snes(color):
    rom=bytearray(32768)
    # 65C816 emulation mode, forced blank, backdrop CGRAM entry, unblank.
    code=bytes.fromhex("78 e2 30 a9 80 8d 00 21 9c 21 21")
    code+=bytes([0xa9,0x1f if color else 0xe0,0x8d,0x22,0x21,0xa9,0 if color else 3,0x8d,0x22,0x21])
    code+=bytes.fromhex("a9 0f 8d 00 21 80 fe")
    rom[:len(code)]=code
    rom[0x7fc0:0x7fd5]=b"CARTDECK TEST".ljust(21,b" ")
    rom[0x7fd5:0x7fdc]=bytes([0x20,0,5,0,1,0,0])
    struct.pack_into("<H",rom,0x7ffc,0x8000)
    # Header checksum fields total 0x1fe irrespective of the complemented pair.
    checksum=(sum(rom)+0x1fe)&0xffff
    struct.pack_into("<HH",rom,0x7fdc,checksum^0xffff,checksum)
    return rom

def md(color):
    rom=bytearray(131072)
    struct.pack_into(">II",rom,0,0x00ff0000,0x200)
    rom[0x100:0x110]=b"SEGA MEGA DRIVE "
    rom[0x120:0x150]=b"CARTDECK TEST".ljust(48,b" ")
    rom[0x150:0x180]=b"CARTDECK TEST".ljust(48,b" ")
    rom[0x180:0x18e]=b"GM CD000001-00"
    struct.pack_into(">II",rom,0x1a0,0,len(rom)-1)
    struct.pack_into(">II",rom,0x1a8,0xff0000,0xffffff)
    rom[0x1f0:0x1f3]=b"JUE"
    code=bytearray.fromhex("46fc2700") # move #2700,SR
    def w(value,address):
        return struct.pack(">HHI",0x33fc,value,address)
    def l(value,address):
        return struct.pack(">HII",0x23fc,value,address)
    code+=l(0x53454741,0xa14000) # hardware TMSS identifier, not artwork
    code+=w(0x8004,0xc00004)+w(0x8144,0xc00004)+w(0x8700,0xc00004)
    code+=w(0x8c81,0xc00004)+l(0xc0000000,0xc00004)
    code+=w(0x000e if color else 0x00e0,0xc00000)+bytes.fromhex("60fe")
    rom[0x200:0x200+len(code)]=code
    checksum=sum(struct.unpack(">"+str((len(rom)-0x200)//2)+"H",rom[0x200:]))&0xffff
    struct.pack_into(">H",rom,0x18e,checksum)
    return rom

def sms(color,gg):
    rom=bytearray(32768)
    code=bytearray.fromhex("f3 31 f0 df")
    def out(value,port):
        return bytes([0x3e,value,0xd3,port])
    for val,reg in [(0x04,0),(0x40,1),(0,7)]:
        code+=out(val,0xbf)+out(0x80|reg,0xbf)
    # Backdrop uses sprite palette entry 16 (GG uses two bytes per color).
    code+=out(0x20 if gg else 0x10,0xbf)+out(0xc0,0xbf)
    code+=out((0x0f if color else 0xf0) if gg else (0x03 if color else 0x0c),0xbe)
    if gg: code+=out(0,0xbe)
    code+=bytes.fromhex("18 fe")
    rom[:len(code)]=code
    rom[0x7ff0:0x7ff8]=b"TMR SEGA"
    struct.pack_into("<H",rom,0x7ffa,sum(rom[:0x7ff0])&0xffff)
    rom[0x7fff]=0x6c if gg else 0x4c
    return rom

def main():
    root=Path(sys.argv[1]); root.mkdir(parents=True,exist_ok=True)
    systems={"gb":lambda c:gb(c,False),"gbc":lambda c:gb(c,True),"nes":nes,"sfc":snes,
             "md":md,"sms":lambda c:sms(c,False),"gg":lambda c:sms(c,True)}
    for ext,fn in systems.items():
        for n in (0,1):
            (root/f"cartdeck-{n}.{ext}").write_bytes(fn(bool(n)))

if __name__=="__main__": main()
