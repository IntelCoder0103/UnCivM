"""Realistic towns (owner 2026-12-16): one look per region for the Ancient and Medieval eras, four shared looks for
the Industrial era, and for the Modern era one town and one capital per region drawn from real city scenes of today. The game finds `City center-<style>-<era>`, where style is the nation's region
(Nations.json "style"), trying the current era and then older ones; Classical falls back to Ancient, Renaissance to
Medieval, Atomic and later to Modern. Towns are drawn 1.5x and above all ground (tileset drawnAboveTerrain)."""

PHASE = 6
ERAS = ("Ancient era", "Medieval era", "Industrial era", "Modern era")

STYLES = ["Northern Europe", "Mediterranean", "Middle East", "East Asia", "South Asia", "Africa", "Americas",
          "Steppe and Woodland", "Pacific"]

# Industrial towns look much alike everywhere: four looks, each region uses its group's
GROUPS = ["Western", "Middle East", "Asia", "Africa"]
GROUP_OF = {"Northern Europe": "Western", "Mediterranean": "Western", "Americas": "Western",
            "Steppe and Woodland": "Western", "Pacific": "Western", "Middle East": "Middle East",
            "East Asia": "Asia", "South Asia": "Asia", "Africa": "Africa"}

# nations without a region (mods) get these plain towns
PLAIN = {"City center": "City center-Northern Europe-Ancient era",
         "City center-Medieval era": "City center-Northern Europe-Medieval era",
         "City center-Industrial era": "City center-Western-Industrial era",
         "City center-Modern era": "City center-Northern Europe-Modern era"}

AIR = ("a real place seen from a high aircraft at 35-45 degrees, like an actual aerial photograph: true-to-life "
       "weathered materials in varied natural colours (grey and ochre stone, dark aged timber, faded straw thatch, "
       "lime-washed walls), real soft sun shadows and dust; NOT a miniature, model, diorama, clay "
       "figure, board-game piece or 3D render")
FULL = ("10 to 13 buildings in all, set close together along winding dirt lanes in a loose, irregular, grown-over-time "
        "layout (not a grid, not a circle), with small yards and kitchen gardens between them; the town is mostly roofs, lanes and yards: at most one or two small trees, only at the town's edge, none hiding a building, in full leaf with no bare branches or fine twigs; each building "
        "still a clear simple shape with a distinct roof, readable when the town is shrunk to 120 px wide; the main "
        "landmark is clearly the largest, about a quarter of the town's width; no tiny cluttered houses; every building whole: "
        "no building cut off, sliced or cropped by a straight line at the town's edge, the outermost houses stand "
        "complete with a little open ground beyond them; NO town wall, palisade, rampart or gate of any kind; the edge is loose and irregular: outer houses, kitchen gardens, low "
        "fences and paths thin out into the fields; the town stands FLAT on the ground with NO raised "
        "base, plinth, mound or cut-away earth edge")

LOOKS = {
    ("Northern Europe", "Ancient era"): "an ancient northern European village: a large timber longhall with a steep "
        "thatched roof as the landmark, a wooden watchtower, round and long houses with thatched roofs, wattle "
        "fences, an oak",
    ("Mediterranean", "Ancient era"): "an ancient Mediterranean town: a large columned stone assembly hall with a "
        "low tiled roof as the landmark, whitewashed stone houses with terracotta tiled roofs around small "
        "courtyards, a cypress",
    ("Middle East", "Ancient era"): "an ancient Mesopotamian town: a large stepped mud-brick terrace with a palace "
        "on top as the landmark, flat-roofed mud-brick houses of different heights, small irrigated gardens, a "
        "date palm",
    ("East Asia", "Ancient era"): "an ancient East Asian town: a large wooden palace hall with a hipped tiled roof on "
        "a rammed-earth terrace as the landmark, a wooden tower, timber houses with grey tiled and thatched roofs, "
        "small vegetable plots, a pine",
    ("South Asia", "Ancient era"): "an ancient South Asian brick town: a large baked-brick hall beside a big stepped "
        "water tank as the landmark, flat-roofed baked-brick houses along crooked lanes, a banyan",
    ("Africa", "Ancient era"): "an ancient West African town: a large mud-brick palace with wooden beams sticking "
        "out of it as the landmark, round mud houses with conical thatched roofs and some flat-roofed houses, "
        "millet plots, a baobab",
    ("Americas", "Ancient era"): "an ancient Mesoamerican town: a large stepped stone pyramid with a small "
        "flat-roofed building on top as the landmark, a small plaza, thatched-roof houses on low stone platforms, "
        "maize gardens",
    ("Steppe and Woodland", "Ancient era"): "an ancient frontier settlement: a large timber great-lodge with a curved "
        "bark roof as the landmark, a wooden lookout tower, round felt tents and long bark-roofed houses, a few "
        "horses, a birch",
    ("Pacific", "Ancient era"): "an ancient Pacific island town: a large meeting house with a tall steep thatched "
        "roof on wooden posts as the landmark, thatched houses on low stone platforms, a palm, outrigger canoes "
        "drawn up on a strip of sand at one edge",
    ("Northern Europe", "Medieval era"): "a real medieval market town: a large stone church with a tall bell tower as "
        "the landmark, a stone manor house, timber-framed houses with steep red-brown tiled roofs along a crooked "
        "market street, small orchards beyond the last houses",
    ("Mediterranean", "Medieval era"): "a medieval Mediterranean town: a large stone palace with a tall square bell "
        "tower as the landmark, a domed hall, houses with terracotta tiled roofs and pale stone fronts, a "
        "cypress",
    ("Middle East", "Medieval era"): "a real old desert town: a large domed hall with arches as the landmark, a tall "
        "slender tower, flat-roofed mud-brick houses in ochre and white of different heights, a small palm garden "
        "with a well",
    ("East Asia", "Medieval era"): "a real old East Asian town: a large hall with a sweeping curved dark grey tiled "
        "roof on a stone terrace as the landmark, a tall wooden pagoda, courtyard houses with curved grey roofs and "
        "white plaster, a pine",
    ("South Asia", "Medieval era"): "a medieval South Asian town: a large sandstone palace with domed open pavilions "
        "on its roof as the landmark, a tall tiered stone temple-like tower, flat-roofed houses with carved wooden "
        "balconies, a stepwell, a mango tree",
    ("Africa", "Medieval era"): "a medieval Sahel town: a large mud-brick palace with tall buttresses and wooden "
        "beams sticking out as the landmark, two-storey flat-roofed mud-brick houses and some round thatched houses, "
        "an acacia",
    ("Americas", "Medieval era"): "a real old Mesoamerican stone town: a large stepped stone pyramid with a shrine on "
        "top as the landmark, a small paved plaza in front of it, whitewashed flat-roofed stone houses of different "
        "sizes, low stone terraces with small maize gardens",
    ("Steppe and Woodland", "Medieval era"): "a medieval frontier town: a large wooden palace hall with a carved roof "
        "as the landmark, a wooden tower, log houses and several large round felt tents, horse pens, a birch",
    ("Pacific", "Medieval era"): "a medieval Pacific island town: a large chief's house with a very tall steep "
        "thatched roof as the landmark, platforms of fitted dark basalt, thatched houses, a palm, a small "
        "harbour with canoes at one edge",
    ("Western", "Industrial era"): "an industrial-era town: a large brick town hall with a clock tower as the "
        "landmark, a brick factory with two tall smoking chimneys, terraced brick houses with slate roofs, a railway "
        "station with a short train",
    ("Middle East", "Industrial era"): "an industrial-era Middle Eastern town: a large stone government building "
        "with a dome and a clock tower as the landmark, a factory with a chimney, flat-roofed stone houses and a "
        "covered market, a railway station, a palm",
    ("Asia", "Industrial era"): "an industrial-era Asian town: a large brick and timber government hall with a "
        "curved tiled roof and a clock tower as the landmark, a brick factory with chimneys, houses with grey tiled "
        "roofs, a railway station with a short train",
    ("Africa", "Industrial era"): "an industrial-era African town: a large stone and brick government hall with a "
        "shaded veranda and a clock tower as the landmark, a factory with a chimney, houses with metal and thatched "
        "roofs, a railway station, an acacia",




}

# Capitals look grander than the era's other towns (owner 2026-12-16: "let's just draw capital look for modern and
# industral era, skip other eras"); the game shows `<town>-Capital` for a capital where it exists
CAPITAL_PHASE = 7
CAPITAL_FULL = FULL.replace("about a quarter of the town's width", "about a third of the town's width")
CAPITAL_LOOKS = {
    ("Western", "Industrial era"): "an industrial-era capital city: a grand stone parliament with a large dome and a "
        "tall clock tower as the landmark, a great railway terminus with an iron and glass roof and a train, a square "
        "with a fountain, stately stone government buildings and brick terraces, a factory chimney at the edge",
    ("Middle East", "Industrial era"): "an industrial-era Middle Eastern capital city: a grand stone palace with "
        "several domes and a tall clock tower as the landmark, a large covered bazaar, a railway station with a "
        "train, stone mansions with arched windows, flat-roofed houses, a palm",
    ("Asia", "Industrial era"): "an industrial-era Asian capital city: a grand palace hall with sweeping curved "
        "tiled roofs on a stone terrace beside a brick government building with a clock tower as the landmark, a large "
        "railway station with a train, brick offices, houses with grey tiled roofs",
    ("Africa", "Industrial era"): "an industrial-era African capital city: a grand colonnaded stone government "
        "palace with a dome and a clock tower as the landmark, a large market hall, a railway station with a train, "
        "stone and brick offices with verandas, houses with metal roofs, an acacia",




}

# the realistic units' look (unit-art STYLE_R_TEXT, owner 2026-12-16: "compared to our unit style")
UNIT_REFERENCE = "tools/unit-art/reference/realistic.png"  # a crop of the day start screen, a film still
STYLE = ("realistic and natural, like a wide aerial shot from a live-action historical film (the attached reference is "
         "the game's start screen, a still from that film): full-size real places photographed on location at true "
         "scale, not a scale model, toy or miniature, no 3D-render or plastic look; real materials with honest light - "
         "weathered stone, aged timber with grain and splits, faded and patchy straw thatch, lime-washed and mud-brick "
         "walls with stains, clay tiles with moss and uneven roof lines, dirt paths, mud and water marks low down; "
         "NO base, plinth or stand, no cartoon shine, no black outlines. Natural daylight from the upper left with "
         "true-to-life exposure and colour, as in the film still: not brightened, saturated or glowing, and not gloomy "
         "either")
REFERENCE_LINE = ("Match the realistic look, light, exposure and colours of the attached film still exactly, but draw "
                  "only the towns listed above, each alone on the flat magenta.")


# Modern era (owner 2026-12-16: "all modern cities looks same or similar, not realistic, can you repaint it from real
# city scene? so all looks unique"): each region its own town and capital, as streets of today look there; streets,
# concrete and glass in place of the village words (dirt lanes, kitchen gardens, thatch)
MODERN_PHASE = 8
MODERN_AIR = ("a real place seen from a high aircraft at 35-45 degrees, like an actual aerial photograph: true-to-life "
              "materials in varied natural colours (concrete, glass reflecting the sky, brick, render, steel, asphalt "
              "with road markings), real soft sun shadows and haze; NOT a miniature, model, diorama, board-game piece or "
              "3D render")
MODERN_FULL = ("10 to 13 buildings in all, along a few real streets in the layout typical of that place, with cars, "
               "pavements and small paved squares between them; the town is mostly roofs, streets and squares: at most "
               "one or two small trees, none hiding a building, in full leaf with no bare branches or fine twigs; each "
               "building still a clear simple shape, readable when the town is shrunk to 120 px wide; the main landmark "
               "is clearly the largest, about a quarter of the town's width; the landmark stands in the middle and "
               "dominates the town, far bigger and taller than any other building, the rest smaller and gathered "
               "around it; no tiny cluttered buildings; every building "
               "whole: no building cut off, sliced or cropped by a straight line at the town's edge, the outermost "
               "buildings stand complete with a little open ground beyond them; NO town wall, fence line or gate of any "
               "kind; the edge is loose and irregular, not a round or circular patch: low buildings, yards and car parks "
               "thin out into the fields, and every street ends inside the town or narrows into dirt tracks that fade "
               "into the fields, so the town blends naturally into the open land around it; no road, street or flyover "
               "cut off at the town's edge; the town stands FLAT on the ground with NO raised base, plinth, mound or "
               "cut-away earth edge")
MODERN_CAPITAL_FULL = MODERN_FULL.replace("about a quarter of the town's width", "about a third of the town's width")
MODERN_STYLE = ("realistic and natural, like a wide aerial shot from a live-action film set today (the attached "
                "reference is the game's start screen: match its light and colour, not its period): full-size real "
                "places photographed on location at true scale, not a scale model, toy or miniature, no 3D-render or "
                "plastic look; real materials with honest light - concrete with stains and patching, glass with real "
                "reflections, faded paint and render, dusty asphalt, rooftop clutter (water tanks, aerials, air "
                "conditioners); NO base, plinth or stand, no cartoon shine, no black outlines. Natural daylight from "
                "the upper left with true-to-life exposure and colour, as in the film still: not brightened, saturated "
                "or glowing, and not gloomy either")
MODERN_LOOKS = {
    "Northern Europe": "a real northern European city of today: a large modern town hall of glass and pale timber "
        "with a tall clock-tower-like glass block as the landmark, around it four- and five-storey apartment blocks "
        "of dark brick and pale render, a few mid-rise glass offices, a street with a tram line and bicycle lanes; no "
        "old or traditional houses",
    "Mediterranean": "a real southern European seaside city of today: a large modern glass and white stone civic "
        "building with a tall glass atrium as the landmark, around it white and cream concrete apartment blocks with "
        "deep balconies, shutters and flat roofs with water heaters, a promenade road with cars and scooters; no old "
        "or traditional houses",
    "Middle East": "a real Gulf city of today: a few very tall glass skyscrapers with angled and twisted shapes, the "
        "tallest as the landmark, sand-coloured modern apartment blocks with flat roofs, a wide multi-lane highway "
        "with cars, a palm; no old or traditional houses",
    "East Asia": "a real dense east Asian city of today: a tight cluster of slim glass and white-tiled towers of mixed "
        "heights, the tallest as the landmark, lit shop signs on the lower floors, an elevated railway on concrete "
        "pillars, narrow streets packed with cars and buses; no old or traditional houses",
    "South Asia": "a real busy south Asian city of today: dense four- to eight-storey concrete blocks painted in faded "
        "pastel colours with black water tanks on every roof, one glass office tower as the landmark, a concrete "
        "flyover, a crowded road with buses, cars and auto-rickshaws; no old or traditional houses",
    "Africa": "a real east or west African city centre of today: a few glass and concrete office towers, the tallest "
        "as the landmark, concrete apartment blocks with painted facades and metal roofs, a busy roundabout with "
        "white minibuses, street stalls under umbrellas, an acacia; no old or traditional houses",
    "Americas": "a real American downtown of today: tall glass and steel skyscrapers on a straight street grid, the "
        "tallest as the landmark, a multi-storey parking garage, wide streets with yellow road markings and cars, a "
        "highway ramp at the edge; no old or traditional houses",
    "Steppe and Woodland": "a real eastern European or central Asian city of today: long nine-storey concrete panel "
        "apartment blocks in rows, one tall glass tower with a spire as the landmark, a very wide boulevard with "
        "trolleybuses and cars, a large paved square; no old or traditional houses",
    "Pacific": "a real Pacific island town of today: low two- to five-storey painted concrete buildings "
        "and corrugated metal roofs, a modern government office block as the landmark, mid-rise hotels, a concrete "
        "harbour pier with small boats, a palm; no old or traditional houses",
}
MODERN_CAPITAL_LOOKS = {
    "Northern Europe": "a real northern European capital of today: a large stone parliament with a copper-green roof "
        "and a tall clock tower joined to a big curved glass concert hall, together the landmark, around them brick "
        "and render apartment blocks, a wide square, a street with a tram line; no old or traditional houses",
    "Mediterranean": "a real southern European capital of today: a large pale stone parliament with a long "
        "colonnade and a broad glass roof as the landmark, a few glass office towers behind it, cream apartment "
        "blocks with balconies, a wide palm-lined boulevard with cars and scooters; no old or traditional houses",
    "Middle East": "a real Gulf capital of today: one supertall glass skyscraper with a needle spire as the landmark, a "
        "large white modern palace with domes, glass towers, sand-coloured blocks, a palm-lined highway with cars; no "
        "old or traditional houses",
    "East Asia": "a real east Asian capital of today: one supertall tapered glass tower as the landmark, a dense "
        "cluster of glass towers, a large modern government hall on a wide paved plaza, an elevated expressway with "
        "cars; no old or traditional houses",
    "South Asia": "a real south Asian capital of today: a large red and cream sandstone government building with a "
        "dome as the landmark, glass office towers behind it, pastel concrete blocks with roof water tanks, a wide "
        "avenue with buses and cars; no old or traditional houses",
    "Africa": "a real African capital of today: a modern parliament with a dome as the landmark in front of a cluster "
        "of glass skyscrapers, a wide paved plaza, concrete office and apartment blocks, a boulevard with cars and "
        "minibuses; no old or traditional houses",
    "Americas": "a real big American capital city of today, a dense downtown: skyscrapers of glass, steel and stone "
        "packed edge to edge in different heights, the tallest a slim glass tower rising from a modern civic centre "
        "as the landmark, the other buildings ten to thirty storeys, no empty lots between them; busy straight "
        "multi-lane streets crowded with cars, yellow taxis and buses, crosswalks and traffic lights, a small paved "
        "civic square with a fountain at the tower's foot; no old or traditional houses",
    "Steppe and Woodland": "a real central Asian or eastern European capital of today: a tall glass tower with a "
        "crown-shaped top and a large government palace with a blue dome, together the landmark, rows of concrete "
        "apartment blocks, a very wide boulevard with cars and trolleybuses; no old or traditional houses",
    "Pacific": "a real Pacific island capital of today: a modern parliament with a high sweeping roof shaped like a "
        "traditional meeting house as the landmark, low concrete offices with metal roofs, a hotel, a harbour with a "
        "concrete pier and boats, a palm; no old or traditional houses",
}


def _name(region: str, era: str) -> str:
    return f"City center-{region}-{era}"


def _entry(label: str, image: str, phase: int, look: str, full: str, air: str = AIR, style: str = STYLE) -> dict:
    return {"label": label, "image": image, "phase": phase, "kind": "city", "look": look,
            "look-Realistic": f"{look}; {air}; {full}", "edge-Realistic": "dissolve-foot",
            "reference-Realistic": UNIT_REFERENCE, "style-Realistic": style, "reference-line-Realistic": REFERENCE_LINE}


def town_objects() -> list:
    """The towns to paint, as objects.json entries: regions for Ancient and Medieval, then groups for Industrial"""
    order = [(s, e) for e in ERAS[:2] for s in STYLES] + [(g, ERAS[2]) for g in GROUPS]
    return [_entry(f"TOWN ({region.upper()}, {era.upper()})", _name(region, era), PHASE, LOOKS[(region, era)], FULL)
            for region, era in order]


def capital_objects() -> list:
    """The Industrial capitals to paint, one per group, as objects.json entries (Modern ones: modern_objects)"""
    era = ERAS[2]
    return [_entry(f"CAPITAL ({group.upper()}, {era.upper()})", f"{_name(group, era)}-Capital", CAPITAL_PHASE,
                   CAPITAL_LOOKS[(group, era)], CAPITAL_FULL) for group in GROUPS]


def modern_objects() -> list:
    """Each region's Modern town and then its capital, side by side, as objects.json entries"""
    era, out = ERAS[3], []
    for style in STYLES:
        out.append(_entry(f"TOWN ({style.upper()}, {era.upper()})", _name(style, era), MODERN_PHASE,
                          MODERN_LOOKS[style], MODERN_FULL, MODERN_AIR, MODERN_STYLE))
        out.append(_entry(f"CAPITAL ({style.upper()}, {era.upper()})", f"{_name(style, era)}-Capital", MODERN_PHASE,
                          MODERN_CAPITAL_LOOKS[style], MODERN_CAPITAL_FULL, MODERN_AIR, MODERN_STYLE))
    return out


def town_copies(painted: dict) -> dict:
    """{image name: image} the game looks up but that share a painted town: each region's Industrial town and
    capital (its group's) and the plain towns for nations without a region. Only for towns already painted."""
    out = {}
    era = ERAS[2]
    for style in STYLES:
        source = _name(GROUP_OF[style], era)
        if source in painted:
            out[_name(style, era)] = painted[source]
        if f"{source}-Capital" in painted:
            out[f"{_name(style, era)}-Capital"] = painted[f"{source}-Capital"]
    for name, source in PLAIN.items():
        if source in painted:
            out[name] = painted[source]
        if f"{source}-Capital" in painted:
            out[f"{name}-Capital"] = painted[f"{source}-Capital"]
    return out
