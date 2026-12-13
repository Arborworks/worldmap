"""Binary tile encoders. Layout is specified in docs/FORMAT.md; keep both in sync."""
import struct
import numpy as np

CHUNK_MAGIC = b'WMT1'; LOD_MAGIC = b'WML1'
FORMAT_VERSION = 1


def encode_chunk(cx, cz, ybase, ny, opaque, water, colour_rgba, surface=False):
    used = sorted({q[6] for q in opaque} | {q[6] for q in water})
    if len(used) > 255: raise ValueError('tile palette over 255 colours')
    remap = {c: i for i, c in enumerate(used)}
    flags = (1 if water else 0) | (2 if surface else 0)
    out = [struct.pack('<4sBBHiihHII', CHUNK_MAGIC, FORMAT_VERSION, flags, len(used), cx, cz, ybase, ny,
                       len(opaque), len(water))]
    out.append(b''.join(struct.pack('<4B', *colour_rgba[c]) for c in used))
    for q in list(opaque) + list(water):
        face, plane, u0, v0, w, h, c = q
        out.append(struct.pack('<BBHHHHH', face, remap[c], plane, u0, v0, w, h))
    return b''.join(out)


def decode_chunk(b):
    magic, ver, flags, npal, cx, cz, ybase, ny, nop, nw = struct.unpack_from('<4sBBHiihHII', b, 0)
    assert magic == CHUNK_MAGIC and ver == FORMAT_VERSION
    o = 28 if False else struct.calcsize('<4sBBHiihHII')
    pal = [struct.unpack_from('<4B', b, o + 4 * i) for i in range(npal)]; o += 4 * npal
    quads = [struct.unpack_from('<BBHHHHH', b, o + 12 * i) for i in range(nop + nw)]
    return dict(cx=cx, cz=cz, ybase=ybase, ny=ny, flags=flags, palette=pal, opaque=quads[:nop], water=quads[nop:])


def encode_lod(rx, rz, step, heights, cols, colour_rgba):
    """heights: int array (size, size) world y or -9999 for no data; cols: colour-table index array."""
    size = heights.shape[0]
    valid = heights > -9000
    hmin = int(heights[valid].min()) if valid.any() else 0
    hs = np.where(valid, heights - hmin + 1, 0).astype('<u2')
    used = sorted(set(np.unique(cols[valid]).tolist())) or [0]
    remap = np.zeros(max(used) + 1, dtype=np.uint8)
    for i, c in enumerate(used): remap[c] = i
    cs = np.where(valid, remap[np.clip(cols, 0, len(remap) - 1)], 0).astype(np.uint8)
    head = struct.pack('<4sBBHiihH', LOD_MAGIC, FORMAT_VERSION, step, size, rx, rz, hmin, len(used))
    pal = b''.join(struct.pack('<4B', *colour_rgba[c]) for c in used)
    return head + pal + hs.tobytes() + cs.tobytes()
