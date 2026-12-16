"""Count DEX instruction bytes owned by the companion, excluding shared tables and host call sites."""
import re
import struct
import sys
import zipfile


def measure(dex):
    def word(offset):
        return struct.unpack_from("<I", dex, offset)[0]

    def leb(offset):
        value = 0
        for shift in range(0, 35, 7):
            digit = dex[offset]
            offset += 1
            value |= (digit & 127) << shift
            if digit < 128:
                return value, offset
        raise ValueError("Invalid DEX integer")

    strings, types = word(60), word(68)
    classes, definitions = word(96), word(100)
    code = set()
    for entry in range(definitions, definitions + classes * 32, 32):
        string_id = word(types + word(entry) * 4)
        _, name = leb(word(strings + string_id * 4))
        if not dex.startswith(b"Lcom/swordfish/lemuroid/app/mobile/feature/main/", name):
            continue
        simple = dex[name:dex.index(b";", name)].split(b"/")[-1].lower()
        if not any(key in simple for key in (b"cartlink", b"companionstate", b"companionresources", b"referencecard")):
            continue
        cursor = word(entry + 24)
        if not cursor:
            continue
        counts = []
        for _ in range(4):
            count, cursor = leb(cursor)
            counts.append(count)
        for _ in range(2 * sum(counts[:2])):
            _, cursor = leb(cursor)
        for _ in range(sum(counts[2:])):
            _, cursor = leb(cursor)
            _, cursor = leb(cursor)
            offset, cursor = leb(cursor)
            if offset:
                code.add(offset)
    return sum(2 * word(offset + 12) for offset in code)


if __name__ == "__main__":
    with zipfile.ZipFile(sys.argv[1]) as apk:
        count = sum(measure(apk.read(name)) for name in apk.namelist()
                    if re.fullmatch(r"classes[0-9]*\.dex", name))
        print("CARTLINK_DEX_INSTRUCTION_BYTES:", count)
