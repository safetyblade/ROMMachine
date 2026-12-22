"""Original minimal Wii program and a Riivolution package. No game data."""
from pathlib import Path
import struct
import argparse
import zipfile


def words(*values):
    return struct.pack(f">{len(values)}I", *values)


def apploader(ports=False):
    # PowerPC entry fills init/main/close pointers. The three main requests load
    # header[0x420], FST, then the first file using its Wii word offset.
    blr = 0x4E800020
    main = [
        0x3CE08012, 0x80C73458, 0x39060001, 0x91073458,  # increment call count
        0x2C060000, 0x4182001C, 0x2C060001, 0x41820020,
        0x2C060002, 0x41820024, 0x38600000, blr,         # fourth call returns 0
        0x38C00108, 0x39074000, 0x48000018,             # header to 80124000
        0x80C74004, 0x39074000, 0x4800000C,             # FST to 80124000
        0x80C74010, 0x39073460,                         # file to 80123460
        0x91030000, 0x39000020, 0x91040000, 0x90C50000, 0x38600001, blr,
    ]
    close = 36 + len(main) * 4
    # Read SI high and low registers for each port. Write to guest RAM, then loop.
    loop = [0x48000000]
    if ports:
        loop = [0x3CA0CD00]  # lis r5,0xcd00
        for i in range(8):
            loop += [0x80C56404 + 12*(i//2) + 4*(i%2), 0x90C43500 + 4*i]
        loop += [0x4BFFFFC0]
    code = words(
        0x3CC08120, 0x60C60020, 0x90C30000, 0x38C60004, 0x90C40000,
        0x38C60000 + len(main) * 4, 0x90C50000, blr, blr, *main,
        0x3C608120, 0x60630000 + close + 12, blr,
        0x3C808012, 0x3860002A, 0x90643454, *loop,  # store 42 and loop
    )
    return b"2026/01/01" + bytes(6) + words(0x81200000, len(code), 0, 0) + code


def disc(filename="race.bin", ports=False):
    image = bytearray(0x80000)

    def put(offset, data):
        image[offset:offset + len(data)] = data

    put(0, b"RIIE01")
    put(24, words(0x5D1C9EA3, 0) + b"Proof")
    put(0x60, bytes([1, 1]))  # unencrypted, no hashes
    put(0x40000, words(1, 0x40020 // 4))
    put(0x40020, words(0x50000 // 4, 0))
    put(0x4E000, words(1))
    put(0x502A4, words(0x208, 0x2C0 // 4, 0, 0, 0, 0x20000 // 4, 0x10000 // 4))
    put(0x502C0, words(0x10001))
    put(0x502C0 + 0x184, words(1, 58, 0x10000, 0x52494945))
    put(0x502C0 + 0x1DE, bytes([0, 1]))
    put(0x70000, image[:0x440])
    put(0x70420, words(0x3000 // 4, 0x4000 // 4, 9, 9))
    put(0x72440, apploader(ports))
    put(0x74000, words(0x1000000, 0, 2, 0, 0x8000 // 4, 32) + filename.encode("shift_jis").ljust(9, b"\0"))
    put(0x78000, b"BASE")
    return image


if __name__ == "__main__":
    args = argparse.ArgumentParser()
    args.add_argument("work", type=Path)
    args.add_argument("--sjis", action="store_true", help="Exercise a Japanese disc filename")
    options = args.parse_args()
    work = options.work
    filename = "車.bin" if options.sjis else "race.bin"
    work.mkdir()
    (work / "proof.iso").write_bytes(disc(filename))
    with zipfile.ZipFile(work / "package.zip", "x") as archive:
        archive.writestr(f"SD/Tracks/{filename}", b"MOD!" + bytes(28))
        archive.writestr("SD/Empty/", b"")
        archive.writestr("SD/riivolution/QA.xml", """<wiidisc version="1">
<id game="RII" version="0"><region type="E"/></id>
<options><section name="QA"><option id="proof" name="Test" default="1">
<choice name="On"><patch id="x"/></choice></option></section></options>
<patch id="x"><folder disc="/" external="/missing"/><folder disc="/" external="/Empty"/>
<folder disc="/" external="/tracks"/><memory offset="0x80123450" value="52494921"/>
</patch></wiidisc>""")
