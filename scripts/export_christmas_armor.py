"""Fit Holly's hat, ears and jointed tail to the player. Run after export_neko_models.py."""
import argparse
import json
from pathlib import Path

ASSETS = Path(__file__).resolve().parents[1] / "common/src/main/resources/assets/toneko"
HEAD = {"RightEar", "LeftEar", "Hat", "HatFold", "Pom"}
TAIL = {f"Tail{i}" for i in range(10)} | {"TailBell"}


def fit(bone):
    head = bone["name"] in HEAD
    # Fit an eight-pixel player head, and move the tail root to the player's lower back.
    scale = 0.87 if head else 0.88
    offset = [0, 31.9 - 31.8 * scale, 0] if head else [0, 12.8 - 14.39 * scale, 2.2 - 3.52 * scale]

    def transform(point):
        return [round(x * scale + d, 5) for x, d in zip(point, offset)]

    if bone["parent"] in ("Head", "Body"):
        bone["parent"] = "armorHead" if head else "armorBody"
    bone["pivot"] = transform(bone["pivot"])
    for cube in bone.get("cubes", []):
        cube["origin"] = transform(cube["origin"])
        cube["size"] = [round(x * scale, 5) for x in cube["size"]]
        if "pivot" in cube:
            cube["pivot"] = transform(cube["pivot"])
    return bone


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    geo = ASSETS / "geckolib/models"
    anim = ASSETS / "geckolib/animations"
    model = json.loads((geo / "neko/variants/holly.geo.json").read_text())
    rig = model["minecraft:geometry"][0]
    rig["description"]["identifier"] = "geometry.toneko.christmas_armor"
    base = json.loads((geo / "item/armor/neko_armor.geo.json").read_text())["minecraft:geometry"][0]
    parts = [fit(b) for b in rig["bones"] if b["name"] in HEAD | TAIL]
    assert {b["name"] for b in parts} == HEAD | TAIL
    rig["bones"] = [b for b in base["bones"] if b["name"].startswith(("armor", "biped"))] + parts
    idle = json.loads((anim / "neko/variants/holly.animation.json").read_text())["animations"]["misc.idle"]
    idle["bones"] = {k: v for k, v in idle["bones"].items() if k in HEAD | TAIL}
    tracks = {"format_version": "1.8.0", "animations": {"misc.idle": idle}}
    for path, obj in [(geo / "item/armor/christmas.geo.json", model),
                      (anim / "item/armor/christmas.animation.json", tracks)]:
        text = json.dumps(obj, separators=(",", ":")) + "\n"
        if args.check:
            assert path.read_text() == text, path
        else:
            path.write_text(text)


if __name__ == "__main__":
    main()
