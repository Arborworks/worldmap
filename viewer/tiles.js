// Tile decoders: binary tiles -> plain mesh objects. No GL here, so a Strata backend can reuse this file as is.
// A mesh is {positions: Float32Array (x,y,z, tile-local), colors: Uint8Array (r,g,b,a), normals: Int8Array (x,y,z,0 padded
// to 4), indices: Uint32Array, origin: [x,y,z] world offset}. Spec: docs/FORMAT.md.
(function (root) {
  'use strict';
  const AX = [[1, 2], [0, 2], [0, 1]];           // u,v axes per face axis (the remaining axes in ascending order)
  const CYC = [true, false, true];               // (axis,u,v) is a cyclic permutation of (x,y,z)

  function decodeChunk(buf) {
    const dv = new DataView(buf);
    const magic = String.fromCharCode(dv.getUint8(0), dv.getUint8(1), dv.getUint8(2), dv.getUint8(3));
    if (magic !== 'WMT1' || dv.getUint8(4) !== 1) throw new Error('bad chunk tile');
    const flags = dv.getUint8(5), npal = dv.getUint16(6, true), cx = dv.getInt32(8, true), cz = dv.getInt32(12, true);
    const ybase = dv.getInt16(16, true), ny = dv.getUint16(18, true), nop = dv.getUint32(20, true), nw = dv.getUint32(24, true);
    let o = 28; const pal = [];
    for (let i = 0; i < npal; i++, o += 4) pal.push([dv.getUint8(o), dv.getUint8(o + 1), dv.getUint8(o + 2), dv.getUint8(o + 3)]);
    const build = (start, n) => {
      const P = new Float32Array(n * 12), C = new Uint8Array(n * 16), N = new Int8Array(n * 16), I = new Uint32Array(n * 6);
      for (let q = 0; q < n; q++) {
        const b = o + (start + q) * 12;
        const face = dv.getUint8(b), c = pal[dv.getUint8(b + 1)], plane = dv.getUint16(b + 2, true);
        const u0 = dv.getUint16(b + 4, true), v0 = dv.getUint16(b + 6, true), w = dv.getUint16(b + 8, true), h = dv.getUint16(b + 10, true);
        const axis = face >> 1, plus = face & 1, [ua, va] = AX[axis];
        const corners = [[u0, v0], [u0 + w, v0], [u0 + w, v0 + h], [u0, v0 + h]];
        for (let k = 0; k < 4; k++) {
          const vi = q * 4 + k, p = [0, 0, 0];
          p[axis] = plane; p[ua] = corners[k][0]; p[va] = corners[k][1];
          P[vi * 3] = p[0]; P[vi * 3 + 1] = p[1]; P[vi * 3 + 2] = p[2];
          C.set(c, vi * 4);
          N[vi * 4 + axis] = plus ? 127 : -127;
        }
        const flip = (plus === 1) === CYC[axis];
        I.set(flip ? [0, 1, 2, 0, 2, 3] : [0, 2, 1, 0, 3, 2], q * 6);
        for (let k = 0; k < 6; k++) I[q * 6 + k] += q * 4;
      }
      return { positions: P, colors: C, normals: N, indices: I, origin: [cx * 16, ybase, cz * 16], count: n };
    };
    const quadsAt = (n) => n;   // quads are stored opaque first, then water
    return { cx, cz, ybase, ny, flags, opaque: build(0, nop), water: nw ? build(nop, nw) : null, quads: nop + nw };
  }

  function decodeLod(buf) {
    const dv = new DataView(buf);
    if (String.fromCharCode(dv.getUint8(0), dv.getUint8(1), dv.getUint8(2), dv.getUint8(3)) !== 'WML1') throw new Error('bad lod tile');
    const step = dv.getUint8(5), size = dv.getUint16(6, true), rx = dv.getInt32(8, true), rz = dv.getInt32(12, true);
    const hmin = dv.getInt16(16, true), npal = dv.getUint16(18, true);
    let o = 20; const pal = [];
    for (let i = 0; i < npal; i++, o += 4) pal.push([dv.getUint8(o), dv.getUint8(o + 1), dv.getUint8(o + 2), dv.getUint8(o + 3)]);
    const H = new Uint16Array(buf.slice(o, o + size * size * 2)); o += size * size * 2;
    const Cc = new Uint8Array(buf, o, size * size);
    const hgt = (i, j) => { i = Math.min(size - 1, Math.max(0, i)); j = Math.min(size - 1, Math.max(0, j)); const v = H[j * size + i]; return v ? v - 1 + hmin + 1 : null; };
    // one vertex per sample at the cell centre; cells with no data are skipped
    const P = [], C = [], N = [], I = [], idx = new Int32Array(size * size).fill(-1);
    for (let j = 0; j < size; j++) for (let i = 0; i < size; i++) {
      const h = hgt(i, j); if (h === null) continue;
      const l = hgt(i - 1, j) ?? h, r = hgt(i + 1, j) ?? h, d = hgt(i, j - 1) ?? h, u = hgt(i, j + 1) ?? h;
      let nx = (l - r) / (2 * step), nz = (d - u) / (2 * step), len = Math.hypot(nx, 1, nz);
      idx[j * size + i] = P.length / 3;
      P.push(i * step + step / 2, h - 1.5, j * step + step / 2);
      C.push(...pal[Cc[j * size + i]]);
      N.push(Math.round(127 * nx / len), Math.round(127 / len), Math.round(127 * nz / len), 0);
    }
    for (let j = 0; j + 1 < size; j++) for (let i = 0; i + 1 < size; i++) {
      const a = idx[j * size + i], b = idx[j * size + i + 1], c = idx[(j + 1) * size + i + 1], d = idx[(j + 1) * size + i];
      if (a < 0 || b < 0 || c < 0 || d < 0) continue;
      I.push(a, c, b, a, d, c);
    }
    return { rx, rz, step, size, mesh: { positions: new Float32Array(P), colors: new Uint8Array(C), normals: new Int8Array(N),
      indices: new Uint32Array(I), origin: [rx * 512, 0, rz * 512], count: I.length / 6 },
      heightAt: (x, z) => { const h = hgt(Math.floor((x - rx * 512) / step), Math.floor((z - rz * 512) / step)); return h; } };
  }
  root.WMTiles = { decodeChunk, decodeLod };
})(typeof window !== 'undefined' ? window : globalThis);
