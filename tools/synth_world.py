#!/usr/bin/env python3
"""Write a synthetic hilly survival-style world (region files, classic layout) for tests and demos."""
import math, os, random, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), 'mca2tiles'))
import numpy as np
from nbt import write_region, Long, LongArray

SEA = 62


def height(x, z):
    h = 70 + 14 * math.sin(x / 37.0) * math.cos(z / 29.0) + 8 * math.sin((x + z) / 17.0) + 5 * math.cos(x / 9.0 + z / 13.0)
    return int(h + 18 * math.exp(-(((x - 120) / 40.0) ** 2 + ((z - 100) / 40.0) ** 2)))   # one big hill


def chunk_nbt(cx, cz, rnd):
    H = np.zeros((16, 16), dtype=np.int32)
    for x in range(16):
        for z in range(16): H[x, z] = height(cx * 16 + x, cz * 16 + z)
    ymax = int(max(H.max(), SEA)) + 14
    names = ['minecraft:air', 'minecraft:stone', 'minecraft:dirt', 'minecraft:grass_block', 'minecraft:sand',
             'minecraft:water', 'minecraft:oak_log', 'minecraft:oak_leaves', 'minecraft:snow_block', 'minecraft:bedrock',
             'minecraft:coal_ore', 'minecraft:diamond_ore', 'minecraft:gravel']
    N = {n.split(':')[1]: i for i, n in enumerate(names)}
    blocks = np.zeros((16, ymax + 64 + 1, 16), dtype=np.uint8)           # y index = y + 64
    for x in range(16):
        for z in range(16):
            h = H[x, z]; b = blocks[x, :, z]
            b[0] = N['bedrock']; b[1:h + 64 - 3] = N['stone']
            if h < SEA - 1:
                b[h + 64 - 3:h + 64 + 1] = N['sand']
                b[h + 64 + 1:SEA + 64 + 1] = N['water']
            else:
                b[h + 64 - 3:h + 64] = N['dirt']
                b[h + 64] = N['snow_block'] if h > 100 else (N['sand'] if h <= SEA else N['grass_block'])
    # ores sprinkled inside (should render as stone: no x-ray)
    for _ in range(20):
        x, z, y = rnd.randrange(16), rnd.randrange(16), rnd.randrange(5, 40)
        blocks[x, y + 64, z] = N['diamond_ore'] if rnd.random() < .3 else N['coal_ore']
    # trees
    for _ in range(rnd.randrange(0, 4)):
        x, z = rnd.randrange(2, 14), rnd.randrange(2, 14); h = H[x, z]
        if SEA < h < 95:
            for t in range(1, 6): blocks[x, h + 64 + t, z] = N['oak_log']
            for dx in range(-2, 3):
                for dz in range(-2, 3):
                    for dy in (4, 5, 6):
                        if abs(dx) + abs(dz) < 4 - (dy - 4) // 2 + 1 and blocks[x + dx, h + 64 + dy, z + dz] == 0:
                            blocks[x + dx, h + 64 + dy, z + dz] = N['oak_leaves']
    secs = []
    for sy in range(-4, (ymax + 15) // 16 + 1):
        sec = blocks[:, (sy + 4) * 16:(sy + 4) * 16 + 16, :]
        if sec.shape[1] < 16: sec = np.pad(sec, ((0, 0), (0, 16 - sec.shape[1]), (0, 0)))
        yzx = sec.transpose(1, 2, 0)                                        # y, z, x
        used = sorted(set(np.unique(yzx).tolist()))
        pal = [{'Name': names[i]} for i in used]; remap = {v: i for i, v in enumerate(used)}
        bs = {'palette': pal}
        if len(used) > 1:
            bits = max(4, math.ceil(math.log2(len(used)))); per = 64 // bits
            flat = [remap[v] for v in yzx.reshape(-1).tolist()]
            data = []
            for i in range(0, 4096, per):
                v = 0
                for k, e in enumerate(flat[i:i + per]): v |= e << (k * bits)
                data.append(Long(v - (1 << 64) if v >= 1 << 63 else v))
            bs['data'] = LongArray(data)
        secs.append({'Y': sy, 'block_states': bs})
    return {'DataVersion': 5023, 'xPos': cx, 'zPos': cz, 'Status': 'minecraft:full', 'sections': secs}


def main():
    out = sys.argv[1]; r = int(sys.argv[2]) if len(sys.argv) > 2 else 4        # r = half-width in chunks
    os.makedirs(os.path.join(out, 'region'), exist_ok=True)
    rnd = random.Random(7); regs = {}
    for cx in range(-r, r + 1):
        for cz in range(-r, r + 1):
            regs.setdefault((cx // 32, cz // 32), {})[(cx % 32, cz % 32)] = chunk_nbt(cx, cz, rnd)
    for (rx, rz), ch in regs.items(): write_region(os.path.join(out, 'region', 'r.%d.%d.mca' % (rx, rz)), ch)
    print('wrote', sum(len(c) for c in regs.values()), 'chunks')


if __name__ == '__main__':
    main()
