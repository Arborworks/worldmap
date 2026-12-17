// World map viewer: WebGL2 backend over the shared scene model (tiles.js). Swap `Backend` for a Strata one: see docs/STRATA.md.
'use strict';
const Q = new URLSearchParams(location.search);
const DATA = (Q.get('data') || 'data/').replace(/\/?$/, '/');
const RADIUS = +(Q.get('r') || 10), MAX_INFLIGHT = 6, MAX_CHUNKS = +(Q.get('max') || 600);
const $ = (id) => document.getElementById(id);

// ---------- tiny matrix helpers (column-major) ----------
const m4 = {
  persp(f, a, n, fa) { const t = 1 / Math.tan(f / 2), r = 1 / (n - fa); return [t / a, 0, 0, 0, 0, t, 0, 0, 0, 0, (n + fa) * r, -1, 0, 0, 2 * n * fa * r, 0]; },
  look(e, c) {
    let z = [e[0] - c[0], e[1] - c[1], e[2] - c[2]]; const zl = Math.hypot(...z); z = z.map(v => v / zl);
    let x = [z[2], 0, -z[0]]; const xl = Math.hypot(...x) || 1; x = x.map(v => v / xl);
    const y = [z[1] * x[2] - z[2] * x[1], z[2] * x[0] - z[0] * x[2], z[0] * x[1] - z[1] * x[0]];
    return [x[0], y[0], z[0], 0, x[1], y[1], z[1], 0, x[2], y[2], z[2], 0,
      -(x[0] * e[0] + x[1] * e[1] + x[2] * e[2]), -(y[0] * e[0] + y[1] * e[1] + y[2] * e[2]), -(z[0] * e[0] + z[1] * e[1] + z[2] * e[2]), 1];
  },
  mul(a, b) { const o = new Array(16); for (let i = 0; i < 4; i++) for (let j = 0; j < 4; j++) { let s = 0; for (let k = 0; k < 4; k++) s += a[k * 4 + j] * b[i * 4 + k]; o[i * 4 + j] = s; } return o; },
};

// ---------- WebGL2 backend ----------
class Backend {
  constructor(canvas) {
    const gl = this.gl = canvas.getContext('webgl2', { antialias: true, preserveDrawingBuffer: true });
    if (!gl) throw new Error('WebGL2 is not available');
    const vs = `#version 300 es
in vec3 pos; in vec4 col; in vec3 nrm; uniform mat4 vp; uniform vec3 org; out vec4 vc; out float lit; out float dist; uniform vec3 eye;
void main(){ vec3 w = pos + org; gl_Position = vp * vec4(w,1.); vc = col;
  vec3 n = normalize(nrm); vec3 sun = normalize(vec3(.45,.8,.35)); lit = .38 + .62 * max(dot(n,sun),0.) + .08 * n.y; dist = length(w - eye); }`;
    const fs = `#version 300 es
precision mediump float; in vec4 vc; in float lit; in float dist; uniform vec3 fog; uniform vec2 fogRange; uniform float alpha; out vec4 o;
void main(){ vec3 c = pow(vc.rgb, vec3(1.0)) * lit; float f = clamp((dist - fogRange.x) / (fogRange.y - fogRange.x), 0., 1.);
  o = vec4(mix(c, fog, f), alpha < 0. ? 1. : vc.a * alpha); }`;
    const mk = (t, s) => { const sh = gl.createShader(t); gl.shaderSource(sh, s); gl.compileShader(sh); if (!gl.getShaderParameter(sh, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(sh)); return sh; };
    const p = this.prog = gl.createProgram(); gl.attachShader(p, mk(gl.VERTEX_SHADER, vs)); gl.attachShader(p, mk(gl.FRAGMENT_SHADER, fs)); gl.linkProgram(p);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(p));
    this.u = {}; for (const n of ['vp', 'org', 'eye', 'fog', 'fogRange', 'alpha']) this.u[n] = gl.getUniformLocation(p, n);
    this.meshes = new Map(); this.sky = [0.55, 0.72, 0.95];
  }
  addMesh(id, m, translucent = false, lod = false) {
    this.removeMesh(id); const gl = this.gl, n = m.positions.length / 3;
    const buf = new ArrayBuffer(n * 20), f = new Float32Array(buf), b = new Uint8Array(buf), s = new Int8Array(buf);
    for (let i = 0; i < n; i++) {
      f.set(m.positions.subarray(i * 3, i * 3 + 3), i * 5); b.set(m.colors.subarray(i * 4, i * 4 + 4), i * 20 + 12);
      s.set(m.normals.subarray(i * 4, i * 4 + 3), i * 20 + 16);
    }
    const vao = gl.createVertexArray(); gl.bindVertexArray(vao);
    const vb = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, vb); gl.bufferData(gl.ARRAY_BUFFER, buf, gl.STATIC_DRAW);
    const loc = (n) => gl.getAttribLocation(this.prog, n);
    gl.enableVertexAttribArray(loc('pos')); gl.vertexAttribPointer(loc('pos'), 3, gl.FLOAT, false, 20, 0);
    gl.enableVertexAttribArray(loc('col')); gl.vertexAttribPointer(loc('col'), 4, gl.UNSIGNED_BYTE, true, 20, 12);
    gl.enableVertexAttribArray(loc('nrm')); gl.vertexAttribPointer(loc('nrm'), 3, gl.BYTE, true, 20, 16);
    const ib = gl.createBuffer(); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, ib); gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, m.indices, gl.STATIC_DRAW);
    gl.bindVertexArray(null);
    this.meshes.set(id, { vao, vb, ib, n: m.indices.length, org: m.origin, translucent, lod });
  }
  removeMesh(id) { const m = this.meshes.get(id); if (!m) return; this.gl.deleteVertexArray(m.vao); this.gl.deleteBuffer(m.vb); this.gl.deleteBuffer(m.ib); this.meshes.delete(id); }
  frame(vp, eye, far, w, h) {
    const gl = this.gl; gl.viewport(0, 0, w, h); gl.clearColor(...this.sky, 1); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    gl.enable(gl.DEPTH_TEST); gl.enable(gl.CULL_FACE); gl.useProgram(this.prog);
    gl.uniformMatrix4fv(this.u.vp, false, vp); gl.uniform3fv(this.u.eye, eye); gl.uniform3fv(this.u.fog, this.sky);
    gl.uniform2f(this.u.fogRange, far * 0.35, far * 0.95);
    const pass = (translucent) => {
      gl.uniform1f(this.u.alpha, translucent ? 1 : -1);
      for (const m of this.meshes.values()) {
        if (m.translucent !== translucent) continue;
        gl.polygonOffset(m.lod ? 2 : 0, m.lod ? 2 : 0); if (m.lod) gl.enable(gl.POLYGON_OFFSET_FILL); else gl.disable(gl.POLYGON_OFFSET_FILL);
        gl.uniform3fv(this.u.org, m.org); gl.bindVertexArray(m.vao); gl.drawElements(gl.TRIANGLES, m.n, gl.UNSIGNED_INT, 0);
      }
    };
    gl.disable(gl.BLEND); pass(false);
    gl.enable(gl.BLEND); gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA); gl.depthMask(false); gl.disable(gl.CULL_FACE); pass(true);
    gl.depthMask(true); gl.disable(gl.BLEND);
  }
}

// ---------- app ----------
const canvas = $('c'); let backend;
try { backend = new Backend(canvas); } catch (e) { $('msg').style.display = 'flex'; $('msg').textContent = String(e); throw e; }
const cam = { t: [0, 70, 0], yaw: 0.8, pitch: 0.7, dist: 120 };
const S = { manifest: null, dim: null, chunks: new Map(), pending: new Set(), inflight: 0, lod: new Map(), lodRegions: new Map(),
  bytes: 0, quads: 0, tris: 0, fetched: 0, players: new Map(), idle: false, firstLoadMs: 0 };
const t0 = performance.now();
const key = (x, z) => x + ',' + z;

function box(w, h, col) {   // a marker box mesh in the shared scene model (both windings: no culling worries)
  const P = [], I = [], C = [], N = [], hw = w / 2, lo = [-hw, 0, -hw], hi = [hw, h, hw];
  for (let axis = 0; axis < 3; axis++) for (const s of [0, 1]) {
    const [u, v] = [[1, 2], [0, 2], [0, 1]][axis], o = P.length / 3;
    for (const [a, b] of [[0, 0], [1, 0], [1, 1], [0, 1]]) {
      const p = [0, 0, 0], n = [0, 0, 0]; p[axis] = s ? hi[axis] : lo[axis]; p[u] = a ? hi[u] : lo[u]; p[v] = b ? hi[v] : lo[v];
      n[axis] = s ? 127 : -127; P.push(...p); C.push(...col, 255); N.push(...n, 0);
    }
    I.push(o, o + 1, o + 2, o, o + 2, o + 3, o + 2, o + 1, o, o + 3, o + 2, o);
  }
  return { positions: new Float32Array(P), colors: new Uint8Array(C), normals: new Int8Array(N), indices: new Uint32Array(I), origin: [0, 0, 0] };
}

async function fetchBuf(url) { const r = await fetch(url); if (!r.ok) throw new Error(url + ' ' + r.status); const b = await r.arrayBuffer(); S.fetched += b.byteLength; return b; }

async function loadManifest() {
  const mr = await fetch(DATA + 'manifest.json'); if (!mr.ok) throw new Error('the server answered ' + mr.status);
  const man = S.manifest = await mr.json();
  const dn = Q.get('dim') || Object.keys(man.dimensions)[0]; S.dim = dn; const d = man.dimensions[dn];
  S.index = new Map(d.chunks.map(c => [key(c[0], c[1]), c]));
  $('title').textContent = 'World map: ' + dn + ' (' + man.mode + ')';
  const c = Q.get('at') ? Q.get('at').split(',').map(Number) : (d.center || [0, 0]);
  cam.t[0] = c[0]; cam.t[2] = c[1]; if (Q.get('dist')) cam.dist = +Q.get('dist');
  await Promise.all(d.lod.map(async ([rx, rz]) => {
    const l = WMTiles.decodeLod(await fetchBuf(DATA + 'lod/' + dn + '/' + rx + '/' + rz + '.bin'));
    S.lodRegions.set(key(rx, rz), l); backend.addMesh('lod:' + rx + ',' + rz, l.mesh, false, true);
  }));
  cam.t[1] = groundAt(cam.t[0], cam.t[2]);
}
function groundAt(x, z) {
  const l = S.lodRegions.get(key(Math.floor(x / 512), Math.floor(z / 512)));
  return (l && l.heightAt(x, z)) || cam.t[1];
}

async function loadChunk(cx, cz, bust) {
  const k = key(cx, cz), c = S.index.get(k); S.pending.add(k); S.inflight++;
  try {
    const t = WMTiles.decodeChunk(await fetchBuf(DATA + 'tiles/' + S.dim + '/' + cx + '/' + cz + '.bin' + (bust ? '?v=' + bust : '')));
    backend.addMesh('c:' + k, t.opaque); if (t.water) backend.addMesh('w:' + k, t.water, true);
    const old = S.chunks.get(k); if (old) S.quads -= old.quads;
    S.chunks.set(k, { quads: t.quads, size: c[2] }); S.quads += t.quads;
    if (!S.firstLoadMs) S.firstLoadMs = Math.round(performance.now() - t0);
  } catch (e) { console.warn(e); } finally { S.pending.delete(k); S.inflight--; }
}
function unloadChunk(k) { backend.removeMesh('c:' + k); backend.removeMesh('w:' + k); const c = S.chunks.get(k); if (c) S.quads -= c.quads; S.chunks.delete(k); }

function stream() {
  const ccx = Math.floor(cam.t[0] / 16), ccz = Math.floor(cam.t[2] / 16), R = Math.min(RADIUS, Math.max(4, Math.ceil(cam.dist / 16 * 1.2)));
  const want = [];
  for (const [k, c] of S.index) { const dx = c[0] - ccx, dz = c[1] - ccz, d2 = dx * dx + dz * dz; if (d2 <= R * R) want.push([d2, c[0], c[1], k]); }
  want.sort((a, b) => a[0] - b[0]);
  const keep = new Set(want.map(w => w[3]));
  for (const k of [...S.chunks.keys()]) { const c = S.index.get(k); const dx = c[0] - ccx, dz = c[1] - ccz; if (dx * dx + dz * dz > (R + 3) * (R + 3) || S.chunks.size > MAX_CHUNKS) unloadChunk(k); }
  let todo = 0;
  for (const [, cx, cz, k] of want) {
    if (S.chunks.has(k) || S.pending.has(k)) continue; todo++;
    if (S.inflight < MAX_INFLIGHT) loadChunk(cx, cz);
  }
  S.idle = todo === 0 && S.inflight === 0 && !!S.manifest;
}

// ---------- players (SSE) ----------
const markerMesh = box(0.9, 1.9, [255, 80, 60]), beacon = box(0.25, 400, [255, 230, 80]);
function applyPlayers(list) {
  const seen = new Set();
  for (const p of list) {
    seen.add(p.id); let e = S.players.get(p.id);
    if (!e) {
      const el = document.createElement('div'); el.className = 'lbl'; $('labels').appendChild(el);
      e = { el, pos: [p.x, p.y, p.z] }; S.players.set(p.id, e);
      backend.addMesh('p:' + p.id, markerMesh); backend.addMesh('b:' + p.id, beacon);
    }
    e.name = p.name; e.target = [p.x, p.y, p.z]; e.el.textContent = p.name;
  }
  for (const [id, e] of [...S.players]) if (!seen.has(id)) { e.el.remove(); backend.removeMesh('p:' + id); backend.removeMesh('b:' + id); S.players.delete(id); }
}
function connectEvents() {
  const url = Q.get('events') || 'events';
  if (Q.get('events') === 'off') { $('sse').textContent = 'events: off'; return; }
  const es = new EventSource(url);
  es.onopen = () => $('sse').textContent = 'events: live';
  es.onerror = () => $('sse').textContent = es.readyState === 2 ? 'events: closed (reload the page)' : 'events: server not reachable, retrying';
  const safe = f => e => { try { f(JSON.parse(e.data)); } catch (err) { console.warn('bad event', err); } };
  es.addEventListener('players', safe(d => applyPlayers(d.players || [])));
  es.addEventListener('chunk', safe(d => { const k = key(d.cx, d.cz); if (d.dim && d.dim !== S.dim) return;
    if (!S.index.has(k)) S.index.set(k, [d.cx, d.cz, 0, 0]); if (S.chunks.has(k)) loadChunk(d.cx, d.cz, d.v); }));
  es.addEventListener('policy', safe(d => { if (d.worldmap === 'off') { document.body.innerHTML = '<div id="msg" style="display:flex">This server has turned the world map off.</div>'; es.close(); } }));
}

// ---------- camera input ----------
let drag = null, panMode = false;
canvas.addEventListener('contextmenu', e => e.preventDefault());
canvas.addEventListener('pointerdown', e => { if (e.isPrimary === false) { drag = null; return; }  canvas.setPointerCapture(e.pointerId); drag = { x: e.clientX, y: e.clientY, pan: e.button === 2 || e.shiftKey || panMode }; });
canvas.addEventListener('pointerup', () => drag = null); canvas.addEventListener('pointercancel', () => drag = null);
canvas.addEventListener('pointermove', e => {
  if (!drag) return; const dx = e.clientX - drag.x, dy = e.clientY - drag.y; drag.x = e.clientX; drag.y = e.clientY;
  if (drag.pan) pan(-dx * cam.dist * 0.0016, -dy * cam.dist * 0.0016);
  else { cam.yaw -= dx * 0.005; cam.pitch = Math.min(1.5, Math.max(0.08, cam.pitch + dy * 0.005)); }
});
canvas.addEventListener('wheel', e => { e.preventDefault(); cam.dist = Math.min(2500, Math.max(8, cam.dist * Math.exp(e.deltaY * 0.001))); }, { passive: false });
const keys = new Set();
const ALIAS = { arrowup: 'w', arrowdown: 's', arrowleft: 'a', arrowright: 'd' };
addEventListener('keydown', e => {
  if (e.ctrlKey || e.metaKey || e.altKey) return;
  const k = ALIAS[e.key.toLowerCase()] || e.key.toLowerCase();
  if (k === '+' || k === '=') cam.dist = Math.max(8, cam.dist / 1.2);          // keyboard zoom and orbit
  else if (k === '-' || k === '_') cam.dist = Math.min(2500, cam.dist * 1.2);
  else if (k === 'q') cam.yaw += 0.15; else if (k === 'e') cam.yaw -= 0.15;
  else if (k === 'w' || k === 'a' || k === 's' || k === 'd') { keys.add(k); e.preventDefault(); return; }
  else return;
  e.preventDefault();
});
addEventListener('keyup', e => keys.delete(ALIAS[e.key.toLowerCase()] || e.key.toLowerCase()));
addEventListener('blur', () => keys.clear());
function pan(right, fwd) { const s = Math.sin(cam.yaw), c = Math.cos(cam.yaw); cam.t[0] += right * c - fwd * s; cam.t[2] += -right * s - fwd * c; }
let pinch = 0; canvas.addEventListener('touchmove', e => { if (e.touches.length === 2) { const d = Math.hypot(e.touches[0].clientX - e.touches[1].clientX, e.touches[0].clientY - e.touches[1].clientY); if (pinch) cam.dist = Math.min(2500, Math.max(8, cam.dist * pinch / d)); pinch = d; drag = null; }  }, { passive: true });
canvas.addEventListener('touchend', () => pinch = 0);
$('pan').addEventListener('click', () => { panMode = !panMode; $('pan').setAttribute('aria-pressed', String(panMode)); $('pan').textContent = panMode ? 'Mode: pan' : 'Mode: orbit'; });

// ---------- frame loop ----------
let last = performance.now(), frames = 0, fpsT = last, fps = 0, lastStream = 0;
function frame(now) {
  const dt = Math.min(0.1, (now - last) / 1000); last = now;
  const sp = cam.dist * dt * 0.9; if (keys.has('w')) pan(0, sp); if (keys.has('s')) pan(0, -sp); if (keys.has('a')) pan(-sp, 0); if (keys.has('d')) pan(sp, 0);
  cam.t[1] += (groundAt(cam.t[0], cam.t[2]) - cam.t[1]) * Math.min(1, dt * 4);
  const dpr = Math.min(devicePixelRatio || 1, 2), w = Math.round(canvas.clientWidth * dpr), h = Math.round(canvas.clientHeight * dpr);
  if (canvas.width !== w || canvas.height !== h) { canvas.width = w; canvas.height = h; }
  const cp = Math.cos(cam.pitch), eye = [cam.t[0] + Math.sin(cam.yaw) * cp * cam.dist, cam.t[1] + Math.sin(cam.pitch) * cam.dist, cam.t[2] + Math.cos(cam.yaw) * cp * cam.dist];
  const far = Math.max(1500, cam.dist * 6), near = Math.max(0.3, cam.dist / 300);
  const vp = m4.mul(m4.persp(0.9, w / h, near, far), m4.look(eye, cam.t));
  for (const [id, e] of S.players) {          // ease markers toward the last reported position
    for (let i = 0; i < 3; i++) e.pos[i] += (e.target[i] - e.pos[i]) * Math.min(1, dt * 6);
    for (const pre of ['p:', 'b:']) { const m = backend.meshes.get(pre + id); if (m) m.org = e.pos.map((v, i) => i === 1 ? v - (pre === 'b:' ? 10 : 0) : v); }
    const cs = m4.mul(vp, [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, e.pos[0], e.pos[1] + 2.2, e.pos[2], 1]); const x = cs[12], y = cs[13], ww = cs[15];
    e.el.style.display = ww > 0 ? 'block' : 'none'; e.el.style.left = ((x / ww * 0.5 + 0.5) * canvas.clientWidth) + 'px'; e.el.style.top = ((1 - (y / ww * 0.5 + 0.5)) * canvas.clientHeight) + 'px';
  }
  backend.frame(vp, eye, far, w, h);
  if (now - lastStream > 120) { lastStream = now; stream(); }
  frames++; if (now - fpsT > 500) { fps = Math.round(frames * 1000 / (now - fpsT)); frames = 0; fpsT = now; }
  let tris = 0; for (const m of backend.meshes.values()) tris += m.n / 3;
  $('stats').textContent = `chunks ${S.chunks.size}  quads ${S.quads}  tris ${tris | 0}  fetched ${(S.fetched / 1024) | 0} KiB  ${fps} fps`;
  requestAnimationFrame(frame);
}
window.__wm = { S, cam, get idle() { return S.idle; }, backend };
loadManifest().then(() => { connectEvents(); requestAnimationFrame(frame); }).catch(e => { $('msg').style.display = 'flex'; $('msg').textContent = 'The map server is not reachable (' + e + '). It may be down, off, or restarting. Trying again in 10 seconds.'; setTimeout(() => location.reload(), 10000); });
