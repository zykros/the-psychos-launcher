"""Draws The Psychos icon (the green pixel face from the launcher's header).

    python3 tools/make_icon.py

writes two files in the repository root:

  icon.ico                   the icon in every size Windows uses
  rsrc_windows_amd64.syso    the same icon as a Windows resource object

Go links any .syso file in the package into the program automatically, and
the _windows_amd64 suffix limits it to the Windows build, so that second file
is what puts the icon on ThePsychos-windows.exe. Needs Pillow (pip install pillow).
"""
import struct

from PIL import Image, ImageDraw

LIME, INK = (182, 255, 60, 255), (14, 11, 20, 255)
# Dark pixels on the 16x16 grid: one square eye, one crossed eye, a zigzag grin.
PIXELS = [(x, y) for x in (3, 4, 5) for y in (4, 5, 6)]
PIXELS += [(10, 4), (12, 4), (11, 5), (10, 6), (12, 6)]
PIXELS += [(x, 10 if x % 2 else 11) for x in range(3, 13)]
SIZES = [16, 20, 24, 32, 40, 48, 64, 128, 256]


def draw(size: int) -> Image.Image:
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


def resource_object(ico: bytes) -> bytes:
    """Packs an .ico as a COFF object holding a Windows .rsrc section.

    The section is a three-level directory (type -> id -> language) ending in
    data entries. Each data entry's address is filled in by the linker, which
    is what the relocations at the end are for.
    """
    RT_ICON, RT_GROUP_ICON, LANG_EN_US = 3, 14, 0x0409
    images = read_ico(ico)
    n = len(images)

    # The group record lists the images, like the .ico header but with
    # resource ids in place of file offsets.
    group = struct.pack("<HHH", 0, 1, n)
    for i, (w, h, colors, planes, bits, img) in enumerate(images, start=1):
        group += struct.pack("<BBBBHHIH", w, h, colors, 0, planes, bits, len(img), i)
    blobs = [img for *_, img in images] + [group]

    def directory(ids):
        return struct.pack("<IIHHHH", 0, 0, 0, 0, 0, len(ids))

    DIR, ENTRY, DATA = 16, 8, 16
    # Offsets of each part, in the order they are written.
    root_off = 0
    icon_dir_off = root_off + DIR + 2 * ENTRY
    group_dir_off = icon_dir_off + DIR + n * ENTRY
    lang_dirs_off = group_dir_off + DIR + 1 * ENTRY      # n + 1 language directories
    data_entries_off = lang_dirs_off + (n + 1) * (DIR + ENTRY)
    blobs_off = data_entries_off + (n + 1) * DATA

    sub = 0x80000000  # marks "points at another directory"
    out = bytearray()
    out += directory([RT_ICON, RT_GROUP_ICON])
    out += struct.pack("<II", RT_ICON, sub | icon_dir_off)
    out += struct.pack("<II", RT_GROUP_ICON, sub | group_dir_off)
    out += directory(range(n))
    for i in range(n):
        out += struct.pack("<II", i + 1, sub | (lang_dirs_off + i * (DIR + ENTRY)))
    out += directory([1])
    out += struct.pack("<II", 1, sub | (lang_dirs_off + n * (DIR + ENTRY)))
    for i in range(n + 1):
        out += directory([LANG_EN_US])
        out += struct.pack("<II", LANG_EN_US, data_entries_off + i * DATA)
    assert len(out) == data_entries_off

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
    images = [draw(s) for s in SIZES]
    # Plain bitmaps rather than PNG inside the .ico: every part of Windows reads those.
    images[-1].save("icon.ico", format="ICO", sizes=[(s, s) for s in SIZES], append_images=images[:-1], bitmap_format="bmp")
    ico = open("icon.ico", "rb").read()
    open("rsrc_windows_amd64.syso", "wb").write(resource_object(ico))
    print("wrote icon.ico and rsrc_windows_amd64.syso with sizes", SIZES)
