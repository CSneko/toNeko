"""Rebuild Mouflet's floating court for Minecraft 26.1.2 with Python 3."""
import gzip
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / 'common/src/main/resources/data/toneko'
blocks = {}
palette = []


def place(x, y, z, block, nbt=None, **props):
    state = {'Name': 'minecraft:' + block}
    if props:
        state['Properties'] = props
    if state not in palette:
        palette.append(state)
    pos = (x + 17, y + 8, z + 17)
    entry = {'pos': list(pos), 'state': palette.index(state)}
    if nbt:
        entry['nbt'] = nbt
    blocks[pos] = entry


def disk(r):
    for x in range(-r, r + 1):
        for z in range(-r, r + 1):
            if abs(x) + abs(z) <= r + r // 2:
                yield x, z


def square_ring(r):
    for i in range(-r, r):
        yield i, -r
        yield -r, -i
        yield -i, r
        yield r, i


stone = 'polished_blackstone_bricks'
white = 'quartz_bricks'
pink = 'purpur_block'
light = 'sea_lantern'
roof = 'purple_concrete'

# Tapered, hollow keel with a glowing crystal underneath the throne room.
for y, radius in enumerate((1, 2, 4, 7, 10, 13, 15, 16, 16), -8):
    inner = set(disk(max(0, radius - 4))) if -7 < y < -1 else set()
    for x, z in disk(radius):
        if (x, z) in inner:
            continue
        material = stone if y < -2 else (pink if y == -2 else white)
        if y == -8 or (y < -2 and (x == 0 or z == 0)):
            material = light
        if y == 0:
            if abs(x) <= 2 and -10 <= z <= 15:
                material = 'magenta_wool' if abs(x) < 2 else 'pink_wool'
            elif (x % 5 == 0 and z % 5 == 0):
                material = light
            elif (x + z) % 2:
                material = 'smooth_quartz'
        place(x, y, z, material)

# Crenellations and gate. The queen forgot the staircase to the ground.
for i in range(-10, 11):
    for x, z in ((i, 15), (i, -15), (15, i), (-15, i)):
        if z == 15 and abs(i) <= 3:
            continue
        place(x, 1, z, pink)
        if i % 2 == 0:
            place(x, 2, z, white)
for x in range(-4, 5):
    for y in range(1, 9):
        if abs(x) == 4 or y >= 8 - max(0, abs(x) - 1):
            place(x, y, 15, pink if y == 8 else 'quartz_pillar')
    if x % 2 == 0:
        place(x, 9, 15, light if x == 0 else white)

# Four corner towers with lit lancet windows, flared eaves and violet spires.
for cx in (-11, 11):
    for cz in (-11, 11):
        h = 13 if cz < 0 else 9
        for x, z in disk(3):
            place(cx + x, 0, cz + z, stone)
            place(cx + x, h, cz + z, light if x == z == 0 else white)
        for y in range(1, h):
            for x, z in square_ring(2):
                material = pink if y in (1, h-1) else white
                if x == 0 or z == 0:
                    if 3 <= y <= h-3:
                        material = 'pink_stained_glass'
                elif abs(x) == abs(z):
                    material = 'quartz_pillar'
                place(cx+x, y, cz+z, material)
            if y % 4 == 0:
                place(cx, y, cz, light)
        for dy, r in enumerate((3, 2, 2, 1, 1, 0)):
            for x, z in disk(r):
                place(cx+x, h+dy+1, cz+z, roof if dy % 2 else pink)
        place(cx, h+7, cz, 'end_rod')
        place(cx, h+8, cz, 'amethyst_cluster', facing='up')

# Raised dais, oversized velvet seat, and a backlit heart in a crown.
for x in range(-7, 8):
    for z in range(-14, -6):
        place(x, 1, z, pink if abs(x) == 7 else 'smooth_quartz')
    place(x, 1, -6, 'quartz_stairs', facing='north')
    for y in range(2, 10):
        material = 'purple_stained_glass' if abs(x) < 6 else 'quartz_pillar'
        if y == 9 or y == 2:
            material = white
        place(x, y, -14, material)
    for y in range(10, 11 + (2 if abs(x) in (0, 5) else 0)):
        place(x, y, -14, light if y == 12 else pink)
for y, row in enumerate((' XX XX ', 'XXXXXXX', 'XXXXXXX', ' XXXXX ', '  XXX  ', '   X   ')):
    for x, pixel in enumerate(row, -3):
        if pixel == 'X':
            place(x, 9-y, -14, light)
            place(x, 9-y, -13, 'magenta_stained_glass')
for x in range(-2, 3):
    for z in (-12, -11, -10):
        place(x, 2, z, 'crimson_planks')
        place(x, 3, z, 'red_wool' if abs(x) < 2 else 'chiseled_quartz_block')
    for y in range(4, 7):
        place(x, y, -12, 'red_wool' if abs(x) < 2 else 'quartz_pillar')
    if x % 2 == 0:
        place(x, 7, -12, 'gold_block' if x == 0 else 'yellow_terracotta')

# A banquet for twelve. She saved the best seat for a single cake.
for z in range(-4, 7):
    for x in range(-10, -7):
        place(x, 1, z, 'cherry_planks')
    if z % 2 == 0:
        for x, facing in ((-11, 'west'), (-7, 'east')):
            place(x, 1, z, 'crimson_stairs', facing=facing)
        place(-9, 2, z, 'cake' if z == 0 else 'lantern')
    else:
        place(-9, 2, z, 'flower_pot')
for z in range(-5, 7):
    for x in (5, 12):
        if z % 3 == 1:
            for y in range(1, 6):
                place(x, y, z, 'quartz_pillar')
        place(x, 6, z, pink)
    for x in range(6, 12):
        place(x, 6, z, 'pink_stained_glass' if z % 3 != 1 else white)
    place(12, 1, z, white)
    place(12, 2, z, 'chiseled_quartz_block')
for z in (-3, 1, 5):
    for x in (7, 10):
        place(x, 1, z, 'amethyst_block')
        place(x, 2, z, 'amethyst_cluster', facing='up')
    place(9, 1, z, 'chest', {
        'id': 'minecraft:chest',
        'CustomName': {'translate': 'boss.toneko.mouflet.court.treasure'},
        'Items': [{'Slot': bytes([slot]), 'id': 'minecraft:' + item, 'count': count}
                  for slot, item, count in [(10, 'pink_stained_glass', 5), (13, 'amethyst_shard', 3),
                                            (16, {-3: 'diamond', 1: 'cooked_cod', 5: 'golden_apple'}[z], 1)]]
    }, facing='west')


# Minimal big-endian NBT encoding for this template's ASCII identifiers.
def string(value):
    return struct.pack('>H', len(value)) + value.encode('ascii')


def encode(value):
    if isinstance(value, bytes):
        return 1, value
    if isinstance(value, int):
        return 3, struct.pack('>i', value)
    if isinstance(value, float):
        return 6, struct.pack('>d', value)
    if isinstance(value, str):
        return 8, string(value)
    if isinstance(value, list):
        entries = [encode(v) for v in value]
        assert len({t for t, _ in entries}) == 1
        return 9, struct.pack('>Bi', entries[0][0], len(entries)) + b''.join(v for _, v in entries)
    entries = []
    for name, v in value.items():
        tag, payload = encode(v)
        entries.append(bytes([tag]) + string(name) + payload)
    return 10, b''.join(entries) + b'\0'


template = {
    'DataVersion': 4790, 'size': [35, 30, 35], 'palette': palette,
    'blocks': [blocks[pos] for pos in sorted(blocks, key=lambda p: (p[1], p[0], p[2]))],
    'entities': [{'blockPos': [17, 10, 9], 'pos': [17.5, 10.0, 9.5],
                  'nbt': {'id': 'toneko:mouflet_neko_boss', 'PersistenceRequired': b'\1'}}]
}
assert all(0 <= c < n for pos in blocks for c, n in zip(pos, template['size']))
target = ROOT / 'structure/mouflet_castle.nbt'
target.write_bytes(gzip.compress(b'\x0a\0\0' + encode(template)[1], mtime=0))
