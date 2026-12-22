#!/usr/bin/env python3
"""Export the reviewed Blockbench rigs and their gameplay animations. Python 3.10+, stdlib only."""
import argparse
import base64
import json
import struct
import uuid
from math import cos, sin, pi, radians, tau
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
ASSETS = REPO / "common/src/main/resources/assets/toneko"
REVISIONS = {
    "mint": "_v6", "snowbell": "_v2", "tsukimi": "_v2", "yuzu": "_v2",
    "berry": "_v2", "mochi": "_v2", "daisy": "_v2",
}
# Bind the bespoke preview performances to the mod's existing network events.
SIGNATURES = {
    "offer_flower": "pet_request", "warm_hands": "purr", "peek": "shy",
    "paws": "pet_request", "hop": "happy_jump", "send_heart": "hug",
    "doze": "yawn", "twirl": "dance", "offer_gift": "hug",
}
DURATIONS = dict(hug=2.2, pet_request=2.1, happy_jump=1.38, purr=2.66,
                 nuzzle=2.26, bow=1.85, dance=2.8, yawn=3.18, shy=2.24,
                 trip=1.24, think=2.68, angry=1.65)
SIDES = [(1, "Right"), (-1, "Left")]
PROPS = ("Cloud", "Daisy", "Heart", "Plush", "Present")


def vec(*values):
    return [int(v) if v == int(v) else round(v, 5) for v in values]


def pivot(x, y, z):
    return vec(-x, y, z)


def rotation(x, y, z):
    return vec(-x, -y, z)


def cube(element, size):
    lo, hi = element["from"], element["to"]
    result = dict(origin=pivot(hi[0], lo[1], lo[2]), size=vec(*(b-a for a, b in zip(lo, hi))), uv={})
    if any(element["rotation"]):
        result.update(pivot=pivot(*element["origin"]), rotation=rotation(*element["rotation"]))
    for direction, face in element["faces"].items():
        u, v, x, y = face["uv"]
        assert not face.get("rotation") and face["texture"] == 0
        assert 0 <= min(u, v, x, y) and max(u, v, x, y) <= size
        if direction in ("up", "down"):
            u, v, x, y = x, y, u, v
        result["uv"][direction] = dict(uv=[u, v], uv_size=vec(x-u, y-v))
    return result


def geometry(model, name, size):
    elements = {e["uuid"]: e for e in model["elements"]}
    bones = {}

    def visit(group, parent=None):
        key = group["name"]
        assert key not in bones, key
        bones[key] = bone = dict(name=key, pivot=pivot(*group["origin"]))
        if parent:
            bone["parent"] = parent
        if any(group["rotation"]):
            bone["rotation"] = rotation(*group["rotation"])
        for child in group["children"]:
            if isinstance(child, str):
                bone.setdefault("cubes", []).append(cube(elements.pop(child), size))
            else:
                visit(child, key)

    for root in model["outliner"]:
        visit(root)
    assert not elements
    for _, side in SIDES:
        hand = side + "Hand"
        parent = hand if hand in bones else side + "Elbow"
        x, _, z = bones[parent]["pivot"]
        key = side + "HandItem"
        bones[key] = dict(name=key, parent=parent, pivot=[x, 13.05, z - .25])
    desc = dict(identifier="geometry.toneko."+name, texture_width=size, texture_height=size,
                visible_bounds_width=5, visible_bounds_height=4, visible_bounds_offset=[0, 1, 0])
    return {"format_version": "1.12.0", "minecraft:geometry": [dict(description=desc, bones=list(bones.values()))]}, bones


def simplify(keys, tolerance):
    """Bound linear interpolation error on all axes, retaining holds before a blink or pop."""
    if len(keys) <= 2:
        return keys
    t0, a = keys[0]
    t1, b = keys[-1]

    def error(i):
        t, p = keys[i]
        f = (t - t0)/(t1 - t0)
        return max(abs(v - x - (y-x)*f) for x, y, v in zip(a, b, p))

    index = max(range(1, len(keys)-1), key=error)
    if error(index) <= tolerance:
        return [keys[0], keys[-1]]
    return simplify(keys[:index+1], tolerance)[:-1] + simplify(keys[index:], tolerance)


class Clip:
    def __init__(self, rig, length, loop=False):
        self.rig, self.length, self.loop = rig, length, loop
        self.bones = {}

    def track(self, bone, channel, keys):
        assert bone in self.rig, bone
        keys = sorted(dict(keys).items())
        eps = {"rotation": .16, "position": .004, "scale": .001}[channel]
        keys = simplify(keys, eps)
        values = {str(round(t, 5)): vec(*v) for t, v in keys}
        if len(keys) == 1 or (len(keys) == 2 and keys[0][1] == keys[1][1]):
            values = vec(*keys[0][1])
        self.bones.setdefault(bone, {})[channel] = values

    def curve(self, bone, fn, channel="rotation", count=32):
        if bone in self.rig:
            convert = rotation if channel == "rotation" else pivot
            self.track(bone, channel, ((self.length*i/count, convert(*fn(i/count))) for i in range(count+1)))

    def show(self, bone, start, end, depth):
        self.track(bone, "position", [(t*self.length, [0, 0, z]) for t, z in
                   [(0, 0), (start-.008, 0), (start, depth), (end, depth), (end+.008, 0), (1, 0)]])

    def face(self, emotion, start, end):
        for _, side in SIDES:
            if "RightLid" in self.rig:
                happy = emotion == "Joy"
                self.show(side+("Smile" if happy else "Lid"), start, end, -.069 if happy else -.058)
            else:
                self.show(side+emotion, start, end, -.178)
        if emotion == "Joy":
            if "Smile" in self.rig:
                self.show("Smile", start, end, -.14)
            else:
                self.show("Greeting", start, end, -.052)

    def finish(self):
        for prop in PROPS:
            if prop in self.rig:
                self.bones.setdefault(prop, {}).setdefault("scale", [.001]*3)
        return dict(loop=self.loop, animation_length=self.length, bones=self.bones)


def authored(rig, source):
    clip = Clip(rig, source["length"], source["loop"] == "loop")
    for animator in source["animators"].values():
        name = animator["name"]
        tracks = {}
        for key in animator["keyframes"]:
            assert key["interpolation"] == "linear"
            point = key["data_points"][0]
            tracks.setdefault(key["channel"], []).append((key["time"], [float(point[k]) for k in "xyz"]))
        for channel, keys in tracks.items():
            clip.track(name, channel, keys)
    return clip


def secondary(c, energy, lift=0):
    """Phase lag along tail and locks. Angles are local, not cumulative world angles."""
    tail = ["Tail"+str(i) for i in range(10)] if "Tail0" in c.rig else ["tail", "bone"] + ["bone"+str(i) for i in range(2, 8)]
    for i, key in enumerate(tail):
        c.curve(key, lambda t: (lift*(i == 0) + 2*energy*sin(tau*t-i*.47),
                                (9 if i == 0 else 2.4)*energy*sin(tau*t-i*.52+.6), 0))
    for s, side in SIDES:
        for i, suffix in enumerate(("Locks", "Back", "Mane", "Curls", "Pigtail", "Bun")):
            c.curve(side+suffix, lambda t: (energy*(2+3*sin(2*tau*t-.38*i)), 0,
                                            energy*s*(2+3*cos(tau*t-.45*i))))
        c.curve(side+"Ear", lambda t: (2*sin(tau*t+s), 0, s*energy*(4*sin(2*tau*t+s*.38)-2)))
    for key in ("Tuft", "Tassel", "Scarf", "Bell", "Satchel", "Pack", "Nightcap"):
        c.curve(key, lambda t: (energy*3*sin(2*tau*t-.45), 0, energy*6*sin(tau*t-.3)))
    for key, swing, lag in (("HatFold", 4, .45), ("Pom", 9, 1.15), ("TailBell", 7, 1.6)):
        c.curve(key, lambda t: (energy*3*sin(tau*t-lag), 0, energy*swing*sin(2*tau*t-lag)))


def run(rig, pace):
    c = Clip(rig, .65*pace, True)
    secondary(c, 1.45, -10)

    def stride(t, side):
        phase = tau*t if side == 1 else tau*t+pi
        thigh = 12 + 37*cos(phase)
        knee = -12 - 54*max(0, -sin(phase+.34))
        return thigh, knee, -thigh-knee-26*max(0, -sin(phase))

    hip, knee, ankle = [rig["Right"+b]["pivot"][1] for b in ("Leg", "Knee", "Foot")]

    def height(t):
        # Match the lowest sole to the ground during support, with two short flight phases.
        def reach(s):
            a, b, d = stride(t, s)
            return (hip-knee)*cos(radians(a))+(knee-ankle)*cos(radians(a+b))+ankle*cos(radians(a+b+d))
        return max(reach(1), reach(-1))-hip + 1.12*max(0, cos(2*tau*t))

    c.curve("Root", lambda t: (.24*sin(tau*t), height(t), 0), "position", 48)
    c.curve("Body", lambda t: (-13+2*cos(2*tau*t), 9*cos(tau*t), 3*sin(tau*t)))
    c.curve("Head", lambda t: (10+1.6*sin(2*tau*t), -6*cos(tau*t), -1.6*sin(tau*t)))
    for s, side in SIDES:
        for i, joint in enumerate(("Leg", "Knee", "Foot")):
            c.curve(side+joint, lambda t: (stride(t, s)[i], 0, 0), count=48)
        c.curve(side+"Arm", lambda t: (-8-34*s*cos(tau*t), 0, s*21))
        c.curve(side+"Elbow", lambda t: (47-15*s*cos(tau*t), 0, -s*10))
    for name, bone in rig.items():
        if "Pleat" in name:
            yaw = radians(bone.get("rotation", [0, 0])[1])
            c.curve(name, lambda t: (7+5*sin(tau*t*2-yaw)+6*max(0, cos(yaw)), 0, 0))
    return c


def sit(rig, length):
    c = Clip(rig, length, True)
    secondary(c, .53, -22)
    c.curve("Root", lambda t: (0, 3.18-rig["RightLeg"]["pivot"][1], 0), "position")
    c.curve("Body", lambda t: (-4+1.8*cos(tau*t), 2*sin(tau*t), 1.4*cos(tau*t)))
    c.curve("Head", lambda t: (1.5+2*sin(tau*t), -7*sin(tau*t), -5+3*cos(tau*t)))
    for s, side in SIDES:
        c.curve(side+"Leg", lambda t: (88, -s*5, 0))
        c.curve(side+"Knee", lambda t: (-14+s, 0, 0))
        c.curve(side+"Foot", lambda t: (11+4*sin(tau*t+s), 0, 0))
        c.curve(side+"Arm", lambda t: (14, 0, s*13))
        c.curve(side+"Elbow", lambda t: (38+2*sin(tau*t), 0, -s*23))
    for name, bone in rig.items():
        if name.startswith("Pleat"):
            yaw = radians(bone.get("rotation", [0, 0])[1])
            c.curve(name, lambda t: (max(0, cos(yaw))*44+6, 0, 0))
        if name.endswith("PleatFront"):
            c.curve(name, lambda t: (47, 0, 0))
    c.face("Blink", .48, .515)
    return c


def prone(rig, swimming, pace):
    c = Clip(rig, (1.05 if swimming else 1.42)*pace, True)
    secondary(c, .86 if swimming else .45, -18)
    tilt = -86 if swimming else -80
    c.curve("Root", lambda t: (0, (5.3 if swimming else 4.1)-rig["Body"]["pivot"][1]+.2*sin(2*tau*t), 3), "position")
    c.curve("Body", lambda t: (tilt+1.4*sin(2*tau*t), 4*cos(tau*t), 5*sin(tau*t)))
    c.curve("Head", lambda t: (62+2*sin(tau*t), -5*cos(tau*t), -4*sin(tau*t)))
    for s, side in SIDES:
        c.curve(side+"Leg", lambda t: (-87+(13 if swimming else 5)*s*cos(tau*t), 0, s*4))
        c.curve(side+"Knee", lambda t: (-12-11*s*sin(tau*t), 0, 0))
        c.curve(side+"Foot", lambda t: (-14+4*s*sin(tau*t), 0, 0))
        if swimming:
            c.curve(side+"Arm", lambda t: (106+48*s*cos(tau*t), 0, s*(51+29*s*sin(tau*t))))
            c.curve(side+"Elbow", lambda t: (33+22*s*sin(tau*t), 0, -s*18))
        else:
            c.curve(side+"Arm", lambda t: (77+18*s*cos(tau*t), 0, s*38))
            c.curve(side+"Elbow", lambda t: (78-17*s*sin(tau*t), 0, -s*24))
    return c


def ease(t):
    return .5-.5*cos(pi*max(0, min(1, t)))


def gesture(rig, name, pace):
    c = Clip(rig, DURATIONS[name]*pace)
    # Each pose fades in, holds for follow-through and releases back to the main controller.
    def weight(t):
        return ease(t/.27)*ease((1-t)/.25)

    def beat(t):
        return sin(2*tau*t)

    def jump(t):
        x = (t-.235)/.42
        return max(0, 4*x*(1-x))

    def bend(t):
        return ease(t/.135)*ease((.235-t)/.10)+.78*ease((t-.655)/.075)*ease((.95-t)/.22)

    # Head, torso, upper arm (pitch/roll), forearm (pitch/roll), ear roll.
    # Positive pitch brings the hand forward. Mirroring is applied at the joint.
    def pose(t, s):
        b, swing = beat(t), sin(tau*t)
        if name == "hug":
            return (-6, 0, 7), (-7, 0, 0), (66, 18), (33, -37), -12
        if name == "pet_request":
            return (13+3*b, 0, 10*swing), (-10, 0, 2*swing), (43+5*b*s, 12), (72, -18), 8*b
        if name == "purr":
            return (7+3*b, 5*swing, 9*b), (-3, 0, -4*b), (19, 20), (72, -47), 6*sin(4*tau*t)
        if name == "nuzzle":
            return (-7+4*b, 15*b, 13*swing), (-13, 6*b, 5*swing), (21, 21), (50, -14), -9+6*b
        if name == "bow":
            return (-13, 0, 0), (-39+2*b, 0, 0), (28, 10), (19, -23), -13
        if name == "dance":
            return (4, -11*b, -12*b), (-3, 14*b, 10*b), (14+17*s*b, 61+28*s*b), (15, 17+22*s*b), 11*b
        if name == "yawn":
            arm = ((42, 2), (99, -20)) if s > 0 else ((16, 104), (23, 38))
            return (16-6*b, -5, -6), (6, 0, 4), *arm, -17
        if name == "shy":
            return (-13, -11, -9), (-6, 0, -4), (35, 5), (103, -23), -21+3*b
        if name == "think":
            arm = ((31, 3), (111, -27)) if s > 0 else ((-6, 23), (14, -5))
            return (5, 15*swing, 13), (-2, 0, -3), *arm, 8*s+3*b
        if name == "angry":
            return (-6+4*b, 0, -3*b), (-12+2*b, 0, 0), (-15, 39), (70, -56), -28
        if name == "trip":
            fall = ease(t/.24)*ease((.82-t)/.52)
            return (15*fall, 0, -8), (-38*fall, 6, 12*fall), (103*fall, 57), (22, 9), -19
        if name == "happy_jump":
            return (8*jump(t), 0, -9), (6*jump(t)-15*bend(t), 0, 0), (6, 24+81*jump(t)), (18, 42*jump(t)), 14*jump(t)
        raise ValueError(name)

    def blend(t, base, target):
        return [a+weight(t)*(b-a) for a, b in zip(base, target)]

    c.curve("Head", lambda t: blend(t, (1, 0, -2), pose(t, 1)[0]))
    c.curve("Body", lambda t: blend(t, (-2, 0, 0), pose(t, 1)[1]))
    for s, side in SIDES:
        for j, part in enumerate(("Arm", "Elbow")):
            def arm(t):
                pitch, roll = pose(t, s)[2+j]
                rest = (-6, 0, s*(4 if "RightHand" in rig else 23)) if j == 0 else (14, 0, -s*3)
                return blend(t, rest, (pitch, 0, roll*s))
            c.curve(side+part, arm)
        c.curve(side+"Ear", lambda t: (0, 0, s*weight(t)*pose(t, s)[4]))
        c.curve(side+"Locks", lambda t: (weight(t)*(-.35*pose(t, s)[1][0]+3*beat(t)), 0, s*weight(t)*5))
    if name == "happy_jump":
        c.curve("Root", lambda t: (0, 4.5*jump(t)-1.26*bend(t), 0), "position", 64)
        for s, side in SIDES:
            c.curve(side+"Leg", lambda t: (26*bend(t)+(24 if s == 1 else -4)*jump(t), 0, 0), count=64)
            c.curve(side+"Knee", lambda t: (-52*bend(t)-43*jump(t), 0, 0), count=64)
            c.curve(side+"Foot", lambda t: (26*bend(t)-6*jump(t), 0, 0), count=64)
    if name != "think":
        emotion = "Joy" if name in ("purr", "hug", "dance", "happy_jump", "nuzzle") else "Blink"
        if name == "angry":
            if "RightHalf" not in rig:
                return c
            emotion = "Half"
        c.face(emotion, .26, .61 if name in ("happy_jump", "trip") else .72)
    return c


def animations(rig, model):
    clips = {}
    for source in model["animations"]:
        group, name = source["name"].split(".")
        key = group+"."+SIGNATURES.get(name, name)
        c = authored(rig, source)
        if group == "express" and name not in ("happy_jump", "hop", "twirl"):
            # Keep locomotion or the sitting pose underneath upper-body performances.
            for bone in list(c.bones):
                if bone == "Root" or bone.endswith(("Leg", "Knee", "Foot")) or "Pleat" in bone:
                    del c.bones[bone]
        clips[key] = c
    pace = clips["move.walk"].length
    clips["move.run"] = run(rig, pace)
    clips["misc.sit"] = sit(rig, clips["misc.idle"].length)
    clips["move.swim"] = prone(rig, True, pace)
    clips["move.crawl"] = prone(rig, False, pace)
    for name in DURATIONS:
        if "express."+name not in clips:
            clips["express."+name] = gesture(rig, name, pace)
    return {"format_version": "1.8.0", "animations": {k: v.finish() for k, v in clips.items()}}


def editable(model, clips):
    """Optional expanded Blockbench copies, keeping the reviewed sources untouched."""
    def groups(items):
        for group in items:
            if isinstance(group, dict):
                yield group
                yield from groups(group["children"])

    def uid(key):
        return str(uuid.uuid5(uuid.NAMESPACE_URL, "toneko/"+key))

    ids = {g["name"]: g["uuid"] for g in groups(model["outliner"])}
    model["animations"] = []
    for name, clip in clips.items():
        animators = {}
        for bone, channels in clip["bones"].items():
            frames = []
            for channel, track in channels.items():
                if isinstance(track, list):
                    track = {"0": track}
                for time, value in track.items():
                    frames.append(dict(channel=channel, time=float(time), interpolation="linear", color=-1,
                                       data_points=[dict(zip("xyz", value))], uuid=uid(name+bone+channel+time)))
            animators[ids[bone]] = dict(name=bone, type="bone", keyframes=frames)
        model["animations"].append(dict(name=name, length=clip["animation_length"], uuid=uid(name),
                                        loop="loop" if clip["loop"] else "once", snapping=120,
                                        selected=False, saved=True, override=False, animators=animators))
    return model


def write(path, data, check=False):
    if not isinstance(data, bytes):
        data = (json.dumps(data, ensure_ascii=False, allow_nan=False, separators=(",", ":"))+"\n").encode()
    if check:
        assert path.read_bytes() == data, f"Out of date: {path}"
    else:
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="verify generated files without updating them")
    parser.add_argument("--blockbench-dir", type=Path, help="also write editable copies with all gameplay tracks")
    args = parser.parse_args()
    variants = json.loads((ASSETS/"neko/variants.json").read_text())
    legacy = json.loads((ASSETS/"geckolib/animations/neko/common.animation.json").read_text())["animations"]
    # Self-mapped IDs are summon-only skins with no classic counterpart.
    classic_ids = {skin for skin, model in variants.items() if skin != model}
    assert classic_ids == {p.stem for p in (ASSETS/"textures/neko").glob("*.png")}
    assert not json.loads((ASSETS.parents[1]/"resourcepacks/classic_neko/assets/toneko/neko/variants.json").read_text())
    for name in sorted(set(variants.values())):
        filename = name+REVISIONS.get(name, "")+".bbmodel"
        model = json.loads((REPO/"models/preview"/filename).read_text())
        texture, = model["textures"]
        png = base64.b64decode(texture["source"].split(",", 1)[1], validate=True)
        size = model["resolution"]["width"]
        assert struct.unpack(">II", png[16:24]) == (size, size)
        geo, rig = geometry(model, name, size)
        anim = animations(rig, model)
        assert anim["animations"].keys() == legacy.keys(), name
        for key, clip in anim["animations"].items():
            assert clip["loop"] == (not key.startswith("express.")), key
        write(ASSETS/f"geckolib/models/neko/variants/{name}.geo.json", geo, args.check)
        write(ASSETS/f"geckolib/animations/neko/variants/{name}.animation.json", anim, args.check)
        write(ASSETS/f"textures/neko/variants/{name}.png", png, args.check)
        if args.blockbench_dir:
            assert args.blockbench_dir.resolve() != (REPO/"models/preview").resolve()
            write(args.blockbench_dir/(name+".bbmodel"), editable(model, anim["animations"]))
        print(f"{name}: {len(rig)} bones, {len(model['elements'])} cubes, {len(anim['animations'])} animations")


if __name__ == "__main__":
    main()
