"""Rebuild the queen's GeckoLib rig additions and clips, keeping the artist's original UVs.
Run with Python 3. Only edits the named parts of the existing model and the boss animation JSON.
"""
import json
from pathlib import Path

root = Path(__file__).resolve().parents[1] / 'common/src/main/resources/assets/toneko/geckolib'
model = root / 'models/neko/boss/mouflet.geo.json'
output = root / 'animations/neko/boss/mouflet.animation.json'
source = model.read_text()
source = source.replace('"geometry.alex"', '"geometry.mouflet"')
for old, new in [('bone2', 'LeftHornTip'), ('bone3', 'RightHornTip'),
                 ('bone6', 'LeftWingElbow'), ('bone7', 'LeftWingTip'),
                 ('bone8', 'RightWingElbow'), ('bone9', 'RightWingTip')]:
    source = source.replace(f'"{old}"', f'"{new}"')

# Sample solid texels from the existing 128px skin. No changes to hair, clothing or the atlas.
texels = {'ink': [4, 4], 'coral': [8, 20], 'silver': [46, 23], 'lilac': [60, 24],
          'plum': [47, 37], 'violet': [47, 38], 'skin': [45, 38], 'rose': [52, 24]}
parts = []


def part(name, parent, pivot, rotation=None):
    b = dict(name=name, parent=parent, pivot=pivot, cubes=[])
    if rotation:
        b['rotation'] = rotation
    parts.append(b)
    return b['cubes']


def box(cubes, color, pos, size, rotation=None):
    uv = {face: dict(uv=texels[color], uv_size=[1, 1])
          for face in ('north', 'south', 'west', 'east', 'up', 'down')}
    c = dict(origin=[round(x, 4) for x in pos], size=size, uv=uv)
    if rotation:
        c.update(pivot=[round(x + w / 2, 4) for x, w in zip(pos, size)], rotation=rotation)
    cubes.append(c)


# The whole circlet pivots around the centre of the head when it slips.
crown = part('CrookedCrown', 'Head', [0, 28, 0], [4, -8, 9])
for z in (-3, 0.8):
    box(crown, 'ink', [-2.05, 32.23, z], [5, 0.92, 0.42])
    box(crown, 'lilac', [-2.1, 32.9, z - .04], [5.1, .32, .5])
    box(crown, 'silver', [-2.1, 32.32, z - .04], [5.1, .2, .5])
for x in (-2.05, 2.53):
    box(crown, 'plum', [x, 32.23, -2.58], [.42, .92, 3.38])
    box(crown, 'lilac', [x - .04, 32.9, -2.54], [.5, .32, 3.3])
    for z in (-3.04, .76):
        box(crown, 'lilac', [x - .08, 33.22, z], [.58, 1.06, .52])
        box(crown, 'silver', [x - .12, 34.28, z - .07], [.66, .66, .66], [0, 0, 45])
for i in (-1, 1):
    box(crown, 'silver', [.22 + i * .97, 33.09, -3.03], [.46, 1.4, .45], [0, 0, -i * 38])
    box(crown, 'coral', [.21 + i * 1.53, 32.55, -3.1], [.48, .48, .16], [0, 0, 45])
box(crown, 'plum', [-.42, 33.07, -3.17], [1.74, 1.74, .45], [0, 0, 45])
box(crown, 'coral', [-.15, 33.34, -3.26], [1.2, 1.2, .24], [0, 0, 45])
box(crown, 'silver', [.06, 34, -3.3], [.36, .36, .12])
box(crown, 'lilac', [.18, 35.02, -3.05], [.54, .54, .46], [0, 0, 45])

# Continuous curved tail, hinged at the rump, the low bend and the heart.
tail = part('DevilTail', 'UpBody', [0, 13.25, 2])
box(tail, 'ink', [-.46, 12.8, 1.8], [.92, .92, 3.6])
box(tail, 'ink', [-.4, 9.2, 4.5], [.8, 4.2, .85])
box(tail, 'lilac', [-.48, 10.46, 4.42], [.96, .5, 1.01])
bend = part('TailBend', 'DevilTail', [0, 9.5, 4.9], [0, 21, 0])
for x, y, length, angle in [(1.4, 8.35, 4.4, 37), (6.5, 7.27, 7.6, 0),
                            (11.5, 8.35, 4.25, -38), (13, 11.05, 3.7, -84)]:
    box(bend, 'ink', [x - length / 2, y - .36, 4.52], [length, .72, .76], [0, 0, angle])
box(bend, 'lilac', [12.65, 11.9, 4.42], [.97, .53, .96])
heart = part('TailHeart', 'TailBend', [13.15, 12.55, 4.9], [0, -21, 11])
for row, width in enumerate([1, 3, 5, 7, 7]):
    box(heart, 'ink', [13.15 - .3 * width, 12.45 + row * .6, 4.45], [round(width*.6, 2), .6, .9])
    if row:
        box(heart, 'coral', [13.15 - .3 * (width-2), 12.45 + row * .6, 4.39],
            [round((width-2)*.6, 2), .6, 1.02])
for dx in (-1.2, 1.2):
    box(heart, 'ink', [12.25 + dx, 15.45, 4.45], [1.8, .6, .9])
    box(heart, 'coral', [12.55 + dx, 15.18, 4.36], [1.2, .55, 1.08])
box(heart, 'ink', [12.85, 14.85, 4.3], [.6, .6, 1.2])
box(heart, 'silver', [11.8, 14.72, 4.24], [.5, .5, 1.31])

# Faces sit inside the head until their animation brings them just outside the painted eyes.
# The fringe (z=-4.5) still overlaps the patch, as on the original skin.
faces = ('Normal', 'Proud', 'Puzzled', 'Pout', 'Silly', 'Blink')
for name in faces:
    face = part('Face' + name, 'Head', [0, 25.5, -3])
    box(face, 'skin', [-2, 24.02, -3], [4, 3, .04])
    def mark(x, y, w, h, color='ink', tilt=0, depth=1):
        box(face, color, [x - w/2, y - h/2, -3 - depth*.025], [w, h, .03],
            [0, 0, tilt] if tilt else None)
    for s in (-1, 1):
        x = 1.42*s
        mark(s*1.65, 24.99, .6, .22, 'rose')
        if name == 'Normal':
            mark(s*1.44, 25.96, 1.05, 1.83, 'plum')
            mark(s*1.44, 25.48, 1.05, .82, 'violet', depth=2)
            mark(s*1.44, 25.29, .57, .38, 'lilac', depth=3)
            mark(s*1.44 - .14, 26.41, .4, .41, 'silver', depth=3)
            mark(s*1.51, 26.85, 1.16, .22, 'ink', s*7, depth=2)
        elif name == 'Silly':
            for d in (-1, 1):
                mark(x, 25.95, 1.29, .27, 'plum', d*45)
        elif name == 'Blink':
            mark(x, 25.8, 1, .22, 'plum')
        elif name == 'Pout':
            mark(x, 25.86, 1.12, .25, 'plum', s*18)
            mark(s*1.74, 25.49, .28, .64, 'lilac')
            mark(s*1.74, 25.6, .17, .21, 'silver', depth=2)
        elif name == 'Proud':
            mark(x, 26, 1.19, .29, 'plum', -14*s)
            mark(s*.94, 25.78, .32, .36, 'plum')
        else:
            mark(x, 25.92, .96, 1.23, 'plum')
            mark(x, 25.84, .54, .64, 'silver', depth=2)
            mark(x, 26.74, 1, .18, 'plum', -16*s)
    if name == 'Normal':
        mark(0, 24.59, .58, .15, 'plum')
        mark(.39, 24.68, .33, .16, 'plum', -38)
    elif name == 'Proud':
        for s in (-1, 1):
            mark(s*.25, 24.69, .48, .18, 'plum', 13*s)
            mark(s*.55, 24.81, .29, .17, 'plum', -48*s)
    elif name == 'Puzzled':
        mark(0, 24.6, .47, .49, 'plum')
        mark(0, 24.55, .24, .22, 'rose', depth=2)
    elif name == 'Pout':
        for s in (-1, 1):
            mark(s*.23, 24.63, .55, .18, 'plum', s*24)
    elif name == 'Silly':
        mark(0, 24.68, 1, .25, 'plum')
        mark(.14, 24.49, .5, .41, 'coral', depth=2)
    else:
        mark(0, 24.69, .6, .15, 'rose')

# ItemArmorGeoLayer reads the first cube to scale the chestplate. The two torso
# joints are each half-height, so give the armor its own full-size, faceless cube.
part('Body', 'UpperBody', [0, 24, 0]).append(dict(origin=[-4, 12, -2], size=[8, 12, 4], uv={}))

# Leave artist-formatted bones untouched when rebuilding.
start = source.index('\n\t\t\t\t{\n\t\t\t\t\t"name": "molang"')
prefix = source[:start]
if '\n\t\t\t\t{"name": "CrookedCrown"' in prefix:
    prefix = prefix[:prefix.index('\n\t\t\t\t{"name": "CrookedCrown"')]
def format_part(b):
    attrs = {key: val for key, val in b.items() if key != 'cubes'}
    head = json.dumps(attrs)[:-1]
    cubes = ',\n'.join('\t' * 5 + json.dumps(c) for c in b['cubes'])
    return '\n' + '\t' * 4 + head + ', "cubes": [\n' + cubes + '\n' + '\t' * 4 + ']},'


source = prefix + ''.join(format_part(b) for b in parts) + source[start:]
bones = json.loads(source)['minecraft:geometry'][0]['bones']
assert len(set(b['name'] for b in bones)) == len(bones)
model.write_text(source)

# Bone rotations are offsets from the model's folded resting pose.
clips = {}


def keys(duration, *vectors):
    return {str(round(i * duration / (len(vectors)-1), 4)):
            dict(vector=v, easing='easeInOutSine') for i, v in enumerate(vectors)}


def rotate(duration, *points):
    return {'rotation': keys(duration, *points)}


def cycle(duration, a, b):
    return rotate(duration, a, b, a)


def pos(duration, a, b):
    return {'position': keys(duration, a, b, a)}


def clip(name, length, tracks, loop=True):
    clips[name] = dict(loop=loop, animation_length=length, bones=tracks)


def wings(duration, lift=6, spread=0, beat=3):
    result = {}
    for side, root_name, s in [('Right', 'R_Wing2', 1), ('Left', 'L_Wing', -1)]:
        result[root_name] = cycle(duration, [0, s*spread*.25, -s*(lift+beat)],
                                   [0, -s*beat*.35, -s*(lift-beat)])
        result[side+'WingElbow'] = rotate(duration, [0, -s*spread*.8, 0],
            [-beat*.3, -s*(spread*.8+beat*.4), -s*beat*.2], [0, -s*spread*.8, 0],
            [beat*.3, -s*(spread*.8-beat*.4), s*beat*.2], [0, -s*spread*.8, 0])
        result[side+'WingTip'] = cycle(duration, [beat*.25, -s*(spread*.96-beat*.3), 0],
                                        [-beat*.25, -s*(spread*.96+beat*.3), 0])
    return result


def swish(duration, amp=1):
    return {'DevilTail': cycle(duration, [-3, -9*amp, 0], [6, 13*amp, 0]),
            'TailBend': rotate(duration, [0, 0, 0], [3, -9*amp, -6*amp],
                               [0, 0, 0], [-3, 9*amp, 6*amp], [0, 0, 0]),
            'TailHeart': cycle(duration, [0, 12*amp, -10*amp], [0, -7*amp, 9*amp])}


clip('misc.idle', 3, {**wings(3, 17, 32), **swish(3),
    'UpperBody': cycle(3, [-1, 0, 0], [1.5, 0, 0]),
    'Head': cycle(3, [0, -3, -2], [-3, 3, 2]),
    'CrookedCrown': cycle(3, [0, 0, -1], [2, 1, 2]),
    'LeftArm': cycle(3, [3, 0, -5], [0, 0, -8]),
    'RightArm': cycle(3, [0, 0, 6], [3, 0, 4])})

for run, duration, stride in [(False, .84, 28), (True, .56, 44)]:
    walk = {**wings(duration, 15 if run else 8, 15, 6), **swish(duration, .6),
            'UpBody': cycle(duration, [8 if run else 3, -6, 0], [8 if run else 3, 6, 0]),
            'AllBody': {'position': keys(duration, [0, 0, 0], [0, .6, 0], [0, 0, 0], [0, .6, 0], [0, 0, 0])}}
    for side, s in [('Left', 1), ('Right', -1)]:
        walk[side+'Arm'] = cycle(duration, [s*stride*.75, 0, -s*6], [-s*stride*.75, 0, -s*6])
        walk[side+'Leg'] = cycle(duration, [-s*stride, 0, 0], [s*stride, 0, 0])
        bent = [42 if run else 26, 0, 0]
        walk[side+'LowerLeg'] = rotate(duration, [3, 0, 0], bent if s < 0 else [0, 0, 0],
                                        [3, 0, 0], bent if s > 0 else [0, 0, 0], [3, 0, 0])
    clip('move.run' if run else 'move.walk', duration, walk)

clip('misc.sit', 3, {**swish(3, .4), **wings(3, 48, 48),
    'LeftLeg': {'rotation': [-87, -12, 0]}, 'RightLeg': {'rotation': [-87, 12, 0]},
    'RightArm': {'rotation': [-27, 0, 8]}, 'LeftArm': {'rotation': [-27, 0, -8]}})
for mode in ('crawl', 'swim'):
    d = 1.25
    clip('move.'+mode, d, {**wings(d, 8, 0), **swish(d, .5),
        'AllBody': {'rotation': [85, 0, 0]}, 'Head': {'rotation': [-70, 0, 0]},
        'LeftLeg': cycle(d, [12, 0, 0], [-12, 0, 0]),
        'RightLeg': cycle(d, [-12, 0, 0], [12, 0, 0]),
        'LeftArm': cycle(d, [-138, 0, -24], [-58, 0, -32]),
        'RightArm': cycle(d, [-58, 0, 32], [-138, 0, 24])})

for carry in (False, True):
    d = .72 if carry else .9
    clip('queen.carry' if carry else 'queen.fly', d, {
        **wings(d, 31, 78, 24), **swish(d, .45),
        'AllBody': pos(d, [0, -.7, 0], [0, .85, 0]),
        'UpBody': cycle(d, [7, 0, 0], [13, 0, 0]),
        'Head': cycle(d, [-12, 0, 0], [-8, 0, 0]),
        'RightLeg': cycle(d, [14, 0, 3], [23, 0, 4]),
        'LeftLeg': cycle(d, [-8, 0, -4], [2, 0, -3]),
        'RightLowerLeg': {'rotation': [32, 0, 0]}, 'LeftLowerLeg': {'rotation': [42, 0, 0]},
        'LeftArm': {'rotation': [-97, -10, -12] if carry else [17, 0, -31]},
        'RightArm': {'rotation': [-97, 10, 12] if carry else [17, 0, 31]}})

clip('queen.charm', 2, {**wings(2, 25, 55, 10), **swish(2, 1.3),
    'UpBody': cycle(2, [-5, 8, 2], [6, -8, -2]),
    'Head': cycle(2, [-4, -6, -9], [2, 5, 7]),
    'LeftArm': cycle(2, [-45, 10, -44], [-86, 10, -26]),
    'RightArm': cycle(2, [-108, -15, 16], [-68, -5, 48]),
    'CrookedCrown': cycle(2, [0, 0, -4], [1, 0, 5])})
clip('queen.spoil', 1.2, {**wings(1.2, 8, 14, 4), **swish(1.2, .5),
    'Head': cycle(1.2, [10, -6, -7], [16, 6, 7]),
    'UpBody': cycle(1.2, [3, 0, 0], [8, 0, 0]),
    'RightArm': cycle(1.2, [-113, -7, 5], [-128, -10, 4]),
    'LeftArm': cycle(1.2, [-128, 10, -4], [-113, 7, -5])})
clip('queen.proud', 1.8, {**wings(1.8, 22, 40, 5), **swish(1.8),
    'Head': cycle(1.8, [-7, 5, 7], [-11, -4, 3]),
    'UpBody': cycle(1.8, [-4, 3, 0], [-6, -4, 0]),
    'LeftArm': {'rotation': [-28, 0, -20]}, 'RightArm': {'rotation': [-68, 0, 25]}})
clip('queen.puzzled', 1.6, {**swish(1.6, .6), **wings(1.6, 12, 23),
    'Head': cycle(1.6, [5, -4, -15], [0, 7, -8]),
    'RightArm': cycle(1.6, [-116, -9, 1], [-121, -10, 3])})

# A single slip, two diminishing rebounds, then hold the lopsided crown over the eyes.
clip('queen.fumble', 1.2, {**wings(1.2, 4, 3, 2),
    'CrookedCrown': rotate(1.2, [0, 0, 0], [9, 0, -6], [73, 5, -9], [49, 6, -21],
                           [65, 7, -15], [54, 8, -21], [58, 8, -19]),
    'Head': rotate(1.2, [0, 0, 0], [-8, 0, 6], [17, 0, -6], [7, 2, 2], [7, 0, -4]),
    'UpBody': rotate(1.2, [0, 0, 0], [14, 0, 0], [8, 0, 0]),
    'LeftArm': rotate(1.2, [0, 0, 0], [-60, 0, -53], [-14, 0, -7]),
    'RightArm': rotate(1.2, [0, 0, 0], [-60, 0, 53], [-10, 0, 7]),
    'TailBend': rotate(1.2, [0, 0, -4], [0, 0, 24], [0, 0, 16])}, 'hold_on_last_frame')
for face in faces:
    clip('face.'+face.lower(), 1, {'Face'+face: {'position': [0, 0, -1.04]}})


# Open the stance just enough to separate the overlapping pant cuffs from the front.
for name in ('misc.idle', 'queen.proud', 'queen.puzzled', 'queen.spoil', 'queen.charm', 'queen.fumble'):
    tilt = 7 if name == 'queen.proud' else 4
    clips[name]['bones'].update({
        'LeftLeg': {'rotation': [-3, -4, -tilt]},
        'RightLeg': {'rotation': [3, 4, tilt]}
    })

# Keep the public express.* animation keys, mapped onto this model's upper body.
common = json.loads((root / 'animations/neko/common.animation.json').read_text())
for name, animation in common['animations'].items():
    if name.startswith('express.'):
        tracks = animation['bones']
        tracks.pop('tail', None)  # The articulated tail follows its own continuous motion.
        if 'Body' in tracks:
            tracks['UpBody'] = tracks.pop('Body')
        clips[name] = animation
for name, animation in clips.items():
    assert set(animation['bones']) <= {b['name'] for b in bones}, name
output.parent.mkdir(exist_ok=True)
def format_clip(name, clip):
    header = json.dumps({k: v for k, v in clip.items() if k != 'bones'})[:-1]
    tracks = ',\n'.join('      ' + json.dumps(k) + ': ' + json.dumps(v)
                         for k, v in clip['bones'].items())
    return '    ' + json.dumps(name) + ': ' + header + ', "bones": {\n' + tracks + '\n    }}'


body = ',\n'.join(format_clip(k, v) for k, v in clips.items())
output.write_text('{\n  "format_version": "1.8.0",\n  "animations": {\n' + body + '\n  }\n}\n')
