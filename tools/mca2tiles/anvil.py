"""World loader: region files -> compact per-chunk id arrays (x, y, z) with a shared block-name table."""
import math, os, re
import numpy as np
from nbt import region_chunks
import colors

YMIN_ABS = -64


class Blocks:
    """Shared table: name -> small id, with kind (0 air, 1 opaque, 2 water) and colour per id."""
    def __init__(self):
        self.names = ['minecraft:air']; self.index = {self.names[0]: 0}
        self.kind = [0]; self.rgb = [(0, 0, 0)]

    def id(self, name):
        i = self.index.get(name)
        if i is None:
            i = len(self.names); self.index[name] = i; self.names.append(name)
            self.kind.append(colors.classify(name)); self.rgb.append(colors.colour(name))
        return i

    def arrays(self):
        return np.array(self.kind, dtype=np.uint8), np.array(self.rgb, dtype=np.uint8)


def _palette_name(p):
    if isinstance(p, str): return p
    return p.get('Name') or p.get('id') or p.get('') or 'minecraft:stone'


def _section_ids(sec, blocks):
    bs = sec.get('block_states')
    if not bs: return None
    ids = [blocks.id('minecraft:air' if colors.base(_palette_name(p)) in colors.AIR else _palette_name(p))
           for p in bs['palette']]
    data = bs.get('data')
    if len(ids) == 1 or not data:
        return np.full((16, 16, 16), ids[0], dtype=np.uint16)
    bits = max(4, math.ceil(math.log2(len(ids)))); per = 64 // bits; mask = (1 << bits) - 1
    d = np.array(data, dtype=np.int64).astype(np.uint64)
    idx = np.arange(4096)
    vals = (d[idx // per] >> ((idx % per) * bits).astype(np.uint64)) & np.uint64(mask)
    return np.array(ids, dtype=np.uint16)[vals.astype(np.int64)].reshape(16, 16, 16)  # y, z, x


class Chunk:
    """ids[x, y, z] for world y in [ybase, ybase + ids.shape[1])."""
    __slots__ = ('ids', 'ybase')

    def __init__(self, ids, ybase):
        self.ids = ids; self.ybase = ybase


def decode_chunk(nbt, blocks):
    secs = {}
    for s in nbt.get('sections', []):
        a = _section_ids(s, blocks)
        if a is not None and a.any(): secs[s['Y']] = a
    if not secs: return None
    lo, hi = min(secs), max(secs)
    ids = np.zeros((16, (hi - lo + 1) * 16, 16), dtype=np.uint16)
    for sy, a in secs.items():
        ids[:, (sy - lo) * 16:(sy - lo + 1) * 16, :] = a.transpose(2, 0, 1)  # (y,z,x) -> (x,y,z)
    return Chunk(ids, lo * 16)


def find_regions(world):
    """{dimension: region_dir}. Accepts classic (region/, DIM-1/region) and 26.x (dimensions/minecraft/*/region) layouts."""
    out = {}
    cands = {'overworld': ['region', 'dimensions/minecraft/overworld/region'],
             'the_nether': ['DIM-1/region', 'dimensions/minecraft/the_nether/region'],
             'the_end': ['DIM1/region', 'dimensions/minecraft/the_end/region']}
    for dim, paths in cands.items():
        for p in paths:
            d = os.path.join(world, p)
            if os.path.isdir(d) and any(f.endswith('.mca') for f in os.listdir(d)):
                out[dim] = d; break
    return out


class Dimension:
    def __init__(self, region_dir, blocks):
        self.dir = region_dir; self.blocks = blocks; self.chunks = {}
        self.regions = []
        for f in sorted(os.listdir(region_dir)):
            m = re.fullmatch(r'r\.(-?\d+)\.(-?\d+)\.mca', f)
            if m: self.regions.append((int(m.group(1)), int(m.group(2))))

    def load_region(self, rx, rz):
        for lx, lz, nbt in region_chunks(os.path.join(self.dir, 'r.%d.%d.mca' % (rx, rz))):
            if nbt.get('Status', 'minecraft:full') not in ('minecraft:full', 'full') and 'Status' in nbt: continue
            c = decode_chunk(nbt, self.blocks)
            if c is not None: self.chunks[(rx * 32 + lx, rz * 32 + lz)] = c

    def load_all(self):
        for rx, rz in self.regions: self.load_region(rx, rz)
        return self
