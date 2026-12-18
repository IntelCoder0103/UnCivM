"""Which frame each Modern skin slot is made from ("sharp & metal": sand windows, dark bronze metal controls).

Slot names are Unciv's UI skin paths (docs/Modders/Creating-a-UI-skin.md) plus the state slots the engine reads
in SkinWidgetStyles.kt. Numbers are (left, top, right, bottom) or (w, h) in art pixels; the skin draws the art at
NINE_PATCH_SCALE (0.5), so a padding of 2x today's Minimal padding keeps layouts where they are.
"""
from dataclasses import dataclass

SKIN_NAME = "Modern"
NINE_PATCH_SCALE = 0.5

# Text colours of the approved mock-ups (owner's pick, canvas row 15)
LIGHT = (252, 244, 228)        # on dark metal
LIGHT_HOVER = (255, 230, 172)
LIGHT_OFF = (196, 184, 164)    # disabled: muted cream on the dulled metal (owner 2026-12-13, A)
GOLD_TEXT = (58, 38, 10)       # on gold
SILVER_TEXT = (34, 40, 46)     # on silver
TAB_TEXT = (66, 44, 28)        # on the light sand tab
INK = (52, 36, 24)             # text on sand windows

# Content padding: today's (Minimal's, doubled for the 0.5 scale) plus the metal frame around it. Owner: "add paddings
# to buttons/tabs ... now it is image with borders, so buttons looks too tight"
BUTTON_PAD = (34, 24, 36, 30)     # Minimal roundedEdgeRectangle (12, 7, 13, 7) + the bevel band (10), lip at the bottom
SMALL_BUTTON_PAD = (28, 12, 30, 16)  # small buttons: just clear of the bevel, the lip at the bottom
TAB_PAD = (48, 20, 48, 18)        # clears the slanted sides (34) and the rim (12)
FIELD_PAD = (34, 26, 34, 22)      # text fields: + the rim and the inner shadow at the top
SELECT_PAD = (26, 16, 54, 14)     # Minimal select-box (7, 7, 9, 7) + the rim; the right side clears the arrow
TEXT_PANE_PAD = (32, 28, 32, 28)  # text panes: clear of the thin rim (8) and its cut corners
ORNATE_PANE_PAD = (40, 96, 40, 96)  # + room for the glyph bands and seal at the top and bottom
NOTE_PAD = (28, 18, 28, 18)       # notifications: Minimal (12, 7, 13, 7) + the rim
PILL_PAD = (24, 14, 26, 14)       # plain notification pills: Minimal's (12, 7, 13, 7) at this skin's scale
ROW_BUTTON_PAD = (16, 10, 16, 14)  # rows and bars that pad their own content: just clear of the bevel
ROW_PAD = (24, 12, 24, 14)        # list rows with their own spacing inside (Civilopedia entries, 75 px tall)
CITY_ROW_PAD = (36, 20, 32, 20)   # the city's build list and queue: owner "add paddings, looks too tight"
# the city's parchment panels: clear of their torn edge (owner "what about frames padding i said earlier?")
CITY_PANEL_PAD = (44, 44, 44, 44)
CITY_PAPER_IMAGE = "General/Parchment"   # the parchment tiled inside them
CITY_EDGES_IMAGE = "General/ParchmentEdges"   # their torn edge, repeated along each side (a stretched one smears)
NO_PAD = (0, 0, 0, 0)

# Minimal's minimum sizes (its whole images), kept so widgets neither shrink nor grow
BUTTON_SIZE = (52, 50)   # roundedEdgeRectangle
SELECT_SIZE = (46, 30)   # select-box (40, 30), 6 px wider so the padding around the frame leaves room for text
SMALL_SIZE = (24, 24)    # roundedEdgeRectangle-small
WINDOW_SIZE = (64, 64)   # windows had no minimum; keep it small
PANE_SIZE = (40, 40)     # text panes had no minimum either
NOTE_SIZE = (32, 24)     # notifications: room for their padding
BAR_SIZE = (64, 32)      # the top bar: its padding sets its height (the whole piece would be 559 x 57)
BAR_HALF_SIZE = (64, 17) # each of its two rows
TOP_BAR = "dark_topbar"  # owner 2026-12-11: the look being tried (frames.TOP_BARS)


@dataclass(frozen=True)
class Recipe:
    kind: str                     # frames.MATERIALS key
    state: str = "normal"         # frames.STATES
    pad: tuple = NO_PAD
    min_size: tuple | None = None # (w, h) on screen: the stretchable middle is resized so the whole image, which is
                                  # the nine-patch's minimum size, shows at this size. None: the piece's own size
    scale: float | None = None    # per-slot override of NINE_PATCH_SCALE
    tint_white: bool = True       # draw the art's own colours (False: code tints it)
    text: tuple | None = None     # foregroundColor: text drawn on this element
    ink: tuple | None = None      # inkColor: the element is sand, light text on it turns into this ink
    paper: bool | str = False     # True: parchment tiled inside, aged edges (paper, vignette keys); a name: that
                                  # image (PLAIN_IMAGES) tiled inside, no aged edges
    ornament: bool = False        # the glyph header/footer, seal and corner marks (ornament key)
    surface: bool = False         # brushed metal on the face (surface.py): ends + a band the game tiles (band key)
    frame: bool = False           # the art is the whole panel: code adds no border or padding (SkinStrings.hasFramedArt)
    icon: tuple | None = None     # iconColor: icons drawn on this element (main menu: the plain symbol, no disc)
    edges: str | None = None      # an image (PLAIN_IMAGES) drawn as the frame, its edges repeated, never stretched


def _art_size(min_size, scale=None):
    return None if min_size is None else tuple(round(v / (scale or NINE_PATCH_SCALE)) for v in min_size)


# The main menu's fantasy plate on trial: "darkscroll" (2a: dark face, dark scrollwork) or "goldkey" (3b: gold face, key band)
MENU_PLATE = "darkkey"
MENU_PLATE_TEXT = {"darkscroll": LIGHT, "goldkey": INK, "darkkey": LIGHT}
MENU_PLATE_SIZE = (150, 116)   # on screen; owner: "increase height, as border became thicker" (88 left no room)


def _menu_plate(name):
    """The menu button in fantasy plate `name`: framed, its padding clear of the ornamented ends, 24 px above and below"""
    from .frames import FANTASY_HEIGHT, FANTASY_PIECE, FANTASY_PLATES
    end = round(FANTASY_PLATES[name][0] * FANTASY_HEIGHT / FANTASY_PIECE[1])
    pad = (end + 28, 48, end + 28, 48)
    return Recipe(f"fantasy_{name}", pad=pad, min_size=MENU_PLATE_SIZE, text=MENU_PLATE_TEXT[name], surface=True,
                  frame=True, icon=MENU_PLATE_TEXT[name])


def _button(prefix, kind, text, hover_text, off_text, pad=BUTTON_PAD):
    states = (("", "normal", text), ("Hover", "hover", hover_text), ("Pressed", "pressed", hover_text),
              ("Disabled", "disabled", off_text))
    return {prefix + name: Recipe(kind, state, pad, BUTTON_SIZE, text=colour, surface=True)
            for name, state, colour in states}


def _states(prefix, kind, states, **recipe):
    """{prefix + name: Recipe} for (name, state) pairs, or (name, state, kind) to take another material"""
    out = {}
    for name, state, *other in states:
        out[prefix + name] = Recipe(other[0] if other else kind, state, **recipe)
    return out


SLOTS: dict[str, Recipe] = {
    # Every button kind wears a brushed metal surface on its face (owner 2026-12-09, canvas S12 "Brushed")
    # Owner 2026-12-09: "redesign buttons again with similar way - various metals (similar to icon material)" - the
    # Codex-painted cast metals (frames.CAST_METALS), each state painted
    **_button("General/Button", "cast_bronze", LIGHT, LIGHT_HOVER, LIGHT_OFF),
    # Small buttons (SmallButtonStyle: world menu, unit context menu, Buy, specialists): the same, lower
    **_button("General/SmallButton", "cast_bronze", LIGHT, LIGHT_HOVER, LIGHT_OFF, SMALL_BUTTON_PAD),
    **_button("General/ButtonPositive", "cast_emerald", LIGHT, LIGHT_HOVER, LIGHT_OFF),
    **_button("General/ButtonNegative", "cast_crimson", LIGHT, LIGHT_HOVER, LIGHT_OFF),
    **_button("General/ButtonGold", "cast_gold", GOLD_TEXT, GOLD_TEXT, LIGHT_OFF),
    **_button("General/ButtonSilver", "cast_silver", SILVER_TEXT, SILVER_TEXT, LIGHT_OFF),
    **_button("General/ButtonSteel", "cast_steel", LIGHT, LIGHT_HOVER, LIGHT_OFF),
    # leaving (ButtonPurpose.Leave): owner 2026-12-10 "don't use silver button", picked dark bronze
    **_button("General/ButtonDarkBronze", "cast_darkbronze", LIGHT, LIGHT_HOVER, LIGHT_OFF),
    # Check boxes are drawn at their own size: 62 art px = 31 on screen, as Minimal's
    **_states("General/CheckBox", "check", [("", "normal"), ("Checked", "normal", "check_on"), ("Disabled", "disabled"),
                                            ("CheckedDisabled", "disabled", "check_on")]),
    **_states("General/SelectBox", "dropdown", [("", "normal"), ("Hover", "hover"), ("Open", "pressed"),
                                                ("Disabled", "disabled")], pad=SELECT_PAD, min_size=SELECT_SIZE),
    "General/SliderTrack": Recipe("slider_track", min_size=(32, 12)),
    "General/SliderFill": Recipe("slider_fill", min_size=(32, 12)),
    "General/SliderKnob": Recipe("slider_knob"),
    "General/SliderKnobHover": Recipe("slider_knob", "hover"),
    "General/ScrollKnob": Recipe("scroll_knob", min_size=(10, 14)),
    **_states("General/TextField", "field", [("", "normal"), ("Focus", "hover"), ("Disabled", "disabled")],
              pad=FIELD_PAD, min_size=BUTTON_SIZE),
    # Lists size their rows from this padding: 10 px of room left and right, 5 above and below each item
    "General/ListSelection": Recipe("list_selection", pad=(20, 10, 20, 10), min_size=(26, 20)),
    "General/ListBackground": Recipe("list_background", pad=(8, 8, 8, 8), min_size=(32, 32)),
    "General/ListFill": Recipe("list_fill"),  # the list inside the drop-down's frame: no second frame
    # Owner: "make all tabs solid as default, and highlight when selected"
    # Owner 2026-12-10 "review all screens which doesn't have newer button style": tabs in cast bronze...
    "General/Tab": Recipe("cast_bronze", pad=TAB_PAD, min_size=BUTTON_SIZE, text=LIGHT, surface=True),
    "General/TabHover": Recipe("cast_bronze", "hover", TAB_PAD, BUTTON_SIZE, text=LIGHT_HOVER, surface=True),
    # Owner's pick (highlight B): the selected tab is the light sand tab with dark text
    # ...the selected one still light with dark text: cast gold
    "General/TabSelected": Recipe("cast_gold", pad=TAB_PAD, min_size=BUTTON_SIZE, text=GOLD_TEXT, surface=True),

    # Sand windows: popups' own 20 px content padding keeps text inside the ~9 px metal frame and corner plates
    "General/Popup/InnerTable": Recipe("window", pad=(40, 40, 40, 40), min_size=WINDOW_SIZE, ink=INK),
    # owner 2026-12-11 "loading modal (too big)", mock-up 3: a small scroll; pads clear the rolled ends
    "General/Popup/Waiting": Recipe("waiting_scroll", pad=(96, 36, 90, 30), min_size=(130, 76), ink=INK),
    "General/AnimatedMenu": Recipe("window", pad=(36, 22, 40, 22), min_size=WINDOW_SIZE, ink=INK),
    # Owner 2026-12-09: "can we have silver button for main menu", then "can we design for buttons here separately?
    # (style is silver-steel metalic, white gray - use dark plain icon, rather than current brown metalic icon)",
    # then the relief icons' material ("materials i want is like this, what you did for icons"), "same shape"
    # then owner 2026-12-10: "can we have dark button on the main menu? with white icon and label?", mock-ups of
    # "very fantasy" borders, taller buttons, "2a and 3b looks good", "try those": a Codex fantasy plate (MENU_PLATE)
    "MainMenuScreen/MenuButton": _menu_plate(MENU_PLATE),
    # The version label at the bottom: a small sand card with ink, as the notifications (it sits on the busy map)
    "MainMenuScreen/Version": Recipe("inner", pad=NOTE_PAD, min_size=NOTE_SIZE, ink=INK),
    "General/KeyCapturingButton": Recipe("field", pad=(20, 4, 20, 4), min_size=SMALL_SIZE),
    # The dim behind popups: the engine uses this skin's tint (COLOUR_SLOTS) only on this skin's own image
    "General/Popup/Background": Recipe("plain", tint_white=False),

    # Step 4, text windows: the plain sand pane (light sand, thin bronze rim) with dark ink
    # Owner's pick (paper look 2 + B): parchment with aged edges; the glyph header/footer on the big pane only
    "CivilopediaScreen/EntryPane": Recipe("paper_frame", pad=ORNATE_PANE_PAD, min_size=(60, 120), ink=INK, paper=True, ornament=True),
    "CityScreen/ConstructionInfoTable/SelectedConstructionTable": Recipe("paper_frame", pad=TEXT_PANE_PAD, min_size=PANE_SIZE, ink=INK, paper=True),
    "OverviewScreen/ReligionOverviewTab/BeliefDescription": Recipe("paper_frame", pad=TEXT_PANE_PAD, min_size=PANE_SIZE, ink=INK, paper=True),
    # Step 5. Owner: "what about sidebar" - the Civilopedia's entry rows; the selected one a light sand plate with
    # dark ink (highlight B), like the paper page it opens
    "CivilopediaScreen/EntryButton": Recipe("cast_bronze", pad=ROW_PAD, min_size=BUTTON_SIZE, text=LIGHT, surface=True),
    "CivilopediaScreen/EntryButtonSelected": Recipe("inner", pad=ROW_PAD, min_size=BUTTON_SIZE, text=INK),
    # Step 5, the world screen's top bar: light sand in a metal frame with dark ink, as the approved mock-up. Its two
    # rows take the two halves of the bar, so they read as one; the fillers beside them (on narrow screens) show the
    # whole frame's inner bottom corner. The frame's metal band is 7 px on screen: the rows' content clears it
    # Owner 2026-12-09: "remove borders on topbar (only bottom keep), and add such surface on it": sand to the top and
    # the sides, the metal band only along the bottom, the sand brushed (surface.py)
    "WorldScreen/TopBar/StatsTable": Recipe(TOP_BAR + "_top", pad=(0, 16, 0, 0), min_size=BAR_HALF_SIZE),
    "WorldScreen/TopBar/ResourceTable": Recipe(TOP_BAR + "_bottom", pad=(0, 0, 0, 16), min_size=BAR_HALF_SIZE),
    # Owner: "place above so header looks thinner" - the turn and year sit in the stats row, and until there are
    # resources to show, that row is the whole bar
    # Owner 2026-12-10: "so that top bar becomes slim" (S2: Overview a text link, numbers 24 px): padded only to clear
    # the metal band (7 px on screen) below and keep 4 px of sand above; the row pads itself 2 above, 3 below
    # owner 2026-12-11: 5 px taller; then "fix vertical align": the stats in the middle of the dark band, whose rail
    # and brass balls at the bottom (border 17 art px) are thicker than its gold line at the top (2)
    "WorldScreen/TopBar/StatsTableOnly": Recipe(TOP_BAR, pad=(0, 12, 0, 28), min_size=BAR_SIZE),
    "WorldScreen/TopBar/LeftAttachment": Recipe(TOP_BAR, min_size=BAR_SIZE),
    "WorldScreen/TopBar/RightAttachment": Recipe(TOP_BAR, min_size=BAR_SIZE),
    # The world screen's tech button (the current tech, or "Pick a tech!"): a bronze plate, as the mock-up, instead
    # of the code's teal. Its padding only clears the frame: the code pads the content itself
    "WorldScreen/PickTechButton": Recipe("cast_bronze", pad=(20, 16, 20, 20), min_size=BUTTON_SIZE, text=LIGHT, surface=True),
    # The tutorial card on the map ("Move a unit!"): light sand with dark ink, as the text panes. The code pads its
    # content and fits the card between the other widgets, so its own padding only clears the thin rim
    "WorldScreen/TutorialTaskTable": Recipe("inner", pad=(8, 8, 8, 8), min_size=SMALL_SIZE, ink=INK),
    # The bottom panels, as the mock-up. The unit panel: a sand window in the riveted bronze frame; the code leaves
    # the padding to skins with their own art, so it clears the metal (18 art px). The tile info: a light sand card
    # (its 1 px border is hidden in COLOUR_SLOTS). The minimap: the window's frame, the code adds a 5 px gap inside
    "WorldScreen/UnitTable": Recipe("window", pad=(24, 22, 24, 22), min_size=WINDOW_SIZE, ink=INK, frame=True),
    # The battle preview above it: the same window (the code drops its white border and padding for skin art)
    "WorldScreen/BattleTable": Recipe("window", pad=(24, 22, 24, 22), min_size=WINDOW_SIZE, ink=INK, frame=True),
    # M3 "dark and gold" (owner 2026-12-11), shared by the date plate: cream text on the dark field, clear of the rim
    "WorldScreen/TileInfoTable": Recipe("dark_gold", pad=(32, 16, 32, 16), min_size=(48, 44), text=LIGHT),
    # the country screen's cards: the golden filigree frame (owner 2026-12-10, G1), light text on its dark middle
    # owner 2026-12-11, world map look 1 ("living kingdom"): names on Codex's ribbons, cream on dark red, mine on gold
    "OnlineScreen/NameTag": Recipe("ribbon_dark", pad=(34, 4, 34, 10), min_size=(48, 20), ink=(245, 218, 168)),
    "OnlineScreen/MyNameTag": Recipe("ribbon_gold", pad=(34, 4, 34, 10), min_size=(48, 20), ink=GOLD_TEXT),
    # owner 2026-12-11 "improve neightbors pane like design": the mock-up's dark pane in gold, and its "Go to" buttons
    "OnlineScreen/NeighbourPanel": Recipe("dark_gold_solid", pad=(30, 26, 30, 26), min_size=(96, 96), text=LIGHT),
    "OnlineScreen/GoTo": Recipe("dark_gold_button", pad=(18, 8, 18, 8), min_size=(48, 36), text=LIGHT),
    "OnlineScreen/GoToPressed": Recipe("dark_gold_button_lit", pad=(18, 8, 18, 8), min_size=(48, 36), text=LIGHT),
    "OnlineScreen/NationCard": Recipe("nation_card", pad=(24, 16, 24, 16), min_size=(72, 60), ink=LIGHT),
    "WorldScreen/TileInfoTableBorder": Recipe("plain", tint_white=False),  # made invisible in COLOUR_SLOTS
    "WorldScreen/Minimap/Background": Recipe("plain", tint_white=False),  # 40% dark, in COLOUR_SLOTS
    "WorldScreen/Minimap/Border": Recipe("m1_frame", pad=(18, 18, 18, 18), min_size=WINDOW_SIZE),  # M1 below M3
    # The city screen: sand panels with ink, bronze rows, the selected row sand with ink (highlight B), the header the
    # design's title plate. Rows pad their own content, so their art only clears the frame
    "CityScreen/CityConstructionTable/ConstructionsQueueTable": Recipe("parchment", pad=CITY_PANEL_PAD, min_size=(48, 48), ink=INK, paper=CITY_PAPER_IMAGE, edges=CITY_EDGES_IMAGE, frame=True),
    "CityScreen/CityConstructionTable/AvailableConstructionsTable": Recipe("parchment", pad=CITY_PANEL_PAD, min_size=(48, 48), ink=INK, paper=CITY_PAPER_IMAGE, edges=CITY_EDGES_IMAGE, frame=True),
    "CityScreen/CityConstructionTable/QueueEntry": Recipe("cast_bronze", pad=CITY_ROW_PAD, min_size=BUTTON_SIZE, surface=True, frame=True),
    "CityScreen/CityConstructionTable/QueueEntrySelected": Recipe("inner", pad=CITY_ROW_PAD, min_size=BUTTON_SIZE, ink=INK, frame=True),
    "CityScreen/CityConstructionTable/PickConstructionButton": Recipe("cast_bronze", pad=CITY_ROW_PAD, min_size=BUTTON_SIZE, surface=True, frame=True),
    "CityScreen/CityConstructionTable/PickConstructionButtonSelected": Recipe("inner", pad=CITY_ROW_PAD, min_size=BUTTON_SIZE, ink=INK, frame=True),
    "CityScreen/CityConstructionTable/Header": Recipe("parchment_band", pad=(24, 14, 24, 14), min_size=(84, 52), ink=INK, frame=True),
    "CityScreen/CityStatsTable/Background": Recipe("plain", tint_white=False),      # hidden in COLOUR_SLOTS
    "CityScreen/CityStatsTable/InnerTable": Recipe("parchment", pad=CITY_PANEL_PAD, min_size=(48, 48), ink=INK, paper=CITY_PAPER_IMAGE, edges=CITY_EDGES_IMAGE),
    "CityScreen/CityScreenTileTable/Background": Recipe("plain", tint_white=False),  # hidden in COLOUR_SLOTS
    "CityScreen/ConstructionInfoTable/Background": Recipe("plain", tint_white=False),  # hidden: the paper pane has its rim
    "CityScreen/CityScreenTileTable/InnerTable": Recipe("parchment", pad=CITY_PANEL_PAD, min_size=(48, 48), ink=INK, paper=CITY_PAPER_IMAGE, edges=CITY_EDGES_IMAGE),
    # The nation picker's description: sand with ink instead of navy (its title row and border keep nation colours)
    "NewGameScreen/NationTable/RightInnerTable": Recipe("inner", pad=(8, 8, 8, 8), min_size=SMALL_SIZE, ink=INK),
    # Expander bars (city screen categories, Civilopedia, overview): bronze plates, as buttons - they toggle
    "General/ExpanderTab": Recipe("cast_bronze", pad=ROW_BUTTON_PAD, min_size=BUTTON_SIZE, surface=True),
    # A policy branch's "Adopt" bar: the cast plate, its own rim instead of the code's border (hidden in COLOUR_SLOTS)
    "PolicyScreen/PolicyBranchAdoptButton": Recipe("cast_bronze", pad=ROW_BUTTON_PAD, min_size=BUTTON_SIZE, surface=True),
    "PolicyScreen/PolicyBranchAdoptButtonBorder": Recipe("plain", tint_white=False),
    # Notifications and tooltips already draw dark text. Notifications keep the code's tint, which marks highlights
    # owner 2026-12-11 "remove frames on this kind of small notifications ... just notification style": plain pills
    "WorldScreen/Notification": Recipe("pill", pad=PILL_PAD, min_size=NOTE_SIZE, tint_white=False),
    "OverviewScreen/NotificationOverviewTable/Notification": Recipe("pill", pad=PILL_PAD, min_size=NOTE_SIZE, tint_white=False),
    "General/Tooltip": Recipe("inner", min_size=SMALL_SIZE),
}

# Slots the skin only colours (no image): {slot: {config key: RGBA}}
COLOUR_SLOTS = {
    "General/Popup/Background": {"tint": (24, 14, 8, 128)},  # the dim behind popups: warm instead of grey
    "General/CloseButton": {"iconColor": LIGHT},  # the game's X on the dark bronze close plate
    "WorldScreen/TileInfoTableBorder": {"tint": (255, 255, 255, 0)},  # the sand card has its own rim
    "CityScreen/CityStatsTable/Background": {"tint": (255, 255, 255, 0)},  # the sand panel needs no border
    "CityScreen/CityScreenTileTable/Background": {"tint": (255, 255, 255, 0)},
    "CityScreen/ConstructionInfoTable/Background": {"tint": (255, 255, 255, 0)},
    # The policy screen's colours (read with getUIColor): bronze and umber instead of navy and teal. Icon colours
    # (white, faded, gold) stay: they mark a policy's state; a completed branch keeps a (darker) gold
    **{"PolicyScreen/Colors/" + name: {"tint": colour} for name, colour in {
        "ButtonBGPickable": (96, 64, 38),
        "ButtonBGPickableSelected": (138, 96, 50),
        "ButtonBGNotPickable": (34, 26, 20),
        "ButtonBGNotPickableSelected": (60, 46, 36),
        "ButtonBGAdopted": (70, 52, 18),
        "ButtonBGAdoptedSelected": (98, 72, 24),
        "BranchBGNotAdopted": (46, 33, 23),
        "BranchBGAdopted": (64, 50, 20),
        "BranchHeaderBG": (104, 70, 42),
        # the "Adopt" bar's tint over its cast plate: the art as painted, or dimmed while the branch is out of reach
        "BranchAdoptPickable": (255, 255, 255),
        "BranchAdoptNotPickable": (150, 150, 150),
        "BranchLabelNotPickable": (205, 195, 180),   # still dimmer than white, but reads on the dimmed plate
        # an adopted branch: a cream label that reads on the plate and on a darker gold progress fill
        "BranchLabelAdopted": (255, 240, 210),
        "BranchBGCompleted": (135, 98, 15),
    }.items()},
    **{f"PolicyScreen/{table}Border": {"tint": (150, 108, 60)} for table in
       ("PolicyBranchBackground", "PolicyBranchHeader", "PolicyButton")},
    "PolicyScreen/PolicyBranchAdoptButtonBorder": {"tint": (255, 255, 255, 0)},  # the cast plate has its own rim
    "PromotionScreen/PromotionButtonBorder": {"tint": (150, 108, 60)},
    "CityScreen/DetailedStatsPopup/Total": {"tint": (104, 70, 42)},  # the stats popup's total rows: bronze, not blue
    "WorldScreen/Notification/CategoryLine": {"tint": (150, 108, 60)},  # lines beside a notification group name
    # clear: the frame's field under it is already half transparent dark (owner 2026-12-14; was 40% dark on 2026-12-11)
    "WorldScreen/Minimap/Background": {"tint": (0, 0, 0, 0)},
}

# Top-level keys of the skin config; paperColor is added by build.config() from the window art
SKIN_KEYS = {
    "fallbackSkin": "Minimal",
    "ninePatchScale": NINE_PATCH_SCALE,
    "clearColor": (32, 24, 18, 255),   # behind screens: dark umber
    "baseColor": (78, 56, 38, 230),    # panels the skin has no art for: dark bronze instead of blue
    "font": "SkinFonts/AlegreyaSans-Medium.ttf",   # text, while the player keeps the default font (not fonts/: the APK drops that folder)
    "titleFont": "SkinFonts/AlegreyaSC-Bold.ttf",  # headings (size 24)
    # Skin.json's shared colours, read by code for slider -/+ buttons, citizen buttons and separators: bronze
    "skinColors": {
        # owner 2026-12-11, top bar option 2 "matching design": every number, the name and Overview in the mock-up's
        # cream; its gold divider (WorldScreenTopBarStats.skinTextKey / skinAccentKey)
        "topBarText": (245, 218, 168),
        "topBarAccent": (200, 149, 81),
        "minimapView": (249, 190, 60),   # the atlas minimap's thin gold view box, measured on the concept
        "color": (104, 70, 42),
        "pressed": (74, 50, 30),
        "highlight": (150, 108, 60),
        "disabled": (88, 80, 72),
        "selection": (128, 86, 36),
        # promotion buttons: warm instead of blue and teal; pickable (green) and promoted (gold) keep their meaning
        "promotion-default": (40, 30, 22),
        "promotion-selected": (138, 96, 50),
        "promotion-path": (96, 64, 38),
        "promotion-prerequisite": (112, 84, 58),
        "promotion-pickable": (34, 84, 48),
        # labelled buttons' symbol: white on a dark bronze disc (ButtonIcons.kt)
        "icon-disc": (80, 57, 36),
        "icon-symbol": (250, 236, 214),
    },
}

# Plain images (not nine-patches) the engine tiles, stretches or places: {skin path: maker}
from .paper import corner, glyph_band, paper_texture, seal, vignette  # noqa: E402
from .frames import MATERIALS_DIR, close_plate, icon_disc, icon_ring, nation_shield, nation_shield_field  # noqa: E402
from . import kingdom_pieces, minimap_tiles, staticons, waiting, world_features, world_ground, world_rim  # noqa: E402
from PIL import Image  # noqa: E402

PAPER_IMAGE = "General/Paper"   # also the prefix of the ornament images
PLAIN_IMAGES = {
    "General/Popup/WaitingSeal": waiting.seal,  # the waiting box's wax seal, turned as a spinner
    PAPER_IMAGE: paper_texture,
    PAPER_IMAGE + "Vignette": vignette,
    PAPER_IMAGE + "GlyphBand": glyph_band,
    PAPER_IMAGE + "Seal": seal,
    PAPER_IMAGE + "Corner": corner,
    CITY_PAPER_IMAGE: lambda: Image.open(MATERIALS_DIR / "panels/parchment_tile.png").convert("RGBA"),
    CITY_EDGES_IMAGE: lambda: Image.open(MATERIALS_DIR / "panels/parchment.png").convert("RGBA"),
    "General/CloseButton": close_plate,  # the dark bronze plate; the game draws the X
    "General/IconDisc": icon_disc,  # round icons: a white disc the code tints...
    "General/IconRing": icon_ring,  # ...under the design's bronze ring
    "OnlineScreen/NationShieldField": nation_shield_field,  # country cards: a field the code tints in the nation's colour...
    "OnlineScreen/NationShield": nation_shield,  # ...under the painted bronze shield's rim
    # owner 2026-12-11 "seamless painted" minimap: Codex's painted hex per terrain (MinimapTerrain.kt)
    **{f"{minimap_tiles.FOLDER}/{name}": (lambda n=name: minimap_tiles.tile(n)) for name in minimap_tiles.NAMES},
    "WorldScreen/Minimap/BorderDash": minimap_tiles.border_dash,   # the atlas's dotted territory line
    # owner 2026-12-11, world map look 1 ("living kingdom"): the pieces on the players' hexes
    **{f"{kingdom_pieces.FOLDER}/{name}": (lambda n=name: kingdom_pieces.piece(n)) for name in kingdom_pieces.BOXES},
    f"{kingdom_pieces.FOLDER}/Frame": kingdom_pieces.frame,
    # owner 2026-12-18: the realistic world map's lit rim with round corners, tinted by the game
    f"{kingdom_pieces.FOLDER}/RimBand": world_rim.band,
    f"{kingdom_pieces.FOLDER}/RimLine": world_rim.line,
    world_ground.NAME: world_ground.tile,   # the world map's endless meadow under the players' hexes
    # owner 2026-12-11 "it looks very repeating": the peaks, forests and dunes the world scatters over its land
    **{f"{folder}/{name}": (lambda n=name, look=look: world_features.piece(n, look))
       for look, (_, folder) in world_features.LOOKS.items() for name in world_features.NAMES},
    # owner 2026-12-11, top bar option 2 "matching design": the silver book and mask in the mock-up's gold
    **{f"{staticons.FOLDER}/{stat}": (lambda st=stat: staticons.gold(st)) for stat in staticons.SILVER},
}
