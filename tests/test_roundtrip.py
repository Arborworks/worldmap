import json, os, struct, subprocess, sys, tempfile, zlib
TOOLS = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'tools')
sys.path.insert(0, os.path.join(TOOLS, 'mca2tiles'))
import numpy as np
import tilefmt

# Colour table and quads (face, plane, u0, v0, w, h, colour index); colours 0 and 2 are unused, so the palette is remapped.
COLOURS = [(1, 1, 1, 255), (10, 20, 30, 255), (2, 2, 2, 255), (40, 50, 60, 255), (48, 88, 208, 150)]
OPAQUE = [(3, 300, 1, 2, 3, 4, 3), (0, 5, 6, 7, 8, 9, 1)]
WATER = [(3, 62, 0, 0, 16, 15, 4)]


def test_exports():
    assert hasattr(tilefmt, 'decode_chunk')


def test_chunk_round_trip():
    t = tilefmt.decode_chunk(tilefmt.encode_chunk(-3, 70000, -64, 384, OPAQUE, WATER, COLOURS))
    assert (t['cx'], t['cz'], t['ybase'], t['ny'], t['flags']) == (-3, 70000, -64, 384, 1)
    assert t['palette'] == [COLOURS[1], COLOURS[3], COLOURS[4]]
    assert t['opaque'] == [(3, 1, 300, 1, 2, 3, 4), (0, 0, 5, 6, 7, 8, 9)]
    assert t['water'] == [(3, 2, 62, 0, 0, 16, 15)]


def test_chunk_layout_matches_format_md():
    # read at the byte offsets docs/FORMAT.md and viewer/tiles.js use, not through decode_chunk
    b = tilefmt.encode_chunk(-3, 70000, -64, 384, OPAQUE, WATER, COLOURS, surface=True)
    assert b[:4] == b'WMT1' and b[4] == 1 and b[5] == 3          # version; flags: has water + surface only
    assert struct.unpack_from('<H', b, 6) == (3,)
    assert struct.unpack_from('<ii', b, 8) == (-3, 70000)
    assert struct.unpack_from('<hH', b, 16) == (-64, 384)
    assert struct.unpack_from('<II', b, 20) == (2, 1)
    assert len(b) == 28 + 4 * 3 + 12 * 3
    assert b[28:32] == bytes(COLOURS[1])
    assert struct.unpack_from('<BBHHHHH', b, 40) == (3, 1, 300, 1, 2, 3, 4)
    assert tilefmt.encode_chunk(0, 0, 0, 16, OPAQUE, [], COLOURS)[5] == 0


def test_lod_layout_matches_format_md():
    heights = np.array([[-10, -9999], [70, 5]]); cols = np.array([[3, 0], [1, 3]])          # rows by z, then x
    b = tilefmt.encode_lod(-1, 2, 4, heights, cols, COLOURS)
    assert b[:4] == b'WML1' and b[4] == 1 and b[5] == 4
    assert struct.unpack_from('<H', b, 6) == (2,)
    assert struct.unpack_from('<ii', b, 8) == (-1, 2)
    assert struct.unpack_from('<hH', b, 16) == (-10, 2)
    assert b[20:28] == bytes(COLOURS[1]) + bytes(COLOURS[3])     # the no-data sample's colour 0 is left out
    assert struct.unpack_from('<4H', b, 28) == (1, 0, 81, 16)    # 0 = no data, else h - hMin + 1
    assert tuple(b[36:]) == (1, 0, 0, 1)


def _convert(tmp, mode):
    world = os.path.join(tmp, 'world'); out = os.path.join(tmp, mode)
    if not os.path.isdir(world):
        subprocess.run([sys.executable, os.path.join(TOOLS, 'synth_world.py'), world, '1'], check=True, stdout=subprocess.DEVNULL)
    subprocess.run([sys.executable, os.path.join(TOOLS, 'mca2tiles'), world, out, '--mode', mode], check=True, stdout=subprocess.DEVNULL)
    with open(os.path.join(out, 'manifest.json')) as f: return out, json.load(f)


def _read(*path):
    with open(os.path.join(*path), 'rb') as f: return f.read()


def test_mca2tiles_manifest_describes_the_tiles():
    with tempfile.TemporaryDirectory() as tmp:
        out, m = _convert(tmp, 'full')
        assert (m['format'], m['version'], m['mode'], m['lodStep']) == ('worldmap', 1, 'full', 4)
        d = m['dimensions']['overworld']
        assert d['id'] == 'minecraft:overworld'
        assert d['bounds'] == [-16, -16, 32, 32] and d['center'] == [8, 8]
        assert sorted(c[:2] for c in d['chunks']) == [[x, z] for x in (-1, 0, 1) for z in (-1, 0, 1)]
        for cx, cz, size, crc in d['chunks']:
            b = _read(out, 'tiles', 'overworld', str(cx), '%d.bin' % cz)
            assert (len(b), zlib.crc32(b)) == (size, crc)
            t = tilefmt.decode_chunk(b)
            assert (t['cx'], t['cz']) == (cx, cz) and t['opaque']
        assert sorted(r[:2] for r in d['lod']) == [[-1, -1], [-1, 0], [0, -1], [0, 0]]
        for rx, rz, size, crc in d['lod']:
            b = _read(out, 'lod', 'overworld', str(rx), '%d.bin' % rz)
            assert (len(b), zlib.crc32(b)) == (size, crc)
            assert struct.unpack_from('<ii', b, 8) == (rx, rz)


def test_heightmap_mode_writes_no_chunk_tiles():
    with tempfile.TemporaryDirectory() as tmp:
        out, m = _convert(tmp, 'heightmap')
        assert m['mode'] == 'heightmap'
        assert m['dimensions']['overworld']['chunks'] == [] and len(m['dimensions']['overworld']['lod']) == 4
        assert not os.path.exists(os.path.join(out, 'tiles'))


if __name__ == "__main__":  # lets the check run without pytest: python3 tests/test_roundtrip.py
    for _name, _fn in sorted(globals().items()):
        if _name.startswith("test_") and callable(_fn):
            _fn()
            print("PASS", _name)
