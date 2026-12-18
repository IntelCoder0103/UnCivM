"""Realistic tile improvements and natural wonders (owner 2026-12-18 on what is left to redraw: "yeah let's draw these
now"): painted like the realistic resources, towns and units - the units' film-still reference and words, real
things seen from a high aircraft. An improvement stands beside its resource on the map's own ground; a pillaged one is
the same place wrecked, painted on the same sheet as the whole one so the two match. Natural wonders are real
landscapes, each filling its hex. Holy site is left out (religion is off)."""
from terrainart import resources, towns

LOOKS = {
    "Farm": "a small real farm: a few neat rows of green and golden crops, a small whitewashed stone farmhouse with a "
            "grey slate roof and a round haystack beside it",
    "Lumber mill": "a small real timber sawmill: an open-sided wooden shed with a saw bench, a tall stack of cut "
                   "planks and a pile of round pine logs",
    "Mine": "a real mine entrance cut into a grey rock face, braced with heavy timber beams, a small rail track coming "
            "out with an iron ore cart on it and a heap of broken rock",
    "Trading post": "a small real log trading cabin with a canvas awning over its door, wooden crates, barrels and "
                    "tied bundles of goods stacked outside",
    "Camp": "a small real hunters' camp: a hide tent, a ring of stones around a small campfire with a thin curl of "
            "smoke and a wooden rack with drying pelts",
    "Oil well": "a real working oil pumpjack, its rocking beam painted dull orange, with a short pipe, a valve and two "
                "steel drums beside it",
    "Pasture": "a real paddock fenced with weathered split-rail wood, a small open timber shelter and a stone water "
               "trough, empty of animals",
    "Plantation": "a few neat rows of real low green bushes with a small whitewashed overseer's hut and woven "
                  "harvest baskets at the end of a row",
    "Quarry": "a real stepped stone quarry cut into pale grey rock, with cut square blocks stacked on its rim and a "
              "simple wooden lifting crane",
    "Fort": "a real small square fort of sharpened upright logs with an earth bank and a tall wooden watchtower at "
            "one corner",
    "Academy": "a real small classical academy of pale stone with a row of columns, a shallow dome and wide steps",
    "Landmark": "a real tall carved stone obelisk on a small paved square with stone benches",
    "Manufactory": "a real small brick workshop with a tall brick chimney trailing thin smoke and a wooden water "
                   "wheel on its side",
    "Customs house": "a real small stone customs house with an arched gateway, a red tiled roof and wooden crates "
                     "stacked by the gate",
    "Citadel": "a real compact stone citadel with thick grey walls, round corner towers and a strong gatehouse",
    "Moai": "two real giant carved grey stone heads standing upright side by side, weathered and lichen-spotted",
    "Polder": "a real reclaimed meadow seen from the air: a bright green flat field cut into long strips by straight "
              "water ditches, a low grassy dike along its side, and on the dike at the field's near left corner a "
              "big traditional wooden windmill, as tall as the field is wide, its four broad sails covered in solid "
              "pale canvas (no open lattice), the windmill large and clear",
    "Offshore Platform": "a real offshore oil platform of grey steel on four tall legs, with a crane and a small "
                         "helipad, standing in a little patch of its own sea water",
    "Fishing Boats": "two real small wooden fishing boats with furled sails and nets hanging over the side, on a "
                     "little patch of their own sea water",
    "Terrace farm": "real bright green rice terraces stepped up a small rounded hill, five or six curved narrow "
                    "steps each holding a flooded paddy that shines with the sky, with low dark earth walls between "
                    "them, large and clear",
}

# how each wrecked place looks; painted right after the whole one on the same sheet
PILLAGED = {
    "Farm": "the crops trampled flat and scorched black, the farmhouse roof caved in and the haystack burnt to ash",
    "Lumber mill": "the shed collapsed, the planks scattered and charred and the logs rolled about",
    "Mine": "the timber beams broken and fallen across the entrance, the ore cart tipped over off its rails",
    "Trading post": "the awning torn down, the crates smashed open and the barrels knocked over and empty",
    "Camp": "the tent torn and flattened, the fire ring kicked apart and the drying rack broken",
    "Oil well": "the pumpjack toppled and bent, the drums tipped over with black oil spilled across the ground",
    "Pasture": "the fence rails broken and down, the shelter roof fallen in and the trough cracked",
    "Plantation": "the bushes torn up and trampled, the hut burnt to a blackened shell and the baskets crushed",
    "Quarry": "the crane snapped and fallen, the cut blocks toppled and broken at the bottom of the pit",
    "Fort": "the log wall breached and partly burnt, the watchtower leaning and broken",
    "Academy": "the columns cracked and two fallen, the dome broken open and the steps strewn with rubble",
    "Landmark": "the obelisk snapped and lying broken across the square, the benches smashed",
    "Manufactory": "the roof burnt through, the chimney broken off halfway and the water wheel smashed",
    "Customs house": "the roof broken in, the gate knocked down and the crates smashed and scattered",
    "Citadel": "a wall breached with fallen stone, one tower half collapsed and the gate broken",
    "Moai": "one head toppled face down on the ground, the other cracked",
    "Polder": "the dike broken through, the meadow under shallow muddy floodwater with the ditches lost, and the "
              "windmill's canvas sails torn and two of them snapped and hanging",
}

WONDERS = {
    # owner 2026-12-18: the first reef stood up like a tall block; it lies flat now
    "Great Barrier Reef": "a real coral reef seen from straight above and lying flat in the sea: a low, wide oval "
                          "patch of branching and plate corals in ochre, green and soft blue just under a clear "
                          "turquoise surface, a thin line of white surf along its far side and a few small fish; "
                          "nothing rises out of the water, no deep blue water painted around it",
    "Old Faithful": "a real geyser erupting a tall white column of steam and water from a pale rocky mound streaked "
                    "with orange mineral crust",
    # owner 2026-12-18: the gold was not visible
    "El Dorado": "a real small jungle lake with a large stone temple on its shore whose stepped roofs are covered in "
                 "bright polished gold, golden statues on the temple steps and a golden raft in the shallows, all "
                 "glinting in the sun; the gold large, bright and clearly visible",
    "Fountain of Youth": "a real clear spring welling up into a round pool of mossy old stones, ringed by ferns and "
                         "flowering shrubs, the water glittering in the sun",
    "Grand Mesa": "a real huge flat-topped mesa of layered red and tan rock with sheer cliffs and green scrub on top",
    "Mount Fuji": "a real symmetrical volcano cone with a broad white snow cap, its lower slopes dark and wooded",
    # owner 2026-12-18: the first one had a purple ring of painted sea
    "Krakatoa": "a real volcanic island cone of dark rock with a column of grey ash cloud rising from its crater; "
                "the island ends in a thin rim of dark sand and white surf, with no sea painted around it",
    "Rock of Gibraltar": "a real tall pale limestone rock with a sheer cliff face and green scrub on its back",
    "Cerro de Potosi": "a real reddish-brown cone-shaped mountain with old mine entrances and spoil heaps on its "
                       "slopes",
    "Barringer Crater": "a real large round impact crater with a raised rocky rim in dry tan desert",
    "Mount Kailash": "a real pyramid-shaped dark rock peak with snow lying in bands on its upper faces",
    "Mount Sinai": "a real rugged granite mountain in warm red-brown tones with a tiny stone chapel on its summit",
    "Sri Pada": "a real steep green cone-shaped mountain with a small white shrine on its summit and a stepped path "
                "winding up",
    "Uluru": "a real huge red-orange sandstone monolith with rounded ends and furrowed sides on flat red desert",
    "King Solomon's Mines": "a real rugged rocky hill with old stone mine entrances, timber props and spoil heaps of "
                            "glittering ore",
    "Lake Victoria": "a real wide calm freshwater lake with reedy green shores and a small wooded island",
    "Mount Kilimanjaro": "a real huge broad volcano with a flat snow-capped summit above a ring of white cloud, its "
                         "lower slopes green forest",
}

# green land whose colour is the point (owner 2026-12-18 "also redraw polder": the units' cap 0.45 greyed the fields)
COLOUR_CAP = {"Polder": 0.6, "Polder-Pillaged": 0.6, "Terrace farm": 0.6, "El Dorado": 0.6,
              "Great Barrier Reef": 0.55}

# the three natural wonders no set had a picture for (Gods & Kings)
NEW_WONDERS = ("King Solomon's Mines", "Lake Victoria", "Mount Kilimanjaro")

AIR_IMPROVEMENT = ("real and life-size, seen from a high aircraft at 35-45 degrees, like an actual aerial "
                   "photograph; one compact place that still reads clearly when shrunk to 60 px wide; it stands on "
                   "the map's own ground with only its own soft contact shadow: NO square of grass, base, plinth or "
                   "stand under it; NOT a miniature, toy, model, clay figure, board-game piece or 3D render")

AIR_WONDER = ("a real landscape, seen from a high aircraft at 35-45 degrees like an actual aerial photograph, "
              "large and grand, filling its space; its own ground fades out loosely at its foot with no hard edge, "
              "base or plinth; NOT a miniature, toy, model, diorama or 3D render")

STYLE = resources.STYLE.replace("real animals, plants, rock and goods", "real buildings, land, water, rock and goods")


def look(name: str) -> str:
    """The Realistic look of an improvement, "<name>-Pillaged" or natural wonder."""
    if name.endswith("-Pillaged"):
        whole = name[:-len("-Pillaged")]
        return f"the same place as {LOOKS[whole]}, but pillaged: {PILLAGED[whole]}; {AIR_IMPROVEMENT}"
    if name in WONDERS:
        return f"{WONDERS[name]}; {AIR_WONDER}"
    return f"{LOOKS[name]}; {AIR_IMPROVEMENT}"


def images() -> list:
    """Every image to paint, each whole improvement followed by its pillaged one, then the wonders"""
    out = []
    for name in LOOKS:
        out.append(name)
        if name in PILLAGED:
            out.append(f"{name}-Pillaged")
    return out + list(WONDERS)


def batches() -> list:
    """Sheets of 4 to paint one after another: a whole improvement and its pillaged one always share a sheet"""
    imps = [n for n in images() if n not in WONDERS]
    pairs, singles = [], []
    for n in imps:
        if n.endswith("-Pillaged"):
            continue
        (pairs if n in PILLAGED else singles).append([n, f"{n}-Pillaged"] if n in PILLAGED else [n])
    groups = [pairs[i] + pairs[i + 1] if i + 1 < len(pairs) else pairs[i] for i in range(0, len(pairs), 2)]
    rest = [n for g in singles for n in g]
    if len(groups[-1]) == 2:  # an odd pair shares its sheet with singles
        groups[-1] += rest[:2]
        rest = rest[2:]
    groups += [rest[i:i + 4] for i in range(0, len(rest), 4)]
    wonders = list(WONDERS)
    return groups + [wonders[i:i + 4] for i in range(0, len(wonders), 4)]


def realistic_fields() -> dict:
    """{image name: the objects.json fields for the Realistic set}"""
    out = {}
    for name in images():
        out[name] = {"look-Realistic": look(name), "style-Realistic": STYLE,
                     "reference-Realistic": towns.UNIT_REFERENCE, "reference-line-Realistic": resources.REFERENCE_LINE}
        if name in WONDERS:
            out[name]["edge-Realistic"] = "dissolve-foot"
        if name in COLOUR_CAP:
            out[name]["colour-cap-Realistic"] = COLOUR_CAP[name]
    return out


def new_wonder_entries() -> list:
    """objects.json entries for the wonders no set painted yet: Realistic only (Modern keeps its fallback)"""
    return [{"label": n.upper(), "image": n, "phase": 5, "kind": "wonder", "status": "todo",
             "look": WONDERS[n]} for n in NEW_WONDERS]
