"""Realistic resources (owner 2026-12-17: "re-paint next part"): the 35 resources painted like the realistic towns and
units - the units' film-still reference and words, real things seen from the air, each alone on the map's own ground
(no patch of ground of its own), small and readable at the size the game draws them."""
from terrainart import towns

LOOKS = {
    "Cattle": "two real brown-and-white dairy cows standing together, one grazing",
    "Sheep": "three real woolly sheep in a tight group, cream fleece with dusty grey patches",
    "Deer": "two real red deer standing alert together, a stag with branching antlers and a hind",
    "Bananas": "a real banana plant with broad, wind-torn green leaves and a hanging bunch of green-yellow bananas",
    "Wheat": "a dense clump of real ripe golden wheat stalks with two tied sheaves leaning against it",
    "Stone": "a real rough grey boulder beside a small stack of cut grey limestone blocks",
    "Fish": "three real silver fish leaping together out of a small splash of water",
    "Horses": "two real horses standing together, a chestnut and a dark bay, one with its head down grazing",
    "Iron": "a real outcrop of dark grey rock with rust-red iron-stained streaks",
    "Coal": "a real heap of black coal lumps with a dull sheen on a dark rock outcrop",
    "Oil": "a real small pool of black crude oil seeping up between cracked dark rocks, with a dark rainbow sheen",
    "Aluminum": "a real outcrop of reddish-brown bauxite rock with pale grey patches",
    "Uranium": "a real outcrop of dark rock with yellow-green mineral crusts",
    "Furs": "a real stack of pale fur pelts, silver-grey wolf and cream-white fox, draped over a rough fallen log",
    "Cotton": "a few real cotton plants with open white bolls on dry brown stems and green leaves",
    "Dyes": "small real clay pots of deep blue indigo and dark red madder powder beside a bundle of dyed cloth",
    "Gems": "a small heap of real modern cut and polished gemstones in bright sunlight, clear vivid red rubies and bright green emeralds with a few blue sapphires, the light glowing inside them so they sparkle, as sold by a gem dealer today",
    "Gold Ore": "a real modern stack of shining gold bars with stamped faces and a few gold nuggets beside them",
    "Silver": "a real modern stack of bright shining silver bars with stamped faces and a few silver nuggets beside them",
    "Incense": "a real carved stone incense burner with a thin curl of white smoke, beside a small pile of golden amber resin lumps",
    "Ivory": "two real long curved ivory tusks lying crossed",
    "Silk": "a real bundle of folded shimmering silk cloth in cream and soft green, with a small heap of white silk cocoons beside it",
    "Spices": "three real woven baskets heaped with bright red chillies, deep yellow turmeric and brown cinnamon sticks",
    "Wine": "a real grapevine on a wooden stake with dark blue-black grape bunches, an oak barrel beside it",
    "Sugar": "a dense clump of real tall fresh green sugar cane stalks with long green leaves",
    "Marble": "a real stack of cut white marble blocks with grey veins",
    "Whales": "the dark grey back and lifted tail of a real whale with a white spray spout, only the whale and its own splash",
    "Pearls": "a few real open oyster shells with white pearls in them",
    "Jewelry": "a small open traditional jewellery chest of richly polished warm walnut wood with fine brass corners and a brass clasp, lid up, finely made and well kept, heaped full of real shining gold necklaces, chains, rings and coins set with cut red and green gems that spill over its edge, rich and inviting",
    "Porcelain": "two real blue-and-white porcelain vases and a bowl",
    "Citrus": "a real small citrus tree with glossy dark leaves, bright oranges and lemons",
    "Copper": "a real rock outcrop with blue-green copper streaks and a few reddish copper nuggets",
    "Crab": "two real red-brown crabs side by side on wet pebbles",
    "Salt": "a real heap of white salt crystals beside a few cut salt blocks",
    "Truffles": "a few real dark knobbly truffles among fallen oak leaves and moss",
}

# goods whose real colour is the point (owner 2026-12-17: Spices dulled by the units' cap 0.45)
COLOUR_CAP = {"Spices": 0.6, "Gems": 1.0}

AIR = ("real and life-size, seen from a high aircraft at 35-45 degrees, like an actual aerial photograph; one compact "
       "group that still reads clearly when shrunk to 50 px wide; it stands alone with only its own soft contact "
       "shadow: NO ground patch, grass square, base, plinth or stand under it; NOT a miniature, toy, model, clay "
       "figure, board-game piece or 3D render")

STYLE = ("realistic and natural, like a still from a live-action film (the attached reference is the game's start "
         "screen, a still from that film): real animals, plants, rock and goods photographed at true scale, not a "
         "scale model, toy or miniature, no 3D-render or plastic look; real materials with honest light - real fur and "
         "fleece, leaves with veins and blemishes, rough weathered rock, worn wood; no cartoon shine, no black "
         "outlines. Natural daylight from the upper left with true-to-life exposure and colour, as in the film still: "
         "not brightened, saturated or glowing, and not gloomy either")

REFERENCE_LINE = ("Match the realistic look, light, exposure and colours of the attached film still exactly, but draw "
                  "only the objects listed above, each alone on the flat magenta.")


def realistic_fields() -> dict:
    """{resource image name: the objects.json fields for the Realistic set}"""
    out = {}
    for name, look in LOOKS.items():
        out[name] = {"look-Realistic": f"{look}; {AIR}", "style-Realistic": STYLE,
                     "reference-Realistic": towns.UNIT_REFERENCE, "reference-line-Realistic": REFERENCE_LINE}
        if name in COLOUR_CAP:
            out[name]["colour-cap-Realistic"] = COLOUR_CAP[name]
    return out
