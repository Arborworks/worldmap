"""mca2tiles: world region files -> chunk tiles + heightmap LOD tiles + manifest.json (see docs/FORMAT.md)."""
import argparse, json, os, sys, time, zlib
import numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import anvil, mesher, tilefmt

DIM_IDS = {'overworld': 'minecraft:overworld', 'the_nether': 'minecraft:the_nether', 'the_end': 'minecraft:the_end'}


def main(argv=None):
    ap = argparse.ArgumentParser(prog='mca2tiles', description=__doc__)
    ap.add_argument('world', help='world directory (classic or 26.x layout); work on a COPY of a live world')
    ap.add_argument('out', help='output directory (served by the viewer)')
    ap.add_argument('--mode', choices=['full', 'surface', 'heightmap'], default='full',
                    help='full = all voxels; surface = only the top --surface-depth blocks per column (no caves/builds '
                         'below); heightmap = no chunk tiles at all (public mode)')
    ap.add_argument('--surface-depth', type=int, default=6)
    ap.add_argument('--lod-step', type=int, default=4, choices=[1, 2, 4, 8, 16])
    ap.add_argument('--dims', default='overworld')
    ap.add_argument('--limit', type=int, default=0, help='stop after N chunk tiles (debug)')
    a = ap.parse_args(argv)
    t0 = time.time()
    regions = anvil.find_regions(a.world)
    manifest = {'format': 'worldmap', 'version': tilefmt.FORMAT_VERSION, 'mode': a.mode, 'lodStep': a.lod_step,
                'generated': int(time.time()), 'dimensions': {}}
    stats = {'chunk_tiles': 0, 'chunk_bytes': 0, 'chunk_gz': 0, 'quads': 0, 'lod_tiles': 0, 'lod_bytes': 0, 'lod_gz': 0}
    for dim in a.dims.split(','):
        if dim not in regions: print('no regions for', dim); continue
        blocks = anvil.Blocks(); d = anvil.Dimension(regions[dim], blocks).load_all()
        d.kind_arr, rgb = blocks.arrays()
        colour_rgba = []; cidx = {}
        d.col_arr = np.zeros(len(rgb), dtype=np.int32)
        for i, c in enumerate(rgb):
            rgba = (0x30, 0x58, 0xd0, 150) if d.kind_arr[i] == 2 else (int(c[0]), int(c[1]), int(c[2]), 255)
            d.col_arr[i] = cidx.setdefault(rgba, len(colour_rgba))
            if cidx[rgba] == len(colour_rgba): colour_rgba.append(rgba)
        skip = np.array([any(t in n for t in ('_leaves', '_log', '_wood')) for n in blocks.names])
        print('%s: %d chunks, %d block types, %.1fs' % (dim, len(d.chunks), len(blocks.names), time.time() - t0))
        entry = {'id': DIM_IDS[dim], 'yMin': -64, 'chunks': [], 'lod': []}
        ddir = os.path.join(a.out, 'tiles', dim); ldir = os.path.join(a.out, 'lod', dim)
        xs = [k[0] for k in d.chunks]; zs = [k[1] for k in d.chunks]
        if a.mode != 'heightmap':
            for (cx, cz), c in sorted(d.chunks.items()):
                if a.limit and stats['chunk_tiles'] >= a.limit: break
                r = mesher.mesh_chunk(d, cx, cz, a.surface_depth if a.mode == 'surface' else None)
                if r is None: continue
                op, wa, yb = r
                if not op and not wa: continue
                ny = c.ids.shape[1]
                data = tilefmt.encode_chunk(cx, cz, yb, ny, op, wa, colour_rgba, a.mode == 'surface')
                p = os.path.join(ddir, str(cx), '%d.bin' % cz); os.makedirs(os.path.dirname(p), exist_ok=True)
                open(p, 'wb').write(data)
                gz = len(zlib.compress(data, 6))
                entry['chunks'].append([cx, cz, len(data), zlib.crc32(data) & 0xffffffff])
                stats['chunk_tiles'] += 1; stats['chunk_bytes'] += len(data); stats['chunk_gz'] += gz
                stats['quads'] += len(op) + len(wa)
        # LOD: one tile per region, `512/step` samples per side
        size = 512 // a.lod_step
        for rx, rz in d.regions:
            H = np.full((512, 512), -9999, dtype=np.int32); C = np.zeros((512, 512), dtype=np.int32)
            any_ = False
            for lx in range(32):
                for lz in range(32):
                    c = d.chunks.get((rx * 32 + lx, rz * 32 + lz))
                    if c is None: continue
                    h, ci = mesher.column_tops(c, d.kind_arr, d.col_arr, skip); any_ = True
                    H[lx * 16:lx * 16 + 16, lz * 16:lz * 16 + 16] = h; C[lx * 16:lx * 16 + 16, lz * 16:lz * 16 + 16] = ci
            if not any_: continue
            # tiles store rows by z then x
            data = tilefmt.encode_lod(rx, rz, a.lod_step, H.T[::a.lod_step, ::a.lod_step], C.T[::a.lod_step, ::a.lod_step], colour_rgba)
            p = os.path.join(ldir, str(rx), '%d.bin' % rz); os.makedirs(os.path.dirname(p), exist_ok=True)
            open(p, 'wb').write(data)
            entry['lod'].append([rx, rz, len(data), zlib.crc32(data) & 0xffffffff])
            stats['lod_tiles'] += 1; stats['lod_bytes'] += len(data); stats['lod_gz'] += len(zlib.compress(data, 6))
        if xs:
            entry['bounds'] = [min(xs) * 16, min(zs) * 16, max(xs) * 16 + 16, max(zs) * 16 + 16]
            # a camera target: centre of the chunk bounds, at the average top height
            entry['center'] = [(entry['bounds'][0] + entry['bounds'][2]) // 2, (entry['bounds'][1] + entry['bounds'][3]) // 2]
        manifest['dimensions'][dim] = entry
    manifest['stats'] = dict(stats, seconds=round(time.time() - t0, 2))
    json.dump(manifest, open(os.path.join(a.out, 'manifest.json'), 'w'), separators=(',', ':'))
    print(json.dumps(manifest['stats']))
    return 0


if __name__ == '__main__':
    sys.exit(main())
