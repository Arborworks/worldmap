"""Per-chunk greedy mesher with 1-block neighbour padding, and column heights for the LOD tile."""
import numpy as np


def _greedy(mask):
    """mask[u, v] colour index+1 (0 = none) -> list of (u0, v0, w, h, colour)."""
    out = []; used = np.zeros(mask.shape, dtype=bool); nu, nv = mask.shape
    for i, j in np.argwhere(mask != 0):
        if used[i, j]: continue
        m = mask[i, j]; w = 1
        while i + w < nu and mask[i + w, j] == m and not used[i + w, j]: w += 1
        h = 1
        while j + h < nv and (mask[i:i + w, j + h] == m).all() and not used[i:i + w, j + h].any(): h += 1
        used[i:i + w, j:j + h] = True
        out.append((int(i), int(j), w, h, int(m) - 1))
    return out


def padded(dim, cx, cz, depth_limit=None):
    """Return (P, ybase): ids (18, ny+2, 18) around chunk (cx, cz); y pad below = bedrock-ish solid (255), above = air."""
    c = dim.chunks.get((cx, cz))
    if c is None: return None
    ny = c.ids.shape[1]
    P = np.zeros((18, ny + 2, 18), dtype=np.uint16)
    for dx in (-1, 0, 1):
        for dz in (-1, 0, 1):
            n = dim.chunks.get((cx + dx, cz + dz))
            if n is None: continue
            lo = max(c.ybase, n.ybase); hi = min(c.ybase + ny, n.ybase + n.ids.shape[1])
            if hi <= lo: continue
            xs = slice(0, 16) if dx == 0 else (slice(15, 16) if dx < 0 else slice(0, 1))
            zs = slice(0, 16) if dz == 0 else (slice(15, 16) if dz < 0 else slice(0, 1))
            px = slice(1, 17) if dx == 0 else (slice(0, 1) if dx < 0 else slice(17, 18))
            pz = slice(1, 17) if dz == 0 else (slice(0, 1) if dz < 0 else slice(17, 18))
            P[px, 1 + lo - c.ybase:1 + hi - c.ybase, pz] = n.ids[xs, lo - n.ybase:hi - n.ybase, zs]
    if depth_limit is not None:      # surface mode: keep only the top `depth_limit` blocks of every column
        kind = dim.kind_arr
        inner = P[1:17, :, 1:17]
        solid = kind[inner] != 0
        top = (inner.shape[1] - 1) - np.argmax(solid[:, ::-1, :], axis=1)      # (16,16)
        ys = np.arange(inner.shape[1])[None, :, None]
        inner[ys < (top[:, None, :] - depth_limit)] = 0
    return P, c.ybase - 1


def mesh_chunk(dim, cx, cz, surface_depth=None):
    """-> (opaque_quads, water_quads, ybase). Quad = (face, plane, u0, v0, w, h, colour_index) in tile-local coords,
    face = axis*2 + (1 if +sign else 0); y is relative to ybase."""
    r = padded(dim, cx, cz, surface_depth)
    if r is None: return None
    P, ybase = r
    kind = dim.kind_arr[P]                    # 0 air / 1 opaque / 2 water
    col = dim.col_arr[P]                      # colour-table index per voxel
    ny = P.shape[1] - 2
    sl = lambda a, d: a[1 + d[0]:17 + d[0], 1 + d[1]:ny + 1 + d[1], 1 + d[2]:17 + d[2]]
    here_k = sl(kind, (0, 0, 0)); here_c = sl(col, (0, 0, 0))
    opaque_q, water_q = [], []
    for axis in range(3):
        for sign in (1, -1):
            d = [0, 0, 0]; d[axis] = sign
            nb = sl(kind, d)
            for out, mask in ((opaque_q, (here_k == 1) & (nb != 1)), (water_q, (here_k == 2) & (nb == 0))):
                if not mask.any(): continue
                m = np.where(mask, here_c.astype(np.int32) + 1, 0)
                for s in range(m.shape[axis]):
                    layer = np.take(m, s, axis=axis)       # u, v are the remaining axes in order
                    if not layer.any(): continue
                    plane = s + (1 if sign > 0 else 0)
                    for u0, v0, w, h, c in _greedy(layer):
                        out.append((axis * 2 + (1 if sign > 0 else 0), plane, u0, v0, w, h, c))
    return opaque_q, water_q, ybase + 1


def column_tops(chunk, kind_arr, col_arr, skip=None):
    """Per-column top solid/water block of a chunk -> (height[16,16] world y or -9999, colour index[16,16]).
    `skip` (bool per block id) marks blocks the far LOD ignores (tree logs/leaves) so the sheet follows the ground."""
    k = kind_arr[chunk.ids] != 0
    if skip is not None: k &= ~skip[chunk.ids]
    ny = chunk.ids.shape[1]
    has = k.any(axis=1)
    top = (ny - 1) - np.argmax(k[:, ::-1, :], axis=1)
    h = np.where(has, top + chunk.ybase, -9999)
    c = np.take_along_axis(col_arr[chunk.ids], top[:, None, :], axis=1)[:, 0, :]
    return h, c
