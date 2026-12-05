"""Android-style .9.png files as libGDX's TexturePacker reads them.

The image gets a 1-px transparent border. Black pixels on the top and left edges mark the one stretchable run per
axis (libGDX supports exactly one); black pixels on the bottom and right edges mark where content goes (padding).
All numbers are (left, top, right, bottom) in source pixels.
"""
from pathlib import Path

from PIL import Image

BLACK = (0, 0, 0, 255)


def write_ninepatch(img: Image.Image, stretch, pad, path: Path) -> None:
    img = img.convert("RGBA")
    w, h = img.size
    sl, st, sr, sb = stretch
    pl, pt, pr, pb = pad
    if sl + sr >= w or st + sb >= h:
        raise ValueError(f"{path.name}: stretch margins {stretch} leave nothing to stretch in {w}x{h}")
    if pl + pr >= w or pt + pb >= h:
        raise ValueError(f"{path.name}: padding {pad} leaves no content area in {w}x{h}")
    out = Image.new("RGBA", (w + 2, h + 2), (0, 0, 0, 0))
    out.paste(img, (1, 1))
    for x in range(sl, w - sr):
        out.putpixel((x + 1, 0), BLACK)
    for y in range(st, h - sb):
        out.putpixel((0, y + 1), BLACK)
    for x in range(pl, w - pr):
        out.putpixel((x + 1, h + 1), BLACK)
    for y in range(pt, h - pb):
        out.putpixel((w + 1, y + 1), BLACK)
    path.parent.mkdir(parents=True, exist_ok=True)
    out.save(path)


def _run(marks):
    """(before, after) of the single marked run in a list of booleans, or None"""
    idx = [i for i, m in enumerate(marks) if m]
    if not idx:
        return None
    return idx[0], len(marks) - 1 - idx[-1]


def read_ninepatch(path):
    """(image without border, stretch, pad); pad is None when the file has no padding markers."""
    full = Image.open(path).convert("RGBA")
    w, h = full.size
    px = full.load()
    marked = lambda p: p[3] > 0
    top = _run([marked(px[x, 0]) for x in range(1, w - 1)])
    left = _run([marked(px[0, y]) for y in range(1, h - 1)])
    bottom = _run([marked(px[x, h - 1]) for x in range(1, w - 1)])
    right = _run([marked(px[w - 1, y]) for y in range(1, h - 1)])
    img = full.crop((1, 1, w - 1, h - 1))
    stretch = (top[0], left[0], top[1], left[1])
    pad = None
    if bottom or right:
        bx = bottom or top
        ry = right or left
        pad = (bx[0], ry[0], bx[1], ry[1])
    return img, stretch, pad
