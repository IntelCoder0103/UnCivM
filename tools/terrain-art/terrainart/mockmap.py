"""Review map rendered from the real Modern tileset files, drawn in the engine's layer order."""
import math
from pathlib import Path

from PIL import Image

from terrainart.geometry import DIRECTIONS, TILE
from terrainart.ground import WATER
from terrainart.tileset import rule_variants
from unitart.imageops import composite

W, H = TILE
NEIGHBOUR = {"Top": (0, -1), "TopRight": (1, -1), "BottomRight": (1, 0),
             "Bottom": (0, 1), "BottomLeft": (-1, 1), "TopLeft": (-1, 0)}
ROME = ((70, 0, 118), (240, 199, 0))


def _terrain(q: int, r: int) -> str:
    if q == -3 or (q == -2 and r <= 0):
        return "Ocean"
    if q == -2 or (q == -1 and r >= 2):
        return "Coast"
    if (q, r) == (1, 0):
        return "Lakes"
    if r <= -2 and q >= 1:
        return "Mountain" if (q, r) == (2, -2) else ("Snow" if r == -3 else "Tundra")
    s = q + r
    return "Desert" if s >= 2 else ("Plains" if s >= 0 else "Grassland")


# (q, r) -> (terrain, features, rivers, units); features use the Modern rule variants
MAP = {}
for q in range(-3, 4):
    for r in range(-3, 4):
        if abs(q + r) <= 3:
            MAP[(q, r)] = (_terrain(q, r), [], [], [])
for key, feats in {(0, -2): ["Forest"], (1, -1): ["Hill", "Forest"], (-1, 0): ["Hill"], (0, 2): ["Jungle"],
                   (-1, 1): ["Marsh"], (3, -3): ["Hill"], (2, 1): ["Hill"]}.items():
    MAP[key][1].extend(feats)
MAP[(0, 0)][2].append("River-Bottom")
MAP[(0, 1)][2].append("River-BottomRight")
MAP[(0, -1)][3].append(("Warrior", ROME))
MAP[(-1, 2)][3].append(("Work Boats", ROME))
MAP[(1, 1)][3].extend([("Settler", ROME), ("Spearman", ROME)])


def _load(root: Path, rel: str):
    path = root / f"{rel}.png"
    return Image.open(path).convert("RGBA") if path.exists() else None


def _matches(names: set, flt: str) -> bool:
    """The engine's quick edge filter: one of the tile's terrain names (ground or feature), or the base terrain's type."""
    return flt in names or flt == ("Water" if names & WATER else "Land")


def _edge_variant(count: int, a: tuple, b: tuple) -> int:
    """One border shape per shared edge, the same for both tiles (as the engine's edgeVariantIndex; any symmetric
    pick will do for the review map)."""
    first, second = sorted((a, b))
    return (first[0] * 73856093 ^ first[1] * 19349663 ^ second[0] * 83492791 ^ second[1] * 50331653) % max(count, 1)


def _edges(root: Path, q: int, r: int, terrain: str) -> list:
    """Every installed edge image whose origin filter matches this tile and neighbour filter the neighbour
    there, as the engine's TileLayerTerrain.getMatchingEdges does (Edges/<Name>-<Origin>-<Neighbour>-<Dir>), in the
    border shape (Name, Name2, ...) the engine would pick for that shared edge."""
    pieces = [p.stem.split("-") for p in sorted((root / "Edges").glob("*.png"))]
    here = {terrain, *MAP[(q, r)][1]}
    names = []
    for d in DIRECTIONS:
        dq, dr = NEIGHBOUR[d]
        nb = MAP.get((q + dq, r + dr))
        if not nb:
            continue
        there = {nb[0], *nb[1]}
        for parts in pieces:
            if len(parts) == 4 and parts[3] == d and _matches(here, parts[1]) and _matches(there, parts[2]):
                name = "-".join(parts)
                count = 1 + sum(1 for i in range(2, 10) if (root / f"Edges/{name}{i}.png").exists())
                v = _edge_variant(count, (q, r), (q + dq, r + dr))
                names.append("Edges/" + name + ("" if v == 0 else str(v + 1)))
    return names


def variant_for(q: int, r: int, count: int) -> int:
    """Variant index like the engine: with 6 variants (variantColoring) the class is (q - r) mod 3, which differs
    for every pair of neighbours in this axial layout; otherwise a fixed pseudo-random pick."""
    if count % 3 == 0:
        return ((q - r) % 3) + 3 * ((q * 31 + r * 17) % (count // 3))
    return (q * 31 + r * 17) % count


def _variant(root: Path, name: str, q: int, r: int) -> str:
    """The numbered variant of one layer image, picked like the engine does for every layer."""
    count = sum(1 for i in range(1, 10) if (root / f"Tiles/{name if i == 1 else name + str(i)}.png").exists())
    variant = variant_for(q, r, max(count, 1))
    pick = name if variant == 0 else f"{name}{variant + 1}"
    return pick if (root / f"Tiles/{pick}.png").exists() else name


def _layers(root: Path, q: int, r: int) -> list:
    terrain, feats, rivers, _ = MAP[(q, r)]
    key = "+".join([terrain] + feats)
    layers = rule_variants().get(key, [terrain] + feats)
    tiles = [f"Tiles/{_variant(root, layers[0], q, r)}"] + _edges(root, q, r, terrain)
    tiles += [f"Tiles/{_variant(root, n, q, r)}" for n in layers[1:]]
    return tiles + [f"Tiles/{n}" for n in rivers]


def render_mock(tileset_root: Path, units_dir: Path = None) -> Image.Image:
    root = Path(tileset_root)
    pos = {k: (k[0] * 0.75 * W, (k[1] + k[0] / 2) * H) for k in MAP}
    pad = 60
    minx, miny = min(x for x, _ in pos.values()), min(y for _, y in pos.values())
    canvas = Image.new("RGBA", (int(max(x for x, _ in pos.values()) - minx + W + 2 * pad),
                                int(max(y for _, y in pos.values()) - miny + H + 2 * pad)), (36, 40, 44, 255))
    order = sorted(MAP, key=lambda k: (pos[k][1], k[0]))  # back (top) to front (bottom)
    origin = {k: (int(pos[k][0] - minx + pad), int(pos[k][1] - miny + pad)) for k in MAP}
    for k in order:  # terrain of every tile first ...
        x0, y0 = origin[k]
        for rel in _layers(root, *k):
            img = _load(root, rel)
            if img is None:
                continue  # like the engine: missing images are skipped
            img = img.resize((W, round(img.height * W / img.width)), Image.LANCZOS)
            canvas.alpha_composite(img, (x0, y0 + H - img.height))  # anchored at the bottom, like setHexagonSize
    _draw_road_and_border(canvas, root, pos, minx, miny, pad)
    if units_dir:  # ... then units in their own layer on top, as the game's TileMapLayer groups do
        load = lambda stem: _load(Path(units_dir), stem) or Image.new("RGBA", TILE)
        for k in order:
            for name, civ in MAP[k][3]:
                sprite = composite(load(name), load(f"{name}-1"), load(f"{name}-2"), civ[0], civ[1])
                canvas.alpha_composite(sprite.resize(TILE, Image.LANCZOS), origin[k])
    return canvas


def _draw_road_and_border(canvas, root, pos, minx, miny, pad):
    road = _load(root, "Road")
    if road:
        (ax, ay), (bx, by) = pos[(0, -1)], pos[(1, -1)]
        ax, ay, bx, by = ax - minx + pad + W / 2, ay - miny + pad + H / 2, bx - minx + pad + W / 2, by - miny + pad + H / 2
        length, angle = math.hypot(bx - ax, by - ay), math.degrees(math.atan2(-(by - ay), bx - ax))
        r = road.resize((round(length), round(H * 0.09)), Image.LANCZOS).rotate(angle, expand=True, resample=Image.BICUBIC)
        canvas.alpha_composite(r, (int((ax + bx) / 2 - r.width / 2), int((ay + by) / 2 - r.height / 2)))
    border = _load(root, "Borders/ConvexOuter")
    if border:
        x0, y0 = pos[(1, 1)][0] - minx + pad, pos[(1, 1)][1] - miny + pad
        b = border.resize((round(W / 2), round(W / 2 * border.height / border.width)), Image.LANCZOS)
        tinted = composite(Image.new("RGBA", b.size), Image.new("RGBA", b.size), b, ROME[0], ROME[1])
        canvas.alpha_composite(tinted, (int(x0 + W / 4), int(y0 + H - tinted.height)))
