"""Builds the Windows resources for The Psychos: its icon (the green pixel
face from the launcher's header) and the details Windows shows under
Properties -> Details (name, description, version, author).

    python3 tools/make_icon.py                   redraw the icon, then pack
    python3 tools/make_icon.py --version 1.2.3   pack only, with that version

writes, in the repository root:

  icon.ico                   the icon in every size Windows uses (when redrawn)
  rsrc_windows_amd64.syso    icon + version details as a Windows resource object

Go links any .syso file in the package into the program automatically, and
the _windows_amd64 suffix limits it to the Windows build. Redrawing needs
Pillow (pip install pillow); packing with --version needs nothing extra, so
the release build can stamp each version.
"""
import struct
import sys

LIME, INK = (182, 255, 60, 255), (14, 11, 20, 255)
# Dark pixels on the 16x16 grid: one square eye, one crossed eye, a zigzag grin.
PIXELS = [(x, y) for x in (3, 4, 5) for y in (4, 5, 6)]
PIXELS += [(10, 4), (12, 4), (11, 5), (10, 6), (12, 6)]
PIXELS += [(x, 10 if x % 2 else 11) for x in range(3, 13)]
SIZES = [16, 20, 24, 32, 40, 48, 64, 128, 256]


def draw(size: int):
    from PIL import Image, ImageDraw

    # Draw large and shrink, so the rounded corners are smooth at any size.
    scale = max(1, 1024 // size)
    big = size * scale
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([0, 0, big - 1, big - 1], radius=big * 3 // 16, fill=LIME)
    cell = big / 16
    for x, y in PIXELS:
        d.rectangle([round(x * cell), round(y * cell), round((x + 1) * cell) - 1, round((y + 1) * cell) - 1], fill=INK)
    return img.resize((size, size), Image.LANCZOS)


def read_ico(data: bytes):
    """Returns [(width, height, colors, planes, bits, image_bytes)] from an .ico file."""
    count = struct.unpack_from("<H", data, 4)[0]
    out = []
    for k in range(count):
        w, h, colors, _, planes, bits, size, off = struct.unpack_from("<BBBBHHII", data, 6 + 16 * k)
        out.append((w, h, colors, planes, bits, data[off:off + size]))
    return out


def version_info(version: str) -> bytes:
    """The VS_VERSIONINFO resource: what Explorer shows under Properties -> Details."""
    nums = ([int(x) for x in version.split(".")] + [0, 0, 0, 0])[:4]
    strings = {
        "CompanyName": "Zavi",
        "FileDescription": "The Psychos Launcher",
        "FileVersion": version,
        "InternalName": "ThePsychos",
        "LegalCopyright": "Created by Zavi",
        "OriginalFilename": "ThePsychos-windows.exe",
        "ProductName": "The Psychos",
        "ProductVersion": version,
    }

    def utf16(text: str) -> bytes:
        return (text + "\0").encode("utf-16-le")

    def pad4(data: bytes) -> bytes:
        return data + b"\0" * (-len(data) % 4)

    def block(key: str, value: bytes, value_len: int, is_text: bool, children=()) -> bytes:
        # Each block is: total length, value length, type, key, then its
        # value and child blocks, every part starting on a 4-byte boundary.
        body = pad4(b"\0" * 6 + utf16(key)) + value
        for child in children:
            body = pad4(body) + child
        return struct.pack("<HHH", len(body), value_len, 1 if is_text else 0) + body[6:]

    fixed = struct.pack("<IIIIIIIIIIIII", 0xFEEF04BD, 0x00010000,
                        nums[0] << 16 | nums[1], nums[2] << 16 | nums[3],
                        nums[0] << 16 | nums[1], nums[2] << 16 | nums[3],
                        0x3F, 0, 0x00040004, 1, 0, 0, 0)  # an application for Windows NT
    table = block("040904B0", b"", 0, True,  # US English, Unicode
                  [block(k, utf16(v), len(v) + 1, True) for k, v in strings.items()])
    return block("VS_VERSION_INFO", fixed, len(fixed), False, [
        block("StringFileInfo", b"", 0, True, [table]),
        block("VarFileInfo", b"", 0, True, [block("Translation", struct.pack("<HH", 0x0409, 0x04B0), 4, False)]),
    ])


def resource_object(ico: bytes, version: str) -> bytes:
    """Packs the icon and version details as a COFF object holding a Windows
    .rsrc section.

    The section is a three-level directory (type -> id -> language) ending in
    data entries. Each data entry's address is filled in by the linker, which
    is what the relocations at the end are for.
    """
    RT_ICON, RT_GROUP_ICON, RT_VERSION, LANG_EN_US = 3, 14, 16, 0x0409
    images = read_ico(ico)

    # The group record lists the images, like the .ico header but with
    # resource ids in place of file offsets.
    group = struct.pack("<HHH", 0, 1, len(images))
    for i, (w, h, colors, planes, bits, img) in enumerate(images, start=1):
        group += struct.pack("<BBBBHHIH", w, h, colors, 0, planes, bits, len(img), i)

    # Everything to store, as {type: {id: data}}; Windows wants both sorted.
    resources = {
        RT_ICON: {i: img for i, (*_, img) in enumerate(images, start=1)},
        RT_GROUP_ICON: {1: group},
        RT_VERSION: {1: version_info(version)},
    }
    types = sorted(resources)
    leaves = [(t, i) for t in types for i in sorted(resources[t])]

    DIR, ENTRY, DATA = 16, 8, 16
    type_dir_off, off = {}, DIR + len(types) * ENTRY
    for t in types:
        type_dir_off[t] = off
        off += DIR + len(resources[t]) * ENTRY
    lang_dirs_off = off
    data_entries_off = lang_dirs_off + len(leaves) * (DIR + ENTRY)
    blobs_off = data_entries_off + len(leaves) * DATA

    def directory(count: int) -> bytes:
        return struct.pack("<IIHHHH", 0, 0, 0, 0, 0, count)

    sub = 0x80000000  # marks "points at another directory"
    out = bytearray(directory(len(types)))
    for t in types:
        out += struct.pack("<II", t, sub | type_dir_off[t])
    for t in types:
        out += directory(len(resources[t]))
        for i in sorted(resources[t]):
            out += struct.pack("<II", i, sub | (lang_dirs_off + leaves.index((t, i)) * (DIR + ENTRY)))
    for n in range(len(leaves)):
        out += directory(1)
        out += struct.pack("<II", LANG_EN_US, data_entries_off + n * DATA)
    assert len(out) == data_entries_off

    blobs = [resources[t][i] for t, i in leaves]
    relocations = []
    pos = blobs_off
    for blob in blobs:
        relocations.append(len(out))  # the address field the linker must fix up
        out += struct.pack("<IIII", pos, len(blob), 0, 0)
        pos += (len(blob) + 7) & ~7
    assert len(out) == blobs_off
    for blob in blobs:
        out += blob + b"\0" * (-len(blob) % 8)
    section = bytes(out)

    IMAGE_FILE_MACHINE_AMD64, IMAGE_REL_AMD64_ADDR32NB = 0x8664, 3
    header_size = 20 + 40
    reloc_off = header_size + len(section)
    symbols_off = reloc_off + 10 * len(relocations)
    coff = struct.pack("<HHIIIHH", IMAGE_FILE_MACHINE_AMD64, 1, 0, symbols_off, 1, 0, 0)
    coff += struct.pack("<8sIIIIIIHHI", b".rsrc", 0, 0, len(section), header_size, reloc_off, 0,
                        len(relocations), 0, 0x40000040)  # initialized data, readable
    coff += section
    for field in relocations:
        coff += struct.pack("<IIH", field, 0, IMAGE_REL_AMD64_ADDR32NB)
    coff += struct.pack("<8sIhHBB", b".rsrc", 0, 1, 0, 3, 0)  # the section's own symbol
    coff += struct.pack("<I", 4)                              # empty string table
    return coff


if __name__ == "__main__":
    version = "0.0.0"
    if "--version" in sys.argv:
        version = sys.argv[sys.argv.index("--version") + 1]
        parts = version.split(".")
        if len(parts) != 3 or not all(p.isdigit() for p in parts):
            sys.exit("version must look like 1.2.3")
    else:
        images = [draw(s) for s in SIZES]
        # Plain bitmaps rather than PNG inside the .ico: every part of Windows reads those.
        images[-1].save("icon.ico", format="ICO", sizes=[(s, s) for s in SIZES], append_images=images[:-1], bitmap_format="bmp")
    ico = open("icon.ico", "rb").read()
    open("rsrc_windows_amd64.syso", "wb").write(resource_object(ico, version))
    print("wrote rsrc_windows_amd64.syso (icon sizes", SIZES, "version", version + ")")
