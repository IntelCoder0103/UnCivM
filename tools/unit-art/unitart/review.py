"""Contact sheet for the owner's review of one batch."""
from pathlib import Path

from PIL import Image, ImageDraw

from unitart.imageops import composite
from unitart.place import CANVAS

ROW_H = 200
TILE_W = 192  # a hex at medium zoom on a phone (3x the 64 px source tile)
CIVS = [("Rome", (70, 0, 118), (240, 199, 0)), ("Japan", (255, 255, 255), (184, 0, 0)),
        ("Mongolia", (81, 0, 9), (255, 120, 0))]
BG, INK, WARN = (238, 235, 228, 255), (31, 29, 26, 255), (180, 40, 20, 255)


def _layers(map_dir: Path, name: str):
    load = lambda stem: Image.open(map_dir / f"{stem}.png").convert("RGBA") if (map_dir / f"{stem}.png").exists() \
        else Image.new("RGBA", CANVAS, (0, 0, 0, 0))
    return load(name), load(f"{name}-1"), load(f"{name}-2")


def _on_tile(sprites: list, tile_path: Path) -> Image.Image:
    tile = Image.open(tile_path).convert("RGBA")
    th = round(TILE_W * tile.height / tile.width)
    canvas = tile.resize((TILE_W, th), Image.NEAREST)
    for s in sprites:  # sprites are drawn at the tile's width, like TileLayer.setHexagonSize
        canvas.alpha_composite(s.resize((TILE_W, round(s.height * TILE_W / s.width)), Image.LANCZOS), (0, 0))
    return canvas


def _fit(img: Image.Image, box: int) -> Image.Image:
    k = min(box / img.width, box / img.height)
    return img.resize((max(1, round(img.width * k)), max(1, round(img.height * k))), Image.LANCZOS)


def contact_sheet(batch_dir: Path, units: list, android_dir: Path, warnings: dict = None) -> Path:
    batch_dir, warnings = Path(batch_dir), warnings or {}
    tiles = Path(android_dir) / "Images.Tilesets/TileSets/HexaRealm/Tiles"
    tile_for = lambda u: tiles / ("Coast.png" if u.kind == "ship" else "Grassland.png")
    map_dir = batch_dir / "map"
    width = 180 + (TILE_W + 16) * 4 + 160 + 88 + 44 + 48 + 320
    sheet = Image.new("RGBA", (width, ROW_H * (len(units) + 1)), BG)
    d = ImageDraw.Draw(sheet)
    d.text((16, 12), f"{batch_dir.name}: cut-out | on map | Rome | Japan | Mongolia | portrait 160/88/44", fill=INK)

    military = [u for u in units if u.map_sprite and u.side == "military" and u.kind != "ship"]
    civilian = [u for u in units if u.map_sprite and u.side == "civilian" and u.kind != "ship"]
    if military and civilian:  # escort check: both sprites on one land tile
        pair = [composite(*_layers(map_dir, u.name), CIVS[0][1], CIVS[0][2]) for u in (military[0], civilian[0])]
        sheet.alpha_composite(_on_tile(pair, tiles / "Grassland.png"), (180, 30))
        d.text((16, 90), f"escort: {military[0].name} + {civilian[0].name}", fill=INK)

    for row, u in enumerate(units, start=1):
        y = ROW_H * row
        d.text((16, y + 8), u.name, fill=INK)
        cut = batch_dir / "cutout" / f"C-{u.name}.png"
        if cut.exists():
            sheet.alpha_composite(_fit(Image.open(cut).convert("RGBA"), 150), (16, y + 30))
        x = 180
        if u.map_sprite:
            base, inner, outer = _layers(map_dir, u.name)
            variants = [composite(base, inner, outer, (47, 93, 216), (242, 193, 78))] + \
                       [composite(base, inner, outer, o, i) for _, o, i in CIVS]
            for v in variants:
                sheet.alpha_composite(_on_tile([v], tile_for(u)), (x, y + 16))
                x += TILE_W + 16
        else:
            d.text((x, y + 80), "air unit: portrait only", fill=INK)
            x += (TILE_W + 16) * 4
        portrait = batch_dir / "portrait" / f"{u.name}.png"
        if portrait.exists():
            p = Image.open(portrait).convert("RGBA")
            for size in (160, 88, 44):
                sheet.alpha_composite(p.resize((size, size), Image.LANCZOS), (x, y + 20))
                x += size + 16
        for n, w in enumerate(warnings.get(u.name, [])):
            d.text((x, y + 30 + 18 * n), "WARNING: " + w, fill=WARN)
    out = batch_dir / "review.png"
    sheet.save(out)
    return out
