"""Tiny NBT reader/writer and Anvil (.mca) region reader/writer, stdlib only."""
import io, struct, zlib


def _read(f, t):
    if t == 1: return struct.unpack('>b', f.read(1))[0]
    if t == 2: return struct.unpack('>h', f.read(2))[0]
    if t == 3: return struct.unpack('>i', f.read(4))[0]
    if t == 4: return struct.unpack('>q', f.read(8))[0]
    if t == 5: return struct.unpack('>f', f.read(4))[0]
    if t == 6: return struct.unpack('>d', f.read(8))[0]
    if t == 7:
        n = struct.unpack('>i', f.read(4))[0]; return f.read(n)
    if t == 8:
        n = struct.unpack('>H', f.read(2))[0]; return f.read(n).decode('utf-8', 'replace')
    if t == 9:
        it = f.read(1)[0]; n = struct.unpack('>i', f.read(4))[0]
        return [_read(f, it) for _ in range(n)]
    if t == 10:
        d = {}
        while True:
            tt = f.read(1)[0]
            if tt == 0: return d
            k = _read(f, 8); d[k] = _read(f, tt)
    if t == 11:
        n = struct.unpack('>i', f.read(4))[0]; return list(struct.unpack('>%di' % n, f.read(4 * n)))
    if t == 12:
        n = struct.unpack('>i', f.read(4))[0]; return list(struct.unpack('>%dq' % n, f.read(8 * n)))
    raise ValueError('bad NBT tag %d' % t)


def parse(b):
    f = io.BytesIO(b); t = f.read(1)[0]; _read(f, 8); return _read(f, t)


def region_chunks(path):
    """Yield (local_cx, local_cz, nbt dict) for each present chunk of a region file."""
    data = open(path, 'rb').read()
    for i in range(1024):
        off = int.from_bytes(data[i * 4:i * 4 + 3], 'big')
        if not off: continue
        p = off * 4096; ln = struct.unpack('>i', data[p:p + 4])[0]; comp = data[p + 4]
        raw = data[p + 5:p + 4 + ln]
        if comp == 2: raw = zlib.decompress(raw)
        elif comp != 3: continue
        yield i % 32, i // 32, parse(raw)


# ---- writer (used by tools/synth_world.py to make test worlds) ----
class Long(int): pass
class LongArray(list): pass

def _tag(v):
    if isinstance(v, bool): return 1
    if isinstance(v, Long): return 4
    if isinstance(v, int): return 3
    if isinstance(v, str): return 8
    if isinstance(v, LongArray): return 12
    if isinstance(v, list): return 9
    if isinstance(v, dict): return 10
    raise TypeError(type(v))

def _write(out, v):
    t = _tag(v)
    if t == 1: out.append(struct.pack('>b', int(v)))
    elif t == 3: out.append(struct.pack('>i', v))
    elif t == 4: out.append(struct.pack('>q', int(v)))
    elif t == 8:
        b = v.encode(); out.append(struct.pack('>H', len(b)) + b)
    elif t == 12:
        out.append(struct.pack('>i', len(v)) + struct.pack('>%dq' % len(v), *v))
    elif t == 9:
        it = _tag(v[0]) if v else 1
        out.append(struct.pack('>bi', it, len(v)))
        for x in v: _write(out, x)
    elif t == 10:
        for k, x in v.items():
            out.append(struct.pack('>b', _tag(x))); _write(out, k); _write(out, x)
        out.append(b'\0')

def dumps(root):
    out = [b'\x0a', struct.pack('>H', 0)]
    _write(out, root)
    return b''.join(out)

def write_region(path, chunks):
    """chunks: {(local_cx, local_cz): nbt dict}. Zlib-compressed, one sector run each."""
    header = bytearray(8192); body = []; sector = 2
    for (cx, cz), nbt in chunks.items():
        raw = zlib.compress(dumps(nbt))
        rec = struct.pack('>iB', len(raw) + 1, 2) + raw
        rec += b'\0' * (-len(rec) % 4096)
        n = len(rec) // 4096
        i = cx + cz * 32
        header[i * 4:i * 4 + 4] = sector.to_bytes(3, 'big') + bytes([n])
        body.append(rec); sector += n
    open(path, 'wb').write(bytes(header) + b''.join(body))
