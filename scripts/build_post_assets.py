"""Generate art assets, models, recipes, loot table, and worldgen structure for the Post Station."""
import gzip
import json
import struct
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "common/src/main/resources/assets/toneko"
DATA = ROOT / "common/src/main/resources/data/toneko"


def save_png(path: Path, img: Image.Image) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path, "PNG")


def write_json(path: Path, obj) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


# Colors
RED_DARK = (146, 50, 56, 255)
RED_MID = (188, 69, 72, 255)
RED_LIGHT = (218, 96, 96, 255)
RED_HI = (236, 128, 124, 255)
CREAM = (248, 238, 220, 255)
CREAM_SHADE = (224, 208, 184, 255)
WOOD_DARK = (92, 60, 40, 255)
WOOD_MID = (130, 88, 58, 255)
WOOD_LIGHT = (162, 114, 76, 255)
GOLD = (232, 192, 86, 255)
GOLD_DARK = (176, 134, 48, 255)
PINK = (246, 164, 188, 255)
PINK_DARK = (212, 112, 146, 255)
SLOT_DARK = (56, 30, 32, 255)
ENV_WHITE = (252, 246, 236, 255)
ENV_EDGE = (202, 180, 152, 255)
ENV_FOLD = (230, 214, 190, 255)
CLEAR = (0, 0, 0, 0)


def make_post_station_front() -> None:
    img = Image.new("RGBA", (16, 16), RED_MID)
    px = img.load()
    # Subtle vertical plank/paint shading & border
    for y in range(16):
        for x in range(16):
            if x in (0, 15) or y in (0, 15):
                px[x, y] = RED_DARK
            elif x == 1 or y == 1:
                px[x, y] = RED_HI
            elif x == 14 or y == 14:
                px[x, y] = RED_DARK
            elif (x + y) % 5 == 0:
                px[x, y] = RED_LIGHT
    # Brass corner rivets
    for rx, ry in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px[rx, ry] = GOLD
    # Mail slot plate near top
    for y in range(3, 7):
        for x in range(3, 13):
            px[x, y] = CREAM if y in (3, 6) or x in (3, 12) else SLOT_DARK
    px[3, 3] = GOLD_DARK
    px[12, 3] = GOLD_DARK
    px[3, 6] = GOLD_DARK
    px[12, 6] = GOLD_DARK
    # Cream inner panel for cat paw emblem
    for y in range(8, 14):
        for x in range(4, 12):
            px[x, y] = CREAM if (x not in (4, 11) and y not in (8, 13)) else CREAM_SHADE
    # Pink cat paw
    for rx, ry in ((6, 9), (8, 8), (10, 9)):
        px[rx, ry] = PINK_DARK
    for rx, ry in ((7, 11), (8, 11), (9, 11), (7, 12), (8, 12), (9, 12)):
        px[rx, ry] = PINK if (rx, ry) != (8, 11) else PINK_DARK
    px[8, 12] = PINK
    save_png(ASSETS / "textures/block/post_station_front.png", img)


def make_post_station_side() -> None:
    img = Image.new("RGBA", (16, 16), RED_MID)
    px = img.load()
    for y in range(16):
        for x in range(16):
            if x in (0, 15) or y in (0, 15):
                px[x, y] = RED_DARK
            elif y == 1 or x == 1:
                px[x, y] = RED_LIGHT
            elif y == 7 or y == 8:
                px[x, y] = CREAM if y == 7 else CREAM_SHADE
            elif (x + y * 2) % 7 == 0:
                px[x, y] = RED_LIGHT
    # Brass rivets
    for rx, ry in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px[rx, ry] = GOLD
    save_png(ASSETS / "textures/block/post_station_side.png", img)


def make_post_station_top() -> None:
    img = Image.new("RGBA", (16, 16), RED_MID)
    px = img.load()
    for y in range(16):
        for x in range(16):
            if x in (0, 15) or y in (0, 15):
                px[x, y] = RED_DARK
            elif y in (1, 5, 9, 13):
                px[x, y] = RED_HI
            elif y in (4, 8, 12):
                px[x, y] = RED_DARK
            elif (x + y) % 4 == 0:
                px[x, y] = RED_LIGHT
    # Cream center ridge
    for x in range(2, 14):
        px[x, 7] = CREAM
        px[x, 8] = CREAM_SHADE
    px[7, 7] = GOLD
    px[8, 7] = GOLD
    save_png(ASSETS / "textures/block/post_station_top.png", img)


def make_post_station_post() -> None:
    img = Image.new("RGBA", (16, 16), WOOD_MID)
    px = img.load()
    for y in range(16):
        for x in range(16):
            if x in (0, 15):
                px[x, y] = WOOD_DARK
            elif x % 4 == 1:
                px[x, y] = WOOD_LIGHT
            elif x % 4 == 3:
                px[x, y] = WOOD_DARK if y % 3 == 0 else WOOD_MID
            elif (x + y) % 6 == 0:
                px[x, y] = WOOD_LIGHT
    # Top/bottom cap trim
    for x in range(16):
        px[x, 0] = WOOD_DARK
        px[x, 15] = WOOD_DARK
    save_png(ASSETS / "textures/block/post_station_post.png", img)


def make_post_station_flag() -> None:
    img = Image.new("RGBA", (16, 16), GOLD)
    px = img.load()
    for y in range(16):
        for x in range(16):
            if x in (0, 15) or y in (0, 15):
                px[x, y] = RED_DARK
            elif y < 10 and x > 3:
                px[x, y] = PINK if (x + y) % 3 else PINK_DARK
            else:
                px[x, y] = GOLD if y % 2 == 0 else GOLD_DARK
    save_png(ASSETS / "textures/block/post_station_flag.png", img)


def make_letter_item() -> None:
    img = Image.new("RGBA", (16, 16), CLEAR)
    px = img.load()
    # Envelope body: x 1..14, y 4..12
    for y in range(4, 13):
        for x in range(1, 15):
            if y in (4, 12) or x in (1, 14):
                px[x, y] = ENV_EDGE
            else:
                px[x, y] = ENV_WHITE
    # Soft bottom shadow
    for x in range(2, 14):
        px[x, 11] = ENV_FOLD
    # Envelope flap diagonal lines
    for i in range(0, 6):
        px[2 + i, 5 + i // 2] = ENV_EDGE if i % 2 == 0 else ENV_FOLD
        px[13 - i, 5 + i // 2] = ENV_EDGE if i % 2 == 0 else ENV_FOLD
    # Lower corner fold lines
    for i in range(1, 4):
        px[1 + i, 12 - i] = ENV_FOLD
        px[14 - i, 12 - i] = ENV_FOLD
    # Pink wax seal with tiny paw highlight at center
    for y in range(7, 10):
        for x in range(6, 10):
            if (x, y) in ((6, 7), (9, 7), (6, 9), (9, 9)):
                continue
            px[x, y] = PINK
    px[7, 8] = PINK_DARK
    px[8, 8] = PINK_DARK
    px[7, 7] = (255, 214, 226, 255)
    # Subtle tiny red heart/corner stamp top-right
    px[12, 5] = RED_LIGHT
    px[12, 6] = RED_DARK
    px[11, 5] = RED_MID
    save_png(ASSETS / "textures/item/letter.png", img)


def box_faces(north=None, south=None, east=None, west=None, up=None, down=None, default="#side"):
    mapping = {
        "north": north or default,
        "south": south or default,
        "east": east or default,
        "west": west or default,
        "up": up or default,
        "down": down or default,
    }
    return {k: {"texture": v} for k, v in mapping.items()}


def make_post_station_models() -> None:
    base_textures = {
        "particle": "toneko:block/post_station_front",
        "front": "toneko:block/post_station_front",
        "side": "toneko:block/post_station_side",
        "top": "toneko:block/post_station_top",
        "post": "toneko:block/post_station_post",
        "flag": "toneko:block/post_station_flag",
        "envelope": "toneko:item/letter",
    }
    display = {
        "gui": {"rotation": [25, 225, 0], "translation": [0, -0.5, 0], "scale": [0.68, 0.68, 0.68]},
        "ground": {"translation": [0, 3, 0], "scale": [0.35, 0.35, 0.35]},
        "fixed": {"scale": [0.5, 0.5, 0.5]},
        "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.4, 0.4, 0.4]},
        "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.45, 0.45, 0.45]},
    }

    common_elements = [
        # Base plinth
        {"from": [4, 0, 4], "to": [12, 1.5, 12], "faces": box_faces(default="#post")},
        # Wooden support post
        {"from": [6.5, 1.5, 6.5], "to": [9.5, 6.5, 9.5], "faces": box_faces(default="#post")},
        # Support bracket
        {"from": [4.5, 6.0, 5.0], "to": [11.5, 7.0, 11.0], "faces": box_faces(default="#post")},
        # Mailbox body (front faces north in base model)
        {
            "from": [3, 7, 3.5],
            "to": [13, 13.5, 12.5],
            "faces": box_faces(north="#front", south="#side", east="#side", west="#side", up="#top", down="#post"),
        },
        # Cute overhanging gable roof
        {"from": [2, 13.5, 2.5], "to": [14, 14.8, 13.5], "faces": box_faces(default="#top")},
        {"from": [3.5, 14.8, 3.5], "to": [12.5, 15.8, 12.5], "faces": box_faces(default="#top")},
        # Cute cat ears on top of the roof
        {"from": [3.2, 15.6, 5.0], "to": [5.4, 17.5, 7.0], "faces": box_faces(north="#flag", default="#top")},
        {"from": [10.6, 15.6, 5.0], "to": [12.8, 17.5, 7.0], "faces": box_faces(north="#flag", default="#top")},
    ]

    # Flag down (no mail)
    no_mail_elements = common_elements + [
        {"from": [13.0, 9.8, 7.5], "to": [13.6, 10.6, 12.0], "faces": box_faces(default="#flag")},
        {"from": [13.0, 8.8, 10.5], "to": [13.6, 10.6, 12.6], "faces": box_faces(default="#flag")},
    ]
    write_json(
        ASSETS / "models/block/post_station.json",
        {
            "parent": "minecraft:block/block",
            "render_type": "minecraft:cutout",
            "textures": base_textures,
            "display": display,
            "elements": no_mail_elements,
        },
    )

    # Flag raised + envelope peeking out front slot (has mail)
    has_mail_elements = common_elements + [
        {"from": [13.0, 10.0, 7.5], "to": [13.6, 15.2, 8.3], "faces": box_faces(default="#flag")},
        {"from": [13.0, 13.0, 8.3], "to": [13.6, 15.2, 10.8], "faces": box_faces(default="#flag")},
        {
            "from": [5.5, 10.8, 2.0],
            "to": [10.5, 11.4, 3.8],
            "rotation": {"origin": [8, 11, 3.5], "axis": "x", "angle": -15},
            "faces": box_faces(default="#envelope"),
        },
    ]
    write_json(
        ASSETS / "models/block/post_station_has_mail.json",
        {
            "parent": "minecraft:block/block",
            "render_type": "minecraft:cutout",
            "textures": base_textures,
            "display": display,
            "elements": has_mail_elements,
        },
    )

    # Blockstate: 4 facing x 2 has_mail
    variants = {}
    for facing, y_rot in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for has_mail in (False, True):
            model = "toneko:block/post_station_has_mail" if has_mail else "toneko:block/post_station"
            entry = {"model": model}
            if y_rot:
                entry["y"] = y_rot
            variants[f"facing={facing},has_mail={'true' if has_mail else 'false'}"] = entry
    write_json(ASSETS / "blockstates/post_station.json", {"variants": variants})

    # Item models
    write_json(ASSETS / "models/item/post_station.json", {"parent": "toneko:block/post_station"})
    write_json(ASSETS / "items/post_station.json", {"model": {"type": "minecraft:model", "model": "toneko:item/post_station"}})
    write_json(
        ASSETS / "models/item/letter.json",
        {"parent": "minecraft:item/generated", "textures": {"layer0": "toneko:item/letter"}},
    )
    write_json(ASSETS / "items/letter.json", {"model": {"type": "minecraft:model", "model": "toneko:item/letter"}})


def make_recipe_and_loot() -> None:
    write_json(
        DATA / "recipe/post_station.json",
        {
            "type": "minecraft:crafting_shaped",
            "category": "decorations",
            "pattern": ["DLD", "IPI", " W "],
            "key": {
                "D": "minecraft:red_dye",
                "L": "minecraft:paper",
                "I": "minecraft:iron_ingot",
                "P": "#minecraft:planks",
                "W": "#minecraft:wooden_fences",
            },
            "result": {"id": "toneko:post_station", "count": 1},
        },
    )
    write_json(
        DATA / "loot_table/blocks/post_station.json",
        {
            "type": "minecraft:block",
            "pools": [
                {
                    "rolls": 1,
                    "entries": [{"type": "minecraft:item", "name": "toneko:post_station"}],
                    "conditions": [{"condition": "minecraft:survives_explosion"}],
                }
            ],
        },
    )


def nbt_string(value: str) -> bytes:
    encoded = value.encode("utf-8")
    return struct.pack(">H", len(encoded)) + encoded


def nbt_encode(value):
    if isinstance(value, bytes):
        return 1, value
    if isinstance(value, int):
        return 3, struct.pack(">i", value)
    if isinstance(value, float):
        return 6, struct.pack(">d", value)
    if isinstance(value, str):
        return 8, nbt_string(value)
    if isinstance(value, list):
        if not value:
            return 9, struct.pack(">Bi", 0, 0)
        entries = [nbt_encode(v) for v in value]
        assert len({t for t, _ in entries}) == 1
        return 9, struct.pack(">Bi", entries[0][0], len(entries)) + b"".join(v for _, v in entries)
    entries = []
    for name, v in value.items():
        tag, payload = nbt_encode(v)
        entries.append(bytes([tag]) + nbt_string(name) + payload)
    return 10, b"".join(entries) + b"\0"


def make_outpost_structure() -> None:
    # 7 x 6 x 7 cozy wooden courier kiosk
    blocks = {}
    palette = []

    def place(x: int, y: int, z: int, name: str, **props) -> None:
        full_name = name if ":" in name else "minecraft:" + name
        state = {"Name": full_name}
        if props:
            state["Properties"] = props
        if state not in palette:
            palette.append(state)
        blocks[(x, y, z)] = {"pos": [x, y, z], "state": palette.index(state)}

    # Foundation (y=0)
    for x in range(7):
        for z in range(7):
            if (x == 0 or x == 6) and (z == 0 or z == 6):
                place(x, 0, z, "cobblestone")
            elif 1 <= x <= 5 and 1 <= z <= 5:
                place(x, 0, z, "cherry_planks" if (x + z) % 2 == 0 else "oak_planks")
            else:
                place(x, 0, z, "stone_bricks")

    # Corner pillars (y=1..3)
    for px, pz in ((1, 1), (5, 1), (1, 5), (5, 5)):
        for y in (1, 2, 3):
            place(px, y, pz, "stripped_oak_log", axis="y")

    # Low side railings / fences and cozy bench
    for i in (2, 3, 4):
        place(i, 1, 1, "cherry_fence")
    place(1, 1, 2, "cherry_fence")
    place(1, 1, 4, "cherry_fence")
    place(5, 1, 2, "cherry_fence")
    place(5, 1, 4, "cherry_fence")
    # Small flower pots & lanterns on corners
    place(1, 2, 1, "oak_fence")
    place(5, 2, 1, "oak_fence")
    place(1, 1, 3, "potted_cherry_sapling")
    place(5, 1, 3, "barrel", facing="west", open="false")
    # Center-back oak bench / shelf feel
    place(3, 1, 2, "cherry_stairs", facing="north", half="bottom", shape="straight", waterlogged="false")

    # Post Station in the center facing south (toward entrance z=6)
    place(3, 1, 4, "toneko:post_station", facing="south", has_mail="false")

    # Roof eaves (y=4)
    for x in range(7):
        for z in range(7):
            if x in (0, 6) and z in (0, 6):
                continue
            if x in (0, 6) or z in (0, 6):
                place(x, 4, z, "red_terracotta" if (x + z) % 2 == 0 else "white_terracotta")
            else:
                place(x, 4, z, "cherry_planks")

    # Raised roof center (y=5)
    for x in range(2, 5):
        for z in range(2, 5):
            place(x, 5, z, "red_terracotta" if (x == 3 or z == 3) else "pink_terracotta")
    # Little hanging lantern inside
    place(3, 3, 3, "lantern", hanging="true", waterlogged="false")

    template = {
        "DataVersion": 4790,
        "size": [7, 6, 7],
        "palette": palette,
        "blocks": [blocks[p] for p in sorted(blocks, key=lambda k: (k[1], k[0], k[2]))],
        "entities": [
            {
                "blockPos": [2, 1, 4],
                "pos": [2.5, 1.0, 4.5],
                "nbt": {"id": "toneko:courier_neko", "PersistenceRequired": b"\x01"},
            }
        ],
    }
    target = DATA / "structure/post_station_outpost.nbt"
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_bytes(gzip.compress(b"\x0a\0\0" + nbt_encode(template)[1], mtime=0))

    # Worldgen JSONs
    write_json(
        DATA / "tags/worldgen/biome/has_post_station.json",
        {
            "replace": False,
            "values": [
                "minecraft:plains",
                "minecraft:sunflower_plains",
                "minecraft:meadow",
                "minecraft:cherry_grove",
                "minecraft:flower_forest",
                "minecraft:forest",
                "minecraft:birch_forest",
            ],
        },
    )
    write_json(
        DATA / "worldgen/template_pool/post_station_outpost_pool.json",
        {
            "name": "toneko:post_station_outpost_pool",
            "fallback": "minecraft:empty",
            "elements": [
                {
                    "weight": 1,
                    "element": {
                        "element_type": "minecraft:single_pool_element",
                        "location": "toneko:post_station_outpost",
                        "projection": "rigid",
                        "processors": "minecraft:empty",
                    },
                }
            ],
        },
    )
    write_json(
        DATA / "worldgen/structure/post_station_outpost.json",
        {
            "type": "minecraft:jigsaw",
            "biomes": "#toneko:has_post_station",
            "step": "surface_structures",
            "spawn_overrides": {},
            "terrain_adaptation": "beard_thin",
            "start_pool": "toneko:post_station_outpost_pool",
            "size": 1,
            "start_height": {"type": "minecraft:constant", "value": {"absolute": 0}},
            "project_start_to_heightmap": "WORLD_SURFACE_WG",
            "max_distance_from_center": 16,
            "use_expansion_hack": False,
        },
    )
    write_json(
        DATA / "worldgen/structure_set/post_station_outpost.json",
        {
            "structures": [{"structure": "toneko:post_station_outpost", "weight": 1}],
            "placement": {
                "type": "minecraft:random_spread",
                "spacing": 38,
                "separation": 16,
                "salt": 51928374,
            },
        },
    )


def main() -> None:
    make_post_station_front()
    make_post_station_side()
    make_post_station_top()
    make_post_station_post()
    make_post_station_flag()
    make_letter_item()
    make_post_station_models()
    make_recipe_and_loot()
    make_outpost_structure()
    print("Generated post station art assets, models, recipe, loot table, and outpost structure.")


if __name__ == "__main__":
    main()
