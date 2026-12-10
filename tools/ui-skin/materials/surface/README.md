# brushed.png

The light and dark detail of the buttons' brushed surface (skinart/surface.py): 160 x 100, grey, 128 = no change,
32 levels = one standard deviation. It repeats sideways without a jump.

Made from the photo set **Metal011** (brushed steel) by ambientCG, https://ambientcg.com/view?id=Metal011, licensed
CC0 1.0 (public domain, https://docs.ambientcg.com/license/): its 1K JPG colour and roughness maps, with

    surface.make_detail(Path("Metal011_1K-JPG_Color.jpg"), Path("Metal011_1K-JPG_Roughness.jpg")).save(surface.DETAIL_DIR / "brushed.png")

(crop x0=600, y0=300, 360 px wide). Owner's pick on 2026-12-09, canvas board S12 "Brushed (Metal011)".

# wood.png

The grain on the world screen's top bar (owner 2026-12-09: "for top bar let's use light wood (wood095)", then "or
use this" on the first preview): 320 x 64, grey, same scale. The grain runs sideways; the tile is the whole photo at
the preview's scale, 3 times flatter so the grain shows as long straight streaks, so it repeats without a
jump. The game tiles it at its own width and cuts the last tile off
(skin key `bandCrop`). Made from **Wood095** by ambientCG, https://ambientcg.com/view?id=Wood095, CC0 1.0: its 1K
JPG colour map, with

    surface.make_wood_detail(Path("Wood095_1K-JPG_Color.jpg")).save(surface.DETAIL_DIR / "wood.png")
